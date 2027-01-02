package com.applemusicoffline.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.applemusicoffline.app.data.AudioQualityTier
import com.applemusicoffline.app.data.MainTab
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.ui.theme.AppleGlassBorder
import com.applemusicoffline.app.ui.theme.AppleMiniPlayerBg
import com.applemusicoffline.app.ui.theme.AppleNavActiveBlue
import com.applemusicoffline.app.ui.theme.AppleNavActivePill
import com.applemusicoffline.app.ui.theme.AppleNavPillBg
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleTextPrimary
import com.applemusicoffline.app.ui.theme.AppleTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-memory LRU cache for extracted album-art dominant colors (0ms instant lookups).
 */
private val dominantColorCache = LruCache<String, DominantPalette>(200)

@Composable
fun AlbumArtwork(
    uri: Uri?,
    modifier: Modifier = Modifier,
    @DrawableRes fallbackRes: Int? = null,
    shape: Shape = RoundedCornerShape(10.dp),
    iconSize: Dp = 28.dp
) {
    val fallbackBrush = remember(uri) {
        val hash = (uri?.toString()?.hashCode() ?: 0).let { if (it < 0) -it else it }
        val palettes = listOf(
            listOf(Color(0xFF4A1828), Color(0xFF1F0B14)),
            listOf(Color(0xFF1B3049), Color(0xFF0E1724)),
            listOf(Color(0xFF39204A), Color(0xFF170D21)),
            listOf(Color(0xFF4A2A16), Color(0xFF1F120A)),
            listOf(Color(0xFF163D38), Color(0xFF0B1C1A)),
            listOf(Color(0xFF3E1F2A), Color(0xFF1A0D12))
        )
        Brush.linearGradient(palettes[hash % palettes.size])
    }

    val fallbackContent: @Composable () -> Unit = {
        if (fallbackRes != null) {
            Image(
                painter = painterResource(id = fallbackRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(fallbackBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }

    Box(modifier = modifier.clip(shape)) {
        // Render identical fallback underneath while loading / on empty — avoids expensive SubcomposeAsyncImage inside LazyColumn!
        fallbackContent()
        if (uri != null && uri != Uri.EMPTY) {
            val context = LocalContext.current
            val isThumb = iconSize <= 24.dp
            val request = remember(uri, isThumb) {
                ImageRequest.Builder(context)
                    .data(uri)
                    .size(if (isThumb) 200 else 1024)
                    .allowRgb565(isThumb)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

data class DominantPalette(val top: Color, val mid: Color, val bottom: Color)

@Composable
fun rememberDominantColors(
    artworkUri: Uri?,
    songUri: Uri? = null,
    defaultTop: Color = Color(0xFF28282E),
    defaultBottom: Color = Color(0xFF101014)
): DominantPalette {
    val context = LocalContext.current
    val cacheKey = "${artworkUri ?: ""}|${songUri ?: ""}"
    val cached = remember(cacheKey) { dominantColorCache.get(cacheKey) }
    var target by remember(cacheKey) {
        mutableStateOf(
            cached ?: DominantPalette(defaultTop, blendColors(defaultTop, defaultBottom, 0.5f), defaultBottom)
        )
    }

    LaunchedEffect(cacheKey) {
        dominantColorCache.get(cacheKey)?.let {
            target = it
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            // 1. Try decoding via Coil from albumArtUri
            var bmp: Bitmap? = artworkUri?.let { uri ->
                runCatching {
                    val loader = Coil.imageLoader(context)
                    val req = ImageRequest.Builder(context)
                        .data(uri)
                        .size(96, 96)
                        .allowHardware(false)
                        .build()
                    val res = loader.execute(req) as? SuccessResult
                    (res?.drawable as? BitmapDrawable)?.bitmap
                }.getOrNull()
            }
            // 2. Fallback: read embedded artwork bytes straight from audio file (release native handle safely!)
            var ownsBmp = false
            if (bmp == null && songUri != null) {
                bmp = runCatching {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(context, songUri)
                        val bytes = mmr.embeddedPicture
                        if (bytes != null) {
                            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { ownsBmp = true }
                        } else null
                    } finally {
                        runCatching { mmr.release() }
                    }
                }.getOrNull()
            }
            if (bmp == null) return@withContext null

            try {
                runCatching {
                    val p = Palette.from(bmp).maximumColorCount(16).generate()
                // Prioritize the true dominant / vibrant color of the cover art — never fall back to red!
                val topSwatch = p.vibrantSwatch
                    ?: p.dominantSwatch
                    ?: p.darkVibrantSwatch
                    ?: p.mutedSwatch
                    ?: p.lightVibrantSwatch
                val secondarySwatch = p.darkMutedSwatch
                    ?: p.darkVibrantSwatch
                    ?: p.mutedSwatch
                    ?: topSwatch

                if (topSwatch == null) return@runCatching null
                val rawTop = Color(topSwatch.rgb)
                val rawBot = Color(secondarySwatch?.rgb ?: topSwatch.rgb)

                // Keep true hue rich & saturated, darken just enough so white typography pops cleanly
                val cTop = tuneForBackdrop(rawTop, targetMaxLuma = 0.34f, minSatBoost = 1.15f)
                val cMid = tuneForBackdrop(blendColors(rawTop, rawBot, 0.5f), targetMaxLuma = 0.22f, minSatBoost = 1.1f)
                val cBot = tuneForBackdrop(rawBot, targetMaxLuma = 0.13f, minSatBoost = 1.0f)
                DominantPalette(cTop, cMid, cBot)
            }.getOrNull()
            } finally {
                if (ownsBmp) runCatching { bmp.recycle() }
            }
        }
        if (extracted != null) {
            dominantColorCache.put(cacheKey, extracted)
            target = extracted
        }
    }

    val top by animateColorAsState(target.top, tween(420), label = "domTop")
    val mid by animateColorAsState(target.mid, tween(420), label = "domMid")
    val bot by animateColorAsState(target.bottom, tween(420), label = "domBot")
    return DominantPalette(top, mid, bot)
}

private fun tuneForBackdrop(color: Color, targetMaxLuma: Float, minSatBoost: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (color.red * 255).toInt(),
        (color.green * 255).toInt(),
        (color.blue * 255).toInt(),
        hsv
    )
    hsv[1] = (hsv[1] * minSatBoost).coerceIn(0f, 0.88f)
    hsv[2] = hsv[2].coerceIn(0.18f, (targetMaxLuma * 2.1f).coerceIn(0.24f, 0.68f))
    val argb = android.graphics.Color.HSVToColor(hsv)
    return Color(argb).copy(alpha = 1f)
}

private fun blendColors(a: Color, b: Color, t: Float): Color {
    val inv = 1f - t
    return Color(
        red = (a.red * inv + b.red * t).coerceIn(0f, 1f),
        green = (a.green * inv + b.green * t).coerceIn(0f, 1f),
        blue = (a.blue * inv + b.blue * t).coerceIn(0f, 1f),
        alpha = 1f
    )
}

/**
 * Sleek Apple Music capsule scrubber — replaces the chunky vertical Material 3 Slider thumb.
 */
@Composable
fun AppleMusicScrubber(
    valueMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onDragPreview: ((Long?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val safeDur = durationMs.coerceAtLeast(1L).toFloat()
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val fraction = if (isDragging) {
        dragFraction
    } else {
        (valueMs.toFloat() / safeDur).coerceIn(0f, 1f)
    }

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 5.dp,
        animationSpec = tween(140),
        label = "scrubberHeight"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(safeDur) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeek((frac * safeDur).toLong())
                }
            }
            .pointerInput(safeDur) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        dragFraction = frac
                        onDragPreview?.invoke((frac * safeDur).toLong())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        dragFraction = frac
                        onDragPreview?.invoke((frac * safeDur).toLong())
                    },
                    onDragEnd = {
                        onSeek((dragFraction * safeDur).toLong())
                        isDragging = false
                        onDragPreview?.invoke(null)
                    },
                    onDragCancel = {
                        isDragging = false
                        onDragPreview?.invoke(null)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
        ) {
            val r = size.height / 2f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(r, r)
            )
            val fillW = (size.width * fraction).coerceIn(0f, size.width)
            if (fillW > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = if (isDragging) 0.96f else 0.72f),
                    topLeft = Offset.Zero,
                    size = Size(fillW.coerceAtLeast(size.height), size.height),
                    cornerRadius = CornerRadius(r, r)
                )
            }
        }
    }
}

@Composable
fun QualityBadgePill(
    tier: AudioQualityTier,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val label = when (tier) {
        AudioQualityTier.HI_RES_LOSSLESS -> "Hi-Res Lossless"
        AudioQualityTier.LOSSLESS -> "Lossless"
        AudioQualityTier.HIGH_QUALITY -> "AAC"
        AudioQualityTier.STANDARD -> "MP3"
        AudioQualityTier.OTHER -> "Offline"
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

data class PlaybackSourceInfo(
    val shortLabel: String,
    val detailLabel: String,
    val tint: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

fun resolvePlaybackSource(song: Song): PlaybackSourceInfo = when {
    !song.isCloudStream -> PlaybackSourceInfo(
        shortLabel = "Local",
        detailLabel = "Local Device Storage",
        tint = Color(0xFF4CD964),
        icon = Icons.Rounded.Smartphone
    )
    song.cloudProvider == "onedrive" -> PlaybackSourceInfo(
        shortLabel = "OneDrive",
        detailLabel = "OneDrive Cloud Stream",
        tint = Color(0xFF5AC8FA),
        icon = Icons.Rounded.CloudQueue
    )
    song.relativePath.startsWith("Telegram MTProto Stream", ignoreCase = true) -> {
        val botName = song.relativePath
            .substringAfter("Telegram MTProto Stream/", "")
            .trim()
            .trimEnd('/')
        PlaybackSourceInfo(
            shortLabel = if (botName.isNotBlank()) botName else "Telegram Bot",
            detailLabel = if (botName.isNotBlank()) "Streamed from $botName" else "Telegram Bot Stream",
            tint = Color(0xFFBF5AF2),
            icon = Icons.Rounded.SmartToy
        )
    }
    else -> PlaybackSourceInfo(
        shortLabel = "Telegram",
        detailLabel = "Telegram Channel Stream",
        tint = Color(0xFF38A7E5),
        icon = Icons.Rounded.Forum
    )
}

@Composable
fun PlaybackSourcePill(
    song: Song,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val src = resolvePlaybackSource(song)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(src.tint.copy(alpha = 0.16f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = src.icon,
            contentDescription = src.detailLabel,
            tint = src.tint,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = src.shortLabel,
            color = src.tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun CastHeaderButton(
    isCasting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (isCasting) AppleRed.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
            contentDescription = "Cast to TV",
            tint = if (isCasting) AppleRed else Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * 5-bar waveform / equalizer indicator matching Apple Music:
 *  - When [isPlaying] is true: each bar pulses smoothly out-of-phase in a rhythmic beat
 *    (some tall, some small, alternating naturally like live audio).
 *  - When [isPlaying] is false (paused): bars stay COMPLETELY STILL in their exact
 *    resting diamond position `[0.28, 0.58, 0.92, 0.58, 0.28]` with zero animation running.
 */
@Composable
fun AnimatedEqualizerBars(
    isPlaying: Boolean,
    color: Color = AppleRed,
    modifier: Modifier = Modifier,
    barCount: Int = 5
) {
    val staticHeights = floatArrayOf(0.28f, 0.58f, 0.92f, 0.58f, 0.28f)
    val minHeights = floatArrayOf(0.22f, 0.26f, 0.34f, 0.24f, 0.20f)
    val maxHeights = floatArrayOf(0.68f, 0.96f, 1.00f, 0.88f, 0.62f)
    val durationsMs = intArrayOf(520, 390, 460, 360, 560)

    val animatedFractions: List<Float> = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "eq_bars")
        List(barCount) { i ->
            val idx = i % 5
            val state = transition.animateFloat(
                initialValue = minHeights[idx],
                targetValue = maxHeights[idx],
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = durationsMs[idx],
                        delayMillis = idx * 55,
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "eq_bar_$i"
            )
            state.value
        }
    } else {
        List(barCount) { i -> staticHeights[i % 5] }
    }

    Canvas(modifier = modifier.size(16.dp)) {
        val slotW = size.width / barCount
        val barW = (slotW * 0.56f).coerceAtLeast(2.2f)
        val corner = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f)
        for (i in 0 until barCount) {
            val h = (size.height * animatedFractions[i].coerceIn(0.18f, 1f)).coerceAtLeast(barW)
            val left = i * slotW + (slotW - barW) / 2f
            val top = (size.height - h) / 2f
            drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(left, top),
                size = androidx.compose.ui.geometry.Size(barW, h),
                cornerRadius = corner
            )
        }
    }
}

@Composable
fun SongRowItem(
    song: Song,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    trackNumber: Int? = null,
    isCurrentSong: Boolean = false,
    isPlaying: Boolean = false,
    showArtwork: Boolean = true,
    trailingSubtitle: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isCurrentSong) AppleRed.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (trackNumber != null) {
            Box(
                modifier = Modifier.width(28.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (isCurrentSong) {
                    AnimatedEqualizerBars(
                        isPlaying = isPlaying,
                        color = AppleRed,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Text(
                        text = trackNumber.toString(),
                        color = AppleTextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else if (showArtwork) {
            Box {
                AlbumArtwork(
                    uri = song.albumArtUri,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(7.dp),
                    iconSize = 20.dp
                )
                if (isCurrentSong) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedEqualizerBars(
                            isPlaying = isPlaying,
                            color = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = song.title,
                    color = if (isCurrentSong) AppleRed else AppleTextPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (song.isFavourite) {
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "Favourite",
                        tint = AppleRed,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = trailingSubtitle ?: "${song.artist} · ${song.formattedDuration}",
                color = AppleTextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Official Apple Music badge: downloaded local songs show circular ↓;
        // Telegram stream-only songs have NO ↓ badge (matches your uploaded screenshot!).
        if (!song.isCloudStream) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = "Downloaded",
                    tint = Color(0xFF141418),
                    modifier = Modifier.size(13.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
        }

        IconButton(onClick = onMoreClick) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options",
                tint = AppleTextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Solid opaque Apple Music Mini Player pill matching Screenshot 6 — zero bleed-through!
 */
@Composable
fun MiniPlayerBar(
    song: Song,
    isPlaying: Boolean,
    isBuffering: Boolean = false,
    progress: Float,
    isCasting: Boolean,
    castDeviceName: String?,
    onClick: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(AppleMiniPlayerBg) // 100% opaque!
            .border(1.dp, AppleGlassBorder, shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumArtwork(
                uri = song.albumArtUri,
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(8.dp),
                iconSize = 18.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isCasting && castDeviceName != null) {
                        "Casting to $castDeviceName"
                    } else song.artist,
                    color = if (isCasting) AppleRed else AppleTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onPlayPause, modifier = Modifier.size(38.dp)) {
                if (isBuffering) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            IconButton(onClick = onNext, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        // Subtle progress bar at bottom edge
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 2.dp)
                .height(2.dp)
                .background(Color.White.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(2.dp)
                    .background(AppleRed)
            )
        }
    }
}

/**
 * Solid opaque 4-tab floating pill bar (Home, Library, Search, Discover) with dynamic
 * center-split physics:
 *  - When Telegram bot results are tucked away (`hasTuckedResults = true`),
 *    [Home | Library] glide smoothly left and [Search | Discover] glide smoothly right
 *    with a crisp physical spring brake/jerk at their resting stops.
 *  - A white highlighted Up-Arrow pops into the center gap — tap OR drag upward to reopen!
 *  - When cancelled (`X`), the arrow shrinks away and both sides snap back smoothly into one pill.
 */
@Composable
fun FloatingBottomNavBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    hasTuckedResults: Boolean = false,
    isLoadingTuckedResults: Boolean = false,
    onExpandResults: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Crisp spring with subtle physical overshoot "brake jerk" on arrival!
    val splitSpring = spring<androidx.compose.ui.unit.Dp>(
        dampingRatio = 0.54f,
        stiffness = 340f
    )
    val splitGap by animateDpAsState(
        targetValue = if (hasTuckedResults) 62.dp else 0.dp,
        animationSpec = splitSpring,
        label = "navSplitGap"
    )
    val sidePad by animateDpAsState(
        targetValue = if (hasTuckedResults) 10.dp else 14.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 380f),
        label = "navSidePad"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (hasTuckedResults) 32.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "navInnerCorner"
    )
    val arrowProgress by animateFloatAsState(
        targetValue = if (hasTuckedResults) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "navCenterArrow"
    )

    val safeSplitGap = splitGap.coerceAtLeast(0.dp)
    val safeInnerCorner = innerCorner.coerceIn(0.dp, 34.dp)
    val outerShape = RoundedCornerShape(36.dp)
    val leftPodShape = RoundedCornerShape(
        topStart = 34.dp, bottomStart = 34.dp,
        topEnd = safeInnerCorner, bottomEnd = safeInnerCorner
    )
    val rightPodShape = RoundedCornerShape(
        topStart = safeInnerCorner, bottomStart = safeInnerCorner,
        topEnd = 34.dp, bottomEnd = 34.dp
    )
    val isSplitVisual = safeSplitGap > 2.dp || hasTuckedResults

    // Live vertical drag offset for the center white Up-Arrow handle
    val density = LocalDensity.current
    val expandThresholdPx = with(density) { 22.dp.toPx() }
    var arrowDragY by remember { mutableFloatStateOf(0f) }
    val animatedArrowDragY by animateFloatAsState(
        targetValue = arrowDragY,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "arrowDragY"
    )

    LaunchedEffect(hasTuckedResults) {
        if (!hasTuckedResults) arrowDragY = 0f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f), Color.Black)
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = sidePad.coerceAtLeast(8.dp), vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        // Unified outer border only when joined (seamless single Apple Music pill!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .then(
                    if (!isSplitVisual) {
                        Modifier
                            .shadow(18.dp, outerShape, ambientColor = Color.Black, spotColor = Color.Black)
                            .border(1.dp, AppleGlassBorder, outerShape)
                    } else Modifier
                )
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // LEFT POD: Home + Library (slides left with brake jerk!)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(66.dp)
                        .then(
                            if (isSplitVisual) {
                                Modifier.shadow(14.dp, leftPodShape, ambientColor = Color.Black, spotColor = Color.Black)
                            } else Modifier
                        )
                        .clip(leftPodShape)
                        .background(AppleNavPillBg)
                        .then(
                            if (isSplitVisual) {
                                Modifier.border(
                                    1.dp,
                                    AppleGlassBorder.copy(alpha = (arrowProgress).coerceIn(0f, 1f)),
                                    leftPodShape
                                )
                            } else Modifier
                        )
                        .padding(start = 5.dp, end = if (isSplitVisual) 5.dp else 0.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NavPillItem(
                        label = "Home",
                        icon = Icons.Rounded.Home,
                        selected = activeTab == MainTab.HOME,
                        compact = isSplitVisual,
                        onClick = { onSelectTab(MainTab.HOME) },
                        modifier = Modifier.weight(1f)
                    )
                    NavPillItem(
                        label = "Library",
                        icon = Icons.Rounded.LibraryMusic,
                        selected = activeTab == MainTab.LIBRARY,
                        compact = isSplitVisual,
                        onClick = { onSelectTab(MainTab.LIBRARY) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Dynamic center gap created by the left/right spring split
                if (safeSplitGap > 0.dp) {
                    Spacer(Modifier.width(safeSplitGap))
                }

                // RIGHT POD: Search + Discover (slides right with brake jerk!)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(66.dp)
                        .then(
                            if (isSplitVisual) {
                                Modifier.shadow(14.dp, rightPodShape, ambientColor = Color.Black, spotColor = Color.Black)
                            } else Modifier
                        )
                        .clip(rightPodShape)
                        .background(AppleNavPillBg)
                        .then(
                            if (isSplitVisual) {
                                Modifier.border(
                                    1.dp,
                                    AppleGlassBorder.copy(alpha = (arrowProgress).coerceIn(0f, 1f)),
                                    rightPodShape
                                )
                            } else Modifier
                        )
                        .padding(start = if (isSplitVisual) 5.dp else 0.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NavPillItem(
                        label = "Search",
                        icon = Icons.Rounded.Search,
                        selected = activeTab == MainTab.SEARCH,
                        compact = isSplitVisual,
                        onClick = { onSelectTab(MainTab.SEARCH) },
                        modifier = Modifier.weight(1f)
                    )
                    NavPillItem(
                        label = "Discover",
                        icon = Icons.Rounded.Public,
                        selected = activeTab == MainTab.GLOBAL,
                        compact = isSplitVisual,
                        onClick = { onSelectTab(MainTab.GLOBAL) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Center White Highlighted Up-Arrow Handle (tap OR drag upward to open results!)
        if (arrowProgress > 0.02f) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val s = arrowProgress.coerceIn(0f, 1.15f)
                        scaleX = s
                        scaleY = s
                        alpha = arrowProgress.coerceIn(0f, 1f)
                        translationY = animatedArrowDragY.coerceIn(-48f, 10f)
                    }
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f))
                    .border(1.2.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (arrowDragY <= -expandThresholdPx) {
                                    onExpandResults()
                                }
                                arrowDragY = 0f
                            },
                            onDragCancel = { arrowDragY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                arrowDragY = (arrowDragY + dragAmount).coerceIn(-64f, 10f)
                            }
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onExpandResults
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .shadow(12.dp, CircleShape, ambientColor = Color.White, spotColor = Color.White)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoadingTuckedResults) {
                        CircularProgressIndicator(
                            color = Color(0xFF141418).copy(alpha = 0.7f),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Drag up or tap to reopen Telegram results",
                        tint = Color(0xFF121216),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun NavPillItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) AppleNavActiveBlue else Color.White.copy(alpha = 0.9f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(if (selected) AppleNavActivePill else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 7.dp, horizontal = if (compact) 1.dp else 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(if (compact) 20.dp else 22.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            fontSize = if (compact) 10.sp else 11.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}
