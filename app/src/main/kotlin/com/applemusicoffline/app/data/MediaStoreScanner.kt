package com.applemusicoffline.app.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaStoreScanner(private val context: Context) {

    private val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

    /**
     * Scans ALL audio files stored across the entire device via MediaStore.
     * Supports Music, Downloads, SD Cards, Audio folders, and optional short clips.
     */
    suspend fun scanAllSongs(includeShortAudio: Boolean = false): List<Song> = withContext(Dispatchers.IO) {
        val genreMap = loadLegacyGenreMap()
        val songs = mutableListOf<Song>()
        val minDurationMs = if (includeShortAudio) 0L else 10_000L

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.ALBUM_ARTIST)
                add(MediaStore.Audio.Media.GENRE)
                add(MediaStore.Audio.Media.BITRATE)
            }
        }.toTypedArray()

        val selection = if (includeShortAudio) null else "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= ? OR ${MediaStore.Audio.Media.DURATION} = 0"
        val selectionArgs = if (includeShortAudio) null else arrayOf(minDurationMs.toString())
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        runCatching {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val yearCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val trackCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateAddedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val dateModCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                val dataCol = c.getColumnIndex(MediaStore.Audio.Media.DATA)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                val albumArtistCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
                } else -1
                val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    c.getColumnIndex(MediaStore.Audio.Media.GENRE)
                } else -1
                val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    c.getColumnIndex(MediaStore.Audio.Media.BITRATE)
                } else -1

                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val displayName = c.getString(nameCol).orEmpty()
                    val dataPath = if (dataCol >= 0) c.getString(dataCol).orEmpty() else ""
                    val lowerPath = "$dataPath/$displayName".lowercase()
                    val relPathPreview = if (relPathCol >= 0) c.getString(relPathCol).orEmpty().lowercase() else ""
                    // Always exclude our trimmed clip trash folder from regular Songs/Albums/Artists!
                    if (lowerPath.contains("music trim to trash") || relPathPreview.contains("music trim to trash")) {
                        continue
                    }
                    // Skip system notification/ringtone noise unless short audio explicitly enabled
                    if (!includeShortAudio &&
                        (lowerPath.contains("/ringtones/") ||
                            lowerPath.contains("/notifications/") ||
                            lowerPath.contains("/alarms/"))
                    ) {
                        continue
                    }

                    val rawTitle = c.getString(titleCol).orEmpty().trim()
                    val title = rawTitle.ifEmpty {
                        displayName.substringBeforeLast('.').ifEmpty { "Unknown Track" }
                    }
                    val rawArtist = c.getString(artistCol).orEmpty().trim()
                    val artist = if (rawArtist.isEmpty() || rawArtist == "<unknown>") {
                        "Unknown Artist"
                    } else rawArtist
                    val rawAlbum = c.getString(albumCol).orEmpty().trim()
                    val album = if (rawAlbum.isEmpty() || rawAlbum == "<unknown>") {
                        "Unknown Album"
                    } else rawAlbum
                    val albumId = c.getLong(albumIdCol)
                    val rawAlbumArtist = if (albumArtistCol >= 0) c.getString(albumArtistCol).orEmpty().trim() else ""
                    val albumArtist = if (rawAlbumArtist.isEmpty() || rawAlbumArtist == "<unknown>") artist else rawAlbumArtist

                    val rawGenre = if (genreCol >= 0) c.getString(genreCol).orEmpty().trim() else ""
                    val genre = rawGenre.ifEmpty { genreMap[id] ?: "Music" }

                    val durationMs = c.getLong(durCol)
                    val sizeBytes = c.getLong(sizeCol)
                    val bitrateRaw = if (bitrateCol >= 0) c.getInt(bitrateCol) else 0
                    val bitrateKbps = when {
                        bitrateRaw > 0 -> bitrateRaw / 1000
                        durationMs > 0L && sizeBytes > 0L -> ((sizeBytes * 8L) / durationMs).toInt()
                        else -> 0
                    }

                    val relPath = if (relPathCol >= 0) c.getString(relPathCol).orEmpty() else ""
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val artUri = ContentUris.withAppendedId(albumArtBaseUri, albumId)

                    songs.add(
                        Song(
                            id = id,
                            title = title,
                            artist = artist,
                            albumArtist = albumArtist,
                            album = album,
                            albumId = albumId,
                            genre = genre,
                            year = c.getInt(yearCol),
                            trackNumber = normalizeTrackNumber(c.getInt(trackCol)),
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            dateAddedSec = c.getLong(dateAddedCol),
                            dateModifiedSec = c.getLong(dateModCol),
                            mimeType = c.getString(mimeCol).orEmpty().ifEmpty { "audio/*" },
                            displayName = displayName,
                            relativePath = relPath,
                            dataPath = dataPath,
                            bitrateKbps = bitrateKbps,
                            uri = contentUri,
                            albumArtUri = artUri
                        )
                    )
                }
            }
        }
        songs
    }

    private fun loadLegacyGenreMap(): Map<Long, String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return emptyMap()
        val result = mutableMapOf<Long, String>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null,
                null,
                null
            )?.use { gc ->
                while (gc.moveToNext()) {
                    val gId = gc.getLong(0)
                    val gName = gc.getString(1)?.trim().orEmpty()
                    if (gName.isEmpty()) continue
                    val memberUri = MediaStore.Audio.Genres.Members.getContentUri("external", gId)
                    context.contentResolver.query(
                        memberUri,
                        arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                        null,
                        null,
                        null
                    )?.use { mc ->
                        while (mc.moveToNext()) {
                            result.putIfAbsent(mc.getLong(0), gName)
                        }
                    }
                }
            }
        }
        return result
    }

    suspend fun loadCredits(song: Song): SongCredits = withContext(Dispatchers.IO) {
        val mmr = MediaMetadataRetriever()
        var composer: String? = null
        var sampleRate: String? = null
        var bitrateStr: String? = if (song.bitrateKbps > 0) "${song.bitrateKbps} kbps" else null
        var yearStr: String? = song.year.takeIf { it > 0 }?.toString()
        var genreStr = song.genre

        runCatching {
            mmr.setDataSource(context, song.uri)
            composer = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.takeIf { it.isNotBlank() }
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_WRITER)?.takeIf { it.isNotBlank() }
            if (yearStr == null) {
                yearStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.takeIf { it.isNotBlank() }
            }
            val metaGenre = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.takeIf { it.isNotBlank() }
            if (metaGenre != null && genreStr == "Music") genreStr = metaGenre
            val sr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
            if (sr != null && sr > 0) {
                sampleRate = if (sr % 1000 == 0) "${sr / 1000} kHz" else "%.1f kHz".format(sr / 1000.0)
            }
            val br = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            if (br != null && br > 0) {
                bitrateStr = "${br / 1000} kbps"
            }
        }
        runCatching { mmr.release() }

        val folder = song.relativePath.ifBlank {
            song.dataPath.takeIf { it.isNotBlank() }?.let { File(it).parent ?: "" } ?: "Device Storage"
        }

        SongCredits(
            title = song.title,
            artist = song.artist,
            albumArtist = song.albumArtist,
            album = song.album,
            composer = composer,
            genre = genreStr,
            year = yearStr,
            trackNumber = song.trackNumber.takeIf { it > 0 }?.toString(),
            duration = song.formattedDuration,
            format = "${song.qualityTier.badge} (${song.displayName.substringAfterLast('.', song.mimeType).uppercase()})",
            bitrate = bitrateStr,
            sampleRate = sampleRate,
            fileSize = formatFileSize(song.sizeBytes),
            filePath = song.dataPath.ifBlank { song.displayName },
            folder = folder
        )
    }

    private fun normalizeTrackNumber(raw: Int): Int {
        // MediaStore encodes disc+track as e.g. 1003 for disc 1 track 3
        return if (raw >= 1000) raw % 1000 else raw
    }
}
