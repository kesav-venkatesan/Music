package com.applemusicoffline.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clipToBounds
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
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

private val SheetBg = Color(0xFF141418)
private val GroupCardBg = Color(0xFF1D1D23)
private val SegTrackBg = Color(0xFF25252C)
private val SegThumbBg = Color(0xFF3E3E48)
private val HairlineBorder = Color.White.copy(alpha = 0.08f)
private val TransferBlue = Color(0xFF0A84FF)
private val TransferGreen = Color(0xFF30D158)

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
    onRetryUpload: (CloudUploadQueueItem) -> Unit = {},
    onRemoveUpload: (String) -> Unit = {},
    onClearCompletedUploads: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val activeUploadsCount = uploadQueue.count { it.status == "UPLOADING" }
    val failedUploadsCount = uploadQueue.count { it.status == "FAILED" }
    val doneUploadsCount = uploadQueue.count { it.status == "COMPLETED" }
    val activeDownloadsCount = snapshot.items.count {
        it.status == DownloadQueueStatus.DOWNLOADING.name || it.status == DownloadQueueStatus.WAITING.name
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetBg,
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
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Crisp Apple Music Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (activeTab == 0) AppleRed.copy(alpha = 0.18f)
                            else TransferBlue.copy(alpha = 0.18f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (activeTab == 0) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = if (activeTab == 0) AppleRed else TransferBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Transfers",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp
                    )
                    val subtitle = if (activeTab == 0) {
                        val parts = buildList {
                            if (activeDownloadsCount > 0) add("$activeDownloadsCount active")
                            add("${snapshot.completedCount} saved to device")
                        }
                        parts.joinToString(" · ")
                    } else {
                        val parts = buildList {
                            if (activeUploadsCount > 0) add("$activeUploadsCount uploading")
                            if (failedUploadsCount > 0) add("$failedUploadsCount failed")
                            add("$doneUploadsCount in channel")
                        }
                        parts.joinToString(" · ")
                    }
                    Text(
                        subtitle,
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (activeTab == 0 && snapshot.items.any {
                        it.status == DownloadQueueStatus.COMPLETED.name || it.status == DownloadQueueStatus.CANCELLED.name
                    }
                ) {
                    TextButton(onClick = onClearCompleted) {
                        Text("Clear Done", color = AppleRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else if (activeTab == 1 && uploadQueue.any { it.status != "UPLOADING" }) {
                    TextButton(onClick = onClearCompletedUploads) {
                        Text("Clear Done", color = AppleRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Sleek iOS Segmented Control: Downloads | Uploads
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SegTrackBg)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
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
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) SegThumbBg else Color.Transparent)
                            .border(
                                width = if (selected) 0.5.dp else 0.dp,
                                color = if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                                shape = RoundedCornerShape(9.dp)
                            )
                            .clickable { activeTab = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                label,
                                color = if (selected) Color.White else AppleTextSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                            if (count > 0) {
                                Text(
                                    count.toString(),
                                    color = if (selected) Color.White.copy(alpha = 0.85f) else AppleTextSecondary.copy(alpha = 0.7f),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Content Area (properly bounded, zero clipped top card!)
            if (activeTab == 0) {
                if (snapshot.totalCount > 0 && activeDownloadsCount > 0) {
                    LinearProgressIndicator(
                        progress = { snapshot.overallProgress },
                        color = AppleRed,
                        trackColor = SegTrackBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }

                if (snapshot.items.isEmpty()) {
                    TransfersEmptyState(
                        title = "No Local Downloads",
                        subtitle = "Songs you download to this phone will appear here."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 440.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(GroupCardBg)
                            .border(0.6.dp, HairlineBorder, RoundedCornerShape(16.dp)),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(snapshot.items, key = { it.id }) { item ->
                            DownloadQueueRow(
                                item = item,
                                onPause = { onPause(item.id) },
                                onResume = { onResume(item.id) },
                                onCancel = { onCancel(item.id) },
                                onRetry = { onRetry(item.id) },
                                onRemove = { onRemove(item.id) },
                                onPlay = { onPlayCompleted(item) }
                            )
                            if (item.id != snapshot.items.last().id) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = AppleSeparator.copy(alpha = 0.35f),
                                    modifier = Modifier.padding(start = 60.dp, end = 14.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                if (uploadQueue.isEmpty()) {
                    TransfersEmptyState(
                        title = "No Channel Uploads",
                        subtitle = "Songs you upload to your Telegram channel will appear here."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 440.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(GroupCardBg)
                            .border(0.6.dp, HairlineBorder, RoundedCornerShape(16.dp)),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(uploadQueue, key = { it.id }) { up ->
                            CloudUploadQueueRow(
                                item = up,
                                onRetry = { onRetryUpload(up) },
                                onRemove = { onRemoveUpload(up.id) }
                            )
                            if (up.id != uploadQueue.last().id) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = AppleSeparator.copy(alpha = 0.35f),
                                    modifier = Modifier.padding(start = 60.dp, end = 14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransfersEmptyState(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GroupCardBg)
            .border(0.6.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 24.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = AppleTextSecondary, fontSize = 12.5.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloudUploadQueueRow(
    item: CloudUploadQueueItem,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val statusColor = when (item.status) {
        "UPLOADING" -> TransferBlue
        "COMPLETED" -> TransferGreen
        else -> AppleRed
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {},
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    GlobalMusicClient.copyToClipboard(context, "Song Name", item.title)
                    Toast.makeText(context, "Copied: ${item.title}", Toast.LENGTH_SHORT).show()
                }
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(statusColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (item.status) {
                        "COMPLETED" -> Icons.Rounded.CheckCircle
                        "FAILED" -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.ArrowUpward
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f).clipToBounds()) {
                Text(
                    item.title,
                    color = Color.White,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                val sub = when (item.status) {
                    "UPLOADING" -> "Uploading · ${item.progressPct}%"
                    "COMPLETED" -> "Uploaded to Channel"
                    else -> "Failed · ${item.message.ifBlank { "Tap retry" }}"
                }
                Text(
                    sub,
                    color = if (item.status == "COMPLETED") TransferGreen else if (item.status == "FAILED") AppleRed else TransferBlue,
                    fontSize = 12.sp,
                    maxLines = if (item.status == "FAILED") Int.MAX_VALUE else 1,
                    overflow = if (item.status == "FAILED") TextOverflow.Clip else TextOverflow.Ellipsis,
                    lineHeight = 16.sp
                )
            }
            Spacer(Modifier.width(8.dp))
            if (item.status == "FAILED" && item.retrySongId != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(TransferBlue.copy(alpha = 0.18f))
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Retry", color = TransferBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (item.status != "UPLOADING") {
                IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, "Remove", tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (item.status == "UPLOADING") {
            LinearProgressIndicator(
                progress = { (item.progressPct / 100f).coerceIn(0f, 1f) },
                color = statusColor,
                trackColor = Color.White.copy(alpha = 0.10f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 48.dp)
                    .height(3.dp)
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
        DownloadQueueStatus.DOWNLOADING.name -> TransferBlue
        DownloadQueueStatus.VERIFYING.name -> Color(0xFFFFD60A)
        DownloadQueueStatus.COMPLETED.name -> TransferGreen
        DownloadQueueStatus.FAILED.name -> AppleRed
        DownloadQueueStatus.PAUSED.name -> Color(0xFFFF9F0A)
        else -> AppleTextSecondary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {},
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    GlobalMusicClient.copyToClipboard(context, "Song Name", item.title)
                    Toast.makeText(context, "Copied: ${item.title}", Toast.LENGTH_SHORT).show()
                }
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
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
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f).clipToBounds()) {
                Text(
                    item.title,
                    color = Color.White,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                val subtitle = buildString {
                    append(item.status.lowercase().replaceFirstChar { it.uppercase() })
                    if (item.totalBytes > 0L && item.status in setOf("DOWNLOADING", "PAUSED")) {
                        append(" · ${formatFileSize(item.downloadedBytes)} / ${formatFileSize(item.totalBytes)}")
                    } else if (!item.verifiedCodec.isNullOrBlank()) {
                        append(" · ${item.verifiedCodec}")
                    }
                    if (!item.verifiedTier.isNullOrBlank() && item.status == "COMPLETED") {
                        append(" · ${item.verifiedTier}")
                    }
                }
                Text(subtitle, color = statusColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Spacer(Modifier.width(6.dp))
            when (item.status) {
                DownloadQueueStatus.DOWNLOADING.name -> {
                    IconButton(onClick = onPause, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Pause, "Pause", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Cancel", tint = AppleRed, modifier = Modifier.size(18.dp))
                    }
                }
                DownloadQueueStatus.WAITING.name, DownloadQueueStatus.PAUSED.name -> {
                    IconButton(onClick = onResume, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.PlayArrow, "Resume", tint = TransferBlue, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Cancel", tint = AppleRed, modifier = Modifier.size(18.dp))
                    }
                }
                DownloadQueueStatus.COMPLETED.name -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(TransferGreen.copy(alpha = 0.18f))
                            .clickable(onClick = onPlay)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("Play", color = TransferGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, "Remove", tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                DownloadQueueStatus.FAILED.name, DownloadQueueStatus.CANCELLED.name -> {
                    IconButton(onClick = onRetry, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Refresh, "Retry", tint = TransferBlue, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, "Remove", tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        if (item.status == DownloadQueueStatus.DOWNLOADING.name || item.status == DownloadQueueStatus.PAUSED.name) {
            LinearProgressIndicator(
                progress = { pct },
                color = statusColor,
                trackColor = Color.White.copy(alpha = 0.10f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 48.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }
        if (!item.errorMessage.isNullOrBlank() && item.status == DownloadQueueStatus.FAILED.name) {
            Text(
                item.errorMessage,
                color = AppleRed.copy(alpha = 0.95f),
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
                modifier = Modifier.padding(start = 48.dp)
            )
        }
    }
}
