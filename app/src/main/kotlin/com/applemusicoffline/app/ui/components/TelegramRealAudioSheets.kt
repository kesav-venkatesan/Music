package com.applemusicoffline.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.applemusicoffline.app.data.GlobalMusicClient
import com.applemusicoffline.app.data.GlobalTrack
import com.applemusicoffline.app.data.RealAudioQualityMode
import com.applemusicoffline.app.data.TdlibManager
import com.applemusicoffline.app.data.TelegramBotCandidate
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleTextSecondary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val GlassSheetTop = Color(0xFF1C1C1F)
private val GlassSheetMid = Color(0xFF141416)
private val GlassSheetBottom = Color(0xFF0E0E10)
private val GlassGroupSurface = Color(0xFF202024)
private val GlassSegmentTrack = Color(0xFF27272C)
private val GlassSegmentThumb = Color(0xFF3E3E46)
private val GlassHairline = Color.White.copy(alpha = 0.08f)
private val GlassSpecular = Color.White.copy(alpha = 0.14f)
private val AppleSky = Color(0xFF64D2FF)
private val AppleGreen = Color(0xFF32D74B)
private val AppleBlue = Color(0xFF0A84FF)

/**
 * Step 1 of the hybrid Apple Music -> Telegram Real Audio workflow:
 * Apple Music-styled opaque frosted dark sheet to pick verified details before querying the bot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramRealAudioQuerySheet(
    track: GlobalTrack,
    botUsername: String,
    geminiApiKey: String = "",
    selectedGeminiModel: String = com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO,
    onSearch: (String) -> Unit,
    onOpenTelegramChat: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var currentTrack by remember(track.trackId) { mutableStateOf(track) }
    var includeSongName by remember(track.trackId) { mutableStateOf(true) }
    var includeYear by remember(track.trackId) { mutableStateOf(false) }
    var includeDirector by remember(track.trackId) { mutableStateOf(false) }
    var includeArtist by remember(track.trackId) { mutableStateOf(false) }
    var includeAlbum by remember(track.trackId) { mutableStateOf(false) }
    var selectedLang by remember(track.trackId) { mutableStateOf("None") }
    var isVerifyingAi by remember(track.trackId) { mutableStateOf(false) }
    var aiNote by remember(track.trackId) { mutableStateOf<String?>(null) }
    var suppressNextAutoFill by remember(track.trackId) { mutableStateOf(false) }

    val builtQuery = remember(currentTrack, includeSongName, includeYear, includeDirector, includeArtist, includeAlbum, selectedLang) {
        GlobalMusicClient.buildTelegramMessage(
            track = currentTrack,
            includeSongName = includeSongName,
            includeYear = includeYear,
            includeDirector = includeDirector,
            includeArtist = includeArtist,
            includeAlbum = includeAlbum,
            language = selectedLang
        )
    }
    var editableQuery by remember(track.trackId) { mutableStateOf(builtQuery) }
    LaunchedEffect(builtQuery) {
        if (suppressNextAutoFill) {
            suppressNextAutoFill = false
        } else {
            editableQuery = builtQuery
        }
    }
    val finalQuery = editableQuery.trim().ifBlank { builtQuery }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GlassSheetMid,
        scrimColor = Color.Black.copy(alpha = 0.78f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(42.dp)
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
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TrackArtGlassTile(artUrl = currentTrack.artworkUrl, sizeDp = 46)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Search on Telegram",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Select checkboxes or tap box to edit for @$botUsername",
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Editable Query Field (checkboxes auto-fill it, keyboard edits freely!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0D0D10))
                    .border(0.6.dp, GlassSpecular, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (editableQuery.isEmpty()) {
                        Text(
                            "Type or select fields below…",
                            color = AppleTextSecondary.copy(alpha = 0.7f),
                            fontSize = 14.sp
                        )
                    }
                    BasicTextField(
                        value = editableQuery,
                        onValueChange = { editableQuery = it },
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 20.sp
                        ),
                        cursorBrush = SolidColor(AppleRed),
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (editableQuery != builtQuery) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "Reset from checkboxes",
                        tint = AppleTextSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable { editableQuery = builtQuery }
                            .padding(2.dp)
                    )
                }
                if (editableQuery.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = AppleTextSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable { editableQuery = "" }
                            .padding(2.dp)
                    )
                }
            }

            // AI Verify & Replace button: checks movie name, lyric/alternate title, singers, director & year!
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF3A1D2E), Color(0xFF232238))
                            )
                        )
                        .border(0.7.dp, AppleRed.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable(enabled = !isVerifyingAi) {
                            scope.launch {
                                isVerifyingAi = true
                                aiNote = "Checking official song details…"
                                val res = GlobalMusicClient.verifyAndCorrectTrackWithAi(
                                    track = currentTrack,
                                    userQuery = finalQuery,
                                    geminiApiKey = geminiApiKey,
                                    selectedGeminiModel = selectedGeminiModel
                                )
                                suppressNextAutoFill = true
                                currentTrack = res.correctedTrack
                                if (res.language != null && res.language in listOf("Tamil", "Telugu", "Malayalam", "Kannada", "English")) {
                                    selectedLang = res.language
                                }
                                editableQuery = res.searchQuery
                                aiNote = res.summary
                                isVerifyingAi = false
                            }
                        }
                        .padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isVerifyingAi) {
                            CircularProgressIndicator(
                                color = Color(0xFFFF8CA2),
                                strokeWidth = 1.8.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFFFF8CA2), modifier = Modifier.size(15.dp))
                        }
                        Text(
                            if (isVerifyingAi) "Verifying…" else "AI Fix Details",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    "Fixes lyric / wrong titles using movie info",
                    color = AppleTextSecondary.copy(alpha = 0.8f),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            aiNote?.let { note ->
                Text(
                    note,
                    color = Color(0xFF9BE7B8),
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            // Grouped Apple Music checkbox card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(GlassGroupSurface)
                    .border(0.6.dp, GlassHairline, RoundedCornerShape(16.dp))
            ) {
                QueryCheckRow("Song Name", currentTrack.title, includeSongName) { includeSongName = it }
                HorizontalDivider(modifier = Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = GlassHairline)
                QueryCheckRow("Year", currentTrack.year?.toString() ?: "Unavailable", includeYear) { includeYear = it }
                HorizontalDivider(modifier = Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = GlassHairline)
                QueryCheckRow("Music Director", currentTrack.musicDirectorHint ?: "—", includeDirector) { includeDirector = it }
                HorizontalDivider(modifier = Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = GlassHairline)
                QueryCheckRow("Artist", currentTrack.artist, includeArtist) { includeArtist = it }
                HorizontalDivider(modifier = Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = GlassHairline)
                QueryCheckRow("Movie / Album", currentTrack.album, includeAlbum) { includeAlbum = it }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "LANGUAGE",
                    color = AppleTextSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(start = 2.dp)
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(listOf("None", "Tamil", "Telugu", "Malayalam", "Kannada", "English")) { _, lang ->
                        val active = selectedLang == lang
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) GlassSegmentThumb else GlassGroupSurface)
                                .border(
                                    0.6.dp,
                                    if (active) GlassSpecular else GlassHairline,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedLang = lang }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Text(
                                lang,
                                color = if (active) Color.White else AppleTextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(AppleRed, Color(0xFFFF375F))))
                    .clickable { onSearch(finalQuery) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Search @$botUsername (In-App)",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF1A3242))
                    .border(0.6.dp, Color(0xFF38A7E5).copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .clickable { onOpenTelegramChat(finalQuery) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Forum, null, tint = Color(0xFF38A7E5), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (botUsername.isNotBlank()) "Open @$botUsername & Paste"
                        else "Open Telegram Bot & Paste",
                        color = Color(0xFF64D2FF),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun QueryCheckRow(label: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(
                checkedColor = AppleRed,
                uncheckedColor = Color.White.copy(alpha = 0.35f),
                checkmarkColor = Color.White
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (detail.isNotBlank()) {
                Text(
                    detail,
                    color = AppleTextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Step 2: Persistent Apple Music-styled Opaque Frosted Glass Results Drawer.
 *
 * Key behavior ("sheet of paper in a file"):
 *  - Swiping DOWN on the handle/header, tapping outside, or pressing Back ONLY **minimizes**
 *    the sheet into the persistent bottom horizontal dash handle (keeps tab, results & scroll position!).
 *  - Tapping **×** intentionally closes and clears the results.
 *  - Solid opaque frosted dark glass + deep scrim prevents the Discover page from bleeding through.
 */
@Composable
fun TelegramBotResultsDrawer(
    appleTrack: GlobalTrack,
    sentQuery: String,
    availableBots: List<String> = emptyList(),
    activeBot: String = "",
    onSelectBot: (String) -> Unit = {},
    candidates: List<TelegramBotCandidate>,
    isLoading: Boolean,
    statusText: String?,
    activeQualityMode: RealAudioQualityMode,
    expanded: Boolean,
    activeCandidateId: String? = null,
    resolvingCandidateId: String? = null,
    isPlaybackPlaying: Boolean = false,
    isPlaybackBuffering: Boolean = false,
    onQualityModeChange: (RealAudioQualityMode) -> Unit,
    onPlayCandidate: (TelegramBotCandidate) -> Unit,
    onDownloadCandidate: (TelegramBotCandidate) -> Unit,
    onRefresh: () -> Unit = {},
    onMinimize: () -> Unit,
    onCloseClear: () -> Unit
) {
    // Remember scroll state per query so pulling the drawer back up restores the exact scroll position!
    val listState = rememberLazyListState()
    val standardList = remember(candidates) {
        candidates.filter { TdlibManager.matchesQualityMode(it, RealAudioQualityMode.STANDARD) }
    }
    val hiResList = remember(candidates) {
        candidates.filter { TdlibManager.matchesQualityMode(it, RealAudioQualityMode.HI_RES) }
    }
    val shown = if (activeQualityMode == RealAudioQualityMode.HI_RES) hiResList else standardList

    // Intercept system Back ONLY when expanded so Back tucks the sheet back cleanly!
    BackHandler(enabled = expanded) { onMinimize() }

    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedDragY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tg_drawer_drag"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Deep opaque scrim so Discover content behind NEVER distracts or shows through awkwardly
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.80f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onMinimize
                    )
            )
        }

        // Opaque Frosted Glass Sheet sliding cleanly from bottom
        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
            ),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = spring(stiffness = Spring.StiffnessMedium)
            ),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 560.dp)
                    .offset { IntOffset(0, animatedDragY.roundToInt().coerceAtLeast(0)) }
                    .clip(sheetShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(GlassSheetTop, GlassSheetMid, GlassSheetBottom)
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(GlassSpecular, Color.White.copy(alpha = 0.04f), Color.Transparent)
                        ),
                        shape = sheetShape
                    )
                    .navigationBarsPadding()
            ) {
                // Draggable Top Handle + Header Area (drag down to tuck into bottom dash!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragOffsetY > 110f) onMinimize()
                                    dragOffsetY = 0f
                                },
                                onDragCancel = { dragOffsetY = 0f },
                                onVerticalDrag = { _, delta ->
                                    dragOffsetY = (dragOffsetY + delta).coerceAtLeast(0f)
                                }
                            )
                        }
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp, bottom = 12.dp)
                ) {
                    // Centered Horizontal Grab Dash (tap to tuck away too!)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onMinimize
                            )
                            .padding(bottom = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.5.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.30f))
                        )
                    }

                    // Apple Music Artwork + Title + Subtitle + tightly grouped Refresh & Close buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TrackArtGlassTile(artUrl = appleTrack.artworkUrl, sizeDp = 52)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                appleTrack.title,
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val metaLine = buildString {
                                if (appleTrack.artist.isNotBlank()) append(appleTrack.artist)
                                if (appleTrack.year != null) {
                                    if (isNotEmpty()) append(" · ")
                                    append(appleTrack.year)
                                }
                            }
                            if (metaLine.isNotBlank()) {
                                Text(
                                    metaLine,
                                    color = Color(0xFFA8A8B2),
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                "\"$sentQuery\"",
                                color = AppleTextSecondary.copy(alpha = 0.72f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // Tightly grouped Refresh + Close circles (Apple Music header spacing)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.09f))
                                    .border(0.6.dp, GlassHairline, CircleShape)
                                    .clickable(enabled = !isLoading, onClick = onRefresh),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        color = AppleRed,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp)
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = "Refresh bot results",
                                        tint = Color.White.copy(alpha = 0.90f),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.09f))
                                    .border(0.6.dp, GlassHairline, CircleShape)
                                    .clickable(onClick = onCloseClear),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Compact Bot Switcher Dropdown (re-runs the exact same query on the newly selected bot!)
                    if (availableBots.isNotEmpty() || activeBot.isNotBlank()) {
                        var botMenuOpen by remember { mutableStateOf(false) }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color(0xFF23232A))
                                    .border(0.6.dp, GlassHairline, RoundedCornerShape(11.dp))
                                    .clickable { botMenuOpen = true }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.SmartToy,
                                    contentDescription = null,
                                    tint = AppleSky,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    "Bot:",
                                    color = AppleTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "@${activeBot.removePrefix("@")}",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Switch bot",
                                    tint = AppleTextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = botMenuOpen,
                                onDismissRequest = { botMenuOpen = false },
                                modifier = Modifier
                                    .background(Color(0xFF24242B))
                                    .border(0.6.dp, GlassHairline, RoundedCornerShape(10.dp))
                            ) {
                                availableBots.forEach { botName ->
                                    val clean = botName.removePrefix("@")
                                    val selected = clean.equals(activeBot.removePrefix("@"), ignoreCase = true)
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    "@$clean",
                                                    color = if (selected) AppleSky else Color.White,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                                if (selected) {
                                                    Icon(
                                                        Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = AppleSky,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            botMenuOpen = false
                                            if (!selected) onSelectBot(clean)
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    // Sleek Apple Music Segmented Glass Control: Standard | Hi-Res
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(GlassSegmentTrack)
                            .border(0.6.dp, GlassHairline, RoundedCornerShape(13.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        RealAudioQualityMode.entries.forEach { qMode ->
                            val active = activeQualityMode == qMode
                            val count = if (qMode == RealAudioQualityMode.HI_RES) hiResList.size else standardList.size
                            val isHiResTab = qMode == RealAudioQualityMode.HI_RES
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (active) GlassSegmentThumb else Color.Transparent
                                    )
                                    .then(
                                        if (active) Modifier.border(0.6.dp, GlassSpecular, RoundedCornerShape(10.dp))
                                        else Modifier
                                    )
                                    .clickable { onQualityModeChange(qMode) }
                                    .padding(vertical = 8.5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isHiResTab) {
                                        Icon(
                                            Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = if (active) AppleRed else AppleTextSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Text(
                                        qMode.label,
                                        color = if (active) Color.White else AppleTextSecondary,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                    if (candidates.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(
                                                    if (active) Color.White.copy(alpha = 0.14f)
                                                    else Color.White.copy(alpha = 0.06f)
                                                )
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                count.toString(),
                                                color = if (active) Color.White else AppleTextSecondary,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = GlassHairline)

                // Track List Body
                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(190.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = AppleRed, strokeWidth = 2.5.dp)
                                Text(
                                    statusText ?: "Searching Telegram bot…",
                                    color = AppleTextSecondary,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 24.dp)
                                )
                            }
                        }
                    }
                    shown.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(170.dp).padding(horizontal = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.25f),
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    when {
                                        candidates.isNotEmpty() ->
                                            "No ${activeQualityMode.label} tracks here"
                                        !statusText.isNullOrBlank() -> statusText
                                        else -> "No matching results"
                                    },
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                if (candidates.isNotEmpty()) {
                                    Text(
                                        "Switch the tab above to view the ${candidates.size} results in the other quality.",
                                        color = AppleTextSecondary,
                                        fontSize = 12.5.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 390.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            item(key = "header_spacer_top") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (activeQualityMode == RealAudioQualityMode.HI_RES) "HI-RES & LOSSLESS"
                                        else "STANDARD QUALITY",
                                        color = AppleTextSecondary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp
                                    )
                                    Text(
                                        "${shown.size} ${if (shown.size == 1) "match" else "matches"}",
                                        color = AppleTextSecondary.copy(alpha = 0.75f),
                                        fontSize = 11.sp
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            itemsIndexed(shown, key = { _, it -> it.id }) { index, cand ->
                                val isFirst = index == 0
                                val isLast = index == shown.lastIndex
                                val rowShape = RoundedCornerShape(
                                    topStart = if (isFirst) 18.dp else 0.dp,
                                    topEnd = if (isFirst) 18.dp else 0.dp,
                                    bottomStart = if (isLast) 18.dp else 0.dp,
                                    bottomEnd = if (isLast) 18.dp else 0.dp
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .background(GlassGroupSurface)
                                        .border(
                                            width = if (isFirst && isLast) 0.6.dp else 0.dp,
                                            color = if (isFirst && isLast) GlassHairline else Color.Transparent,
                                            shape = rowShape
                                        )
                                ) {
                                    val isThisActive = activeCandidateId == cand.id
                                    val isThisLoading = resolvingCandidateId == cand.id || (isThisActive && isPlaybackBuffering)
                                    val isThisPlaying = isThisActive && isPlaybackPlaying
                                    TelegramResultGlassRow(
                                        index = index + 1,
                                        cand = cand,
                                        isPlaying = isThisPlaying,
                                        isLoading = isThisLoading,
                                        onPlay = { onPlayCandidate(cand) },
                                        onDownload = { onDownloadCandidate(cand) }
                                    )
                                    if (!isLast) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 52.dp, end = 14.dp),
                                            thickness = 0.5.dp,
                                            color = GlassHairline
                                        )
                                    }
                                }
                            }
                            item(key = "bottom_pad") {
                                Spacer(Modifier.height(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun stripBoxedBadges(raw: String): String =
    raw
        .replace(Regex("""[\uD83C][\uDD30-\uDD49\uDD70-\uDD89\uDDE6-\uDDFF]"""), " ")
        .replace("\u24C7", " ") // Ⓡ
        .replace("\u24C2", " ") // Ⓜ
        .replace(Regex("""\[(?:H|HR|E|L|R|M)\]""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

@Composable
private fun TelegramResultGlassRow(
    index: Int,
    cand: TelegramBotCandidate,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    val displayTitle = remember(cand.title) { stripBoxedBadges(cand.title).ifBlank { cand.title } }
    val displayArtist = remember(cand.artist) { stripBoxedBadges(cand.artist).ifBlank { "Telegram Audio" } }
    val isHiRes = TdlibManager.matchesQualityMode(cand, RealAudioQualityMode.HI_RES)
    val rawQualityText = "${cand.botButtonText.orEmpty()} ${cand.fileName} ${cand.mimeType} ${cand.audioSpec.codec}".lowercase()
    val isTrueHiRes = isHiRes && (
        cand.audioSpec.tier == com.applemusicoffline.app.data.RealAudioTier.HI_RES_LOSSLESS ||
            cand.audioSpec.bitDepth > 16 ||
            cand.audioSpec.sampleRateHz > 48_000 ||
            cand.fileSizeBytes > 35L * 1024L * 1024L ||
            cand.botButtonText.orEmpty().contains("\uD83C\uDD37") || // 🄷
            cand.botButtonText.orEmpty().contains("\uD83C\uDD77") || // 🅷
            cand.botButtonText.orEmpty().contains("\uD83C\uDDED") || // 🇭
            rawQualityText.contains("hi-res") ||
            rawQualityText.contains("hires") ||
            rawQualityText.contains("24-bit") ||
            rawQualityText.contains("24bit") ||
            rawQualityText.contains("96khz") ||
            rawQualityText.contains("192khz")
        )
    val qualityBadgeLabel = when {
        isTrueHiRes -> "HI-RES"
        isHiRes -> "LOSSLESS"
        else -> "STANDARD"
    }
    val durLabel = if (cand.durationSec > 0) {
        "%d:%02d".format(cand.durationSec / 60, cand.durationSec % 60)
    } else ""
    val sizeLabel = when {
        cand.fileSizeBytes > 0L -> com.applemusicoffline.app.data.formatFileSize(cand.fileSizeBytes)
        cand.durationSec > 0 && isHiRes -> {
            val mb = (cand.durationSec * 180.0 / 1024.0)
            "~%.0f MB".format(mb.coerceAtLeast(10.0))
        }
        cand.durationSec > 0 -> {
            val mb = (cand.durationSec * 40.0 / 1024.0)
            "~%.1f MB".format(mb.coerceAtLeast(1.0))
        }
        else -> ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Track index column (clean Apple Music album-list alignment)
        Text(
            text = index.toString(),
            color = AppleTextSecondary.copy(alpha = 0.72f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(26.dp)
        )
        Spacer(Modifier.width(10.dp))

        // Crisp 3-line hierarchy: Title / Artist / Quality + Duration + Size + Match %
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.5.dp)
        ) {
            Text(
                displayTitle,
                color = if (isPlaying) AppleRed else Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                displayArtist,
                color = Color(0xFFA0A0AA),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            if (isHiRes) Color.White.copy(alpha = 0.11f)
                            else Color.White.copy(alpha = 0.07f)
                        )
                        .border(
                            0.5.dp,
                            if (isHiRes) Color.White.copy(alpha = 0.22f) else GlassHairline,
                            RoundedCornerShape(5.dp)
                        )
                        .padding(horizontal = 5.5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        qualityBadgeLabel,
                        color = if (isHiRes) Color(0xFFF2F2F7) else Color(0xFFAEAEB2),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    )
                }
                val specs = listOfNotNull(
                    durLabel.takeIf { it.isNotBlank() },
                    sizeLabel.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (specs.isNotBlank()) {
                    Text(
                        specs,
                        color = AppleTextSecondary.copy(alpha = 0.88f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(Modifier.width(10.dp))

        // Refined frosted Play / Pause / Buffering circle
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (isPlaying || isLoading) AppleRed else AppleRed.copy(alpha = 0.16f))
                .border(
                    0.6.dp,
                    if (isPlaying || isLoading) AppleRed else AppleRed.copy(alpha = 0.42f),
                    CircleShape
                )
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = if (isPlaying) Color.White else AppleRed,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))

        // Refined frosted Download circle (Apple Music style)
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                .clickable(onClick = onDownload),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.ArrowDownward,
                contentDescription = "Download",
                tint = Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/**
 * Persistent horizontal dash handle anchored at the bottom when `TelegramBotResultsDrawer`
 * is tucked down ("keeping the sheet of paper inside the file").
 * Supports BOTH **tap** AND **pull-up drag** to reopen the exact same state!
 */
@Composable
fun TelegramResultsMinimizedHandle(
    appleTrack: GlobalTrack,
    resultCount: Int,
    isLoading: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF26262E), Color(0xFF1A1A20))
                )
            )
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f))
                ),
                shape = shape
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragAccum < -28f) onExpand()
                        dragAccum = 0f
                    },
                    onDragCancel = { dragAccum = 0f },
                    onVerticalDrag = { _, delta ->
                        dragAccum += delta
                        if (dragAccum < -45f) {
                            onExpand()
                            dragAccum = 0f
                        }
                    }
                )
            }
            .clickable(onClick = onExpand)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Horizontal dash pull handle
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.42f))
        )
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrackArtGlassTile(artUrl = appleTrack.artworkUrl, sizeDp = 22)
            Text(
                appleTrack.title,
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(
                if (isLoading) "· Searching…" else "· $resultCount ${if (resultCount == 1) "result" else "results"}",
                color = AppleTextSecondary,
                fontSize = 11.5.sp,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Rounded.KeyboardArrowUp,
                contentDescription = "Pull up results",
                tint = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun TrackArtGlassTile(artUrl: String?, sizeDp: Int) {
    val shape = RoundedCornerShape((sizeDp / 5).coerceIn(6, 12).dp)
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(Color(0xFF282830))
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (!artUrl.isNullOrBlank()) {
            AsyncImage(
                model = artUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.size((sizeDp / 2).dp)
            )
        }
    }
}

/**
 * Native iOS / Apple Music-style floating Action Sheet for Download Options:
 *  - Separated rounded-16dp dark translucent action card (`#1C1C1E`)
 *  - Centered muted header ("Download Options" + song title · quality · size)
 *  - Clean thin hairline dividers + authentic iOS SF Blue (`#0A84FF`) action rows
 *  - Separated rounded-16dp floating `Cancel` button below with a 10dp gap
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramDownloadOptionsSheet(
    candidate: TelegramBotCandidate,
    artworkUrl: String?,
    allowCloudWrite: Boolean = true,
    onDownloadLocal: () -> Unit,
    onTransferToChannel: () -> Unit,
    onDismiss: () -> Unit
) {
    val cleanTitle = remember(candidate.title) { stripBoxedBadges(candidate.title).ifBlank { candidate.title } }
    val cleanArtist = remember(candidate.artist) { stripBoxedBadges(candidate.artist) }
    val isHiRes = TdlibManager.matchesQualityMode(candidate, RealAudioQualityMode.HI_RES)
    val sizeText = when {
        candidate.fileSizeBytes > 0L -> com.applemusicoffline.app.data.formatFileSize(candidate.fileSizeBytes)
        candidate.durationSec > 0 && isHiRes -> "~%.0f MB".format((candidate.durationSec * 180.0 / 1024.0).coerceAtLeast(10.0))
        candidate.durationSec > 0 -> "~%.1f MB".format((candidate.durationSec * 40.0 / 1024.0).coerceAtLeast(1.0))
        else -> ""
    }
    val iosCard = Color(0xFF1C1C1E)
    val iosCardBorder = Color.White.copy(alpha = 0.12f)
    val iosDivider = Color(0xFF38383A)
    val iosBlue = Color(0xFF0A84FF)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        scrimColor = Color.Black.copy(alpha = 0.80f),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Detached rounded-16dp solid opaque iOS Action Group Card (zero bleed-through!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(iosCard)
                    .border(0.6.dp, iosCardBorder, RoundedCornerShape(16.dp))
            ) {
                // Centered Apple-style header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        "Download Options",
                        color = Color(0xFF98989F),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        listOfNotNull(
                            cleanTitle,
                            if (isHiRes) "Hi-Res / Lossless" else "Standard",
                            sizeText.takeIf { it.isNotBlank() }
                        ).joinToString(" · "),
                        color = Color(0xFFAEAEB2),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = iosDivider)

                // Action 1: Download Locally (clean centered iOS blue row)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onDownloadLocal)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = null,
                        tint = iosBlue,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Download Locally",
                        color = iosBlue,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = iosDivider)

                // Action 2: Transfer to Telegram Channel (locked & dimmed with notice when Read-Only!)
                val transferTint = if (allowCloudWrite) iosBlue else Color(0xFF8E8E93)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onTransferToChannel)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        if (allowCloudWrite) Icons.Rounded.CloudUpload else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = transferTint,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (allowCloudWrite) "Transfer to Telegram Channel"
                        else "Send to Telegram Channel (No Permission)",
                        color = transferTint,
                        fontSize = if (allowCloudWrite) 17.sp else 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Detached rounded-16dp solid opaque iOS Cancel Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(iosCard)
                    .border(0.6.dp, iosCardBorder, RoundedCornerShape(16.dp))
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Cancel",
                    color = iosBlue,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
