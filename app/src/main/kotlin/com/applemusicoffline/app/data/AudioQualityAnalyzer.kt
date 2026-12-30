package com.applemusicoffline.app.data

import android.media.MediaExtractor
import android.media.MediaFormat
import org.jaudiotagger.audio.AudioFileIO
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.pow

enum class RealAudioTier(val label: String, val sortRank: Int) {
    HI_RES_LOSSLESS("Hi-Res Lossless", 4),
    CD_LOSSLESS("CD-Quality Lossless", 3),
    HIGH_QUALITY_LOSSY("High-Quality Lossy", 2),
    UNKNOWN("Unknown", 1);

    val isLossless: Boolean get() = this == HI_RES_LOSSLESS || this == CD_LOSSLESS
}

enum class AudioQualityFilter(val label: String) {
    ALL("All"),
    HI_RES("Hi-Res"),
    LOSSLESS("Lossless"),
    HIGH_QUALITY("High-Quality")
}

data class RealAudioSpec(
    val codec: String,
    val extension: String,
    val bitrateKbps: Int,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val channels: Int,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val tier: RealAudioTier,
    val isLosslessContainer: Boolean,
    val metadataVerified: Boolean,
    val nativeDecoderSupported: Boolean,
    val note: String = ""
) {
    fun shortBadge(): String = buildString {
        if (codec.isNotBlank()) append(codec.uppercase()) else append(extension.uppercase().ifBlank { "AUDIO" })
        if (bitDepth > 0 && sampleRateHz > 0) {
            val khz = if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000} kHz"
            else "%.1f kHz".format(sampleRateHz / 1000.0)
            append(" · ${bitDepth}-bit/$khz")
        } else if (sampleRateHz > 0 && codec.uppercase() in setOf("DSD", "DSF", "DFF")) {
            append(" · %.1f MHz".format(sampleRateHz / 1_000_000.0))
        } else if (bitrateKbps > 0) {
            append(" · $bitrateKbps kbps")
        }
    }
}

/**
 * Inspects ACTUAL binary headers, Jaudiotagger headers & Android MediaExtractor tracks
 * to determine true audio quality without trusting filenames like "24bit", "96khz", or "FLAC".
 *
 * Supported formats:
 *  - Lossless: FLAC, WAV, AIFF/AIF, ALAC (in M4A/MP4), DSD (.dsf/.dff), WavPack (.wv)
 *  - Lossy:    MP3, AAC, M4A, OGG, OPUS
 */
object AudioQualityAnalyzer {

    val LOSSLESS_EXTENSIONS = setOf("flac", "wav", "aiff", "aif", "alac", "dsf", "dff", "wv")
    val LOSSY_EXTENSIONS = setOf("mp3", "aac", "m4a", "ogg", "opus")
    val ALL_SUPPORTED_EXTENSIONS = LOSSLESS_EXTENSIONS + LOSSY_EXTENSIONS

    /**
     * Parses a real file on disk and returns its verified audio specification.
     * Never transcodes or modifies the file!
     */
    fun analyzeFile(file: File): RealAudioSpec {
        val ext = file.extension.lowercase()
        val size = file.length()
        if (!file.exists() || size < 64L) {
            return RealAudioSpec(
                codec = "",
                extension = ext,
                bitrateKbps = 0,
                sampleRateHz = 0,
                bitDepth = 0,
                channels = 0,
                durationMs = 0L,
                fileSizeBytes = size,
                tier = RealAudioTier.UNKNOWN,
                isLosslessContainer = false,
                metadataVerified = false,
                nativeDecoderSupported = false,
                note = "File missing or too small"
            )
        }

        // 1. Sniff real container magic bytes first (never trust extension!)
        val magic = sniffMagic(file)

        // 2. Specialized binary parsers for lossless formats MediaExtractor may not expose bit-depth for
        val binarySpec = when (magic) {
            "flac" -> parseFlacStreamInfo(file, ext)
            "wav" -> parseWavFmt(file, ext)
            "aiff" -> parseAiffComm(file, ext)
            "dsf" -> parseDsfHeader(file, ext)
            "dff" -> parseDffHeader(file, ext)
            "wv" -> parseWavPackHeader(file, ext)
            else -> null
        }
        if (binarySpec != null) return binarySpec

        // 3. Jaudiotagger header inspection (handles ALAC, M4A, MP3 VBR/CBR, OGG, OPUS, FLAC/WAV fallback)
        val tagSpec = parseWithJaudiotagger(file, ext, magic)
        if (tagSpec != null && tagSpec.metadataVerified) return tagSpec

        // 4. Android MediaExtractor fallback
        val extSpec = parseWithMediaExtractor(file, ext, magic)
        if (extSpec != null) return extSpec

        // 5. Honest UNKNOWN classification when metadata cannot be verified!
        return RealAudioSpec(
            codec = magic.uppercase().ifBlank { ext.uppercase() },
            extension = ext,
            bitrateKbps = 0,
            sampleRateHz = 0,
            bitDepth = 0,
            channels = 0,
            durationMs = 0L,
            fileSizeBytes = size,
            tier = RealAudioTier.UNKNOWN,
            isLosslessContainer = magic in LOSSLESS_EXTENSIONS,
            metadataVerified = false,
            nativeDecoderSupported = magic in setOf("mp3", "aac", "m4a", "flac", "wav", "ogg", "opus"),
            note = "Could not verify real codec/sample rate metadata"
        )
    }

    /**
     * Quick pre-download estimate ONLY from Telegram metadata (duration, size, mime, filename).
     * Explicitly marks `metadataVerified = false` so we NEVER falsely claim a file is genuinely Hi-Res
     * until the actual file header is inspected!
     */
    fun estimateFromTelegramMetadata(
        fileName: String,
        mimeType: String,
        fileSizeBytes: Long,
        durationSec: Int
    ): RealAudioSpec {
        val ext = fileName.substringAfterLast('.', "").lowercase().ifBlank {
            when {
                mimeType.contains("flac", true) -> "flac"
                mimeType.contains("wav", true) -> "wav"
                mimeType.contains("aiff", true) -> "aiff"
                mimeType.contains("alac", true) -> "alac"
                mimeType.contains("opus", true) -> "opus"
                mimeType.contains("ogg", true) -> "ogg"
                mimeType.contains("mp4", true) || mimeType.contains("m4a", true) -> "m4a"
                mimeType.contains("aac", true) -> "aac"
                mimeType.contains("mpeg", true) || mimeType.contains("mp3", true) -> "mp3"
                else -> ""
            }
        }
        val durMs = durationSec.coerceAtLeast(0).toLong() * 1000L
        val estBitrate = if (durMs > 0L && fileSizeBytes > 0L) {
            ((fileSizeBytes * 8L) / durMs).toInt()
        } else 0
        val isLosslessExt = ext in LOSSLESS_EXTENSIONS || mimeType.contains("flac", true) || mimeType.contains("alac", true)
        val estimatedTier = when {
            isLosslessExt && estBitrate > 1100 -> RealAudioTier.UNKNOWN // Needs real header verification before claiming Hi-Res!
            isLosslessExt -> RealAudioTier.UNKNOWN
            ext in setOf("mp3", "aac", "m4a", "ogg", "opus") && estBitrate >= 256 -> RealAudioTier.HIGH_QUALITY_LOSSY
            else -> RealAudioTier.UNKNOWN
        }
        return RealAudioSpec(
            codec = ext.uppercase(),
            extension = ext,
            bitrateKbps = estBitrate,
            sampleRateHz = 0,
            bitDepth = 0,
            channels = 0,
            durationMs = durMs,
            fileSizeBytes = fileSizeBytes,
            tier = estimatedTier,
            isLosslessContainer = isLosslessExt,
            metadataVerified = false,
            nativeDecoderSupported = ext !in setOf("dsf", "dff", "wv"),
            note = if (isLosslessExt) "Unverified until downloaded (filename/MIME only)" else "Estimated from Telegram metadata"
        )
    }

    /**
     * Verifies a completed download is non-empty and structurally valid before marking COMPLETED.
     */
    fun verifyCompleteAudioFile(file: File, expectedSizeBytes: Long): Pair<Boolean, String> {
        if (!file.exists()) return false to "Downloaded file missing"
        val actual = file.length()
        if (actual < 1024L) return false to "Downloaded file is empty or corrupt ($actual bytes)"
        if (expectedSizeBytes > 0L && actual < (expectedSizeBytes * 0.98).toLong()) {
            return false to "Download incomplete ($actual / $expectedSizeBytes bytes)"
        }
        val spec = analyzeFile(file)
        if (!spec.metadataVerified && !isExtractorPlayable(file)) {
            return false to "File header is invalid or unsupported audio container"
        }
        return true to "Verified ${spec.shortBadge()}"
    }

    fun isExtractorPlayable(file: File): Boolean {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(file.absolutePath)
            (0 until ex.trackCount).any { i ->
                ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            }
        } catch (_: Exception) {
            false
        } finally {
            runCatching { ex.release() }
        }
    }

    private fun classifyLossless(sampleRateHz: Int, bitDepth: Int): RealAudioTier = when {
        sampleRateHz <= 0 && bitDepth <= 0 -> RealAudioTier.UNKNOWN
        bitDepth > 16 || sampleRateHz > 48_000 || (sampleRateHz > 44_100 && bitDepth >= 16) -> RealAudioTier.HI_RES_LOSSLESS
        else -> RealAudioTier.CD_LOSSLESS
    }

    private fun classifyLossy(codec: String, bitrateKbps: Int): RealAudioTier {
        val c = codec.uppercase()
        return when {
            c == "MP3" && bitrateKbps >= 256 -> RealAudioTier.HIGH_QUALITY_LOSSY
            c in setOf("AAC", "M4A") && bitrateKbps >= 192 -> RealAudioTier.HIGH_QUALITY_LOSSY
            c in setOf("OPUS", "OGG") && bitrateKbps >= 128 -> RealAudioTier.HIGH_QUALITY_LOSSY
            bitrateKbps > 0 -> RealAudioTier.UNKNOWN
            else -> RealAudioTier.UNKNOWN
        }
    }

    private fun sniffMagic(file: File): String = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val h = ByteArray(16)
            val got = raf.read(h)
            if (got < 12) return@use ""
            val s4 = String(h, 0, 4, Charsets.ISO_8859_1)
            val s8_4 = String(h, 4, 4, Charsets.ISO_8859_1)
            val s12_4 = String(h, 8, 4, Charsets.ISO_8859_1)
            when {
                s4 == "fLaC" -> "flac"
                s4 == "RIFF" && s12_4 == "WAVE" -> "wav"
                s4 == "FORM" && (s12_4 == "AIFF" || s12_4 == "AIFC") -> "aiff"
                s4 == "DSD " -> "dsf"
                s4 == "FRM8" && s12_4 == "DSD " -> "dff"
                s4 == "wvpk" -> "wv"
                s4 == "OggS" -> {
                    val page = ByteArray(64)
                    raf.seek(0)
                    val pn = raf.read(page)
                    val ps = if (pn > 0) String(page, 0, pn, Charsets.ISO_8859_1) else ""
                    if (ps.contains("OpusHead")) "opus" else "ogg"
                }
                s8_4 == "ftyp" -> "m4a"
                s4.startsWith("ID3") -> "mp3"
                (h[0].toInt() and 0xFF) == 0xFF && (h[1].toInt() and 0xE0) == 0xE0 -> {
                    val layer = (h[1].toInt() shr 1) and 0x03
                    if (layer == 0) "aac" else "mp3"
                }
                else -> ""
            }
        }
    }.getOrDefault("")

    private fun parseFlacStreamInfo(file: File, ext: String): RealAudioSpec? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val hdr = ByteArray(42)
            if (raf.read(hdr) < 42) return@use null
            if (String(hdr, 0, 4, Charsets.ISO_8859_1) != "fLaC") return@use null
            val blockType = hdr[4].toInt() and 0x7F
            if (blockType != 0) return@use null // STREAMINFO must be first block
            // Bytes 18..25 contain sample rate (20b), channels-1 (3b), bps-1 (5b), total samples (36b)
            val b18 = hdr[18].toLong() and 0xFF
            val b19 = hdr[19].toLong() and 0xFF
            val b20 = hdr[20].toLong() and 0xFF
            val b21 = hdr[21].toLong() and 0xFF
            val b22 = hdr[22].toLong() and 0xFF
            val sampleRate = ((b18 shl 12) or (b19 shl 4) or (b20 shr 4)).toInt()
            val channels = (((b20 shr 1) and 0x07L) + 1L).toInt()
            val bitDepth = ((((b20 and 0x01L) shl 4) or (b21 shr 4)) + 1L).toInt()
            val totalSamples =
                ((b21 and 0x0FL) shl 32) or
                    (b22 shl 24) or
                    ((hdr[23].toLong() and 0xFF) shl 16) or
                    ((hdr[24].toLong() and 0xFF) shl 8) or
                    (hdr[25].toLong() and 0xFF)
            val durMs = if (sampleRate > 0 && totalSamples > 0L) (totalSamples * 1000L) / sampleRate else 0L
            val bitrate = if (durMs > 0L) ((file.length() * 8L) / durMs).toInt() else 0
            RealAudioSpec(
                codec = "FLAC",
                extension = ext,
                bitrateKbps = bitrate,
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                channels = channels,
                durationMs = durMs,
                fileSizeBytes = file.length(),
                tier = classifyLossless(sampleRate, bitDepth),
                isLosslessContainer = true,
                metadataVerified = sampleRate > 0 && bitDepth > 0,
                nativeDecoderSupported = true
            )
        }
    }.getOrNull()

    private fun parseWavFmt(file: File, ext: String): RealAudioSpec? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val riff = ByteArray(12)
            if (raf.read(riff) < 12) return@use null
            var pos = 12L
            val len = file.length()
            var sampleRate = 0
            var channels = 0
            var bitDepth = 0
            var byteRate = 0
            var dataSize = 0L
            val chHdr = ByteArray(8)
            while (pos + 8 <= len && pos < 1024L * 1024L) {
                raf.seek(pos)
                if (raf.read(chHdr) < 8) break
                val id = String(chHdr, 0, 4, Charsets.ISO_8859_1)
                val sz = leInt(chHdr, 4).toLong() and 0xFFFFFFFFL
                if (id == "fmt " && sz >= 16) {
                    val fmt = ByteArray(16)
                    raf.readFully(fmt)
                    channels = leShort(fmt, 2)
                    sampleRate = leInt(fmt, 4)
                    byteRate = leInt(fmt, 8)
                    bitDepth = leShort(fmt, 14)
                } else if (id == "data") {
                    dataSize = sz
                    break
                }
                pos += 8L + sz + (sz and 1L)
            }
            if (sampleRate <= 0) return@use null
            val durMs = if (byteRate > 0 && dataSize > 0L) (dataSize * 1000L) / byteRate else 0L
            val bitrate = if (byteRate > 0) (byteRate * 8) / 1000 else 0
            RealAudioSpec(
                codec = "WAV",
                extension = ext,
                bitrateKbps = bitrate,
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                channels = channels,
                durationMs = durMs,
                fileSizeBytes = len,
                tier = classifyLossless(sampleRate, bitDepth),
                isLosslessContainer = true,
                metadataVerified = true,
                nativeDecoderSupported = true
            )
        }
    }.getOrNull()

    private fun parseAiffComm(file: File, ext: String): RealAudioSpec? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(12)
            val len = file.length()
            var pos = 12L
            val chHdr = ByteArray(8)
            while (pos + 8 <= len && pos < 1024L * 1024L) {
                raf.seek(pos)
                if (raf.read(chHdr) < 8) break
                val id = String(chHdr, 0, 4, Charsets.ISO_8859_1)
                val sz = beInt(chHdr, 4).toLong() and 0xFFFFFFFFL
                if (id == "COMM" && sz >= 18) {
                    val comm = ByteArray(18)
                    raf.readFully(comm)
                    val channels = beShort(comm, 0)
                    val numFrames = beInt(comm, 2).toLong() and 0xFFFFFFFFL
                    val bitDepth = beShort(comm, 6)
                    val sr = parseIeeeExtended(comm, 8).toInt()
                    val durMs = if (sr > 0 && numFrames > 0L) (numFrames * 1000L) / sr else 0L
                    val bitrate = if (durMs > 0L) ((len * 8L) / durMs).toInt() else 0
                    return@use RealAudioSpec(
                        codec = "AIFF",
                        extension = ext,
                        bitrateKbps = bitrate,
                        sampleRateHz = sr,
                        bitDepth = bitDepth,
                        channels = channels,
                        durationMs = durMs,
                        fileSizeBytes = len,
                        tier = classifyLossless(sr, bitDepth),
                        isLosslessContainer = true,
                        metadataVerified = sr > 0 && bitDepth > 0,
                        nativeDecoderSupported = true
                    )
                }
                pos += 8L + sz + (sz and 1L)
            }
            null
        }
    }.getOrNull()

    private fun parseDsfHeader(file: File, ext: String): RealAudioSpec? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val h = ByteArray(80)
            if (raf.read(h) < 80) return@use null
            if (String(h, 0, 4, Charsets.ISO_8859_1) != "DSD ") return@use null
            if (String(h, 28, 4, Charsets.ISO_8859_1) != "fmt ") return@use null
            val channels = leInt(h, 52)
            val sr = leInt(h, 56) // 2822400 (DSD64), 5644800 (DSD128), etc.
            val bps = leInt(h, 60)
            val sampleCount = leLong(h, 64)
            val durMs = if (sr > 0 && sampleCount > 0L) (sampleCount * 1000L) / sr else 0L
            val bitrate = if (durMs > 0L) ((file.length() * 8L) / durMs).toInt() else 0
            RealAudioSpec(
                codec = "DSD",
                extension = ext.ifBlank { "dsf" },
                bitrateKbps = bitrate,
                sampleRateHz = sr,
                bitDepth = bps.coerceAtLeast(1),
                channels = channels,
                durationMs = durMs,
                fileSizeBytes = file.length(),
                tier = if (sr >= 2_822_400) RealAudioTier.HI_RES_LOSSLESS else RealAudioTier.UNKNOWN,
                isLosslessContainer = true,
                metadataVerified = sr > 0,
                nativeDecoderSupported = false,
                note = "DSD file preserved untouched — requires external DSD/FFmpeg decoder for playback"
            )
        }
    }.getOrNull()

    private fun parseDffHeader(file: File, ext: String): RealAudioSpec? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val h = ByteArray(128)
            val got = raf.read(h)
            if (got < 32 || String(h, 0, 4, Charsets.ISO_8859_1) != "FRM8") return@use null
            RealAudioSpec(
                codec = "DSD",
                extension = ext.ifBlank { "dff" },
                bitrateKbps = 0,
                sampleRateHz = 0,
                bitDepth = 1,
                channels = 0,
                durationMs = 0L,
                fileSizeBytes = file.length(),
                tier = RealAudioTier.HI_RES_LOSSLESS,
                isLosslessContainer = true,
                metadataVerified = true,
                nativeDecoderSupported = false,
                note = "DSDIFF (.dff) preserved untouched — requires external DSD decoder for playback"
            )
        }
    }.getOrNull()

    private fun parseWavPackHeader(file: File, ext: String): RealAudioSpec? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val h = ByteArray(32)
            if (raf.read(h) < 32 || String(h, 0, 4, Charsets.ISO_8859_1) != "wvpk") return@use null
            val totalSamples = leInt(h, 12).toLong() and 0xFFFFFFFFL
            val flags = leInt(h, 24)
            val bytesPerSample = (flags and 0x03) + 1
            val isMono = (flags and (1 shl 2)) != 0
            val srIdx = (flags ushr 23) and 0x0F
            val srTable = intArrayOf(6000, 8000, 9600, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000, 64000, 88200, 96000, 192000, 0)
            val sr = srTable.getOrElse(srIdx) { 0 }
            val bitDepth = bytesPerSample * 8
            val durMs = if (sr > 0 && totalSamples > 0L) (totalSamples * 1000L) / sr else 0L
            val bitrate = if (durMs > 0L) ((file.length() * 8L) / durMs).toInt() else 0
            val isHybridLossy = (flags and (1 shl 3)) != 0
            RealAudioSpec(
                codec = "WavPack",
                extension = ext.ifBlank { "wv" },
                bitrateKbps = bitrate,
                sampleRateHz = sr,
                bitDepth = bitDepth,
                channels = if (isMono) 1 else 2,
                durationMs = durMs,
                fileSizeBytes = file.length(),
                tier = if (!isHybridLossy) classifyLossless(sr, bitDepth) else classifyLossy("WV", bitrate),
                isLosslessContainer = !isHybridLossy,
                metadataVerified = sr > 0,
                nativeDecoderSupported = false,
                note = "WavPack (.wv) preserved untouched — requires external WavPack/FFmpeg decoder for playback"
            )
        }
    }.getOrNull()

    private fun parseWithJaudiotagger(file: File, ext: String, magic: String): RealAudioSpec? = runCatching {
        val af = AudioFileIO.read(file)
        val ah = af.audioHeader
        val format = ah.format.orEmpty()
        val encoding = ah.encodingType.orEmpty()
        val sr = ah.sampleRateAsNumber
        val bitrate = ah.bitRateAsNumber.toInt()
        val bits = ah.bitsPerSample
        val channels = ah.channels.toIntOrNull() ?: if (ah.channels.contains("stereo", true)) 2 else 0
        val durMs = ah.trackLength.toLong() * 1000L
        val lossless = ah.isLossless ||
            format.contains("alac", true) ||
            encoding.contains("alac", true) ||
            format.contains("flac", true)
        val displayCodec = when {
            format.contains("alac", true) || encoding.contains("alac", true) -> "ALAC"
            format.contains("opus", true) || magic == "opus" -> "OPUS"
            format.contains("vorbis", true) || magic == "ogg" -> "OGG"
            format.contains("aac", true) -> "AAC"
            format.contains("mp3", true) || format.contains("mpeg", true) -> "MP3"
            format.isNotBlank() -> format.uppercase().take(12)
            else -> magic.uppercase().ifBlank { ext.uppercase() }
        }
        val tier = if (lossless) classifyLossless(sr, bits) else classifyLossy(displayCodec, bitrate)
        RealAudioSpec(
            codec = displayCodec,
            extension = ext,
            bitrateKbps = bitrate,
            sampleRateHz = sr,
            bitDepth = if (lossless) bits else 0,
            channels = channels,
            durationMs = durMs,
            fileSizeBytes = file.length(),
            tier = tier,
            isLosslessContainer = lossless,
            metadataVerified = sr > 0 || bitrate > 0,
            nativeDecoderSupported = displayCodec !in setOf("DSD", "WAVPACK")
        )
    }.getOrNull()

    private fun parseWithMediaExtractor(file: File, ext: String, magic: String): RealAudioSpec? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(file.absolutePath)
            for (i in 0 until ex.trackCount) {
                val fmt = ex.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("audio/")) continue
                val sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
                val ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 0
                val durMs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) / 1000L else 0L
                val br = if (fmt.containsKey(MediaFormat.KEY_BIT_RATE)) fmt.getInteger(MediaFormat.KEY_BIT_RATE) / 1000
                else if (durMs > 0L) ((file.length() * 8L) / durMs).toInt() else 0
                val isAlac = mime.contains("alac", true)
                val isFlac = mime.contains("flac", true)
                val isRaw = mime.contains("raw", true)
                val lossless = isAlac || isFlac || isRaw
                val codec = when {
                    isAlac -> "ALAC"
                    isFlac -> "FLAC"
                    mime.contains("opus", true) -> "OPUS"
                    mime.contains("vorbis", true) -> "OGG"
                    mime.contains("mp4a", true) -> "AAC"
                    mime.contains("mpeg", true) -> "MP3"
                    else -> magic.uppercase().ifBlank { ext.uppercase() }
                }
                val bits = if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    when (fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                        android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                        android.media.AudioFormat.ENCODING_PCM_32BIT,
                        android.media.AudioFormat.ENCODING_PCM_FLOAT -> 32
                        else -> 16
                    }
                } else 0
                return RealAudioSpec(
                    codec = codec,
                    extension = ext,
                    bitrateKbps = br,
                    sampleRateHz = sr,
                    bitDepth = if (lossless) bits else 0,
                    channels = ch,
                    durationMs = durMs,
                    fileSizeBytes = file.length(),
                    tier = if (lossless) classifyLossless(sr, bits) else classifyLossy(codec, br),
                    isLosslessContainer = lossless,
                    metadataVerified = sr > 0 || br > 0,
                    nativeDecoderSupported = true
                )
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { ex.release() }
        }
    }

    private fun leShort(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun leInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun leLong(b: ByteArray, o: Int): Long {
        var r = 0L
        for (i in 0 until 8) r = r or ((b[o + i].toLong() and 0xFF) shl (8 * i))
        return r
    }

    private fun beShort(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun beInt(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)

    private fun parseIeeeExtended(b: ByteArray, o: Int): Double {
        val expon = ((b[o].toInt() and 0x7F) shl 8) or (b[o + 1].toInt() and 0xFF)
        var hiMant = 0L
        for (i in 0 until 4) hiMant = (hiMant shl 8) or (b[o + 2 + i].toLong() and 0xFF)
        if (expon == 0 && hiMant == 0L) return 0.0
        val e = expon - 16383 - 31
        return hiMant.toDouble() * 2.0.pow(e.toDouble())
    }
}
