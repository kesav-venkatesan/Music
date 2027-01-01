package com.applemusicoffline.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import com.applemusicoffline.app.ui.components.SongRowItem
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.applemusicoffline.app.data.AppDestination
import com.applemusicoffline.app.data.MainTab
import com.applemusicoffline.app.data.PinType
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.ui.MusicViewModel
import com.applemusicoffline.app.ui.components.AddToPlaylistSheet
import com.applemusicoffline.app.ui.components.AiCheckModeChooserDialog
import com.applemusicoffline.app.ui.components.AiCheckResultDialog
import com.applemusicoffline.app.ui.components.AiUndoFloatingBanner
import com.applemusicoffline.app.ui.components.AudioClipTrimmerSheet
import com.applemusicoffline.app.ui.components.CastToTvBottomSheet
import com.applemusicoffline.app.ui.components.CreateOrRenamePlaylistDialog
import com.applemusicoffline.app.ui.components.EditMetadataBottomSheet
import com.applemusicoffline.app.ui.components.FloatingBottomNavBar
import com.applemusicoffline.app.ui.components.ManualCheckSheet
import com.applemusicoffline.app.ui.components.MiniPlayerBar
import com.applemusicoffline.app.ui.components.OnlineLyricsPickerSheet
import com.applemusicoffline.app.ui.components.PlaylistImportResultDialog
import com.applemusicoffline.app.ui.components.SleepTimerSheet
import com.applemusicoffline.app.ui.components.SmartScanBottomSheet
import com.applemusicoffline.app.ui.components.SongActionsBottomSheet
import com.applemusicoffline.app.ui.components.SongCreditsDialog
import com.applemusicoffline.app.ui.components.UploadToCloudDialog
import com.applemusicoffline.app.ui.components.WikiCoverPickerSheet
import com.applemusicoffline.app.ui.screens.AlbumDetailScreen
import com.applemusicoffline.app.ui.screens.ArtistDetailScreen
import com.applemusicoffline.app.ui.screens.DuplicateSongsScreen
import com.applemusicoffline.app.ui.screens.GlobalSearchScreen
import com.applemusicoffline.app.ui.screens.HomeScreen
import com.applemusicoffline.app.ui.screens.LibraryOrganizerScreen
import com.applemusicoffline.app.ui.screens.LibraryScreen
import com.applemusicoffline.app.ui.screens.NowPlayingScreen
import com.applemusicoffline.app.ui.screens.ReplayDetailScreen
import com.applemusicoffline.app.ui.screens.SearchScreen
import com.applemusicoffline.app.ui.screens.SettingsScreen
import com.applemusicoffline.app.ui.screens.SongCollectionDetailScreen
import com.applemusicoffline.app.ui.screens.SongFullDetailsScreen
import com.applemusicoffline.app.ui.screens.TrimTrashScreen
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleMusicOfflineTheme
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

class MainActivity : ComponentActivity() {

    private val viewModel: MusicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNotificationIntent(intent)
        setContent {
            AppleMusicOfflineTheme {
                AppleMusicOfflineApp(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: android.content.Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_NOW_PLAYING, false)) {
            intent.removeExtra(EXTRA_OPEN_NOW_PLAYING)
            viewModel.openNowPlaying()
            return
        }
        // Handle tapping a .amo / .amobackup settings file directly from WhatsApp / Files / Downloads!
        if (intent.action == android.content.Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            val mime = intent.type.orEmpty()
            val pathStr = uri.toString().lowercase()
            val looksLikeAmo = pathStr.endsWith(".amo") || pathStr.endsWith(".amobackup") ||
                pathStr.contains(".amo?") || pathStr.contains(".amobackup?") ||
                (!mime.startsWith("audio/") && runCatching {
                    contentResolver.openInputStream(uri)?.use { inp ->
                        val head = ByteArray(16)
                        val n = inp.read(head)
                        n > 0 && String(head, 0, n, Charsets.UTF_8).startsWith("AMOBACKUP1:")
                    } ?: false
                }.getOrDefault(false))
            if (looksLikeAmo) {
                intent.data = null
                viewModel.importAllSettingsBackupUri(uri)
                viewModel.openSettingsScreen()
            } else if (!mime.startsWith("audio/")) {
                intent.data = null
                android.widget.Toast.makeText(
                    this,
                    "Not an AppleMusicOffline .amo settings file",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_NOW_PLAYING = "com.applemusicoffline.app.OPEN_NOW_PLAYING"
    }
}

@Composable
private fun AppleMusicOfflineApp(vm: MusicViewModel) {
    val context = LocalContext.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    val songs by vm.songs.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val artists by vm.artists.collectAsStateWithLifecycle()
    val genres by vm.genres.collectAsStateWithLifecycle()
    val moodGroups by vm.moodGroups.collectAsStateWithLifecycle()
    val musicDirectors by vm.musicDirectorPlaylists.collectAsStateWithLifecycle()
    val trimTrashClips by vm.trimTrashClips.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val favouriteSongs by vm.favouriteSongs.collectAsStateWithLifecycle()
    val pinnedItems by vm.pinnedItems.collectAsStateWithLifecycle()
    val recentlyPlayed by vm.recentlyPlayedSongs.collectAsStateWithLifecycle()
    val recentlyAddedAlbums by vm.recentlyAddedAlbums.collectAsStateWithLifecycle()
    val heavyRotation by vm.heavyRotationSongs.collectAsStateWithLifecycle()
    val homeMixes by vm.homeMixes.collectAsStateWithLifecycle()
    val replayStats by vm.replayStats.collectAsStateWithLifecycle()
    val recentSearches by vm.recentSearches.collectAsStateWithLifecycle()
    val isScanning by vm.isScanning.collectAsStateWithLifecycle()
    val playbackState by vm.playbackState.collectAsStateWithLifecycle()
    val castState by vm.castState.collectAsStateWithLifecycle()
    val tdlibAuthState by vm.tdlibAuthState.collectAsStateWithLifecycle()
    val downloadQueueSnapshot by vm.downloadQueueSnapshot.collectAsStateWithLifecycle()

    val requiredAudioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[requiredAudioPermission] == true
        vm.onPermissionUpdated(granted)
    }

    // Playlist file picker (.m3u / .m3u8 / .pls)
    val playlistPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importPlaylistUri(uri)
    }

    // Encoded Firebase public share file picker (.amocloud)
    val firebaseSharePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importFirebaseShareFileUri(uri)
    }

    // Full app secret settings backup file picker (.amobackup)
    val settingsBackupPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importAllSettingsBackupUri(uri)
    }

    // Gallery image picker for manual song cover art editing (Photo Picker first, GetContent fallback)
    val coverFallbackPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) vm.applyCoverFromGalleryUri(uri)
    }
    val coverImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.applyCoverFromGalleryUri(uri)
    }
    val launchCoverPicker: () -> Unit = {
        runCatching {
            coverImagePicker.launch(
                androidx.activity.result.PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.ImageOnly
                )
            )
        }.onFailure {
            runCatching { coverFallbackPicker.launch("image/*") }.onFailure {
                vm.showToast("No gallery or photo picker found on this device")
            }
        }
    }

    // API 30+ real device file delete confirmation
    val deleteRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            vm.onLocalSongDeleted()
        }
        vm.clearPendingDelete()
    }

    // API 30+ real in-place audio tag write permission confirmation (writes tags INSIDE .mp3/.flac!)
    val writeTagRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            vm.retryPendingTagWrite()
        } else {
            vm.clearPendingTagWrite()
        }
    }

    LaunchedEffect(ui.pendingTagWriteSong?.id) {
        val target = ui.pendingTagWriteSong ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val pi = MediaStore.createWriteRequest(context.contentResolver, listOf(target.uri))
                writeTagRequestLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            }.onFailure {
                vm.clearPendingTagWrite()
            }
        } else {
            vm.clearPendingTagWrite()
        }
    }

    LaunchedEffect(Unit) {
        val alreadyGranted = ContextCompat.checkSelfPermission(
            context, requiredAudioPermission
        ) == PackageManager.PERMISSION_GRANTED
        if (alreadyGranted) {
            vm.onPermissionUpdated(true)
        } else {
            val perms = buildList {
                add(requiredAudioPermission)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }.toTypedArray()
            permissionLauncher.launch(perms)
        }
    }

    BackHandler(
        enabled = ui.selectedAiHistoryDetail != null || ui.showSettingsScreen || ui.creditsDialogData != null || ui.backStack.size > 1 || ui.librarySection != null || ui.activeTab != MainTab.HOME
    ) {
        if (ui.selectedAiHistoryDetail != null) vm.closeAiHistoryDetail() else vm.navigateBack()
    }

    if (!ui.hasAudioPermission) {
        PermissionGateScreen(
            onGrant = {
                val perms = buildList {
                    add(requiredAudioPermission)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }.toTypedArray()
                permissionLauncher.launch(perms)
            }
        )
        return
    }

    // Mandatory first-time Name Gate — user MUST enter their name before using the app.
    // Saved straight into Settings → Profile and synced to Owner's Manage Users!
    var hasConfirmedName by remember {
        mutableStateOf(com.applemusicoffline.app.data.UserProfileStore.hasConfirmedName(context))
    }
    if (!hasConfirmedName) {
        FirstTimeNameGateScreen(
            onSubmitName = { entered ->
                val cur = com.applemusicoffline.app.data.UserProfileStore.load(context)
                com.applemusicoffline.app.data.UserProfileStore.save(
                    context,
                    cur.copy(displayName = entered.trim())
                )
                hasConfirmedName = true
                vm.syncMyUserProfileToFirebase(forceReactivate = false)
            }
        )
        return
    }

    val currentDest = ui.backStack.lastOrNull() ?: AppDestination.Root
    val miniPlayerVisible = playbackState.currentSong != null
    val bottomContentPadding = PaddingValues(bottom = if (miniPlayerVisible) 152.dp else 90.dp)

    val librarySongs by vm.librarySongs.collectAsStateWithLifecycle()

    // Persistent Discover session state (keeps open album, movie, search results & scroll offsets across tab switches!)
    val globalSearchSessionState = remember { com.applemusicoffline.app.ui.screens.GlobalSearchSessionState() }

    // Persistent scroll & saveable-state holder for EVERY root tab and stacked detail screen!
    val screenStateHolder = rememberSaveableStateHolder()
    val activeDestKey = if (currentDest == AppDestination.Root) {
        "tab_${ui.activeTab.name}"
    } else {
        "tab_${ui.activeTab.name}_idx_${ui.backStack.lastIndex}_${currentDest}"
    }
    val seenDetailKeys = remember { mutableSetOf<String>() }
    LaunchedEffect(ui.activeTab, ui.backStack, ui.tabBackStacks) {
        val liveDetailKeys = buildSet<String> {
            val allStacks = ui.tabBackStacks + (ui.activeTab to ui.backStack)
            allStacks.forEach { (tab, stack) ->
                stack.forEachIndexed { idx, dest ->
                    if (dest != AppDestination.Root) {
                        add("tab_${tab.name}_idx_${idx}_${dest}")
                    }
                }
            }
        }
        val popped = seenDetailKeys.filter { it !in liveDetailKeys }
        popped.forEach { key ->
            screenStateHolder.removeState(key)
            seenDetailKeys.remove(key)
        }
        seenDetailKeys.addAll(liveDetailKeys)
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        screenStateHolder.SaveableStateProvider(key = activeDestKey) {
            when (currentDest) {
            AppDestination.Root -> {
                when (ui.activeTab) {
                    MainTab.HOME -> HomeScreen(
                        songs = librarySongs,
                        albums = albums,
                        genres = genres,
                        moodGroups = moodGroups,
                        musicDirectors = musicDirectors,
                        recentlyPlayed = recentlyPlayed,
                        recentlyAddedAlbums = recentlyAddedAlbums,
                        heavyRotation = heavyRotation,
                        homeMixes = homeMixes,
                        aiPlaylists = playlists.filter { it.songs.isNotEmpty() },
                        replayStats = replayStats,
                        isScanning = isScanning,
                        isSmartScanning = ui.smartScanProgress.isRunning,
                        aiQueueCount = ui.aiQueueJobs.count {
                            it.status == com.applemusicoffline.app.data.AiJobStatus.QUEUED ||
                                it.status == com.applemusicoffline.app.data.AiJobStatus.RUNNING
                        },
                        isCasting = castState.isCasting,
                        bottomPadding = bottomContentPadding,
                        onRescan = vm::rescanDevice,
                        onOpenSmartScan = vm::openSmartScanSheet,
                        onOpenCast = vm::openCastSheet,
                        onPlaySong = { list, idx -> vm.playback.playFromList(list, idx, false) },
                        onOpenAlbum = { vm.navigateTo(AppDestination.AlbumDetail(it.id)) },
                        onOpenMix = { mix ->
                            if (mix.id == "favourites") {
                                vm.navigateTo(AppDestination.FavouritesDetail)
                            } else {
                                vm.navigateTo(AppDestination.PlaylistDetail(-1L, smartMixId = mix.id))
                            }
                        },
                        onOpenPlaylist = { pl -> vm.navigateTo(AppDestination.PlaylistDetail(pl.id)) },
                        onOpenMood = { mood ->
                            vm.navigateTo(AppDestination.MoodDetail(mood.id))
                        },
                        onOpenDirector = { dir ->
                            vm.navigateTo(AppDestination.DirectorDetail(dir.id))
                        },
                        onOpenGenre = { vm.navigateTo(AppDestination.GenreDetail(it)) },
                        onOpenFavourites = { vm.navigateTo(AppDestination.FavouritesDetail) },
                        onOpenReplay = { vm.navigateTo(AppDestination.ReplayDetail) },
                        onOpenRecentlyAdded = { vm.navigateTo(AppDestination.RecentlyAddedDetail) }
                    )
                    MainTab.LIBRARY -> LibraryScreen(
                        section = ui.librarySection,
                        songs = librarySongs,
                        albums = albums,
                        artists = artists,
                        playlists = playlists,
                        musicDirectors = musicDirectors,
                        genres = genres,
                        favouriteSongs = favouriteSongs,
                        pinnedItems = pinnedItems,
                        recentlyAddedAlbums = recentlyAddedAlbums,
                        trimTrashCount = trimTrashClips.size,
                        telegramCloudCount = songs.count { it.isCloudStream && it.cloudProvider != "onedrive" },
                        oneDriveCloudCount = songs.count { it.isCloudStream && it.cloudProvider == "onedrive" },
                        currentSongId = playbackState.currentSong?.id,
                        isPlaying = playbackState.isPlaying,
                        sortOrder = ui.songSortOrder,
                        includeShortAudio = ui.includeShortAudio,
                        isCasting = castState.isCasting,
                        bottomPadding = bottomContentPadding,
                        onSelectSection = vm::setLibrarySection,
                        onSortChange = vm::setSongSortOrder,
                        onToggleIncludeShort = { vm.setIncludeShortAudio(!ui.includeShortAudio) },
                        onRescan = vm::rescanDevice,
                        onOpenCast = vm::openCastSheet,
                        onCreatePlaylist = vm::openCreatePlaylistDialog,
                        onImportPlaylist = {
                            playlistPicker.launch(
                                arrayOf("audio/x-mpegurl", "application/vnd.apple.mpegurl", "audio/mpegurl", "audio/x-scpls", "text/plain", "*/*")
                            )
                        },
                        onOpenAlbum = { vm.navigateTo(AppDestination.AlbumDetail(it.id)) },
                        onOpenArtist = { vm.navigateTo(AppDestination.ArtistDetail(it.name)) },
                        onOpenPlaylist = { vm.navigateTo(AppDestination.PlaylistDetail(it.id)) },
                        onOpenDirector = { vm.navigateTo(AppDestination.DirectorDetail(it.id)) },
                        onOpenGenre = { vm.navigateTo(AppDestination.GenreDetail(it)) },
                        onOpenTrimTrash = {
                            vm.refreshTrimTrash()
                            vm.navigateTo(AppDestination.TrimTrashDetail)
                        },
                        onOpenTelegramStream = {
                            if (songs.any { it.isCloudStream && it.cloudProvider != "onedrive" } || ui.telegramChannelConfig.hasStreamConfig) {
                                vm.navigateTo(AppDestination.TelegramStreamDetail)
                            } else {
                                vm.openSettingsScreen()
                            }
                        },
                        onOpenOneDriveStream = {
                            if (songs.any { it.cloudProvider == "onedrive" } || ui.oneDriveConfig.isSignedIn) {
                                vm.navigateTo(AppDestination.OneDriveStreamDetail)
                            } else {
                                vm.openSettingsScreen()
                            }
                        },
                        onOpenStreams = { vm.navigateTo(AppDestination.StreamsDetail) },
                        onOpenDownloaded = { vm.navigateTo(AppDestination.DownloadedDetail) },
                        onOpenRecentlyAdded = { vm.navigateTo(AppDestination.RecentlyAddedDetail) },
                        onOpenDuplicates = { vm.navigateTo(AppDestination.DuplicateSongsDetail) },
                        onOpenOrganizer = {
                            vm.refreshLibraryOrganizer()
                            vm.navigateTo(AppDestination.LibraryOrganizerDetail)
                        },
                        duplicateAlbumsCount = 0,
                        onOpenFavourites = { vm.navigateTo(AppDestination.FavouritesDetail) },
                        onOpenPinned = { pin ->
                            when (pin.type) {
                                PinType.SONG -> {
                                    val s = songs.firstOrNull { it.id.toString() == pin.refId }
                                    if (s != null) vm.playback.playSongNow(s)
                                }
                                PinType.ALBUM -> pin.refId.toLongOrNull()?.let { vm.navigateTo(AppDestination.AlbumDetail(it)) }
                                PinType.ARTIST -> vm.navigateTo(AppDestination.ArtistDetail(pin.refId))
                                PinType.PLAYLIST -> pin.refId.toLongOrNull()?.let { vm.navigateTo(AppDestination.PlaylistDetail(it)) }
                            }
                        },
                        onUnpin = { pin ->
                            vm.repository.togglePin(pin.type, pin.refId, pin.title, pin.subtitle, pin.artworkUri)
                            vm.showToast("Unpinned ${pin.title}")
                        },
                        onPlaySongs = { list, idx, shuffle -> vm.playback.playFromList(list, idx, shuffle) },
                        onSongMore = vm::openSongActions
                    )
                    MainTab.SEARCH -> SearchScreen(
                        query = ui.searchQuery,
                        songs = librarySongs,
                        albums = albums,
                        artists = artists,
                        playlists = playlists,
                        genres = genres,
                        recentSearches = recentSearches,
                        currentSongId = playbackState.currentSong?.id,
                        isPlaying = playbackState.isPlaying,
                        isCasting = castState.isCasting,
                        hasTelegramConfig = ui.telegramChannelConfig.hasStreamConfig,
                        isSyncingTelegram = ui.isSyncingTelegram,
                        geminiApiKey = ui.geminiApiKey,
                        selectedGeminiModel = ui.selectedGeminiModel,
                        bottomPadding = bottomContentPadding,
                        onQueryChange = vm::updateSearchQuery,
                        onCommitSearch = vm::commitSearch,
                        onRemoveRecent = vm::removeRecentSearch,
                        onClearRecents = vm::clearRecentSearches,
                        onOpenCast = vm::openCastSheet,
                        onSyncTelegram = {
                            val hasTg = ui.telegramChannelConfig.hasStreamConfig
                            val hasOd = ui.oneDriveConfig.isSignedIn
                            if (hasTg) vm.syncTelegramChannel()
                            if (hasOd) vm.syncOneDriveLibrary()
                            if (!hasTg && !hasOd) vm.openSettingsScreen()
                        },
                        onOpenTelegramStream = {
                            if (songs.any { it.cloudProvider == "onedrive" } && !songs.any { it.cloudProvider == "telegram" }) {
                                vm.navigateTo(AppDestination.OneDriveStreamDetail)
                            } else if (songs.any { it.isCloudStream } || ui.telegramChannelConfig.hasStreamConfig || ui.oneDriveConfig.isSignedIn) {
                                vm.navigateTo(AppDestination.TelegramStreamDetail)
                            } else {
                                vm.openSettingsScreen()
                            }
                        },
                        onSearchInGlobal = vm::openSearchInGlobal,
                        onPlaySongs = { list, idx -> vm.playback.playFromList(list, idx, false) },
                        onOpenAlbum = { vm.navigateTo(AppDestination.AlbumDetail(it.id)) },
                        onOpenArtist = { vm.navigateTo(AppDestination.ArtistDetail(it.name)) },
                        onOpenPlaylist = { vm.navigateTo(AppDestination.PlaylistDetail(it.id)) },
                        onOpenGenre = { vm.navigateTo(AppDestination.GenreDetail(it)) },
                        onOpenFavourites = { vm.navigateTo(AppDestination.FavouritesDetail) },
                        onOpenRecentlyAdded = { vm.navigateTo(AppDestination.RecentlyAddedDetail) },
                        onSongMore = vm::openSongActions
                    )
                    MainTab.GLOBAL -> GlobalSearchScreen(
                        telegramConfig = ui.telegramConfig,
                        sessionState = globalSearchSessionState,
                        cloudSongs = songs.filter { it.isCloudStream },
                        localSongs = songs.filter { !it.isCloudStream },
                        geminiApiKey = ui.geminiApiKey,
                        selectedGeminiModel = ui.selectedGeminiModel,
                        isSettingsOpen = ui.showSettingsScreen,
                        resetNonce = ui.globalResetNonce,
                        initialQueryNonce = ui.globalQuerySeed,
                        bottomPadding = bottomContentPadding,
                        onPauseLocalPlayer = { vm.playback.pauseLocalPlayback() },
                        onSaveTelegramConfig = vm::saveTelegramConfig,
                        onOpenSettings = vm::openSettingsScreen,
                        onPlayCloudSongs = { list, idx -> vm.playback.playFromList(list, idx, false) },
                        onAddCloudSongToPlaylist = { cSong -> vm.openAddToPlaylist(cSong) },
                        onCloudSongMore = vm::openSongActions,
                        onRescanDevice = vm::rescanDevice,
                        telegramRealAudioMode = ui.telegramRealAudioMode,
                        realAudioQualityMode = ui.realAudioQualityMode,
                        tgBotSearchResults = ui.tgBotSearchResults,
                        isSearchingTgBot = ui.isSearchingTgBot,
                        tgBotSearchStatus = ui.tgBotSearchStatus,
                        audioQualityFilter = ui.audioQualityFilter,
                        downloadQueueCount = downloadQueueSnapshot.items.count {
                            it.status == "WAITING" || it.status == "DOWNLOADING" || it.status == "PAUSED"
                        },
                        uploadQueueCount = ui.cloudUploadQueue.count { it.status == "UPLOADING" },
                        allowCloudWrite = ui.cloudWriteAllowed,
                        hasOwnerFirebaseWrite = ui.cloudWriteAllowed && ui.firebaseConfig.canWrite,
                        hasFirebaseConfigured = ui.firebaseConfig.isConfigured,
                        isTdlibConnected = tdlibAuthState is com.applemusicoffline.app.data.TdlibAuthState.Ready,
                        songRequests = ui.songRequests,
                        myRequestedTrackKeys = ui.myRequestedTrackKeys,
                        isLoadingRequests = ui.isLoadingRequests,
                        showRequestsSheet = ui.showRequestsSheet,
                        onSearchTelegramBot = vm::searchTelegramBotForRealAudio,
                        onSelectTgCandidate = vm::openDownloadChoice,
                        onPlayTgCandidate = vm::playTelegramBotCandidate,
                        onPlayTrackViaTelegram = vm::playGlobalTrackViaTelegram,
                        onDownloadCloudSong = vm::downloadCloudSong,
                        onToggleRealAudioMode = vm::setTelegramRealAudioMode,
                        onOpenUploadQueue = vm::openDownloadQueueSheet,
                        onOpenRequests = vm::openRequestsSheet,
                        onCloseRequests = vm::closeRequestsSheet,
                        onRefreshRequests = vm::refreshSongRequests,
                        onRequestSong = vm::requestSongToFirebase,
                        onRemoveRequest = vm::removeSongRequest,
                        onCheckRequestAvailability = vm::checkAndResolveSongRequest,
                        onClearAllRequests = vm::clearAllSongRequests,
                        onRealAudioQualityModeChange = vm::setRealAudioQualityMode,
                        onQualityFilterChange = vm::setAudioQualityFilter,
                        onOpenDownloadQueue = vm::openDownloadQueueSheet,
                        onInsertLocalSongForTrack = vm::insertLocalSongForDiscoverTrack,
                        onInsertFileUriForTrack = vm::insertLocalUriForDiscoverTrack,
                        manualDiscoverLinks = ui.manualDiscoverLinks,
                        onLinkCloudSongForTrack = vm::linkExistingTelegramSongToDiscoverTrack
                    )
                }
            }
            is AppDestination.AlbumDetail -> {
                val album = albums.firstOrNull { it.id == currentDest.albumId }
                if (album != null) {
                    AlbumDetailScreen(
                        album = album,
                        currentSongId = playbackState.currentSong?.id,
                        isPlaying = playbackState.isPlaying,
                        bottomPadding = bottomContentPadding,
                        onBack = { vm.navigateBack() },
                        onArtistClick = { vm.navigateTo(AppDestination.ArtistDetail(it)) },
                        onPlayAlbum = { idx, sh -> vm.playback.playFromList(album.songs, idx, sh) },
                        onTogglePin = { vm.togglePinAlbum(album) },
                        onShareAlbum = { vm.shareAlbumInfo(album) },
                        onSongMore = vm::openSongActions,
                        isDownloadingAll = ui.isBatchDownloadingToLocal,
                        onDownloadAll = { vm.downloadSongsBatchToLocal(album.songs, album.name) }
                    )
                } else {
                    LaunchedEffect(Unit) { vm.navigateBack() }
                }
            }
            is AppDestination.ArtistDetail -> {
                val artist = artists.firstOrNull { it.name.equals(currentDest.artistName, ignoreCase = true) }
                if (artist != null) {
                    ArtistDetailScreen(
                        artist = artist,
                        currentSongId = playbackState.currentSong?.id,
                        isPlaying = playbackState.isPlaying,
                        bottomPadding = bottomContentPadding,
                        onBack = { vm.navigateBack() },
                        onOpenAlbum = { vm.navigateTo(AppDestination.AlbumDetail(it.id)) },
                        onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                        onTogglePin = { vm.togglePinArtist(artist) },
                        onSongMore = vm::openSongActions,
                        isDownloadingAll = ui.isBatchDownloadingToLocal,
                        onDownloadAll = { vm.downloadSongsBatchToLocal(artist.songs, artist.name) }
                    )
                } else {
                    LaunchedEffect(Unit) { vm.navigateBack() }
                }
            }
            is AppDestination.PlaylistDetail -> {
                if (currentDest.smartMixId != null) {
                    val mix = homeMixes.firstOrNull { it.id == currentDest.smartMixId }
                    if (mix != null) {
                        SongCollectionDetailScreen(
                            title = mix.title,
                            subtitle = "${mix.songs.size} songs · ${mix.subtitle}",
                            description = mix.description,
                            songs = mix.songs,
                            artworkUri = null,
                            fallbackCoverRes = mix.coverRes,
                            currentSongId = playbackState.currentSong?.id,
                            isPlaying = playbackState.isPlaying,
                            bottomPadding = bottomContentPadding,
                            onBack = { vm.navigateBack() },
                            onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                            onSongMore = vm::openSongActions,
                            isDownloadingAll = ui.isBatchDownloadingToLocal,
                            onDownloadAll = { vm.downloadSongsBatchToLocal(mix.songs, mix.title) }
                        )
                    } else LaunchedEffect(Unit) { vm.navigateBack() }
                } else {
                    val pl = playlists.firstOrNull { it.id == currentDest.playlistId }
                    if (pl != null) {
                        SongCollectionDetailScreen(
                            title = pl.name,
                            subtitle = "${pl.songCount} songs" + (pl.sourceName?.let { " · Imported from $it" } ?: ""),
                            description = pl.description,
                            songs = pl.songs,
                            artworkUri = pl.artworkUri,
                            fallbackCoverRes = R.drawable.art_recently_added,
                            currentSongId = playbackState.currentSong?.id,
                            isPlaying = playbackState.isPlaying,
                            isCustomPlaylist = true,
                            isPinned = pl.isPinned,
                            bottomPadding = bottomContentPadding,
                            onBack = { vm.navigateBack() },
                            onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                            onSongMore = vm::openSongActions,
                            onTogglePin = { vm.togglePinPlaylist(pl) },
                            onRename = { vm.openRenamePlaylist(pl) },
                            onExport = { vm.exportAndSharePlaylist(pl) },
                            onDelete = { vm.deletePlaylist(pl) },
                            isDownloadingAll = ui.isBatchDownloadingToLocal,
                            onDownloadAll = { vm.downloadSongsBatchToLocal(pl.songs, pl.name) }
                        )
                    } else LaunchedEffect(Unit) { vm.navigateBack() }
                }
            }
            is AppDestination.DirectorDetail -> {
                val dir = musicDirectors.firstOrNull { it.id == currentDest.directorId }
                if (dir != null) {
                    SongCollectionDetailScreen(
                        title = dir.name,
                        subtitle = dir.subtitle,
                        description = "All songs composed by ${dir.name} in your library.",
                        songs = dir.songs,
                        artworkUri = dir.artworkUri,
                        fallbackCoverRes = R.drawable.art_heavy_rotation,
                        currentSongId = playbackState.currentSong?.id,
                        isPlaying = playbackState.isPlaying,
                        bottomPadding = bottomContentPadding,
                        onBack = { vm.navigateBack() },
                        onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                        onSongMore = vm::openSongActions,
                        isDownloadingAll = ui.isBatchDownloadingToLocal,
                        onDownloadAll = { vm.downloadSongsBatchToLocal(dir.songs, dir.name) }
                    )
                } else LaunchedEffect(Unit) { vm.navigateBack() }
            }
            AppDestination.TrimTrashDetail -> {
                TrimTrashScreen(
                    clips = trimTrashClips,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onRefresh = vm::refreshTrimTrash,
                    onPauseMainPlayer = { vm.playback.pauseLocalPlayback() },
                    onDeleteSingle = vm::deleteTrimTrashClip,
                    onDeleteAll = vm::deleteAllTrimTrashClips
                )
            }
            AppDestination.TelegramStreamDetail -> {
                LaunchedEffect(Unit) {
                    if (ui.firebaseConfig.isConfigured) {
                        vm.syncFirebaseCatalog(silent = true)
                    }
                    if (ui.telegramChannelConfig.hasStreamConfig) {
                        vm.syncTelegramChannel(silent = true)
                    }
                }
                val cloudList = songs.filter { it.isCloudStream && it.cloudProvider != "onedrive" }
                val signedInOd = ui.oneDriveAccounts.filter { it.isSignedIn }
                var showTgDownloadChooser by remember { mutableStateOf(false) }
                SongCollectionDetailScreen(
                    title = "Telegram Stream",
                    subtitle = buildString {
                        append("${cloudList.size} stream-only ${if (cloudList.size == 1) "song" else "songs"}")
                        if (ui.isSyncingFirebase) append(" · Reloading Firebase…")
                        else if (ui.isSyncingTelegram) append(" · Syncing…")
                    },
                    description = "Synced from your Firebase catalog / Telegram channel. Tap any song to stream directly, or tap ⋮ → Add to a Playlist without downloading.",
                    songs = cloudList,
                    artworkUri = cloudList.firstOrNull()?.albumArtUri,
                    fallbackCoverRes = R.drawable.art_heavy_rotation,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                    onSongMore = vm::openSongActions,
                    enableSearch = true,
                    isDownloadingAll = ui.isBatchDownloadingToLocal || ui.isBatchTransferringToOneDrive,
                    onDownloadAll = { showTgDownloadChooser = true },
                    extraHeaderActions = {
                        val isSyncingAny = ui.isSyncingFirebase || ui.isSyncingTelegram
                        val hasFb = ui.firebaseConfig.isConfigured
                        val hasTg = ui.telegramChannelConfig.hasStreamConfig
                        IconButton(
                            onClick = {
                                if (!hasFb && !hasTg) vm.openSettingsScreen()
                                else {
                                    if (hasFb) vm.syncFirebaseCatalog(silent = hasTg)
                                    if (hasTg) vm.syncTelegramChannel(silent = false)
                                }
                            },
                            enabled = !isSyncingAny
                        ) {
                            if (isSyncingAny) {
                                CircularProgressIndicator(
                                    color = Color(0xFF5AC8FA),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "Sync Firebase & Telegram",
                                    tint = Color(0xFF5AC8FA)
                                )
                            }
                        }
                    }
                )
                if (showTgDownloadChooser) {
                    StreamDownloadChoiceSheet(
                        title = "Telegram Stream",
                        subtitle = "Checks what already exists first to save mobile data.",
                        options = buildList {
                            add(
                                StreamTransferOption(
                                    title = "Download Locally",
                                    subtitle = "Saves only songs not already on this device",
                                    icon = Icons.Rounded.ArrowDownward,
                                    tint = Color.White,
                                    onClick = { vm.downloadSongsBatchToLocal(cloudList, "Telegram Stream") }
                                )
                            )
                            if (ui.cloudWriteAllowed && signedInOd.isNotEmpty()) {
                                signedInOd.forEach { acc ->
                                    val label = acc.label.ifBlank { acc.userDisplayName.ifBlank { "OneDrive" } }
                                    add(
                                        StreamTransferOption(
                                            title = "Transfer to $label",
                                            subtitle = "Checks $label by name first, skips existing, verifies after",
                                            icon = Icons.Rounded.CloudUpload,
                                            tint = Color(0xFF0A84FF),
                                            onClick = { vm.transferAllTelegramSongsToOneDrive(cloudList, acc.accountId) }
                                        )
                                    )
                                }
                            } else {
                                add(
                                    StreamTransferOption(
                                        title = "Transfer to OneDrive",
                                        subtitle = if (ui.cloudWriteAllowed) "Sign in to OneDrive in Settings to enable" else "Read-only mode — transfer disabled",
                                        icon = Icons.Rounded.CloudUpload,
                                        tint = AppleTextSecondary,
                                        enabled = ui.cloudWriteAllowed,
                                        onClick = { if (ui.cloudWriteAllowed) vm.openSettingsScreen() }
                                    )
                                )
                            }
                        },
                        onDismiss = { showTgDownloadChooser = false }
                    )
                }
            }
            AppDestination.OneDriveStreamDetail -> {
                val odList = songs.filter { it.isCloudStream && it.cloudProvider == "onedrive" }
                var showOdDownloadChooser by remember { mutableStateOf(false) }
                val hasTgConfig = ui.telegramChannelConfig.hasStreamConfig
                SongCollectionDetailScreen(
                    title = "OneDrive Stream",
                    subtitle = "${odList.size} stream-only ${if (odList.size == 1) "song" else "songs"} · 100 MB+ FLAC ready",
                    description = "Streamed directly from your OneDrive (no 20 MB limit). Add any song to a playlist without downloading, or tap ⋮ → Download to Device for offline.",
                    songs = odList,
                    artworkUri = odList.firstOrNull()?.albumArtUri,
                    fallbackCoverRes = R.drawable.art_chill_mix,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                    onSongMore = vm::openSongActions,
                    enableSearch = true,
                    isDownloadingAll = ui.isBatchDownloadingToLocal || ui.isBatchTransferringToTelegram,
                    onDownloadAll = { showOdDownloadChooser = true }
                )
                if (showOdDownloadChooser) {
                    StreamDownloadChoiceSheet(
                        title = "OneDrive Stream",
                        subtitle = "Checks what already exists first to save mobile data.",
                        options = listOf(
                            StreamTransferOption(
                                title = "Download Locally",
                                subtitle = "Saves only songs not already on this device",
                                icon = Icons.Rounded.ArrowDownward,
                                tint = Color.White,
                                onClick = { vm.downloadSongsBatchToLocal(odList, "OneDrive Stream") }
                            ),
                            StreamTransferOption(
                                title = "Transfer to Telegram",
                                subtitle = when {
                                    !ui.cloudWriteAllowed -> "Read-only mode — transfer disabled"
                                    !hasTgConfig -> "Configure Telegram Bot & Channel in Settings"
                                    else -> "Checks Telegram by name first, skips existing, verifies after"
                                },
                                icon = Icons.Rounded.CloudUpload,
                                tint = if (ui.cloudWriteAllowed && hasTgConfig) Color(0xFF38A7E5) else AppleTextSecondary,
                                enabled = ui.cloudWriteAllowed,
                                onClick = {
                                    if (hasTgConfig) vm.transferAllOneDriveSongsToTelegram(odList)
                                    else vm.openSettingsScreen()
                                }
                            )
                        ),
                        onDismiss = { showOdDownloadChooser = false }
                    )
                }
            }
            AppDestination.DownloadedDetail -> {
                val localList = songs.filter { !it.isCloudStream }
                SongCollectionDetailScreen(
                    title = "Downloaded",
                    subtitle = "${localList.size} offline songs on this device",
                    description = "Every song stored locally on your phone (marked with ↓).",
                    songs = localList,
                    artworkUri = localList.firstOrNull()?.albumArtUri,
                    fallbackCoverRes = R.drawable.art_recently_added,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                    onSongMore = vm::openSongActions
                )
            }
            AppDestination.StreamsDetail -> {
                LaunchedEffect(Unit) {
                    if (ui.firebaseConfig.isConfigured) {
                        vm.syncFirebaseCatalog(silent = true)
                    }
                    if (ui.telegramChannelConfig.hasStreamConfig) {
                        vm.syncTelegramChannel(silent = true)
                    }
                }
                val tgList = songs.filter { it.isCloudStream && it.cloudProvider != "onedrive" }
                val odList = songs.filter { it.isCloudStream && it.cloudProvider == "onedrive" }
                val signedInOd = ui.oneDriveAccounts.filter { it.isSignedIn }
                val hasTgConfig = ui.telegramChannelConfig.hasStreamConfig
                var hubChooserFilter by remember { mutableStateOf<String?>(null) }
                StreamsHubScreen(
                    telegramSongs = tgList,
                    oneDriveSongs = odList,
                    isSyncingAll = ui.isSyncingFirebase || ui.isSyncingTelegram,
                    isDownloadingAll = ui.isBatchDownloadingToLocal || ui.isBatchTransferringToOneDrive || ui.isBatchTransferringToTelegram,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onRefreshAll = {
                        val hasFb = ui.firebaseConfig.isConfigured
                        val hasTg = ui.telegramChannelConfig.hasStreamConfig
                        if (!hasFb && !hasTg) vm.openSettingsScreen()
                        else {
                            if (hasFb) vm.syncFirebaseCatalog(silent = hasTg)
                            if (hasTg) vm.syncTelegramChannel(silent = false)
                        }
                    },
                    onOpenDownloadChooser = { activeFilter -> hubChooserFilter = activeFilter },
                    onOpenSettings = vm::openSettingsScreen,
                    onPlaySongs = { list, idx -> vm.playback.playFromList(list, idx, false) },
                    onSongMore = vm::openSongActions
                )
                hubChooserFilter?.let { activeFilter ->
                    val targetList = when (activeFilter) {
                        "ONEDRIVE" -> odList
                        "TELEGRAM" -> tgList
                        else -> odList + tgList
                    }
                    val sheetTitle = when (activeFilter) {
                        "ONEDRIVE" -> "OneDrive Stream"
                        "TELEGRAM" -> "Telegram Stream"
                        else -> "All Streams"
                    }
                    StreamDownloadChoiceSheet(
                        title = sheetTitle,
                        subtitle = "Checks what already exists first to save mobile data.",
                        options = buildList {
                            add(
                                StreamTransferOption(
                                    title = "Download Locally",
                                    subtitle = "Saves only songs not already on this device",
                                    icon = Icons.Rounded.ArrowDownward,
                                    tint = Color.White,
                                    onClick = { vm.downloadSongsBatchToLocal(targetList, sheetTitle) }
                                )
                            )
                            if (activeFilter != "TELEGRAM" && odList.isNotEmpty()) {
                                add(
                                    StreamTransferOption(
                                        title = "Transfer OneDrive → Telegram",
                                        subtitle = when {
                                            !ui.cloudWriteAllowed -> "Read-only mode — transfer disabled"
                                            !hasTgConfig -> "Configure Telegram Bot & Channel in Settings"
                                            else -> "Checks Telegram by name first, skips existing, verifies after"
                                        },
                                        icon = Icons.Rounded.CloudUpload,
                                        tint = if (ui.cloudWriteAllowed && hasTgConfig) Color(0xFF38A7E5) else AppleTextSecondary,
                                        enabled = ui.cloudWriteAllowed,
                                        onClick = {
                                            if (hasTgConfig) vm.transferAllOneDriveSongsToTelegram(odList)
                                            else vm.openSettingsScreen()
                                        }
                                    )
                                )
                            }
                            if (activeFilter != "ONEDRIVE" && tgList.isNotEmpty()) {
                                if (ui.cloudWriteAllowed && signedInOd.isNotEmpty()) {
                                    signedInOd.forEach { acc ->
                                        val label = acc.label.ifBlank { acc.userDisplayName.ifBlank { "OneDrive" } }
                                        add(
                                            StreamTransferOption(
                                                title = "Transfer Telegram → $label",
                                                subtitle = "Checks $label by name first, skips existing, verifies after",
                                                icon = Icons.Rounded.CloudUpload,
                                                tint = Color(0xFF0A84FF),
                                                onClick = { vm.transferAllTelegramSongsToOneDrive(tgList, acc.accountId) }
                                            )
                                        )
                                    }
                                } else {
                                    add(
                                        StreamTransferOption(
                                            title = "Transfer Telegram → OneDrive",
                                            subtitle = if (ui.cloudWriteAllowed) "Sign in to OneDrive in Settings to enable" else "Read-only mode — transfer disabled",
                                            icon = Icons.Rounded.CloudUpload,
                                            tint = AppleTextSecondary,
                                            enabled = ui.cloudWriteAllowed,
                                            onClick = { if (ui.cloudWriteAllowed) vm.openSettingsScreen() }
                                        )
                                    )
                                }
                            }
                        },
                        onDismiss = { hubChooserFilter = null }
                    )
                }
            }
            AppDestination.DuplicateSongsDetail -> {
                DuplicateSongsScreen(
                    allSongs = songs,
                    currentSongId = playbackState.currentSong?.id,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onPlaySong = { s -> vm.playback.playSongNow(s) },
                    onDeleteSong = { s -> vm.requestDeleteSong(s) }
                )
            }
            AppDestination.LibraryOrganizerDetail -> {
                LaunchedEffect(Unit) {
                    if (ui.organizerInsights == null && !ui.isAnalyzingOrganizer) {
                        vm.refreshLibraryOrganizer()
                    }
                }
                LibraryOrganizerScreen(
                    insights = ui.organizerInsights,
                    isAnalyzing = ui.isAnalyzingOrganizer,
                    aiPlaylistProposals = ui.aiPlaylistProposals,
                    isLoadingAiPlaylists = ui.isLoadingAiPlaylists,
                    isCreatingPromptPlaylist = ui.isCreatingPromptPlaylist,
                    aiPlaylistModelUsed = ui.aiPlaylistModelUsed,
                    aiPlaylistStatusNote = ui.aiPlaylistStatusNote,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onRescan = vm::refreshLibraryOrganizer,
                    onLoadAiPlaylists = vm::loadAiPlaylistProposals,
                    onSubmitAiPrompt = vm::createAiPlaylistFromPrompt,
                    onRefreshPlaylistCovers = vm::refreshAllPlaylistCovers,
                    onApplyAiPlaylist = vm::applyAiPlaylistProposal,
                    onApplyAllAiPlaylists = vm::applyAllAiPlaylistProposals,
                    onDismissAiPlaylist = vm::dismissAiPlaylistProposal,
                    onMergeAlbums = vm::mergeDuplicateAlbums,
                    onDismissProposal = vm::dismissDuplicateAlbumProposal,
                    onResetDismissed = vm::resetDismissedAlbumProposals,
                    onOpenDuplicateSongs = { vm.navigateTo(AppDestination.DuplicateSongsDetail) },
                    onCreateRecommendedPlaylist = vm::createRecommendedPlaylist,
                    onOpenPlaylist = { pid -> vm.navigateTo(AppDestination.PlaylistDetail(pid)) }
                )
            }
            is AppDestination.MoodDetail -> {
                val mood = moodGroups.firstOrNull { it.id == currentDest.moodId }
                if (mood != null) {
                    SongCollectionDetailScreen(
                        title = mood.title,
                        subtitle = "${mood.songs.size} songs · Built by On-Device AI",
                        description = "Automatically curated offline from your songs' title, artist, movie, language, year & audio metadata.",
                        songs = mood.songs,
                        artworkUri = mood.songs.firstOrNull()?.albumArtUri,
                        fallbackCoverRes = R.drawable.art_chill_mix,
                        currentSongId = playbackState.currentSong?.id,
                        isPlaying = playbackState.isPlaying,
                        bottomPadding = bottomContentPadding,
                        onBack = { vm.navigateBack() },
                        onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                        onSongMore = vm::openSongActions,
                        isDownloadingAll = ui.isBatchDownloadingToLocal,
                        onDownloadAll = { vm.downloadSongsBatchToLocal(mood.songs, mood.title) }
                    )
                } else LaunchedEffect(Unit) { vm.navigateBack() }
            }
            is AppDestination.GenreDetail -> {
                val isLosslessFilter = currentDest.genreName == "__LOSSLESS__"
                val filteredSongs = if (isLosslessFilter) {
                    librarySongs.filter { it.isLossless }
                } else {
                    genres.firstOrNull { it.name == currentDest.genreName }?.songs.orEmpty()
                }
                SongCollectionDetailScreen(
                    title = if (isLosslessFilter) "Lossless Audio" else currentDest.genreName,
                    subtitle = "${filteredSongs.size} offline songs",
                    description = if (isLosslessFilter) "FLAC, WAV, ALAC & AIFF files detected on your device." else null,
                    songs = filteredSongs,
                    artworkUri = filteredSongs.firstOrNull()?.albumArtUri,
                    fallbackCoverRes = R.drawable.art_chill_mix,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                    onSongMore = vm::openSongActions,
                    isDownloadingAll = ui.isBatchDownloadingToLocal,
                    onDownloadAll = { vm.downloadSongsBatchToLocal(filteredSongs, if (isLosslessFilter) "Lossless" else currentDest.genreName) }
                )
            }
            AppDestination.FavouritesDetail -> {
                SongCollectionDetailScreen(
                    title = "Favourite Songs",
                    subtitle = "${favouriteSongs.size} starred offline tracks",
                    description = "All songs you've marked with ★ across your device.",
                    songs = favouriteSongs,
                    artworkUri = null,
                    fallbackCoverRes = R.drawable.art_favourites,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                    onSongMore = vm::openSongActions,
                    isDownloadingAll = ui.isBatchDownloadingToLocal,
                    onDownloadAll = { vm.downloadSongsBatchToLocal(favouriteSongs, "Favourite Songs") }
                )
            }
            AppDestination.RecentlyAddedDetail -> {
                val recentSongs = songs.filter { !it.isCloudStream }.sortedByDescending { it.dateAddedSec }
                SongCollectionDetailScreen(
                    title = "Recently Added",
                    subtitle = "${recentSongs.size} songs · Newest first",
                    description = "Recently downloaded and added audio files on your device.",
                    songs = recentSongs,
                    artworkUri = null,
                    fallbackCoverRes = R.drawable.art_recently_added,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onPlaySongs = { list, idx, sh -> vm.playback.playFromList(list, idx, sh) },
                    onSongMore = vm::openSongActions
                )
            }
            AppDestination.ReplayDetail -> {
                ReplayDetailScreen(
                    stats = replayStats,
                    currentSongId = playbackState.currentSong?.id,
                    isPlaying = playbackState.isPlaying,
                    bottomPadding = bottomContentPadding,
                    onBack = { vm.navigateBack() },
                    onPlaySong = { list, idx -> vm.playback.playFromList(list, idx, false) },
                    onOpenArtist = { vm.navigateTo(AppDestination.ArtistDetail(it.name)) },
                    onOpenAlbum = { vm.navigateTo(AppDestination.AlbumDetail(it.id)) },
                    onSongMore = vm::openSongActions
                )
            }
            }
        }

        // Persistent Floating Mini Player + Floating 3-Tab Pill Navigation Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            playbackState.currentSong?.let { current ->
                val progress = if (playbackState.durationMs > 0L) {
                    playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()
                } else 0f
                MiniPlayerBar(
                    song = current,
                    isPlaying = if (castState.isCasting) castState.isPlayingOnTv else playbackState.isPlaying,
                    isBuffering = !castState.isCasting && playbackState.isBuffering,
                    progress = progress,
                    isCasting = castState.isCasting,
                    castDeviceName = castState.connectedDevice?.name,
                    onClick = vm::openNowPlaying,
                    onPlayPause = {
                        if (castState.isCasting) vm.cast.toggleTvPlayPause()
                        else vm.playback.togglePlayPause()
                    },
                    onNext = vm.playback::skipNext
                )
                Spacer(Modifier.height(4.dp))
            }

            FloatingBottomNavBar(
                activeTab = ui.activeTab,
                onSelectTab = vm::selectTab,
                hasTuckedResults = ui.tgMatchPickerTrack != null && !ui.tgMatchPickerExpanded,
                isLoadingTuckedResults = ui.tgMatchPickerLoading,
                onExpandResults = vm::expandTgMatchPicker
            )
        }

        // Slide-up 5-second AI Scan Undo Banner (bottom → top, works above MiniPlayer/NowPlaying!)
        AiUndoFloatingBanner(
            banner = ui.aiUndoBanner,
            onUndo = vm::undoAiChanges,
            onDismiss = vm::dismissAiUndoBanner,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (ui.showNowPlaying) 24.dp else if (miniPlayerVisible) 156.dp else 94.dp)
        )

        // Step 2: Persistent Apple Music Frosted Glass Results Drawer (tucks down to bottom dash handle!)
        ui.tgMatchPickerTrack?.let { targetTrack ->
            val savedBots = buildList<String> {
                ui.telegramChannelConfig.downloadBots.forEach { b ->
                    val clean = b.trim().removePrefix("@")
                    if (clean.isNotBlank() &&
                        !com.applemusicoffline.app.data.TelegramChannelStore.isLegacyDefaultBot(clean) &&
                        none { it.equals(clean, ignoreCase = true) }
                    ) add(clean)
                }
                val activeCfgBot = ui.telegramChannelConfig.cleanDownloadBot
                if (activeCfgBot.isNotBlank() &&
                    !com.applemusicoffline.app.data.TelegramChannelStore.isLegacyDefaultBot(activeCfgBot) &&
                    none { it.equals(activeCfgBot, ignoreCase = true) }
                ) add(0, activeCfgBot)
            }
            val currentBot = ui.tgMatchPickerBot.ifBlank {
                ui.telegramChannelConfig.cleanDownloadBot
                    .ifBlank { savedBots.firstOrNull().orEmpty() }
            }
            com.applemusicoffline.app.ui.components.TelegramBotResultsDrawer(
                appleTrack = targetTrack,
                sentQuery = ui.tgMatchPickerQuery,
                availableBots = savedBots,
                activeBot = currentBot,
                onSelectBot = vm::switchTgResultBot,
                candidates = ui.tgMatchPickerCandidates,
                isLoading = ui.tgMatchPickerLoading,
                statusText = ui.tgMatchPickerStatus,
                activeQualityMode = ui.realAudioQualityMode,
                expanded = ui.tgMatchPickerExpanded,
                activeCandidateId = ui.activeTdlibCandidateId,
                resolvingCandidateId = ui.activeTdlibResolvingId,
                isPlaybackPlaying = playbackState.isPlaying,
                isPlaybackBuffering = playbackState.isBuffering,
                onQualityModeChange = vm::setRealAudioQualityMode,
                onPlayCandidate = { cand ->
                    vm.playTelegramBotCandidate(cand, ui.tgMatchPickerQuery, targetTrack)
                },
                onDownloadCandidate = { cand ->
                    vm.openDownloadChoice(cand, ui.tgMatchPickerQuery)
                },
                onRefresh = vm::refreshTgResults,
                onMinimize = vm::minimizeTgMatchPicker,
                onCloseClear = vm::closeTgMatchPicker
            )
        }

        // Full-Screen Now Playing / Queue / Lyrics Modal Overlay
        AnimatedVisibility(
            visible = ui.showNowPlaying && playbackState.currentSong != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            // Registered AFTER GlobalSearchScreen & TelegramBotResultsDrawer so system Back
            // ALWAYS shrinks Now Playing FIRST on the very first press!
            BackHandler(enabled = true) { vm.closeNowPlaying() }
            NowPlayingScreen(
                state = playbackState,
                castState = castState,
                lyrics = ui.currentLyrics,
                isLoadingLyrics = ui.isLoadingLyrics,
                isDownloadingLyrics = ui.isDownloadingLyrics,
                onDismiss = vm::closeNowPlaying,
                onTogglePlayPause = {
                    if (castState.isCasting) vm.cast.toggleTvPlayPause()
                    else vm.playback.togglePlayPause()
                },
                onSeek = { pos ->
                    if (castState.isCasting) vm.cast.seekOnTv(pos)
                    else vm.playback.seekTo(pos)
                },
                onNext = vm.playback::skipNext,
                onPrevious = vm.playback::skipPrevious,
                onToggleShuffle = vm.playback::toggleShuffle,
                onCycleRepeat = vm.playback::cycleRepeatMode,
                onToggleAutoplay = vm.playback::toggleAutoplay,
                onToggleFavourite = vm::toggleFavourite,
                onOpenMore = vm::openSongActions,
                onDownloadStreamSong = vm::downloadCloudSong,
                onOpenCredits = vm::openCredits,
                onOpenCast = vm::openCastSheet,
                onDownloadLyrics = vm::searchOnlineLyrics,
                onShareLyrics = vm::shareLyrics,
                onJumpQueue = vm.playback::jumpToQueueEntry,
                onJumpHistory = vm.playback::jumpToHistoryEntry,
                onMoveQueue = vm.playback::moveQueueItem,
                onRemoveQueue = vm.playback::removeFromQueue,
                onClearHistory = vm.playback::clearHistory
            )
        }
        // Full-Screen Song Details (double-tap any detail to copy!)
        val detailsCredits = ui.creditsDialogData
        val detailsSong = ui.creditsSong
        AnimatedVisibility(
            visible = detailsCredits != null && detailsSong != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            if (detailsCredits != null && detailsSong != null) {
                SongFullDetailsScreen(
                    song = detailsSong,
                    credits = detailsCredits,
                    override = ui.creditsOverride,
                    onEditMetadata = {
                        vm.dismissCreditsDialog()
                        vm.openEditMetadata(detailsSong)
                    },
                    onDismiss = vm::dismissCreditsDialog
                )
            }
        }
        // AI Approval Preview Dialog (user MUST approve before metadata or audio file is modified!)
        val pendingApproval = ui.activeApprovalDialog
        if (pendingApproval != null) {
            com.applemusicoffline.app.ui.components.AiApprovalPreviewDialog(
                approval = pendingApproval,
                onApprove = { vm.approvePendingAi(pendingApproval) },
                onDiscard = { vm.discardPendingAi(pendingApproval) },
                onDismiss = vm::dismissApprovalDialog
            )
        }
        // Full-Screen AI Change Details (clean before/after + metadata + feedback re-run!)
        val aiDetail = ui.selectedAiHistoryDetail
        AnimatedVisibility(
            visible = aiDetail != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            if (aiDetail != null) {
                com.applemusicoffline.app.ui.components.AiHistoryDetailFullScreen(
                    entry = aiDetail,
                    song = songs.firstOrNull { it.id == aiDetail.songId },
                    onRestorePrevious = { vm.restoreFromHistory(aiDetail) },
                    onRerunDeepAi = { note -> vm.rerunDeepAiFromDetail(aiDetail, note) },
                    onRerunMetadataAi = { note -> vm.rerunMetadataAiFromDetail(aiDetail, note) },
                    onDismiss = vm::closeAiHistoryDetail
                )
            }
        }
        // Full-Screen Settings (Profile + Download Bot + Private Telegram Streaming Channel)
        AnimatedVisibility(
            visible = ui.showSettingsScreen,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            SettingsScreen(
                channelConfig = ui.telegramChannelConfig,
                oneDriveConfig = ui.oneDriveConfig,
                oneDriveAccounts = ui.oneDriveAccounts,
                oneDriveDevicePrompt = ui.oneDriveDevicePrompt,
                isOneDriveBusy = ui.isOneDriveBusy,
                lastOneDriveMessage = ui.lastOneDriveMessage,
                localSongsCount = songs.count { !it.isCloudStream },
                cloudSongsCount = songs.count { it.isCloudStream && it.cloudProvider != "onedrive" },
                oneDriveSongsCount = songs.count { it.isCloudStream && it.cloudProvider == "onedrive" },
                isSyncingTelegram = ui.isSyncingTelegram,
                lastSyncMessage = ui.lastTelegramSyncMessage,
                skippedTooLargeDetails = ui.lastTelegramSkippedDetails,
                hasGeminiKey = ui.geminiApiKey.isNotBlank(),
                geminiApiKey = ui.geminiApiKey,
                onSaveGeminiApiKey = vm::saveGeminiApiKey,
                onSaveConfig = vm::saveTelegramChannelConfig,
                onSyncChannel = vm::syncTelegramChannel,
                onOpenTelegramSongs = {
                    vm.closeSettingsScreen()
                    vm.navigateTo(AppDestination.TelegramStreamDetail)
                },
                onClearChannelCache = vm::clearTelegramChannelCache,
                onSaveOneDriveApp = vm::saveOneDriveAppSettings,
                onSaveOneDriveAccount = vm::saveOneDriveAccount,
                onStartOneDriveSignIn = vm::startOneDriveSignIn,
                onCancelOneDriveSignIn = vm::cancelOneDriveSignIn,
            onCheckOneDriveSignInNow = { vm.checkOneDriveTokenNow(silentIfPending = false) },
                onOpenUrl = vm::openBrowserUrl,
                onSyncOneDrive = vm::syncOneDriveLibrary,
                onSyncOneDriveAccount = vm::syncOneDriveAccount,
                onOpenOneDriveSongs = {
                    vm.closeSettingsScreen()
                    vm.navigateTo(AppDestination.OneDriveStreamDetail)
                },
                onSignOutOneDrive = vm::signOutOneDrive,
                onSignOutOneDriveAccount = vm::signOutOneDriveAccount,
                onRemoveOneDriveAccount = vm::removeOneDriveAccount,
                onClearOneDriveCache = vm::clearOneDriveCache,
                onOpenSmartScan = {
                    vm.closeSettingsScreen()
                    vm.openSmartScanSheet()
                },
                onOpenDuplicateFinder = {
                    vm.closeSettingsScreen()
                    vm.navigateTo(AppDestination.DuplicateSongsDetail)
                },
                firebaseConfig = ui.firebaseConfig,
                isSyncingFirebase = ui.isSyncingFirebase,
                lastFirebaseMessage = ui.lastFirebaseMessage,
                onSaveFirebaseConfig = vm::saveFirebaseConfig,
                onSyncFirebase = vm::syncFirebaseCatalog,
                onPushToFirebase = vm::pushAllTelegramSongsToFirebase,
                onCopyFirebaseShareHash = vm::copyFirebaseShareHash,
                onExportFirebaseShareFile = vm::exportFirebaseShareFile,
                onImportFirebaseShareCode = vm::importFirebaseShareCode,
                onImportFirebaseShareFile = { firebaseSharePicker.launch(arrayOf("*/*")) },
                onExportAllBackupFile = vm::exportAllSettingsBackupFile,
                onCopyAllBackupCode = vm::copyAllSettingsBackupCode,
                onImportAllBackupText = vm::importAllSettingsBackupText,
                onImportAllBackupFile = { settingsBackupPicker.launch(arrayOf("*/*")) },
                telegramRealAudioMode = ui.telegramRealAudioMode,
                onToggleRealAudioMode = vm::setTelegramRealAudioMode,
                realAudioQualityMode = ui.realAudioQualityMode,
                onChangeRealAudioQualityMode = vm::setRealAudioQualityMode,
                tdlibCreds = ui.tdlibCreds,
                tdlibAuthState = tdlibAuthState,
                onSaveTdlibCreds = vm::saveTdlibCredentialsAndConnect,
                onSubmitTdlibPhone = { phone, cb -> vm.submitTdlibPhone(phone, cb) },
                onSubmitTdlibCode = { code, cb -> vm.submitTdlibCode(code, cb) },
                onSubmitTdlibPassword = { pw, cb -> vm.submitTdlibPassword(pw, cb) },
                onLogoutTdlib = vm::logoutTdlib,
                downloadQueueCount = downloadQueueSnapshot.items.count {
                    it.status == "WAITING" || it.status == "DOWNLOADING" || it.status == "PAUSED"
                },
                onOpenDownloadQueue = vm::openDownloadQueueSheet,
                isSyncingAll = ui.isSyncingAll,
                onSyncAll = vm::syncAllCloudServices,
                onProfileUpdated = { vm.syncMyUserProfileToFirebase(forceReactivate = false) },
                allowCloudWrite = ui.cloudWriteAllowed,
                managedUsers = ui.managedUsers,
                isLoadingManagedUsers = ui.isLoadingManagedUsers,
                onRefreshManagedUsers = vm::refreshManagedUsers,
                onRevokeManagedUser = vm::revokeManagedUser,
                onDismiss = vm::closeSettingsScreen
            )
        }
    }

    // Step 1: Checkbox Query Builder (Song Name checked by default, Year, Director, Artist, Movie)
    ui.tgQueryBuilderTrack?.let { qTrack ->
        val activeBot = ui.telegramChannelConfig.cleanDownloadBot
            .ifBlank { ui.telegramConfig.cleanUsername }
            .ifBlank { ui.telegramChannelConfig.cleanStreamBot }
        com.applemusicoffline.app.ui.components.TelegramRealAudioQuerySheet(
            track = qTrack,
            botUsername = activeBot,
            geminiApiKey = ui.geminiApiKey,
            selectedGeminiModel = ui.selectedGeminiModel,
            onSearch = { builtQuery -> vm.submitTgQueryToBot(qTrack, builtQuery) },
            onOpenTelegramChat = { builtQuery ->
                vm.closeTgQueryBuilder()
                val ok = com.applemusicoffline.app.data.GlobalMusicClient.openTelegramBotChat(
                    context = context,
                    botUsername = activeBot,
                    message = builtQuery
                )
                vm.showToast(
                    if (ok) "Copied & opening @$activeBot"
                    else "Copied query! Open Telegram manually."
                )
            },
            onDismiss = vm::closeTgQueryBuilder
        )
    }

    // 2-Option Download Choice: Apple Music frosted glass bottom action sheet
    ui.downloadChoiceCandidate?.let { (cand, candQuery) ->
        val artUrl = ui.tgMatchPickerTrack?.artworkUrl
            ?: playbackState.currentSong?.albumArtUri?.takeIf { it != android.net.Uri.EMPTY }?.toString()
        com.applemusicoffline.app.ui.components.TelegramDownloadOptionsSheet(
            candidate = cand,
            artworkUrl = artUrl,
            allowCloudWrite = ui.cloudWriteAllowed,
            onDownloadLocal = { vm.selectTelegramBotCandidate(cand, candQuery) },
            onTransferToChannel = { vm.transferCandidateToTelegramChannel(cand, candQuery) },
            onDismiss = vm::closeDownloadChoice
        )
    }

    // ---- Modal Sheets & Dialogs ----
    if (ui.showDownloadQueueSheet) {
        com.applemusicoffline.app.ui.components.DownloadQueueBottomSheet(
            snapshot = downloadQueueSnapshot,
            uploadQueue = ui.cloudUploadQueue,
            initialTab = if (ui.cloudUploadQueue.any { it.status == "UPLOADING" || it.status == "PAUSED" || it.status == "FAILED" } &&
                downloadQueueSnapshot.items.none { it.status == "DOWNLOADING" || it.status == "WAITING" }
            ) 1 else 0,
            onPause = vm::pauseQueuedDownload,
            onResume = vm::resumeQueuedDownload,
            onCancel = vm::cancelQueuedDownload,
            onRetry = vm::retryQueuedDownload,
            onRemove = vm::removeQueuedDownload,
            onPlayCompleted = vm::playCompletedQueuedDownload,
            onClearCompleted = vm::clearCompletedDownloads,
            onOpenUpload = vm::openUploadQueueSong,
            onPauseUpload = vm::pauseCloudUpload,
            onResumeUpload = vm::resumeCloudUpload,
            onCancelUpload = vm::cancelCloudUpload,
            onRetryUpload = vm::retryCloudUpload,
            onRemoveUpload = vm::removeCloudUploadItem,
            onClearCompletedUploads = vm::clearCompletedCloudUploads,
            onDismiss = vm::closeDownloadQueueSheet
        )
    }

    ui.actionSheetSong?.let { song ->
        SongActionsBottomSheet(
            song = song,
            sleepTimer = playbackState.sleepTimer,
            sleepTimerRemainingSec = playbackState.sleepTimerRemainingSec,
            isAiChecking = ui.isAiCheckingSongId == song.id,
            onDismiss = vm::closeSongActions,
            onAiCheck = { vm.openAiCheckModeChooser(song) },
            onManualCheck = { vm.openManualCheck(song) },
            onEditMetadata = { vm.openEditMetadata(song) },
            onGoToAlbum = { vm.goToAlbumForSong(song) },
            onDownloadCloudSong = { vm.downloadCloudSong(song) },
            onUploadToCloud = { vm.openUploadToCloud(song) },
            allowCloudWrite = ui.cloudWriteAllowed,
            onPin = { vm.togglePinSong(song); vm.closeSongActions() },
            onAddToPlaylist = { vm.openAddToPlaylist(song) },
            onPlayNext = { vm.playback.playNext(song); vm.showToast("Will play next"); vm.closeSongActions() },
            onPlayLast = { vm.playback.playLast(song); vm.showToast("Added to end of queue"); vm.closeSongActions() },
            onShareSong = { vm.shareSong(song); vm.closeSongActions() },
            onShareLyrics = { vm.shareLyrics(song); vm.closeSongActions() },
            onViewCredits = { vm.openCredits(song) },
            onCreateLocalMix = { vm.createLocalMixFrom(song) },
            onOpenSleepTimer = { vm.closeSongActions(); vm.openSleepTimerSheet() },
            onToggleFavourite = { vm.toggleFavourite(song); vm.closeSongActions() },
            onToggleSuggestLess = { vm.toggleSuggestLess(song); vm.closeSongActions() },
            canDeleteCloud = vm.isCloudOwner(),
            onDeleteDevice = { vm.requestDeleteSong(song) }
        )
    }

    if (ui.showCastSheet) {
        CastToTvBottomSheet(
            castState = castState,
            currentSong = playbackState.currentSong,
            onDismiss = vm::closeCastSheet,
            onRescan = vm.cast::scanForDevices,
            onSelectDevice = { dev -> vm.cast.connectAndCast(dev, playbackState.currentSong) },
            onToggleTvPlayPause = vm.cast::toggleTvPlayPause,
            onVolumeChange = vm.cast::setTvVolume,
            onDisconnect = vm.cast::disconnect,
            onOpenSystemSettings = vm.cast::openSystemCastSettings
        )
    }

    if (ui.showSmartScanSheet) {
        SmartScanBottomSheet(
            songs = songs,
            geminiApiKey = ui.geminiApiKey,
            selectedGeminiModel = ui.selectedGeminiModel,
            availableGeminiModels = ui.availableGeminiModels,
            isRefreshingModels = ui.isRefreshingGeminiModels,
            progress = ui.smartScanProgress,
            results = ui.smartScanResults,
            aiQueueJobs = ui.aiQueueJobs,
            aiChangeHistory = ui.aiChangeHistory,
            onClearFinishedQueue = vm::clearFinishedAiQueueJobs,
            onCancelQueueJob = vm::cancelAiQueueJob,
            onRetryQueueJob = vm::retryAiQueueJob,
            onRetryHistoryEntry = vm::retryAiFromHistory,
            onOpenQueueJobDetail = vm::openAiQueueJobDetail,
            onOpenHistoryDetail = vm::openAiHistoryDetail,
            onClearAiHistory = vm::clearAiChangeHistory,
            undoBanner = ui.aiUndoBanner,
            onUndoAi = vm::undoAiChanges,
            onDismissUndo = vm::dismissAiUndoBanner,
            onSaveApiKey = vm::saveGeminiApiKey,
            onSelectModel = vm::selectGeminiModel,
            onRefreshModels = vm::refreshLiveGeminiModels,
            onStartScan = { target, rmMovie, replaceArt, useGemini ->
                vm.startSmartScan(target, rmMovie, replaceArt, useGemini)
            },
            onCancelScan = vm::cancelSmartScan,
            onRevertAll = vm::revertAllSmartScanOverrides,
            onDismiss = vm::closeSmartScanSheet
        )
    }

    if (ui.showSleepTimerSheet) {
        SleepTimerSheet(
            active = playbackState.sleepTimer,
            remainingSec = playbackState.sleepTimerRemainingSec,
            onSelect = vm::setSleepTimer,
            onDismiss = vm::closeSleepTimerSheet
        )
    }

    ui.addToPlaylistSong?.let { song ->
        AddToPlaylistSheet(
            song = song,
            playlists = playlists,
            onSelectPlaylist = { pl -> vm.addSongToPlaylist(pl, song) },
            onCreateNew = {
                vm.closeAddToPlaylist()
                vm.openCreatePlaylistDialog()
            },
            onDismiss = vm::closeAddToPlaylist
        )
    }

    if (ui.showCreatePlaylistDialog) {
        CreateOrRenamePlaylistDialog(
            onConfirm = { name, desc -> vm.createPlaylist(name, desc) },
            onDismiss = vm::closeCreatePlaylistDialog
        )
    }

    ui.renamePlaylistTarget?.let { target ->
        CreateOrRenamePlaylistDialog(
            initialName = target.name,
            initialDescription = target.description,
            title = "Edit Playlist",
            confirmLabel = "Save",
            onConfirm = { name, desc ->
                vm.repository.renamePlaylist(target.id, name, desc)
                vm.closeRenamePlaylist()
                vm.showToast("Playlist updated")
            },
            onDismiss = vm::closeRenamePlaylist
        )
    }

    // Full-screen SongFullDetailsScreen now replaces the old cramped credits AlertDialog!

    ui.aiCheckModeTargetSong?.let { targetSong ->
        AiCheckModeChooserDialog(
            song = targetSong,
            hasGeminiKey = ui.geminiApiKey.isNotBlank(),
            onMetadataOnly = { title, movie, extra ->
                vm.runSingleSongAiCheck(
                    song = targetSong,
                    forceAudioAnalysis = false,
                    overrideTitle = title,
                    overrideMovie = movie,
                    overrideArtistOrLang = extra
                )
            },
            onAnalyzeAudio = { title, movie, extra ->
                vm.openDeepAiTrimmer(
                    song = targetSong,
                    overrideTitle = title,
                    overrideMovie = movie,
                    overrideArtistOrLang = extra
                )
            },
            onDismiss = vm::closeAiCheckModeChooser
        )
    }

    ui.manualCheckTargetSong?.let { mcSong ->
        ManualCheckSheet(
            song = mcSong,
            onApplyLanguageOnly = { lang -> vm.applyLanguageOnlyOverride(mcSong, lang) },
            onSelectSite = { site -> vm.openClipTrimmer(mcSong, site) },
            onDismiss = vm::closeManualCheck
        )
    }

    val trimSong = ui.trimmerTargetSong
    val trimSite = ui.trimmerSite
    if (trimSong != null && trimSite != null) {
        val hintSummary = listOf(
            ui.trimmerOverrideTitle,
            ui.trimmerOverrideMovie,
            ui.trimmerOverrideArtistOrLang
        ).filter { it.isNotBlank() }.joinToString(" · ")
        AudioClipTrimmerSheet(
            song = trimSong,
            site = trimSite,
            exportedClip = ui.exportedClip,
            isExporting = ui.isExportingClip,
            isIdentifyingClip = ui.isIdentifyingClip,
            isParsingPasted = ui.isParsingPastedResult,
            acrCloudConfig = ui.acrCloudConfig,
            hasGeminiKey = ui.geminiApiKey.isNotBlank(),
            selectedGeminiModel = ui.selectedGeminiModel,
            availableGeminiModels = ui.availableGeminiModels,
            onSelectGeminiModel = vm::selectGeminiModel,
            deepAiHintsSummary = hintSummary,
            initialLanguageHint = ui.trimmerInitialLanguageHint,
            initialStartMs = ui.trimmerInitialStartMs,
            errorBanner = ui.trimmerErrorBanner,
            onPauseMainPlayer = { vm.playback.pauseLocalPlayback() },
            onSaveAcrConfig = { h, k, s -> vm.saveAcrCloudConfig(h, k, s) },
            onExportClipOnly = { s, e -> vm.exportClipOnly(s, e) },
            onIdentifyWithAcr = { s, e, lang -> vm.identifyClipWithAcrCloud(s, e, lang) },
            onIdentifyWithGemini = { s, e, lang -> vm.identifyClipWithGemini(s, e, lang) },
            onExportAndOpenSite = { s, e -> vm.exportClipAndOpenSite(s, e) },
            onShareClip = { clip -> vm.shareExportedClip(clip) },
            onOpenSiteAgain = { vm.openBrowserUrl(trimSite.url) },
            onParseAndSavePastedText = { pasted, lang -> vm.parseAndSaveManualClipResult(pasted, lang) },
            onDismiss = vm::closeClipTrimmer
        )
    }

    ui.editMetadataSong?.let { editSong ->
        EditMetadataBottomSheet(
            song = editSong,
            existingOverride = ui.editMetadataExistingOverride,
            pendingCustomArtPath = ui.editMetadataCustomArtPath,
            onPickFromGallery = launchCoverPicker,
            onOpenWikiImageSearch = { q -> vm.openCoverSearch(q) },
            onOpenGoogleImages = { q -> vm.openGoogleImagesFor(q) },
            onApplyImageUrl = { url -> vm.applyCoverFromUrl(url) },
            onSave = { t, a, aa, alb, comp, dir, gen, yr ->
                vm.saveManualMetadata(editSong, t, a, aa, alb, comp, dir, gen, yr)
            },
            onDismiss = vm::closeEditMetadata
        )
    }

    if (ui.showCoverSearchSheet) {
        WikiCoverPickerSheet(
            initialQuery = ui.editMetadataSong?.album?.ifBlank { ui.editMetadataSong?.title.orEmpty() }.orEmpty(),
            results = ui.coverSearchResults,
            isLoading = ui.isSearchingCovers,
            onSearch = { q -> vm.searchCoversOnline(q) },
            onSelectImageUrl = { url -> vm.applyCoverFromUrl(url) },
            onOpenGoogleImages = { q -> vm.openGoogleImagesFor(q) },
            onDismiss = vm::closeCoverSearch
        )
    }

    ui.aiCheckResultDialog?.let { res ->
        AiCheckResultDialog(
            result = res,
            onMoveToLanguageFolder = res.detectedLanguage?.let { lang ->
                { vm.moveSongToDetectedLanguageFolder(res.songId, lang) }
            },
            onDismiss = vm::dismissAiCheckResult
        )
    }

    ui.importResultDialog?.let { res ->
        PlaylistImportResultDialog(result = res, onDismiss = vm::dismissImportResult)
    }

    ui.uploadTargetSong?.let { upSong ->
        UploadToCloudDialog(
            song = upSong,
            inTelegram = ui.uploadInTelegram,
            telegramUpgradeNote = ui.uploadTelegramUpgradeNote,
            inOneDrive = ui.uploadInOneDrive,
            oneDriveAccounts = ui.oneDriveAccounts,
            isCheckingOneDrive = ui.isCheckingOneDrive,
            isUploading = ui.isUploadingToCloud,
            onUploadTelegram = { vm.uploadSongToTelegramCloud(upSong) },
            onUploadOneDrive = { accId -> vm.uploadSongToOneDriveCloud(upSong, accId) },
            onDismiss = vm::closeUploadToCloud
        )
    }

    val lyricCands = ui.onlineLyricCandidates
    val lyricTarget = ui.onlineLyricsTargetSong
    if (lyricCands != null && lyricTarget != null) {
        OnlineLyricsPickerSheet(
            song = lyricTarget,
            candidates = lyricCands,
            onSelect = { cand, transliterate -> vm.saveOnlineLyricCandidate(cand, transliterate) },
            onDismiss = vm::dismissOnlineLyricsPicker
        )
    }

    ui.pendingDeleteSong?.let { delSong: Song ->
        AlertDialog(
            onDismissRequest = vm::clearPendingDelete,
            containerColor = AppleCard,
            title = {
                Text(
                    when {
                        delSong.cloudProvider == "onedrive" -> "Delete OneDrive Song?"
                        delSong.isCloudStream -> "Delete from Telegram & Firebase?"
                        else -> "Delete from Device?"
                    },
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    when {
                        delSong.cloudProvider == "onedrive" ->
                            "Delete \"${delSong.title}\" directly from your OneDrive (moves to Recycle Bin), or only remove it from this app's list?"
                        delSong.isCloudStream -> {
                            val mb = if (delSong.sizeBytes > 0L) "%.1f MB".format(delSong.sizeBytes / (1024.0 * 1024.0)) else "Unknown size"
                            val idHint = delSong.telegramFileId?.takeLast(8)?.let { "…$it" } ?: delSong.id.toString()
                            "Permanently delete only this exact copy of \"${delSong.title}\" ($mb · ID $idHint) from your Telegram list and Firebase? Other copies with the same name will not be affected."
                        }
                        else ->
                            "Permanently delete \"${delSong.title}\" from your phone storage?"
                    },
                    color = AppleTextSecondary
                )
            },
            confirmButton = {
                if (delSong.cloudProvider == "onedrive") {
                    TextButton(onClick = {
                        vm.deleteSongFromOneDriveCloud(delSong)
                        vm.clearPendingDelete()
                    }) {
                        Text("Delete from OneDrive", color = AppleRed, fontWeight = FontWeight.Bold)
                    }
                } else {
                    TextButton(onClick = {
                        if (delSong.isCloudStream) {
                            vm.removeCloudCachedSong(delSong)
                            vm.clearPendingDelete()
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            runCatching {
                                val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(delSong.uri))
                                deleteRequestLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                            }.onFailure {
                                vm.showToast("Could not open delete dialog")
                                vm.clearPendingDelete()
                            }
                        } else {
                            val rows = runCatching { context.contentResolver.delete(delSong.uri, null, null) }.getOrDefault(0)
                            if (rows > 0) vm.onLocalSongDeleted(delSong)
                            else vm.showToast("Delete blocked by storage permission")
                            vm.clearPendingDelete()
                        }
                    }) {
                        Text(
                            if (delSong.isCloudStream) "Delete Permanently" else "Delete",
                            color = AppleRed,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            dismissButton = {
                Row {
                    if (delSong.cloudProvider == "onedrive") {
                        TextButton(onClick = {
                            vm.removeCloudCachedSong(delSong)
                            vm.clearPendingDelete()
                        }) {
                            Text("App Only", color = Color(0xFF5AC8FA), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    TextButton(onClick = vm::clearPendingDelete) { Text("Cancel", color = AppleTextSecondary) }
                }
            }
        )
    }

    // Top Notification-Style Pop-Up Banner for long messages & errors (never clipped inside small bottom Toast!)
    val activeBanner = ui.notificationBanner
    if (activeBanner != null) {
        LaunchedEffect(activeBanner.token) {
            kotlinx.coroutines.delay(if (activeBanner.isError) 5200L else 4200L)
            if (ui.notificationBanner?.token == activeBanner.token) {
                vm.dismissNotificationBanner()
            }
        }
        androidx.compose.ui.window.Popup(
            alignment = Alignment.TopCenter,
            properties = androidx.compose.ui.window.PopupProperties(
                focusable = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                clippingEnabled = false
            )
        ) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xF01C1C20))
                    .clickable { vm.dismissNotificationBanner() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (activeBanner.isError) AppleRed.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (activeBanner.isError) "!" else "i",
                        color = if (activeBanner.isError) AppleRed else Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    activeBanner.message,
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private data class StreamTransferOption(
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: Color,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StreamDownloadChoiceSheet(
    title: String,
    subtitle: String,
    options: List<StreamTransferOption>,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        scrimColor = Color.Black.copy(alpha = 0.76f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xFF1A1A1D),
                        0.3f to Color(0xFF111113),
                        1.0f to Color(0xFF0B0B0D)
                    )
                )
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }
                Text(
                    title,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                )
                Text(subtitle, color = Color(0xFF8E8E93), fontSize = 12.5.sp)
            }
            HorizontalDivider(thickness = 0.5.dp, color = Color(0xFF2C2C2E))
            options.forEachIndexed { idx, opt ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = opt.enabled) {
                            onDismiss()
                            opt.onClick()
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(opt.tint.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            opt.icon,
                            contentDescription = null,
                            tint = opt.tint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            opt.title,
                            color = if (opt.enabled) Color.White else Color(0xFF8E8E93),
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            opt.subtitle,
                            color = Color(0xFF8E8E93),
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
                if (idx < options.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = Color(0xFF2C2C2E),
                        modifier = Modifier.padding(start = 72.dp, end = 20.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun StreamsHubScreen(
    telegramSongs: List<Song>,
    oneDriveSongs: List<Song>,
    isSyncingAll: Boolean = false,
    isDownloadingAll: Boolean = false,
    currentSongId: Long?,
    isPlaying: Boolean = false,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onRefreshAll: () -> Unit = {},
    onOpenDownloadChooser: (String) -> Unit = {},
    onOpenSettings: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onSongMore: (Song) -> Unit
) {
    var filter by remember { mutableStateOf("ALL") } // ALL, ONEDRIVE, TELEGRAM
    var isSearchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val imeOpen = androidx.compose.foundation.layout.WindowInsets.ime
        .getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && isSearchOpen) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    val baseSongs = when (filter) {
        "ONEDRIVE" -> oneDriveSongs
        "TELEGRAM" -> telegramSongs
        else -> oneDriveSongs + telegramSongs
    }
    val shownSongs = remember(baseSongs, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) baseSongs
        else baseSongs.filter { s ->
            s.title.contains(q, ignoreCase = true) ||
                s.artist.contains(q, ignoreCase = true) ||
                s.albumArtist.contains(q, ignoreCase = true) ||
                s.album.contains(q, ignoreCase = true) ||
                s.genre.contains(q, ignoreCase = true) ||
                (s.year > 0 && s.year.toString().contains(q))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Crisp single-line header: Back | Streams | Download | Sync (Firebase+Telegram) | Manage
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = AppleRed)
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    "Streams",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (baseSongs.isNotEmpty()) {
                    IconButton(
                        onClick = { onOpenDownloadChooser(filter) },
                        enabled = !isDownloadingAll,
                        modifier = Modifier.size(40.dp)
                    ) {
                        if (isDownloadingAll) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                Icons.Rounded.ArrowDownward,
                                contentDescription = "Download or transfer songs",
                                tint = Color.White
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onRefreshAll,
                    enabled = !isSyncingAll,
                    modifier = Modifier.size(40.dp)
                ) {
                    if (isSyncingAll) {
                        CircularProgressIndicator(
                            color = Color(0xFF5AC8FA),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Sync Firebase & Telegram",
                            tint = Color(0xFF5AC8FA)
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1A3242))
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Manage",
                        color = Color(0xFF5AC8FA),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Clean horizontally scrollable filter pills (no scrollbar, single-line on every screen size!)
            androidx.compose.foundation.lazy.LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(count = 3) { idx ->
                    val (key, label, activeColor) = when (idx) {
                        0 -> Triple("ALL", "All (${oneDriveSongs.size + telegramSongs.size})", AppleRed)
                        1 -> Triple("ONEDRIVE", "OneDrive (${oneDriveSongs.size})", Color(0xFF28A8EA))
                        else -> Triple("TELEGRAM", "Telegram (${telegramSongs.size})", Color(0xFF38A7E5))
                    }
                    val selected = filter == key
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selected) activeColor else AppleCard)
                            .clickable { filter = key }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            label,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (shownSongs.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (searchQuery.isNotBlank()) "No songs matching \"${searchQuery.trim()}\""
                        else "No synced songs here yet. Tap Manage to connect or sync OneDrive / Telegram.",
                        color = AppleTextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        bottom = if (isSearchOpen) 12.dp else bottomPadding.calculateBottomPadding() + 78.dp
                    )
                ) {
                    itemsIndexed(shownSongs, key = { idx, s -> "st_${s.id}_$idx" }) { idx, song ->
                        val src = if (song.cloudProvider == "onedrive") "OneDrive" else "Telegram"
                        SongRowItem(
                            song = song,
                            isCurrentSong = song.id == currentSongId,
                            isPlaying = isPlaying,
                            trailingSubtitle = "${song.artist} · $src · ${song.formattedDuration}",
                            onClick = { onPlaySongs(shownSongs, idx) },
                            onMoreClick = { onSongMore(song) }
                        )
                    }
                }
            }

            // Docked bottom Search bar when expanded: shrinks the song list above it so NO song ever hides
            // behind the search bar, status bar, mini-player, or keyboard!
            if (isSearchOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0A0A0C))
                        .then(if (imeOpen) Modifier.imePadding() else Modifier)
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = if (imeOpen) 10.dp else bottomPadding.calculateBottomPadding() + 10.dp
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(23.dp))
                            .background(Color(0xFF1C1C1E))
                            .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(23.dp))
                            .padding(start = 14.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    when (filter) {
                                        "ONEDRIVE" -> "Search OneDrive songs…"
                                        "TELEGRAM" -> "Search Telegram songs…"
                                        else -> "Search all streams…"
                                    },
                                    color = AppleTextSecondary,
                                    fontSize = 14.5.sp,
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                                cursorBrush = SolidColor(AppleRed),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    searchQuery = ""
                                } else {
                                    focusManager.clearFocus()
                                    keyboard?.hide()
                                    isSearchOpen = false
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = if (searchQuery.isNotEmpty()) "Clear search" else "Close search",
                                tint = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Sleek bottom-right floating Search button when collapsed
        if (!isSearchOpen) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = bottomPadding.calculateBottomPadding() + 14.dp)
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color(0xEB222226))
                    .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable { isSearchOpen = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = "Search streams",
                    tint = Color.White,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
    }
}

@Composable
private fun FirstTimeNameGateScreen(
    onSubmitName: (String) -> Unit
) {
    var nameDraft by remember { mutableStateOf("") }
    val valid = nameDraft.trim().length >= 2

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF161618))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.art_app_icon),
                contentDescription = "Music",
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(18.dp))
            )
            Text(
                "Welcome",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Enter your name to continue. You can update it anytime in Settings → Profile.",
                color = AppleTextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
            androidx.compose.material3.OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it },
                singleLine = true,
                label = { Text("Your Name") },
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = AppleRed,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                    focusedLabelColor = AppleRed,
                    unfocusedLabelColor = AppleTextSecondary,
                    cursorColor = AppleRed
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (valid) AppleRed else Color(0xFF2C2C32))
                    .clickable(enabled = valid) { onSubmitName(nameDraft.trim()) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Continue",
                    color = if (valid) Color.White else AppleTextSecondary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun PermissionGateScreen(onGrant: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .navigationBarsPadding()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.art_app_icon),
            contentDescription = "Music",
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = "Apple Music Offline",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Allow access to your device audio so we can automatically detect all your songs and organize them by Artists, Albums, Favourites, and Playlists.\n\n100% private & offline.",
            color = AppleTextSecondary,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            lineHeight = 22.sp
        )
        Spacer(Modifier.height(28.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(AppleRed)
                .clickable(onClick = onGrant)
                .padding(vertical = 15.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Scan Device Music", color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}
