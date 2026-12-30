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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.R
import com.applemusicoffline.app.data.Album
import com.applemusicoffline.app.data.DirectorPlaylist
import com.applemusicoffline.app.data.GenreGroup
import com.applemusicoffline.app.data.HomeMix
import com.applemusicoffline.app.data.MoodGroup
import com.applemusicoffline.app.data.Playlist
import com.applemusicoffline.app.data.ReplayStats
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.components.CastHeaderButton
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleTextPrimary
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

/**
 * Apple Music Offline Home Tab.
 * Includes every OFFLINE-capable section from official Apple Music documentation:
 *  - Top Picks for You
 *  - Recently Played
 *  - Made for You (smart mixes with custom Apple-style artwork)
 *  - Heavy Rotation
 *  - Find Your Mood (local genres & audio moods)
 *  - Recently Added
 *  - Replay: Your Top Music
 * Omits online-only sections (New Releases catalog, Stations for You radio, Friends).
 */
@Composable
fun HomeScreen(
    songs: List<Song>,
    albums: List<Album>,
    genres: List<GenreGroup>,
    moodGroups: List<MoodGroup>,
    musicDirectors: List<DirectorPlaylist>,
    recentlyPlayed: List<Song>,
    recentlyAddedAlbums: List<Album>,
    heavyRotation: List<Song>,
    homeMixes: List<HomeMix>,
    aiPlaylists: List<Playlist> = emptyList(),
    replayStats: ReplayStats,
    isScanning: Boolean,
    isSmartScanning: Boolean,
    aiQueueCount: Int = 0,
    isCasting: Boolean,
    bottomPadding: PaddingValues,
    onRescan: () -> Unit,
    onOpenSmartScan: () -> Unit,
    onOpenCast: () -> Unit,
    onPlaySong: (List<Song>, Int) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenMix: (HomeMix) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit = {},
    onOpenMood: (MoodGroup) -> Unit,
    onOpenDirector: (DirectorPlaylist) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenFavourites: () -> Unit,
    onOpenReplay: () -> Unit,
    onOpenRecentlyAdded: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 28.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 18.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Home",
                    color = AppleTextPrimary,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    modifier = Modifier.weight(1f)
                )
                // AI Queue & Smart Scan button — matched pixel-for-pixel (38.dp) with Cast & Refresh!
                Box(
                    modifier = Modifier.size(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSmartScanning || aiQueueCount > 0) AppleRed.copy(alpha = 0.26f)
                                else Color.White.copy(alpha = 0.12f)
                            )
                            .clickable(onClick = onOpenSmartScan),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "AI Queue & History",
                            tint = if (isSmartScanning || aiQueueCount > 0) AppleRed else Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                        if (isSmartScanning || aiQueueCount > 0) {
                            CircularProgressIndicator(
                                color = AppleRed,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                    if (aiQueueCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 5.dp, y = (-4).dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(AppleRed)
                                .border(1.5.dp, Color.Black, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = aiQueueCount.coerceAtMost(99).toString(),
                                color = Color.White,
                                fontSize = 9.5.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                CastHeaderButton(isCasting = isCasting, onClick = onOpenCast)
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onRescan),
                    contentAlignment = Alignment.Center
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            color = AppleRed,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Rescan Device Music",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Empty state hint if library hasn't populated yet
        if (songs.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppleCard)
                        .padding(22.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Image(
                            painter = painterResource(id = R.drawable.art_app_icon),
                            contentDescription = null,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = if (isScanning) "Scanning Your Device…" else "No Offline Songs Found",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Copy MP3, M4A, FLAC, or WAV files onto your phone and tap Scan to organize them by Artist, Album, Favourite & Playlist.",
                            color = AppleTextSecondary,
                            fontSize = 13.5.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(AppleRed)
                                .clickable(onClick = onRescan)
                                .padding(horizontal = 22.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rescan Device", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        // 1. TOP PICKS FOR YOU
        item {
            SectionHeader(title = "Top Picks for You")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Featured Favourite Songs tall card
                item {
                    TopPickTallCard(
                        eyebrow = "YOUR COLLECTION",
                        title = "Favourite Songs",
                        subtitle = "${replayStats.favouriteCount} starred offline tracks",
                        coverRes = R.drawable.art_favourites,
                        accentColor = Color(0xFF6A1628),
                        onClick = onOpenFavourites
                    )
                }
                // Featured Heavy Rotation Mix tall card
                item {
                    val hrMix = homeMixes.firstOrNull { it.id == "heavy_rotation" }
                    TopPickTallCard(
                        eyebrow = "MOST PLAYED",
                        title = "Heavy Rotation Mix",
                        subtitle = "${hrMix?.songs?.size ?: 0} songs on repeat",
                        coverRes = R.drawable.art_heavy_rotation,
                        accentColor = Color(0xFF421552),
                        onClick = { hrMix?.let(onOpenMix) }
                    )
                }
                // Top Album Pick if available
                recentlyAddedAlbums.firstOrNull()?.let { album ->
                    item {
                        TopPickAlbumCard(
                            album = album,
                            eyebrow = "RECENTLY ADDED ALBUM",
                            onClick = { onOpenAlbum(album) }
                        )
                    }
                }
                // Replay Card
                item {
                    TopPickTallCard(
                        eyebrow = "ON-DEVICE STATS",
                        title = "Replay: Top Music",
                        subtitle = "${replayStats.totalPlays} plays · ${replayStats.totalMinutes} min",
                        coverRes = R.drawable.art_replay,
                        accentColor = Color(0xFF280B19),
                        onClick = onOpenReplay
                    )
                }
            }
        }

        // 2. RECENTLY PLAYED
        if (recentlyPlayed.isNotEmpty()) {
            item {
                SectionHeader(title = "Recently Played")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(recentlyPlayed, key = { "rp_${it.id}" }) { song ->
                        SquareMediaCard(
                            title = song.title,
                            subtitle = song.artist,
                            artworkUri = song.albumArtUri,
                            onClick = {
                                val idx = recentlyPlayed.indexOf(song)
                                onPlaySong(recentlyPlayed, idx.coerceAtLeast(0))
                            }
                        )
                    }
                }
            }
        }

        // 3. MADE FOR YOU (Custom Artwork Smart Mixes)
        if (homeMixes.isNotEmpty()) {
            item {
                SectionHeader(title = "Made for You")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(homeMixes, key = { it.id }) { mix ->
                        Column(
                            modifier = Modifier
                                .width(156.dp)
                                .clickable { onOpenMix(mix) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(156.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            ) {
                                Image(
                                    painter = painterResource(id = mix.coverRes),
                                    contentDescription = mix.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                                            )
                                        )
                                )
                                Text(
                                    text = mix.title,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 19.sp,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(12.dp)
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = mix.title,
                                color = AppleTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${mix.songs.size} songs · ${mix.subtitle}",
                                color = AppleTextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 3b. CURATED & USER PLAYLISTS (updated automatically across moods, eras & genres — zero "AI" label!)
        if (aiPlaylists.isNotEmpty()) {
            item {
                SectionHeader(title = "Playlists for You")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(aiPlaylists, key = { "home_pl_${it.id}" }) { pl ->
                        Column(
                            modifier = Modifier
                                .width(156.dp)
                                .clickable { onOpenPlaylist(pl) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(156.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(AppleCard)
                            ) {
                                AlbumArtwork(
                                    uri = pl.artworkUri,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxSize(),
                                    iconSize = 44.dp
                                )
                                if (!pl.isGeneratedEraCover) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                                                )
                                            )
                                    )
                                    Text(
                                        text = pl.name,
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 18.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(12.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = pl.name,
                                color = AppleTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pl.songs.size} ${if (pl.songs.size == 1) "song" else "songs"}",
                                color = AppleTextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 4. HEAVY ROTATION
        if (heavyRotation.isNotEmpty()) {
            item {
                SectionHeader(title = "Heavy Rotation")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(heavyRotation.take(15), key = { "hr_${it.id}" }) { song ->
                        SquareMediaCard(
                            title = song.title,
                            subtitle = if (song.playCount > 0) "${song.artist} · ${song.playCount} plays" else song.artist,
                            artworkUri = song.albumArtUri,
                            onClick = {
                                val idx = heavyRotation.indexOf(song)
                                onPlaySong(heavyRotation, idx.coerceAtLeast(0))
                            }
                        )
                    }
                }
            }
        }

        // 5. FIND YOUR MOOD (100% Inbuilt On-Device AI classified from every song's metadata!)
        item {
            SectionHeader(title = "Find Your Mood")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(moodGroups, key = { it.id }) { mood ->
                    val moodIcon = when (mood.id) {
                        "mood_fav" -> Icons.Rounded.Favorite
                        "mood_lossless" -> Icons.Rounded.GraphicEq
                        "mood_focus" -> Icons.Rounded.AutoAwesome
                        else -> Icons.Rounded.PlayArrow
                    }
                    MoodTileCard(
                        title = mood.title,
                        subtitle = mood.subtitle,
                        colors = listOf(Color(mood.colorStart), Color(mood.colorEnd)),
                        icon = moodIcon,
                        onClick = { onOpenMood(mood) }
                    )
                }
            }
        }

        // 5b. MUSIC DIRECTORS (Only available ones in library, with cached Wikipedia portraits!)
        if (musicDirectors.isNotEmpty()) {
            item {
                SectionHeader(title = "Music Directors")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(musicDirectors, key = { it.id }) { dir ->
                        Column(
                            modifier = Modifier
                                .width(126.dp)
                                .clickable { onOpenDirector(dir) },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AlbumArtwork(
                                uri = dir.artworkUri,
                                shape = CircleShape,
                                modifier = Modifier.size(120.dp),
                                iconSize = 36.dp
                            )
                            Spacer(Modifier.height(7.dp))
                            Text(
                                text = dir.name,
                                color = AppleTextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${dir.songs.size} ${if (dir.songs.size == 1) "song" else "songs"}",
                                color = AppleTextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 6. RECENTLY ADDED
        if (recentlyAddedAlbums.isNotEmpty()) {
            item {
                SectionHeader(title = "Recently Added", onSeeAll = onOpenRecentlyAdded)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(recentlyAddedAlbums, key = { "ra_${it.id}" }) { album ->
                        SquareMediaCard(
                            title = album.name,
                            subtitle = album.artist,
                            artworkUri = album.albumArtUri,
                            onClick = { onOpenAlbum(album) }
                        )
                    }
                }
            }
        }

        // 7. REPLAY: YOUR TOP MUSIC
        item {
            SectionHeader(title = "Replay: Your Top Music", onSeeAll = onOpenReplay)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .height(176.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenReplay)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.art_replay),
                    contentDescription = "Replay",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.18f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(20.dp)
                ) {
                    Text(
                        text = "REPLAY · ALL-TIME OFFLINE",
                        color = AppleRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Your Top Music",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${replayStats.totalPlays} plays · ${replayStats.totalMinutes} min · ${replayStats.totalSongsInLibrary} local songs",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("View Insights", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Honest offline scope pill
        item {
            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppleCard)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.OfflinePin,
                    contentDescription = null,
                    tint = AppleTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "100% Offline Mode · Online features (New Releases, Live Radio, Friends) omitted.",
                    color = AppleTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, onSeeAll: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onSeeAll != null) Modifier.clickable(onClick = onSeeAll) else Modifier)
            .padding(start = 18.dp, end = 14.dp, top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = AppleTextPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            modifier = Modifier.weight(1f)
        )
        if (onSeeAll != null) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "See All",
                tint = AppleTextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun TopPickTallCard(
    eyebrow: String,
    title: String,
    subtitle: String,
    coverRes: Int,
    accentColor: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(236.dp)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = eyebrow,
            color = AppleTextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(bottom = 5.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(276.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(accentColor)
        ) {
            Image(
                painter = painterResource(id = coverRes),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, accentColor.copy(alpha = 0.92f))
                        )
                    )
                    .padding(14.dp)
            ) {
                Column {
                    Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, color = Color.White.copy(alpha = 0.8f), fontSize = 12.5.sp)
                }
            }
        }
    }
}

@Composable
private fun TopPickAlbumCard(
    album: Album,
    eyebrow: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(236.dp)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = eyebrow,
            color = AppleTextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(bottom = 5.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(276.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppleCard)
        ) {
            AlbumArtwork(
                uri = album.albumArtUri,
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(16.dp),
                iconSize = 52.dp
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .padding(14.dp)
            ) {
                Column {
                    Text(
                        album.name,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${album.artist} · ${album.songCount} songs",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SquareMediaCard(
    title: String,
    subtitle: String,
    artworkUri: android.net.Uri?,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(152.dp)
            .clickable(onClick = onClick)
    ) {
        AlbumArtwork(
            uri = artworkUri,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(12.dp),
            iconSize = 36.dp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            color = AppleTextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            color = AppleTextSecondary,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MoodTileCard(
    title: String,
    subtitle: String,
    colors: List<Color>,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(152.dp)
            .height(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(colors))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.25f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(30.dp)
        )
        Column(modifier = Modifier.align(Alignment.BottomStart)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Color.White.copy(alpha = 0.78f), fontSize = 11.5.sp)
        }
    }
}
