package com.applemusicoffline.app.ui.screens

import android.content.Intent
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.applemusicoffline.app.data.AudioClipTrimmer
import com.applemusicoffline.app.data.formatFileSize
import com.applemusicoffline.app.data.formatMillis
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

/**
 * Dedicated Library screen for the "Music Trim to Trash" folder.
 * Displays all newly trimmed clips, lets the user preview-play, share, delete individual clips,
 * OR delete ALL trimmed clips in a single click!
 */
@Composable
fun TrimTrashScreen(
    clips: List<AudioClipTrimmer.TrimmedTrashClip>,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPauseMainPlayer: () -> Unit,
    onDeleteSingle: (AudioClipTrimmer.TrimmedTrashClip) -> Unit,
    onDeleteAll: () -> Unit
) {
    val context = LocalContext.current
    var showConfirmDeleteAll by remember { mutableStateOf(false) }
    var playingClipId by remember { mutableStateOf<String?>(null) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        runCatching { previewPlayer?.stop() }
        runCatching { previewPlayer?.release() }
        previewPlayer = null
        playingClipId = null
    }

    fun togglePlayClip(clip: AudioClipTrimmer.TrimmedTrashClip) {
        onPauseMainPlayer()
        if (playingClipId == clip.id) {
            stopPreview()
            return
        }
        stopPreview()
        runCatching {
            val mp = MediaPlayer().apply {
                when {
                    clip.mediaStoreUri != null -> setDataSource(context, clip.mediaStoreUri)
                    clip.file != null -> setDataSource(clip.file.absolutePath)
                    else -> return
                }
                setOnCompletionListener { stopPreview() }
                setOnErrorListener { _, _, _ -> stopPreview(); true }
                prepare()
                start()
            }
            previewPlayer = mp
            playingClipId = clip.id
        }.onFailure {
            stopPreview()
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    val totalBytes = remember(clips) { clips.sumOf { it.sizeBytes } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { stopPreview(); onBack() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = AppleRed)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Music Trim to Trash",
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Folder: Music/${AudioClipTrimmer.TRIM_TRASH_FOLDER_NAME}",
                    color = AppleTextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, "Refresh", tint = Color.White)
            }
        }

        // Summary + One-click Delete All bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(AppleCard)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${clips.size} ${if (clips.size == 1) "trimmed clip" else "trimmed clips"}",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Total size: ${formatFileSize(totalBytes)}",
                    color = AppleTextSecondary,
                    fontSize = 12.sp
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (clips.isNotEmpty()) AppleRed else AppleCardElevated)
                    .clickable(enabled = clips.isNotEmpty()) {
                        stopPreview()
                        showConfirmDeleteAll = true
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.DeleteSweep, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Delete All", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(8.dp))

        if (clips.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(AppleCard),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = AppleTextSecondary, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Trash Folder is Empty", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Clips you trim in Manual Check are saved here so they don't clutter your real songs. You can clear them anytime in one tap.",
                        color = AppleTextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 24.dp)
            ) {
                items(clips, key = { it.id }) { clip ->
                    val isPlaying = playingClipId == clip.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { togglePlayClip(clip) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isPlaying) AppleRed else AppleCardElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                "Play clip",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                clip.name,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${formatMillis(clip.durationMs)} · ${formatFileSize(clip.sizeBytes)}",
                                color = AppleTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = {
                            val shareUri = clip.mediaStoreUri ?: clip.file?.let {
                                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
                            }
                            if (shareUri != null) {
                                runCatching {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "audio/*"
                                        putExtra(Intent.EXTRA_STREAM, shareUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share Trimmed Clip"))
                                }
                            }
                        }) {
                            Icon(Icons.Rounded.Share, "Share", tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = {
                            if (playingClipId == clip.id) stopPreview()
                            onDeleteSingle(clip)
                        }) {
                            Icon(Icons.Rounded.Delete, "Delete clip", tint = AppleRed, modifier = Modifier.size(21.dp))
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = AppleSeparator.copy(alpha = 0.45f),
                        modifier = Modifier.padding(start = 74.dp, end = 16.dp)
                    )
                }
            }
        }
    }

    if (showConfirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteAll = false },
            containerColor = AppleCard,
            title = { Text("Delete All Trimmed Clips?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Permanently delete all ${clips.size} clips (${formatFileSize(totalBytes)}) from Music/${AudioClipTrimmer.TRIM_TRASH_FOLDER_NAME}?",
                    color = AppleTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmDeleteAll = false
                    onDeleteAll()
                }) {
                    Text("Delete All", color = AppleRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteAll = false }) {
                    Text("Cancel", color = AppleTextSecondary)
                }
            }
        )
    }
}
