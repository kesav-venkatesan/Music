package com.applemusicoffline.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class AiJobMode(val label: String) {
    METADATA("Metadata"),
    DEEP_AI("Deep AI"),
    SMART_SCAN("Smart Scan")
}

enum class AiJobStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("Running"),
    AWAITING_APPROVAL("Review"),
    DONE("Done"),
    FAILED("Failed"),
    LIMIT_HIT("Limit Hit")
}

data class AiQueueJob(
    val id: Long,
    val songId: Long,
    val songTitle: String,
    val mode: AiJobMode,
    val status: AiJobStatus,
    val stepText: String,
    val changeSummary: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val modelUsed: String? = null,
    val embeddedInFile: Boolean = false,
    val retryCount: Int = 0,
    val queuedAtMs: Long = System.currentTimeMillis()
)

data class PendingAiApproval(
    val jobId: Long,
    val song: Song,
    val mode: String,
    val modelUsed: String,
    val proposedOverride: StoredSongOverride,
    val stagedArtPath: String? = null,
    val formattedPreview: String = "",
    val prevOverride: StoredSongOverride? = null,
    val prevArtBackupPath: String? = null,
    val rateLimitNote: String? = null,
    val rateLimitReached: Boolean = false
)

data class AiChangeHistoryEntry(
    val id: Long,
    val songId: Long,
    val originalTitle: String,
    val newTitle: String,
    val mode: String,
    val modelUsed: String? = null,
    val changesText: String,
    val embeddedInFile: Boolean = false,
    val errorCode: String? = null,
    val rateLimitNote: String? = null,
    val isError: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
    val newArtist: String = "",
    val newAlbum: String = "",
    val newAlbumArtist: String = "",
    val newComposer: String = "",
    val newDirector: String = "",
    val newGenre: String = "",
    val newYear: Int = 0,
    val coverUpdated: Boolean = false,
    // Persistent snapshot of the PREVIOUS metadata so user can Restore anytime from History!
    val hadPrevOverride: Boolean = false,
    val prevTitle: String = "",
    val prevArtist: String = "",
    val prevAlbum: String = "",
    val prevAlbumArtist: String = "",
    val prevComposer: String = "",
    val prevDirector: String = "",
    val prevGenre: String = "",
    val prevYear: Int = 0,
    val prevSource: String = "",
    val prevArtBackupPath: String = "",
    val prevCustomArtPath: String = "",
    val restored: Boolean = false
)

/**
 * Classifies and shortens raw Gemini / HTTP / recognition errors into a crisp error code badge
 * + concise 1-line explanation so the AI Queue & History never fills up with huge raw JSON blobs.
 */
object AiErrorFormatter {
    fun shorten(rawError: String?, fallbackCode: String? = null): Pair<String, String> {
        val raw = rawError.orEmpty().trim()
        val l = raw.lowercase()
        val httpMatch = Regex("""(?:http\s*|\b)(4\d{2}|5\d{2})\b""", RegexOption.IGNORE_CASE).find(raw)
        val extractedHttp = httpMatch?.groupValues?.getOrNull(1)

        return when {
            extractedHttp == "429" || l.contains("resource_exhausted") || l.contains("quota") || l.contains("rate limit") || l.contains("too many requests") ->
                "HTTP 429" to "Model limit reached. Wait or switch model."
            extractedHttp == "503" || l.contains("overloaded") || l.contains("unavailable") || l.contains("high demand") ->
                "HTTP 503" to "Model busy — stays queued & retries automatically."
            extractedHttp == "504" || l.contains("timed out") || l.contains("timeout") ->
                "HTTP 504" to "Request timed out. Tap Try Again."
            extractedHttp == "502" || extractedHttp == "500" ->
                "HTTP $extractedHttp" to "Temporary server error. Tap Try Again."
            extractedHttp == "404" || l.contains("not found") || l.contains("no longer available") ->
                "HTTP 404" to "Model not available for this key. Switch model."
            extractedHttp == "403" || l.contains("permission") || l.contains("api key") || l.contains("api_key") || l.contains("unauthorized") ->
                "HTTP 403" to "Invalid API key or missing permission."
            extractedHttp == "400" || l.contains("invalid argument") || l.contains("too large") ->
                "HTTP 400" to (if (l.contains("too large")) "Trimmed clip too large. Use 10s–15s." else "Bad audio/request format. Try shorter clip.")
            l.contains("unable to resolve host") || l.contains("unknownhost") || l.contains("network") || l.contains("socket") ->
                "NET" to "Network/DNS error. Check internet & Try Again."
            l.contains("no json") || l.contains("unreadable") ->
                "PARSE" to "AI returned invalid reply. Tap Try Again."
            l.contains("could not recognize") || l.contains("not recognized") || l.contains("no match") ->
                "NO_MATCH" to "Song not recognized. Try clearer chorus clip."
            l.contains("could not trim") ->
                "TRIM" to "Could not trim a playable clip from this file."
            extractedHttp != null ->
                "HTTP $extractedHttp" to raw.replace(Regex("""\s+"""), " ").take(90)
            !fallbackCode.isNullOrBlank() ->
                fallbackCode to (raw.replace(Regex("""\s+"""), " ").take(90).ifBlank { "Error occurred. Tap Try Again." })
            else ->
                "ERR" to (raw.replace(Regex("""\s+"""), " ").take(90).ifBlank { "Failed. Tap Try Again." })
        }
    }
}

/**
 * Thread-safe persistent store for up to 300 AI change & error history entries
 * along with persistent backups of previous cover art for one-tap Restore.
 */
object AiHistoryStore {
    private const val PREFS_NAME = "ai_change_history_store"
    private const val KEY_ENTRIES = "history_json"
    const val MAX_ENTRIES = 300

    fun prevArtBackupDir(context: Context): File =
        File(context.filesDir, "ai_history_prev_art").apply { mkdirs() }

    /**
     * Copies the song's previous custom cover image into persistent app storage before it is replaced.
     * Returns the absolute backup path, or null if no custom image existed.
     */
    fun backupPreviousArt(context: Context, songId: Long, entryId: Long, existingArtPath: String?): String? {
        if (existingArtPath.isNullOrBlank()) return null
        return runCatching {
            val src = File(existingArtPath)
            if (src.exists() && src.length() > 0L) {
                val dst = File(prevArtBackupDir(context), "prev_${songId}_${entryId}.jpg")
                src.copyTo(dst, overwrite = true)
                dst.absolutePath
            } else null
        }.getOrNull()
    }

    @Synchronized
    fun loadHistory(context: Context): List<AiChangeHistoryEntry> {
        return runCatching {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ENTRIES, "[]").orEmpty()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until minOf(arr.length(), MAX_ENTRIES)) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        AiChangeHistoryEntry(
                            id = o.optLong("id", i.toLong()),
                            songId = o.optLong("songId", 0L),
                            originalTitle = o.optString("originalTitle"),
                            newTitle = o.optString("newTitle"),
                            mode = o.optString("mode", "AI"),
                            modelUsed = o.optString("modelUsed").takeIf { it.isNotBlank() },
                            changesText = o.optString("changesText").take(200),
                            embeddedInFile = o.optBoolean("embeddedInFile", false),
                            errorCode = o.optString("errorCode").takeIf { it.isNotBlank() },
                            rateLimitNote = o.optString("rateLimitNote").takeIf { it.isNotBlank() }?.take(140),
                            isError = o.optBoolean("isError", false),
                            timestampMs = o.optLong("timestampMs", 0L),
                            newArtist = o.optString("newArtist"),
                            newAlbum = o.optString("newAlbum"),
                            newAlbumArtist = o.optString("newAlbumArtist"),
                            newComposer = o.optString("newComposer"),
                            newDirector = o.optString("newDirector"),
                            newGenre = o.optString("newGenre"),
                            newYear = o.optInt("newYear", 0),
                            coverUpdated = o.optBoolean("coverUpdated", false),
                            hadPrevOverride = o.optBoolean("hadPrevOverride", false),
                            prevTitle = o.optString("prevTitle"),
                            prevArtist = o.optString("prevArtist"),
                            prevAlbum = o.optString("prevAlbum"),
                            prevAlbumArtist = o.optString("prevAlbumArtist"),
                            prevComposer = o.optString("prevComposer"),
                            prevDirector = o.optString("prevDirector"),
                            prevGenre = o.optString("prevGenre"),
                            prevYear = o.optInt("prevYear", 0),
                            prevSource = o.optString("prevSource"),
                            prevArtBackupPath = o.optString("prevArtBackupPath"),
                            prevCustomArtPath = o.optString("prevCustomArtPath"),
                            restored = o.optBoolean("restored", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun append(context: Context, entry: AiChangeHistoryEntry): List<AiChangeHistoryEntry> {
        val current = loadHistory(context)
        val combined = listOf(entry) + current
        val kept = combined.take(MAX_ENTRIES)
        // Clean up backup cover files for evicted entries beyond 300
        if (combined.size > MAX_ENTRIES) {
            combined.drop(MAX_ENTRIES).forEach { old ->
                if (old.prevArtBackupPath.isNotBlank()) {
                    runCatching { File(old.prevArtBackupPath).delete() }
                }
            }
        }
        runCatching { save(context, kept) }
        return kept
    }

    @Synchronized
    fun markRestored(context: Context, entryId: Long): List<AiChangeHistoryEntry> {
        val updated = loadHistory(context).map { if (it.id == entryId) it.copy(restored = true) else it }
        runCatching { save(context, updated) }
        return updated
    }

    @Synchronized
    fun clear(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_ENTRIES, "[]").apply()
            prevArtBackupDir(context).listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    private fun save(context: Context, entries: List<AiChangeHistoryEntry>) {
        val arr = JSONArray()
        entries.take(MAX_ENTRIES).forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("songId", e.songId)
                put("originalTitle", e.originalTitle.take(120))
                put("newTitle", e.newTitle.take(120))
                put("mode", e.mode.take(24))
                put("modelUsed", e.modelUsed.orEmpty().take(48))
                put("changesText", e.changesText.take(200))
                put("embeddedInFile", e.embeddedInFile)
                put("errorCode", e.errorCode.orEmpty().take(24))
                put("rateLimitNote", e.rateLimitNote.orEmpty().take(140))
                put("isError", e.isError)
                put("timestampMs", e.timestampMs)
                put("newArtist", e.newArtist.take(120))
                put("newAlbum", e.newAlbum.take(120))
                put("newAlbumArtist", e.newAlbumArtist.take(120))
                put("newComposer", e.newComposer.take(100))
                put("newDirector", e.newDirector.take(100))
                put("newGenre", e.newGenre.take(60))
                put("newYear", e.newYear)
                put("coverUpdated", e.coverUpdated)
                put("hadPrevOverride", e.hadPrevOverride)
                put("prevTitle", e.prevTitle.take(120))
                put("prevArtist", e.prevArtist.take(120))
                put("prevAlbum", e.prevAlbum.take(120))
                put("prevAlbumArtist", e.prevAlbumArtist.take(120))
                put("prevComposer", e.prevComposer.take(100))
                put("prevDirector", e.prevDirector.take(100))
                put("prevGenre", e.prevGenre.take(60))
                put("prevYear", e.prevYear)
                put("prevSource", e.prevSource.take(48))
                put("prevArtBackupPath", e.prevArtBackupPath)
                put("prevCustomArtPath", e.prevCustomArtPath)
                put("restored", e.restored)
            })
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }
}
