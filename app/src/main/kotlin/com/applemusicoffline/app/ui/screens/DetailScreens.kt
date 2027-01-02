package com.applemusicoffline.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.R
import com.applemusicoffline.app.data.Album
import com.applemusicoffline.app.data.Artist
import com.applemusicoffline.app.data.AudioQualityTier
import com.applemusicoffline.app.data.HomeMix
import com.applemusicoffline.app.data.Playlist
import com.applemusicoffline.app.data.ReplayStats
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.formatMillis
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.components.SongRowItem
import com.applemusicoffline.app.ui.components.AnimatedEqualizerBars
import com.applemusicoffline.app.ui.components.rememberDominantColors
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

/**
 * Album Detail Screen closely mirroring Screenshot 5:
 *  - Immersive blurred artwork backdrop + dominant gradient fade
 *  - Circular Back (left), Share & More (right)
 *  - Centered Album title, clickable Artist name, metadata line (Genre · Year · Lossless)
 *  - Shuffle circle | Wide white Play pill | Pin/Check circle
 *  - Numbered tracklist with subtle offline badge & More menu
 *  - Bottom release / track count / total duration / storage info block
 */
@Composable
fun AlbumDetailScreen(
    album: Album,
    currentSongId: Long?,
    isPlaying: Boolean = false,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onArtistClick: (String) -> Unit,
    onPlayAlbum: (Int, Boolean) -> Unit,
    onTogglePin: () -> Unit,
    onShareAlbum: () -> Unit,
    onSongMore: (Song) -> Unit,
    isDownloadingAll: Boolean = false,
    onDownloadAll: (() -> Unit)? = null
) {
    val dominant = rememberDominantColors(
        artworkUri = album.albumArtUri,
        songUri = album.songs.firstOrNull()?.uri,
        defaultTop = Color(0xFF28282E),
        defaultBottom = Color(0xFF101014)
    )
    var showMenu by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(dominant.bottom)) {
        // Ambient artwork at top with lightweight GPU blur for smooth 120fps scrolling
        AlbumArtwork(
            uri = album.albumArtUri,
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .blur(18.dp),
            shape = RoundedCornerShape(0.dp),
            iconSize = 20.dp
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.25f),
                        0.38f to dominant.top.copy(alpha = 0.85f),
                        0.68f to dominant.bottom,
                        1.0f to Color(0xFF0A0A0C)
                    )
                )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 36.dp)
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Spacer(Modifier.weight(1f))
                    if (onDownloadAll != null && album.songs.any { it.isCloudStream }) {
                        CircleDownloadAllButton(isDownloadingAll, onDownloadAll)
                        Spacer(Modifier.width(10.dp))
                    }
                    CircleIconButton(Icons.Rounded.Share, "Share", onShareAlbum)
                    Spacer(Modifier.width(10.dp))
                    Box {
                        CircleIconButton(Icons.Rounded.MoreVert, "More") { showMenu = true }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            containerColor = AppleCardElevated
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (album.isPinned) "Unpin Album" else "Pin Album", color = Color.White) },
                                leadingIcon = { Icon(Icons.Rounded.PushPin, null, tint = AppleRed) },
                                onClick = { showMenu = false; onTogglePin() }
                            )
                            DropdownMenuItem(
                                text = { Text("Share Tracklist", color = Color.White) },
                                leadingIcon = { Icon(Icons.Rounded.Share, null, tint = Color.White) },
                                onClick = { showMenu = false; onShareAlbum() }
                            )
                        }
                    }
                }
            }

            // Centered Album Art + Titles + Action Pills
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AlbumArtwork(
                        uri = album.albumArtUri,
                        modifier = Modifier
                            .size(220.dp)
                            .shadow(22.dp, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        iconSize = 60.dp
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = album.name,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = 29.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = album.artist,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.clickable { onArtistClick(album.artist) }
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        val meta = buildList {
                            if (album.genre.isNotBlank()) add(album.genre)
                            if (album.year > 0) add(album.year.toString())
                        }.joinToString(" · ")
                        Text(meta, color = Color.White.copy(alpha = 0.68f), fontSize = 12.5.sp)
                        if (album.isLossless) {
                            Text(" · ", color = Color.White.copy(alpha = 0.5f), fontSize = 12.5.sp)
                            Icon(Icons.Rounded.GraphicEq, null, tint = Color.White.copy(alpha = 0.82f), modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                if (album.isHiRes) AudioQualityTier.HI_RES_LOSSLESS.badge else AudioQualityTier.LOSSLESS.badge,
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))

                    // Exact Screenshot 5 3-button row: Shuffle circle | White Play pill | Pin/Check circle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable {
                                    if (album.songs.isNotEmpty()) {
                                        onPlayAlbum(album.songs.indices.random(), true)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Shuffle, "Shuffle", tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Row(
                            modifier = Modifier
                                .width(156.dp)
                                .height(50.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color.White)
                                .clickable { onPlayAlbum(0, false) },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play", color = Color.Black, fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(14.dp))
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(if (album.isPinned) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.14f))
                                .clickable(onClick = onTogglePin),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (album.isPinned) Icons.Rounded.Check else Icons.Rounded.PushPin,
                                contentDescription = "Pin Album",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }

            // Numbered Tracklist
            itemsIndexed(album.songs, key = { _, s -> s.id }) { idx, song ->
                HorizontalDivider(
                    modifier = Modifier.padding(start = 44.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = Color.White.copy(alpha = 0.10f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlayAlbum(idx, false) }
                        .padding(start = 18.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.width(26.dp), contentAlignment = Alignment.CenterStart) {
                        if (song.id == currentSongId) {
                            AnimatedEqualizerBars(
                                isPlaying = isPlaying,
                                color = AppleRed,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            // Sequential order (1, 2, 3...) so partial albums never show confusing gaps like 2, 3, 4, 7, 8!
                            Text(
                                text = (idx + 1).toString(),
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 15.sp
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            color = if (song.id == currentSongId) AppleRed else Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = song.artist,
                            color = Color.White.copy(alpha = 0.62f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.OfflinePin,
                        contentDescription = "Offline",
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                    IconButton(onClick = { onSongMore(song) }) {
                        Icon(Icons.Rounded.MoreVert, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Bottom Album Metadata Footer (like Screenshot 5)
            item {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    thickness = 0.5.dp,
                    color = Color.White.copy(alpha = 0.12f)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp)
                ) {
                    if (album.year > 0) {
                        Text("Released ${album.year}", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    }
                    val totalMin = (album.totalDurationMs / 60_000L).coerceAtLeast(1L)
                    Text(
                        "${album.songCount} ${if (album.songCount == 1) "song" else "songs"}, $totalMin minutes",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    val folder = album.songs.firstOrNull()?.relativePath?.ifBlank { "On-Device Storage" } ?: "On-Device Storage"
                    Text("LOCAL FOLDER", color = Color.White.copy(alpha = 0.4f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    Text(folder, color = Color.White.copy(alpha = 0.68f), fontSize = 12.5.sp)
                }
            }
        }
    }
}

@Composable
fun ArtistDetailScreen(
    artist: Artist,
    currentSongId: Long?,
    isPlaying: Boolean = false,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onPlaySongs: (List<Song>, Int, Boolean) -> Unit,
    onTogglePin: () -> Unit,
    onSongMore: (Song) -> Unit,
    isDownloadingAll: Boolean = false,
    onDownloadAll: (() -> Unit)? = null
) {
    val dominant = rememberDominantColors(
        artworkUri = artist.albumArtUri,
        songUri = artist.songs.firstOrNull()?.uri,
        defaultTop = Color(0xFF28282E),
        defaultBottom = Color(0xFF101014)
    )
    val topSongs = remember(artist.songs) {
        artist.songs.sortedWith(compareByDescending<Song> { it.playCount }.thenBy { it.title.lowercase() }).take(8)
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Full-screen HD artist portrait hero header (like official Apple Music Artist page!)
        AlbumArtwork(
            uri = artist.albumArtUri,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp),
            iconSize = 64.dp
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(390.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.22f),
                        0.50f to dominant.top.copy(alpha = 0.35f),
                        0.85f to Color.Black.copy(alpha = 0.90f),
                        1.0f to Color.Black
                    )
                )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 36.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Spacer(Modifier.weight(1f))
                    if (onDownloadAll != null && artist.songs.any { it.isCloudStream }) {
                        CircleDownloadAllButton(isDownloadingAll, onDownloadAll)
                        Spacer(Modifier.width(10.dp))
                    }
                    CircleIconButton(
                        icon = if (artist.isPinned) Icons.Rounded.Check else Icons.Rounded.PushPin,
                        desc = "Pin Artist",
                        onClick = onTogglePin
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 150.dp, start = 24.dp, end = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(artist.name, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text("${artist.albumCount} ${if (artist.albumCount == 1) "album" else "albums"} · ${artist.songCount} ${if (artist.songCount == 1) "song" else "songs"}", color = Color.White.copy(alpha = 0.80f), fontSize = 14.sp)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White)
                                .clickable { if (artist.songs.isNotEmpty()) onPlaySongs(artist.songs, 0, false) }
                                .padding(horizontal = 26.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black)
                            Spacer(Modifier.width(4.dp))
                            Text("Play", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable {
                                    if (artist.songs.isNotEmpty()) onPlaySongs(artist.songs, artist.songs.indices.random(), true)
                                }
                                .padding(horizontal = 22.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, tint = Color.White, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }

            if (artist.albums.isNotEmpty()) {
                item {
                    Text(
                        "Albums",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(artist.albums, key = { it.id }) { alb ->
                            Column(
                                modifier = Modifier
                                    .width(142.dp)
                                    .clickable { onOpenAlbum(alb) }
                            ) {
                                AlbumArtwork(alb.albumArtUri, Modifier.fillMaxWidth().aspectRatio(1f), shape = RoundedCornerShape(10.dp))
                                Spacer(Modifier.height(5.dp))
                                Text(alb.name, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (alb.year > 0) Text(alb.year.toString(), color = AppleTextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }

            item {
                Text(
                    "Top Songs",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
            itemsIndexed(topSongs, key = { _, s -> "top_${s.id}" }) { idx, song ->
                SongRowItem(
                    song = song,
                    isCurrentSong = song.id == currentSongId,
                    isPlaying = isPlaying,
                    onClick = { onPlaySongs(topSongs, idx, false) },
                    onMoreClick = { onSongMore(song) }
                )
            }

            if (artist.songs.size > topSongs.size) {
                item {
                    Text(
                        "All Songs (${artist.songCount})",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
                itemsIndexed(artist.songs, key = { _, s -> "all_${s.id}" }) { idx, song ->
                    SongRowItem(
                        song = song,
                        isCurrentSong = song.id == currentSongId,
                        isPlaying = isPlaying,
                        onClick = { onPlaySongs(artist.songs, idx, false) },
                        onMoreClick = { onSongMore(song) }
                    )
                }
            }
        }
    }
}

@Composable
fun SongCollectionDetailScreen(
    title: String,
    subtitle: String,
    description: String?,
    songs: List<Song>,
    artworkUri: android.net.Uri?,
    fallbackCoverRes: Int?,
    currentSongId: Long?,
    isPlaying: Boolean = false,
    isCustomPlaylist: Boolean = false,
    isPinned: Boolean = false,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onPlaySongs: (List<Song>, Int, Boolean) -> Unit,
    onSongMore: (Song) -> Unit,
    onTogglePin: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onExport: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    isDownloadingAll: Boolean = false,
    onDownloadAll: (() -> Unit)? = null,
    enableSearch: Boolean = false,
    extraHeaderActions: (@Composable RowScope.() -> Unit)? = null
) {
    var showMenu by remember { mutableStateOf(false) }
    var isSearchOpen by rememberSaveable(title) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(title) { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val imeOpen = androidx.compose.foundation.layout.WindowInsets.ime
        .getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

    androidx.compose.runtime.LaunchedEffect(isSearchOpen) {
        if (isSearchOpen && enableSearch) runCatching { focusRequester.requestFocus() }
    }
    androidx.compose.runtime.LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && isSearchOpen) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    val filteredSongs = remember(songs, searchQuery, enableSearch) {
        val q = searchQuery.trim()
        if (!enableSearch || q.isEmpty()) songs
        else songs.filter { s ->
            s.title.contains(q, ignoreCase = true) ||
                s.artist.contains(q, ignoreCase = true) ||
                s.albumArtist.contains(q, ignoreCase = true) ||
                s.album.contains(q, ignoreCase = true) ||
                s.genre.contains(q, ignoreCase = true) ||
                (s.year > 0 && s.year.toString().contains(q))
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF4B1426), Color.Black))
                )
        )

        val hasMiniPlayer = bottomPadding.calculateBottomPadding() > 120.dp
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (enableSearch && isSearchOpen && imeOpen) Modifier.imePadding() else Modifier),
                contentPadding = PaddingValues(
                    bottom = when {
                        enableSearch && isSearchOpen && imeOpen -> 74.dp
                        enableSearch && hasMiniPlayer -> 246.dp
                        enableSearch -> 176.dp
                        else -> bottomPadding.calculateBottomPadding() + 36.dp
                    }
                )
            ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Spacer(Modifier.weight(1f))
                    if (onDownloadAll != null && songs.any { it.isCloudStream }) {
                        CircleDownloadAllButton(isDownloadingAll, onDownloadAll)
                        Spacer(Modifier.width(8.dp))
                    }
                    extraHeaderActions?.invoke(this)
                    if (isCustomPlaylist || onTogglePin != null) {
                        Box {
                            CircleIconButton(Icons.Rounded.MoreVert, "More") { showMenu = true }
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                                containerColor = AppleCardElevated
                            ) {
                                onTogglePin?.let {
                                    DropdownMenuItem(
                                        text = { Text(if (isPinned) "Unpin" else "Pin to Library", color = Color.White) },
                                        leadingIcon = { Icon(Icons.Rounded.PushPin, null, tint = AppleRed) },
                                        onClick = { showMenu = false; it() }
                                    )
                                }
                                onRename?.let {
                                    DropdownMenuItem(
                                        text = { Text("Edit Name & Description", color = Color.White) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = Color.White) },
                                        onClick = { showMenu = false; it() }
                                    )
                                }
                                onExport?.let {
                                    DropdownMenuItem(
                                        text = { Text("Export as .m3u8", color = Color.White) },
                                        leadingIcon = { Icon(Icons.Rounded.FileDownload, null, tint = Color.White) },
                                        onClick = { showMenu = false; it() }
                                    )
                                }
                                onDelete?.let {
                                    DropdownMenuItem(
                                        text = { Text("Delete Playlist", color = AppleRed) },
                                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = AppleRed) },
                                        onClick = { showMenu = false; it() }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AlbumArtwork(
                        uri = artworkUri,
                        fallbackRes = fallbackCoverRes,
                        modifier = Modifier
                            .size(210.dp)
                            .shadow(20.dp, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        iconSize = 54.dp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, color = AppleTextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
                    if (!description.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(description, color = Color.White.copy(alpha = 0.68f), fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White)
                                .clickable { if (songs.isNotEmpty()) onPlaySongs(songs, 0, false) }
                                .padding(horizontal = 28.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black)
                            Spacer(Modifier.width(4.dp))
                            Text("Play", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable { if (songs.isNotEmpty()) onPlaySongs(songs, songs.indices.random(), true) }
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, tint = Color.White, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }

            if (filteredSongs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (enableSearch && searchQuery.isNotBlank()) {
                                "No songs matching \"${searchQuery.trim()}\""
                            } else {
                                "No songs in this collection yet.\nTap the ⋮ button on any song to add or favourite it."
                            },
                            color = AppleTextSecondary,
                            textAlign = TextAlign.Center,
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                itemsIndexed(filteredSongs, key = { idx, s -> "${s.id}_$idx" }) { idx, song ->
                    SongRowItem(
                        song = song,
                        isCurrentSong = song.id == currentSongId,
                        isPlaying = isPlaying,
                        onClick = { onPlaySongs(filteredSongs, idx, false) },
                        onMoreClick = { onSongMore(song) }
                    )
                }
            }
        }
        }

        if (enableSearch) {
            val capsuleShape = RoundedCornerShape(28.dp)
            if (isSearchOpen) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .then(if (imeOpen) Modifier.imePadding() else Modifier.navigationBarsPadding())
                        .padding(horizontal = 14.dp)
                        .padding(bottom = if (imeOpen) 10.dp else if (hasMiniPlayer) 170.dp else 100.dp)
                        .height(50.dp)
                        .shadow(14.dp, capsuleShape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(capsuleShape)
                        .background(com.applemusicoffline.app.ui.theme.AppleMiniPlayerBg)
                        .border(1.dp, com.applemusicoffline.app.ui.theme.AppleGlassBorder, capsuleShape)
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                "Search $title…",
                                color = AppleTextSecondary,
                                fontSize = 14.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                            cursorBrush = SolidColor(AppleRed),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (searchQuery.isNotEmpty()) {
                                searchQuery = ""
                            } else {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                isSearchOpen = false
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = if (searchQuery.isNotEmpty()) "Clear search" else "Close search",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = if (hasMiniPlayer) 170.dp else 100.dp)
                        .size(52.dp)
                        .shadow(14.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(CircleShape)
                        .background(com.applemusicoffline.app.ui.theme.AppleMiniPlayerBg)
                        .border(1.dp, com.applemusicoffline.app.ui.theme.AppleGlassBorder, CircleShape)
                        .clickable { isSearchOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = "Search $title",
                        tint = Color.White,
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ReplayDetailScreen(
    stats: ReplayStats,
    currentSongId: Long?,
    isPlaying: Boolean = false,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onPlaySong: (List<Song>, Int) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onSongMore: (Song) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 36.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.art_replay),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black))
                        )
                )
                Box(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(14.dp)
                ) {
                    CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text("REPLAY · ON-DEVICE STATS", color = AppleRed, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("Your Top Music", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("Tracked privately on your phone — 100% offline", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp)
                }
            }
        }

        // Stat grid
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Total Plays", stats.totalPlays.toString(), Modifier.weight(1f))
                    StatCard("Minutes Listened", stats.totalMinutes.toString(), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Library Songs", stats.totalSongsInLibrary.toString(), Modifier.weight(1f))
                    StatCard("Lossless Tracks", stats.losslessCount.toString(), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Artists", stats.totalArtists.toString(), Modifier.weight(1f))
                    StatCard("Favourites", stats.favouriteCount.toString(), Modifier.weight(1f))
                }
            }
        }

        if (stats.topSongs.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Start playing your offline music to unlock Top Songs, Top Artists & Top Albums rankings.",
                        color = AppleTextSecondary,
                        textAlign = TextAlign.Center,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            item {
                Text("Top Songs", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 6.dp))
            }
            val songList = stats.topSongs.map { it.first }
            itemsIndexed(stats.topSongs) { idx, (song, count) ->
                SongRowItem(
                    song = song,
                    trackNumber = idx + 1,
                    isCurrentSong = song.id == currentSongId,
                    isPlaying = isPlaying,
                    trailingSubtitle = "${song.artist} · $count plays",
                    onClick = { onPlaySong(songList, idx) },
                    onMoreClick = { onSongMore(song) }
                )
            }

            if (stats.topArtists.isNotEmpty()) {
                item {
                    Text("Top Artists", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 18.dp, top = 20.dp, bottom = 10.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(stats.topArtists) { idx, (artist, count) ->
                            Column(
                                modifier = Modifier
                                    .width(120.dp)
                                    .clickable { onOpenArtist(artist) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AlbumArtwork(artist.albumArtUri, shape = CircleShape, modifier = Modifier.size(112.dp))
                                Spacer(Modifier.height(6.dp))
                                Text("#${idx + 1} ${artist.name}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("$count plays", color = AppleTextSecondary, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }

            if (stats.topAlbums.isNotEmpty()) {
                item {
                    Text("Top Albums", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 18.dp, top = 20.dp, bottom = 10.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(stats.topAlbums) { idx, (album, count) ->
                            Column(
                                modifier = Modifier
                                    .width(136.dp)
                                    .clickable { onOpenAlbum(album) }
                            ) {
                                AlbumArtwork(album.albumArtUri, shape = RoundedCornerShape(10.dp), modifier = Modifier.size(136.dp))
                                Spacer(Modifier.height(6.dp))
                                Text("#${idx + 1} ${album.name}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("$count plays", color = AppleTextSecondary, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AppleCard)
            .padding(16.dp)
    ) {
        Text(value, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(label, color = AppleTextSecondary, fontSize = 12.5.sp)
    }
}

@Composable
private fun CircleDownloadAllButton(
    isDownloading: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(enabled = !isDownloading, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isDownloading) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Icon(
                Icons.Rounded.ArrowDownward,
                contentDescription = "Download all missing songs to device",
                tint = Color.White,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun CircleIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, tint = Color.White, modifier = Modifier.size(21.dp))
    }
}
