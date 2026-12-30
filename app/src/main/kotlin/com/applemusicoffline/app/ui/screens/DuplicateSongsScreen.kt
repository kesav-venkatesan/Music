package com.applemusicoffline.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.AudioQualityTier
import com.applemusicoffline.app.data.SmartMetadataScanner
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.formatFileSize
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

data class DuplicateSongGroup(
    val normalizedKey: String,
    val displayTitle: String,
    val copies: List<Song>
)

private fun qualityRank(song: Song): Int = when (song.qualityTier) {
    AudioQualityTier.HI_RES_LOSSLESS -> 5
    AudioQualityTier.LOSSLESS -> 4
    AudioQualityTier.HIGH_QUALITY -> 3
    AudioQualityTier.STANDARD -> 2
    AudioQualityTier.OTHER -> 1
}

private fun shortQualityName(song: Song): String {
    val ext = song.displayName.substringAfterLast('.', "").uppercase().ifBlank { "AUDIO" }
    return when (song.qualityTier) {
        AudioQualityTier.HI_RES_LOSSLESS -> "Hi-Res Lossless ($ext)"
        AudioQualityTier.LOSSLESS -> "Lossless ($ext)"
        AudioQualityTier.HIGH_QUALITY -> "High Quality ($ext)"
        AudioQualityTier.STANDARD -> "Standard ($ext)"
        AudioQualityTier.OTHER -> ext
    }
}

private fun deleteReason(candidate: Song, best: Song): String {
    val cRank = qualityRank(candidate)
    val bRank = qualityRank(best)
    return when {
        cRank < bRank ->
            "Lower quality than ${shortQualityName(best)}"
        candidate.bitrateKbps > 0 && best.bitrateKbps > 0 && candidate.bitrateKbps < best.bitrateKbps ->
            "Lower bitrate (${candidate.bitrateKbps} kbps vs ${best.bitrateKbps} kbps)"
        candidate.sizeBytes > 0L && best.sizeBytes > 0L && candidate.sizeBytes < best.sizeBytes ->
            "Smaller file (${formatFileSize(candidate.sizeBytes)} vs ${formatFileSize(best.sizeBytes)})"
        else ->
            "Duplicate of higher-ranked local copy"
    }
}

/**
 * Strictly scans LOCAL downloaded songs only (never Telegram/OneDrive streams!).
 * Identifies duplicate titles, marks the highest-quality copy to KEEP, and clearly
 * recommends deleting lower-quality local duplicates with the exact reason.
 */
@Composable
fun DuplicateSongsScreen(
    allSongs: List<Song>,
    currentSongId: Long?,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onPlaySong: (Song) -> Unit,
    onDeleteSong: (Song) -> Unit
) {
    // STRICTLY LOCAL ONLY!
    val groups = remember(allSongs) {
        allSongs
            .filter { !it.isCloudStream }
            .groupBy {
                SmartMetadataScanner.cleanSongTitleOnly(it.title)
                    .ifBlank { it.title }
                    .lowercase()
                    .replace(Regex("""[^a-z0-9]"""), "")
            }
            .filter { (k, list) -> k.length >= 2 && list.size > 1 }
            .map { (k, list) ->
                val sorted = list.sortedWith(
                    compareByDescending<Song> { qualityRank(it) }
                        .thenByDescending { it.bitrateKbps }
                        .thenByDescending { it.sizeBytes }
                )
                DuplicateSongGroup(
                    normalizedKey = k,
                    displayTitle = sorted.first().title,
                    copies = sorted
                )
            }
            .sortedWith(compareByDescending<DuplicateSongGroup> { it.copies.size }.thenBy { it.displayTitle.lowercase() })
    }

    val lowQualityDuplicates = remember(groups) {
        groups.flatMap { it.copies.drop(1) }
    }
    val reclaimableBytes = remember(lowQualityDuplicates) {
        lowQualityDuplicates.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }
    var pendingBulkDelete by remember { mutableStateOf(false) }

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
                .padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = AppleRed)
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Duplicate Local Songs", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (groups.isEmpty()) "No local duplicates found"
                    else buildString {
                        append("${groups.size} ${if (groups.size == 1) "song" else "songs"} · ${lowQualityDuplicates.size} lower quality")
                        if (reclaimableBytes > 0L) append(" · ${formatFileSize(reclaimableBytes)}")
                    },
                    color = AppleTextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        if (groups.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.LibraryMusic, null, tint = Color(0xFF30D158), modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Local Library is Clean!", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "No duplicate songs were found among your downloaded local files.",
                        color = AppleTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Summary & Recommended Action Banner
                item(key = "summary_banner") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF241618))
                            .border(0.6.dp, AppleRed.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "Recommended Cleanup",
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${lowQualityDuplicates.size} lower-quality local ${if (lowQualityDuplicates.size == 1) "file" else "files"} can be deleted" +
                                    if (reclaimableBytes > 0L) " to free ${formatFileSize(reclaimableBytes)}." else ".",
                                color = AppleTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppleRed)
                                .clickable { pendingBulkDelete = true }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                "Delete Low Quality",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                items(groups, key = { it.normalizedKey }) { group ->
                    val bestSong = group.copies.first()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppleCard)
                            .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                            .padding(vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                group.displayTitle,
                                color = Color.White,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${group.copies.size} local copies",
                                color = AppleTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(4.dp))

                        group.copies.forEachIndexed { idx, song ->
                            val isBest = idx == 0
                            val isCurrent = song.id == currentSongId
                            val qualityLabel = shortQualityName(song)
                            val sizeLabel = if (song.sizeBytes > 0L) formatFileSize(song.sizeBytes) else "Unknown size"

                            if (idx > 0) {
                                HorizontalDivider(
                                    color = AppleSeparator.copy(alpha = 0.35f),
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (!isBest) Color(0xFF1F1416).copy(alpha = 0.45f) else Color.Transparent)
                                    .clickable { onPlaySong(song) }
                                    .padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AlbumArtwork(
                                    uri = song.albumArtUri,
                                    modifier = Modifier.size(46.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    iconSize = 18.dp
                                )
                                Spacer(Modifier.width(11.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        "${song.artist} · ${song.album}",
                                        color = if (isCurrent) AppleRed else Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.GraphicEq,
                                            null,
                                            tint = if (song.isLossless) Color(0xFF5AC8FA) else AppleTextSecondary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            "$qualityLabel · $sizeLabel",
                                            color = if (song.isLossless) Color(0xFF5AC8FA) else AppleTextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    // Clear KEEP vs RECOMMEND DELETE badge + exact reason
                                    if (isBest) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF143322))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF30D158), modifier = Modifier.size(12.dp))
                                            Text(
                                                "Keep · Highest quality local copy",
                                                color = Color(0xFF30D158),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(AppleRed.copy(alpha = 0.16f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Rounded.WarningAmber, null, tint = Color(0xFFFF6961), modifier = Modifier.size(12.dp))
                                            Text(
                                                "Delete · ${deleteReason(song, bestSong)}",
                                                color = Color(0xFFFF8A80),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                if (!isBest) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AppleRed.copy(alpha = 0.18f))
                                            .border(0.6.dp, AppleRed.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                            .clickable { onDeleteSong(song) }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, "Delete low quality", tint = Color(0xFFFF6961), modifier = Modifier.size(16.dp))
                                            Text("Delete", color = Color(0xFFFF8A80), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AppleCardElevated)
                                            .clickable { onDeleteSong(song) }
                                            .padding(8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, "Delete", tint = AppleTextSecondary, modifier = Modifier.size(17.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingBulkDelete && lowQualityDuplicates.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingBulkDelete = false },
            containerColor = AppleCard,
            title = {
                Text("Delete Lower-Quality Duplicates?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                Text(
                    "This will delete ${lowQualityDuplicates.size} lower-quality local duplicate ${if (lowQualityDuplicates.size == 1) "song" else "songs"}" +
                        (if (reclaimableBytes > 0L) " (${formatFileSize(reclaimableBytes)})" else "") +
                        " and keep the highest-quality local copy for every song.",
                    color = AppleTextSecondary,
                    fontSize = 13.5.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingBulkDelete = false
                        lowQualityDuplicates.forEach { onDeleteSong(it) }
                    }
                ) {
                    Text("Delete", color = AppleRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBulkDelete = false }) {
                    Text("Cancel", color = AppleTextSecondary)
                }
            }
        )
    }
}
