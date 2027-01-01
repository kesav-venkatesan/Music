package com.applemusicoffline.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class TelegramChannelConfig(
    val profileName: String = "My Music",
    val downloadBotUsername: String = "",
    val downloadBots: List<String> = emptyList(),
    val streamBotUsername: String = "",
    val streamBotToken: String = "",
    val streamChannelId: String = "",
    val includeDmUploads: Boolean = false
) {
    val cleanDownloadBot: String get() = downloadBotUsername.trim().removePrefix("@").removePrefix("https://t.me/").removePrefix("http://t.me/").trimEnd('/')
    val cleanStreamBot: String get() = streamBotUsername.trim().removePrefix("@").removePrefix("https://t.me/").removePrefix("http://t.me/").trimEnd('/')
    val hasStreamConfig: Boolean get() = streamBotToken.isNotBlank()
}

data class TelegramSyncResult(
    val totalCached: Int,
    val newlyAdded: Int,
    val skippedTooLarge: Int,
    val skippedDetails: List<String>,
    val message: String
)

/**
 * Private Telegram Channel Cloud Music Store:
 * - Syncs audio tracks posted to your private Telegram channel (and optionally bot DMs) via Bot API getUpdates
 * - Resets update offset safely whenever the Channel ID / DM filter changes so older uploads are never lost
 * - Does not discard <100 recent updates on Telegram servers (deduplicates locally by file_unique_id)
 * - Caches Telegram thumbnails locally without ever embedding your Bot Token in artwork URIs
 * - Uses negative Song IDs so zero collision with local Android MediaStore IDs
 * - Resolves fresh HTTPS stream URLs on-demand for Media3 ExoPlayer (no need to open Telegram!)
 * - Supports one-tap Download to Device (saves into Music/Telegram Downloads/)
 */
object TelegramChannelStore {

    private const val PREFS_NAME = "telegram_channel_store"
    private const val KEY_PROFILE = "profile_name"
    private const val KEY_DL_BOT = "dl_bot_username"
    private const val KEY_DL_BOTS = "dl_bots_list"
    private const val KEY_STREAM_BOT = "stream_bot_username"
    private const val KEY_STREAM_TOKEN = "stream_bot_token"
    private const val KEY_CHANNEL_ID = "stream_channel_id"
    private const val KEY_INCLUDE_DM = "include_dm_uploads"
    private const val KEY_TRACKS_JSON = "tracks_json"
    private const val KEY_LAST_UPDATE_ID = "last_update_id"
    private const val KEY_LAST_FILTER_SIG = "last_filter_sig"
    private const val KEY_LAST_SKIPPED = "last_skipped_details"
    private const val KEY_PENDING_CHUNKS = "pending_chunks_json"
    private const val MAX_BOT_API_BYTES = 20L * 1024L * 1024L
    const val CHUNK_SIZE_BYTES = 18L * 1024L * 1024L
    private const val CHUNK_CAPTION_PREFIX = "AMOCHUNK:"

    fun estimateChunkCount(sizeBytes: Long): Int =
        if (sizeBytes <= CHUNK_SIZE_BYTES) 1 else ((sizeBytes + CHUNK_SIZE_BYTES - 1L) / CHUNK_SIZE_BYTES).toInt()

    data class TelegramFileInfo(val url: String, val sizeBytes: Long)

    private val freshUrlCache = mutableMapOf<String, Pair<String, Long>>()
    private val freshFileInfoCache = mutableMapOf<String, Pair<TelegramFileInfo, Long>>()

    private fun thumbDir(context: Context): File =
        File(context.filesDir, "tg_art").apply { mkdirs() }

    private fun streamCacheDir(context: Context): File =
        File(context.cacheDir, "tg_stream_cache").apply { mkdirs() }

    private const val MAX_STREAM_CACHE_BYTES = 350L * 1024L * 1024L
    private const val MAX_PARALLEL_CHUNK_WORKERS = 3

    private val chunkFetchLocks = ConcurrentHashMap<Long, Mutex>()
    private val activeChunkSessions = ConcurrentHashMap<Long, ChunkedDownloadSession>()

    /**
     * Tracks live download state for a multi-part Telegram song so seeking to ANY part:
     *  - Immediately aborts lower-priority skipped part HTTP connections (e.g. 1 -> 5 -> 2 cancels 5 & fetches 2!)
     *  - Reuses every already-downloaded `.chunk*.part` file (never re-downloads!)
     *  - Downloads remaining parts concurrently across [MAX_PARALLEL_CHUNK_WORKERS] threads!
     */
    private class ChunkedDownloadSession(val songId: Long, val totalParts: Int) {
        val lock = Any()
        val downloaded = BooleanArray(totalParts)
        val inFlight = BooleanArray(totalParts)
        val abortedForPreempt = BooleanArray(totalParts)
        val activeConns = ConcurrentHashMap<Int, HttpURLConnection>()
        @Volatile var cancelled: Boolean = false
        val priorityPart = AtomicInteger(0)
        val notifiedPriorityPart = AtomicInteger(-1)
        val preemptEpoch = AtomicLong(0L)
        var lastError: String? = null
    }

    /**
     * Preemptively redirects an active multi-part download session to prioritize [targetPartIndex].
     * Any skipped lower-priority HTTP connection currently in-flight is aborted immediately
     * so bandwidth switches straight to the user's new seek target!
     */
    fun preemptChunkPriority(songId: Long, targetPartIndex: Int): Boolean {
        val session = activeChunkSessions[songId] ?: return false
        val clamped = targetPartIndex.coerceIn(0, (session.totalParts - 1).coerceAtLeast(0))
        val toAbort = mutableListOf<HttpURLConnection>()
        synchronized(session.lock) {
            if (session.cancelled) return false
            session.priorityPart.set(clamped)
            session.notifiedPriorityPart.set(-1) // allow firing onPriorityPartReady for the new seek target!
            session.preemptEpoch.incrementAndGet()
            // If the newly requested part is NOT yet downloaded or in-flight, abort any other
            // in-flight HTTP downloads that were started for skipped parts (e.g. 1 -> 5 -> 2 aborts 5!).
            if (!session.downloaded[clamped] && !session.inFlight[clamped]) {
                for (i in 0 until session.totalParts) {
                    if (i != clamped && session.inFlight[i]) {
                        session.abortedForPreempt[i] = true
                        session.activeConns.remove(i)?.let { toAbort.add(it) }
                    }
                }
            }
        }
        toAbort.forEach { conn -> runCatching { conn.disconnect() } }
        return true
    }

    /**
     * Cancels all in-flight HTTP chunk connections for [songId] (e.g. when switching songs or pausing).
     */
    fun cancelActiveChunkSession(songId: Long) {
        val session = activeChunkSessions.remove(songId) ?: return
        val toAbort = mutableListOf<HttpURLConnection>()
        synchronized(session.lock) {
            session.cancelled = true
            toAbort.addAll(session.activeConns.values)
            session.activeConns.clear()
        }
        toAbort.forEach { conn -> runCatching { conn.disconnect() } }
    }

    fun invalidateStreamUrl(fileId: String) {
        synchronized(freshUrlCache) { freshUrlCache.remove(fileId) }
        synchronized(freshFileInfoCache) { freshFileInfoCache.remove(fileId) }
    }

    fun getExistingStreamCacheFile(context: Context, song: Song): File? {
        val fileId = song.telegramFileId ?: return null
        val key = sanitizeFileKey(song.id.toString() + "_" + fileId.takeLast(12))
        val dir = streamCacheDir(context)
        // NEVER match partial .chunk*.part or aborted .tmp files! Only complete audio containers!
        val match = dir.listFiles()?.firstOrNull { f ->
            val lower = f.name.lowercase()
            f.name.startsWith("${key}.") &&
                !lower.endsWith(".part") &&
                !lower.endsWith(".tmp") &&
                !lower.contains(".chunk") &&
                f.length() > 4096L
        }
        if (match != null) {
            runCatching { match.setLastModified(System.currentTimeMillis()) }
        }
        return match
    }

    /** Removes any corrupt, partial, or stale cached stream/chunk files for [song]. */
    fun evictSongStreamCache(context: Context, song: Song) {
        val dir = streamCacheDir(context)
        val keys = buildSet {
            song.telegramFileId?.takeIf { it.isNotBlank() }?.let {
                add(sanitizeFileKey(song.id.toString() + "_" + it.takeLast(12)))
            }
            song.telegramChunkFileIds.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                add(sanitizeFileKey(song.id.toString() + "_" + it.takeLast(12)))
            }
        }
        if (keys.isEmpty()) return
        runCatching {
            dir.listFiles()?.forEach { f ->
                if (keys.any { k -> f.name.startsWith("${k}.") }) {
                    f.delete()
                }
            }
        }
        synchronized(freshUrlCache) {
            song.telegramFileId?.let { freshUrlCache.remove(it) }
            song.telegramChunkFileIds.forEach { freshUrlCache.remove(it) }
        }
    }

    /**
     * Fetches a Telegram stream audio file into private app cacheDir (NOT MediaStore / Music/),
     * so it stays stream-only (no ↓ badge!) while guaranteeing 100% reliable playback & instant seeking.
     *
     * For chunked songs (>18 MB split into multiple parts):
     * 1. Downloads Part 1 first.
     * 2. The instant Part 1 finishes, automatically fetches ALL remaining parts (2..N) IN PARALLEL.
     * 3. Joins all parts bit-for-bit in exact order into one complete cached audio file (zero seek lag!).
     */
    suspend fun fetchStreamToTempCache(
        context: Context,
        song: Song,
        forceRefreshUrl: Boolean = false,
        priorityPartIndex: Int = 0
    ): Pair<File?, String?> = withContext(Dispatchers.IO) {
        val fileId = song.telegramFileId ?: return@withContext null to "Missing Telegram file ID"
        getExistingStreamCacheFile(context, song)?.let { cached ->
            return@withContext cached to null
        }
        val chunkIds = song.telegramChunkFileIds.takeIf { it.size > 1 }
        if (chunkIds != null) {
            return@withContext fetchChunkedStreamToCache(context, song, chunkIds, forceRefreshUrl, priorityPartIndex)
        }
        if (forceRefreshUrl) invalidateStreamUrl(fileId)
        val ext = resolveCacheExt(song)
        val key = sanitizeFileKey(song.id.toString() + "_" + fileId.takeLast(12))
        val dir = streamCacheDir(context)
        val temp = File(dir, "$key.$ext.part")
        val finalFile = File(dir, "$key.$ext")

        var lastErr: String? = null
        for (attempt in 0..1) {
            if (attempt == 1) invalidateStreamUrl(fileId)
            val streamUrl = resolveFreshStreamUrl(context, fileId)
            if (streamUrl == null) {
                lastErr = "Could not get stream URL from Telegram (check Bot Token / 20 MB limit)"
                continue
            }
            val ok = downloadFileToTarget(streamUrl, temp) { err -> lastErr = err }
            if (ok && temp.length() > 1024L) {
                if (finalFile.exists()) finalFile.delete()
                temp.renameTo(finalFile)
                trimStreamCacheIfNeeded(dir)
                return@withContext finalFile to null
            } else {
                temp.delete()
            }
        }
        null to (lastErr ?: "Could not stream audio from Telegram")
    }

    private fun resolveCacheExt(song: Song): String =
        (song.telegramFileName ?: song.displayName)
            .substringAfterLast('.', "")
            .lowercase()
            .takeIf { it in setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "mp4") }
            ?: when {
                (song.telegramMime ?: song.mimeType).contains("flac", true) -> "flac"
                (song.telegramMime ?: song.mimeType).contains("mp4", true) -> "m4a"
                (song.telegramMime ?: song.mimeType).contains("aac", true) -> "aac"
                (song.telegramMime ?: song.mimeType).contains("ogg", true) -> "ogg"
                else -> "mp3"
            }

    private fun downloadFileToTarget(
        urlStr: String,
        dest: File,
        onConnOpen: ((HttpURLConnection) -> Unit)? = null,
        onConnClose: (() -> Unit)? = null,
        shouldAbort: (() -> Boolean)? = null,
        onError: (String) -> Unit
    ): Boolean =
        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 45_000
                instanceFollowRedirects = true
            }
            onConnOpen?.invoke(conn)
            try {
                if (shouldAbort?.invoke() == true) return@runCatching false
                val code = conn.responseCode
                if (code !in 200..299) {
                    onError("Telegram stream HTTP $code")
                    return@runCatching false
                }
                val buf = ByteArray(32 * 1024)
                conn.inputStream.use { inp ->
                    dest.outputStream().use { out ->
                        while (true) {
                            if (shouldAbort?.invoke() == true) {
                                dest.delete()
                                return@runCatching false
                            }
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                    }
                }
                true
            } finally {
                onConnClose?.invoke()
                runCatching { conn.disconnect() }
            }
        }.getOrElse { ex ->
            if (shouldAbort?.invoke() != true) {
                onError(ex.message ?: "Stream network error")
            }
            runCatching { dest.delete() }
            false
        }

    private suspend fun downloadSingleChunk(
        context: Context,
        chunkFileId: String,
        dest: File,
        forceRefreshFirst: Boolean,
        session: ChunkedDownloadSession? = null,
        partIndex: Int = -1
    ): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
        if (forceRefreshFirst) invalidateStreamUrl(chunkFileId)
        val tmpDest = File(dest.parentFile, "${dest.name}.dl")
        var lastErr: String? = null
        for (attempt in 0..1) {
            if (session != null && (session.cancelled || (partIndex >= 0 && session.abortedForPreempt[partIndex]))) {
                runCatching { tmpDest.delete() }
                return@withContext false to "preempted"
            }
            if (attempt == 1) invalidateStreamUrl(chunkFileId)
            val url = resolveFreshStreamUrl(context, chunkFileId)
            if (url == null) {
                lastErr = "Could not resolve Telegram chunk URL"
                continue
            }
            val ok = downloadFileToTarget(
                urlStr = url,
                dest = tmpDest,
                onConnOpen = { conn ->
                    if (session != null && partIndex >= 0) {
                        session.activeConns[partIndex] = conn
                    }
                },
                onConnClose = {
                    if (session != null && partIndex >= 0) {
                        session.activeConns.remove(partIndex)
                    }
                },
                shouldAbort = {
                    session != null && (session.cancelled || (partIndex >= 0 && session.abortedForPreempt[partIndex]))
                },
                onError = { lastErr = it }
            )
            if (ok && tmpDest.exists() && tmpDest.length() > 0L) {
                if (dest.exists()) dest.delete()
                if (tmpDest.renameTo(dest)) {
                    return@withContext true to null
                }
                runCatching { tmpDest.copyTo(dest, overwrite = true); tmpDest.delete() }
                if (dest.exists() && dest.length() > 0L) {
                    return@withContext true to null
                }
            }
            runCatching { tmpDest.delete() }
        }
        false to (lastErr ?: "Failed to download chunk")
    }

    /**
     * Checks if an individual chunk file (e.g. Part 1) is already cached on disk.
     */
    fun getExistingChunkFile(context: Context, song: Song, partIndex: Int): File? {
        val chunkIds = song.telegramChunkFileIds.takeIf { it.size > 1 } ?: return null
        val safeIdx = partIndex.coerceIn(0, chunkIds.lastIndex)
        val key = sanitizeFileKey(song.id.toString() + "_" + chunkIds.first().takeLast(12))
        val pf = File(streamCacheDir(context), "$key.chunk$safeIdx.part")
        return pf.takeIf { it.exists() && it.length() > 0L }
    }

    /**
     * Preemptive, multi-threaded Telegram chunk downloader:
     *  - Always downloads the user's current/requested [priorityPartIndex] FIRST.
     *  - Invokes [onPriorityPartReady] the INSTANT that target part lands on disk so playback can start right away!
     *  - Runs [MAX_PARALLEL_CHUNK_WORKERS] concurrent threads to pull remaining skipped parts in cyclic priority order
     *    (`priority -> priority+1 -> ... -> N-1 -> 0 -> ... -> priority-1`).
     *  - Supports live preemption via [preemptChunkPriority] (e.g. `1 -> 3` skips 2 & gets 3; `1 -> 5 -> 2` cancels 5 & gets 2!).
     *  - Rejoins all parts bit-for-bit into one complete cached audio file and invokes [onFullFileJoined].
     */
    suspend fun fetchChunkedStreamPreemptive(
        context: Context,
        song: Song,
        forceRefreshUrl: Boolean = false,
        initialPriorityPartIndex: Int = 0,
        onPriorityPartReady: (partIndex: Int, partFile: File) -> Unit = { _, _ -> },
        onFullFileJoined: (joinedFile: File) -> Unit = {},
        onProgress: (downloadedCount: Int, totalCount: Int, currentPriorityPart: Int) -> Unit = { _, _, _ -> }
    ): Pair<File?, String?> = withContext(Dispatchers.IO) {
        val chunkIds = song.telegramChunkFileIds.takeIf { it.size > 1 }
            ?: return@withContext fetchStreamToTempCache(context, song, forceRefreshUrl, initialPriorityPartIndex)

        getExistingStreamCacheFile(context, song)?.let { cached ->
            onFullFileJoined(cached)
            return@withContext cached to null
        }

        // If a session is ALREADY running for this song, just preempt its priority & let it keep running!
        activeChunkSessions[song.id]?.let { existing ->
            if (!existing.cancelled) {
                preemptChunkPriority(song.id, initialPriorityPartIndex)
                return@withContext null to null
            }
        }

        val ext = resolveCacheExt(song)
        val key = sanitizeFileKey(song.id.toString() + "_" + chunkIds.first().takeLast(12))
        val dir = streamCacheDir(context)
        val finalFile = File(dir, "$key.$ext")
        val joiningTemp = File(dir, "$key.$ext.part")
        val partFiles = chunkIds.indices.map { idx -> File(dir, "$key.chunk$idx.part") }
        val session = ChunkedDownloadSession(song.id, chunkIds.size)
        session.priorityPart.set(initialPriorityPartIndex.coerceIn(0, chunkIds.lastIndex))
        for (i in partFiles.indices) {
            if (partFiles[i].exists() && partFiles[i].length() > 0L) {
                session.downloaded[i] = true
            }
        }
        activeChunkSessions[song.id] = session

        fun notifyIfPriorityReady(partIdx: Int) {
            val target = session.priorityPart.get()
            if (partIdx == target && session.downloaded[partIdx]) {
                if (session.notifiedPriorityPart.getAndSet(partIdx) != partIdx) {
                    onPriorityPartReady(partIdx, partFiles[partIdx])
                }
            }
        }

        // If the requested part is ALREADY on disk from an earlier seek, notify immediately!
        val initTarget = session.priorityPart.get()
        if (session.downloaded[initTarget]) {
            notifyIfPriorityReady(initTarget)
        }

        fun pickNextPartIndex(preferPriorityOnly: Boolean): Int {
            synchronized(session.lock) {
                if (session.cancelled) return -1
                val prio = session.priorityPart.get().coerceIn(0, chunkIds.lastIndex)
                if (!session.downloaded[prio] && !session.inFlight[prio]) {
                    session.inFlight[prio] = true
                    session.abortedForPreempt[prio] = false
                    return prio
                }
                if (preferPriorityOnly && !session.downloaded[prio]) {
                    return -1
                }
                // Cyclic priority order: priority+1, priority+2, ..., N-1, 0, ..., priority-1
                for (offset in 1 until chunkIds.size) {
                    val idx = (prio + offset) % chunkIds.size
                    if (!session.downloaded[idx] && !session.inFlight[idx]) {
                        session.inFlight[idx] = true
                        session.abortedForPreempt[idx] = false
                        return idx
                    }
                }
                return -1
            }
        }

        fun allDownloaded(): Boolean = synchronized(session.lock) {
            session.downloaded.all { it }
        }

        fun downloadedCount(): Int = synchronized(session.lock) {
            session.downloaded.count { it }
        }

        val failedFatal = AtomicBoolean(false)
        val workerCount = minOf(MAX_PARALLEL_CHUNK_WORKERS, chunkIds.size)

        try {
            coroutineScope {
                val workers = (0 until workerCount).map { workerId ->
                    launch(Dispatchers.IO) {
                        var consecutiveErrors = 0
                        while (isActive && !session.cancelled && !failedFatal.get() && !allDownloaded()) {
                            val nextIdx = pickNextPartIndex(preferPriorityOnly = workerId == 0)
                            if (nextIdx < 0) {
                                // Worker waiting briefly while another worker finishes the priority part or preempt arrives
                                kotlinx.coroutines.delay(45L)
                                continue
                            }
                            val (ok, err) = downloadSingleChunk(
                                context = context,
                                chunkFileId = chunkIds[nextIdx],
                                dest = partFiles[nextIdx],
                                forceRefreshFirst = forceRefreshUrl,
                                session = session,
                                partIndex = nextIdx
                            )
                            var wasPreempted = false
                            synchronized(session.lock) {
                                session.inFlight[nextIdx] = false
                                wasPreempted = session.abortedForPreempt[nextIdx]
                                session.abortedForPreempt[nextIdx] = false
                                if (ok && partFiles[nextIdx].exists() && partFiles[nextIdx].length() > 0L) {
                                    session.downloaded[nextIdx] = true
                                    consecutiveErrors = 0
                                } else if (!wasPreempted && !session.cancelled) {
                                    session.lastError = "Part ${nextIdx + 1}/${chunkIds.size} failed: ${err ?: "network error"}"
                                    consecutiveErrors++
                                }
                            }
                            if (ok) {
                                val done = downloadedCount()
                                onProgress(done, chunkIds.size, session.priorityPart.get())
                                notifyIfPriorityReady(nextIdx)
                            } else if (!wasPreempted && !session.cancelled && consecutiveErrors >= 2) {
                                failedFatal.set(true)
                                break
                            }
                        }
                    }
                }
                workers.forEach { it.join() }
            }

            if (session.cancelled) {
                return@withContext null to "cancelled"
            }
            if (!allDownloaded()) {
                return@withContext null to (session.lastError ?: "Could not download all audio parts")
            }

            // Rejoin all parts bit-for-bit in exact order once complete!
            joiningTemp.outputStream().buffered(64 * 1024).use { out ->
                for (pf in partFiles) {
                    pf.inputStream().buffered(64 * 1024).use { inp -> inp.copyTo(out) }
                }
            }
            if (joiningTemp.length() <= 1024L) {
                joiningTemp.delete()
                return@withContext null to "Rejoined audio file is empty"
            }
            if (finalFile.exists()) finalFile.delete()
            joiningTemp.renameTo(finalFile)
            partFiles.forEach { runCatching { it.delete() } }
            trimStreamCacheIfNeeded(dir)
            onFullFileJoined(finalFile)
            finalFile to null
        } finally {
            activeChunkSessions.remove(song.id, session)
            runCatching { joiningTemp.delete() }
        }
    }

    private suspend fun fetchChunkedStreamToCache(
        context: Context,
        song: Song,
        chunkIds: List<String>,
        forceRefreshUrl: Boolean,
        priorityPartIndex: Int = 0
    ): Pair<File?, String?> = withContext(Dispatchers.IO) {
        val lock = chunkFetchLocks.getOrPut(song.id) { Mutex() }
        lock.withLock {
            getExistingStreamCacheFile(context, song)?.let { cached ->
                return@withLock cached to null
            }
            fetchChunkedStreamPreemptive(
                context = context,
                song = song.copy(telegramChunkFileIds = chunkIds),
                forceRefreshUrl = forceRefreshUrl,
                initialPriorityPartIndex = priorityPartIndex
            )
        }
    }

    private fun trimStreamCacheIfNeeded(dir: File) {
        runCatching {
            val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.toMutableList() ?: return
            var total = files.sumOf { it.length() }
            if (total <= MAX_STREAM_CACHE_BYTES) return
            files.sortBy { it.lastModified() }
            for (f in files) {
                if (total <= MAX_STREAM_CACHE_BYTES * 3 / 4) break
                total -= f.length()
                f.delete()
            }
        }
    }

    private fun sanitizeFileKey(raw: String): String =
        raw.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(64).ifBlank { "tg" }

    private fun asciiSafeMultipartFileName(raw: String, fallbackExt: String): String {
        val cleanExt = raw.substringAfterLast('.', "")
            .lowercase()
            .filter { it in 'a'..'z' || it in '0'..'9' }
            .takeIf { it.isNotBlank() && it != "audio" }
            ?: fallbackExt.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.ifBlank { "mp3" }
        val base = raw.substringBeforeLast('.', raw)
            .replace(Regex("""[^a-zA-Z0-9._ -]"""), "_")
            .replace(Regex("""_+"""), "_")
            .trim(' ', '_', '.')
            .take(64)
            .ifBlank { "track" }
        return "$base.$cleanExt"
    }

    private fun parseTelegramRetryAfterMs(body: String, fallbackAttempt: Int): Long {
        val sec = runCatching {
            JSONObject(body).optJSONObject("parameters")?.optInt("retry_after", 0) ?: 0
        }.getOrDefault(0)
        return if (sec > 0) {
            ((sec.coerceIn(1, 35)) + 1) * 1000L
        } else {
            (2000L * fallbackAttempt).coerceAtMost(10_000L)
        }
    }

    fun isLegacyDefaultBot(name: String): Boolean {
        val norm = name.trim().removePrefix("@").lowercase().replace(Regex("""[^a-z0-9]"""), "")
        return norm == "mymusiccloudbot"
    }

    fun loadConfig(context: Context): TelegramChannelConfig {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawActive = p.getString(KEY_DL_BOT, "").orEmpty().trim()
        val activeBot = if (isLegacyDefaultBot(rawActive)) "" else rawActive
        val rawBots = p.getString(KEY_DL_BOTS, "").orEmpty()
        val parsedBots = rawBots.split("\n")
            .map { it.trim().removePrefix("@") }
            .filter { it.isNotBlank() && !isLegacyDefaultBot(it) }
            .distinct()
            .toMutableList()
        val cleanActive = activeBot.removePrefix("@")
        if (cleanActive.isNotBlank() && parsedBots.none { it.equals(cleanActive, ignoreCase = true) }) {
            parsedBots.add(0, cleanActive)
        }
        val rawStreamBot = p.getString(KEY_STREAM_BOT, "").orEmpty()
        val cleanStreamBot = if (isLegacyDefaultBot(rawStreamBot)) "" else rawStreamBot
        // Permanently scrub legacy default bot from prefs if it was stored earlier
        if (isLegacyDefaultBot(rawActive) || isLegacyDefaultBot(rawStreamBot) ||
            rawBots.split("\n").any { isLegacyDefaultBot(it) }
        ) {
            p.edit()
                .putString(KEY_DL_BOT, cleanActive.ifBlank { parsedBots.firstOrNull().orEmpty() })
                .putString(KEY_DL_BOTS, parsedBots.joinToString("\n"))
                .putString(KEY_STREAM_BOT, cleanStreamBot)
                .apply()
        }
        return TelegramChannelConfig(
            profileName = p.getString(KEY_PROFILE, "My Music")?.ifBlank { "My Music" } ?: "My Music",
            downloadBotUsername = cleanActive.ifBlank { parsedBots.firstOrNull().orEmpty() },
            downloadBots = parsedBots,
            streamBotUsername = cleanStreamBot,
            streamBotToken = SecureKeyVault.getSecret(context, p, KEY_STREAM_TOKEN),
            streamChannelId = SecureKeyVault.getSecret(context, p, KEY_CHANNEL_ID),
            includeDmUploads = p.getBoolean(KEY_INCLUDE_DM, false)
        )
    }

    fun saveConfig(context: Context, cfg: TelegramChannelConfig) {
        val cleanActive = cfg.downloadBotUsername.trim().removePrefix("@")
        val cleanList = cfg.downloadBots
            .map { it.trim().removePrefix("@") }
            .filter { it.isNotBlank() }
            .distinct()
            .toMutableList()
        if (cleanActive.isNotBlank() && cleanList.none { it.equals(cleanActive, ignoreCase = true) }) {
            cleanList.add(0, cleanActive)
        }
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PROFILE, cfg.profileName.trim().ifBlank { "My Music" })
            .putString(KEY_DL_BOT, cleanActive.ifBlank { cleanList.firstOrNull().orEmpty() })
            .putString(KEY_DL_BOTS, cleanList.joinToString("\n"))
            .putString(KEY_STREAM_BOT, cfg.streamBotUsername.trim())
            .putBoolean(KEY_INCLUDE_DM, cfg.includeDmUploads)
        SecureKeyVault.putEncrypted(context, editor, KEY_STREAM_TOKEN, cfg.streamBotToken)
        SecureKeyVault.putEncrypted(context, editor, KEY_CHANNEL_ID, cfg.streamChannelId)
        editor.apply()
    }

    fun loadLastSkippedDetails(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_SKIPPED, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").map { it.trim() }.filter { it.isNotBlank() }
    }

    fun loadCachedSongs(context: Context): List<Song> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TRACKS_JSON, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optLong("id", 0L)
                    val fileId = o.optString("fileId", "").takeIf { it.isNotBlank() } ?: continue
                    val title = o.optString("title", "Unknown Track")
                    val artist = o.optString("artist", "").ifBlank { "Unknown Artist" }
                    val album = o.optString("album", "").ifBlank { "Unknown Album" }
                    val fileName = o.optString("fileName", "$title.mp3")
                    val mime = o.optString("mime", "audio/mpeg")
                    val size = o.optLong("size", 0L)
                    val durMs = o.optLong("durationMs", 0L)
                    val addedSec = o.optLong("addedSec", 0L)
                    val artPath = o.optString("artPath", "").takeIf { it.isNotBlank() }
                    val artUri = artPath?.let { p ->
                        val f = File(p)
                        if (f.exists() && f.length() > 0L) Uri.fromFile(f) else null
                    } ?: o.optString("artUrl", "").takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                        ?: Uri.EMPTY
                    val chunkIds = buildList {
                        val cArr = o.optJSONArray("chunkFileIds")
                        if (cArr != null) {
                            for (ci in 0 until cArr.length()) {
                                val cid = cArr.optString(ci).trim()
                                if (cid.isNotBlank()) add(cid)
                            }
                        }
                    }
                    add(
                        Song(
                            id = id,
                            title = title,
                            artist = artist,
                            albumArtist = o.optString("albumArtist", artist).ifBlank { artist },
                            album = album,
                            albumId = -((album.lowercase().hashCode().toLong() and 0x7FFFFFFFL) + 5_000L),
                            genre = o.optString("genre", "").ifBlank { "Music" },
                            year = o.optInt("year", 0),
                            trackNumber = 0,
                            durationMs = durMs,
                            sizeBytes = size,
                            dateAddedSec = addedSec,
                            dateModifiedSec = addedSec,
                            mimeType = mime,
                            displayName = fileName,
                            relativePath = if (chunkIds.size > 1) "Telegram Channel (${chunkIds.size} parts)/" else "Telegram Channel/",
                            dataPath = "",
                            bitrateKbps = if (durMs > 0L && size > 0L) ((size * 8L) / durMs).toInt() else 320,
                            uri = Uri.parse("tg://file/$fileId"),
                            albumArtUri = artUri,
                            isCloudStream = true,
                            cloudProvider = "telegram",
                            telegramFileId = fileId,
                            telegramFileName = fileName,
                            telegramMime = mime,
                            telegramChunkFileIds = chunkIds
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    data class RemovedTrackInfo(
        val songId: Long,
        val uniqueId: String,
        val fbKey: String,
        val fileId: String,
        val title: String,
        val sizeBytes: Long,
        val messageIds: List<Long> = emptyList(),
        val chunkFileIds: List<String> = emptyList(),
        val album: String = ""
    )

    private const val KEY_DELETED_IDS = "deleted_track_ids"

    private fun loadDeletedIds(context: Context): LinkedHashSet<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DELETED_IDS, "").orEmpty()
        val set = LinkedHashSet<String>()
        raw.split('\n').map { it.trim() }.filter { it.isNotBlank() }.forEach { set.add(it) }
        return set
    }

    private fun recordDeletedIds(context: Context, ids: List<String>) {
        val clean = ids.map { it.trim() }.filter { it.isNotBlank() }
        if (clean.isEmpty()) return
        val set = loadDeletedIds(context)
        clean.forEach { set.add(it) }
        val trimmed = set.toList().takeLast(1000)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DELETED_IDS, trimmed.joinToString("\n"))
            .apply()
    }

    /** Clears tombstones when the user intentionally re-uploads / re-inserts a song. */
    fun removeDeletedIdsForReinsert(context: Context, ids: List<String>) {
        val toRemove = ids.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (toRemove.isEmpty()) return
        val set = loadDeletedIds(context)
        if (set.removeAll(toRemove)) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DELETED_IDS, set.joinToString("\n"))
                .apply()
        }
    }

    /** Stamps the authoritative Firebase node key onto an uploaded track so future remote deletions prune cleanly. */
    fun markCachedTrackFbKey(context: Context, uniqueId: String, fbKey: String) {
        if (uniqueId.isBlank() || fbKey.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getRawCachedTracksArray(context)
        var changed = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("uniqueId") == uniqueId || o.optString("fileId") == uniqueId) {
                o.put("fbKey", fbKey)
                changed = true
            }
        }
        if (changed) prefs.edit().putString(KEY_TRACKS_JSON, arr.toString()).apply()
    }

    private fun evictCacheFilesByIds(context: Context, songIds: Set<Long>, fileIds: Set<String>) {
        val dir = streamCacheDir(context)
        val prefixes = buildSet {
            for (sid in songIds) {
                for (fid in fileIds) {
                    if (fid.isNotBlank()) add(sanitizeFileKey(sid.toString() + "_" + fid.takeLast(12)))
                }
                add(sanitizeFileKey("${sid}_"))
            }
        }
        if (prefixes.isNotEmpty()) {
            runCatching {
                dir.listFiles()?.forEach { f ->
                    if (prefixes.any { p -> f.name.startsWith(p) }) f.delete()
                }
            }
        }
        fileIds.forEach { if (it.isNotBlank()) invalidateStreamUrl(it) }
    }

    fun deleteChannelMessagesForRemovedTrack(context: Context, messageIds: List<Long>): Int {
        if (messageIds.isEmpty()) return 0
        val cfg = loadConfig(context)
        val token = cfg.streamBotToken.trim()
        val channelId = cfg.streamChannelId.trim().replace(" ", "")
        if (token.isBlank() || channelId.isBlank()) return 0
        return deleteTelegramMessagesSync(token, channelId, messageIds)
    }

    fun removeCachedSongReturningInfo(context: Context, songId: Long): RemovedTrackInfo? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TRACKS_JSON, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            var target: JSONObject? = null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optLong("id", 0L) == songId) {
                    target = o
                    break
                }
            }
            val t = target ?: return@runCatching null
            val targetUnique = t.optString("uniqueId").trim()
            val targetFbKey = t.optString("fbKey").trim()
            val targetFileId = t.optString("fileId").trim()
            val msgIds = LinkedHashSet<Long>()
            val allFileIds = LinkedHashSet<String>()
            val allSongIds = LinkedHashSet<Long>()

            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val oid = o.optLong("id", 0L)
                val ou = o.optString("uniqueId").trim()
                val ofb = o.optString("fbKey").trim()
                val ofid = o.optString("fileId").trim()
                val isCloneOfTarget = oid == songId ||
                    (targetFileId.isNotBlank() && ofid == targetFileId) ||
                    (targetUnique.isNotBlank() && ou == targetUnique) ||
                    (targetFbKey.isNotBlank() && ofb == targetFbKey)
                if (isCloneOfTarget) {
                    allSongIds.add(oid)
                    if (ofid.isNotBlank()) allFileIds.add(ofid)
                    o.optJSONArray("chunkFileIds")?.let { ca ->
                        for (c in 0 until ca.length()) ca.optString(c).takeIf { it.isNotBlank() }?.let { allFileIds.add(it) }
                    }
                    o.optJSONArray("messageIds")?.let { ma ->
                        for (m in 0 until ma.length()) ma.optLong(m, 0L).takeIf { it > 0L }?.let { msgIds.add(it) }
                    }
                    o.optLong("messageId", 0L).takeIf { it > 0L }?.let { msgIds.add(it) }
                    o.optString("artPath").takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
                } else {
                    kept.put(o)
                }
            }
            prefs.edit().putString(KEY_TRACKS_JSON, kept.toString()).apply()
            allSongIds.forEach { cancelActiveChunkSession(it) }
            evictCacheFilesByIds(context, allSongIds, allFileIds)
            val removedInfo = RemovedTrackInfo(
                songId = songId,
                uniqueId = targetUnique,
                fbKey = targetFbKey,
                fileId = targetFileId,
                title = t.optString("title"),
                sizeBytes = t.optLong("size", 0L),
                messageIds = msgIds.toList(),
                chunkFileIds = allFileIds.toList(),
                album = t.optString("album")
            )
            recordDeletedIds(context, listOf(removedInfo.uniqueId, removedInfo.fbKey, removedInfo.fileId))
            removedInfo
        }.getOrNull()
    }

    fun removeCachedSong(context: Context, songId: Long): Boolean =
        removeCachedSongReturningInfo(context, songId) != null

    fun clearCachedSongs(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_TRACKS_JSON, "[]")
            .putLong(KEY_LAST_UPDATE_ID, 0L)
            .putString(KEY_LAST_SKIPPED, "")
            .putString(KEY_PENDING_CHUNKS, "{}")
            .apply()
        runCatching { thumbDir(context).listFiles()?.forEach { it.delete() } }
        runCatching { streamCacheDir(context).listFiles()?.forEach { it.delete() } }
        synchronized(freshUrlCache) { freshUrlCache.clear() }
    }

    suspend fun syncChannelTracks(context: Context): TelegramSyncResult = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        val token = cfg.streamBotToken.trim()
        if (token.isBlank()) {
            return@withContext TelegramSyncResult(0, 0, 0, emptyList(), "Add your Streaming Bot Token in Settings first.")
        }
        val filterChannel = cfg.streamChannelId.trim().replace(" ", "")
        val filterSig = "$filterChannel|dm=${cfg.includeDmUploads}"
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevSig = prefs.getString(KEY_LAST_FILTER_SIG, "").orEmpty()
        val existingArr = runCatching { JSONArray(prefs.getString(KEY_TRACKS_JSON, "[]")) }.getOrElse { JSONArray() }
        val existingKeys = mutableSetOf<String>()
        for (i in 0 until existingArr.length()) {
            existingArr.optJSONObject(i)?.optString("uniqueId")?.takeIf { it.isNotBlank() }?.let { existingKeys.add(it) }
        }
        // Reset offset when filter changes so previously skipped DM/channel tracks are scanned cleanly!
        val lastUpdateId = if (prevSig != filterSig) 0L else prefs.getLong(KEY_LAST_UPDATE_ID, 0L)
        var maxUpdateId = lastUpdateId
        var newlyAdded = 0
        var skippedLarge = 0
        val skippedDetails = mutableListOf<String>()
        var batchSize = 0

        val ok = runCatching {
            val offsetParam = if (lastUpdateId > 0L) "&offset=${lastUpdateId + 1}" else ""
            val allowed = URLEncoder.encode("""["channel_post","edited_channel_post","message"]""", "UTF-8")
            val url = "https://api.telegram.org/bot$token/getUpdates?limit=100$offsetParam&allowed_updates=$allowed"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 15_000
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (code !in 200..299) {
                return@withContext TelegramSyncResult(existingArr.length(), 0, 0, emptyList(), "Telegram HTTP $code: ${body.take(100)}")
            }

            val root = JSONObject(body)
            val updates = root.optJSONArray("result") ?: JSONArray()
            val pendingGroups = runCatching {
                JSONObject(prefs.getString(KEY_PENDING_CHUNKS, "{}").orEmpty())
            }.getOrElse { JSONObject() }
            batchSize = updates.length()
            for (i in 0 until updates.length()) {
                val u = updates.optJSONObject(i) ?: continue
                val uid = u.optLong("update_id", 0L)
                if (uid > maxUpdateId) maxUpdateId = uid

                val isChannelPost = u.has("channel_post") || u.has("edited_channel_post")
                val msg = u.optJSONObject("channel_post")
                    ?: u.optJSONObject("edited_channel_post")
                    ?: u.optJSONObject("message")
                    ?: continue
                val chat = msg.optJSONObject("chat")
                val chatType = chat?.optString("type").orEmpty()
                val chatId = chat?.optLong("id", 0L)?.toString().orEmpty()

                val matchesFilter = when {
                    cfg.includeDmUploads && !isChannelPost && chatType == "private" -> true
                    filterChannel.isNotBlank() -> chatId == filterChannel
                    else -> true
                }
                if (!matchesFilter) continue

                val captionRaw = msg.optString("caption").orEmpty()
                val doc = msg.optJSONObject("document")

                // Grouped chunk manifest detection (AMOCHUNK:{...}) — merges all N parts into ONE single song!
                if (doc != null && captionRaw.startsWith(CHUNK_CAPTION_PREFIX)) {
                    val meta = runCatching { JSONObject(captionRaw.removePrefix(CHUNK_CAPTION_PREFIX).trim()) }.getOrNull()
                    val groupId = meta?.optString("g")?.takeIf { it.isNotBlank() }
                    val partNum = meta?.optInt("p", 0) ?: 0
                    val totalParts = meta?.optInt("n", 0) ?: 0
                    val chunkFileId = doc.optString("file_id").takeIf { it.isNotBlank() }
                    if (meta != null && groupId != null && partNum >= 1 && totalParts >= 1 && chunkFileId != null) {
                        val grpKey = "grp_$groupId"
                        if (existingKeys.contains(grpKey)) continue
                        val grpObj = pendingGroups.optJSONObject(groupId) ?: JSONObject().apply {
                            put("meta", meta)
                            put("parts", JSONObject())
                            put("date", msg.optLong("date", System.currentTimeMillis() / 1000L))
                        }
                        val partsMap = grpObj.optJSONObject("parts") ?: JSONObject()
                        partsMap.put(partNum.toString(), chunkFileId)
                        grpObj.put("parts", partsMap)
                        if (partNum == 1) {
                            val thumbFid = doc.optJSONObject("thumbnail")?.optString("file_id")?.takeIf { it.isNotBlank() }
                                ?: doc.optJSONObject("thumb")?.optString("file_id")?.takeIf { it.isNotBlank() }
                            if (thumbFid != null) grpObj.put("thumbFileId", thumbFid)
                        }
                        pendingGroups.put(groupId, grpObj)

                        if (partsMap.length() >= totalParts) {
                            val orderedIds = JSONArray()
                            var complete = true
                            for (pi in 1..totalParts) {
                                val fid = partsMap.optString(pi.toString()).takeIf { it.isNotBlank() }
                                if (fid == null) { complete = false; break }
                                orderedIds.put(fid)
                            }
                            if (complete && existingKeys.add(grpKey)) {
                                val mObj = grpObj.optJSONObject("meta") ?: meta
                                val rawTitle = mObj.optString("t").ifBlank { mObj.optString("f").substringBeforeLast('.') }
                                val title = SmartMetadataScanner.cleanSongTitleOnly(rawTitle).ifBlank { rawTitle }
                                val artist = mObj.optString("a").trim()
                                val thumbFid = grpObj.optString("thumbFileId").takeIf { it.isNotBlank() }
                                val savedThumb = thumbFid?.let { downloadThumbLocally(context, token, it, grpKey) }
                                val stableNegId = -((grpKey.hashCode().toLong() and 0x7FFFFFFFL) + 10_000L)
                                existingArr.put(JSONObject().apply {
                                    put("id", stableNegId)
                                    put("uniqueId", grpKey)
                                    put("fileId", orderedIds.getString(0))
                                    put("chunkFileIds", orderedIds)
                                    put("title", title)
                                    put("artist", artist)
                                    put("albumArtist", mObj.optString("aa").ifBlank { artist })
                                    put("album", mObj.optString("al"))
                                    put("fileName", mObj.optString("f").ifBlank { "$title.flac" })
                                    put("mime", mObj.optString("m").ifBlank { "audio/flac" })
                                    put("size", mObj.optLong("s", 0L))
                                    put("durationMs", mObj.optLong("d", 0L))
                                    put("addedSec", grpObj.optLong("date", System.currentTimeMillis() / 1000L))
                                    put("genre", mObj.optString("gr"))
                                    put("year", mObj.optInt("y", 0))
                                    put("metadataLocked", true)
                                    if (!thumbFid.isNullOrBlank()) put("thumbFileId", thumbFid)
                                    if (!savedThumb.isNullOrBlank()) put("artPath", savedThumb)
                                })
                                pendingGroups.remove(groupId)
                                newlyAdded++
                            }
                        }
                        continue
                    }
                }

                val audio = msg.optJSONObject("audio")
                val mediaObj = audio ?: if (doc != null && (doc.optString("mime_type").startsWith("audio/", true) || isAudioExt(doc.optString("file_name")))) doc else null
                if (mediaObj == null) continue

                val rawFileName = mediaObj.optString("file_name").ifBlank { "telegram_${msg.optLong("message_id")}.mp3" }
                val (parsedTitle, parsedArtist) = parseTitleArtistFromFilename(rawFileName)
                val rawTitle = mediaObj.optString("title").ifBlank { parsedTitle }
                val title = SmartMetadataScanner.cleanSongTitleOnly(rawTitle).ifBlank { rawTitle }

                val size = mediaObj.optLong("file_size", 0L)
                if (size > MAX_BOT_API_BYTES) {
                    skippedLarge++
                    val mb = "%.1f MB".format(size / (1024.0 * 1024.0))
                    val where = if (isChannelPost) "Channel" else "DM"
                    skippedDetails.add("$title ($mb · $where)")
                    continue
                }
                val fileId = mediaObj.optString("file_id").takeIf { it.isNotBlank() } ?: continue
                val uniqueId = mediaObj.optString("file_unique_id").ifBlank { fileId }
                val thumbFileId = mediaObj.optJSONObject("thumbnail")?.optString("file_id")
                    ?.takeIf { it.isNotBlank() }
                    ?: mediaObj.optJSONObject("thumb")?.optString("file_id")
                        ?.takeIf { it.isNotBlank() }

                if (!existingKeys.add(uniqueId)) {
                    // Backfill missing thumbnail on already-synced songs!
                    if (thumbFileId != null) {
                        for (ei in 0 until existingArr.length()) {
                            val eo = existingArr.optJSONObject(ei) ?: continue
                            if (eo.optString("uniqueId") == uniqueId) {
                                val oldPath = eo.optString("artPath")
                                if (oldPath.isBlank() || !File(oldPath).exists()) {
                                    downloadThumbLocally(context, token, thumbFileId, uniqueId)?.let {
                                        eo.put("artPath", it)
                                    }
                                }
                                break
                            }
                        }
                    }
                    continue
                }
                val deletedIds = loadDeletedIds(context)
                if (uniqueId in deletedIds || fileId in deletedIds) continue

                val performer = mediaObj.optString("performer").ifBlank {
                    parsedArtist.ifBlank {
                        msg.optString("caption").lineSequence().firstOrNull()?.take(48).orEmpty()
                    }
                }.trim()
                val durMs = mediaObj.optLong("duration", 0L) * 1000L
                val mime = mediaObj.optString("mime_type").ifBlank { "audio/mpeg" }
                val addedSec = msg.optLong("date", System.currentTimeMillis() / 1000L)
                val stableNegId = -((uniqueId.hashCode().toLong() and 0x7FFFFFFFL) + 10_000L)

                // Download thumbnail locally (if available) as temp placeholder while HD art enriches!
                val savedThumbPath = if (thumbFileId != null) {
                    downloadThumbLocally(context, token, thumbFileId, uniqueId)
                } else null

                // Never store channel name "MyMusicCloud" as Album or "Cloud" as Genre!
                existingArr.put(JSONObject().apply {
                    put("id", stableNegId)
                    put("uniqueId", uniqueId)
                    put("fileId", fileId)
                    put("title", title)
                    put("artist", performer)
                    put("albumArtist", performer)
                    put("album", "")
                    put("fileName", rawFileName)
                    put("mime", mime)
                    put("size", size)
                    put("durationMs", durMs)
                    put("addedSec", addedSec)
                    put("genre", "")
                    put("year", 0)
                    if (!thumbFileId.isNullOrBlank()) put("thumbFileId", thumbFileId)
                    if (!savedThumbPath.isNullOrBlank()) put("artPath", savedThumbPath)
                })
                newlyAdded++
            }
            prefs.edit().putString(KEY_PENDING_CHUNKS, pendingGroups.toString()).apply()
            true
        }.getOrElse { ex ->
            return@withContext TelegramSyncResult(existingArr.length(), 0, skippedLarge, skippedDetails, ex.message ?: "Network error")
        }

        if (ok) {
            // Only advance Telegram's server-side offset when queue hits 100 updates
            // so switching between DM / Channel ID filters during testing keeps recent posts available!
            val persistedOffset = if (batchSize >= 100) maxUpdateId else lastUpdateId
            prefs.edit()
                .putString(KEY_TRACKS_JSON, existingArr.toString())
                .putLong(KEY_LAST_UPDATE_ID, persistedOffset)
                .putString(KEY_LAST_FILTER_SIG, filterSig)
                .putString(KEY_LAST_SKIPPED, skippedDetails.joinToString("\n"))
                .apply()
        }
        val msg = buildString {
            if (newlyAdded > 0) append("Synced $newlyAdded new ${if (newlyAdded == 1) "song" else "songs"}!")
            else append("${existingArr.length()} Telegram ${if (existingArr.length() == 1) "song" else "songs"} ready")
            if (skippedLarge > 0) append(" · Skipped $skippedLarge (>20 MB limit)")
        }
        TelegramSyncResult(existingArr.length(), newlyAdded, skippedLarge, skippedDetails, msg)
    }

    private fun isLowResArtFile(path: String): Boolean {
        if (path.isBlank()) return true
        val f = File(path)
        if (!f.exists() || f.length() < 1024L) return true
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, opts)
        return opts.outWidth < 400 || opts.outHeight < 400
    }

    data class TelegramExistingMatch(
        val uniqueId: String,
        val fileName: String,
        val mime: String,
        val sizeBytes: Long,
        val durationMs: Long,
        val messageIds: List<Long>,
        val qualityScore: Int,
        val qualityLabel: String
    )

    data class TelegramUpgradeCheck(
        val existing: TelegramExistingMatch?,
        val shouldUpgrade: Boolean,
        val incomingLabel: String,
        val existingLabel: String
    )

    fun qualityScoreAndLabel(fileName: String, mime: String, sizeBytes: Long, durationMs: Long): Pair<Int, String> {
        val lowerName = fileName.lowercase()
        val lowerMime = mime.lowercase()
        val isLossless = lowerName.endsWith(".flac") || lowerName.endsWith(".wav") ||
            lowerName.endsWith(".alac") || lowerName.endsWith(".aiff") || lowerName.endsWith(".aif") ||
            lowerName.endsWith(".dsf") || lowerName.endsWith(".dff") || lowerName.endsWith(".wv") ||
            lowerMime.contains("flac") || lowerMime.contains("wav") || lowerMime.contains("alac") || lowerMime.contains("aiff")
        val estKbps = if (durationMs > 0L && sizeBytes > 0L) ((sizeBytes * 8L) / durationMs).toInt() else 0
        return when {
            isLossless && (sizeBytes > 20L * 1024L * 1024L || estKbps >= 1400) -> 400 to "Hi-Res Lossless"
            isLossless -> 300 to "Lossless"
            lowerName.endsWith(".m4a") || lowerName.endsWith(".aac") || lowerMime.contains("mp4") || lowerMime.contains("aac") -> 200 to "AAC"
            lowerName.endsWith(".mp3") || lowerName.endsWith(".ogg") || lowerName.endsWith(".opus") || lowerMime.contains("mpeg") -> 100 to "MP3"
            else -> 50 to "Audio"
        }
    }

    fun findExistingMatch(context: Context, song: Song): TelegramExistingMatch? {
        val normTitle = song.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
        val normFile = song.displayName.substringBeforeLast('.').lowercase().replace(Regex("""[^a-z0-9]"""), "")
        val arr = getRawCachedTracksArray(context)
        var best: TelegramExistingMatch? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val et = o.optString("title").lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val ef = o.optString("fileName").substringBeforeLast('.').lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val matches = (normTitle.isNotBlank() && et == normTitle) || (normFile.isNotBlank() && ef == normFile)
            if (!matches) continue
            val fn = o.optString("fileName")
            val mm = o.optString("mime")
            val sz = o.optLong("size", 0L)
            val dur = o.optLong("durationMs", 0L)
            val (qScore, qLabel) = qualityScoreAndLabel(fn, mm, sz, dur)
            val msgIds = buildList {
                val mArr = o.optJSONArray("messageIds")
                if (mArr != null) {
                    for (k in 0 until mArr.length()) {
                        val mid = mArr.optLong(k, 0L)
                        if (mid > 0L) add(mid)
                    }
                }
                val single = o.optLong("messageId", 0L)
                if (single > 0L && single !in this) add(single)
            }
            val cand = TelegramExistingMatch(
                uniqueId = o.optString("uniqueId").ifBlank { o.optString("fileId") },
                fileName = fn,
                mime = mm,
                sizeBytes = sz,
                durationMs = dur,
                messageIds = msgIds,
                qualityScore = qScore,
                qualityLabel = qLabel
            )
            // If multiple stale records exist, keep highest quality reference for comparison
            if (best == null || cand.qualityScore > best.qualityScore ||
                (cand.qualityScore == best.qualityScore && cand.sizeBytes > best.sizeBytes)
            ) {
                best = cand
            }
        }
        return best
    }

    fun checkQualityUpgrade(context: Context, song: Song): TelegramUpgradeCheck {
        val (inScore, inLabel) = qualityScoreAndLabel(song.displayName, song.mimeType, song.sizeBytes, song.durationMs)
        val existing = findExistingMatch(context, song)
            ?: return TelegramUpgradeCheck(null, false, inLabel, "")
        val higherTier = inScore > existing.qualityScore
        val muchLargerSameTier = inScore == existing.qualityScore &&
            existing.sizeBytes > 0L &&
            song.sizeBytes > (existing.sizeBytes * 1.15).toLong()
        return TelegramUpgradeCheck(
            existing = existing,
            shouldUpgrade = higherTier || muchLargerSameTier,
            incomingLabel = inLabel,
            existingLabel = existing.qualityLabel
        )
    }

    fun isSongPresent(context: Context, song: Song): Boolean = findExistingMatch(context, song) != null

    private fun deleteTelegramMessagesSync(token: String, channelId: String, messageIds: List<Long>): Int {
        if (messageIds.isEmpty()) return 0
        var deleted = 0
        for (mid in messageIds.distinct()) {
            if (mid <= 0L) continue
            runCatching {
                val url = "https://api.telegram.org/bot$token/deleteMessage"
                val body = "chat_id=${java.net.URLEncoder.encode(channelId, "UTF-8")}&message_id=$mid"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    setRequestProperty("Connection", "close")
                }
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                conn.disconnect()
                if (code in 200..299) deleted++
            }
        }
        return deleted
    }

    private fun removeOldTrackAndReplaceFirebaseSync(
        context: Context,
        token: String,
        channelId: String,
        oldMatch: TelegramExistingMatch,
        newUniqueId: String
    ): Int {
        // 1. Try deleting old message(s) from Telegram Channel (silently ignored if >48h old or no permission!)
        val deletedMsgs = deleteTelegramMessagesSync(token, channelId, oldMatch.messageIds)

        // 2. Remove old lower-quality / replaced record(s) from local tracks_json cache
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getRawCachedTracksArray(context)
        val kept = JSONArray()
        val oldSongIds = mutableSetOf<Long>()
        val oldFileIds = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val u = o.optString("uniqueId").ifBlank { o.optString("fileId") }
            if (u == oldMatch.uniqueId && u != newUniqueId) {
                oldSongIds.add(o.optLong("id", 0L))
                o.optString("fileId").takeIf { it.isNotBlank() }?.let { oldFileIds.add(it) }
                o.optJSONArray("chunkFileIds")?.let { ca ->
                    for (c in 0 until ca.length()) ca.optString(c).takeIf { it.isNotBlank() }?.let { oldFileIds.add(it) }
                }
                o.optString("artPath").takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
                continue
            }
            kept.put(o)
        }
        prefs.edit().putString(KEY_TRACKS_JSON, kept.toString()).apply()

        // 3. Remove old cached stream file(s) using the EXACT cache naming scheme so player streams the new file!
        oldSongIds.forEach { cancelActiveChunkSession(it) }
        evictCacheFilesByIds(context, oldSongIds, oldFileIds)
        runCatching {
            val safeOld = sanitizeFileKey(oldMatch.uniqueId)
            streamCacheDir(context).listFiles()?.forEach { f ->
                if (f.name.contains(safeOld)) f.delete()
            }
        }

        // 4. Delete old lower-quality Firebase node so friends' catalog points cleanly to the NEW ID/parts!
        if (oldMatch.uniqueId.isNotBlank() && oldMatch.uniqueId != newUniqueId) {
            runCatching { FirebaseCatalogStore.deleteSongRecordSync(context, oldMatch.uniqueId) }
        }
        return deletedMsgs
    }

    /**
     * Uploads a local song directly to the user's private Telegram Channel:
     * - Files <= 18 MB: uploaded as normal playable sendAudio (works directly inside Telegram too!).
     * - Files > 18 MB: automatically split into bit-for-bit 18 MB binary document chunks (part 1..N)
     *   with a structured AMOCHUNK caption manifest so the app merges them into ONE song,
     *   downloads part 1 + remaining parts in parallel, and rejoins losslessly with zero seek lag!
     */
    private fun awaitWhilePaused(
        isPaused: () -> Boolean,
        isCancelled: () -> Boolean,
        onPauseStateChanged: (Boolean) -> Unit
    ): Boolean {
        if (isCancelled()) return true
        if (isPaused()) {
            onPauseStateChanged(true)
            while (isPaused() && !isCancelled()) {
                try {
                    Thread.sleep(200L)
                } catch (_: InterruptedException) {
                    return true
                }
            }
            onPauseStateChanged(false)
        }
        return isCancelled()
    }

    suspend fun uploadSongToTelegram(
        context: Context,
        song: Song,
        skipReTag: Boolean = false,
        explicitArtUrl: String = "",
        forceReplace: Boolean = false,
        isPaused: () -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
        onPauseStateChanged: (Boolean) -> Unit = {},
        onProgress: (Int) -> Unit = {}
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
            return@withContext false to "Cancelled"
        }
        val cfg = loadConfig(context)
        val token = cfg.streamBotToken.trim()
        val channelId = cfg.streamChannelId.trim().replace(" ", "")
        if (token.isBlank()) {
            return@withContext false to "Add your Streaming Bot Token in Settings → Telegram first."
        }
        if (channelId.isBlank()) {
            return@withContext false to "Add your Private Channel ID (-100…) in Settings → Telegram first."
        }
        val upgradeCheck = checkQualityUpgrade(context, song)
        if (!forceReplace && upgradeCheck.existing != null && !upgradeCheck.shouldUpgrade) {
            return@withContext false to "Already in Telegram (${upgradeCheck.existingLabel}) — same or higher quality."
        }
        val oldToReplace = if (upgradeCheck.shouldUpgrade || (forceReplace && upgradeCheck.existing != null)) {
            upgradeCheck.existing
        } else null
        val rawExt = song.displayName.substringAfterLast('.', "").lowercase()
            .takeIf { it.isNotBlank() && it != "audio" }
            ?: when {
                song.mimeType.contains("flac", true) -> "flac"
                song.mimeType.contains("mp4", true) || song.mimeType.contains("m4a", true) || song.mimeType.contains("aac", true) -> "m4a"
                song.mimeType.contains("ogg", true) || song.mimeType.contains("opus", true) -> "ogg"
                else -> "mp3"
            }
        val fileName = song.displayName.ifBlank { "${song.title}.$rawExt" }.replace(Regex("""[\\/:*?"<>|]"""), "_")
        val multipartFileName = asciiSafeMultipartFileName(fileName, rawExt)
        val mime = song.mimeType.takeIf { it.startsWith("audio/") } ?: when (rawExt) {
            "flac" -> "audio/flac"
            "m4a", "mp4", "alac" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            else -> "audio/mpeg"
        }

        // Pre-upload AI analysis: split singers/artists, lead actors/actresses, music director,
        // and classify mood/vibe genres BEFORE uploading to Telegram so Firebase + smart playlists
        // receive accurate structured metadata (never duplicates song names inside playlists).
        val preAnalyzedMeta: AnalyzedSongMetadata? = if (FirebaseCatalogStore.loadConfig(context).canWrite) {
            runCatching {
                val aiPrefs = context.getSharedPreferences("smart_scan_prefs", Context.MODE_PRIVATE)
                val gKey = SecureKeyVault.getSecret(context, aiPrefs, "gemini_api_key")
                val gModel = aiPrefs.getString("selected_gemini_model", SmartMetadataScanner.MODEL_AUTO)
                    ?: SmartMetadataScanner.MODEL_AUTO
                SongMetaAiAnalyzer.analyzeSong(
                    title = song.title,
                    artist = song.artist,
                    albumArtist = song.albumArtist,
                    album = song.album,
                    year = song.year,
                    genre = song.genre,
                    geminiApiKey = gKey,
                    selectedModel = gModel
                )
            }.getOrNull()
        } else null

        // Embed the EXACT edited metadata & cover image into the .mp3/.flac file bytes themselves
        // so anyone downloading directly from Telegram (or rejoining chunks) gets the updated tags & cover!
        val taggedFile = if (skipReTag) null else AudioTagEmbedder.createTaggedCopyIfSupported(context, song)
        val thumbJpeg = AudioTagEmbedder.createTelegramThumbBytes(context, song.albumArtUri)
        val uploadSize = AudioTagEmbedder.getReadableSizeForUpload(context, song, taggedFile)
        if (uploadSize <= 0L) {
            taggedFile?.delete()
            return@withContext false to "Could not read local audio file size."
        }

        // Route >18 MB songs into lossless multi-part chunked upload!
        if (uploadSize > CHUNK_SIZE_BYTES) {
            return@withContext uploadChunkedSongToTelegram(
                context = context,
                token = token,
                channelId = channelId,
                song = song,
                taggedFile = taggedFile,
                uploadSize = uploadSize,
                fileName = fileName,
                mime = mime,
                thumbJpeg = thumbJpeg,
                oldToReplace = oldToReplace,
                existingLabel = upgradeCheck.existingLabel,
                incomingLabel = upgradeCheck.incomingLabel,
                explicitArtUrl = explicitArtUrl,
                analyzedMeta = preAnalyzedMeta,
                isPaused = isPaused,
                isCancelled = isCancelled,
                onPauseStateChanged = onPauseStateChanged,
                onProgress = onProgress
            )
        }

        val boundary = "----AppleMusicOffline${System.currentTimeMillis()}"
        // Stage into a local temp file if needed so retries NEVER hit an exhausted InputStream,
        // and send with exact Content-Length (`setFixedLengthStreamingMode`) + `Connection: close`
        // to eliminate Telegram nginx `Connection reset` and mid-upload hangs on 5G/Wi-Fi!
        val stagedSingleFile: File? = if (taggedFile != null && taggedFile.exists()) {
            taggedFile
        } else {
            runCatching {
                val f = File(context.cacheDir, "tg_single_${System.currentTimeMillis()}.tmp")
                AudioTagEmbedder.openStreamForUpload(context, song, null)?.use { inp ->
                    f.outputStream().use { out -> inp.copyTo(out, 64 * 1024) }
                } ?: return@runCatching null
                f
            }.getOrNull()
        }
        val ownsStagedSingle = stagedSingleFile !== taggedFile
        if (stagedSingleFile == null || !stagedSingleFile.exists() || stagedSingleFile.length() <= 0L) {
            if (ownsStagedSingle) runCatching { stagedSingleFile?.delete() }
            runCatching { taggedFile?.delete() }
            return@withContext false to "Could not open local audio file."
        }
        val actualSize = stagedSingleFile.length()
        val headerBytes = buildString {
            fun addField(name: String, value: String) {
                append("--$boundary\r\n")
                append("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                append(value)
                append("\r\n")
            }
            addField("chat_id", channelId)
            addField("title", song.title)
            addField("performer", song.artist)
            if (song.durationMs > 0L) addField("duration", (song.durationMs / 1000L).toString())
        }.toByteArray(Charsets.UTF_8)
        val thumbHeader = if (thumbJpeg != null && thumbJpeg.isNotEmpty()) {
            ("--$boundary\r\nContent-Disposition: form-data; name=\"thumbnail\"; filename=\"cover.jpg\"\r\n" +
                "Content-Type: image/jpeg\r\n\r\n").toByteArray(Charsets.UTF_8)
        } else ByteArray(0)
        val thumbFooter = if (thumbJpeg != null && thumbJpeg.isNotEmpty()) "\r\n".toByteArray(Charsets.UTF_8) else ByteArray(0)
        val audioHeader = ("--$boundary\r\nContent-Disposition: form-data; name=\"audio\"; filename=\"$multipartFileName\"\r\n" +
            "Content-Type: $mime\r\n\r\n").toByteArray(Charsets.UTF_8)
        val footerBytes = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

        try {
            var lastErr = "Telegram upload failed"
            var successBody: String? = null
            var sendThumb = thumbJpeg != null && thumbJpeg.isNotEmpty()
            var attempt = 1
            while (attempt <= 3) {
                if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                    return@withContext false to "Cancelled"
                }
                val activeThumb = if (sendThumb) thumbJpeg else null
                val totalContentLen = headerBytes.size.toLong() +
                    (if (activeThumb != null) thumbHeader.size + activeThumb.size + thumbFooter.size else 0) +
                    audioHeader.size + actualSize + footerBytes.size
                var pausedDuringWrite = false
                val res = runCatching {
                    val url = "https://api.telegram.org/bot$token/sendAudio"
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        useCaches = false
                        connectTimeout = 25_000
                        readTimeout = 240_000
                        setFixedLengthStreamingMode(totalContentLen)
                        setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                        setRequestProperty("Connection", "close")
                    }
                    java.io.BufferedOutputStream(conn.outputStream, 32 * 1024).use { out ->
                        out.write(headerBytes)
                        if (activeThumb != null) {
                            out.write(thumbHeader)
                            out.write(activeThumb)
                            out.write(thumbFooter)
                        }
                        out.write(audioHeader)
                        stagedSingleFile.inputStream().use { inp ->
                            val buf = ByteArray(32 * 1024)
                            var sent = 0L
                            var lastPct = -1
                            while (true) {
                                if (isCancelled()) {
                                    conn.disconnect()
                                    return@runCatching Triple(-2, "", "Cancelled")
                                }
                                if (isPaused()) {
                                    pausedDuringWrite = true
                                    conn.disconnect()
                                    return@runCatching Triple(-3, "", "Paused")
                                }
                                val n = inp.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                sent += n
                                val pct = ((sent * 100L) / actualSize.coerceAtLeast(1L)).toInt().coerceIn(0, 99)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        out.write(footerBytes)
                        out.flush()
                    }
                    val code = conn.responseCode
                    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    conn.disconnect()
                    Triple(code, body, null as String?)
                }.getOrElse { ex ->
                    if (pausedDuringWrite) Triple(-3, "", "Paused")
                    else if (isCancelled()) Triple(-2, "", "Cancelled")
                    else Triple(-1, "", ex.message ?: "Connection reset")
                }

                val (code, body, ioErr) = res
                if (code == -2 || isCancelled()) {
                    return@withContext false to "Cancelled"
                }
                if (code == -3 || pausedDuringWrite) {
                    if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                        return@withContext false to "Cancelled"
                    }
                    continue
                }
                if (code in 200..299) {
                    successBody = body
                    break
                }
                val desc = if (code > 0) runCatching { JSONObject(body).optString("description") }.getOrNull().orEmpty() else ""
                val isThumbError = code == 400 && sendThumb &&
                    (desc.contains("thumb", true) || desc.contains("photo", true) || desc.contains("image", true))
                if (isThumbError) {
                    sendThumb = false
                    continue
                }
                val retryable = code == -1 || code == 429 || code in 500..599
                if (code > 0) {
                    lastErr = "Upload failed (HTTP $code): ${desc.ifBlank { body.take(120) }}"
                } else {
                    lastErr = ioErr ?: "Connection reset"
                }
                if (!retryable || attempt == 3) break
                val waitMs = if (code == 429) parseTelegramRetryAfterMs(body, attempt) else (1500L * attempt)
                var slept = 0L
                while (slept < waitMs) {
                    if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                        return@withContext false to "Cancelled"
                    }
                    Thread.sleep(200L)
                    slept += 200L
                }
                attempt++
            }
            if (successBody == null) {
                return@withContext false to lastErr
            }
            runCatching {
                val body = successBody
                val resultObj = JSONObject(body).optJSONObject("result")
                val uploadedMsgId = resultObj?.optLong("message_id", 0L) ?: 0L
                val audioObj = resultObj?.optJSONObject("audio")
                val fileId = audioObj?.optString("file_id").orEmpty()
                val uniqueId = audioObj?.optString("file_unique_id").orEmpty().ifBlank { fileId }
                val uploadedThumbFid = audioObj?.optJSONObject("thumbnail")?.optString("file_id")
                    ?.takeIf { it.isNotBlank() }
                    ?: audioObj?.optJSONObject("thumb")?.optString("file_id")?.takeIf { it.isNotBlank() }
                    .orEmpty()
                var deletedOldMsgs = 0
                if (fileId.isNotBlank()) {
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    // Clear any previous tombstone + evict stale cache bytes when re-inserting!
                    removeDeletedIdsForReinsert(context, listOf(uniqueId, fileId))
                    val existingArr = runCatching { JSONArray(prefs.getString(KEY_TRACKS_JSON, "[]")) }.getOrElse { JSONArray() }
                    val stableNegId = -((uniqueId.hashCode().toLong() and 0x7FFFFFFFL) + 10_000L)
                    evictCacheFilesByIds(context, setOf(stableNegId), setOf(fileId))
                    val copiedArtPath = copyLocalArtToCloudDir(context, song.albumArtUri, uniqueId)
                    val fbArtUrl = explicitArtUrl.ifBlank {
                        if (FirebaseCatalogStore.loadConfig(context).canWrite) {
                            findItunesMetadata("${song.title} ${song.artist}".trim(), song.title)?.hdArtUrl.orEmpty()
                        } else ""
                    }
                    existingArr.put(JSONObject().apply {
                        put("id", stableNegId)
                        put("uniqueId", uniqueId)
                        put("fileId", fileId)
                        if (uploadedMsgId > 0L) {
                            put("messageId", uploadedMsgId)
                            put("messageIds", JSONArray().put(uploadedMsgId))
                        }
                        put("title", song.title)
                        put("artist", song.artist)
                        put("albumArtist", song.albumArtist.ifBlank { song.artist })
                        put("album", song.album)
                        put("fileName", fileName)
                        put("mime", mime)
                        put("size", actualSize)
                        put("durationMs", song.durationMs)
                        put("addedSec", System.currentTimeMillis() / 1000L)
                        put("genre", song.genre)
                        put("year", song.year)
                        if (preAnalyzedMeta != null) {
                            put("genres", JSONArray().apply { preAnalyzedMeta.genres.forEach { put(it) } })
                            put("singers", JSONArray().apply { preAnalyzedMeta.singers.forEach { put(it) } })
                            put("actors", JSONArray().apply { preAnalyzedMeta.actors.forEach { put(it) } })
                            put("actresses", JSONArray().apply { preAnalyzedMeta.actresses.forEach { put(it) } })
                            if (preAnalyzedMeta.musicDirector.isNotBlank()) put("musicDirector", preAnalyzedMeta.musicDirector)
                            if (preAnalyzedMeta.language.isNotBlank()) put("language", preAnalyzedMeta.language)
                            put("aiAnalyzedAt", preAnalyzedMeta.analyzedAtMs)
                        }
                        put("metadataLocked", true)
                        if (uploadedThumbFid.isNotBlank()) put("thumbFileId", uploadedThumbFid)
                        if (fbArtUrl.isNotBlank()) put("artUrl", fbArtUrl)
                        if (!copiedArtPath.isNullOrBlank()) put("artPath", copiedArtPath)
                    })
                    prefs.edit().putString(KEY_TRACKS_JSON, existingArr.toString()).apply()
                    // Auto-publish metadata + Telegram file_id + artwork + AI smart playlists to Firebase when Owner mode is enabled!
                    runCatching {
                        FirebaseCatalogStore.publishSongRecordSync(
                            context = context,
                            uniqueKey = uniqueId,
                            fileId = fileId,
                            chunkFileIds = listOf(fileId),
                            title = song.title,
                            artist = song.artist,
                            albumArtist = song.albumArtist.ifBlank { song.artist },
                            album = song.album,
                            fileName = fileName,
                            mime = mime,
                            sizeBytes = actualSize,
                            durationMs = song.durationMs,
                            genre = song.genre,
                            year = song.year,
                            thumbFileId = uploadedThumbFid,
                            artUrl = fbArtUrl,
                            analyzedMeta = preAnalyzedMeta
                        )
                    }
                    if (oldToReplace != null) {
                        deletedOldMsgs = removeOldTrackAndReplaceFirebaseSync(context, token, channelId, oldToReplace, uniqueId)
                    }
                }
                onProgress(100)
                if (oldToReplace != null) {
                    val note = if (deletedOldMsgs > 0) "old message deleted" else "ID updated in Firebase"
                    true to "Upgraded \"${song.title}\" (${upgradeCheck.existingLabel} → ${upgradeCheck.incomingLabel}) · $note!"
                } else {
                    true to "Uploaded \"${song.title}\" to Telegram (tags & cover embedded)!"
                }
            }.getOrElse { ex ->
                false to (ex.message ?: "Telegram upload failed")
            }
        } finally {
            if (ownsStagedSingle) runCatching { stagedSingleFile.delete() }
            runCatching { taggedFile?.delete() }
        }
    }

    private fun buildChunkCaption(
        groupId: String,
        partNum: Int,
        totalParts: Int,
        totalSize: Long,
        fileName: String,
        mime: String,
        song: Song
    ): String {
        val j = JSONObject().apply {
            put("v", 1)
            put("g", groupId)
            put("p", partNum)
            put("n", totalParts)
            put("s", totalSize)
            put("f", fileName.take(90))
            put("m", mime.take(40))
            put("d", song.durationMs)
            put("t", song.title.take(120))
            put("a", song.artist.take(120))
            put("aa", song.albumArtist.ifBlank { song.artist }.take(100))
            put("al", song.album.take(100))
            put("gr", song.genre.take(40))
            put("y", song.year)
        }
        return "$CHUNK_CAPTION_PREFIX$j"
    }

    private fun uploadChunkedSongToTelegram(
        context: Context,
        token: String,
        channelId: String,
        song: Song,
        taggedFile: File?,
        uploadSize: Long,
        fileName: String,
        mime: String,
        thumbJpeg: ByteArray?,
        oldToReplace: TelegramExistingMatch? = null,
        existingLabel: String = "",
        incomingLabel: String = "",
        explicitArtUrl: String = "",
        analyzedMeta: AnalyzedSongMetadata? = null,
        isPaused: () -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
        onPauseStateChanged: (Boolean) -> Unit = {},
        onProgress: (Int) -> Unit
    ): Pair<Boolean, String> {
        val totalParts = estimateChunkCount(uploadSize)
        val groupId = "tg${System.currentTimeMillis().toString(36)}${(song.id.hashCode() and 0xFFFF).toString(16)}"
        val grpKey = "grp_$groupId"
        val baseName = fileName.substringBeforeLast('.').ifBlank { "track" }
        val chunkFileIds = mutableListOf<String>()
        val chunkMessageIds = mutableListOf<Long>()
        var part1ThumbFid = ""
        var totalBytesSent = 0L

        val partTmp = File(context.cacheDir, "tg_chunk_${groupId}.tmp")
        try {
            AudioTagEmbedder.openStreamForUpload(context, song, taggedFile)?.use { inp ->
                val ioBuf = ByteArray(64 * 1024)
                for (partIdx in 0 until totalParts) {
                    if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                        runCatching { partTmp.delete() }
                        return false to "Cancelled"
                    }
                    val partNum = partIdx + 1
                    val partLength = minOf(CHUNK_SIZE_BYTES, uploadSize - partIdx * CHUNK_SIZE_BYTES)
                    if (partLength <= 0L) break

                    // Buffer THIS single part to disk so transient `Connection reset` can retry ONLY this part!
                    var writtenToTmp = 0L
                    partTmp.outputStream().use { fout ->
                        var remaining = partLength
                        while (remaining > 0L) {
                            val toRead = minOf(ioBuf.size.toLong(), remaining).toInt()
                            val n = inp.read(ioBuf, 0, toRead)
                            if (n <= 0) break
                            fout.write(ioBuf, 0, n)
                            remaining -= n
                            writtenToTmp += n
                        }
                    }
                    if (writtenToTmp <= 0L) break

                    val safeChunkBase = asciiSafeMultipartFileName(fileName, "bin").substringBeforeLast('.')
                    val partFileName = "${safeChunkBase}_part${partNum}of${totalParts}.part"
                    val caption = buildChunkCaption(groupId, partNum, totalParts, uploadSize, fileName, mime, song)
                    val boundary = "----AppleMusicChunk${System.currentTimeMillis()}_$partNum"
                    val headerBytes = buildString {
                        append("--$boundary\r\n")
                        append("Content-Disposition: form-data; name=\"chat_id\"\r\n\r\n$channelId\r\n")
                        append("--$boundary\r\n")
                        append("Content-Disposition: form-data; name=\"caption\"\r\n\r\n$caption\r\n")
                    }.toByteArray(Charsets.UTF_8)
                    val thumbHeader = if (partNum == 1 && thumbJpeg != null && thumbJpeg.isNotEmpty()) {
                        ("--$boundary\r\nContent-Disposition: form-data; name=\"thumbnail\"; filename=\"cover.jpg\"\r\n" +
                            "Content-Type: image/jpeg\r\n\r\n").toByteArray(Charsets.UTF_8)
                    } else ByteArray(0)
                    val thumbFooter = if (partNum == 1 && thumbJpeg != null && thumbJpeg.isNotEmpty()) {
                        "\r\n".toByteArray(Charsets.UTF_8)
                    } else ByteArray(0)
                    val docHeader = ("--$boundary\r\nContent-Disposition: form-data; name=\"document\"; filename=\"$partFileName\"\r\n" +
                        "Content-Type: application/octet-stream\r\n\r\n").toByteArray(Charsets.UTF_8)
                    val footerBytes = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

                    var successBody: String? = null
                    var lastErr = "Part $partNum/$totalParts failed"
                    var sendThumb = partNum == 1 && thumbJpeg != null && thumbJpeg.isNotEmpty()
                    var attempt = 1
                    while (attempt <= 3) {
                        if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                            runCatching { partTmp.delete() }
                            return false to "Cancelled"
                        }
                        val activeThumb = if (sendThumb) thumbJpeg else null
                        val totalContentLen = headerBytes.size.toLong() +
                            (if (activeThumb != null) thumbHeader.size + activeThumb.size + thumbFooter.size else 0) +
                            docHeader.size + writtenToTmp + footerBytes.size
                        var pausedDuringWrite = false
                        val res = runCatching {
                            val url = "https://api.telegram.org/bot$token/sendDocument"
                            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                                requestMethod = "POST"
                                doOutput = true
                                useCaches = false
                                connectTimeout = 25_000
                                readTimeout = 240_000
                                // Exact Content-Length (NO chunked transfer!) + Connection: close stops
                                // Telegram nginx `Connection reset` and mid-upload hangs on 5G/Wi-Fi!
                                setFixedLengthStreamingMode(totalContentLen)
                                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                                setRequestProperty("Connection", "close")
                            }
                            java.io.BufferedOutputStream(conn.outputStream, 32 * 1024).use { out ->
                                out.write(headerBytes)
                                if (activeThumb != null) {
                                    out.write(thumbHeader)
                                    out.write(activeThumb)
                                    out.write(thumbFooter)
                                }
                                out.write(docHeader)
                                partTmp.inputStream().use { pin ->
                                    val wBuf = ByteArray(32 * 1024)
                                    var partSent = 0L
                                    var lastPct = -1
                                    while (true) {
                                        if (isCancelled()) {
                                            conn.disconnect()
                                            return@runCatching Triple(-2, "", "Cancelled")
                                        }
                                        if (isPaused()) {
                                            pausedDuringWrite = true
                                            conn.disconnect()
                                            return@runCatching Triple(-3, "", "Paused")
                                        }
                                        val n = pin.read(wBuf)
                                        if (n <= 0) break
                                        out.write(wBuf, 0, n)
                                        partSent += n
                                        val pct = (((totalBytesSent + partSent) * 100L) / uploadSize.coerceAtLeast(1L))
                                            .toInt().coerceIn(0, 99)
                                        if (pct != lastPct) {
                                            lastPct = pct
                                            onProgress(pct)
                                        }
                                    }
                                }
                                out.write(footerBytes)
                                out.flush()
                            }
                            val code = conn.responseCode
                            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                            conn.disconnect()
                            Triple(code, body, null as String?)
                        }.getOrElse { ex ->
                            if (pausedDuringWrite) Triple(-3, "", "Paused")
                            else if (isCancelled()) Triple(-2, "", "Cancelled")
                            else Triple(-1, "", ex.message ?: "Connection reset")
                        }

                        val (code, body, ioErr) = res
                        if (code == -2 || isCancelled()) {
                            runCatching { partTmp.delete() }
                            return false to "Cancelled"
                        }
                        if (code == -3 || pausedDuringWrite) {
                            if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                                runCatching { partTmp.delete() }
                                return false to "Cancelled"
                            }
                            continue
                        }
                        if (code in 200..299) {
                            successBody = body
                            break
                        }
                        val desc = if (code > 0) runCatching { JSONObject(body).optString("description") }.getOrNull().orEmpty() else ""
                        val isThumbError = code == 400 && sendThumb &&
                            (desc.contains("thumb", true) || desc.contains("photo", true) || desc.contains("image", true))
                        if (isThumbError) {
                            sendThumb = false
                            continue
                        }
                        val retryable = code == -1 || code == 429 || code in 500..599
                        if (code > 0) {
                            lastErr = "Part $partNum/$totalParts failed (HTTP $code): ${desc.ifBlank { body.take(120) }}"
                        } else {
                            lastErr = "Part $partNum/$totalParts: ${ioErr ?: "Connection reset"}"
                        }
                        if (!retryable || attempt == 3) break
                        val waitMs = if (code == 429) parseTelegramRetryAfterMs(body, attempt) else (1500L * attempt)
                        var slept = 0L
                        while (slept < waitMs) {
                            if (awaitWhilePaused(isPaused, isCancelled, onPauseStateChanged)) {
                                runCatching { partTmp.delete() }
                                return false to "Cancelled"
                            }
                            Thread.sleep(200L)
                            slept += 200L
                        }
                        attempt++
                    }

                    if (successBody == null) {
                        runCatching { partTmp.delete() }
                        return false to lastErr
                    }
                    totalBytesSent += writtenToTmp

                    val resObj = JSONObject(successBody).optJSONObject("result")
                    val partMsgId = resObj?.optLong("message_id", 0L) ?: 0L
                    if (partMsgId > 0L) chunkMessageIds.add(partMsgId)
                    val docObj = resObj?.optJSONObject("document")
                    val fid = docObj?.optString("file_id").orEmpty()
                    if (partNum == 1) {
                        part1ThumbFid = docObj?.optJSONObject("thumbnail")?.optString("file_id")
                            ?.takeIf { it.isNotBlank() }
                            ?: docObj?.optJSONObject("thumb")?.optString("file_id")?.takeIf { it.isNotBlank() }
                            .orEmpty()
                    }
                    if (fid.isBlank()) {
                        runCatching { partTmp.delete() }
                        return false to "Telegram did not return file_id for part $partNum/$totalParts"
                    }
                    chunkFileIds.add(fid)
                }
            } ?: return false to "Could not open local audio file."
            runCatching { partTmp.delete() }

            if (chunkFileIds.size < totalParts) {
                return false to "Upload incomplete (${chunkFileIds.size}/$totalParts parts sent)."
            }

            // Save ONE grouped track into tracks_json so it appears as ONE song everywhere in the app!
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            removeDeletedIdsForReinsert(context, listOf(grpKey) + chunkFileIds)
            val existingArr = runCatching { JSONArray(prefs.getString(KEY_TRACKS_JSON, "[]")) }.getOrElse { JSONArray() }
            val stableNegId = -((grpKey.hashCode().toLong() and 0x7FFFFFFFL) + 10_000L)
            evictCacheFilesByIds(context, setOf(stableNegId), chunkFileIds.toSet())
            val copiedArtPath = copyLocalArtToCloudDir(context, song.albumArtUri, grpKey)
            val fbArtUrl = explicitArtUrl.ifBlank {
                if (FirebaseCatalogStore.loadConfig(context).canWrite) {
                    findItunesMetadata("${song.title} ${song.artist}".trim(), song.title)?.hdArtUrl.orEmpty()
                } else ""
            }
            val idsJson = JSONArray().apply { chunkFileIds.forEach { put(it) } }
            val msgIdsJson = JSONArray().apply { chunkMessageIds.forEach { put(it) } }
            existingArr.put(JSONObject().apply {
                put("id", stableNegId)
                put("uniqueId", grpKey)
                put("fileId", chunkFileIds.first())
                put("chunkFileIds", idsJson)
                if (chunkMessageIds.isNotEmpty()) {
                    put("messageId", chunkMessageIds.first())
                    put("messageIds", msgIdsJson)
                }
                put("title", song.title)
                put("artist", song.artist)
                put("albumArtist", song.albumArtist.ifBlank { song.artist })
                put("album", song.album)
                put("fileName", fileName)
                put("mime", mime)
                put("size", uploadSize)
                put("durationMs", song.durationMs)
                put("addedSec", System.currentTimeMillis() / 1000L)
                put("genre", song.genre)
                put("year", song.year)
                if (analyzedMeta != null) {
                    put("genres", JSONArray().apply { analyzedMeta.genres.forEach { put(it) } })
                    put("singers", JSONArray().apply { analyzedMeta.singers.forEach { put(it) } })
                    put("actors", JSONArray().apply { analyzedMeta.actors.forEach { put(it) } })
                    put("actresses", JSONArray().apply { analyzedMeta.actresses.forEach { put(it) } })
                    if (analyzedMeta.musicDirector.isNotBlank()) put("musicDirector", analyzedMeta.musicDirector)
                    if (analyzedMeta.language.isNotBlank()) put("language", analyzedMeta.language)
                    put("aiAnalyzedAt", analyzedMeta.analyzedAtMs)
                }
                put("metadataLocked", true)
                if (part1ThumbFid.isNotBlank()) put("thumbFileId", part1ThumbFid)
                if (fbArtUrl.isNotBlank()) put("artUrl", fbArtUrl)
                if (!copiedArtPath.isNullOrBlank()) put("artPath", copiedArtPath)
            })
            prefs.edit().putString(KEY_TRACKS_JSON, existingArr.toString()).apply()
            // Auto-publish metadata + ALL Telegram part file_ids (1..N) + artwork + AI smart playlists to Firebase!
            runCatching {
                FirebaseCatalogStore.publishSongRecordSync(
                    context = context,
                    uniqueKey = grpKey,
                    fileId = chunkFileIds.first(),
                    chunkFileIds = chunkFileIds,
                    title = song.title,
                    artist = song.artist,
                    albumArtist = song.albumArtist.ifBlank { song.artist },
                    album = song.album,
                    fileName = fileName,
                    mime = mime,
                    sizeBytes = uploadSize,
                    durationMs = song.durationMs,
                    genre = song.genre,
                    year = song.year,
                    thumbFileId = part1ThumbFid,
                    artUrl = fbArtUrl,
                    analyzedMeta = analyzedMeta
                )
            }
            if (oldToReplace != null) {
                val deletedOldMsgs = removeOldTrackAndReplaceFirebaseSync(context, token, channelId, oldToReplace, grpKey)
                val note = if (deletedOldMsgs > 0) "old copy deleted" else "ID updated in Firebase"
                onProgress(100)
                return true to "Upgraded \"${song.title}\" ($existingLabel → $incomingLabel, $totalParts parts) · $note!"
            }
            onProgress(100)
            return true to "Uploaded \"${song.title}\" in $totalParts parts (auto-rejoins for lossless playback)!"
        } catch (ex: Exception) {
            return false to (ex.message ?: "Chunked Telegram upload failed")
        } finally {
            runCatching { partTmp.delete() }
            runCatching { taggedFile?.delete() }
        }
    }

    fun getRawCachedTracksArray(context: Context): JSONArray {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TRACKS_JSON, "[]").orEmpty()
        return runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
    }

    fun saveRawCachedTracksArray(context: Context, arr: JSONArray) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_TRACKS_JSON, arr.toString()).apply()
    }

    /**
     * Merges song records pulled from Firebase Realtime Database into the local Telegram cache
     * (preserving any locally downloaded artwork/locked overrides!) so they show in Telegram Streams
     * and stream immediately using their stored Telegram part IDs.
     */
    fun upsertFirebaseTracks(
        context: Context,
        firebaseTracks: List<JSONObject>,
        pruneMissingFirebaseRows: Boolean = false
    ): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingArr = getRawCachedTracksArray(context)
        val deletedIds = loadDeletedIds(context)
        val byKey = linkedMapOf<String, JSONObject>()
        val keyByFileId = hashMapOf<String, String>()
        val liveFbKeys = mutableSetOf<String>()
        val liveUniqueIds = mutableSetOf<String>()
        val liveFileIds = mutableSetOf<String>()
        for (fb in firebaseTracks) {
            fb.optString("fbKey").trim().takeIf { it.isNotBlank() }?.let { liveFbKeys.add(it) }
            fb.optString("uniqueId").trim().takeIf { it.isNotBlank() }?.let { liveUniqueIds.add(it) }
            fb.optString("fileId").trim().takeIf { it.isNotBlank() }?.let { liveFileIds.add(it) }
        }
        val prunedSongIds = mutableSetOf<Long>()
        val prunedFileIds = mutableSetOf<String>()
        for (i in 0 until existingArr.length()) {
            val o = existingArr.optJSONObject(i) ?: continue
            val k = o.optString("uniqueId").ifBlank { o.optString("fileId") }
            val fbKey = o.optString("fbKey").trim()
            val fid = o.optString("fileId").trim()
            val fromFb = o.optBoolean("fromFirebase", false)
            // Reconcile remote deletions: if a track came from (or was published to) Firebase
            // and is NO LONGER present in the authoritative /songs.json snapshot, remove the ghost entry!
            if (pruneMissingFirebaseRows && (fromFb || fbKey.isNotBlank())) {
                val stillPresent = (fbKey.isNotBlank() && fbKey in liveFbKeys) ||
                    (k.isNotBlank() && k in liveUniqueIds) ||
                    (fid.isNotBlank() && fid in liveFileIds)
                if (!stillPresent) {
                    prunedSongIds.add(o.optLong("id", 0L))
                    if (fid.isNotBlank()) prunedFileIds.add(fid)
                    o.optJSONArray("chunkFileIds")?.let { ca ->
                        for (c in 0 until ca.length()) ca.optString(c).takeIf { it.isNotBlank() }?.let { prunedFileIds.add(it) }
                    }
                    o.optString("artPath").takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
                    continue
                }
            }
            if (k.isNotBlank()) {
                byKey[k] = o
                if (fid.isNotBlank()) keyByFileId[fid] = k
            }
        }
        if (prunedSongIds.isNotEmpty()) {
            prunedSongIds.forEach { cancelActiveChunkSession(it) }
            evictCacheFilesByIds(context, prunedSongIds, prunedFileIds)
        }
        var addedOrUpdated = 0
        for (fb in firebaseTracks) {
            val k = fb.optString("uniqueId").ifBlank { fb.optString("fileId") }
            val fbKey = fb.optString("fbKey").trim()
            val fid = fb.optString("fileId").trim()
            if (k.isBlank()) continue
            // Never re-add an EXACT track that the owner permanently deleted (never blocks sibling song B!)
            if (k in deletedIds || (fbKey.isNotBlank() && fbKey in deletedIds) || (fid.isNotBlank() && fid in deletedIds)) {
                continue
            }
            // Prevent cloning the exact same Telegram fileId under a second key!
            val targetKey = byKey[k]?.let { k } ?: keyByFileId[fid] ?: k
            val prev = byKey[targetKey]
            if (prev != null) {
                // Keep any local thumbnail/artwork path while refreshing fileId / chunkFileIds / metadata
                val prevArt = prev.optString("artPath")
                if (prevArt.isNotBlank() && File(prevArt).exists() && fb.optString("artPath").isBlank()) {
                    fb.put("artPath", prevArt)
                }
                if (fb.optString("thumbFileId").isBlank() && prev.optString("thumbFileId").isNotBlank()) {
                    fb.put("thumbFileId", prev.optString("thumbFileId"))
                }
                if (fb.optString("artUrl").isBlank() && prev.optString("artUrl").isNotBlank()) {
                    fb.put("artUrl", prev.optString("artUrl"))
                }
                if (fb.optString("fbKey").isBlank() && prev.optString("fbKey").isNotBlank()) {
                    fb.put("fbKey", prev.optString("fbKey"))
                }
            }
            byKey[targetKey] = fb
            if (fid.isNotBlank()) keyByFileId[fid] = targetKey
            addedOrUpdated++
        }
        val out = JSONArray().apply { byKey.values.forEach { put(it) } }
        prefs.edit().putString(KEY_TRACKS_JSON, out.toString()).apply()
        return addedOrUpdated
    }

    private fun copyLocalArtToCloudDir(context: Context, uri: Uri, keySeed: String): String? = runCatching {
        if (uri == Uri.EMPTY) return@runCatching null
        val dest = File(thumbDir(context), "${sanitizeFileKey(keySeed)}_local.jpg")
        context.contentResolver.openInputStream(uri)?.use { inp ->
            dest.outputStream().use { out -> inp.copyTo(out) }
        }
        if (dest.exists() && dest.length() > 1024L) dest.absolutePath else null
    }.getOrNull()

    private fun isPlaceholder(value: String): Boolean {
        val l = value.trim().lowercase()
        return l.isBlank() || l in setOf(
            "mymusiccloud", "telegram channel", "telegram bot dm", "telegram cloud",
            "onedrive", "onedrive cloud", "songs", "music", "cloud", "unknown album", "unknown artist"
        )
    }

    /**
     * Mirrors any user metadata / cover image edit onto matching Telegram tracks and LOCKS them
     * so streaming & re-syncing never overwrite the user's edited title, artist, album, or image!
     */
    fun applyLockedMetadataForSong(context: Context, song: Song?, override: StoredSongOverride): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TRACKS_JSON, "[]").orEmpty()
        var changed = false
        val norm = { s: String -> s.lowercase().replace(Regex("""[^a-z0-9]"""), "") }
        val targetNormTitle = norm(override.customTitle ?: song?.title.orEmpty())
        val origNormTitle = norm(song?.title.orEmpty())
        val targetNormFile = norm(song?.displayName?.substringBeforeLast('.').orEmpty())
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val idMatch = o.optLong("id", 0L) == override.songId
                val et = norm(o.optString("title"))
                val ef = norm(o.optString("fileName").substringBeforeLast('.'))
                val match = idMatch ||
                    (targetNormFile.isNotBlank() && ef == targetNormFile) ||
                    (origNormTitle.isNotBlank() && et == origNormTitle) ||
                    (targetNormTitle.isNotBlank() && et == targetNormTitle)
                if (!match) continue
                override.customTitle?.let { o.put("title", it) }
                override.customArtist?.let { o.put("artist", it) }
                (override.customAlbumArtist ?: override.customComposer ?: override.customArtist)?.let { o.put("albumArtist", it) }
                override.customAlbum?.let { o.put("album", SmartMetadataScanner.cleanMovieName(it).ifBlank { it }) }
                override.customGenre?.let { o.put("genre", it) }
                override.customYear?.let { if (it > 0) o.put("year", it) }
                override.customArtworkPath?.let { path ->
                    val src = File(path)
                    if (src.exists() && src.length() > 1024L) {
                        val dest = File(thumbDir(context), "${sanitizeFileKey(o.optString("uniqueId").ifBlank { o.optString("id") })}_locked.jpg")
                        runCatching { src.copyTo(dest, overwrite = true); o.put("artPath", dest.absolutePath) }
                    }
                }
                o.put("metadataLocked", true)
                changed = true
            }
            if (changed) prefs.edit().putString(KEY_TRACKS_JSON, arr.toString()).apply()
        }
        return changed
    }

    /**
     * Enriches missing/placeholder Album, Artist, Album Artist, Genre, Year AND upgrades
     * low-res (<400px) thumbnails to sharp 1200x1200 HD covers!
     */
    suspend fun fetchAndSaveMissingArtwork(context: Context): Boolean = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TRACKS_JSON, "[]").orEmpty()
        var changed = false
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val isLocked = o.optBoolean("metadataLocked", false)
                val existingPath = o.optString("artPath")
                val existingMissing = existingPath.isBlank() || !File(existingPath).exists() || File(existingPath).length() <= 1024L
                val needArt = existingMissing || (!isLocked && isLowResArtFile(existingPath))
                // NEVER overwrite locked text metadata edited by the user or published by the owner!
                // STILL download missing artwork so friends using Firebase always see covers in Streams & Now Playing!
                val needAlbum = !isLocked && isPlaceholder(o.optString("album"))
                val needArtist = !isLocked && isPlaceholder(o.optString("artist"))
                val needGenre = !isLocked && isPlaceholder(o.optString("genre"))
                val needYear = !isLocked && o.optInt("year", 0) <= 0
                if (!needArt && !needAlbum && !needArtist && !needGenre && !needYear) continue

                val title = o.optString("title").trim()
                val rawArtist = o.optString("artist").takeIf { !isPlaceholder(it) }.orEmpty()
                val rawAlbum = o.optString("album").takeIf { !isPlaceholder(it) }.orEmpty()
                val uniqueId = o.optString("uniqueId").ifBlank { o.optString("id") }
                if (title.isBlank() && rawAlbum.isBlank()) continue

                // 1) Fast path for missing cover art: Firebase artUrl -> cached album_art -> Telegram thumbFileId
                if (needArt && existingMissing) {
                    val fbArtUrl = o.optString("artUrl").trim()
                    if (fbArtUrl.startsWith("https://")) {
                        val saved = downloadPlainImageLocally(context, fbArtUrl, "${uniqueId}_hd1200")
                        if (saved != null) { o.put("artPath", saved); changed = true }
                    }
                    if (o.optString("artPath").let { it.isBlank() || !File(it).exists() }) {
                        val albumSlug = rawAlbum.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
                        val albumArtFile = if (albumSlug.isNotBlank()) File(File(context.filesDir, "album_art"), "$albumSlug.jpg") else null
                        if (albumArtFile != null && albumArtFile.exists() && albumArtFile.length() > 2048L) {
                            o.put("artPath", albumArtFile.absolutePath); changed = true
                        }
                    }
                    if (o.optString("artPath").let { it.isBlank() || !File(it).exists() }) {
                        val thumbFid = o.optString("thumbFileId").trim()
                        val botToken = loadConfig(context).streamBotToken.trim()
                        if (thumbFid.isNotBlank() && botToken.isNotBlank()) {
                            downloadThumbLocally(context, botToken, thumbFid, uniqueId)?.let {
                                o.put("artPath", it); changed = true
                            }
                        }
                    }
                }

                val stillMissingArt = o.optString("artPath").let { it.isBlank() || !File(it).exists() || File(it).length() <= 1024L }
                val stillNeedArt = stillMissingArt || (!isLocked && isLowResArtFile(o.optString("artPath")))
                if (!stillNeedArt && !needAlbum && !needArtist && !needGenre && !needYear) continue

                // 2) Album-name cached cover (matches "Go to album" artwork!)
                if (stillNeedArt && rawAlbum.isNotBlank()) {
                    val albFile = SmartMetadataScanner.fetchAlbumCoverCached(context, rawAlbum)
                    if (albFile != null && albFile.exists() && albFile.length() > 2048L) {
                        o.put("artPath", albFile.absolutePath); changed = true
                    }
                }

                val finalNeedArt = o.optString("artPath").let { it.isBlank() || !File(it).exists() || File(it).length() <= 1024L } ||
                    (!isLocked && isLowResArtFile(o.optString("artPath")))
                if (!finalNeedArt && !needAlbum && !needArtist && !needGenre && !needYear) continue

                val meta = findItunesMetadata("$title $rawArtist".trim(), title)
                if (meta != null) {
                    if (needAlbum && meta.album.isNotBlank()) { o.put("album", meta.album); changed = true }
                    if (needArtist && meta.artist.isNotBlank()) { o.put("artist", meta.artist); changed = true }
                    if (!isLocked && isPlaceholder(o.optString("albumArtist")) && meta.albumArtist.isNotBlank()) {
                        o.put("albumArtist", meta.albumArtist); changed = true
                    }
                    if (needGenre && meta.genre.isNotBlank()) { o.put("genre", meta.genre); changed = true }
                    if (needYear && meta.year > 0) { o.put("year", meta.year); changed = true }
                    if (finalNeedArt && meta.hdArtUrl.isNotBlank()) {
                        val saved = downloadPlainImageLocally(context, meta.hdArtUrl, "${uniqueId}_hd1200")
                        if (saved != null && !isLowResArtFile(saved)) {
                            o.put("artPath", saved); changed = true
                        }
                    }
                } else if (finalNeedArt) {
                    val wikiUrl = findWikiFallbackImage(rawAlbum.ifBlank { title })
                    if (wikiUrl != null) {
                        val saved = downloadPlainImageLocally(context, wikiUrl, "${uniqueId}_hd1200")
                        if (saved != null && !isLowResArtFile(saved)) {
                            o.put("artPath", saved); changed = true
                        }
                    }
                }
            }
            if (changed) prefs.edit().putString(KEY_TRACKS_JSON, arr.toString()).apply()
        }
        changed
    }

    private data class CloudItunesMeta(
        val album: String,
        val artist: String,
        val albumArtist: String,
        val genre: String,
        val year: Int,
        val hdArtUrl: String
    )

    private fun findItunesMetadata(query: String, titleFallback: String): CloudItunesMeta? {
        val normTitle = titleFallback.lowercase().replace(Regex("""[^a-z0-9]"""), "")
        val artistTokens = query.replace(titleFallback, "", ignoreCase = true)
            .lowercase().split(Regex("""[,&\s]+""")).filter { it.length >= 4 }
        val badWords = listOf("karaoke", "tribute", "cover", "instrumental", "ringtone", "slowed", "reverb", "lofi", "lo-fi", "best of", "greatest hits", "super hits")

        var bestScore = -1000
        var bestMeta: CloudItunesMeta? = null
        for (q in listOf(query, titleFallback).distinct().filter { it.isNotBlank() }) {
            runCatching {
                val url = "https://itunes.apple.com/search?term=${URLEncoder.encode(q, "UTF-8")}&entity=song&limit=10&country=IN"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000; readTimeout = 7000
                    setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
                }
                if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()
                val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching
                for (i in 0 until arr.length()) {
                    val hit = arr.optJSONObject(i) ?: continue
                    val rawTrack = hit.optString("trackName").trim()
                    val cleanTrack = SmartMetadataScanner.cleanSongTitleOnly(rawTrack).ifBlank { rawTrack }
                    val rawAlb = hit.optString("collectionName").trim()
                    val cleanAlb = SmartMetadataScanner.cleanMovieName(rawAlb).ifBlank { rawAlb }
                    val art = hit.optString("artistName").trim()
                    val combined = "$rawTrack $rawAlb $art".lowercase()
                    val nt = cleanTrack.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                    var score = when {
                        nt == normTitle -> 100
                        nt.startsWith(normTitle) || normTitle.startsWith(nt) -> 60
                        nt.contains(normTitle) -> 35
                        else -> -50
                    }
                    if (artistTokens.isNotEmpty()) {
                        val matched = artistTokens.count { art.lowercase().contains(it) }
                        if (matched > 0) score += matched * 35
                    }
                    for (bw in badWords) {
                        if (combined.contains(bw) && !titleFallback.lowercase().contains(bw)) score -= 80
                    }
                    if (score > bestScore) {
                        bestScore = score
                        val art100 = hit.optString("artworkUrl100").trim()
                        bestMeta = CloudItunesMeta(
                            album = cleanAlb,
                            artist = art,
                            albumArtist = art.split(",", "&", "feat.", ignoreCase = true).firstOrNull()?.trim().orEmpty().ifBlank { art },
                            genre = hit.optString("primaryGenreName").trim(),
                            year = hit.optString("releaseDate").take(4).toIntOrNull() ?: 0,
                            hdArtUrl = if (art100.isNotBlank()) art100.replace("100x100bb", "1200x1200bb") else ""
                        )
                    }
                }
            }
            if (bestScore >= 120) break
        }
        return if (bestScore >= 30) bestMeta else null
    }

    private fun findWikiFallbackImage(titleFallback: String): String? = runCatching {
        val q = "$titleFallback (film)"
        val url = "https://en.wikipedia.org/api/rest_v1/page/summary/${URLEncoder.encode(q, "UTF-8").replace("+", "%20")}"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000; readTimeout = 7000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
        }
        if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching null }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val j = JSONObject(body)
        j.optJSONObject("originalimage")?.optString("source")?.takeIf { it.isNotBlank() }
            ?: j.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun downloadPlainImageLocally(context: Context, imageUrl: String, keySeed: String): String? =
        runCatching {
            val dest = File(thumbDir(context), "${sanitizeFileKey(keySeed)}_hd.jpg")
            if (dest.exists() && dest.length() > 1024L) return@runCatching dest.absolutePath
            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000; readTimeout = 10_000; instanceFollowRedirects = true
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect(); return@runCatching null
            }
            conn.inputStream.use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
            conn.disconnect()
            if (dest.exists() && dest.length() > 1024L) dest.absolutePath else null
        }.getOrNull()

    private fun downloadThumbLocally(context: Context, token: String, thumbFileId: String, uniqueId: String): String? =
        runCatching {
            val dest = File(thumbDir(context), "${sanitizeFileKey(uniqueId)}.jpg")
            if (dest.exists() && dest.length() > 100L) return@runCatching dest.absolutePath
            val infoUrl = "https://api.telegram.org/bot$token/getFile?file_id=${URLEncoder.encode(thumbFileId, "UTF-8")}"
            val conn = (URL(infoUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000; readTimeout = 8000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect(); return@runCatching null
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val filePath = JSONObject(body).optJSONObject("result")?.optString("file_path")
                ?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val dlConn = (URL("https://api.telegram.org/file/bot$token/$filePath").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000; readTimeout = 8000
            }
            if (dlConn.responseCode !in 200..299) {
                dlConn.disconnect(); return@runCatching null
            }
            dlConn.inputStream.use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
            dlConn.disconnect()
            if (dest.exists() && dest.length() > 100L) dest.absolutePath else null
        }.getOrNull()

    private fun parseTitleArtistFromFilename(fileName: String): Pair<String, String> {
        val base = fileName.substringBeforeLast('.').replace('_', ' ').trim()
        val parts = base.split(" - ").map { it.trim() }.filter { it.isNotBlank() }
        return when {
            parts.size >= 3 && parts[0].all { it.isDigit() } -> parts[2] to parts[1]
            parts.size >= 2 -> parts[1] to parts[0]
            else -> base to ""
        }
    }

    suspend fun resolveFreshFileInfo(
        context: Context,
        fileId: String,
        forceRefresh: Boolean = false
    ): TelegramFileInfo? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            synchronized(freshFileInfoCache) {
                freshFileInfoCache[fileId]?.let { (info, ts) ->
                    if (now - ts < 40 * 60 * 1000L) return@withContext info
                }
            }
        }
        val token = loadConfig(context).streamBotToken.trim()
        if (token.isBlank()) return@withContext null
        runCatching {
            val url = "https://api.telegram.org/bot$token/getFile?file_id=${URLEncoder.encode(fileId, "UTF-8")}"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000; readTimeout = 10_000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect(); return@runCatching null
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val result = JSONObject(body).optJSONObject("result") ?: return@runCatching null
            val path = result.optString("file_path").takeIf { it.isNotBlank() } ?: return@runCatching null
            val size = result.optLong("file_size", 0L)
            val direct = "https://api.telegram.org/file/bot$token/$path"
            val info = TelegramFileInfo(url = direct, sizeBytes = size)
            synchronized(freshUrlCache) { freshUrlCache[fileId] = direct to now }
            synchronized(freshFileInfoCache) { freshFileInfoCache[fileId] = info to now }
            info
        }.getOrNull()
    }

    /**
     * Resolves ALL Telegram chunk URLs + exact byte lengths IN PARALLEL (~300–500 ms total!)
     * so our local loopback Range Proxy can start playback of 85 MB FLACs in ~1–2 seconds.
     */
    suspend fun resolveAllChunkFileInfos(
        context: Context,
        chunkIds: List<String>
    ): List<TelegramFileInfo>? = withContext(Dispatchers.IO) {
        if (chunkIds.isEmpty()) return@withContext null
        val resolved = coroutineScope {
            chunkIds.map { fid ->
                async(Dispatchers.IO) { resolveFreshFileInfo(context, fid) }
            }.awaitAll()
        }
        if (resolved.any { it == null }) return@withContext null
        resolved.filterNotNull()
    }

    suspend fun resolveFreshStreamUrl(context: Context, fileId: String): String? =
        resolveFreshFileInfo(context, fileId)?.url

    suspend fun downloadTrackToDevice(context: Context, song: Song): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val fileId = song.telegramFileId ?: return@withContext false to "Not a Telegram stream track"
        val safeName = (song.telegramFileName ?: "${song.title}.mp3")
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
        val mime = song.telegramMime ?: song.mimeType.ifBlank { "audio/mpeg" }

        // For chunked multi-part songs, fetch part 1 + remaining parts in parallel and rejoin into ONE file!
        if (song.telegramChunkFileIds.size > 1) {
            val (joinedFile, err) = fetchStreamToTempCache(context, song, forceRefreshUrl = false)
            if (joinedFile == null) return@withContext false to (err ?: "Could not rejoin Telegram chunks")
            return@withContext runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val cv = ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                        put(MediaStore.Audio.Media.TITLE, song.title)
                        put(MediaStore.Audio.Media.ARTIST, song.artist)
                        put(MediaStore.Audio.Media.ALBUM, song.album)
                        put(MediaStore.Audio.Media.MIME_TYPE, mime)
                        put(MediaStore.Audio.Media.IS_MUSIC, 1)
                        put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Telegram Downloads/")
                    }
                    val col = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    val uri = context.contentResolver.insert(col, cv)
                    if (uri != null) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            joinedFile.inputStream().use { it.copyTo(out) }
                        }
                        return@runCatching true to "Downloaded rejoined \"${song.title}\" (${song.telegramChunkFileIds.size} parts) to Music/Telegram Downloads/"
                    }
                    false to "Could not save audio file"
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Telegram Downloads").apply { mkdirs() }
                    joinedFile.copyTo(File(dir, safeName), overwrite = true)
                    true to "Downloaded rejoined \"${song.title}\" (${song.telegramChunkFileIds.size} parts) to Music/Telegram Downloads/"
                }
            }.getOrElse { ex -> false to (ex.message ?: "Download failed") }
        }

        val streamUrl = resolveFreshStreamUrl(context, fileId)
            ?: return@withContext false to "Could not get download URL (file may exceed 20 MB Bot API limit)"

        runCatching {
            val conn = (URL(streamUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 30_000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect(); return@withContext false to "Download HTTP ${conn.responseCode}"
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cv = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                    put(MediaStore.Audio.Media.TITLE, song.title)
                    put(MediaStore.Audio.Media.ARTIST, song.artist)
                    put(MediaStore.Audio.Media.ALBUM, song.album)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Telegram Downloads/")
                }
                val col = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = context.contentResolver.insert(col, cv)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        conn.inputStream.use { it.copyTo(out) }
                    }
                    conn.disconnect()
                    return@withContext true to "Downloaded \"${song.title}\" to Music/Telegram Downloads/"
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Telegram Downloads").apply { mkdirs() }
                val dest = File(dir, safeName)
                conn.inputStream.use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
                conn.disconnect()
                return@withContext true to "Downloaded \"${song.title}\" to Music/Telegram Downloads/"
            }
            conn.disconnect()
            false to "Could not save audio file"
        }.getOrElse { ex -> false to (ex.message ?: "Download failed") }
    }

    private fun isAudioExt(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "mp4")
    }
}
