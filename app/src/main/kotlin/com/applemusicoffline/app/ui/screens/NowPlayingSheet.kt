package com.applemusicoffline.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.applemusicoffline.app.data.CastUiState
import com.applemusicoffline.app.data.PlaybackUiState
import com.applemusicoffline.app.data.QueueEntry
import com.applemusicoffline.app.data.RepeatMode
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.SongLyrics
import com.applemusicoffline.app.data.formatMillis
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.components.AppleMusicScrubber
import com.applemusicoffline.app.ui.components.PlaybackSourcePill
import com.applemusicoffline.app.ui.components.QualityBadgePill
import com.applemusicoffline.app.ui.components.rememberDominantColors
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleRoseTint

private enum class NowPlayingMode { ARTWORK, QUEUE, LYRICS }

/**
 * Full-Screen Apple Music Now Playing sheet:
 * - 100% opaque dynamic dominant-color backdrop (zero bleed-through from underlying screen!)
 * - Sleek rounded capsule scrubber (AppleMusicScrubber)
 * - Clicking top-left album thumbnail in Queue/Lyrics returns to large Artwork view
 * - Unified Queue: History (above, Clear) -> Current Song (in between) -> Continue Playing (below)
 *   with smooth drag-handle reorder and left/right swipe-to-delete (no ^/v/x buttons!)
 * - Offline + Online Downloadable Lyrics with auto-scroll & word-by-word highlight
 */
@Composable
fun NowPlayingScreen(
    state: PlaybackUiState,
    castState: CastUiState,
    lyrics: SongLyrics?,
    isLoadingLyrics: Boolean,
    isDownloadingLyrics: Boolean,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onToggleFavourite: (Song) -> Unit,
    onOpenMore: (Song) -> Unit,
    onDownloadStreamSong: (Song) -> Unit = {},
    onOpenCredits: (Song) -> Unit,
    onOpenCast: () -> Unit,
    onDownloadLyrics: (Song) -> Unit,
    onShareLyrics: (Song) -> Unit,
    onJumpQueue: (QueueEntry) -> Unit,
    onJumpHistory: (QueueEntry) -> Unit,
    onMoveQueue: (Int, Int) -> Unit,
    onRemoveQueue: (QueueEntry) -> Unit,
    onClearHistory: () -> Unit
) {
    val song = state.currentSong ?: return
    val dominant = rememberDominantColors(
        artworkUri = song.albumArtUri,
        songUri = song.uri
    )
    var mode by remember { mutableStateOf(NowPlayingMode.ARTWORK) }
    var dragPreviewMs by remember { mutableStateOf<Long?>(null) }

    val effectivePosMs = dragPreviewMs ?: state.positionMs
    val effectiveDurMs = state.durationMs.coerceAtLeast(1L)
    val remainingMs = (effectiveDurMs - effectivePosMs).coerceAtLeast(0L)

    // 100% OPAQUE solid base + 3-stop smooth dominant color gradient
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101014))
            .background(
                Brush.verticalGradient(
                    0.0f to dominant.top,
                    0.48f to dominant.mid,
                    1.0f to dominant.bottom
                )
            )
            .pointerInput(Unit) {} // consume stray touches so background never reacts
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Swipe-down drag handle pill — Apple Music-style deliberate sensitivity + opening grace guard
            val openedAtMs = remember { System.currentTimeMillis() }
            val dismissThresholdPx = with(androidx.compose.ui.platform.LocalDensity.current) { 120.dp.toPx() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var totalDrag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onDragCancel = { totalDrag = 0f },
                            onDragEnd = {
                                val settled = System.currentTimeMillis() - openedAtMs > 450L
                                if (settled && totalDrag >= dismissThresholdPx) onDismiss()
                                totalDrag = 0f
                            },
                            onVerticalDrag = { _, dragAmount ->
                                totalDrag = (totalDrag + dragAmount).coerceAtLeast(0f)
                            }
                        )
                    }
                    .clickable {
                        if (System.currentTimeMillis() - openedAtMs > 450L) onDismiss()
                    }
                    .padding(top = 12.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.35f))
                )
            }

            // Middle content: Artwork / Unified Queue / Live Word-Highlight Lyrics
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "npMode"
                ) { currentMode ->
                    when (currentMode) {
                        NowPlayingMode.ARTWORK -> ArtworkCenterView(
                            song = song,
                            isPlaying = state.isPlaying,
                            castDeviceName = if (castState.isCasting) castState.connectedDevice?.name else null,
                            onSongTitleClick = { onOpenCredits(song) },
                            onToggleFavourite = { onToggleFavourite(song) },
                            onOpenMore = { onOpenMore(song) },
                            onDownloadStream = { onDownloadStreamSong(song) }
                        )
                        NowPlayingMode.QUEUE -> UnifiedQueueCenterView(
                            song = song,
                            state = state,
                            onArtworkClick = { mode = NowPlayingMode.ARTWORK },
                            onSongTitleClick = { onOpenCredits(song) },
                            onToggleFavourite = { onToggleFavourite(song) },
                            onOpenMore = { onOpenMore(song) },
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onToggleAutoplay = onToggleAutoplay,
                            onJumpQueue = onJumpQueue,
                            onJumpHistory = onJumpHistory,
                            onMoveQueue = onMoveQueue,
                            onRemoveQueue = onRemoveQueue,
                            onClearHistory = onClearHistory
                        )
                        NowPlayingMode.LYRICS -> LyricsCenterView(
                            song = song,
                            lyrics = lyrics,
                            isLoading = isLoadingLyrics,
                            isDownloading = isDownloadingLyrics,
                            currentPosMs = effectivePosMs,
                            songDurationMs = effectiveDurMs,
                            onArtworkClick = { mode = NowPlayingMode.ARTWORK },
                            onSongTitleClick = { onOpenCredits(song) },
                            onSeek = onSeek,
                            onToggleFavourite = { onToggleFavourite(song) },
                            onOpenMore = { onOpenMore(song) },
                            onDownloadLyrics = { onDownloadLyrics(song) },
                            onShareLyrics = { onShareLyrics(song) }
                        )
                    }
                }
            }

            // Bottom Transport Controls (exact generous Apple Music spacing — zero crowding!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp)
            ) {
                AppleMusicScrubber(
                    valueMs = effectivePosMs,
                    durationMs = effectiveDurMs,
                    onSeek = onSeek,
                    onDragPreview = { dragPreviewMs = it }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatMillis(effectivePosMs),
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.weight(1f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QualityBadgePill(
                            tier = song.qualityTier,
                            onClick = { onOpenCredits(song) }
                        )
                        PlaybackSourcePill(
                            song = song,
                            onClick = { onOpenCredits(song) }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "-${formatMillis(remainingMs)}",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(24.dp))

                // Bold transport controls sized & spaced like official Apple Music
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onPrevious, modifier = Modifier.size(60.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.FastRewind,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(72.dp)) {
                        if (state.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(38.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(54.dp)
                            )
                        }
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(60.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                Spacer(Modifier.height(34.dp))

                // Bottom 3-icon toolbar with generous separation from transport buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BottomToolIcon(
                        icon = Icons.Rounded.FormatQuote,
                        desc = "Lyrics",
                        active = mode == NowPlayingMode.LYRICS,
                        onClick = {
                            mode = if (mode == NowPlayingMode.LYRICS) NowPlayingMode.ARTWORK else NowPlayingMode.LYRICS
                        }
                    )
                    BottomToolIcon(
                        icon = if (castState.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                        desc = "Cast to TV",
                        active = castState.isCasting,
                        activeTint = AppleRoseTint,
                        onClick = onOpenCast
                    )
                    BottomToolIcon(
                        icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                        desc = "Queue",
                        active = mode == NowPlayingMode.QUEUE,
                        onClick = {
                            mode = if (mode == NowPlayingMode.QUEUE) NowPlayingMode.ARTWORK else NowPlayingMode.QUEUE
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtworkCenterView(
    song: Song,
    isPlaying: Boolean,
    castDeviceName: String?,
    onSongTitleClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onOpenMore: () -> Unit,
    onDownloadStream: () -> Unit = {}
) {
    // Authentic Apple Music shrink-on-pause (0.80f) / grow-on-play (1.0f) spring animation!
    val artScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.80f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 260f),
        label = "artScale"
    )
    val artElevation = if (isPlaying) 28.dp else 10.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(Modifier.height(14.dp))

        if (castDeviceName != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.CastConnected, null, tint = AppleRoseTint, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Casting to $castDeviceName", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            AlbumArtwork(
                uri = song.albumArtUri,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .scale(artScale)
                    .shadow(artElevation, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                iconSize = 68.dp
            )
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onSongTitleClick)
                    .padding(vertical = 2.dp)
            ) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = song.artist,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable(onClick = onToggleFavourite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (song.isFavourite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = "Favourite",
                    tint = if (song.isFavourite) Color.White else Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable(onClick = onOpenMore),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MoreVert, "More", tint = Color.White, modifier = Modifier.size(19.dp))
            }
        }
    }
}

/**
 * Unified Apple Music Queue Layout:
 *  - Compact top header (clicking album thumbnail or title returns to large Artwork mode!)
 *  - Shuffle | Repeat | Autoplay (∞) pill toggles
 *  - Single scrollable list:
 *      [TOP]     History (scroll up to see past songs, with Clear button)
 *      [MIDDLE]  Current Playing Song (clearly highlighted)
 *      [BOTTOM]  Continue Playing (3-bar drag handle to reorder up/down + swipe left/right to delete!)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnifiedQueueCenterView(
    song: Song,
    state: PlaybackUiState,
    onArtworkClick: () -> Unit,
    onSongTitleClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onOpenMore: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onJumpQueue: (QueueEntry) -> Unit,
    onJumpHistory: (QueueEntry) -> Unit,
    onMoveQueue: (Int, Int) -> Unit,
    onRemoveQueue: (QueueEntry) -> Unit,
    onClearHistory: () -> Unit
) {
    val listState = rememberLazyListState()
    // Auto-scroll so Current Song + Continue Playing are immediately visible on open,
    // while scrolling UP smoothly reveals History above it!
    val currentSectionIndex = if (state.history.isNotEmpty()) state.history.size + 1 else 0
    LaunchedEffect(song.id) {
        if (state.history.isNotEmpty()) {
            listState.scrollToItem(currentSectionIndex)
        }
    }

    // Track active drag state for smooth handle-based reordering in Continue Playing
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactTrackHeader(
            song = song,
            onArtworkClick = onArtworkClick,
            onSongTitleClick = onSongTitleClick,
            onToggleFavourite = onToggleFavourite,
            onOpenMore = onOpenMore
        )

        Spacer(Modifier.height(12.dp))

        // 3 Wide rounded pill toggles: Shuffle | Repeat | Autoplay (∞)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QueueModePill(
                icon = Icons.Rounded.Shuffle,
                active = state.shuffleEnabled,
                onClick = onToggleShuffle,
                modifier = Modifier.weight(1f)
            )
            QueueModePill(
                icon = if (state.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                active = state.repeatMode != RepeatMode.OFF,
                onClick = onCycleRepeat,
                modifier = Modifier.weight(1f)
            )
            QueueModePill(
                icon = Icons.Rounded.AllInclusive,
                active = state.autoplayEnabled,
                onClick = onToggleAutoplay,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
        ) {
            // 1. HISTORY (ABOVE)
            if (state.history.isNotEmpty()) {
                item(key = "header_history") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "History",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Clear",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onClearHistory)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                itemsIndexed(state.history.reversed(), key = { _, e -> "hist_${e.uid}" }) { _, entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onJumpHistory(entry) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlbumArtwork(
                            uri = entry.song.albumArtUri,
                            modifier = Modifier.size(44.dp),
                            shape = RoundedCornerShape(7.dp),
                            iconSize = 18.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                entry.song.title,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                entry.song.artist,
                                color = Color.White.copy(alpha = 0.48f),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 2. CURRENTLY PLAYING (IN BETWEEN)
            item(key = "current_song_row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onArtworkClick)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AlbumArtwork(
                            uri = song.albumArtUri,
                            modifier = Modifier.size(46.dp),
                            shape = RoundedCornerShape(7.dp),
                            iconSize = 18.dp
                        )
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color.Black.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "NOW PLAYING",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            song.title,
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            song.artist,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 3. CONTINUE PLAYING (BELOW) — Drag handle reorder + Left/Right swipe to delete!
            item(key = "header_continue") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Continue Playing",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Swipe to remove",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 11.5.sp
                    )
                }
            }

            if (state.queue.isEmpty()) {
                item(key = "empty_queue") {
                    Text(
                        "Queue is empty. Enable ∞ Autoplay or tap Play Next on any song.",
                        color = Color.White.copy(alpha = 0.58f),
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 18.dp)
                    )
                }
            } else {
                itemsIndexed(state.queue, key = { _, e -> "q_${e.uid}" }) { idx, entry ->
                    val isDraggingThis = draggingIndex == idx
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.StartToEnd || value == SwipeToDismissBoxValue.EndToStart) {
                                onRemoveQueue(entry)
                                true
                            } else false
                        }
                    )

                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = true,
                        enableDismissFromEndToStart = true,
                        backgroundContent = {
                            val isRemoving = dismissState.targetValue != SwipeToDismissBoxValue.Settled
                            val alignment = if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                                Alignment.CenterStart
                            } else {
                                Alignment.CenterEnd
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isRemoving) AppleRed else Color.Transparent)
                                    .padding(horizontal = 20.dp),
                                contentAlignment = alignment
                            ) {
                                if (isRemoving) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = Color.White)
                                }
                            }
                        },
                        modifier = Modifier
                            .zIndex(if (isDraggingThis) 1f else 0f)
                            .graphicsLayer {
                                if (isDraggingThis) {
                                    translationY = dragOffsetY
                                    scaleX = 1.03f
                                    scaleY = 1.03f
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDraggingThis) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable { onJumpQueue(entry) }
                                .padding(horizontal = 6.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtwork(
                                uri = entry.song.albumArtUri,
                                modifier = Modifier.size(46.dp),
                                shape = RoundedCornerShape(7.dp),
                                iconSize = 18.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    entry.song.title,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    entry.song.artist + if (entry.isAutoplay) " · Autoplay" else "",
                                    color = Color.White.copy(alpha = 0.62f),
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            // Pure Apple Music 3-bar drag handle (press & drag up/down!)
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .pointerInput(entry.uid, state.queue.size) {
                                        val rowHeightPx = 62.dp.toPx()
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                draggingIndex = state.queue.indexOfFirst { it.uid == entry.uid }
                                                dragOffsetY = 0f
                                            },
                                            onDragEnd = {
                                                draggingIndex = -1
                                                dragOffsetY = 0f
                                            },
                                            onDragCancel = {
                                                draggingIndex = -1
                                                dragOffsetY = 0f
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                if (draggingIndex < 0) return@detectVerticalDragGestures
                                                dragOffsetY += dragAmount
                                                val steps = (dragOffsetY / rowHeightPx).toInt()
                                                if (steps != 0) {
                                                    val target = (draggingIndex + steps).coerceIn(0, state.queue.lastIndex)
                                                    if (target != draggingIndex) {
                                                        onMoveQueue(draggingIndex, target)
                                                        draggingIndex = target
                                                        dragOffsetY -= steps * rowHeightPx
                                                    }
                                                }
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = "Drag to reorder",
                                    tint = Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.size(22.dp)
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
private fun QueueModePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (active) AppleRoseTint else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) Color(0xFF281218) else Color.White,
            modifier = Modifier.size(21.dp)
        )
    }
}

/**
 * Apple Music Sing-style Lyrics view:
 * - Auto-scrolls smoothly to keep the active line in focus
 * - Highlights the CURRENT WORD inside the active line in bright crisp pure white
 * - Includes "+ Download Lyrics" button when offline lyrics are missing (fetches Tamil / English / movie lyrics & saves offline!)
 */
@Composable
private fun LyricsCenterView(
    song: Song,
    lyrics: SongLyrics?,
    isLoading: Boolean,
    isDownloading: Boolean,
    currentPosMs: Long,
    songDurationMs: Long,
    onArtworkClick: () -> Unit,
    onSongTitleClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleFavourite: () -> Unit,
    onOpenMore: () -> Unit,
    onDownloadLyrics: () -> Unit,
    onShareLyrics: () -> Unit
) {
    val listState = rememberLazyListState()
    val activeIdx = remember(lyrics, currentPosMs) {
        if (lyrics == null || !lyrics.isSynced) -1
        else lyrics.lines.indexOfLast { (it.timeMs ?: Long.MAX_VALUE) <= currentPosMs }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
            runCatching { listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0)) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactTrackHeader(
            song = song,
            onArtworkClick = onArtworkClick,
            onSongTitleClick = onSongTitleClick,
            onToggleFavourite = onToggleFavourite,
            onOpenMore = onOpenMore
        )
        Spacer(Modifier.height(10.dp))

        if (isLoading || isDownloading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (isDownloading) "Searching English / Tamil movie lyrics…" else "Loading lyrics…",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 14.sp
                    )
                }
            }
        } else if (lyrics == null || lyrics.lines.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.FormatQuote, null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No Offline Lyrics Yet", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Tap below to download synced English / Tanglish lyrics for this Tamil or English movie song and save it offline.",
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.White)
                            .clickable(onClick = onDownloadLyrics)
                            .padding(horizontal = 22.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download Lyrics", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    lyrics.sourceLabel,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onDownloadLyrics)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Change", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.width(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onShareLyrics)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Share, null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Share", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                itemsIndexed(lyrics.lines) { idx, line ->
                    val isCurrent = !lyrics.isSynced || idx == activeIdx
                    val isPast = lyrics.isSynced && activeIdx >= 0 && idx < activeIdx
                    val text = line.text.ifBlank { "♪" }

                    val displayText = if (lyrics.isSynced && idx == activeIdx && line.timeMs != null) {
                        val nextTime = lyrics.lines.getOrNull(idx + 1)?.timeMs ?: (songDurationMs.coerceAtLeast(line.timeMs + 3500L))
                        val lineDur = (nextTime - line.timeMs).coerceAtLeast(600L)
                        val progress = ((currentPosMs - line.timeMs).toFloat() / lineDur.toFloat()).coerceIn(0f, 1f)
                        buildWordHighlightedLine(text, progress)
                    } else {
                        buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    color = when {
                                        isCurrent -> Color.White
                                        isPast -> Color.White.copy(alpha = 0.34f)
                                        else -> Color.White.copy(alpha = 0.44f)
                                    }
                                )
                            ) { append(text) }
                        }
                    }

                    Text(
                        text = displayText,
                        fontSize = if (idx == activeIdx) 25.sp else 20.sp,
                        fontWeight = if (idx == activeIdx) FontWeight.ExtraBold else FontWeight.SemiBold,
                        lineHeight = if (idx == activeIdx) 32.sp else 26.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = line.timeMs != null) { line.timeMs?.let(onSeek) }
                    )
                }
            }
        }
    }
}

/**
 * Highlights the currently sung word within the active lyric line in crisp bright white
 * while softly dimming upcoming words (Apple Music Sing style).
 */
private fun buildWordHighlightedLine(line: String, progress: Float) = buildAnnotatedString {
    val words = line.split(" ").filter { it.isNotEmpty() }
    if (words.isEmpty()) {
        withStyle(SpanStyle(color = Color.White)) { append(line) }
        return@buildAnnotatedString
    }
    val activeWordIdx = (progress * words.size).toInt().coerceIn(0, words.lastIndex)
    words.forEachIndexed { idx, word ->
        val color = when {
            idx < activeWordIdx -> Color.White.copy(alpha = 0.85f)
            idx == activeWordIdx -> Color(0xFFFFFFFF) // crisp active word
            else -> Color.White.copy(alpha = 0.40f)
        }
        val bg = if (idx == activeWordIdx) Color.White.copy(alpha = 0.14f) else Color.Transparent
        withStyle(SpanStyle(color = color, background = bg)) {
            append(word)
        }
        if (idx < words.lastIndex) append(" ")
    }
}

@Composable
private fun CompactTrackHeader(
    song: Song,
    onArtworkClick: () -> Unit,
    onSongTitleClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onOpenMore: () -> Unit,
    onDownloadStream: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Clicking the album thumbnail opens the large Artwork view!
        AlbumArtwork(
            uri = song.albumArtUri,
            modifier = Modifier
                .size(50.dp)
                .shadow(8.dp, RoundedCornerShape(9.dp))
                .clickable(onClick = onArtworkClick),
            shape = RoundedCornerShape(9.dp),
            iconSize = 20.dp
        )
        Spacer(Modifier.width(12.dp))
        // Clicking the song name opens full-screen Song Details (double-tap to copy any field!)
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onSongTitleClick)
                .padding(vertical = 2.dp)
        ) {
            Text(
                song.title,
                color = Color.White,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                song.artist,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .clickable(onClick = onToggleFavourite),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (song.isFavourite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = "Favourite",
                tint = if (song.isFavourite) AppleRoseTint else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .clickable(onClick = onOpenMore),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.MoreVert, "More", tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun BottomToolIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    active: Boolean,
    activeTint: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) Color.White.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) activeTint else Color.White.copy(alpha = 0.68f),
            modifier = Modifier.size(22.dp)
        )
    }
}
