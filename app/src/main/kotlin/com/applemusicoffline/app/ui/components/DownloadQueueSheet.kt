package com.applemusicoffline.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.DownloadQueueSnapshot
import com.applemusicoffline.app.data.DownloadQueueStatus
import com.applemusicoffline.app.data.GlobalMusicClient
import com.applemusicoffline.app.data.MusicDatabase
import com.applemusicoffline.app.data.formatFileSize
import com.applemusicoffline.app.ui.CloudUploadQueueItem
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Authentic iOS Apple Music dark sheet palette (zero bulky boxes or heavy borders!)
private val AmSheetTop = Color(0xFF1A1A1D)
private val AmSheetBody = Color(0xFF0B0B0D)
private val AmSeparator = Color(0xFF2C2C2E)
private val AmSegTrack = Color(0xFF1E1E21)
private val AmSegThumb = Color(0xFF48484A)
private val AmControlFill = Color(0xFF2C2C2E)
private val AmBlue = Color(0xFF0A84FF)
private val AmGreen = Color(0xFF30D158)
private val AmAmber = Color(0xFFFF9F0A)
private val AmSecondary = Color(0xFF8E8E93)
private val AmTertiary = Color(0xFF636366)

private fun formatTransferTime(ms: Long): String {
    if (ms <= 0L) return ""
    val diffMin = ((System.currentTimeMillis() - ms) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMin < 1L -> "Just now"
        diffMin < 60L -> "${diffMin}m ago"
        diffMin < 1_440L -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(ms))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQueueBottomSheet(
    snapshot: DownloadQueueSnapshot,
    uploadQueue: List<CloudUploadQueueItem> = emptyList(),
    initialTab: Int = 0,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onPlayCompleted: (MusicDatabase.StoredDownloadItem) -> Unit,
    onClearCompleted: () -> Unit,
    onOpenUpload: (CloudUploadQueueItem) -> Unit = {},
    onPauseUpload: (String) -> Unit = {},
    onResumeUpload: (String) -> Unit = {},
    onCancelUpload: (String) -> Unit = {},
    onRetryUpload: (CloudUploadQueueItem) -> Unit = {},
    onRemoveUpload: (String) -> Unit = {},
    onClearCompletedUploads: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val activeUploadsCount = uploadQueue.count { it.status == "UPLOADING" || it.status == "PAUSED" }
    val failedUploadsCount = uploadQueue.count { it.status == "FAILED" }
    val doneUploadsCount = uploadQueue.count { it.status == "COMPLETED" }
    val skippedUploadsCount = uploadQueue.count { it.status == "SKIPPED" }
    val activeDownloadsCount = snapshot.items.count {
        it.status == DownloadQueueStatus.DOWNLOADING.name || it.status == DownloadQueueStatus.WAITING.name
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        scrimColor = Color.Black.copy(alpha = 0.78f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(
                    Brush.verticalGradient(
                        0.0f to AmSheetTop,
                        0.22f to Color(0xFF111113),
                        1.0f to AmSheetBody
                    )
                )
                .navigationBarsPadding()
        ) {
            // Grab Handle + Clean Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Transfers",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp
                        )
                        val subtitle = if (activeTab == 0) {
                            buildList {
                                if (activeDownloadsCount > 0) add("$activeDownloadsCount active")
                                add("${snapshot.completedCount} saved to device")
                            }.joinToString(" · ")
                        } else {
                            buildList {
                                if (activeUploadsCount > 0) add("$activeUploadsCount active")
                                if (failedUploadsCount > 0) add("$failedUploadsCount failed")
                                if (skippedUploadsCount > 0) add("$skippedUploadsCount skipped")
                                add("$doneUploadsCount done")
                            }.joinToString(" · ")
                        }
                        Text(
                            subtitle,
                            color = AmSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (activeTab == 0 && snapshot.items.any {
                            it.status == DownloadQueueStatus.COMPLETED.name || it.status == DownloadQueueStatus.CANCELLED.name
                        }
                    ) {
                        TextButton(onClick = onClearCompleted) {
                            Text("Clear Done", color = AppleRed, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        }
                    } else if (activeTab == 1 && uploadQueue.any { it.status != "UPLOADING" && it.status != "PAUSED" }) {
                        TextButton(onClick = onClearCompletedUploads) {
                            Text("Clear Done", color = AppleRed, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                // Authentic borderless iOS Segmented Control
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(AmSegTrack)
                        .padding(2.dp)
                ) {
                    val tabs = listOf(
                        "Downloads" to snapshot.items.size,
                        "Uploads" to uploadQueue.size
                    )
                    tabs.forEachIndexed { idx, (label, count) ->
                        val selected = activeTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (selected) AmSegThumb else Color.Transparent)
                                .clickable { activeTab = idx },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (count > 0) "$label ($count)" else label,
                                color = if (selected) Color.White else AmSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (activeTab == 0 && snapshot.totalCount > 0 && activeDownloadsCount > 0) {
                    LinearProgressIndicator(
                        progress = { snapshot.overallProgress },
                        color = AppleRed,
                        trackColor = AmSegTrack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = AmSeparator)

            // Borderless edge-to-edge list
            if (activeTab == 0) {
                if (snapshot.items.isEmpty()) {
                    TransfersEmptyState(
                        title = "No Local Downloads",
                        subtitle = "Songs you save to this device appear here."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 450.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        itemsIndexed(snapshot.items, key = { _, it -> it.id }) { idx, item ->
                            DownloadQueueRow(
                                item = item,
                                onPause = { onPause(item.id) },
                                onResume = { onResume(item.id) },
                                onCancel = { onCancel(item.id) },
                                onRetry = { onRetry(item.id) },
                                onRemove = { onRemove(item.id) },
                                onPlay = { onPlayCompleted(item) }
                            )
                            if (idx < snapshot.items.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = AmSeparator,
                                    modifier = Modifier.padding(start = 66.dp, end = 20.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                if (uploadQueue.isEmpty()) {
                    TransfersEmptyState(
                        title = "No Cloud Transfers",
                        subtitle = "Telegram, Local → OneDrive, and Telegram → OneDrive transfers appear here."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 450.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        itemsIndexed(uploadQueue, key = { _, it -> it.id }) { idx, up ->
                            CloudUploadQueueRow(
                                item = up,
                                onOpen = { onOpenUpload(up) },
                                onPause = { onPauseUpload(up.id) },
                                onResume = { onResumeUpload(up.id) },
                                onCancel = { onCancelUpload(up.id) },
                                onRetry = { onRetryUpload(up) },
                                onRemove = { onRemoveUpload(up.id) }
                            )
                            if (idx < uploadQueue.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = AmSeparator,
                                    modifier = Modifier.padding(start = 66.dp, end = 20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if ((activeTab == 0 && snapshot.items.isNotEmpty()) || (activeTab == 1 && uploadQueue.isNotEmpty())) {
                HorizontalDivider(thickness = 0.5.dp, color = AmSeparator)
                Text(
                    "Tap to play · Long press to copy song name",
                    color = AmTertiary,
                    fontSize = 11.5.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                )
            } else {
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun TransfersEmptyState(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = AmSecondary, fontSize = 13.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloudUploadQueueRow(
    item: CloudUploadQueueItem,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val isActiveUpload = item.status == "UPLOADING" || item.status == "PAUSED"
    val statusColor = when (item.status) {
        "UPLOADING" -> AmBlue
        "PAUSED" -> AmAmber
        "COMPLETED" -> AmGreen
        "SKIPPED" -> AmAmber
        "CANCELLED" -> AmSecondary
        else -> AppleRed
    }
    val destLabel = item.destination.ifBlank { "Cloud" }
    val timeLabel = remember(item.timestampMs) { formatTransferTime(item.timestampMs) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onOpen,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    GlobalMusicClient.copyToClipboard(context, "Song Name", item.title)
                    Toast.makeText(context, "Copied: ${item.title}", Toast.LENGTH_SHORT).show()
                }
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (item.status) {
                        "COMPLETED" -> Icons.Rounded.CheckCircle
                        "FAILED" -> Icons.Rounded.ErrorOutline
                        "SKIPPED" -> Icons.Rounded.SkipNext
                        "PAUSED" -> Icons.Rounded.Pause
                        "CANCELLED" -> Icons.Rounded.Close
                        else -> Icons.Rounded.ArrowUpward
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    item.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaLine = buildList {
                    add(destLabel)
                    when (item.status) {
                        "UPLOADING" -> add("${item.progressPct}%")
                        "PAUSED" -> add("Paused · ${item.progressPct}%")
                        "COMPLETED" -> add("Done")
                        "SKIPPED" -> add("Already saved")
                        "CANCELLED" -> add("Cancelled")
                        else -> add("Failed")
                    }
                    if (timeLabel.isNotBlank()) add(timeLabel)
                }.joinToString(" · ")
                Text(
                    metaLine,
                    color = statusColor,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.message.isNotBlank() && !isActiveUpload) {
                    Text(
                        item.message,
                        color = if (item.status == "FAILED") AppleRed.copy(alpha = 0.90f) else AmSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = if (item.status == "FAILED") 4 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (isActiveUpload && item.message.isNotBlank()) {
                    Text(
                        item.message,
                        color = AmSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (item.status == "UPLOADING") {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(AmControlFill)
                        .clickable(onClick = onPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Pause,
                        contentDescription = "Pause upload",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Cancel upload",
                        tint = AmSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            } else if (item.status == "PAUSED") {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(AmControlFill)
                        .clickable(onClick = onResume),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Resume upload",
                        tint = AmBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Cancel upload",
                        tint = AmSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            } else {
                if ((item.status == "FAILED" || item.status == "SKIPPED" || item.status == "CANCELLED") && item.retrySongId != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(AmControlFill)
                            .clickable(onClick = onRetry),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Retry upload",
                            tint = AmBlue,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove",
                        tint = AmSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
        if (isActiveUpload) {
            LinearProgressIndicator(
                progress = { (item.progressPct / 100f).coerceIn(0f, 1f) },
                color = statusColor,
                trackColor = AmSegTrack,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadQueueRow(
    item: MusicDatabase.StoredDownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onPlay: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val pct = if (item.totalBytes > 0L) (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val statusColor = when (item.status) {
        DownloadQueueStatus.DOWNLOADING.name -> AmBlue
        DownloadQueueStatus.VERIFYING.name -> Color(0xFFFFD60A)
        DownloadQueueStatus.COMPLETED.name -> AmGreen
        DownloadQueueStatus.FAILED.name -> AppleRed
        DownloadQueueStatus.PAUSED.name -> AmAmber
        else -> AppleTextSecondary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (item.status == DownloadQueueStatus.COMPLETED.name) onPlay() },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    GlobalMusicClient.copyToClipboard(context, "Song Name", item.title)
                    Toast.makeText(context, "Copied: ${item.title}", Toast.LENGTH_SHORT).show()
                }
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (item.status) {
                        DownloadQueueStatus.COMPLETED.name -> Icons.Rounded.CheckCircle
                        DownloadQueueStatus.FAILED.name -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.ArrowDownward
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildList {
                    add(item.status.lowercase().replaceFirstChar { it.uppercase() })
                    if (item.totalBytes > 0L && item.status in setOf("DOWNLOADING", "PAUSED")) {
                        add("${formatFileSize(item.downloadedBytes)} / ${formatFileSize(item.totalBytes)}")
                    } else if (!item.verifiedCodec.isNullOrBlank()) {
                        add(item.verifiedCodec)
                    }
                    if (!item.verifiedTier.isNullOrBlank() && item.status == "COMPLETED") {
                        add(item.verifiedTier)
                    }
                }.joinToString(" · ")
                Text(subtitle, color = statusColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!item.errorMessage.isNullOrBlank() && item.status == DownloadQueueStatus.FAILED.name) {
                    Text(
                        item.errorMessage,
                        color = AppleRed.copy(alpha = 0.90f),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
            }

            Spacer(Modifier.width(8.dp))
            when (item.status) {
                DownloadQueueStatus.DOWNLOADING.name -> {
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(AmControlFill).clickable(onClick = onPause),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Pause, "Pause", tint = Color.White, modifier = Modifier.size(17.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)).clickable(onClick = onCancel),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Close, "Cancel", tint = AppleRed, modifier = Modifier.size(16.dp)) }
                }
                DownloadQueueStatus.WAITING.name, DownloadQueueStatus.PAUSED.name -> {
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(AmControlFill).clickable(onClick = onResume),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.PlayArrow, "Resume", tint = AmBlue, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)).clickable(onClick = onCancel),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Close, "Cancel", tint = AppleRed, modifier = Modifier.size(16.dp)) }
                }
                DownloadQueueStatus.COMPLETED.name -> {
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(AppleRed.copy(alpha = 0.90f)).clickable(onClick = onPlay),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)).clickable(onClick = onRemove),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.DeleteOutline, "Remove", tint = AmSecondary, modifier = Modifier.size(17.dp)) }
                }
                DownloadQueueStatus.FAILED.name, DownloadQueueStatus.CANCELLED.name -> {
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(AmControlFill).clickable(onClick = onRetry),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Refresh, "Retry", tint = AmBlue, modifier = Modifier.size(17.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)).clickable(onClick = onRemove),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.DeleteOutline, "Remove", tint = AmSecondary, modifier = Modifier.size(17.dp)) }
                }
            }
        }
        if (item.status == DownloadQueueStatus.DOWNLOADING.name || item.status == DownloadQueueStatus.PAUSED.name) {
            LinearProgressIndicator(
                progress = { pct },
                color = statusColor,
                trackColor = AmSegTrack,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }
    }
}
