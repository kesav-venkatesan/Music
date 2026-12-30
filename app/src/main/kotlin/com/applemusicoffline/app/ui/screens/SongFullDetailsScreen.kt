package com.applemusicoffline.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.SongCredits
import com.applemusicoffline.app.data.StoredSongOverride
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.components.PlaybackSourcePill
import com.applemusicoffline.app.ui.components.QualityBadgePill
import com.applemusicoffline.app.ui.components.rememberDominantColors
import com.applemusicoffline.app.ui.components.resolvePlaybackSource
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary
import kotlinx.coroutines.delay

private data class DetailEntry(val label: String, val value: String)

/**
 * Full-Screen Song Details Screen:
 * Opens whenever the user clicks the song name in Now Playing (or View Credits / Quality Pill).
 * Double-tap ANY detail row to instantly copy that exact value to the clipboard!
 */
@Composable
fun SongFullDetailsScreen(
    song: Song,
    credits: SongCredits,
    override: StoredSongOverride?,
    onEditMetadata: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val dominant = rememberDominantColors(artworkUri = song.albumArtUri, songUri = song.uri)
    var lastCopiedLabel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lastCopiedLabel) {
        if (lastCopiedLabel != null) {
            delay(1800L)
            lastCopiedLabel = null
        }
    }

    fun copyDetail(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        lastCopiedLabel = label
        Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
    }

    val trackInfoRows = remember(song, credits, override) {
        buildList {
            add(DetailEntry("Title", credits.title))
            add(DetailEntry("Artists / Singers", credits.artist))
            add(DetailEntry("Album Artist", credits.albumArtist))
            add(DetailEntry("Album / Movie", credits.album))
            val composerClean = override?.customComposer ?: credits.composer
            composerClean?.takeIf { it.isNotBlank() }?.let { add(DetailEntry("Composer / Music Director", it)) }
            override?.customDirector?.takeIf { it.isNotBlank() }?.let { add(DetailEntry("Film Director", it)) }
            add(DetailEntry("Genre / Language", credits.genre))
            credits.year?.takeIf { it.isNotBlank() }?.let { add(DetailEntry("Year", it)) }
            credits.trackNumber?.takeIf { it.isNotBlank() }?.let { add(DetailEntry("Track Number", it)) }
            add(DetailEntry("Duration", credits.duration))
        }
    }

    val audioFileRows = remember(song, credits) {
        buildList {
            add(DetailEntry("Playback Source", resolvePlaybackSource(song).detailLabel))
            add(DetailEntry("Format / Quality", credits.format))
            credits.bitrate?.takeIf { it.isNotBlank() }?.let { add(DetailEntry("Bitrate", it)) }
            credits.sampleRate?.takeIf { it.isNotBlank() }?.let { add(DetailEntry("Sample Rate", it)) }
            add(DetailEntry("File Size", credits.fileSize))
            add(DetailEntry("Filename", song.displayName.ifBlank { credits.filePath.substringAfterLast('/') }))
            add(DetailEntry("MIME Type", song.mimeType))
            add(DetailEntry("Folder", credits.folder))
            add(DetailEntry("File Path", credits.filePath))
        }
    }

    val libraryRows = remember(song, override) {
        buildList {
            add(DetailEntry("Favourite", if (song.isFavourite) "Yes (★ Favourited)" else "No"))
            add(DetailEntry("Play Count", "${song.playCount} plays"))
            add(DetailEntry("Song ID", song.id.toString()))
            add(DetailEntry("Metadata Source", override?.source ?: "Device File Tags"))
        }
    }

    val allCopyableText = remember(trackInfoRows, audioFileRows, libraryRows) {
        (trackInfoRows + audioFileRows + libraryRows).joinToString("\n") { "${it.label}: ${it.value}" }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E12))
            .background(
                Brush.verticalGradient(
                    0.0f to dominant.top.copy(alpha = 0.72f),
                    0.32f to Color(0xFF141418),
                    1.0f to Color(0xFF0E0E12)
                )
            )
            .pointerInput(Unit) {}
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    text = "Song Details",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onEditMetadata) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit Metadata",
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppleRed)
                        .clickable { copyDetail("All Details", allCopyableText) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Copy All", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(6.dp))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Hero Song Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArtwork(
                        uri = song.albumArtUri,
                        modifier = Modifier
                            .size(92.dp)
                            .shadow(16.dp, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        iconSize = 34.dp
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = credits.title,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.pointerInput(credits.title) {
                                detectTapGestures(onDoubleTap = { copyDetail("Title", credits.title) })
                            }
                        )
                        Text(
                            text = credits.artist,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 14.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.pointerInput(credits.artist) {
                                detectTapGestures(onDoubleTap = { copyDetail("Artist", credits.artist) })
                            }
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QualityBadgePill(tier = song.qualityTier, onClick = {})
                            PlaybackSourcePill(song = song)
                        }
                    }
                }

                // Helpful double-tap hint banner
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, tint = AppleRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Double-tap any detail below to copy it instantly",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                DetailSectionCard(
                    title = "TRACK & CREDITS",
                    entries = trackInfoRows,
                    lastCopiedLabel = lastCopiedLabel,
                    onDoubleTapCopy = ::copyDetail
                )

                DetailSectionCard(
                    title = "AUDIO & FILE INFO",
                    entries = audioFileRows,
                    lastCopiedLabel = lastCopiedLabel,
                    onDoubleTapCopy = ::copyDetail
                )

                DetailSectionCard(
                    title = "LIBRARY & METADATA SOURCE",
                    entries = libraryRows,
                    lastCopiedLabel = lastCopiedLabel,
                    onDoubleTapCopy = ::copyDetail
                )

                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun DetailSectionCard(
    title: String,
    entries: List<DetailEntry>,
    lastCopiedLabel: String?,
    onDoubleTapCopy: (label: String, value: String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = AppleTextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AppleCard)
        ) {
            entries.forEachIndexed { idx, entry ->
                val isCopied = lastCopiedLabel == entry.label
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isCopied) AppleRed.copy(alpha = 0.14f) else Color.Transparent)
                        .pointerInput(entry.label, entry.value) {
                            detectTapGestures(
                                onDoubleTap = { onDoubleTapCopy(entry.label, entry.value) }
                            )
                        }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.label.uppercase(),
                            color = AppleTextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = entry.value,
                            color = Color.White,
                            fontSize = 15.sp,
                            lineHeight = 20.sp
                        )
                    }
                    AnimatedVisibility(
                        visible = isCopied,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF34C759).copy(alpha = 0.22f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Check, null, tint = Color(0xFF4CD964), modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Copied", color = Color(0xFF4CD964), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (!isCopied) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(AppleCardElevated.copy(alpha = 0.7f))
                                .clickable { onDoubleTapCopy(entry.label, entry.value) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Copy ${entry.label}",
                                tint = Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
                if (idx < entries.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = AppleSeparator.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}
