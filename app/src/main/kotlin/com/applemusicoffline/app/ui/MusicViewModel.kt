package com.applemusicoffline.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.applemusicoffline.app.MusicApplication
import com.applemusicoffline.app.data.Album
import com.applemusicoffline.app.data.AppDestination
import com.applemusicoffline.app.data.Artist
import com.applemusicoffline.app.data.LibrarySection
import com.applemusicoffline.app.data.LyricsReader
import com.applemusicoffline.app.data.MainTab
import com.applemusicoffline.app.data.OnlineLyricCandidate
import com.applemusicoffline.app.data.OnlineLyricsDownloader
import com.applemusicoffline.app.data.PinType
import com.applemusicoffline.app.data.Playlist
import com.applemusicoffline.app.data.PlaylistImportResult
import com.applemusicoffline.app.data.PlaylistImporter
import com.applemusicoffline.app.data.SleepTimerOption
import com.applemusicoffline.app.data.SmartMetadataScanner
import com.applemusicoffline.app.data.SmartScanProgress
import com.applemusicoffline.app.data.SmartScanResult
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.SongCredits
import com.applemusicoffline.app.data.SongLyrics
import com.applemusicoffline.app.data.SongSortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

data class AiUndoEntry(
    val songId: Long,
    val previousOverride: com.applemusicoffline.app.data.StoredSongOverride?,
    val backupArtPath: String?
)

data class AiUndoBannerState(
    val id: Long,
    val message: String,
    val entries: List<AiUndoEntry>,
    val durationMs: Long = 5_000L
)

data class CloudUploadQueueItem(
    val id: String,
    val title: String,
    val destination: String,
    val status: String, // "UPLOADING", "PAUSED", "COMPLETED", "FAILED", "SKIPPED", "CANCELLED"
    val progressPct: Int = 0,
    val message: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
    val retrySongId: Long? = null,
    val accountId: String? = null
)

data class AppNoticeBanner(
    val message: String,
    val isError: Boolean,
    val token: Long = System.currentTimeMillis()
)

data class AppUiState(
    val notificationBanner: AppNoticeBanner? = null,
    val manualDiscoverLinks: Map<String, String> = emptyMap(),
    val activeTab: MainTab = MainTab.HOME,
    val backStack: List<AppDestination> = listOf(AppDestination.Root),
    val tabBackStacks: Map<MainTab, List<AppDestination>> = emptyMap(),
    val librarySection: LibrarySection? = null,
    val globalResetNonce: Int = 0,
    val globalQuerySeed: Pair<String, Int> = "" to 0,
    val songSortOrder: SongSortOrder = SongSortOrder.TITLE,
    val includeShortAudio: Boolean = false,
    val searchQuery: String = "",
    val showNowPlaying: Boolean = false,
    val showCastSheet: Boolean = false,
    val showSmartScanSheet: Boolean = false,
    val geminiApiKey: String = "",
    val selectedGeminiModel: String = SmartMetadataScanner.MODEL_AUTO,
    val availableGeminiModels: List<String> = SmartMetadataScanner.FREE_GEMINI_MODELS,
    val isRefreshingGeminiModels: Boolean = false,
    val smartScanProgress: SmartScanProgress = SmartScanProgress(),
    val smartScanResults: List<SmartScanResult> = emptyList(),
    val isAiCheckingSongId: Long? = null,
    val aiCheckModeTargetSong: Song? = null,
    val aiCheckResultDialog: SmartScanResult? = null,
    val aiQueueJobs: List<com.applemusicoffline.app.data.AiQueueJob> = emptyList(),
    val aiChangeHistory: List<com.applemusicoffline.app.data.AiChangeHistoryEntry> = emptyList(),
    val pendingAiApprovals: Map<Long, com.applemusicoffline.app.data.PendingAiApproval> = emptyMap(),
    val activeApprovalDialog: com.applemusicoffline.app.data.PendingAiApproval? = null,
    val selectedAiHistoryDetail: com.applemusicoffline.app.data.AiChangeHistoryEntry? = null,
    val pendingTagWriteSong: Song? = null,
    val aiUndoBanner: AiUndoBannerState? = null,
    val editMetadataSong: Song? = null,
    val editMetadataExistingOverride: com.applemusicoffline.app.data.StoredSongOverride? = null,
    val editMetadataCustomArtPath: String? = null,
    val showCoverSearchSheet: Boolean = false,
    val coverSearchResults: List<SmartMetadataScanner.WikiImageResult> = emptyList(),
    val isSearchingCovers: Boolean = false,
    val manualCheckTargetSong: Song? = null,
    val trimmerTargetSong: Song? = null,
    val trimmerSite: com.applemusicoffline.app.data.RecognitionSite? = null,
    val trimmerOverrideTitle: String = "",
    val trimmerOverrideMovie: String = "",
    val trimmerOverrideArtistOrLang: String = "",
    val trimmerInitialLanguageHint: String = "",
    val trimmerInitialStartMs: Long? = null,
    val trimmerErrorBanner: String? = null,
    val exportedClip: com.applemusicoffline.app.data.ExportedClip? = null,
    val isExportingClip: Boolean = false,
    val isIdentifyingClip: Boolean = false,
    val isParsingPastedResult: Boolean = false,
    val acrCloudConfig: com.applemusicoffline.app.data.AcrCloudConfig = com.applemusicoffline.app.data.AcrCloudConfig("", "", ""),
    val telegramRealAudioMode: Boolean = false,
    val cloudWriteAllowed: Boolean = true,
    val realAudioQualityMode: com.applemusicoffline.app.data.RealAudioQualityMode = com.applemusicoffline.app.data.RealAudioQualityMode.HI_RES,
    val tdlibCreds: com.applemusicoffline.app.data.TdlibCredentials = com.applemusicoffline.app.data.TdlibCredentials(),
    val tgBotSearchResults: List<com.applemusicoffline.app.data.TelegramBotCandidate> = emptyList(),
    val isSearchingTgBot: Boolean = false,
    val tgBotSearchStatus: String? = null,
    val audioQualityFilter: com.applemusicoffline.app.data.AudioQualityFilter = com.applemusicoffline.app.data.AudioQualityFilter.ALL,
    val showDownloadQueueSheet: Boolean = false,
    val downloadChoiceCandidate: Pair<com.applemusicoffline.app.data.TelegramBotCandidate, String>? = null,
    val tgMatchPickerTrack: com.applemusicoffline.app.data.GlobalTrack? = null,
    val tgMatchPickerCandidates: List<com.applemusicoffline.app.data.TelegramBotCandidate> = emptyList(),
    val tgMatchPickerQuery: String = "",
    val tgMatchPickerBot: String = "",
    val tgMatchPickerLoading: Boolean = false,
    val tgMatchPickerStatus: String? = null,
    val tgMatchPickerExpanded: Boolean = false,
    val activeTdlibCandidateId: String? = null,
    val activeTdlibResolvingId: String? = null,
    val tgQueryBuilderTrack: com.applemusicoffline.app.data.GlobalTrack? = null,
    val isResolvingTgPlayback: Boolean = false,
    val telegramConfig: com.applemusicoffline.app.data.TelegramBotConfig = com.applemusicoffline.app.data.TelegramBotConfig(),
    val telegramChannelConfig: com.applemusicoffline.app.data.TelegramChannelConfig = com.applemusicoffline.app.data.TelegramChannelConfig(),
    val showSettingsScreen: Boolean = false,
    val isSyncingTelegram: Boolean = false,
    val lastTelegramSyncMessage: String? = null,
    val lastTelegramSkippedDetails: List<String> = emptyList(),
    val firebaseConfig: com.applemusicoffline.app.data.FirebaseCatalogConfig = com.applemusicoffline.app.data.FirebaseCatalogConfig(),
    val isSyncingFirebase: Boolean = false,
    val lastFirebaseMessage: String? = null,
    val isBatchTransferringToOneDrive: Boolean = false,
    val isBatchTransferringToTelegram: Boolean = false,
    val isBatchDownloadingToLocal: Boolean = false,
    val oneDriveConfig: com.applemusicoffline.app.data.OneDriveConfig = com.applemusicoffline.app.data.OneDriveConfig(),
    val oneDriveAccounts: List<com.applemusicoffline.app.data.OneDriveAccount> = emptyList(),
    val oneDriveDevicePrompt: com.applemusicoffline.app.data.OneDriveDeviceCodePrompt? = null,
    val isOneDriveBusy: Boolean = false,
    val lastOneDriveMessage: String? = null,
    val uploadTargetSong: Song? = null,
    val uploadInTelegram: Boolean = false,
    val uploadTelegramUpgradeNote: String? = null,
    val uploadInOneDrive: Boolean = false,
    val isCheckingOneDrive: Boolean = false,
    val isUploadingToCloud: Boolean = false,
    val showSleepTimerSheet: Boolean = false,
    val showCreatePlaylistDialog: Boolean = false,
    val renamePlaylistTarget: Playlist? = null,
    val actionSheetSong: Song? = null,
    val addToPlaylistSong: Song? = null,
    val creditsDialogData: SongCredits? = null,
    val creditsSong: Song? = null,
    val creditsOverride: com.applemusicoffline.app.data.StoredSongOverride? = null,
    val importResultDialog: PlaylistImportResult? = null,
    val pendingDeleteSong: Song? = null,
    val currentLyrics: SongLyrics? = null,
    val isLoadingLyrics: Boolean = false,
    val isDownloadingLyrics: Boolean = false,
    val onlineLyricCandidates: List<OnlineLyricCandidate>? = null,
    val onlineLyricsTargetSong: Song? = null,
    val organizerInsights: com.applemusicoffline.app.data.SmartLibraryInsights? = null,
    val isAnalyzingOrganizer: Boolean = false,
    val aiPlaylistProposals: List<com.applemusicoffline.app.data.AiCuratedPlaylistProposal> = emptyList(),
    val isLoadingAiPlaylists: Boolean = false,
    val isCreatingPromptPlaylist: Boolean = false,
    val aiPlaylistModelUsed: String? = null,
    val aiPlaylistStatusNote: String? = null,
    val aiHomePlaylistIds: Set<Long> = emptySet(),
    val cloudUploadQueue: List<CloudUploadQueueItem> = emptyList(),
    val songRequests: List<com.applemusicoffline.app.data.SongRequestEntry> = emptyList(),
    val myRequestedTrackKeys: Set<String> = emptySet(),
    val isLoadingRequests: Boolean = false,
    val showRequestsSheet: Boolean = false,
    val isSyncingAll: Boolean = false,
    val managedUsers: List<com.applemusicoffline.app.data.RegisteredUserEntry> = emptyList(),
    val isLoadingManagedUsers: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val toastMessage: String? = null
)

class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MusicApplication
    private val prefs = app.getSharedPreferences("smart_scan_prefs", Context.MODE_PRIVATE)
    private var smartScanJob: Job? = null
    private var activeTdlibPlayingCandidate: Triple<com.applemusicoffline.app.data.TelegramBotCandidate, String, com.applemusicoffline.app.data.GlobalTrack?>? = null
    private var oneDriveSignInJob: Job? = null
    private var aiUndoTimerJob: Job? = null
    private val aiUndoNonce = java.util.concurrent.atomic.AtomicLong(1L)
    val repository = app.repository
    val playback = app.playbackController
    val cast = app.castController

    private val _ui = MutableStateFlow(
        AppUiState(
            geminiApiKey = com.applemusicoffline.app.data.SecureKeyVault.getSecret(app, prefs, "gemini_api_key"),
            selectedGeminiModel = prefs.getString("selected_gemini_model", SmartMetadataScanner.MODEL_AUTO)
                ?: SmartMetadataScanner.MODEL_AUTO,
            acrCloudConfig = com.applemusicoffline.app.data.AcrCloudConfig(
                host = prefs.getString("acr_host", "").orEmpty(),
                accessKey = com.applemusicoffline.app.data.SecureKeyVault.getSecret(app, prefs, "acr_access_key"),
                accessSecret = com.applemusicoffline.app.data.SecureKeyVault.getSecret(app, prefs, "acr_access_secret")
            ),
            telegramRealAudioMode = com.applemusicoffline.app.data.TdlibManager.isRealAudioModeEnabled(app),
            cloudWriteAllowed = com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app),
            realAudioQualityMode = com.applemusicoffline.app.data.TdlibManager.getQualityMode(app),
            tdlibCreds = com.applemusicoffline.app.data.TdlibManager.loadCredentials(app),
            telegramConfig = com.applemusicoffline.app.data.TelegramBotConfig(
                botUsername = prefs.getString("tg_bot_username", "").orEmpty()
                    .let { if (com.applemusicoffline.app.data.TelegramChannelStore.isLegacyDefaultBot(it)) "" else it },
                botToken = com.applemusicoffline.app.data.SecureKeyVault.getSecret(app, prefs, "tg_bot_token"),
                chatId = com.applemusicoffline.app.data.SecureKeyVault.getSecret(app, prefs, "tg_chat_id")
            ),
            telegramChannelConfig = com.applemusicoffline.app.data.TelegramChannelStore.loadConfig(app),
            firebaseConfig = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app),
            lastTelegramSkippedDetails = com.applemusicoffline.app.data.TelegramChannelStore.loadLastSkippedDetails(app),
            oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
            oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
            aiChangeHistory = com.applemusicoffline.app.data.AiHistoryStore.loadHistory(app),
            aiHomePlaylistIds = prefs.getStringSet("ai_home_playlist_ids", emptySet())
                ?.mapNotNull { it.toLongOrNull() }
                ?.toSet()
                .orEmpty(),
            myRequestedTrackKeys = prefs.getStringSet("my_requested_track_keys", emptySet())
                ?.toSet()
                .orEmpty(),
            cloudUploadQueue = emptyList()
        )
    )
    val ui: StateFlow<AppUiState> = _ui.asStateFlow()

    val tdlibAuthState: StateFlow<com.applemusicoffline.app.data.TdlibAuthState> =
        com.applemusicoffline.app.data.TdlibManager.authState

    val downloadQueueManager = com.applemusicoffline.app.data.SequentialDownloadQueueManager(
        context = app,
        database = repository.database,
        onCompleted = { _, _ ->
            rescanDevice()
            showToast("Saved locally ✓")
        }
    )
    val downloadQueueSnapshot: StateFlow<com.applemusicoffline.app.data.DownloadQueueSnapshot> =
        downloadQueueManager.snapshot

    val songs = repository.songs
    val librarySongs = repository.librarySongs
    val albums = repository.albums
    val artists = repository.artists
    val genres = repository.genres
    val moodGroups = repository.moodGroups
    val musicDirectorPlaylists = repository.musicDirectorPlaylists
    val filmDirectorPlaylists = repository.filmDirectorPlaylists
    val playlists = repository.playlists
    val favouriteSongs = repository.favouriteSongs
    val pinnedItems = repository.pinnedItems
    val recentlyPlayedSongs = repository.recentlyPlayedSongs
    val recentlyAddedAlbums = repository.recentlyAddedAlbums
    val heavyRotationSongs = repository.heavyRotationSongs
    val homeMixes = repository.homeMixes
    val replayStats = repository.replayStats
    val recentSearches = repository.recentSearches
    val isScanning = repository.isScanning
    val playbackState = playback.state
    val castState = cast.state

    private val _trimTrashClips = MutableStateFlow<List<com.applemusicoffline.app.data.AudioClipTrimmer.TrimmedTrashClip>>(emptyList())
    val trimTrashClips: StateFlow<List<com.applemusicoffline.app.data.AudioClipTrimmer.TrimmedTrashClip>> = _trimTrashClips.asStateFlow()

    // Detached background AI queue — keeps running even after closing the trimmer or switching songs!
    private val aiQueueScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )
    private val aiJobIdGen = java.util.concurrent.atomic.AtomicLong(1L)
    private val cancelledAiJobIds = java.util.Collections.synchronizedSet(mutableSetOf<Long>())
    private val savedAiWorkByJobId = java.util.concurrent.ConcurrentHashMap<Long, PendingAiWork>()
    private val aiWorkChannel = kotlinx.coroutines.channels.Channel<PendingAiWork>(
        kotlinx.coroutines.channels.Channel.UNLIMITED
    )

    private sealed interface PendingAiWork {
        val jobId: Long
        val retryCount: Int

        data class DeepAiClip(
            override val jobId: Long,
            val song: Song,
            val startMs: Long,
            val endMs: Long,
            val userNotes: String,
            val overrideTitle: String,
            val overrideMovie: String,
            val overrideArtistOrLang: String,
            val selectedModel: String,
            val preTrimmedFile: java.io.File? = null,
            val preTrimmedMime: String? = null,
            override val retryCount: Int = 0
        ) : PendingAiWork

        data class MetadataCheck(
            override val jobId: Long,
            val song: Song,
            val overrideTitle: String,
            val overrideMovie: String,
            val overrideArtistOrLang: String,
            val selectedModel: String,
            override val retryCount: Int = 0
        ) : PendingAiWork
    }

    init {
        refreshTrimTrash()
        startAiQueueWorker()
        _ui.update {
            it.copy(
                cloudUploadQueue = loadPersistedUploadQueue(),
                manualDiscoverLinks = com.applemusicoffline.app.data.FirebaseCatalogStore.loadManualDiscoverLinks(app)
            )
        }
        // On every app open, silently check remote revocation / sync live profile, then reload
        // Firebase first and Telegram next so cloud catalog, artwork, and requests are always fresh!
        viewModelScope.launch {
            if (_ui.value.firebaseConfig.isConfigured) {
                val uStatus = com.applemusicoffline.app.data.FirebaseCatalogStore.syncMyUserProfile(app)
                if (uStatus == "revoked") {
                    enforceRemoteRevocationWipe()
                    return@launch
                }
                val fbRes = com.applemusicoffline.app.data.FirebaseCatalogStore.syncCatalogFromFirebase(app)
                if (fbRes.ok) {
                    _ui.update { it.copy(firebaseConfig = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app)) }
                    repository.refreshMetadataOnly()
                }
            }
            if (_ui.value.telegramChannelConfig.hasStreamConfig) {
                runCatching { com.applemusicoffline.app.data.TelegramChannelStore.syncChannelTracks(app) }
                repository.refreshMetadataOnly()
            }
            if (com.applemusicoffline.app.data.TdlibManager.loadCredentials(app).isValid &&
                com.applemusicoffline.app.data.TdlibManager.isRealAudioModeEnabled(app)
            ) {
                com.applemusicoffline.app.data.TdlibManager.initialize(app)
            }
            refreshSongRequests()
            if (_ui.value.cloudWriteAllowed && _ui.value.firebaseConfig.canWrite && !_ui.value.firebaseConfig.isImportedMasked) {
                refreshManagedUsers()
            }
        }
        // Auto-refresh song requests the instant TDLib finishes connecting so the Owner always sees ALL requests!
        viewModelScope.launch {
            var wasReady = false
            com.applemusicoffline.app.data.TdlibManager.authState.collect { st ->
                val isReady = st is com.applemusicoffline.app.data.TdlibAuthState.Ready
                if (isReady && !wasReady) {
                    refreshSongRequests()
                }
                wasReady = isReady
            }
        }
        viewModelScope.launch {
            repository.songs.collect { updated ->
                playback.refreshSongMeta(updated)
                val sheetSong = _ui.value.actionSheetSong
                if (sheetSong != null) {
                    val refreshed = updated.firstOrNull { it.id == sheetSong.id }
                    if (refreshed != null && refreshed != sheetSong) {
                        _ui.update { it.copy(actionSheetSong = refreshed) }
                    }
                }
            }
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            var lastAlbumSig = 0
            repository.albums.collect { albList ->
                if (albList.size >= 2) {
                    val sig = albList.map { "${it.id}:${it.name}:${it.songCount}" }.hashCode()
                    if (sig != lastAlbumSig) {
                        lastAlbumSig = sig
                        // Wait briefly so initial launch & rapid scans finish cleanly with zero lag
                        kotlinx.coroutines.delay(2500L)
                        val fresh = com.applemusicoffline.app.data.LibraryOrganizerAi.analyze(
                            context = app,
                            albums = repository.albums.value,
                            allSongs = repository.songs.value,
                            existingPlaylists = repository.playlists.value
                        )
                        _ui.update { it.copy(organizerInsights = fresh) }
                    }
                }
            }
        }
        viewModelScope.launch {
            var lastSongId: Long? = null
            playback.state.collect { st ->
                val id = st.currentSong?.id
                if (id != lastSongId) {
                    lastSongId = id
                    loadLyricsFor(st.currentSong)
                }
            }
        }
    }

    fun onPermissionUpdated(granted: Boolean) {
        _ui.update { it.copy(hasAudioPermission = granted) }
        if (granted) {
            repository.registerMediaObserver()
            // Sweep oversized TDLib temporary cache files on launch so App Data never balloons to 1+ GB
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.applemusicoffline.app.data.TdlibManager.trimTdlibTempFiles(app, maxBytes = 80L * 1024L * 1024L)
        }
        rescanDevice()
        }
    }

    fun rescanDevice() {
        viewModelScope.launch {
            repository.scanDevice()
        }
    }

    fun setIncludeShortAudio(include: Boolean) {
        _ui.update { it.copy(includeShortAudio = include) }
        repository.setIncludeShortAudio(include)
    }

    fun selectTab(tab: MainTab) {
        _ui.update {
            val isReselect = tab == it.activeTab
            val reselectedGlobal = isReselect && tab == MainTab.GLOBAL
            val reselectedSearch = isReselect && tab == MainTab.SEARCH
            if (isReselect) {
                val rootStack = listOf(AppDestination.Root)
                it.copy(
                    backStack = rootStack,
                    tabBackStacks = it.tabBackStacks + (tab to rootStack),
                    librarySection = if (tab == MainTab.LIBRARY) null else it.librarySection,
                    searchQuery = if (reselectedSearch) "" else it.searchQuery,
                    showRequestsSheet = if (reselectedGlobal) false else it.showRequestsSheet,
                    globalResetNonce = if (reselectedGlobal) it.globalResetNonce + 1 else it.globalResetNonce
                )
            } else {
                val updatedStacks = it.tabBackStacks + (it.activeTab to it.backStack)
                val restoredStack = updatedStacks[tab]?.takeIf { s -> s.isNotEmpty() } ?: listOf(AppDestination.Root)
                it.copy(
                    activeTab = tab,
                    backStack = restoredStack,
                    tabBackStacks = updatedStacks
                )
            }
        }
    }

    fun navigateTo(destination: AppDestination) {
        _ui.update {
            val next = it.backStack + destination
            it.copy(
                backStack = next,
                tabBackStacks = it.tabBackStacks + (it.activeTab to next)
            )
        }
    }

    fun navigateBack(): Boolean {
        val st = _ui.value
        return when {
            st.showSettingsScreen -> {
                _ui.update { it.copy(showSettingsScreen = false) }
                true
            }
            st.creditsDialogData != null -> {
                _ui.update { it.copy(creditsDialogData = null, creditsSong = null, creditsOverride = null) }
                true
            }
            st.showNowPlaying -> {
                _ui.update { it.copy(showNowPlaying = false) }
                true
            }
            st.backStack.size > 1 -> {
                _ui.update {
                    val next = it.backStack.dropLast(1)
                    it.copy(
                        backStack = next,
                        tabBackStacks = it.tabBackStacks + (it.activeTab to next)
                    )
                }
                true
            }
            st.activeTab == MainTab.LIBRARY && st.librarySection != null -> {
                _ui.update { it.copy(librarySection = null) }
                true
            }
            st.activeTab != MainTab.HOME -> {
                _ui.update {
                    val updatedStacks = it.tabBackStacks + (it.activeTab to it.backStack)
                    val homeStack = updatedStacks[MainTab.HOME]?.takeIf { s -> s.isNotEmpty() } ?: listOf(AppDestination.Root)
                    it.copy(
                        activeTab = MainTab.HOME,
                        backStack = homeStack,
                        tabBackStacks = updatedStacks
                    )
                }
                true
            }
            else -> false
        }
    }

    fun setLibrarySection(section: LibrarySection?) {
        _ui.update { it.copy(librarySection = section) }
    }

    fun setSongSortOrder(order: SongSortOrder) {
        _ui.update { it.copy(songSortOrder = order) }
    }

    fun updateSearchQuery(q: String) {
        _ui.update { it.copy(searchQuery = q) }
    }

    fun commitSearch(q: String) {
        if (q.isNotBlank()) repository.saveSearch(q)
    }

    fun removeRecentSearch(q: String) = repository.removeSearch(q)
    fun clearRecentSearches() = repository.clearSearches()

    fun openNowPlaying() = _ui.update { it.copy(showNowPlaying = true) }
    fun closeNowPlaying() = _ui.update { it.copy(showNowPlaying = false) }

    fun openCastSheet() {
        _ui.update { it.copy(showCastSheet = true) }
        cast.scanForDevices()
    }
    fun closeCastSheet() = _ui.update { it.copy(showCastSheet = false) }

    fun openSmartScanSheet() = _ui.update { it.copy(showSmartScanSheet = true) }
    fun closeSmartScanSheet() = _ui.update { it.copy(showSmartScanSheet = false) }

    fun saveGeminiApiKey(key: String) {
        val cleaned = key.trim()
        val prev = _ui.value.geminiApiKey.trim()
        if (cleaned != prev) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "gemini_api_key")
        }
        com.applemusicoffline.app.data.SecureKeyVault.putEncrypted(app, prefs.edit(), "gemini_api_key", cleaned).apply()
        _ui.update { it.copy(geminiApiKey = cleaned) }
        showToast(if (cleaned.isNotEmpty()) "Free Gemini API key saved locally" else "Gemini API key cleared")
        if (cleaned.isNotEmpty()) refreshLiveGeminiModels()
    }

    fun selectGeminiModel(model: String) {
        prefs.edit().putString("selected_gemini_model", model).apply()
        _ui.update { it.copy(selectedGeminiModel = model) }
        val label = if (model == SmartMetadataScanner.MODEL_AUTO) "Auto (Free Models)" else model
        showToast("Gemini model: $label")
    }

    fun refreshLiveGeminiModels() {
        val key = _ui.value.geminiApiKey
        if (key.isBlank()) {
            showToast("Save your free Gemini API key first to refresh live models")
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isRefreshingGeminiModels = true) }
            val live = SmartMetadataScanner.fetchLiveGeminiModels(key)
            // Keep ONLY real free models returned by Google API when available (no fake/404 IDs!)
            val merged = if (live.isNotEmpty()) {
                live.filter { !it.contains("pro", ignoreCase = true) || live.size <= 3 }.ifEmpty { live }
            } else {
                SmartMetadataScanner.FREE_GEMINI_MODELS
            }
            _ui.update { it.copy(availableGeminiModels = merged, isRefreshingGeminiModels = false) }
            showToast(
                if (live.isNotEmpty()) "Loaded ${live.size} live models from your key"
                else "Using built-in free model list"
            )
        }
    }

    fun openManualCheck(song: Song) = _ui.update {
        it.copy(manualCheckTargetSong = song, actionSheetSong = null)
    }

    fun closeManualCheck() = _ui.update { it.copy(manualCheckTargetSong = null) }

    /**
     * Targeted Language-Only change (e.g., "Not Telugu — change ONLY language to Tamil!").
     * Preserves title, artist, album, composer, director & cover artwork completely intact.
     */
    fun applyLanguageOnlyOverride(song: Song, newLanguage: String) {
        val lang = newLanguage.trim().replaceFirstChar { it.uppercase() }
        if (lang.isBlank()) return
        val existing = repository.database.getAllSongOverrides()[song.id]
        val updated = com.applemusicoffline.app.data.StoredSongOverride(
            songId = song.id,
            customTitle = existing?.customTitle ?: song.title,
            customArtist = existing?.customArtist ?: song.artist,
            customAlbumArtist = existing?.customAlbumArtist ?: song.albumArtist,
            customAlbum = existing?.customAlbum ?: song.album,
            customComposer = existing?.customComposer,
            customDirector = existing?.customDirector,
            customGenre = lang,
            customYear = existing?.customYear ?: song.year.takeIf { it > 0 },
            customArtworkPath = existing?.customArtworkPath,
            source = "Manual Language ($lang)",
            updatedAt = System.currentTimeMillis()
        )
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            repository.saveSongOverride(updated)
        }
        _ui.update { it.copy(manualCheckTargetSong = null) }
        showToast("Language updated to $lang")
    }

    fun openClipTrimmer(song: Song, site: com.applemusicoffline.app.data.RecognitionSite) {
        playback.pauseLocalPlayback()
        // Auto-position trim window right where the user paused this song (same as Deep AI)!
        val pb = playback.state.value
        val pausedMs = if (pb.currentSong?.id == song.id && pb.positionMs > 0L) {
            pb.positionMs.coerceIn(0L, song.durationMs.coerceAtLeast(pb.positionMs))
        } else null
        _ui.update {
            it.copy(
                manualCheckTargetSong = null,
                aiCheckModeTargetSong = null,
                trimmerTargetSong = song,
                trimmerSite = site,
                trimmerOverrideTitle = "",
                trimmerOverrideMovie = "",
                trimmerOverrideArtistOrLang = "",
                trimmerInitialLanguageHint = "",
                trimmerInitialStartMs = pausedMs,
                trimmerErrorBanner = null,
                exportedClip = null,
                isExportingClip = false,
                isParsingPastedResult = false
            )
        }
    }

    fun openDeepAiTrimmer(
        song: Song,
        overrideTitle: String = "",
        overrideMovie: String = "",
        overrideArtistOrLang: String = ""
    ) {
        playback.pauseLocalPlayback()
        val knownLangs = setOf("tamil", "telugu", "hindi", "malayalam", "kannada", "english", "punjabi", "bengali", "marathi")
        val extractedLang = overrideArtistOrLang.split(",", "/", " ")
            .map { it.trim() }
            .firstOrNull { it.lowercase() in knownLangs }
            ?.replaceFirstChar { it.uppercase() }
            .orEmpty()
        // Auto-position trim window right where the user paused this song (e.g. 1:13)!
        val pb = playback.state.value
        val pausedMs = if (pb.currentSong?.id == song.id && pb.positionMs > 0L) {
            pb.positionMs.coerceIn(0L, song.durationMs.coerceAtLeast(pb.positionMs))
        } else null
        _ui.update {
            it.copy(
                aiCheckModeTargetSong = null,
                actionSheetSong = null,
                manualCheckTargetSong = null,
                trimmerTargetSong = song,
                trimmerSite = com.applemusicoffline.app.data.RecognitionSite.DEEP_AI,
                trimmerOverrideTitle = overrideTitle.trim(),
                trimmerOverrideMovie = overrideMovie.trim(),
                trimmerOverrideArtistOrLang = overrideArtistOrLang.trim(),
                trimmerInitialLanguageHint = extractedLang.ifBlank {
                    // Carry free-text feedback directly if user wrote a correction sentence
                    if (overrideArtistOrLang.length > 18) overrideArtistOrLang.trim() else ""
                },
                trimmerInitialStartMs = pausedMs,
                trimmerErrorBanner = null,
                exportedClip = null,
                isExportingClip = false,
                isIdentifyingClip = false,
                isParsingPastedResult = false
            )
        }
    }

    fun openSearchInGlobal(seedQuery: String) {
        _ui.update {
            val rootStack = listOf(AppDestination.Root)
            it.copy(
                activeTab = MainTab.GLOBAL,
                backStack = rootStack,
                tabBackStacks = it.tabBackStacks + (it.activeTab to it.backStack) + (MainTab.GLOBAL to rootStack),
                globalQuerySeed = seedQuery.trim() to (it.globalQuerySeed.second + 1)
            )
        }
    }

    fun openSettingsScreen() = _ui.update { it.copy(showSettingsScreen = true) }
    fun closeSettingsScreen() = _ui.update { it.copy(showSettingsScreen = false) }

    fun saveFirebaseConfig(cfg: com.applemusicoffline.app.data.FirebaseCatalogConfig) {
        val prev = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app)
        if (cfg.databaseUrl.trim() != prev.databaseUrl.trim()) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "firebase_url")
        }
        if (cfg.apiKeyOrToken.trim() != prev.apiKeyOrToken.trim()) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "firebase_key")
        }
        if (cfg.canWrite && cfg.databaseUrl.isNotBlank() &&
            (cfg.databaseUrl.trim() != prev.databaseUrl.trim() || cfg.apiKeyOrToken.trim() != prev.apiKeyOrToken.trim())
        ) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.setCloudWriteAllowed(app, true)
        }
        com.applemusicoffline.app.data.FirebaseCatalogStore.saveConfig(app, cfg)
        _ui.update { it.copy(firebaseConfig = cfg, cloudWriteAllowed = com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) }
    }

    // ---- Telegram Real Audio Mode (MTProto / TDLib + Sequential FIFO Queue) ----

    fun setTelegramRealAudioMode(enabled: Boolean) {
        val isReady = com.applemusicoffline.app.data.TdlibManager.authState.value is com.applemusicoffline.app.data.TdlibAuthState.Ready
        val hasCreds = com.applemusicoffline.app.data.TdlibManager.loadCredentials(app).isValid
        if (enabled && !isReady && !hasCreds) {
            showToast("Add your Telegram API ID & Hash in Real Audio Mode first.")
            return
        }
        com.applemusicoffline.app.data.TdlibManager.setRealAudioModeEnabled(app, enabled)
        _ui.update {
            it.copy(
                telegramRealAudioMode = enabled,
                tgBotSearchResults = if (!enabled) emptyList() else it.tgBotSearchResults,
                tgBotSearchStatus = null
            )
        }
        if (enabled) {
            playback.pauseLocalPlayback()
            if (!isReady) {
                com.applemusicoffline.app.data.TdlibManager.initialize(app)
                showToast("Telegram Real Audio Mode ON — connecting…")
            } else {
                showToast("Telegram Real Audio Mode ON")
            }
        } else {
            showToast("Telegram Real Audio Mode OFF")
        }
    }

    fun saveTdlibCredentialsAndConnect(apiIdText: String, apiHash: String) {
        val id = apiIdText.trim().toIntOrNull() ?: 0
        val hash = apiHash.trim()
        if (id <= 0 || hash.length < 16) {
            showToast("Enter valid Telegram api_id and api_hash from my.telegram.org")
            return
        }
        val prev = com.applemusicoffline.app.data.TdlibManager.loadCredentials(app)
        val sameCreds = prev.apiId == id && prev.apiHash == hash
        val curAuth = com.applemusicoffline.app.data.TdlibManager.authState.value
        if (sameCreds) {
            when (curAuth) {
                is com.applemusicoffline.app.data.TdlibAuthState.WaitPhoneNumber -> {
                    showToast("Enter your phone number to get OTP")
                    return
                }
                is com.applemusicoffline.app.data.TdlibAuthState.WaitCode -> {
                    showToast("Enter your Telegram OTP code")
                    return
                }
                is com.applemusicoffline.app.data.TdlibAuthState.WaitPassword -> {
                    showToast("Enter your 2FA password")
                    return
                }
                is com.applemusicoffline.app.data.TdlibAuthState.Ready -> {
                    showToast("Already connected to Telegram ✓")
                    return
                }
                else -> Unit
            }
        }
        if (id != prev.apiId) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "tdlib_api_id")
        }
        if (hash != prev.apiHash) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "tdlib_api_hash")
        }
        com.applemusicoffline.app.data.TdlibManager.saveCredentials(app, id, hash)
        _ui.update { it.copy(tdlibCreds = com.applemusicoffline.app.data.TdlibCredentials(id, hash)) }
        com.applemusicoffline.app.data.TdlibManager.initialize(app, forceReconnect = !sameCreds)
        showToast("Connecting to Telegram MTProto…")
    }

    fun submitTdlibPhone(phone: String, onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            val (ok, msg) = com.applemusicoffline.app.data.TdlibManager.submitPhoneNumber(phone)
            showToast(msg)
            onResult?.invoke(ok, msg)
        }
    }

    fun submitTdlibCode(code: String, onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            val (ok, msg) = com.applemusicoffline.app.data.TdlibManager.submitAuthCode(code)
            showToast(msg)
            onResult?.invoke(ok, msg)
        }
    }

    fun submitTdlibPassword(password: String, onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            val (ok, msg) = com.applemusicoffline.app.data.TdlibManager.submitTwoFactorPassword(password)
            showToast(msg)
            onResult?.invoke(ok, msg)
        }
    }

    fun logoutTdlib() {
        viewModelScope.launch {
            com.applemusicoffline.app.data.TdlibManager.logout()
            showToast("Signed out of Telegram MTProto")
        }
    }

    fun setAudioQualityFilter(filter: com.applemusicoffline.app.data.AudioQualityFilter) {
        _ui.update { it.copy(audioQualityFilter = filter) }
    }

    fun setRealAudioQualityMode(mode: com.applemusicoffline.app.data.RealAudioQualityMode) {
        com.applemusicoffline.app.data.TdlibManager.setQualityMode(app, mode)
        _ui.update { it.copy(realAudioQualityMode = mode) }
        showToast("Real Audio mode set to ${mode.label}")
    }

    fun openDownloadChoice(candidate: com.applemusicoffline.app.data.TelegramBotCandidate, query: String) {
        _ui.update { it.copy(downloadChoiceCandidate = candidate to query) }
    }

    fun closeDownloadChoice() {
        _ui.update { it.copy(downloadChoiceCandidate = null) }
    }

    /** Tucks the Telegram results sheet down into the persistent bottom dash handle without losing state! */
    fun minimizeTgMatchPicker() {
        _ui.update { it.copy(tgMatchPickerExpanded = false) }
    }

    /** Pulls the tucked Telegram results sheet right back up to the exact same state & scroll position! */
    fun expandTgMatchPicker() {
        if (_ui.value.tgMatchPickerTrack != null) {
            _ui.update { it.copy(tgMatchPickerExpanded = true) }
        }
    }

    fun closeTgMatchPicker() {
        _ui.update {
            it.copy(
                tgMatchPickerTrack = null,
                tgMatchPickerCandidates = emptyList(),
                tgMatchPickerQuery = "",
                tgMatchPickerLoading = false,
                tgMatchPickerStatus = null,
                tgMatchPickerExpanded = false
            )
        }
    }

    fun closeTgQueryBuilder() {
        _ui.update { it.copy(tgQueryBuilderTrack = null) }
    }

    /**
     * Step 1 when Telegram Real Audio Mode is ON:
     * Opens the familiar checkbox Query Builder (Song Name checked by default, Year, Music Director,
     * Artist, Movie/Album) using Apple Music's accurate metadata!
     */
    fun playGlobalTrackViaTelegram(track: com.applemusicoffline.app.data.GlobalTrack) {
        val bot = _ui.value.telegramChannelConfig.cleanDownloadBot
            .ifBlank { _ui.value.telegramConfig.cleanUsername }
            .ifBlank { _ui.value.telegramChannelConfig.cleanStreamBot }
        if (bot.isBlank()) {
            showToast("Set your Telegram bot username in Settings → Download Bot first.")
            return
        }
        if (com.applemusicoffline.app.data.TdlibManager.authState.value !is com.applemusicoffline.app.data.TdlibAuthState.Ready) {
            com.applemusicoffline.app.data.TdlibManager.initialize(app)
            showToast("Sign in to Telegram MTProto in Settings → Telegram Real Audio Mode first.")
            return
        }
        _ui.update { it.copy(tgQueryBuilderTrack = track) }
    }

    /**
     * Step 2: Sends the user-selected checkbox query to the configured Telegram bot via MTProto TDLib
     * and opens the neat Results Sheet with `Standard` | `Hi-Res` tabs, `Play`, and `Download` options!
     */
    fun submitTgQueryToBot(
        track: com.applemusicoffline.app.data.GlobalTrack,
        builtQuery: String,
        overrideBot: String? = null
    ) {
        val bot = overrideBot?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
            ?: _ui.value.telegramChannelConfig.cleanDownloadBot
                .ifBlank { _ui.value.telegramConfig.cleanUsername }
                .ifBlank { _ui.value.telegramChannelConfig.cleanStreamBot }
        val q = builtQuery.trim().ifBlank { track.title }
        playback.pauseLocalPlayback()
        _ui.update {
            it.copy(
                tgQueryBuilderTrack = null,
                tgMatchPickerTrack = track,
                tgMatchPickerCandidates = emptyList(),
                tgMatchPickerQuery = q,
                tgMatchPickerBot = bot,
                tgMatchPickerLoading = true,
                tgMatchPickerStatus = "Searching @$bot for \"$q\"…",
                tgMatchPickerExpanded = true
            )
        }
        viewModelScope.launch {
            val res = com.applemusicoffline.app.data.TdlibManager.searchBotForAudio(
                context = app,
                botUsername = bot,
                query = q,
                expectedDurationSec = (track.durationMs / 1000L).toInt().takeIf { it > 0 }
            )
            // Ignore stale results if user already switched to another bot while this one was running!
            if (_ui.value.tgMatchPickerBot.equals(bot, ignoreCase = true) &&
                _ui.value.tgMatchPickerQuery == q
            ) {
                _ui.update {
                    it.copy(
                        tgMatchPickerLoading = false,
                        tgMatchPickerCandidates = res.candidates,
                        tgMatchPickerStatus = res.statusMessage
                    )
                }
            }
        }
    }

    private var activeTdlibPlayJob: kotlinx.coroutines.Job? = null
    private val tdlibPlayNonce = java.util.concurrent.atomic.AtomicLong(0L)

    /** Refreshes the open Telegram bot results drawer from chat history WITHOUT resending the query! */
    fun refreshTgResults() {
        val track = _ui.value.tgMatchPickerTrack ?: return
        val query = _ui.value.tgMatchPickerQuery.ifBlank { track.title }
        val bot = _ui.value.tgMatchPickerBot.ifBlank { _ui.value.telegramChannelConfig.cleanDownloadBot }
        if (bot.isBlank()) {
            showToast("Select a Telegram bot first.")
            return
        }
        _ui.update { it.copy(tgMatchPickerLoading = true, tgMatchPickerStatus = "Checking @$bot for new results…") }
        viewModelScope.launch {
            val res = com.applemusicoffline.app.data.TdlibManager.refreshLatestBotResults(
                context = app,
                botUsername = bot,
                query = query,
                expectedDurationSec = (track.durationMs / 1000L).toInt().takeIf { it > 0 }
            )
            _ui.update {
                it.copy(
                    tgMatchPickerLoading = false,
                    tgMatchPickerCandidates = if (res.candidates.isNotEmpty()) res.candidates else it.tgMatchPickerCandidates,
                    tgMatchPickerStatus = res.statusMessage
                )
            }
            if (res.candidates.isNotEmpty()) {
                val hasHiRes = res.candidates.any { c -> com.applemusicoffline.app.data.TdlibManager.matchesQualityMode(c, com.applemusicoffline.app.data.RealAudioQualityMode.HI_RES) }
                val hasStd = res.candidates.any { c -> com.applemusicoffline.app.data.TdlibManager.matchesQualityMode(c, com.applemusicoffline.app.data.RealAudioQualityMode.STANDARD) }
                if (_ui.value.realAudioQualityMode == com.applemusicoffline.app.data.RealAudioQualityMode.HI_RES && !hasHiRes && hasStd) {
                    _ui.update { it.copy(realAudioQualityMode = com.applemusicoffline.app.data.RealAudioQualityMode.STANDARD) }
                } else if (_ui.value.realAudioQualityMode == com.applemusicoffline.app.data.RealAudioQualityMode.STANDARD && !hasStd && hasHiRes) {
                    _ui.update { it.copy(realAudioQualityMode = com.applemusicoffline.app.data.RealAudioQualityMode.HI_RES) }
                }
            }
        }
    }

    /** Switches the active bot inside the Telegram results drawer and re-runs the exact same query! */
    fun switchTgResultBot(botUsername: String) {
        val clean = botUsername.trim().removePrefix("@")
        if (clean.isBlank()) return
        val curCfg = _ui.value.telegramChannelConfig
        val updatedBots = (listOf(clean) + curCfg.downloadBots).distinctBy { it.lowercase() }
        val updatedCfg = curCfg.copy(downloadBotUsername = clean, downloadBots = updatedBots)
        com.applemusicoffline.app.data.TelegramChannelStore.saveConfig(app, updatedCfg)
        _ui.update { it.copy(telegramChannelConfig = updatedCfg) }
        val track = _ui.value.tgMatchPickerTrack ?: return
        val query = _ui.value.tgMatchPickerQuery.ifBlank { track.title }
        submitTgQueryToBot(track = track, builtQuery = query, overrideBot = clean)
    }

    private val activeTgTransferKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val activeLocalDlKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private fun normTransferTitleKey(raw: String): String =
        SmartMetadataScanner.cleanSongTitleOnly(raw).ifBlank { raw }
            .lowercase()
            .replace(Regex("""[^a-z0-9]"""), "")

    /**
     * Plays & allows seeking the COMPLETE Telegram song straight through our local TDLib Range proxy
     * BEFORE downloading it to the device! Preserves Apple Music metadata/artwork when provided.
     * Never falls back to Apple Music demo audio.
     */
    fun playTelegramBotCandidate(
        candidate: com.applemusicoffline.app.data.TelegramBotCandidate,
        currentQuery: String,
        appleTrackMeta: com.applemusicoffline.app.data.GlobalTrack? = _ui.value.tgMatchPickerTrack
    ) {
        // Immediately stop any active OR buffering Apple/JioSaavn Demo preview so both NEVER play together!
        com.applemusicoffline.app.playback.ActivePreviewAudioBridge.stopActiveDemoPreview()

        // If tapping the currently playing/paused candidate, toggle Play/Pause & open Now Playing!
        if (_ui.value.activeTdlibCandidateId == candidate.id &&
            playback.state.value.currentSong?.relativePath?.startsWith("Telegram MTProto Stream", ignoreCase = true) == true
        ) {
            playback.togglePlayPause()
            _ui.update { it.copy(showNowPlaying = true) }
            return
        }
        // Cancel any previous in-flight Telegram bot resolve & immediately pause/abort the old stream
        // so Song 1 NEVER plays over Song 2 or falsely lights up Song 2's Pause/Playing button!
        activeTdlibPlayJob?.cancel()
        val myNonce = tdlibPlayNonce.incrementAndGet()
        playback.stopForIncomingTdlibSwitch()
        val displayTitle = appleTrackMeta?.title ?: candidate.title
        // KEEP the Standard | Hi-Res results drawer intact underneath so closing Now Playing returns right here!
        _ui.update {
            it.copy(
                activeTdlibResolvingId = candidate.id,
                activeTdlibCandidateId = candidate.id
            )
        }
        showToast("Opening full-length stream for \"$displayTitle\"…")
        activeTdlibPlayJob = viewModelScope.launch {
            val resolved = if (candidate.isInlineButton) {
                val (r, msg) = com.applemusicoffline.app.data.TdlibManager.clickInlineCandidateAndAwaitAudio(
                    candidate = candidate,
                    originalQuery = currentQuery
                )
                if (myNonce != tdlibPlayNonce.get()) return@launch
                if (r == null) {
                    playback.clearTdlibBufferingState()
                    _ui.update { it.copy(activeTdlibResolvingId = null, activeTdlibCandidateId = null) }
                    com.applemusicoffline.app.data.CloudUploadNotifier.showError(app, displayTitle, "Telegram Bot Error", msg)
                    showToast(msg)
                    return@launch
                }
                r
            } else candidate
            if (myNonce != tdlibPlayNonce.get()) return@launch

            activeTdlibPlayingCandidate = Triple(resolved, currentQuery, appleTrackMeta)

            val fileId = resolved.tdlibFileId ?: run {
                val err = "Bot did not return a playable Telegram file."
                playback.clearTdlibBufferingState()
                _ui.update { it.copy(activeTdlibResolvingId = null, activeTdlibCandidateId = null) }
                com.applemusicoffline.app.data.CloudUploadNotifier.showError(app, displayTitle, "Telegram Playback Error", err)
                showToast(err)
                return@launch
            }
            if (resolved.audioSpec.extension in setOf("dsf", "dff", "wv")) {
                val err = "${resolved.audioSpec.codec} requires an external decoder — download it to keep untouched."
                playback.clearTdlibBufferingState()
                _ui.update { it.copy(activeTdlibResolvingId = null, activeTdlibCandidateId = null) }
                com.applemusicoffline.app.data.CloudUploadNotifier.showError(app, displayTitle, "Unsupported Format", err)
                showToast(err)
                return@launch
            }
            val proxyUrl = com.applemusicoffline.app.data.TdlibStreamProxy.prepareStreamUrl(
                fileId = fileId,
                expectedSize = resolved.fileSizeBytes,
                mimeType = resolved.mimeType
            )
            if (myNonce != tdlibPlayNonce.get()) return@launch
            if (proxyUrl == null) {
                val err = "Could not start TDLib stream proxy — check Telegram connection."
                playback.clearTdlibBufferingState()
                _ui.update { it.copy(activeTdlibResolvingId = null, activeTdlibCandidateId = null) }
                com.applemusicoffline.app.data.CloudUploadNotifier.showError(app, displayTitle, "Telegram Stream Error", err)
                showToast(err)
                return@launch
            }
            val artUri = appleTrackMeta?.artworkUrl?.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) }
                ?: android.net.Uri.EMPTY
            val activeBotName = _ui.value.tgMatchPickerBot
                .ifBlank { _ui.value.telegramChannelConfig.cleanDownloadBot }
                .ifBlank { _ui.value.telegramConfig.cleanUsername }
                .trim()
                .removePrefix("@")
            val streamSong = Song(
                id = -(fileId.toLong() + 800_000L),
                title = appleTrackMeta?.title ?: resolved.title,
                artist = appleTrackMeta?.artist ?: resolved.artist.ifBlank { "Telegram Audio" },
                albumArtist = appleTrackMeta?.artist ?: resolved.artist.ifBlank { "Telegram Audio" },
                album = appleTrackMeta?.album?.ifBlank { resolved.audioSpec.shortBadge() } ?: resolved.audioSpec.shortBadge(),
                albumId = -800_001L,
                genre = if (_ui.value.realAudioQualityMode == com.applemusicoffline.app.data.RealAudioQualityMode.HI_RES) "Hi-Res" else "Standard",
                year = appleTrackMeta?.year ?: 0,
                trackNumber = 0,
                durationMs = appleTrackMeta?.durationMs?.takeIf { it > 0L } ?: (resolved.durationSec.toLong() * 1000L),
                sizeBytes = resolved.fileSizeBytes,
                dateAddedSec = System.currentTimeMillis() / 1000L,
                dateModifiedSec = System.currentTimeMillis() / 1000L,
                mimeType = resolved.mimeType.ifBlank { "audio/mpeg" },
                displayName = resolved.fileName,
                relativePath = if (activeBotName.isNotBlank()) "Telegram MTProto Stream/@$activeBotName" else "Telegram MTProto Stream/",
                dataPath = "",
                bitrateKbps = resolved.audioSpec.bitrateKbps,
                uri = android.net.Uri.parse(proxyUrl),
                albumArtUri = artUri,
                isCloudStream = true,
                cloudProvider = "telegram"
            )
            if (myNonce != tdlibPlayNonce.get()) return@launch
            playback.playTdlibStreamUrl(streamSong, fileId, proxyUrl)
            // Open the single full-screen Apple Music player with Play/Pause, Next, and Download!
            _ui.update { it.copy(activeTdlibResolvingId = null, showNowPlaying = true) }
        }
    }

    /**
     * Option 2 of the Download button:
     *  1. Downloads the FULL audio file via TDLib MTProto (no 20 MB limit) in background with progress notification.
     *  2. Applies the real Apple Music title, artist, album, year & HD cover metadata.
     *  3. Uploads it to your Private Telegram Channel via `TelegramChannelStore.uploadSongToTelegram`
     *     (auto-splitting >18 MB files cleanly into parts so your Bot API streaming bot notices it!).
     *  4. Automatically publishes all part `file_id`s + metadata + cover URL to Firebase when Owner mode is ON!
     */
    fun transferCandidateToTelegramChannel(candidate: com.applemusicoffline.app.data.TelegramBotCandidate, currentQuery: String) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            _ui.update { it.copy(downloadChoiceCandidate = null) }
            showToast("You don't have permission to send to the owner's Telegram channel.")
            return
        }
        val appleMeta = _ui.value.tgMatchPickerTrack
        _ui.update { it.copy(downloadChoiceCandidate = null) }
        val cfg = _ui.value.telegramChannelConfig
        if (cfg.streamBotToken.isBlank() || cfg.streamChannelId.isBlank()) {
            showToast("Set your Streaming Bot Token & Private Channel ID (-100…) in Settings → Telegram first.")
            return
        }
        val title = appleMeta?.title ?: candidate.title
        val candKey = "cand:${candidate.id}"
        val songKey = "song:${normTransferTitleKey(title)}"
        val alreadyUploading = _ui.value.cloudUploadQueue.any {
            it.destination == "Telegram Channel" &&
                it.status == "UPLOADING" &&
                normTransferTitleKey(it.title) == normTransferTitleKey(title)
        }
        val alreadyCompleted = _ui.value.cloudUploadQueue.any {
            it.destination == "Telegram Channel" &&
                it.status == "COMPLETED" &&
                normTransferTitleKey(it.title) == normTransferTitleKey(title)
        }
        val addedCand = !alreadyUploading && activeTgTransferKeys.add(candKey)
        val addedSong = addedCand && (songKey.length <= 6 || activeTgTransferKeys.add(songKey))
        if (!addedCand || !addedSong) {
            if (addedCand) activeTgTransferKeys.remove(candKey)
            showToast("\"$title\" is already transferring to Telegram.")
            return
        }
        if (alreadyCompleted) {
            val existingTg = com.applemusicoffline.app.data.TelegramChannelStore.loadCachedSongs(app)
                .firstOrNull { normTransferTitleKey(it.title) == normTransferTitleKey(title) }
            val existingIsLossless = existingTg?.isLossless == true
            val incomingIsLossless = candidate.audioSpec.isLosslessContainer
            if (existingTg == null || existingIsLossless || !incomingIsLossless) {
                activeTgTransferKeys.remove(candKey)
                if (songKey.length > 6) activeTgTransferKeys.remove(songKey)
                showToast("\"$title\" is already saved to Telegram.")
                return
            }
        }
        val notifId = uploadNotifIdGen.getAndIncrement()
        val uploadId = "tg_tr_${System.currentTimeMillis()}_$notifId"
        upsertCloudUploadItem(
            CloudUploadQueueItem(uploadId, title, "Telegram Channel", "UPLOADING", 0, "Downloading from bot…")
        )
        showToast("Saving to Telegram…")
        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, title, "Telegram Channel", 0)

        uploadScope.launch {
            try {
            val resolved = if (candidate.isInlineButton) {
                val (r, msg) = com.applemusicoffline.app.data.TdlibManager.clickInlineCandidateAndAwaitAudio(
                    candidate = candidate,
                    originalQuery = currentQuery
                )
                if (r == null) {
                    upsertCloudUploadItem(CloudUploadQueueItem(uploadId, title, "Telegram Channel", "FAILED", 0, msg))
                    com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, title, "Telegram Channel", false, msg)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { showToast(msg) }
                    return@launch
                }
                r
            } else candidate

            val fileId = resolved.tdlibFileId ?: run {
                val err = "Bot did not return a downloadable file."
                upsertCloudUploadItem(CloudUploadQueueItem(uploadId, title, "Telegram Channel", "FAILED", 0, err))
                com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, title, "Telegram Channel", false, err)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { showToast(err) }
                return@launch
            }

            // Stage 1 (0–50%): Full MTProto download (NO 20 MB limit!)
            val (fullFile, dlErr) = com.applemusicoffline.app.data.TdlibManager.downloadFullFileForTransfer(
                fileId = fileId,
                expectedSize = resolved.fileSizeBytes
            ) { pct ->
                upsertCloudUploadItem(CloudUploadQueueItem(uploadId, title, "Telegram Channel", "UPLOADING", pct / 2, "Downloading from bot ($pct%)"))
                com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, title, "Downloading from bot", pct / 2)
            }
            if (fullFile == null) {
                val err = dlErr ?: "Download failed"
                upsertCloudUploadItem(CloudUploadQueueItem(uploadId, title, "Telegram Channel", "FAILED", 0, err))
                com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, title, "Telegram Channel", false, err)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { showToast(err) }
                return@launch
            }

            val spec = com.applemusicoffline.app.data.AudioQualityAnalyzer.analyzeFile(fullFile)
            val ext = resolved.fileName.substringAfterLast('.', "").lowercase()
                .ifBlank { spec.extension.ifBlank { "flac" } }
            val safeFileName = "${SmartMetadataScanner.toTitleCaseMetadata(title).replace(Regex("""[\\/:*?"<>|]"""), "_")}.$ext"

            // Cache Apple Music HD cover locally if available so upload embeds crisp album artwork!
            var artUri = android.net.Uri.EMPTY
            var tmpArtFile: java.io.File? = null
            var cleanTaggedSingle: java.io.File? = null
            try {
            appleMeta?.artworkUrl?.takeIf { it.startsWith("https://") }?.let { artUrl ->
                runCatching {
                    val tmpArt = java.io.File(app.cacheDir, "tg_transfer_art_${System.nanoTime()}.jpg")
                    java.net.URL(artUrl).openStream().use { inp -> tmpArt.outputStream().use { out -> inp.copyTo(out) } }
                    if (tmpArt.exists() && tmpArt.length() > 1024L) {
                        tmpArtFile = tmpArt
                        artUri = android.net.Uri.fromFile(tmpArt)
                    } else {
                        tmpArt.delete()
                    }
                }
            }

            val cleanMovie = SmartMetadataScanner.cleanMovieName(appleMeta?.album.orEmpty())
                .ifBlank { appleMeta?.album.orEmpty() }
            val cleanGenre = appleMeta?.genre?.takeIf { it.isNotBlank() } ?: "Music"

            val rawTempSong = Song(
                id = -(fileId.toLong() + 700_000L),
                title = SmartMetadataScanner.toTitleCaseMetadata(title),
                artist = SmartMetadataScanner.toTitleCaseMetadata(appleMeta?.artist ?: resolved.artist.ifBlank { "Unknown Artist" }),
                albumArtist = SmartMetadataScanner.toTitleCaseMetadata(appleMeta?.musicDirectorHint ?: appleMeta?.artist ?: resolved.artist),
                album = cleanMovie,
                albumId = -700_001L,
                genre = cleanGenre,
                year = appleMeta?.year ?: 0,
                trackNumber = 0,
                durationMs = appleMeta?.durationMs?.takeIf { it > 0L } ?: spec.durationMs,
                sizeBytes = fullFile.length(),
                dateAddedSec = System.currentTimeMillis() / 1000L,
                dateModifiedSec = System.currentTimeMillis() / 1000L,
                mimeType = resolved.mimeType.ifBlank { if (ext == "flac") "audio/flac" else "audio/mpeg" },
                displayName = safeFileName,
                relativePath = "Transfer/",
                dataPath = fullFile.absolutePath,
                bitrateKbps = spec.bitrateKbps,
                uri = android.net.Uri.fromFile(fullFile),
                albumArtUri = artUri
            )

            // Stage 1.5: Strip old Telegram bot metadata & save clean JioSaavn/Apple Music Movie Name & Genre INSIDE the single song file FIRST!
            cleanTaggedSingle = com.applemusicoffline.app.data.AudioTagEmbedder.createTaggedCopyIfSupported(
                context = app,
                song = rawTempSong,
                composer = appleMeta?.musicDirectorHint,
                replaceAllTags = true
            )
            val fileToUpload = cleanTaggedSingle?.takeIf { it.exists() && it.length() > 1024L } ?: fullFile
            val tempSong = rawTempSong.copy(
                sizeBytes = fileToUpload.length(),
                dataPath = fileToUpload.absolutePath,
                uri = android.net.Uri.fromFile(fileToUpload)
            )

            // Stage 2 (50–100%): Upload sequentially via `channelUploadMutex` so multiple queued bot transfers
            // never saturate mobile uplink or trigger Telegram HTTP 429 / Connection reset!
            val (pauseFlag, cancelFlag) = registerUploadControl(uploadId)
            val (upOk, upMsg) = try {
                channelUploadMutex.withLock {
                    updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, 50, "Sending to Channel & Firebase (0%)")
                    com.applemusicoffline.app.data.TelegramChannelStore.uploadSongToTelegram(
                        context = app,
                        song = tempSong,
                        skipReTag = cleanTaggedSingle != null,
                        isPaused = { pauseFlag.get() },
                        isCancelled = { cancelFlag.get() },
                        onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
                    ) { pct ->
                        val mapped = 50 + (pct / 2)
                        updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, mapped, "Sending to Channel & Firebase ($pct%)")
                        if (!pauseFlag.get() && !cancelFlag.get()) {
                            com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, title, "Sending to Channel & Firebase", mapped)
                        }
                    }
                }
            } finally {
                cleanupUploadControl(uploadId)
            }
            val wasCancelled = cancelFlag.get() || (!upOk && upMsg.equals("Cancelled", ignoreCase = true))
            val finalMsg = if (upOk && com.applemusicoffline.app.data.TelegramChannelStore.findExistingMatch(app, tempSong) != null) {
                "Verified in Telegram ✓"
            } else upMsg
            upsertCloudUploadItem(
                CloudUploadQueueItem(
                    id = uploadId,
                    title = title,
                    destination = "Telegram Channel",
                    status = when {
                        upOk -> "COMPLETED"
                        wasCancelled -> "CANCELLED"
                        else -> "FAILED"
                    },
                    progressPct = if (upOk) 100 else 0,
                    message = if (wasCancelled) "Cancelled" else finalMsg
                )
            )
            com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(
                app,
                notifId,
                title,
                "Telegram & Firebase",
                upOk,
                if (wasCancelled) "Cancelled" else finalMsg
            )
            if (upOk) {
                repository.refreshMetadataOnly()
                autoClearMatchingRequests(tempSong)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showToast(
                    when {
                        upOk -> "Saved to Telegram ✓"
                        wasCancelled -> "Upload cancelled"
                        else -> finalMsg
                    }
                )
            }
            } finally {
                runCatching { tmpArtFile?.delete() }
                runCatching { cleanTaggedSingle?.delete() }
                com.applemusicoffline.app.data.TdlibManager.markTransferPathActive(fullFile.absolutePath, false)
                runCatching {
                    com.applemusicoffline.app.data.TdlibManager.deleteTdlibCachedFile(fileId)
                    com.applemusicoffline.app.data.TdlibManager.trimTdlibTempFiles(app, maxBytes = 80L * 1024L * 1024L)
                }
            }
            } finally {
                activeTgTransferKeys.remove(candKey)
                if (songKey.length > 6) activeTgTransferKeys.remove(songKey)
            }
        }
    }

    fun openDownloadQueueSheet() = _ui.update { it.copy(showDownloadQueueSheet = true) }
    fun closeDownloadQueueSheet() = _ui.update { it.copy(showDownloadQueueSheet = false) }

    fun pauseQueuedDownload(id: Long) = downloadQueueManager.pause(id)
    fun resumeQueuedDownload(id: Long) = downloadQueueManager.resume(id)
    fun cancelQueuedDownload(id: Long) = downloadQueueManager.cancel(id)
    fun retryQueuedDownload(id: Long) = downloadQueueManager.retry(id)
    fun removeQueuedDownload(id: Long) = downloadQueueManager.remove(id)
    fun clearCompletedDownloads() = downloadQueueManager.clearCompleted()

    fun searchTelegramBotForRealAudio(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) {
            _ui.update { it.copy(tgBotSearchResults = emptyList(), isSearchingTgBot = false, tgBotSearchStatus = null) }
            return
        }
        val bot = _ui.value.telegramChannelConfig.cleanDownloadBot
            .ifBlank { _ui.value.telegramConfig.cleanUsername }
            .ifBlank { _ui.value.telegramChannelConfig.cleanStreamBot }
        if (bot.isBlank()) {
            _ui.update {
                it.copy(
                    isSearchingTgBot = false,
                    tgBotSearchResults = emptyList(),
                    tgBotSearchStatus = "Configure your Telegram bot username in Settings → Download Bot first."
                )
            }
            return
        }
        if (com.applemusicoffline.app.data.TdlibManager.authState.value !is com.applemusicoffline.app.data.TdlibAuthState.Ready) {
            com.applemusicoffline.app.data.TdlibManager.initialize(app)
            _ui.update {
                it.copy(
                    isSearchingTgBot = false,
                    tgBotSearchResults = emptyList(),
                    tgBotSearchStatus = "Sign in to Telegram MTProto in Settings → Telegram Real Audio Mode to search @$bot."
                )
            }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isSearchingTgBot = true, tgBotSearchStatus = "Searching @$bot via MTProto…") }
            val res = com.applemusicoffline.app.data.TdlibManager.searchBotForAudio(app, bot, clean)
            _ui.update {
                it.copy(
                    isSearchingTgBot = false,
                    tgBotSearchResults = res.candidates,
                    tgBotSearchStatus = res.statusMessage
                )
            }
        }
    }

    fun selectTelegramBotCandidate(candidate: com.applemusicoffline.app.data.TelegramBotCandidate, currentQuery: String) {
        val appleMeta = _ui.value.tgMatchPickerTrack ?: activeTdlibPlayingCandidate?.third
        _ui.update { it.copy(downloadChoiceCandidate = null) }
        val title = appleMeta?.title ?: candidate.title
        if (!candidate.isInlineButton) {
            val (_, msg) = downloadQueueManager.enqueue(candidate, appleMeta)
            showToast(msg)
            _ui.update { it.copy(showDownloadQueueSheet = true) }
            return
        }
        val candKey = "cand:${candidate.id}"
        val songKey = "song:${normTransferTitleKey(title)}"
        val addedCand = activeLocalDlKeys.add(candKey)
        val addedSong = addedCand && (songKey.length <= 6 || activeLocalDlKeys.add(songKey))
        if (!addedCand || !addedSong) {
            if (addedCand) activeLocalDlKeys.remove(candKey)
            showToast("\"$title\" is already being queued for download.")
            return
        }
        showToast("Downloading song…")
        viewModelScope.launch {
            try {
                val (resolved, msg) = com.applemusicoffline.app.data.TdlibManager.clickInlineCandidateAndAwaitAudio(
                    candidate = candidate,
                    originalQuery = currentQuery
                )
                if (resolved == null) {
                    com.applemusicoffline.app.data.CloudUploadNotifier.showError(app, title, "Telegram Download Error", msg)
                    showToast(msg)
                    return@launch
                }
                val (_, qMsg) = downloadQueueManager.enqueue(resolved, appleMeta)
                showToast(qMsg)
                _ui.update { it.copy(showDownloadQueueSheet = true) }
            } finally {
                activeLocalDlKeys.remove(candKey)
                if (songKey.length > 6) activeLocalDlKeys.remove(songKey)
            }
        }
    }

    fun playCompletedQueuedDownload(item: com.applemusicoffline.app.data.MusicDatabase.StoredDownloadItem) {
        val path = item.localPath ?: return
        // Handle Android 10+ MediaStore content:// URIs saved by Scoped Storage!
        if (path.startsWith("content://")) {
            val contentUri = android.net.Uri.parse(path)
            val existing = repository.songs.value.firstOrNull { it.uri == contentUri }
            val toPlay = existing ?: Song(
                id = -(item.id + 900_000L),
                title = item.title,
                artist = item.artist.ifBlank { "Telegram Hi-Res" },
                albumArtist = item.artist.ifBlank { "Telegram Hi-Res" },
                album = "Telegram Hi-Res",
                albumId = -900_001L,
                genre = item.verifiedTier.orEmpty().ifBlank { "Music" },
                year = 0,
                trackNumber = 0,
                durationMs = 0L,
                sizeBytes = item.totalBytes,
                dateAddedSec = System.currentTimeMillis() / 1000L,
                dateModifiedSec = System.currentTimeMillis() / 1000L,
                mimeType = item.mimeType.ifBlank { "audio/flac" },
                displayName = item.fileName,
                relativePath = "Music/Telegram Hi-Res/",
                dataPath = "",
                bitrateKbps = 0,
                uri = contentUri,
                albumArtUri = android.net.Uri.EMPTY
            )
            playback.playSongNow(toPlay)
            _ui.update { it.copy(showDownloadQueueSheet = false, showNowPlaying = true) }
            return
        }
        val file = java.io.File(path)
        if (!file.exists()) {
            showToast("Downloaded file was moved or deleted.")
            return
        }
        val spec = com.applemusicoffline.app.data.AudioQualityAnalyzer.analyzeFile(file)
        if (!spec.nativeDecoderSupported) {
            showToast(spec.note.ifBlank { "${spec.codec} requires an external decoder (original file preserved untouched)." })
            return
        }
        val existing = repository.songs.value.firstOrNull { it.dataPath.equals(path, ignoreCase = true) }
        val toPlay = existing ?: Song(
            id = -(item.id + 900_000L),
            title = item.title,
            artist = item.artist.ifBlank { "Telegram Hi-Res" },
            albumArtist = item.artist.ifBlank { "Telegram Hi-Res" },
            album = "Telegram Hi-Res",
            albumId = -900_001L,
            genre = spec.tier.label,
            year = 0,
            trackNumber = 0,
            durationMs = spec.durationMs,
            sizeBytes = file.length(),
            dateAddedSec = System.currentTimeMillis() / 1000L,
            dateModifiedSec = file.lastModified() / 1000L,
            mimeType = item.mimeType.ifBlank { "audio/flac" },
            displayName = file.name,
            relativePath = "Music/Telegram Hi-Res/",
            dataPath = file.absolutePath,
            bitrateKbps = spec.bitrateKbps,
            uri = android.net.Uri.fromFile(file),
            albumArtUri = android.net.Uri.EMPTY
        )
        _ui.update { it.copy(showDownloadQueueSheet = false) }
        playback.playSongNow(toPlay)
    }

    fun syncFirebaseCatalog(silent: Boolean = false) {
        if (_ui.value.isSyncingFirebase) return
        viewModelScope.launch {
            _ui.update { it.copy(isSyncingFirebase = true, lastFirebaseMessage = "Syncing from Firebase…") }
            val uStatus = com.applemusicoffline.app.data.FirebaseCatalogStore.syncMyUserProfile(app)
            if (uStatus == "revoked") {
                _ui.update { it.copy(isSyncingFirebase = false) }
                enforceRemoteRevocationWipe()
                return@launch
            }
            val beforeCount = _ui.value.firebaseConfig.lastSyncCount
            val res = com.applemusicoffline.app.data.FirebaseCatalogStore.syncCatalogFromFirebase(app)
            val refreshedCfg = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app)
            val refreshedLinks = com.applemusicoffline.app.data.FirebaseCatalogStore.loadManualDiscoverLinks(app)
            if (res.ok) repository.refreshMetadataOnly()
            val finalMsg = if (uStatus == "denied") {
                "${res.message} (Enable /users write rule)"
            } else {
                res.message
            }
            _ui.update {
                it.copy(
                    firebaseConfig = refreshedCfg,
                    manualDiscoverLinks = refreshedLinks,
                    isSyncingFirebase = false,
                    lastFirebaseMessage = finalMsg
                )
            }
            if (!silent || (res.ok && res.songCount != beforeCount) || uStatus == "denied") {
                showToast(finalMsg)
            }
        }
    }

    fun pushAllTelegramSongsToFirebase() {
        viewModelScope.launch {
            _ui.update { it.copy(isSyncingFirebase = true, lastFirebaseMessage = "AI organizing & publishing songs to Firebase…") }
            val res = com.applemusicoffline.app.data.FirebaseCatalogStore.pushAllTelegramSongsToFirebase(
                context = app,
                geminiApiKey = _ui.value.geminiApiKey,
                selectedGeminiModel = _ui.value.selectedGeminiModel,
                onProgress = { msg -> _ui.update { it.copy(lastFirebaseMessage = msg) } }
            )
            val refreshedCfg = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app)
            _ui.update {
                it.copy(
                    firebaseConfig = refreshedCfg,
                    isSyncingFirebase = false,
                    lastFirebaseMessage = res.message
                )
            }
            showToast(res.message)
        }
    }

    fun copyFirebaseShareHash(publicApiKey: String, includeBotToken: Boolean) {
        val cfg = _ui.value.firebaseConfig
        if (!cfg.isConfigured) {
            showToast("Save your Firebase Database URL first!")
            return
        }
        val botToken = if (includeBotToken) _ui.value.telegramChannelConfig.streamBotToken else ""
        val encoded = com.applemusicoffline.app.data.FirebaseCatalogStore.encodePublicShareBundle(
            com.applemusicoffline.app.data.PublicShareBundle(
                databaseUrl = cfg.cleanBaseUrl,
                publicApiKey = publicApiKey.trim(),
                streamBotToken = botToken
            )
        )
        com.applemusicoffline.app.data.GlobalMusicClient.copyToClipboard(app, "Music Cloud Share Code", encoded)
        showToast("Copied encoded Read-Only hash code (Owner secret excluded) ✓")
    }

    fun exportFirebaseShareFile(publicApiKey: String, includeBotToken: Boolean) {
        val cfg = _ui.value.firebaseConfig
        if (!cfg.isConfigured) {
            showToast("Save your Firebase Database URL first!")
            return
        }
        val botToken = if (includeBotToken) _ui.value.telegramChannelConfig.streamBotToken else ""
        val encoded = com.applemusicoffline.app.data.FirebaseCatalogStore.encodePublicShareBundle(
            com.applemusicoffline.app.data.PublicShareBundle(
                databaseUrl = cfg.cleanBaseUrl,
                publicApiKey = publicApiKey.trim(),
                streamBotToken = botToken
            )
        )
        runCatching {
            val file = com.applemusicoffline.app.data.FirebaseCatalogStore.createShareFile(app, encoded)
            val shareUri = androidx.core.content.FileProvider.getUriForFile(
                app,
                "${app.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                putExtra(Intent.EXTRA_SUBJECT, "Music Cloud Access Pack (.amocloud)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, "Share Public Access File").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            showToast("Could not export share file: ${it.message}")
        }
    }

    fun importFirebaseShareCode(rawCode: String) {
        val decoded = com.applemusicoffline.app.data.FirebaseCatalogStore.decodePublicShareBundle(rawCode)
        if (decoded == null) {
            showToast("Invalid hash code — paste the exact AMO1:... code")
            return
        }
        val newFbCfg = com.applemusicoffline.app.data.FirebaseCatalogConfig(
            databaseUrl = decoded.databaseUrl,
            apiKeyOrToken = decoded.publicApiKey,
            mode = com.applemusicoffline.app.data.FirebaseAccessMode.PUBLIC_READ,
            lastSyncCount = _ui.value.firebaseConfig.lastSyncCount,
            isImportedMasked = true
        )
        com.applemusicoffline.app.data.FirebaseCatalogStore.saveConfig(app, newFbCfg)
        // Silently apply the bundled Telegram Bot Token if included (never shown raw on friend's screen!)
        if (decoded.streamBotToken.isNotBlank()) {
            val curTg = _ui.value.telegramChannelConfig
            val updatedTg = curTg.copy(streamBotToken = decoded.streamBotToken)
            saveTelegramChannelConfig(updatedTg)
        }
        _ui.update { it.copy(firebaseConfig = newFbCfg, lastFirebaseMessage = "Imported securely (Read-Only) · Syncing…") }
        syncMyUserProfileToFirebase(forceReactivate = true)
        syncFirebaseCatalog()
    }

    fun importFirebaseShareFileUri(uri: Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val text = runCatching {
                app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull().orEmpty()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (text.isBlank()) {
                    showToast("Could not read share file")
                } else {
                    importFirebaseShareCode(text)
                }
            }
        }
    }

    fun exportAllSettingsBackupFile(
        options: com.applemusicoffline.app.data.SettingsBackupOptions = com.applemusicoffline.app.data.SettingsBackupOptions()
    ) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val encoded = com.applemusicoffline.app.data.AppSettingsBackupManager.exportAllSettingsEncoded(app, options)
                val file = com.applemusicoffline.app.data.AppSettingsBackupManager.createBackupFile(app, encoded)
                val shareUri = androidx.core.content.FileProvider.getUriForFile(
                    app,
                    "${app.packageName}.fileprovider",
                    file
                )
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    putExtra(Intent.EXTRA_SUBJECT, "AppleMusicOffline Settings (.amo)")
                    clipData = android.content.ClipData.newRawUri("AppleMusicOffline Settings", shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(sendIntent, "Share .amo Settings File (WhatsApp, Telegram…)").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    app.startActivity(chooser)
                    showToast("Exported .amo ✓")
                }
            }.onFailure {
                showToast("Could not export .amo file: ${it.message}")
            }
        }
    }

    fun copyAllSettingsBackupCode(
        options: com.applemusicoffline.app.data.SettingsBackupOptions = com.applemusicoffline.app.data.SettingsBackupOptions()
    ) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val encoded = com.applemusicoffline.app.data.AppSettingsBackupManager.exportAllSettingsEncoded(app, options)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                com.applemusicoffline.app.data.GlobalMusicClient.copyToClipboard(app, "Settings Backup Code", encoded)
                showToast("Copied one-time settings backup code ✓")
            }
        }
    }

    fun importAllSettingsBackupText(rawText: String) {
        showToast("Verifying…")
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val res = com.applemusicoffline.app.data.AppSettingsBackupManager.restoreAllSettingsFromText(app, rawText)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (!res.ok) {
                    showToast(res.message)
                    return@withContext
                }
                finishImportSettingsBackup(res)
            }
        }
    }

    private fun finishImportSettingsBackup(res: com.applemusicoffline.app.data.BackupRestoreResult) {
        // Immediately reload every settings slice into live UI state!
        val restoredTg = com.applemusicoffline.app.data.TelegramChannelStore.loadConfig(app)
        val restoredFb = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app)
        val restoredOdAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app)
        val restoredOdConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app)
        val restoredTdCreds = com.applemusicoffline.app.data.TdlibManager.loadCredentials(app)
        val restoredRealAudio = com.applemusicoffline.app.data.TdlibManager.isRealAudioModeEnabled(app)
        _ui.update {
            it.copy(
                geminiApiKey = com.applemusicoffline.app.data.SecureKeyVault.getSecret(app, prefs, "gemini_api_key"),
                selectedGeminiModel = prefs.getString("selected_gemini_model", SmartMetadataScanner.MODEL_AUTO)
                    ?: SmartMetadataScanner.MODEL_AUTO,
                acrCloudConfig = com.applemusicoffline.app.data.AcrCloudConfig(
                    host = prefs.getString("acr_host", "").orEmpty(),
                    accessKey = prefs.getString("acr_access_key", "").orEmpty(),
                    accessSecret = prefs.getString("acr_access_secret", "").orEmpty()
                ),
                telegramConfig = com.applemusicoffline.app.data.TelegramBotConfig(
                    botUsername = prefs.getString("tg_bot_username", "").orEmpty()
                        .let { if (com.applemusicoffline.app.data.TelegramChannelStore.isLegacyDefaultBot(it)) "" else it }
                        .ifBlank { restoredTg.downloadBotUsername.ifBlank { restoredTg.streamBotUsername } },
                    botToken = com.applemusicoffline.app.data.SecureKeyVault.getSecret(app, prefs, "tg_bot_token").ifBlank { restoredTg.streamBotToken },
                    chatId = com.applemusicoffline.app.data.SecureKeyVault.getSecret(app, prefs, "tg_chat_id").ifBlank { restoredTg.streamChannelId }
                ),
                telegramChannelConfig = restoredTg,
                firebaseConfig = restoredFb,
                oneDriveAccounts = restoredOdAccounts,
                oneDriveConfig = restoredOdConfig,
                tdlibCreds = restoredTdCreds,
                telegramRealAudioMode = restoredRealAudio,
                cloudWriteAllowed = com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)
            )
        }
        showToast(res.message + " — syncing automatically…")

        // Automatically register/reactivate this user profile & sync everything right after import!
        if (res.hasFirebase && restoredFb.isConfigured) {
            syncMyUserProfileToFirebase(forceReactivate = true)
            syncFirebaseCatalog(silent = false)
        }
        if (res.hasTelegram && restoredTg.streamBotToken.isNotBlank()) {
            syncTelegramChannel(silent = false)
        }
        if (res.oneDriveCount > 0 && restoredOdAccounts.any { it.isSignedIn }) {
            syncOneDriveLibrary()
        }
        if (restoredTdCreds.isValid) {
            com.applemusicoffline.app.data.TdlibManager.initialize(app)
        }
    }

    fun importAllSettingsBackupUri(uri: Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val text = runCatching {
                app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull().orEmpty()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (text.isBlank()) {
                    showToast("Could not read backup file")
                } else {
                    importAllSettingsBackupText(text)
                }
            }
        }
    }

    fun saveTelegramChannelConfig(cfg: com.applemusicoffline.app.data.TelegramChannelConfig) {
        val prev = com.applemusicoffline.app.data.TelegramChannelStore.loadConfig(app)
        if (cfg.streamBotToken.trim() != prev.streamBotToken.trim()) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "tg_stream_token")
        }
        if (cfg.streamChannelId.trim() != prev.streamChannelId.trim()) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "tg_channel_id")
        }
        if (cfg.downloadBots != prev.downloadBots) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "download_bots_imported")
        }
        com.applemusicoffline.app.data.TelegramChannelStore.saveConfig(app, cfg)
        // Also mirror download bot & token into Global's TelegramConfig so both stay in sync!
        val syncedGlobalTg = com.applemusicoffline.app.data.TelegramBotConfig(
            botUsername = cfg.downloadBotUsername.ifBlank { cfg.streamBotUsername },
            botToken = cfg.streamBotToken,
            chatId = cfg.streamChannelId
        )
        val tgEd = prefs.edit()
            .putString("tg_bot_username", syncedGlobalTg.botUsername)
        com.applemusicoffline.app.data.SecureKeyVault.putEncrypted(app, tgEd, "tg_bot_token", syncedGlobalTg.botToken)
        com.applemusicoffline.app.data.SecureKeyVault.putEncrypted(app, tgEd, "tg_chat_id", syncedGlobalTg.chatId)
        tgEd.apply()
        _ui.update { it.copy(telegramChannelConfig = cfg, telegramConfig = syncedGlobalTg) }
        showToast("Settings saved")
    }

    fun syncTelegramChannel(silent: Boolean = false) {
        if (_ui.value.isSyncingTelegram) return
        viewModelScope.launch {
            _ui.update { it.copy(isSyncingTelegram = true, lastTelegramSyncMessage = "Syncing private channel…") }
            val res = com.applemusicoffline.app.data.TelegramChannelStore.syncChannelTracks(app)
            repository.refreshMetadataOnly()
            _ui.update {
                it.copy(
                    isSyncingTelegram = false,
                    lastTelegramSyncMessage = res.message,
                    lastTelegramSkippedDetails = res.skippedDetails
                )
            }
            if (!silent || res.newlyAdded > 0) {
                showToast(res.message)
            }
        }
    }

    fun isCloudOwner(): Boolean {
        val fb = _ui.value.firebaseConfig
        return _ui.value.cloudWriteAllowed &&
            !fb.isImportedMasked &&
            (!fb.isConfigured || fb.canWrite)
    }

    fun deleteSongFromOneDriveCloud(song: Song) {
        if (song.cloudProvider != "onedrive") return
        if (!isCloudOwner()) {
            showToast("Only the owner can delete cloud songs.")
            return
        }
        showToast("Deleting \"${song.title}\" from OneDrive…")
        viewModelScope.launch {
            val (ok, msg) = com.applemusicoffline.app.data.OneDriveStore.deleteItemFromOneDrive(app, song)
            if (ok) {
                playback.onSongDeleted(song.id)
                repository.purgeDeletedSong(song.id)
                _ui.update {
                    it.copy(
                        oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                        oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app)
                    )
                }
            }
            showToast(msg)
        }
    }

    fun clearTelegramChannelCache() {
        com.applemusicoffline.app.data.TelegramChannelStore.clearCachedSongs(app)
        repository.refreshMetadataOnly()
        _ui.update { it.copy(lastTelegramSyncMessage = "Cleared synced channel cache", lastTelegramSkippedDetails = emptyList()) }
        showToast("Cleared synced channel tracks")
    }

    fun removeTelegramCachedSong(song: Song) {
        val ok = com.applemusicoffline.app.data.TelegramChannelStore.removeCachedSong(app, song.id)
        if (ok) {
            repository.refreshMetadataOnly()
            showToast("Removed \"${song.title}\" from Telegram list")
        } else {
            showToast("Could not remove track")
        }
    }

    fun openUploadToCloud(song: Song) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud upload is disabled by the sender.")
            return
        }
        // Allow direct Telegram -> OneDrive upload without downloading to local first!
        if (song.cloudProvider == "onedrive" || song.relativePath.startsWith("Telegram MTProto Stream", ignoreCase = true)) {
            return
        }
        val tgCheck = if (!song.isCloudStream) com.applemusicoffline.app.data.TelegramChannelStore.checkQualityUpgrade(app, song) else null
        val inTgBlocked = song.isCloudStream || (tgCheck?.existing != null && !tgCheck.shouldUpgrade)
        val upgradeNote = if (tgCheck != null && tgCheck.existing != null && tgCheck.shouldUpgrade) {
            "Upgrade quality: ${tgCheck.existingLabel} → ${tgCheck.incomingLabel}"
        } else null
        val hasOdAccount = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app).any { it.isSignedIn }
        _ui.update {
            it.copy(
                actionSheetSong = null,
                uploadTargetSong = song,
                uploadInTelegram = inTgBlocked,
                uploadTelegramUpgradeNote = upgradeNote,
                uploadInOneDrive = false,
                isCheckingOneDrive = hasOdAccount,
                isUploadingToCloud = false
            )
        }
        if (hasOdAccount) {
            viewModelScope.launch {
                val live = com.applemusicoffline.app.data.OneDriveStore.isSongPresentByNameLive(app, song)
                if (live.prunedStaleCount > 0) repository.refreshMetadataOnly()
                _ui.update { state ->
                    if (state.uploadTargetSong?.id == song.id) {
                        state.copy(uploadInOneDrive = live.exists, isCheckingOneDrive = false)
                    } else state
                }
            }
        }
    }

    fun closeUploadToCloud() {
        if (_ui.value.isUploadingToCloud) return
        _ui.update { it.copy(uploadTargetSong = null, isCheckingOneDrive = false, isUploadingToCloud = false) }
    }

    private val uploadScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )
    private val channelUploadMutex = kotlinx.coroutines.sync.Mutex()
    private val uploadNotifIdGen = java.util.concurrent.atomic.AtomicInteger(4100)

    fun uploadSongToTelegramCloud(song: Song) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud upload is disabled by the sender.")
            return
        }
        // Always resolve the latest Song snapshot (URI / path / filename) in case metadata was just edited & renamed!
        val latestSong = repository.songs.value.firstOrNull { it.id == song.id } ?: song
        uploadPreparedSongToTelegram(latestSong, explicitArtUrl = "")
    }

    /**
     * Long-press "Insert" from Discovery: takes a locally downloaded song from Recently Added,
     * stamps Discovery's EXACT title/artist/album/year/cover onto it so Discovery & friends
     * immediately recognize it (hiding Request buttons!), and uploads it to Telegram + Firebase.
     */
    fun insertLocalSongForDiscoverTrack(
        targetTrack: com.applemusicoffline.app.data.GlobalTrack,
        localSong: Song
    ) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud upload is disabled.")
            return
        }
        viewModelScope.launch {
            val ext = localSong.displayName.substringAfterLast('.', "").ifBlank { "mp3" }
            val safeFileTitle = targetTrack.title.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { localSong.title }
            val downloadedArtUri = targetTrack.artworkUrl?.takeIf { it.isNotBlank() }?.let { artUrl ->
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    runCatching {
                        val dest = java.io.File(app.cacheDir, "insert_art_${System.currentTimeMillis()}.jpg")
                        val conn = (java.net.URL(artUrl).openConnection() as java.net.HttpURLConnection).apply {
                            connectTimeout = 8_000; readTimeout = 10_000
                        }
                        if (conn.responseCode in 200..299) {
                            conn.inputStream.use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
                            conn.disconnect()
                            if (dest.exists() && dest.length() > 1024L) Uri.fromFile(dest) else null
                        } else { conn.disconnect(); null }
                    }.getOrNull()
                }
            }
            val stamped = localSong.copy(
                title = targetTrack.title.trim().ifBlank { localSong.title },
                artist = targetTrack.artist.trim().ifBlank { localSong.artist },
                albumArtist = targetTrack.artist.trim().ifBlank { localSong.albumArtist },
                album = targetTrack.album.trim().ifBlank { localSong.album },
                year = targetTrack.year ?: localSong.year,
                genre = localSong.genre.ifBlank { "Music" },
                displayName = "$safeFileTitle.$ext",
                albumArtUri = downloadedArtUri ?: localSong.albumArtUri
            )
            uploadPreparedSongToTelegram(stamped, explicitArtUrl = targetTrack.artworkUrl.orEmpty(), forceReplace = true)
        }
    }

    /**
     * Long-press "Insert" from Discovery when picking a raw audio file directly from the phone folder.
     */
    fun linkExistingTelegramSongToDiscoverTrack(
        targetTrack: com.applemusicoffline.app.data.GlobalTrack,
        cloudSong: Song
    ) {
        val updatedLinks = com.applemusicoffline.app.data.FirebaseCatalogStore.saveManualDiscoverLink(
            context = app,
            track = targetTrack,
            cloudSong = cloudSong
        )
        _ui.update { it.copy(manualDiscoverLinks = updatedLinks) }
        viewModelScope.launch(Dispatchers.IO) {
            val fid = cloudSong.telegramFileId.orEmpty()
            val chunks = cloudSong.telegramChunkFileIds.ifEmpty { listOfNotNull(fid.takeIf { it.isNotBlank() }) }
            if (fid.isNotBlank() &&
                com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app).canWrite
            ) {
                val uniqueKey = com.applemusicoffline.app.data.FirebaseCatalogStore.buildRequestKey(targetTrack)
                val (ok, _) = com.applemusicoffline.app.data.FirebaseCatalogStore.publishSongRecordSync(
                    context = app,
                    uniqueKey = uniqueKey,
                    fileId = fid,
                    chunkFileIds = chunks,
                    title = targetTrack.title,
                    artist = targetTrack.artist,
                    albumArtist = targetTrack.musicDirectorHint?.ifBlank { targetTrack.artist } ?: targetTrack.artist,
                    album = targetTrack.album,
                    fileName = cloudSong.displayName.ifBlank { "${targetTrack.title}.flac" },
                    mime = cloudSong.telegramMime ?: cloudSong.mimeType,
                    sizeBytes = cloudSong.sizeBytes,
                    durationMs = if (cloudSong.durationMs > 0L) cloudSong.durationMs else targetTrack.durationMs,
                    genre = targetTrack.genre.ifBlank { cloudSong.genre },
                    year = targetTrack.year ?: cloudSong.year,
                    artUrl = targetTrack.artworkUrl.orEmpty()
                )
                if (ok) {
                    runCatching {
                        com.applemusicoffline.app.data.FirebaseCatalogStore.deleteSongRequest(app, uniqueKey)
                    }
                    runCatching {
                        com.applemusicoffline.app.data.FirebaseCatalogStore.syncCatalogFromFirebase(app)
                    }
                    repository.refreshMetadataOnly()
                }
            }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                showToast("Linked \"${targetTrack.title}\" to Telegram ✓")
            }
        }
    }

    fun insertLocalUriForDiscoverTrack(
        targetTrack: com.applemusicoffline.app.data.GlobalTrack,
        uri: Uri
    ) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud upload is disabled.")
            return
        }
        viewModelScope.launch {
            val builtSong = kotlinx.coroutines.withContext(Dispatchers.IO) {
                var displayName = ""
                var sizeBytes = 0L
                runCatching {
                    app.contentResolver.query(uri, arrayOf(
                        android.provider.OpenableColumns.DISPLAY_NAME,
                        android.provider.OpenableColumns.SIZE
                    ), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            displayName = c.getString(0).orEmpty()
                            sizeBytes = if (c.isNull(1)) 0L else c.getLong(1)
                        }
                    }
                }
                val mime = app.contentResolver.getType(uri)?.takeIf { it.startsWith("audio/") }
                    ?: when (displayName.substringAfterLast('.', "").lowercase()) {
                        "flac" -> "audio/flac"
                        "wav" -> "audio/wav"
                        "m4a", "alac" -> "audio/mp4"
                        "aac" -> "audio/aac"
                        "ogg", "opus" -> "audio/ogg"
                        else -> "audio/mpeg"
                    }
                var durationMs = (targetTrack.durationMs).coerceAtLeast(0L)
                runCatching {
                    val mmr = android.media.MediaMetadataRetriever()
                    mmr.setDataSource(app, uri)
                    mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()?.takeIf { it > 0L }?.let { durationMs = it }
                    mmr.release()
                }
                val ext = displayName.substringAfterLast('.', "").ifBlank {
                    when {
                        mime.contains("flac") -> "flac"
                        mime.contains("wav") -> "wav"
                        mime.contains("mp4") || mime.contains("m4a") -> "m4a"
                        else -> "mp3"
                    }
                }
                val safeTitle = targetTrack.title.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "track" }
                val artFile = targetTrack.artworkUrl?.takeIf { it.isNotBlank() }?.let { artUrl ->
                    runCatching {
                        val dest = java.io.File(app.cacheDir, "insert_art_${System.currentTimeMillis()}.jpg")
                        val conn = (java.net.URL(artUrl).openConnection() as java.net.HttpURLConnection).apply {
                            connectTimeout = 8_000; readTimeout = 10_000
                        }
                        if (conn.responseCode in 200..299) {
                            conn.inputStream.use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
                            conn.disconnect()
                            if (dest.exists() && dest.length() > 1024L) Uri.fromFile(dest) else null
                        } else { conn.disconnect(); null }
                    }.getOrNull()
                }
                // Copy picked document URI into a readable cache file so multi-part retries never lose SAF permission!
                val cachedCopy = runCatching {
                    val f = java.io.File(app.cacheDir, "insert_pick_${System.currentTimeMillis()}.$ext")
                    app.contentResolver.openInputStream(uri)?.use { inp ->
                        f.outputStream().use { out -> inp.copyTo(out, 64 * 1024) }
                    } ?: return@runCatching null
                    if (f.exists() && f.length() > 1024L) f else null
                }.getOrNull() ?: return@withContext null

                Song(
                    id = -(System.currentTimeMillis() and 0x7FFFFFFFL),
                    title = targetTrack.title.trim().ifBlank { displayName.substringBeforeLast('.') },
                    artist = targetTrack.artist.trim().ifBlank { "Unknown Artist" },
                    albumArtist = targetTrack.artist.trim().ifBlank { "Unknown Artist" },
                    album = targetTrack.album.trim().ifBlank { "Single" },
                    albumId = 0L,
                    genre = "Music",
                    year = targetTrack.year ?: 0,
                    trackNumber = 0,
                    durationMs = durationMs,
                    sizeBytes = if (sizeBytes > 0L) sizeBytes else cachedCopy.length(),
                    dateAddedSec = System.currentTimeMillis() / 1000L,
                    dateModifiedSec = System.currentTimeMillis() / 1000L,
                    mimeType = mime,
                    displayName = "$safeTitle.$ext",
                    relativePath = "",
                    dataPath = cachedCopy.absolutePath,
                    bitrateKbps = 0,
                    uri = Uri.fromFile(cachedCopy),
                    albumArtUri = artFile ?: Uri.EMPTY
                )
            }
            if (builtSong == null) {
                showToast("Could not read selected audio file.")
                return@launch
            }
            uploadPreparedSongToTelegram(builtSong, explicitArtUrl = targetTrack.artworkUrl.orEmpty(), forceReplace = true)
        }
    }

    private fun uploadPreparedSongToTelegram(
        latestSong: Song,
        explicitArtUrl: String = "",
        forceReplace: Boolean = false
    ) {
        val tgCheck = com.applemusicoffline.app.data.TelegramChannelStore.checkQualityUpgrade(app, latestSong)
        if (!forceReplace && tgCheck.existing != null && !tgCheck.shouldUpgrade) {
            showToast("Already in Telegram (${tgCheck.existingLabel}) — same or higher quality!")
            return
        }
        // Close dialog immediately so upload runs silently in the background with notification progress!
        val estParts = com.applemusicoffline.app.data.TelegramChannelStore.estimateChunkCount(latestSong.sizeBytes)
        _ui.update { it.copy(uploadTargetSong = null, uploadTelegramUpgradeNote = null, isCheckingOneDrive = false, isUploadingToCloud = false) }
        showToast(
            when {
                forceReplace && tgCheck.existing != null -> "Replacing \"${latestSong.title}\" in Telegram…"
                tgCheck.shouldUpgrade -> "Upgrading ${tgCheck.existingLabel} → ${tgCheck.incomingLabel}…"
                else -> "Saving to Telegram…"
            }
        )
        val notifId = uploadNotifIdGen.getAndIncrement()
        val uploadId = "tg_up_${latestSong.id}_$notifId"
        upsertCloudUploadItem(
            CloudUploadQueueItem(
                id = uploadId,
                title = latestSong.title,
                destination = "Telegram Channel",
                status = "UPLOADING",
                progressPct = 0,
                message = if (estParts > 1) "Uploading in $estParts parts…" else "Uploading…",
                retrySongId = latestSong.id
            )
        )
        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, latestSong.title, "Telegram", 0)
        val (pauseFlag, cancelFlag) = registerUploadControl(uploadId)
        uploadScope.launch {
            val (ok, msg) = try {
                com.applemusicoffline.app.data.TelegramChannelStore.uploadSongToTelegram(
                    app,
                    latestSong,
                    explicitArtUrl = explicitArtUrl,
                    forceReplace = forceReplace,
                    isPaused = { pauseFlag.get() },
                    isCancelled = { cancelFlag.get() },
                    onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
                ) { pct ->
                    updateUploadProgressIfActive(
                        uploadId,
                        pauseFlag,
                        cancelFlag,
                        pct,
                        if (estParts > 1) "Uploading $estParts parts ($pct%)" else "Uploading ($pct%)"
                    )
                    if (!pauseFlag.get() && !cancelFlag.get()) {
                        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, latestSong.title, "Telegram", pct)
                    }
                }
            } finally {
                cleanupUploadControl(uploadId)
            }
            val wasCancelled = cancelFlag.get() || (!ok && msg.equals("Cancelled", ignoreCase = true))
            val alreadyInTg = !ok && !wasCancelled && msg.contains("Already in Telegram", ignoreCase = true)
            val verifiedMsg = if (ok && com.applemusicoffline.app.data.TelegramChannelStore.findExistingMatch(app, latestSong) != null) {
                "Verified in Telegram ✓"
            } else msg
            upsertCloudUploadItem(
                CloudUploadQueueItem(
                    id = uploadId,
                    title = latestSong.title,
                    destination = "Telegram Channel",
                    status = when {
                        ok -> "COMPLETED"
                        wasCancelled -> "CANCELLED"
                        alreadyInTg -> "SKIPPED"
                        else -> "FAILED"
                    },
                    progressPct = if (ok || alreadyInTg) 100 else 0,
                    message = if (wasCancelled) "Cancelled" else verifiedMsg,
                    retrySongId = latestSong.id
                )
            )
            com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(
                app,
                notifId,
                latestSong.title,
                "Telegram",
                ok,
                if (wasCancelled) "Cancelled" else verifiedMsg
            )
            if (ok) {
                com.applemusicoffline.app.data.FirebaseCatalogStore.clearAiMatchCache()
                repository.refreshMetadataOnly()
                autoClearMatchingRequests(latestSong)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showToast(
                    when {
                        ok -> "Saved to Telegram ✓"
                        wasCancelled -> "Upload cancelled"
                        else -> verifiedMsg
                    }
                )
            }
        }
    }

    private fun loadPersistedUploadQueue(): List<CloudUploadQueueItem> = runCatching {
        val raw = prefs.getString("cloud_upload_queue_json", null) ?: return@runCatching emptyList()
        val arr = org.json.JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val rawStatus = o.optString("status", "COMPLETED")
                val interrupted = rawStatus == "UPLOADING" || rawStatus == "PAUSED"
                val status = if (interrupted) "FAILED" else rawStatus
                val msg = if (interrupted) "Interrupted before completion" else o.optString("message")
                add(
                    CloudUploadQueueItem(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        destination = o.optString("destination", "Telegram Channel"),
                        status = status,
                        progressPct = o.optInt("progressPct", 0),
                        message = msg,
                        timestampMs = o.optLong("timestampMs", 0L),
                        retrySongId = o.optLong("retrySongId", 0L).takeIf { it != 0L },
                        accountId = o.optString("accountId").takeIf { it.isNotBlank() }
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistUploadQueue(list: List<CloudUploadQueueItem>) {
        runCatching {
            val arr = org.json.JSONArray()
            list.forEach { it ->
                arr.put(org.json.JSONObject().apply {
                    put("id", it.id)
                    put("title", it.title)
                    put("destination", it.destination)
                    put("status", it.status)
                    put("progressPct", it.progressPct)
                    put("message", it.message)
                    put("timestampMs", it.timestampMs)
                    if (it.retrySongId != null) put("retrySongId", it.retrySongId)
                    if (!it.accountId.isNullOrBlank()) put("accountId", it.accountId)
                })
            }
            prefs.edit().putString("cloud_upload_queue_json", arr.toString()).apply()
        }
    }

    private fun upsertCloudUploadItem(item: CloudUploadQueueItem) {
        _ui.update { st ->
            val rest = st.cloudUploadQueue.filterNot { it.id == item.id }
            val updated = listOf(item) + rest
            persistUploadQueue(updated)
            st.copy(cloudUploadQueue = updated)
        }
    }

    private val uploadPauseFlags = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicBoolean>()
    private val uploadCancelFlags = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicBoolean>()

    private fun registerUploadControl(id: String): Pair<java.util.concurrent.atomic.AtomicBoolean, java.util.concurrent.atomic.AtomicBoolean> {
        val p = java.util.concurrent.atomic.AtomicBoolean(false)
        val c = java.util.concurrent.atomic.AtomicBoolean(false)
        uploadPauseFlags[id] = p
        uploadCancelFlags[id] = c
        return p to c
    }

    private fun cleanupUploadControl(id: String) {
        uploadPauseFlags.remove(id)
        uploadCancelFlags.remove(id)
    }

    private fun updateUploadProgressIfActive(
        id: String,
        pauseFlag: java.util.concurrent.atomic.AtomicBoolean,
        cancelFlag: java.util.concurrent.atomic.AtomicBoolean,
        pct: Int,
        msg: String
    ) {
        if (pauseFlag.get() || cancelFlag.get()) return
        _ui.update { st ->
            val idx = st.cloudUploadQueue.indexOfFirst { it.id == id }
            if (idx < 0) return@update st
            val cur = st.cloudUploadQueue[idx]
            if (cur.status != "UPLOADING") return@update st
            val updated = st.cloudUploadQueue.toMutableList()
            updated[idx] = cur.copy(progressPct = pct, message = msg)
            persistUploadQueue(updated)
            st.copy(cloudUploadQueue = updated)
        }
    }

    private fun setUploadPausedVisual(
        id: String,
        paused: Boolean,
        cancelFlag: java.util.concurrent.atomic.AtomicBoolean
    ) {
        if (cancelFlag.get()) return
        _ui.update { st ->
            val idx = st.cloudUploadQueue.indexOfFirst { it.id == id }
            if (idx < 0) return@update st
            val cur = st.cloudUploadQueue[idx]
            if (cur.status != "UPLOADING" && cur.status != "PAUSED") return@update st
            val updated = st.cloudUploadQueue.toMutableList()
            updated[idx] = if (paused) {
                cur.copy(status = "PAUSED", message = "Paused (${cur.progressPct}%)")
            } else {
                cur.copy(status = "UPLOADING", message = "Resuming (${cur.progressPct}%)…")
            }
            persistUploadQueue(updated)
            st.copy(cloudUploadQueue = updated)
        }
    }

    fun pauseCloudUpload(id: String) {
        uploadPauseFlags[id]?.set(true)
        _ui.update { st ->
            val idx = st.cloudUploadQueue.indexOfFirst { it.id == id }
            if (idx < 0) return@update st
            val cur = st.cloudUploadQueue[idx]
            if (cur.status != "UPLOADING") return@update st
            val updated = st.cloudUploadQueue.toMutableList()
            updated[idx] = cur.copy(status = "PAUSED", message = "Paused (${cur.progressPct}%)")
            persistUploadQueue(updated)
            st.copy(cloudUploadQueue = updated)
        }
        showToast("Upload paused")
    }

    fun resumeCloudUpload(id: String) {
        uploadPauseFlags[id]?.set(false)
        _ui.update { st ->
            val idx = st.cloudUploadQueue.indexOfFirst { it.id == id }
            if (idx < 0) return@update st
            val cur = st.cloudUploadQueue[idx]
            if (cur.status != "PAUSED") return@update st
            val updated = st.cloudUploadQueue.toMutableList()
            updated[idx] = cur.copy(status = "UPLOADING", message = "Resuming (${cur.progressPct}%)…")
            persistUploadQueue(updated)
            st.copy(cloudUploadQueue = updated)
        }
        showToast("Upload resumed")
    }

    fun cancelCloudUpload(id: String) {
        uploadCancelFlags[id]?.set(true)
        uploadPauseFlags[id]?.set(false)
        _ui.update { st ->
            val idx = st.cloudUploadQueue.indexOfFirst { it.id == id }
            if (idx < 0) return@update st
            val cur = st.cloudUploadQueue[idx]
            if (cur.status != "UPLOADING" && cur.status != "PAUSED") return@update st
            val updated = st.cloudUploadQueue.toMutableList()
            updated[idx] = cur.copy(status = "CANCELLED", message = "Cancelled")
            persistUploadQueue(updated)
            st.copy(cloudUploadQueue = updated)
        }
        showToast("Upload cancelled")
    }

    fun openUploadQueueSong(item: CloudUploadQueueItem) {
        val prefersTelegram = item.destination.contains("from Telegram", ignoreCase = true)
        val prefersOneDrive = item.destination.contains("from OneDrive", ignoreCase = true)
        val all = repository.songs.value
        val byId = item.retrySongId?.let { sid -> all.firstOrNull { it.id == sid } }
        val target = byId ?: run {
            val normTitle = item.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val matches = all.filter { s ->
                s.title.lowercase().replace(Regex("""[^a-z0-9]"""), "") == normTitle
            }
            when {
                prefersTelegram -> matches.firstOrNull { it.isCloudStream && it.cloudProvider != "onedrive" } ?: matches.firstOrNull()
                prefersOneDrive -> matches.firstOrNull { it.isCloudStream && it.cloudProvider == "onedrive" } ?: matches.firstOrNull()
                else -> matches.firstOrNull { !it.isCloudStream } ?: matches.firstOrNull()
            }
        }
        if (target == null) {
            showToast("Song \"${item.title}\" not found in library.")
            return
        }
        _ui.update { it.copy(showDownloadQueueSheet = false, showNowPlaying = true) }
        playback.playSongNow(target)
    }

    fun retryCloudUpload(item: CloudUploadQueueItem) {
        val all = repository.songs.value
        val prefersTelegram = item.destination.contains("from Telegram", ignoreCase = true)
        val prefersOneDrive = item.destination.contains("from OneDrive", ignoreCase = true)
        val byId = item.retrySongId?.let { sid -> all.firstOrNull { it.id == sid } }
        val song = byId ?: run {
            val normTitle = item.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val matches = all.filter { s ->
                s.title.lowercase().replace(Regex("""[^a-z0-9]"""), "") == normTitle
            }
            when {
                prefersTelegram -> matches.firstOrNull { it.isCloudStream && it.cloudProvider != "onedrive" } ?: matches.firstOrNull()
                prefersOneDrive -> matches.firstOrNull { it.isCloudStream && it.cloudProvider == "onedrive" } ?: matches.firstOrNull()
                else -> matches.firstOrNull { !it.isCloudStream } ?: matches.firstOrNull()
            }
        }
        if (song == null) {
            showToast("Song not found — open it from your library to re-upload.")
            return
        }
        removeCloudUploadItem(item.id)
        when {
            prefersOneDrive || (song.isCloudStream && song.cloudProvider == "onedrive" && item.destination.contains("Telegram", ignoreCase = true)) ->
                uploadOneDriveSongToTelegram(song)
            prefersTelegram || (song.isCloudStream && item.destination.contains("OneDrive", ignoreCase = true)) ->
                uploadTelegramSongToOneDrive(song, item.accountId)
            item.destination.contains("OneDrive", ignoreCase = true) ->
                uploadSongToOneDriveCloud(song, item.accountId)
            else ->
                uploadSongToTelegramCloud(song)
        }
    }

    fun removeCloudUploadItem(id: String) {
        uploadCancelFlags[id]?.set(true)
        uploadPauseFlags[id]?.set(false)
        cleanupUploadControl(id)
        _ui.update { st ->
            val updated = st.cloudUploadQueue.filterNot { it.id == id }
            persistUploadQueue(updated)
            st.copy(cloudUploadQueue = updated)
        }
    }

    fun clearCompletedCloudUploads() {
        _ui.update { st ->
            val updated = st.cloudUploadQueue.filter { it.status == "UPLOADING" || it.status == "PAUSED" }
            persistUploadQueue(updated)
            st.copy(cloudUploadQueue = updated)
        }
    }

    fun syncAllCloudServices() {
        if (_ui.value.isSyncingAll) return
        viewModelScope.launch {
            _ui.update { it.copy(isSyncingAll = true) }
            showToast("Syncing everything…")
            if (_ui.value.firebaseConfig.isConfigured) {
                val uStatus = com.applemusicoffline.app.data.FirebaseCatalogStore.syncMyUserProfile(app)
                if (uStatus == "revoked") {
                    _ui.update { it.copy(isSyncingAll = false) }
                    enforceRemoteRevocationWipe()
                    return@launch
                }
                val fbRes = com.applemusicoffline.app.data.FirebaseCatalogStore.syncCatalogFromFirebase(app)
                if (fbRes.ok) {
                    _ui.update { it.copy(firebaseConfig = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app)) }
                }
            }
            if (_ui.value.telegramChannelConfig.hasStreamConfig) {
                runCatching { com.applemusicoffline.app.data.TelegramChannelStore.syncChannelTracks(app) }
            }
            if (_ui.value.oneDriveAccounts.any { it.isSignedIn }) {
                runCatching { com.applemusicoffline.app.data.OneDriveStore.syncAllAccounts(app) }
            }
            // Warm Telegram Real Audio Bot / TDLib channel index if connected
            if (com.applemusicoffline.app.data.TdlibManager.authState.value is com.applemusicoffline.app.data.TdlibAuthState.Ready) {
                val chId = _ui.value.telegramChannelConfig.streamChannelId
                if (chId.isNotBlank()) {
                    com.applemusicoffline.app.data.TdlibManager.warmChannelIndexInBackground(chId)
                }
            }
            repository.refreshMetadataOnly()
            refreshSongRequests()
            if (_ui.value.cloudWriteAllowed && _ui.value.firebaseConfig.canWrite && !_ui.value.firebaseConfig.isImportedMasked) {
                refreshManagedUsers()
            }
            _ui.update { it.copy(isSyncingAll = false) }
            showToast("Synced everything ✓")
        }
    }

    fun syncMyUserProfileToFirebase(forceReactivate: Boolean = false) {
        viewModelScope.launch {
            val status = com.applemusicoffline.app.data.FirebaseCatalogStore.syncMyUserProfile(app, forceReactivate)
            if (status == "revoked") {
                enforceRemoteRevocationWipe()
            }
        }
    }

    private fun enforceRemoteRevocationWipe() {
        com.applemusicoffline.app.data.FirebaseCatalogStore.clearConfig(app)
        com.applemusicoffline.app.data.TelegramChannelStore.clearCachedSongs(app)
        com.applemusicoffline.app.data.TelegramChannelStore.saveConfig(app, com.applemusicoffline.app.data.TelegramChannelConfig())
        com.applemusicoffline.app.data.OneDriveStore.wipeAllConfigAndCache(app)
        com.applemusicoffline.app.data.AppSettingsBackupManager.setCloudWriteAllowed(app, false)
        prefs.edit().remove("gemini_api_key").apply()
        _ui.update {
            it.copy(
                firebaseConfig = com.applemusicoffline.app.data.FirebaseCatalogConfig(),
                telegramChannelConfig = com.applemusicoffline.app.data.TelegramChannelConfig(),
                oneDriveConfig = com.applemusicoffline.app.data.OneDriveConfig(),
                oneDriveAccounts = emptyList(),
                geminiApiKey = "",
                cloudWriteAllowed = false,
                telegramRealAudioMode = false,
                songRequests = emptyList()
            )
        }
        repository.refreshMetadataOnly()
        showToast("Access revoked by owner — API keys removed")
    }

    fun refreshManagedUsers() {
        val fb = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app)
        if (!_ui.value.cloudWriteAllowed || !fb.canWrite || fb.isImportedMasked) return
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingManagedUsers = true) }
            val list = com.applemusicoffline.app.data.FirebaseCatalogStore.fetchActiveUsers(app)
            _ui.update { it.copy(managedUsers = list, isLoadingManagedUsers = false) }
        }
    }

    fun revokeManagedUser(clientId: String) {
        viewModelScope.launch {
            val ok = com.applemusicoffline.app.data.FirebaseCatalogStore.revokeUser(app, clientId)
            if (ok) {
                _ui.update { st -> st.copy(managedUsers = st.managedUsers.filterNot { it.clientId == clientId }) }
                showToast("User removed & keys revoked ✓")
            } else {
                showToast("Could not revoke user — check Firebase /users write rule")
            }
        }
    }

    fun refreshSongRequests() {
        val fbCfg = com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app)
        if (!fbCfg.isConfigured) return
        val isPrivateOwner = _ui.value.cloudWriteAllowed &&
            fbCfg.canWrite &&
            com.applemusicoffline.app.data.TdlibManager.authState.value is com.applemusicoffline.app.data.TdlibAuthState.Ready
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingRequests = true) }
            val allReqs = com.applemusicoffline.app.data.FirebaseCatalogStore.fetchSongRequests(app)
            val filtered = if (isPrivateOwner) {
                allReqs
            } else {
                // Public (Read-Only) friends strictly see ONLY their own requests!
                val mine = _ui.value.myRequestedTrackKeys
                allReqs.filter { it.key in mine }
            }
            _ui.update { it.copy(songRequests = filtered, isLoadingRequests = false) }
        }
    }

    fun openRequestsSheet() {
        if (!com.applemusicoffline.app.data.FirebaseCatalogStore.loadConfig(app).isConfigured) {
            return
        }
        _ui.update { it.copy(showRequestsSheet = true) }
        refreshSongRequests()
    }

    fun closeRequestsSheet() {
        _ui.update { it.copy(showRequestsSheet = false) }
    }

    fun requestSongToFirebase(track: com.applemusicoffline.app.data.GlobalTrack) {
        val key = com.applemusicoffline.app.data.FirebaseCatalogStore.buildRequestKey(track)
        val alreadyRequested = key in _ui.value.myRequestedTrackKeys
        if (alreadyRequested) {
            viewModelScope.launch {
                val ok = com.applemusicoffline.app.data.FirebaseCatalogStore.deleteSongRequest(app, key)
                if (ok) {
                    val updated = _ui.value.myRequestedTrackKeys - key
                    prefs.edit().putStringSet("my_requested_track_keys", updated).apply()
                    _ui.update { it.copy(myRequestedTrackKeys = updated) }
                    showToast("Request cancelled")
                } else {
                    showToast("Could not cancel request")
                }
            }
            return
        }
        val profile = com.applemusicoffline.app.data.UserProfileStore.load(app)
        val requester = profile.displayName.ifBlank { "Friend" }
        viewModelScope.launch {
            val (ok, msg) = com.applemusicoffline.app.data.FirebaseCatalogStore.submitSongRequest(
                context = app,
                track = track,
                requestedBy = requester
            )
            if (ok) {
                val updated = _ui.value.myRequestedTrackKeys + key
                prefs.edit().putStringSet("my_requested_track_keys", updated).apply()
                _ui.update { it.copy(myRequestedTrackKeys = updated) }
                // Also ensure this friend's latest profile is registered in Owner's Manage Users
                syncMyUserProfileToFirebase(forceReactivate = false)
                showToast("Requested ✓")
            } else {
                showToast(msg)
            }
        }
    }

    fun removeSongRequest(key: String) {
        viewModelScope.launch {
            val ok = com.applemusicoffline.app.data.FirebaseCatalogStore.deleteSongRequest(app, key)
            if (ok) {
                val updatedMine = _ui.value.myRequestedTrackKeys - key
                if (updatedMine.size != _ui.value.myRequestedTrackKeys.size) {
                    prefs.edit().putStringSet("my_requested_track_keys", updatedMine).apply()
                }
                _ui.update { st ->
                    st.copy(
                        songRequests = st.songRequests.filterNot { it.key == key },
                        myRequestedTrackKeys = updatedMine
                    )
                }
            }
        }
    }

    /**
     * Automatically deletes any pending Firebase request matching a song that was just uploaded
     * to Telegram Channel or OneDrive.
     */
    private fun autoClearMatchingRequests(uploadedSong: Song) {
        val currentReqs = _ui.value.songRequests
        if (currentReqs.isEmpty()) return
        val asCloud = listOf(uploadedSong.copy(isCloudStream = true))
        val matchedKeys = currentReqs
            .filter { com.applemusicoffline.app.data.FirebaseCatalogStore.findMatchingCloudSong(it.track, asCloud) != null }
            .map { it.key }
        if (matchedKeys.isEmpty()) return
        viewModelScope.launch {
            for (k in matchedKeys) {
                val ok = com.applemusicoffline.app.data.FirebaseCatalogStore.deleteSongRequest(app, k)
                if (ok) {
                    _ui.update { st -> st.copy(songRequests = st.songRequests.filterNot { it.key == k }) }
                }
            }
        }
    }

    /**
     * Live-checks Telegram Channel AND OneDrive for a manually long-pressed song request.
     * If found in either cloud, automatically removes/closes the request from Firebase!
     */
    fun checkAndResolveSongRequest(entry: com.applemusicoffline.app.data.SongRequestEntry) {
        viewModelScope.launch {
            showToast("Checking Telegram & OneDrive…")
            // Check cached library first (instant!)
            var match = com.applemusicoffline.app.data.FirebaseCatalogStore.findMatchingCloudSong(
                entry.track,
                repository.songs.value.filter { it.isCloudStream }
            )
            // If not in cache yet, run a quick live sync of Telegram & OneDrive to detect manual uploads!
            if (match == null) {
                runCatching { com.applemusicoffline.app.data.TelegramChannelStore.syncChannelTracks(app) }
                runCatching { com.applemusicoffline.app.data.OneDriveStore.syncAllAccounts(app) }
                repository.refreshMetadataOnly()
                kotlinx.coroutines.delay(250L)
                val freshCloud = (
                    com.applemusicoffline.app.data.TelegramChannelStore.loadCachedSongs(app) +
                        com.applemusicoffline.app.data.OneDriveStore.loadCachedSongs(app) +
                        repository.songs.value.filter { it.isCloudStream }
                    ).distinctBy { it.id }
                match = com.applemusicoffline.app.data.FirebaseCatalogStore.findMatchingCloudSong(entry.track, freshCloud)
            }

            if (match != null) {
                val where = if (match.cloudProvider == "onedrive") "OneDrive" else "Telegram"
                val deleted = com.applemusicoffline.app.data.FirebaseCatalogStore.deleteSongRequest(app, entry.key)
                if (deleted) {
                    _ui.update { st -> st.copy(songRequests = st.songRequests.filterNot { it.key == entry.key }) }
                    showToast("Found in $where — closed ✓")
                } else {
                    showToast("Found in $where (could not delete request)")
                }
            } else {
                showToast("Not in Telegram or OneDrive yet")
            }
        }
    }

    fun clearAllSongRequests() {
        viewModelScope.launch {
            val ok = com.applemusicoffline.app.data.FirebaseCatalogStore.clearAllSongRequests(app)
            if (ok) {
                _ui.update { it.copy(songRequests = emptyList()) }
                showToast("Cleared all song requests ✓")
            } else {
                showToast("Could not clear requests — check Firebase permissions.")
            }
        }
    }

    private val batchOdTransferMutex = kotlinx.coroutines.sync.Mutex()
    private val batchTgTransferMutex = kotlinx.coroutines.sync.Mutex()
    private val batchLocalDlMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Downloads every cloud-streamable song in a playlist/album/stream list straight to local
     * device storage (`Music/Telegram Downloads/` or `Music/OneDrive Downloads/`).
     * Checks normalized song names against ALL existing local songs first so anything already
     * downloaded on the device is skipped cleanly with zero wasted data!
     */
    fun downloadSongsBatchToLocal(songs: List<Song>, collectionLabel: String = "songs") {
        val cloudTracks = songs.filter {
            it.isCloudStream && !it.relativePath.startsWith("Telegram MTProto Stream", ignoreCase = true)
        }
        if (cloudTracks.isEmpty()) {
            showToast("All songs are already downloaded locally ✓")
            return
        }
        if (_ui.value.isBatchDownloadingToLocal) {
            showToast("Batch download already running…")
            return
        }
        val localKeys = mutableSetOf<String>()
        for (s in repository.songs.value) {
            if (!s.isCloudStream) {
                localKeys.addAll(com.applemusicoffline.app.data.OneDriveStore.normalizedNameKeysForSong(s))
            }
        }
        var skipped = 0
        val toDownload = mutableListOf<Song>()
        val queuedKeys = mutableSetOf<String>()
        for (track in cloudTracks) {
            val keys = com.applemusicoffline.app.data.OneDriveStore.normalizedNameKeysForSong(track)
            if (keys.any { it in localKeys } || keys.any { it in queuedKeys }) {
                skipped++
            } else {
                toDownload.add(track)
                queuedKeys.addAll(keys)
            }
        }
        if (toDownload.isEmpty()) {
            showToast("All ${cloudTracks.size} songs in $collectionLabel are already on device ✓")
            return
        }

        _ui.update { it.copy(isBatchDownloadingToLocal = true) }
        val startNote = buildString {
            append("Downloading ${toDownload.size} ${if (toDownload.size == 1) "song" else "songs"}")
            if (skipped > 0) append(" ($skipped already local)")
            append("…")
        }
        showToast(startNote)
        val notifId = uploadNotifIdGen.getAndIncrement()
        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, collectionLabel, "Device", 0)

        uploadScope.launch {
            batchLocalDlMutex.withLock {
                var downloaded = 0
                var failed = 0
                try {
                    toDownload.forEachIndexed { idx, song ->
                        // Re-check local library keys right before downloading (zero wasted mobile data!)
                        val liveKeys = com.applemusicoffline.app.data.OneDriveStore.normalizedNameKeysForSong(song)
                        if (liveKeys.any { it in localKeys }) {
                            skipped++
                            return@forEachIndexed
                        }
                        val pct = ((idx * 100) / toDownload.size).coerceIn(0, 99)
                        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(
                            app, notifId, "${idx + 1}/${toDownload.size}: ${song.title}", "Device", pct
                        )
                        val (ok, _) = if (song.cloudProvider == "onedrive") {
                            com.applemusicoffline.app.data.OneDriveStore.downloadTrackToDevice(app, song)
                        } else {
                            com.applemusicoffline.app.data.TelegramChannelStore.downloadTrackToDevice(app, song)
                        }
                        if (ok) {
                            downloaded++
                            localKeys.addAll(liveKeys)
                        } else {
                            failed++
                        }
                    }
                    if (downloaded > 0) rescanDevice()
                    val summary = buildString {
                        append("Downloaded $downloaded to device")
                        if (skipped > 0) append(" · $skipped skipped")
                        if (failed > 0) append(" · $failed failed")
                    }
                    com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(
                        app, notifId, collectionLabel, "Device", failed == 0, summary
                    )
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        showToast(summary)
                    }
                } finally {
                    _ui.update { it.copy(isBatchDownloadingToLocal = false) }
                }
            }
        }
    }

    fun uploadSongToOneDriveCloud(song: Song, accountId: String? = null) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud upload is disabled by the sender.")
            return
        }
        val latestSong = repository.songs.value.firstOrNull { it.id == song.id } ?: song
        if (latestSong.isCloudStream && latestSong.cloudProvider != "onedrive") {
            uploadTelegramSongToOneDrive(latestSong, accountId)
            return
        }
        val targetAcc = com.applemusicoffline.app.data.OneDriveStore.getAccount(app, accountId)
        val accLabel = targetAcc?.label?.ifBlank { targetAcc.userDisplayName.ifBlank { "OneDrive" } } ?: "OneDrive"
        val destName = "Local → $accLabel"
        _ui.update { it.copy(uploadTargetSong = null, isCheckingOneDrive = false, isUploadingToCloud = false) }
        showToast("Uploading \"${latestSong.title}\" to $accLabel…")
        val notifId = uploadNotifIdGen.getAndIncrement()
        val uploadId = "od_up_${latestSong.id}_$notifId"
        upsertCloudUploadItem(
            CloudUploadQueueItem(
                id = uploadId,
                title = latestSong.title,
                destination = destName,
                status = "UPLOADING",
                progressPct = 0,
                message = "Checking $accLabel…",
                retrySongId = latestSong.id,
                accountId = targetAcc?.accountId
            )
        )
        val (pauseFlag, cancelFlag) = registerUploadControl(uploadId)
        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, latestSong.title, accLabel, 0)
        uploadScope.launch {
            val cachedBefore = com.applemusicoffline.app.data.OneDriveStore.loadCachedSongs(app).size
            val (ok, msg) = try {
                com.applemusicoffline.app.data.OneDriveStore.uploadSongToOneDrive(
                    context = app,
                    song = latestSong,
                    accountId = targetAcc?.accountId,
                    isPaused = { pauseFlag.get() },
                    isCancelled = { cancelFlag.get() },
                    onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
                ) { pct ->
                    updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, pct, "Uploading ($pct%)")
                    if (!pauseFlag.get() && !cancelFlag.get()) {
                        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, latestSong.title, accLabel, pct)
                    }
                }
            } finally {
                cleanupUploadControl(uploadId)
            }
            val wasCancelled = cancelFlag.get() || (!ok && msg.equals("Cancelled", ignoreCase = true))
            val alreadyPresent = !ok && !wasCancelled && msg.contains("already present", ignoreCase = true)
            val finalMsg = if (ok && targetAcc != null) {
                val postCheck = com.applemusicoffline.app.data.OneDriveStore.isSongPresentByNameLive(app, latestSong, targetAcc.accountId)
                if (postCheck.exists) "Verified in $accLabel ✓" else msg
            } else if (wasCancelled) "Cancelled" else msg
            upsertCloudUploadItem(
                CloudUploadQueueItem(
                    id = uploadId,
                    title = latestSong.title,
                    destination = destName,
                    status = when {
                        ok -> "COMPLETED"
                        wasCancelled -> "CANCELLED"
                        alreadyPresent -> "SKIPPED"
                        else -> "FAILED"
                    },
                    progressPct = if (ok || alreadyPresent) 100 else 0,
                    message = finalMsg,
                    retrySongId = latestSong.id,
                    accountId = targetAcc?.accountId
                )
            )
            com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, latestSong.title, accLabel, ok, finalMsg)
            if (ok) {
                if (targetAcc != null) {
                    com.applemusicoffline.app.data.OneDriveStore.syncSingleAccount(app, targetAcc.accountId)
                } else {
                    com.applemusicoffline.app.data.OneDriveStore.syncAudioLibrary(app)
                }
                repository.refreshMetadataOnly()
                autoClearMatchingRequests(latestSong)
            } else {
                val cachedAfter = com.applemusicoffline.app.data.OneDriveStore.loadCachedSongs(app).size
                if (cachedAfter != cachedBefore) repository.refreshMetadataOnly()
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showToast(
                    when {
                        ok -> "Saved to $accLabel ✓"
                        wasCancelled -> "Upload cancelled"
                        else -> finalMsg
                    }
                )
            }
        }
    }

    /**
     * Streams a Telegram song directly into private temp cache and uploads it straight to OneDrive
     * (NEVER saves to local MediaStore/Music!). Always checks OneDrive BY SONG NAME FIRST so
     * zero Telegram data is wasted if the song already exists in OneDrive.
     */
    fun uploadTelegramSongToOneDrive(song: Song, accountId: String? = null) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud upload is disabled.")
            return
        }
        val latestSong = repository.songs.value.firstOrNull { it.id == song.id } ?: song
        val targetAcc = com.applemusicoffline.app.data.OneDriveStore.getAccount(app, accountId)
        val accLabel = targetAcc?.label?.ifBlank { targetAcc.userDisplayName.ifBlank { "OneDrive" } } ?: "OneDrive"
        if (targetAcc == null || !targetAcc.isSignedIn) {
            showToast("Sign in to OneDrive in Settings first.")
            return
        }
        val destName = "Telegram → $accLabel (from Telegram)"
        _ui.update { it.copy(uploadTargetSong = null, isCheckingOneDrive = false, isUploadingToCloud = false) }
        val notifId = uploadNotifIdGen.getAndIncrement()
        val uploadId = "tg_od_${latestSong.id}_$notifId"
        upsertCloudUploadItem(
            CloudUploadQueueItem(
                id = uploadId,
                title = latestSong.title,
                destination = destName,
                status = "UPLOADING",
                progressPct = 0,
                message = "Checking $accLabel by song name…",
                retrySongId = latestSong.id,
                accountId = targetAcc.accountId
            )
        )
        val (pauseFlag, cancelFlag) = registerUploadControl(uploadId)
        showToast("Checking $accLabel before fetching…")
        uploadScope.launch {
            val preCheck = com.applemusicoffline.app.data.OneDriveStore.isSongPresentByNameLive(
                app,
                latestSong,
                targetAcc.accountId
            )
            if (preCheck.exists) {
                cleanupUploadControl(uploadId)
                val msg = "Already present in ${preCheck.accountLabel ?: accLabel} (skipped download)"
                upsertCloudUploadItem(
                    CloudUploadQueueItem(
                        id = uploadId,
                        title = latestSong.title,
                        destination = destName,
                        status = "SKIPPED",
                        progressPct = 100,
                        message = msg,
                        retrySongId = latestSong.id,
                        accountId = targetAcc.accountId
                    )
                )
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    showToast(msg)
                }
                return@launch
            }
            updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, 5, "Fetching from Telegram…")
            com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, latestSong.title, accLabel, 5)
            val (cachedFile, fetchErr) = com.applemusicoffline.app.data.TelegramChannelStore.fetchStreamToTempCache(app, latestSong)
            if (cancelFlag.get()) {
                cleanupUploadControl(uploadId)
                upsertCloudUploadItem(
                    CloudUploadQueueItem(uploadId, latestSong.title, destName, "CANCELLED", 0, "Cancelled", retrySongId = latestSong.id, accountId = targetAcc.accountId)
                )
                return@launch
            }
            if (cachedFile == null || !cachedFile.exists()) {
                cleanupUploadControl(uploadId)
                val err = fetchErr ?: "Could not fetch audio from Telegram"
                upsertCloudUploadItem(
                    CloudUploadQueueItem(
                        id = uploadId,
                        title = latestSong.title,
                        destination = destName,
                        status = "FAILED",
                        progressPct = 0,
                        message = err,
                        retrySongId = latestSong.id,
                        accountId = targetAcc.accountId
                    )
                )
                com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, latestSong.title, accLabel, false, err)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { showToast(err) }
                return@launch
            }
            val (ok, msg) = try {
                com.applemusicoffline.app.data.OneDriveStore.uploadSongToOneDrive(
                    context = app,
                    song = latestSong,
                    accountId = targetAcc.accountId,
                    overrideSourceFile = cachedFile,
                    isPaused = { pauseFlag.get() },
                    isCancelled = { cancelFlag.get() },
                    onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
                ) { pct ->
                    updateUploadProgressIfActive(
                        uploadId,
                        pauseFlag,
                        cancelFlag,
                        (15 + (pct * 85) / 100).coerceIn(15, 99),
                        "Uploading to $accLabel ($pct%)"
                    )
                    if (!pauseFlag.get() && !cancelFlag.get()) {
                        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, latestSong.title, accLabel, pct)
                    }
                }
            } finally {
                cleanupUploadControl(uploadId)
            }
            val wasCancelled = cancelFlag.get() || (!ok && msg.equals("Cancelled", ignoreCase = true))
            val alreadyPresent = !ok && !wasCancelled && msg.contains("already present", ignoreCase = true)
            val finalMsg = if (ok) {
                val postCheck = com.applemusicoffline.app.data.OneDriveStore.isSongPresentByNameLive(app, latestSong, targetAcc.accountId)
                if (postCheck.exists) "Verified in $accLabel ✓" else "Uploaded to $accLabel (refresh to verify)"
            } else if (wasCancelled) "Cancelled" else msg
            upsertCloudUploadItem(
                CloudUploadQueueItem(
                    id = uploadId,
                    title = latestSong.title,
                    destination = destName,
                    status = when {
                        ok -> "COMPLETED"
                        wasCancelled -> "CANCELLED"
                        alreadyPresent -> "SKIPPED"
                        else -> "FAILED"
                    },
                    progressPct = if (ok || alreadyPresent) 100 else 0,
                    message = finalMsg,
                    retrySongId = latestSong.id,
                    accountId = targetAcc.accountId
                )
            )
            com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, latestSong.title, accLabel, ok, finalMsg)
            if (ok) {
                com.applemusicoffline.app.data.OneDriveStore.syncSingleAccount(app, targetAcc.accountId)
                repository.refreshMetadataOnly()
                autoClearMatchingRequests(latestSong)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showToast(
                    when {
                        ok -> "Saved to $accLabel ✓"
                        wasCancelled -> "Transfer cancelled"
                        else -> finalMsg
                    }
                )
            }
        }
    }

    /**
     * One-tap Telegram playlist -> OneDrive transfer:
     * Fetches the live OneDrive audio list ONCE first, checks EVERY song BY NAME before fetching
     * any Telegram bytes (0 data wasted for songs already in OneDrive!), and sequentially uploads
     * only the missing songs — double-checking OneDrive live again right before each upload.
     */
    fun transferAllTelegramSongsToOneDrive(telegramSongs: List<Song>, accountId: String? = null) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud transfer is disabled.")
            return
        }
        val targetAcc = com.applemusicoffline.app.data.OneDriveStore.getAccount(app, accountId)
        if (targetAcc == null || !targetAcc.isSignedIn) {
            showToast("Sign in to OneDrive in Settings first.")
            return
        }
        if (telegramSongs.isEmpty()) {
            showToast("No Telegram songs to transfer.")
            return
        }
        if (_ui.value.isBatchTransferringToOneDrive) {
            showToast("Transfer to OneDrive is already running — check Transfers.")
            return
        }
        val accLabel = targetAcc.label.ifBlank { targetAcc.userDisplayName.ifBlank { "OneDrive" } }
        val destName = "Telegram → $accLabel (from Telegram)"
        _ui.update { it.copy(isBatchTransferringToOneDrive = true) }
        showToast("Checking $accLabel song list first…")

        uploadScope.launch {
            batchOdTransferMutex.withLock {
                try {
                    com.applemusicoffline.app.data.OneDriveStore.syncSingleAccount(app, targetAcc.accountId)
                    val existingKeys = com.applemusicoffline.app.data.OneDriveStore.buildNormalizedNameSet(
                        com.applemusicoffline.app.data.OneDriveStore.loadCachedSongs(app),
                        targetAcc.accountId
                    )
                    var uploaded = 0
                    var skipped = 0
                    var failed = 0
                    for (song in telegramSongs) {
                        val songKeys = com.applemusicoffline.app.data.OneDriveStore.normalizedNameKeysForSong(song)
                        if (songKeys.any { it in existingKeys }) {
                            skipped++
                            continue
                        }
                        val notifId = uploadNotifIdGen.getAndIncrement()
                        val uploadId = "tg_od_batch_${song.id}_$notifId"
                        val (pauseFlag, cancelFlag) = registerUploadControl(uploadId)
                        upsertCloudUploadItem(
                            CloudUploadQueueItem(
                                id = uploadId,
                                title = song.title,
                                destination = destName,
                                status = "UPLOADING",
                                progressPct = 5,
                                message = "Fetching from Telegram…",
                                retrySongId = song.id,
                                accountId = targetAcc.accountId
                            )
                        )
                        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, song.title, accLabel, 5)
                        val (cachedFile, fetchErr) = com.applemusicoffline.app.data.TelegramChannelStore.fetchStreamToTempCache(app, song)
                        if (cancelFlag.get()) {
                            cleanupUploadControl(uploadId)
                            upsertCloudUploadItem(
                                CloudUploadQueueItem(uploadId, song.title, destName, "CANCELLED", 0, "Cancelled", retrySongId = song.id, accountId = targetAcc.accountId)
                            )
                            continue
                        }
                        if (cachedFile == null || !cachedFile.exists()) {
                            cleanupUploadControl(uploadId)
                            failed++
                            val err = fetchErr ?: "Could not fetch audio from Telegram"
                            upsertCloudUploadItem(
                                CloudUploadQueueItem(
                                    id = uploadId,
                                    title = song.title,
                                    destination = destName,
                                    status = "FAILED",
                                    progressPct = 0,
                                    message = err,
                                    retrySongId = song.id,
                                    accountId = targetAcc.accountId
                                )
                            )
                            com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, song.title, accLabel, false, err)
                            continue
                        }
                        // Double-check live again right before uploading (exact safeguard requested!)
                        val (ok, msg) = try {
                            com.applemusicoffline.app.data.OneDriveStore.uploadSongToOneDrive(
                                context = app,
                                song = song,
                                accountId = targetAcc.accountId,
                                overrideSourceFile = cachedFile,
                                isPaused = { pauseFlag.get() },
                                isCancelled = { cancelFlag.get() },
                                onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
                            ) { pct ->
                                updateUploadProgressIfActive(
                                    uploadId,
                                    pauseFlag,
                                    cancelFlag,
                                    (15 + (pct * 85) / 100).coerceIn(15, 99),
                                    "Uploading to $accLabel ($pct%)"
                                )
                                if (!pauseFlag.get() && !cancelFlag.get()) {
                                    com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, song.title, accLabel, pct)
                                }
                            }
                        } finally {
                            cleanupUploadControl(uploadId)
                        }
                        val wasCancelled = cancelFlag.get() || (!ok && msg.equals("Cancelled", ignoreCase = true))
                        val alreadyPresent = !ok && !wasCancelled && msg.contains("already present", ignoreCase = true)
                        // Step 3 — Post-check verification after sending!
                        val finalMsg = when {
                            ok -> {
                                val postCheck = com.applemusicoffline.app.data.OneDriveStore.isSongPresentByNameLive(app, song, targetAcc.accountId)
                                if (postCheck.exists) "Verified in $accLabel ✓" else "Uploaded to $accLabel (refresh to verify)"
                            }
                            wasCancelled -> "Cancelled"
                            else -> msg
                        }
                        when {
                            ok -> {
                                uploaded++
                                existingKeys.addAll(songKeys)
                            }
                            alreadyPresent -> {
                                skipped++
                                existingKeys.addAll(songKeys)
                            }
                            wasCancelled -> Unit
                            else -> failed++
                        }
                        upsertCloudUploadItem(
                            CloudUploadQueueItem(
                                id = uploadId,
                                title = song.title,
                                destination = destName,
                                status = when {
                                    ok -> "COMPLETED"
                                    wasCancelled -> "CANCELLED"
                                    alreadyPresent -> "SKIPPED"
                                    else -> "FAILED"
                                },
                                progressPct = if (ok || alreadyPresent) 100 else 0,
                                message = finalMsg,
                                retrySongId = song.id,
                                accountId = targetAcc.accountId
                            )
                        )
                        com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, song.title, accLabel, ok, finalMsg)
                    }
                    if (uploaded > 0) {
                        com.applemusicoffline.app.data.OneDriveStore.syncSingleAccount(app, targetAcc.accountId)
                        repository.refreshMetadataOnly()
                    }
                    val summary = buildString {
                        append("Saved $uploaded to $accLabel")
                        if (skipped > 0) append(" · $skipped already present")
                        if (failed > 0) append(" · $failed failed")
                    }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        showToast(summary)
                    }
                } finally {
                    _ui.update { it.copy(isBatchTransferringToOneDrive = false) }
                }
            }
        }
    }

    /**
     * Single OneDrive -> Telegram transfer (private temp cache, NEVER saves to device Music/).
     * Checks Telegram/Firebase by name FIRST -> fetches -> re-checks -> uploads -> post-checks!
     */
    fun uploadOneDriveSongToTelegram(song: Song) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud transfer is disabled.")
            return
        }
        val tgCfg = com.applemusicoffline.app.data.TelegramChannelStore.loadConfig(app)
        if (!tgCfg.hasStreamConfig) {
            showToast("Configure Telegram Bot Token & Channel ID in Settings first.")
            return
        }
        val latestSong = repository.songs.value.firstOrNull { it.id == song.id } ?: song
        val destName = "OneDrive → Telegram (from OneDrive)"
        val notifId = uploadNotifIdGen.getAndIncrement()
        val uploadId = "od_tg_${latestSong.id}_$notifId"
        val (pauseFlag, cancelFlag) = registerUploadControl(uploadId)
        upsertCloudUploadItem(
            CloudUploadQueueItem(
                id = uploadId,
                title = latestSong.title,
                destination = destName,
                status = "UPLOADING",
                progressPct = 0,
                message = "Checking Telegram by song name…",
                retrySongId = latestSong.id,
                accountId = latestSong.oneDriveAccountId
            )
        )
        showToast("Checking Telegram before fetching…")
        uploadScope.launch {
            if (_ui.value.firebaseConfig.isConfigured) {
                runCatching { com.applemusicoffline.app.data.FirebaseCatalogStore.syncCatalogFromFirebase(app) }
            }
            val tgKeys = com.applemusicoffline.app.data.OneDriveStore.buildNormalizedNameSet(
                com.applemusicoffline.app.data.TelegramChannelStore.loadCachedSongs(app)
            )
            val songKeys = com.applemusicoffline.app.data.OneDriveStore.normalizedNameKeysForSong(latestSong)
            if (songKeys.any { it in tgKeys } || com.applemusicoffline.app.data.TelegramChannelStore.findExistingMatch(app, latestSong) != null) {
                cleanupUploadControl(uploadId)
                val msg = "Already present in Telegram (skipped download)"
                upsertCloudUploadItem(
                    CloudUploadQueueItem(uploadId, latestSong.title, destName, "SKIPPED", 100, msg, retrySongId = latestSong.id, accountId = latestSong.oneDriveAccountId)
                )
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { showToast(msg) }
                return@launch
            }
            updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, 5, "Fetching from OneDrive…")
            com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, latestSong.title, "Telegram", 5)
            val (cachedFile, fetchErr) = com.applemusicoffline.app.data.OneDriveStore.fetchStreamToTempCache(
                context = app,
                song = latestSong,
                isPaused = { pauseFlag.get() },
                isCancelled = { cancelFlag.get() },
                onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
            ) { pct ->
                updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, (5 + (pct * 40) / 100).coerceIn(5, 45), "Fetching from OneDrive ($pct%)")
            }
            if (cancelFlag.get()) {
                cleanupUploadControl(uploadId)
                upsertCloudUploadItem(CloudUploadQueueItem(uploadId, latestSong.title, destName, "CANCELLED", 0, "Cancelled", retrySongId = latestSong.id, accountId = latestSong.oneDriveAccountId))
                return@launch
            }
            if (cachedFile == null || !cachedFile.exists()) {
                cleanupUploadControl(uploadId)
                val err = fetchErr ?: "Could not fetch audio from OneDrive"
                upsertCloudUploadItem(CloudUploadQueueItem(uploadId, latestSong.title, destName, "FAILED", 0, err, retrySongId = latestSong.id, accountId = latestSong.oneDriveAccountId))
                com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, latestSong.title, "Telegram", false, err)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { showToast(err) }
                return@launch
            }
            val safeName = latestSong.oneDriveFileName ?: latestSong.displayName.ifBlank { "${latestSong.title}.mp3" }
            val tempSong = latestSong.copy(
                uri = Uri.fromFile(cachedFile),
                dataPath = cachedFile.absolutePath,
                displayName = safeName,
                sizeBytes = cachedFile.length(),
                mimeType = latestSong.oneDriveMime ?: latestSong.mimeType
            )
            // Re-check right before upload!
            if (com.applemusicoffline.app.data.TelegramChannelStore.findExistingMatch(app, tempSong) != null) {
                cleanupUploadControl(uploadId)
                val msg = "Already present in Telegram"
                upsertCloudUploadItem(CloudUploadQueueItem(uploadId, latestSong.title, destName, "SKIPPED", 100, msg, retrySongId = latestSong.id, accountId = latestSong.oneDriveAccountId))
                return@launch
            }
            val (ok, msg) = try {
                channelUploadMutex.withLock {
                    com.applemusicoffline.app.data.TelegramChannelStore.uploadSongToTelegram(
                        context = app,
                        song = tempSong,
                        skipReTag = false,
                        isPaused = { pauseFlag.get() },
                        isCancelled = { cancelFlag.get() },
                        onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
                    ) { pct ->
                        val mapped = (45 + (pct * 54) / 100).coerceIn(45, 99)
                        updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, mapped, "Uploading to Telegram ($pct%)")
                        if (!pauseFlag.get() && !cancelFlag.get()) {
                            com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, latestSong.title, "Telegram", mapped)
                        }
                    }
                }
            } finally {
                cleanupUploadControl(uploadId)
            }
            val wasCancelled = cancelFlag.get() || (!ok && msg.equals("Cancelled", ignoreCase = true))
            val alreadyInTg = !ok && !wasCancelled && msg.contains("Already in Telegram", ignoreCase = true)
            val finalMsg = when {
                ok -> {
                    val verified = com.applemusicoffline.app.data.TelegramChannelStore.findExistingMatch(app, tempSong) != null
                    if (verified) "Verified in Telegram ✓" else "Uploaded to Telegram (refresh to verify)"
                }
                wasCancelled -> "Cancelled"
                else -> msg
            }
            upsertCloudUploadItem(
                CloudUploadQueueItem(
                    id = uploadId,
                    title = latestSong.title,
                    destination = destName,
                    status = when {
                        ok -> "COMPLETED"
                        wasCancelled -> "CANCELLED"
                        alreadyInTg -> "SKIPPED"
                        else -> "FAILED"
                    },
                    progressPct = if (ok || alreadyInTg) 100 else 0,
                    message = finalMsg,
                    retrySongId = latestSong.id,
                    accountId = latestSong.oneDriveAccountId
                )
            )
            com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, latestSong.title, "Telegram", ok, finalMsg)
            if (ok) {
                com.applemusicoffline.app.data.FirebaseCatalogStore.clearAiMatchCache()
                repository.refreshMetadataOnly()
                autoClearMatchingRequests(tempSong)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showToast(
                    when {
                        ok -> "Saved to Telegram ✓"
                        wasCancelled -> "Transfer cancelled"
                        else -> finalMsg
                    }
                )
            }
        }
    }

    /**
     * One-tap OneDrive -> Telegram transfer:
     * 1. Pre-check live Firebase + Telegram song list FIRST (0 bytes fetched from OneDrive!).
     * 2. Skips every song already present in Telegram by normalized song name.
     * 3. For each missing song: re-check -> stream to private temp cache -> re-check -> upload (Pause/Resume/Cancel ready!) -> post-check!
     */
    fun transferAllOneDriveSongsToTelegram(oneDriveSongs: List<Song>) {
        if (!com.applemusicoffline.app.data.AppSettingsBackupManager.isCloudWriteAllowed(app)) {
            showToast("Read-only access: cloud transfer is disabled.")
            return
        }
        val tgCfg = com.applemusicoffline.app.data.TelegramChannelStore.loadConfig(app)
        if (!tgCfg.hasStreamConfig) {
            showToast("Configure Telegram Bot Token & Channel ID in Settings first.")
            return
        }
        if (oneDriveSongs.isEmpty()) {
            showToast("No OneDrive songs to transfer.")
            return
        }
        if (_ui.value.isBatchTransferringToTelegram) {
            showToast("Transfer to Telegram is already running — check Transfers.")
            return
        }
        val destName = "OneDrive → Telegram (from OneDrive)"
        _ui.update { it.copy(isBatchTransferringToTelegram = true) }
        showToast("Checking Telegram song list first…")

        uploadScope.launch {
            batchTgTransferMutex.withLock {
                try {
                    // Step 1 — Refresh Telegram/Firebase song index ONCE before downloading a single OneDrive byte!
                    if (_ui.value.firebaseConfig.isConfigured) {
                        runCatching { com.applemusicoffline.app.data.FirebaseCatalogStore.syncCatalogFromFirebase(app) }
                    }
                    runCatching { com.applemusicoffline.app.data.TelegramChannelStore.syncChannelTracks(app) }
                    val existingTgKeys = com.applemusicoffline.app.data.OneDriveStore.buildNormalizedNameSet(
                        com.applemusicoffline.app.data.TelegramChannelStore.loadCachedSongs(app)
                    )
                    var uploaded = 0
                    var skipped = 0
                    var failed = 0
                    for (song in oneDriveSongs) {
                        val songKeys = com.applemusicoffline.app.data.OneDriveStore.normalizedNameKeysForSong(song)
                        if (songKeys.any { it in existingTgKeys } ||
                            com.applemusicoffline.app.data.TelegramChannelStore.findExistingMatch(app, song) != null
                        ) {
                            skipped++
                            existingTgKeys.addAll(songKeys)
                            continue
                        }
                        val notifId = uploadNotifIdGen.getAndIncrement()
                        val uploadId = "od_tg_batch_${song.id}_$notifId"
                        val (pauseFlag, cancelFlag) = registerUploadControl(uploadId)
                        upsertCloudUploadItem(
                            CloudUploadQueueItem(
                                id = uploadId,
                                title = song.title,
                                destination = destName,
                                status = "UPLOADING",
                                progressPct = 5,
                                message = "Fetching from OneDrive…",
                                retrySongId = song.id,
                                accountId = song.oneDriveAccountId
                            )
                        )
                        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, song.title, "Telegram", 5)
                        val (cachedFile, fetchErr) = com.applemusicoffline.app.data.OneDriveStore.fetchStreamToTempCache(
                            context = app,
                            song = song,
                            isPaused = { pauseFlag.get() },
                            isCancelled = { cancelFlag.get() },
                            onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
                        ) { pct ->
                            updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, (5 + (pct * 40) / 100).coerceIn(5, 45), "Fetching from OneDrive ($pct%)")
                        }
                        if (cancelFlag.get()) {
                            cleanupUploadControl(uploadId)
                            upsertCloudUploadItem(CloudUploadQueueItem(uploadId, song.title, destName, "CANCELLED", 0, "Cancelled", retrySongId = song.id, accountId = song.oneDriveAccountId))
                            continue
                        }
                        if (cachedFile == null || !cachedFile.exists()) {
                            cleanupUploadControl(uploadId)
                            failed++
                            val err = fetchErr ?: "Could not fetch audio from OneDrive"
                            upsertCloudUploadItem(CloudUploadQueueItem(uploadId, song.title, destName, "FAILED", 0, err, retrySongId = song.id, accountId = song.oneDriveAccountId))
                            com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, song.title, "Telegram", false, err)
                            continue
                        }
                        val safeName = song.oneDriveFileName ?: song.displayName.ifBlank { "${song.title}.mp3" }
                        val tempSong = song.copy(
                            uri = Uri.fromFile(cachedFile),
                            dataPath = cachedFile.absolutePath,
                            displayName = safeName,
                            sizeBytes = cachedFile.length(),
                            mimeType = song.oneDriveMime ?: song.mimeType
                        )
                        // Re-check right before upload!
                        if (com.applemusicoffline.app.data.TelegramChannelStore.findExistingMatch(app, tempSong) != null) {
                            cleanupUploadControl(uploadId)
                            skipped++
                            existingTgKeys.addAll(songKeys)
                            upsertCloudUploadItem(CloudUploadQueueItem(uploadId, song.title, destName, "SKIPPED", 100, "Already present in Telegram", retrySongId = song.id, accountId = song.oneDriveAccountId))
                            continue
                        }
                        val (ok, msg) = try {
                            channelUploadMutex.withLock {
                                com.applemusicoffline.app.data.TelegramChannelStore.uploadSongToTelegram(
                                    context = app,
                                    song = tempSong,
                                    skipReTag = false,
                                    isPaused = { pauseFlag.get() },
                                    isCancelled = { cancelFlag.get() },
                                    onPauseStateChanged = { paused -> setUploadPausedVisual(uploadId, paused, cancelFlag) }
                                ) { pct ->
                                    val mapped = (45 + (pct * 54) / 100).coerceIn(45, 99)
                                    updateUploadProgressIfActive(uploadId, pauseFlag, cancelFlag, mapped, "Uploading to Telegram ($pct%)")
                                    if (!pauseFlag.get() && !cancelFlag.get()) {
                                        com.applemusicoffline.app.data.CloudUploadNotifier.showProgress(app, notifId, song.title, "Telegram", mapped)
                                    }
                                }
                            }
                        } finally {
                            cleanupUploadControl(uploadId)
                        }
                        val wasCancelled = cancelFlag.get() || (!ok && msg.equals("Cancelled", ignoreCase = true))
                        val alreadyInTg = !ok && !wasCancelled && msg.contains("Already in Telegram", ignoreCase = true)
                        // Step 3 — Post-check verification after sending!
                        val finalMsg = when {
                            ok -> {
                                val verified = com.applemusicoffline.app.data.TelegramChannelStore.findExistingMatch(app, tempSong) != null
                                if (verified) "Verified in Telegram ✓" else "Uploaded to Telegram (refresh to verify)"
                            }
                            wasCancelled -> "Cancelled"
                            else -> msg
                        }
                        when {
                            ok -> {
                                uploaded++
                                existingTgKeys.addAll(songKeys)
                                autoClearMatchingRequests(tempSong)
                            }
                            alreadyInTg -> {
                                skipped++
                                existingTgKeys.addAll(songKeys)
                            }
                            wasCancelled -> Unit
                            else -> failed++
                        }
                        upsertCloudUploadItem(
                            CloudUploadQueueItem(
                                id = uploadId,
                                title = song.title,
                                destination = destName,
                                status = when {
                                    ok -> "COMPLETED"
                                    wasCancelled -> "CANCELLED"
                                    alreadyInTg -> "SKIPPED"
                                    else -> "FAILED"
                                },
                                progressPct = if (ok || alreadyInTg) 100 else 0,
                                message = finalMsg,
                                retrySongId = song.id,
                                accountId = song.oneDriveAccountId
                            )
                        )
                        com.applemusicoffline.app.data.CloudUploadNotifier.showComplete(app, notifId, song.title, "Telegram", ok, finalMsg)
                    }
                    if (uploaded > 0) {
                        com.applemusicoffline.app.data.FirebaseCatalogStore.clearAiMatchCache()
                        repository.refreshMetadataOnly()
                    }
                    val summary = buildString {
                        append("Saved $uploaded to Telegram")
                        if (skipped > 0) append(" · $skipped already present")
                        if (failed > 0) append(" · $failed failed")
                    }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        showToast(summary)
                    }
                } finally {
                    _ui.update { it.copy(isBatchTransferringToTelegram = false) }
                }
            }
        }
    }

    fun downloadCloudSong(song: Song) {
        if (!song.isCloudStream) return
        _ui.update { it.copy(actionSheetSong = null) }
        // Global Search TDLib MTProto streaming track: open the 2-option Download Locally / Transfer to Telegram Channel chooser!
        if (song.relativePath.startsWith("Telegram MTProto Stream", ignoreCase = true)) {
            val active = activeTdlibPlayingCandidate
            if (active != null) {
                _ui.update {
                    it.copy(
                        downloadChoiceCandidate = active.first to active.second,
                        tgMatchPickerTrack = it.tgMatchPickerTrack ?: active.third
                    )
                }
            } else {
                showToast("Open the song from Discover search to download it.")
            }
            return
        }
        showToast("Downloading \"${song.title}\"…")
        viewModelScope.launch {
            val (ok, msg) = if (song.cloudProvider == "onedrive") {
                com.applemusicoffline.app.data.OneDriveStore.downloadTrackToDevice(app, song)
            } else {
                com.applemusicoffline.app.data.TelegramChannelStore.downloadTrackToDevice(app, song)
            }
            showToast(msg)
            if (ok) rescanDevice()
        }
    }

    fun removeCloudCachedSong(song: Song) {
        if (!isCloudOwner()) {
            showToast("Only the owner can delete Telegram/cloud songs.")
            return
        }
        if (song.cloudProvider == "onedrive") {
            val ok = com.applemusicoffline.app.data.OneDriveStore.removeCachedSong(app, song.id)
            if (ok) {
                playback.onSongDeleted(song.id)
                repository.purgeDeletedSong(song.id)
                showToast("Removed \"${song.title}\" from OneDrive list")
            } else {
                showToast("Could not remove track")
            }
            return
        }
        val removed = com.applemusicoffline.app.data.TelegramChannelStore.removeCachedSongReturningInfo(app, song.id)
        if (removed == null) {
            showToast("Could not remove track")
            return
        }
        com.applemusicoffline.app.data.TelegramChannelStore.evictSongStreamCache(app, song)
        val updatedLinks = com.applemusicoffline.app.data.FirebaseCatalogStore.removeManualDiscoverLinksForCloudRef(
            context = app,
            fileId = removed.fileId,
            songId = removed.songId,
            uniqueId = removed.uniqueId
        )
        _ui.update { it.copy(manualDiscoverLinks = updatedLinks) }
        playback.onSongDeleted(song.id)
        repository.purgeDeletedSong(song.id)
        val fb = _ui.value.firebaseConfig
        if (fb.isConfigured && fb.canWrite && !fb.isImportedMasked) {
            showToast("Deleting \"${song.title}\" from Telegram & Firebase…")
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    com.applemusicoffline.app.data.TelegramChannelStore.deleteChannelMessagesForRemovedTrack(app, removed.messageIds)
                }
                val (fbOk, fbMsg) = com.applemusicoffline.app.data.FirebaseCatalogStore.deleteSongRecordExactSync(
                    context = app,
                    fbKey = removed.fbKey,
                    uniqueId = removed.uniqueId,
                    fileId = removed.fileId
                )
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (fbOk) showToast("Deleted \"${song.title}\" from Telegram & Firebase ✓")
                    else showToast("Removed locally, Firebase note: $fbMsg")
                }
            }
        } else {
            if (removed.messageIds.isNotEmpty()) {
                viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        com.applemusicoffline.app.data.TelegramChannelStore.deleteChannelMessagesForRemovedTrack(app, removed.messageIds)
                    }
                }
            }
            showToast("Removed \"${song.title}\" from Telegram list")
        }
    }

    /**
     * Called right after a local song is permanently deleted from the device:
     * skips to the next song if it was playing, and removes it from History & Recent data.
     */
    fun onLocalSongDeleted(song: Song? = _ui.value.pendingDeleteSong) {
        val target = song ?: return
        playback.onSongDeleted(target.id)
        repository.purgeDeletedSong(target.id, rescanAfter = true)
        showToast("Deleted \"${target.title}\" from device")
    }

    fun saveOneDriveAppSettings(clientId: String, tenantId: String, folderPath: String) {
        com.applemusicoffline.app.data.OneDriveStore.saveAppSettings(app, clientId, tenantId, folderPath)
        _ui.update {
            it.copy(
                oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app)
            )
        }
    }

    fun saveOneDriveAccount(
        accountId: String?,
        label: String,
        clientId: String,
        tenantId: String,
        folderPath: String
    ): com.applemusicoffline.app.data.OneDriveAccount {
        val prevAcc = accountId?.let { com.applemusicoffline.app.data.OneDriveStore.getAccount(app, it) }
        val saved = com.applemusicoffline.app.data.OneDriveStore.upsertAccountSettings(
            app, accountId, label, clientId, tenantId, folderPath
        )
        if (prevAcc == null || saved.clientId != prevAcc.clientId) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "od_client_id")
        }
        if (prevAcc == null || saved.tenantId != prevAcc.tenantId) {
            com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(app, "od_tenant_id")
        }
        _ui.update {
            it.copy(
                oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app)
            )
        }
        return saved
    }

    fun startOneDriveSignIn(accountId: String? = null) {
        val targetId = accountId ?: com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app).firstOrNull()?.accountId ?: return
        oneDriveSignInJob?.cancel()
        oneDriveSignInJob = viewModelScope.launch {
            _ui.update { it.copy(isOneDriveBusy = true, lastOneDriveMessage = "Requesting Microsoft login code…", oneDriveDevicePrompt = null) }
            val (prompt, err) = com.applemusicoffline.app.data.OneDriveStore.startDeviceSignIn(app, targetId)
            if (prompt == null) {
                _ui.update { it.copy(isOneDriveBusy = false, lastOneDriveMessage = err ?: "Could not start sign-in") }
                showToast(err ?: "Could not start sign-in")
                return@launch
            }
            // Immediately commit Microsoft device code to the OS clipboard so it's ready to paste!
            runCatching {
                val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Microsoft Sign-In Code", prompt.userCode))
            }
            _ui.update {
                it.copy(
                    isOneDriveBusy = false,
                    oneDriveDevicePrompt = prompt,
                    lastOneDriveMessage = "Code ${prompt.userCode} copied! Paste it at ${prompt.verificationUri}"
                )
            }
            showToast("Code ${prompt.userCode} copied!")
            val (ok, msg) = com.applemusicoffline.app.data.OneDriveStore.pollDeviceToken(
                app,
                prompt,
                onTransientStatus = { hint ->
                    _ui.update { it.copy(lastOneDriveMessage = hint) }
                }
            )
            _ui.update {
                it.copy(
                    oneDriveDevicePrompt = null,
                    oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                    oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                    lastOneDriveMessage = msg
                )
            }
            showToast(msg)
            if (ok) syncOneDriveAccount(targetId)
        }
    }

    fun checkOneDriveTokenNow(silentIfPending: Boolean = false) {
        val prompt = _ui.value.oneDriveDevicePrompt ?: return
        viewModelScope.launch {
            val outcome = com.applemusicoffline.app.data.OneDriveStore.checkDeviceTokenOnce(app, prompt)
            if (outcome == null) {
                if (!silentIfPending) showToast("Still waiting for Microsoft verification…")
                return@launch
            }
            val (ok, msg) = outcome
            oneDriveSignInJob?.cancel()
            oneDriveSignInJob = null
            _ui.update {
                it.copy(
                    oneDriveDevicePrompt = null,
                    oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                    oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                    lastOneDriveMessage = msg
                )
            }
            showToast(msg)
            if (ok) syncOneDriveAccount(prompt.accountId)
        }
    }

    fun cancelOneDriveSignIn() {
        oneDriveSignInJob?.cancel()
        oneDriveSignInJob = null
        _ui.update { it.copy(oneDriveDevicePrompt = null, isOneDriveBusy = false, lastOneDriveMessage = "Sign-in cancelled") }
    }

    fun syncOneDriveAccount(accountId: String) {
        viewModelScope.launch {
            _ui.update { it.copy(isOneDriveBusy = true, lastOneDriveMessage = "Syncing OneDrive account…") }
            val res = com.applemusicoffline.app.data.OneDriveStore.syncSingleAccount(app, accountId)
            repository.refreshMetadataOnly()
            _ui.update {
                it.copy(
                    isOneDriveBusy = false,
                    oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                    oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                    lastOneDriveMessage = res.message
                )
            }
            showToast(res.message)
        }
    }

    fun syncOneDriveLibrary() {
        viewModelScope.launch {
            _ui.update { it.copy(isOneDriveBusy = true, lastOneDriveMessage = "Syncing all OneDrive accounts…") }
            val res = com.applemusicoffline.app.data.OneDriveStore.syncAllAccounts(app)
            repository.refreshMetadataOnly()
            _ui.update {
                it.copy(
                    isOneDriveBusy = false,
                    oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                    oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                    lastOneDriveMessage = res.message
                )
            }
            showToast(res.message)
        }
    }

    fun signOutOneDriveAccount(accountId: String) {
        oneDriveSignInJob?.cancel()
        com.applemusicoffline.app.data.OneDriveStore.signOutAccount(app, accountId)
        repository.refreshMetadataOnly()
        _ui.update {
            it.copy(
                oneDriveDevicePrompt = null,
                oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                lastOneDriveMessage = "Signed out of account"
            )
        }
        showToast("Signed out of OneDrive account")
    }

    fun removeOneDriveAccount(accountId: String) {
        oneDriveSignInJob?.cancel()
        com.applemusicoffline.app.data.OneDriveStore.removeAccount(app, accountId)
        repository.refreshMetadataOnly()
        _ui.update {
            it.copy(
                oneDriveDevicePrompt = null,
                oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                lastOneDriveMessage = "Removed OneDrive account"
            )
        }
        showToast("Removed OneDrive account")
    }

    fun signOutOneDrive() {
        oneDriveSignInJob?.cancel()
        com.applemusicoffline.app.data.OneDriveStore.signOut(app)
        com.applemusicoffline.app.data.OneDriveStore.clearCachedSongs(app)
        repository.refreshMetadataOnly()
        _ui.update {
            it.copy(
                oneDriveDevicePrompt = null,
                oneDriveConfig = com.applemusicoffline.app.data.OneDriveStore.loadConfig(app),
                oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                lastOneDriveMessage = "Signed out of OneDrive"
            )
        }
        showToast("Signed out of OneDrive")
    }

    fun clearOneDriveCache() {
        com.applemusicoffline.app.data.OneDriveStore.clearCachedSongs(app)
        repository.refreshMetadataOnly()
        _ui.update {
            it.copy(
                oneDriveAccounts = com.applemusicoffline.app.data.OneDriveStore.loadAccounts(app),
                lastOneDriveMessage = "Cleared synced OneDrive cache"
            )
        }
        showToast("Cleared synced OneDrive tracks")
    }

    fun downloadTelegramSong(song: Song) = downloadCloudSong(song)

    fun saveTelegramConfig(cfg: com.applemusicoffline.app.data.TelegramBotConfig) {
        val cfgEd = prefs.edit()
            .putString("tg_bot_username", cfg.cleanUsername)
        com.applemusicoffline.app.data.SecureKeyVault.putEncrypted(app, cfgEd, "tg_bot_token", cfg.botToken)
        com.applemusicoffline.app.data.SecureKeyVault.putEncrypted(app, cfgEd, "tg_chat_id", cfg.chatId)
        cfgEd.apply()
        _ui.update { it.copy(telegramConfig = cfg) }
        showToast(if (cfg.hasUsername || cfg.hasOwnBotApi) "Telegram bot settings saved locally" else "Telegram settings cleared")
    }

    fun saveAcrCloudConfig(host: String, accessKey: String, accessSecret: String) {
        val cfg = com.applemusicoffline.app.data.AcrCloudConfig(
            host = host.trim(),
            accessKey = accessKey.trim(),
            accessSecret = accessSecret.trim()
        )
        val acrEd = prefs.edit().putString("acr_host", cfg.host)
        com.applemusicoffline.app.data.SecureKeyVault.putEncrypted(app, acrEd, "acr_access_key", cfg.accessKey)
        com.applemusicoffline.app.data.SecureKeyVault.putEncrypted(app, acrEd, "acr_access_secret", cfg.accessSecret)
        acrEd.apply()
        _ui.update { it.copy(acrCloudConfig = cfg) }
        showToast(if (cfg.isConfigured) "ACRCloud credentials saved locally" else "ACRCloud credentials cleared")
    }

    fun closeClipTrimmer() = _ui.update {
        it.copy(
            trimmerTargetSong = null,
            trimmerSite = null,
            trimmerOverrideTitle = "",
            trimmerOverrideMovie = "",
            trimmerOverrideArtistOrLang = "",
            trimmerInitialLanguageHint = "",
            trimmerInitialStartMs = null,
            trimmerErrorBanner = null,
            exportedClip = null,
            isExportingClip = false,
            isIdentifyingClip = false,
            isParsingPastedResult = false
        )
    }

    fun refreshTrimTrash() {
        viewModelScope.launch {
            _trimTrashClips.value = com.applemusicoffline.app.data.AudioClipTrimmer.listTrimTrashClips(app)
        }
    }

    fun deleteTrimTrashClip(clip: com.applemusicoffline.app.data.AudioClipTrimmer.TrimmedTrashClip) {
        viewModelScope.launch {
            val ok = com.applemusicoffline.app.data.AudioClipTrimmer.deleteTrimTrashClip(app, clip)
            refreshTrimTrash()
            showToast(if (ok) "Deleted \"${clip.name}\"" else "Could not delete clip")
        }
    }

    fun deleteAllTrimTrashClips() {
        viewModelScope.launch {
            val deleted = com.applemusicoffline.app.data.AudioClipTrimmer.deleteAllTrimTrashClips(app)
            refreshTrimTrash()
            showToast("Deleted $deleted trimmed ${if (deleted == 1) "clip" else "clips"}!")
        }
    }

    fun goToAlbumForSong(song: Song) {
        val normAlbum = SmartMetadataScanner.cleanMovieName(song.album).lowercase()
        val matchedAlbum = repository.albums.value.firstOrNull { it.id == song.albumId }
            ?: repository.albums.value.firstOrNull {
                val n = SmartMetadataScanner.cleanMovieName(it.name).lowercase()
                normAlbum.isNotBlank() && n == normAlbum
            }
            ?: repository.albums.value.firstOrNull { alb -> alb.songs.any { it.id == song.id } }
        _ui.update { it.copy(actionSheetSong = null, showNowPlaying = false) }
        if (matchedAlbum != null) {
            navigateTo(AppDestination.AlbumDetail(matchedAlbum.id))
        } else {
            showToast("Album not found for \"${song.title}\"")
        }
    }

    fun exportClipOnly(startMs: Long, endMs: Long) {
        val song = _ui.value.trimmerTargetSong ?: return
        viewModelScope.launch {
            _ui.update { it.copy(isExportingClip = true) }
            val exported = com.applemusicoffline.app.data.AudioClipTrimmer.trimAndExportClip(app, song, startMs, endMs)
            _ui.update { it.copy(isExportingClip = false, exportedClip = exported) }
            if (exported != null) {
                refreshTrimTrash()
                showToast("Saved to Music Trim to Trash (${com.applemusicoffline.app.data.formatMillis(exported.durationMs)})")
            } else {
                showToast("Could not export a playable clip from this file")
            }
        }
    }

    fun identifyClipWithAcrCloud(startMs: Long, endMs: Long, languageHint: String) {
        val song = _ui.value.trimmerTargetSong ?: return
        val cfg = _ui.value.acrCloudConfig
        if (!cfg.isConfigured) {
            showToast("Add your free ACRCloud Host, Access Key & Secret first")
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isIdentifyingClip = true) }
            val clip = com.applemusicoffline.app.data.AudioClipTrimmer.trimAndExportClip(app, song, startMs, endMs)
            if (clip == null) {
                _ui.update { it.copy(isIdentifyingClip = false) }
                showToast("Could not trim a playable clip for ACRCloud")
                return@launch
            }
            _ui.update { it.copy(exportedClip = clip) }
            refreshTrimTrash()
            val (match, err) = com.applemusicoffline.app.data.AcrCloudClient.identifyClip(clip.file, cfg)
            if (match == null) {
                _ui.update { it.copy(isIdentifyingClip = false) }
                showToast(err ?: "No match found in ACRCloud")
                return@launch
            }
            repository.revertSongOverride(song.id)
            val pair = SmartMetadataScanner.scanSingleSong(
                context = app,
                song = song,
                geminiApiKey = _ui.value.geminiApiKey,
                selectedGeminiModel = _ui.value.selectedGeminiModel,
                existingOverride = null,
                removeMovieFromTitle = true,
                replaceArtworkFromWiki = true,
                useGeminiAudioFallback = false,
                forceAudioAnalysis = false,
                overrideTitle = match.title,
                overrideMovie = match.album,
                overrideArtistOrLang = listOfNotNull(
                    match.artists.takeIf { it.isNotBlank() },
                    languageHint.takeIf { it.isNotBlank() } ?: match.genre
                ).joinToString(", ")
            )
            _ui.update { it.copy(isIdentifyingClip = false) }
            if (pair != null && pair.first != null) {
                val ov = pair.first!!.copy(
                    songId = song.id,
                    customGenre = languageHint.trim().ifBlank { pair.first!!.customGenre ?: match.genre },
                    source = "ACRCloud (Direct Clip)"
                )
                repository.saveSongOverride(ov)
                closeClipTrimmer()
                _ui.update {
                    it.copy(
                        aiCheckResultDialog = pair.second.copy(
                            songId = song.id,
                            originalTitle = song.title,
                            detectedLanguage = languageHint.trim().ifBlank { pair.second.detectedLanguage },
                            source = "ACRCloud Direct Upload + Web/Wikipedia"
                        )
                    )
                }
                showToast("Identified: ${ov.customTitle ?: match.title}!")
            } else {
                showToast("Matched \"${match.title}\" — saving basic ACRCloud tags")
                val fallbackOv = com.applemusicoffline.app.data.StoredSongOverride(
                    songId = song.id,
                    customTitle = match.title.ifBlank { null },
                    customArtist = match.artists.ifBlank { null },
                    customAlbumArtist = match.artists.substringBefore(",").trim().ifBlank { null },
                    customAlbum = match.album.ifBlank { null },
                    customComposer = null,
                    customDirector = null,
                    customGenre = languageHint.trim().ifBlank { match.genre },
                    customYear = match.year,
                    customArtworkPath = null,
                    source = "ACRCloud (Direct Clip)",
                    updatedAt = System.currentTimeMillis()
                )
                repository.saveSongOverride(fallbackOv)
                closeClipTrimmer()
            }
        }
    }

    private fun applyOverrideToSongForEmbedding(
        song: Song,
        ov: com.applemusicoffline.app.data.StoredSongOverride
    ): Song {
        val artUri = ov.customArtworkPath?.let { path ->
            val f = java.io.File(path)
            if (f.exists() && f.length() > 0L) Uri.fromFile(f) else null
        } ?: song.albumArtUri
        return song.copy(
            title = ov.customTitle ?: song.title,
            artist = ov.customArtist ?: song.artist,
            albumArtist = ov.customAlbumArtist ?: ov.customComposer ?: ov.customArtist ?: song.albumArtist,
            album = ov.customAlbum ?: song.album,
            genre = ov.customGenre ?: song.genre,
            year = ov.customYear ?: song.year,
            albumArtUri = artUri
        )
    }

    private fun embedOverrideInsideAudioFile(
        song: Song,
        ov: com.applemusicoffline.app.data.StoredSongOverride
    ): Boolean {
        if (song.isCloudStream) return false
        // Always stop & release the audio file first if this song is currently playing/loaded
        // so ExoPlayer never holds an open file descriptor during tag rewrite or rename,
        // and remember the exact stopped timestamp so we can reload the NEW file right there!
        val snap = playback.stopAndReleaseIfCurrent(song.id)
        val updatedSong = applyOverrideToSongForEmbedding(song, ov)
        return when (val res = com.applemusicoffline.app.data.AudioTagEmbedder.writeTagsInPlace(app, updatedSong, composer = ov.customComposer)) {
            is com.applemusicoffline.app.data.AudioTagEmbedder.TagWriteResult.Success -> {
                val freshSong = if (res.renamedTo != null || !res.newDataPath.isNullOrBlank()) {
                    val newFile = res.newDataPath?.let { java.io.File(it) }?.takeIf { it.exists() }
                    updatedSong.copy(
                        displayName = res.renamedTo ?: updatedSong.displayName,
                        dataPath = res.newDataPath ?: updatedSong.dataPath,
                        uri = newFile?.let { android.net.Uri.fromFile(it) } ?: updatedSong.uri
                    )
                } else updatedSong
                if (res.renamedTo != null) rescanDevice() else repository.refreshMetadataOnly()
                if (snap != null) {
                    playback.reloadCurrentSongAndSeek(freshSong, snap.positionMs, snap.wasPlaying)
                }
                true
            }
            is com.applemusicoffline.app.data.AudioTagEmbedder.TagWriteResult.NeedsPermission -> {
                _ui.update { it.copy(pendingTagWriteSong = updatedSong) }
                false
            }
            else -> false
        }
    }

    fun retryPendingTagWrite() {
        val pending = _ui.value.pendingTagWriteSong ?: return
        val composer = repository.database.getAllSongOverrides()[pending.id]?.customComposer
        _ui.update { it.copy(pendingTagWriteSong = null) }
        val snap = playback.stopAndReleaseIfCurrent(pending.id)
        aiQueueScope.launch {
            val res = com.applemusicoffline.app.data.AudioTagEmbedder.writeTagsInPlace(app, pending, composer = composer)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                when (res) {
                    is com.applemusicoffline.app.data.AudioTagEmbedder.TagWriteResult.Success -> {
                        val extra = buildString {
                            if (res.artworkEmbedded) append(" + cover")
                            res.renamedTo?.let { append(" · renamed to $it") }
                        }
                        val freshSong = if (res.renamedTo != null || !res.newDataPath.isNullOrBlank()) {
                            val newFile = res.newDataPath?.let { java.io.File(it) }?.takeIf { it.exists() }
                            pending.copy(
                                displayName = res.renamedTo ?: pending.displayName,
                                dataPath = res.newDataPath ?: pending.dataPath,
                                uri = newFile?.let { android.net.Uri.fromFile(it) } ?: pending.uri
                            )
                        } else pending
                        showToast("Saved inside file: \"${pending.title}\"$extra ✓")
                        if (res.renamedTo != null) rescanDevice() else repository.refreshMetadataOnly()
                        if (snap != null) {
                            playback.reloadCurrentSongAndSeek(freshSong, snap.positionMs, snap.wasPlaying)
                        }
                    }
                    is com.applemusicoffline.app.data.AudioTagEmbedder.TagWriteResult.Failed -> {
                        showToast("Could not write file tags: ${res.reason}")
                        if (snap != null) {
                            playback.reloadCurrentSongAndSeek(pending, snap.positionMs, false)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun clearPendingTagWrite() = _ui.update { it.copy(pendingTagWriteSong = null) }

    fun cancelAiQueueJob(jobId: Long) {
        cancelledAiJobIds.add(jobId)
        savedAiWorkByJobId.remove(jobId)
        _ui.update { st -> st.copy(aiQueueJobs = st.aiQueueJobs.filterNot { it.id == jobId }) }
        showToast("Removed job from AI queue")
    }

    fun retryAiQueueJob(jobId: Long) {
        val work = savedAiWorkByJobId[jobId] ?: return
        cancelledAiJobIds.remove(jobId)
        val refreshed = when (work) {
            is PendingAiWork.DeepAiClip -> work.copy(
                selectedModel = _ui.value.selectedGeminiModel,
                retryCount = work.retryCount + 1
            )
            is PendingAiWork.MetadataCheck -> work.copy(
                selectedModel = _ui.value.selectedGeminiModel,
                retryCount = work.retryCount + 1
            )
        }
        savedAiWorkByJobId[jobId] = refreshed
        updateAiJob(jobId) {
            it.copy(
                status = com.applemusicoffline.app.data.AiJobStatus.QUEUED,
                stepText = "Re-queued · waiting…",
                errorCode = null,
                errorMessage = null,
                modelUsed = _ui.value.selectedGeminiModel
            )
        }
        aiWorkChannel.trySend(refreshed)
        showToast("Retrying with ${_ui.value.selectedGeminiModel}…")
    }

    fun openAiHistoryDetail(entry: com.applemusicoffline.app.data.AiChangeHistoryEntry) {
        _ui.update { it.copy(selectedAiHistoryDetail = entry, showSmartScanSheet = false) }
    }

    fun openAiQueueJobDetail(job: com.applemusicoffline.app.data.AiQueueJob) {
        val pending = _ui.value.pendingAiApprovals[job.id]
        if (pending != null) {
            _ui.update { it.copy(activeApprovalDialog = pending, showSmartScanSheet = false) }
            return
        }
        val matchingHistory = _ui.value.aiChangeHistory.firstOrNull {
            it.songId == job.songId && !it.isError
        }
        val song = repository.getSongByIdFast(job.songId)
        val entry = matchingHistory ?: com.applemusicoffline.app.data.AiChangeHistoryEntry(
            id = job.id,
            songId = job.songId,
            originalTitle = job.songTitle,
            newTitle = job.changeSummary?.substringAfter("→ ")?.substringBefore(" (")?.trim()?.takeIf { it.isNotBlank() }
                ?: song?.title ?: job.songTitle,
            mode = job.mode.label,
            modelUsed = job.modelUsed,
            changesText = job.errorMessage ?: job.stepText,
            embeddedInFile = job.embeddedInFile,
            errorCode = job.errorCode,
            isError = job.status == com.applemusicoffline.app.data.AiJobStatus.FAILED ||
                job.status == com.applemusicoffline.app.data.AiJobStatus.LIMIT_HIT,
            timestampMs = job.queuedAtMs,
            newArtist = song?.artist.orEmpty(),
            newAlbum = song?.album.orEmpty(),
            newAlbumArtist = song?.albumArtist.orEmpty(),
            newGenre = song?.genre.orEmpty(),
            newYear = song?.year ?: 0
        )
        _ui.update { it.copy(selectedAiHistoryDetail = entry, showSmartScanSheet = false) }
    }

    fun closeAiHistoryDetail() = _ui.update { it.copy(selectedAiHistoryDetail = null, showSmartScanSheet = true) }

    private fun aiPendingArtDir(): java.io.File =
        java.io.File(app.cacheDir, "ai_pending_art").apply { mkdirs() }

    /**
     * Moves freshly downloaded cover art to a temporary staging folder AND immediately restores
     * the song's previous cover art so nothing changes on screen or disk until the user taps Approve!
     */
    private fun stageFetchedArtAndRestoreExisting(
        jobId: Long,
        songId: Long,
        fetchedArtPath: String?,
        prevOverride: com.applemusicoffline.app.data.StoredSongOverride?,
        prevBackupPath: String?
    ): String? {
        var stagedPath: String? = null
        if (!fetchedArtPath.isNullOrBlank()) {
            val fetchedFile = java.io.File(fetchedArtPath)
            if (fetchedFile.exists() && fetchedFile.length() > 0L) {
                val staged = java.io.File(aiPendingArtDir(), "pending_${jobId}_${songId}.jpg")
                runCatching {
                    fetchedFile.copyTo(staged, overwrite = true)
                    stagedPath = staged.absolutePath
                }
            }
        }
        // Restore original custom_art file immediately so the song looks 100% untouched before approval!
        val realArtTarget = java.io.File(java.io.File(app.filesDir, "custom_art"), "song_${songId}.jpg")
        if (prevOverride?.customArtworkPath != null && !prevBackupPath.isNullOrBlank()) {
            runCatching {
                val bf = java.io.File(prevBackupPath)
                if (bf.exists()) {
                    realArtTarget.parentFile?.mkdirs()
                    bf.copyTo(realArtTarget, overwrite = true)
                }
            }
        } else if (prevOverride == null) {
            runCatching { realArtTarget.delete() }
        }
        return stagedPath
    }

    private fun buildFormattedPreview(ov: com.applemusicoffline.app.data.StoredSongOverride): String = buildString {
        val t = ov.customTitle.orEmpty()
        val m = ov.customAlbum.orEmpty()
        val a = ov.customArtist.orEmpty()
        if (t.isNotBlank() && m.isNotBlank()) appendLine("$t - From \"$m\"")
        else if (t.isNotBlank()) appendLine(t)
        if (a.isNotBlank()) appendLine(a)
        if (t.isNotBlank() && m.isNotBlank()) appendLine("$t (From \"$m\")")
        else if (m.isNotBlank()) appendLine(m)
    }.trim()

    fun dismissApprovalDialog() {
        _ui.update { it.copy(activeApprovalDialog = null) }
    }

    fun discardPendingAi(approval: com.applemusicoffline.app.data.PendingAiApproval) {
        approval.stagedArtPath?.let { p -> runCatching { java.io.File(p).delete() } }
        approval.prevArtBackupPath?.let { p -> runCatching { java.io.File(p).delete() } }
        _ui.update { st ->
            st.copy(
                pendingAiApprovals = st.pendingAiApprovals - approval.jobId,
                activeApprovalDialog = if (st.activeApprovalDialog?.jobId == approval.jobId) null else st.activeApprovalDialog,
                aiQueueJobs = st.aiQueueJobs.filterNot { it.id == approval.jobId }
            )
        }
        showToast("Discarded — no changes made to \"${approval.song.title}\"")
    }

    fun approvePendingAi(approval: com.applemusicoffline.app.data.PendingAiApproval) {
        _ui.update { st ->
            st.copy(
                pendingAiApprovals = st.pendingAiApprovals - approval.jobId,
                activeApprovalDialog = if (st.activeApprovalDialog?.jobId == approval.jobId) null else st.activeApprovalDialog
            )
        }
        aiQueueScope.launch {
            var finalArtPath: String? = approval.prevOverride?.customArtworkPath
            val staged = approval.stagedArtPath
            if (!staged.isNullOrBlank()) {
                val sf = java.io.File(staged)
                if (sf.exists() && sf.length() > 0L) {
                    val dst = java.io.File(
                        java.io.File(app.filesDir, "custom_art").apply { mkdirs() },
                        "song_${approval.song.id}.jpg"
                    )
                    runCatching {
                        sf.copyTo(dst, overwrite = true)
                        finalArtPath = dst.absolutePath
                    }
                    runCatching { sf.delete() }
                }
            }
            val finalOv = approval.proposedOverride.copy(
                customArtworkPath = finalArtPath,
                updatedAt = System.currentTimeMillis()
            )
            repository.saveSongOverride(finalOv)
            val embedded = embedOverrideInsideAudioFile(approval.song, finalOv)
            recordAiChangeHistory(
                song = approval.song,
                newTitle = finalOv.customTitle ?: approval.song.title,
                mode = approval.mode,
                modelUsed = approval.modelUsed,
                ov = finalOv,
                embeddedInFile = embedded,
                rateLimitNote = approval.rateLimitNote,
                prevOverride = approval.prevOverride,
                prevArtBackupPath = approval.prevArtBackupPath
            )
            val nonce = aiUndoNonce.getAndIncrement()
            val undoEntry = AiUndoEntry(
                songId = approval.song.id,
                previousOverride = approval.prevOverride,
                backupArtPath = approval.prevArtBackupPath
            )
            updateAiJob(approval.jobId) {
                it.copy(
                    status = if (approval.rateLimitReached) com.applemusicoffline.app.data.AiJobStatus.LIMIT_HIT
                    else com.applemusicoffline.app.data.AiJobStatus.DONE,
                    stepText = if (embedded) "Approved & embedded in file ✓" else "Approved & saved in library ✓",
                    changeSummary = "${approval.song.title} → ${finalOv.customTitle ?: approval.song.title} (${finalOv.customAlbum ?: ""})",
                    modelUsed = approval.modelUsed,
                    embeddedInFile = embedded,
                    errorMessage = approval.rateLimitNote
                )
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showAiUndoBanner("Saved \"${finalOv.customTitle ?: approval.song.title}\"", listOf(undoEntry), nonce)
                showToast(
                    if (embedded) "Approved & embedded in file: ${finalOv.customTitle ?: approval.song.title} ✓"
                    else "Approved & saved: ${finalOv.customTitle ?: approval.song.title} ✓"
                )
            }
            // Cache artist & composer Wikipedia portraits asynchronously after approval
            val aFile = finalOv.customArtist?.let { SmartMetadataScanner.fetchArtistPortraitCached(app, it) }
            val cFile = finalOv.customComposer?.let { SmartMetadataScanner.fetchDirectorPortraitCached(app, it) }
            if (aFile != null || cFile != null) repository.refreshMetadataOnly()
        }
    }

    fun restoreFromHistory(entry: com.applemusicoffline.app.data.AiChangeHistoryEntry) {
        if (entry.isError || entry.restored) return
        val song = repository.getSongByIdFast(entry.songId)
        if (song == null) {
            showToast("Song not found in library")
            return
        }
        aiQueueScope.launch {
            var restoredArtPath: String? = null
            if (entry.prevArtBackupPath.isNotBlank()) {
                val backupFile = java.io.File(entry.prevArtBackupPath)
                if (backupFile.exists() && backupFile.length() > 0L) {
                    val dst = java.io.File(
                        entry.prevCustomArtPath.ifBlank {
                            java.io.File(java.io.File(app.filesDir, "custom_art").apply { mkdirs() }, "song_${entry.songId}.jpg").absolutePath
                        }
                    )
                    runCatching {
                        dst.parentFile?.mkdirs()
                        backupFile.copyTo(dst, overwrite = true)
                        restoredArtPath = dst.absolutePath
                    }
                }
            }

            val restoreOv: com.applemusicoffline.app.data.StoredSongOverride?
            val embedded: Boolean
            if (entry.hadPrevOverride) {
                val ov = com.applemusicoffline.app.data.StoredSongOverride(
                    songId = entry.songId,
                    customTitle = entry.prevTitle.takeIf { it.isNotBlank() },
                    customArtist = entry.prevArtist.takeIf { it.isNotBlank() },
                    customAlbumArtist = entry.prevAlbumArtist.takeIf { it.isNotBlank() },
                    customAlbum = entry.prevAlbum.takeIf { it.isNotBlank() },
                    customComposer = entry.prevComposer.takeIf { it.isNotBlank() },
                    customDirector = entry.prevDirector.takeIf { it.isNotBlank() },
                    customGenre = entry.prevGenre.takeIf { it.isNotBlank() },
                    customYear = entry.prevYear.takeIf { it > 0 },
                    customArtworkPath = restoredArtPath,
                    source = entry.prevSource.ifBlank { "Restored" },
                    updatedAt = System.currentTimeMillis()
                )
                restoreOv = ov
                repository.saveSongOverride(ov)
                embedded = embedOverrideInsideAudioFile(song, ov)
            } else {
                // No override existed previously — revert override row & write back the original tags!
                SmartMetadataScanner.deleteCustomArt(app, entry.songId)
                repository.revertSongOverride(entry.songId)
                val revertOv = com.applemusicoffline.app.data.StoredSongOverride(
                    songId = entry.songId,
                    customTitle = entry.prevTitle.takeIf { it.isNotBlank() },
                    customArtist = entry.prevArtist.takeIf { it.isNotBlank() },
                    customAlbumArtist = entry.prevAlbumArtist.takeIf { it.isNotBlank() },
                    customAlbum = entry.prevAlbum.takeIf { it.isNotBlank() },
                    customComposer = entry.prevComposer.takeIf { it.isNotBlank() },
                    customDirector = entry.prevDirector.takeIf { it.isNotBlank() },
                    customGenre = entry.prevGenre.takeIf { it.isNotBlank() },
                    customYear = entry.prevYear.takeIf { it > 0 },
                    customArtworkPath = null,
                    source = "Restored",
                    updatedAt = System.currentTimeMillis()
                )
                restoreOv = revertOv
                embedded = embedOverrideInsideAudioFile(song, revertOv)
            }

            val updatedHistory = com.applemusicoffline.app.data.AiHistoryStore.markRestored(app, entry.id)
            _ui.update { st ->
                st.copy(
                    aiChangeHistory = updatedHistory,
                    selectedAiHistoryDetail = if (st.selectedAiHistoryDetail?.id == entry.id) {
                        entry.copy(restored = true)
                    } else st.selectedAiHistoryDetail
                )
            }
            repository.refreshMetadataOnly()
            val label = restoreOv.customTitle ?: entry.prevTitle.ifBlank { entry.originalTitle }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showToast(
                    if (embedded) "Restored previous data inside file: \"$label\" ✓"
                    else "Restored previous data for \"$label\" ✓"
                )
            }
        }
    }

    fun rerunDeepAiFromDetail(
        entry: com.applemusicoffline.app.data.AiChangeHistoryEntry,
        correctionNote: String
    ) {
        val song = repository.getSongByIdFast(entry.songId)
        if (song == null) {
            showToast("Song not found in library")
            return
        }
        val cleanNote = correctionNote.trim()
        val parsed = SmartMetadataScanner.parseNaturalHint(cleanNote)
        _ui.update { it.copy(selectedAiHistoryDetail = null, showSmartScanSheet = false) }
        openDeepAiTrimmer(
            song = song,
            overrideTitle = parsed.title,
            overrideMovie = parsed.movie,
            overrideArtistOrLang = cleanNote
        )
    }

    fun rerunMetadataAiFromDetail(
        entry: com.applemusicoffline.app.data.AiChangeHistoryEntry,
        correctionNote: String
    ) {
        val song = repository.getSongByIdFast(entry.songId)
        if (song == null) {
            showToast("Song not found in library")
            return
        }
        val cleanNote = correctionNote.trim()
        val parsed = SmartMetadataScanner.parseNaturalHint(cleanNote)
        _ui.update { it.copy(selectedAiHistoryDetail = null) }
        runSingleSongAiCheck(
            song = song,
            forceAudioAnalysis = false,
            overrideTitle = parsed.title,
            overrideMovie = parsed.movie,
            overrideArtistOrLang = cleanNote
        )
    }

    fun retryAiFromHistory(entry: com.applemusicoffline.app.data.AiChangeHistoryEntry) {
        val song = repository.getSongByIdFast(entry.songId)
        if (song == null) {
            showToast("Song not found in library")
            return
        }
        if (entry.mode.contains("Deep", ignoreCase = true)) {
            openDeepAiTrimmer(song)
            _ui.update { it.copy(showSmartScanSheet = false) }
        } else {
            runSingleSongAiCheck(song, forceAudioAnalysis = false)
        }
    }

    private fun scheduleAiRetry(work: PendingAiWork, errorMsg: String, modelLabel: String) {
        if (work.jobId in cancelledAiJobIds) return
        val nextRetry = work.retryCount + 1
        val delaySec = when (nextRetry) {
            1 -> 10
            2 -> 20
            3 -> 30
            4 -> 45
            else -> 60
        }
        val (errCode, shortMsg) = com.applemusicoffline.app.data.AiErrorFormatter.shorten(errorMsg, "HTTP 503")
        updateAiJob(work.jobId) {
            it.copy(
                status = com.applemusicoffline.app.data.AiJobStatus.QUEUED,
                stepText = "$errCode busy · retrying in ${delaySec}s (#$nextRetry)",
                errorCode = errCode,
                errorMessage = shortMsg,
                modelUsed = modelLabel,
                retryCount = nextRetry
            )
        }
        val nextWork = when (work) {
            is PendingAiWork.DeepAiClip -> work.copy(retryCount = nextRetry)
            is PendingAiWork.MetadataCheck -> work.copy(retryCount = nextRetry)
        }
        savedAiWorkByJobId[work.jobId] = nextWork
        // Delay off-queue so other songs continue processing immediately while this one stays queued!
        aiQueueScope.launch {
            kotlinx.coroutines.delay(delaySec * 1000L)
            if (nextWork.jobId !in cancelledAiJobIds) {
                aiWorkChannel.trySend(nextWork)
            }
        }
    }

    fun clearFinishedAiQueueJobs() {
        _ui.update { st ->
            st.copy(
                aiQueueJobs = st.aiQueueJobs.filter {
                    it.status == com.applemusicoffline.app.data.AiJobStatus.QUEUED ||
                        it.status == com.applemusicoffline.app.data.AiJobStatus.RUNNING
                }
            )
        }
    }

    fun clearAiChangeHistory() {
        com.applemusicoffline.app.data.AiHistoryStore.clear(app)
        _ui.update { it.copy(aiChangeHistory = emptyList()) }
        showToast("Cleared AI change history")
    }

    private fun updateAiJob(jobId: Long, transform: (com.applemusicoffline.app.data.AiQueueJob) -> com.applemusicoffline.app.data.AiQueueJob) {
        _ui.update { st ->
            st.copy(aiQueueJobs = st.aiQueueJobs.map { if (it.id == jobId) transform(it) else it })
        }
    }

    private fun recordAiErrorHistory(
        song: Song,
        mode: String,
        modelUsed: String?,
        errorCode: String,
        shortMessage: String
    ) {
        val entry = com.applemusicoffline.app.data.AiChangeHistoryEntry(
            id = System.currentTimeMillis() + (song.id and 0xFFL),
            songId = song.id,
            originalTitle = song.title,
            newTitle = song.title,
            mode = mode,
            modelUsed = modelUsed,
            changesText = shortMessage,
            embeddedInFile = false,
            errorCode = errorCode,
            rateLimitNote = if (errorCode == "HTTP 429") shortMessage else null,
            isError = true,
            timestampMs = System.currentTimeMillis()
        )
        val updated = com.applemusicoffline.app.data.AiHistoryStore.append(app, entry)
        _ui.update { it.copy(aiChangeHistory = updated) }
    }

    private fun recordAiChangeHistory(
        song: Song,
        newTitle: String,
        mode: String,
        modelUsed: String?,
        ov: com.applemusicoffline.app.data.StoredSongOverride,
        embeddedInFile: Boolean,
        rateLimitNote: String? = null,
        prevOverride: com.applemusicoffline.app.data.StoredSongOverride? = null,
        prevArtBackupPath: String? = null
    ) {
        val entryId = System.currentTimeMillis() + (song.id and 0xFFL)
        val persistentArtBackup = prevArtBackupPath?.takeIf { it.isNotBlank() }?.let { srcPath ->
            com.applemusicoffline.app.data.AiHistoryStore.backupPreviousArt(app, song.id, entryId, srcPath)
        }
        val parts = buildList {
            if (!ov.customTitle.isNullOrBlank() && ov.customTitle != song.title) add("Title")
            if (!ov.customArtist.isNullOrBlank()) add("Artist")
            if (!ov.customAlbum.isNullOrBlank()) add("Album")
            if (!ov.customComposer.isNullOrBlank()) add("Composer")
            if (!ov.customGenre.isNullOrBlank()) add("Genre")
            if (ov.customYear != null && ov.customYear > 0) add("Year")
            if (!ov.customArtworkPath.isNullOrBlank()) add("Cover")
            if (embeddedInFile) add("Inside File ✓")
        }.joinToString(" · ")
        val entry = com.applemusicoffline.app.data.AiChangeHistoryEntry(
            id = entryId,
            songId = song.id,
            originalTitle = prevOverride?.customTitle ?: song.title,
            newTitle = newTitle,
            mode = mode,
            modelUsed = modelUsed,
            changesText = parts.ifBlank { "Updated metadata" },
            embeddedInFile = embeddedInFile,
            rateLimitNote = rateLimitNote,
            timestampMs = System.currentTimeMillis(),
            newArtist = ov.customArtist.orEmpty(),
            newAlbum = ov.customAlbum.orEmpty(),
            newAlbumArtist = ov.customAlbumArtist.orEmpty(),
            newComposer = ov.customComposer.orEmpty(),
            newDirector = ov.customDirector.orEmpty(),
            newGenre = ov.customGenre.orEmpty(),
            newYear = ov.customYear ?: 0,
            coverUpdated = !ov.customArtworkPath.isNullOrBlank(),
            hadPrevOverride = prevOverride != null,
            prevTitle = prevOverride?.customTitle ?: song.title,
            prevArtist = prevOverride?.customArtist ?: song.artist,
            prevAlbum = prevOverride?.customAlbum ?: song.album,
            prevAlbumArtist = prevOverride?.customAlbumArtist ?: song.albumArtist,
            prevComposer = prevOverride?.customComposer.orEmpty(),
            prevDirector = prevOverride?.customDirector.orEmpty(),
            prevGenre = prevOverride?.customGenre ?: song.genre,
            prevYear = prevOverride?.customYear ?: song.year,
            prevSource = prevOverride?.source ?: "Original File",
            prevArtBackupPath = persistentArtBackup.orEmpty(),
            prevCustomArtPath = prevOverride?.customArtworkPath.orEmpty()
        )
        val updated = com.applemusicoffline.app.data.AiHistoryStore.append(app, entry)
        _ui.update { it.copy(aiChangeHistory = updated) }
    }

    private fun startAiQueueWorker() {
        aiQueueScope.launch {
            for (work in aiWorkChannel) {
                if (work.jobId in cancelledAiJobIds) continue
                runCatching {
                    when (work) {
                        is PendingAiWork.DeepAiClip -> processDeepAiClipJob(work)
                        is PendingAiWork.MetadataCheck -> processMetadataCheckJob(work)
                    }
                }.onFailure { ex ->
                    if (work.jobId !in cancelledAiJobIds) {
                        val (errCode, shortMsg) = com.applemusicoffline.app.data.AiErrorFormatter.shorten(ex.message)
                        updateAiJob(work.jobId) {
                            it.copy(
                                status = com.applemusicoffline.app.data.AiJobStatus.FAILED,
                                stepText = errCode,
                                errorCode = errCode,
                                errorMessage = shortMsg
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun processDeepAiClipJob(work: PendingAiWork.DeepAiClip) {
        if (work.jobId in cancelledAiJobIds) return
        val song = work.song
        val apiKey = _ui.value.geminiApiKey
        val cachedClipFile = work.preTrimmedFile?.takeIf { it.exists() && it.length() > 4096L }
        val clipFile: java.io.File
        val clipMime: String

        if (cachedClipFile != null && !work.preTrimmedMime.isNullOrBlank()) {
            clipFile = cachedClipFile
            clipMime = work.preTrimmedMime
        } else {
            updateAiJob(work.jobId) {
                it.copy(status = com.applemusicoffline.app.data.AiJobStatus.RUNNING, stepText = "Trimming clip…")
            }
            val clip = com.applemusicoffline.app.data.AudioClipTrimmer.trimAndExportClip(app, song, work.startMs, work.endMs)
            if (clip == null) {
                val (errCode, shortMsg) = com.applemusicoffline.app.data.AiErrorFormatter.shorten("Could not trim clip", "TRIM")
                updateAiJob(work.jobId) {
                    it.copy(
                        status = com.applemusicoffline.app.data.AiJobStatus.FAILED,
                        stepText = errCode,
                        errorCode = errCode,
                        errorMessage = shortMsg
                    )
                }
                recordAiErrorHistory(song, "Deep AI", work.selectedModel, errCode, shortMsg)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    showToast("Deep AI failed: $shortMsg")
                }
                return
            }
            clipFile = clip.file
            clipMime = clip.mimeType
            savedAiWorkByJobId[work.jobId] = work.copy(preTrimmedFile = clipFile, preTrimmedMime = clipMime)
            refreshTrimTrash()
        }
        val parsedNotes = SmartMetadataScanner.parseNaturalHint(work.userNotes)
        val extractedLang = parsedNotes.language.orEmpty()
        val ovTitle = work.overrideTitle.ifBlank { parsedNotes.title }
        val ovMovie = work.overrideMovie.ifBlank { parsedNotes.movie }
        val ovArtistOrLang = listOf(
            work.overrideArtistOrLang,
            parsedNotes.actor,
            parsedNotes.singer
        ).filter { it.isNotBlank() }.distinct().joinToString(", ")

        updateAiJob(work.jobId) {
            it.copy(
                status = com.applemusicoffline.app.data.AiJobStatus.RUNNING,
                stepText = if (work.retryCount > 0) "Retrying with ${work.selectedModel} (#${work.retryCount})…"
                else "Analyzing with ${work.selectedModel}…"
            )
        }
        // Use clean filename seed on re-run so a previous WRONG AI title/album never poisons this fresh Deep AI pass!
        val rawFileTitleSeed = SmartMetadataScanner.cleanSongTitleOnly(song.displayName.substringBeforeLast('.'))
            .ifBlank { song.title }
        val clipOutcome = SmartMetadataScanner.identifyClipFileWithFreeGemini(
            clipFile = clipFile,
            mimeType = clipMime,
            apiKey = apiKey,
            selectedModel = work.selectedModel,
            songHint = ovTitle.ifBlank { rawFileTitleSeed },
            movieHint = ovMovie,
            artistHint = ovArtistOrLang,
            languageHint = extractedLang,
            userDescription = work.userNotes
        )
        val gTitle = clipOutcome.songTitle
        if (gTitle.isNullOrBlank()) {
            val rawErr = clipOutcome.error ?: "Gemini AI could not identify this clip"
            if (clipOutcome.transientUnavailable) {
                // HTTP 503 / temporarily overloaded: KEEP IN QUEUE and auto-retry with backoff!
                scheduleAiRetry(
                    work = work.copy(preTrimmedFile = clipFile, preTrimmedMime = clipMime),
                    errorMsg = rawErr,
                    modelLabel = work.selectedModel
                )
                return
            }
            val (errCode, shortMsg) = com.applemusicoffline.app.data.AiErrorFormatter.shorten(
                rawErr,
                if (clipOutcome.rateLimitReached) "HTTP 429" else "NO_MATCH"
            )
            updateAiJob(work.jobId) {
                it.copy(
                    status = if (clipOutcome.rateLimitReached) com.applemusicoffline.app.data.AiJobStatus.LIMIT_HIT
                    else com.applemusicoffline.app.data.AiJobStatus.FAILED,
                    stepText = errCode,
                    errorCode = errCode,
                    errorMessage = shortMsg,
                    modelUsed = work.selectedModel
                )
            }
            recordAiErrorHistory(song, "Deep AI", work.selectedModel, errCode, shortMsg)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                Toast.makeText(app, "${song.title} ($errCode): $shortMsg", Toast.LENGTH_LONG).show()
            }
            return
        }

        val gMovie = clipOutcome.movieOrAlbum
        val gArtists = clipOutcome.artists
        val gLanguage = extractedLang.ifBlank { clipOutcome.language.orEmpty() }
        val nonce = aiUndoNonce.getAndIncrement()
        val prevOv = repository.database.getAllSongOverrides()[song.id]
        val undoEntry = backupOverrideForUndo(song.id, prevOv, nonce)

        updateAiJob(work.jobId) {
            it.copy(stepText = "Fetching HD cover & preparing preview…")
        }
        val pair = SmartMetadataScanner.scanSingleSong(
            context = app,
            song = song,
            geminiApiKey = apiKey,
            selectedGeminiModel = work.selectedModel,
            existingOverride = null,
            removeMovieFromTitle = true,
            replaceArtworkFromWiki = true,
            useGeminiAudioFallback = false,
            forceAudioAnalysis = false,
            userHint = work.userNotes,
            overrideTitle = ovTitle.ifBlank { gTitle },
            overrideMovie = ovMovie.ifBlank { gMovie },
            overrideArtistOrLang = listOfNotNull(
                gArtists.takeIf { it.isNotBlank() },
                parsedNotes.singer.takeIf { it.isNotBlank() },
                gLanguage.takeIf { it.isNotBlank() }
            ).distinct().joinToString(", ")
        )
        val baseOv = pair?.first
        val usedModelLabel = clipOutcome.usedModel ?: work.selectedModel

        // Strict accuracy priority on Deep AI:
        //  - User explicit correction ALWAYS wins first
        //  - Gemini's freshly heard Title & TRUE Language win over any mismatched iTunes hit!
        //  - Only trust iTunes cover art if its album matches the target movie closely (prevents wrong movie posters!).
        val targetTitle = SmartMetadataScanner.toTitleCaseMetadata(
            ovTitle.ifBlank { gTitle }.ifBlank { baseOv?.customTitle.orEmpty() }
        )
        val cleanGMovie = SmartMetadataScanner.cleanMovieName(gMovie)
        val targetMovie = SmartMetadataScanner.toTitleCaseMetadata(
            ovMovie.ifBlank { cleanGMovie }.ifBlank { SmartMetadataScanner.cleanMovieName(baseOv?.customAlbum.orEmpty()) }
        )
        val baseAlbumMatchesTarget = run {
            val ba = baseOv?.customAlbum.orEmpty().lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val tm = targetMovie.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            tm.isBlank() || ba.isBlank() || ba.contains(tm) || tm.contains(ba)
        }
        val targetArtists = SmartMetadataScanner.toTitleCaseMetadata(
            (if (baseAlbumMatchesTarget) baseOv?.customArtist?.takeIf { !it.equals("Unknown Artist", true) } else null)
                ?: gArtists.takeIf { it.isNotBlank() }
                ?: baseOv?.customArtist.orEmpty()
        )
        val targetComposer = (if (baseAlbumMatchesTarget) baseOv?.customComposer else null)
            ?.takeIf { it.isNotBlank() }
            ?: clipOutcome.musicDirector?.takeIf { it.isNotBlank() }
        val targetAlbumArtist = SmartMetadataScanner.toTitleCaseMetadata(
            targetComposer?.takeIf { it.isNotBlank() }
                ?: (if (baseAlbumMatchesTarget) baseOv?.customAlbumArtist?.takeIf { !it.equals("Unknown Artist", true) } else null)
                ?: targetArtists.substringBefore(",").trim()
        )
        val targetDirector = (if (baseAlbumMatchesTarget) baseOv?.customDirector else null)
            ?.takeIf { it.isNotBlank() }
            ?: clipOutcome.director?.takeIf { it.isNotBlank() }
        val targetGenreOrLang = SmartMetadataScanner.toTitleCaseMetadata(
            extractedLang.ifBlank { clipOutcome.language.orEmpty() }
                .ifBlank { baseOv?.customGenre?.takeIf { !it.equals("Music", true) }.orEmpty() }
                .ifBlank { clipOutcome.genre }
        )
        val safeCoverPath = if (baseAlbumMatchesTarget) {
            baseOv?.customArtworkPath
        } else {
            // Mismatched iTunes movie poster rejected — fetch official Wikipedia poster for targetMovie!
            val wikiHits = SmartMetadataScanner.searchSelectableCoverImages("$targetMovie film")
            val wikiUrl = wikiHits.firstOrNull { it.sourceLabel == "Wikipedia" }?.imageUrl
                ?: wikiHits.firstOrNull()?.imageUrl
            wikiUrl?.let { SmartMetadataScanner.saveCustomImageFromUrl(app, song.id, it) }
        }

        val stagedArtPath = stageFetchedArtAndRestoreExisting(
            jobId = work.jobId,
            songId = song.id,
            fetchedArtPath = safeCoverPath,
            prevOverride = prevOv,
            prevBackupPath = undoEntry.backupArtPath
        )
        val finalOv = com.applemusicoffline.app.data.StoredSongOverride(
            songId = song.id,
            customTitle = targetTitle.takeIf { it.isNotBlank() },
            customArtist = targetArtists.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) },
            customAlbumArtist = targetAlbumArtist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) },
            customAlbum = targetMovie.takeIf { it.isNotBlank() },
            customComposer = targetComposer?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customDirector = targetDirector?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customGenre = targetGenreOrLang.takeIf { it.isNotBlank() },
            customYear = (if (baseAlbumMatchesTarget) baseOv?.customYear else null) ?: clipOutcome.year,
            customArtworkPath = stagedArtPath,
            source = "Deep AI ($usedModelLabel)",
            updatedAt = System.currentTimeMillis()
        )
        val approval = com.applemusicoffline.app.data.PendingAiApproval(
            jobId = work.jobId,
            song = song,
            mode = "Deep AI",
            modelUsed = usedModelLabel,
            proposedOverride = finalOv,
            stagedArtPath = stagedArtPath,
            formattedPreview = buildFormattedPreview(finalOv),
            prevOverride = prevOv,
            prevArtBackupPath = undoEntry.backupArtPath,
            rateLimitNote = clipOutcome.rateLimitNotice,
            rateLimitReached = clipOutcome.rateLimitReached
        )
        updateAiJob(work.jobId) {
            it.copy(
                status = com.applemusicoffline.app.data.AiJobStatus.AWAITING_APPROVAL,
                stepText = "Ready · Tap to review & approve",
                changeSummary = "${song.title} → ${finalOv.customTitle ?: gTitle} (${finalOv.customAlbum ?: ""})",
                modelUsed = usedModelLabel,
                errorMessage = clipOutcome.rateLimitNotice
            )
        }
        _ui.update { st ->
            st.copy(
                pendingAiApprovals = st.pendingAiApprovals + (work.jobId to approval),
                activeApprovalDialog = st.activeApprovalDialog ?: approval
            )
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            showToast("Fetched \"${finalOv.customTitle ?: gTitle}\" — tap Approve to save!")
        }
    }

    private suspend fun processMetadataCheckJob(work: PendingAiWork.MetadataCheck) {
        if (work.jobId in cancelledAiJobIds) return
        val song = work.song
        val apiKey = _ui.value.geminiApiKey
        updateAiJob(work.jobId) {
            it.copy(
                status = com.applemusicoffline.app.data.AiJobStatus.RUNNING,
                stepText = if (work.retryCount > 0) "Retrying Web & AI (#${work.retryCount})…"
                else "Searching Web & Wikipedia…"
            )
        }
        val nonce = aiUndoNonce.getAndIncrement()
        val prevOv = repository.database.getAllSongOverrides()[song.id]
        val undoEntry = backupOverrideForUndo(song.id, prevOv, nonce)
        val pair = SmartMetadataScanner.scanSingleSong(
            context = app,
            song = song,
            geminiApiKey = apiKey,
            selectedGeminiModel = work.selectedModel,
            existingOverride = null,
            removeMovieFromTitle = true,
            replaceArtworkFromWiki = true,
            useGeminiAudioFallback = true,
            forceAudioAnalysis = false,
            overrideTitle = work.overrideTitle,
            overrideMovie = work.overrideMovie,
            overrideArtistOrLang = work.overrideArtistOrLang,
            onStep = { step -> updateAiJob(work.jobId) { it.copy(stepText = step) } }
        )
        val ov = pair?.first
        val summary = pair?.second
        if (ov != null && summary != null) {
            val stagedArtPath = stageFetchedArtAndRestoreExisting(
                jobId = work.jobId,
                songId = song.id,
                fetchedArtPath = ov.customArtworkPath,
                prevOverride = prevOv,
                prevBackupPath = undoEntry.backupArtPath
            )
            val cleanAlbum = SmartMetadataScanner.cleanMovieName(ov.customAlbum.orEmpty())
                .ifBlank { ov.customAlbum.orEmpty() }
            val proposed = ov.copy(
                customTitle = SmartMetadataScanner.toTitleCaseMetadata(ov.customTitle.orEmpty()).takeIf { it.isNotBlank() },
                customArtist = SmartMetadataScanner.toTitleCaseMetadata(ov.customArtist.orEmpty()).takeIf { it.isNotBlank() },
                customAlbum = SmartMetadataScanner.toTitleCaseMetadata(cleanAlbum).takeIf { it.isNotBlank() },
                customArtworkPath = stagedArtPath
            )
            val approval = com.applemusicoffline.app.data.PendingAiApproval(
                jobId = work.jobId,
                song = song,
                mode = "Metadata",
                modelUsed = work.selectedModel,
                proposedOverride = proposed,
                stagedArtPath = stagedArtPath,
                formattedPreview = buildFormattedPreview(proposed),
                prevOverride = prevOv,
                prevArtBackupPath = undoEntry.backupArtPath,
                rateLimitNote = summary.rateLimitNotice,
                rateLimitReached = summary.rateLimitReached
            )
            updateAiJob(work.jobId) {
                it.copy(
                    status = com.applemusicoffline.app.data.AiJobStatus.AWAITING_APPROVAL,
                    stepText = "Ready · Tap to review & approve",
                    changeSummary = "${song.title} → ${summary.newTitle} (${proposed.customAlbum ?: summary.newAlbum})",
                    modelUsed = work.selectedModel,
                    errorMessage = summary.rateLimitNotice
                )
            }
            _ui.update { st ->
                st.copy(
                    pendingAiApprovals = st.pendingAiApprovals + (work.jobId to approval),
                    activeApprovalDialog = st.activeApprovalDialog ?: approval
                )
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (summary.rateLimitReached) {
                    Toast.makeText(app, summary.rateLimitNotice ?: "AI model limit reached", Toast.LENGTH_LONG).show()
                } else {
                    showToast("Fetched \"${proposed.customTitle ?: summary.newTitle}\" — tap Approve to save!")
                }
            }
        } else {
            prevOv?.let {
                undoEntry.backupArtPath?.let { bp ->
                    prevOv.customArtworkPath?.let { dst ->
                        runCatching { java.io.File(bp).copyTo(java.io.File(dst), overwrite = true) }
                    }
                }
                repository.saveSongOverride(it)
            }
            cleanupUndoFiles(listOf(undoEntry))
            if (summary?.transientUnavailable == true) {
                // HTTP 503 / temporarily overloaded: KEEP IN QUEUE and auto-retry with backoff!
                scheduleAiRetry(
                    work = work,
                    errorMsg = summary.diagnosticNote ?: "Model temporarily busy (HTTP 503)",
                    modelLabel = work.selectedModel
                )
                return
            }
            val rawErr = summary?.rateLimitNotice ?: summary?.diagnosticNote ?: "No metadata match found"
            val (errCode, shortMsg) = com.applemusicoffline.app.data.AiErrorFormatter.shorten(
                rawErr,
                if (summary?.rateLimitReached == true) "HTTP 429" else "NO_MATCH"
            )
            updateAiJob(work.jobId) {
                it.copy(
                    status = if (summary?.rateLimitReached == true) com.applemusicoffline.app.data.AiJobStatus.LIMIT_HIT
                    else com.applemusicoffline.app.data.AiJobStatus.FAILED,
                    stepText = errCode,
                    errorCode = errCode,
                    errorMessage = shortMsg
                )
            }
            recordAiErrorHistory(song, "Metadata", work.selectedModel, errCode, shortMsg)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showToast("${song.title} ($errCode): $shortMsg")
            }
        }
    }

    fun identifyClipWithGemini(startMs: Long, endMs: Long, userNotes: String) {
        val state = _ui.value
        val song = state.trimmerTargetSong ?: return
        if (state.geminiApiKey.isBlank()) {
            val msg = "Add your free Gemini API key in Home → ✨ Smart AI Scan first."
            _ui.update { it.copy(trimmerErrorBanner = msg) }
            showToast(msg)
            return
        }
        val jobId = aiJobIdGen.getAndIncrement()
        val job = com.applemusicoffline.app.data.AiQueueJob(
            id = jobId,
            songId = song.id,
            songTitle = song.title,
            mode = com.applemusicoffline.app.data.AiJobMode.DEEP_AI,
            status = com.applemusicoffline.app.data.AiJobStatus.QUEUED,
            stepText = "Waiting in queue…",
            modelUsed = state.selectedGeminiModel
        )
        val pendingCount = state.aiQueueJobs.count {
            it.status == com.applemusicoffline.app.data.AiJobStatus.QUEUED ||
                it.status == com.applemusicoffline.app.data.AiJobStatus.RUNNING
        } + 1
        _ui.update { it.copy(aiQueueJobs = listOf(job) + it.aiQueueJobs) }
        val work = PendingAiWork.DeepAiClip(
            jobId = jobId,
            song = song,
            startMs = startMs,
            endMs = endMs,
            userNotes = userNotes.trim(),
            overrideTitle = state.trimmerOverrideTitle,
            overrideMovie = state.trimmerOverrideMovie,
            overrideArtistOrLang = state.trimmerOverrideArtistOrLang,
            selectedModel = state.selectedGeminiModel
        )
        savedAiWorkByJobId[jobId] = work
        aiWorkChannel.trySend(work)
        // Close immediately so user can keep browsing or queue another song right away!
        closeClipTrimmer()
        showToast("Queued \"${song.title}\" for Deep AI (#$pendingCount in queue)")
    }

    fun exportClipAndOpenSite(startMs: Long, endMs: Long) {
        val song = _ui.value.trimmerTargetSong ?: return
        val site = _ui.value.trimmerSite ?: return
        viewModelScope.launch {
            _ui.update { it.copy(isExportingClip = true) }
            val exported = com.applemusicoffline.app.data.AudioClipTrimmer.trimAndExportClip(app, song, startMs, endMs)
            _ui.update { it.copy(isExportingClip = false, exportedClip = exported) }
            if (exported != null) {
                refreshTrimTrash()
                showToast("Saved to ${exported.savedLocationHint} — opening ${site.displayName}")
                openBrowserUrl(site.url)
            } else {
                showToast("Could not trim clip — opening ${site.displayName} directly")
                openBrowserUrl(site.url)
            }
        }
    }

    fun shareExportedClip(clip: com.applemusicoffline.app.data.ExportedClip) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, clip.shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, "Share Audio Clip").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            showToast("Could not share clip")
        }
    }

    fun openBrowserUrl(url: String) {
        runCatching {
            app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            showToast("Could not open browser")
        }
    }

    /**
     * Takes the text/link pasted from AHA Music / SongFinder.gg / Music Identifier,
     * cleans & parses it with SmartMetadataScanner (using web + Wikipedia HD + optional language override),
     * and writes clean metadata + HD cover straight onto the song!
     */
    fun parseAndSaveManualClipResult(pastedText: String, languageHint: String) {
        val song = _ui.value.trimmerTargetSong ?: return
        val parsedPaste = SmartMetadataScanner.parseStructuredRecognitionPaste(pastedText)
        val hintText = buildString {
            if (parsedPaste.songTitle.isNotBlank()) append("song ${parsedPaste.songTitle} ")
            if (parsedPaste.movieOrAlbum.isNotBlank()) append("from movie ${parsedPaste.movieOrAlbum} ")
            if (parsedPaste.artists.isNotBlank()) append("artists ${parsedPaste.artists} ")
            if (languageHint.isNotBlank()) append("language is ${languageHint.trim()}")
        }.trim()

        viewModelScope.launch {
            _ui.update { it.copy(isParsingPastedResult = true) }
            val prevOv = repository.database.getAllSongOverrides()[song.id]
            val jobId = aiJobIdGen.getAndIncrement()
            val nonce = aiUndoNonce.getAndIncrement()
            val undoEntry = backupOverrideForUndo(song.id, prevOv, nonce)

            val tempSong = song.copy(
                title = parsedPaste.songTitle.ifBlank { song.title },
                artist = parsedPaste.artists.ifBlank { song.artist },
                album = parsedPaste.movieOrAlbum.ifBlank { song.album }
            )
            val pair = SmartMetadataScanner.scanSingleSong(
                context = app,
                song = tempSong,
                geminiApiKey = _ui.value.geminiApiKey,
                selectedGeminiModel = _ui.value.selectedGeminiModel,
                existingOverride = null,
                removeMovieFromTitle = true,
                replaceArtworkFromWiki = true,
                useGeminiAudioFallback = false,
                forceAudioAnalysis = false,
                overrideTitle = parsedPaste.songTitle,
                overrideMovie = parsedPaste.movieOrAlbum,
                overrideArtistOrLang = parsedPaste.artists,
                userHint = hintText
            )
            _ui.update { it.copy(isParsingPastedResult = false) }
            val webOv = pair?.first
            val stagedArtPath = stageFetchedArtAndRestoreExisting(
                jobId = jobId,
                songId = song.id,
                fetchedArtPath = webOv?.customArtworkPath,
                prevOverride = prevOv,
                prevBackupPath = undoEntry.backupArtPath
            )
            val finalTitle = parsedPaste.songTitle.ifBlank { webOv?.customTitle.orEmpty() }.ifBlank { song.title }
            val finalMovie = parsedPaste.movieOrAlbum
                .ifBlank { SmartMetadataScanner.cleanMovieName(webOv?.customAlbum.orEmpty()) }
            val finalArtists = parsedPaste.artists.ifBlank { webOv?.customArtist.orEmpty() }
            val proposed = com.applemusicoffline.app.data.StoredSongOverride(
                songId = song.id,
                customTitle = SmartMetadataScanner.toTitleCaseMetadata(finalTitle).takeIf { it.isNotBlank() },
                customArtist = SmartMetadataScanner.toTitleCaseMetadata(finalArtists).takeIf { it.isNotBlank() },
                customAlbumArtist = webOv?.customAlbumArtist ?: finalArtists.substringBefore(",").trim().takeIf { it.isNotBlank() },
                customAlbum = SmartMetadataScanner.toTitleCaseMetadata(finalMovie).takeIf { it.isNotBlank() },
                customComposer = webOv?.customComposer,
                customDirector = webOv?.customDirector,
                customGenre = languageHint.trim().ifBlank { webOv?.customGenre.orEmpty() }.takeIf { it.isNotBlank() },
                customYear = webOv?.customYear,
                customArtworkPath = stagedArtPath,
                source = "Manual Clip + Web/Wikipedia",
                updatedAt = System.currentTimeMillis()
            )
            val approval = com.applemusicoffline.app.data.PendingAiApproval(
                jobId = jobId,
                song = song,
                mode = "Manual Clip",
                modelUsed = "Pasted Result + Web",
                proposedOverride = proposed,
                stagedArtPath = stagedArtPath,
                formattedPreview = buildFormattedPreview(proposed),
                prevOverride = prevOv,
                prevArtBackupPath = undoEntry.backupArtPath
            )
            closeClipTrimmer()
            _ui.update { st ->
                st.copy(
                    pendingAiApprovals = st.pendingAiApprovals + (jobId to approval),
                    activeApprovalDialog = approval
                )
            }
            showToast("Review parsed result & tap Approve to save!")
        }
    }

    fun openAiCheckModeChooser(song: Song) = _ui.update {
        it.copy(aiCheckModeTargetSong = song, actionSheetSong = null)
    }

    fun closeAiCheckModeChooser() = _ui.update { it.copy(aiCheckModeTargetSong = null) }

    fun dismissAiCheckResult() = _ui.update { it.copy(aiCheckResultDialog = null) }

    /**
     * Per-song "AI Check" triggered from the 3-dot menu (⋮) -> 2-mode chooser:
     *  - forceAudioAnalysis = false -> "Metadata Only (Fast)" (Web + Wikipedia HD + strict title cleanup)
     *  - forceAudioAnalysis = true  -> "Analyze Song Audio (Free Gemini AI)" (listens to audio, detects TRUE language e.g. Tamil vs Telugu!)
     */
    fun openEditMetadata(song: Song) {
        val ov = repository.database.getAllSongOverrides()[song.id]
        _ui.update {
            it.copy(
                actionSheetSong = null,
                editMetadataSong = song,
                editMetadataExistingOverride = ov,
                editMetadataCustomArtPath = ov?.customArtworkPath
            )
        }
    }

    fun closeEditMetadata() = _ui.update {
        it.copy(
            editMetadataSong = null,
            editMetadataExistingOverride = null,
            editMetadataCustomArtPath = null,
            showCoverSearchSheet = false,
            coverSearchResults = emptyList()
        )
    }

    fun saveManualMetadata(
        song: Song,
        title: String,
        artist: String,
        albumArtist: String,
        album: String,
        composer: String,
        director: String,
        genre: String,
        yearStr: String
    ) {
        val existing = _ui.value.editMetadataExistingOverride
        val artPath = _ui.value.editMetadataCustomArtPath ?: existing?.customArtworkPath
        val override = com.applemusicoffline.app.data.StoredSongOverride(
            songId = song.id,
            customTitle = title.trim().takeIf { it.isNotBlank() }?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customArtist = artist.trim().takeIf { it.isNotBlank() }?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customAlbumArtist = albumArtist.trim().takeIf { it.isNotBlank() }?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customAlbum = SmartMetadataScanner.cleanMovieName(album).ifBlank { album.trim() }
                .takeIf { it.isNotBlank() }?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customComposer = composer.trim().takeIf { it.isNotBlank() }?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customDirector = director.trim().takeIf { it.isNotBlank() }?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customGenre = genre.trim().takeIf { it.isNotBlank() }?.let { SmartMetadataScanner.toTitleCaseMetadata(it) },
            customYear = yearStr.trim().toIntOrNull(),
            customArtworkPath = artPath,
            source = "Manual Edit",
            updatedAt = System.currentTimeMillis()
        )
        val prevArtSnapshot = existing?.customArtworkPath?.let { path ->
            runCatching {
                val src = java.io.File(path)
                if (src.exists() && src.length() > 0L) {
                    val dst = java.io.File(aiUndoArtDir(), "manual_${song.id}_${System.currentTimeMillis()}.jpg")
                    src.copyTo(dst, overwrite = true)
                    dst.absolutePath
                } else null
            }.getOrNull()
        }
        aiQueueScope.launch {
            try {
                repository.saveSongOverride(override)
                val embedded = embedOverrideInsideAudioFile(song, override)
                recordAiChangeHistory(
                    song = song,
                    newTitle = override.customTitle ?: song.title,
                    mode = "Manual Edit",
                    modelUsed = null,
                    ov = override,
                    embeddedInFile = embedded,
                    prevOverride = existing,
                    prevArtBackupPath = prevArtSnapshot
                )
                prevArtSnapshot?.let { p -> runCatching { java.io.File(p).delete() } }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    showToast(
                        if (embedded) "Saved inside audio file: \"${title.ifBlank { song.title }}\" ✓"
                        else "Saved metadata for \"${title.ifBlank { song.title }}\""
                    )
                }
            } catch (t: Throwable) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    showToast("Could not save metadata/cover: ${t.message ?: "unexpected error"}")
                }
            }
        }
        closeEditMetadata()
    }

    fun openCoverSearch(initialQuery: String) {
        _ui.update { it.copy(showCoverSearchSheet = true, coverSearchResults = emptyList()) }
        searchCoversOnline(initialQuery)
    }

    fun closeCoverSearch() = _ui.update { it.copy(showCoverSearchSheet = false) }

    fun searchCoversOnline(query: String) {
        viewModelScope.launch {
            _ui.update { it.copy(isSearchingCovers = true) }
            val hits = SmartMetadataScanner.searchSelectableCoverImages(query)
            _ui.update { it.copy(isSearchingCovers = false, coverSearchResults = hits) }
        }
    }

    fun applyCoverFromUrl(url: String) {
        val song = _ui.value.editMetadataSong ?: return
        viewModelScope.launch {
            val savedPath = SmartMetadataScanner.saveCustomImageFromUrl(app, song.id, url)
            if (savedPath != null) {
                _ui.update { it.copy(editMetadataCustomArtPath = savedPath, showCoverSearchSheet = false) }
                showToast("Cover image copied! Tap Save to apply.")
            } else {
                showToast("Could not download that image URL")
            }
        }
    }

    fun applyCoverFromGalleryUri(uri: Uri) {
        val song = _ui.value.editMetadataSong ?: return
        viewModelScope.launch {
            val savedPath = SmartMetadataScanner.saveCustomImageFromUri(app, song.id, uri)
            if (savedPath != null) {
                _ui.update { it.copy(editMetadataCustomArtPath = savedPath) }
                showToast("Photo selected! Tap Save to apply.")
            } else {
                showToast("Could not load selected photo")
            }
        }
    }

    fun openGoogleImagesFor(query: String) {
        val encoded = java.net.URLEncoder.encode(query.trim().ifBlank { "movie poster" }, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?tbm=isch&q=$encoded"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(intent) }.onFailure {
            showToast("Could not open browser")
        }
    }

    private fun aiUndoArtDir(): java.io.File =
        java.io.File(app.cacheDir, "ai_undo_art").apply { mkdirs() }

    private fun backupOverrideForUndo(
        songId: Long,
        ov: com.applemusicoffline.app.data.StoredSongOverride?,
        nonce: Long
    ): AiUndoEntry {
        val backupPath = ov?.customArtworkPath?.let { path ->
            runCatching {
                val src = java.io.File(path)
                if (src.exists() && src.length() > 0L) {
                    val dst = java.io.File(aiUndoArtDir(), "${songId}_${nonce}.jpg")
                    src.copyTo(dst, overwrite = true)
                    dst.absolutePath
                } else null
            }.getOrNull()
        }
        return AiUndoEntry(songId = songId, previousOverride = ov, backupArtPath = backupPath)
    }

    private fun cleanupUndoFiles(entries: List<AiUndoEntry>) {
        entries.forEach { e ->
            e.backupArtPath?.let { p -> runCatching { java.io.File(p).delete() } }
        }
    }

    private fun showAiUndoBanner(message: String, entries: List<AiUndoEntry>, nonce: Long) {
        if (entries.isEmpty()) return
        aiUndoTimerJob?.cancel()
        _ui.value.aiUndoBanner?.entries?.let { cleanupUndoFiles(it) }
        val banner = AiUndoBannerState(
            id = nonce,
            message = message,
            entries = entries,
            durationMs = 5_000L
        )
        _ui.update { it.copy(aiUndoBanner = banner) }
        aiUndoTimerJob = viewModelScope.launch {
            kotlinx.coroutines.delay(5_000L)
            if (_ui.value.aiUndoBanner?.id == nonce) {
                _ui.update { it.copy(aiUndoBanner = null) }
                cleanupUndoFiles(entries)
            }
        }
    }

    fun dismissAiUndoBanner() {
        aiUndoTimerJob?.cancel()
        aiUndoTimerJob = null
        val prev = _ui.value.aiUndoBanner
        _ui.update { it.copy(aiUndoBanner = null) }
        prev?.entries?.let { cleanupUndoFiles(it) }
    }

    fun undoAiChanges() {
        val banner = _ui.value.aiUndoBanner ?: return
        aiUndoTimerJob?.cancel()
        aiUndoTimerJob = null
        _ui.update { it.copy(aiUndoBanner = null) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            for (entry in banner.entries) {
                val prev = entry.previousOverride
                if (prev == null) {
                    SmartMetadataScanner.deleteCustomArt(app, entry.songId)
                    repository.database.deleteSongOverride(entry.songId)
                } else {
                    var restoredArtPath = prev.customArtworkPath
                    val bPath = entry.backupArtPath
                    if (!bPath.isNullOrBlank() && !prev.customArtworkPath.isNullOrBlank()) {
                        runCatching {
                            val bFile = java.io.File(bPath)
                            if (bFile.exists()) {
                                val target = java.io.File(prev.customArtworkPath)
                                target.parentFile?.mkdirs()
                                bFile.copyTo(target, overwrite = true)
                                restoredArtPath = target.absolutePath
                            }
                        }
                    }
                    repository.database.upsertSongOverride(prev.copy(customArtworkPath = restoredArtPath))
                }
            }
            cleanupUndoFiles(banner.entries)
            repository.refreshMetadataOnly()
            // Reconcile any renamed/retagged local files so MediaStore URIs stay valid after Undo
            repository.scanDevice()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                val n = banner.entries.size
                showToast("Undid AI changes ($n ${if (n == 1) "song" else "songs"})")
            }
        }
    }

    fun runSingleSongAiCheck(
        song: Song,
        forceAudioAnalysis: Boolean = false,
        overrideTitle: String = "",
        overrideMovie: String = "",
        overrideArtistOrLang: String = ""
    ) {
        if (forceAudioAnalysis) {
            openDeepAiTrimmer(song, overrideTitle, overrideMovie, overrideArtistOrLang)
            return
        }
        val state = _ui.value
        val jobId = aiJobIdGen.getAndIncrement()
        val job = com.applemusicoffline.app.data.AiQueueJob(
            id = jobId,
            songId = song.id,
            songTitle = song.title,
            mode = com.applemusicoffline.app.data.AiJobMode.METADATA,
            status = com.applemusicoffline.app.data.AiJobStatus.QUEUED,
            stepText = "Waiting in queue…",
            modelUsed = state.selectedGeminiModel
        )
        val pendingCount = state.aiQueueJobs.count {
            it.status == com.applemusicoffline.app.data.AiJobStatus.QUEUED ||
                it.status == com.applemusicoffline.app.data.AiJobStatus.RUNNING
        } + 1
        _ui.update {
            it.copy(
                aiCheckModeTargetSong = null,
                actionSheetSong = null,
                aiQueueJobs = listOf(job) + it.aiQueueJobs
            )
        }
        val work = PendingAiWork.MetadataCheck(
            jobId = jobId,
            song = song,
            overrideTitle = overrideTitle,
            overrideMovie = overrideMovie,
            overrideArtistOrLang = overrideArtistOrLang,
            selectedModel = state.selectedGeminiModel
        )
        savedAiWorkByJobId[jobId] = work
        aiWorkChannel.trySend(work)
        showToast("Queued \"${song.title}\" for AI Metadata (#$pendingCount in queue)")
    }

    fun moveSongToDetectedLanguageFolder(songId: Long, language: String) {
        val song = repository.getSongByIdFast(songId) ?: return
        val moved = SmartMetadataScanner.moveSongToLanguageFolder(app, song, language)
        if (moved) {
            showToast("Moved to Music/$language/")
            rescanDevice()
        } else {
            showToast("Updated language group to $language (file move blocked by Android storage permissions)")
        }
    }

    fun startSmartScan(
        targetSongs: List<Song>,
        removeMovieFromTitle: Boolean,
        replaceArtworkFromWiki: Boolean,
        useGeminiAudioFallback: Boolean
    ) {
        if (targetSongs.isEmpty()) {
            showToast("No songs selected to scan")
            return
        }
        smartScanJob?.cancel()
        val apiKey = _ui.value.geminiApiKey
        val selectedModel = _ui.value.selectedGeminiModel
        val snapshotSongs = targetSongs.toList() // snapshot so UI refreshes never mutate mid-loop!
        val existingOverrides = repository.database.getAllSongOverrides()
        val scanUndoNonce = aiUndoNonce.getAndIncrement()
        val undoEntries = mutableListOf<AiUndoEntry>()
        _ui.update {
            it.copy(
                smartScanResults = emptyList(),
                smartScanProgress = SmartScanProgress(
                    isRunning = true,
                    total = snapshotSongs.size,
                    completed = 0,
                    updatedCount = 0,
                    geminiUsedCount = 0,
                    currentSongTitle = snapshotSongs.first().title,
                    currentStep = "Starting reliable parallel scan (${snapshotSongs.size} songs)…"
                )
            )
        }
        smartScanJob = viewModelScope.launch {
            val semaphore = Semaphore(3) // 3 concurrent workers — fast & avoids rate-limits!
            val dbMutex = Mutex()        // serialize SQLite writes so zero updates are dropped!
            val completedCounter = AtomicInteger(0)
            val updatedCounter = AtomicInteger(0)
            val geminiCounter = AtomicInteger(0)
            val rateLimitCounter = AtomicInteger(0)
            val results = mutableListOf<SmartScanResult>()

            coroutineScope {
                snapshotSongs.map { song ->
                    async {
                        semaphore.withPermit {
                            val pair = runCatching {
                                withTimeoutOrNull(50_000L) {
                                    // Snapshot prior metadata & cover for 5-second Undo!
                                    val preEntry = dbMutex.withLock {
                                        backupOverrideForUndo(song.id, existingOverrides[song.id], scanUndoNonce)
                                    }
                                    // Fresh check from scratch on every song (zero leftover bad metadata)
                                    SmartMetadataScanner.deleteCustomArt(app, song.id)
                                    val res = SmartMetadataScanner.scanSingleSong(
                                        context = app,
                                        song = song,
                                        geminiApiKey = apiKey,
                                        selectedGeminiModel = selectedModel,
                                        existingOverride = null,
                                        removeMovieFromTitle = removeMovieFromTitle,
                                        replaceArtworkFromWiki = replaceArtworkFromWiki,
                                        useGeminiAudioFallback = useGeminiAudioFallback,
                                        onStep = { step ->
                                            _ui.update {
                                                it.copy(
                                                    smartScanProgress = it.smartScanProgress.copy(
                                                        currentSongTitle = song.title,
                                                        currentStep = step
                                                    )
                                                )
                                            }
                                        }
                                    )
                                    if (res?.first != null) {
                                        dbMutex.withLock { undoEntries.add(preEntry) }
                                    } else {
                                        cleanupUndoFiles(listOf(preEntry))
                                    }
                                    res
                                }
                            }.getOrNull() // single error/timeout NEVER cancels the rest of Scan All!

                            val done = completedCounter.incrementAndGet()
                            val savedOv = pair?.first
                            if (pair != null && savedOv != null) {
                                val summary = pair.second
                                val snapshot = dbMutex.withLock {
                                    repository.database.upsertSongOverride(savedOv)
                                    val embedded = embedOverrideInsideAudioFile(song, savedOv)
                                    val preEntryMatch = undoEntries.firstOrNull { it.songId == song.id }
                                    recordAiChangeHistory(
                                        song = song,
                                        newTitle = summary.newTitle,
                                        mode = "Smart Scan",
                                        modelUsed = selectedModel,
                                        ov = savedOv,
                                        embeddedInFile = embedded,
                                        rateLimitNote = summary.rateLimitNotice,
                                        prevOverride = preEntryMatch?.previousOverride ?: existingOverrides[song.id],
                                        prevArtBackupPath = preEntryMatch?.backupArtPath
                                    )
                                    results.add(0, summary)
                                    results.toList()
                                }
                                val upd = updatedCounter.incrementAndGet()
                                val gem = if (summary.source.contains("Gemini")) {
                                    geminiCounter.incrementAndGet()
                                } else geminiCounter.get()
                                val rlCount = if (summary.rateLimitReached) {
                                    rateLimitCounter.incrementAndGet()
                                } else rateLimitCounter.get()
                                // Batch live UI refresh every 3 songs for zero jank & instant feedback
                                if (upd % 3 == 0 || done == snapshotSongs.size) {
                                    repository.refreshMetadataOnly()
                                }
                                _ui.update {
                                    it.copy(
                                        smartScanResults = snapshot,
                                        smartScanProgress = it.smartScanProgress.copy(
                                            completed = done,
                                            updatedCount = upd,
                                            geminiUsedCount = gem,
                                            rateLimitReachedCount = rlCount
                                        )
                                    )
                                }
                            } else {
                                val rlCount = if (pair?.second?.rateLimitReached == true) {
                                    rateLimitCounter.incrementAndGet()
                                } else rateLimitCounter.get()
                                _ui.update {
                                    it.copy(
                                        smartScanProgress = it.smartScanProgress.copy(
                                            completed = done,
                                            rateLimitReachedCount = rlCount
                                        )
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            // Final guaranteed library refresh so every single updated song & AI mood/genre shows!
            repository.refreshMetadataOnly()
            val finalUpd = updatedCounter.get()
            val finalGem = geminiCounter.get()
            val finalRl = rateLimitCounter.get()
            _ui.update {
                it.copy(
                    smartScanProgress = SmartScanProgress(
                        isRunning = false,
                        total = snapshotSongs.size,
                        completed = snapshotSongs.size,
                        updatedCount = finalUpd,
                        geminiUsedCount = finalGem,
                        rateLimitReachedCount = finalRl,
                        lastSummary = buildString {
                            append("Scanned all ${snapshotSongs.size} songs · Updated $finalUpd")
                            if (finalGem > 0) append(" ($finalGem via Free Gemini AI)")
                            if (finalRl > 0) append(" · ⚠ AI limit hit on $finalRl")
                        }
                    )
                )
            }
            if (finalRl > 0) {
                Toast.makeText(
                    app,
                    "AI model limit reached on $finalRl song(s). Switch free model or retry later.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                showToast("Smart Scan finished: $finalUpd / ${snapshotSongs.size} updated")
            }
            if (undoEntries.isNotEmpty()) {
                showAiUndoBanner(
                    message = "AI updated $finalUpd ${if (finalUpd == 1) "song" else "songs"}",
                    entries = undoEntries.toList(),
                    nonce = scanUndoNonce
                )
            }
        }
    }

    fun cancelSmartScan() {
        smartScanJob?.cancel()
        smartScanJob = null
        _ui.update {
            it.copy(
                smartScanProgress = it.smartScanProgress.copy(
                    isRunning = false,
                    lastSummary = "Scan cancelled (${it.smartScanProgress.updatedCount} updated)"
                )
            )
        }
    }

    fun revertAllSmartScanOverrides() {
        repository.clearAllSongOverrides()
        _ui.update { it.copy(smartScanResults = emptyList()) }
        showToast("Restored original device metadata & covers")
    }

    fun openSleepTimerSheet() = _ui.update { it.copy(showSleepTimerSheet = true) }
    fun closeSleepTimerSheet() = _ui.update { it.copy(showSleepTimerSheet = false) }
    fun setSleepTimer(option: SleepTimerOption) {
        playback.setSleepTimer(option)
        _ui.update { it.copy(showSleepTimerSheet = false) }
        val msg = if (option == SleepTimerOption.OFF) "Sleep timer turned off" else "Sleep timer: ${option.label}"
        showToast(msg)
    }

    fun openSongActions(song: Song) = _ui.update { it.copy(actionSheetSong = song) }
    fun closeSongActions() = _ui.update { it.copy(actionSheetSong = null) }

    fun openAddToPlaylist(song: Song) = _ui.update { it.copy(addToPlaylistSong = song, actionSheetSong = null) }
    fun closeAddToPlaylist() = _ui.update { it.copy(addToPlaylistSong = null) }

    fun openCreatePlaylistDialog() = _ui.update { it.copy(showCreatePlaylistDialog = true) }
    fun closeCreatePlaylistDialog() = _ui.update { it.copy(showCreatePlaylistDialog = false) }

    fun openRenamePlaylist(playlist: Playlist) = _ui.update { it.copy(renamePlaylistTarget = playlist) }
    fun closeRenamePlaylist() = _ui.update { it.copy(renamePlaylistTarget = null) }

    fun dismissCreditsDialog() = _ui.update { it.copy(creditsDialogData = null, creditsSong = null, creditsOverride = null) }
    fun dismissImportResult() = _ui.update { it.copy(importResultDialog = null) }
    fun requestDeleteSong(song: Song) {
        if (song.isCloudStream && !isCloudOwner()) {
            _ui.update { it.copy(actionSheetSong = null) }
            showToast("Only the owner can delete Telegram/cloud songs.")
            return
        }
        _ui.update { it.copy(pendingDeleteSong = song, actionSheetSong = null) }
    }
    fun clearPendingDelete() = _ui.update { it.copy(pendingDeleteSong = null) }

    fun toggleFavourite(song: Song) {
        repository.toggleFavourite(song)
        showToast(if (song.isFavourite) "Removed from Favourites" else "Added to Favourites")
    }

    fun toggleSuggestLess(song: Song) {
        repository.toggleSuggestLess(song)
        showToast(if (song.suggestLess) "Suggestion preference reset" else "We'll suggest this track less in offline mixes")
    }

    fun togglePinSong(song: Song) {
        val pinned = repository.togglePin(PinType.SONG, song.id.toString(), song.title, song.artist, song.albumArtUri)
        showToast(if (pinned) "Pinned song to Library" else "Unpinned song")
    }

    fun togglePinAlbum(album: Album) {
        val pinned = repository.togglePin(PinType.ALBUM, album.id.toString(), album.name, album.artist, album.albumArtUri)
        showToast(if (pinned) "Pinned album to Library" else "Unpinned album")
    }

    fun togglePinArtist(artist: Artist) {
        val pinned = repository.togglePin(PinType.ARTIST, artist.name, artist.name, "${artist.songCount} songs", artist.albumArtUri)
        showToast(if (pinned) "Pinned artist to Library" else "Unpinned artist")
    }

    fun togglePinPlaylist(playlist: Playlist) {
        val pinned = repository.togglePin(PinType.PLAYLIST, playlist.id.toString(), playlist.name, "${playlist.songCount} songs", playlist.artworkUri)
        showToast(if (pinned) "Pinned playlist to Library" else "Unpinned playlist")
    }

    fun createPlaylist(name: String, description: String = "", seedSong: Song? = null) {
        val seeds = seedSong?.let { listOf(it.id) } ?: emptyList()
        repository.createPlaylist(name, description, seeds)
        _ui.update { it.copy(showCreatePlaylistDialog = false) }
        showToast("Created playlist \"$name\"")
    }

    fun refreshLibraryOrganizer() {
        viewModelScope.launch {
            _ui.update { it.copy(isAnalyzingOrganizer = true) }
            val result = com.applemusicoffline.app.data.LibraryOrganizerAi.analyze(
                context = app,
                albums = repository.albums.value,
                allSongs = repository.songs.value,
                existingPlaylists = repository.playlists.value
            )
            _ui.update { it.copy(organizerInsights = result, isAnalyzingOrganizer = false) }
        }
    }

    fun mergeDuplicateAlbums(keepAlbum: Album, removeAlbum: Album, pairKey: String) {
        val canonicalName = SmartMetadataScanner.cleanMovieName(keepAlbum.name).ifBlank { keepAlbum.name }
        val canonicalArtist = keepAlbum.artist.takeIf {
            !it.equals("Unknown Artist", true) && !it.equals("Various Artists", true)
        }
        val songsToUpdate = (removeAlbum.songs + keepAlbum.songs).distinctBy { it.id }
        aiQueueScope.launch {
            val allOverrides = repository.database.getAllSongOverrides()
            // Prefer an existing custom cover art path from the KEEP album (else duplicate album)
            val bestCoverPath = keepAlbum.songs.firstNotNullOfOrNull { s ->
                allOverrides[s.id]?.customArtworkPath?.takeIf { p ->
                    java.io.File(p).let { f -> f.exists() && f.length() > 0L }
                }
            } ?: removeAlbum.songs.firstNotNullOfOrNull { s ->
                allOverrides[s.id]?.customArtworkPath?.takeIf { p ->
                    java.io.File(p).let { f -> f.exists() && f.length() > 0L }
                }
            }

            for (song in songsToUpdate) {
                val prev = allOverrides[song.id]
                val updated = com.applemusicoffline.app.data.StoredSongOverride(
                    songId = song.id,
                    customTitle = prev?.customTitle ?: song.title,
                    customArtist = prev?.customArtist ?: song.artist,
                    customAlbumArtist = prev?.customAlbumArtist ?: canonicalArtist ?: song.albumArtist,
                    customAlbum = canonicalName,
                    customComposer = prev?.customComposer,
                    customDirector = prev?.customDirector,
                    customGenre = prev?.customGenre ?: keepAlbum.genre.takeIf { !it.equals("Music", true) },
                    customYear = prev?.customYear ?: keepAlbum.year.takeIf { it > 0 },
                    customArtworkPath = prev?.customArtworkPath?.takeIf { java.io.File(it).exists() } ?: bestCoverPath,
                    source = "AI Album Merge",
                    updatedAt = System.currentTimeMillis()
                )
                repository.database.upsertSongOverride(updated)
                if (!song.isCloudStream) {
                    embedOverrideInsideAudioFile(song, updated)
                }
            }
            repository.refreshMetadataOnly()
            kotlinx.coroutines.delay(180L)
            val fresh = com.applemusicoffline.app.data.LibraryOrganizerAi.analyze(
                context = app,
                albums = repository.albums.value,
                allSongs = repository.songs.value,
                existingPlaylists = repository.playlists.value
            )
            _ui.update { it.copy(organizerInsights = fresh, isAnalyzingOrganizer = false) }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                showToast("Merged \"${removeAlbum.name}\" into \"$canonicalName\" ✓")
            }
        }
    }

    fun dismissDuplicateAlbumProposal(pairKey: String) {
        com.applemusicoffline.app.data.LibraryOrganizerAi.dismissPair(app, pairKey)
        _ui.update { st ->
            st.copy(
                organizerInsights = st.organizerInsights?.copy(
                    duplicateAlbums = st.organizerInsights.duplicateAlbums.filterNot { it.pairKey == pairKey }
                )
            )
        }
        showToast("Kept albums separate")
    }

    fun resetDismissedAlbumProposals() {
        com.applemusicoffline.app.data.LibraryOrganizerAi.clearDismissedPairs(app)
        refreshLibraryOrganizer()
        showToast("Showing all hidden album matches")
    }

    fun createRecommendedPlaylist(suggestion: com.applemusicoffline.app.data.AiPlaylistSuggestion) {
        if (suggestion.isAdded && suggestion.existingPlaylistId != null) {
            navigateTo(AppDestination.PlaylistDetail(suggestion.existingPlaylistId))
            return
        }
        val existingMatch = repository.playlists.value.firstOrNull {
            com.applemusicoffline.app.data.LibraryOrganizerAi.normalizeText(it.name) ==
                com.applemusicoffline.app.data.LibraryOrganizerAi.normalizeText(suggestion.title)
        }
        val playlistId = existingMatch?.id
            ?: repository.createPlaylist(suggestion.title, suggestion.subtitle, suggestion.songs.map { it.id })
        val updatedIds = (_ui.value.aiHomePlaylistIds + playlistId)
        prefs.edit().putStringSet("ai_home_playlist_ids", updatedIds.map { it.toString() }.toSet()).apply()
        _ui.update { it.copy(aiHomePlaylistIds = updatedIds) }
        showToast("Added \"${suggestion.title}\" to Home & Library (${suggestion.songs.size} songs) ✓")
        refreshLibraryOrganizer()
    }

    fun loadAiPlaylistProposals() {
        if (_ui.value.isLoadingAiPlaylists) return
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    isLoadingAiPlaylists = true,
                    aiPlaylistStatusNote = "Analyzing your songs & existing playlists…"
                )
            }
            val smartPlaylists = runCatching { com.applemusicoffline.app.data.FirebaseCatalogStore.fetchSmartPlaylists(app) }.getOrDefault(emptyList())
            val enrichedMap = com.applemusicoffline.app.data.FirebaseCatalogStore.loadAllLocalSongEnrichments(app)
            val result = com.applemusicoffline.app.data.AiPlaylistCurator.curatePlaylists(
                allSongs = repository.songs.value,
                existingPlaylists = repository.playlists.value,
                geminiApiKey = _ui.value.geminiApiKey,
                selectedModel = _ui.value.selectedGeminiModel,
                firebaseSmartPlaylists = smartPlaylists,
                enrichedMetaMap = enrichedMap
            )
            // Pre-fill cached covers immediately so proposals look sharp before network finishes
            val initialProposals = result.proposals.map { p ->
                val cached = com.applemusicoffline.app.data.PlaylistArtworkGenerator.getCachedCoverPath(app, p.title)
                if (cached != null) p.copy(customArtworkPath = cached) else p
            }
            _ui.update {
                it.copy(
                    isLoadingAiPlaylists = false,
                    aiPlaylistProposals = initialProposals,
                    aiPlaylistModelUsed = result.modelUsed,
                    aiPlaylistStatusNote = result.statusNote
                )
            }
            if (initialProposals.isEmpty()) {
                showToast(result.statusNote ?: "No new playlist updates needed")
            } else {
                showToast("Found ${initialProposals.size} AI playlists ✓")
                // Fetch/generate matching cover images in the background & update live!
                viewModelScope.launch(Dispatchers.IO) {
                    for (p in initialProposals) {
                        val coverPath = com.applemusicoffline.app.data.PlaylistArtworkGenerator.fetchOrGenerateCover(
                            context = app,
                            title = p.title,
                            category = p.category
                        )
                        if (!coverPath.isNullOrBlank()) {
                            _ui.update { st ->
                                st.copy(
                                    aiPlaylistProposals = st.aiPlaylistProposals.map { cur ->
                                        if (cur.id == p.id) cur.copy(customArtworkPath = coverPath) else cur
                                    }
                                )
                            }
                            // Also persist directly onto matching existing playlist if missing a cover
                            p.existingPlaylistId?.let { exId ->
                                val ex = repository.playlists.value.firstOrNull { it.id == exId }
                                if (ex != null && ex.customArtworkPath.isNullOrBlank()) {
                                    repository.updatePlaylistArtwork(exId, coverPath)
                                }
                            }
                        }
                    }
                    // Also silently backfill covers for any existing playlists on Home/Library without one
                    backfillMissingPlaylistCoversInternal(force = false)
                }
            }
        }
    }

    /**
     * Natural-language AI prompt creator ("Create 80s playlist", "Create 90s playlist",
     * "Create Ajith playlist", "Sad and Heartbreak", etc.).
     * Immediately builds/updates the playlist, fetches its matching cover image, saves it to
     * Library & Home, and places it at the top of the AI Playlist Creator list!
     */
    fun createAiPlaylistFromPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isBlank() || _ui.value.isCreatingPromptPlaylist) return
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    isCreatingPromptPlaylist = true,
                    aiPlaylistStatusNote = "Creating playlist for \"$clean\"…"
                )
            }
            val smartPlaylists = runCatching { com.applemusicoffline.app.data.FirebaseCatalogStore.fetchSmartPlaylists(app) }.getOrDefault(emptyList())
            val enrichedMap = com.applemusicoffline.app.data.FirebaseCatalogStore.loadAllLocalSongEnrichments(app)
            val result = com.applemusicoffline.app.data.AiPlaylistCurator.curateFromPrompt(
                userPrompt = clean,
                allSongs = repository.songs.value,
                existingPlaylists = repository.playlists.value,
                geminiApiKey = _ui.value.geminiApiKey,
                selectedModel = _ui.value.selectedGeminiModel,
                firebaseSmartPlaylists = smartPlaylists,
                enrichedMetaMap = enrichedMap
            )
            val chosen = result.proposals.firstOrNull()
            if (chosen == null) {
                _ui.update {
                    it.copy(
                        isCreatingPromptPlaylist = false,
                        aiPlaylistModelUsed = result.modelUsed,
                        aiPlaylistStatusNote = result.statusNote ?: "No matching songs found"
                    )
                }
                showToast(result.statusNote ?: "No matching songs found for \"$clean\"")
                return@launch
            }

            // Fetch/generate matching cover image BEFORE persisting so it shows up immediately!
            val coverPath = com.applemusicoffline.app.data.PlaylistArtworkGenerator.fetchOrGenerateCover(
                context = app,
                title = chosen.title,
                category = chosen.category
            )
            val targetId = if (chosen.action == com.applemusicoffline.app.data.AiPlaylistAction.ADD_TO_EXISTING &&
                chosen.existingPlaylistId != null
            ) {
                for (s in chosen.songs) {
                    repository.addSongToPlaylist(chosen.existingPlaylistId, s.id)
                }
                if (!coverPath.isNullOrBlank()) {
                    repository.updatePlaylistArtwork(chosen.existingPlaylistId, coverPath)
                }
                chosen.existingPlaylistId
            } else {
                val existingMatch = repository.playlists.value.firstOrNull {
                    com.applemusicoffline.app.data.LibraryOrganizerAi.normalizeText(it.name) ==
                        com.applemusicoffline.app.data.LibraryOrganizerAi.normalizeText(chosen.title)
                }
                if (existingMatch != null) {
                    for (s in chosen.songs) {
                        repository.addSongToPlaylist(existingMatch.id, s.id)
                    }
                    if (!coverPath.isNullOrBlank()) {
                        repository.updatePlaylistArtwork(existingMatch.id, coverPath)
                    }
                    existingMatch.id
                } else {
                    repository.createPlaylist(
                        name = chosen.title,
                        description = chosen.description,
                        initialSongIds = chosen.songs.map { it.id },
                        customArtworkPath = coverPath
                    )
                }
            }

            val updatedHomeIds = _ui.value.aiHomePlaylistIds + targetId
            prefs.edit().putStringSet("ai_home_playlist_ids", updatedHomeIds.map { it.toString() }.toSet()).apply()
            val appliedProposal = chosen.copy(
                customArtworkPath = coverPath,
                isApplied = true,
                appliedPlaylistId = targetId
            )
            _ui.update { st ->
                st.copy(
                    isCreatingPromptPlaylist = false,
                    aiHomePlaylistIds = updatedHomeIds,
                    aiPlaylistModelUsed = result.modelUsed,
                    aiPlaylistStatusNote = "Created \"${chosen.title}\" (${chosen.songs.size} songs) ✓",
                    aiPlaylistProposals = listOf(appliedProposal) + st.aiPlaylistProposals.filterNot { it.id == appliedProposal.id }
                )
            }
            showToast("Created \"${chosen.title}\" (${chosen.songs.size} songs) ✓")
        }
    }

    fun refreshAllPlaylistCovers() {
        viewModelScope.launch(Dispatchers.IO) {
            showToast("Updating playlist covers…")
            val updated = backfillMissingPlaylistCoversInternal(force = true)
            showToast(if (updated > 0) "Updated $updated playlist covers ✓" else "All playlist covers ready ✓")
        }
    }

    private suspend fun backfillMissingPlaylistCoversInternal(force: Boolean): Int {
        var count = 0
        val list = repository.playlists.value
        for (pl in list) {
            if (!force && !pl.customArtworkPath.isNullOrBlank() && java.io.File(pl.customArtworkPath).exists()) continue
            val path = com.applemusicoffline.app.data.PlaylistArtworkGenerator.fetchOrGenerateCover(
                context = app,
                title = pl.name,
                forceRefresh = force
            )
            if (!path.isNullOrBlank()) {
                repository.updatePlaylistArtwork(pl.id, path)
                count++
            }
        }
        return count
    }

    fun applyAiPlaylistProposal(proposal: com.applemusicoffline.app.data.AiCuratedPlaylistProposal) {
        if (proposal.isApplied && proposal.appliedPlaylistId != null) {
            navigateTo(AppDestination.PlaylistDetail(proposal.appliedPlaylistId))
            return
        }
        val cachedCover = proposal.customArtworkPath
            ?: com.applemusicoffline.app.data.PlaylistArtworkGenerator.getCachedCoverPath(app, proposal.title)
        val targetPlaylistId = if (proposal.action == com.applemusicoffline.app.data.AiPlaylistAction.ADD_TO_EXISTING &&
            proposal.existingPlaylistId != null
        ) {
            var added = 0
            for (s in proposal.songs) {
                if (repository.addSongToPlaylist(proposal.existingPlaylistId, s.id)) added++
            }
            if (!cachedCover.isNullOrBlank()) {
                repository.updatePlaylistArtwork(proposal.existingPlaylistId, cachedCover)
            }
            showToast("Added +$added songs to \"${proposal.title}\" ✓")
            proposal.existingPlaylistId
        } else {
            val existingMatch = repository.playlists.value.firstOrNull {
                com.applemusicoffline.app.data.LibraryOrganizerAi.normalizeText(it.name) ==
                    com.applemusicoffline.app.data.LibraryOrganizerAi.normalizeText(proposal.title)
            }
            if (existingMatch != null) {
                var added = 0
                for (s in proposal.songs) {
                    if (repository.addSongToPlaylist(existingMatch.id, s.id)) added++
                }
                if (!cachedCover.isNullOrBlank()) {
                    repository.updatePlaylistArtwork(existingMatch.id, cachedCover)
                }
                showToast("Updated \"${existingMatch.name}\" (+$added) ✓")
                existingMatch.id
            } else {
                val createdId = repository.createPlaylist(
                    name = proposal.title,
                    description = proposal.description,
                    initialSongIds = proposal.songs.map { it.id },
                    customArtworkPath = cachedCover
                )
                showToast("Created \"${proposal.title}\" (${proposal.songs.size}) ✓")
                createdId
            }
        }
        if (cachedCover.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                val fetched = com.applemusicoffline.app.data.PlaylistArtworkGenerator.fetchOrGenerateCover(
                    context = app,
                    title = proposal.title,
                    category = proposal.category
                )
                if (!fetched.isNullOrBlank()) {
                    repository.updatePlaylistArtwork(targetPlaylistId, fetched)
                }
            }
        }
        val updatedHomeIds = _ui.value.aiHomePlaylistIds + targetPlaylistId
        prefs.edit().putStringSet("ai_home_playlist_ids", updatedHomeIds.map { it.toString() }.toSet()).apply()
        _ui.update { st ->
            st.copy(
                aiHomePlaylistIds = updatedHomeIds,
                aiPlaylistProposals = st.aiPlaylistProposals.map {
                    if (it.id == proposal.id) it.copy(
                        isApplied = true,
                        appliedPlaylistId = targetPlaylistId,
                        customArtworkPath = cachedCover ?: it.customArtworkPath
                    ) else it
                }
            )
        }
    }

    fun applyAllAiPlaylistProposals() {
        val pending = _ui.value.aiPlaylistProposals.filterNot { it.isApplied }
        if (pending.isEmpty()) return
        for (p in pending) {
            applyAiPlaylistProposal(p)
        }
        showToast("Applied ${pending.size} AI playlists ✓")
    }

    fun dismissAiPlaylistProposal(proposalId: String) {
        _ui.update { st ->
            st.copy(aiPlaylistProposals = st.aiPlaylistProposals.filterNot { it.id == proposalId })
        }
    }

    fun addSongToPlaylist(playlist: Playlist, song: Song) {
        val added = repository.addSongToPlaylist(playlist.id, song.id)
        _ui.update { it.copy(addToPlaylistSong = null) }
        showToast(if (added) "Added to ${playlist.name}" else "Already in ${playlist.name}")
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
        repository.removeSongFromPlaylist(playlistId, songId)
        showToast("Removed from playlist")
    }

    fun deletePlaylist(playlist: Playlist) {
        repository.deletePlaylist(playlist.id)
        if (playlist.id in _ui.value.aiHomePlaylistIds) {
            val updated = _ui.value.aiHomePlaylistIds - playlist.id
            prefs.edit().putStringSet("ai_home_playlist_ids", updated.map { it.toString() }.toSet()).apply()
            _ui.update { it.copy(aiHomePlaylistIds = updated) }
        }
        navigateBack()
        showToast("Deleted \"${playlist.name}\"")
    }

    fun importPlaylistUri(uri: Uri) {
        viewModelScope.launch {
            val result = runCatching {
                PlaylistImporter.importPlaylistFile(app, uri, repository.songs.value, repository.database)
            }.getOrNull()
            if (result != null) {
                repository.refreshMetadataOnly()
                _ui.update { it.copy(importResultDialog = result) }
            } else {
                showToast("Could not read playlist file (.m3u, .m3u8, .pls)")
            }
        }
    }

    fun exportAndSharePlaylist(playlist: Playlist) {
        runCatching {
            val uri = PlaylistImporter.exportPlaylistToM3u8(app, playlist)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/x-mpegurl"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, "${playlist.name}.m3u8")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, "Export Playlist").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            showToast("Failed to export playlist")
        }
    }

    fun shareSong(song: Song) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = song.mimeType.ifBlank { "audio/*" }
                putExtra(Intent.EXTRA_STREAM, song.uri)
                putExtra(Intent.EXTRA_SUBJECT, "${song.title} — ${song.artist}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, "Share Song").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            showToast("Could not share this audio file")
        }
    }

    fun shareAlbumInfo(album: Album) {
        val text = buildString {
            appendLine("${album.name} — ${album.artist}")
            if (album.year > 0) appendLine("${album.genre} · ${album.year}")
            appendLine("${album.songCount} songs")
            album.songs.forEachIndexed { idx, s -> appendLine("${idx + 1}. ${s.title} (${s.formattedDuration})") }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        app.startActivity(Intent.createChooser(intent, "Share Album Tracklist").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareLyrics(song: Song) {
        viewModelScope.launch {
            val lyrics = LyricsReader.loadLyrics(app, song)
            if (lyrics == null || lyrics.lines.isEmpty()) {
                showToast("No offline lyrics (.lrc/.txt or embedded) found for this song")
                return@launch
            }
            val text = buildString {
                appendLine("${song.title} — ${song.artist}")
                appendLine()
                lyrics.lines.forEach { appendLine(it.text) }
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, "Share Lyrics").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openCredits(song: Song) {
        _ui.update { it.copy(actionSheetSong = null) }
        viewModelScope.launch {
            val base = repository.scanner.loadCredits(song)
            val ov = repository.database.getAllSongOverrides()[song.id]
            val enriched = if (ov != null) {
                base.copy(
                    title = ov.customTitle ?: base.title,
                    artist = ov.customArtist ?: base.artist,
                    albumArtist = ov.customAlbumArtist ?: ov.customComposer ?: base.albumArtist,
                    album = ov.customAlbum ?: base.album,
                    composer = buildList {
                        ov.customComposer?.let { add(it) } ?: base.composer?.let { add(it) }
                        ov.customDirector?.let { add("Director: $it") }
                    }.joinToString(" · ").ifBlank { null },
                    genre = ov.customGenre ?: base.genre,
                    year = ov.customYear?.toString() ?: base.year
                )
            } else base
            _ui.update { it.copy(creditsDialogData = enriched, creditsSong = song, creditsOverride = ov) }
        }
    }

    fun createLocalMixFrom(song: Song) {
        val mix = repository.buildLocalMixFrom(song)
        playback.playFromList(mix, 0, shuffle = false)
        _ui.update { it.copy(actionSheetSong = null, showNowPlaying = true) }
        showToast("Playing local mix inspired by ${song.artist}")
    }

    private fun loadLyricsFor(song: Song?) {
        if (song == null) {
            _ui.update { it.copy(currentLyrics = null, isLoadingLyrics = false) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingLyrics = true) }
            val loaded = LyricsReader.loadLyrics(app, song)
            _ui.update { it.copy(currentLyrics = loaded, isLoadingLyrics = false) }
        }
    }

    fun searchOnlineLyrics(song: Song) {
        viewModelScope.launch {
            _ui.update { it.copy(isDownloadingLyrics = true, onlineLyricsTargetSong = song) }
            val results = OnlineLyricsDownloader.searchLyrics(song)
            _ui.update { it.copy(isDownloadingLyrics = false) }
            if (results.isEmpty()) {
                showToast("No online lyrics found for \"${song.title}\"")
                _ui.update { it.copy(onlineLyricsTargetSong = null) }
            } else {
                _ui.update { it.copy(onlineLyricCandidates = results) }
            }
        }
    }

    fun saveOnlineLyricCandidate(candidate: OnlineLyricCandidate, transliterateToEnglish: Boolean) {
        val song = _ui.value.onlineLyricsTargetSong ?: return
        viewModelScope.launch {
            val shouldRomanize = transliterateToEnglish || OnlineLyricsDownloader.containsIndicScript(candidate.rawBestLyrics)
            OnlineLyricsDownloader.saveLyricsOffline(
                context = app,
                songId = song.id,
                rawLrcOrPlain = candidate.rawBestLyrics,
                transliterateToEnglish = shouldRomanize
            )
            _ui.update { it.copy(onlineLyricCandidates = null, onlineLyricsTargetSong = null) }
            loadLyricsFor(song)
            val lang = candidate.detectedLanguage.takeIf { it != "English/Latin" } ?: OnlineLyricsDownloader.detectSongLanguage(song)
            showToast(
                if (shouldRomanize && !lang.isNullOrBlank()) "Saved English-letter $lang lyrics offline!"
                else if (shouldRomanize) "Saved English-letter lyrics offline!"
                else "Saved synced lyrics offline!"
            )
        }
    }

    fun dismissOnlineLyricsPicker() {
        _ui.update { it.copy(onlineLyricCandidates = null, onlineLyricsTargetSong = null) }
    }

    fun dismissNotificationBanner() {
        _ui.update { it.copy(notificationBanner = null) }
    }

    fun showToast(message: String) {
        val clean = message.trim()
        if (clean.isBlank()) return
        val lower = clean.lowercase()
        val looksError = lower.contains("could not") ||
            lower.contains("failed") ||
            lower.contains("error") ||
            lower.contains("denied") ||
            lower.contains("cannot") ||
            lower.contains("exception") ||
            lower.contains("invalid") ||
            lower.contains("unable") ||
            lower.contains("revoked") ||
            lower.contains("wrong thread")
        val showAsTopBanner = clean.length > 42 || looksError
        if (showAsTopBanner) {
            _ui.update { it.copy(notificationBanner = AppNoticeBanner(clean, looksError, System.currentTimeMillis())) }
            return
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            Toast.makeText(app, clean, Toast.LENGTH_SHORT).show()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(app, clean, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
