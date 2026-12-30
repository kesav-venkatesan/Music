package com.applemusicoffline.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * Offline lyrics reader supporting:
 * 1. Sidecar .lrc synced lyrics next to the audio file
 * 2. Sidecar .txt plain lyrics next to the audio file
 * 3. Embedded ID3v2 USLT lyrics in MP3 files
 * 4. Embedded MP4 ©lyr atom in M4A/ALAC files
 * 5. Embedded Vorbis LYRICS / UNSYNCEDLYRICS in FLAC/OGG files
 */
object LyricsReader {

    private val lrcTimeRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]""")

    suspend fun loadLyrics(context: Context, song: Song): SongLyrics? = withContext(Dispatchers.IO) {
        // 0. Check previously downloaded offline lyrics cache (saved by OnlineLyricsDownloader)
        val cachedFile = OnlineLyricsDownloader.lyricsCacheFile(context, song.id)
        if (cachedFile.exists() && cachedFile.canRead()) {
            val content = runCatching { cachedFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!content.isNullOrBlank()) {
                parseLrcOrPlain(content, "Downloaded lyrics (Offline)")?.let { return@withContext it }
            }
        }

        val path = song.dataPath
        if (path.isNotBlank()) {
            val file = File(path)
            if (file.exists() && file.parentFile != null) {
                val baseName = file.nameWithoutExtension
                val lrcFile = File(file.parentFile, "$baseName.lrc")
                if (lrcFile.exists() && lrcFile.canRead()) {
                    val content = runCatching { lrcFile.readText(Charsets.UTF_8) }.getOrNull()
                    if (!content.isNullOrBlank()) {
                        parseLrcOrPlain(content, "Local .lrc file")?.let { return@withContext it }
                    }
                }
                val txtFile = File(file.parentFile, "$baseName.txt")
                if (txtFile.exists() && txtFile.canRead()) {
                    val content = runCatching { txtFile.readText(Charsets.UTF_8) }.getOrNull()
                    if (!content.isNullOrBlank()) {
                        parseLrcOrPlain(content, "Local .txt file")?.let { return@withContext it }
                    }
                }
                // Try embedded tags directly from file bytes
                val embedded = runCatching { readEmbeddedLyrics(file) }.getOrNull()
                if (!embedded.isNullOrBlank()) {
                    parseLrcOrPlain(embedded, "Embedded lyrics")?.let { return@withContext it }
                }
            }
        }
        // Fallback: try reading via ContentResolver temp stream header
        runCatching {
            context.contentResolver.openInputStream(song.uri)?.use { stream ->
                val maxBytes = 512 * 1024
                val buffer = ByteArray(maxBytes)
                var total = 0
                while (total < maxBytes) {
                    val read = stream.read(buffer, total, maxBytes - total)
                    if (read <= 0) break
                    total += read
                }
                val data = buffer.copyOf(total)
                val embedded = extractId3v2Lyrics(data) ?: extractVorbisLyrics(data)
                if (!embedded.isNullOrBlank()) {
                    return@withContext parseLrcOrPlain(embedded, "Embedded lyrics")
                }
            }
        }
        null
    }

    private fun parseLrcOrPlain(raw: String, sourceLabel: String): SongLyrics? {
        val lines = raw.lineSequence().map { it.trimEnd() }.toList()
        val parsedSynced = mutableListOf<LyricLine>()
        var hasTimestamp = false
        for (line in lines) {
            val matches = lrcTimeRegex.findAll(line).toList()
            if (matches.isNotEmpty()) {
                hasTimestamp = true
                val text = lrcTimeRegex.replace(line, "").trim()
                if (text.isEmpty()) continue
                for (m in matches) {
                    val min = m.groupValues[1].toLongOrNull() ?: 0L
                    val sec = m.groupValues[2].toLongOrNull() ?: 0L
                    val fracRaw = m.groupValues[3]
                    val ms = when (fracRaw.length) {
                        1 -> (fracRaw.toLongOrNull() ?: 0L) * 100
                        2 -> (fracRaw.toLongOrNull() ?: 0L) * 10
                        3 -> fracRaw.toLongOrNull() ?: 0L
                        else -> 0L
                    }
                    parsedSynced.add(LyricLine(min * 60_000L + sec * 1_000L + ms, text))
                }
            }
        }
        if (hasTimestamp && parsedSynced.isNotEmpty()) {
            return SongLyrics(
                isSynced = true,
                lines = parsedSynced.sortedBy { it.timeMs ?: 0L },
                sourceLabel = "$sourceLabel · Synced"
            )
        }
        val plain = lines
            .filter { !it.startsWith("[ar:") && !it.startsWith("[ti:") && !it.startsWith("[al:") }
            .map { LyricLine(null, it.trim()) }
            .dropWhile { it.text.isEmpty() }
            .dropLastWhile { it.text.isEmpty() }
        return if (plain.isNotEmpty()) {
            SongLyrics(isSynced = false, lines = plain, sourceLabel = sourceLabel)
        } else null
    }

    private fun readEmbeddedLyrics(file: File): String? {
        val lower = file.name.lowercase()
        val maxRead = minOf(file.length(), 1024L * 1024L).toInt()
        val header = ByteArray(maxRead)
        RandomAccessFile(file, "r").use { raf ->
            raf.readFully(header, 0, maxRead)
        }
        return when {
            lower.endsWith(".mp3") -> extractId3v2Lyrics(header)
            lower.endsWith(".flac") || lower.endsWith(".ogg") || lower.endsWith(".opus") -> extractVorbisLyrics(header)
            lower.endsWith(".m4a") || lower.endsWith(".mp4") -> extractMp4Lyrics(header)
            else -> extractId3v2Lyrics(header) ?: extractVorbisLyrics(header)
        }
    }

    private fun extractId3v2Lyrics(bytes: ByteArray): String? {
        if (bytes.size < 10) return null
        if (bytes[0] != 'I'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != '3'.code.toByte()) {
            return null
        }
        val version = bytes[3].toInt() and 0xFF
        val tagSize = syncSafeInt(bytes, 6)
        val end = minOf(bytes.size, 10 + tagSize)
        var pos = 10
        while (pos + 10 <= end) {
            val frameId = String(bytes, pos, 4, Charsets.ISO_8859_1)
            if (frameId[0] == '\u0000') break
            val frameSize = if (version == 4) {
                syncSafeInt(bytes, pos + 4)
            } else {
                bigEndianInt(bytes, pos + 4)
            }
            if (frameSize <= 0 || pos + 10 + frameSize > bytes.size) break
            if (frameId == "USLT") {
                val frameStart = pos + 10
                val encoding = bytes[frameStart].toInt() and 0xFF
                val charset = when (encoding) {
                    1 -> Charsets.UTF_16
                    2 -> Charsets.UTF_16BE
                    3 -> Charsets.UTF_8
                    else -> Charsets.ISO_8859_1
                }
                var textStart = frameStart + 4 // encoding + 3-byte lang
                val frameEnd = frameStart + frameSize
                // Skip null-terminated content descriptor
                if (encoding == 1 || encoding == 2) {
                    while (textStart + 1 < frameEnd &&
                        !(bytes[textStart] == 0.toByte() && bytes[textStart + 1] == 0.toByte())
                    ) {
                        textStart += 2
                    }
                    textStart += 2
                } else {
                    while (textStart < frameEnd && bytes[textStart] != 0.toByte()) textStart++
                    textStart += 1
                }
                if (textStart < frameEnd) {
                    return String(bytes, textStart, frameEnd - textStart, charset).trim('\u0000', ' ')
                }
            }
            pos += 10 + frameSize
        }
        return null
    }

    private fun extractVorbisLyrics(bytes: ByteArray): String? {
        val text = String(bytes, Charset.forName("UTF-8"))
        val keys = listOf("LYRICS=", "UNSYNCEDLYRICS=", "lyrics=", "unsyncedlyrics=")
        for (key in keys) {
            val idx = text.indexOf(key)
            if (idx >= 4) {
                val len = littleEndianInt(bytes, idx - 4)
                if (len in key.length..200_000 && idx + len <= bytes.size) {
                    return String(bytes, idx + key.length, len - key.length, Charsets.UTF_8).trim()
                }
            }
        }
        return null
    }

    private fun extractMp4Lyrics(bytes: ByteArray): String? {
        val marker = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())
        val idx = indexOf(bytes, marker)
        if (idx < 0 || idx + 20 >= bytes.size) return null
        val dataIdx = indexOf(bytes, "data".toByteArray(Charsets.ISO_8859_1), idx)
        if (dataIdx < 0 || dataIdx + 12 >= bytes.size) return null
        val atomSize = bigEndianInt(bytes, dataIdx - 4)
        val strStart = dataIdx + 12
        val strLen = atomSize - 16
        if (strLen in 1..200_000 && strStart + strLen <= bytes.size) {
            return String(bytes, strStart, strLen, Charsets.UTF_8).trim()
        }
        return null
    }

    private fun syncSafeInt(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)

    private fun bigEndianInt(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)

    private fun littleEndianInt(b: ByteArray, offset: Int): Int =
        (b[offset].toInt() and 0xFF) or
            ((b[offset + 1].toInt() and 0xFF) shl 8) or
            ((b[offset + 2].toInt() and 0xFF) shl 16) or
            ((b[offset + 3].toInt() and 0xFF) shl 24)

    private fun indexOf(haystack: ByteArray, needle: ByteArray, start: Int = 0): Int {
        outer@ for (i in start..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
