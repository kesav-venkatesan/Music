package com.applemusicoffline.app.ui.screens

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.CuratedMusicDirector
import com.applemusicoffline.app.data.GlobalAlbum
import com.applemusicoffline.app.data.GlobalMusicClient
import com.applemusicoffline.app.data.GlobalPersonCollection
import com.applemusicoffline.app.data.GlobalTrack
import com.applemusicoffline.app.data.MovieSortOrder
import com.applemusicoffline.app.data.PersonMovie
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.TelegramBotConfig
import com.applemusicoffline.app.data.formatMillis
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.components.rememberDominantColors
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextPrimary
import com.applemusicoffline.app.ui.theme.AppleTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val TelegramAccent = Color(0xFF38A7E5)
private val TelegramPillBg = Color(0xFF1A3242)
// Iconic Apple Music multi-shade red gradient for Play buttons of songs already in your cloud library!
private val ApplePlayRedGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xFFFF5F7E), // Light rose-red
        Color(0xFFFA2D48), // Apple Music red
        Color(0xFFC21833)  // Deep crimson
    )
)

/**
 * Persistent Discover session state held at the app root so switching tabs
 * (Discover -> Home -> Discover) or opening/closing overlays preserves the exact
 * open album, movie, director/actor, search query, results, and scroll positions.
 */
@androidx.compose.runtime.Stable
class GlobalSearchSessionState {
    val queryState = mutableStateOf("")
    val selectedLanguageState = mutableStateOf("All")
    val selectedDirectorState = mutableStateOf<CuratedMusicDirector?>(null)
    val selectedActorState = mutableStateOf<GlobalPersonCollection?>(null)
    val matchedPeopleState = mutableStateOf<List<GlobalPersonCollection>>(emptyList())
    val personMoviesState = mutableStateOf<List<PersonMovie>>(emptyList())
    val movieSortOrderState = mutableStateOf(MovieSortOrder.NEWEST)
    val movieMiniFilterState = mutableStateOf("")
    val albumsState = mutableStateOf<List<GlobalAlbum>>(emptyList())
    val tracksState = mutableStateOf<List<GlobalTrack>>(emptyList())
    val loadStatusTextState = mutableStateOf("")
    val correctedQueryState = mutableStateOf<String?>(null)
    val isLoadingState = mutableStateOf(false)

    val activeDetailTrackState = mutableStateOf<GlobalTrack?>(null)
    val activeDetailAlbumState = mutableStateOf<GlobalAlbum?>(null)
    val activeDetailMovieRefState = mutableStateOf<Pair<PersonMovie, String?>?>(null)
    val activeAlbumTracksState = mutableStateOf<List<GlobalTrack>>(emptyList())
    val isLoadingAlbumTracksState = mutableStateOf(false)
    val telegramSendTrackState = mutableStateOf<GlobalTrack?>(null)
    val showTelegramSettingsState = mutableStateOf(false)

    var lastHandledResetNonce: Int = 0
    var lastHandledInitialQueryNonce: Int = 0
    var loadedPersonKey: String? = null
    var lastSearchedQueryKey: String? = null

    val homeListState = LazyListState()
    val moviesListState = LazyListState()
    val searchResultsListState = LazyListState()
    val detailListState = LazyListState()

    val visibleTracksLimitState = mutableStateOf(20)
    val visibleMoviesLimitState = mutableStateOf(25)

    // Active-scroll infinite pagination state (movies/albums + search tracks)
    val nextMoviesSaavnPageState = mutableStateOf(2)
    val hasMoreRemoteMoviesState = mutableStateOf(true)
    val isLoadingMoreMoviesState = mutableStateOf(false)
    val loadMoreMoviesErrorState = mutableStateOf<String?>(null)
    val pagedTailMoviesState = mutableStateOf<List<PersonMovie>>(emptyList())

    val nextTracksSaavnPageState = mutableStateOf(2)
    val hasMoreRemoteTracksState = mutableStateOf(true)
    val isLoadingMoreTracksState = mutableStateOf(false)
    val loadMoreTracksErrorState = mutableStateOf<String?>(null)
}

@Composable
fun GlobalSearchScreen(
    telegramConfig: TelegramBotConfig,
    sessionState: GlobalSearchSessionState = remember { GlobalSearchSessionState() },
    cloudSongs: List<Song> = emptyList(),
    localSongs: List<Song> = emptyList(),
    geminiApiKey: String = "",
    selectedGeminiModel: String = com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO,
    isSettingsOpen: Boolean = false,
    resetNonce: Int = 0,
    initialQueryNonce: Pair<String, Int> = "" to 0,
    bottomPadding: PaddingValues,
    onPauseLocalPlayer: () -> Unit,
    onSaveTelegramConfig: (TelegramBotConfig) -> Unit,
    onOpenSettings: () -> Unit = {},
    onPlayCloudSongs: (List<Song>, Int) -> Unit = { _, _ -> },
    onAddCloudSongToPlaylist: (Song) -> Unit = {},
    onCloudSongMore: (Song) -> Unit = {},
    onRescanDevice: () -> Unit,
    telegramRealAudioMode: Boolean = false,
    realAudioQualityMode: com.applemusicoffline.app.data.RealAudioQualityMode = com.applemusicoffline.app.data.RealAudioQualityMode.HI_RES,
    tgBotSearchResults: List<com.applemusicoffline.app.data.TelegramBotCandidate> = emptyList(),
    isSearchingTgBot: Boolean = false,
    tgBotSearchStatus: String? = null,
    audioQualityFilter: com.applemusicoffline.app.data.AudioQualityFilter = com.applemusicoffline.app.data.AudioQualityFilter.ALL,
    downloadQueueCount: Int = 0,
    uploadQueueCount: Int = 0,
    allowCloudWrite: Boolean = true,
    hasOwnerFirebaseWrite: Boolean = true,
    hasFirebaseConfigured: Boolean = false,
    isTdlibConnected: Boolean = false,
    songRequests: List<com.applemusicoffline.app.data.SongRequestEntry> = emptyList(),
    myRequestedTrackKeys: Set<String> = emptySet(),
    isLoadingRequests: Boolean = false,
    showRequestsSheet: Boolean = false,
    onSearchTelegramBot: (String) -> Unit = {},
    onSelectTgCandidate: (com.applemusicoffline.app.data.TelegramBotCandidate, String) -> Unit = { _, _ -> },
    onPlayTgCandidate: (com.applemusicoffline.app.data.TelegramBotCandidate, String) -> Unit = { _, _ -> },
    onPlayTrackViaTelegram: (GlobalTrack) -> Unit = {},
    onDownloadCloudSong: (Song) -> Unit = {},
    onToggleRealAudioMode: (Boolean) -> Unit = {},
    onRealAudioQualityModeChange: (com.applemusicoffline.app.data.RealAudioQualityMode) -> Unit = {},
    onQualityFilterChange: (com.applemusicoffline.app.data.AudioQualityFilter) -> Unit = {},
    onOpenDownloadQueue: () -> Unit = {},
    onOpenUploadQueue: () -> Unit = {},
    onOpenRequests: () -> Unit = {},
    onCloseRequests: () -> Unit = {},
    onRefreshRequests: () -> Unit = {},
    onRequestSong: (GlobalTrack) -> Unit = {},
    onRemoveRequest: (String) -> Unit = {},
    onCheckRequestAvailability: (com.applemusicoffline.app.data.SongRequestEntry) -> Unit = {},
    onClearAllRequests: () -> Unit = {},
    onInsertLocalSongForTrack: (GlobalTrack, Song) -> Unit = { _, _ -> },
    onInsertFileUriForTrack: (GlobalTrack, Uri) -> Unit = { _, _ -> },
    manualDiscoverLinks: Map<String, String> = emptyMap(),
    onLinkCloudSongForTrack: (GlobalTrack, Song) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    fun clearSearchFocus() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    val dismissKeyboardOnScroll = remember(focusManager, keyboardController) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 1f) {
                    clearSearchFocus()
                }
                return Offset.Zero
            }
        }
    }
    // PERMISSION MATRIX:
    //  - `canUseTelegramInDiscover` = device has its OWN live Telegram MTProto (TDLib) connection.
    //  - `isPrivateAccount` = Owner/Read-Write Firebase + cloud write + live TDLib connected!
    //    (Only Private accounts see the Transfers button and ALL users' requests.
    //     Public/Read-Only friends — or disconnected TDLib — NEVER see Transfers,
    //     and their Requests button shows strictly their OWN requests only!)
    val canUseTelegramInDiscover = isTdlibConnected
    val isPrivateAccount = allowCloudWrite && hasOwnerFirebaseWrite && isTdlibConnected
    // Play buttons in Discover ALWAYS play 30s Demo preview (or cloud song if already uploaded).
    // Tapping GET opens the exact same Telegram query builder -> bottom-to-top bot results drawer!
    val effectiveTgMode = false
    val canInsertToChannel = allowCloudWrite && hasOwnerFirebaseWrite
    var insertActionTrack by remember { mutableStateOf<GlobalTrack?>(null) }
    var insertPickerTrack by remember { mutableStateOf<GlobalTrack?>(null) }
    var linkTelegramPickerTrack by remember { mutableStateOf<GlobalTrack?>(null) }
    val folderAudioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val t = insertPickerTrack ?: insertActionTrack
        if (uri != null && t != null) {
            onInsertFileUriForTrack(t, uri)
            insertPickerTrack = null
            insertActionTrack = null
        }
    }
    val displayedRequests = remember(songRequests, myRequestedTrackKeys, isPrivateAccount) {
        if (isPrivateAccount) songRequests else songRequests.filter { it.key in myRequestedTrackKeys }
    }

    var query by sessionState.queryState
    var selectedLanguage by sessionState.selectedLanguageState
    var selectedDirector by sessionState.selectedDirectorState
    var selectedActor by sessionState.selectedActorState
    var directors by remember { mutableStateOf(GlobalMusicClient.cachedDirectors ?: GlobalMusicClient.CURATED_DIRECTORS) }
    var actors by remember { mutableStateOf(GlobalMusicClient.cachedActors ?: GlobalMusicClient.CURATED_ACTORS) }
    var actresses by remember { mutableStateOf(GlobalMusicClient.cachedActresses ?: GlobalMusicClient.CURATED_ACTRESSES) }
    var portraitsReady by remember {
        mutableStateOf(
            GlobalMusicClient.cachedDirectors != null &&
                GlobalMusicClient.cachedActors != null &&
                GlobalMusicClient.cachedActresses != null
        )
    }
    var isLoadingPortraits by remember { mutableStateOf(!portraitsReady) }
    var portraitsFailed by remember { mutableStateOf(false) }
    var portraitReloadNonce by remember { mutableStateOf(0) }
    var portraitElapsedSec by remember { mutableStateOf(0) }
    var aiMatchRevision by remember { mutableStateOf(0) }
    var matchedPeople by sessionState.matchedPeopleState
    var personMovies by sessionState.personMoviesState
    var pagedTailMovies by sessionState.pagedTailMoviesState
    var nextMoviesSaavnPage by sessionState.nextMoviesSaavnPageState
    var hasMoreRemoteMovies by sessionState.hasMoreRemoteMoviesState
    var isLoadingMoreMovies by sessionState.isLoadingMoreMoviesState
    var loadMoreMoviesError by sessionState.loadMoreMoviesErrorState
    var nextTracksSaavnPage by sessionState.nextTracksSaavnPageState
    var hasMoreRemoteTracks by sessionState.hasMoreRemoteTracksState
    var isLoadingMoreTracks by sessionState.isLoadingMoreTracksState
    var loadMoreTracksError by sessionState.loadMoreTracksErrorState
    var movieSortOrder by sessionState.movieSortOrderState
    var movieMiniFilter by sessionState.movieMiniFilterState
    var showSortMenu by remember { mutableStateOf(false) }
    var personReloadNonce by remember { mutableStateOf(0) }
    var forceRefreshPersonKey by remember { mutableStateOf<String?>(null) }
    var personLoadError by remember { mutableStateOf<String?>(null) }
    var personLiveStage by remember { mutableStateOf("") }
    var albums by sessionState.albumsState
    var tracks by sessionState.tracksState
    var loadStatusText by sessionState.loadStatusTextState
    var correctedQuery by sessionState.correctedQueryState
    var isLoading by sessionState.isLoadingState

    // Full-screen smooth detail overlay (zero ModalBottomSheet shaking!)
    var activeDetailTrack by sessionState.activeDetailTrackState
    var activeDetailAlbum by sessionState.activeDetailAlbumState
    var activeDetailMovieRef by sessionState.activeDetailMovieRefState
    var activeAlbumTracks by sessionState.activeAlbumTracksState
    var isLoadingAlbumTracks by sessionState.isLoadingAlbumTracksState
    var telegramSendTrack by sessionState.telegramSendTrackState
    var showTelegramSettings by sessionState.showTelegramSettingsState

    // Deterministic LIFO back navigation across EVERY Discover state!
    BackHandler(
        enabled = showTelegramSettings ||
            telegramSendTrack != null ||
            showRequestsSheet ||
            activeDetailTrack != null ||
            activeDetailAlbum != null ||
            query.isNotBlank() ||
            selectedDirector != null ||
            selectedActor != null
    ) {
        when {
            showTelegramSettings -> {
                clearSearchFocus()
                showTelegramSettings = false
            }
            telegramSendTrack != null -> {
                clearSearchFocus()
                telegramSendTrack = null
            }
            showRequestsSheet -> {
                clearSearchFocus()
                onCloseRequests()
            }
            activeDetailTrack != null || activeDetailAlbum != null -> {
                clearSearchFocus()
                activeDetailTrack = null
                activeDetailAlbum = null
                activeDetailMovieRef = null
                activeAlbumTracks = emptyList()
                isLoadingAlbumTracks = false
            }
            query.isNotBlank() -> {
                clearSearchFocus()
                query = ""
            }
            selectedDirector != null || selectedActor != null -> {
                clearSearchFocus()
                selectedDirector = null
                selectedActor = null
                personMovies = emptyList()
                movieMiniFilter = ""
                tracks = emptyList()
                loadStatusText = ""
            }
        }
    }

    // Dedicated streaming preview MediaPlayer with REAL Play / Pause / Resume + instant Loading state!
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var loadedPreviewTrackId by remember { mutableStateOf<Long?>(null) }
    var loadingPreviewTrackId by remember { mutableStateOf<Long?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }

    fun stopPreview() {
        val oldMp = previewPlayer
        previewPlayer = null
        loadedPreviewTrackId = null
        loadingPreviewTrackId = null
        isPreviewPlaying = false
        if (com.applemusicoffline.app.playback.ActivePreviewAudioBridge.stopDemoPreview != null) {
            com.applemusicoffline.app.playback.ActivePreviewAudioBridge.stopDemoPreview = null
        }
        // Release native MediaPlayer OFF the Main Thread so taps & Back never hang!
        if (oldMp != null) {
            Thread({
                runCatching { oldMp.stop() }
                runCatching { oldMp.release() }
            }, "preview-mp-release").apply { isDaemon = true }.start()
        }
    }

    fun startPreparedPreviewStream(track: GlobalTrack, url: String, reqGen: Long) {
        if (com.applemusicoffline.app.playback.ActivePreviewAudioBridge.previewGeneration.get() != reqGen) {
            return
        }
        onPauseLocalPlayer()
        // Register so starting ANY local/cloud/Telegram bot song immediately stops this demo preview!
        com.applemusicoffline.app.playback.ActivePreviewAudioBridge.stopDemoPreview = {
            stopPreview()
        }
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(url)
                setOnPreparedListener { readyMp ->
                    // Guard against async prepare finishing AFTER user switched to another track or Telegram bot!
                    if (com.applemusicoffline.app.playback.ActivePreviewAudioBridge.previewGeneration.get() != reqGen ||
                        previewPlayer !== readyMp
                    ) {
                        Thread({
                            runCatching { readyMp.stop() }
                            runCatching { readyMp.release() }
                        }, "preview-mp-release").apply { isDaemon = true }.start()
                        return@setOnPreparedListener
                    }
                    loadingPreviewTrackId = null
                    isPreviewPlaying = true
                    readyMp.start()
                }
                setOnCompletionListener { finishedMp ->
                    if (previewPlayer === finishedMp) stopPreview()
                }
                setOnErrorListener { failedMp, _, _ ->
                    if (previewPlayer === failedMp) stopPreview()
                    true
                }
                prepareAsync()
            }
            previewPlayer = mp
            loadedPreviewTrackId = track.trackId
            loadingPreviewTrackId = track.trackId
            isPreviewPlaying = false
        }.onFailure {
            stopPreview()
            Toast.makeText(context, "Could not stream preview", Toast.LENGTH_SHORT).show()
        }
    }

    fun togglePreview(track: GlobalTrack) {
        // When Telegram Real Audio Mode is ON (Owner only): NEVER play Demo preview!
        // Instead, search the Telegram bot for this exact song and stream the FULL track!
        if (effectiveTgMode) {
            stopPreview()
            onPauseLocalPlayer()
            onPlayTrackViaTelegram(track)
            return
        }
        // Tapping the same song while it is still loading cancels it immediately!
        if (loadingPreviewTrackId == track.trackId) {
            com.applemusicoffline.app.playback.ActivePreviewAudioBridge.nextGeneration()
            stopPreview()
            return
        }
        // Same track already prepared: true Pause / Resume toggle!
        if (loadedPreviewTrackId == track.trackId && previewPlayer != null) {
            onPauseLocalPlayer()
            runCatching {
                val mp = previewPlayer!!
                if (mp.isPlaying) {
                    mp.pause()
                    isPreviewPlaying = false
                } else {
                    com.applemusicoffline.app.playback.ActivePreviewAudioBridge.stopDemoPreview = {
                        stopPreview()
                    }
                    mp.start()
                    isPreviewPlaying = true
                }
            }.onFailure { stopPreview() }
            return
        }

        // Immediately show selected + loading spinner BEFORE resolving/buffering the demo URL!
        stopPreview()
        val reqGen = com.applemusicoffline.app.playback.ActivePreviewAudioBridge.nextGeneration()
        loadedPreviewTrackId = track.trackId
        loadingPreviewTrackId = track.trackId
        isPreviewPlaying = false

        val url = track.previewUrl
        if (url.isNullOrBlank()) {
            scope.launch {
                val resolved = GlobalMusicClient.findApplePreviewUrl(track)
                if (com.applemusicoffline.app.playback.ActivePreviewAudioBridge.previewGeneration.get() != reqGen) {
                    return@launch
                }
                if (resolved.isNullOrBlank()) {
                    if (loadingPreviewTrackId == track.trackId) stopPreview()
                    Toast.makeText(context, "No preview available — switch to Telegram mode for full song", Toast.LENGTH_SHORT).show()
                } else {
                    startPreparedPreviewStream(track.copy(previewUrl = resolved), resolved, reqGen)
                }
            }
            return
        }
        startPreparedPreviewStream(track, url, reqGen)
    }

    fun openTrackDetail(track: GlobalTrack) {
        clearSearchFocus()
        activeDetailAlbum = null
        activeDetailMovieRef = null
        activeDetailTrack = track
        // Opening a single song must show ONLY that song, never its parent album/playlist!
        activeAlbumTracks = listOf(track)
        isLoadingAlbumTracks = false
        runCatching { sessionState.detailListState.requestScrollToItem(0) }
    }

    fun openAlbumDetail(album: GlobalAlbum) {
        clearSearchFocus()
        activeDetailTrack = null
        activeDetailMovieRef = if (album.collectionId == 0L) PersonMovie(album.name, album.year, album.genre) to album.artist.takeIf { it.isNotBlank() } else null
        activeDetailAlbum = album
        activeAlbumTracks = emptyList()
        scope.launch {
            runCatching { sessionState.detailListState.requestScrollToItem(0) }
            isLoadingAlbumTracks = true
            try {
                var list = if (album.collectionId != 0L) {
                    GlobalMusicClient.fetchAlbumTracks(album.collectionId)
                } else emptyList()
                // Fallback to parallel iTunes + JioSaavn movie soundtrack search if lookup returned empty/single!
                if (list.isEmpty()) {
                    val m = PersonMovie(album.name, album.year, album.genre)
                    val (foundAlb, foundTracks) = GlobalMusicClient.fetchMovieSoundtrack(
                        m,
                        album.artist.takeIf { it.isNotBlank() },
                        geminiApiKey = geminiApiKey,
                        selectedGeminiModel = selectedGeminiModel
                    )
                    if (foundAlb != null && foundTracks.isNotEmpty()) activeDetailAlbum = foundAlb
                    list = foundTracks
                }
                activeAlbumTracks = list
            } finally {
                isLoadingAlbumTracks = false
            }
        }
    }

    fun openDirectorAlbumsFolder(directorName: String) {
        clearSearchFocus()
        activeDetailTrack = null
        activeDetailMovieRef = null
        activeDetailAlbum = GlobalAlbum(
            collectionId = 0L,
            name = "$directorName · Albums & Singles",
            artist = "Independent Non-Film Releases",
            year = null,
            genre = "Albums & Singles",
            trackCount = 0,
            artworkUrl = null
        )
        activeAlbumTracks = emptyList()
        scope.launch {
            runCatching { sessionState.detailListState.requestScrollToItem(0) }
            isLoadingAlbumTracks = true
            try {
                val list = GlobalMusicClient.fetchDirectorNonFilmAlbums(directorName)
                activeAlbumTracks = list
                activeDetailAlbum = activeDetailAlbum?.copy(
                    trackCount = list.size,
                    artworkUrl = list.firstOrNull()?.artworkUrl
                )
            } finally {
                isLoadingAlbumTracks = false
            }
        }
    }

    fun openMovieFromList(movie: PersonMovie, personHint: String?, initialArtUrl: String? = null) {
        activeDetailTrack = null
        activeDetailMovieRef = movie to personHint
        activeDetailAlbum = GlobalAlbum(
            collectionId = 0L,
            name = movie.title,
            artist = personHint.orEmpty(),
            year = movie.year,
            genre = movie.language,
            trackCount = 0,
            artworkUrl = initialArtUrl ?: movie.artworkUrl
        )
        activeAlbumTracks = emptyList()
        scope.launch {
            runCatching { sessionState.detailListState.requestScrollToItem(0) }
            isLoadingAlbumTracks = true
            try {
                val (foundAlbum, foundTracks) = GlobalMusicClient.fetchMovieSoundtrack(
                    movie,
                    personHint,
                    geminiApiKey = geminiApiKey,
                    selectedGeminiModel = selectedGeminiModel
                )
                if (foundAlbum != null) {
                    activeDetailAlbum = foundAlbum
                }
                activeAlbumTracks = foundTracks
            } finally {
                isLoadingAlbumTracks = false
            }
        }
    }

    fun reloadActiveDetail() {
        val movieRef = activeDetailMovieRef
        val detailAlb = activeDetailAlbum
        val detailTrk = activeDetailTrack
        scope.launch {
            isLoadingAlbumTracks = true
            val isNonFilmFolder = detailAlb != null && detailAlb.collectionId == 0L && detailAlb.genre == "Albums & Singles"
            when {
                isNonFilmFolder -> {
                    val dirName = detailAlb!!.name.substringBefore(" · Albums & Singles").trim()
                    val list = GlobalMusicClient.fetchDirectorNonFilmAlbums(dirName)
                    activeAlbumTracks = list
                    activeDetailAlbum = detailAlb.copy(trackCount = list.size, artworkUrl = list.firstOrNull()?.artworkUrl)
                }
                movieRef != null -> {
                    val (foundAlbum, foundTracks) = GlobalMusicClient.fetchMovieSoundtrack(
                        movieRef.first,
                        movieRef.second,
                        geminiApiKey = geminiApiKey,
                        selectedGeminiModel = selectedGeminiModel
                    )
                    if (foundAlbum != null) activeDetailAlbum = foundAlbum
                    activeAlbumTracks = foundTracks
                }
                detailAlb != null && detailAlb.collectionId != 0L -> {
                    activeAlbumTracks = GlobalMusicClient.fetchAlbumTracks(detailAlb.collectionId)
                }
                detailTrk != null -> {
                    activeAlbumTracks = listOf(detailTrk)
                }
                detailAlb != null -> {
                    val m = PersonMovie(detailAlb.name, detailAlb.year, detailAlb.genre)
                    val (foundAlbum, foundTracks) = GlobalMusicClient.fetchMovieSoundtrack(
                        m,
                        detailAlb.artist.takeIf { it.isNotBlank() },
                        geminiApiKey = geminiApiKey,
                        selectedGeminiModel = selectedGeminiModel
                    )
                    if (foundAlbum != null) activeDetailAlbum = foundAlbum
                    activeAlbumTracks = foundTracks
                }
            }
            isLoadingAlbumTracks = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            // Stop Global Search demo/preview audio immediately when leaving the app
            // (Home, recent apps, lock screen, app switch) — never affects main music playback!
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopPreview()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopPreview()
        }
    }

    // Also ensure floating Android text-selection/cursor teardrop is ALWAYS dismissed whenever ANY overlay opens!
    LaunchedEffect(activeDetailTrack, activeDetailAlbum, showRequestsSheet, showTelegramSettings, selectedDirector, selectedActor) {
        if (activeDetailTrack != null || activeDetailAlbum != null || showRequestsSheet || showTelegramSettings || selectedDirector != null || selectedActor != null) {
            clearSearchFocus()
        }
    }

    // Also stop demo/preview audio immediately when opening Settings overlay.
    LaunchedEffect(isSettingsOpen) {
        if (isSettingsOpen) stopPreview()
    }

    // Reset cleanly to default Global page ONLY when the user explicitly re-taps the Discover tab!
    LaunchedEffect(resetNonce) {
        if (resetNonce > 0 && resetNonce != sessionState.lastHandledResetNonce) {
            sessionState.lastHandledResetNonce = resetNonce
            sessionState.loadedPersonKey = null
            sessionState.lastSearchedQueryKey = null
            stopPreview()
            query = ""
            selectedLanguage = "All"
            selectedDirector = null
            selectedActor = null
            activeDetailTrack = null
            activeDetailAlbum = null
            activeDetailMovieRef = null
            telegramSendTrack = null
            onCloseRequests()
            personMovies = emptyList()
            movieMiniFilter = ""
            movieSortOrder = MovieSortOrder.NEWEST
            matchedPeople = emptyList()
            albums = emptyList()
            tracks = emptyList()
            correctedQuery = null
            loadStatusText = ""
            isLoading = false
            runCatching { sessionState.homeListState.requestScrollToItem(0) }
        }
    }

    // Jump straight into a query passed from the normal Search tab (handle each nonce once)!
    LaunchedEffect(initialQueryNonce.second) {
        if (initialQueryNonce.second > 0 &&
            initialQueryNonce.second != sessionState.lastHandledInitialQueryNonce &&
            initialQueryNonce.first.isNotBlank()
        ) {
            sessionState.lastHandledInitialQueryNonce = initialQueryNonce.second
            sessionState.loadedPersonKey = null
            selectedDirector = null
            selectedActor = null
            activeDetailTrack = null
            activeDetailAlbum = null
            activeDetailMovieRef = null
            query = initialQueryNonce.first
        }
    }

    val matchedCloudSongs = remember(query, cloudSongs) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList() else {
            cloudSongs.filter { s ->
                s.title.lowercase().contains(q) ||
                    s.artist.lowercase().contains(q) ||
                    s.album.lowercase().contains(q) ||
                    s.displayName.lowercase().contains(q)
            }.take(20)
        }
    }

    val cloudMatchMemo = remember(cloudSongs, manualDiscoverLinks, aiMatchRevision) {
        HashMap<Long, Song?>()
    }
    val findCloudMatch: (GlobalTrack) -> Song? = remember(cloudMatchMemo, cloudSongs, manualDiscoverLinks) {
        { track: GlobalTrack ->
            if (cloudMatchMemo.containsKey(track.trackId)) {
                cloudMatchMemo[track.trackId]
            } else {
                val hit = com.applemusicoffline.app.data.FirebaseCatalogStore.findMatchingCloudSong(track, cloudSongs, manualDiscoverLinks)
                cloudMatchMemo[track.trackId] = hit
                hit
            }
        }
    }

    // Silent background match pass for visible tracks across compilations & spelling differences (no "AI" text shown!)
    LaunchedEffect(activeAlbumTracks, tracks, cloudSongs, geminiApiKey, selectedGeminiModel) {
        if (geminiApiKey.isBlank() || cloudSongs.isEmpty()) return@LaunchedEffect
        val targetTracks = (activeAlbumTracks + tracks.take(25)).distinctBy { it.trackId }
        if (targetTracks.isEmpty()) return@LaunchedEffect
        delay(450L)
        val newlyFound = com.applemusicoffline.app.data.FirebaseCatalogStore.silentAiIdentifyCloudMatches(
            tracks = targetTracks,
            cloudSongs = cloudSongs,
            manualLinks = manualDiscoverLinks,
            apiKey = geminiApiKey,
            selectedModel = selectedGeminiModel
        )
        if (newlyFound > 0) aiMatchRevision++
    }

    LaunchedEffect(isLoadingPortraits, portraitReloadNonce) {
        if (!isLoadingPortraits) {
            portraitElapsedSec = 0
            return@LaunchedEffect
        }
        portraitElapsedSec = 0
        while (isLoadingPortraits) {
            delay(1_000L)
            portraitElapsedSec++
        }
    }

    // Load cached/Wikipedia/Wikimedia/iTunes HD portraits IN PARALLEL ONCE per app session!
    // Discover Home stays on a clean loading screen until directors, actors & actresses portraits load.
    LaunchedEffect(portraitReloadNonce) {
        if (portraitsReady) return@LaunchedEffect
        isLoadingPortraits = true
        portraitsFailed = false
        val dJob = launch { directors = GlobalMusicClient.loadDirectorPortraits(context) }
        val aJob = launch { actors = GlobalMusicClient.loadActorPortraits(context) }
        val acJob = launch { actresses = GlobalMusicClient.loadActressPortraits(context) }
        dJob.join()
        aJob.join()
        acJob.join()
        val dOk = directors.any { it.portraitPath != null }
        val aOk = actors.any { it.portraitPath != null }
        val acOk = actresses.any { it.portraitPath != null }
        if (dOk && aOk && acOk) {
            portraitsReady = true
            portraitsFailed = false
        } else {
            portraitsFailed = true
        }
        isLoadingPortraits = false
    }

    val filteredMovies = remember(personMovies, pagedTailMovies, selectedLanguage, movieSortOrder, movieMiniFilter) {
        val baseSorted = GlobalMusicClient.filterAndSortMovies(personMovies, selectedLanguage, movieSortOrder, movieMiniFilter)
        if (pagedTailMovies.isEmpty()) {
            baseSorted
        } else {
            val baseKeys = baseSorted.mapTo(mutableSetOf()) { "${it.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")}|${it.year ?: 0}" }
            val filteredTail = pagedTailMovies.filter { m ->
                val langOk = selectedLanguage == "All" || m.language.equals(selectedLanguage, ignoreCase = true)
                val mf = movieMiniFilter.trim().lowercase()
                val textOk = mf.isBlank() || m.title.lowercase().contains(mf) || (m.year?.toString()?.contains(mf) == true)
                val k = "${m.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")}|${m.year ?: 0}"
                langOk && textOk && baseKeys.add(k)
            }
            baseSorted + filteredTail
        }
    }

    // Key on NAME + reload nonce (NOT data class instance!) so portrait updates NEVER cancel movie loading!
    val activeDirectorName = selectedDirector?.name
    val activeActorName = selectedActor?.name
    LaunchedEffect(activeDirectorName, personReloadNonce) {
        val dir = selectedDirector ?: return@LaunchedEffect
        if (dir.name != activeDirectorName) return@LaunchedEffect
        val key = "dir:${dir.name}"
        val isForce = forceRefreshPersonKey == key
        if (isForce) forceRefreshPersonKey = null
        if (!isForce && sessionState.loadedPersonKey == key && personMovies.isNotEmpty()) return@LaunchedEffect
        sessionState.loadedPersonKey = key
        selectedActor = null
        isLoading = true
        personLoadError = null
        correctedQuery = null
        matchedPeople = emptyList()
        albums = emptyList()
        tracks = emptyList()
        if (isForce || personMovies.isEmpty()) {
            personMovies = emptyList()
            pagedTailMovies = emptyList()
            nextMoviesSaavnPage = 2
            hasMoreRemoteMovies = true
            isLoadingMoreMovies = false
            loadMoreMoviesError = null
            movieMiniFilter = ""
            runCatching { sessionState.moviesListState.requestScrollToItem(0) }
            sessionState.visibleMoviesLimitState.value = 25
        }
        loadStatusText = "Loading ${dir.name}'s movies…"
        personLiveStage = "starting · v2.4.3"
        val watchdog = launch {
            delay(15_000L)
            if (isLoading && selectedDirector?.name == dir.name) {
                isLoading = false
                if (personMovies.isEmpty() && personLoadError == null) {
                    personLoadError = "v2.4.3 · Timed out (>15s). Tap Retry."
                }
            }
        }
        try {
            val movies = GlobalMusicClient.fetchPersonMoviesInstant(
                personName = dir.name,
                isActor = false,
                wikipediaTitle = dir.name,
                geminiApiKey = geminiApiKey,
                selectedGeminiModel = selectedGeminiModel,
                context = context,
                forceRefresh = isForce,
                onPartial = { partial ->
                    if (selectedDirector?.name == dir.name && partial.isNotEmpty()) {
                        personMovies = partial
                        isLoading = false
                        loadStatusText = "${partial.size} loaded"
                    }
                },
                onStage = { st ->
                    if (selectedDirector?.name == dir.name) personLiveStage = st
                }
            )
            personMovies = movies
            hasMoreRemoteMovies = false
            personLoadError = if (movies.isEmpty()) GlobalMusicClient.lastPersonLoadError else null
            loadStatusText = "${movies.size} loaded"
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            personLoadError = "v2.4.3 crash: ${t.javaClass.simpleName}: ${t.message?.take(60).orEmpty()}"
        } finally {
            watchdog.cancel()
            isLoading = false
        }
    }

    // Separate portrait loader for actors/actresses so updating portraitPath NEVER restarts movie fetching!
    LaunchedEffect(activeActorName) {
        val actor = selectedActor ?: return@LaunchedEffect
        if (actor.portraitPath == null && actor.portraitUrl == null) {
            val f = GlobalMusicClient.fetchMovieArtworkUrl(
                PersonMovie(actor.wikipediaTitle ?: actor.name, null, "")
            )
            if (f != null && selectedActor?.name == actor.name) {
                selectedActor = selectedActor?.copy(portraitUrl = f)
            }
        }
    }

    // INSTANT Movie-List fetch when selecting an Actor or Actress (Vijay, Kamal Haasan, Trisha, etc.)
    LaunchedEffect(activeActorName, personReloadNonce) {
        val actor = selectedActor ?: return@LaunchedEffect
        if (actor.name != activeActorName) return@LaunchedEffect
        val key = "actor:${actor.name}"
        val isForce = forceRefreshPersonKey == key
        if (isForce) forceRefreshPersonKey = null
        if (!isForce && sessionState.loadedPersonKey == key && personMovies.isNotEmpty()) return@LaunchedEffect
        sessionState.loadedPersonKey = key
        selectedDirector = null
        isLoading = true
        personLoadError = null
        correctedQuery = null
        matchedPeople = emptyList()
        albums = emptyList()
        tracks = emptyList()
        if (isForce || personMovies.isEmpty()) {
            personMovies = emptyList()
            pagedTailMovies = emptyList()
            nextMoviesSaavnPage = 2
            hasMoreRemoteMovies = true
            isLoadingMoreMovies = false
            loadMoreMoviesError = null
            movieMiniFilter = ""
            runCatching { sessionState.moviesListState.requestScrollToItem(0) }
            sessionState.visibleMoviesLimitState.value = 25
        }
        loadStatusText = "Loading ${actor.name}'s movies…"
        personLiveStage = "starting · v2.4.3"
        val watchdog = launch {
            delay(15_000L)
            if (isLoading && selectedActor?.name == actor.name) {
                isLoading = false
                if (personMovies.isEmpty() && personLoadError == null) {
                    personLoadError = "v2.4.3 · Timed out (>15s). Tap Retry."
                }
            }
        }
        try {
            val movies = GlobalMusicClient.fetchPersonMoviesInstant(
                personName = actor.name,
                isActor = true,
                wikipediaTitle = actor.wikipediaTitle,
                geminiApiKey = geminiApiKey,
                selectedGeminiModel = selectedGeminiModel,
                context = context,
                forceRefresh = isForce,
                onPartial = { partial ->
                    if (selectedActor?.name == actor.name && partial.isNotEmpty()) {
                        personMovies = partial
                        isLoading = false
                        loadStatusText = "${partial.size} loaded"
                    }
                },
                onStage = { st ->
                    if (selectedActor?.name == actor.name) personLiveStage = st
                }
            )
            personMovies = movies
            hasMoreRemoteMovies = false
            personLoadError = if (movies.isEmpty()) GlobalMusicClient.lastPersonLoadError else null
            loadStatusText = "${movies.size} loaded"
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            personLoadError = "v2.4.3 crash: ${t.javaClass.simpleName}: ${t.message?.take(60).orEmpty()}"
        } finally {
            watchdog.cancel()
            isLoading = false
        }
    }

    // Active-scroll loader: auto-detects when user scrolls near the bottom of movies/albums
    // and appends the next batch locally AND from JioSaavn remote pages (`p=2, 3, 4...`).
    fun triggerLoadMoreMovies() {
        val personName = activeDirectorName ?: activeActorName ?: return
        if (isLoading || isLoadingMoreMovies) return
        val visibleLimit = sessionState.visibleMoviesLimitState.value
        if (visibleLimit < filteredMovies.size) {
            sessionState.visibleMoviesLimitState.value = (visibleLimit + 25).coerceAtMost(filteredMovies.size)
            return
        }
        if (!hasMoreRemoteMovies || movieMiniFilter.isNotBlank()) return
        val isActorFlag = activeActorName != null
        val existingCombined = personMovies + pagedTailMovies
        isLoadingMoreMovies = true
        loadMoreMoviesError = null
        scope.launch {
            try {
                val res = GlobalMusicClient.fetchMorePersonMoviesPage(
                    personName = personName,
                    isActor = isActorFlag,
                    startSaavnPage = nextMoviesSaavnPage,
                    existingMovies = existingCombined,
                    context = context
                )
                if (selectedDirector?.name == personName || selectedActor?.name == personName) {
                    if (res.appended.isNotEmpty()) {
                        pagedTailMovies = pagedTailMovies + res.appended
                        sessionState.visibleMoviesLimitState.value += res.appended.size.coerceAtLeast(25)
                    }
                    nextMoviesSaavnPage = res.nextPage
                    hasMoreRemoteMovies = res.hasMoreRemote
                    loadMoreMoviesError = if (res.appended.isEmpty() && res.error != null) res.error else null
                }
            } finally {
                isLoadingMoreMovies = false
            }
        }
    }

    LaunchedEffect(activeDirectorName, activeActorName, filteredMovies.size, hasMoreRemoteMovies, isLoading, isLoadingMoreMovies, movieMiniFilter) {
        if ((activeDirectorName == null && activeActorName == null) || isLoading) return@LaunchedEffect
        snapshotFlow {
            val info = sessionState.moviesListState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = info.totalItemsCount
            val hasScrolled = sessionState.moviesListState.firstVisibleItemIndex > 0 ||
                sessionState.moviesListState.isScrollInProgress
            Triple(lastVisible, total, hasScrolled)
        }
            .distinctUntilChanged()
            .collect { (lastVisible, total, hasScrolled) ->
                if (hasScrolled && total > 0 && lastVisible >= (total - 2) && loadMoreMoviesError == null) {
                    triggerLoadMoreMovies()
                }
            }
    }

    // Active-scroll pagination loader for Search Results songs (`tracks`):
    // Strictly loads 15 songs per step ONLY when the user scrolls to the end (or taps Load More)!
    fun triggerLoadMoreTracks() {
        val qNow = query.trim()
        if (qNow.length < 2 || isLoading || isLoadingMoreTracks) return
        val visibleLimit = sessionState.visibleTracksLimitState.value
        if (visibleLimit < tracks.size) {
            sessionState.visibleTracksLimitState.value = (visibleLimit + 15).coerceAtMost(tracks.size)
            return
        }
        if (!hasMoreRemoteTracks) return
        isLoadingMoreTracks = true
        loadMoreTracksError = null
        scope.launch {
            try {
                val res = GlobalMusicClient.fetchMoreSearchTracksPage(
                    rawQuery = qNow,
                    languageFilter = selectedLanguage,
                    startSaavnPage = nextTracksSaavnPage,
                    existingTracks = tracks
                )
                if (query.trim() == qNow) {
                    if (res.appended.isNotEmpty()) {
                        tracks = tracks + res.appended
                        sessionState.visibleTracksLimitState.value = (sessionState.visibleTracksLimitState.value + 15)
                            .coerceAtMost(tracks.size)
                    }
                    nextTracksSaavnPage = res.nextPage
                    hasMoreRemoteTracks = res.hasMoreRemote
                    loadMoreTracksError = res.error
                }
            } finally {
                isLoadingMoreTracks = false
            }
        }
    }

    LaunchedEffect(query, tracks.size, hasMoreRemoteTracks, isLoading, isLoadingMoreTracks) {
        if (query.trim().length < 2 || isLoading) return@LaunchedEffect
        snapshotFlow {
            val info = sessionState.searchResultsListState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = info.totalItemsCount
            val hasScrolled = sessionState.searchResultsListState.firstVisibleItemIndex > 0 ||
                sessionState.searchResultsListState.isScrollInProgress
            Triple(lastVisible, total, hasScrolled)
        }
            .distinctUntilChanged()
            .collect { (lastVisible, total, hasScrolled) ->
                if (hasScrolled && total > 0 && lastVisible >= (total - 2) && loadMoreTracksError == null) {
                    triggerLoadMoreTracks()
                }
            }
    }

    // Reset paged tail smoothly if user changes sort order explicitly
    LaunchedEffect(movieSortOrder) {
        if (pagedTailMovies.isNotEmpty()) {
            personMovies = personMovies + pagedTailMovies
            pagedTailMovies = emptyList()
        }
    }

    // Keep movie count badge accurate when filtering by language or search box
    LaunchedEffect(filteredMovies.size, selectedLanguage, selectedDirector, selectedActor, isLoading) {
        if ((selectedDirector != null || selectedActor != null) && query.isBlank() && !isLoading) {
            loadStatusText = if (selectedLanguage == "All") {
                "${filteredMovies.size} movies"
            } else {
                "${filteredMovies.size} $selectedLanguage movies (of ${personMovies.size})"
            }
        }
    }

    // Debounced fast universal search (People + Albums FIRST + Songs; silent AI fallback!)
    // ALWAYS search Apple Music & Wikipedia for accurate song details, artwork, movies & albums —
    // even when Telegram Real Audio Mode is ON! (Playing a song routes through TDLib Telegram bot.)
    LaunchedEffect(query, selectedLanguage) {
        val cleanQ = query.trim()
        if (cleanQ.length >= 2) {
            val searchKey = "$cleanQ|||$selectedLanguage"
            if (sessionState.lastSearchedQueryKey == searchKey &&
                (tracks.isNotEmpty() || albums.isNotEmpty() || matchedPeople.isNotEmpty() || !isLoading)
            ) {
                return@LaunchedEffect
            }
            // Smooth debounce so typing a movie or artist name never spams the network or hangs the UI
            delay(650L)
            sessionState.lastSearchedQueryKey = searchKey
            isLoading = true
            runCatching { sessionState.searchResultsListState.requestScrollToItem(0) }
            sessionState.visibleTracksLimitState.value = 15
            nextTracksSaavnPage = 2
            hasMoreRemoteTracks = true
            isLoadingMoreTracks = false
            loadMoreTracksError = null
            loadStatusText = "Searching…"
            val searchWatchdog = launch {
                delay(14_000L)
                if (isLoading && sessionState.lastSearchedQueryKey == searchKey) {
                    isLoading = false
                }
            }
            try {
                val userProfile = com.applemusicoffline.app.data.UserProfileStore.load(context)
                val res = GlobalMusicClient.searchGlobal(
                    rawQuery = cleanQ,
                    languageFilter = selectedLanguage,
                    geminiApiKey = geminiApiKey,
                    selectedGeminiModel = selectedGeminiModel,
                    countryCode = userProfile.countryCode,
                    preferredLanguage = userProfile.preferredLanguage,
                    locationHint = userProfile.locationSummary
                )
                if (sessionState.lastSearchedQueryKey == searchKey) {
                    matchedPeople = res.matchedPeople
                    albums = res.albums
                    tracks = res.tracks
                    correctedQuery = res.correctedQuery
                    hasMoreRemoteTracks = res.tracks.size >= 15
                    loadStatusText = buildString {
                        if (res.matchedPeople.isNotEmpty()) append("${res.matchedPeople.size} star · ")
                        if (res.albums.isNotEmpty()) append("${res.albums.size} albums · ")
                        append("${res.tracks.size} songs")
                    }
                }
            } finally {
                searchWatchdog.cancel()
                if (sessionState.lastSearchedQueryKey == searchKey) {
                    isLoading = false
                }
            }
        } else if (cleanQ.isNotEmpty()) {
            // Single character: don't trigger heavy multi-API searches yet!
            sessionState.lastSearchedQueryKey = null
            isLoading = false
            loadStatusText = "Type at least 2 letters to search"
        } else if (selectedDirector == null && selectedActor == null) {
            sessionState.lastSearchedQueryKey = null
            sessionState.loadedPersonKey = null
            matchedPeople = emptyList()
            albums = emptyList()
            tracks = emptyList()
            personMovies = emptyList()
            correctedQuery = null
            loadStatusText = ""
            isLoading = false
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black).nestedScroll(dismissKeyboardOnScroll)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Header with Global-only Telegram Bot Button + Actor/Director Portrait when viewing collection!
            val inCollection = (selectedDirector != null || selectedActor != null) && query.isBlank()
            val headerPortraitUri: Uri? = remember(selectedDirector, selectedActor, query) {
                when {
                    query.isNotBlank() -> null
                    selectedDirector?.portraitPath != null -> {
                        val f = File(selectedDirector!!.portraitPath!!)
                        if (f.exists()) Uri.fromFile(f) else null
                    }
                    selectedActor?.portraitPath != null -> {
                        val f = File(selectedActor!!.portraitPath!!)
                        if (f.exists()) Uri.fromFile(f) else null
                    }
                    selectedActor?.portraitUrl != null -> Uri.parse(selectedActor!!.portraitUrl)
                    else -> null
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (inCollection) 8.dp else 18.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (inCollection) {
                    IconButton(onClick = {
                        selectedDirector = null
                        selectedActor = null
                        personMovies = emptyList()
                        movieMiniFilter = ""
                        tracks = emptyList()
                        loadStatusText = ""
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = AppleRed)
                    }
                    if (headerPortraitUri != null) {
                        AlbumArtwork(
                            uri = headerPortraitUri,
                            shape = CircleShape,
                            modifier = Modifier.size(40.dp),
                            iconSize = 18.dp
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            query.isNotBlank() -> "Discover"
                            selectedDirector != null -> selectedDirector!!.name
                            selectedActor != null -> selectedActor!!.name
                            else -> "Discover"
                        },
                        color = AppleTextPrimary,
                        fontSize = if (inCollection) 21.sp else 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!inCollection) {
                    // Transfers Icon (STRICTLY Private Read & Write account with live TDLib connection!)
                    if (isPrivateAccount) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clickable(onClick = onOpenUploadQueue),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(AppleCardElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.CloudUpload, "Transfers", tint = if (uploadQueueCount > 0) TelegramAccent else Color.White, modifier = Modifier.size(19.dp))
                            }
                            if (uploadQueueCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-3).dp)
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(TelegramAccent)
                                        .border(1.5.dp, Color.Black, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        uploadQueueCount.coerceAtMost(99).toString(),
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        lineHeight = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    // Requests Icon: Private owner sees ALL requests; Public friend sees ONLY his own requests!
                    if (isPrivateAccount || hasFirebaseConfigured) {
                        val badgeCount = displayedRequests.size
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clickable(onClick = onOpenRequests),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(AppleCardElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Inbox,
                                    if (isPrivateAccount) "Song Requests" else "My Requests",
                                    tint = if (badgeCount > 0) AppleRed else Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            if (badgeCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-3).dp)
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(AppleRed)
                                        .border(1.5.dp, Color.Black, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        badgeCount.coerceAtMost(99).toString(),
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        lineHeight = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                }
                if (inCollection) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(AppleCardElevated)
                            .clickable(enabled = !isLoading) {
                                val k = selectedDirector?.let { "dir:${it.name}" } ?: selectedActor?.let { "actor:${it.name}" }
                                if (k != null) {
                                    forceRefreshPersonKey = k
                                    sessionState.loadedPersonKey = null
                                    personReloadNonce++
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Refresh, "Reload movies", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(AppleCardElevated)
                        .clickable {
                            stopPreview()
                            onOpenSettings()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Settings, "Settings", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if ((inCollection || query.isNotBlank()) && (personMovies.isNotEmpty() || tracks.isNotEmpty() || albums.isNotEmpty() || matchedPeople.isNotEmpty() || isLoading)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 2.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = AppleRed,
                            strokeWidth = 1.6.dp,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = when {
                            inCollection -> if (selectedLanguage == "All") "${filteredMovies.size} movies" else "${filteredMovies.size} $selectedLanguage movies"
                            loadStatusText.isNotBlank() -> loadStatusText
                            else -> "${tracks.size} songs"
                        },
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Typo-tolerant Search Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppleCard)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = AppleTextSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            "Search any actor, actress, artist, movie, album…",
                            color = AppleTextSecondary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            if (it.isNotBlank()) {
                                selectedDirector = null
                                selectedActor = null
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = SolidColor(AppleRed),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        "Clear",
                        tint = AppleTextSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { query = "" }
                    )
                } else {
                    val voicePreferredLang = remember(context) {
                        com.applemusicoffline.app.data.UserProfileStore.load(context).preferredLanguage
                    }
                    com.applemusicoffline.app.ui.components.VoiceSearchMicButton(
                        activeLanguageHint = if (selectedLanguage == "All") "Auto" else selectedLanguage,
                        preferredProfileLanguage = voicePreferredLang,
                        geminiApiKey = geminiApiKey,
                        selectedGeminiModel = selectedGeminiModel,
                        onResultQuery = { englishQuery ->
                            selectedDirector = null
                            selectedActor = null
                            query = englishQuery
                        }
                    )
                }
            }

            // Language Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(GlobalMusicClient.LANGUAGES) { lang ->
                    val active = selectedLanguage == lang
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) AppleRed else AppleCard)
                            .clickable { selectedLanguage = lang }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            lang,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            if (correctedQuery != null && !correctedQuery.equals(query.trim(), ignoreCase = true)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1C1C1F))
                        .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .clickable {
                            query = correctedQuery!!
                            correctedQuery = null
                        }
                        .padding(start = 11.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = Color(0xFF8E8E93),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFF98989F)))
                            append("Did you mean ")
                            pop()
                            pushStyle(
                                androidx.compose.ui.text.SpanStyle(
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                            append("\"$correctedQuery\"")
                            pop()
                        },
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { correctedQuery = null },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss suggestion",
                            tint = Color(0xFFAEAEB2),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            // Content area
            if (query.isBlank() && selectedDirector == null && selectedActor == null) {
                if (!portraitsReady) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (isLoadingPortraits) {
                                CircularProgressIndicator(color = AppleRed, strokeWidth = 2.6.dp, modifier = Modifier.size(34.dp))
                                Text(
                                    if (portraitElapsedSec >= 2) "Loading Discover… (${portraitElapsedSec}s)" else "Loading Discover…",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Fetching music directors, actors & actresses",
                                    color = AppleTextSecondary,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center
                                )
                                if (portraitElapsedSec >= 6) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 4.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(AppleCardElevated)
                                            .clickable { portraitReloadNonce++ }
                                            .padding(horizontal = 20.dp, vertical = 9.dp)
                                    ) {
                                        Text("Reload", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            } else if (portraitsFailed) {
                                Icon(Icons.Rounded.Refresh, null, tint = AppleTextSecondary, modifier = Modifier.size(34.dp))
                                Text(
                                    "Couldn't load artist images",
                                    color = Color.White,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Check your connection and tap Reload.",
                                    color = AppleTextSecondary,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(AppleRed)
                                        .clickable { portraitReloadNonce++ }
                                        .padding(horizontal = 24.dp, vertical = 10.dp)
                                ) {
                                    Text("Reload", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    "Open without images",
                                    color = AppleTextSecondary.copy(alpha = 0.8f),
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .clickable { portraitsReady = true }
                                        .padding(top = 2.dp, bottom = 2.dp, start = 8.dp, end = 8.dp)
                                )
                            }
                        }
                    }
                } else {
                LazyColumn(
                    state = sessionState.homeListState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 28.dp)
                ) {
                    item(key = "hdr_dirs") {
                        Text(
                            "Music Directors",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 18.dp, top = 6.dp, bottom = 10.dp)
                        )
                    }
                    items(directors.chunked(3)) { rowDirs ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            rowDirs.forEach { dir ->
                                val portraitUri = remember(dir.portraitPath) {
                                    dir.portraitPath?.let { p ->
                                        val f = File(p)
                                        if (f.exists()) Uri.fromFile(f) else null
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedDirector = dir }
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AlbumArtwork(
                                        uri = portraitUri,
                                        shape = CircleShape,
                                        modifier = Modifier.size(90.dp).shadow(8.dp, CircleShape),
                                        iconSize = 28.dp
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        dir.name,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                            repeat(3 - rowDirs.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                    item(key = "hdr_actors") {
                        Text(
                            "Popular Actors",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 10.dp)
                        )
                    }
                    items(actors.chunked(3)) { rowActors ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            rowActors.forEach { actor ->
                                val portraitUri = remember(actor.portraitPath) {
                                    actor.portraitPath?.let { p ->
                                        val f = File(p)
                                        if (f.exists()) Uri.fromFile(f) else null
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedActor = actor }
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AlbumArtwork(
                                        uri = portraitUri,
                                        shape = CircleShape,
                                        modifier = Modifier.size(90.dp).shadow(8.dp, CircleShape),
                                        iconSize = 28.dp
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        actor.name,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                            repeat(3 - rowActors.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    item(key = "hdr_actresses") {
                        Text(
                            "Popular Actresses",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 10.dp)
                        )
                    }
                    items(actresses.chunked(3)) { rowActresses ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            rowActresses.forEach { actress ->
                                val portraitUri = remember(actress.portraitPath) {
                                    actress.portraitPath?.let { p ->
                                        val f = File(p)
                                        if (f.exists()) Uri.fromFile(f) else null
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedActor = actress }
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AlbumArtwork(
                                        uri = portraitUri,
                                        shape = CircleShape,
                                        modifier = Modifier.size(90.dp).shadow(8.dp, CircleShape),
                                        iconSize = 28.dp
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        actress.name,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                            repeat(3 - rowActresses.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                }
            } else if ((selectedDirector != null || selectedActor != null) && query.isBlank()) {
                // INSTANT MOVIE-FIRST DISCOGRAPHY / FILMOGRAPHY VIEW!
                val personHint = selectedDirector?.name ?: selectedActor?.name
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Quick movie name filter inside this actor/director's filmography
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppleCard)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Search, null, tint = AppleTextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (movieMiniFilter.isEmpty()) {
                                Text("Filter movie name or year…", color = AppleTextSecondary, fontSize = 12.5.sp, maxLines = 1)
                            }
                            BasicTextField(
                                value = movieMiniFilter,
                                onValueChange = { movieMiniFilter = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 13.5.sp),
                                cursorBrush = SolidColor(AppleRed),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (movieMiniFilter.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Close,
                                "Clear",
                                tint = AppleTextSecondary,
                                modifier = Modifier.size(15.dp).clickable { movieMiniFilter = "" }
                            )
                        }
                    }

                    // Sort Filter Dropdown (Newest→Oldest, Oldest→Newest, A→Z, Z→A)
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppleCardElevated)
                                .clickable { showSortMenu = true }
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.SwapVert, null, tint = AppleRed, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                when (movieSortOrder) {
                                    MovieSortOrder.NEWEST -> "New→Old"
                                    MovieSortOrder.OLDEST -> "Old→New"
                                    MovieSortOrder.A_TO_Z -> "A→Z"
                                    MovieSortOrder.Z_TO_A -> "Z→A"
                                },
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            containerColor = AppleCardElevated
                        ) {
                            MovieSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            order.label,
                                            color = if (order == movieSortOrder) AppleRed else Color.White,
                                            fontWeight = if (order == movieSortOrder) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        movieSortOrder = order
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (isLoading) {
                    val activePersonName = selectedDirector?.name ?: selectedActor?.name.orEmpty()
                    var elapsedSec by remember(activePersonName, personReloadNonce) { mutableStateOf(0) }
                    LaunchedEffect(activePersonName, personReloadNonce) {
                        while (true) {
                            delay(1000L)
                            elapsedSec++
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(color = AppleRed)
                            Text(
                                buildString {
                                    append(
                                        if (loadStatusText.isNotBlank() && !loadStatusText.startsWith("0 ")) loadStatusText
                                        else if (activePersonName.isNotBlank()) "Loading $activePersonName's movies…"
                                        else "Loading…"
                                    )
                                    if (elapsedSec > 0) append(" (${elapsedSec}s)")
                                },
                                color = AppleTextSecondary,
                                fontSize = 13.sp
                            )
                            Text(
                                personLiveStage.ifBlank { "Checking Apple Music & Wikipedia" } + " · v2.4.3",
                                color = AppleTextSecondary.copy(alpha = 0.65f),
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                            if (elapsedSec >= 5) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(AppleCardElevated)
                                            .clickable {
                                                val msg = "v2.4.3 · ${elapsedSec}s · ${personLiveStage.ifBlank { "init" }}"
                                                GlobalMusicClient.copyToClipboard(context, "Discover Diagnostic", msg)
                                                Toast.makeText(context, "Diagnostic copied", Toast.LENGTH_SHORT).show()
                                            }
                                            .padding(horizontal = 14.dp, vertical = 7.dp)
                                    ) {
                                        Text("Copy Status", color = AppleTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(AppleRed.copy(alpha = 0.22f))
                                            .clickable { isLoading = false }
                                            .padding(horizontal = 14.dp, vertical = 7.dp)
                                    ) {
                                        Text("Stop", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                } else if (filteredMovies.isEmpty()) {
                    val diagText = personLoadError?.takeIf { it.isNotBlank() }
                        ?: GlobalMusicClient.lastPersonLoadSummary.takeIf { it.isNotBlank() }
                        ?: "v2.4.3 · No response details"
                    Box(Modifier.weight(1f).fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                when {
                                    selectedLanguage != "All" && personMovies.isNotEmpty() ->
                                        "No $selectedLanguage movies found among ${personMovies.size} loaded titles."
                                    else -> "Could not load movies right now."
                                },
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            if (selectedLanguage == "All" || personMovies.isEmpty()) {
                                Text(
                                    diagText,
                                    color = AppleTextSecondary,
                                    fontSize = 11.5.sp,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 16.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (selectedLanguage != "All" && personMovies.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(AppleRed)
                                            .clickable { selectedLanguage = "All" }
                                            .padding(horizontal = 18.dp, vertical = 9.dp)
                                    ) {
                                        Text("Show All (${personMovies.size})", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(AppleCardElevated)
                                        .clickable {
                                            val k = selectedDirector?.let { "dir:${it.name}" } ?: selectedActor?.let { "actor:${it.name}" }
                                            if (k != null) forceRefreshPersonKey = k
                                            sessionState.loadedPersonKey = null
                                            personReloadNonce++
                                        }
                                        .padding(horizontal = 18.dp, vertical = 9.dp)
                                ) {
                                    Text("Retry", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(AppleCardElevated)
                                        .clickable {
                                            GlobalMusicClient.copyToClipboard(context, "Discover Diagnostic", diagText)
                                            Toast.makeText(context, "Diagnostic copied", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                ) {
                                    Text("Copy", color = AppleTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = sessionState.moviesListState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding.calculateBottomPadding() + 28.dp)
                    ) {
                        // Pinned "Albums & Singles" folder RIGHT AT THE TOP of every Music Director!
                        if (selectedDirector != null && selectedLanguage == "All" && movieMiniFilter.isBlank()) {
                            item(key = "folder_non_film_albums") {
                                val dirName = selectedDirector!!.name
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(AppleRed.copy(alpha = 0.16f))
                                        .clickable { openDirectorAlbumsFolder(dirName) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AppleRed),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Album, null, tint = Color.White, modifier = Modifier.size(26.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Albums & Singles",
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "Independent & non-movie songs by $dirName",
                                            color = Color.White.copy(alpha = 0.78f),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.Rounded.ChevronRight, null, tint = Color.White)
                                }
                            }
                        }

                        val visibleMoviesLimit = sessionState.visibleMoviesLimitState.value
                        val shownMovies = filteredMovies.take(visibleMoviesLimit)
                        itemsIndexed(
                            shownMovies,
                            key = { idx, m -> "pm_${m.collectionId ?: 0}_${m.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")}_${m.year ?: 0}_$idx" }
                        ) { _, movie ->
                            // Use real Apple Music artwork URL instantly when available, else lazy-fetch poster!
                            var coverUrl by remember(movie.title, movie.year, movie.artworkUrl) { mutableStateOf(movie.artworkUrl) }
                            LaunchedEffect(movie.title, movie.year, selectedDirector?.name, movie.artworkUrl) {
                                if (coverUrl.isNullOrBlank()) {
                                    delay(140L)
                                    coverUrl = GlobalMusicClient.fetchMovieArtworkUrl(movie, directorHint = selectedDirector?.name)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val cid = movie.collectionId
                                        if (cid != null && cid > 0L) {
                                            openAlbumDetail(
                                                GlobalAlbum(
                                                    collectionId = cid,
                                                    name = movie.title,
                                                    artist = personHint ?: "",
                                                    year = movie.year,
                                                    genre = movie.language,
                                                    trackCount = 0,
                                                    artworkUrl = coverUrl ?: movie.artworkUrl
                                                )
                                            )
                                        } else {
                                            openMovieFromList(movie, personHint, initialArtUrl = coverUrl)
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AlbumArtwork(
                                    uri = coverUrl?.let { Uri.parse(it) },
                                    modifier = Modifier.size(54.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    iconSize = 22.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        movie.title,
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subMeta = listOfNotNull(
                                        movie.year?.toString(),
                                        movie.language.takeIf { it.isNotBlank() }
                                    ).joinToString(" · ")
                                    if (subMeta.isNotBlank()) {
                                        Text(
                                            subMeta,
                                            color = AppleTextSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary.copy(alpha = 0.7f))
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = AppleSeparator.copy(alpha = 0.4f),
                                modifier = Modifier.padding(start = 82.dp, end = 16.dp)
                            )
                        }
                        val hasMoreLocalMovies = filteredMovies.size > sessionState.visibleMoviesLimitState.value
                        if (isLoadingMoreMovies || hasMoreLocalMovies || (hasMoreRemoteMovies && movieMiniFilter.isBlank())) {
                            item(key = "load_more_movies") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (loadMoreMoviesError != null) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(22.dp))
                                                .background(Color(0xFF1F1F24))
                                                .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                                                .clickable {
                                                    loadMoreMoviesError = null
                                                    triggerLoadMoreMovies()
                                                }
                                                .padding(horizontal = 18.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Rounded.Refresh, null, tint = AppleRed, modifier = Modifier.size(16.dp))
                                            Text(
                                                "Tap to load more",
                                                color = Color.White,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(20.dp))
                                                .clickable { triggerLoadMoreMovies() }
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                color = AppleRed,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                "Loading more…",
                                                color = AppleTextSecondary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (filteredMovies.isNotEmpty()) {
                            item(key = "all_movies_loaded") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "All ${filteredMovies.size} loaded",
                                        color = AppleTextSecondary.copy(alpha = 0.65f),
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (isLoading && tracks.isEmpty() && albums.isEmpty() && matchedPeople.isEmpty() && matchedCloudSongs.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = AppleRed)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (loadStatusText.isNotBlank()) loadStatusText else "Searching Apple Music catalog…",
                            color = AppleTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else if (tracks.isEmpty() && albums.isEmpty() && matchedPeople.isEmpty() && matchedCloudSongs.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No results found. Try another movie, actor, album, song, or music director name.",
                        color = AppleTextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = sessionState.searchResultsListState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 24.dp)
                ) {
                    // Matching songs from YOUR Private Telegram Streaming Channel (Play + Add to Playlist without downloading!)
                    if (matchedCloudSongs.isNotEmpty() && query.isNotBlank()) {
                        item(key = "hdr_my_tg") {
                            Row(
                                modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.CloudQueue, null, tint = TelegramAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    "Your Cloud Library (${matchedCloudSongs.size})",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        itemsIndexed(matchedCloudSongs, key = { _, s -> "tg_m_${s.id}" }) { idx, cSong ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        stopPreview()
                                        onPlayCloudSongs(matchedCloudSongs, idx)
                                    }
                                    .padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AlbumArtwork(
                                    uri = cSong.albumArtUri,
                                    modifier = Modifier.size(48.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    iconSize = 20.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        cSong.title,
                                        color = Color.White,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${cSong.artist} · ${if (cSong.cloudProvider == "onedrive") "OneDrive" else "Telegram"} Stream",
                                        color = TelegramAccent,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onAddCloudSongToPlaylist(cSong) }) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        contentDescription = "Add to Playlist",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                IconButton(onClick = { onCloudSongMore(cSong) }) {
                                    Icon(
                                        Icons.Rounded.MoreVert,
                                        contentDescription = "More",
                                        tint = AppleTextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = AppleSeparator.copy(alpha = 0.45f),
                                modifier = Modifier.padding(start = 76.dp, end = 16.dp)
                            )
                        }
                        item(key = "sp_my_tg") { Spacer(Modifier.height(8.dp)) }
                    }
                    // Apple Music Artist / Actor / Music Director Playlist Cards at the VERY TOP of search results!
                    if (matchedPeople.isNotEmpty() && query.isNotBlank()) {
                        item(key = "hdr_people") {
                            Text(
                                "Artist Playlists",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 18.dp, top = 6.dp, bottom = 8.dp)
                            )
                        }
                        items(matchedPeople, key = { "person_${it.name}_${it.isActor}" }) { person ->
                            val pUri = remember(person.portraitUrl, person.portraitPath) {
                                person.portraitPath?.let { p ->
                                    val f = File(p)
                                    if (f.exists()) Uri.fromFile(f) else null
                                } ?: person.portraitUrl?.let { Uri.parse(it) }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 5.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(AppleCardElevated)
                                    .clickable {
                                        query = ""
                                        if (person.isActor) {
                                            selectedActor = person
                                        } else {
                                            selectedDirector = CuratedMusicDirector(person.name, selectedLanguage, person.portraitPath)
                                        }
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AlbumArtwork(
                                    uri = pUri,
                                    shape = CircleShape,
                                    modifier = Modifier.size(60.dp),
                                    iconSize = 24.dp
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        person.name,
                                        color = Color.White,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${person.roleLabel} · All albums & songs",
                                        color = AppleTextSecondary,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(AppleRed)
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("Open", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        item(key = "sp_people") { Spacer(Modifier.height(10.dp)) }
                    }
                    // Movies / Albums section FIRST with inline Language & Sort (A→Z, Z→A, New→Old, Old→New)!
                    if (albums.isNotEmpty() && query.isNotBlank()) {
                        val sortedSearchAlbums = when (movieSortOrder) {
                            MovieSortOrder.NEWEST -> albums.sortedWith(compareByDescending<GlobalAlbum> { it.year ?: 0 }.thenBy { it.name.lowercase() })
                            MovieSortOrder.OLDEST -> albums.sortedWith(compareBy<GlobalAlbum> { it.year ?: 9999 }.thenBy { it.name.lowercase() })
                            MovieSortOrder.A_TO_Z -> albums.sortedBy { it.name.lowercase() }
                            MovieSortOrder.Z_TO_A -> albums.sortedByDescending { it.name.lowercase() }
                        }
                        item(key = "hdr_albums") {
                            var albSortOpen by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Movies & Albums (${sortedSearchAlbums.size})",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Box {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AppleCard)
                                            .clickable { albSortOpen = true }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.SwapVert, null, tint = AppleRed, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            when (movieSortOrder) {
                                                MovieSortOrder.NEWEST -> "New→Old"
                                                MovieSortOrder.OLDEST -> "Old→New"
                                                MovieSortOrder.A_TO_Z -> "A→Z"
                                                MovieSortOrder.Z_TO_A -> "Z→A"
                                            },
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = albSortOpen,
                                        onDismissRequest = { albSortOpen = false },
                                        containerColor = AppleCardElevated
                                    ) {
                                        MovieSortOrder.entries.forEach { order ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        order.label,
                                                        color = if (order == movieSortOrder) AppleRed else Color.White,
                                                        fontWeight = if (order == movieSortOrder) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                },
                                                onClick = {
                                                    movieSortOrder = order
                                                    albSortOpen = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "row_albums") {
                            var visibleAlbumLimit by remember(query, selectedLanguage, movieSortOrder) { mutableStateOf(10) }
                            val albumRowState = androidx.compose.foundation.lazy.rememberLazyListState()
                            LaunchedEffect(sortedSearchAlbums.size) {
                                snapshotFlow {
                                    val info = albumRowState.layoutInfo
                                    val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                                    val total = info.totalItemsCount
                                    val scrolled = albumRowState.firstVisibleItemIndex > 0 || albumRowState.isScrollInProgress
                                    Triple(last, total, scrolled)
                                }
                                    .distinctUntilChanged()
                                    .collect { (last, total, scrolled) ->
                                        if (scrolled && total > 0 && last >= total - 2 && visibleAlbumLimit < sortedSearchAlbums.size) {
                                            visibleAlbumLimit = (visibleAlbumLimit + 10).coerceAtMost(sortedSearchAlbums.size)
                                        }
                                    }
                            }
                            val shownAlbums = sortedSearchAlbums.take(visibleAlbumLimit)
                            LazyRow(
                                state = albumRowState,
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(shownAlbums, key = { "ga_${it.collectionId}" }) { alb ->
                                    Column(
                                        modifier = Modifier
                                            .width(138.dp)
                                            .clickable { openAlbumDetail(alb) }
                                    ) {
                                        AlbumArtwork(
                                            uri = alb.artworkUrl?.let { Uri.parse(it) },
                                            modifier = Modifier.size(138.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            iconSize = 32.dp
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            alb.name,
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            buildString {
                                                append(alb.artist)
                                                alb.year?.let { append(" · $it") }
                                            },
                                            color = AppleTextSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                    }

                    if (tracks.isNotEmpty()) {
                        item(key = "hdr_songs") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (query.isNotBlank()) "Songs" else "All Songs",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        val visibleTracksLimit = sessionState.visibleTracksLimitState.value
                        val shownTracks = tracks.take(visibleTracksLimit)
                        items(shownTracks, key = { "gt_${it.trackId}" }) { track ->
                            val isTrackLoading = loadingPreviewTrackId == track.trackId
                            val isActive = loadedPreviewTrackId == track.trackId && isPreviewPlaying && !isTrackLoading
                            val isSelected = isTrackLoading || isActive
                            val matchedCloudSong = findCloudMatch(track)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isSelected) AppleRed.copy(alpha = 0.08f) else Color.Transparent)
                                    .combinedClickable(
                                        onClick = { openTrackDetail(track) },
                                        onLongClick = {
                                            if (canInsertToChannel) insertActionTrack = track
                                        }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    AlbumArtwork(
                                        uri = track.artworkUrl?.let { Uri.parse(it) },
                                        modifier = Modifier.size(54.dp),
                                        shape = RoundedCornerShape(9.dp),
                                        iconSize = 20.dp
                                    )
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(Color.Black.copy(alpha = 0.52f))
                                                .border(1.dp, AppleRed.copy(alpha = 0.65f), RoundedCornerShape(9.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isTrackLoading) {
                                                CircularProgressIndicator(
                                                    color = AppleRed,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            } else {
                                                Icon(Icons.Rounded.GraphicEq, null, tint = AppleRed, modifier = Modifier.size(22.dp))
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f).clipToBounds()) {
                                    Text(
                                        track.title,
                                        color = if (isSelected) AppleRed else Color.White,
                                        fontSize = 15.5.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        buildString {
                                            append(track.artist)
                                            if (track.album.isNotBlank()) append(" · ${track.album}")
                                            track.year?.let { append(" ($it)") }
                                        },
                                        color = AppleTextSecondary,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                val isOneDriveMatch = matchedCloudSong?.cloudProvider == "onedrive"
                                val hasInCloud = matchedCloudSong != null
                                // Apple Music multi-shade red gradient Play button when song is already in your cloud!
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (hasInCloud) {
                                                Modifier
                                                    .background(ApplePlayRedGradient)
                                                    .border(0.7.dp, Color(0xFFFF8CA2).copy(alpha = 0.55f), CircleShape)
                                            } else {
                                                Modifier
                                                    .background(if (isSelected) AppleRed.copy(alpha = 0.24f) else Color(0xFF1A1A1F))
                                                    .border(
                                                        width = if (isSelected) 1.dp else 0.6.dp,
                                                        color = if (isSelected) AppleRed.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.14f),
                                                        shape = CircleShape
                                                    )
                                            }
                                        )
                                        .clickable {
                                            if (matchedCloudSong != null) {
                                                stopPreview()
                                                onPlayCloudSongs(listOf(matchedCloudSong), 0)
                                            } else {
                                                togglePreview(track)
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isTrackLoading) {
                                        CircularProgressIndicator(
                                            color = if (hasInCloud) Color.White else AppleRed,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Icon(
                                            if (isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            if (isActive) "Pause" else if (hasInCloud) "Play from cloud" else if (telegramRealAudioMode) "Play via Telegram" else "Play preview",
                                            tint = if (isActive && !hasInCloud) AppleRed else Color.White,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                // Fixed-width trailing slot guarantees razor-straight vertical alignment of all Play circles!
                                Box(
                                    modifier = Modifier.width(78.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        matchedCloudSong != null && !canUseTelegramInDiscover -> {
                                            CompactSavePill(
                                                isOneDrive = isOneDriveMatch,
                                                onClick = { onDownloadCloudSong(matchedCloudSong) }
                                            )
                                        }
                                        canUseTelegramInDiscover -> {
                                            CompactGetPill(onClick = { onPlayTrackViaTelegram(track) })
                                        }
                                        else -> {
                                            val reqKey = com.applemusicoffline.app.data.FirebaseCatalogStore.buildRequestKey(track)
                                            CompactRequestPill(
                                                isRequested = reqKey in myRequestedTrackKeys,
                                                onClick = { onRequestSong(track) }
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = AppleSeparator.copy(alpha = 0.45f),
                                modifier = Modifier.padding(start = 82.dp, end = 16.dp)
                            )
                        }
                        val hasMoreLocalTracks = tracks.size > sessionState.visibleTracksLimitState.value
                        if (isLoadingMoreTracks || hasMoreLocalTracks || hasMoreRemoteTracks) {
                            item(key = "load_more_tracks") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(AppleCard)
                                            .clickable {
                                                loadMoreTracksError = null
                                                triggerLoadMoreTracks()
                                            }
                                            .padding(horizontal = 18.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        when {
                                            isLoadingMoreTracks -> {
                                                CircularProgressIndicator(
                                                    color = AppleRed,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text("Loading more songs…", color = AppleTextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                            }
                                            loadMoreTracksError != null -> {
                                                Icon(Icons.Rounded.Refresh, null, tint = AppleRed, modifier = Modifier.size(16.dp))
                                                Text("Tap to retry loading songs", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            else -> {
                                                Text("Load more songs", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Smooth Full-Screen Track / Movie Album Detail Overlay (fast crisp fade for instant Back!)
        AnimatedVisibility(
            visible = activeDetailTrack != null || activeDetailAlbum != null,
            enter = fadeIn(animationSpec = androidx.compose.animation.core.tween(130)),
            exit = fadeOut(animationSpec = androidx.compose.animation.core.tween(90))
        ) {
            val detailTrack = activeDetailTrack
            val detailAlbum = activeDetailAlbum
            val heroTitle = detailTrack?.title ?: detailAlbum?.name.orEmpty()
            val heroSubtitle = detailTrack?.artist ?: detailAlbum?.artist.orEmpty()
            val heroMeta = buildString {
                if (detailTrack != null) {
                    if (detailTrack.album.isNotBlank()) append(detailTrack.album)
                    detailTrack.year?.let { append(" · $it") }
                    if (detailTrack.genre.isNotBlank()) append(" · ${detailTrack.genre}")
                } else if (detailAlbum != null) {
                    detailAlbum.year?.let { append("$it") }
                    if (detailAlbum.genre.isNotBlank()) append(" · ${detailAlbum.genre}")
                    if (detailAlbum.trackCount > 0) append(" · ${detailAlbum.trackCount} songs")
                }
            }
            val heroArtUrl = detailTrack?.artworkUrl ?: detailAlbum?.artworkUrl
            val heroDurMs = detailTrack?.durationMs ?: 0L
            val activePreviewId = if (isPreviewPlaying) loadedPreviewTrackId else null
            val heroPlaying = detailTrack != null && activePreviewId == detailTrack.trackId

            GlobalDetailFullOverlay(
                title = heroTitle,
                subtitle = heroSubtitle,
                meta = heroMeta,
                durationMs = heroDurMs,
                artworkUrl = heroArtUrl,
                albumLabel = detailTrack?.album?.ifBlank { "this album" } ?: detailAlbum?.name.orEmpty(),
                primaryTrack = detailTrack ?: activeAlbumTracks.firstOrNull(),
                isHeroPlaying = heroPlaying,
                albumTracks = activeAlbumTracks,
                isLoadingAlbumTracks = isLoadingAlbumTracks,
                listState = sessionState.detailListState,
                playingPreviewTrackId = activePreviewId,
                loadingPreviewTrackId = loadingPreviewTrackId,
                telegramRealAudioMode = effectiveTgMode,
                allowCloudWrite = canUseTelegramInDiscover,
                myRequestedTrackKeys = myRequestedTrackKeys,
                findTelegramCloudMatch = findCloudMatch,
                bottomPadding = bottomPadding,
                onReload = { reloadActiveDetail() },
                onToggleRealAudioMode = { enableTg ->
                    if (enableTg) stopPreview()
                    onToggleRealAudioMode(enableTg)
                },
                onToggleHeroPreview = {
                    val target = detailTrack ?: activeAlbumTracks.firstOrNull()
                    if (target != null) {
                        val cloud = findCloudMatch(target)
                        if (cloud != null) {
                            stopPreview()
                            onPlayCloudSongs(listOf(cloud), 0)
                        } else {
                            togglePreview(target)
                        }
                    }
                },
                onToggleTrackPreview = { sub -> togglePreview(sub) },
                onPlayCloudSong = { tgSong ->
                    stopPreview()
                    onPlayCloudSongs(listOf(tgSong), 0)
                },
                onDownloadCloudSong = onDownloadCloudSong,
                onCopy = {
                    val rawAlbum = detailAlbum?.name?.takeIf { it.isNotBlank() }
                        ?: detailTrack?.album?.takeIf { it.isNotBlank() }
                        ?: heroTitle
                    val albumOnly = com.applemusicoffline.app.data.SmartMetadataScanner
                        .cleanMovieName(rawAlbum)
                        .ifBlank { rawAlbum.trim() }
                    GlobalMusicClient.copyToClipboard(context, "Album Name", albumOnly)
                    Toast.makeText(context, "Copied: $albumOnly", Toast.LENGTH_SHORT).show()
                },
                onSendToTelegram = { t ->
                    if (!canUseTelegramInDiscover) onRequestSong(t)
                    else onPlayTrackViaTelegram(t)
                },
                onOpenTelegramBuilder = { t ->
                    if (!canUseTelegramInDiscover) onRequestSong(t)
                    else onPlayTrackViaTelegram(t)
                },
                onLongPressTrack = { t ->
                    if (canInsertToChannel) insertActionTrack = t
                },
                onDismiss = {
                    clearSearchFocus()
                    activeDetailTrack = null
                    activeDetailAlbum = null
                    activeDetailMovieRef = null
                    activeAlbumTracks = emptyList()
                    isLoadingAlbumTracks = false
                }
            )
        }

        // Requests Overlay: Private owner sees ALL requests; Public friend sees ONLY his own requests!
        AnimatedVisibility(
            visible = showRequestsSheet && (isPrivateAccount || hasFirebaseConfigured),
            enter = fadeIn(animationSpec = androidx.compose.animation.core.tween(130)),
            exit = fadeOut(animationSpec = androidx.compose.animation.core.tween(90))
        ) {
            SongRequestsOverlay(
                requests = displayedRequests,
                isOwnerView = isPrivateAccount,
                isLoading = isLoadingRequests,
                playingPreviewTrackId = if (isPreviewPlaying) loadedPreviewTrackId else null,
                loadingPreviewTrackId = loadingPreviewTrackId,
                showModeToggle = false,
                telegramRealAudioMode = effectiveTgMode,
                findCloudMatch = findCloudMatch,
                bottomPadding = bottomPadding,
                onToggleRealAudioMode = { enableTg ->
                    if (enableTg) stopPreview()
                    onToggleRealAudioMode(enableTg)
                },
                onRefresh = onRefreshRequests,
                onClearAll = onClearAllRequests,
                onPlay = { t ->
                    val cloud = findCloudMatch(t)
                    if (cloud != null) {
                        stopPreview()
                        onPlayCloudSongs(listOf(cloud), 0)
                    } else {
                        togglePreview(t)
                    }
                },
                onGet = { t -> onPlayTrackViaTelegram(t) },
                onDownloadCloudSong = onDownloadCloudSong,
                onCheckAvailability = onCheckRequestAvailability,
                onRemove = onRemoveRequest,
                onDismiss = onCloseRequests
            )
        }
    }

    // Send to Telegram Builder Sheet
    telegramSendTrack?.let { track ->
        TelegramSendBuilderSheet(
            track = track,
            config = telegramConfig,
            geminiApiKey = geminiApiKey,
            selectedGeminiModel = selectedGeminiModel,
            onOpenSettings = { showTelegramSettings = true },
            onRescanDevice = onRescanDevice,
            onDismiss = { telegramSendTrack = null }
        )
    }

    if (showTelegramSettings) {
        TelegramBotSettingsDialog(
            config = telegramConfig,
            onSave = {
                onSaveTelegramConfig(it)
                showTelegramSettings = false
            },
            onDismiss = { showTelegramSettings = false }
        )
    }

    // Long-press "Insert" action sheet for Owner / Read-Write users
    insertActionTrack?.let { target ->
        val existingMatch = findCloudMatch(target)
        InsertDiscoverActionSheet(
            track = target,
            existingCloudSong = existingMatch,
            onPickFromRecentlyAdded = {
                insertPickerTrack = target
                insertActionTrack = null
            },
            onBrowseFolder = {
                insertPickerTrack = target
                insertActionTrack = null
                runCatching { folderAudioPicker.launch(arrayOf("audio/*")) }
            },
            onLinkFromTelegram = {
                linkTelegramPickerTrack = target
                insertActionTrack = null
            },
            onDismiss = { insertActionTrack = null }
        )
    }

    // Searchable picker to link an ALREADY-UPLOADED Telegram channel song to this Discover track!
    linkTelegramPickerTrack?.let { target ->
        val tgSongsOnly = remember(cloudSongs) {
            cloudSongs.filter { it.isCloudStream && it.cloudProvider != "onedrive" }
                .sortedBy { it.title.lowercase() }
        }
        TelegramLinkPickerSheet(
            targetTrack = target,
            telegramSongs = tgSongsOnly,
            onSelectSong = { chosenTg ->
                onLinkCloudSongForTrack(target, chosenTg)
                linkTelegramPickerTrack = null
            },
            onDismiss = { linkTelegramPickerTrack = null }
        )
    }

    // Recently Added local song picker (also offers Browse Folder / Files!)
    insertPickerTrack?.let { target ->
        val recentLocalSongs = remember(localSongs) {
            localSongs.filter { !it.isCloudStream }.sortedByDescending { it.dateAddedSec }
        }
        RecentlyAddedInsertPickerSheet(
            targetTrack = target,
            recentSongs = recentLocalSongs,
            onSelectSong = { localSong ->
                onInsertLocalSongForTrack(target, localSong)
                insertPickerTrack = null
            },
            onBrowseFolder = {
                runCatching { folderAudioPicker.launch(arrayOf("audio/*")) }
            },
            onDismiss = { insertPickerTrack = null }
        )
    }
}

/**
 * Clean, Apple-style compact pill replacing the old harsh blue triangle arrow!
 */
@Composable
private fun CompactGetPill(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .width(78.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowDownward,
            contentDescription = "Get song",
            tint = Color.White,
            modifier = Modifier.size(13.5.dp)
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = "Get",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactSavePill(isOneDrive: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .width(78.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowDownward,
            contentDescription = if (isOneDrive) "Download from OneDrive" else "Download to local",
            tint = Color.White,
            modifier = Modifier.size(13.5.dp)
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = "Save",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactRequestPill(isRequested: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .width(78.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(if (isRequested) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isRequested) Icons.Rounded.Close else Icons.Rounded.Add,
            contentDescription = if (isRequested) "Cancel request" else "Request song",
            tint = if (isRequested) Color(0xFFD1D1D6) else AppleRed,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(2.5.dp))
        Text(
            text = if (isRequested) "Cancel" else "Request",
            color = if (isRequested) Color(0xFFD1D1D6) else Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

private data class PendingRequestRemoval(
    val entry: com.applemusicoffline.app.data.SongRequestEntry,
    val token: Long
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun SongRequestsOverlay(
    requests: List<com.applemusicoffline.app.data.SongRequestEntry>,
    isOwnerView: Boolean = true,
    isLoading: Boolean,
    playingPreviewTrackId: Long?,
    loadingPreviewTrackId: Long? = null,
    showModeToggle: Boolean = false,
    telegramRealAudioMode: Boolean = false,
    findCloudMatch: (GlobalTrack) -> Song? = { null },
    bottomPadding: PaddingValues,
    onToggleRealAudioMode: (Boolean) -> Unit = {},
    onRefresh: () -> Unit,
    onClearAll: () -> Unit,
    onPlay: (GlobalTrack) -> Unit,
    onGet: (GlobalTrack) -> Unit,
    onDownloadCloudSong: (Song) -> Unit = {},
    onCheckAvailability: (com.applemusicoffline.app.data.SongRequestEntry) -> Unit = {},
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pendingRemoval by remember { mutableStateOf<PendingRequestRemoval?>(null) }
    var longPressEntry by remember { mutableStateOf<com.applemusicoffline.app.data.SongRequestEntry?>(null) }
    var selectedUsernameFilter by remember { mutableStateOf("All") }
    val undoProgress = remember { Animatable(1f) }
    val latestOnRemove by rememberUpdatedState(onRemove)
    val latestPending by rememberUpdatedState(pendingRemoval)

    val unremovedRequests = remember(requests, pendingRemoval) {
        val pendingKey = pendingRemoval?.entry?.key
        if (pendingKey == null) requests else requests.filterNot { it.key == pendingKey }
    }
    val usernameCounts = remember(unremovedRequests) {
        unremovedRequests
            .groupingBy { it.requestedBy.trim().ifBlank { "Friend" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
    }
    LaunchedEffect(usernameCounts) {
        if (selectedUsernameFilter != "All" && usernameCounts.none { it.key.equals(selectedUsernameFilter, ignoreCase = true) }) {
            selectedUsernameFilter = "All"
        }
    }
    val visibleRequests = remember(unremovedRequests, selectedUsernameFilter) {
        if (selectedUsernameFilter == "All") unremovedRequests
        else unremovedRequests.filter { it.requestedBy.trim().ifBlank { "Friend" }.equals(selectedUsernameFilter, ignoreCase = true) }
    }

    // 5-second countdown before permanently removing from Firebase
    LaunchedEffect(pendingRemoval?.token) {
        val active = pendingRemoval ?: return@LaunchedEffect
        undoProgress.snapTo(1f)
        undoProgress.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 5000, easing = LinearEasing)
        )
        if (pendingRemoval?.token == active.token) {
            pendingRemoval = null
            latestOnRemove(active.entry.key)
        }
    }

    // Flush any pending removal if the overlay is closed before the 5s timer finishes
    DisposableEffect(Unit) {
        onDispose {
            latestPending?.let { latestOnRemove(it.entry.key) }
        }
    }

    fun queueSwipeRemoval(entry: com.applemusicoffline.app.data.SongRequestEntry) {
        // Commit previous pending deletion immediately so only 1 undo bar is active
        pendingRemoval?.let { prev ->
            if (prev.entry.key != entry.key) {
                latestOnRemove(prev.entry.key)
            }
        }
        pendingRemoval = PendingRequestRemoval(entry = entry, token = System.nanoTime())
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {}
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isOwnerView) "Song Requests" else "My Requests",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        when {
                            unremovedRequests.isEmpty() -> "No pending requests"
                            selectedUsernameFilter != "All" -> "${visibleRequests.size} of ${unremovedRequests.size} from $selectedUsernameFilter"
                            else -> "${unremovedRequests.size} requested"
                        },
                        color = AppleTextSecondary,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = onRefresh, enabled = !isLoading) {
                    if (isLoading) {
                        CircularProgressIndicator(color = AppleRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, "Refresh requests", tint = Color.White)
                    }
                }
                if (isOwnerView && unremovedRequests.isNotEmpty()) {
                    TextButton(onClick = {
                        pendingRemoval = null
                        onClearAll()
                    }) {
                        Text("Clear All", color = AppleRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Filter by username (Owner view)
            if (isOwnerView && usernameCounts.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "user_all") {
                        val active = selectedUsernameFilter == "All"
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) AppleRed else Color(0xFF1F1F25))
                                .border(0.6.dp, if (active) Color.Transparent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                                .clickable { selectedUsernameFilter = "All" }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                "All (${unremovedRequests.size})",
                                color = if (active) Color.White else AppleTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                    items(usernameCounts, key = { "u_${it.key.lowercase()}" }) { (userName, cnt) ->
                        val active = selectedUsernameFilter.equals(userName, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) AppleRed else Color(0xFF1F1F25))
                                .border(0.6.dp, if (active) Color.Transparent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                                .clickable { selectedUsernameFilter = if (active) "All" else userName }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                "$userName ($cnt)",
                                color = if (active) Color.White else AppleTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (showModeToggle) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "Play Button Mode",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (telegramRealAudioMode) "Full audio via Telegram bot" else "30s preview demo audio",
                            color = AppleTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF232329))
                            .border(0.6.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                            .padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (!telegramRealAudioMode) AppleRed else Color.Transparent)
                                .clickable { onToggleRealAudioMode(false) }
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Demo",
                                color = if (!telegramRealAudioMode) Color.White else AppleTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (!telegramRealAudioMode) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (telegramRealAudioMode) TelegramAccent else Color.Transparent)
                                .clickable { onToggleRealAudioMode(true) }
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Telegram",
                                color = if (telegramRealAudioMode) Color.White else AppleTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (telegramRealAudioMode) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = AppleSeparator.copy(alpha = 0.45f))

            if (visibleRequests.isEmpty() && !isLoading) {
                Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (isOwnerView) "Requests from Read-Only friends will appear here automatically."
                        else "Songs you request from Discover will appear here.",
                        color = AppleTextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 88.dp)
                ) {
                    item(key = "swipe_hint") {
                        Text(
                            if (isOwnerView) "Swipe to remove · Long-press to check cloud or clear"
                            else "Swipe left or right to cancel your request",
                            color = AppleTextSecondary.copy(alpha = 0.72f),
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                        )
                    }
                    items(visibleRequests, key = { it.key }) { entry ->
                        val track = entry.track
                        val isReqLoading = loadingPreviewTrackId == track.trackId
                        val isActive = playingPreviewTrackId == track.trackId && !isReqLoading
                        val isSelected = isReqLoading || isActive
                        val cloudMatch = findCloudMatch(track)
                        val dismissState = rememberSwipeToDismissBoxState()
                        LaunchedEffect(dismissState.currentValue) {
                            if (dismissState.currentValue == SwipeToDismissBoxValue.StartToEnd ||
                                dismissState.currentValue == SwipeToDismissBoxValue.EndToStart
                            ) {
                                queueSwipeRemoval(entry)
                            }
                        }
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = true,
                            enableDismissFromEndToStart = true,
                            backgroundContent = {
                                val alignment = if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                                    Alignment.CenterStart
                                } else {
                                    Alignment.CenterEnd
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(AppleRed.copy(alpha = 0.90f))
                                        .padding(horizontal = 24.dp),
                                    contentAlignment = alignment
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Remove request",
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Text(
                                            "Remove",
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().background(Color.Black)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = {},
                                            onLongClick = { if (isOwnerView) longPressEntry = entry }
                                        )
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AlbumArtwork(
                                        uri = track.artworkUrl?.let { Uri.parse(it) },
                                        modifier = Modifier.size(54.dp),
                                        shape = RoundedCornerShape(9.dp),
                                        iconSize = 20.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f).clipToBounds()) {
                                        Text(
                                            track.title,
                                            color = if (isSelected) AppleRed else Color.White,
                                            fontSize = 15.5.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            buildString {
                                                append(track.artist)
                                                if (track.album.isNotBlank()) append(" · ${track.album}")
                                                track.year?.let { append(" ($it)") }
                                            },
                                            color = AppleTextSecondary,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                "Requested by ${entry.requestedBy}",
                                                color = AppleTextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (cloudMatch != null) {
                                                val isOd = cloudMatch.cloudProvider == "onedrive"
                                                val badgeColor = if (isOd) Color(0xFF64D2FF) else TelegramAccent
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(badgeColor.copy(alpha = 0.18f))
                                                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                                ) {
                                                    Text(
                                                        if (isOd) "In OneDrive" else "In Telegram",
                                                        color = badgeColor,
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    // Black circular Play button matching Discovery Songs / playlist style!
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) AppleRed.copy(alpha = 0.24f) else Color(0xFF1A1A1F))
                                            .border(
                                                width = if (isSelected) 1.dp else 0.6.dp,
                                                color = if (isSelected) AppleRed.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.14f),
                                                shape = CircleShape
                                            )
                                            .clickable { onPlay(track) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isReqLoading) {
                                            CircularProgressIndicator(
                                                color = AppleRed,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else {
                                            Icon(
                                                if (isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                if (cloudMatch != null) "Play from cloud" else if (telegramRealAudioMode) "Play via Telegram" else "Play demo",
                                                tint = if (isActive) AppleRed else Color.White,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Box(modifier = Modifier.width(78.dp), contentAlignment = Alignment.Center) {
                                        when {
                                            isOwnerView -> CompactGetPill(onClick = { onGet(track) })
                                            cloudMatch != null -> CompactSavePill(
                                                isOneDrive = cloudMatch.cloudProvider == "onedrive",
                                                onClick = { onDownloadCloudSong(cloudMatch) }
                                            )
                                            else -> CompactRequestPill(
                                                isRequested = true,
                                                onClick = { queueSwipeRemoval(entry) }
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = AppleSeparator.copy(alpha = 0.45f),
                                    modifier = Modifier.padding(start = 82.dp, end = 16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom 5-second Undo Toast Bar with live shrinking progress indicator
        AnimatedVisibility(
            visible = pendingRemoval != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 14.dp
                )
        ) {
            val active = pendingRemoval
            if (active != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(14.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1E1E24))
                        .border(0.7.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = AppleRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f).clipToBounds()) {
                            Text(
                                "Removed \"${active.entry.track.title}\"",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "Tap Undo within 5s to keep",
                                color = AppleTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { pendingRemoval = null }) {
                            Text(
                                "UNDO",
                                color = TelegramAccent,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { undoProgress.value },
                        modifier = Modifier.fillMaxWidth().height(3.5.dp),
                        color = TelegramAccent,
                        trackColor = Color.White.copy(alpha = 0.10f)
                    )
                }
            }
        }

        // Long-press action dialog: Check Telegram/OneDrive OR Clear Manually!
        longPressEntry?.let { sel ->
            AlertDialog(
                onDismissRequest = { longPressEntry = null },
                containerColor = Color(0xFF1C1C22),
                title = {
                    Text(
                        sel.track.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            buildString {
                                append(sel.track.artist)
                                if (sel.track.album.isNotBlank()) append(" · ${sel.track.album}")
                            },
                            color = AppleTextSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0A84FF).copy(alpha = 0.20f))
                                .clickable {
                                    longPressEntry = null
                                    onCheckAvailability(sel)
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Check Telegram & OneDrive",
                                color = Color(0xFF64D2FF),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppleRed.copy(alpha = 0.20f))
                                .clickable {
                                    longPressEntry = null
                                    onRemove(sel.key)
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Clear Manually",
                                color = AppleRed,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { longPressEntry = null }) {
                        Text("Cancel", color = Color.White)
                    }
                }
            )
        }
    }
}

/**
 * Full-height smooth LazyColumn overlay for Track / Movie Album details.
 * Eliminates the ModalBottomSheet + verticalScroll rubber-band shaking completely!
 */
@Composable
private fun GlobalDetailFullOverlay(
    title: String,
    subtitle: String,
    meta: String,
    durationMs: Long,
    artworkUrl: String?,
    albumLabel: String,
    primaryTrack: GlobalTrack?,
    isHeroPlaying: Boolean,
    albumTracks: List<GlobalTrack>,
    isLoadingAlbumTracks: Boolean,
    listState: LazyListState = rememberLazyListState(),
    playingPreviewTrackId: Long?,
    loadingPreviewTrackId: Long? = null,
    telegramRealAudioMode: Boolean,
    allowCloudWrite: Boolean = true,
    myRequestedTrackKeys: Set<String> = emptySet(),
    findTelegramCloudMatch: (GlobalTrack) -> Song? = { null },
    bottomPadding: PaddingValues,
    onReload: () -> Unit = {},
    onToggleRealAudioMode: (Boolean) -> Unit,
    onToggleHeroPreview: () -> Unit,
    onToggleTrackPreview: (GlobalTrack) -> Unit,
    onPlayCloudSong: (Song) -> Unit = {},
    onDownloadCloudSong: (Song) -> Unit = {},
    onCopy: () -> Unit,
    onSendToTelegram: (GlobalTrack) -> Unit,
    onOpenTelegramBuilder: (GlobalTrack) -> Unit = onSendToTelegram,
    onLongPressTrack: (GlobalTrack) -> Unit = {},
    onDismiss: () -> Unit
) {
    val artUri = remember(artworkUrl) { artworkUrl?.let { Uri.parse(it) } }
    val dominant = rememberDominantColors(artworkUri = artUri, defaultTop = Color(0xFF282830), defaultBottom = Color(0xFF0A0A0C))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0C))
            .background(
                Brush.verticalGradient(
                    0.0f to dominant.top.copy(alpha = 0.88f),
                    0.46f to dominant.top.copy(alpha = 0.36f),
                    0.78f to Color(0xFF0F0F12),
                    1.0f to Color(0xFF0A0A0C)
                )
            )
            .pointerInput(Unit) {}
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Apple Music–style translucent circular header buttons: Back (left) | Copy + Refresh (right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(21.dp))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.28f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable(onClick = onCopy),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.ContentCopy, "Copy album name", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.28f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable(enabled = !isLoadingAlbumTracks, onClick = onReload),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoadingAlbumTracks) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(17.dp))
                        } else {
                            Icon(Icons.Rounded.Refresh, "Reload songs", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            // Single rock-solid LazyColumn — Apple Music centered hero artwork layout!
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 4.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 36.dp
                )
            ) {
                item(key = "hero") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AlbumArtwork(
                            uri = artUri,
                            modifier = Modifier
                                .size(228.dp)
                                .shadow(24.dp, RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            iconSize = 56.dp
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            title,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            subtitle,
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        val infoLine = listOfNotNull(
                            meta.takeIf { it.isNotBlank() },
                            if (durationMs > 0L) formatMillis(durationMs) else null
                        ).joinToString(" · ")
                        if (infoLine.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                infoLine,
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 12.5.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 0.6.dp)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (albumTracks.isNotEmpty()) "${albumTracks.size} ${if (albumTracks.size == 1) "Song" else "Songs"}" else "Songs",
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // Sleek inline Demo ↔ Telegram toggle pill (Owner only — hidden for Read-Only!)
                        if (false && allowCloudWrite) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF232329))
                                    .border(0.6.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                    .padding(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (!telegramRealAudioMode) AppleRed else Color.Transparent)
                                        .clickable { onToggleRealAudioMode(false) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "Demo",
                                        color = if (!telegramRealAudioMode) Color.White else AppleTextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (!telegramRealAudioMode) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (telegramRealAudioMode) TelegramAccent else Color.Transparent)
                                        .clickable { onToggleRealAudioMode(true) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "Telegram",
                                        color = if (telegramRealAudioMode) Color.White else AppleTextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (telegramRealAudioMode) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (isLoadingAlbumTracks) {
                    item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AppleRed, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                        }
                    }
                } else if (albumTracks.isEmpty()) {
                    item(key = "empty_album_tracks") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Album, null, tint = AppleTextSecondary.copy(alpha = 0.7f), modifier = Modifier.size(34.dp))
                            Text(
                                "No playable demo songs found",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "Tap Reload to retry fetching from Apple Music.",
                                color = AppleTextSecondary,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable(onClick = onReload)
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Text("Reload Songs", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    itemsIndexed(albumTracks, key = { idx, sub -> "sub_${sub.trackId}_$idx" }) { idx, sub ->
                        val isSubLoading = loadingPreviewTrackId == sub.trackId
                        val isSubPlaying = playingPreviewTrackId == sub.trackId && !isSubLoading
                        val isSubSelected = isSubLoading || isSubPlaying
                        val matchedSubTg = findTelegramCloudMatch(sub)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSubSelected) AppleRed.copy(alpha = 0.14f) else Color.Transparent)
                                .combinedClickable(
                                    onClick = {
                                        if (matchedSubTg != null) onPlayCloudSong(matchedSubTg)
                                        else onToggleTrackPreview(sub)
                                    },
                                    onLongClick = { onLongPressTrack(sub) }
                                )
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                                when {
                                    isSubLoading -> CircularProgressIndicator(
                                        color = AppleRed,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    isSubPlaying -> Icon(Icons.Rounded.GraphicEq, null, tint = AppleRed, modifier = Modifier.size(18.dp))
                                    else -> Text("${idx + 1}", color = AppleTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f).clipToBounds()) {
                                Text(
                                    sub.title,
                                    color = if (isSubSelected) AppleRed else Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = if (isSubSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    buildString {
                                        append(sub.artist)
                                        if (sub.durationMs > 0L) append(" · ${formatMillis(sub.durationMs)}")
                                    },
                                    color = AppleTextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            val isSubOneDrive = matchedSubTg?.cloudProvider == "onedrive"
                            val subHasInCloud = matchedSubTg != null
                            // Apple Music multi-shade red gradient Play button when song is already in your cloud!
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (subHasInCloud) {
                                            Modifier
                                                .background(ApplePlayRedGradient)
                                                .border(0.7.dp, Color(0xFFFF8CA2).copy(alpha = 0.55f), CircleShape)
                                        } else {
                                            Modifier
                                                .background(if (isSubSelected) AppleRed.copy(alpha = 0.24f) else Color(0xFF1A1A1F))
                                                .border(
                                                    width = if (isSubSelected) 1.dp else 0.6.dp,
                                                    color = if (isSubSelected) AppleRed.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.14f),
                                                    shape = CircleShape
                                                )
                                        }
                                    )
                                    .clickable {
                                        if (matchedSubTg != null) onPlayCloudSong(matchedSubTg)
                                        else onToggleTrackPreview(sub)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSubLoading) {
                                    CircularProgressIndicator(
                                        color = if (subHasInCloud) Color.White else AppleRed,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        if (isSubPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        if (isSubPlaying) "Pause" else if (subHasInCloud) "Play from cloud" else if (telegramRealAudioMode) "Play via Telegram" else "Play preview",
                                        tint = if (isSubPlaying && !subHasInCloud) AppleRed else Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Box(modifier = Modifier.width(78.dp), contentAlignment = Alignment.Center) {
                                when {
                                    matchedSubTg != null && !allowCloudWrite -> {
                                        CompactSavePill(
                                            isOneDrive = isSubOneDrive,
                                            onClick = { onDownloadCloudSong(matchedSubTg) }
                                        )
                                    }
                                    allowCloudWrite -> {
                                        CompactGetPill(onClick = { onSendToTelegram(sub) })
                                    }
                                    else -> {
                                        val subReqKey = com.applemusicoffline.app.data.FirebaseCatalogStore.buildRequestKey(sub)
                                        CompactRequestPill(
                                            isRequested = subReqKey in myRequestedTrackKeys,
                                            onClick = { onSendToTelegram(sub) }
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = AppleSeparator.copy(alpha = 0.35f),
                            modifier = Modifier.padding(start = 40.dp, end = 6.dp)
                        )
                    }
                }
                item(key = "bottom_pad") { Spacer(Modifier.height(28.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TelegramSendBuilderSheet(
    track: GlobalTrack,
    config: TelegramBotConfig,
    geminiApiKey: String = "",
    selectedGeminiModel: String = com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO,
    onOpenSettings: () -> Unit,
    onRescanDevice: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    fun clearSearchFocus() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    val dismissKeyboardOnScroll = remember(focusManager, keyboardController) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 1f) {
                    clearSearchFocus()
                }
                return Offset.Zero
            }
        }
    }
    var currentTrack by remember(track.trackId) { mutableStateOf(track) }
    var includeSongName by remember { mutableStateOf(true) }
    var includeYear by remember { mutableStateOf(false) }
    var includeDirector by remember { mutableStateOf(false) }
    var includeArtist by remember { mutableStateOf(false) }
    var includeAlbum by remember { mutableStateOf(false) }
    var selectedLang by remember { mutableStateOf("None") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isVerifyingAi by remember(track.trackId) { mutableStateOf(false) }
    var aiNote by remember(track.trackId) { mutableStateOf<String?>(null) }
    var skipAutoFillForQuery by remember(track.trackId) { mutableStateOf<String?>(null) }

    val builtMessage = remember(
        currentTrack, includeSongName, includeYear, includeDirector, includeArtist, includeAlbum, selectedLang
    ) {
        GlobalMusicClient.buildTelegramMessage(
            track = currentTrack,
            includeSongName = includeSongName,
            includeYear = includeYear,
            includeDirector = includeDirector,
            includeArtist = includeArtist,
            includeAlbum = includeAlbum,
            language = selectedLang
        )
    }
    var editableMessage by remember(track.trackId) { mutableStateOf(builtMessage) }
    LaunchedEffect(builtMessage) {
        if (skipAutoFillForQuery != null && builtMessage == skipAutoFillForQuery) {
            skipAutoFillForQuery = null
        } else {
            skipAutoFillForQuery = null
            editableMessage = builtMessage
        }
    }
    val finalMessage = editableMessage.trim().ifBlank { builtMessage }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppleCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Send to Telegram Bot", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF101014))
                        .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                        .padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (editableMessage.isEmpty()) {
                            Text(
                                "Type or select fields below…",
                                color = AppleTextSecondary.copy(alpha = 0.7f),
                                fontSize = 14.sp
                            )
                        }
                        BasicTextField(
                            value = editableMessage,
                            onValueChange = { editableMessage = it },
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 20.sp
                            ),
                            cursorBrush = SolidColor(TelegramAccent),
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    IconButton(onClick = {
                        GlobalMusicClient.copyToClipboard(context, "Telegram Query", finalMessage)
                        Toast.makeText(context, "Copied: $finalMessage", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Rounded.ContentCopy, "Copy", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2C2C32))
                        .border(0.6.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .clickable(enabled = !isVerifyingAi) {
                            scope.launch {
                                isVerifyingAi = true
                                aiNote = null
                                val res = GlobalMusicClient.verifyAndCorrectTrackWithAi(
                                    track = currentTrack,
                                    userQuery = finalMessage,
                                    geminiApiKey = geminiApiKey,
                                    selectedGeminiModel = selectedGeminiModel
                                )
                                val nextLang = if (res.language != null && res.language in listOf("Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English")) {
                                    res.language
                                } else selectedLang
                                val predictedBuilt = GlobalMusicClient.buildTelegramMessage(
                                    track = res.correctedTrack,
                                    includeSongName = includeSongName,
                                    includeYear = includeYear,
                                    includeDirector = includeDirector,
                                    includeArtist = includeArtist,
                                    includeAlbum = includeAlbum,
                                    language = nextLang
                                )
                                skipAutoFillForQuery = if (predictedBuilt != builtMessage) predictedBuilt else null
                                currentTrack = res.correctedTrack
                                selectedLang = nextLang
                                editableMessage = res.searchQuery
                                aiNote = res.summary
                                isVerifyingAi = false
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isVerifyingAi) {
                        CircularProgressIndicator(
                            color = Color(0xFFB0B0B8),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Verify song details",
                            tint = Color(0xFFB0B0B8),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            aiNote?.let { note ->
                Text(note, color = Color(0xFF9BE7B8), fontSize = 11.5.sp, lineHeight = 16.sp)
            }

            Text("INCLUDE IN MESSAGE", color = AppleTextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
            TgCheckRow("Song Name (${currentTrack.title})", includeSongName) { includeSongName = it }
            TgCheckRow("Year ${currentTrack.year?.let { "($it)" } ?: "(unavailable)"}", includeYear) { includeYear = it }
            TgCheckRow("Music Director ${currentTrack.musicDirectorHint?.let { "($it)" } ?: ""}", includeDirector) { includeDirector = it }
            TgCheckRow("Artist / Singers", includeArtist) { includeArtist = it }
            TgCheckRow("Movie / Album", includeAlbum) { includeAlbum = it }

            Text("LANGUAGE", color = AppleTextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("None", "Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English")) { lang ->
                    val active = selectedLang == lang
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) TelegramAccent else AppleCardElevated)
                            .clickable { selectedLang = lang }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(lang, color = Color.White, fontSize = 12.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(TelegramAccent)
                    .clickable {
                        if (!config.hasUsername) {
                            onOpenSettings()
                        } else {
                            val ok = GlobalMusicClient.openTelegramBotChat(context, config.cleanUsername, finalMessage)
                            if (config.hasOwnBotApi) {
                                // Also send via Bot API automatically in the background!
                                scope.launch {
                                    val (_, apiMsg) = GlobalMusicClient.sendViaOwnBotApi(config, finalMessage)
                                    statusText = apiMsg
                                }
                            }
                            Toast.makeText(
                                context,
                                when {
                                    ok && config.hasOwnBotApi -> "Sent via Bot API & opening @${config.cleanUsername}"
                                    ok -> "Copied & opening @${config.cleanUsername}"
                                    config.hasOwnBotApi -> "Sent via Bot API! Open Telegram manually if needed."
                                    else -> "Copied! Open Telegram manually."
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Forum, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        if (config.hasUsername) "Open @${config.cleanUsername} & Send"
                        else "Set Telegram Bot ID First",
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            statusText?.let {
                Text(it, color = Color(0xFF5AC8FA), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun TgCheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(checkedColor = TelegramAccent)
        )
        Text(label, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TelegramBotSettingsDialog(
    config: TelegramBotConfig,
    onSave: (TelegramBotConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var username by remember(config.botUsername) { mutableStateOf(config.botUsername) }
    var token by remember(config.botToken) { mutableStateOf(config.botToken) }
    var chatId by remember(config.chatId) { mutableStateOf(config.chatId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleCard,
        title = { Text("Telegram Bot Settings", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Telegram Bot Username / ID") },
                    placeholder = { Text("@MyMusicBot") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = TelegramAccent,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Stored locally on your phone only. Tapping Get copies your formatted song query & opens @bot directly in Telegram.",
                    color = AppleTextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                )
                HorizontalDivider(color = AppleSeparator.copy(alpha = 0.5f))
                Text(
                    "OPTIONAL: YOUR OWN BOT API (DIRECT SEND & DOWNLOAD)",
                    color = AppleTextSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Bot Token (optional)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = TelegramAccent,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = chatId,
                    onValueChange = { chatId = it },
                    label = { Text("Chat ID (optional)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = TelegramAccent,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Note: Telegram blocks bots from messaging other bots. Bot API direct download works strictly with your own bot (<=20 MB per file).",
                    color = AppleTextSecondary.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    lineHeight = 14.5.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(TelegramBotConfig(username.trim(), token.trim(), chatId.trim())) }) {
                Text("Save", color = TelegramAccent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AppleTextSecondary) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InsertDiscoverActionSheet(
    track: GlobalTrack,
    existingCloudSong: Song?,
    onPickFromRecentlyAdded: () -> Unit,
    onBrowseFolder: () -> Unit,
    onLinkFromTelegram: () -> Unit = {},
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF161618),
        scrimColor = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Apple Music track header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                ) {
                    AlbumArtwork(
                        uri = track.artworkUrl?.let { Uri.parse(it) },
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(10.dp),
                        iconSize = 22.dp
                    )
                }
                Spacer(Modifier.width(13.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        track.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            append(track.artist)
                            if (track.album.isNotBlank()) append(" — ${track.album}")
                        },
                        color = Color(0xFF98989F),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val isPresent = existingCloudSong != null
                    val badgeLabel = if (isPresent) {
                        if (existingCloudSong?.cloudProvider == "onedrive") "In OneDrive" else "In Telegram"
                    } else "Not Uploaded"
                    val badgeColor = if (isPresent) Color(0xFF30D158) else Color(0xFFFF9F0A)
                    Box(
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor.copy(alpha = 0.15f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            badgeLabel,
                            color = badgeColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Inset grouped Apple Music action list
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF232326))
                    .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onPickFromRecentlyAdded)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(AppleRed.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.CloudUpload,
                            contentDescription = null,
                            tint = AppleRed,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (existingCloudSong != null) "Replace from Recently Added" else "Insert from Recently Added",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Upload to Telegram with this song's tags & cover",
                            color = Color(0xFF98989F),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.32f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = Color.White.copy(alpha = 0.09f),
                    modifier = Modifier.padding(start = 63.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onBrowseFolder)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color.White.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Browse Folder / Files",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                        Text(
                            "MP3, FLAC, WAV or M4A",
                            color = Color(0xFF98989F),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.32f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = Color.White.copy(alpha = 0.09f),
                    modifier = Modifier.padding(start = 63.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onLinkFromTelegram)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF30D158).copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = Color(0xFF30D158),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Link from Telegram Songs",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Mark an already-uploaded channel song as present",
                            color = Color(0xFF98989F),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.32f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Classic iOS Apple Music standalone Cancel button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Color(0xFF2C2C2E))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Cancel",
                    color = AppleRed,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TelegramLinkPickerSheet(
    targetTrack: GlobalTrack,
    telegramSongs: List<Song>,
    onSelectSong: (Song) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(search, telegramSongs) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) telegramSongs
        else telegramSongs.filter { s ->
            s.title.lowercase().contains(q) ||
                s.artist.lowercase().contains(q) ||
                s.album.lowercase().contains(q) ||
                s.displayName.lowercase().contains(q)
        }
    }

    val sheetFocusManager = LocalFocusManager.current
    val sheetKeyboard = LocalSoftwareKeyboardController.current
    val sheetDismissOnScroll = remember(sheetFocusManager, sheetKeyboard) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 1f) {
                    sheetFocusManager.clearFocus(force = true)
                    sheetKeyboard?.hide()
                }
                return Offset.Zero
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF161618),
        scrimColor = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .nestedScroll(sheetDismissOnScroll)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Link Telegram Song",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "For \"${targetTrack.title}\" · ${filtered.size} songs",
                    color = Color(0xFF98989F),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Search bar right at the top!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF262629))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = Color(0xFF8E8E93), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (search.isEmpty()) {
                        Text("Search Telegram songs…", color = Color(0xFF8E8E93), fontSize = 14.sp, maxLines = 1)
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(AppleRed),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (search.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        "Clear",
                        tint = Color(0xFF8E8E93),
                        modifier = Modifier.size(16.dp).clickable { search = "" }
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (telegramSongs.isEmpty()) "No Telegram channel songs synced yet."
                        else "No matching Telegram songs found.",
                        color = Color(0xFF98989F),
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF232326))
                ) {
                    itemsIndexed(filtered, key = { _, s -> "tgl_${s.id}" }) { idx, s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSong(s) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtwork(
                                uri = s.albumArtUri,
                                modifier = Modifier.size(44.dp),
                                shape = RoundedCornerShape(8.dp),
                                iconSize = 18.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    s.title,
                                    color = Color.White,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        append(s.artist)
                                        if (s.album.isNotBlank()) append(" · ${s.album}")
                                    },
                                    color = Color(0xFF98989F),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF30D158).copy(alpha = 0.18f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    "Link",
                                    color = Color(0xFF30D158),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (idx != filtered.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = Color.White.copy(alpha = 0.08f),
                                modifier = Modifier.padding(start = 68.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentlyAddedInsertPickerSheet(
    targetTrack: GlobalTrack,
    recentSongs: List<Song>,
    onSelectSong: (Song) -> Unit,
    onBrowseFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(recentSongs, search) {
        val q = search.trim().lowercase()
        if (q.isBlank()) recentSongs
        else recentSongs.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q) ||
                it.displayName.lowercase().contains(q)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF161618),
        scrimColor = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(540.dp)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Recently Added",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp
                    )
                    Text(
                        "For \"${targetTrack.title}\"",
                        color = Color(0xFF98989F),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xFF2C2C2E))
                        .clickable(onClick = onBrowseFolder)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Folder", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Authentic Apple Music filled search capsule
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF262629))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = Color(0xFF8E8E93), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (search.isEmpty()) {
                        Text("Search local songs", color = Color(0xFF8E8E93), fontSize = 15.sp)
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(AppleRed),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (search.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = Color(0xFF8E8E93),
                        modifier = Modifier
                            .size(17.dp)
                            .clickable { search = "" }
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (recentSongs.isEmpty()) "No local songs found. Tap Folder to pick a file."
                        else "No songs match \"$search\".",
                        color = Color(0xFF98989F),
                        fontSize = 13.5.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF232326))
                ) {
                    items(filtered, key = { "ins_${it.id}" }) { song ->
                        val mb = "%.1f MB".format(song.sizeBytes / (1024.0 * 1024.0))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSong(song) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtwork(
                                uri = song.albumArtUri,
                                modifier = Modifier.size(46.dp),
                                shape = RoundedCornerShape(8.dp),
                                iconSize = 18.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${song.artist} · ${song.qualityTier.badge} · $mb",
                                    color = Color(0xFF98989F),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Insert", color = AppleRed, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.padding(start = 70.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
