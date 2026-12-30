package com.applemusicoffline.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.AiCuratedPlaylistProposal
import com.applemusicoffline.app.data.AiPlaylistAction
import com.applemusicoffline.app.data.AiPlaylistSuggestion
import com.applemusicoffline.app.data.Album
import com.applemusicoffline.app.data.SmartLibraryInsights
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

/**
 * AI Library Organizer:
 *  - On-device local duplicate song detection & quality cleanup recommendation.
 *  - Best-model AI Playlist Creator: groups actor/star hits (e.g. Vijay Hits), separates moods
 *    & activities (Love, Gym & Workout, Mass, Sad), and intelligently ADDS related songs into
 *    previously created playlists instead of duplicating them!
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun LibraryOrganizerScreen(
    insights: SmartLibraryInsights?,
    isAnalyzing: Boolean,
    aiPlaylistProposals: List<AiCuratedPlaylistProposal> = emptyList(),
    isLoadingAiPlaylists: Boolean = false,
    isCreatingPromptPlaylist: Boolean = false,
    aiPlaylistModelUsed: String? = null,
    aiPlaylistStatusNote: String? = null,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onRescan: () -> Unit,
    onLoadAiPlaylists: () -> Unit = {},
    onSubmitAiPrompt: (String) -> Unit = {},
    onRefreshPlaylistCovers: () -> Unit = {},
    onApplyAiPlaylist: (AiCuratedPlaylistProposal) -> Unit = {},
    onApplyAllAiPlaylists: () -> Unit = {},
    onDismissAiPlaylist: (String) -> Unit = {},
    onMergeAlbums: (keepAlbum: Album, removeAlbum: Album, pairKey: String) -> Unit,
    onDismissProposal: (String) -> Unit,
    onResetDismissed: () -> Unit,
    onOpenDuplicateSongs: () -> Unit,
    onCreateRecommendedPlaylist: (AiPlaylistSuggestion) -> Unit,
    onOpenPlaylist: (Long) -> Unit = {}
) {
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
                .padding(start = 8.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = AppleRed)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("AI Library Organizer", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (insights != null) {
                        "Local duplicate check · ${insights.analyzedSongCount} songs"
                    } else "AI playlists & duplicate organizer",
                    color = AppleTextSecondary,
                    fontSize = 12.sp
                )
            }
            IconButton(onClick = onRescan, enabled = !isAnalyzing) {
                if (isAnalyzing) {
                    CircularProgressIndicator(color = AppleRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(Icons.Rounded.Refresh, "Analyze again", tint = Color.White)
                }
            }
        }

        if (isAnalyzing && insights == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = AppleRed)
                    Text("Scanning local downloaded songs…", color = AppleTextSecondary, fontSize = 13.5.sp)
                }
            }
            return@Column
        }

        val data = insights ?: SmartLibraryInsights()
        val pendingCount = aiPlaylistProposals.count { !it.isApplied }
        var promptDraft by remember { mutableStateOf("") }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = bottomPadding.calculateBottomPadding() + 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // KPI Row (Local Duplicates only)
            item(key = "kpi_row") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OrganizerStatCard(
                        value = data.extraDuplicateSongFilesCount.toString(),
                        label = "Local Dupes",
                        accent = if (data.extraDuplicateSongFilesCount > 0) Color(0xFFFF9F0A) else Color(0xFF4CD964),
                        modifier = Modifier.weight(1f)
                    )
                    OrganizerStatCard(
                        value = data.duplicateSongGroupsCount.toString(),
                        label = "Dup Titles",
                        accent = if (data.duplicateSongGroupsCount > 0) Color(0xFFFF9F0A) else Color(0xFF4CD964),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Duplicate Local Songs Card
            item(key = "dup_songs_card") {
                if (data.duplicateSongGroupsCount == 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF13261A))
                            .clickable(onClick = onOpenDuplicateSongs)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF1F4D2E)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Check, null, tint = Color(0xFF4CD964), modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Local Library Is Clean", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "No duplicate downloaded songs found on your device.",
                                color = AppleTextSecondary,
                                fontSize = 12.5.sp
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppleCard)
                            .clickable(onClick = onOpenDuplicateSongs)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF3A2812)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = Color(0xFFFF9F0A), modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Duplicate Local Songs", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${data.duplicateSongGroupsCount} repeated titles · ${data.extraDuplicateSongFilesCount} lower-quality copies recommended to delete",
                                color = AppleTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                    }
                }
            }

            // ---- AI Playlist Creator Card (with Load Button!) ----
            item(key = "ai_playlist_creator") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF28171A), Color(0xFF1A1415))
                            )
                        )
                        .border(0.7.dp, Color(0xFFFF6961).copy(alpha = 0.38f), RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Color(0xFFFF6961).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFFFF6961), modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "AI Playlist Creator",
                            color = Color.White,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Clean AI Playlist Prompt Bar (no placeholder examples)
                    OutlinedTextField(
                        value = promptDraft,
                        onValueChange = { promptDraft = it },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFFF6961),
                            unfocusedBorderColor = Color(0xFFFF6961).copy(alpha = 0.25f),
                            focusedContainerColor = Color.Black.copy(alpha = 0.30f),
                            unfocusedContainerColor = Color.Black.copy(alpha = 0.26f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color(0xFFFF6961)
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (promptDraft.isNotBlank() && !isCreatingPromptPlaylist) {
                                    onSubmitAiPrompt(promptDraft.trim())
                                    promptDraft = ""
                                }
                            }
                        ),
                        trailingIcon = {
                            Box(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (promptDraft.isNotBlank() && !isCreatingPromptPlaylist) Color(0xFFFF6961)
                                        else Color.White.copy(alpha = 0.10f)
                                    )
                                    .clickable(enabled = promptDraft.isNotBlank() && !isCreatingPromptPlaylist) {
                                        onSubmitAiPrompt(promptDraft.trim())
                                        promptDraft = ""
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isCreatingPromptPlaylist) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = "Create with AI",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isLoadingAiPlaylists) Color(0xFF4A2729)
                                    else Color(0xFFFF6961)
                                )
                                .clickable(enabled = !isLoadingAiPlaylists, onClick = onLoadAiPlaylists)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isLoadingAiPlaylists) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Loading with AI…",
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (aiPlaylistProposals.isEmpty()) "Load AI Playlists" else "Reload AI Playlists",
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.09f))
                                .clickable(onClick = onRefreshPlaylistCovers)
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Image, "Refresh Playlist Covers", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        if (pendingCount >= 2 && !isLoadingAiPlaylists) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(AppleRed)
                                    .clickable(onClick = onApplyAllAiPlaylists)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Apply All ($pendingCount)",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (!aiPlaylistModelUsed.isNullOrBlank() || !aiPlaylistStatusNote.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!aiPlaylistModelUsed.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.09f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        aiPlaylistModelUsed,
                                        color = Color(0xFFFF6961),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (!aiPlaylistStatusNote.isNullOrBlank()) {
                                Text(
                                    aiPlaylistStatusNote,
                                    color = AppleTextSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // AI Playlist Proposal Cards
            items(aiPlaylistProposals, key = { it.id }) { proposal ->
                AiPlaylistProposalCard(
                    proposal = proposal,
                    onApply = { onApplyAiPlaylist(proposal) },
                    onDismiss = { onDismissAiPlaylist(proposal.id) }
                )
            }
        }
    }
}

@Composable
private fun AiPlaylistProposalCard(
    proposal: AiCuratedPlaylistProposal,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    var expanded by remember(proposal.id) { mutableStateOf(false) }
    val isAdd = proposal.action == AiPlaylistAction.ADD_TO_EXISTING
    val accent = when {
        proposal.isApplied -> Color(0xFF30D158)
        isAdd -> Color(0xFF0A84FF)
        else -> Color(0xFFBF5AF2)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppleCard)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val coverUri = remember(proposal.customArtworkPath, proposal.songs) {
                proposal.customArtworkPath
                    ?.takeIf { it.isNotBlank() && java.io.File(it).exists() }
                    ?.let { android.net.Uri.fromFile(java.io.File(it)) }
                    ?: proposal.songs.firstOrNull()?.albumArtUri
            }
            AlbumArtwork(
                uri = coverUri,
                modifier = Modifier.size(54.dp),
                shape = RoundedCornerShape(10.dp),
                iconSize = 22.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            when {
                                proposal.isApplied -> "DONE"
                                isAdd -> "ADD TO EXISTING"
                                else -> "NEW PLAYLIST"
                            },
                            color = accent,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        proposal.category,
                        color = AppleTextSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1
                    )
                }
                Text(
                    proposal.title,
                    color = Color.White,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${proposal.songs.size} ${if (proposal.songs.size == 1) "song" else "songs"} · ${proposal.description}",
                    color = AppleTextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!proposal.isApplied) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, "Skip", tint = AppleTextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (expanded) "Hide Songs" else "Preview (${proposal.songs.size})",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(3.dp))
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    null,
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(16.dp)
                )
            }

            Spacer(Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (proposal.isApplied) Color(0xFF1F3B27) else accent)
                    .clickable(onClick = onApply)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when {
                            proposal.isApplied -> Icons.Rounded.Check
                            else -> Icons.AutoMirrored.Rounded.PlaylistAdd
                        },
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        when {
                            proposal.isApplied -> "Open"
                            isAdd -> "Add +${proposal.songs.size}"
                            else -> "Create"
                        },
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                proposal.songs.forEachIndexed { idx, song ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${idx + 1}.",
                            color = AppleTextSecondary,
                            fontSize = 11.5.sp,
                            modifier = Modifier.width(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                song.title,
                                color = Color.White,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                buildString {
                                    append(song.artist)
                                    if (song.album.isNotBlank()) append(" · ${song.album}")
                                },
                                color = AppleTextSecondary,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (idx < proposal.songs.lastIndex) {
                        HorizontalDivider(thickness = 0.4.dp, color = AppleSeparator.copy(alpha = 0.35f))
                    }
                }
            }
        }
    }
}

@Composable
private fun OrganizerStatCard(
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AppleCard)
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(label, color = AppleTextSecondary, fontSize = 11.sp, maxLines = 1)
    }
}
