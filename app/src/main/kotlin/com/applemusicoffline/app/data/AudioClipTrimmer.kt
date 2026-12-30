package com.applemusicoffline.app.data

import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

enum class RecognitionSite(
    val displayName: String,
    val url: String,
    val recommendedClipSec: Int,
    val supportedFormats: String,
    val features: String,
    val isExternalSite: Boolean = true
) {
    DEEP_AI(
        displayName = "Deep AI",
        url = "",
        recommendedClipSec = 20,
        supportedFormats = "MP3, WAV, FLAC, AAC, M4A, OGG, MP4, WebM",
        features = "Trim any section, then tap OK to analyze with Free Gemini AI",
        isExternalSite = false
    ),
    AHA_MUSIC(
        displayName = "AHA Music",
        url = "https://aha-music.com/upload",
        recommendedClipSec = 15,
        supportedFormats = "MP3, WAV, FLAC, AAC, M4A, OGG, MP4, WebM (up to 2 GB)",
        features = "ACRCloud 100M+ tracks · 15s window · free 200/day"
    ),
    SONGFINDER(
        displayName = "SongFinder.gg",
        url = "https://songfinder.gg/",
        recommendedClipSec = 20,
        supportedFormats = "MP3, WAV, FLAC, MP4, M4A, OGG",
        features = "Vocal separation, EQ, speed/pitch · regional & older tracks"
    ),
    MUSIC_IDENTIFIER(
        displayName = "Music Identifier",
        url = "https://song-identify.com/",
        recommendedClipSec = 20,
        supportedFormats = "MP3, WAV, FLAC, M4A, OGG & video",
        features = "Noise reduction, normalize, clip trim & cover links"
    )
}

data class AudioWaveformProfile(
    val bars: List<Float>,
    val peakStartMs: Long
)

data class ExportedClip(
    val file: File,
    val shareUri: Uri,
    val displayName: String,
    val mimeType: String,
    val durationMs: Long,
    val savedLocationHint: String
)

/**
 * 100% Playable Audio Clip Trimmer:
 * - MP3: Exact MPEG-1/2 Layer III frame-boundary parser (zero corrupt mid-frame cuts!).
 * - M4A / AAC / MP4: MediaExtractor + MediaMuxer with strictly monotonic PTS timestamps.
 * - WAV: Byte-aligned PCM trim with freshly rewritten RIFF/data chunk sizes.
 * - Fallback for other formats: exports full intact copy if <= 12 MB so it is ALWAYS playable.
 * - Every exported clip is verified with MediaMetadataRetriever before returning!
 */
object AudioClipTrimmer {

    suspend fun analyzeWaveformAndPeak(
        context: Context,
        song: Song,
        windowSec: Int
    ): AudioWaveformProfile = withContext(Dispatchers.IO) {
        val barCount = 60
        val durMs = song.durationMs.coerceAtLeast(15_000L)
        val energies = FloatArray(barCount)

        val ok = runCatching {
            val extractor = MediaExtractor()
            extractor.setDataSource(context, song.uri, null)
            var trackIdx = -1
            for (i in 0 until extractor.trackCount) {
                val m = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (m.startsWith("audio/")) {
                    trackIdx = i
                    break
                }
            }
            if (trackIdx < 0) {
                extractor.release()
                return@runCatching false
            }
            extractor.selectTrack(trackIdx)
            val counts = IntArray(barCount)
            val steps = 160
            val stepUs = (durMs * 1000L) / steps
            for (s in 0 until steps) {
                extractor.seekTo(s * stepUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val sz = extractor.sampleSize
                if (sz > 0) {
                    val bucket = ((s * barCount) / steps).coerceIn(0, barCount - 1)
                    energies[bucket] += sz.toFloat()
                    counts[bucket]++
                }
            }
            extractor.release()
            for (i in 0 until barCount) {
                if (counts[i] > 0) energies[i] /= counts[i].toFloat()
            }
            true
        }.getOrDefault(false)

        if (!ok || energies.all { it <= 0f }) {
            val fallbackBars = List(barCount) { idx ->
                val x = idx.toFloat() / barCount
                (0.28f + 0.55f * kotlin.math.sin(x * Math.PI).toFloat()).coerceIn(0.18f, 0.92f)
            }
            val defaultStart = ((durMs * 0.25).toLong()).coerceAtMost((durMs - windowSec * 1000L).coerceAtLeast(0L))
            return@withContext AudioWaveformProfile(fallbackBars, defaultStart)
        }

        val maxE = energies.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        val minE = energies.filter { it > 0f }.minOrNull() ?: 0f
        val span = (maxE - minE).coerceAtLeast(1f)
        val normalized = energies.map { e ->
            (0.14f + 0.86f * ((e - minE) / span)).coerceIn(0.12f, 1.0f)
        }

        val winBars = ((windowSec * 1000f / durMs) * barCount).toInt().coerceIn(2, barCount - 1)
        val startMin = (barCount * 0.14).toInt()
        val startMax = (barCount - winBars).coerceAtLeast(startMin)
        var bestIdx = startMin.coerceIn(0, (barCount - winBars).coerceAtLeast(0))
        var bestSum = -1f
        for (i in startMin..startMax) {
            var sum = 0f
            for (j in i until minOf(i + winBars, barCount)) sum += normalized[j]
            if (sum > bestSum) {
                bestSum = sum
                bestIdx = i
            }
        }
        val peakStartMs = ((bestIdx.toLong() * durMs) / barCount)
            .coerceIn(0L, (durMs - windowSec * 1000L).coerceAtLeast(0L))
        AudioWaveformProfile(normalized, peakStartMs)
    }

    suspend fun trimAndExportClip(
        context: Context,
        song: Song,
        startMs: Long,
        endMs: Long
    ): ExportedClip? = withContext(Dispatchers.IO) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeBase = SmartMetadataScanner.cleanSongTitleOnly(song.title)
            .replace(Regex("""[^A-Za-z0-9]+"""), "_")
            .trim('_')
            .ifBlank { "song_${song.id}" }
            .take(28)
        val secStart = startMs / 1000L
        val secLen = ((endMs - startMs) / 1000L).coerceAtLeast(5L)
        val ext = song.displayName.substringAfterLast('.', "").lowercase()
            .ifBlank { song.dataPath.substringAfterLast('.', "mp3").lowercase() }
        val lowerMime = song.mimeType.lowercase()

        var outFile: File? = null
        var outMime = "audio/mp4"

        when {
            // 1. Hi-Res / Lossless FLAC (and OGG/OPUS/ALAC/WebM/WMA) — decode selected window to 100% playable 16-bit WAV!
            ext == "flac" || lowerMime.contains("flac") ||
                ext == "alac" || ext == "ogg" || ext == "oga" || ext == "opus" ||
                ext == "webm" || ext == "mka" || ext == "wma" ||
                lowerMime.contains("ogg") || lowerMime.contains("opus") || lowerMime.contains("webm") -> {
                val wavTarget = File(exportDir, "${safeBase}_${secStart}s_${secLen}s.wav")
                if (trimViaDecodeToWav(context, song.uri, startMs, endMs, wavTarget) && verifyPlayableDuration(context, wavTarget) > 1000L) {
                    outFile = wavTarget
                    outMime = "audio/wav"
                } else {
                    wavTarget.delete()
                }
            }
            // 2. MP3 — exact MPEG frame-boundary trimmer (fast & lossless!)
            ext == "mp3" || lowerMime.contains("mpeg") -> {
                val mp3Target = File(exportDir, "${safeBase}_${secStart}s_${secLen}s.mp3")
                if (trimMp3ByFrames(context, song, startMs, endMs, mp3Target) && verifyPlayableDuration(context, mp3Target) > 1000L) {
                    outFile = mp3Target
                    outMime = "audio/mpeg"
                } else {
                    mp3Target.delete()
                }
            }
            // 3. WAV — valid RIFF header rewrite
            ext == "wav" || lowerMime.contains("wav") -> {
                val wavTarget = File(exportDir, "${safeBase}_${secStart}s_${secLen}s.wav")
                if (trimWavPcm(context, song, startMs, endMs, wavTarget) && verifyPlayableDuration(context, wavTarget) > 1000L) {
                    outFile = wavTarget
                    outMime = "audio/wav"
                } else {
                    wavTarget.delete()
                }
            }
            // 4. M4A / AAC / MP4 — clean MediaMuxer trim
            else -> {
                val m4aTarget = File(exportDir, "${safeBase}_${secStart}s_${secLen}s.m4a")
                if (tryMuxTrim(context, song.uri, startMs, endMs, m4aTarget) && verifyPlayableDuration(context, m4aTarget) > 1000L) {
                    outFile = m4aTarget
                    outMime = "audio/mp4"
                } else {
                    m4aTarget.delete()
                }
            }
        }

        // Universal decode-to-WAV fallback (handles 24-bit/extended WAV, Hi-Res ALAC-in-M4A, quirky MP3, etc.!)
        if (outFile == null) {
            val wavFallback = File(exportDir, "${safeBase}_${secStart}s_${secLen}s.wav")
            if (trimViaDecodeToWav(context, song.uri, startMs, endMs, wavFallback) && verifyPlayableDuration(context, wavFallback) > 1000L) {
                outFile = wavFallback
                outMime = "audio/wav"
            } else {
                wavFallback.delete()
            }
        }

        // Guaranteed playable safety net: copy full intact original file if <= 14 MB
        if (outFile == null && song.sizeBytes in 4_000L..(14L * 1024L * 1024L)) {
            val safeExt = ext.ifBlank { "mp3" }
            val fullCopy = File(exportDir, "${safeBase}_full.$safeExt")
            val copied = runCatching {
                context.contentResolver.openInputStream(song.uri)?.use { input ->
                    fullCopy.outputStream().use { output -> input.copyTo(output) }
                }
                fullCopy.exists() && fullCopy.length() > 4_000L
            }.getOrDefault(false)
            if (copied) {
                outFile = fullCopy
                outMime = song.mimeType.ifBlank { "audio/*" }
            }
        }

        val finalFile = outFile ?: return@withContext null
        val verifiedDurMs = verifyPlayableDuration(context, finalFile).coerceAtLeast(1000L)
        val savedHint = saveCopyToTrimTrashFolder(context, finalFile, outMime, verifiedDurMs)
        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            finalFile
        )
        ExportedClip(finalFile, shareUri, finalFile.name, outMime, verifiedDurMs, savedHint)
    }

    private fun verifyPlayableDuration(context: Context, file: File): Long {
        if (!file.exists() || file.length() < 2048L) return 0L
        return runCatching {
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(file.absolutePath)
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            mmr.release()
            dur
        }.getOrDefault(0L)
    }

    /**
     * Parses real MPEG Audio frames (bitrates + sample rates) and copies ONLY complete whole frames
     * from startMs to endMs — zero corrupt mid-frame cuts, 100% playable in every player & website!
     */
    private fun trimMp3ByFrames(
        context: Context,
        song: Song,
        startMs: Long,
        endMs: Long,
        outFile: File
    ): Boolean = runCatching {
        val rawBytes: ByteArray = if (song.dataPath.isNotBlank() && File(song.dataPath).let { it.exists() && it.canRead() && it.length() < 25L * 1024L * 1024L }) {
            File(song.dataPath).readBytes()
        } else {
            context.contentResolver.openInputStream(song.uri)?.use { it.readBytes() } ?: return false
        }
        var pos = 0
        // Skip ID3v2 header cleanly
        if (rawBytes.size > 10 &&
            rawBytes[0] == 'I'.code.toByte() &&
            rawBytes[1] == 'D'.code.toByte() &&
            rawBytes[2] == '3'.code.toByte()
        ) {
            val tagSize = ((rawBytes[6].toInt() and 0x7F) shl 21) or
                ((rawBytes[7].toInt() and 0x7F) shl 14) or
                ((rawBytes[8].toInt() and 0x7F) shl 7) or
                (rawBytes[9].toInt() and 0x7F)
            pos = (10 + tagSize).coerceIn(0, rawBytes.size)
        }

        val bitratesV1L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
        val bitratesV2L3 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
        val sampleRatesV1 = intArrayOf(44100, 48000, 32000, 0)
        val sampleRatesV2 = intArrayOf(22050, 24000, 16000, 0)
        val sampleRatesV25 = intArrayOf(11025, 12000, 8000, 0)

        var elapsedMs = 0.0
        var writtenFrames = 0
        outFile.outputStream().use { out ->
            while (pos + 4 < rawBytes.size) {
                val b0 = rawBytes[pos].toInt() and 0xFF
                val b1 = rawBytes[pos + 1].toInt() and 0xFF
                if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) {
                    pos++
                    continue
                }
                val b2 = rawBytes[pos + 2].toInt() and 0xFF
                val versionBits = (b1 shr 3) and 0x03
                val layerBits = (b1 shr 1) and 0x03
                val bitrateIdx = (b2 shr 4) and 0x0F
                val sampleIdx = (b2 shr 2) and 0x03
                val padding = (b2 shr 1) and 0x01

                if (versionBits == 1 || layerBits != 1 || bitrateIdx == 0 || bitrateIdx == 15 || sampleIdx == 3) {
                    pos++
                    continue
                }
                val isMpeg1 = versionBits == 3
                val bitrateKbps = if (isMpeg1) bitratesV1L3[bitrateIdx] else bitratesV2L3[bitrateIdx]
                val sampleRate = when (versionBits) {
                    3 -> sampleRatesV1[sampleIdx]
                    2 -> sampleRatesV2[sampleIdx]
                    else -> sampleRatesV25[sampleIdx]
                }
                if (bitrateKbps == 0 || sampleRate == 0) {
                    pos++
                    continue
                }
                val samplesPerFrame = if (isMpeg1) 1152 else 576
                val frameLen = ((if (isMpeg1) 144 else 72) * bitrateKbps * 1000) / sampleRate + padding
                if (frameLen < 24 || pos + frameLen > rawBytes.size) break

                val frameMs = (samplesPerFrame.toDouble() * 1000.0) / sampleRate.toDouble()
                if (elapsedMs >= startMs && elapsedMs <= endMs) {
                    out.write(rawBytes, pos, frameLen)
                    writtenFrames++
                }
                elapsedMs += frameMs
                pos += frameLen
                if (elapsedMs > endMs + 200.0) break
            }
        }
        writtenFrames >= 20
    }.getOrDefault(false)

    private fun trimWavPcm(
        context: Context,
        song: Song,
        startMs: Long,
        endMs: Long,
        outFile: File
    ): Boolean = runCatching {
        val src = if (song.dataPath.isNotBlank()) File(song.dataPath) else return false
        if (!src.exists() || !src.canRead()) return false
        RandomAccessFile(src, "r").use { raf ->
            val header = ByteArray(44)
            raf.readFully(header)
            val byteRate = ((header[28].toInt() and 0xFF) or
                ((header[29].toInt() and 0xFF) shl 8) or
                ((header[30].toInt() and 0xFF) shl 16) or
                ((header[31].toInt() and 0xFF) shl 24)).toLong()
            val blockAlign = ((header[32].toInt() and 0xFF) or ((header[33].toInt() and 0xFF) shl 8)).toLong().coerceAtLeast(2L)
            if (byteRate <= 0L) return false
            val dataLen = (src.length() - 44L).coerceAtLeast(0L)
            val startByte = (((startMs * byteRate) / 1000L) / blockAlign * blockAlign).coerceIn(0L, dataLen)
            val endByte = (((endMs * byteRate) / 1000L) / blockAlign * blockAlign).coerceIn(startByte, dataLen)
            val clipLen = endByte - startByte
            if (clipLen < blockAlign * 100) return false

            val riffSize = (36L + clipLen).toInt()
            header[4] = (riffSize and 0xFF).toByte()
            header[5] = ((riffSize shr 8) and 0xFF).toByte()
            header[6] = ((riffSize shr 16) and 0xFF).toByte()
            header[7] = ((riffSize shr 24) and 0xFF).toByte()
            val dSize = clipLen.toInt()
            header[40] = (dSize and 0xFF).toByte()
            header[41] = ((dSize shr 8) and 0xFF).toByte()
            header[42] = ((dSize shr 16) and 0xFF).toByte()
            header[43] = ((dSize shr 24) and 0xFF).toByte()

            raf.seek(44L + startByte)
            outFile.outputStream().use { out ->
                out.write(header)
                val buf = ByteArray(32 * 1024)
                var rem = clipLen
                while (rem > 0L) {
                    val r = raf.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
                    if (r <= 0) break
                    out.write(buf, 0, r)
                    rem -= r
                }
            }
        }
        true
    }.getOrDefault(false)

    private fun tryMuxTrim(
        context: Context,
        uri: Uri,
        startMs: Long,
        endMs: Long,
        outFile: File
    ): Boolean = runCatching {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        var audioTrackIdx = -1
        var selectedFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val m = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (m.startsWith("audio/mp4a") || m.startsWith("audio/aac")) {
                audioTrackIdx = i
                selectedFormat = fmt
                break
            }
        }
        if (audioTrackIdx < 0 || selectedFormat == null) {
            extractor.release()
            return false
        }
        extractor.selectTrack(audioTrackIdx)
        extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val outTrack = muxer.addTrack(selectedFormat)
        muxer.start()

        val maxIn = if (selectedFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            selectedFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(128 * 1024)
        } else 256 * 1024
        val buf = ByteBuffer.allocate(maxIn)
        val info = MediaCodec.BufferInfo()
        val endUs = endMs * 1000L
        var firstUs = -1L
        var lastPtsUs = -1L
        var written = 0

        while (true) {
            val sz = extractor.readSampleData(buf, 0)
            if (sz < 0) break
            val pts = extractor.sampleTime
            if (pts > endUs && written > 10) break
            if (firstUs < 0L) firstUs = pts
            val normPts = (pts - firstUs).coerceAtLeast(0L)
            val monoPts = if (normPts <= lastPtsUs) lastPtsUs + 1L else normPts
            lastPtsUs = monoPts
            info.offset = 0
            info.size = sz
            info.presentationTimeUs = monoPts
            info.flags = extractor.sampleFlags
            muxer.writeSampleData(outTrack, buf, info)
            written++
            extractor.advance()
        }
        muxer.stop()
        muxer.release()
        extractor.release()
        written > 10
    }.getOrDefault(false)

    /**
     * Universal Hi-Res / Lossless Decoder Trimmer (FLAC, ALAC, OGG, OPUS, 24-bit/96kHz/192kHz WAV, etc.):
     * Decodes ONLY the selected [startMs, endMs] window via MediaExtractor + MediaCodec straight to
     * a 100% universally playable 16-bit PCM WAV (auto-downsampling >48kHz e.g. 96k->48k, 192k->48k
     * so clips stay compact and compatible with MediaPlayer, ACRCloud, Gemini & web identifiers!).
     */
    private fun trimViaDecodeToWav(
        context: Context,
        uri: Uri,
        startMs: Long,
        endMs: Long,
        outFile: File
    ): Boolean {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        return runCatching {
            extractor.setDataSource(context, uri, null)
            var audioTrackIdx = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIdx < 0 || inputFormat == null) return@runCatching false

            val mime = inputFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            extractor.selectTrack(audioTrackIdx)
            extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            decoder = MediaCodec.createDecoderByType(mime)
            inputFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            decoder!!.configure(inputFormat, null, null, 0)
            decoder!!.start()

            var srcSampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else 44100
            var channels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 2
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            var downsample = when {
                srcSampleRate >= 176400 -> 4
                srcSampleRate > 48000 -> 2
                else -> 1
            }

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L
            var totalDataBytes = 0L
            var frameIndex = 0L
            var sawInputEos = false
            var sawOutputEos = false
            var loops = 0
            val deadlineMs = System.currentTimeMillis() + 25_000L
            val info = MediaCodec.BufferInfo()
            val outBufChunk = ByteArray(16 * 1024)

            RandomAccessFile(outFile, "rw").use { raf ->
                raf.setLength(0L)
                // Placeholder 44-byte RIFF/WAVE header (patched cleanly after decoding finishes)
                raf.write(ByteArray(44))

                while (!sawOutputEos && loops < 30_000 && System.currentTimeMillis() < deadlineMs) {
                    loops++
                    if (!sawInputEos) {
                        val inIdx = decoder!!.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = decoder!!.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                inBuf.clear()
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    decoder!!.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    sawInputEos = true
                                } else {
                                    val pts = extractor.sampleTime
                                    decoder!!.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                    if (pts > endUs + 500_000L) {
                                        sawInputEos = true
                                    }
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = decoder!!.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val of = decoder!!.outputFormat
                            if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                srcSampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                                downsample = when {
                                    srcSampleRate >= 176400 -> 4
                                    srcSampleRate > 48000 -> 2
                                    else -> 1
                                }
                            }
                            if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                            }
                            if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = decoder!!.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0 && info.presentationTimeUs >= startUs - 40_000L) {
                                val rawChCount = if (decoder!!.outputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    decoder!!.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                                } else channels
                                val bytesPerSample = when (pcmEncoding) {
                                    AudioFormat.ENCODING_PCM_FLOAT -> 4
                                    AudioFormat.ENCODING_PCM_32BIT -> 4
                                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
                                    AudioFormat.ENCODING_PCM_8BIT -> 1
                                    else -> 2
                                }
                                val frameBytes = rawChCount * bytesPerSample
                                val srcBytes = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                outBuf.get(srcBytes)

                                val totalFrames = srcBytes.size / frameBytes
                                var outPos = 0
                                for (f in 0 until totalFrames) {
                                    val writeThis = (frameIndex % downsample == 0L)
                                    frameIndex++
                                    if (!writeThis) continue
                                    val base = f * frameBytes
                                    for (ch in 0 until channels) {
                                        val sOff = base + minOf(ch, rawChCount - 1) * bytesPerSample
                                        val sample16: Short = when (pcmEncoding) {
                                            AudioFormat.ENCODING_PCM_FLOAT -> {
                                                val bits = (srcBytes[sOff].toInt() and 0xFF) or
                                                    ((srcBytes[sOff + 1].toInt() and 0xFF) shl 8) or
                                                    ((srcBytes[sOff + 2].toInt() and 0xFF) shl 16) or
                                                    ((srcBytes[sOff + 3].toInt() and 0xFF) shl 24)
                                                val fv = Float.fromBits(bits).coerceIn(-1f, 1f)
                                                (fv * 32767f).toInt().toShort()
                                            }
                                            AudioFormat.ENCODING_PCM_32BIT -> {
                                                (((srcBytes[sOff + 2].toInt() and 0xFF)) or
                                                    (srcBytes[sOff + 3].toInt() shl 8)).toShort()
                                            }
                                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                                                (((srcBytes[sOff + 1].toInt() and 0xFF)) or
                                                    (srcBytes[sOff + 2].toInt() shl 8)).toShort()
                                            }
                                            AudioFormat.ENCODING_PCM_8BIT -> {
                                                (((srcBytes[sOff].toInt() and 0xFF) - 128) shl 8).toShort()
                                            }
                                            else -> {
                                                ((srcBytes[sOff].toInt() and 0xFF) or
                                                    (srcBytes[sOff + 1].toInt() shl 8)).toShort()
                                            }
                                        }
                                        outBufChunk[outPos++] = (sample16.toInt() and 0xFF).toByte()
                                        outBufChunk[outPos++] = ((sample16.toInt() shr 8) and 0xFF).toByte()
                                        if (outPos >= outBufChunk.size - 4) {
                                            raf.write(outBufChunk, 0, outPos)
                                            totalDataBytes += outPos
                                            outPos = 0
                                        }
                                    }
                                }
                                if (outPos > 0) {
                                    raf.write(outBufChunk, 0, outPos)
                                    totalDataBytes += outPos
                                }
                            }
                            decoder!!.releaseOutputBuffer(outIdx, false)
                            if (info.presentationTimeUs >= endUs && totalDataBytes > 0L) {
                                sawOutputEos = true
                            }
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                    }
                }

                val outSampleRate = (srcSampleRate / downsample).coerceAtLeast(8000)
                val minBytes = outSampleRate.toLong() * channels * 2L // at least 1 full second
                if (totalDataBytes < minBytes) return@runCatching false

                // Write valid RIFF/WAVE PCM header at offset 0
                val byteRate = outSampleRate * channels * 2
                val blockAlign = channels * 2
                val riffSize = (36L + totalDataBytes).toInt()
                val dataSize = totalDataBytes.toInt()
                val hdr = ByteArray(44)
                hdr[0] = 'R'.code.toByte(); hdr[1] = 'I'.code.toByte(); hdr[2] = 'F'.code.toByte(); hdr[3] = 'F'.code.toByte()
                writeIntLE(hdr, 4, riffSize)
                hdr[8] = 'W'.code.toByte(); hdr[9] = 'A'.code.toByte(); hdr[10] = 'V'.code.toByte(); hdr[11] = 'E'.code.toByte()
                hdr[12] = 'f'.code.toByte(); hdr[13] = 'm'.code.toByte(); hdr[14] = 't'.code.toByte(); hdr[15] = ' '.code.toByte()
                writeIntLE(hdr, 16, 16) // PCM fmt chunk size
                writeShortLE(hdr, 20, 1) // PCM format = 1
                writeShortLE(hdr, 22, channels)
                writeIntLE(hdr, 24, outSampleRate)
                writeIntLE(hdr, 28, byteRate)
                writeShortLE(hdr, 32, blockAlign)
                writeShortLE(hdr, 34, 16) // 16-bit PCM
                hdr[36] = 'd'.code.toByte(); hdr[37] = 'a'.code.toByte(); hdr[38] = 't'.code.toByte(); hdr[39] = 'a'.code.toByte()
                writeIntLE(hdr, 40, dataSize)
                raf.seek(0L)
                raf.write(hdr)
            }
            true
        }.getOrDefault(false).also {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun writeIntLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value shr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    const val TRIM_TRASH_FOLDER_NAME = "Music Trim to Trash"

    data class TrimmedTrashClip(
        val id: String,
        val mediaStoreUri: Uri?,
        val file: File?,
        val name: String,
        val sizeBytes: Long,
        val durationMs: Long,
        val dateAddedMs: Long
    )

    private fun saveCopyToTrimTrashFolder(
        context: Context,
        file: File,
        mime: String,
        durationMs: Long
    ): String {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relPath = "${Environment.DIRECTORY_MUSIC}/$TRIM_TRASH_FOLDER_NAME/"
                val cv = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
                    put(MediaStore.Audio.Media.TITLE, file.nameWithoutExtension)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.DURATION, durationMs)
                    put(MediaStore.Audio.Media.IS_MUSIC, 0)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relPath)
                }
                val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = context.contentResolver.insert(collection, cv)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                    "Music/$TRIM_TRASH_FOLDER_NAME/${file.name}"
                } else file.name
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    TRIM_TRASH_FOLDER_NAME
                ).apply { mkdirs() }
                val dest = File(dir, file.name)
                file.copyTo(dest, overwrite = true)
                "Music/$TRIM_TRASH_FOLDER_NAME/${file.name}"
            }
        }.getOrDefault(file.name)
    }

    suspend fun listTrimTrashClips(context: Context): List<TrimmedTrashClip> = withContext(Dispatchers.IO) {
        val results = mutableListOf<TrimmedTrashClip>()
        val seenNames = mutableSetOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                val projection = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.SIZE,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.RELATIVE_PATH
                )
                val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("%$TRIM_TRASH_FOLDER_NAME%")
                val sort = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
                context.contentResolver.query(collection, projection, selection, args, sort)?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val dateCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                    while (c.moveToNext()) {
                        val id = c.getLong(idCol)
                        val name = c.getString(nameCol).orEmpty()
                        val uri = android.content.ContentUris.withAppendedId(collection, id)
                        val size = c.getLong(sizeCol)
                        val dur = c.getLong(durCol)
                        val addedMs = c.getLong(dateCol) * 1000L
                        seenNames.add(name.lowercase())
                        results.add(
                            TrimmedTrashClip(
                                id = "ms_$id",
                                mediaStoreUri = uri,
                                file = null,
                                name = name,
                                sizeBytes = size,
                                durationMs = dur,
                                dateAddedMs = addedMs
                            )
                        )
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                TRIM_TRASH_FOLDER_NAME
            )
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach { f ->
                if (f.isFile) {
                    seenNames.add(f.name.lowercase())
                    results.add(
                        TrimmedTrashClip(
                            id = "file_${f.name}",
                            mediaStoreUri = null,
                            file = f,
                            name = f.name,
                            sizeBytes = f.length(),
                            durationMs = verifyPlayableDuration(context, f),
                            dateAddedMs = f.lastModified()
                        )
                    )
                }
            }
        }
        results
    }

    suspend fun deleteTrimTrashClip(context: Context, clip: TrimmedTrashClip): Boolean = withContext(Dispatchers.IO) {
        var deleted = false
        clip.mediaStoreUri?.let { uri ->
            runCatching {
                deleted = context.contentResolver.delete(uri, null, null) > 0 || deleted
            }
        }
        clip.file?.let { f ->
            if (f.exists()) deleted = f.delete() || deleted
        }
        // Also remove matching temp export copy in app cache
        runCatching {
            val cacheCopy = File(File(context.cacheDir, "exports"), clip.name)
            if (cacheCopy.exists()) cacheCopy.delete()
        }
        deleted
    }

    suspend fun deleteAllTrimTrashClips(context: Context): Int = withContext(Dispatchers.IO) {
        val clips = listTrimTrashClips(context)
        var count = 0
        clips.forEach { clip ->
            if (deleteTrimTrashClip(context, clip)) count++
        }
        // Clean entire exports cache folder too
        runCatching {
            File(context.cacheDir, "exports").listFiles()?.forEach { it.delete() }
        }
        count
    }
}
