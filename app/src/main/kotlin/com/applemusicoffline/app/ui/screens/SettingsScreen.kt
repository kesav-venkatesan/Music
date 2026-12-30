package com.applemusicoffline.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.OneDriveAccount
import com.applemusicoffline.app.data.OneDriveConfig
import com.applemusicoffline.app.data.OneDriveDeviceCodePrompt
import com.applemusicoffline.app.data.TelegramChannelConfig
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

private enum class SettingsPage { MAIN, ONEDRIVE }

private class ImportMaskController(
    val isLockedNow: Boolean,
    val wasEditedLocally: Boolean,
    val autoRevealed: Boolean,
    val transformEdit: (oldVal: String, newVal: String) -> String,
    val commitUnlockOnSave: () -> Unit
)

/**
 * Computes ONLY the newly typed/pasted characters when replacing a locked imported secret,
 * so typing 1 letter into a `••••••` imported field wipes the old secret completely!
 */
private fun extractTypedReplacement(oldVal: String, newVal: String): String {
    if (newVal.length < oldVal.length) return ""
    var prefix = 0
    while (prefix < oldVal.length && prefix < newVal.length && oldVal[prefix] == newVal[prefix]) prefix++
    var suffix = 0
    while (suffix < (oldVal.length - prefix) && suffix < (newVal.length - prefix) &&
        oldVal[oldVal.length - 1 - suffix] == newVal[newVal.length - 1 - suffix]
    ) suffix++
    return newVal.substring(prefix, newVal.length - suffix)
}

@Composable
private fun rememberImportMaskController(key: String): ImportMaskController {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var locked by remember(key) {
        mutableStateOf(key in com.applemusicoffline.app.data.AppSettingsBackupManager.loadImportedMaskedKeys(ctx))
    }
    var editedLocally by remember(key) { mutableStateOf(false) }
    return ImportMaskController(
        isLockedNow = locked,
        wasEditedLocally = editedLocally,
        autoRevealed = editedLocally,
        transformEdit = { oldVal, newVal ->
            if (locked) {
                locked = false
                editedLocally = true
                // Keep ONLY what the user actually typed — NEVER reveal the imported secret!
                extractTypedReplacement(oldVal, newVal)
            } else {
                if (newVal != oldVal) editedLocally = true
                newVal
            }
        },
        commitUnlockOnSave = {
            if (editedLocally) {
                com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(ctx, key)
            }
        }
    )
}

/**
 * Full-Screen Global Settings:
 * - Main screen: Profile card, Metadata/Gemini card, and two clean boxes at the bottom:
 *   [Telegram] and [OneDrive].
 * - Clicking Telegram opens full-screen Telegram settings.
 * - Clicking OneDrive opens full-screen OneDrive settings (100 MB+ FLAC streaming).
 */
@Composable
fun SettingsScreen(
    channelConfig: TelegramChannelConfig,
    oneDriveConfig: OneDriveConfig = OneDriveConfig(),
    oneDriveAccounts: List<OneDriveAccount> = emptyList(),
    oneDriveDevicePrompt: OneDriveDeviceCodePrompt? = null,
    isOneDriveBusy: Boolean = false,
    lastOneDriveMessage: String? = null,
    localSongsCount: Int,
    cloudSongsCount: Int,
    oneDriveSongsCount: Int = 0,
    isSyncingTelegram: Boolean,
    lastSyncMessage: String?,
    skippedTooLargeDetails: List<String> = emptyList(),
    hasGeminiKey: Boolean,
    geminiApiKey: String = "",
    onSaveGeminiApiKey: (String) -> Unit = {},
    tmdbApiKey: String = "",
    onSaveTmdbApiKey: (String) -> Unit = {},
    onSaveConfig: (TelegramChannelConfig) -> Unit,
    onSyncChannel: () -> Unit,
    onOpenTelegramSongs: () -> Unit = {},
    onClearChannelCache: () -> Unit,
    onSaveOneDriveApp: (String, String, String) -> Unit = { _, _, _ -> },
    onSaveOneDriveAccount: (String?, String, String, String, String) -> OneDriveAccount = { id, l, c, t, f ->
        OneDriveAccount(id ?: "acc_1", l, c, t, f)
    },
    onStartOneDriveSignIn: (String?) -> Unit = {},
    onCancelOneDriveSignIn: () -> Unit = {},
    onCheckOneDriveSignInNow: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    onSyncOneDrive: () -> Unit = {},
    onSyncOneDriveAccount: (String) -> Unit = {},
    onOpenOneDriveSongs: () -> Unit = {},
    onSignOutOneDrive: () -> Unit = {},
    onSignOutOneDriveAccount: (String) -> Unit = {},
    onRemoveOneDriveAccount: (String) -> Unit = {},
    onClearOneDriveCache: () -> Unit = {},
    onOpenSmartScan: () -> Unit,
    onOpenDuplicateFinder: () -> Unit = {},
    firebaseConfig: com.applemusicoffline.app.data.FirebaseCatalogConfig = com.applemusicoffline.app.data.FirebaseCatalogConfig(),
    isSyncingFirebase: Boolean = false,
    lastFirebaseMessage: String? = null,
    onSaveFirebaseConfig: (com.applemusicoffline.app.data.FirebaseCatalogConfig) -> Unit = {},
    onSyncFirebase: () -> Unit = {},
    onPushToFirebase: () -> Unit = {},
    onCopyFirebaseShareHash: (String, Boolean) -> Unit = { _, _ -> },
    onExportFirebaseShareFile: (String, Boolean) -> Unit = { _, _ -> },
    onImportFirebaseShareCode: (String) -> Unit = {},
    onImportFirebaseShareFile: () -> Unit = {},
    onExportAllBackupFile: (com.applemusicoffline.app.data.SettingsBackupOptions) -> Unit = {},
    onCopyAllBackupCode: (com.applemusicoffline.app.data.SettingsBackupOptions) -> Unit = {},
    onImportAllBackupText: (String) -> Unit = {},
    onImportAllBackupFile: () -> Unit = {},
    telegramRealAudioMode: Boolean = false,
    onToggleRealAudioMode: (Boolean) -> Unit = {},
    realAudioQualityMode: com.applemusicoffline.app.data.RealAudioQualityMode = com.applemusicoffline.app.data.RealAudioQualityMode.HI_RES,
    onChangeRealAudioQualityMode: (com.applemusicoffline.app.data.RealAudioQualityMode) -> Unit = {},
    tdlibCreds: com.applemusicoffline.app.data.TdlibCredentials = com.applemusicoffline.app.data.TdlibCredentials(),
    tdlibAuthState: com.applemusicoffline.app.data.TdlibAuthState = com.applemusicoffline.app.data.TdlibAuthState.Idle,
    onSaveTdlibCreds: (String, String) -> Unit = { _, _ -> },
    onSubmitTdlibPhone: (String, (Boolean, String) -> Unit) -> Unit = { _, _ -> },
    onSubmitTdlibCode: (String, (Boolean, String) -> Unit) -> Unit = { _, _ -> },
    onSubmitTdlibPassword: (String, (Boolean, String) -> Unit) -> Unit = { _, _ -> },
    onLogoutTdlib: () -> Unit = {},
    downloadQueueCount: Int = 0,
    onOpenDownloadQueue: () -> Unit = {},
    isSyncingAll: Boolean = false,
    onSyncAll: () -> Unit = {},
    onProfileUpdated: () -> Unit = {},
    allowCloudWrite: Boolean = true,
    managedUsers: List<com.applemusicoffline.app.data.RegisteredUserEntry> = emptyList(),
    isLoadingManagedUsers: Boolean = false,
    onRefreshManagedUsers: () -> Unit = {},
    onRevokeManagedUser: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    var page by remember { mutableStateOf(SettingsPage.MAIN) }
    var showDownloadBotsSheet by remember { mutableStateOf(false) }
    var showTelegramSheet by remember { mutableStateOf(false) }
    var showFirebaseSheet by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showTdlibSheet by remember { mutableStateOf(false) }
    var showManageUsersSheet by remember { mutableStateOf(false) }
    var profileName by remember(channelConfig.profileName) { mutableStateOf(channelConfig.profileName) }

    BackHandler(enabled = page != SettingsPage.MAIN) {
        page = SettingsPage.MAIN
    }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != SettingsPage.MAIN) {
                (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut())
            }
        },
        label = "settingsPage"
    ) { activePage ->
        when (activePage) {
            SettingsPage.MAIN -> {
                SettingsMainPage(
                    profileName = profileName,
                    onProfileNameChange = { profileName = it },
                    onSaveProfile = {
                        val cleaned = profileName.trim().ifBlank { "My Music" }
                        if (cleaned != channelConfig.profileName) {
                            onSaveConfig(channelConfig.copy(profileName = cleaned))
                        }
                    },
                    localSongsCount = localSongsCount,
                    telegramSongsCount = cloudSongsCount,
                    oneDriveSongsCount = oneDriveSongsCount,
                    hasTelegramConfig = channelConfig.hasStreamConfig,
                    activeDownloadBot = channelConfig.cleanDownloadBot,
                    downloadBotCount = channelConfig.downloadBots.size,
                    oneDriveConfig = oneDriveConfig,
                    oneDriveConnectedCount = oneDriveAccounts.count { it.isSignedIn },
                    hasGeminiKey = hasGeminiKey,
                    geminiApiKey = geminiApiKey,
                    onSaveGeminiApiKey = onSaveGeminiApiKey,
                    tmdbApiKey = tmdbApiKey,
                    onSaveTmdbApiKey = onSaveTmdbApiKey,
                    onOpenSmartScan = onOpenSmartScan,
                    onOpenDuplicateFinder = onOpenDuplicateFinder,
                    onOpenDownloadBots = { showDownloadBotsSheet = true },
                    onOpenTelegram = { showTelegramSheet = true },
                    onOpenOneDrive = { page = SettingsPage.ONEDRIVE },
                    firebaseConfig = firebaseConfig,
                    onOpenFirebase = { showFirebaseSheet = true },
                    onOpenBackup = { showBackupSheet = true },
                    telegramRealAudioMode = telegramRealAudioMode,
                    onToggleRealAudioMode = onToggleRealAudioMode,
                    realAudioQualityMode = realAudioQualityMode,
                    onChangeRealAudioQualityMode = onChangeRealAudioQualityMode,
                    tdlibAuthState = tdlibAuthState,
                    onOpenTdlibAuth = { showTdlibSheet = true },
                    downloadQueueCount = downloadQueueCount,
                    onOpenDownloadQueue = onOpenDownloadQueue,
                    isSyncingAll = isSyncingAll,
                    onSyncAll = onSyncAll,
                    onProfileUpdated = onProfileUpdated,
                    showManageUsers = allowCloudWrite && firebaseConfig.canWrite && !firebaseConfig.isImportedMasked,
                    managedUsersCount = managedUsers.size,
                    onOpenManageUsers = {
                        onRefreshManagedUsers()
                        showManageUsersSheet = true
                    },
                    onDismiss = onDismiss
                )
            }
            SettingsPage.ONEDRIVE -> {
                OneDriveSettingsFullPage(
                    accounts = oneDriveAccounts,
                    oneDriveDevicePrompt = oneDriveDevicePrompt,
                    isOneDriveBusy = isOneDriveBusy,
                    lastOneDriveMessage = lastOneDriveMessage,
                    oneDriveSongsCount = oneDriveSongsCount,
                    onSaveAccount = onSaveOneDriveAccount,
                    onStartSignIn = onStartOneDriveSignIn,
                    onCancelSignIn = onCancelOneDriveSignIn,
                    onCheckSignInNow = onCheckOneDriveSignInNow,
                    onOpenUrl = onOpenUrl,
                    onSyncAll = onSyncOneDrive,
                    onSyncAccount = onSyncOneDriveAccount,
                    onOpenOneDriveSongs = onOpenOneDriveSongs,
                    onSignOutAccount = onSignOutOneDriveAccount,
                    onRemoveAccount = onRemoveOneDriveAccount,
                    onClearOneDriveCache = onClearOneDriveCache,
                    onBack = { page = SettingsPage.MAIN }
                )
            }
        }
    }

    // Bottom-to-Top Sheet for Download Bot (same style as Metadata Scanner!)
    if (showDownloadBotsSheet) {
        DownloadBotsBottomSheet(
            channelConfig = channelConfig.copy(profileName = profileName),
            onSaveConfig = onSaveConfig,
            onDismiss = { showDownloadBotsSheet = false }
        )
    }

    // Bottom-to-Top Sheet for Telegram Streaming Channel (same style as Metadata Scanner!)
    if (showTelegramSheet) {
        TelegramSettingsBottomSheet(
            channelConfig = channelConfig.copy(profileName = profileName),
            cloudSongsCount = cloudSongsCount,
            isSyncingTelegram = isSyncingTelegram,
            lastSyncMessage = lastSyncMessage,
            skippedTooLargeDetails = skippedTooLargeDetails,
            onSaveConfig = onSaveConfig,
            onSyncChannel = onSyncChannel,
            onOpenTelegramSongs = {
                showTelegramSheet = false
                onOpenTelegramSongs()
            },
            onClearChannelCache = onClearChannelCache,
            onDismiss = { showTelegramSheet = false }
        )
    }

    // Bottom-to-Top Sheet for Firebase JSON Cloud Catalog
    if (showFirebaseSheet) {
        FirebaseSettingsBottomSheet(
            config = firebaseConfig,
            telegramSongsCount = cloudSongsCount,
            isSyncing = isSyncingFirebase,
            lastMessage = lastFirebaseMessage,
            onSaveConfig = onSaveFirebaseConfig,
            onSync = onSyncFirebase,
            onPushAll = onPushToFirebase,
            onCopyShareHash = onCopyFirebaseShareHash,
            onExportShareFile = onExportFirebaseShareFile,
            onImportShareCode = onImportFirebaseShareCode,
            onImportShareFile = onImportFirebaseShareFile,
            onDismiss = { showFirebaseSheet = false }
        )
    }

    // Bottom-to-Top Sheet for Selective App Settings Backup (Export / Import)
    if (showBackupSheet) {
        SettingsBackupBottomSheet(
            botCount = channelConfig.downloadBots.size,
            oneDriveAccountCount = oneDriveAccounts.size,
            onExportFile = { options ->
                val cleaned = profileName.trim().ifBlank { "My Music" }
                if (cleaned != channelConfig.profileName) {
                    onSaveConfig(channelConfig.copy(profileName = cleaned))
                }
                onExportAllBackupFile(options)
            },
            onCopyCode = { options ->
                val cleaned = profileName.trim().ifBlank { "My Music" }
                if (cleaned != channelConfig.profileName) {
                    onSaveConfig(channelConfig.copy(profileName = cleaned))
                }
                onCopyAllBackupCode(options)
            },
            onImportFile = {
                showBackupSheet = false
                onImportAllBackupFile()
            },
            onImportText = { raw ->
                onImportAllBackupText(raw)
                showBackupSheet = false
            },
            onDismiss = { showBackupSheet = false }
        )
    }

    // Bottom-to-Top Sheet for Telegram MTProto (TDLib) Authentication
    if (showTdlibSheet) {
        TdlibAuthBottomSheet(
            creds = tdlibCreds,
            authState = tdlibAuthState,
            configuredBotUsername = channelConfig.cleanDownloadBot,
            onSaveCreds = onSaveTdlibCreds,
            onSubmitPhone = onSubmitTdlibPhone,
            onSubmitCode = onSubmitTdlibCode,
            onSubmitPassword = onSubmitTdlibPassword,
            onLogout = onLogoutTdlib,
            onOpenDownloadQueue = {
                showTdlibSheet = false
                onOpenDownloadQueue()
            },
            onDismiss = { showTdlibSheet = false }
        )
    }

    if (showManageUsersSheet) {
        ManageUsersBottomSheet(
            users = managedUsers,
            isLoading = isLoadingManagedUsers,
            onRefresh = onRefreshManagedUsers,
            onRevokeUser = onRevokeManagedUser,
            onDismiss = { showManageUsersSheet = false }
        )
    }
}

@Composable
private fun SettingsMainPage(
    profileName: String,
    onProfileNameChange: (String) -> Unit,
    onSaveProfile: () -> Unit,
    localSongsCount: Int,
    telegramSongsCount: Int,
    oneDriveSongsCount: Int,
    hasTelegramConfig: Boolean,
    activeDownloadBot: String,
    downloadBotCount: Int,
    oneDriveConfig: OneDriveConfig,
    oneDriveConnectedCount: Int,
    hasGeminiKey: Boolean,
    geminiApiKey: String,
    onSaveGeminiApiKey: (String) -> Unit,
    tmdbApiKey: String = "",
    onSaveTmdbApiKey: (String) -> Unit = {},
    onOpenSmartScan: () -> Unit,
    onOpenDuplicateFinder: () -> Unit,
    onOpenDownloadBots: () -> Unit,
    onOpenTelegram: () -> Unit,
    onOpenOneDrive: () -> Unit,
    firebaseConfig: com.applemusicoffline.app.data.FirebaseCatalogConfig = com.applemusicoffline.app.data.FirebaseCatalogConfig(),
    onOpenFirebase: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    telegramRealAudioMode: Boolean = false,
    onToggleRealAudioMode: (Boolean) -> Unit = {},
    realAudioQualityMode: com.applemusicoffline.app.data.RealAudioQualityMode = com.applemusicoffline.app.data.RealAudioQualityMode.HI_RES,
    onChangeRealAudioQualityMode: (com.applemusicoffline.app.data.RealAudioQualityMode) -> Unit = {},
    tdlibAuthState: com.applemusicoffline.app.data.TdlibAuthState = com.applemusicoffline.app.data.TdlibAuthState.Idle,
    onOpenTdlibAuth: () -> Unit = {},
    downloadQueueCount: Int = 0,
    onOpenDownloadQueue: () -> Unit = {},
    isSyncingAll: Boolean = false,
    onSyncAll: () -> Unit = {},
    onProfileUpdated: () -> Unit = {},
    showManageUsers: Boolean = false,
    managedUsersCount: Int = 0,
    onOpenManageUsers: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val tgBlue = Color(0xFF38A7E5)
    val odBlue = Color(0xFF28A8EA)
    val fbAmber = Color(0xFFFFA000)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0D))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onSaveProfile(); onDismiss() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = AppleRed)
            }
            Text("Settings", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onSyncAll, enabled = !isSyncingAll) {
                if (isSyncingAll) {
                    CircularProgressIndicator(
                        color = AppleRed,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        Icons.Rounded.Sync,
                        contentDescription = "Sync Everything",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            IconButton(onClick = { onOpenBackup() }) {
                Icon(
                    Icons.Rounded.SwapVert,
                    contentDescription = "Export or Import Settings",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. CLICKABLE APPLE-ID STYLE PROFILE CARD (opens full editor sheet on tap!)
            val profileCtx = androidx.compose.ui.platform.LocalContext.current
            var userProfile by remember {
                mutableStateOf(com.applemusicoffline.app.data.UserProfileStore.load(profileCtx))
            }
            var showProfileSheet by remember { mutableStateOf(false) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppleCard)
                    .clickable { showProfileSheet = true }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(AppleRed),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        userProfile.displayName.ifBlank { profileName }.trim().firstOrNull()?.uppercase() ?: "M",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        userProfile.displayName.ifBlank { profileName.ifBlank { "My Music" } },
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaSub = listOfNotNull(
                        userProfile.email.takeIf { it.isNotBlank() },
                        userProfile.preferredLanguage.takeIf { it != "All" },
                        userProfile.locationSummary.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    Text(
                        metaSub.ifBlank { "Name, Gmail, phone, language & location" },
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "$localSongsCount local · $oneDriveSongsCount OneDrive · $telegramSongsCount Telegram",
                        color = AppleTextSecondary.copy(alpha = 0.75f),
                        fontSize = 11.sp
                    )
                }
                Icon(Icons.Rounded.ChevronRight, "Edit Profile", tint = AppleTextSecondary, modifier = Modifier.size(22.dp))
            }

            if (showProfileSheet) {
                UserProfileBottomSheet(
                    initial = userProfile.copy(
                        displayName = userProfile.displayName.ifBlank { profileName }
                    ),
                    onSave = { updated ->
                        com.applemusicoffline.app.data.UserProfileStore.save(profileCtx, updated)
                        userProfile = updated
                        onProfileNameChange(updated.displayName)
                        val curCfg = com.applemusicoffline.app.data.TelegramChannelStore.loadConfig(profileCtx)
                        com.applemusicoffline.app.data.TelegramChannelStore.saveConfig(profileCtx, curCfg.copy(profileName = updated.displayName))
                        onProfileUpdated()
                        showProfileSheet = false
                    },
                    onDismiss = { showProfileSheet = false }
                )
            }

            // 2. METADATA & GEMINI API KEY (tucked cleanly inside Settings, NOT in the top AI Queue sheet!)
            var showGeminiKeyEditor by remember { mutableStateOf(false) }
            var keyDraft by remember(geminiApiKey) { mutableStateOf(geminiApiKey) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppleCard)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showGeminiKeyEditor = !showGeminiKeyEditor }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppleRed.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Metadata Scanner & Gemini Key", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (hasGeminiKey) "Free Gemini API key configured" else "Add a free Gemini API key",
                            color = AppleTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                }
                if (showGeminiKeyEditor) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val gemMask = rememberImportMaskController("gemini_api_key")
                        var showGeminiKey by remember { mutableStateOf(false) }
                        LaunchedEffect(gemMask.autoRevealed) { if (gemMask.autoRevealed) showGeminiKey = true }
                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = { keyDraft = gemMask.transformEdit(keyDraft, it) },
                            visualTransformation = if ((!gemMask.isLockedNow && showGeminiKey) || keyDraft.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                            label = { Text("Free Gemini API Key") },
                            placeholder = { Text("AIza... (from Google AI Studio)") },
                            singleLine = true,
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!gemMask.isLockedNow) {
                                        IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                            Icon(
                                                if (showGeminiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                "Toggle key visibility",
                                                tint = AppleTextSecondary
                                            )
                                        }
                                    }
                                    TextButton(onClick = {
                                        gemMask.commitUnlockOnSave()
                                        onSaveGeminiApiKey(keyDraft.trim())
                                        showGeminiKeyEditor = false
                                    }) {
                                        Text("Save", color = AppleRed, fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = AppleRed,
                                unfocusedBorderColor = AppleSeparator
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = {
                                showGeminiKeyEditor = false
                                onOpenSmartScan()
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Open AI Queue & History →", color = Color(0xFF5AC8FA), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // 2A-2. TMDB MOVIE & CAST API KEY (Powers Actor/Director movies, dubbed versions & composers)
            var showTmdbKeyEditor by remember { mutableStateOf(false) }
            var tmdbDraft by remember(tmdbApiKey) { mutableStateOf(tmdbApiKey) }
            val hasTmdbKey = tmdbApiKey.isNotBlank()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppleCard)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTmdbKeyEditor = !showTmdbKeyEditor }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0A84FF).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Movie, null, tint = Color(0xFF0A84FF), modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TMDB Movie & Cast API", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (hasTmdbKey) "Free TMDB key configured (original & dubbed)" else "Add free TMDB API key for full movie & dub discovery",
                            color = AppleTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                }
                if (showTmdbKeyEditor) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val tmdbMask = rememberImportMaskController("tmdb_api_key")
                        var showTmdbKey by remember { mutableStateOf(false) }
                        LaunchedEffect(tmdbMask.autoRevealed) { if (tmdbMask.autoRevealed) showTmdbKey = true }
                        OutlinedTextField(
                            value = tmdbDraft,
                            onValueChange = { tmdbDraft = tmdbMask.transformEdit(tmdbDraft, it) },
                            visualTransformation = if ((!tmdbMask.isLockedNow && showTmdbKey) || tmdbDraft.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                            label = { Text("Free TMDB API Key or Bearer Token") },
                            placeholder = { Text("32-char v3 key or v4 token (themoviedb.org)") },
                            singleLine = true,
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!tmdbMask.isLockedNow) {
                                        IconButton(onClick = { showTmdbKey = !showTmdbKey }) {
                                            Icon(
                                                if (showTmdbKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                "Toggle key visibility",
                                                tint = AppleTextSecondary
                                            )
                                        }
                                    }
                                    TextButton(onClick = {
                                        tmdbMask.commitUnlockOnSave()
                                        onSaveTmdbApiKey(tmdbDraft.trim())
                                        showTmdbKeyEditor = false
                                    }) {
                                        Text("Save", color = AppleRed, fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF0A84FF),
                                unfocusedBorderColor = AppleSeparator
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Free personal key from themoviedb.org/settings/api enables localized titles, dubbed language filter & composer detection.",
                            color = AppleTextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }

            // 2B. FIND DUPLICATE SONGS (shows same-name songs, MB size, Lossless/Lossy & delete!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppleCard)
                    .clickable(onClick = onOpenDuplicateFinder)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFF9F0A).copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = Color(0xFFFF9F0A), modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Find Duplicate Songs", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Compare quality & delete extra local copies",
                        color = AppleTextSecondary,
                        fontSize = 12.sp
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
            }

            // 2C. TELEGRAM REAL AUDIO MODE (MTProto / TDLib toggle + auth + FIFO queue!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppleCard)
                    .clickable(onClick = onOpenTdlibAuth)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Telegram Real Audio Mode", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Play full songs via Telegram bot instead of 30s demos.",
                            color = AppleTextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = telegramRealAudioMode,
                        onCheckedChange = onToggleRealAudioMode,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = tgBlue,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color(0xFFE5E5EA),
                            uncheckedTrackColor = Color(0xFF3A3A3C),
                            uncheckedBorderColor = Color(0xFF636366)
                        )
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val statusLabel = when (tdlibAuthState) {
                        is com.applemusicoffline.app.data.TdlibAuthState.Ready -> "MTProto Ready · ${tdlibAuthState.userDisplayName}"
                        is com.applemusicoffline.app.data.TdlibAuthState.Connecting -> "Connecting to Telegram MTProto…"
                        is com.applemusicoffline.app.data.TdlibAuthState.WaitPhoneNumber -> "Sign in required (Phone)"
                        is com.applemusicoffline.app.data.TdlibAuthState.WaitCode -> "Enter Telegram OTP code"
                        is com.applemusicoffline.app.data.TdlibAuthState.WaitPassword -> "Enter 2FA password"
                        is com.applemusicoffline.app.data.TdlibAuthState.Error -> tdlibAuthState.message
                        else -> "Tap to configure Telegram MTProto login"
                    }
                    Text(
                        statusLabel,
                        color = if (tdlibAuthState is com.applemusicoffline.app.data.TdlibAuthState.Ready) Color(0xFF30D158) else tgBlue,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (downloadQueueCount > 0) "Queue ($downloadQueueCount) →" else "Queue →",
                        color = Color(0xFFFFCA28),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onOpenDownloadQueue)
                    )
                }
            }

            // 2D. DOWNLOAD BOTS (same clean row card directly under Metadata Scanner!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppleCard)
                    .clickable(onClick = onOpenDownloadBots)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tgBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Forum, null, tint = tgBlue, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Download Bot", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (activeDownloadBot.isNotBlank()) "Active: @$activeDownloadBot · $downloadBotCount saved"
                        else "Tap to add bot username",
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
            }

            Spacer(Modifier.weight(1f))

            // 3. TWO CLEAN CLOUD SERVICE BOXES AT THE BOTTOM: TELEGRAM & ONEDRIVE
            Text(
                "CLOUD STREAMING",
                color = AppleTextSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // TELEGRAM BOX
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppleCard)
                        .clickable(onClick = onOpenTelegram)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(tgBlue.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Forum, null, tint = tgBlue, modifier = Modifier.size(23.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary, modifier = Modifier.size(20.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Telegram", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                telegramSongsCount > 0 -> "$telegramSongsCount synced · ≤20 MB"
                                hasTelegramConfig -> "Connected · Tap to sync"
                                else -> "Bot & Channel · Tap"
                            },
                            color = if (telegramSongsCount > 0 || hasTelegramConfig) Color(0xFF5AC8FA) else AppleTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // ONEDRIVE BOX
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppleCard)
                        .clickable(onClick = onOpenOneDrive)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(odBlue.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CloudQueue, null, tint = odBlue, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary, modifier = Modifier.size(20.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("OneDrive", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                oneDriveConnectedCount > 0 -> "$oneDriveConnectedCount ${if (oneDriveConnectedCount == 1) "account" else "accounts"} · $oneDriveSongsCount songs"
                                oneDriveSongsCount > 0 -> "$oneDriveSongsCount FLAC · 100 MB+"
                                else -> "100 MB+ FLAC · Tap"
                            },
                            color = if (oneDriveSongsCount > 0 || oneDriveConnectedCount > 0) Color(0xFF5AC8FA) else AppleTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // FIREBASE RECTANGULAR BOX (JSON Cloud Catalog for Telegram Part IDs)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(AppleCard)
                    .clickable(onClick = onOpenFirebase)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(fbAmber.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.CloudDone, null, tint = fbAmber, modifier = Modifier.size(23.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Firebase", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            firebaseConfig.canWrite -> "Owner · Read & Write · ${firebaseConfig.lastSyncCount} synced"
                            firebaseConfig.isConfigured -> "Public · Read Only · ${firebaseConfig.lastSyncCount} synced"
                            else -> "JSON Catalog & Telegram Part IDs · Tap"
                        },
                        color = if (firebaseConfig.isConfigured) fbAmber else AppleTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary, modifier = Modifier.size(20.dp))
            }

            // MANAGE USERS (STRICTLY Owner Read & Write — view & revoke API users!)
            if (showManageUsers) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppleCard)
                        .clickable(onClick = onOpenManageUsers)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFBF5AF2).copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Groups, null, tint = Color(0xFFBF5AF2), modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Manage Users", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (managedUsersCount == 0) "View & remove users using your API keys"
                            else "$managedUsersCount active ${if (managedUsersCount == 1) "user" else "users"} connected",
                            color = if (managedUsersCount > 0) Color(0xFFBF5AF2) else AppleTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary, modifier = Modifier.size(20.dp))
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageUsersBottomSheet(
    users: List<com.applemusicoffline.app.data.RegisteredUserEntry>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onRevokeUser: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedUser by remember { mutableStateOf<com.applemusicoffline.app.data.RegisteredUserEntry?>(null) }
    var confirmRevokeUser by remember { mutableStateOf<com.applemusicoffline.app.data.RegisteredUserEntry?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF141418),
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val activeDetail = selectedUser
            if (activeDetail == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Manage Users", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (users.isEmpty()) "No active users yet"
                            else "${users.size} ${if (users.size == 1) "user" else "users"} using your API",
                            color = AppleTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        if (isLoading) {
                            CircularProgressIndicator(color = AppleRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Rounded.Refresh, "Refresh users", tint = Color.White)
                        }
                    }
                }

                if (users.isEmpty() && !isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1D1D23))
                            .padding(vertical = 32.dp, horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Friends who connect using your Firebase API will appear here.",
                            color = AppleTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1D1D23))
                            .verticalScroll(rememberScrollState())
                    ) {
                        users.forEachIndexed { idx, user ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedUser = user }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    user.displayName.ifBlank { "Unnamed User" },
                                    color = Color.White,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(12.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(AppleRed.copy(alpha = 0.20f))
                                        .clickable { confirmRevokeUser = user }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "Remove",
                                        color = AppleRed,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (idx < users.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectedUser = null }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = AppleRed)
                    }
                    Text(
                        activeDetail.displayName.ifBlank { "User Details" },
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1D1D23))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    UserDetailField("Username", activeDetail.displayName.ifBlank { "—" })
                    UserDetailField("Gmail ID", activeDetail.email.ifBlank { "Not provided" })
                    UserDetailField("Phone", activeDetail.phone.ifBlank { "Not provided" })
                    UserDetailField("Location", activeDetail.locationSummary.ifBlank { "Not provided" })
                    UserDetailField("Language", activeDetail.language.ifBlank { "All" })
                    UserDetailField("Access Mode", activeDetail.accessMode)
                    UserDetailField("Device", activeDetail.deviceModel.ifBlank { "Unknown" })
                    if (activeDetail.lastSeenMs > 0L) {
                        val fmt = java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault())
                        UserDetailField("Last Active", fmt.format(java.util.Date(activeDetail.lastSeenMs)))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppleRed)
                        .clickable { confirmRevokeUser = activeDetail }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Remove & Revoke API Keys",
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    confirmRevokeUser?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmRevokeUser = null },
            containerColor = Color(0xFF1C1C22),
            title = {
                Text("Remove \"${target.displayName}\"?", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Their mobile will automatically wipe your API keys (Firebase, Telegram, OneDrive & Gemini) the next time it syncs or opens the app.",
                    color = Color(0xFFD1D1D6),
                    fontSize = 13.5.sp
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        confirmRevokeUser = null
                        selectedUser = null
                        onRevokeUser(target.clientId)
                    }
                ) {
                    Text("Remove", color = AppleRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmRevokeUser = null }) {
                    Text("Cancel", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun UserDetailField(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            color = AppleTextSecondary,
            fontSize = 12.5.sp,
            modifier = Modifier.width(102.dp)
        )
        Text(
            value,
            color = Color.White,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FirebaseSettingsBottomSheet(
    config: com.applemusicoffline.app.data.FirebaseCatalogConfig,
    telegramSongsCount: Int,
    isSyncing: Boolean,
    lastMessage: String?,
    onSaveConfig: (com.applemusicoffline.app.data.FirebaseCatalogConfig) -> Unit,
    onSync: () -> Unit,
    onPushAll: () -> Unit,
    onCopyShareHash: (String, Boolean) -> Unit,
    onExportShareFile: (String, Boolean) -> Unit,
    onImportShareCode: (String) -> Unit,
    onImportShareFile: () -> Unit,
    onDismiss: () -> Unit
) {
    var dbUrl by remember(config.databaseUrl) { mutableStateOf(config.databaseUrl) }
    var apiKey by remember(config.apiKeyOrToken) { mutableStateOf(config.apiKeyOrToken) }
    var mode by remember(config.mode) { mutableStateOf(config.mode) }
    var shareCodeInput by remember { mutableStateOf("") }
    var publicShareApiKey by remember { mutableStateOf("") }
    var includeBotInShare by remember { mutableStateOf(true) }
    var showManualPublicFields by remember { mutableStateOf(!config.isImportedMasked && config.isConfigured) }
    val context = LocalContext.current
    val fbAmber = Color(0xFFFF9F0A)
    val sheetBg = Color(0xFF141416)
    val groupBg = Color(0xFF1F1F24)
    val hairline = Color.White.copy(alpha = 0.08f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = sheetBg,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(fbAmber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.CloudDone, null, tint = fbAmber, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Firebase Catalog", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Syncs song metadata & Telegram part IDs instantly.",
                        color = AppleTextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            // Sleek Apple Music Segmented Control
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF26262C))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                com.applemusicoffline.app.data.FirebaseAccessMode.entries.forEach { m ->
                    val selected = m == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) Color(0xFF3E3E46) else Color.Transparent)
                            .clickable { mode = m }
                            .padding(vertical = 8.5.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (m == com.applemusicoffline.app.data.FirebaseAccessMode.PUBLIC_READ) "Public · Read"
                            else "Owner · R/W",
                            color = if (selected) Color.White else AppleTextSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (mode == com.applemusicoffline.app.data.FirebaseAccessMode.PUBLIC_READ) {
                // HIDDEN IMPORT MODE for Friends (Raw URL & Bot Token are NEVER shown explicitly!)
                if (config.isImportedMasked && config.isConfigured) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF13261A))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF4CD964), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Connected (Hidden Read-Only Access) · ${config.lastSyncCount} songs",
                            color = Color(0xFF4CD964),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                OutlinedTextField(
                    value = shareCodeInput,
                    onValueChange = { shareCodeInput = it },
                    label = { Text("Paste Encoded Hash Code (AMO1:…)") },
                    placeholder = { Text("Paste hash code from owner") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = fbAmber,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1.1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(fbAmber)
                            .clickable(enabled = !isSyncing) {
                                if (shareCodeInput.isNotBlank()) {
                                    onImportShareCode(shareCodeInput.trim())
                                    shareCodeInput = ""
                                } else {
                                    onSync()
                                }
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (shareCodeInput.isNotBlank()) "Apply Hash & Sync" else "Sync Now",
                            color = Color.Black,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(AppleCardElevated)
                            .clickable(enabled = !isSyncing, onClick = onImportShareFile)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Import File", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Text(
                    if (showManualPublicFields) "Hide manual URL fields" else "Or enter Database URL manually",
                    color = Color(0xFF5AC8FA),
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable { showManualPublicFields = !showManualPublicFields }
                        .padding(vertical = 2.dp)
                )
            }

            val fbUrlMask = rememberImportMaskController("firebase_url")
            val fbKeyMask = rememberImportMaskController("firebase_key")
            if (mode == com.applemusicoffline.app.data.FirebaseAccessMode.OWNER_READ_WRITE || showManualPublicFields) {
                var showFbUrl by remember { mutableStateOf(false) }
                LaunchedEffect(fbUrlMask.autoRevealed) { if (fbUrlMask.autoRevealed) showFbUrl = true }
                OutlinedTextField(
                    value = dbUrl,
                    onValueChange = { dbUrl = fbUrlMask.transformEdit(dbUrl, it) },
                    visualTransformation = if ((!fbUrlMask.isLockedNow && showFbUrl) || dbUrl.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = if (!fbUrlMask.isLockedNow) {
                        {
                            IconButton(onClick = { showFbUrl = !showFbUrl }) {
                                Icon(
                                    if (showFbUrl) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    "Toggle Database URL",
                                    tint = AppleTextSecondary
                                )
                            }
                        }
                    } else null,
                    label = { Text("Firebase Database URL") },
                    placeholder = { Text("https://my-app-default-rtdb.firebaseio.com") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = fbAmber,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                var showFbKey by remember { mutableStateOf(false) }
                LaunchedEffect(fbKeyMask.autoRevealed) { if (fbKeyMask.autoRevealed) showFbKey = true }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = fbKeyMask.transformEdit(apiKey, it) },
                    label = {
                        Text(
                            if (mode == com.applemusicoffline.app.data.FirebaseAccessMode.OWNER_READ_WRITE) "Owner Write Secret / Auth Token"
                            else "Public API Key / Token (optional)"
                        )
                    },
                    placeholder = { Text("Paste key or leave blank if public read") },
                    visualTransformation = if ((!fbKeyMask.isLockedNow && showFbKey) || apiKey.isBlank()) {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    } else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailingIcon = if (!fbKeyMask.isLockedNow) {
                        {
                            IconButton(onClick = { showFbKey = !showFbKey }) {
                                Icon(
                                    if (showFbKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    "Toggle Firebase key",
                                    tint = AppleTextSecondary
                                )
                            }
                        }
                    } else null,
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = fbAmber,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppleRed)
                        .clickable(enabled = !isSyncing) {
                            fbUrlMask.commitUnlockOnSave()
                            fbKeyMask.commitUnlockOnSave()
                            onSaveConfig(
                                config.copy(
                                    databaseUrl = dbUrl.trim(),
                                    apiKeyOrToken = apiKey.trim(),
                                    mode = mode,
                                    isImportedMasked = false
                                )
                            )
                            onSync()
                        }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSyncing) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Syncing Firebase…", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Text("Save & Sync from Firebase", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (!lastMessage.isNullOrBlank()) {
                Text(lastMessage, color = fbAmber, fontSize = 12.sp, lineHeight = 16.sp)
            }

            if (mode == com.applemusicoffline.app.data.FirebaseAccessMode.OWNER_READ_WRITE) {
                // OWNER-ONLY: Live Firebase Realtime Database Limits & Usage Card
                val usageScope = rememberCoroutineScope()
                var usageSnap by remember { mutableStateOf<com.applemusicoffline.app.data.FirebaseUsageSnapshot?>(null) }
                var isLoadingUsage by remember { mutableStateOf(false) }

                LaunchedEffect(config.cleanBaseUrl, mode) {
                    if (config.canWrite) {
                        isLoadingUsage = true
                        usageSnap = com.applemusicoffline.app.data.FirebaseCatalogStore.fetchUsageSnapshot(context)
                        isLoadingUsage = false
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(groupBg)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "PLAN USAGE",
                            color = AppleTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                usageScope.launch {
                                    isLoadingUsage = true
                                    usageSnap = com.applemusicoffline.app.data.FirebaseCatalogStore.fetchUsageSnapshot(context)
                                    isLoadingUsage = false
                                }
                            },
                            enabled = !isLoadingUsage && config.canWrite,
                            modifier = Modifier.size(28.dp)
                        ) {
                            if (isLoadingUsage) {
                                CircularProgressIndicator(color = AppleTextSecondary, strokeWidth = 1.8.dp, modifier = Modifier.size(14.dp))
                            } else {
                                Icon(Icons.Rounded.Refresh, "Refresh usage", tint = AppleTextSecondary, modifier = Modifier.size(17.dp))
                            }
                        }
                    }

                    val snap = usageSnap ?: com.applemusicoffline.app.data.FirebaseUsageSnapshot()
                    val storageLimit = com.applemusicoffline.app.data.FirebaseUsageSnapshot.SPARK_STORAGE_LIMIT_BYTES
                    val dailyDlLimit = com.applemusicoffline.app.data.FirebaseUsageSnapshot.SPARK_DAILY_DOWNLOAD_BYTES
                    val storagePct = (snap.totalStoredBytes.toFloat() / storageLimit.toFloat()).coerceIn(0f, 1f)
                    val dlPct = (snap.downloadedBytesToday.toFloat() / dailyDlLimit.toFloat()).coerceIn(0f, 1f)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Storage", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "${com.applemusicoffline.app.data.formatFileSize(snap.totalStoredBytes)} / 1 GB",
                                color = fbAmber,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { storagePct },
                            color = fbAmber,
                            trackColor = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                        )
                        Text(
                            "${snap.songCount} songs · ${snap.requestCount} requests",
                            color = AppleTextSecondary,
                            fontSize = 11.sp
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = hairline)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Downloads today", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "${com.applemusicoffline.app.data.formatFileSize(snap.downloadedBytesToday)} / ~360 MB",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { dlPct },
                            color = AppleRed,
                            trackColor = Color.White.copy(alpha = 0.10f),
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = hairline)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Reads / Writes today", color = AppleTextSecondary, fontSize = 12.5.sp)
                        Text("${snap.readsToday} / ${snap.writesToday} · Unlimited", color = Color(0xFF30D158), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Simultaneous devices", color = AppleTextSecondary, fontSize = 12.5.sp)
                        Text("100 max", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(AppleCardElevated)
                        .clickable(enabled = !isSyncing) {
                            onSaveConfig(config.copy(databaseUrl = dbUrl.trim(), apiKeyOrToken = apiKey.trim(), mode = mode, isImportedMasked = false))
                            onPushAll()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Push $telegramSongsCount Telegram Songs & Part IDs",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // SHARE PUBLIC ACCESS PACK (Encoded Hash Code OR .amocloud File — NEVER includes Owner Write Secret!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1D222B))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("SHARE PUBLIC ACCESS (READ-ONLY)", color = fbAmber, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                    Text(
                        "Packages your Database URL + optional Bot Token into a hidden encoded hash or single `.amocloud` file. Your Owner Write Secret is NEVER included.",
                        color = AppleTextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Include Bot Token for streaming",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = includeBotInShare,
                            onCheckedChange = { includeBotInShare = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = fbAmber,
                                checkedBorderColor = Color.Transparent,
                                uncheckedThumbColor = Color(0xFFE5E5EA),
                                uncheckedTrackColor = Color(0xFF3A3A3C),
                                uncheckedBorderColor = Color(0xFF636366)
                            )
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(AppleCardElevated)
                                .clickable {
                                    onSaveConfig(config.copy(databaseUrl = dbUrl.trim(), apiKeyOrToken = apiKey.trim(), mode = mode, isImportedMasked = false))
                                    onCopyShareHash("", includeBotInShare)
                                }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.ContentCopy, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Copy Hash", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1.2f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(fbAmber)
                                .clickable {
                                    onSaveConfig(config.copy(databaseUrl = dbUrl.trim(), apiKeyOrToken = apiKey.trim(), mode = mode, isImportedMasked = false))
                                    onExportShareFile("", includeBotInShare)
                                }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Send .amocloud File", color = Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TdlibAuthBottomSheet(
    creds: com.applemusicoffline.app.data.TdlibCredentials,
    authState: com.applemusicoffline.app.data.TdlibAuthState,
    configuredBotUsername: String,
    onSaveCreds: (String, String) -> Unit,
    onSubmitPhone: (String, (Boolean, String) -> Unit) -> Unit,
    onSubmitCode: (String, (Boolean, String) -> Unit) -> Unit,
    onSubmitPassword: (String, (Boolean, String) -> Unit) -> Unit,
    onLogout: () -> Unit,
    onOpenDownloadQueue: () -> Unit,
    onDismiss: () -> Unit
) {
    var apiId by remember(creds.apiId) { mutableStateOf(if (creds.apiId > 0) creds.apiId.toString() else "") }
    var apiHash by remember(creds.apiHash) { mutableStateOf(creds.apiHash) }
    var countryCode by remember { mutableStateOf("+91") }
    var localDigits by remember { mutableStateOf("") }
    var editingPhoneOverride by remember { mutableStateOf(false) }
    var isSendingPhone by remember { mutableStateOf(false) }
    var isVerifyingCode by remember { mutableStateOf(false) }
    var isUnlockingPassword by remember { mutableStateOf(false) }
    var stepError by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val tgBlue = Color(0xFF38A7E5)

    // When Telegram genuinely changes auth state, clear busy spinners
    LaunchedEffect(authState) {
        when (authState) {
            is com.applemusicoffline.app.data.TdlibAuthState.WaitCode -> {
                isSendingPhone = false
                isVerifyingCode = false
            }
            is com.applemusicoffline.app.data.TdlibAuthState.WaitPassword -> {
                isVerifyingCode = false
                isUnlockingPassword = false
            }
            is com.applemusicoffline.app.data.TdlibAuthState.Ready -> {
                isSendingPhone = false
                isVerifyingCode = false
                isUnlockingPassword = false
                stepError = null
            }
            is com.applemusicoffline.app.data.TdlibAuthState.Error -> {
                isSendingPhone = false
                isVerifyingCode = false
                isUnlockingPassword = false
            }
            else -> Unit
        }
    }

    // Visual transformation splitting 10 digits into 5 + gap + 5 (e.g. "98765   43210")
    val fiveFiveTransform = remember {
        VisualTransformation { text ->
            val raw = text.text
            val formatted = if (raw.length > 5) {
                raw.substring(0, 5) + "   " + raw.substring(5)
            } else {
                raw
            }
            val offsetMapping = object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int =
                    if (offset <= 5) offset else (offset + 3).coerceAtMost(formatted.length)
                override fun transformedToOriginal(offset: Int): Int = when {
                    offset <= 5 -> offset
                    offset <= 8 -> 5
                    else -> (offset - 3).coerceAtLeast(0).coerceAtMost(raw.length)
                }
            }
            TransformedText(AnnotatedString(formatted), offsetMapping)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF141416),
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(tgBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Forum, null, tint = tgBlue, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Telegram MTProto", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (configuredBotUsername.isNotBlank()) "Bot: @$configuredBotUsername · Full-size streaming"
                        else "Set a bot in Download Bot",
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Show active sign-in step FIRST so friends who imported an .amo file immediately see it!
            val showPhoneStep = authState is com.applemusicoffline.app.data.TdlibAuthState.WaitPhoneNumber ||
                (authState is com.applemusicoffline.app.data.TdlibAuthState.WaitCode && editingPhoneOverride)
            when {
                showPhoneStep -> {
                    val cleanCode = countryCode.trim().let { if (it.startsWith("+")) it else "+$it" }
                    val canSend = cleanCode.length >= 2 && localDigits.length >= 6
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1D1D23))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Enter Your Phone Number",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Country code and 10-digit number. Telegram will send you an OTP code.",
                            color = AppleTextSecondary,
                            fontSize = 11.5.sp
                        )
                        // Split box: [ +91 ] | [ 98765   43210 ]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF141418))
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = countryCode,
                                enabled = !isSendingPhone,
                                onValueChange = { raw ->
                                    stepError = null
                                    val digits = raw.filter { it.isDigit() }.take(4)
                                    countryCode = "+$digits"
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = if (isSendingPhone) AppleTextSecondary else Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                cursorBrush = SolidColor(tgBlue),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.width(56.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 10.dp)
                                    .width(1.dp)
                                    .height(26.dp)
                                    .background(AppleSeparator)
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (localDigits.isEmpty()) {
                                    Text(
                                        "98765   43210",
                                        color = AppleTextSecondary.copy(alpha = 0.55f),
                                        fontSize = 17.sp,
                                        letterSpacing = 0.4.sp
                                    )
                                }
                                BasicTextField(
                                    value = localDigits,
                                    enabled = !isSendingPhone,
                                    onValueChange = { raw ->
                                        stepError = null
                                        localDigits = raw.filter { it.isDigit() }.take(10)
                                    },
                                    singleLine = true,
                                    visualTransformation = fiveFiveTransform,
                                    textStyle = TextStyle(
                                        color = if (isSendingPhone) AppleTextSecondary else Color.White,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.4.sp
                                    ),
                                    cursorBrush = SolidColor(tgBlue),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        stepError?.let { err ->
                            Text(err, color = AppleRed, fontSize = 12.sp)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    when {
                                        isSendingPhone -> Color(0xFF1F4E32)
                                        canSend -> Color(0xFF30D158)
                                        else -> Color(0xFF2B2B33)
                                    }
                                )
                                .clickable(enabled = canSend && !isSendingPhone) {
                                    val fullNumber = "$cleanCode$localDigits"
                                    stepError = null
                                    isSendingPhone = true
                                    onSubmitPhone(fullNumber) { ok, msg ->
                                        isSendingPhone = false
                                        if (ok) {
                                            code = ""
                                            editingPhoneOverride = false
                                        } else {
                                            stepError = msg
                                        }
                                    }
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSendingPhone) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        "Sending OTP…",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Text(
                                    "Send OTP Code",
                                    color = if (canSend) Color.Black else AppleTextSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                authState is com.applemusicoffline.app.data.TdlibAuthState.WaitCode -> {
                    val sentTo = authState.phoneHint.ifBlank { "$countryCode $localDigits".trim() }
                    val goBackToPhone = {
                        val hintDigits = authState.phoneHint.filter { it.isDigit() }
                        if (localDigits.isBlank() && hintDigits.length >= 10) {
                            localDigits = hintDigits.takeLast(10)
                            val cc = hintDigits.dropLast(10)
                            if (cc.isNotBlank()) countryCode = "+$cc"
                        }
                        code = ""
                        stepError = null
                        isSendingPhone = false
                        isVerifyingCode = false
                        editingPhoneOverride = true
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1D1D23))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable { goBackToPhone() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back to phone number",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enter Telegram OTP Code", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                if (sentTo.isNotBlank()) {
                                    Text("Sent to $sentTo", color = AppleTextSecondary, fontSize = 11.5.sp)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = code,
                            enabled = !isVerifyingCode,
                            onValueChange = {
                                stepError = null
                                code = it.filter { ch -> ch.isDigit() }
                            },
                            label = { Text("Telegram OTP Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = tgBlue, unfocusedBorderColor = AppleSeparator),
                            modifier = Modifier.fillMaxWidth()
                        )
                        stepError?.let { err ->
                            Text(err, color = AppleRed, fontSize = 12.sp)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    when {
                                        isVerifyingCode -> Color(0xFF1F4E32)
                                        code.length >= 4 -> Color(0xFF30D158)
                                        else -> Color(0xFF2B2B33)
                                    }
                                )
                                .clickable(enabled = code.length >= 4 && !isVerifyingCode) {
                                    stepError = null
                                    isVerifyingCode = true
                                    onSubmitCode(code) { ok, msg ->
                                        isVerifyingCode = false
                                        if (!ok) stepError = msg
                                    }
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isVerifyingCode) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                    Text("Verifying…", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    "Verify Code",
                                    color = if (code.length >= 4) Color.Black else AppleTextSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { goBackToPhone() }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                null,
                                tint = tgBlue,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Wrong number? Change Phone Number",
                                color = tgBlue,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                authState is com.applemusicoffline.app.data.TdlibAuthState.WaitPassword -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1D1D23))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Enter 2FA Password", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = password,
                            enabled = !isUnlockingPassword,
                            onValueChange = {
                                stepError = null
                                password = it
                            },
                            label = { Text("2FA Password ${if (authState.hint.isNotBlank()) "(${authState.hint})" else ""}") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = tgBlue, unfocusedBorderColor = AppleSeparator),
                            modifier = Modifier.fillMaxWidth()
                        )
                        stepError?.let { err ->
                            Text(err, color = AppleRed, fontSize = 12.sp)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isUnlockingPassword) Color(0xFF1F4E32) else Color(0xFF30D158))
                                .clickable(enabled = password.isNotBlank() && !isUnlockingPassword) {
                                    stepError = null
                                    isUnlockingPassword = true
                                    onSubmitPassword(password) { ok, msg ->
                                        isUnlockingPassword = false
                                        if (!ok) stepError = msg
                                    }
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isUnlockingPassword) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                    Text("Unlocking…", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text("Unlock Account", color = Color.Black, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                authState is com.applemusicoffline.app.data.TdlibAuthState.Ready -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1F1F24))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF30D158))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Connected", color = AppleTextSecondary, fontSize = 11.5.sp)
                                Text(
                                    authState.userDisplayName,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                "Log Out",
                                color = AppleRed,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onLogout)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                authState is com.applemusicoffline.app.data.TdlibAuthState.Connecting -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1D1D23)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = tgBlue, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text("Connecting to Telegram…", color = Color.White, fontSize = 13.sp)
                    }
                }
                authState is com.applemusicoffline.app.data.TdlibAuthState.Error -> {
                    Text(authState.message, color = AppleRed, fontSize = 12.5.sp)
                }
                else -> Unit
            }

            // Collapse already-configured API credentials neatly so friends focus on Phone/OTP login!
            val showCredsByDefault = !creds.isValid ||
                authState is com.applemusicoffline.app.data.TdlibAuthState.NeedsCredentials ||
                authState is com.applemusicoffline.app.data.TdlibAuthState.Idle ||
                authState is com.applemusicoffline.app.data.TdlibAuthState.Error
            var expandCreds by remember(showCredsByDefault) { mutableStateOf(showCredsByDefault) }

            if (!expandCreds) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1F1F24))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandCreds = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("API Credentials", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("Configured", color = Color(0xFF30D158), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(start = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenDownloadQueue)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Download Queue", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                val tdIdMask = rememberImportMaskController("tdlib_api_id")
                var showTdId by remember { mutableStateOf(false) }
                LaunchedEffect(tdIdMask.autoRevealed) { if (tdIdMask.autoRevealed) showTdId = true }
                OutlinedTextField(
                    value = apiId,
                    onValueChange = { apiId = tdIdMask.transformEdit(apiId, it) },
                    visualTransformation = if ((!tdIdMask.isLockedNow && showTdId) || apiId.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = if (!tdIdMask.isLockedNow) {
                        {
                            IconButton(onClick = { showTdId = !showTdId }) {
                                Icon(
                                    if (showTdId) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    "Toggle API ID",
                                    tint = AppleTextSecondary
                                )
                            }
                        }
                    } else null,
                    label = { Text("Telegram api_id (from my.telegram.org)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = tgBlue, unfocusedBorderColor = AppleSeparator),
                    modifier = Modifier.fillMaxWidth()
                )
                val tdHashMask = rememberImportMaskController("tdlib_api_hash")
                var showTdHash by remember { mutableStateOf(false) }
                LaunchedEffect(tdHashMask.autoRevealed) { if (tdHashMask.autoRevealed) showTdHash = true }
                OutlinedTextField(
                    value = apiHash,
                    onValueChange = { apiHash = tdHashMask.transformEdit(apiHash, it) },
                    visualTransformation = if ((!tdHashMask.isLockedNow && showTdHash) || apiHash.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = if (!tdHashMask.isLockedNow) {
                        {
                            IconButton(onClick = { showTdHash = !showTdHash }) {
                                Icon(
                                    if (showTdHash) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    "Toggle API Hash",
                                    tint = AppleTextSecondary
                                )
                            }
                        }
                    } else null,
                    label = { Text("Telegram api_hash (from my.telegram.org)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = tgBlue, unfocusedBorderColor = AppleSeparator),
                    modifier = Modifier.fillMaxWidth()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(tgBlue)
                        .clickable {
                            tdIdMask.commitUnlockOnSave()
                            tdHashMask.commitUnlockOnSave()
                            onSaveCreds(apiId, apiHash)
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Save & Connect MTProto", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1F1F24))
                        .clickable(onClick = onOpenDownloadQueue)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Download Queue", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsBackupBottomSheet(
    botCount: Int = 0,
    oneDriveAccountCount: Int = 0,
    onExportFile: (com.applemusicoffline.app.data.SettingsBackupOptions) -> Unit,
    onCopyCode: (com.applemusicoffline.app.data.SettingsBackupOptions) -> Unit,
    onImportFile: () -> Unit,
    onImportText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableStateOf("CHOOSE") } // CHOOSE, EXPORT, IMPORT
    var pasteText by remember { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lockedKeys = remember(mode) {
        com.applemusicoffline.app.data.AppSettingsBackupManager.loadImportedMaskedKeys(ctx)
    }
    val lockMetadata = "gemini_api_key" in lockedKeys || "tmdb_api_key" in lockedKeys
    val lockRealAudio = "tdlib_api_id" in lockedKeys || "tdlib_api_hash" in lockedKeys
    val lockDownloadBots = "download_bots_imported" in lockedKeys
    val lockTelegram = "tg_stream_token" in lockedKeys || "tg_channel_id" in lockedKeys
    val lockOneDrive = "od_client_id" in lockedKeys || "od_tenant_id" in lockedKeys
    val lockFirebase = "firebase_url" in lockedKeys || "firebase_key" in lockedKeys

    var incMetadata by remember(lockMetadata) { mutableStateOf(false) }
    var incRealAudio by remember(lockRealAudio) { mutableStateOf(false) }
    var incDownloadBots by remember(lockDownloadBots) { mutableStateOf(false) }
    var incTelegram by remember(lockTelegram) { mutableStateOf(false) }
    var incOneDrive by remember(lockOneDrive) { mutableStateOf(false) }
    var incFirebase by remember(lockFirebase) { mutableStateOf(false) }
    var accessLevel by remember { mutableStateOf(com.applemusicoffline.app.data.BackupAccessLevel.READ_ONLY) } // Safe default: Read Only!
    val canExportOwner = lockedKeys.isEmpty()
    val unlockedFlags = listOf(
        !lockMetadata to incMetadata,
        !lockRealAudio to incRealAudio,
        !lockDownloadBots to incDownloadBots,
        !lockTelegram to incTelegram,
        !lockOneDrive to incOneDrive,
        !lockFirebase to incFirebase
    ).filter { it.first }
    val allUnlockedSelected = unlockedFlags.isNotEmpty() && unlockedFlags.all { it.second }
    val effectiveLevel = if (accessLevel == com.applemusicoffline.app.data.BackupAccessLevel.OWNER && !canExportOwner) {
        com.applemusicoffline.app.data.BackupAccessLevel.READ_WRITE
    } else accessLevel
    val exportOptions = com.applemusicoffline.app.data.SettingsBackupOptions(
        includeMetadataScanner = incMetadata && !lockMetadata,
        includeRealAudioMode = incRealAudio && !lockRealAudio,
        includeDownloadBots = incDownloadBots && !lockDownloadBots,
        includeTelegramChannel = incTelegram && !lockTelegram,
        includeOneDrive = incOneDrive && !lockOneDrive,
        includeFirebase = incFirebase && !lockFirebase,
        allowCloudWrite = effectiveLevel != com.applemusicoffline.app.data.BackupAccessLevel.READ_ONLY,
        accessLevel = effectiveLevel
    )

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SwapVert, null, tint = AppleRed, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    when (mode) {
                        "EXPORT" -> "Export Secret Settings"
                        "IMPORT" -> "Import Secret Settings"
                        else -> "Settings Backup"
                    },
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (mode != "CHOOSE") {
                    TextButton(onClick = { mode = "CHOOSE" }) {
                        Text("Back", color = AppleTextSecondary)
                    }
                }
            }

            when (mode) {
                "CHOOSE" -> {
                    Text(
                        "Save or restore all Telegram, OneDrive (every account), Firebase, and AI settings in one secret file.",
                        color = AppleTextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppleRed)
                            .clickable { mode = "EXPORT" }
                            .padding(vertical = 15.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Export Settings", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppleCardElevated)
                            .clickable { mode = "IMPORT" }
                            .padding(vertical = 15.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Import Settings", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }

                "EXPORT" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1A1B20))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (allUnlockedSelected) AppleRed.copy(alpha = 0.18f)
                                        else Color.White.copy(alpha = 0.09f)
                                    )
                                    .clickable(enabled = unlockedFlags.isNotEmpty()) {
                                        val next = !allUnlockedSelected
                                        if (!lockMetadata) incMetadata = next
                                        if (!lockRealAudio) incRealAudio = next
                                        if (!lockDownloadBots) incDownloadBots = next
                                        if (!lockTelegram) incTelegram = next
                                        if (!lockOneDrive) incOneDrive = next
                                        if (!lockFirebase) incFirebase = next
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (allUnlockedSelected) "Deselect All" else "Select All",
                                    color = if (allUnlockedSelected) AppleRed else Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        ExportCheckRow(
                            "Metadata Scanner",
                            if (lockMetadata) "Locked · Imported (cannot re-export)" else "Gemini, TMDB & ACRCloud keys",
                            incMetadata,
                            enabled = !lockMetadata
                        ) { incMetadata = it }
                        ExportCheckRow(
                            "Telegram Real Audio Mode",
                            if (lockRealAudio) "Locked · Imported (cannot re-export)" else "Mode toggle & TDLib API details",
                            incRealAudio,
                            enabled = !lockRealAudio
                        ) { incRealAudio = it }
                        ExportCheckRow(
                            "Download Bots",
                            if (lockDownloadBots) "Locked · Imported (cannot re-export)" else "All $botCount saved bot ${if (botCount == 1) "name" else "names"}",
                            incDownloadBots,
                            enabled = !lockDownloadBots
                        ) { incDownloadBots = it }
                        ExportCheckRow(
                            "Telegram Channel Details",
                            if (lockTelegram) "Locked · Imported (cannot re-export)" else "Stream bot, token & Private Channel ID",
                            incTelegram,
                            enabled = !lockTelegram
                        ) { incTelegram = it }
                        ExportCheckRow(
                            "OneDrive Details",
                            if (lockOneDrive) "Locked · Imported (cannot re-export)" else "$oneDriveAccountCount connected ${if (oneDriveAccountCount == 1) "account" else "accounts"}",
                            incOneDrive,
                            enabled = !lockOneDrive
                        ) { incOneDrive = it }
                        ExportCheckRow(
                            "Firebase Details",
                            if (lockFirebase) "Locked · Imported (cannot re-export)" else "Database URL, access mode & key",
                            incFirebase,
                            enabled = !lockFirebase
                        ) { incFirebase = it }
                    }
                    // Cloud Access Permission: Read Only (default) | Read & Write | Owner
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1A1B20))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "ACCESS PERMISSION FOR RECEIVER",
                            color = Color(0xFF5AC8FA),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val isRead = effectiveLevel == com.applemusicoffline.app.data.BackupAccessLevel.READ_ONLY
                            val isRw = effectiveLevel == com.applemusicoffline.app.data.BackupAccessLevel.READ_WRITE
                            val isOwn = effectiveLevel == com.applemusicoffline.app.data.BackupAccessLevel.OWNER
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isRead) AppleRed else AppleCardElevated)
                                    .clickable { accessLevel = com.applemusicoffline.app.data.BackupAccessLevel.READ_ONLY }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Read Only",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    fontWeight = if (isRead) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isRw) Color(0xFF30D158) else AppleCardElevated)
                                    .clickable { accessLevel = com.applemusicoffline.app.data.BackupAccessLevel.READ_WRITE }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Read & Write",
                                    color = if (isRw) Color.Black else Color.White,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    fontWeight = if (isRw) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                            if (canExportOwner) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isOwn) Color(0xFFFFD60A) else AppleCardElevated)
                                        .clickable { accessLevel = com.applemusicoffline.app.data.BackupAccessLevel.OWNER }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "Owner",
                                        color = if (isOwn) Color.Black else Color.White,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        fontWeight = if (isOwn) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                        Text(
                            when (effectiveLevel) {
                                com.applemusicoffline.app.data.BackupAccessLevel.READ_ONLY ->
                                    "Receiver can only listen & download locally. Upload to Telegram/OneDrive is hidden."
                                com.applemusicoffline.app.data.BackupAccessLevel.READ_WRITE ->
                                    "Receiver can upload to Telegram Channel & OneDrive, but keys stay hidden & cannot be re-exported."
                                com.applemusicoffline.app.data.BackupAccessLevel.OWNER ->
                                    "Full Owner backup — keeps view, edit, manage & export rights after reinstalling or moving to another phone. Keep this file private!"
                            },
                            color = if (effectiveLevel == com.applemusicoffline.app.data.BackupAccessLevel.OWNER) {
                                Color(0xFFFFD60A)
                            } else AppleTextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (exportOptions.hasAnySelected) AppleRed else AppleCardElevated)
                            .clickable(enabled = exportOptions.hasAnySelected) { onExportFile(exportOptions) }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.UploadFile, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("Generate & Share .amo File", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppleCardElevated)
                            .clickable(enabled = exportOptions.hasAnySelected) { onCopyCode(exportOptions) }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Secret Backup Code", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                "IMPORT" -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1A3242))
                            .clickable(onClick = onImportFile)
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Pick .amo / .amobackup File", color = Color(0xFF5AC8FA), fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "OR PASTE SECRET BACKUP CODE",
                        color = AppleTextSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        label = { Text("Paste AMOBACKUP1:... code") },
                        visualTransformation = PasswordVisualTransformation(),
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = AppleRed,
                            unfocusedBorderColor = AppleSeparator
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (pasteText.isNotBlank()) AppleRed else AppleCardElevated)
                            .clickable(enabled = pasteText.isNotBlank()) { onImportText(pasteText.trim()) }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Restore Everything",
                            color = if (pasteText.isNotBlank()) Color.White else AppleTextSecondary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ExportCheckRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked && enabled,
            enabled = enabled,
            onCheckedChange = { if (enabled) onChange(it) },
            colors = CheckboxDefaults.colors(
                checkedColor = AppleRed,
                uncheckedColor = Color.White.copy(alpha = 0.38f),
                disabledUncheckedColor = Color.White.copy(alpha = 0.16f),
                checkmarkColor = Color.White
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.45f),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                subtitle,
                color = if (enabled) AppleTextSecondary else Color(0xFFFF9F0A).copy(alpha = 0.78f),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UserProfileBottomSheet(
    initial: com.applemusicoffline.app.data.UserProfile,
    onSave: (com.applemusicoffline.app.data.UserProfile) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.displayName) }
    var email by remember { mutableStateOf(initial.email) }
    var phone by remember { mutableStateOf(initial.phone) }
    var language by remember { mutableStateOf(initial.preferredLanguage) }
    var country by remember { mutableStateOf(initial.locationCountry) }
    var city by remember { mutableStateOf(initial.cityOrState) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(AppleRed),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        name.trim().firstOrNull()?.uppercase() ?: "M",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Profile", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Improves search results by language & location",
                        color = AppleTextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Display Name") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = AppleRed, unfocusedBorderColor = AppleSeparator
                ),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Gmail ID") },
                placeholder = { Text("you@gmail.com") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = AppleRed, unfocusedBorderColor = AppleSeparator
                ),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone Number") },
                placeholder = { Text("+91 98765 43210") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = AppleRed, unfocusedBorderColor = AppleSeparator
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                "PREFERRED LANGUAGE",
                color = AppleTextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(com.applemusicoffline.app.data.UserProfileStore.AVAILABLE_LANGUAGES) { lang ->
                    val active = language.equals(lang, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) AppleRed else AppleCardElevated)
                            .clickable { language = lang }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            lang,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Text(
                "LOCATION / COUNTRY (APPLE MUSIC REGION)",
                color = AppleTextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(com.applemusicoffline.app.data.UserProfileStore.AVAILABLE_COUNTRIES) { (cName, _) ->
                    val active = country.equals(cName, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) Color(0xFF0A84FF) else AppleCardElevated)
                            .clickable { country = cName }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            cName,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                label = { Text("City / State (optional)") },
                placeholder = { Text("e.g. Chennai, Hyderabad, Bengaluru") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = AppleRed, unfocusedBorderColor = AppleSeparator
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(AppleRed)
                    .clickable {
                        onSave(
                            com.applemusicoffline.app.data.UserProfile(
                                displayName = name.trim().ifBlank { "My Music" },
                                email = email.trim(),
                                phone = phone.trim(),
                                preferredLanguage = language,
                                locationCountry = country,
                                cityOrState = city.trim()
                            )
                        )
                    }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Save Profile", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadBotsBottomSheet(
    channelConfig: TelegramChannelConfig,
    onSaveConfig: (TelegramChannelConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var activeBot by remember(channelConfig.downloadBotUsername) { mutableStateOf(channelConfig.downloadBotUsername) }
    var botList by remember(channelConfig.downloadBots) { mutableStateOf(channelConfig.downloadBots) }
    var newBotInput by remember { mutableStateOf("") }
    val botContext = LocalContext.current
    val tgBlue = Color(0xFF38A7E5)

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
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Forum, null, tint = tgBlue, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Download Bot", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                "Add more than one Telegram bot and tap any bot to switch which one opens when you tap Get in Discover.",
                color = AppleTextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )
            if (botList.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1B1B22))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Forum, null, tint = tgBlue, modifier = Modifier.size(24.dp))
                    Text("No bot added yet", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Enter a Telegram bot username below to add it.", color = AppleTextSecondary, fontSize = 12.sp)
                }
            }
            botList.forEach { botName ->
                val clean = botName.trim().removePrefix("@")
                val isActive = clean.equals(activeBot.trim().removePrefix("@"), ignoreCase = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isActive) Color(0xFF1A3242) else AppleCardElevated)
                        .clickable {
                            activeBot = clean
                            onSaveConfig(channelConfig.copy(downloadBotUsername = clean, downloadBots = botList))
                        }
                        .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.Forum,
                        null,
                        tint = if (isActive) tgBlue else AppleTextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "@$clean",
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isActive) {
                            Text("Active for Get button", color = Color(0xFF5AC8FA), fontSize = 11.sp)
                        }
                    }
                    IconButton(
                        onClick = {
                            val updated = botList.filterNot { it.equals(clean, ignoreCase = true) }
                            botList = updated
                            val nextActive = if (isActive) updated.firstOrNull().orEmpty() else activeBot
                            activeBot = nextActive
                            onSaveConfig(channelConfig.copy(downloadBotUsername = nextActive, downloadBots = updated))
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.Close, "Remove bot", tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newBotInput,
                    onValueChange = { newBotInput = it },
                    label = { Text(if (botList.isEmpty()) "Bot username" else "Add another bot") },
                    placeholder = { Text(if (botList.isEmpty()) "@YourMusicBot" else "@AnotherMusicBot") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = tgBlue,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(tgBlue)
                        .clickable {
                            val cleaned = newBotInput.trim()
                                .removePrefix("https://t.me/")
                                .removePrefix("http://t.me/")
                                .removePrefix("@")
                                .trimEnd('/')
                            if (cleaned.isNotBlank()) {
                                val updated = (botList + cleaned).distinctBy { it.lowercase() }
                                botList = updated
                                activeBot = cleaned
                                newBotInput = ""
                                com.applemusicoffline.app.data.AppSettingsBackupManager.clearImportedMaskForKey(
                                    botContext, "download_bots_imported"
                                )
                                onSaveConfig(channelConfig.copy(downloadBotUsername = cleaned, downloadBots = updated))
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (botList.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Bot", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Icon(Icons.Rounded.Add, "Add bot", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TelegramSettingsBottomSheet(
    channelConfig: TelegramChannelConfig,
    cloudSongsCount: Int,
    isSyncingTelegram: Boolean,
    lastSyncMessage: String?,
    skippedTooLargeDetails: List<String>,
    onSaveConfig: (TelegramChannelConfig) -> Unit,
    onSyncChannel: () -> Unit,
    onOpenTelegramSongs: () -> Unit,
    onClearChannelCache: () -> Unit,
    onDismiss: () -> Unit
) {
    var downloadBot by remember(channelConfig.downloadBotUsername) { mutableStateOf(channelConfig.downloadBotUsername) }
    var downloadBots by remember(channelConfig.downloadBots) { mutableStateOf(channelConfig.downloadBots) }
    var streamBot by remember(channelConfig.streamBotUsername) { mutableStateOf(channelConfig.streamBotUsername) }
    var streamToken by remember(channelConfig.streamBotToken) { mutableStateOf(channelConfig.streamBotToken) }
    var channelId by remember(channelConfig.streamChannelId) { mutableStateOf(channelConfig.streamChannelId) }
    var includeDmUploads by remember(channelConfig.includeDmUploads) { mutableStateOf(channelConfig.includeDmUploads) }
    var showToken by remember { mutableStateOf(false) }
    val tgBlue = Color(0xFF38A7E5)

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
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CloudSync, null, tint = tgBlue, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Telegram Streaming", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                "Add your bot as Admin of your private channel, enter its Bot Token & Channel ID (-100…), and tap Save & Sync.",
                color = AppleTextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
            OutlinedTextField(
                value = streamBot,
                onValueChange = { streamBot = it },
                label = { Text("Streaming Bot Username") },
                placeholder = { Text("YourBotUsername") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = tgBlue,
                    unfocusedBorderColor = AppleSeparator
                ),
                modifier = Modifier.fillMaxWidth()
            )
            val tokMask = rememberImportMaskController("tg_stream_token")
            LaunchedEffect(tokMask.autoRevealed) { if (tokMask.autoRevealed) showToken = true }
            OutlinedTextField(
                value = streamToken,
                onValueChange = { streamToken = tokMask.transformEdit(streamToken, it) },
                label = { Text("Streaming Bot Token (stored locally)") },
                placeholder = { Text("123456789:ABC...") },
                singleLine = true,
                visualTransformation = if ((!tokMask.isLockedNow && showToken) || streamToken.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    if (!tokMask.isLockedNow) {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                "Toggle token",
                                tint = AppleTextSecondary
                            )
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = tgBlue,
                    unfocusedBorderColor = AppleSeparator
                ),
                modifier = Modifier.fillMaxWidth()
            )
            val chMask = rememberImportMaskController("tg_channel_id")
            var showChannelId by remember { mutableStateOf(false) }
            LaunchedEffect(chMask.autoRevealed) { if (chMask.autoRevealed) showChannelId = true }
            OutlinedTextField(
                value = channelId,
                onValueChange = { channelId = chMask.transformEdit(channelId, it) },
                visualTransformation = if ((!chMask.isLockedNow && showChannelId) || channelId.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = if (!chMask.isLockedNow) {
                    {
                        IconButton(onClick = { showChannelId = !showChannelId }) {
                            Icon(
                                if (showChannelId) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                "Toggle Channel ID",
                                tint = AppleTextSecondary
                            )
                        }
                    }
                } else null,
                label = { Text("Private Channel ID (optional filter)") },
                placeholder = { Text("-1001234567890") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = tgBlue,
                    unfocusedBorderColor = AppleSeparator
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Include Bot DM Uploads", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("Also sync audio files sent directly to @$streamBot.", color = AppleTextSecondary, fontSize = 11.sp)
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = includeDmUploads,
                    onCheckedChange = { includeDmUploads = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = tgBlue,
                        checkedBorderColor = Color.Transparent,
                        uncheckedThumbColor = Color(0xFFE5E5EA),
                        uncheckedTrackColor = Color(0xFF3A3A3C),
                        uncheckedBorderColor = Color(0xFF636366)
                    )
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1.3f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(tgBlue)
                        .clickable(enabled = !isSyncingTelegram) {
                            tokMask.commitUnlockOnSave()
                            chMask.commitUnlockOnSave()
                            onSaveConfig(
                                channelConfig.copy(
                                    downloadBotUsername = downloadBot.trim(),
                                    downloadBots = downloadBots,
                                    streamBotUsername = streamBot.trim(),
                                    streamBotToken = streamToken.trim(),
                                    streamChannelId = channelId.trim(),
                                    includeDmUploads = includeDmUploads
                                )
                            )
                            onSyncChannel()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSyncingTelegram) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    else Text("Save & Sync Channel", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(0.5f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(AppleCardElevated)
                        .clickable(onClick = onClearChannelCache)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.DeleteOutline, "Clear synced", tint = AppleRed, modifier = Modifier.size(19.dp))
                }
            }
            lastSyncMessage?.let { msg ->
                Text(msg, color = Color(0xFF5AC8FA), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            if (cloudSongsCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1A3242))
                        .clickable(onClick = onOpenTelegramSongs)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Open $cloudSongsCount Synced Telegram ${if (cloudSongsCount == 1) "Song" else "Songs"}",
                        color = Color(0xFF5AC8FA),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (skippedTooLargeDetails.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2B1B1D))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text("Skipped (>20 MB Telegram Bot API limit):", color = Color(0xFFFF9F0A), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    skippedTooLargeDetails.take(8).forEach { line ->
                        Text("• $line", color = Color.White.copy(alpha = 0.82f), fontSize = 11.sp)
                    }
                }
            }
            Text(
                "Note: Telegram's standard Bot API supports files up to 20 MB. For 100 MB+ FLACs, use OneDrive.",
                color = AppleTextSecondary.copy(alpha = 0.85f),
                fontSize = 11.sp
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun OneDriveSettingsFullPage(
    accounts: List<OneDriveAccount>,
    oneDriveDevicePrompt: OneDriveDeviceCodePrompt?,
    isOneDriveBusy: Boolean,
    lastOneDriveMessage: String?,
    oneDriveSongsCount: Int,
    onSaveAccount: (String?, String, String, String, String) -> OneDriveAccount,
    onStartSignIn: (String?) -> Unit,
    onCancelSignIn: () -> Unit,
    onCheckSignInNow: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onSyncAll: () -> Unit,
    onSyncAccount: (String) -> Unit,
    onOpenOneDriveSongs: () -> Unit,
    onSignOutAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onClearOneDriveCache: () -> Unit,
    onBack: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var editingAccountId by remember { mutableStateOf<String?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    val activeAccount = accounts.firstOrNull { it.accountId == editingAccountId }
    val odBlue = Color(0xFF28A8EA)
    val connectedCount = accounts.count { it.isSignedIn }

    BackHandler(enabled = editingAccountId != null || isCreatingNew) {
        editingAccountId = null
        isCreatingNew = false
    }

    if (editingAccountId != null || isCreatingNew) {
        val seed = if (isCreatingNew) null else activeAccount
        var label by remember(seed?.accountId, isCreatingNew) {
            mutableStateOf(seed?.label ?: "OneDrive ${accounts.size + 1}")
        }
        var odClientId by remember(seed?.accountId, isCreatingNew) { mutableStateOf(seed?.clientId.orEmpty()) }
        var odTenantId by remember(seed?.accountId, isCreatingNew) { mutableStateOf(seed?.tenantId.orEmpty()) }
        var odFolder by remember(seed?.accountId, isCreatingNew) { mutableStateOf(seed?.folderPath.orEmpty()) }
        val isSignedIn = seed?.isSignedIn == true

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0A0D))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { editingAccountId = null; isCreatingNew = false }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = odBlue)
                }
                Text(
                    if (isCreatingNew) "Add OneDrive Account" else label.ifBlank { "OneDrive Account" },
                    color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppleCard).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isSignedIn && seed != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF132A3A)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("Connected · ${seed.lastSyncCount} songs", color = Color(0xFF5AC8FA), fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            if (seed.userEmail.isNotBlank()) Text(seed.userEmail, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                        }
                    }

                    OutlinedTextField(
                        value = label, onValueChange = { label = it },
                        label = { Text("Account Name (e.g. College 1, Personal)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = odBlue, unfocusedBorderColor = AppleSeparator),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val odCidMask = rememberImportMaskController("od_client_id")
                    var showOdCid by remember { mutableStateOf(false) }
                    LaunchedEffect(odCidMask.autoRevealed) { if (odCidMask.autoRevealed) showOdCid = true }
                    OutlinedTextField(
                        value = odClientId, onValueChange = { odClientId = odCidMask.transformEdit(odClientId, it) },
                        visualTransformation = if ((!odCidMask.isLockedNow && showOdCid) || odClientId.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = if (!odCidMask.isLockedNow) {
                            {
                                IconButton(onClick = { showOdCid = !showOdCid }) {
                                    Icon(
                                        if (showOdCid) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        "Toggle Client ID",
                                        tint = AppleTextSecondary
                                    )
                                }
                            }
                        } else null,
                        label = { Text("Application (Client) ID") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = odBlue, unfocusedBorderColor = AppleSeparator),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val odTidMask = rememberImportMaskController("od_tenant_id")
                    var showOdTid by remember { mutableStateOf(false) }
                    LaunchedEffect(odTidMask.autoRevealed) { if (odTidMask.autoRevealed) showOdTid = true }
                    OutlinedTextField(
                        value = odTenantId, onValueChange = { odTenantId = odTidMask.transformEdit(odTenantId, it) },
                        visualTransformation = if ((!odTidMask.isLockedNow && showOdTid) || odTenantId.isBlank()) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = if (!odTidMask.isLockedNow) {
                            {
                                IconButton(onClick = { showOdTid = !showOdTid }) {
                                    Icon(
                                        if (showOdTid) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        "Toggle Tenant ID",
                                        tint = AppleTextSecondary
                                    )
                                }
                            }
                        } else null,
                        label = { Text("Directory (Tenant) ID") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = odBlue, unfocusedBorderColor = AppleSeparator),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = odFolder, onValueChange = { odFolder = it },
                        label = { Text("Music Folder Path (optional)") },
                        placeholder = { Text("e.g. Songs") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = odBlue, unfocusedBorderColor = AppleSeparator),
                        modifier = Modifier.fillMaxWidth()
                    )

                    oneDriveDevicePrompt?.takeIf { it.accountId == seed?.accountId || isCreatingNew }?.let { prompt ->
                        val odContext = LocalContext.current
                        val lifecycleOwner = LocalLifecycleOwner.current
                        val copyCodeReliably = {
                            val cm = odContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Microsoft Sign-In Code", prompt.userCode))
                            android.widget.Toast.makeText(
                                odContext,
                                "Code ${prompt.userCode} copied! Paste it on Microsoft's page",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                        DisposableEffect(lifecycleOwner, prompt.deviceCode) {
                            val observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_RESUME) {
                                    onCheckSignInNow()
                                }
                            }
                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF152836)).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Enter this code on Microsoft's sign-in page:", color = AppleTextSecondary, fontSize = 12.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(prompt.userCode, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                IconButton(onClick = copyCodeReliably) {
                                    Icon(Icons.Rounded.ContentCopy, "Copy code", tint = odBlue, modifier = Modifier.size(20.dp))
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(odBlue)
                                        .clickable {
                                            copyCodeReliably()
                                            // Wait briefly so Android commits the clipboard before opening Chrome!
                                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                                                { onOpenUrl(prompt.verificationUri) },
                                                200L
                                            )
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Copy & Open Sign-In", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(AppleCardElevated)
                                        .clickable(onClick = onCancelSignIn).padding(horizontal = 14.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Cancel", color = AppleTextSecondary, fontSize = 12.5.sp)
                                }
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF1E3F2C))
                                    .clickable(onClick = onCheckSignInNow)
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("I've Verified · Check Now", color = Color(0xFF30D158), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (!isSignedIn) {
                        Box(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(odBlue)
                                .clickable(enabled = !isOneDriveBusy) {
                                    odCidMask.commitUnlockOnSave()
                                    odTidMask.commitUnlockOnSave()
                                    val saved = onSaveAccount(seed?.accountId, label, odClientId, odTenantId, odFolder)
                                    editingAccountId = saved.accountId
                                    isCreatingNew = false
                                    onStartSignIn(saved.accountId)
                                }
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isOneDriveBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            else Text("Sign In with Microsoft", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    } else if (seed != null) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier.weight(1.3f).clip(RoundedCornerShape(22.dp)).background(odBlue)
                                    .clickable(enabled = !isOneDriveBusy) {
                                        odCidMask.commitUnlockOnSave()
                                        odTidMask.commitUnlockOnSave()
                                        onSaveAccount(seed.accountId, label, odClientId, odTenantId, odFolder)
                                        onSyncAccount(seed.accountId)
                                    }
                                    .padding(vertical = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isOneDriveBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                else Text("Save & Sync", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier.weight(0.7f).clip(RoundedCornerShape(22.dp)).background(AppleCardElevated)
                                    .clickable { onSignOutAccount(seed.accountId) }.padding(vertical = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Sign Out", color = AppleRed, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (!isCreatingNew && seed != null) {
                        Box(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppleCardElevated)
                                .clickable {
                                    onRemoveAccount(seed.accountId)
                                    editingAccountId = null
                                }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Remove Account", color = AppleRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    lastOneDriveMessage?.let { msg ->
                        Text(msg, color = Color(0xFF5AC8FA), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        return
    }

    // Main Multi-Account OneDrive Hub (shows how many accounts are connected + ALL synced songs in ONE place!)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0D))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = odBlue)
            }
            Text("OneDrive", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(odBlue)
                    .clickable { isCreatingNew = true }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Account", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Unified Summary Card (ALL connected accounts merged into ONE place!)
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppleCard).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudQueue, null, tint = odBlue, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "$connectedCount ${if (connectedCount == 1) "Account" else "Accounts"} Connected",
                            color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold
                        )
                        Text(
                            "$oneDriveSongsCount total songs pooled in one unified library",
                            color = AppleTextSecondary, fontSize = 12.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(odBlue)
                        .clickable(enabled = !isOneDriveBusy && connectedCount > 0, onClick = onSyncAll)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isOneDriveBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    else Text("Sync All OneDrive Accounts", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.weight(1.3f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1A3242))
                            .clickable(onClick = onOpenOneDriveSongs).padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (oneDriveSongsCount > 0) "Open All $oneDriveSongsCount Synced Songs" else "Open Synced OneDrive Songs",
                            color = Color(0xFF5AC8FA), fontSize = 13.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier.weight(0.5f).clip(RoundedCornerShape(14.dp)).background(AppleCardElevated)
                            .clickable(onClick = onClearOneDriveCache).padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, "Clear cache", tint = AppleRed, modifier = Modifier.size(19.dp))
                    }
                }
                lastOneDriveMessage?.let { msg ->
                    Text(msg, color = Color(0xFF5AC8FA), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            // Accounts List (tap any account to edit Client ID, Tenant ID, Folder, Sign In / Sync)
            Text(
                "LINKED ONEDRIVE ACCOUNTS",
                color = AppleTextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                modifier = Modifier.padding(start = 4.dp)
            )
            if (accounts.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppleCard)
                        .clickable { isCreatingNew = true }.padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No OneDrive accounts yet. Tap + Add Account to connect up to 3+ accounts!", color = AppleTextSecondary, fontSize = 13.sp)
                }
            } else {
                accounts.forEach { acc ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppleCard)
                            .clickable { editingAccountId = acc.accountId }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (acc.isSignedIn) odBlue.copy(alpha = 0.2f) else AppleCardElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CloudQueue, null, tint = if (acc.isSignedIn) odBlue else AppleTextSecondary, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(acc.label, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                when {
                                    acc.isSignedIn && acc.userEmail.isNotBlank() -> "${acc.userEmail} · ${acc.lastSyncCount} songs"
                                    acc.isSignedIn -> "Connected · ${acc.lastSyncCount} songs"
                                    else -> "Not signed in · Tap to set up"
                                },
                                color = if (acc.isSignedIn) Color(0xFF5AC8FA) else AppleTextSecondary,
                                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppleCard.copy(alpha = 0.7f)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Tips", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    "• Add multiple accounts to combine songs into one library.\n• Enter each account's folder name to sync, and enable Files.ReadWrite to upload.",
                    color = AppleTextSecondary, fontSize = 12.sp, lineHeight = 18.sp
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
