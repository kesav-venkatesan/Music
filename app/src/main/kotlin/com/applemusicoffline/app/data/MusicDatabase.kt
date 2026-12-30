package com.applemusicoffline.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

data class StoredSongMeta(
    val songId: Long,
    val isFavourite: Boolean,
    val playCount: Int,
    val lastPlayedAt: Long,
    val suggestLess: Boolean
)

data class StoredPlaylist(
    val id: Long,
    val name: String,
    val description: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceName: String?,
    val songIds: List<Long>,
    val customArtworkPath: String? = null
)

data class PlayHistoryRow(
    val id: Long,
    val songId: Long,
    val playedAt: Long,
    val listenedMs: Long
)

data class StoredSongOverride(
    val songId: Long,
    val customTitle: String?,
    val customArtist: String?,
    val customAlbumArtist: String?,
    val customAlbum: String?,
    val customComposer: String?,
    val customDirector: String?,
    val customGenre: String?,
    val customYear: Int?,
    val customArtworkPath: String?,
    val source: String,
    val updatedAt: Long
)

class MusicDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE song_meta (
                song_id INTEGER PRIMARY KEY,
                is_favourite INTEGER NOT NULL DEFAULT 0,
                play_count INTEGER NOT NULL DEFAULT 0,
                last_played_at INTEGER NOT NULL DEFAULT 0,
                suggest_less INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE play_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                song_id INTEGER NOT NULL,
                played_at INTEGER NOT NULL,
                listened_ms INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_play_history_time ON play_history(played_at DESC)")
        db.execSQL(
            """
            CREATE TABLE playlists (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                description TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                source_name TEXT,
                custom_artwork_path TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE playlist_songs (
                playlist_id INTEGER NOT NULL,
                song_id INTEGER NOT NULL,
                position INTEGER NOT NULL,
                added_at INTEGER NOT NULL,
                PRIMARY KEY (playlist_id, song_id, position)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE pinned_items (
                item_key TEXT PRIMARY KEY,
                type TEXT NOT NULL,
                ref_id TEXT NOT NULL,
                title TEXT NOT NULL,
                subtitle TEXT NOT NULL,
                artwork_uri TEXT,
                pinned_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE recent_searches (
                query TEXT PRIMARY KEY,
                searched_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        createOverridesTable(db)
        createTelegramDownloadQueueTable(db)
    }

    private fun createTelegramDownloadQueueTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS telegram_download_queue (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                dedupe_key TEXT UNIQUE NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL DEFAULT '',
                file_name TEXT NOT NULL,
                mime_type TEXT NOT NULL DEFAULT 'audio/mpeg',
                tdlib_file_id INTEGER NOT NULL DEFAULT 0,
                chat_id INTEGER NOT NULL DEFAULT 0,
                message_id INTEGER NOT NULL DEFAULT 0,
                total_bytes INTEGER NOT NULL DEFAULT 0,
                downloaded_bytes INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'WAITING',
                local_path TEXT,
                verified_codec TEXT,
                verified_tier TEXT,
                error_message TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createOverridesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS song_overrides (
                song_id INTEGER PRIMARY KEY,
                custom_title TEXT,
                custom_artist TEXT,
                custom_album_artist TEXT,
                custom_album TEXT,
                custom_composer TEXT,
                custom_director TEXT,
                custom_genre TEXT,
                custom_year INTEGER,
                custom_artwork_path TEXT,
                source TEXT NOT NULL DEFAULT 'web',
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createOverridesTable(db)
        }
        if (oldVersion < 3) {
            runCatching {
                db.execSQL("ALTER TABLE song_overrides ADD COLUMN custom_album_artist TEXT")
            }
        }
        if (oldVersion < 4) {
            createTelegramDownloadQueueTable(db)
        }
        if (oldVersion < 5) {
            runCatching {
                db.execSQL("ALTER TABLE playlists ADD COLUMN custom_artwork_path TEXT")
            }
        }
    }

    fun getAllSongOverrides(): Map<Long, StoredSongOverride> {
        val map = mutableMapOf<Long, StoredSongOverride>()
        runCatching {
            readableDatabase.rawQuery(
                """
                SELECT song_id, custom_title, custom_artist, custom_album_artist, custom_album,
                       custom_composer, custom_director, custom_genre, custom_year,
                       custom_artwork_path, source, updated_at
                FROM song_overrides
                """.trimIndent(),
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    map[id] = StoredSongOverride(
                        songId = id,
                        customTitle = c.getString(1)?.takeIf { it.isNotBlank() },
                        customArtist = c.getString(2)?.takeIf { it.isNotBlank() },
                        customAlbumArtist = c.getString(3)?.takeIf { it.isNotBlank() },
                        customAlbum = c.getString(4)?.takeIf { it.isNotBlank() },
                        customComposer = c.getString(5)?.takeIf { it.isNotBlank() },
                        customDirector = c.getString(6)?.takeIf { it.isNotBlank() },
                        customGenre = c.getString(7)?.takeIf { it.isNotBlank() },
                        customYear = if (c.isNull(8)) null else c.getInt(8).takeIf { it > 0 },
                        customArtworkPath = c.getString(9)?.takeIf { it.isNotBlank() },
                        source = c.getString(10) ?: "web",
                        updatedAt = c.getLong(11)
                    )
                }
            }
        }
        return map
    }

    fun upsertSongOverride(override: StoredSongOverride) {
        val cv = ContentValues().apply {
            put("song_id", override.songId)
            put("custom_title", override.customTitle)
            put("custom_artist", override.customArtist)
            put("custom_album_artist", override.customAlbumArtist)
            put("custom_album", override.customAlbum)
            put("custom_composer", override.customComposer)
            put("custom_director", override.customDirector)
            put("custom_genre", override.customGenre)
            put("custom_year", override.customYear)
            put("custom_artwork_path", override.customArtworkPath)
            put("source", override.source)
            put("updated_at", override.updatedAt)
        }
        writableDatabase.insertWithOnConflict(
            "song_overrides",
            null,
            cv,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deleteSongOverride(songId: Long) {
        writableDatabase.delete("song_overrides", "song_id = ?", arrayOf(songId.toString()))
    }

    fun clearAllSongOverrides() {
        writableDatabase.delete("song_overrides", null, null)
    }

    fun getAllSongMeta(): Map<Long, StoredSongMeta> {
        val map = mutableMapOf<Long, StoredSongMeta>()
        readableDatabase.rawQuery(
            "SELECT song_id, is_favourite, play_count, last_played_at, suggest_less FROM song_meta",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                map[id] = StoredSongMeta(
                    songId = id,
                    isFavourite = c.getInt(1) == 1,
                    playCount = c.getInt(2),
                    lastPlayedAt = c.getLong(3),
                    suggestLess = c.getInt(4) == 1
                )
            }
        }
        return map
    }

    private fun ensureSongMetaRow(db: SQLiteDatabase, songId: Long) {
        db.execSQL(
            "INSERT OR IGNORE INTO song_meta(song_id, is_favourite, play_count, last_played_at, suggest_less) VALUES (?, 0, 0, 0, 0)",
            arrayOf(songId)
        )
    }

    fun setFavourite(songId: Long, favourite: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ensureSongMetaRow(db, songId)
            val cv = ContentValues().apply {
                put("is_favourite", if (favourite) 1 else 0)
                if (favourite) put("suggest_less", 0)
            }
            db.update("song_meta", cv, "song_id = ?", arrayOf(songId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun setSuggestLess(songId: Long, suggestLess: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ensureSongMetaRow(db, songId)
            val cv = ContentValues().apply {
                put("suggest_less", if (suggestLess) 1 else 0)
                if (suggestLess) put("is_favourite", 0)
            }
            db.update("song_meta", cv, "song_id = ?", arrayOf(songId.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun recordPlay(songId: Long, listenedMs: Long) {
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.beginTransaction()
        try {
            ensureSongMetaRow(db, songId)
            db.execSQL(
                "UPDATE song_meta SET play_count = play_count + 1, last_played_at = ? WHERE song_id = ?",
                arrayOf(now, songId)
            )
            val cv = ContentValues().apply {
                put("song_id", songId)
                put("played_at", now)
                put("listened_ms", listenedMs.coerceAtLeast(0L))
            }
            db.insert("play_history", null, cv)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getRecentPlayHistory(limit: Int = 200): List<PlayHistoryRow> {
        val list = mutableListOf<PlayHistoryRow>()
        readableDatabase.rawQuery(
            "SELECT id, song_id, played_at, listened_ms FROM play_history ORDER BY played_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    PlayHistoryRow(
                        id = c.getLong(0),
                        songId = c.getLong(1),
                        playedAt = c.getLong(2),
                        listenedMs = c.getLong(3)
                    )
                )
            }
        }
        return list
    }

    fun getTotalListenedMs(): Long {
        readableDatabase.rawQuery("SELECT COALESCE(SUM(listened_ms), 0) FROM play_history", null)
            .use { c ->
                return if (c.moveToFirst()) c.getLong(0) else 0L
            }
    }

    fun clearPlayHistory() {
        writableDatabase.delete("play_history", null, null)
    }

    /**
     * Permanently removes a deleted song from play history, recent metadata (last_played_at / play_count),
     * playlists, pins, and overrides so it never lingers in Recently Played / Replay / History.
     */
    fun deleteSongHistoryAndMeta(songId: Long) {
        val db = writableDatabase
        val idArg = arrayOf(songId.toString())
        db.beginTransaction()
        try {
            db.delete("play_history", "song_id = ?", idArg)
            db.delete("song_meta", "song_id = ?", idArg)
            db.delete("playlist_songs", "song_id = ?", idArg)
            db.delete("pinned_items", "item_key = ?", arrayOf("SONG:$songId"))
            db.delete("song_overrides", "song_id = ?", idArg)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getAllPlaylists(): List<StoredPlaylist> {
        val db = readableDatabase
        val base = mutableListOf<StoredPlaylist>()
        db.rawQuery(
            "SELECT id, name, description, created_at, updated_at, source_name, custom_artwork_path FROM playlists ORDER BY updated_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                base.add(
                    StoredPlaylist(
                        id = c.getLong(0),
                        name = c.getString(1),
                        description = c.getString(2),
                        createdAt = c.getLong(3),
                        updatedAt = c.getLong(4),
                        sourceName = c.getString(5),
                        songIds = emptyList(),
                        customArtworkPath = c.getString(6)?.takeIf { it.isNotBlank() }
                    )
                )
            }
        }
        return base.map { pl ->
            val songIds = mutableListOf<Long>()
            db.rawQuery(
                "SELECT song_id FROM playlist_songs WHERE playlist_id = ? ORDER BY position ASC",
                arrayOf(pl.id.toString())
            ).use { c ->
                while (c.moveToNext()) songIds.add(c.getLong(0))
            }
            pl.copy(songIds = songIds)
        }
    }

    fun createPlaylist(
        name: String,
        description: String = "",
        songIds: List<Long> = emptyList(),
        sourceName: String? = null,
        customArtworkPath: String? = null
    ): Long {
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("name", name.trim().ifEmpty { "Untitled Playlist" })
                put("description", description.trim())
                put("created_at", now)
                put("updated_at", now)
                put("source_name", sourceName)
                put("custom_artwork_path", customArtworkPath)
            }
            val playlistId = db.insert("playlists", null, cv)
            songIds.distinct().forEachIndexed { idx, sId ->
                val pcv = ContentValues().apply {
                    put("playlist_id", playlistId)
                    put("song_id", sId)
                    put("position", idx)
                    put("added_at", now)
                }
                db.insert("playlist_songs", null, pcv)
            }
            db.setTransactionSuccessful()
            return playlistId
        } finally {
            db.endTransaction()
        }
    }

    fun updatePlaylistArtwork(playlistId: Long, artworkPath: String?) {
        val cv = ContentValues().apply {
            put("custom_artwork_path", artworkPath)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("playlists", cv, "id = ?", arrayOf(playlistId.toString()))
    }

    fun renamePlaylist(playlistId: Long, newName: String, newDescription: String) {
        val cv = ContentValues().apply {
            put("name", newName.trim().ifEmpty { "Untitled Playlist" })
            put("description", newDescription.trim())
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("playlists", cv, "id = ?", arrayOf(playlistId.toString()))
    }

    fun deletePlaylist(playlistId: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("playlist_songs", "playlist_id = ?", arrayOf(playlistId.toString()))
            db.delete("playlists", "id = ?", arrayOf(playlistId.toString()))
            db.delete("pinned_items", "item_key = ?", arrayOf("PLAYLIST:$playlistId"))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val exists = db.rawQuery(
                "SELECT 1 FROM playlist_songs WHERE playlist_id = ? AND song_id = ? LIMIT 1",
                arrayOf(playlistId.toString(), songId.toString())
            ).use { it.moveToFirst() }
            if (exists) return false

            val nextPos = db.rawQuery(
                "SELECT COALESCE(MAX(position) + 1, 0) FROM playlist_songs WHERE playlist_id = ?",
                arrayOf(playlistId.toString())
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

            val now = System.currentTimeMillis()
            val cv = ContentValues().apply {
                put("playlist_id", playlistId)
                put("song_id", songId)
                put("position", nextPos)
                put("added_at", now)
            }
            db.insert("playlist_songs", null, cv)
            db.update(
                "playlists",
                ContentValues().apply { put("updated_at", now) },
                "id = ?",
                arrayOf(playlistId.toString())
            )
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(
                "playlist_songs",
                "playlist_id = ? AND song_id = ?",
                arrayOf(playlistId.toString(), songId.toString())
            )
            db.update(
                "playlists",
                ContentValues().apply { put("updated_at", System.currentTimeMillis()) },
                "id = ?",
                arrayOf(playlistId.toString())
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>) {
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("playlist_songs", "playlist_id = ?", arrayOf(playlistId.toString()))
            orderedSongIds.forEachIndexed { idx, sId ->
                val cv = ContentValues().apply {
                    put("playlist_id", playlistId)
                    put("song_id", sId)
                    put("position", idx)
                    put("added_at", now)
                }
                db.insert("playlist_songs", null, cv)
            }
            db.update(
                "playlists",
                ContentValues().apply { put("updated_at", now) },
                "id = ?",
                arrayOf(playlistId.toString())
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getPinnedItems(): List<PinnedItem> {
        val list = mutableListOf<PinnedItem>()
        readableDatabase.rawQuery(
            "SELECT item_key, type, ref_id, title, subtitle, artwork_uri, pinned_at FROM pinned_items ORDER BY pinned_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val type = runCatching { PinType.valueOf(c.getString(1)) }.getOrDefault(PinType.SONG)
                val art = c.getString(5)?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                list.add(
                    PinnedItem(
                        key = c.getString(0),
                        type = type,
                        refId = c.getString(2),
                        title = c.getString(3),
                        subtitle = c.getString(4),
                        artworkUri = art,
                        pinnedAt = c.getLong(6)
                    )
                )
            }
        }
        return list
    }

    fun togglePin(
        type: PinType,
        refId: String,
        title: String,
        subtitle: String,
        artworkUri: Uri?
    ): Boolean {
        val key = "${type.name}:$refId"
        val db = writableDatabase
        val exists = db.rawQuery(
            "SELECT 1 FROM pinned_items WHERE item_key = ? LIMIT 1",
            arrayOf(key)
        ).use { it.moveToFirst() }
        return if (exists) {
            db.delete("pinned_items", "item_key = ?", arrayOf(key))
            false
        } else {
            val cv = ContentValues().apply {
                put("item_key", key)
                put("type", type.name)
                put("ref_id", refId)
                put("title", title)
                put("subtitle", subtitle)
                put("artwork_uri", artworkUri?.toString())
                put("pinned_at", System.currentTimeMillis())
            }
            db.insertWithOnConflict("pinned_items", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            true
        }
    }

    fun getRecentSearches(limit: Int = 12): List<String> {
        val list = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT query FROM recent_searches ORDER BY searched_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) list.add(c.getString(0))
        }
        return list
    }

    fun saveSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val cv = ContentValues().apply {
            put("query", q)
            put("searched_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("recent_searches", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeSearch(query: String) {
        writableDatabase.delete("recent_searches", "query = ?", arrayOf(query))
    }

    fun clearSearches() {
        writableDatabase.delete("recent_searches", null, null)
    }

    // ---- Persistent FIFO Telegram Download Queue (reuses existing SQLiteOpenHelper) ----

    data class StoredDownloadItem(
        val id: Long,
        val dedupeKey: String,
        val title: String,
        val artist: String,
        val fileName: String,
        val mimeType: String,
        val tdlibFileId: Int,
        val chatId: Long,
        val messageId: Long,
        val totalBytes: Long,
        val downloadedBytes: Long,
        val status: String,
        val localPath: String?,
        val verifiedCodec: String?,
        val verifiedTier: String?,
        val errorMessage: String?,
        val createdAt: Long,
        val updatedAt: Long
    )

    fun enqueueTelegramDownload(
        dedupeKey: String,
        title: String,
        artist: String,
        fileName: String,
        mimeType: String,
        tdlibFileId: Int,
        chatId: Long,
        messageId: Long,
        totalBytes: Long
    ): Long {
        val now = System.currentTimeMillis()
        val cv = ContentValues().apply {
            put("dedupe_key", dedupeKey)
            put("title", title)
            put("artist", artist)
            put("file_name", fileName)
            put("mime_type", mimeType)
            put("tdlib_file_id", tdlibFileId)
            put("chat_id", chatId)
            put("message_id", messageId)
            put("total_bytes", totalBytes)
            put("downloaded_bytes", 0L)
            put("status", "WAITING")
            put("created_at", now)
            put("updated_at", now)
        }
        return writableDatabase.insertWithOnConflict(
            "telegram_download_queue",
            null,
            cv,
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun getTelegramDownloadQueue(): List<StoredDownloadItem> {
        val list = mutableListOf<StoredDownloadItem>()
        readableDatabase.rawQuery(
            """
            SELECT id, dedupe_key, title, artist, file_name, mime_type, tdlib_file_id, chat_id, message_id,
                   total_bytes, downloaded_bytes, status, local_path, verified_codec, verified_tier,
                   error_message, created_at, updated_at
            FROM telegram_download_queue
            ORDER BY id ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    StoredDownloadItem(
                        id = c.getLong(0),
                        dedupeKey = c.getString(1),
                        title = c.getString(2),
                        artist = c.getString(3),
                        fileName = c.getString(4),
                        mimeType = c.getString(5),
                        tdlibFileId = c.getInt(6),
                        chatId = c.getLong(7),
                        messageId = c.getLong(8),
                        totalBytes = c.getLong(9),
                        downloadedBytes = c.getLong(10),
                        status = c.getString(11),
                        localPath = c.getString(12),
                        verifiedCodec = c.getString(13),
                        verifiedTier = c.getString(14),
                        errorMessage = c.getString(15),
                        createdAt = c.getLong(16),
                        updatedAt = c.getLong(17)
                    )
                )
            }
        }
        return list
    }

    fun updateTelegramDownloadRow(
        id: Long,
        status: String,
        downloadedBytes: Long? = null,
        totalBytes: Long? = null,
        tdlibFileId: Int? = null,
        localPath: String? = null,
        verifiedCodec: String? = null,
        verifiedTier: String? = null,
        errorMessage: String? = ""
    ) {
        val cv = ContentValues().apply {
            put("status", status)
            put("updated_at", System.currentTimeMillis())
            if (downloadedBytes != null) put("downloaded_bytes", downloadedBytes)
            if (totalBytes != null && totalBytes > 0L) put("total_bytes", totalBytes)
            if (tdlibFileId != null && tdlibFileId > 0) put("tdlib_file_id", tdlibFileId)
            if (localPath != null) put("local_path", localPath)
            if (verifiedCodec != null) put("verified_codec", verifiedCodec)
            if (verifiedTier != null) put("verified_tier", verifiedTier)
            if (errorMessage != "") put("error_message", errorMessage)
        }
        writableDatabase.update("telegram_download_queue", cv, "id = ?", arrayOf(id.toString()))
    }

    fun resetInterruptedTelegramDownloads() {
        val cv = ContentValues().apply {
            put("status", "WAITING")
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("telegram_download_queue", cv, "status IN ('DOWNLOADING','VERIFYING')", null)
    }

    fun removeTelegramDownloadRow(id: Long) {
        writableDatabase.delete("telegram_download_queue", "id = ?", arrayOf(id.toString()))
    }

    fun clearFinishedTelegramDownloads() {
        writableDatabase.delete("telegram_download_queue", "status IN ('COMPLETED','CANCELLED')", null)
    }

    companion object {
        private const val DB_NAME = "apple_music_offline.db"
        private const val DB_VERSION = 5
    }
}
