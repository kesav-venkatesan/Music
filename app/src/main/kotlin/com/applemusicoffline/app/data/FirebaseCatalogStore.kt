package com.applemusicoffline.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class FirebaseAccessMode(val label: String) {
    PUBLIC_READ("Public · Read Only"),
    OWNER_READ_WRITE("Owner · Read & Write")
}

data class FirebaseCatalogConfig(
    val databaseUrl: String = "",
    val apiKeyOrToken: String = "",
    val mode: FirebaseAccessMode = FirebaseAccessMode.PUBLIC_READ,
    val lastSyncCount: Int = 0,
    val isImportedMasked: Boolean = false
) {
    val cleanBaseUrl: String
        get() = databaseUrl.trim()
            .removeSuffix("/")
            .removeSuffix(".json")
            .removeSuffix("/songs")
            .removeSuffix("/")
    val isConfigured: Boolean
        get() = cleanBaseUrl.startsWith("https://") && cleanBaseUrl.contains(".")
    val canWrite: Boolean
        get() = isConfigured && mode == FirebaseAccessMode.OWNER_READ_WRITE
}

data class PublicShareBundle(
    val databaseUrl: String,
    val publicApiKey: String = "",
    val streamBotToken: String = ""
)

data class FirebaseSyncResult(
    val ok: Boolean,
    val songCount: Int,
    val message: String
)

data class FirebaseSmartPlaylistSong(
    val songNameKey: String,
    val songKey: String,
    val title: String,
    val album: String,
    val artist: String,
    val year: Int = 0,
    val language: String = "",
    val genres: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val actresses: List<String> = emptyList(),
    val musicDirector: String = "",
    val singers: List<String> = emptyList()
)

data class FirebaseSmartPlaylist(
    val category: String, // "genres" | "actors" | "actresses" | "directors" | "singers"
    val slug: String,
    val name: String,
    val songs: List<FirebaseSmartPlaylistSong>,
    val updatedAtMs: Long = 0L
)

data class SongRequestEntry(
    val key: String,
    val track: GlobalTrack,
    val requestedBy: String,
    val requestedAtMs: Long
)

data class RegisteredUserEntry(
    val clientId: String,
    val displayName: String,
    val email: String = "",
    val phone: String = "",
    val language: String = "All",
    val locationCountry: String = "",
    val cityOrState: String = "",
    val accessMode: String = "Public · Read Only",
    val deviceModel: String = "",
    val status: String = "active",
    val lastSeenMs: Long = 0L
) {
    val locationSummary: String
        get() = listOfNotNull(
            cityOrState.trim().takeIf { it.isNotBlank() },
            locationCountry.trim().takeIf { it.isNotBlank() }
        ).joinToString(", ")
}

data class FirebaseUsageSnapshot(
    val songsBytes: Long = 0L,
    val requestsBytes: Long = 0L,
    val songCount: Int = 0,
    val requestCount: Int = 0,
    val readsToday: Int = 0,
    val writesToday: Int = 0,
    val downloadedBytesToday: Long = 0L
) {
    val totalStoredBytes: Long get() = songsBytes + requestsBytes
    companion object {
        const val SPARK_STORAGE_LIMIT_BYTES = 1L * 1024L * 1024L * 1024L // 1 GB persistent free limit
        const val SPARK_MONTHLY_DOWNLOAD_BYTES = 10L * 1024L * 1024L * 1024L // 10 GB / month
        const val SPARK_DAILY_DOWNLOAD_BYTES = 360L * 1024L * 1024L // ~360 MB / day equivalent
        const val SPARK_MAX_CONNECTIONS = 100
    }
}

/**
 * Lightweight, dependency-free REST client for Firebase Realtime Database (JSON cloud catalog):
 *  - Stores every uploaded song's metadata + ALL Telegram part `file_id`s (part 1..N).
 *  - PUBLIC_READ mode: friends read `/songs.json` and immediately get every song & part IDs (no writes!).
 *  - OWNER_READ_WRITE mode: reads AND automatically pushes metadata + all Telegram part IDs
 *    right after each upload completes (using `?auth=<ownerToken>` when provided).
 *  - No keys or database URLs are ever hardcoded in source code.
 */
object FirebaseCatalogStore {

    private const val PREFS_NAME = "firebase_catalog_prefs"
    private const val KEY_DB_URL = "db_url"
    private const val KEY_API_KEY = "api_key_or_token"
    private const val KEY_MODE = "access_mode"
    private const val KEY_LAST_COUNT = "last_sync_count"
    private const val KEY_IMPORTED_MASKED = "imported_masked"
    private const val SHARE_PREFIX = "AMO1:"
    private val SHARE_MASK = byteArrayOf(
        0x5A, 0x3C, 0x7E, 0x11, 0x9B.toByte(), 0x2F, 0x64, 0x8D.toByte(),
        0x47, 0xA2.toByte(), 0x19, 0xC5.toByte(), 0x33, 0xF1.toByte(), 0x68, 0x0E
    )

    fun loadConfig(context: Context): FirebaseCatalogConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val modeRaw = prefs.getString(KEY_MODE, FirebaseAccessMode.PUBLIC_READ.name)
        val mode = runCatching { FirebaseAccessMode.valueOf(modeRaw.orEmpty()) }
            .getOrDefault(FirebaseAccessMode.PUBLIC_READ)
        return FirebaseCatalogConfig(
            databaseUrl = SecureKeyVault.getSecret(context, prefs, KEY_DB_URL),
            apiKeyOrToken = SecureKeyVault.getSecret(context, prefs, KEY_API_KEY),
            mode = mode,
            lastSyncCount = prefs.getInt(KEY_LAST_COUNT, 0),
            isImportedMasked = prefs.getBoolean(KEY_IMPORTED_MASKED, false)
        )
    }

    fun saveConfig(context: Context, config: FirebaseCatalogConfig) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        SecureKeyVault.putEncrypted(context, editor, KEY_DB_URL, config.cleanBaseUrl)
        SecureKeyVault.putEncrypted(context, editor, KEY_API_KEY, config.apiKeyOrToken)
        editor
            .putString(KEY_MODE, config.mode.name)
            .putInt(KEY_LAST_COUNT, config.lastSyncCount)
            .putBoolean(KEY_IMPORTED_MASKED, config.isImportedMasked)
            .apply()
    }

    /**
     * Encodes ONLY read-only public connection settings (never the Owner Write Secret!)
     * into a compact binary-obfuscated `AMO1:...` hash string for sharing via chat or `.amocloud` file.
     * Note: obfuscation hides credentials from casual UI inspection (use Firebase Rules for real write protection!).
     */
    fun encodePublicShareBundle(bundle: PublicShareBundle): String {
        val cleanUrl = bundle.databaseUrl.trim()
            .removeSuffix("/").removeSuffix(".json").removeSuffix("/songs").removeSuffix("/")
        val json = JSONObject().apply {
            put("v", 1)
            put("u", cleanUrl)
            put("k", bundle.publicApiKey.trim())
            put("b", bundle.streamBotToken.trim())
            put("r", true) // strictly read-only flag
        }.toString().toByteArray(Charsets.UTF_8)
        val masked = ByteArray(json.size) { i ->
            (json[i].toInt() xor SHARE_MASK[i % SHARE_MASK.size].toInt()).toByte()
        }
        val b64 = android.util.Base64.encodeToString(
            masked,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
        )
        return "$SHARE_PREFIX$b64"
    }

    fun decodePublicShareBundle(rawInput: String): PublicShareBundle? {
        val trimmed = rawInput.trim()
        if (!trimmed.startsWith(SHARE_PREFIX)) return null
        val payload = trimmed.removePrefix(SHARE_PREFIX).replace(Regex("""\s+"""), "")
        if (payload.isBlank()) return null
        return runCatching {
            val masked = android.util.Base64.decode(
                payload,
                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
            )
            val unmasked = ByteArray(masked.size) { i ->
                (masked[i].toInt() xor SHARE_MASK[i % SHARE_MASK.size].toInt()).toByte()
            }
            val obj = JSONObject(String(unmasked, Charsets.UTF_8))
            val url = obj.optString("u").trim()
            if (!url.startsWith("https://") || !url.contains(".")) return@runCatching null
            PublicShareBundle(
                databaseUrl = url,
                publicApiKey = obj.optString("k").trim(),
                streamBotToken = obj.optString("b").trim()
            )
        }.getOrNull()
    }

    fun createShareFile(context: Context, encodedHash: String): java.io.File {
        val dir = java.io.File(context.cacheDir, "share_packs").apply { mkdirs() }
        val outFile = java.io.File(dir, "music_cloud_public.amocloud")
        outFile.writeText(encodedHash, Charsets.UTF_8)
        return outFile
    }

    private fun buildNodeUrl(config: FirebaseCatalogConfig, path: String): String {
        val auth = config.apiKeyOrToken.trim()
        val base = "${config.cleanBaseUrl}/$path.json"
        return if (auth.isNotBlank()) "$base?auth=${URLEncoder.encode(auth, "UTF-8")}" else base
    }

    fun sanitizeKey(raw: String): String {
        val clean = raw.replace(Regex("""[.#$\[\]/\s]+"""), "_").trim('_')
        return clean.take(80).ifBlank { "song_${System.currentTimeMillis()}" }
    }

    fun buildRequestKey(track: GlobalTrack): String =
        sanitizeKey("${track.title}_${track.album}_${track.artist}")

    private fun todayStamp(): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        return sdf.format(java.util.Date())
    }

    private fun recordUsage(context: Context, isWrite: Boolean, bytesDownloaded: Long = 0L) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = todayStamp()
        val storedDay = prefs.getString("usage_day", "").orEmpty()
        val sameDay = storedDay == today
        val reads = if (sameDay) prefs.getInt("usage_reads", 0) else 0
        val writes = if (sameDay) prefs.getInt("usage_writes", 0) else 0
        val dlBytes = if (sameDay) prefs.getLong("usage_dl_bytes", 0L) else 0L
        prefs.edit()
            .putString("usage_day", today)
            .putInt("usage_reads", if (isWrite) reads else reads + 1)
            .putInt("usage_writes", if (isWrite) writes + 1 else writes)
            .putLong("usage_dl_bytes", dlBytes + bytesDownloaded.coerceAtLeast(0L))
            .apply()
    }

    fun getTodayLocalUsage(context: Context): Triple<Int, Int, Long> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString("usage_day", "") != todayStamp()) return Triple(0, 0, 0L)
        return Triple(
            prefs.getInt("usage_reads", 0),
            prefs.getInt("usage_writes", 0),
            prefs.getLong("usage_dl_bytes", 0L)
        )
    }

    /**
     * Measures real stored JSON size of `/songs.json` and `/requests.json` for Owner-only limit monitoring.
     */
    suspend fun fetchUsageSnapshot(context: Context): FirebaseUsageSnapshot = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        val (localReads, localWrites, localDl) = getTodayLocalUsage(context)
        if (!cfg.isConfigured || !cfg.canWrite) {
            return@withContext FirebaseUsageSnapshot(
                readsToday = localReads,
                writesToday = localWrites,
                downloadedBytesToday = localDl
            )
        }
        fun fetchNodeStats(path: String): Pair<Long, Int> = runCatching {
            val url = buildNodeUrl(cfg, path)
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else ""
            conn.disconnect()
            if (code !in 200..299 || body.isBlank() || body.trim() == "null") return@runCatching 0L to 0
            val bytes = body.toByteArray(Charsets.UTF_8).size.toLong()
            recordUsage(context, isWrite = false, bytesDownloaded = bytes)
            val count = runCatching { JSONObject(body).length() }.getOrDefault(0)
            bytes to count
        }.getOrDefault(0L to 0)

        val (songsBytes, songCount) = fetchNodeStats("songs")
        val (reqBytes, reqCount) = fetchNodeStats("requests")
        val (rAfter, wAfter, dlAfter) = getTodayLocalUsage(context)
        FirebaseUsageSnapshot(
            songsBytes = songsBytes,
            requestsBytes = reqBytes,
            songCount = songCount,
            requestCount = reqCount,
            readsToday = rAfter,
            writesToday = wAfter,
            downloadedBytesToday = dlAfter
        )
    }

    /**
     * Publishes a single uploaded Telegram song's full metadata + ALL part `file_id`s to Firebase.
     * Safely no-ops if Firebase is not configured in OWNER_READ_WRITE mode.
     */
    fun publishSongRecordSync(
        context: Context,
        uniqueKey: String,
        fileId: String,
        chunkFileIds: List<String>,
        title: String,
        artist: String,
        albumArtist: String,
        album: String,
        fileName: String,
        mime: String,
        sizeBytes: Long,
        durationMs: Long,
        genre: String,
        year: Int,
        thumbFileId: String = "",
        artUrl: String = "",
        analyzedMeta: AnalyzedSongMetadata? = null
    ): Pair<Boolean, String> {
        val cfg = loadConfig(context)
        if (!cfg.canWrite) return false to "Firebase is in Read-Only mode"
        if (fileId.isBlank()) return false to "Missing Telegram file_id"

        val safeKey = sanitizeKey(uniqueKey.ifBlank { "${title}_$album" })
        val allParts = if (chunkFileIds.isNotEmpty()) chunkFileIds else listOf(fileId)
        val payload = JSONObject().apply {
            put("uniqueId", safeKey)
            put("fileId", allParts.first())
            put("chunkFileIds", JSONArray().apply { allParts.forEach { put(it) } })
            put("partCount", allParts.size)
            put("title", title)
            put("artist", artist)
            put("albumArtist", albumArtist.ifBlank { artist })
            put("album", album)
            put("fileName", fileName)
            put("mime", mime)
            put("size", sizeBytes)
            put("durationMs", durationMs)
            put("genre", genre)
            put("year", year)
            if (thumbFileId.isNotBlank()) put("thumbFileId", thumbFileId)
            if (artUrl.isNotBlank()) put("artUrl", artUrl)
            if (analyzedMeta != null) {
                put("genres", JSONArray().apply { analyzedMeta.genres.forEach { put(it) } })
                put("singers", JSONArray().apply { analyzedMeta.singers.forEach { put(it) } })
                put("actors", JSONArray().apply { analyzedMeta.actors.forEach { put(it) } })
                put("actresses", JSONArray().apply { analyzedMeta.actresses.forEach { put(it) } })
                if (analyzedMeta.musicDirector.isNotBlank()) put("musicDirector", analyzedMeta.musicDirector)
                if (analyzedMeta.language.isNotBlank()) put("language", analyzedMeta.language)
                put("aiAnalyzedAt", analyzedMeta.analyzedAtMs)
            }
            put("updatedAt", System.currentTimeMillis())
        }.toString()

        return runCatching {
            val url = buildNodeUrl(cfg, "songs/$safeKey")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (code in 200..299) {
                recordUsage(context, isWrite = true)
                TelegramChannelStore.markCachedTrackFbKey(context, uniqueKey.ifBlank { safeKey }, safeKey)
                if (analyzedMeta != null) {
                    runCatching {
                        upsertSongIntoSmartPlaylistsSync(
                            context = context,
                            songKey = safeKey,
                            title = title,
                            album = analyzedMeta.movie.ifBlank { album },
                            artist = artist,
                            year = if (analyzedMeta.year > 0) analyzedMeta.year else year,
                            meta = analyzedMeta
                        )
                    }
                    saveLocalSongEnrichment(context, title, album, analyzedMeta)
                }
                true to "Published \"$title\" (${allParts.size} ${if (allParts.size == 1) "part" else "parts"}) to Firebase!"
            } else {
                false to "Firebase write failed (HTTP $code): ${body.take(120)}"
            }
        }.getOrElse { ex ->
            false to (ex.message ?: "Firebase write failed")
        }
    }

    private const val KEY_ENRICHED_META = "enriched_meta_json"

    private fun enrichmentKey(title: String, album: String): String =
        "${SongMetaAiAnalyzer.normalizedSongNameKey(title)}|${SongMetaAiAnalyzer.compactKey(SmartMetadataScanner.cleanMovieName(album).ifBlank { album })}"

    private fun encodeAnalyzedMeta(meta: AnalyzedSongMetadata): JSONObject = JSONObject().apply {
        put("genres", JSONArray().apply { meta.genres.forEach { put(it) } })
        put("singers", JSONArray().apply { meta.singers.forEach { put(it) } })
        put("actors", JSONArray().apply { meta.actors.forEach { put(it) } })
        put("actresses", JSONArray().apply { meta.actresses.forEach { put(it) } })
        put("musicDirector", meta.musicDirector)
        put("movie", meta.movie)
        put("year", meta.year)
        put("language", meta.language)
        put("analyzedAtMs", meta.analyzedAtMs)
    }

    private fun decodeAnalyzedMeta(o: JSONObject?): AnalyzedSongMetadata? {
        if (o == null) return null
        fun arr(k: String): List<String> {
            val ja = o.optJSONArray(k) ?: return emptyList()
            return buildList {
                for (i in 0 until ja.length()) {
                    ja.optString(i).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        val genres = arr("genres")
        val singers = arr("singers")
        val actors = arr("actors")
        val actresses = arr("actresses")
        val director = o.optString("musicDirector").trim()
        val analyzedAt = o.optLong("aiAnalyzedAt", o.optLong("analyzedAtMs", 0L))
        if (analyzedAt <= 0L && genres.isEmpty() && actors.isEmpty() && actresses.isEmpty() && director.isBlank() && singers.isEmpty()) {
            return null
        }
        return AnalyzedSongMetadata(
            genres = genres,
            singers = singers,
            actors = actors,
            actresses = actresses,
            musicDirector = director,
            movie = o.optString("movie", o.optString("album")).trim(),
            year = o.optInt("year", 0),
            language = o.optString("language").trim(),
            analyzedAtMs = if (analyzedAt > 0L) analyzedAt else System.currentTimeMillis()
        )
    }

    fun saveLocalSongEnrichment(context: Context, title: String, album: String, meta: AnalyzedSongMetadata) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(prefs.getString(KEY_ENRICHED_META, "{}").orEmpty()) }.getOrElse { JSONObject() }
        val key = enrichmentKey(title, album)
        val titleOnlyKey = SongMetaAiAnalyzer.normalizedSongNameKey(title)
        val enc = encodeAnalyzedMeta(meta)
        root.put(key, enc)
        if (titleOnlyKey.isNotBlank() && !root.has(titleOnlyKey)) {
            root.put(titleOnlyKey, enc)
        }
        prefs.edit().putString(KEY_ENRICHED_META, root.toString()).apply()
    }

    fun loadAllLocalSongEnrichments(context: Context): Map<String, AnalyzedSongMetadata> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(prefs.getString(KEY_ENRICHED_META, "{}").orEmpty()) }.getOrNull() ?: return emptyMap()
        val out = mutableMapOf<String, AnalyzedSongMetadata>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            decodeAnalyzedMeta(root.optJSONObject(k))?.let { out[k] = it }
        }
        return out
    }

    fun lookupLocalSongEnrichment(
        enrichments: Map<String, AnalyzedSongMetadata>,
        title: String,
        album: String
    ): AnalyzedSongMetadata? =
        enrichments[enrichmentKey(title, album)]
            ?: enrichments[SongMetaAiAnalyzer.normalizedSongNameKey(title)]

    /**
     * Atomically upserts a song into every separate Firebase Smart Playlist node:
     *   /smart_playlists/genres/<slug>
     *   /smart_playlists/actors/<slug>
     *   /smart_playlists/actresses/<slug>
     *   /smart_playlists/directors/<slug>
     *   /smart_playlists/singers/<slug>
     * Uses normalized song name as the map key inside each playlist so ZERO duplicate song names
     * can exist in any playlist!
     */
    fun upsertSongIntoSmartPlaylistsSync(
        context: Context,
        songKey: String,
        title: String,
        album: String,
        artist: String,
        year: Int,
        meta: AnalyzedSongMetadata
    ): Int {
        val cfg = loadConfig(context)
        if (!cfg.canWrite) return 0
        val songNameKey = sanitizeKey(SongMetaAiAnalyzer.normalizedSongNameKey(title))
        if (songNameKey.isBlank()) return 0

        val songEntryJson = JSONObject().apply {
            put("songKey", songKey)
            put("title", title)
            put("album", album)
            put("artist", artist)
            put("year", year)
            put("language", meta.language)
            put("genres", JSONArray().apply { meta.genres.forEach { put(it) } })
            put("actors", JSONArray().apply { meta.actors.forEach { put(it) } })
            put("actresses", JSONArray().apply { meta.actresses.forEach { put(it) } })
            put("musicDirector", meta.musicDirector)
            put("singers", JSONArray().apply { meta.singers.forEach { put(it) } })
            put("updatedAt", System.currentTimeMillis())
        }.toString()

        val targets = linkedSetOf<Pair<String, String>>()
        meta.genres.forEach { g -> g.trim().takeIf { it.length >= 2 }?.let { targets.add("genres" to it) } }
        meta.actors.forEach { a -> a.trim().takeIf { it.length >= 2 }?.let { targets.add("actors" to SongMetaAiAnalyzer.canonicalPersonName(it)) } }
        meta.actresses.forEach { a -> a.trim().takeIf { it.length >= 2 }?.let { targets.add("actresses" to SongMetaAiAnalyzer.canonicalPersonName(it)) } }
        meta.musicDirector.trim().takeIf { it.length >= 2 }?.let { targets.add("directors" to SongMetaAiAnalyzer.canonicalPersonName(it)) }
        meta.singers.forEach { s -> s.trim().takeIf { it.length >= 2 }?.let { targets.add("singers" to SongMetaAiAnalyzer.canonicalPersonName(it)) } }

        var written = 0
        for ((category, displayName) in targets) {
            val slug = sanitizeKey(displayName.lowercase())
            if (slug.isBlank()) continue
            val okSong = runCatching {
                val url = buildNodeUrl(cfg, "smart_playlists/$category/$slug/songs/$songNameKey")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    doOutput = true
                    connectTimeout = 7000
                    readTimeout = 9000
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
                conn.outputStream.use { it.write(songEntryJson.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                conn.disconnect()
                if (code in 200..299) {
                    recordUsage(context, isWrite = true)
                    true
                } else false
            }.getOrDefault(false)

            if (okSong) {
                runCatching {
                    val headerJson = JSONObject().apply {
                        put("name", displayName)
                        put("category", category)
                        put("updatedAt", System.currentTimeMillis())
                    }.toString()
                    val url = buildNodeUrl(cfg, "smart_playlists/$category/$slug")
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "PATCH"
                        doOutput = true
                        connectTimeout = 6000
                        readTimeout = 8000
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    }
                    conn.outputStream.use { it.write(headerJson.toByteArray(Charsets.UTF_8)) }
                    conn.responseCode
                    conn.disconnect()
                }
                written++
            }
        }
        return written
    }

    /**
     * Fetches all Firebase Smart Playlists (`/smart_playlists.json`) — works for both Owner and Read-Only users!
     */
    suspend fun fetchSmartPlaylists(context: Context): List<FirebaseSmartPlaylist> = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (!cfg.isConfigured) return@withContext emptyList()
        runCatching {
            val url = buildNodeUrl(cfg, "smart_playlists")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 11_000
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else ""
            conn.disconnect()
            if (code !in 200..299 || body.isBlank() || body.trim() == "null") return@runCatching emptyList()
            recordUsage(context, isWrite = false, bytesDownloaded = body.toByteArray(Charsets.UTF_8).size.toLong())
            val root = JSONObject(body)
            val playlists = mutableListOf<FirebaseSmartPlaylist>()
            val categories = listOf("genres", "actors", "actresses", "directors", "singers")
            for (cat in categories) {
                val catObj = root.optJSONObject(cat) ?: continue
                val slugKeys = catObj.keys()
                while (slugKeys.hasNext()) {
                    val slug = slugKeys.next()
                    val plObj = catObj.optJSONObject(slug) ?: continue
                    val name = plObj.optString("name").ifBlank { slug.replace('_', ' ') }.trim()
                    val songsObj = plObj.optJSONObject("songs") ?: continue
                    val seenSongNames = mutableSetOf<String>()
                    val tracks = mutableListOf<FirebaseSmartPlaylistSong>()
                    val sKeys = songsObj.keys()
                    while (sKeys.hasNext()) {
                        val sk = sKeys.next()
                        val so = songsObj.optJSONObject(sk) ?: continue
                        val sTitle = so.optString("title").trim()
                        if (sTitle.isBlank()) continue
                        val dedupKey = SongMetaAiAnalyzer.normalizedSongNameKey(sTitle)
                        if (!seenSongNames.add(dedupKey)) continue
                        fun jArr(k: String): List<String> {
                            val a = so.optJSONArray(k) ?: return emptyList()
                            return buildList {
                                for (idx in 0 until a.length()) {
                                    a.optString(idx).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                                }
                            }
                        }
                        tracks.add(
                            FirebaseSmartPlaylistSong(
                                songNameKey = dedupKey,
                                songKey = so.optString("songKey").trim(),
                                title = sTitle,
                                album = so.optString("album").trim(),
                                artist = so.optString("artist").trim(),
                                year = so.optInt("year", 0),
                                language = so.optString("language").trim(),
                                genres = jArr("genres"),
                                actors = jArr("actors"),
                                actresses = jArr("actresses"),
                                musicDirector = so.optString("musicDirector").trim(),
                                singers = jArr("singers")
                            )
                        )
                    }
                    if (tracks.isNotEmpty()) {
                        playlists.add(
                            FirebaseSmartPlaylist(
                                category = cat,
                                slug = slug,
                                name = name,
                                songs = tracks,
                                updatedAtMs = plObj.optLong("updatedAt", 0L)
                            )
                        )
                    }
                }
            }
            playlists
        }.getOrDefault(emptyList())
    }

    /**
     * Deletes a single song entry from Firebase `/songs/<key>.json` by exact node key / uniqueId
     * (and if neither matches directly, scans `/songs.json` to remove ONLY exact matching `fileId`
     * or `uniqueId` — NEVER deleting a sibling song B just because it shares the same title!).
     */
    fun deleteSongRecordExactSync(
        context: Context,
        fbKey: String,
        uniqueId: String,
        fileId: String
    ): Pair<Boolean, String> {
        val cfg = loadConfig(context)
        if (!cfg.isConfigured) return false to "Firebase not configured"
        if (!cfg.canWrite || cfg.isImportedMasked) {
            return false to "Only the owner can delete songs from Firebase"
        }
        val candidateKeys = buildList {
            fbKey.trim().takeIf { it.isNotBlank() }?.let { add(sanitizeKey(it)) }
            uniqueId.trim().takeIf { it.isNotBlank() }?.let { add(sanitizeKey(it)) }
        }.distinct()

        fun httpDeleteKey(key: String): Boolean = runCatching {
            val url = buildNodeUrl(cfg, "songs/$key")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 8000
                readTimeout = 10000
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                recordUsage(context, isWrite = true)
                true
            } else false
        }.getOrDefault(false)

        var deletedAny = false
        for (k in candidateKeys) {
            if (httpDeleteKey(k)) deletedAny = true
        }

        // Extra safety: also check for any cloned Firebase key storing the EXACT same fileId or uniqueId
        // (never matches by title, so sibling song B with a different fileId stays 100% safe!)
        if (fileId.isNotBlank() || uniqueId.isNotBlank()) {
            runCatching {
                val url = buildNodeUrl(cfg, "songs")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 12000
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else ""
                conn.disconnect()
                if (code in 200..299 && body.isNotBlank() && body.trim() != "null") {
                    recordUsage(context, isWrite = false, bytesDownloaded = body.toByteArray(Charsets.UTF_8).size.toLong())
                    val root = JSONObject(body)
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val rk = keys.next()
                        if (rk in candidateKeys) continue
                        val o = root.optJSONObject(rk) ?: continue
                        val rFileId = o.optString("fileId").trim()
                        val rUnique = o.optString("uniqueId").trim()
                        val matchExact = (fileId.isNotBlank() && rFileId == fileId) ||
                            (uniqueId.isNotBlank() && rUnique == uniqueId)
                        if (matchExact && httpDeleteKey(rk)) {
                            deletedAny = true
                        }
                    }
                }
            }
        }
        return if (deletedAny) true to "Deleted from Firebase ✓"
        else false to "Could not find or delete record in Firebase"
    }

    /**
     * Deletes a single song entry from Firebase `/songs/<key>.json` (used when upgrading a lower-quality
     * Telegram song like AAC → Lossless so the old file_id record is replaced cleanly).
     */
    fun deleteSongRecordSync(context: Context, uniqueKey: String): Boolean {
        val cfg = loadConfig(context)
        if (!cfg.canWrite || cfg.isImportedMasked || uniqueKey.isBlank()) return false
        val safeKey = sanitizeKey(uniqueKey)
        return runCatching {
            val url = buildNodeUrl(cfg, "songs/$safeKey")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 8000
                readTimeout = 10000
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                recordUsage(context, isWrite = true)
                true
            } else false
        }.getOrDefault(false)
    }

    /**
     * Pushes ALL locally cached Telegram tracks (with their part 1..N file_ids) into Firebase.
     * Requires OWNER_READ_WRITE mode.
     */
    suspend fun pushAllTelegramSongsToFirebase(
        context: Context,
        geminiApiKey: String = "",
        selectedGeminiModel: String = SmartMetadataScanner.MODEL_AUTO,
        onProgress: (String) -> Unit = {}
    ): FirebaseSyncResult =
        withContext(Dispatchers.IO) {
            val cfg = loadConfig(context)
            if (!cfg.isConfigured) {
                return@withContext FirebaseSyncResult(false, 0, "Enter your Firebase Database URL first.")
            }
            if (!cfg.canWrite) {
                return@withContext FirebaseSyncResult(false, 0, "Switch mode to Owner · Read & Write to push songs.")
            }
            val arr = TelegramChannelStore.getRawCachedTracksArray(context)
            if (arr.length() == 0) {
                return@withContext FirebaseSyncResult(false, 0, "No Telegram songs synced yet to push.")
            }

            val prefs = context.getSharedPreferences("smart_scan_prefs", Context.MODE_PRIVATE)
            val effectiveKey = geminiApiKey.trim().ifBlank { SecureKeyVault.getSecret(context, prefs, "gemini_api_key") }
            val effectiveModel = selectedGeminiModel.ifBlank {
                prefs.getString("selected_gemini_model", SmartMetadataScanner.MODEL_AUTO) ?: SmartMetadataScanner.MODEL_AUTO
            }

            val existingEnrichments = loadAllLocalSongEnrichments(context)
            var pushed = 0
            var organized = 0
            var lastErr = ""
            val total = arr.length()
            for (i in 0 until total) {
                val o = arr.optJSONObject(i) ?: continue
                val fileId = o.optString("fileId")
                if (fileId.isBlank()) continue
                val title = o.optString("title")
                val artist = o.optString("artist")
                val albumArtist = o.optString("albumArtist")
                val album = o.optString("album")
                val genre = o.optString("genre")
                val year = o.optInt("year", 0)
                onProgress("AI organizing & syncing ${i + 1}/$total…")

                val existingMeta = decodeAnalyzedMeta(o) ?: existingEnrichments[enrichmentKey(title, album)]
                val analyzedMeta = if (existingMeta != null && existingMeta.hasStructuredData) {
                    existingMeta
                } else {
                    runCatching {
                        SongMetaAiAnalyzer.analyzeSong(
                            title = title,
                            artist = artist,
                            albumArtist = albumArtist,
                            album = album,
                            year = year,
                            genre = genre,
                            geminiApiKey = effectiveKey,
                            selectedModel = effectiveModel
                        )
                    }.getOrNull()
                }
                if (analyzedMeta != null && analyzedMeta.hasStructuredData) {
                    o.put("genres", JSONArray().apply { analyzedMeta.genres.forEach { put(it) } })
                    o.put("singers", JSONArray().apply { analyzedMeta.singers.forEach { put(it) } })
                    o.put("actors", JSONArray().apply { analyzedMeta.actors.forEach { put(it) } })
                    o.put("actresses", JSONArray().apply { analyzedMeta.actresses.forEach { put(it) } })
                    if (analyzedMeta.musicDirector.isNotBlank()) o.put("musicDirector", analyzedMeta.musicDirector)
                    if (analyzedMeta.language.isNotBlank()) o.put("language", analyzedMeta.language)
                    o.put("aiAnalyzedAt", analyzedMeta.analyzedAtMs)
                    organized++
                }

                val chunkArr = o.optJSONArray("chunkFileIds")
                val chunks = buildList {
                    if (chunkArr != null) {
                        for (c in 0 until chunkArr.length()) {
                            chunkArr.optString(c).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                    if (isEmpty()) add(fileId)
                }
                val (ok, msg) = publishSongRecordSync(
                    context = context,
                    uniqueKey = o.optString("uniqueId").ifBlank { fileId },
                    fileId = fileId,
                    chunkFileIds = chunks,
                    title = title,
                    artist = artist,
                    albumArtist = albumArtist,
                    album = album,
                    fileName = o.optString("fileName"),
                    mime = o.optString("mime"),
                    sizeBytes = o.optLong("size", 0L),
                    durationMs = o.optLong("durationMs", 0L),
                    genre = genre,
                    year = year,
                    thumbFileId = o.optString("thumbFileId"),
                    artUrl = o.optString("artUrl"),
                    analyzedMeta = analyzedMeta
                )
                if (ok) pushed++ else lastErr = msg
            }

            // Persist enriched fields back into TelegramChannelStore cache so repeat syncs skip re-analyzing
            if (organized > 0) {
                TelegramChannelStore.saveRawCachedTracksArray(context, arr)
            }

            if (pushed > 0) {
                saveConfig(context, cfg.copy(lastSyncCount = pushed))
                FirebaseSyncResult(
                    true,
                    pushed,
                    "Synced $pushed ${if (pushed == 1) "song" else "songs"} + $organized AI playlists to Firebase ✓"
                )
            } else {
                FirebaseSyncResult(false, 0, lastErr.ifBlank { "Could not publish songs to Firebase" })
            }
        }

    /**
     * Fetches the shared song catalog (metadata + all Telegram part IDs) from Firebase Realtime Database
     * and merges them directly into TelegramChannelStore so songs appear & stream immediately!
     */
    suspend fun syncCatalogFromFirebase(context: Context): FirebaseSyncResult =
        withContext(Dispatchers.IO) {
            val cfg = loadConfig(context)
            if (!cfg.isConfigured) {
                return@withContext FirebaseSyncResult(false, 0, "Enter your Firebase Database URL first.")
            }
            runCatching {
                val url = buildNodeUrl(cfg, "songs")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 12000
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                conn.disconnect()
                if (code !in 200..299) {
                    return@withContext FirebaseSyncResult(false, 0, "Firebase read failed (HTTP $code): ${body.take(120)}")
                }
                recordUsage(context, isWrite = false, bytesDownloaded = body.toByteArray(Charsets.UTF_8).size.toLong())
                if (body.isBlank() || body.trim() == "null") {
                    TelegramChannelStore.upsertFirebaseTracks(context, emptyList(), pruneMissingFirebaseRows = true)
                    pruneOrphanManualDiscoverLinks(context)
                    clearAiMatchCache()
                    saveConfig(context, cfg.copy(lastSyncCount = 0))
                    return@withContext FirebaseSyncResult(true, 0, "Connected — 0 songs in Firebase catalog yet.")
                }

                val root = JSONObject(body)
                val parsedTracks = mutableListOf<JSONObject>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val o = root.optJSONObject(k) ?: continue
                    val fileId = o.optString("fileId").trim()
                    if (fileId.isBlank()) continue
                    val uniqueId = o.optString("uniqueId").ifBlank { k }
                    val chunkArr = o.optJSONArray("chunkFileIds")
                    val normalizedChunks = JSONArray().apply {
                        if (chunkArr != null && chunkArr.length() > 0) {
                            for (i in 0 until chunkArr.length()) {
                                chunkArr.optString(i).takeIf { it.isNotBlank() }?.let { put(it) }
                            }
                        }
                        if (length() == 0) put(fileId)
                    }
                    val stableNegId = -((uniqueId.hashCode().toLong() and 0x7FFFFFFFL) + 10_000L)
                    parsedTracks.add(JSONObject().apply {
                        put("id", stableNegId)
                        put("fbKey", k)
                        put("uniqueId", uniqueId)
                        put("fileId", normalizedChunks.optString(0, fileId))
                        put("chunkFileIds", normalizedChunks)
                        put("title", o.optString("title", "Unknown Song"))
                        put("artist", o.optString("artist", "Unknown Artist"))
                        put("albumArtist", o.optString("albumArtist", o.optString("artist", "Unknown Artist")))
                        put("album", o.optString("album", ""))
                        put("fileName", o.optString("fileName", "${o.optString("title", "song")}.mp3"))
                        put("mime", o.optString("mime", "audio/mpeg"))
                        put("size", o.optLong("size", 0L))
                        put("durationMs", o.optLong("durationMs", 0L))
                        put("addedSec", o.optLong("updatedAt", System.currentTimeMillis()) / 1000L)
                        put("genre", o.optString("genre", "Music"))
                        put("year", o.optInt("year", 0))
                        o.optString("thumbFileId").takeIf { it.isNotBlank() }?.let { put("thumbFileId", it) }
                        o.optString("artUrl").takeIf { it.isNotBlank() }?.let { put("artUrl", it) }
                        o.optJSONArray("genres")?.let { put("genres", it) }
                        o.optJSONArray("singers")?.let { put("singers", it) }
                        o.optJSONArray("actors")?.let { put("actors", it) }
                        o.optJSONArray("actresses")?.let { put("actresses", it) }
                        o.optString("musicDirector").takeIf { it.isNotBlank() }?.let { put("musicDirector", it) }
                        o.optString("language").takeIf { it.isNotBlank() }?.let { put("language", it) }
                        o.optLong("aiAnalyzedAt", 0L).takeIf { it > 0L }?.let { put("aiAnalyzedAt", it) }
                        put("metadataLocked", true)
                        put("fromFirebase", true)
                    })
                    decodeAnalyzedMeta(o)?.let { meta ->
                        saveLocalSongEnrichment(context, o.optString("title"), o.optString("album"), meta)
                    }
                }

                val mergedCount = TelegramChannelStore.upsertFirebaseTracks(
                    context,
                    parsedTracks,
                    pruneMissingFirebaseRows = true
                )
                pruneOrphanManualDiscoverLinks(context)
                clearAiMatchCache()
                saveConfig(context, cfg.copy(lastSyncCount = mergedCount))
                FirebaseSyncResult(
                    true,
                    mergedCount,
                    "Synced $mergedCount ${if (mergedCount == 1) "song" else "songs"} from Firebase ✓"
                )
            }.getOrElse { ex ->
                FirebaseSyncResult(false, 0, ex.message ?: "Could not connect to Firebase")
            }
        }

    /**
     * Submits a song request from a Read-Only friend to `/requests/<key>.json` in Firebase.
     * Stores full song metadata (title, artist, album/movie, year, genre, duration, artwork, music director).
     */
    suspend fun submitSongRequest(
        context: Context,
        track: GlobalTrack,
        requestedBy: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (!cfg.isConfigured) {
            return@withContext false to "Firebase is not configured yet — ask your friend to share the .amo file."
        }
        val safeKey = sanitizeKey("${track.title}_${track.album}_${track.artist}")
        val myClientId = getOrCreateClientId(context)
        val payload = JSONObject().apply {
            put("key", safeKey)
            put("trackId", track.trackId)
            put("title", track.title)
            put("artist", track.artist)
            put("album", track.album)
            put("collectionId", track.collectionId)
            if (track.year != null) put("year", track.year)
            put("genre", track.genre)
            put("durationMs", track.durationMs)
            if (!track.artworkUrl.isNullOrBlank()) put("artworkUrl", track.artworkUrl)
            if (!track.previewUrl.isNullOrBlank()) put("previewUrl", track.previewUrl)
            if (!track.musicDirectorHint.isNullOrBlank()) put("musicDirector", track.musicDirectorHint)
            put("requestedBy", requestedBy.ifBlank { "Friend" })
            put("requesterClientId", myClientId)
            put("requestedAt", System.currentTimeMillis())
        }.toString()

        runCatching {
            val url = "${cfg.cleanBaseUrl}/requests/$safeKey.json" +
                if (cfg.apiKeyOrToken.isNotBlank()) "?auth=${URLEncoder.encode(cfg.apiKeyOrToken.trim(), "UTF-8")}" else ""
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                recordUsage(context, isWrite = true)
                true to "Requested \"${track.title}\" ✓"
            } else {
                false to "Request failed (HTTP $code): allow write on /requests in Firebase Rules."
            }
        }.getOrElse { ex ->
            false to (ex.message ?: "Could not send request")
        }
    }

    /**
     * Fetches all pending song requests from `/requests.json` in Firebase (sorted newest first).
     */
    suspend fun fetchSongRequests(context: Context): List<SongRequestEntry> = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (!cfg.isConfigured) return@withContext emptyList()
        runCatching {
            val url = buildNodeUrl(cfg, "requests")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else ""
            conn.disconnect()
            if (code !in 200..299 || body.isBlank() || body.trim() == "null") return@runCatching emptyList()
            recordUsage(context, isWrite = false, bytesDownloaded = body.toByteArray(Charsets.UTF_8).size.toLong())
            val root = JSONObject(body)
            val list = mutableListOf<SongRequestEntry>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = root.optJSONObject(k) ?: continue
                val title = o.optString("title").trim()
                if (title.isBlank()) continue
                list.add(
                    SongRequestEntry(
                        key = o.optString("key").ifBlank { k },
                        track = GlobalTrack(
                            trackId = o.optLong("trackId", -(kotlin.math.abs(k.hashCode().toLong()) + 2_000_000_000L)),
                            title = title,
                            artist = o.optString("artist", "Unknown Artist"),
                            album = o.optString("album", ""),
                            collectionId = o.optLong("collectionId", 0L),
                            year = o.optInt("year", 0).takeIf { it > 0 },
                            genre = o.optString("genre", "Music"),
                            durationMs = o.optLong("durationMs", 0L),
                            artworkUrl = o.optString("artworkUrl").takeIf { it.isNotBlank() },
                            previewUrl = o.optString("previewUrl").takeIf { it.isNotBlank() },
                            musicDirectorHint = o.optString("musicDirector").takeIf { it.isNotBlank() }
                        ),
                        requestedBy = o.optString("requestedBy", "Friend"),
                        requestedAtMs = o.optLong("requestedAt", 0L)
                    )
                )
            }
            list.sortedByDescending { it.requestedAtMs }
        }.getOrDefault(emptyList())
    }

    suspend fun deleteSongRequest(context: Context, key: String): Boolean = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (!cfg.isConfigured || key.isBlank()) return@withContext false
        runCatching {
            val url = buildNodeUrl(cfg, "requests/$key")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 7000
                readTimeout = 9000
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) recordUsage(context, isWrite = true)
            code in 200..299
        }.getOrDefault(false)
    }

    suspend fun clearAllSongRequests(context: Context): Boolean = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (!cfg.isConfigured) return@withContext false
        runCatching {
            val url = buildNodeUrl(cfg, "requests")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 7000
                readTimeout = 9000
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) recordUsage(context, isWrite = true)
            code in 200..299
        }.getOrDefault(false)
    }

    /**
     * Registers a ONE-TIME `.amo` invite token under `/invites/<inviteId>.json` in the Owner's
     * Firebase database (`status: "created"`). When the first recipient imports the `.amo` file,
     * the token is verified and immediately DELETED so forwarding the same `.amo` file fails!
     */
    fun createOneTimeInviteSync(context: Context, permissionLabel: String): Pair<String, String>? {
        val cfg = loadConfig(context)
        if (!cfg.canWrite) return null
        val inviteId = java.util.UUID.randomUUID().toString().replace("-", "").take(20)
        val payload = JSONObject().apply {
            put("status", "created")
            put("permission", permissionLabel)
            put("createdAt", System.currentTimeMillis())
        }.toString()
        val ok = runCatching {
            val url = buildNodeUrl(cfg, "invites/$inviteId")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 7000
                readTimeout = 9000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                recordUsage(context, isWrite = true)
                true
            } else false
        }.getOrDefault(false)
        return if (ok) inviteId to cfg.cleanBaseUrl else null
    }

    /**
     * Verifies that a one-time `.amo` invite still exists in Firebase (`status == "created"`),
     * then immediately REMOVES it so nobody else can reuse the same `.amo` file!
     */
    fun verifyAndConsumeOneTimeInviteSync(
        inviteDbUrl: String,
        inviteId: String,
        authToken: String = ""
    ): Pair<Boolean, String> {
        val base = inviteDbUrl.trim().removeSuffix("/").removeSuffix(".json").removeSuffix("/")
        val cleanId = inviteId.trim().replace(Regex("""[^a-zA-Z0-9_-]"""), "")
        if (!base.startsWith("https://") || cleanId.length < 8) {
            return false to "Invalid one-time invite inside .amo file."
        }
        val queryAuth = if (authToken.isNotBlank()) "?auth=${URLEncoder.encode(authToken.trim(), "UTF-8")}" else ""
        val nodeUrl = "$base/invites/$cleanId.json$queryAuth"

        return runCatching {
            // 1. Check invite exists and status == "created"
            val getConn = (URL(nodeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 9000
                setRequestProperty("Accept", "application/json")
            }
            val getCode = getConn.responseCode
            val body = if (getCode in 200..299) getConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else ""
            getConn.disconnect()

            if (getCode !in 200..299) {
                return@runCatching false to "Could not verify invite in Firebase (HTTP $getCode). Check internet & /invites rule."
            }
            if (body.isBlank() || body.trim() == "null") {
                return@runCatching false to "This .amo file was already used or revoked by the owner — no keys imported."
            }
            val status = runCatching { JSONObject(body).optString("status") }.getOrDefault("")
            if (!status.equals("created", ignoreCase = true)) {
                return@runCatching false to "This .amo invite is no longer valid — no keys imported."
            }

            // 2. Burn/remove the invite row immediately so forwarding this .amo file fails!
            val delConn = (URL(nodeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 7000
                readTimeout = 9000
            }
            val delCode = delConn.responseCode
            delConn.disconnect()
            if (delCode !in 200..299) {
                return@runCatching false to "Could not consume one-time invite (HTTP $delCode) — check Firebase /invites write rule."
            }
            true to "One-time invite verified & activated ✓"
        }.getOrElse {
            false to "Internet connection required to verify this one-time .amo file."
        }
    }

    private const val KEY_CLIENT_ID = "stable_client_device_id"

    fun getOrCreateClientId(context: Context): String {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = sp.getString(KEY_CLIENT_ID, "").orEmpty().trim()
        if (existing.isNotBlank()) return existing
        val created = "u_" + java.util.UUID.randomUUID().toString().replace("-", "").take(20)
        sp.edit().putString(KEY_CLIENT_ID, created).apply()
        return created
    }

    fun clearConfig(context: Context) {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val keepClientId = sp.getString(KEY_CLIENT_ID, null)
        sp.edit().clear().apply {
            if (!keepClientId.isNullOrBlank()) putString(KEY_CLIENT_ID, keepClientId)
        }.apply()
    }

    /**
     * Checks whether this device was revoked by the Owner (`status == "revoked"`) and otherwise
     * upserts the user's latest live profile under `/users/<clientId>.json`.
     * Returns `"revoked"`, `"active"`, or `"skipped"`.
     */
    suspend fun syncMyUserProfile(
        context: Context,
        forceReactivate: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (!cfg.isConfigured) return@withContext "skipped"
        val clientId = getOrCreateClientId(context)
        val baseUrl = "${cfg.cleanBaseUrl}/users/${URLEncoder.encode(clientId, "UTF-8")}.json"
        val authUrl = if (cfg.apiKeyOrToken.isNotBlank()) {
            "$baseUrl?auth=${URLEncoder.encode(cfg.apiKeyOrToken.trim(), "UTF-8")}"
        } else {
            baseUrl
        }
        val nodeUrl = authUrl

        // ONLY true Owners (not imported Read-Write friends!) are excluded from Manage Users!
        val isTrueOwner = cfg.canWrite && !cfg.isImportedMasked
        if (isTrueOwner) {
            runCatching {
                val delConn = (URL(nodeUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "DELETE"
                    connectTimeout = 5000
                    readTimeout = 7000
                }
                delConn.responseCode
                delConn.disconnect()
            }
            return@withContext "owner"
        }

        // 1. Unless activating a brand-new .amo invite, verify the owner didn't revoke this device!
        if (!forceReactivate) {
            val checkStatus = runCatching {
                val conn = (URL(nodeUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 8000
                }
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
                conn.disconnect()
                if (code in 200..299 && body.isNotBlank() && body.trim() != "null") {
                    JSONObject(body).optString("status")
                } else ""
            }.getOrDefault("")
            if (checkStatus.equals("revoked", ignoreCase = true)) {
                return@withContext "revoked"
            }
        }

        // 2. Push the latest live profile fields so renames/edits reflect immediately for the owner!
        val profile = UserProfileStore.load(context)
        val deviceModel = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        val payload = JSONObject().apply {
            put("clientId", clientId)
            put("displayName", profile.displayName.ifBlank { deviceModel.ifBlank { "Friend" } })
            put("email", profile.email)
            put("phone", profile.phone)
            put("language", profile.preferredLanguage)
            put("locationCountry", profile.locationCountry)
            put("cityOrState", profile.cityOrState)
            put("accessMode", cfg.mode.label)
            put("deviceModel", deviceModel)
            put("status", "active")
            put("lastSeenMs", System.currentTimeMillis())
        }.toString()

        fun putProfileJson(targetUrl: String): Int = runCatching {
            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 6000
                readTimeout = 9000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            java.io.OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val code = conn.responseCode
            conn.disconnect()
            code
        }.getOrDefault(-1)

        var httpCode = putProfileJson(nodeUrl)
        // If auth token was rejected (e.g. friend has public-write /users rule), retry cleanly without ?auth=
        if ((httpCode == 401 || httpCode == 403) && nodeUrl != baseUrl) {
            httpCode = putProfileJson(baseUrl)
        }
        when {
            httpCode in 200..299 -> "active"
            httpCode == 401 || httpCode == 403 -> "denied"
            else -> "skipped"
        }
    }

    suspend fun fetchActiveUsers(context: Context): List<RegisteredUserEntry> = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (!cfg.isConfigured) return@withContext emptyList()
        val myClientId = getOrCreateClientId(context)
        val byClientId = LinkedHashMap<String, RegisteredUserEntry>()
        val authQuery = if (cfg.apiKeyOrToken.isNotBlank() && cfg.canWrite) {
            "?auth=${URLEncoder.encode(cfg.apiKeyOrToken.trim(), "UTF-8")}"
        } else ""

        // 1. Primary source: /users.json
        runCatching {
            val conn = (URL("${cfg.cleanBaseUrl}/users.json$authQuery").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 10_000
            }
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
            conn.disconnect()
            if (code !in 200..299 || body.isBlank() || body.trim() == "null") return@runCatching
            val root = JSONObject(body)
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val status = obj.optString("status", "active")
                val cid = obj.optString("clientId", key)
                val access = obj.optString("accessMode", "Public · Read Only")
                // Never show revoked users OR the Owner's own phone in Manage Users!
                if (status.equals("revoked", ignoreCase = true)) continue
                if (cid == myClientId || access.startsWith("Owner", ignoreCase = true)) continue
                byClientId[cid] = RegisteredUserEntry(
                    clientId = cid,
                    displayName = obj.optString("displayName", "Unnamed User").ifBlank { "Unnamed User" },
                    email = obj.optString("email", ""),
                    phone = obj.optString("phone", ""),
                    language = obj.optString("language", "All"),
                    locationCountry = obj.optString("locationCountry", ""),
                    cityOrState = obj.optString("cityOrState", ""),
                    accessMode = access,
                    deviceModel = obj.optString("deviceModel", ""),
                    status = status,
                    lastSeenMs = obj.optLong("lastSeenMs", 0L)
                )
            }
        }

        // 2. Safety fallback: discover friends from /requests.json if /users write rule was blocked on their device
        runCatching {
            val conn = (URL("${cfg.cleanBaseUrl}/requests.json$authQuery").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
            }
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
            conn.disconnect()
            if (code !in 200..299 || body.isBlank() || body.trim() == "null") return@runCatching
            val root = JSONObject(body)
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = root.optJSONObject(k) ?: continue
                val rName = obj.optString("requestedBy").trim()
                val rCid = obj.optString("requesterClientId").trim().ifBlank {
                    "req_" + rName.lowercase().replace(Regex("[^a-z0-9]"), "").take(16)
                }
                if (rName.isBlank() || rCid == myClientId || rCid in byClientId) continue
                byClientId[rCid] = RegisteredUserEntry(
                    clientId = rCid,
                    displayName = rName,
                    accessMode = "Public · Read Only",
                    status = "active",
                    lastSeenMs = obj.optLong("requestedAt", 0L)
                )
            }
        }

        byClientId.values.sortedByDescending { it.lastSeenMs }
    }

    suspend fun revokeUser(context: Context, clientId: String): Boolean = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (!cfg.canWrite || clientId.isBlank()) return@withContext false
        val baseUrl = "${cfg.cleanBaseUrl}/users/${URLEncoder.encode(clientId, "UTF-8")}.json"
        val nodeUrl = if (cfg.apiKeyOrToken.isNotBlank()) {
            "$baseUrl?auth=${URLEncoder.encode(cfg.apiKeyOrToken.trim(), "UTF-8")}"
        } else {
            baseUrl
        }
        val body = JSONObject().apply {
            put("status", "revoked")
            put("revokedAtMs", System.currentTimeMillis())
        }.toString()
        runCatching {
            val conn = (URL(nodeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "PATCH"
                doOutput = true
                connectTimeout = 7000
                readTimeout = 9000
                setRequestProperty("Content-Type", "application/json")
            }
            java.io.OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..299
        }.getOrDefault(false)
    }

    /**
     * Matches a Discover/Request `GlobalTrack` against ALL cloud songs (Telegram Channel AND OneDrive).
     * Prefers Telegram if both exist; avoids wrong-movie collisions when both specify different albums.
     */
    private const val KEY_MANUAL_LINKS = "manual_discover_tg_links_json"

    fun loadManualDiscoverLinks(context: Context): Map<String, String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MANUAL_LINKS, "{}").orEmpty()
        return runCatching {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k).trim()
                if (k.isNotBlank() && v.isNotBlank()) map[k] = v
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun saveManualDiscoverLink(context: Context, track: GlobalTrack, cloudSong: Song): Map<String, String> {
        val linkKey = buildRequestKey(track)
        val cloudRef = cloudSong.telegramFileId?.takeIf { it.isNotBlank() } ?: cloudSong.id.toString()
        val updated = loadManualDiscoverLinks(context).toMutableMap()
        updated[linkKey] = cloudRef
        val obj = JSONObject()
        updated.forEach { (k, v) -> obj.put(k, v) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_MANUAL_LINKS, obj.toString())
            .apply()
        return updated
    }

    /** Clears manual Discover links pointing to a deleted cloud song so Play/Insert resets cleanly. */
    fun removeManualDiscoverLinksForCloudRef(
        context: Context,
        fileId: String,
        songId: Long,
        uniqueId: String
    ): Map<String, String> {
        val refs = buildSet {
            fileId.trim().takeIf { it.isNotBlank() }?.let { add(it) }
            if (songId != 0L) add(songId.toString())
            uniqueId.trim().takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val current = loadManualDiscoverLinks(context)
        val filtered = current.filterValues { it !in refs }
        if (filtered.size != current.size) {
            val obj = JSONObject()
            filtered.forEach { (k, v) -> obj.put(k, v) }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_MANUAL_LINKS, obj.toString())
                .apply()
        }
        clearAiMatchCache()
        return filtered
    }

    private fun pruneOrphanManualDiscoverLinks(context: Context) {
        val current = loadManualDiscoverLinks(context)
        if (current.isEmpty()) return
        val liveRefs = mutableSetOf<String>()
        val arr = TelegramChannelStore.getRawCachedTracksArray(context)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            o.optString("fileId").trim().takeIf { it.isNotBlank() }?.let { liveRefs.add(it) }
            o.optString("uniqueId").trim().takeIf { it.isNotBlank() }?.let { liveRefs.add(it) }
            val oid = o.optLong("id", 0L)
            if (oid != 0L) liveRefs.add(oid.toString())
        }
        val kept = current.filterValues { it in liveRefs }
        if (kept.size != current.size) {
            val obj = JSONObject()
            kept.forEach { (k, v) -> obj.put(k, v) }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_MANUAL_LINKS, obj.toString())
                .apply()
        }
    }

    private val aiCloudMatchCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val COMPILATION_ALBUM_REGEX = Regex(
        """\b(?:best\s+of|hits|essentials?|greatest|collection|evergreen|top\s+\d+|playlist|super\s*hits?|melodies|anthology|favou?rites?|all[- ]?time|classics|timeless|golden|mega|memories|love\s+songs|sad\s+songs|party|chill|acoustic|unplugged|remix(?:es)?|vol\.?\s*\d*|radio|fm|ungaludan|various\s+artists|essential|soundtrack\s+collection)\b""",
        RegexOption.IGNORE_CASE
    )
    private val MATCH_NORM_REGEX = Regex("[^a-z0-9]")
    private val ARTIST_SPLIT_REGEX = Regex("[,&/;·]")

    private fun phoneticSongKey(raw: String): String {
        val base = SmartMetadataScanner.cleanSongTitleOnly(raw).lowercase().replace(MATCH_NORM_REGEX, "")
        if (base.isBlank()) return ""
        return base
            .replace("thamizh", "tamil")
            .replace("tamizh", "tamil")
            .replace("bh", "b")
            .replace("dh", "d")
            .replace("gh", "g")
            .replace("kh", "k")
            .replace("th", "t")
            .replace("zh", "z")
            .replace("sh", "s")
            .replace("ph", "f")
            .replace("ae", "e")
            .replace("aa", "a")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("ai", "i")
            .replace(Regex("""([a-z])\1+"""), "$1")
    }

    private fun cloudSongRef(song: Song): String =
        song.telegramFileId?.takeIf { it.isNotBlank() } ?: song.id.toString()

    fun clearAiMatchCache() {
        aiCloudMatchCache.clear()
    }

    fun findMatchingCloudSong(
        track: GlobalTrack,
        cloudSongs: List<Song>,
        manualLinks: Map<String, String> = emptyMap()
    ): Song? {
        val reqKey = buildRequestKey(track)
        if (manualLinks.isNotEmpty()) {
            val ref = manualLinks[reqKey]
            if (!ref.isNullOrBlank()) {
                val manualMatch = cloudSongs.firstOrNull { s ->
                    s.isCloudStream && (cloudSongRef(s) == ref || s.id.toString() == ref)
                }
                if (manualMatch != null) return manualMatch
            }
        }
        val aiRef = aiCloudMatchCache[reqKey]
        if (!aiRef.isNullOrBlank()) {
            val aiHit = cloudSongs.firstOrNull { s ->
                s.isCloudStream && (cloudSongRef(s) == aiRef || s.id.toString() == aiRef)
            }
            if (aiHit != null) return aiHit
        }

        val genericAlbums = setOf("", "unknownalbum", "unknown", "single", "music", "ost")
        fun normTitle(raw: String): String =
            SmartMetadataScanner.cleanSongTitleOnly(raw).lowercase().replace(MATCH_NORM_REGEX, "")
        fun normAlbum(raw: String): String =
            if (raw.isBlank()) "" else SmartMetadataScanner.cleanMovieName(raw).lowercase().replace(MATCH_NORM_REGEX, "")

        val key = normTitle(track.title)
        val pKey = phoneticSongKey(track.title)
        if (key.length < 3 && pKey.length < 3) return null
        val candidates = cloudSongs.filter { s ->
            if (!s.isCloudStream) return@filter false
            val st = normTitle(s.title)
            val pst = phoneticSongKey(s.title)
            if (st == key || (pKey.length >= 3 && pst == pKey)) return@filter true
            val fnRaw = s.displayName.substringBeforeLast('.')
            val fnTitle = normTitle(fnRaw)
            val pFnTitle = phoneticSongKey(fnRaw)
            (fnTitle.length >= 4 && (fnTitle == key || (key.length >= 5 && fnTitle.contains(key)))) ||
                (pFnTitle.length >= 4 && pKey.length >= 5 && (pFnTitle == pKey || pFnTitle.contains(pKey)))
        }.sortedWith(
            compareByDescending<Song> { !it.telegramFileId.isNullOrBlank() || it.cloudProvider == "onedrive" }
                .thenByDescending { if (it.cloudProvider == "onedrive") 0 else 1 }
                .thenByDescending { if (it.isLossless) 1 else 0 }
                .thenByDescending { it.sizeBytes }
        )
        if (candidates.isEmpty()) return null

        val trackAlb = normAlbum(track.album)
        val isTrackCompilation = COMPILATION_ALBUM_REGEX.containsMatchIn(track.album)
        val trackArtistTokens = track.artist.lowercase()
            .split(ARTIST_SPLIT_REGEX)
            .map { it.replace(MATCH_NORM_REGEX, "") }
            .filter { it.length >= 3 && it != "variousartists" && it != "unknownartist" }

        fun artistOverlapCount(song: Song): Int {
            val cArtNorm = song.artist.lowercase().replace(MATCH_NORM_REGEX, "")
            if (cArtNorm.isBlank()) return 0
            return trackArtistTokens.count { tok -> cArtNorm.contains(tok) }
        }

        // 1. Exact/substring album match (same movie)
        return candidates.firstOrNull { c ->
            val cAlb = normAlbum(c.album)
            trackAlb !in genericAlbums && cAlb !in genericAlbums &&
                (trackAlb == cAlb || (minOf(trackAlb.length, cAlb.length) >= 3 && (trackAlb.contains(cAlb) || cAlb.contains(trackAlb))))
        } ?: candidates.firstOrNull { c ->
            // 2. Title + Artist match across compilations like "Best of A.R. Rahman" vs "Mersal"!
            val cAlb = normAlbum(c.album)
            val isCloudCompilation = COMPILATION_ALBUM_REGEX.containsMatchIn(c.album)
            val overlap = artistOverlapCount(c)
            val albumRelaxed = trackAlb in genericAlbums || cAlb in genericAlbums || isTrackCompilation || isCloudCompilation
            val strongArtist = overlap >= 2 || (overlap >= 1 && trackArtistTokens.any { it.length >= 6 && c.artist.lowercase().replace(MATCH_NORM_REGEX, "").contains(it) })
            key.length >= 4 && ((albumRelaxed && overlap >= 1) || (key.length >= 5 && strongArtist))
        } ?: candidates.firstOrNull { c ->
            // 3. Same duration (±5s) when title already matched strictly/phonetically
            track.durationMs > 30_000L && c.durationMs > 30_000L &&
                kotlin.math.abs(track.durationMs - c.durationMs) <= 5_000L && key.length >= 5
        } ?: candidates.singleOrNull()?.takeIf { c ->
            val cAlb = normAlbum(c.album)
            (trackAlb in genericAlbums || cAlb in genericAlbums || isTrackCompilation) && key.length >= 5
        }
    }

    /**
     * Silently checks unmatched displayed tracks against plausible cloud library candidates
     * using the configured Gemini model (no UI label or badge shown to the user).
     * Caches confirmed matches and non-matches in RAM so each track is checked only once.
     */
    suspend fun silentAiIdentifyCloudMatches(
        tracks: List<GlobalTrack>,
        cloudSongs: List<Song>,
        manualLinks: Map<String, String>,
        apiKey: String,
        selectedModel: String = SmartMetadataScanner.MODEL_AUTO
    ): Int {
        if (apiKey.isBlank() || tracks.isEmpty() || cloudSongs.isEmpty()) return 0
        val cloudPool = cloudSongs.filter { it.isCloudStream }
        if (cloudPool.isEmpty()) return 0

        data class Probe(val reqKey: String, val track: GlobalTrack, val candidates: List<Song>)
        val probes = mutableListOf<Probe>()
        for (t in tracks.take(30)) {
            val rk = buildRequestKey(t)
            if (aiCloudMatchCache.containsKey(rk)) continue
            if (findMatchingCloudSong(t, cloudPool, manualLinks) != null) continue
            val tKey = phoneticSongKey(t.title)
            val tPrefix = tKey.take(3)
            val tWords = t.title.lowercase().split(Regex("""\s+""")).map { it.replace(MATCH_NORM_REGEX, "") }.filter { it.length >= 4 }
            val tAlb = SmartMetadataScanner.cleanMovieName(t.album).lowercase().replace(MATCH_NORM_REGEX, "")
            val cands = cloudPool.filter { s ->
                val sKey = phoneticSongKey(s.title)
                val sAlb = SmartMetadataScanner.cleanMovieName(s.album).lowercase().replace(MATCH_NORM_REGEX, "")
                (tPrefix.length >= 3 && sKey.startsWith(tPrefix)) ||
                    tWords.any { w -> s.title.lowercase().replace(MATCH_NORM_REGEX, "").contains(w) } ||
                    (tAlb.length >= 4 && sAlb.isNotBlank() && (sAlb == tAlb || sAlb.contains(tAlb) || tAlb.contains(sAlb)) &&
                        t.durationMs > 30_000L && s.durationMs > 30_000L && kotlin.math.abs(t.durationMs - s.durationMs) <= 10_000L)
            }.take(6)
            if (cands.isNotEmpty()) probes.add(Probe(rk, t, cands))
            if (probes.size >= 12) break
        }
        if (probes.isEmpty()) return 0

        val model = if (selectedModel.isNotBlank() && selectedModel != SmartMetadataScanner.MODEL_AUTO) {
            selectedModel
        } else SmartMetadataScanner.FREE_GEMINI_MODELS.first()

        return withContext(Dispatchers.IO) {
            runCatching {
                val queryJson = JSONArray().apply {
                    probes.forEachIndexed { idx, p ->
                        put(JSONObject().apply {
                            put("i", idx)
                            put("t", "${p.track.title} | ${p.track.artist} | ${p.track.album} | ${p.track.durationMs / 1000}s")
                            put("c", JSONArray().apply {
                                p.candidates.forEach { s ->
                                    put(JSONObject().apply {
                                        put("id", cloudSongRef(s))
                                        put("t", "${s.title} | ${s.artist} | ${s.album} | ${s.durationMs / 1000}s")
                                    })
                                }
                            })
                        })
                    }
                }
                val prompt = "Match each item's song `t` (title|artist|album|duration) to the exact same recording in `c` (ignoring spelling variations, transliterations, or compilation albums like 'Best of'). Do NOT match remixes, karaoke, or different songs. Return ONLY a raw JSON array: [{\"i\":0,\"id\":\"<matching id or empty string>\"}] with no markdown.\n$queryJson"
                val payload = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    }))
                }.toString()
                val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${URLEncoder.encode(apiKey.trim(), "UTF-8")}").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; doOutput = true; connectTimeout = 5000; readTimeout = 10_000
                    setRequestProperty("Content-Type", "application/json")
                }
                java.io.OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                if (conn.responseCode !in 200..299) {
                    conn.disconnect(); return@runCatching 0
                }
                val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()
                val text = JSONObject(resp).optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                    ?.optString("text", "").orEmpty()
                val s = text.indexOf('[')
                val e = text.lastIndexOf(']')
                if (s < 0 || e <= s) return@runCatching 0
                val arr = JSONArray(text.substring(s, e + 1))
                var newlyMatched = 0
                val seenIdx = mutableSetOf<Int>()
                for (k in 0 until arr.length()) {
                    val o = arr.optJSONObject(k) ?: continue
                    val idx = o.optInt("i", -1)
                    if (idx !in probes.indices) continue
                    seenIdx.add(idx)
                    val matchId = o.optString("id", "").trim()
                    val probe = probes[idx]
                    val valid = matchId.isNotBlank() && probe.candidates.any { cloudSongRef(it) == matchId }
                    if (valid) {
                        aiCloudMatchCache[probe.reqKey] = matchId
                        newlyMatched++
                    } else {
                        aiCloudMatchCache[probe.reqKey] = ""
                    }
                }
                probes.forEachIndexed { idx, p ->
                    if (idx !in seenIdx) aiCloudMatchCache.putIfAbsent(p.reqKey, "")
                }
                newlyMatched
            }.getOrDefault(0)
        }
    }
}
