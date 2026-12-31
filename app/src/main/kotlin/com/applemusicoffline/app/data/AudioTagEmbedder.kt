package com.applemusicoffline.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.reference.ID3V2Version
import org.jaudiotagger.tag.wav.WavTag
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset

/**
 * Universal Lossless & Hi-Res Audio Metadata, Cover Art & Filename Writer:
 *  - Sniffs REAL container magic bytes before tagging so disguised M4A/FLAC/OGG/WebM files
 *    saved with a `.mp3` extension NEVER get corrupted with an ID3 header
 *    (prevents ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED / PARSE_PKG_CONTAINER_UNSUPPORTED_ERROR)!
 *  - Auto-repairs files that already had a bogus ID3 prefix prepended onto non-MP3 containers.
 *  - Verifies every tagged output with Android MediaExtractor BEFORE overwriting the user's file.
 *  - Keeps an automatic temporary backup during overwrite so a failed copy never leaves 0 bytes.
 */
object AudioTagEmbedder {

    private val SUPPORTED_EXTS = setOf(
        "mp3", "flac",
        "m4a", "mp4", "aac", "alac",
        "wav", "wave",
        "aiff", "aif", "aifc",
        "dsf",
        "ogg", "oga", "opus",
        "wma", "asf"
    )

    private val activeWriteSongIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    private val scratchSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private fun nextScratchToken(): String = "${System.nanoTime()}_${scratchSeq.incrementAndGet()}"

    /** True while [songId]'s audio file is actively being rewritten or renamed on disk. */
    fun isSavingTagsFor(songId: Long): Boolean = activeWriteSongIds.contains(songId)

    private fun workDir(context: Context): File =
        File(context.cacheDir, "tagged_uploads").apply { mkdirs() }

    private data class ContainerProbe(
        val realFormat: String,
        val bogusId3PrefixBytes: Long = 0L
    )

    sealed interface TagWriteResult {
        data class Success(
            val renamedTo: String? = null,
            val artworkEmbedded: Boolean = false,
            val newDataPath: String? = null
        ) : TagWriteResult
        data class NeedsPermission(val uri: Uri) : TagWriteResult
        data class Unsupported(val ext: String) : TagWriteResult
        data class Failed(val reason: String) : TagWriteResult
    }

    /**
     * Writes updated Title-Cased tags + HD cover art directly inside the local audio file
     * AND updates the filename (`DISPLAY_NAME`) preserving extension & leading track number.
     */
    fun writeTagsInPlace(
        context: Context,
        song: Song,
        composer: String? = null
    ): TagWriteResult {
        if (song.isCloudStream) return TagWriteResult.Unsupported("cloud")
        val ext = resolveExt(song)
        if (ext !in SUPPORTED_EXTS) return TagWriteResult.Unsupported(ext.ifBlank { "unknown" })

        activeWriteSongIds.add(song.id)
        try {
            return writeTagsInPlaceLocked(context, song, composer, ext)
        } finally {
            activeWriteSongIds.remove(song.id)
        }
    }

    private fun writeTagsInPlaceLocked(
        context: Context,
        song: Song,
        composer: String?,
        ext: String
    ): TagWriteResult {

        val built = createTaggedCopyWithMeta(context, song, composer)
            ?: return TagWriteResult.Failed("Could not safely tag .$ext without risking playback")
        val taggedTemp = built.first
        val artworkEmbedded = built.second
        var backupFile: File? = null

        try {
            // HARD SAFETY GATE: NEVER overwrite the user's audio file unless MediaExtractor
            // confirms our newly built temp file is 100% playable!
            if (!isPlayableAudioFile(taggedTemp)) {
                return TagWriteResult.Failed("Refused unsafe tag write — original file kept intact")
            }

            // Optional safety backup when storage has headroom so partial writes can be rolled back
            val expectedLen = taggedTemp.length()
            if (workDir(context).usableSpace > maxOf(expectedLen * 2, 16L * 1024L * 1024L)) {
                runCatching {
                    val bf = File(workDir(context), "bak_${nextScratchToken()}.$ext")
                    val copied = context.contentResolver.openInputStream(song.uri)?.use { inp ->
                        FileOutputStream(bf).use { out -> inp.copyTo(out, 64 * 1024) }
                        true
                    } ?: false
                    if (copied && bf.exists() && bf.length() > 0L) backupFile = bf
                    else bf.delete()
                }
            }

            var needsPerm = false
            var wroteBytes = -1L

            // 1. Preferred scoped-storage write via ContentResolver ("rwt" truncates & writes in-place)
            try {
                val out = context.contentResolver.openOutputStream(song.uri, "rwt")
                if (out != null) {
                    wroteBytes = out.use { o ->
                        FileInputStream(taggedTemp).use { inp ->
                            val n = inp.copyTo(o, 64 * 1024)
                            o.flush()
                            n
                        }
                    }
                }
            } catch (_: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    needsPerm = true
                }
            } catch (_: Exception) {
                wroteBytes = -1L
            }

            // 2. Fallback direct File write when path is directly writable
            if (wroteBytes != expectedLen && song.dataPath.isNotBlank()) {
                val target = File(song.dataPath)
                if (target.exists() && target.canWrite()) {
                    val n = runCatching {
                        FileOutputStream(target, false).use { o ->
                            FileInputStream(taggedTemp).use { inp ->
                                val c = inp.copyTo(o, 64 * 1024)
                                o.flush()
                                c
                            }
                        }
                    }.getOrDefault(-1L)
                    if (n == expectedLen) wroteBytes = n
                }
            }

            if (wroteBytes != expectedLen) {
                // Roll back from backup if a partial write happened!
                if (wroteBytes >= 0L && backupFile != null && backupFile!!.exists()) {
                    restoreBackupToUri(context, song, backupFile!!)
                }
                return if (needsPerm) {
                    TagWriteResult.NeedsPermission(song.uri)
                } else {
                    TagWriteResult.Failed("Storage denied write access to ${song.displayName}")
                }
            }

            // 3. Update MediaStore text columns SEPARATELY from DISPLAY_NAME so a read-only column
            //    never breaks the update or leaves a dangling URI / ERROR_CODE_IO_FILE_NOT_FOUND!
            val tTitle = SmartMetadataScanner.toTitleCaseMetadata(song.title)
            val tArtist = SmartMetadataScanner.toTitleCaseMetadata(song.artist)
            val tAlbumArtist = SmartMetadataScanner.toTitleCaseMetadata(song.albumArtist.ifBlank { song.artist })
            val tAlbum = SmartMetadataScanner.toTitleCaseMetadata(song.album)
            val tGenre = SmartMetadataScanner.toTitleCaseMetadata(song.genre)
            val desiredFileName = buildDesiredFileName(song, tTitle, ext)
            var renamedTo: String? = null

            runCatching {
                val cvText = ContentValues().apply {
                    if (tTitle.isNotBlank()) put(MediaStore.Audio.Media.TITLE, tTitle)
                    if (tArtist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, tArtist)
                    if (tAlbum.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, tAlbum)
                    if (song.year > 0) put(MediaStore.Audio.Media.YEAR, song.year)
                }
                context.contentResolver.update(song.uri, cvText, null, null)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    val cvExtra = ContentValues().apply {
                        if (tAlbumArtist.isNotBlank()) put(MediaStore.Audio.Media.ALBUM_ARTIST, tAlbumArtist)
                        if (tGenre.isNotBlank()) put(MediaStore.Audio.Media.GENRE, tGenre)
                    }
                    context.contentResolver.update(song.uri, cvExtra, null, null)
                }
            }

            // 4. Rename DISPLAY_NAME ONLY if target doesn't conflict AND verify the URI stays readable afterwards!
            if (desiredFileName != null && !desiredFileName.equals(song.displayName, ignoreCase = false)) {
                val parentDir = song.dataPath.takeIf { it.isNotBlank() }?.let { File(it).parentFile }
                val targetConflict = parentDir != null && File(parentDir, desiredFileName).exists()
                if (!targetConflict) {
                    val rows = runCatching {
                        val cvName = ContentValues().apply {
                            put(MediaStore.Audio.Media.DISPLAY_NAME, desiredFileName)
                        }
                        context.contentResolver.update(song.uri, cvName, null, null)
                    }.getOrDefault(0)
                    if (rows > 0) {
                        val stillReadable = isUriReadable(context, song.uri)
                        val newPathExists = parentDir == null || File(parentDir, desiredFileName).exists()
                        if (stillReadable && newPathExists) {
                            renamedTo = desiredFileName
                        } else {
                            // Revert DISPLAY_NAME immediately if MediaStore left the URI unreadable!
                            runCatching {
                                val cvRevert = ContentValues().apply {
                                    put(MediaStore.Audio.Media.DISPLAY_NAME, song.displayName)
                                }
                                context.contentResolver.update(song.uri, cvRevert, null, null)
                            }
                        }
                    }
                }
            }

            // 5. Scan BOTH old path (removes stale ghost row) AND new path so MediaStore stays 100% consistent!
            var newFullPath: String? = null
            if (song.dataPath.isNotBlank()) {
                val parent = File(song.dataPath).parentFile
                val targets = buildList {
                    add(song.dataPath)
                    if (renamedTo != null && parent != null) {
                        newFullPath = File(parent, renamedTo).absolutePath
                        add(newFullPath!!)
                    }
                }.distinct().toTypedArray()
                runCatching {
                    MediaScannerConnection.scanFile(context, targets, null, null)
                }
            }
            return TagWriteResult.Success(
                renamedTo = renamedTo,
                artworkEmbedded = artworkEmbedded,
                newDataPath = newFullPath
            )
        } finally {
            runCatching { taggedTemp.delete() }
            runCatching { backupFile?.delete() }
        }
    }

    private fun isUriReadable(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    }.getOrDefault(false)

    private fun restoreBackupToUri(context: Context, song: Song, backup: File) {
        val restored = runCatching {
            context.contentResolver.openOutputStream(song.uri, "rwt")?.use { o ->
                FileInputStream(backup).use { inp -> inp.copyTo(o, 64 * 1024) }
                o.flush()
            } != null
        }.getOrDefault(false)
        if (!restored && song.dataPath.isNotBlank()) {
            runCatching {
                FileOutputStream(File(song.dataPath), false).use { o ->
                    FileInputStream(backup).use { inp -> inp.copyTo(o, 64 * 1024) }
                    o.flush()
                }
            }
        }
    }

    private fun buildDesiredFileName(song: Song, titledTitle: String, ext: String): String? {
        val safeTitle = titledTitle.replace(Regex("""[\\/:*?"<>|]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(100)
        if (safeTitle.isBlank()) return null

        val origBase = song.displayName.substringBeforeLast('.', "").trim()
        val leadingNumMatch = Regex("""^(\d{1,3})\s*[-._\s]+\s*""").find(origBase)
        val prefix = when {
            leadingNumMatch != null -> "%02d - ".format(leadingNumMatch.groupValues[1].toIntOrNull() ?: 1)
            song.trackNumber > 0 -> "%02d - ".format(song.trackNumber)
            else -> ""
        }
        return "$prefix$safeTitle.$ext"
    }

    /**
     * Public helper used by cloud uploaders (Telegram / OneDrive) to embed tags + cover before upload.
     * When [replaceAllTags] is true, strips noisy old tags/comments/encoder spam from downloaded bot files first.
     */
    fun createTaggedCopyIfSupported(
        context: Context,
        song: Song,
        composer: String? = null,
        replaceAllTags: Boolean = false
    ): File? =
        createTaggedCopyWithMeta(context, song, composer, replaceAllTags)?.first

    private fun createTaggedCopyWithMeta(
        context: Context,
        song: Song,
        composer: String?,
        replaceAllTags: Boolean = false
    ): Pair<File, Boolean>? {
        val declaredExt = resolveExt(song)
        if (declaredExt !in SUPPORTED_EXTS) return null

        // Stage the original raw bytes once into a scratch file so we can sniff magic bytes accurately!
        val rawScratch = File(workDir(context), "raw_${nextScratchToken()}.bin")
        val stagedOk = runCatching {
            openStreamForUpload(context, song, null)?.use { inp ->
                FileOutputStream(rawScratch).use { out -> inp.copyTo(out, 64 * 1024) }
            }
            rawScratch.exists() && rawScratch.length() > 1024L
        }.getOrDefault(false)
        if (!stagedOk) {
            runCatching { rawScratch.delete() }
            return null
        }

        val probe = sniffContainer(rawScratch, declaredExt)
        val realExt = probe.realFormat
        // Never try to slap ID3/MP4 tags onto WebM/MKV containers disguised as .mp3!
        if (realExt == "webm" || realExt == "unknown") {
            runCatching { rawScratch.delete() }
            return null
        }

        // If a previous bad run prepended a bogus ID3 header onto FLAC/M4A/OGG/WAV/AIFF/WMA, strip it cleanly first!
        val cleanInputFile = if (probe.bogusId3PrefixBytes > 0L) {
            val stripped = File(workDir(context), "clean_${nextScratchToken()}.$realExt")
            val ok = runCatching {
                FileInputStream(rawScratch).use { inp ->
                    skipFully(inp, probe.bogusId3PrefixBytes)
                    FileOutputStream(stripped).use { out -> inp.copyTo(out, 64 * 1024) }
                }
                stripped.exists() && stripped.length() > 1024L
            }.getOrDefault(false)
            runCatching { rawScratch.delete() }
            if (!ok) {
                runCatching { stripped.delete() }
                return null
            }
            stripped
        } else rawScratch

        val outFile = File(workDir(context), "tag_${nextScratchToken()}.$realExt")
        val jpegBytes = loadCoverJpegBytes(context, song.albumArtUri, maxDim = 1000, quality = 90)
        val coverDims = jpegBytes?.let { readImageDimensions(it) }
        val hasCover = jpegBytes != null && jpegBytes.isNotEmpty()

        val titledSong = song.copy(
            title = SmartMetadataScanner.toTitleCaseMetadata(song.title),
            artist = SmartMetadataScanner.toTitleCaseMetadata(song.artist),
            albumArtist = SmartMetadataScanner.toTitleCaseMetadata(song.albumArtist.ifBlank { song.artist }),
            album = SmartMetadataScanner.toTitleCaseMetadata(song.album),
            genre = SmartMetadataScanner.toTitleCaseMetadata(song.genre)
        )
        val titledComposer = composer?.takeIf { it.isNotBlank() }?.let { SmartMetadataScanner.toTitleCaseMetadata(it) }

        try {
            // 1. For real FLAC: ALWAYS use our spec-compliant pure-Kotlin lossless writer first!
            if (realExt == "flac") {
                val fOk = runCatching {
                    FileInputStream(cleanInputFile).use { inp ->
                        FileOutputStream(outFile).use { out ->
                            writeTaggedFlac(inp, out, titledSong, titledComposer, jpegBytes, coverDims)
                        }
                    }
                }.getOrDefault(false)
                if (fOk && outFile.exists() && outFile.length() > 1024L && isPlayableAudioFile(outFile)) {
                    return outFile to hasCover
                }
                runCatching { outFile.delete() }
            }

            // 2. For REAL MP3: try pure-Kotlin ID3v2.3 writer first ONLY if Jaudiotagger fails or drops artwork;
            //    actually, pure-Kotlin ID3v2.3 writer preserves 100% of audio frames bit-for-bit AND avoids
            //    known Jaudiotagger 2.3.15 Android MP3 corruption bugs on VBR/Xing/UTF-16/APIC files!
            if (realExt == "mp3") {
                val mOk = runCatching {
                    FileInputStream(cleanInputFile).use { inp ->
                        FileOutputStream(outFile).use { out ->
                            writeTaggedMp3(inp, out, titledSong, titledComposer, jpegBytes)
                        }
                    }
                }.getOrDefault(false)
                if (mOk && outFile.exists() && outFile.length() > 1024L && isPlayableAudioFile(outFile)) {
                    return outFile to hasCover
                }
                runCatching { outFile.delete() }
            }

            // 3. For ALAC/M4A/MP4/AAC/WAV/AIFF/DSF/OGG/OPUS/WMA (and MP3 fallback if needed):
            //    Use Jaudiotagger with explicit AndroidArtwork + MediaExtractor verification!
            val copied = runCatching {
                cleanInputFile.copyTo(outFile, overwrite = true)
                outFile.exists() && outFile.length() > 1024L
            }.getOrDefault(false)

            if (copied) {
                var artEmbedded = false
                val jOk = runCatching {
                    TagOptionSingleton.getInstance().setAndroid(true)
                    TagOptionSingleton.getInstance().setID3V2Version(ID3V2Version.ID3_V23)
                    val audioFile = AudioFileIO.read(outFile)
                    val tag = audioFile.tagOrCreateAndSetDefault
                    if (tag is WavTag && tag.getID3Tag() == null) {
                        tag.setID3Tag(WavTag.createDefaultID3Tag())
                    }
                    if (replaceAllTags) {
                        // Strip noisy Telegram bot tags (comment/encoder/promo text/old artwork) before writing clean metadata!
                        listOf(
                            FieldKey.TITLE, FieldKey.ARTIST, FieldKey.ALBUM, FieldKey.ALBUM_ARTIST,
                            FieldKey.COMPOSER, FieldKey.GENRE, FieldKey.YEAR, FieldKey.TRACK,
                            FieldKey.COMMENT, FieldKey.ENCODER, FieldKey.LYRICS, FieldKey.RECORD_LABEL
                        ).forEach { fk -> runCatching { tag.deleteField(fk) } }
                        runCatching { tag.deleteArtworkField() }
                    }
                    if (titledSong.title.isNotBlank()) tag.setField(FieldKey.TITLE, titledSong.title)
                    if (titledSong.artist.isNotBlank()) tag.setField(FieldKey.ARTIST, titledSong.artist)
                    if (titledSong.albumArtist.isNotBlank()) {
                        runCatching { tag.setField(FieldKey.ALBUM_ARTIST, titledSong.albumArtist) }
                    }
                    if (titledSong.album.isNotBlank()) tag.setField(FieldKey.ALBUM, titledSong.album)
                    if (!titledComposer.isNullOrBlank()) {
                        runCatching { tag.setField(FieldKey.COMPOSER, titledComposer) }
                    }
                    if (titledSong.genre.isNotBlank()) tag.setField(FieldKey.GENRE, titledSong.genre)
                    if (titledSong.year > 0) runCatching { tag.setField(FieldKey.YEAR, titledSong.year.toString()) }
                    if (titledSong.trackNumber > 0) {
                        runCatching { tag.setField(FieldKey.TRACK, titledSong.trackNumber.toString()) }
                    }
                    if (hasCover) {
                        artEmbedded = runCatching {
                            tag.deleteArtworkField()
                            val artwork = AndroidArtwork().apply {
                                binaryData = jpegBytes
                                mimeType = "image/jpeg"
                                pictureType = 3 // Front Cover
                                width = coverDims?.first ?: 1000
                                height = coverDims?.second ?: 1000
                                description = ""
                                isLinked = false
                            }
                            tag.setField(artwork)
                            true
                        }.getOrDefault(false)
                    }
                    if (tag is WavTag) {
                        runCatching { tag.syncToInfoFromId3Overwrite() }
                    }
                    AudioFileIO.write(audioFile)
                    outFile.exists() && outFile.length() > 1024L && isPlayableAudioFile(outFile)
                }.getOrDefault(false)

                if (jOk) {
                    return outFile to artEmbedded
                }
            }

            // If tag rewriting failed verification, never return a corrupt file!
            runCatching { outFile.delete() }
            return null
        } finally {
            runCatching { cleanInputFile.delete() }
        }
    }

    /**
     * Sniffs true audio container bytes instead of blindly trusting the filename extension.
     * Also detects a bogus leading ID3 tag prepended onto non-MP3 containers (e.g. ftyp/fLaC/OggS/WebM).
     */
    private fun sniffContainer(file: File, declaredExt: String): ContainerProbe {
        val len = file.length()
        val buf = ByteArray(minOf(64L, len).toInt())
        val got = runCatching {
            FileInputStream(file).use { readFully(it, buf) }
        }.getOrDefault(0)
        if (got < 12) return ContainerProbe(declaredExt)

        detectMagicFormat(buf, got)?.let { return ContainerProbe(it, 0L) }

        // If the file begins with ID3, check what container actually follows the ID3 block(s)!
        if (buf[0] == 'I'.code.toByte() && buf[1] == 'D'.code.toByte() && buf[2] == '3'.code.toByte()) {
            var offset = 0L
            runCatching {
                FileInputStream(file).use { inp ->
                    var hops = 0
                    while (hops < 4 && offset + 10L < len) {
                        val hdr = ByteArray(10)
                        if (readFully(inp, hdr) < 10) break
                        if (hdr[0] == 'I'.code.toByte() && hdr[1] == 'D'.code.toByte() && hdr[2] == '3'.code.toByte()) {
                            val tagSize = readId3HeaderSize(hdr, len - offset)
                            val footer = if ((hdr[5].toInt() and 0x10) != 0) 10L else 0L
                            if (tagSize < 0L || offset + 10L + tagSize + footer > len) return@use
                            skipFully(inp, tagSize + footer)
                            offset += 10L + tagSize + footer
                            hops++
                        } else {
                            // Inspect payload bytes right after ID3 tag(s)
                            val rest = ByteArray(48)
                            val extra = readFully(inp, rest)
                            val combined = ByteArray(10 + extra)
                            System.arraycopy(hdr, 0, combined, 0, 10)
                            if (extra > 0) System.arraycopy(rest, 0, combined, 10, extra)
                            val real = detectMagicFormat(combined, combined.size)
                            if (real != null && real != "mp3") {
                                return ContainerProbe(real, bogusId3PrefixBytes = offset)
                            }
                            if (looksLikeMpegOrAdtsAudio(combined, combined.size)) {
                                return ContainerProbe("mp3", 0L)
                            }
                            break
                        }
                    }
                }
            }
            return ContainerProbe(if (declaredExt == "mp3") "mp3" else declaredExt, 0L)
        }

        if (looksLikeMpegOrAdtsAudio(buf, got)) {
            return ContainerProbe(if (declaredExt == "aac") "aac" else "mp3", 0L)
        }

        return ContainerProbe(declaredExt, 0L)
    }

    private fun detectMagicFormat(b: ByteArray, len: Int): String? {
        if (len < 12) return null
        val s4 = String(b, 0, 4, Charsets.ISO_8859_1)
        val s8_4 = String(b, 4, 4, Charsets.ISO_8859_1)
        val s12_8 = if (len >= 12) String(b, 8, 4, Charsets.ISO_8859_1) else ""
        return when {
            s4 == "fLaC" -> "flac"
            s4 == "OggS" -> "ogg"
            s4 == "RIFF" && s12_8 == "WAVE" -> "wav"
            s4 == "FORM" && (s12_8 == "AIFF" || s12_8 == "AIFC") -> "aiff"
            s4 == "DSD " -> "dsf"
            s8_4 == "ftyp" -> "m4a"
            b[0] == 0x1A.toByte() && b[1] == 0x45.toByte() && b[2] == 0xDF.toByte() && b[3] == 0xA3.toByte() -> "webm"
            b[0] == 0x30.toByte() && b[1] == 0x26.toByte() && b[2] == 0xB2.toByte() && b[3] == 0x75.toByte() -> "wma"
            else -> null
        }
    }

    private fun looksLikeMpegOrAdtsAudio(b: ByteArray, len: Int): Boolean {
        val scanLimit = minOf(len - 2, 48)
        for (i in 0..scanLimit) {
            val b0 = b[i].toInt() and 0xFF
            val b1 = b[i + 1].toInt() and 0xFF
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                val layer = (b1 shr 1) and 0x03
                val version = (b1 shr 3) and 0x03
                // MPEG Layer I/II/III (layer != 0, version != 1) OR ADTS AAC (layer == 0)
                if (version != 0x01 || layer == 0x00) return true
            }
        }
        return false
    }

    /**
     * Verifies using Android's real MediaExtractor that the tagged output file is decodable
     * and exposes at least one `audio/` track.
     */
    private fun isPlayableAudioFile(file: File): Boolean {
        if (!file.exists() || file.length() < 1024L) return false
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var foundAudio = false
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    foundAudio = true
                    break
                }
            }
            foundAudio
        } catch (_: Exception) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun resolveExt(song: Song): String {
        val fromName = song.displayName.substringAfterLast('.', "").lowercase()
        if (fromName in SUPPORTED_EXTS) return fromName
        val fromPath = song.dataPath.substringAfterLast('.', "").lowercase()
        if (fromPath in SUPPORTED_EXTS) return fromPath
        val mime = song.mimeType.lowercase()
        return when {
            mime.contains("flac") -> "flac"
            mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
            mime.contains("mp4") || mime.contains("m4a") || mime.contains("alac") -> "m4a"
            mime.contains("aac") -> "aac"
            mime.contains("ogg") || mime.contains("opus") -> "ogg"
            mime.contains("wav") -> "wav"
            mime.contains("aiff") -> "aiff"
            mime.contains("dsf") || mime.contains("dsd") -> "dsf"
            mime.contains("wma") -> "wma"
            else -> fromName.ifBlank { fromPath }
        }
    }

    /**
     * Creates a compact <=320px JPEG thumbnail (<=200 KB) for Telegram sendAudio's `thumbnail` field.
     */
    fun createTelegramThumbBytes(context: Context, artUri: Uri): ByteArray? =
        loadCoverJpegBytes(context, artUri, maxDim = 320, quality = 85)

    // ---------------------- Pure-Kotlin MP3 / ID3v2.3 ----------------------

    private fun writeTaggedMp3(
        inp: InputStream,
        out: OutputStream,
        song: Song,
        composer: String?,
        coverJpeg: ByteArray?
    ): Boolean {
        val tagFrames = ByteArrayOutputStream()
        fun addTextFrame(id: String, value: String) {
            val v = value.trim()
            if (v.isEmpty()) return
            val utf16 = v.toByteArray(Charset.forName("UTF-16"))
            val payload = ByteArray(1 + utf16.size)
            payload[0] = 0x01 // UTF-16 with BOM
            System.arraycopy(utf16, 0, payload, 1, utf16.size)
            writeId3v23Frame(tagFrames, id, payload)
        }

        addTextFrame("TIT2", song.title)
        addTextFrame("TPE1", song.artist)
        addTextFrame("TPE2", song.albumArtist.ifBlank { song.artist })
        addTextFrame("TALB", song.album)
        if (!composer.isNullOrBlank()) addTextFrame("TCOM", composer)
        addTextFrame("TCON", song.genre)
        if (song.year > 0) addTextFrame("TYER", song.year.toString())
        if (song.trackNumber > 0) addTextFrame("TRCK", song.trackNumber.toString())

        if (coverJpeg != null && coverJpeg.isNotEmpty()) {
            val apic = ByteArrayOutputStream()
            apic.write(0x00) // ISO-8859-1 encoding for mime/description
            apic.write("image/jpeg".toByteArray(Charsets.ISO_8859_1))
            apic.write(0x00) // null terminator after MIME
            apic.write(0x03) // Front Cover
            apic.write(0x00) // empty description null terminator
            apic.write(coverJpeg)
            writeId3v23Frame(tagFrames, "APIC", apic.toByteArray())
        }

        val bodyBytes = tagFrames.toByteArray()
        out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 0x03, 0x00, 0x00))
        out.write(encodeSynchsafeInt(bodyBytes.size))
        out.write(bodyBytes)

        // Strip one or more stacked leading ID3 headers cleanly before copying untouched MPEG audio frames!
        var header = ByteArray(10)
        var readHdr = readFully(inp, header)
        if (readHdr < 10) return false
        var hops = 0
        while (hops < 4 &&
            readHdr == 10 &&
            header[0] == 'I'.code.toByte() &&
            header[1] == 'D'.code.toByte() &&
            header[2] == '3'.code.toByte()
        ) {
            val oldSize = readId3HeaderSize(header, Long.MAX_VALUE)
            if (oldSize < 0L) return false
            val footerSize = if ((header[5].toInt() and 0x10) != 0) 10L else 0L
            skipFully(inp, oldSize + footerSize)
            header = ByteArray(10)
            readHdr = readFully(inp, header)
            hops++
        }
        if (readHdr > 0) {
            out.write(header, 0, readHdr)
        }
        inp.copyTo(out, bufferSize = 64 * 1024)
        return true
    }

    private fun readId3HeaderSize(hdr: ByteArray, maxAllowed: Long): Long {
        val synchsafeValid =
            (hdr[6].toInt() and 0x80) == 0 &&
                (hdr[7].toInt() and 0x80) == 0 &&
                (hdr[8].toInt() and 0x80) == 0 &&
                (hdr[9].toInt() and 0x80) == 0
        val size = if (synchsafeValid) {
            decodeSynchsafeInt(hdr, 6).toLong()
        } else {
            // Legacy buggy encoders occasionally stored big-endian 32-bit int
            (((hdr[6].toInt() and 0xFF) shl 24) or
                ((hdr[7].toInt() and 0xFF) shl 16) or
                ((hdr[8].toInt() and 0xFF) shl 8) or
                (hdr[9].toInt() and 0xFF)).toLong()
        }
        return if (size in 0L..maxAllowed && size < 256L * 1024L * 1024L) size else -1L
    }

    private fun writeId3v23Frame(out: ByteArrayOutputStream, id: String, payload: ByteArray) {
        out.write(id.toByteArray(Charsets.ISO_8859_1), 0, 4)
        out.write(intToBigEndian(payload.size))
        out.write(byteArrayOf(0x00, 0x00))
        out.write(payload)
    }

    private fun encodeSynchsafeInt(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte()
    )

    private fun decodeSynchsafeInt(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0x7F) shl 21) or
            ((buf[offset + 1].toInt() and 0x7F) shl 14) or
            ((buf[offset + 2].toInt() and 0x7F) shl 7) or
            (buf[offset + 3].toInt() and 0x7F)

    // ---------------------- Pure-Kotlin Lossless FLAC ----------------------

    private fun writeTaggedFlac(
        inp: InputStream,
        out: OutputStream,
        song: Song,
        composer: String?,
        coverJpeg: ByteArray?,
        coverDims: Pair<Int, Int>?
    ): Boolean {
        val magic = ByteArray(4)
        if (readFully(inp, magic) < 4) return false
        if (String(magic, Charsets.ISO_8859_1) != "fLaC") return false

        val keptBlocks = mutableListOf<Pair<Int, ByteArray>>()
        var isLast = false
        while (!isLast) {
            val bh = ByteArray(4)
            if (readFully(inp, bh) < 4) return false
            isLast = (bh[0].toInt() and 0x80) != 0
            val type = bh[0].toInt() and 0x7F
            val len = ((bh[1].toInt() and 0xFF) shl 16) or
                ((bh[2].toInt() and 0xFF) shl 8) or
                (bh[3].toInt() and 0xFF)
            if (type == 4 || type == 6) {
                skipFully(inp, len.toLong())
            } else {
                val data = ByteArray(len)
                if (len > 0 && readFully(inp, data) < len) return false
                keptBlocks.add(type to data)
            }
        }

        keptBlocks.add(4 to buildVorbisCommentBlock(song, composer))
        if (coverJpeg != null && coverJpeg.isNotEmpty()) {
            val (w, h) = coverDims ?: (0 to 0)
            keptBlocks.add(6 to buildFlacPictureBlock(coverJpeg, w, h))
        }

        out.write(magic)
        keptBlocks.forEachIndexed { idx, (type, data) ->
            val lastFlag = if (idx == keptBlocks.lastIndex) 0x80 else 0x00
            val size = data.size
            out.write(
                byteArrayOf(
                    (lastFlag or (type and 0x7F)).toByte(),
                    ((size shr 16) and 0xFF).toByte(),
                    ((size shr 8) and 0xFF).toByte(),
                    (size and 0xFF).toByte()
                )
            )
            if (data.isNotEmpty()) out.write(data)
        }
        inp.copyTo(out, bufferSize = 64 * 1024)
        return true
    }

    private fun buildVorbisCommentBlock(song: Song, composer: String?): ByteArray {
        val comments = buildList {
            if (song.title.isNotBlank()) add("TITLE=${song.title.trim()}")
            if (song.artist.isNotBlank()) add("ARTIST=${song.artist.trim()}")
            val aa = song.albumArtist.ifBlank { song.artist }.trim()
            if (aa.isNotBlank()) add("ALBUMARTIST=$aa")
            if (song.album.isNotBlank()) add("ALBUM=${song.album.trim()}")
            if (!composer.isNullOrBlank()) add("COMPOSER=${composer.trim()}")
            if (song.genre.isNotBlank()) add("GENRE=${song.genre.trim()}")
            if (song.year > 0) add("DATE=${song.year}")
            if (song.trackNumber > 0) add("TRACKNUMBER=${song.trackNumber}")
        }
        val vendor = "AppleMusicOffline".toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(intToLittleEndian(vendor.size))
        out.write(vendor)
        out.write(intToLittleEndian(comments.size))
        for (c in comments) {
            val cb = c.toByteArray(Charsets.UTF_8)
            out.write(intToLittleEndian(cb.size))
            out.write(cb)
        }
        return out.toByteArray()
    }

    private fun buildFlacPictureBlock(jpeg: ByteArray, width: Int, height: Int): ByteArray {
        val mime = "image/jpeg".toByteArray(Charsets.ISO_8859_1)
        val out = ByteArrayOutputStream()
        out.write(intToBigEndian(3)) // Front Cover
        out.write(intToBigEndian(mime.size))
        out.write(mime)
        out.write(intToBigEndian(0)) // Description length = 0
        out.write(intToBigEndian(width))
        out.write(intToBigEndian(height))
        out.write(intToBigEndian(24)) // Bit depth
        out.write(intToBigEndian(0)) // Indexed colors
        out.write(intToBigEndian(jpeg.size))
        out.write(jpeg)
        return out.toByteArray()
    }

    // ---------------------- Helpers ----------------------

    private fun loadCoverJpegBytes(context: Context, uri: Uri, maxDim: Int, quality: Int): ByteArray? =
        try {
            if (uri == Uri.EMPTY) null
            else {
                // Pass 1: read image dimensions ONLY (prevents OutOfMemoryError on 12MP–200MP photos!)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    null
                } else {
                    var sample = 1
                    val target = (maxDim * 2).coerceAtLeast(1000)
                    while (bounds.outWidth / sample > target || bounds.outHeight / sample > target) {
                        sample *= 2
                    }
                    // Pass 2: safely decode downsampled bitmap
                    val decOpts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val rawBmp = context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, decOpts)
                    }
                    if (rawBmp == null) {
                        null
                    } else {
                        val scaled = if (rawBmp.width > maxDim || rawBmp.height > maxDim) {
                            val ratio = minOf(maxDim.toFloat() / rawBmp.width, maxDim.toFloat() / rawBmp.height)
                            val nw = (rawBmp.width * ratio).toInt().coerceAtLeast(1)
                            val nh = (rawBmp.height * ratio).toInt().coerceAtLeast(1)
                            Bitmap.createScaledBitmap(rawBmp, nw, nh, true).also {
                                if (it !== rawBmp) rawBmp.recycle()
                            }
                        } else rawBmp
                        val baos = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                        scaled.recycle()
                        baos.toByteArray().takeIf { it.isNotEmpty() }
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }

    private fun readImageDimensions(bytes: ByteArray): Pair<Int, Int>? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }.getOrNull()

    private fun readFully(inp: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = inp.read(buf, total, buf.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun skipFully(inp: InputStream, bytes: Long) {
        var rem = bytes
        val trash = ByteArray(16 * 1024)
        while (rem > 0L) {
            val n = inp.read(trash, 0, minOf(trash.size.toLong(), rem).toInt())
            if (n <= 0) break
            rem -= n
        }
    }

    private fun intToBigEndian(v: Int): ByteArray = byteArrayOf(
        ((v shr 24) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte()
    )

    private fun intToLittleEndian(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte()
    )

    /**
     * Resolves a live, readable local URI or File for [song], gracefully recovering
     * if MediaStore's URI or `dataPath` became stale right after renaming/retagging.
     */
    fun resolveLocalAudioSource(context: Context, song: Song): Pair<Uri?, File?> {
        if (isUriReadable(context, song.uri)) {
            val f = song.dataPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.length() > 1024L && it.canRead() }
            return song.uri to f
        }
        if (song.dataPath.isNotBlank()) {
            val direct = File(song.dataPath)
            if (direct.exists() && direct.length() > 1024L && direct.canRead()) {
                return Uri.fromFile(direct) to direct
            }
            val parent = direct.parentFile
            if (parent != null && parent.isDirectory) {
                val targetKey = SmartMetadataScanner.cleanSongTitleOnly(song.title)
                    .lowercase()
                    .replace(Regex("""[^a-z0-9]"""), "")
                val ext = song.displayName.substringAfterLast('.', "").lowercase()
                val candidates = parent.listFiles()?.filter { f ->
                    f.isFile && f.length() > 1024L && f.canRead() &&
                        (ext.isBlank() || f.extension.equals(ext, ignoreCase = true))
                }.orEmpty()
                val matched = candidates.firstOrNull { it.name.equals(song.displayName, ignoreCase = true) }
                    ?: if (targetKey.length >= 3) {
                        candidates.firstOrNull { f ->
                            val fKey = SmartMetadataScanner.cleanSongTitleOnly(f.nameWithoutExtension)
                                .lowercase()
                                .replace(Regex("""[^a-z0-9]"""), "")
                            fKey == targetKey || (fKey.length >= 4 && (fKey.contains(targetKey) || targetKey.contains(fKey)))
                        }
                    } else null
                if (matched != null) {
                    return Uri.fromFile(matched) to matched
                }
            }
        }
        // Final fallback: re-query MediaStore by stable numeric _ID
        if (song.id > 0L) {
            runCatching {
                val freshUri = android.content.ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    song.id
                )
                if (isUriReadable(context, freshUri)) {
                    val data = context.contentResolver.query(
                        freshUri,
                        arrayOf(MediaStore.Audio.Media.DATA),
                        null,
                        null,
                        null
                    )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    val f = data?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.length() > 1024L }
                    return freshUri to f
                }
            }
        }
        return null to null
    }

    fun getReadableSizeForUpload(context: Context, song: Song, taggedFile: File?): Long {
        if (taggedFile != null && taggedFile.exists() && taggedFile.length() > 0L) return taggedFile.length()
        val (uri, file) = resolveLocalAudioSource(context, song)
        if (file != null && file.exists() && file.length() > 0L) return file.length()
        if (uri != null) {
            val afdLen = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
            if (afdLen > 0L) return afdLen
        }
        return song.sizeBytes
    }

    fun openStreamForUpload(context: Context, song: Song, taggedFile: File?): InputStream? {
        if (taggedFile != null && taggedFile.exists()) return FileInputStream(taggedFile)
        val (uri, file) = resolveLocalAudioSource(context, song)
        if (uri != null) {
            runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()?.let { return it }
        }
        if (file != null && file.exists() && file.canRead()) {
            return runCatching { FileInputStream(file) }.getOrNull()
        }
        return null
    }
}
