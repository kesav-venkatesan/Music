package com.applemusicoffline.app.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.applemusicoffline.app.data.MusicRepository
import com.applemusicoffline.app.data.PlaybackUiState
import com.applemusicoffline.app.data.QueueEntry
import com.applemusicoffline.app.data.RepeatMode
import com.applemusicoffline.app.data.SleepTimerOption
import com.applemusicoffline.app.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Full-featured offline playback engine backed by Media3 MediaSessionService:
 * - History & Continue Playing queue with drag-reorder & removal
 * - Shuffle, Repeat (Off / All / One), and offline Smart Autoplay (∞)
 * - Sleep Timer (5m/15m/30m/45m/1h/End of Song)
 * - Real play-count & listening-time tracking for Home / Replay
 */
class PlaybackController(
    private val context: Context,
    private val repository: MusicRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val uidGen = AtomicLong(1L)

    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var sleepJob: Job? = null
    private var pendingSongToPlay: Song? = null
    private var currentTrackStartPosMs: Long = 0L
    private var hasRecordedCurrentPlay: Boolean = false
    private var originalQueueSnapshot: List<Song> = emptyList()
    private val streamFallbackAttemptedIds = mutableSetOf<Long>()
    private var isFetchingChunkedSongId: Long? = null
    private var pendingSeekTargetMs: Long? = null
    private var activeChunkFetchJob: Job? = null
    private var activeStreamResolveJob: Job? = null
    private var activeProxySongId: Long? = null
    private var activeTdlibFileId: Int? = null
    private var activeTdlibSongId: Long? = null
    private var shouldAutoPlaySongId: Long? = null
    private var prefetchJob: Job? = null
    private val prefetchedSongIds = mutableSetOf<Long>()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    // Hook invoked when TV casting intercepts playback actions
    var onCastSongChanged: ((Song) -> Unit)? = null
    var isCastingActiveProvider: (() -> Boolean)? = null

    init {
        connectToService()
        startProgressTicker()
        observeLibraryArtworkUpdates()
        observeTdlibReadyWarmup()
    }

    /**
     * Silently pre-warms the private Telegram channel MTProto file index whenever TDLib finishes
     * connecting, so tapping any channel song plays immediately with zero index-scan delay!
     */
    private fun observeTdlibReadyWarmup() {
        scope.launch {
            com.applemusicoffline.app.data.TdlibManager.authState.collect { st ->
                if (st is com.applemusicoffline.app.data.TdlibAuthState.Ready) {
                    val chId = com.applemusicoffline.app.data.TelegramChannelStore.loadConfig(context).streamChannelId
                    if (chId.isNotBlank()) {
                        com.applemusicoffline.app.data.TdlibManager.warmChannelIndexInBackground(chId)
                    }
                }
            }
        }
    }

    /**
     * Keeps the currently displayed track's artwork & metadata in sync when background enrichment
     * (e.g., Firebase/Telegram cover art download or metadata save) finishes while playing!
     */
    private fun observeLibraryArtworkUpdates() {
        scope.launch {
            repository.songs.collect { allSongs ->
                val cur = _state.value.currentSong ?: return@collect
                val fresh = allSongs.firstOrNull { it.id == cur.id } ?: return@collect
                val artChanged = fresh.albumArtUri != cur.albumArtUri && fresh.albumArtUri != android.net.Uri.EMPTY
                val metaChanged = fresh.title != cur.title || fresh.artist != cur.artist || fresh.album != cur.album ||
                    fresh.dataPath != cur.dataPath || fresh.displayName != cur.displayName
                if (artChanged || metaChanged) {
                    _state.update { st ->
                        st.copy(
                            currentSong = cur.copy(
                                title = fresh.title,
                                artist = fresh.artist,
                                albumArtist = fresh.albumArtist,
                                album = fresh.album,
                                genre = fresh.genre,
                                year = fresh.year,
                                displayName = fresh.displayName,
                                dataPath = fresh.dataPath,
                                uri = fresh.uri,
                                albumArtUri = if (artChanged) fresh.albumArtUri else cur.albumArtUri
                            ),
                            queue = st.queue.map { qi ->
                                if (qi.song.id == cur.id) qi.copy(
                                    song = qi.song.copy(
                                        title = fresh.title,
                                        artist = fresh.artist,
                                        albumArtist = fresh.albumArtist,
                                        album = fresh.album,
                                        displayName = fresh.displayName,
                                        dataPath = fresh.dataPath,
                                        uri = fresh.uri,
                                        albumArtUri = if (artChanged) fresh.albumArtUri else qi.song.albumArtUri
                                    )
                                ) else qi
                            }
                        )
                    }
                }
            }
        }
    }

    private fun connectToService() {
        val token = SessionToken(
            context,
            ComponentName(context, MusicPlaybackService::class.java)
        )
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching {
                val mc = future.get()
                controller = mc
                mc.addListener(playerListener)
                pendingSongToPlay?.let { song ->
                    pendingSongToPlay = null
                    playSongInternal(song)
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _state.update { it.copy(isBuffering = true) }
                }
                Player.STATE_READY -> {
                    val mc = controller
                    val dur = mc?.duration?.coerceAtLeast(0L) ?: 0L
                    val cur = _state.value.currentSong
                    if (mc != null && cur != null && shouldAutoPlaySongId == cur.id && !mc.isPlaying) {
                        mc.playWhenReady = true
                        mc.play()
                    }
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = if (cur != null && shouldAutoPlaySongId == cur.id) true else (mc?.isPlaying ?: it.isPlaying),
                            durationMs = if (dur > 0L) dur else it.currentSong?.durationMs ?: 0L
                        )
                    }
                    if (dur > 0L && cur != null && cur.cloudProvider == "onedrive" && cur.durationMs <= 0L && !cur.oneDriveItemId.isNullOrBlank()) {
                        scope.launch(Dispatchers.IO) {
                            com.applemusicoffline.app.data.OneDriveStore.updateCachedDuration(context, cur.oneDriveItemId, dur)
                            repository.refreshMetadataOnly()
                        }
                    }
                    // Once active song is ready & playing, quietly prefetch upcoming Telegram songs in the queue!
                    if (cur != null) {
                        prefetchUpcomingTelegramSongs()
                    }
                }
                Player.STATE_ENDED -> {
                    val curId = _state.value.currentSong?.id
                    if (curId != null && isFetchingChunkedSongId == curId) {
                        // Partial chunk reached EOF while remaining parts are still downloading — wait cleanly for join!
                        _state.update { it.copy(isBuffering = true) }
                    } else {
                        _state.update { it.copy(isBuffering = false) }
                        handleTrackEnded()
                    }
                }
                Player.STATE_IDLE -> {
                    if (isFetchingChunkedSongId == null) {
                        _state.update { it.copy(isBuffering = false) }
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val song = _state.value.currentSong
            if (song != null && isFetchingChunkedSongId == song.id) {
                // Ignore partial-chunk header/EOF errors while the preemptive parallel downloader is completing!
                _state.update { it.copy(isBuffering = true) }
                return
            }
            if (song != null && activeTdlibSongId == song.id && streamFallbackAttemptedIds.add(song.id)) {
                com.applemusicoffline.app.data.TdlibStreamProxy.abortSongSession(song.id)
                activeTdlibSongId = null
                activeProxySongId = null
                _state.update { it.copy(isBuffering = true) }
                activeStreamResolveJob = scope.launch {
                    val proxyUrl = com.applemusicoffline.app.data.TelegramStreamProxy.prepareVirtualStreamUrl(
                        context = context,
                        song = song,
                        mimeType = safeAudioMime(song) ?: "audio/mpeg"
                    )
                    val mc = controller ?: return@launch
                    if (_state.value.currentSong?.id != song.id) return@launch
                    if (proxyUrl != null) {
                        activeProxySongId = song.id
                        val metadata = MediaMetadata.Builder()
                            .setTitle(song.title)
                            .setArtist(song.artist)
                            .setAlbumTitle(song.album)
                            .setArtworkUri(song.albumArtUri)
                            .build()
                        val item = MediaItem.Builder()
                            .setMediaId(song.id.toString())
                            .setUri(android.net.Uri.parse(proxyUrl))
                            .setMimeType(safeAudioMime(song))
                            .setMediaMetadata(metadata)
                            .build()
                        mc.setMediaItem(item)
                        mc.prepare()
                        mc.play()
                        _state.update { it.copy(isPlaying = true, isBuffering = true) }
                    } else if (song.telegramChunkFileIds.size > 1) {
                        val resumeMs = (pendingSeekTargetMs ?: _state.value.positionMs).coerceAtLeast(0L)
                        fetchChunkedAndPlay(song, priorityPartIndex = computePriorityPartIndex(song, resumeMs), resumeSeekMs = resumeMs)
                    } else {
                        _state.update { it.copy(isPlaying = false, isBuffering = false) }
                    }
                }
                return
            }
            if (song != null && activeProxySongId == song.id && streamFallbackAttemptedIds.add(song.id)) {
                com.applemusicoffline.app.data.TelegramStreamProxy.abortSession(song.id)
                activeProxySongId = null
                val resumeMs = (pendingSeekTargetMs ?: _state.value.positionMs).coerceAtLeast(0L)
                val priorityIdx = computePriorityPartIndex(song, resumeMs)
                fetchChunkedAndPlay(song, priorityPartIndex = priorityIdx, resumeSeekMs = resumeMs)
                return
            }
            if (song != null && song.isCloudStream && song.cloudProvider == "onedrive" && !song.oneDriveItemId.isNullOrBlank() && streamFallbackAttemptedIds.add(song.id)) {
                _state.update { it.copy(isBuffering = true) }
                scope.launch {
                    val (freshUrl, errMsg) = com.applemusicoffline.app.data.OneDriveStore.resolveFreshDownloadUrlWithError(
                        context,
                        song.oneDriveItemId,
                        accountId = song.oneDriveAccountId,
                        forceRefresh = true
                    )
                    val mc = controller ?: return@launch
                    if (freshUrl != null && _state.value.currentSong?.id == song.id) {
                        val metadata = MediaMetadata.Builder()
                            .setTitle(song.title)
                            .setArtist(song.artist)
                            .setAlbumTitle(song.album)
                            .setArtworkUri(song.albumArtUri)
                            .build()
                        val item = MediaItem.Builder()
                            .setMediaId(song.id.toString())
                            .setUri(android.net.Uri.parse(freshUrl))
                            .setMimeType(safeAudioMime(song))
                            .setMediaMetadata(metadata)
                            .build()
                        mc.setMediaItem(item)
                        mc.prepare()
                        mc.play()
                        _state.update { it.copy(isPlaying = true, isBuffering = true) }
                    } else if (_state.value.currentSong?.id == song.id) {
                        _state.update { it.copy(isPlaying = false, isBuffering = false) }
                        android.widget.Toast.makeText(
                            context,
                            errMsg ?: "OneDrive stream error (${error.errorCodeName})",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } else if (song != null && song.isCloudStream && streamFallbackAttemptedIds.add(song.id)) {
                val resumeMs = (pendingSeekTargetMs ?: _state.value.positionMs).coerceAtLeast(0L)
                val priorityIdx = computePriorityPartIndex(song, resumeMs)
                // If container parsing failed (corrupt/partial cache after fast skip), wipe bad cache first!
                if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                ) {
                    com.applemusicoffline.app.data.TelegramChannelStore.evictSongStreamCache(context, song)
                }
                isFetchingChunkedSongId = song.id
                pendingSeekTargetMs = resumeMs
                _state.update { it.copy(isBuffering = true) }
                scope.launch {
                    val (cachedFile, err) = com.applemusicoffline.app.data.TelegramChannelStore.fetchStreamToTempCache(
                        context,
                        song,
                        forceRefreshUrl = true,
                        priorityPartIndex = priorityIdx
                    )
                    if (isFetchingChunkedSongId == song.id) isFetchingChunkedSongId = null
                    val mc = controller ?: return@launch
                    if (cachedFile != null && _state.value.currentSong?.id == song.id) {
                        val finalSeek = (pendingSeekTargetMs ?: resumeMs).coerceAtLeast(0L)
                        pendingSeekTargetMs = null
                        val metadata = MediaMetadata.Builder()
                            .setTitle(song.title)
                            .setArtist(song.artist)
                            .setAlbumTitle(song.album)
                            .setArtworkUri(song.albumArtUri)
                            .build()
                        val item = MediaItem.Builder()
                            .setMediaId(song.id.toString())
                            .setUri(android.net.Uri.fromFile(cachedFile))
                            .setMediaMetadata(metadata)
                            .build()
                        mc.setMediaItem(item, finalSeek)
                        mc.prepare()
                        mc.play()
                        _state.update { it.copy(isPlaying = true, isBuffering = false, positionMs = finalSeek) }
                    } else if (_state.value.currentSong?.id == song.id) {
                        pendingSeekTargetMs = null
                        _state.update { it.copy(isPlaying = false, isBuffering = false) }
                        android.widget.Toast.makeText(
                            context,
                            err ?: "Telegram stream failed (${error.errorCodeName})",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } else if (
                song != null &&
                !song.isCloudStream &&
                (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED) &&
                streamFallbackAttemptedIds.add(song.id)
            ) {
                // Auto-heal stale MediaStore URI after an in-place tag edit / rename!
                val healedUri = resolveFallbackLocalFileUri(song)
                val mc = controller
                if (healedUri != null && mc != null) {
                    val metadata = MediaMetadata.Builder()
                        .setTitle(song.title)
                        .setArtist(song.artist)
                        .setAlbumTitle(song.album)
                        .setArtworkUri(song.albumArtUri)
                        .build()
                    val item = MediaItem.Builder()
                        .setMediaId(song.id.toString())
                        .setUri(healedUri)
                        .setMediaMetadata(metadata)
                        .build()
                    mc.setMediaItem(item)
                    mc.prepare()
                    mc.play()
                    _state.update { it.copy(isPlaying = true, isBuffering = false) }
                    scope.launch { repository.scanDevice() }
                } else {
                    _state.update { it.copy(isPlaying = false, isBuffering = false) }
                    android.widget.Toast.makeText(
                        context,
                        "Playback error: ${error.errorCodeName}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                // Reset ExoPlayer cleanly so a single bad file NEVER blocks playing other songs!
                runCatching {
                    controller?.stop()
                    controller?.clearMediaItems()
                }
                _state.update { it.copy(isPlaying = false, isBuffering = false) }
                android.widget.Toast.makeText(
                    context,
                    "Playback error: ${error.errorCodeName}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun safeAudioMime(song: Song): String? {
        val raw = (song.telegramMime ?: song.mimeType).trim().lowercase()
        return raw.takeIf { it.startsWith("audio/") }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mc = controller
                val st = _state.value
                if (mc != null && st.currentSong != null && !(isCastingActiveProvider?.invoke() == true)) {
                    // Never snap the slider back to 0:00 while waiting for prioritized Telegram chunks!
                    val isWaitingForSeek = isFetchingChunkedSongId == st.currentSong.id || pendingSeekTargetMs != null
                    if (!isWaitingForSeek) {
                        val pos = mc.currentPosition.coerceAtLeast(0L)
                        val dur = mc.duration.takeIf { it > 0L } ?: st.currentSong.durationMs
                        val playing = mc.isPlaying
                        // Only emit when values actually changed — avoids needless recompositions while paused!
                        if (pos != st.positionMs || dur != st.durationMs || playing != st.isPlaying) {
                            _state.update { it.copy(positionMs = pos, durationMs = dur, isPlaying = playing) }
                        }

                        // Record a real play once user listens past 15s (or 40% of short track)
                        val threshold = minOf(15_000L, (dur * 0.4).toLong().coerceAtLeast(3_000L))
                        if (!hasRecordedCurrentPlay && playing && pos >= threshold) {
                            hasRecordedCurrentPlay = true
                            repository.recordPlay(st.currentSong.id, pos)
                        }
                    }
                }
                delay(400L)
            }
        }
    }

    fun playFromList(songs: List<Song>, startIndex: Int, shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, songs.lastIndex)
        originalQueueSnapshot = songs
        val selected = songs[safeIdx]
        val remaining = if (shuffle) {
            songs.filterIndexed { i, _ -> i != safeIdx }.shuffled()
        } else {
            songs.drop(safeIdx + 1)
        }
        val upcomingEntries = remaining.map { QueueEntry(uidGen.getAndIncrement(), it) }
        _state.update {
            it.copy(
                shuffleEnabled = shuffle,
                queue = upcomingEntries
            )
        }
        playSongNow(selected, pushCurrentToHistory = true)
    }

    fun playSongNow(song: Song, pushCurrentToHistory: Boolean = true) {
        val current = _state.value.currentSong
        val newHistory = if (pushCurrentToHistory && current != null && current.id != song.id) {
            (listOf(QueueEntry(uidGen.getAndIncrement(), current)) + _state.value.history).take(50)
        } else {
            _state.value.history
        }

        hasRecordedCurrentPlay = false
        currentTrackStartPosMs = 0L

        _state.update {
            it.copy(
                currentSong = song,
                positionMs = 0L,
                durationMs = song.durationMs,
                isPlaying = !song.isCloudStream,
                isBuffering = song.isCloudStream,
                history = newHistory
            )
        }

        if (_state.value.queue.size < 3 && _state.value.autoplayEnabled) {
            // Build autoplay mix off the Main Thread so tapping a song selects on the very first frame!
            scope.launch(Dispatchers.Default) {
                if (_state.value.currentSong?.id == song.id && _state.value.queue.size < 3) {
                    refillAutoplayQueue(song)
                }
            }
        }

        if (isCastingActiveProvider?.invoke() == true) {
            controller?.pause()
            _state.update { it.copy(isPlaying = false) }
            onCastSongChanged?.invoke(song)
        } else {
            playSongInternal(song)
        }
    }

    private fun playSongInternal(song: Song, startPositionMs: Long = 0L, autoPlay: Boolean = true) {
        val mc = controller
        if (mc == null) {
            pendingSongToPlay = song
            return
        }
        // Always stop any active Apple Music demo preview so only ONE audio plays at a time!
        ActivePreviewAudioBridge.stopActiveDemoPreview()
        if (com.applemusicoffline.app.data.AudioTagEmbedder.isSavingTagsFor(song.id)) {
            _state.update { it.copy(isPlaying = false, isBuffering = false) }
            android.widget.Toast.makeText(
                context,
                "Saving metadata… please wait a second",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        // Immediately snapshot & detach old session IDs synchronously, then abort old sockets/downloads
        // on IO thread so tapping a song highlights immediately without waiting on network teardown!
        val prevProxyToAbort = activeProxySongId?.takeIf { it != song.id }
        activeProxySongId = null
        val prevTdFidToAbort = activeTdlibFileId
        activeTdlibFileId = null
        val prevTdSidToAbort = activeTdlibSongId?.takeIf { it != song.id }
        activeTdlibSongId = null
        val prevChunkIdToAbort = isFetchingChunkedSongId?.takeIf { it != song.id }
        val prevCurIdToAbort = _state.value.currentSong?.id?.takeIf { it != song.id }
        activeChunkFetchJob?.cancel()
        activeChunkFetchJob = null
        activeStreamResolveJob?.cancel()
        activeStreamResolveJob = null
        isFetchingChunkedSongId = null
        pendingSeekTargetMs = null
        if (prevProxyToAbort != null || prevTdFidToAbort != null || prevTdSidToAbort != null ||
            prevChunkIdToAbort != null || prevCurIdToAbort != null
        ) {
            scope.launch(Dispatchers.IO) {
                prevProxyToAbort?.let { com.applemusicoffline.app.data.TelegramStreamProxy.abortSession(it) }
                prevTdFidToAbort?.let { com.applemusicoffline.app.data.TdlibStreamProxy.abortSession(it) }
                prevTdSidToAbort?.let { com.applemusicoffline.app.data.TdlibStreamProxy.abortSongSession(it) }
                prevChunkIdToAbort?.let { com.applemusicoffline.app.data.TelegramChannelStore.cancelActiveChunkSession(it) }
                prevCurIdToAbort?.let { com.applemusicoffline.app.data.TelegramChannelStore.cancelActiveChunkSession(it) }
            }
        }
        // Pause (do NOT clearMediaItems!) so the lock-screen & notification media card stays
        // visible and interactive even when rapidly skipping 3–5+ Telegram or OneDrive songs!
        runCatching {
            mc.pause()
        }
        _state.update { it.copy(isPlaying = autoPlay, positionMs = 0L, isBuffering = song.isCloudStream) }
        shouldAutoPlaySongId = if (autoPlay) song.id else null
        prefetchJob?.cancel()
        prefetchJob = null

        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setArtworkUri(song.albumArtUri)
            .build()
        if (song.isCloudStream && song.cloudProvider == "onedrive" && !song.oneDriveItemId.isNullOrBlank()) {
            streamFallbackAttemptedIds.remove(song.id)
            _state.update { it.copy(isPlaying = false, isBuffering = true) }
            activeStreamResolveJob = scope.launch {
                val (dlUrl, errMsg) = com.applemusicoffline.app.data.OneDriveStore.resolveFreshDownloadUrlWithError(
                    context,
                    song.oneDriveItemId,
                    accountId = song.oneDriveAccountId
                )
                if (_state.value.currentSong?.id != song.id) return@launch
                if (dlUrl == null) {
                    _state.update { it.copy(isBuffering = false) }
                    android.widget.Toast.makeText(
                        context,
                        errMsg ?: "Could not get OneDrive stream URL",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }
                val item = MediaItem.Builder()
                    .setMediaId(song.id.toString())
                    .setUri(android.net.Uri.parse(dlUrl))
                    .setMimeType(safeAudioMime(song))
                    .setMediaMetadata(metadata)
                    .build()
                mc.setMediaItem(item)
                mc.playWhenReady = autoPlay
                mc.prepare()
                if (autoPlay) mc.play() else mc.pause()
                _state.update { it.copy(isPlaying = autoPlay, isBuffering = true) }
            }
            return
        }
        if (song.isCloudStream && !song.telegramFileId.isNullOrBlank()) {
            streamFallbackAttemptedIds.remove(song.id)
            // Fast path: if already buffered in app cacheDir during this session, play instantaneously!
            val existingCached = com.applemusicoffline.app.data.TelegramChannelStore.getExistingStreamCacheFile(context, song)
            if (existingCached != null) {
                // Let ExoPlayer sniff the real audio container bytes instead of trusting possibly wrong MIME metadata!
                val item = MediaItem.Builder()
                    .setMediaId(song.id.toString())
                    .setUri(android.net.Uri.fromFile(existingCached))
                    .setMediaMetadata(metadata)
                    .build()
                mc.setMediaItem(item)
                mc.playWhenReady = autoPlay
                mc.prepare()
                if (autoPlay) mc.play() else mc.pause()
                _state.update { it.copy(isPlaying = autoPlay, isBuffering = false) }
                return
            }

            _state.update { it.copy(isPlaying = false, isBuffering = true) }
            activeStreamResolveJob = scope.launch {
                val mime = safeAudioMime(song) ?: "audio/mpeg"
                val channelCfg = com.applemusicoffline.app.data.TelegramChannelStore.loadConfig(context)
                val tdReady = com.applemusicoffline.app.data.TdlibManager.authState.value is com.applemusicoffline.app.data.TdlibAuthState.Ready

                // 1) FASTEST PATH: Direct TDLib MTProto channel streaming (no Bot API, no TLS handshake!)
                if (tdReady && channelCfg.streamChannelId.isNotBlank()) {
                    val tdEntry = com.applemusicoffline.app.data.TdlibManager.resolveChannelSongForTdlibStream(
                        song = song,
                        rawChannelId = channelCfg.streamChannelId
                    )
                    if (_state.value.currentSong?.id != song.id) return@launch
                    if (tdEntry != null) {
                        val tdUrl = com.applemusicoffline.app.data.TdlibStreamProxy.prepareMultiPartStreamUrl(
                            songId = song.id,
                            parts = tdEntry.parts,
                            mimeType = mime
                        )
                        if (_state.value.currentSong?.id != song.id) return@launch
                        if (tdUrl != null) {
                            activeProxySongId = song.id
                            activeTdlibSongId = song.id
                            val item = MediaItem.Builder()
                                .setMediaId(song.id.toString())
                                .setUri(android.net.Uri.parse(tdUrl))
                                .setMimeType(safeAudioMime(song))
                                .setMediaMetadata(metadata)
                                .build()
                            mc.setMediaItem(item)
                            mc.playWhenReady = autoPlay
                            mc.prepare()
                            if (autoPlay) mc.play() else mc.pause()
                            _state.update { it.copy(isPlaying = autoPlay, isBuffering = true) }
                            return@launch
                        }
                    }
                }

                // 2) FAST FALLBACK (Single & Multi-Part): Loopback Range Proxy with 512 KB RAM head cache!
                val proxyUrl = com.applemusicoffline.app.data.TelegramStreamProxy.prepareVirtualStreamUrl(
                    context = context,
                    song = song,
                    mimeType = mime
                )
                if (_state.value.currentSong?.id != song.id) return@launch
                if (proxyUrl != null) {
                    activeProxySongId = song.id
                    val item = MediaItem.Builder()
                        .setMediaId(song.id.toString())
                        .setUri(android.net.Uri.parse(proxyUrl))
                        .setMimeType(safeAudioMime(song))
                        .setMediaMetadata(metadata)
                        .build()
                    mc.setMediaItem(item)
                    mc.playWhenReady = autoPlay
                    mc.prepare()
                    if (autoPlay) mc.play() else mc.pause()
                    _state.update { it.copy(isPlaying = autoPlay, isBuffering = true) }
                    return@launch
                }

                // 3) Safety net fallback
                if (song.telegramChunkFileIds.size > 1) {
                    fetchChunkedAndPlay(song, priorityPartIndex = 0, resumeSeekMs = 0L)
                } else {
                    val freshUrl = com.applemusicoffline.app.data.TelegramChannelStore.resolveFreshStreamUrl(
                        context,
                        song.telegramFileId
                    )
                    if (_state.value.currentSong?.id != song.id) return@launch
                    if (freshUrl == null) {
                        _state.update { it.copy(isBuffering = false) }
                        android.widget.Toast.makeText(
                            context,
                            "Could not get stream URL (check Bot Token or 20 MB limit)",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        return@launch
                    }
                    val item = MediaItem.Builder()
                        .setMediaId(song.id.toString())
                        .setUri(android.net.Uri.parse(freshUrl))
                        .setMimeType(safeAudioMime(song))
                        .setMediaMetadata(metadata)
                        .build()
                    mc.setMediaItem(item)
                    mc.prepare()
                    mc.play()
                    _state.update { it.copy(isPlaying = true, isBuffering = true) }
                }
            }
            return
        }
        streamFallbackAttemptedIds.remove(song.id)
        val playableLocalUri = resolvePlayableLocalUri(song)
        val item = MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(playableLocalUri)
            .setMediaMetadata(metadata)
            .build()
        mc.setMediaItem(item)
        mc.prepare()
        if (startPositionMs > 0L) {
            mc.seekTo(startPositionMs)
        }
        if (autoPlay) {
            mc.play()
        } else {
            mc.pause()
        }
        _state.update { it.copy(isPlaying = autoPlay, isBuffering = false, positionMs = startPositionMs.coerceAtLeast(0L)) }
    }

    private fun resolvePlayableLocalUri(song: Song): android.net.Uri {
        val uriOk = runCatching {
            context.contentResolver.openAssetFileDescriptor(song.uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
        if (uriOk) return song.uri
        val fallback = resolveFallbackLocalFileUri(song)
        if (fallback != null) {
            scope.launch { repository.scanDevice() }
            return fallback
        }
        return song.uri
    }

    /**
     * Recovers playback when a MediaStore URI becomes stale after renaming/retagging:
     * checks exact `dataPath`, then searches the same parent folder for a matching title/filename.
     */
    private fun resolveFallbackLocalFileUri(song: Song): android.net.Uri? {
        if (song.dataPath.isNotBlank()) {
            val direct = java.io.File(song.dataPath)
            if (direct.exists() && direct.length() > 1024L && direct.canRead()) {
                return android.net.Uri.fromFile(direct)
            }
            val parent = direct.parentFile
            if (parent != null && parent.isDirectory) {
                val targetKey = com.applemusicoffline.app.data.SmartMetadataScanner
                    .cleanSongTitleOnly(song.title)
                    .lowercase()
                    .replace(Regex("""[^a-z0-9]"""), "")
                val ext = song.displayName.substringAfterLast('.', "").lowercase()
                val candidates = parent.listFiles()?.filter { f ->
                    f.isFile && f.length() > 1024L && (ext.isBlank() || f.extension.equals(ext, ignoreCase = true))
                }.orEmpty()
                val matched = candidates.firstOrNull { f ->
                    f.name.equals(song.displayName, ignoreCase = true)
                } ?: if (targetKey.length >= 3) {
                    candidates.firstOrNull { f ->
                        val fKey = com.applemusicoffline.app.data.SmartMetadataScanner
                            .cleanSongTitleOnly(f.nameWithoutExtension)
                            .lowercase()
                            .replace(Regex("""[^a-z0-9]"""), "")
                        fKey == targetKey || (fKey.length >= 4 && (fKey.contains(targetKey) || targetKey.contains(fKey)))
                    }
                } else null
                if (matched != null) {
                    return android.net.Uri.fromFile(matched)
                }
            }
        }
        return null
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        val current = _state.value.currentSong ?: return
        if (com.applemusicoffline.app.data.AudioTagEmbedder.isSavingTagsFor(current.id)) {
            android.widget.Toast.makeText(
                context,
                "Saving metadata… please wait a second",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (mc.isPlaying) {
            shouldAutoPlaySongId = null
            mc.pause()
            _state.update { it.copy(isPlaying = false) }
        } else {
            ActivePreviewAudioBridge.stopActiveDemoPreview()
            shouldAutoPlaySongId = current.id
            if (mc.mediaItemCount == 0) {
                playSongInternal(current, startPositionMs = _state.value.positionMs.coerceAtLeast(0L), autoPlay = true)
            } else {
                mc.playWhenReady = true
                mc.play()
                _state.update { it.copy(isPlaying = true) }
            }
        }
    }

    fun pauseLocalPlayback() {
        shouldAutoPlaySongId = null
        prefetchJob?.cancel()
        prefetchJob = null
        isFetchingChunkedSongId?.let { com.applemusicoffline.app.data.TelegramChannelStore.cancelActiveChunkSession(it) }
        activeChunkFetchJob?.cancel()
        activeChunkFetchJob = null
        activeStreamResolveJob?.cancel()
        activeStreamResolveJob = null
        isFetchingChunkedSongId = null
        pendingSeekTargetMs = null
        controller?.pause()
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    /**
     * Silently prefetches the next 2 upcoming Telegram songs in the queue while the current
     * track is already ready/playing so multi-part transitions advance immediately with ZERO pause!
     */
    private fun prefetchUpcomingTelegramSongs() {
        val upcoming = _state.value.queue
            .map { it.song }
            .filter {
                it.isCloudStream &&
                    it.cloudProvider != "onedrive" &&
                    !it.telegramFileId.isNullOrBlank() &&
                    it.id !in prefetchedSongIds
            }
            .take(2)
        if (upcoming.isEmpty()) return
        if (prefetchJob?.isActive == true) return
        val curId = _state.value.currentSong?.id
        prefetchJob = scope.launch(Dispatchers.IO) {
            // Brief head start so active track always gets 100% bandwidth first!
            delay(2500L)
            for (nextSong in upcoming) {
                if (!isActive || _state.value.currentSong?.id != curId) break
                val already = com.applemusicoffline.app.data.TelegramChannelStore.getExistingStreamCacheFile(context, nextSong)
                if (already != null) {
                    prefetchedSongIds.add(nextSong.id)
                    continue
                }
                val (cached, _) = com.applemusicoffline.app.data.TelegramChannelStore.fetchStreamToTempCache(
                    context = context,
                    song = nextSong,
                    forceRefreshUrl = false,
                    priorityPartIndex = 0
                )
                if (cached != null) prefetchedSongIds.add(nextSong.id)
            }
        }
    }

    data class StoppedPlaybackSnapshot(
        val songId: Long,
        val positionMs: Long,
        val wasPlaying: Boolean
    )

    /**
     * Fully stops & releases the open file descriptor if [songId] is currently loaded in ExoPlayer.
     * Captures and returns `(songId, positionMs, wasPlaying)` so playback can cleanly resume the
     * newly saved/renamed file from the exact timestamp where it stopped!
     */
    fun stopAndReleaseIfCurrent(songId: Long): StoppedPlaybackSnapshot? {
        val cur = _state.value.currentSong ?: return null
        if (cur.id != songId) return null
        var capturedPos = _state.value.positionMs.coerceAtLeast(0L)
        var capturedPlaying = _state.value.isPlaying
        val doStop = {
            // Read MediaController strictly on the Main thread!
            runCatching {
                controller?.currentPosition?.takeIf { it > 0L }?.let { capturedPos = it }
                controller?.isPlaying?.let { capturedPlaying = it }
            }
            activeChunkFetchJob?.cancel()
            activeChunkFetchJob = null
            activeStreamResolveJob?.cancel()
            activeStreamResolveJob = null
            isFetchingChunkedSongId = null
            pendingSeekTargetMs = null
            runCatching {
                controller?.stop()
                controller?.clearMediaItems()
            }
            _state.update { it.copy(isPlaying = false, isBuffering = false) }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            doStop()
        } else {
            val latch = java.util.concurrent.CountDownLatch(1)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                try { doStop() } finally { latch.countDown() }
            }
            runCatching { latch.await(800L, java.util.concurrent.TimeUnit.MILLISECONDS) }
        }
        return StoppedPlaybackSnapshot(
            songId = songId,
            positionMs = capturedPos,
            wasPlaying = capturedPlaying
        )
    }

    /**
     * Reloads the newly saved/renamed audio file after metadata embedding and seeks right back
     * to [positionMs], resuming playback if [shouldResume] was true before saving.
     */
    fun reloadCurrentSongAndSeek(updatedSong: Song, positionMs: Long, shouldResume: Boolean) {
        val doReload = {
            _state.update { st ->
                st.copy(
                    currentSong = updatedSong,
                    positionMs = positionMs.coerceAtLeast(0L),
                    queue = st.queue.map { qi -> if (qi.song.id == updatedSong.id) qi.copy(song = updatedSong) else qi }
                )
            }
            playSongInternal(updatedSong, startPositionMs = positionMs.coerceAtLeast(0L), autoPlay = shouldResume)
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            doReload()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post { doReload() }
        }
    }

    private fun computePriorityPartIndex(song: Song, targetMs: Long): Int {
        val count = song.telegramChunkFileIds.size
        if (count <= 1) return 0
        val dur = maxOf(song.durationMs, _state.value.durationMs).coerceAtLeast(1L)
        return ((targetMs.coerceAtLeast(0L).toDouble() / dur.toDouble()) * count)
            .toInt()
            .coerceIn(0, count - 1)
    }

    private fun isRawStreamableExt(song: Song): Boolean {
        val ext = (song.telegramFileName ?: song.displayName).substringAfterLast('.', "").lowercase()
        return ext == "mp3" || ext == "aac"
    }

    private fun startChunkPlaybackFromPartialOrFull(
        mc: MediaController,
        song: Song,
        file: java.io.File,
        seekPosMs: Long,
        isFullFile: Boolean
    ) {
        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setArtworkUri(song.albumArtUri)
            .build()
        val item = MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(android.net.Uri.fromFile(file))
            .setMimeType(safeAudioMime(song))
            .setMediaMetadata(metadata)
            .build()
        val safeSeek = seekPosMs.coerceAtLeast(0L)
        mc.setMediaItem(item, safeSeek)
        mc.prepare()
        mc.play()
        _state.update {
            it.copy(
                isPlaying = true,
                isBuffering = !isFullFile && it.isBuffering,
                positionMs = safeSeek
            )
        }
    }

    private fun fetchChunkedAndPlay(song: Song, priorityPartIndex: Int, resumeSeekMs: Long) {
        val mc = controller ?: return
        val partCount = song.telegramChunkFileIds.size
        val safeIdx = priorityPartIndex.coerceIn(0, (partCount - 1).coerceAtLeast(0))

        // If this exact song already has a live preemptive session running, JUST redirect priority!
        // Skipped in-flight HTTP downloads abort immediately (e.g. 1 -> 5 -> 2 cancels 5 & downloads 2!)
        // and every already-downloaded part stays cached on disk!
        if (isFetchingChunkedSongId == song.id &&
            com.applemusicoffline.app.data.TelegramChannelStore.preemptChunkPriority(song.id, safeIdx)
        ) {
            pendingSeekTargetMs = resumeSeekMs.takeIf { it > 0L }
            _state.update { it.copy(isBuffering = true, positionMs = resumeSeekMs.coerceAtLeast(0L)) }
            // Fast path: if that jumped-to part is already on disk, play it right away!
            val existingPart = com.applemusicoffline.app.data.TelegramChannelStore.getExistingChunkFile(context, song, safeIdx)
            if (existingPart != null && (safeIdx == 0 || isRawStreamableExt(song))) {
                val localOffsetMs = if (safeIdx == 0) resumeSeekMs else computeOffsetInsideChunkMs(song, safeIdx, resumeSeekMs)
                runCatching { startChunkPlaybackFromPartialOrFull(mc, song, existingPart, localOffsetMs, isFullFile = false) }
            }
            return
        }

        activeChunkFetchJob?.cancel()
        com.applemusicoffline.app.data.TelegramChannelStore.cancelActiveChunkSession(song.id)
        isFetchingChunkedSongId = song.id
        pendingSeekTargetMs = resumeSeekMs.takeIf { it > 0L }
        _state.update { it.copy(isBuffering = true) }
        var startedPartialPlayback = false
        var activePartialPartIdx = -1

        activeChunkFetchJob = scope.launch {
            val (joinedFile, err) = com.applemusicoffline.app.data.TelegramChannelStore.fetchChunkedStreamPreemptive(
                context = context,
                song = song,
                forceRefreshUrl = false,
                initialPriorityPartIndex = safeIdx,
                onPriorityPartReady = { readyIdx, partFile ->
                    scope.launch {
                        if (_state.value.currentSong?.id != song.id) return@launch
                        // Start playing Part 1 IMMEDIATELY for ALL formats, or ANY jumped part for MP3/AAC!
                        val canPlayPartDirectly = readyIdx == 0 || isRawStreamableExt(song)
                        if (canPlayPartDirectly) {
                            val targetMs = (pendingSeekTargetMs ?: resumeSeekMs).coerceAtLeast(0L)
                            val localSeekMs = if (readyIdx == 0) targetMs else computeOffsetInsideChunkMs(song, readyIdx, targetMs)
                            val ok = runCatching {
                                startChunkPlaybackFromPartialOrFull(mc, song, partFile, localSeekMs, isFullFile = false)
                                startedPartialPlayback = true
                                activePartialPartIdx = readyIdx
                                _state.update { it.copy(isBuffering = false) }
                                true
                            }.getOrDefault(false)
                        }
                    }
                },
                onFullFileJoined = { fullFile ->
                    scope.launch {
                        if (isFetchingChunkedSongId == song.id) isFetchingChunkedSongId = null
                        if (_state.value.currentSong?.id != song.id) return@launch
                        val dur = maxOf(song.durationMs, _state.value.durationMs).coerceAtLeast(1L)
                        val livePosMs = if (startedPartialPlayback && activePartialPartIdx >= 0) {
                            val partStartMs = (activePartialPartIdx.toLong() * dur) / partCount.toLong()
                            val mcPos = mc.currentPosition.coerceAtLeast(0L)
                            val computed = if (activePartialPartIdx == 0) mcPos else partStartMs + mcPos
                            (pendingSeekTargetMs ?: computed).coerceAtLeast(0L)
                        } else {
                            (pendingSeekTargetMs ?: resumeSeekMs).coerceAtLeast(0L)
                        }
                        pendingSeekTargetMs = null
                        // Swap smoothly to the complete unified file at the exact live position — zero jerk to 0:00!
                        startChunkPlaybackFromPartialOrFull(mc, song, fullFile, livePosMs, isFullFile = true)
                    }
                }
            )
            if (isFetchingChunkedSongId == song.id) isFetchingChunkedSongId = null
            if (_state.value.currentSong?.id != song.id) return@launch
            if (joinedFile == null && err != null && err != "cancelled") {
                pendingSeekTargetMs = null
                _state.update { it.copy(isBuffering = false) }
                android.widget.Toast.makeText(
                    context,
                    err,
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun computeOffsetInsideChunkMs(song: Song, partIdx: Int, globalTargetMs: Long): Long {
        val count = song.telegramChunkFileIds.size.coerceAtLeast(1)
        val dur = maxOf(song.durationMs, _state.value.durationMs).coerceAtLeast(1L)
        val partStartMs = (partIdx.toLong() * dur) / count.toLong()
        return (globalTargetMs - partStartMs).coerceAtLeast(0L)
    }

    /**
     * Handles deleting a song from device or cloud:
     *  - Scrubs it from History (Recently Played / playback history) and Queue immediately
     *  - If it was currently playing, stops it cleanly and skips directly to the NEXT song
     *    without pushing the deleted song back into History!
     */
    fun onSongDeleted(songId: Long) {
        com.applemusicoffline.app.data.TelegramStreamProxy.abortSession(songId)
        com.applemusicoffline.app.data.TdlibStreamProxy.abortSongSession(songId)
        if (activeProxySongId == songId) activeProxySongId = null
        if (activeTdlibSongId == songId) activeTdlibSongId = null
        com.applemusicoffline.app.data.TelegramChannelStore.cancelActiveChunkSession(songId)
        val st = _state.value
        val wasCurrent = st.currentSong?.id == songId
        val cleanedHistory = st.history.filterNot { it.song.id == songId }
        val cleanedQueue = st.queue.filterNot { it.song.id == songId }
        originalQueueSnapshot = originalQueueSnapshot.filterNot { it.id == songId }

        if (!wasCurrent) {
            _state.update { it.copy(history = cleanedHistory, queue = cleanedQueue) }
            return
        }

        // Stop & clear deleted song immediately without recording play history
        activeChunkFetchJob?.cancel()
        activeChunkFetchJob = null
        activeStreamResolveJob?.cancel()
        activeStreamResolveJob = null
        isFetchingChunkedSongId = null
        pendingSeekTargetMs = null
        runCatching {
            controller?.stop()
            controller?.clearMediaItems()
        }

        if (cleanedQueue.isNotEmpty()) {
            val next = cleanedQueue.first()
            _state.update {
                it.copy(
                    history = cleanedHistory,
                    queue = cleanedQueue.drop(1)
                )
            }
            playSongNow(next.song, pushCurrentToHistory = false)
        } else if (st.repeatMode == RepeatMode.ALL && originalQueueSnapshot.isNotEmpty()) {
            val nextList = if (st.shuffleEnabled) originalQueueSnapshot.shuffled() else originalQueueSnapshot
            _state.update { it.copy(history = cleanedHistory, queue = emptyList()) }
            playFromList(nextList, 0, st.shuffleEnabled)
        } else {
            val fallbackNext = if (st.autoplayEnabled) {
                repository.songs.value.firstOrNull { it.id != songId && !it.suggestLess }
            } else null
            _state.update {
                it.copy(
                    history = cleanedHistory,
                    queue = emptyList(),
                    currentSong = fallbackNext,
                    isPlaying = false,
                    isBuffering = false,
                    positionMs = 0L,
                    durationMs = fallbackNext?.durationMs ?: 0L
                )
            }
            if (fallbackNext != null) {
                playSongNow(fallbackNext, pushCurrentToHistory = false)
            }
        }
    }

    /**
     * Immediately stops active audio + aborts any prior TDLib/proxy download the instant the user
     * switches to a different Telegram bot song, so the old song NEVER keeps playing or falsely
     * marks the newly tapped song as "playing" while it resolves.
     */
    fun stopForIncomingTdlibSwitch() {
        ActivePreviewAudioBridge.stopActiveDemoPreview()
        runCatching { controller?.pause() }
        activeProxySongId?.let { com.applemusicoffline.app.data.TelegramStreamProxy.abortSession(it) }
        activeProxySongId = null
        activeTdlibFileId?.let { com.applemusicoffline.app.data.TdlibStreamProxy.abortSession(it) }
        activeTdlibFileId = null
        activeTdlibSongId?.let { com.applemusicoffline.app.data.TdlibStreamProxy.abortSongSession(it) }
        activeTdlibSongId = null
        activeChunkFetchJob?.cancel()
        activeChunkFetchJob = null
        activeStreamResolveJob?.cancel()
        activeStreamResolveJob = null
        isFetchingChunkedSongId = null
        pendingSeekTargetMs = null
        _state.update { it.copy(isPlaying = false, isBuffering = true) }
    }

    fun clearTdlibBufferingState() {
        _state.update { it.copy(isBuffering = false) }
    }

    /**
     * Streams a full-length Telegram MTProto (TDLib) audio file BEFORE downloading it,
     * using our local loopback HTTP Range proxy so users can play AND seek anywhere!
     */
    fun playTdlibStreamUrl(song: Song, tdlibFileId: Int, proxyUrl: String) {
        val mc = controller ?: return
        ActivePreviewAudioBridge.stopActiveDemoPreview()
        activeProxySongId?.let { com.applemusicoffline.app.data.TelegramStreamProxy.abortSession(it) }
        activeTdlibFileId?.let { if (it != tdlibFileId) com.applemusicoffline.app.data.TdlibStreamProxy.abortSession(it) }
        activeTdlibSongId?.let { com.applemusicoffline.app.data.TdlibStreamProxy.abortSongSession(it) }
        activeTdlibSongId = null
        activeChunkFetchJob?.cancel()
        activeChunkFetchJob = null
        activeStreamResolveJob?.cancel()
        activeStreamResolveJob = null
        isFetchingChunkedSongId = null
        pendingSeekTargetMs = null
        activeProxySongId = song.id
        activeTdlibFileId = tdlibFileId

        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setArtworkUri(song.albumArtUri)
            .build()
        val item = MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(android.net.Uri.parse(proxyUrl))
            .setMimeType(safeAudioMime(song))
            .setMediaMetadata(metadata)
            .build()
        _state.update {
            it.copy(
                currentSong = song,
                isPlaying = true,
                isBuffering = true,
                positionMs = 0L,
                durationMs = song.durationMs
            )
        }
        mc.setMediaItem(item)
        mc.prepare()
        mc.play()
    }

    fun seekTo(positionMs: Long) {
        val cur = _state.value.currentSong
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = clamped) }
        // If actively streaming via our local Range Proxy, ExoPlayer seeks instantly via HTTP Range!
        if (cur != null && activeProxySongId == cur.id) {
            controller?.seekTo(clamped)
            return
        }
        // Otherwise if seeking inside a multi-part Telegram song that is NOT cached yet,
        // wait briefly and prioritize downloading THAT target part first — zero jerk to 0:00!
        if (cur != null && cur.telegramChunkFileIds.size > 1) {
            val cached = com.applemusicoffline.app.data.TelegramChannelStore.getExistingStreamCacheFile(context, cur)
            if (cached == null) {
                val targetPart = computePriorityPartIndex(cur, clamped)
                pendingSeekTargetMs = clamped
                fetchChunkedAndPlay(cur, priorityPartIndex = targetPart, resumeSeekMs = clamped)
                return
            }
        }
        controller?.seekTo(clamped)
    }

    fun skipNext() {
        val st = _state.value
        if (st.queue.isNotEmpty()) {
            val next = st.queue.first()
            _state.update { it.copy(queue = st.queue.drop(1)) }
            playSongNow(next.song, pushCurrentToHistory = true)
        } else if (st.repeatMode == RepeatMode.ALL && originalQueueSnapshot.isNotEmpty()) {
            val nextList = if (st.shuffleEnabled) originalQueueSnapshot.shuffled() else originalQueueSnapshot
            playFromList(nextList, 0, st.shuffleEnabled)
        } else if (st.autoplayEnabled && st.currentSong != null) {
            refillAutoplayQueue(st.currentSong)
            val refreshed = _state.value.queue
            if (refreshed.isNotEmpty()) {
                val next = refreshed.first()
                _state.update { it.copy(queue = refreshed.drop(1)) }
                playSongNow(next.song, pushCurrentToHistory = true)
            }
        }
    }

    fun skipPrevious() {
        val st = _state.value
        if (st.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        val prev = st.history.firstOrNull()
        if (prev != null) {
            val pushedBack = st.currentSong?.let {
                listOf(QueueEntry(uidGen.getAndIncrement(), it)) + st.queue
            } ?: st.queue
            _state.update {
                it.copy(
                    history = st.history.drop(1),
                    queue = pushedBack
                )
            }
            playSongNow(prev.song, pushCurrentToHistory = false)
        } else {
            seekTo(0L)
        }
    }

    private fun handleTrackEnded() {
        val st = _state.value
        if (st.sleepTimer == SleepTimerOption.END_OF_TRACK) {
            setSleepTimer(SleepTimerOption.OFF)
            pauseLocalPlayback()
            return
        }
        if (st.repeatMode == RepeatMode.ONE && st.currentSong != null) {
            seekTo(0L)
            controller?.play()
            return
        }
        skipNext()
    }

    fun toggleShuffle() {
        val st = _state.value
        val newShuffle = !st.shuffleEnabled
        val newQueue = if (newShuffle) {
            st.queue.shuffled()
        } else if (originalQueueSnapshot.isNotEmpty() && st.currentSong != null) {
            val idx = originalQueueSnapshot.indexOfFirst { it.id == st.currentSong.id }
            if (idx >= 0) {
                originalQueueSnapshot.drop(idx + 1).map { QueueEntry(uidGen.getAndIncrement(), it) }
            } else st.queue
        } else st.queue
        _state.update { it.copy(shuffleEnabled = newShuffle, queue = newQueue) }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun toggleAutoplay() {
        val newVal = !_state.value.autoplayEnabled
        _state.update { it.copy(autoplayEnabled = newVal) }
        if (newVal && _state.value.queue.size < 3) {
            _state.value.currentSong?.let { refillAutoplayQueue(it) }
        } else if (!newVal) {
            _state.update { it.copy(queue = it.queue.filterNot { e -> e.isAutoplay }) }
        }
    }

    private fun refillAutoplayQueue(seed: Song) {
        val existingIds = buildSet {
            add(seed.id)
            _state.value.queue.forEach { add(it.song.id) }
            _state.value.history.take(10).forEach { add(it.song.id) }
        }
        val candidates = repository.buildLocalMixFrom(seed)
            .filter { it.id !in existingIds }
            .take(15)
            .map { QueueEntry(uidGen.getAndIncrement(), it, isAutoplay = true) }
        if (candidates.isNotEmpty()) {
            _state.update { it.copy(queue = it.queue + candidates) }
        }
    }

    fun playNext(song: Song) {
        val entry = QueueEntry(uidGen.getAndIncrement(), song)
        _state.update { it.copy(queue = listOf(entry) + it.queue) }
    }

    fun playLast(song: Song) {
        val entry = QueueEntry(uidGen.getAndIncrement(), song)
        _state.update { it.copy(queue = it.queue + entry) }
    }

    fun jumpToQueueEntry(entry: QueueEntry) {
        val idx = _state.value.queue.indexOfFirst { it.uid == entry.uid }
        if (idx < 0) return
        val remaining = _state.value.queue.drop(idx + 1)
        _state.update { it.copy(queue = remaining) }
        playSongNow(entry.song, pushCurrentToHistory = true)
    }

    fun jumpToHistoryEntry(entry: QueueEntry) {
        playSongNow(entry.song, pushCurrentToHistory = true)
    }

    fun removeFromQueue(entry: QueueEntry) {
        _state.update { it.copy(queue = it.queue.filterNot { q -> q.uid == entry.uid }) }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val list = _state.value.queue.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _state.update { it.copy(queue = list) }
    }

    fun clearHistory() {
        _state.update { it.copy(history = emptyList()) }
    }

    fun refreshSongMeta(updatedSongs: List<Song>) {
        val byId = updatedSongs.associateBy { it.id }
        _state.update { st ->
            st.copy(
                currentSong = st.currentSong?.let { byId[it.id] ?: it },
                queue = st.queue.map { q -> byId[q.song.id]?.let { q.copy(song = it) } ?: q },
                history = st.history.map { h -> byId[h.song.id]?.let { h.copy(song = it) } ?: h }
            )
        }
    }

    fun setSleepTimer(option: SleepTimerOption) {
        sleepJob?.cancel()
        sleepJob = null
        when {
            option == SleepTimerOption.OFF -> {
                _state.update { it.copy(sleepTimer = SleepTimerOption.OFF, sleepTimerRemainingSec = null) }
            }
            option == SleepTimerOption.END_OF_TRACK -> {
                _state.update { it.copy(sleepTimer = option, sleepTimerRemainingSec = null) }
            }
            option.minutes != null -> {
                val totalSec = option.minutes * 60
                _state.update { it.copy(sleepTimer = option, sleepTimerRemainingSec = totalSec) }
                sleepJob = scope.launch {
                    var rem = totalSec
                    while (rem > 0 && isActive) {
                        delay(1000L)
                        rem--
                        _state.update { it.copy(sleepTimerRemainingSec = rem) }
                    }
                    if (isActive) {
                        pauseLocalPlayback()
                        _state.update { it.copy(sleepTimer = SleepTimerOption.OFF, sleepTimerRemainingSec = null) }
                    }
                }
            }
        }
    }

    fun release() {
        progressJob?.cancel()
        sleepJob?.cancel()
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
    }
}
