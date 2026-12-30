package com.applemusicoffline.app.ui.screens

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.Album
import com.applemusicoffline.app.data.Artist
import com.applemusicoffline.app.data.GenreGroup
import com.applemusicoffline.app.data.Playlist
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.components.CastHeaderButton
import com.applemusicoffline.app.ui.components.SongRowItem
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleTextPrimary
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

@Composable
fun SearchScreen(
    query: String,
    songs: List<Song>,
    albums: List<Album>,
    artists: List<Artist>,
    playlists: List<Playlist>,
    genres: List<GenreGroup>,
    recentSearches: List<String>,
    currentSongId: Long?,
    isPlaying: Boolean = false,
    isCasting: Boolean,
    hasTelegramConfig: Boolean = false,
    isSyncingTelegram: Boolean = false,
    geminiApiKey: String = "",
    selectedGeminiModel: String = com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO,
    bottomPadding: PaddingValues,
    onQueryChange: (String) -> Unit,
    onCommitSearch: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    onOpenCast: () -> Unit,
    onSyncTelegram: () -> Unit = {},
    onOpenTelegramStream: () -> Unit = {},
    onSearchInGlobal: (String) -> Unit = {},
    onPlaySongs: (List<Song>, Int) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenFavourites: () -> Unit,
    onOpenRecentlyAdded: () -> Unit,
    onSongMore: (Song) -> Unit
) {
    val cloudCount = remember(songs) { songs.count { it.isCloudStream } }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboardOnScroll = remember(focusManager, keyboardController) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 1f) {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                }
                return Offset.Zero
            }
        }
    }
    var debouncedQ by remember { mutableStateOf(query.trim().lowercase()) }
    LaunchedEffect(query) {
        if (query.isBlank()) {
            debouncedQ = ""
        } else {
            delay(110L)
            debouncedQ = query.trim().lowercase()
        }
    }
    val q = debouncedQ
    val matchedSongs = remember(q, songs) {
        if (q.isEmpty()) emptyList() else {
            // Deduplicate matching songs by normalized title, ALWAYS preferring the LOCAL copy over cloud!
            val qCanon = com.applemusicoffline.app.data.MusicRepository.canonicalArtistKey(q)
            val scored = songs.mapNotNull { song ->
                val canonBonus = if (qCanon.length >= 3 && (
                        com.applemusicoffline.app.data.MusicRepository.matchAllKnownDirectors(song.albumArtist)
                            .any { com.applemusicoffline.app.data.MusicRepository.canonicalArtistKey(it) == qCanon } ||
                        com.applemusicoffline.app.data.MusicRepository.splitIndividualArtists(song.artist)
                            .any { com.applemusicoffline.app.data.MusicRepository.canonicalArtistKey(it) == qCanon }
                    )
                ) 0.95f else 0f
                val score = maxOf(
                    fuzzyMatchScore(q, song.title) * 1.3f,
                    fuzzyMatchScore(q, song.album) * 1.05f,
                    fuzzyMatchScore(q, song.artist) * 1.0f,
                    fuzzyMatchScore(q, song.albumArtist) * 1.0f,
                    fuzzyMatchScore(q, song.genre) * 0.8f,
                    canonBonus
                )
                if (score > 0f) song to score else null
            }
            // Reuse the app-wide priority rule:
            // Local (1st) -> Lossless/Hi-Res -> larger size -> Telegram (2nd) -> OneDrive (3rd)
            com.applemusicoffline.app.data.MusicRepository
                .deduplicateByPriority(scored.sortedByDescending { it.second }.map { it.first })
                .take(45)
        }
    }
    val matchedArtists = remember(q, artists) {
        if (q.isEmpty()) emptyList() else {
            val qCanon = com.applemusicoffline.app.data.MusicRepository.canonicalArtistKey(q)
            artists.mapNotNull { a ->
                val canonHit = if (qCanon.length >= 3 && com.applemusicoffline.app.data.MusicRepository.canonicalArtistKey(a.name) == qCanon) 1.0f else 0f
                val s = maxOf(fuzzyMatchScore(q, a.name), canonHit)
                if (s > 0f) a to s else null
            }.sortedByDescending { it.second }.map { it.first }.take(12)
        }
    }
    val matchedAlbums = remember(q, albums) {
        if (q.isEmpty()) emptyList() else {
            val qCanon = com.applemusicoffline.app.data.MusicRepository.canonicalArtistKey(q)
            albums.mapNotNull { alb ->
                val canonHit = if (qCanon.length >= 3 && com.applemusicoffline.app.data.MusicRepository.matchAllKnownDirectors(alb.artist)
                        .any { com.applemusicoffline.app.data.MusicRepository.canonicalArtistKey(it) == qCanon }
                ) 0.95f else 0f
                val s = maxOf(fuzzyMatchScore(q, alb.name) * 1.2f, fuzzyMatchScore(q, alb.artist), canonHit)
                if (s > 0f) alb to s else null
            }.sortedByDescending { it.second }.map { it.first }.take(14)
        }
    }
    val matchedPlaylists = remember(q, playlists) {
        if (q.isEmpty()) emptyList() else {
            playlists.mapNotNull { pl ->
                val s = fuzzyMatchScore(q, pl.name)
                if (s > 0f) pl to s else null
            }.sortedByDescending { it.second }.map { it.first }.take(10)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 18.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Search",
                color = AppleTextPrimary,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (hasTelegramConfig) Color(0xFF1A3242) else Color.White.copy(alpha = 0.10f))
                    .clickable(enabled = !isSyncingTelegram, onClick = onSyncTelegram),
                contentAlignment = Alignment.Center
            ) {
                if (isSyncingTelegram) {
                    CircularProgressIndicator(color = Color(0xFF5AC8FA), strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(
                        Icons.Rounded.CloudSync,
                        contentDescription = "Sync Telegram Channel",
                        tint = if (hasTelegramConfig) Color(0xFF5AC8FA) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            CastHeaderButton(isCasting = isCasting, onClick = onOpenCast)
        }

        // Apple Music Search Pill Input
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(AppleCard)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = AppleTextSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = if (cloudCount > 0) "Local & Telegram Songs, Artists, Albums" else "Artists, Songs, Albums & Playlists",
                        color = AppleTextSecondary,
                        fontSize = 15.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.5.sp),
                    cursorBrush = SolidColor(AppleRed),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onCommitSearch(query) }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                }
            }
            com.applemusicoffline.app.ui.components.VoiceSearchMicButton(
                activeLanguageHint = "Auto",
                geminiApiKey = geminiApiKey,
                selectedGeminiModel = selectedGeminiModel,
                onResultQuery = { englishQuery ->
                    onQueryChange(englishQuery)
                    onCommitSearch(englishQuery)
                }
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(dismissKeyboardOnScroll),
            contentPadding = PaddingValues(top = 10.dp, bottom = bottomPadding.calculateBottomPadding() + 28.dp)
        ) {
            if (q.isEmpty()) {
                // Recent Searches
                if (recentSearches.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Recent Searches", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                "Clear",
                                color = AppleRed,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable(onClick = onClearRecents)
                            )
                        }
                    }
                    items(recentSearches) { recent ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onQueryChange(recent) }
                                .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.History, null, tint = AppleTextSecondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(recent, color = Color.White, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onRemoveRecent(recent) }) {
                                Icon(Icons.Rounded.Close, null, tint = AppleTextSecondary, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }

                // Quick Offline + Telegram Collections
                item {
                    Text(
                        "Browse Library & Cloud",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BrowseTile("Favourites", Icons.Rounded.Star, listOf(Color(0xFFFA233B), Color(0xFF7D1128)), Modifier.weight(1f), onOpenFavourites)
                        BrowseTile("Lossless", Icons.Rounded.GraphicEq, listOf(Color(0xFF0E7490), Color(0xFF1E3A8A)), Modifier.weight(1f)) {
                            onOpenGenre("__LOSSLESS__")
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BrowseTile("Recently Added", Icons.Rounded.Schedule, listOf(Color(0xFF334155), Color(0xFF9F1239)), Modifier.weight(1f), onOpenRecentlyAdded)
                        BrowseTile(
                            title = if (cloudCount > 0) "Cloud Stream ($cloudCount)" else "Cloud Stream",
                            icon = Icons.Rounded.CloudSync,
                            colors = listOf(Color(0xFF0284C7), Color(0xFF0F172A)),
                            modifier = Modifier.weight(1f),
                            onClick = onOpenTelegramStream
                        )
                    }
                }

                // Genre tiles detected from device
                if (genres.isNotEmpty()) {
                    item {
                        Text(
                            "Genres on Your Device",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 10.dp)
                        )
                    }
                    val paletteList = listOf(
                        listOf(Color(0xFFBE185D), Color(0xFF4C1D95)),
                        listOf(Color(0xFF0F766E), Color(0xFF1E3A8A)),
                        listOf(Color(0xFFB45309), Color(0xFF7C2D12)),
                        listOf(Color(0xFF1D4ED8), Color(0xFF312E81)),
                        listOf(Color(0xFF047857), Color(0xFF064E3B)),
                        listOf(Color(0xFF991B1B), Color(0xFF450A0A))
                    )
                    items(genres.chunked(2)) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            row.forEach { g ->
                                val c = paletteList[kotlin.math.abs(g.name.hashCode()) % paletteList.size]
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(86.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Brush.linearGradient(c))
                                        .clickable { onOpenGenre(g.name) }
                                        .padding(14.dp)
                                ) {
                                    Column(modifier = Modifier.align(Alignment.BottomStart)) {
                                        Text(g.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${g.songCount} songs", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                    }
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                // Live Search Results
                val totalHits = matchedSongs.size + matchedArtists.size + matchedAlbums.size + matchedPlaylists.size
                if (totalHits == 0) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 64.dp, start = 24.dp, end = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.Search, null, tint = AppleTextSecondary, modifier = Modifier.size(44.dp))
                                Spacer(Modifier.height(10.dp))
                                Text("No Results for \"$query\"", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Searches downloaded songs & synced Telegram channel tracks.",
                                    color = AppleTextSecondary,
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(18.dp))
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(Color(0xFF1A3242))
                                        .clickable { onSearchInGlobal(query) }
                                        .padding(horizontal = 18.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Public, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Search Discover",
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                if (matchedArtists.isNotEmpty()) {
                    item { SearchSectionTitle("Artists") }
                    items(matchedArtists, key = { "sa_${it.name}" }) { artist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onCommitSearch(query)
                                    onOpenArtist(artist)
                                }
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtwork(artist.albumArtUri, shape = CircleShape, modifier = Modifier.size(50.dp), iconSize = 22.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    artist.name,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "Artist · ${artist.songCount} ${if (artist.songCount == 1) "song" else "songs"}",
                                    color = AppleTextSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                        }
                    }
                }

                if (matchedAlbums.isNotEmpty()) {
                    item { SearchSectionTitle("Albums") }
                    items(matchedAlbums, key = { "sal_${it.id}" }) { album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onCommitSearch(query)
                                    onOpenAlbum(album)
                                }
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtwork(album.albumArtUri, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(50.dp), iconSize = 22.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(album.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Album · ${album.artist}", color = AppleTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                        }
                    }
                }

                if (matchedPlaylists.isNotEmpty()) {
                    item { SearchSectionTitle("Playlists") }
                    items(matchedPlaylists, key = { "sp_${it.id}" }) { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onCommitSearch(query)
                                    onOpenPlaylist(pl)
                                }
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtwork(pl.artworkUri, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(50.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    pl.name,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "Playlist · ${pl.songCount} ${if (pl.songCount == 1) "song" else "songs"}",
                                    color = AppleTextSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                        }
                    }
                }

                if (matchedSongs.isNotEmpty()) {
                    item { SearchSectionTitle("Songs") }
                    items(matchedSongs, key = { "ss_${it.id}" }) { song ->
                        SongRowItem(
                            song = song,
                            isCurrentSong = song.id == currentSongId,
                            isPlaying = isPlaying,
                            trailingSubtitle = if (song.isCloudStream) {
                                val src = if (song.cloudProvider == "onedrive") "OneDrive Stream" else "Telegram Stream"
                                "${song.artist} · $src · ${song.formattedDuration}"
                            } else null,
                            onClick = {
                                onCommitSearch(query)
                                val idx = matchedSongs.indexOf(song)
                                onPlaySongs(matchedSongs, idx.coerceAtLeast(0))
                            },
                            onMoreClick = { onSongMore(song) }
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF1A3242))
                                .clickable { onSearchInGlobal(query) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Public, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Search \"$query\" in Discover",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ChevronRight, null, tint = Color(0xFF5AC8FA), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSectionTitle(title: String) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 6.dp)
    )
}

@Composable
private fun BrowseTile(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(colors))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.25f), modifier = Modifier.align(Alignment.TopEnd).size(30.dp))
        Text(
            text = title,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomStart)
        )
    }
}

/**
 * Phonetic + typo-tolerant fuzzy scorer for local offline search:
 * - Exact substring hit -> 100
 * - Phonetic normalized hit (e.g. "oli" -> "Olli", "aluma" -> "Aaluma", "dema" -> "Dheema") -> 80
 * - Token prefix/substring phonetic hit -> 65
 * - Levenshtein edit distance <= 1 (short words) or <= 2 (longer words) -> 45..60
 */
private fun fuzzyMatchScore(rawQuery: String, rawTarget: String): Float {
    val q = rawQuery.trim().lowercase()
    val t = rawTarget.trim().lowercase()
    if (q.isEmpty() || t.isEmpty()) return 0f
    if (t == q) return 120f
    if (t.startsWith(q)) return 105f
    if (t.contains(q)) return 95f

    val pq = phoneticNormalize(q)
    val pt = phoneticNormalize(t)
    if (pq.isNotEmpty() && pt.isNotEmpty()) {
        if (pt == pq) return 90f
        if (pt.startsWith(pq)) return 82f
        if (pt.contains(pq)) return 76f
    }

    val qWords = pq.split(" ").filter { it.isNotEmpty() }
    val tWords = pt.split(" ").filter { it.isNotEmpty() }
    if (qWords.isEmpty() || tWords.isEmpty()) return 0f

    var totalScore = 0f
    var matchedWords = 0
    for (qw in qWords) {
        var bestWordScore = 0f
        val maxDist = when {
            qw.length <= 2 -> 0
            qw.length <= 5 -> 1
            else -> 2
        }
        for (tw in tWords) {
            val s = when {
                tw == qw -> 70f
                tw.startsWith(qw) -> 62f
                tw.contains(qw) -> 55f
                maxDist > 0 && kotlin.math.abs(tw.length - qw.length) <= maxDist -> {
                    val d = levenshteinDistance(qw, tw)
                    if (d <= maxDist) (52f - d * 12f) else 0f
                }
                // Also compare prefix of long target word against query word (e.g. "katuv" vs "katuvakula")
                maxDist > 0 && tw.length > qw.length + 1 -> {
                    val d = levenshteinDistance(qw, tw.take(qw.length))
                    if (d <= 1) 42f else 0f
                }
                else -> 0f
            }
            if (s > bestWordScore) bestWordScore = s
        }
        if (bestWordScore > 0f) {
            matchedWords++
            totalScore += bestWordScore
        }
    }
    return if (matchedWords == qWords.size) totalScore / qWords.size else 0f
}

private fun phoneticNormalize(s: String): String {
    val cleaned = s.lowercase()
        .replace(Regex("""[^a-z0-9\s]"""), " ")
        .replace("aa", "a")
        .replace("ee", "i")
        .replace("oo", "u")
        .replace("th", "t")
        .replace("dh", "d")
        .replace("bh", "b")
        .replace("kh", "k")
        .replace("gh", "g")
        .replace("ph", "f")
        .replace("sh", "s")
        .replace("zh", "l")
        .replace("w", "v")
        .replace("z", "s")
    // Collapse consecutive duplicate characters (e.g. "olli" -> "oli", "belli" -> "beli")
    val sb = StringBuilder(cleaned.length)
    var prev = '\u0000'
    for (ch in cleaned) {
        if (ch == ' ' && prev == ' ') continue
        if (ch != ' ' && ch == prev) continue
        sb.append(ch)
        prev = ch
    }
    return sb.toString().trim()
}

private fun levenshteinDistance(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    val prev = IntArray(b.length + 1) { it }
    val curr = IntArray(b.length + 1)
    for (i in 1..a.length) {
        curr[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
        }
        curr.copyInto(prev)
    }
    return prev[b.length]
}
