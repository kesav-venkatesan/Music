package com.applemusicoffline.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.R
import com.applemusicoffline.app.data.Album
import com.applemusicoffline.app.data.Artist
import com.applemusicoffline.app.data.DirectorPlaylist
import com.applemusicoffline.app.data.GenreGroup
import com.applemusicoffline.app.data.LibrarySection
import com.applemusicoffline.app.data.PinType
import com.applemusicoffline.app.data.PinnedItem
import com.applemusicoffline.app.data.Playlist
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.SongSortOrder
import com.applemusicoffline.app.ui.components.AlbumArtwork
import com.applemusicoffline.app.ui.components.CastHeaderButton
import com.applemusicoffline.app.ui.components.SongRowItem
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextPrimary
import com.applemusicoffline.app.ui.theme.AppleTextSecondary

@Composable
fun LibraryScreen(
    section: LibrarySection?,
    songs: List<Song>,
    albums: List<Album>,
    artists: List<Artist>,
    playlists: List<Playlist>,
    musicDirectors: List<DirectorPlaylist>,
    genres: List<GenreGroup>,
    favouriteSongs: List<Song>,
    pinnedItems: List<PinnedItem>,
    recentlyAddedAlbums: List<Album>,
    trimTrashCount: Int,
    telegramCloudCount: Int = 0,
    oneDriveCloudCount: Int = 0,
    currentSongId: Long?,
    isPlaying: Boolean = false,
    sortOrder: SongSortOrder,
    includeShortAudio: Boolean,
    isCasting: Boolean,
    bottomPadding: PaddingValues,
    onSelectSection: (LibrarySection?) -> Unit,
    onSortChange: (SongSortOrder) -> Unit,
    onToggleIncludeShort: () -> Unit,
    onRescan: () -> Unit,
    onOpenCast: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onImportPlaylist: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenDirector: (DirectorPlaylist) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenTrimTrash: () -> Unit,
    onOpenTelegramStream: () -> Unit = {},
    onOpenOneDriveStream: () -> Unit = {},
    onOpenStreams: () -> Unit = {},
    onOpenDownloaded: () -> Unit = {},
    onOpenRecentlyAdded: () -> Unit = {},
    onOpenDuplicates: () -> Unit = {},
    onOpenOrganizer: () -> Unit = {},
    duplicateAlbumsCount: Int = 0,
    onOpenFavourites: () -> Unit,
    onOpenPinned: (PinnedItem) -> Unit,
    onUnpin: (PinnedItem) -> Unit,
    onPlaySongs: (List<Song>, Int, Boolean) -> Unit,
    onSongMore: (Song) -> Unit
) {
    var showHeaderMenu by remember { mutableStateOf(false) }
    val sectionStateHolder = rememberSaveableStateHolder()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Header bar matching official Apple Music Library screenshot:
        // Large bold "Library" + circular [+≡] New Playlist button + circular [⋮] More button!
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = if (section == null) 18.dp else 8.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (section != null) {
                IconButton(onClick = { onSelectSection(null) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = AppleRed
                    )
                }
            }
            Text(
                text = section?.label ?: "Library",
                color = AppleTextPrimary,
                fontSize = if (section == null) 36.sp else 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
                modifier = Modifier.weight(1f)
            )
            if (section == null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1F1F23))
                        .clickable(onClick = onCreatePlaylist),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = "New Playlist",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            Box {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1F1F23))
                        .clickable { showHeaderMenu = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Library Options", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                DropdownMenu(
                    expanded = showHeaderMenu,
                    onDismissRequest = { showHeaderMenu = false },
                    containerColor = AppleCardElevated
                ) {
                    DropdownMenuItem(
                        text = { Text("Cast to TV", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.Cast, null, tint = if (isCasting) AppleRed else Color.White) },
                        onClick = { showHeaderMenu = false; onOpenCast() }
                    )
                    DropdownMenuItem(
                        text = { Text("Import Playlist File (.m3u/.pls)", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.FileUpload, null, tint = AppleRed) },
                        onClick = { showHeaderMenu = false; onImportPlaylist() }
                    )
                    DropdownMenuItem(
                        text = { Text("OneDrive Stream", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.CloudQueue, null, tint = Color(0xFF5AC8FA)) },
                        onClick = { showHeaderMenu = false; onOpenOneDriveStream() }
                    )
                    DropdownMenuItem(
                        text = { Text("Telegram Stream", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.CloudQueue, null, tint = Color(0xFF38A7E5)) },
                        onClick = { showHeaderMenu = false; onOpenTelegramStream() }
                    )
                    DropdownMenuItem(
                        text = { Text("Music Trim to Trash", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = AppleTextSecondary) },
                        onClick = { showHeaderMenu = false; onOpenTrimTrash() }
                    )
                    DropdownMenuItem(
                        text = { Text("AI Library Organizer", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed) },
                        onClick = { showHeaderMenu = false; onOpenOrganizer() }
                    )
                    DropdownMenuItem(
                        text = { Text("Find Duplicate Songs", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = Color(0xFFFF9F0A)) },
                        onClick = { showHeaderMenu = false; onOpenDuplicates() }
                    )
                    DropdownMenuItem(
                        text = { Text("Rescan Device Audio", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null, tint = Color.White) },
                        onClick = { showHeaderMenu = false; onRescan() }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (includeShortAudio) "Hide Short Clips & Ringtones" else "Include Short Clips (<10s)",
                                color = Color.White
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.MusicNote, null, tint = AppleTextSecondary) },
                        onClick = { showHeaderMenu = false; onToggleIncludeShort() }
                    )
                }
            }
        }

        // Quick pill switcher when inside a section
        if (section != null) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(LibrarySection.entries.filter { it != LibrarySection.MUSIC_DIRECTORS }) { s ->
                    val selected = s == section
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selected) AppleRed else AppleCard)
                            .clickable { onSelectSection(s) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = s.label,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        sectionStateHolder.SaveableStateProvider(key = "lib_${section?.name ?: "ROOT"}") {
            when (section) {
                null -> LibraryRootContent(
                playlistsCount = playlists.size + 1, // includes Favourite Songs
                artistsCount = artists.size,
                albumsCount = albums.size,
                songsCount = songs.size,
                musicDirectorsCount = musicDirectors.size,
                genresCount = genres.size,
                trimTrashCount = trimTrashCount,
                telegramCloudCount = telegramCloudCount,
                oneDriveCloudCount = oneDriveCloudCount,
                favouritesCount = favouriteSongs.size,
                pinnedItems = pinnedItems,
                recentlyAddedAlbums = recentlyAddedAlbums,
                bottomPadding = bottomPadding,
                onSelectSection = onSelectSection,
                onOpenFavourites = onOpenFavourites,
                onOpenTrimTrash = onOpenTrimTrash,
                onOpenTelegramStream = onOpenTelegramStream,
                onOpenOneDriveStream = onOpenOneDriveStream,
                onOpenStreams = onOpenStreams,
                onOpenDownloaded = onOpenDownloaded,
                onOpenRecentlyAdded = onOpenRecentlyAdded,
                onOpenOrganizer = onOpenOrganizer,
                duplicateAlbumsCount = duplicateAlbumsCount,
                onImportPlaylist = onImportPlaylist,
                onOpenAlbum = onOpenAlbum,
                onOpenPinned = onOpenPinned,
                onUnpin = onUnpin
            )
            LibrarySection.PLAYLISTS -> PlaylistsSectionContent(
                playlists = playlists,
                albums = albums,
                artists = artists,
                musicDirectors = musicDirectors,
                favouriteSongs = favouriteSongs,
                bottomPadding = bottomPadding,
                onCreatePlaylist = onCreatePlaylist,
                onImportPlaylist = onImportPlaylist,
                onOpenFavourites = onOpenFavourites,
                onOpenPlaylist = onOpenPlaylist,
                onOpenAlbum = onOpenAlbum,
                onOpenArtist = onOpenArtist,
                onOpenDirector = onOpenDirector
            )
            LibrarySection.ARTISTS -> ArtistsSectionContent(
                artists = artists,
                bottomPadding = bottomPadding,
                onOpenArtist = onOpenArtist
            )
            LibrarySection.ALBUMS -> AlbumsSectionContent(
                albums = albums,
                bottomPadding = bottomPadding,
                onOpenAlbum = onOpenAlbum
            )
            LibrarySection.SONGS -> SongsSectionContent(
                songs = songs,
                currentSongId = currentSongId,
                isPlaying = isPlaying,
                sortOrder = sortOrder,
                bottomPadding = bottomPadding,
                onSortChange = onSortChange,
                onPlaySongs = onPlaySongs,
                onSongMore = onSongMore
            )
            LibrarySection.MUSIC_DIRECTORS -> MusicDirectorsSectionContent(
                musicDirectors = musicDirectors,
                bottomPadding = bottomPadding,
                onOpenDirector = onOpenDirector
            )
            LibrarySection.GENRES -> GenresSectionContent(
                genres = genres,
                bottomPadding = bottomPadding,
                onOpenGenre = onOpenGenre
            )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryRootContent(
    playlistsCount: Int,
    artistsCount: Int,
    albumsCount: Int,
    songsCount: Int,
    musicDirectorsCount: Int,
    genresCount: Int,
    trimTrashCount: Int,
    telegramCloudCount: Int,
    oneDriveCloudCount: Int,
    favouritesCount: Int,
    pinnedItems: List<PinnedItem>,
    recentlyAddedAlbums: List<Album>,
    bottomPadding: PaddingValues,
    onSelectSection: (LibrarySection) -> Unit,
    onOpenFavourites: () -> Unit,
    onOpenTrimTrash: () -> Unit,
    onOpenTelegramStream: () -> Unit,
    onOpenOneDriveStream: () -> Unit,
    onOpenStreams: () -> Unit,
    onOpenDownloaded: () -> Unit,
    onOpenRecentlyAdded: () -> Unit,
    onOpenOrganizer: () -> Unit,
    duplicateAlbumsCount: Int,
    onImportPlaylist: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenPinned: (PinnedItem) -> Unit,
    onUnpin: (PinnedItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 28.dp)
    ) {
        // Apple Music Pinned items section
        if (pinnedItems.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.PushPin, null, tint = AppleRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pinned", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("Hold to unpin", color = AppleTextSecondary, fontSize = 11.5.sp)
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(pinnedItems, key = { it.key }) { pin ->
                        Column(
                            modifier = Modifier
                                .width(112.dp)
                                .combinedClickable(
                                    onClick = { onOpenPinned(pin) },
                                    onLongClick = { onUnpin(pin) }
                                )
                        ) {
                            AlbumArtwork(
                                uri = pin.artworkUri,
                                fallbackRes = pin.fallbackArtRes,
                                shape = if (pin.type == PinType.ARTIST) CircleShape else RoundedCornerShape(12.dp),
                                modifier = Modifier.size(112.dp),
                                iconSize = 28.dp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                pin.title,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                pin.type.name.lowercase().replaceFirstChar { it.uppercase() },
                                color = AppleTextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        // Compact Official Apple Music Library Category Rows + unified Streams (Telegram + OneDrive)
        // Import Playlist File stays tucked cleanly inside the top-right ⋮ menu!
        item {
            LibraryMenuRow(Icons.AutoMirrored.Rounded.PlaylistPlay, "Playlists") {
                onSelectSection(LibrarySection.PLAYLISTS)
            }
            LibraryDivider()
            LibraryMenuRow(Icons.Rounded.Mic, "Artists") {
                onSelectSection(LibrarySection.ARTISTS)
            }
            LibraryDivider()
            LibraryMenuRow(Icons.Rounded.LibraryMusic, "Albums") {
                onSelectSection(LibrarySection.ALBUMS)
            }
            LibraryDivider()
            LibraryMenuRow(Icons.Rounded.MusicNote, "Songs") {
                onSelectSection(LibrarySection.SONGS)
            }
            LibraryDivider()
            LibraryMenuRow(Icons.Rounded.ArrowCircleDown, "Downloaded") {
                onOpenDownloaded()
            }
            LibraryDivider()
            LibraryMenuRow(Icons.Rounded.Schedule, "Recently Added") {
                onOpenRecentlyAdded()
            }
            LibraryDivider()
            LibraryMenuRow(Icons.Rounded.CloudQueue, "Streams") {
                onOpenStreams()
            }
            LibraryDivider()
            LibraryMenuRow(Icons.AutoMirrored.Rounded.QueueMusic, "Genres") {
                onSelectSection(LibrarySection.GENRES)
            }
            LibraryDivider()
            LibraryMenuRow(Icons.Rounded.StarOutline, "Favourites") {
                onOpenFavourites()
            }
            LibraryDivider()
            LibraryMenuRow(
                icon = Icons.Rounded.AutoAwesome,
                label = "AI Library Organizer"
            ) {
                onOpenOrganizer()
            }
        }

        // Recently Added 2-column grid
        if (recentlyAddedAlbums.isNotEmpty()) {
            item {
                Text(
                    text = "Recently Added",
                    color = AppleTextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 8.dp)
                )
            }
            val pairs = recentlyAddedAlbums.chunked(2)
            items(pairs) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { album ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenAlbum(album) }
                        ) {
                            AlbumArtwork(
                                uri = album.albumArtUri,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f),
                                shape = RoundedCornerShape(12.dp),
                                iconSize = 36.dp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                album.name,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                album.artist,
                                color = AppleTextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun LibraryMenuRow(
    icon: ImageVector,
    label: String,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(15.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 16.5.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(AppleRed)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LibraryDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 55.dp, end = 18.dp),
        thickness = 0.5.dp,
        color = AppleSeparator.copy(alpha = 0.42f)
    )
}

@Composable
private fun PlaylistsSectionContent(
    playlists: List<Playlist>,
    albums: List<Album>,
    artists: List<Artist>,
    musicDirectors: List<DirectorPlaylist>,
    favouriteSongs: List<Song>,
    bottomPadding: PaddingValues,
    onCreatePlaylist: () -> Unit,
    onImportPlaylist: () -> Unit,
    onOpenFavourites: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenDirector: (DirectorPlaylist) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 28.dp)
    ) {
        // Action buttons: New Playlist & Import Playlist
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleCard)
                        .clickable(onClick = onCreatePlaylist)
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, tint = AppleRed, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Playlist", color = AppleRed, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleCard)
                        .clickable(onClick = onImportPlaylist)
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.FileUpload, null, tint = AppleRed, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import .m3u/.pls", color = AppleRed, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Favourite Songs Smart Playlist
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenFavourites)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.art_favourites),
                    contentDescription = "Favourite Songs",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Favourite Songs", color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("${favouriteSongs.size} songs · Smart Playlist", color = AppleTextSecondary, fontSize = 13.sp)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
            }
            LibraryDivider()
        }

        items(playlists, key = { it.id }) { pl ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenPlaylist(pl) }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArtwork(
                    uri = pl.artworkUri,
                    fallbackRes = pl.fallbackArtRes ?: R.drawable.art_recently_added,
                    modifier = Modifier.size(62.dp),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(pl.name, color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val meta = buildString {
                        append("${pl.songCount} songs")
                        if (pl.sourceName != null) append(" · Imported")
                    }
                    Text(meta, color = AppleTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
            }
            LibraryDivider()
        }

        if (albums.isNotEmpty()) {
            item {
                Text(
                    text = "Album Playlists",
                    color = AppleTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 18.dp, top = 20.dp, bottom = 6.dp)
                )
            }
            items(albums, key = { "ap_${it.id}" }) { alb ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAlbum(alb) }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArtwork(
                        uri = alb.albumArtUri,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(56.dp),
                        iconSize = 24.dp
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(alb.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${alb.songCount} ${if (alb.songCount == 1) "song" else "songs"}", color = AppleTextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                }
                LibraryDivider()
            }
        }

        if (musicDirectors.isNotEmpty()) {
            item {
                Text(
                    text = "Music Directors",
                    color = AppleTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 18.dp, top = 20.dp, bottom = 6.dp)
                )
            }
            items(musicDirectors, key = { it.id }) { md ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDirector(md) }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArtwork(
                        uri = md.artworkUri,
                        shape = CircleShape,
                        modifier = Modifier.size(56.dp),
                        iconSize = 24.dp
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(md.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(md.subtitle, color = AppleTextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                }
                LibraryDivider()
            }
        }

        if (artists.isNotEmpty()) {
            item {
                Text(
                    text = "Artist Playlists",
                    color = AppleTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 18.dp, top = 20.dp, bottom = 6.dp)
                )
            }
            items(artists, key = { "artp_${it.name}" }) { art ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenArtist(art) }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArtwork(
                        uri = art.albumArtUri,
                        shape = CircleShape,
                        modifier = Modifier.size(56.dp),
                        iconSize = 24.dp
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(art.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${art.songCount} ${if (art.songCount == 1) "song" else "songs"}", color = AppleTextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
                }
                LibraryDivider()
            }
        }
    }
}

@Composable
private fun MusicDirectorsSectionContent(
    musicDirectors: List<DirectorPlaylist>,
    bottomPadding: PaddingValues,
    onOpenDirector: (DirectorPlaylist) -> Unit
) {
    if (musicDirectors.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "No music directors detected yet. Run Smart AI Scan to populate composer metadata & portraits.",
                color = AppleTextSecondary,
                fontSize = 14.sp
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 28.dp)
    ) {
        items(musicDirectors, key = { it.id }) { md ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenDirector(md) }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArtwork(
                    uri = md.artworkUri,
                    shape = CircleShape,
                    modifier = Modifier.size(58.dp),
                    iconSize = 24.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(md.name, color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(md.subtitle, color = AppleTextSecondary, fontSize = 13.sp)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
            }
            LibraryDivider()
        }
    }
}

@Composable
private fun GenresSectionContent(
    genres: List<GenreGroup>,
    bottomPadding: PaddingValues,
    onOpenGenre: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 28.dp)
    ) {
        items(genres, key = { it.name }) { genre ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenGenre(genre.name) }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArtwork(
                    uri = genre.artworkUri,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(56.dp),
                    iconSize = 24.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(genre.name, color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${genre.songCount} ${if (genre.songCount == 1) "song" else "songs"}", color = AppleTextSecondary, fontSize = 13.sp)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary)
            }
            LibraryDivider()
        }
    }
}

@Composable
private fun ArtistsSectionContent(
    artists: List<Artist>,
    bottomPadding: PaddingValues,
    onOpenArtist: (Artist) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 28.dp)
    ) {
        items(artists, key = { it.name }) { artist ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenArtist(artist) }
                    .padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArtwork(
                    uri = artist.albumArtUri,
                    shape = CircleShape,
                    modifier = Modifier.size(56.dp),
                    iconSize = 24.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(artist.name, color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val albLabel = if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums"
                    val sngLabel = if (artist.songCount == 1) "1 song" else "${artist.songCount} songs"
                    Text("$albLabel · $sngLabel", color = AppleTextSecondary, fontSize = 13.sp)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = AppleTextSecondary.copy(alpha = 0.6f))
            }
            HorizontalDivider(
                modifier = Modifier.padding(start = 88.dp, end = 18.dp),
                thickness = 0.5.dp,
                color = AppleSeparator.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun AlbumsSectionContent(
    albums: List<Album>,
    bottomPadding: PaddingValues,
    onOpenAlbum: (Album) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = bottomPadding.calculateBottomPadding() + 28.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(albums, key = { it.id }) { album ->
            Column(modifier = Modifier.clickable { onOpenAlbum(album) }) {
                AlbumArtwork(
                    uri = album.albumArtUri,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                    shape = RoundedCornerShape(12.dp),
                    iconSize = 38.dp
                )
                Spacer(Modifier.height(6.dp))
                Text(album.name, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(album.artist, color = AppleTextSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SongsSectionContent(
    songs: List<Song>,
    currentSongId: Long?,
    isPlaying: Boolean = false,
    sortOrder: SongSortOrder,
    bottomPadding: PaddingValues,
    onSortChange: (SongSortOrder) -> Unit,
    onPlaySongs: (List<Song>, Int, Boolean) -> Unit,
    onSongMore: (Song) -> Unit
) {
    var showSortMenu by remember { mutableStateOf(false) }
    val sorted = remember(songs, sortOrder) {
        when (sortOrder) {
            SongSortOrder.TITLE -> songs.sortedBy { it.title.lowercase() }
            SongSortOrder.ARTIST -> songs.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            SongSortOrder.ALBUM -> songs.sortedWith(compareBy({ it.album.lowercase() }, { it.trackNumber }))
            SongSortOrder.RECENTLY_ADDED -> songs.sortedByDescending { it.dateAddedSec }
            SongSortOrder.MOST_PLAYED -> songs.sortedByDescending { it.playCount }
            SongSortOrder.DURATION -> songs.sortedByDescending { it.durationMs }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 28.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleCard)
                        .clickable { if (sorted.isNotEmpty()) onPlaySongs(sorted, 0, false) }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = AppleRed, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play", color = AppleRed, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleCard)
                        .clickable {
                            if (sorted.isNotEmpty()) {
                                onPlaySongs(sorted, sorted.indices.random(), true)
                            }
                        }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Shuffle, null, tint = AppleRed, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Shuffle", color = AppleRed, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                Box {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppleCard)
                            .clickable { showSortMenu = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Sort, contentDescription = "Sort", tint = AppleRed)
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        containerColor = AppleCardElevated
                    ) {
                        SongSortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        order.label,
                                        color = if (order == sortOrder) AppleRed else Color.White,
                                        fontWeight = if (order == sortOrder) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    showSortMenu = false
                                    onSortChange(order)
                                }
                            )
                        }
                    }
                }
            }
            Text(
                text = "${sorted.size} songs · Sorted by ${sortOrder.label}",
                color = AppleTextSecondary,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
            )
        }

        items(sorted, key = { it.id }) { song ->
            SongRowItem(
                song = song,
                isCurrentSong = song.id == currentSongId,
                isPlaying = isPlaying,
                onClick = {
                    val idx = sorted.indexOf(song)
                    onPlaySongs(sorted, idx.coerceAtLeast(0), false)
                },
                onMoreClick = { onSongMore(song) }
            )
        }
    }
}
