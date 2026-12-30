package com.applemusicoffline.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Imports .m3u, .m3u8, and .pls playlists from device storage and matches entries
 * against scanned offline songs. Also exports playlists to .m3u8 for sharing.
 */
object PlaylistImporter {

    private data class RawEntry(val pathOrName: String, val extInfTitle: String?)

    suspend fun importPlaylistFile(
        context: Context,
        uri: Uri,
        allSongs: List<Song>,
        db: MusicDatabase
    ): PlaylistImportResult = withContext(Dispatchers.IO) {
        val fileName = getDisplayName(context, uri) ?: "Imported Playlist.m3u8"
        val playlistName = fileName.substringBeforeLast('.').replace('_', ' ').trim()
            .ifEmpty { "Imported Playlist" }
        val text = context.contentResolver.openInputStream(uri)
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText() }
            .orEmpty()

        val entries = when {
            fileName.lowercase().endsWith(".pls") -> parsePls(text)
            else -> parseM3u(text)
        }

        // Fast lookup indexes
        val byLowerPath = allSongs.associateBy { normalizePath(it.dataPath) }
        val byLowerFileName = allSongs.groupBy { it.displayName.lowercase() }
        val byLowerFileBase = allSongs.groupBy { it.displayName.substringBeforeLast('.').lowercase() }
        val byNormTitle = allSongs.groupBy { normalizeTitle(it.title) }

        val matchedIds = mutableListOf<Long>()
        val unmatched = mutableListOf<String>()

        for (entry in entries) {
            val match = findMatch(entry, byLowerPath, byLowerFileName, byLowerFileBase, byNormTitle, allSongs)
            if (match != null) {
                if (!matchedIds.contains(match.id)) matchedIds.add(match.id)
            } else {
                val label = entry.extInfTitle ?: entry.pathOrName.substringAfterLast('/').substringAfterLast('\\')
                if (label.isNotBlank()) unmatched.add(label)
            }
        }

        val plId = db.createPlaylist(
            name = playlistName,
            description = "Imported from $fileName (${matchedIds.size}/${entries.size} tracks matched)",
            songIds = matchedIds,
            sourceName = fileName
        )

        PlaylistImportResult(
            playlistName = playlistName,
            playlistId = plId,
            matchedCount = matchedIds.size,
            totalEntries = entries.size,
            unmatchedNames = unmatched.take(20)
        )
    }

    private fun parseM3u(content: String): List<RawEntry> {
        val entries = mutableListOf<RawEntry>()
        var pendingTitle: String? = null
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                pendingTitle = line.substringAfter(',', missingDelimiterValue = "").trim().ifEmpty { null }
                continue
            }
            if (line.startsWith("#")) continue
            entries.add(RawEntry(line, pendingTitle))
            pendingTitle = null
        }
        return entries
    }

    private fun parsePls(content: String): List<RawEntry> {
        val files = mutableMapOf<Int, String>()
        val titles = mutableMapOf<Int, String>()
        val fileRegex = Regex("""^File(\d+)=(.+)$""", RegexOption.IGNORE_CASE)
        val titleRegex = Regex("""^Title(\d+)=(.+)$""", RegexOption.IGNORE_CASE)
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            fileRegex.matchEntire(line)?.let {
                files[it.groupValues[1].toInt()] = it.groupValues[2].trim()
            }
            titleRegex.matchEntire(line)?.let {
                titles[it.groupValues[1].toInt()] = it.groupValues[2].trim()
            }
        }
        return files.toSortedMap().map { (idx, path) ->
            RawEntry(path, titles[idx])
        }
    }

    private fun findMatch(
        entry: RawEntry,
        byLowerPath: Map<String, Song>,
        byLowerFileName: Map<String, List<Song>>,
        byLowerFileBase: Map<String, List<Song>>,
        byNormTitle: Map<String, List<Song>>,
        allSongs: List<Song>
    ): Song? {
        val cleaned = entry.pathOrName.removePrefix("file://").trim()
        val normPath = normalizePath(cleaned)
        byLowerPath[normPath]?.let { return it }

        val justFile = cleaned.substringAfterLast('/').substringAfterLast('\\').lowercase()
        byLowerFileName[justFile]?.firstOrNull()?.let { return it }

        val base = justFile.substringBeforeLast('.')
        byLowerFileBase[base]?.firstOrNull()?.let { return it }

        // Try matching EXTINF title ("Artist - Title" or "Title")
        entry.extInfTitle?.let { ext ->
            val parts = ext.split(" - ", limit = 2)
            val candTitle = if (parts.size == 2) parts[1] else ext
            val candArtist = if (parts.size == 2) parts[0] else ""
            val normT = normalizeTitle(candTitle)
            byNormTitle[normT]?.let { hits ->
                if (hits.size == 1 || candArtist.isBlank()) return hits.first()
                val aNorm = candArtist.lowercase()
                hits.firstOrNull { it.artist.lowercase().contains(aNorm) }?.let { return it }
                return hits.first()
            }
        }

        // Try filename stripped of track numbers as title
        val baseAsTitle = normalizeTitle(base)
        if (baseAsTitle.length >= 3) {
            byNormTitle[baseAsTitle]?.firstOrNull()?.let { return it }
            allSongs.firstOrNull {
                val st = normalizeTitle(it.title)
                st.length >= 4 && (baseAsTitle.contains(st) || st.contains(baseAsTitle))
            }?.let { return it }
        }
        return null
    }

    private fun normalizePath(p: String): String =
        p.replace('\\', '/').trim().lowercase()

    private fun normalizeTitle(t: String): String =
        t.lowercase()
            .replace(Regex("""^\d{1,3}[\s._-]+"""), "")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()

    private fun getDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) return c.getString(0)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    fun exportPlaylistToM3u8(context: Context, playlist: Playlist): Uri {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = playlist.name.replace(Regex("""[^a-zA-Z0-9._ -]"""), "_").trim()
            .ifEmpty { "playlist" }
        val file = File(dir, "$safeName.m3u8")
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        sb.appendLine("#PLAYLIST:${playlist.name}")
        for (song in playlist.songs) {
            val sec = (song.durationMs / 1000L).coerceAtLeast(0L)
            sb.appendLine("#EXTINF:$sec,${song.artist} - ${song.title}")
            sb.appendLine(song.dataPath.ifBlank { song.uri.toString() })
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }
}
