package com.applemusicoffline.app.data

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

enum class DownloadQueueStatus(val label: String) {
    WAITING("Waiting"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    VERIFYING("Verifying"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class DownloadQueueSnapshot(
    val items: List<MusicDatabase.StoredDownloadItem> = emptyList(),
    val activeItemId: Long? = null,
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val overallProgress: Float = 0f
)

/**
 * STRICT SINGLE-WORKER, PERSISTENT FIFO DOWNLOAD QUEUE for Telegram MTProto (TDLib).
 *
 * Guarantees:
 *  - Only ONE audio file downloads at a time (FIFO order: Song A -> Song B -> Song C).
 *  - Additional selected tracks enter WAITING state (no duplicate entries).
 *  - Survives backgrounding and process restarts via `MusicDatabase` (`telegram_download_queue`).
 *  - Supports Pause, Resume, Cancel, Retry, Remove, and Clear Completed.
 *  - Checks available storage before downloading.
 *  - Verifies actual file size & real audio header (`AudioQualityAnalyzer`) BEFORE marking COMPLETED.
 *  - Copies the original audio bytes bit-for-bit (ZERO transcoding or compression!).
 *  - Cleans up incomplete temp files safely.
 */
class SequentialDownloadQueueManager(
    private val context: Context,
    private val database: MusicDatabase,
    private val onCompleted: (localPath: String, spec: RealAudioSpec) -> Unit = { _, _ -> }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wakeChannel = Channel<Unit>(Channel.CONFLATED)
    private val pausedIds = mutableSetOf<Long>()
    private val cancelledIds = mutableSetOf<Long>()
    private val appleMetaByDedupeKey = java.util.concurrent.ConcurrentHashMap<String, GlobalTrack>()
    private val workerStarted = AtomicBoolean(false)

    private val _snapshot = MutableStateFlow(DownloadQueueSnapshot())
    val snapshot: StateFlow<DownloadQueueSnapshot> = _snapshot.asStateFlow()

    @Volatile private var activeDownloadRowId: Long? = null
    @Volatile private var activeTdlibFileId: Int = 0
    @Volatile private var activeFileSignal: CompletableDeferred<String>? = null

    init {
        scope.launch {
            database.resetInterruptedTelegramDownloads()
            refreshSnapshot()
            startWorkerOnce()
            wakeChannel.trySend(Unit)
        }
    }

    private fun startWorkerOnce() {
        if (!workerStarted.compareAndSet(false, true)) return
        scope.launch {
            while (true) {
                val next = findNextWaitingRow()
                if (next == null) {
                    activeDownloadRowId = null
                    activeTdlibFileId = 0
                    refreshSnapshot()
                    wakeChannel.receive() // Sleep with zero CPU until enqueued/resumed!
                    continue
                }
                processRowSequentially(next)
            }
        }
    }

    private fun findNextWaitingRow(): MusicDatabase.StoredDownloadItem? =
        database.getTelegramDownloadQueue().firstOrNull { row ->
            row.status == DownloadQueueStatus.WAITING.name &&
                row.id !in pausedIds &&
                row.id !in cancelledIds
        }

    private fun normSongKey(title: String, artist: String): String {
        val t = SmartMetadataScanner.cleanSongTitleOnly(title).ifBlank { title }
            .lowercase().replace(Regex("""[^a-z0-9]"""), "")
        val a = artist.lowercase().replace(Regex("""[^a-z0-9]"""), "").take(18)
        return "${t}_$a"
    }

    /**
     * Adds a Telegram audio candidate to the end of the FIFO download queue.
     * Prevents duplicates (both by message/fileId AND by normalized title/artist for active/completed rows)
     * and returns `(added, message)`.
     */
    fun enqueue(candidate: TelegramBotCandidate, appleMeta: GlobalTrack? = null): Pair<Boolean, String> {
        val fileId = candidate.tdlibFileId
            ?: return false to "Tap the bot button first to retrieve the real audio file."
        val dedupeKey = "tg_${candidate.chatId}_${candidate.messageId}_$fileId"
        if (appleMeta != null) {
            appleMetaByDedupeKey[dedupeKey] = appleMeta
        }
        val effTitle = appleMeta?.title?.ifBlank { candidate.title } ?: candidate.title
        val effArtist = appleMeta?.artist?.ifBlank { candidate.artist } ?: candidate.artist
        val targetNorm = normSongKey(effTitle, effArtist)
        val queueRows = database.getTelegramDownloadQueue()
        val existing = queueRows.firstOrNull { it.dedupeKey == dedupeKey }
        if (existing != null) {
            if (existing.status == DownloadQueueStatus.FAILED.name ||
                existing.status == DownloadQueueStatus.CANCELLED.name
            ) {
                retry(existing.id)
                return true to "Re-queued \"$effTitle\""
            }
            return false to "\"$effTitle\" is already in the download queue (${existing.status.lowercase()})."
        }
        // Also block duplicate taps when the bot sent the SAME song under a new message ID!
        val dupByMeta = queueRows.firstOrNull { row ->
            row.status in setOf(
                DownloadQueueStatus.WAITING.name,
                DownloadQueueStatus.DOWNLOADING.name,
                DownloadQueueStatus.VERIFYING.name,
                DownloadQueueStatus.COMPLETED.name
            ) && normSongKey(row.title, row.artist) == targetNorm && targetNorm.length >= 4
        }
        if (dupByMeta != null) {
            return false to "\"$effTitle\" is already in the download queue (${dupByMeta.status.lowercase()})."
        }

        val rowId = database.enqueueTelegramDownload(
            dedupeKey = dedupeKey,
            title = effTitle,
            artist = effArtist,
            fileName = candidate.fileName.ifBlank { "${candidate.title}.flac" },
            mimeType = candidate.mimeType,
            tdlibFileId = fileId,
            chatId = candidate.chatId,
            messageId = candidate.messageId,
            totalBytes = candidate.fileSizeBytes
        )
        refreshSnapshot()
        wakeChannel.trySend(Unit)
        return if (rowId > 0L) {
            val pos = database.getTelegramDownloadQueue().count {
                it.status == DownloadQueueStatus.WAITING.name || it.status == DownloadQueueStatus.DOWNLOADING.name
            }
            true to if (activeDownloadRowId == null) "Downloading \"$effTitle\"…"
            else "Added \"$effTitle\" to queue (#$pos)"
        } else {
            false to "Could not add to download queue."
        }
    }

    fun pause(rowId: Long) {
        synchronized(pausedIds) { pausedIds.add(rowId) }
        if (activeDownloadRowId == rowId && activeTdlibFileId > 0) {
            TdlibManager.pauseTdlibDownload(activeTdlibFileId)
            activeFileSignal?.complete("PAUSED")
        }
        database.updateTelegramDownloadRow(rowId, status = DownloadQueueStatus.PAUSED.name)
        refreshSnapshot()
    }

    fun resume(rowId: Long) {
        synchronized(pausedIds) { pausedIds.remove(rowId) }
        synchronized(cancelledIds) { cancelledIds.remove(rowId) }
        database.updateTelegramDownloadRow(rowId, status = DownloadQueueStatus.WAITING.name, errorMessage = null)
        refreshSnapshot()
        wakeChannel.trySend(Unit)
    }

    fun cancel(rowId: Long) {
        synchronized(cancelledIds) { cancelledIds.add(rowId) }
        if (activeDownloadRowId == rowId && activeTdlibFileId > 0) {
            TdlibManager.pauseTdlibDownload(activeTdlibFileId)
            activeFileSignal?.complete("CANCELLED")
        }
        database.updateTelegramDownloadRow(rowId, status = DownloadQueueStatus.CANCELLED.name, errorMessage = "Cancelled")
        refreshSnapshot()
    }

    fun retry(rowId: Long) {
        synchronized(pausedIds) { pausedIds.remove(rowId) }
        synchronized(cancelledIds) { cancelledIds.remove(rowId) }
        database.updateTelegramDownloadRow(rowId, status = DownloadQueueStatus.WAITING.name, errorMessage = null)
        refreshSnapshot()
        wakeChannel.trySend(Unit)
    }

    fun remove(rowId: Long) {
        if (activeDownloadRowId == rowId) cancel(rowId)
        database.removeTelegramDownloadRow(rowId)
        refreshSnapshot()
    }

    fun clearCompleted() {
        database.clearFinishedTelegramDownloads()
        refreshSnapshot()
    }

    private suspend fun processRowSequentially(row: MusicDatabase.StoredDownloadItem) {
        activeDownloadRowId = row.id
        activeTdlibFileId = row.tdlibFileId
        val signal = CompletableDeferred<String>()
        activeFileSignal = signal

        database.updateTelegramDownloadRow(row.id, status = DownloadQueueStatus.DOWNLOADING.name, errorMessage = null)
        refreshSnapshot()

        // 1. Check storage headroom before starting!
        val minFreeBytes = maxOf(row.totalBytes + (16L * 1024L * 1024L), 32L * 1024L * 1024L)
        val availBytes = runCatching {
            val s = StatFs(context.filesDir.absolutePath)
            s.availableBlocksLong * s.blockSizeLong
        }.getOrDefault(Long.MAX_VALUE)
        if (availBytes < minFreeBytes) {
            val err = "Insufficient storage (need ${formatFileSize(minFreeBytes)}, have ${formatFileSize(availBytes)})"
            database.updateTelegramDownloadRow(
                row.id,
                status = DownloadQueueStatus.FAILED.name,
                errorMessage = err
            )
            CloudUploadNotifier.showError(context, row.title, "Download Failed", err)
            cleanupActive()
            return
        }

        // 2. Ensure TDLib is ready
        if (TdlibManager.authState.value !is TdlibAuthState.Ready) {
            val err = "Telegram MTProto not signed in — open Settings → Telegram Real Audio Mode"
            database.updateTelegramDownloadRow(
                row.id,
                status = DownloadQueueStatus.FAILED.name,
                errorMessage = err
            )
            CloudUploadNotifier.showError(context, row.title, "Download Failed", err)
            cleanupActive()
            return
        }

        // 3. Subscribe to UpdateFile events for this TDLib fileId and kick off DownloadFile(offset=0, limit=0)
        // Guard against premature completion events from earlier partial stream range downloads!
        var latestFile: TdApi.File? = null
        val collectJob = scope.launch {
            TdlibManager.fileUpdates.collect { f ->
                if (f.id != row.tdlibFileId) return@collect
                latestFile = f
                val downloaded = f.local?.downloadedSize ?: 0L
                val total = maxOf(f.expectedSize, f.size, row.totalBytes)
                val looksComplete = f.local?.isDownloadingCompleted == true &&
                    !f.local?.path.isNullOrBlank() &&
                    (total <= 0L || downloaded >= (total * 0.99).toLong())
                database.updateTelegramDownloadRow(
                    id = row.id,
                    status = if (looksComplete) DownloadQueueStatus.VERIFYING.name
                    else DownloadQueueStatus.DOWNLOADING.name,
                    downloadedBytes = downloaded,
                    totalBytes = total
                )
                refreshSnapshot()
                if (looksComplete) {
                    val path = f.local?.path.orEmpty()
                    if (path.isNotBlank() && (total <= 0L || File(path).length() >= (total * 0.98).toLong())) {
                        activeFileSignal?.complete("DONE")
                    }
                }
            }
        }

        try {
            var attempt = 0
            var finalized = false
            while (attempt < 3 && !finalized) {
                attempt++
                val activeSignal = if (attempt == 1) signal else CompletableDeferred<String>().also { activeFileSignal = it }

                // Check TDLib's actual file info first; resume from byte 0 (limit=0) if incomplete!
                val currentInfo = TdlibManager.getFileInfo(row.tdlibFileId)
                val curPath = currentInfo?.local?.path.orEmpty()
                val curTotal = maxOf(currentInfo?.expectedSize ?: 0L, currentInfo?.size ?: 0L, row.totalBytes)
                val curDiskBytes = if (curPath.isNotBlank()) File(curPath).length() else 0L
                if (currentInfo != null &&
                    currentInfo.local?.isDownloadingCompleted == true &&
                    curPath.isNotBlank() &&
                    (curTotal <= 0L || curDiskBytes >= (curTotal * 0.98).toLong())
                ) {
                    latestFile = currentInfo
                    activeSignal.complete("DONE")
                } else {
                    TdlibManager.startTdlibDownload(row.tdlibFileId, offset = 0L, limit = 0L)
                }

                // Allow up to 30 minutes per huge Hi-Res file, waking immediately on DONE / PAUSED / CANCELLED
                val outcome = withTimeoutOrNull(30 * 60 * 1000L) { activeSignal.await() } ?: "TIMEOUT"
                when (outcome) {
                    "PAUSED" -> {
                        database.updateTelegramDownloadRow(row.id, status = DownloadQueueStatus.PAUSED.name)
                        finalized = true
                    }
                    "CANCELLED" -> {
                        database.updateTelegramDownloadRow(row.id, status = DownloadQueueStatus.CANCELLED.name, errorMessage = "Cancelled")
                        runCatching { TdlibManager.deleteTdlibCachedFile(row.tdlibFileId) }
                        finalized = true
                    }
                    "DONE" -> {
                        val freshInfo = TdlibManager.getFileInfo(row.tdlibFileId) ?: latestFile
                        val expectedBytes = maxOf(freshInfo?.expectedSize ?: 0L, freshInfo?.size ?: 0L, row.totalBytes)
                        val freshPath = freshInfo?.local?.path.orEmpty()
                        val diskBytes = if (freshPath.isNotBlank()) File(freshPath).length() else 0L
                        if (attempt < 3 && expectedBytes > 0L && diskBytes < (expectedBytes * 0.98).toLong()) {
                            // TDLib reported complete while file on disk is still partial (e.g. from stream cache) — retry full fetch!
                            database.updateTelegramDownloadRow(
                                row.id,
                                status = DownloadQueueStatus.DOWNLOADING.name,
                                downloadedBytes = diskBytes,
                                totalBytes = expectedBytes,
                                errorMessage = null
                            )
                            refreshSnapshot()
                            kotlinx.coroutines.delay(900L)
                            continue
                        }
                        finalizeCompletedDownload(row, freshInfo)
                        finalized = true
                    }
                    else -> {
                        if (attempt < 3) {
                            kotlinx.coroutines.delay(1000L)
                            continue
                        }
                        val err = "Download interrupted or timed out — tap Retry to resume"
                        database.updateTelegramDownloadRow(
                            row.id,
                            status = DownloadQueueStatus.FAILED.name,
                            errorMessage = err
                        )
                        CloudUploadNotifier.showError(context, row.title, "Download Failed", err)
                        finalized = true
                    }
                }
            }
        } catch (ex: Exception) {
            val err = ex.message ?: "Download failed"
            database.updateTelegramDownloadRow(
                row.id,
                status = DownloadQueueStatus.FAILED.name,
                errorMessage = err
            )
            CloudUploadNotifier.showError(context, row.title, "Download Failed", err)
        } finally {
            collectJob.cancel()
            cleanupActive()
        }
    }

    private fun finalizeCompletedDownload(row: MusicDatabase.StoredDownloadItem, tdFile: TdApi.File?) {
        val srcPath = tdFile?.local?.path.orEmpty()
        val srcFile = File(srcPath)
        val expected = maxOf(tdFile?.expectedSize ?: 0L, tdFile?.size ?: 0L, row.totalBytes)

        // Verify downloaded file BEFORE finalizing!
        val (valid, verifyMsg) = AudioQualityAnalyzer.verifyCompleteAudioFile(srcFile, expected)
        if (!valid) {
            database.updateTelegramDownloadRow(
                row.id,
                status = DownloadQueueStatus.FAILED.name,
                errorMessage = verifyMsg
            )
            CloudUploadNotifier.showError(context, row.title, "Download Verification Failed", verifyMsg)
            return
        }

        // Stage in app cacheDir first, embed Apple metadata & cover art, then save via MediaStore (Android 10+ Scoped Storage!)
        val safeName = row.fileName.replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "${row.title}.flac" }
        val stageDir = File(context.cacheDir, "tg_dl_stage").apply { mkdirs() }
        val stagedFile = File(stageDir, "dl_${row.id}_$safeName")

        try {
            srcFile.inputStream().buffered(64 * 1024).use { inp ->
                stagedFile.outputStream().buffered(64 * 1024).use { out ->
                    inp.copyTo(out)
                }
            }
            if (stagedFile.length() != srcFile.length()) {
                stagedFile.delete()
                val err = "Copy verification failed — original file incomplete"
                database.updateTelegramDownloadRow(
                    row.id,
                    status = DownloadQueueStatus.FAILED.name,
                    errorMessage = err
                )
                CloudUploadNotifier.showError(context, row.title, "Download Failed", err)
                return
            }

            // Embed Apple Music metadata & HD cover art INSIDE the staged audio file!
            // (Audio stream stays 100% bit-for-bit untouched — tags/cover only!)
            val appleMeta = appleMetaByDedupeKey.remove(row.dedupeKey)
            if (appleMeta != null) {
                embedAppleMetadataIntoFile(stagedFile, row, appleMeta)
            }

            // Real binary/header quality verification on the finalized local file!
            val realSpec = AudioQualityAnalyzer.analyzeFile(stagedFile)
            val finalSize = stagedFile.length()
            val savedMime = row.mimeType.takeIf { it.startsWith("audio/") } ?: when (stagedFile.extension.lowercase()) {
                "flac" -> "audio/flac"
                "m4a", "mp4" -> "audio/mp4"
                "aac" -> "audio/aac"
                "wav" -> "audio/wav"
                "ogg", "opus" -> "audio/ogg"
                else -> "audio/mpeg"
            }

            val savedLocation: String = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val cv = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                    put(android.provider.MediaStore.Audio.Media.TITLE, appleMeta?.title?.ifBlank { row.title } ?: row.title)
                    put(android.provider.MediaStore.Audio.Media.ARTIST, appleMeta?.artist?.ifBlank { row.artist } ?: row.artist)
                    val albumName = appleMeta?.album
                    if (!albumName.isNullOrBlank()) put(android.provider.MediaStore.Audio.Media.ALBUM, albumName)
                    val metaYear = appleMeta?.year ?: 0
                    if (metaYear > 0) put(android.provider.MediaStore.Audio.Media.YEAR, metaYear)
                    put(android.provider.MediaStore.Audio.Media.MIME_TYPE, savedMime)
                    put(android.provider.MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(android.provider.MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Telegram Hi-Res/")
                    put(android.provider.MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val col = android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val insertedUri = context.contentResolver.insert(col, cv)
                    ?: throw IllegalStateException("Could not create file in Music/Telegram Hi-Res/")
                try {
                    context.contentResolver.openOutputStream(insertedUri)?.use { out ->
                        stagedFile.inputStream().buffered(64 * 1024).use { inp -> inp.copyTo(out) }
                    } ?: throw IllegalStateException("Could not open output stream for downloaded song")
                    cv.clear()
                    cv.put(android.provider.MediaStore.Audio.Media.IS_PENDING, 0)
                    context.contentResolver.update(insertedUri, cv, null, null)
                } catch (ex: Exception) {
                    runCatching { context.contentResolver.delete(insertedUri, null, null) }
                    throw ex
                }
                insertedUri.toString()
            } else {
                @Suppress("DEPRECATION")
                val targetDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    "Telegram Hi-Res"
                ).apply { mkdirs() }
                val finalOut = File(targetDir, safeName)
                if (finalOut.exists()) finalOut.delete()
                stagedFile.copyTo(finalOut, overwrite = true)
                runCatching {
                    MediaScannerConnection.scanFile(context, arrayOf(finalOut.absolutePath), arrayOf(savedMime), null)
                }
                finalOut.absolutePath
            }

            // Clean up staged file & TDLib's duplicate temp copy so App Data stays small!
            runCatching { stagedFile.delete() }
            runCatching {
                TdlibManager.deleteTdlibCachedFile(row.tdlibFileId)
                TdlibManager.trimTdlibTempFiles(context, maxBytes = 80L * 1024L * 1024L)
            }
            database.updateTelegramDownloadRow(
                id = row.id,
                status = DownloadQueueStatus.COMPLETED.name,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                localPath = savedLocation,
                verifiedCodec = realSpec.shortBadge(),
                verifiedTier = realSpec.tier.label,
                errorMessage = null
            )
            onCompleted(savedLocation, realSpec)
        } catch (ex: Exception) {
            runCatching { stagedFile.delete() }
            val err = ex.message ?: "Could not save audio file"
            database.updateTelegramDownloadRow(
                row.id,
                status = DownloadQueueStatus.FAILED.name,
                errorMessage = err
            )
            CloudUploadNotifier.showError(context, row.title, "Download Failed", err)
        }
    }

    private fun embedAppleMetadataIntoFile(
        targetFile: File,
        row: MusicDatabase.StoredDownloadItem,
        appleMeta: GlobalTrack
    ) {
        var coverFile: File? = null
        var taggedCopy: File? = null
        try {
            val artUrl = appleMeta.artworkUrl
                ?.replace("100x100bb", "1200x1200bb")
                ?.replace("600x600bb", "1200x1200bb")
                ?.takeIf { it.startsWith("https://") }
            if (artUrl != null) {
                val dest = File(context.cacheDir, "dl_cover_${System.currentTimeMillis()}.jpg")
                val ok = runCatching {
                    val conn = (java.net.URL(artUrl).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 6000; readTimeout = 10_000; instanceFollowRedirects = true
                    }
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
                    }
                    conn.disconnect()
                    dest.exists() && dest.length() > 1024L
                }.getOrDefault(false)
                if (ok) coverFile = dest else runCatching { dest.delete() }
            }

            val ext = targetFile.extension.lowercase()
            val cleanTitle = appleMeta.title.ifBlank { row.title }
            val cleanArtist = appleMeta.artist.ifBlank { row.artist }
            val cleanAlbum = SmartMetadataScanner.cleanMovieName(appleMeta.album).ifBlank { appleMeta.album.ifBlank { cleanTitle } }
            val cleanGenre = appleMeta.genre.ifBlank { "Music" }
            val metaSong = Song(
                id = -999_000L,
                title = cleanTitle,
                artist = cleanArtist,
                albumArtist = appleMeta.musicDirectorHint?.ifBlank { cleanArtist } ?: cleanArtist,
                album = cleanAlbum,
                albumId = -999_001L,
                genre = cleanGenre,
                year = appleMeta.year ?: 0,
                trackNumber = 0,
                durationMs = appleMeta.durationMs,
                sizeBytes = targetFile.length(),
                dateAddedSec = System.currentTimeMillis() / 1000L,
                dateModifiedSec = System.currentTimeMillis() / 1000L,
                mimeType = row.mimeType.ifBlank { if (ext == "flac") "audio/flac" else "audio/mpeg" },
                displayName = targetFile.name,
                relativePath = "Music/Telegram Hi-Res/",
                dataPath = targetFile.absolutePath,
                bitrateKbps = 0,
                uri = android.net.Uri.fromFile(targetFile),
                albumArtUri = coverFile?.let { android.net.Uri.fromFile(it) } ?: android.net.Uri.EMPTY
            )
            // Strip noisy Telegram bot metadata first, then save clean JioSaavn/Apple Music Movie Name & Genre!
            taggedCopy = AudioTagEmbedder.createTaggedCopyIfSupported(
                context = context,
                song = metaSong,
                composer = appleMeta.musicDirectorHint,
                replaceAllTags = true
            )
            if (taggedCopy != null && taggedCopy.exists() && taggedCopy.length() > 1024L) {
                val backupTmp = File(targetFile.parentFile, "${targetFile.name}.bak")
                if (backupTmp.exists()) backupTmp.delete()
                if (targetFile.renameTo(backupTmp)) {
                    val moved = taggedCopy.renameTo(targetFile) || runCatching {
                        taggedCopy.copyTo(targetFile, overwrite = true)
                        true
                    }.getOrDefault(false)
                    if (moved && targetFile.exists() && targetFile.length() > 1024L) {
                        backupTmp.delete()
                    } else {
                        backupTmp.renameTo(targetFile)
                    }
                }
            }
        } catch (_: Exception) {
            // Keep original untouched audio file if tag embedding is unsupported for this container
        } finally {
            runCatching { coverFile?.delete() }
            runCatching { taggedCopy?.delete() }
        }
    }

    private fun cleanupActive() {
        activeDownloadRowId = null
        activeTdlibFileId = 0
        activeFileSignal = null
        refreshSnapshot()
    }

    fun refreshSnapshot() {
        val rows = database.getTelegramDownloadQueue()
        val total = rows.count { it.status != DownloadQueueStatus.CANCELLED.name }
        val completed = rows.count { it.status == DownloadQueueStatus.COMPLETED.name }
        val overall = if (total == 0) 0f else {
            val sumFrac = rows.filter { it.status != DownloadQueueStatus.CANCELLED.name }.sumOf { r ->
                when (r.status) {
                    DownloadQueueStatus.COMPLETED.name -> 1.0
                    DownloadQueueStatus.DOWNLOADING.name, DownloadQueueStatus.PAUSED.name ->
                        if (r.totalBytes > 0L) (r.downloadedBytes.toDouble() / r.totalBytes.toDouble()).coerceIn(0.0, 0.99)
                        else 0.0
                    else -> 0.0
                }
            }
            (sumFrac / total.toDouble()).toFloat().coerceIn(0f, 1f)
        }
        _snapshot.value = DownloadQueueSnapshot(
            items = rows,
            activeItemId = activeDownloadRowId,
            completedCount = completed,
            totalCount = total,
            overallProgress = overall
        )
    }
}
