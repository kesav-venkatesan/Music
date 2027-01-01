package com.applemusicoffline.app.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.CastDevice
import com.applemusicoffline.app.data.CastUiState
import com.applemusicoffline.app.data.OnlineLyricCandidate
import com.applemusicoffline.app.data.OnlineLyricsDownloader
import com.applemusicoffline.app.data.Playlist
import com.applemusicoffline.app.data.PlaylistImportResult
import com.applemusicoffline.app.data.SleepTimerOption
import com.applemusicoffline.app.data.SmartMetadataScanner
import com.applemusicoffline.app.data.SmartScanProgress
import com.applemusicoffline.app.data.SmartScanResult
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.SongCredits
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

/**
 * Song More Actions Bottom Sheet matching Screenshots 4 & 6 exactly,
 * adapted strictly for offline local music files.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionsBottomSheet(
    song: Song,
    sleepTimer: SleepTimerOption,
    sleepTimerRemainingSec: Int?,
    isAiChecking: Boolean = false,
    onDismiss: () -> Unit,
    onAiCheck: () -> Unit,
    onManualCheck: () -> Unit,
    onEditMetadata: () -> Unit,
    onGoToAlbum: () -> Unit,
    onDownloadCloudSong: () -> Unit = {},
    onUploadToCloud: () -> Unit = {},
    allowCloudWrite: Boolean = true,
    onPin: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayLast: () -> Unit,
    onShareSong: () -> Unit,
    onShareLyrics: () -> Unit,
    onViewCredits: () -> Unit,
    onCreateLocalMix: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onToggleFavourite: () -> Unit,
    onToggleSuggestLess: () -> Unit,
    canDeleteCloud: Boolean = false,
    onDeleteDevice: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppleCard,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(top = 18.dp, bottom = 14.dp)
        ) {
            // Header row matching Screenshots 4 & 6
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArtwork(
                    uri = song.albumArtUri,
                    modifier = Modifier.size(60.dp),
                    shape = RoundedCornerShape(10.dp),
                    iconSize = 24.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(song.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.album, color = AppleTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(thickness = 0.5.dp, color = AppleSeparator.copy(alpha = 0.6f))
            Spacer(Modifier.height(4.dp))

            val isGlobalSearchStream = song.relativePath.startsWith("Telegram MTProto Stream", ignoreCase = true)

            if (isGlobalSearchStream) {
                // Global Search TDLib MTProto stream: clean single Download button (Local or Telegram Channel)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1A3242))
                        .clickable(onClick = onDownloadCloudSong)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Download, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Download", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Download to Local or Transfer to Telegram Channel",
                            color = AppleTextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            } else {
                // All other songs (Local, Telegram Channel, OneDrive): keep AI Check + Download/Upload intact!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppleRed.copy(alpha = 0.16f))
                        .clickable(enabled = !isAiChecking, onClick = onAiCheck)
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isAiChecking) {
                        CircularProgressIndicator(
                            color = AppleRed,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isAiChecking) "Checking Web, Wikipedia & AI…" else "AI Check & Fix Metadata",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Clean song title, fetch all singers, album artist, composer & Wikipedia cover",
                            color = AppleTextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (song.isCloudStream) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1A3242))
                            .clickable(onClick = onDownloadCloudSong)
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Download, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Download to Device", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (song.cloudProvider == "onedrive") "Save this OneDrive song offline (↓)"
                                else "Save this Telegram stream song offline (↓)",
                                color = AppleTextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    if (song.cloudProvider != "onedrive" && allowCloudWrite) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF132A3A))
                                .clickable(onClick = onUploadToCloud)
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.CloudUpload, null, tint = Color(0xFF0A84FF), modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Upload to OneDrive", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "Send straight from Telegram — no local download",
                                    color = AppleTextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                } else if (allowCloudWrite) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1A3242))
                            .clickable(onClick = onUploadToCloud)
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CloudUpload, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Upload to Cloud", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (song.sizeBytes > 20L * 1024L * 1024L) "OneDrive (100 MB+ FLAC)"
                                else "Send to Telegram or OneDrive",
                                color = AppleTextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }
            if (!isGlobalSearchStream) {
                SheetActionRow(Icons.Rounded.GraphicEq, "Manual Check (Language / Clip ID)…", onManualCheck)
                SheetActionRow(Icons.Rounded.Edit, "Edit Metadata & Cover…", onEditMetadata)
            }
            SheetActionRow(Icons.Rounded.Album, "Go to Album", onGoToAlbum)
            SheetActionRow(Icons.Rounded.PushPin, if (song.isPinned) "Unpin Song" else "Pin Song", onPin)
            SheetActionRow(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to a Playlist…", onAddToPlaylist)
            SheetActionRow(Icons.AutoMirrored.Rounded.QueueMusic, "Play Next", onPlayNext)
            SheetActionRow(Icons.AutoMirrored.Rounded.QueueMusic, "Play Last", onPlayLast)
            SheetActionRow(Icons.Rounded.Share, "Share Song", onShareSong)
            SheetActionRow(Icons.Rounded.FormatQuote, "Share Lyrics…", onShareLyrics)
            SheetActionRow(Icons.Rounded.Info, "View Credits", onViewCredits)
            SheetActionRow(Icons.Rounded.Radio, "Create Local Mix", onCreateLocalMix)

            val timerSub = when {
                sleepTimer == SleepTimerOption.END_OF_TRACK -> "End of Song"
                sleepTimerRemainingSec != null && sleepTimerRemainingSec > 0 ->
                    "${sleepTimerRemainingSec / 60}:${"%02d".format(sleepTimerRemainingSec % 60)}"
                else -> null
            }
            SheetActionRow(Icons.Rounded.DarkMode, "Sleep Timer", onOpenSleepTimer, trailing = timerSub)

            SheetActionRow(
                icon = if (song.isFavourite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                label = if (song.isFavourite) "Favourited" else "Favourite",
                onClick = onToggleFavourite,
                tint = if (song.isFavourite) AppleRed else Color.White
            )
            SheetActionRow(
                icon = Icons.Rounded.ThumbDown,
                label = if (song.suggestLess) "Undo Suggest Less" else "Suggest Less",
                onClick = onToggleSuggestLess,
                tint = if (song.suggestLess) AppleRed else Color.White
            )
            if (!song.isCloudStream || canDeleteCloud) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 20.dp),
                    thickness = 0.5.dp,
                    color = AppleSeparator.copy(alpha = 0.6f)
                )
                SheetActionRow(
                    Icons.Rounded.Delete,
                    when {
                        song.cloudProvider == "onedrive" -> "Delete from OneDrive…"
                        song.isCloudStream -> "Delete from Telegram & Firebase…"
                        else -> "Delete from Device…"
                    },
                    onDeleteDevice,
                    tint = AppleRed
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
    trailing: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
        Spacer(Modifier.width(18.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 17.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(trailing, color = AppleRed, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * TV Cast Bottom Sheet (DLNA/UPnP Smart TVs + Google Cast + Local Wi-Fi HTTP Server + System Cast Settings).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastToTvBottomSheet(
    castState: CastUiState,
    currentSong: Song?,
    onDismiss: () -> Unit,
    onRescan: () -> Unit,
    onSelectDevice: (CastDevice) -> Unit,
    onToggleTvPlayPause: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onDisconnect: () -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF121216),
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(40.dp)
                    .height(4.5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (castState.isCasting) AppleRed.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (castState.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                        contentDescription = null,
                        tint = if (castState.isCasting) AppleRed else Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Cast to TV & Speakers", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
                    Text(
                        castState.wifiIpAddress?.let { "Wi-Fi · $it" } ?: "Connect to Wi-Fi to cast",
                        color = AppleTextSecondary,
                        fontSize = 12.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF222228))
                        .clickable(onClick = onRescan),
                    contentAlignment = Alignment.Center
                ) {
                    if (castState.isScanning) {
                        CircularProgressIndicator(color = AppleRed, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, "Scan", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Active TV Remote Control Card
            castState.connectedDevice?.let { dev ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1C1C22))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Tv, null, tint = AppleRed, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                currentSong?.title ?: "Connected · ${dev.protocol.label}",
                                color = AppleTextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(AppleRed)
                                .clickable(onClick = onToggleTvPlayPause),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (castState.isPlayingOnTv) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                "Play/Pause TV",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.VolumeUp, null, tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Slider(
                            value = castState.tvVolume.toFloat(),
                            onValueChange = { onVolumeChange(it.toInt()) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = AppleRed),
                            modifier = Modifier.weight(1f)
                        )
                        Text("${castState.tvVolume}%", color = AppleTextSecondary, fontSize = 12.sp, modifier = Modifier.width(36.dp))
                    }
                    TextButton(onClick = onDisconnect, modifier = Modifier.align(Alignment.End)) {
                        Text("Stop Casting", color = AppleRed, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Speakers & Smart TVs Section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "SPEAKERS & TVS",
                    color = AppleTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(start = 4.dp)
                )
                if (castState.devices.isEmpty() && !castState.isScanning) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1C1C22))
                            .padding(16.dp)
                    ) {
                        Text(
                            castState.statusMessage?.takeIf { it.isNotBlank() }
                                ?: "No Smart TVs found on this Wi-Fi yet. Tap refresh to scan again.",
                            color = AppleTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1C1C22))
                    ) {
                        castState.devices.forEachIndexed { idx, device ->
                            val connected = castState.connectedDevice?.id == device.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectDevice(device) }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Tv, null, tint = if (connected) AppleRed else Color.White, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(device.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Text("${device.protocol.label} · ${device.subtitle}", color = AppleTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (connected) Icon(Icons.Rounded.Check, null, tint = AppleRed)
                            }
                            if (idx < castState.devices.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.07f), modifier = Modifier.padding(start = 50.dp))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1C1C22))
                    .clickable(onClick = onOpenSystemSettings)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Settings, null, tint = AppleTextSecondary, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(12.dp))
                Text("System Cast & Bluetooth Settings", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    active: SleepTimerOption,
    remainingSec: Int?,
    onSelect: (SleepTimerOption) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AppleCard) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text("Sleep Timer", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (remainingSec != null && remainingSec > 0) {
                Text(
                    "Stops in ${remainingSec / 60}:${"%02d".format(remainingSec % 60)}",
                    color = AppleRed,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            SleepTimerOption.entries.forEach { opt ->
                val selected = opt == active
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(opt) }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        opt.label,
                        color = if (selected) AppleRed else Color.White,
                        fontSize = 16.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) Icon(Icons.Rounded.Check, null, tint = AppleRed)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    song: Song,
    playlists: List<Playlist>,
    onSelectPlaylist: (Playlist) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AppleCard) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text("Add to a Playlist", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(song.title, color = AppleTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppleCardElevated)
                    .clickable(onClick = onCreateNew)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, null, tint = AppleRed)
                Spacer(Modifier.width(10.dp))
                Text("New Playlist…", color = AppleRed, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            if (playlists.isEmpty()) {
                Text("No playlists yet. Create one above!", color = AppleTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 18.dp))
            } else {
                playlists.forEach { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPlaylist(pl) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlbumArtwork(pl.artworkUri, modifier = Modifier.size(46.dp), shape = RoundedCornerShape(8.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pl.name, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                            Text("${pl.songCount} songs", color = AppleTextSecondary, fontSize = 12.5.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun CreateOrRenamePlaylistDialog(
    initialName: String = "",
    initialDescription: String = "",
    title: String = "New Playlist",
    confirmLabel: String = "Create",
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var desc by remember { mutableStateOf(initialDescription) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleCard,
        title = { Text(title, color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    )
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Description (optional)") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    )
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.ifBlank { "Untitled Playlist" }, desc) }) {
                Text(confirmLabel, color = AppleRed, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AppleTextSecondary) }
        }
    )
}

@Composable
fun SongCreditsDialog(credits: SongCredits, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleCard,
        title = { Text("Credits & File Info", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CreditRow("Title", credits.title)
                CreditRow("Artist", credits.artist)
                CreditRow("Album Artist", credits.albumArtist)
                CreditRow("Album", credits.album)
                credits.composer?.let { CreditRow("Composer / Writer", it) }
                CreditRow("Genre", credits.genre)
                credits.year?.let { CreditRow("Year", it) }
                credits.trackNumber?.let { CreditRow("Track #", it) }
                CreditRow("Duration", credits.duration)
                HorizontalDivider(color = AppleSeparator.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
                CreditRow("Format", credits.format)
                credits.bitrate?.let { CreditRow("Bitrate", it) }
                credits.sampleRate?.let { CreditRow("Sample Rate", it) }
                CreditRow("File Size", credits.fileSize)
                CreditRow("Folder", credits.folder)
                CreditRow("File Path", credits.filePath)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = AppleRed, fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun CreditRow(label: String, value: String) {
    Column {
        Text(label.uppercase(), color = AppleTextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Text(value, color = Color.White, fontSize = 14.sp)
    }
}

@Composable
fun PlaylistImportResultDialog(result: PlaylistImportResult, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleCard,
        title = { Text("Playlist Imported", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("\"${result.playlistName}\"", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Matched ${result.matchedCount} of ${result.totalEntries} tracks to offline songs on your device.",
                    color = AppleTextSecondary,
                    fontSize = 13.5.sp
                )
                if (result.unmatchedNames.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Not found on device:", color = AppleRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    result.unmatchedNames.take(5).forEach {
                        Text("• $it", color = AppleTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK", color = AppleRed, fontWeight = FontWeight.Bold) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineLyricsPickerSheet(
    song: Song,
    candidates: List<OnlineLyricCandidate>,
    onSelect: (OnlineLyricCandidate, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val songLang = remember(song.id, song.genre, song.album) { OnlineLyricsDownloader.detectSongLanguage(song) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppleCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text("Choose Lyrics to Save Offline", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                buildString {
                    append("For \"${song.title}\" · ${song.artist}")
                    songLang?.let { append(" · $it") }
                },
                color = AppleTextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (songLang != null && !songLang.equals("English", ignoreCase = true)) {
                    "Downloads $songLang lyrics in English letters automatically"
                } else {
                    "Always saves lyrics in English/Latin letters"
                },
                color = Color(0xFF4BA3FF),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.height(12.dp))
            LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                items(candidates, key = { it.id }) { item ->
                    val hasIndic = item.needsTransliteration
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(item, hasIndic) }
                            .padding(vertical = 10.dp, horizontal = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.trackName,
                                color = Color.White,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (item.matchesSongLanguage && songLang != null) {
                                Text(
                                    songLang.uppercase(),
                                    color = Color(0xFF4CD964),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .padding(end = 5.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1A3A24))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (item.hasSynced) {
                                Text(
                                    "SYNCED",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(AppleRed)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            buildString {
                                append(item.artistName)
                                if (item.albumName.isNotBlank()) append(" · ${item.albumName}")
                                if (item.durationSec > 0) append(" · ${item.durationSec / 60}:${"%02d".format(item.durationSec % 60)}")
                            },
                            color = AppleTextSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            when {
                                hasIndic -> "${item.detectedLanguage} script → Save as English-letter ${item.detectedLanguage} lyrics"
                                item.scriptMismatch -> "Different language (${item.detectedLanguage})"
                                else -> "English/Latin letters ✓"
                            },
                            color = when {
                                hasIndic -> Color(0xFF4BA3FF)
                                item.scriptMismatch -> Color(0xFFFFB74D)
                                else -> Color(0xFF4CD964)
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = AppleSeparator.copy(alpha = 0.5f))
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/**
 * Smart AI Metadata Scan Bottom Sheet:
 * - Free Google Gemini models ONLY (gemini-2.0-flash, fallback gemini-1.5-flash)
 * - Web search + official Wikipedia movie image/director/composer replacement
 * - Scan All Songs OR Select Specific Songs checklist
 * - Automatically strips "(Movie Name)" from song titles when enabled
 */
@Composable
fun UploadToCloudDialog(
    song: Song,
    inTelegram: Boolean,
    telegramUpgradeNote: String? = null,
    inOneDrive: Boolean,
    oneDriveAccounts: List<com.applemusicoffline.app.data.OneDriveAccount> = emptyList(),
    isCheckingOneDrive: Boolean = false,
    isUploading: Boolean,
    onUploadTelegram: () -> Unit,
    onUploadOneDrive: (accountId: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val tgParts = com.applemusicoffline.app.data.TelegramChannelStore.estimateChunkCount(song.sizeBytes)
    val mbLabel = "%.1f MB".format(song.sizeBytes / (1024.0 * 1024.0))
    val signedInOdAccounts = remember(oneDriveAccounts) { oneDriveAccounts.filter { it.isSignedIn } }
    var showAccountPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isUploading) onDismiss() },
        containerColor = AppleCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CloudUpload, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (showAccountPicker) "Choose OneDrive Account" else "Upload to Cloud",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "\"${song.title}\" · $mbLabel",
                    color = AppleTextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (showAccountPicker) {
                    signedInOdAccounts.forEach { acc ->
                        val shortName = acc.label.ifBlank { acc.userDisplayName.ifBlank { "OneDrive" } }
                        val shortEmail = acc.userEmail.trim()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF132A3A))
                                .clickable(enabled = !isUploading) { onUploadOneDrive(acc.accountId) }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.CloudQueue, null, tint = Color(0xFF28A8EA), modifier = Modifier.size(21.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    shortName,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (shortEmail.isNotBlank()) {
                                    Text(
                                        shortEmail,
                                        color = AppleTextSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    if (!song.isCloudStream) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (inTelegram) AppleCardElevated.copy(alpha = 0.6f) else Color(0xFF1A3242))
                                .clickable(enabled = !isUploading, onClick = onUploadTelegram)
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Forum, null, tint = Color(0xFF38A7E5), modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (!telegramUpgradeNote.isNullOrBlank()) "Upgrade in Telegram Channel" else "Telegram Channel",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    when {
                                        !telegramUpgradeNote.isNullOrBlank() && tgParts > 1 ->
                                            "$telegramUpgradeNote · Splits into $tgParts parts"
                                        !telegramUpgradeNote.isNullOrBlank() ->
                                            "$telegramUpgradeNote · Replaces old ID"
                                        inTelegram -> "Already present (same or higher quality)"
                                        tgParts > 1 -> "Auto-splits into $tgParts parts (18 MB each) · Rejoins in app"
                                        else -> "Direct audio · Private Channel"
                                    },
                                    color = when {
                                        !telegramUpgradeNote.isNullOrBlank() -> Color(0xFF30D158)
                                        inTelegram -> Color(0xFFFF9F0A)
                                        tgParts > 1 -> Color(0xFF5AC8FA)
                                        else -> AppleTextSecondary
                                    },
                                    fontSize = 11.5.sp
                                )
                            }
                            if (inTelegram) Icon(Icons.Rounded.Check, null, tint = Color(0xFFFF9F0A), modifier = Modifier.size(18.dp))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (inOneDrive && signedInOdAccounts.size <= 1) AppleCardElevated.copy(alpha = 0.6f) else Color(0xFF132A3A))
                            .clickable(enabled = !isUploading) {
                                if (signedInOdAccounts.size > 1) {
                                    showAccountPicker = true
                                } else {
                                    onUploadOneDrive(signedInOdAccounts.firstOrNull()?.accountId)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CloudQueue, null, tint = Color(0xFF28A8EA), modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("OneDrive Cloud", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                when {
                                    signedInOdAccounts.size > 1 -> "Choose account (${signedInOdAccounts.size} connected)"
                                    isCheckingOneDrive -> "Checking OneDrive live…"
                                    inOneDrive -> "Present in OneDrive · Tap to re-check"
                                    signedInOdAccounts.size == 1 -> {
                                        val a = signedInOdAccounts.first()
                                        if (a.userEmail.isNotBlank()) "${a.label} · ${a.userEmail}" else a.label
                                    }
                                    else -> "Supports 100 MB+ lossless FLAC"
                                },
                                color = if (!isCheckingOneDrive && inOneDrive && signedInOdAccounts.size <= 1) Color(0xFFFF9F0A) else AppleTextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        when {
                            signedInOdAccounts.size > 1 -> Icon(Icons.Rounded.ChevronRight, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(18.dp))
                            isCheckingOneDrive -> CircularProgressIndicator(
                                color = Color(0xFF5AC8FA),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            inOneDrive -> Icon(Icons.Rounded.Check, null, tint = Color(0xFFFF9F0A), modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (isUploading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = Color(0xFF5AC8FA), strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Text("Uploading audio… please wait", color = AppleTextSecondary, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                enabled = !isUploading,
                onClick = {
                    if (showAccountPicker) showAccountPicker = false else onDismiss()
                }
            ) {
                Text(if (showAccountPicker) "Back" else "Cancel", color = AppleTextSecondary)
            }
        }
    )
}

@Composable
fun AiUndoFloatingBanner(
    banner: com.applemusicoffline.app.ui.AiUndoBannerState?,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = banner != null,
        enter = androidx.compose.animation.slideInVertically(
            initialOffsetY = { it * 2 },
            animationSpec = androidx.compose.animation.core.tween(260)
        ) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
        exit = androidx.compose.animation.slideOutVertically(
            targetOffsetY = { it * 2 },
            animationSpec = androidx.compose.animation.core.tween(240)
        ) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)),
        modifier = modifier
    ) {
        val current = banner ?: return@AnimatedVisibility
        val progress = remember(current.id) { androidx.compose.animation.core.Animatable(1f) }
        androidx.compose.runtime.LaunchedEffect(current.id) {
            progress.snapTo(1f)
            progress.animateTo(
                targetValue = 0f,
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = current.durationMs.toInt(),
                    easing = androidx.compose.animation.core.LinearEasing
                )
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1F1F26))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = current.message,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppleRed)
                        .clickable(onClick = onUndo)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("UNDO", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                androidx.compose.material3.IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Rounded.Close, "Close", tint = AppleTextSecondary, modifier = Modifier.size(17.dp))
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(AppleRed)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartScanBottomSheet(
    songs: List<Song>,
    geminiApiKey: String,
    selectedGeminiModel: String,
    availableGeminiModels: List<String>,
    isRefreshingModels: Boolean,
    progress: SmartScanProgress,
    results: List<SmartScanResult>,
    aiQueueJobs: List<com.applemusicoffline.app.data.AiQueueJob> = emptyList(),
    aiChangeHistory: List<com.applemusicoffline.app.data.AiChangeHistoryEntry> = emptyList(),
    onClearFinishedQueue: () -> Unit = {},
    onCancelQueueJob: (Long) -> Unit = {},
    onRetryQueueJob: (Long) -> Unit = {},
    onRetryHistoryEntry: (com.applemusicoffline.app.data.AiChangeHistoryEntry) -> Unit = {},
    onOpenQueueJobDetail: (com.applemusicoffline.app.data.AiQueueJob) -> Unit = {},
    onOpenHistoryDetail: (com.applemusicoffline.app.data.AiChangeHistoryEntry) -> Unit = {},
    onClearAiHistory: () -> Unit = {},
    undoBanner: com.applemusicoffline.app.ui.AiUndoBannerState? = null,
    onUndoAi: () -> Unit = {},
    onDismissUndo: () -> Unit = {},
    onSaveApiKey: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onStartScan: (List<Song>, Boolean, Boolean, Boolean) -> Unit,
    onCancelScan: () -> Unit,
    onRevertAll: () -> Unit,
    onDismiss: () -> Unit
) {
    var showModelMenu by remember { mutableStateOf(false) }
    val fmt = remember { java.text.SimpleDateFormat("MMM d, h:mm a", java.util.Locale.getDefault()) }
    val activeQueueCount = aiQueueJobs.count {
        it.status == com.applemusicoffline.app.data.AiJobStatus.QUEUED ||
            it.status == com.applemusicoffline.app.data.AiJobStatus.RUNNING
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppleCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            // 1. Clean Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(AppleRed.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI Queue & Scan History", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (activeQueueCount > 0) "$activeQueueCount active · ${aiChangeHistory.size}/300 history saved"
                        else "${aiChangeHistory.size}/300 history saved · API key is in Settings",
                        color = AppleTextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 2. Gemini Model Dropdown placed right at the TOP (no API key box, no Scan All, no picker!)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppleCardElevated)
                            .clickable { showModelMenu = true }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectedGeminiModel == SmartMetadataScanner.MODEL_AUTO) {
                                "Model: Auto (Free Models)"
                            } else "Model: $selectedGeminiModel",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Rounded.ArrowDropDown, null, tint = Color.White)
                    }
                    DropdownMenu(
                        expanded = showModelMenu,
                        onDismissRequest = { showModelMenu = false },
                        containerColor = AppleCardElevated
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Auto (Try Free Models)",
                                    color = if (selectedGeminiModel == SmartMetadataScanner.MODEL_AUTO) AppleRed else Color.White,
                                    fontWeight = if (selectedGeminiModel == SmartMetadataScanner.MODEL_AUTO) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                showModelMenu = false
                                onSelectModel(SmartMetadataScanner.MODEL_AUTO)
                            }
                        )
                        availableGeminiModels.forEach { modelId ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        modelId,
                                        color = if (selectedGeminiModel == modelId) AppleRed else Color.White,
                                        fontWeight = if (selectedGeminiModel == modelId) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    showModelMenu = false
                                    onSelectModel(modelId)
                                }
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleCardElevated)
                        .clickable(enabled = !isRefreshingModels, onClick = onRefreshModels),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRefreshingModels) {
                        CircularProgressIndicator(color = AppleRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, "Refresh models", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Single safe, fast LazyColumn (NO nested LazyColumn inside verticalScroll -> zero crashes!)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // LIVE AI QUEUE SECTION
                if (aiQueueJobs.isNotEmpty()) {
                    item(key = "hdr_queue") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (activeQueueCount > 0) "IN QUEUE ($activeQueueCount active)" else "QUEUE (${aiQueueJobs.size})",
                                color = AppleTextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Clear finished",
                                color = AppleRed,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onClearFinishedQueue)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    items(aiQueueJobs, key = { "qj_${it.id}" }) { job ->
                        val statusColor = when (job.status) {
                            com.applemusicoffline.app.data.AiJobStatus.DONE -> Color(0xFF4CD964)
                            com.applemusicoffline.app.data.AiJobStatus.AWAITING_APPROVAL -> Color(0xFFFFB74D)
                            com.applemusicoffline.app.data.AiJobStatus.RUNNING -> Color(0xFF5AC8FA)
                            com.applemusicoffline.app.data.AiJobStatus.QUEUED -> AppleTextSecondary
                            com.applemusicoffline.app.data.AiJobStatus.LIMIT_HIT -> Color(0xFFFFB74D)
                            com.applemusicoffline.app.data.AiJobStatus.FAILED -> AppleRed
                        }
                        val canRetry = job.status == com.applemusicoffline.app.data.AiJobStatus.FAILED ||
                            job.status == com.applemusicoffline.app.data.AiJobStatus.LIMIT_HIT
                        val isActive = job.status == com.applemusicoffline.app.data.AiJobStatus.QUEUED ||
                            job.status == com.applemusicoffline.app.data.AiJobStatus.RUNNING

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppleCardElevated)
                                .clickable { onOpenQueueJobDetail(job) }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (job.status == com.applemusicoffline.app.data.AiJobStatus.RUNNING) {
                                CircularProgressIndicator(
                                    color = statusColor,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = when (job.status) {
                                        com.applemusicoffline.app.data.AiJobStatus.DONE -> Icons.Rounded.Check
                                        com.applemusicoffline.app.data.AiJobStatus.LIMIT_HIT -> Icons.Rounded.Warning
                                        com.applemusicoffline.app.data.AiJobStatus.FAILED -> Icons.Rounded.Close
                                        else -> Icons.Rounded.Schedule
                                    },
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                // Clean "OLD → NEW" summary only (tap row for full details & feedback re-run!)
                                val newName = job.changeSummary
                                    ?.substringAfter("→ ")
                                    ?.substringBefore(" (")
                                    ?.trim()
                                    ?.takeIf { it.isNotBlank() }
                                Text(
                                    if (newName != null && !newName.equals(job.songTitle, ignoreCase = true)) {
                                        "${job.songTitle.take(26)}${if (job.songTitle.length > 26) "…" else ""} → $newName"
                                    } else {
                                        newName ?: job.songTitle
                                    },
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    when {
                                        !job.errorCode.isNullOrBlank() -> "${job.errorCode} · ${job.errorMessage.orEmpty()}"
                                        job.status == com.applemusicoffline.app.data.AiJobStatus.DONE ->
                                            if (job.embeddedInFile) "Done · Inside File ✓ · Tap for details" else "Done · Tap for details"
                                        else -> job.stepText
                                    },
                                    color = if (!job.errorCode.isNullOrBlank()) Color(0xFFFFD180) else statusColor.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            if (job.status == com.applemusicoffline.app.data.AiJobStatus.AWAITING_APPROVAL) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color(0xFFFFB74D))
                                        .clickable { onOpenQueueJobDetail(job) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text("Review", color = Color.Black, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            } else if (canRetry) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(AppleRed)
                                        .clickable { onRetryQueueJob(job.id) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text("Retry", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    job.mode.label,
                                    color = Color.White,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (job.mode == com.applemusicoffline.app.data.AiJobMode.DEEP_AI) AppleRed.copy(alpha = 0.55f)
                                            else Color(0xFF28506B)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (isActive) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Cancel",
                                    tint = AppleTextSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .clickable { onCancelQueueJob(job.id) }
                                )
                            }
                        }
                    }
                }

                // PERSISTENT AI HISTORY SECTION (UP TO 300 ENTRIES!)
                item(key = "hdr_hist") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = if (aiQueueJobs.isNotEmpty()) 10.dp else 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "HISTORY (${aiChangeHistory.size} / 300)",
                            color = AppleTextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (aiChangeHistory.isNotEmpty()) {
                            Text(
                                "Clean",
                                color = AppleRed,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onClearAiHistory)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (aiChangeHistory.isEmpty() && aiQueueJobs.isEmpty()) {
                    item(key = "empty_all") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AppleCardElevated.copy(alpha = 0.55f))
                                .padding(vertical = 28.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "No AI tasks yet.\nOpen any song's ⋮ menu → AI Check to queue Metadata or Deep AI analysis.",
                                color = AppleTextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                } else {
                    itemsIndexed(aiChangeHistory, key = { idx, it -> "hist_${idx}_${it.id}" }) { _, entry ->
                        val hasError = entry.isError || !entry.errorCode.isNullOrBlank()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppleCardElevated.copy(alpha = if (hasError) 0.85f else 0.68f))
                                .clickable { onOpenHistoryDetail(entry) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    if (entry.originalTitle.equals(entry.newTitle, ignoreCase = true)) {
                                        entry.newTitle
                                    } else {
                                        "${entry.originalTitle.take(22)}${if (entry.originalTitle.length > 22) "…" else ""} → ${entry.newTitle}"
                                    },
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        if (hasError) {
                                            entry.errorCode?.let { append("$it · ") }
                                            append(entry.changesText)
                                        } else {
                                            if (entry.embeddedInFile) append("Inside File ✓")
                                            else append(entry.mode)
                                            if (entry.timestampMs > 0L) {
                                                append(" · ${runCatching { fmt.format(java.util.Date(entry.timestampMs)) }.getOrDefault("")}")
                                            }
                                        }
                                    },
                                    color = when {
                                        hasError -> Color(0xFFFFD180)
                                        entry.embeddedInFile -> Color(0xFF4CD964)
                                        else -> AppleTextSecondary
                                    },
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (hasError) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(AppleRed)
                                        .clickable { onRetryHistoryEntry(entry) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text("Try Again", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    entry.mode,
                                    color = AppleTextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            AiUndoFloatingBanner(
                banner = undoBanner,
                onUndo = onUndoAi,
                onDismiss = onDismissUndo,
                modifier = Modifier.padding(top = 8.dp)
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun AiApprovalPreviewDialog(
    approval: com.applemusicoffline.app.data.PendingAiApproval,
    onApprove: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit
) {
    val ov = approval.proposedOverride
    val coverUri = remember(approval.stagedArtPath, approval.song.albumArtUri) {
        val staged = approval.stagedArtPath
        if (!staged.isNullOrBlank() && java.io.File(staged).exists()) {
            android.net.Uri.fromFile(java.io.File(staged))
        } else approval.song.albumArtUri
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Approve Fetched Data?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("${approval.mode} · ${approval.modelUsed}", color = AppleTextSecondary, fontSize = 11.sp)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Formatted preview box exactly matching requested layout (Song - From "Movie" / Artists / Song (From "Movie"))
                if (approval.formattedPreview.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1A222B))
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        AlbumArtwork(
                            uri = coverUri,
                            modifier = Modifier.size(56.dp),
                            shape = RoundedCornerShape(8.dp),
                            iconSize = 22.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            approval.formattedPreview,
                            color = Color.White,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Clean structured breakdown
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleCardElevated)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("NEW METADATA (NOT SAVED YET)", color = Color(0xFFFFB74D), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                    CreditRow("Song Name", ov.customTitle.orEmpty().ifBlank { approval.song.title })
                    if (!ov.customArtist.isNullOrBlank()) CreditRow("Artists", ov.customArtist)
                    if (!ov.customAlbum.isNullOrBlank()) CreditRow("Movie / Album", ov.customAlbum)
                    if (!ov.customComposer.isNullOrBlank()) CreditRow("Music Director", ov.customComposer)
                    if (!ov.customDirector.isNullOrBlank()) CreditRow("Film Director", ov.customDirector)
                    if (!ov.customGenre.isNullOrBlank()) CreditRow("Language / Genre", ov.customGenre)
                    ov.customYear?.takeIf { it > 0 }?.let { CreditRow("Year", it.toString()) }
                }

                // Current data reminder
                Text(
                    "Current: ${approval.song.title} · ${approval.song.album.ifBlank { "No Album" }}",
                    color = AppleTextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!approval.rateLimitNote.isNullOrBlank()) {
                    Text(approval.rateLimitNote, color = Color(0xFFFFB74D), fontSize = 11.5.sp, lineHeight = 15.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onApprove) {
                Text("Approve & Save", color = Color(0xFF4CD964), fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDiscard) {
                Text("Discard", color = AppleRed, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun AiHistoryDetailFullScreen(
    entry: com.applemusicoffline.app.data.AiChangeHistoryEntry,
    song: Song?,
    onRestorePrevious: () -> Unit = {},
    onRerunDeepAi: (String) -> Unit,
    onRerunMetadataAi: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var correctionNote by remember(entry.id) { mutableStateOf("") }
    val fmt = remember { java.text.SimpleDateFormat("MMM d, yyyy · h:mm a", java.util.Locale.getDefault()) }
    val hasPrevSnapshot = !entry.isError && (
        entry.prevTitle.isNotBlank() ||
            entry.prevArtist.isNotBlank() ||
            entry.prevAlbum.isNotBlank() ||
            entry.prevComposer.isNotBlank() ||
            entry.hadPrevOverride
        )
    val prevArtUri = remember(entry.prevArtBackupPath) {
        if (entry.prevArtBackupPath.isNotBlank() && java.io.File(entry.prevArtBackupPath).exists()) {
            android.net.Uri.fromFile(java.io.File(entry.prevArtBackupPath))
        } else android.net.Uri.EMPTY
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(AppleCardElevated)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, "Close", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("AI Change Details", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    buildString {
                        append(entry.mode)
                        entry.modelUsed?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                        if (entry.timestampMs > 0L) append(" · ${runCatching { fmt.format(java.util.Date(entry.timestampMs)) }.getOrDefault("")}")
                    },
                    color = AppleTextSecondary,
                    fontSize = 11.5.sp
                )
            }
        }

        // Cover art + Before -> After card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AppleCard)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumArtwork(
                uri = song?.albumArtUri ?: android.net.Uri.EMPTY,
                modifier = Modifier.size(68.dp),
                shape = RoundedCornerShape(12.dp),
                iconSize = 28.dp
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("BEFORE", color = AppleTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                Text(entry.prevTitle.ifBlank { entry.originalTitle }, color = AppleTextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("AFTER", color = AppleRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                Text(entry.newTitle, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }

        // Error banner if this entry had an error
        if (entry.isError || !entry.errorCode.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF422814))
                    .padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Rounded.Warning, null, tint = Color(0xFFFFB74D), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(entry.errorCode ?: "Error", color = Color(0xFFFFB74D), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(entry.changesText, color = Color(0xFFFFD180), fontSize = 12.5.sp, lineHeight = 17.sp)
                }
            }
        } else {
            // PREVIOUS METADATA SNAPSHOT + One-Tap Restore Button!
            if (hasPrevSnapshot) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1A222B))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "PREVIOUS METADATA (SAVED)",
                                color = Color(0xFF5AC8FA),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp
                            )
                            if (entry.prevSource.isNotBlank()) {
                                Text("Source: ${entry.prevSource}", color = AppleTextSecondary, fontSize = 11.sp)
                            }
                        }
                        if (prevArtUri != android.net.Uri.EMPTY) {
                            AlbumArtwork(
                                uri = prevArtUri,
                                modifier = Modifier.size(42.dp),
                                shape = RoundedCornerShape(8.dp),
                                iconSize = 18.dp
                            )
                        }
                    }
                    if (entry.prevTitle.isNotBlank()) CreditRow("Previous Title", entry.prevTitle)
                    if (entry.prevArtist.isNotBlank()) CreditRow("Previous Artists", entry.prevArtist)
                    if (entry.prevAlbumArtist.isNotBlank()) CreditRow("Previous Album Artist", entry.prevAlbumArtist)
                    if (entry.prevAlbum.isNotBlank()) CreditRow("Previous Movie / Album", entry.prevAlbum)
                    if (entry.prevComposer.isNotBlank()) CreditRow("Previous Composer", entry.prevComposer)
                    if (entry.prevDirector.isNotBlank()) CreditRow("Previous Director", entry.prevDirector)
                    if (entry.prevGenre.isNotBlank()) CreditRow("Previous Genre / Language", entry.prevGenre)
                    if (entry.prevYear > 0) CreditRow("Previous Year", entry.prevYear.toString())

                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (entry.restored) Color(0xFF21402B) else Color(0xFF1F6FA3))
                            .clickable(enabled = song != null && !entry.restored, onClick = onRestorePrevious)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (entry.restored) Icons.Rounded.Check else Icons.Rounded.History,
                                null,
                                tint = if (entry.restored) Color(0xFF4CD964) else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (entry.restored) "Previous Data Restored ✓" else "Restore Previous Data",
                                color = if (entry.restored) Color(0xFF4CD964) else Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Full clean metadata breakdown card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppleCard)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("NEW METADATA SAVED", color = AppleTextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                CreditRow("Title", entry.newTitle)
                val artistText = entry.newArtist.ifBlank { song?.artist.orEmpty() }
                if (artistText.isNotBlank()) CreditRow("Artists / Singers", artistText)
                val aaText = entry.newAlbumArtist.ifBlank { song?.albumArtist.orEmpty() }
                if (aaText.isNotBlank()) CreditRow("Album Artist", aaText)
                val albText = entry.newAlbum.ifBlank { song?.album.orEmpty() }
                if (albText.isNotBlank()) CreditRow("Movie / Album", albText)
                if (entry.newComposer.isNotBlank()) CreditRow("Music Director / Composer", entry.newComposer)
                if (entry.newDirector.isNotBlank()) CreditRow("Film Director", entry.newDirector)
                val genText = entry.newGenre.ifBlank { song?.genre.orEmpty() }
                if (genText.isNotBlank()) CreditRow("Genre / Language", genText)
                val yr = if (entry.newYear > 0) entry.newYear else (song?.year ?: 0)
                if (yr > 0) CreditRow("Year", yr.toString())
                CreditRow(
                    "Storage",
                    if (entry.embeddedInFile) "Written directly inside audio file ✓" else "Saved in app library"
                )
            }
        }

        // Optional Correction Feedback -> Re-run Deep AI or Metadata AI right from here!
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AppleCard)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "NOT RIGHT? RUN AI AGAIN",
                color = AppleTextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp
            )
            OutlinedTextField(
                value = correctionNote,
                onValueChange = { correctionNote = it },
                label = { Text("Tell AI what to fix (optional)") },
                placeholder = { Text("e.g. Not this movie — correct movie is Ayogya, artist is Anirudh, Tamil") },
                minLines = 2,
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
                    .clip(RoundedCornerShape(24.dp))
                    .background(AppleRed)
                    .clickable(enabled = song != null) { onRerunDeepAi(correctionNote) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Trim & Run Deep AI Again", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(AppleCardElevated)
                    .clickable(enabled = song != null) { onRerunMetadataAi(correctionNote) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Run Metadata AI Again (Fast)", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ScanCheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(checkedColor = AppleRed)
        )
        Text(label, color = Color.White, fontSize = 13.5.sp)
    }
}

@Composable
fun AiCheckModeChooserDialog(
    song: Song,
    hasGeminiKey: Boolean,
    onMetadataOnly: (songName: String, movieOrAlbum: String, artistOrLang: String) -> Unit,
    onAnalyzeAudio: (songName: String, movieOrAlbum: String, artistOrLang: String) -> Unit,
    onDismiss: () -> Unit
) {
    var songName by remember(song.id) { mutableStateOf("") }
    var movieOrAlbum by remember(song.id) { mutableStateOf("") }
    var artistOrLang by remember(song.id) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("AI Check & Fix Metadata", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Current: \"${song.title}\"",
                    color = AppleTextSecondary,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Structured exact override fields — fixes the vague single-box bug!
                OutlinedTextField(
                    value = songName,
                    onValueChange = { songName = it },
                    label = { Text("Song Name (optional)") },
                    placeholder = { Text("e.g. God Mode") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = movieOrAlbum,
                    onValueChange = { movieOrAlbum = it },
                    label = { Text("Movie / Album (optional)") },
                    placeholder = { Text("e.g. Garbha") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = artistOrLang,
                    onValueChange = { artistOrLang = it },
                    label = { Text("Singer / Language (optional)") },
                    placeholder = { Text("e.g. Anirudh, Tamil") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Fill only what you know. Any field you type is locked accurately and used to fetch the exact singers, album artist, composer & HD cover from scratch.",
                    color = AppleTextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 14.5.sp
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppleCardElevated)
                        .clickable { onMetadataOnly(songName.trim(), movieOrAlbum.trim(), artistOrLang.trim()) }
                        .padding(14.dp)
                ) {
                    Text("Metadata Only (Fast)", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Uses your exact fields + Web/iTunes/Wikipedia to fetch singers, album artist, composer & HD movie cover.",
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppleRed.copy(alpha = 0.16f))
                        .clickable { onAnalyzeAudio(songName.trim(), movieOrAlbum.trim(), artistOrLang.trim()) }
                        .padding(14.dp)
                ) {
                    Text("Analyze Song Audio (Deep AI)", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Pick a section to trim first, preview it, then tap OK so Free Gemini AI analyzes that clip + your fields for exact song, movie & TRUE language.",
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                    if (!hasGeminiKey) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Requires your free Gemini API key (Home → ✨ Smart AI Scan).",
                            color = Color(0xFFFFB74D),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AppleTextSecondary) }
        }
    )
}

/**
 * Full Manual Metadata Editor + Cover Artwork Picker (Gallery, Wikipedia/iTunes Search, Google Images, or Image URL).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditMetadataBottomSheet(
    song: Song,
    existingOverride: com.applemusicoffline.app.data.StoredSongOverride?,
    pendingCustomArtPath: String?,
    onPickFromGallery: () -> Unit,
    onOpenWikiImageSearch: (String) -> Unit,
    onOpenGoogleImages: (String) -> Unit,
    onApplyImageUrl: (String) -> Unit,
    onSave: (title: String, artist: String, albumArtist: String, album: String, composer: String, director: String, genre: String, year: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(song.id) { mutableStateOf(existingOverride?.customTitle ?: song.title) }
    var artist by remember(song.id) { mutableStateOf(existingOverride?.customArtist ?: song.artist) }
    var albumArtist by remember(song.id) { mutableStateOf(existingOverride?.customAlbumArtist ?: song.albumArtist) }
    var album by remember(song.id) { mutableStateOf(existingOverride?.customAlbum ?: song.album) }
    var composer by remember(song.id) { mutableStateOf(existingOverride?.customComposer.orEmpty()) }
    var director by remember(song.id) { mutableStateOf(existingOverride?.customDirector.orEmpty()) }
    var genre by remember(song.id) { mutableStateOf(existingOverride?.customGenre ?: song.genre) }
    var year by remember(song.id) { mutableStateOf((existingOverride?.customYear ?: song.year.takeIf { it > 0 })?.toString().orEmpty()) }
    var imageUrlDraft by remember { mutableStateOf("") }
    var showCoverOptions by remember { mutableStateOf(false) }

    val previewUri = remember(pendingCustomArtPath, song.albumArtUri) {
        pendingCustomArtPath?.let { p ->
            val f = java.io.File(p)
            if (f.exists()) android.net.Uri.fromFile(f) else song.albumArtUri
        } ?: song.albumArtUri
    }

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
            Text("Edit Metadata & Cover", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)

            // Tappable Cover Art preview
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPickFromGallery() },
                    contentAlignment = Alignment.Center
                ) {
                    AlbumArtwork(uri = previewUri, modifier = Modifier.size(84.dp), shape = RoundedCornerShape(12.dp))
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Change", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallActionPill(Icons.Rounded.Image, "Gallery", onPickFromGallery, Modifier.weight(1f))
                        SmallActionPill(Icons.Rounded.Search, "Wiki/HD", {
                            onOpenWikiImageSearch(album.ifBlank { title })
                        }, Modifier.weight(1f))
                    }
                    SmallActionPill(Icons.Rounded.OpenInBrowser, "Open Google Images", {
                        onOpenGoogleImages("${album.ifBlank { title }} movie poster")
                    }, Modifier.fillMaxWidth())
                }
            }

            // Paste direct image URL box (copy image link from Google/Wikipedia!)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = imageUrlDraft,
                    onValueChange = { imageUrlDraft = it },
                    label = { Text("Paste Image URL (from Google / Wiki)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    enabled = imageUrlDraft.startsWith("http", ignoreCase = true),
                    onClick = { onApplyImageUrl(imageUrlDraft); imageUrlDraft = "" }
                ) {
                    Text("Use", color = if (imageUrlDraft.startsWith("http", true)) AppleRed else AppleTextSecondary, fontWeight = FontWeight.Bold)
                }
            }

            EditMetaField("Song Title", title) { title = it }
            EditMetaField("Artists / Singers", artist) { artist = it }
            EditMetaField("Album Artist", albumArtist) { albumArtist = it }
            EditMetaField("Movie / Album", album) { album = it }
            EditMetaField("Composer / Music Director", composer) { composer = it }
            EditMetaField("Film Director", director) { director = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { EditMetaField("Genre / Language", genre) { genre = it } }
                Box(Modifier.width(100.dp)) { EditMetaField("Year", year) { year = it } }
            }

            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(AppleCardElevated)
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Cancel", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(AppleRed)
                        .clickable { onSave(title, artist, albumArtist, album, composer, director, genre, year) }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Save Metadata", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SmallActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(AppleCardElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun EditMetaField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = AppleRed,
            unfocusedBorderColor = AppleSeparator
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * Visual Cover Picker Sheet — searches Wikipedia + iTunes 1200px HD covers and copies any tapped image!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiCoverPickerSheet(
    initialQuery: String,
    results: List<SmartMetadataScanner.WikiImageResult>,
    isLoading: Boolean,
    onSearch: (String) -> Unit,
    onSelectImageUrl: (String) -> Unit,
    onOpenGoogleImages: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppleCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text("Pick Cover from Wikipedia / HD Web", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Movie / Album / Artist name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleRed)
                        .clickable { onSearch(query) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Search, "Search", tint = Color.White)
                }
            }
            Spacer(Modifier.height(8.dp))
            SmallActionPill(Icons.Rounded.OpenInBrowser, "Open \"$query\" on Google Images", {
                onOpenGoogleImages(query)
            }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))

            if (isLoading) {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AppleRed)
                }
            } else if (results.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Text("No images found. Try a different movie/album name or open Google Images.", color = AppleTextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                    items(results, key = { it.imageUrl }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectImageUrl(item.imageUrl) }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtwork(
                                uri = android.net.Uri.parse(item.imageUrl),
                                modifier = Modifier.size(64.dp),
                                shape = RoundedCornerShape(10.dp),
                                iconSize = 24.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.pageTitle, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${item.sourceLabel} · Tap to use", color = AppleTextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun AiCheckResultDialog(
    result: SmartScanResult,
    onMoveToLanguageFolder: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppleCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Metadata Updated", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (result.rateLimitReached) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF422814))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = Color(0xFFFFB74D),
                            modifier = Modifier.size(18.dp).padding(top = 1.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "AI Model Limit Reached",
                                color = Color(0xFFFFB74D),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                result.rateLimitNotice
                                    ?: "One or more free Gemini models hit their quota limit. Try switching models or retry later.",
                                color = Color(0xFFFFD180),
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
                CreditRow("Source", result.source)
                CreditRow("Title (Song Name Only)", "${result.originalTitle}\n→ ${result.newTitle}")
                CreditRow("Artists / Singers", result.newArtist)
                CreditRow("Album Artist", result.newAlbumArtist)
                CreditRow("Movie / Album", result.newAlbum)
                result.newGenre?.takeIf { it.isNotBlank() }?.let { CreditRow("Genre", it) }
                result.detectedLanguage?.let { lang ->
                    CreditRow("Language", lang)
                    if (onMoveToLanguageFolder != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppleRed.copy(alpha = 0.2f))
                                .clickable { onMoveToLanguageFolder(lang) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Move File to Music/$lang/",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                result.composer?.let { CreditRow("Composer", it) }
                result.director?.let { CreditRow("Director", it) }
                result.year?.let { CreditRow("Year", it.toString()) }
                CreditRow(
                    "Cover Artwork",
                    if (result.artworkUpdated) "Replaced from ${result.artworkSource ?: "HD Web"}" else "Kept existing (no higher-res art found)"
                )
                result.diagnosticNote?.let { note ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        note,
                        color = Color(0xFFFFB74D),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = AppleRed, fontWeight = FontWeight.Bold)
            }
        }
    )
}
