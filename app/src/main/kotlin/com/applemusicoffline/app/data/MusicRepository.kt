package com.applemusicoffline.app.data

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.applemusicoffline.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MusicRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database = MusicDatabase(context)
    val scanner = MediaStoreScanner(context)

    @Volatile
    private var rawSongs: List<Song> = emptyList()
    @Volatile
    private var songLookupById: Map<Long, Song> = emptyMap()
    private var includeShortAudio: Boolean = false
    private var observerRegistered = false
    private var rescanDebounceJob: Job? = null

    fun getSongByIdFast(id: Long): Song? = songLookupById[id]

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _librarySongs = MutableStateFlow<List<Song>>(emptyList())
    val librarySongs: StateFlow<List<Song>> = _librarySongs.asStateFlow()

    private val _albums = MutableStateFlow<List<Album>>(emptyList())
    val albums: StateFlow<List<Album>> = _albums.asStateFlow()

    private val _artists = MutableStateFlow<List<Artist>>(emptyList())
    val artists: StateFlow<List<Artist>> = _artists.asStateFlow()

    private val _genres = MutableStateFlow<List<GenreGroup>>(emptyList())
    val genres: StateFlow<List<GenreGroup>> = _genres.asStateFlow()

    private val _moodGroups = MutableStateFlow<List<MoodGroup>>(emptyList())
    val moodGroups: StateFlow<List<MoodGroup>> = _moodGroups.asStateFlow()

    private val _musicDirectorPlaylists = MutableStateFlow<List<DirectorPlaylist>>(emptyList())
    val musicDirectorPlaylists: StateFlow<List<DirectorPlaylist>> = _musicDirectorPlaylists.asStateFlow()

    private val _filmDirectorPlaylists = MutableStateFlow<List<DirectorPlaylist>>(emptyList())
    val filmDirectorPlaylists: StateFlow<List<DirectorPlaylist>> = _filmDirectorPlaylists.asStateFlow()

    private var portraitsFetched = false

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val _favouriteSongs = MutableStateFlow<List<Song>>(emptyList())
    val favouriteSongs: StateFlow<List<Song>> = _favouriteSongs.asStateFlow()

    private val _pinnedItems = MutableStateFlow<List<PinnedItem>>(emptyList())
    val pinnedItems: StateFlow<List<PinnedItem>> = _pinnedItems.asStateFlow()

    private val _recentlyPlayedSongs = MutableStateFlow<List<Song>>(emptyList())
    val recentlyPlayedSongs: StateFlow<List<Song>> = _recentlyPlayedSongs.asStateFlow()

    private val _recentlyAddedAlbums = MutableStateFlow<List<Album>>(emptyList())
    val recentlyAddedAlbums: StateFlow<List<Album>> = _recentlyAddedAlbums.asStateFlow()

    private val _heavyRotationSongs = MutableStateFlow<List<Song>>(emptyList())
    val heavyRotationSongs: StateFlow<List<Song>> = _heavyRotationSongs.asStateFlow()

    private val _homeMixes = MutableStateFlow<List<HomeMix>>(emptyList())
    val homeMixes: StateFlow<List<HomeMix>> = _homeMixes.asStateFlow()

    private val _replayStats = MutableStateFlow(
        ReplayStats(0, 0L, 0, 0, 0, 0, 0, emptyList(), emptyList(), emptyList())
    )
    val replayStats: StateFlow<ReplayStats> = _replayStats.asStateFlow()

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            rescanDebounceJob?.cancel()
            rescanDebounceJob = scope.launch {
                delay(450L)
                scanDevice()
            }
        }
    }

    fun registerMediaObserver() {
        if (observerRegistered) return
        runCatching {
            context.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            )
            observerRegistered = true
        }
    }

    fun setIncludeShortAudio(include: Boolean) {
        if (includeShortAudio == include) return
        includeShortAudio = include
        scope.launch { scanDevice() }
    }

    suspend fun scanDevice() {
        if (_isScanning.value) return
        _isScanning.value = true
        try {
            rawSongs = scanner.scanAllSongs(includeShortAudio)
            rebuildDerivedState()
        } finally {
            _isScanning.value = false
        }
    }

    fun refreshMetadataOnly() {
        scope.launch { rebuildDerivedState() }
    }

    private fun rebuildDerivedState() {
        val metaMap = database.getAllSongMeta()
        val overrideMap = database.getAllSongOverrides()
        val storedPins = database.getPinnedItems()
        val pinKeys = storedPins.map { it.key }.toSet()

        val localEnriched = rawSongs.map { song ->
            val m = metaMap[song.id]
            val ov = overrideMap[song.id]
            val customArtUri = ov?.customArtworkPath?.let { path ->
                val f = java.io.File(path)
                if (f.exists() && f.length() > 0L) Uri.fromFile(f) else null
            }
            song.copy(
                title = ov?.customTitle ?: song.title,
                artist = ov?.customArtist ?: song.artist,
                album = SmartMetadataScanner.cleanMovieName(ov?.customAlbum ?: song.album).ifBlank { song.album },
                albumArtist = ov?.customAlbumArtist?.takeIf { it.isNotBlank() }
                    ?: ov?.customComposer?.takeIf { it.isNotBlank() }
                    ?: song.albumArtist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) }
                    ?: ov?.customArtist?.takeIf { it.isNotBlank() }
                    ?: song.albumArtist,
                genre = ov?.customGenre ?: song.genre,
                year = ov?.customYear ?: song.year,
                albumArtUri = customArtUri ?: song.albumArtUri,
                isFavourite = m?.isFavourite ?: false,
                playCount = m?.playCount ?: 0,
                lastPlayedAt = m?.lastPlayedAt ?: 0L,
                suggestLess = m?.suggestLess ?: false,
                isPinned = pinKeys.contains("SONG:${song.id}")
            )
        }
        val albumArtDir = java.io.File(context.filesDir, "album_art")
        fun cachedAlbumCover(albumName: String, fallback: Uri): Uri {
            val slug = albumName.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
            val f = java.io.File(albumArtDir, "$slug.jpg")
            return if (slug.isNotBlank() && f.exists() && f.length() > 2048L) Uri.fromFile(f) else fallback
        }
        fun isMissingArtUri(uri: Uri): Boolean {
            if (uri == Uri.EMPTY) return true
            if (uri.scheme == "file") {
                val p = uri.path ?: return true
                val f = java.io.File(p)
                return !f.exists() || f.length() <= 1024L
            }
            return false
        }

        // Merge ALL synced cloud stream tracks (Telegram Channel + OneDrive 100MB+ FLAC)
        // WITHOUT hiding any song! Playlists, Albums, Artists, Directors, Genres, Moods, Mixes
        // and Search already deduplicate cleanly via deduplicateByPriority (Local -> Lossless/Size -> Telegram -> OneDrive),
        // so Telegram Stream, OneDrive Stream, Streams Hub and Find Duplicate Songs ALWAYS show the EXACT true count!
        val cloudTracks = (TelegramChannelStore.loadCachedSongs(context) + OneDriveStore.loadCachedSongs(context))
            .map { ct ->
                val m = metaMap[ct.id]
                val ov = overrideMap[ct.id]
                val customArtUri = ov?.customArtworkPath?.let { path ->
                    val f = java.io.File(path)
                    if (f.exists() && f.length() > 0L) Uri.fromFile(f) else null
                }
                val resolvedTitle = ov?.customTitle ?: ct.title
                val resolvedArtist = ov?.customArtist ?: ct.artist
                val resolvedAlbum = SmartMetadataScanner.cleanMovieName(ov?.customAlbum ?: ct.album)
                    .ifBlank { ov?.customAlbum ?: ct.album }
                val baseArt = customArtUri ?: ct.albumArtUri
                val resolvedArt = if (isMissingArtUri(baseArt)) {
                    cachedAlbumCover(resolvedAlbum, baseArt)
                } else baseArt
                ct.copy(
                    title = resolvedTitle,
                    artist = resolvedArtist,
                    albumArtist = ov?.customAlbumArtist?.takeIf { it.isNotBlank() }
                        ?: ov?.customComposer?.takeIf { it.isNotBlank() }
                        ?: ct.albumArtist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) }
                        ?: ov?.customArtist?.takeIf { it.isNotBlank() }
                        ?: ct.albumArtist,
                    album = resolvedAlbum,
                    genre = ov?.customGenre ?: ct.genre,
                    year = ov?.customYear ?: ct.year,
                    albumArtUri = resolvedArt,
                    isFavourite = m?.isFavourite ?: false,
                    playCount = m?.playCount ?: 0,
                    lastPlayedAt = m?.lastPlayedAt ?: 0L,
                    isPinned = pinKeys.contains("SONG:${ct.id}")
                )
            }
        val rawEnrichedSongs = localEnriched + cloudTracks

        // Build verified album-level Music Director & Film Director consensus from ALL copies
        // (local + cloud) so even if only ONE song in a movie album (e.g. Varisu -> Jimikki Ponnu)
        // has a composer/director tag (or a hidden duplicate copy has it), EVERY sibling song in
        // that same movie album inherits the right Music Director, Film Director, Album Artist &
        // Artist link — while skipping generic/compilation albums!
        val albumMdConsensus = buildAlbumMusicDirectorConsensus(rawEnrichedSongs, overrideMap)
        val albumFdConsensus = buildAlbumFilmDirectorConsensus(rawEnrichedSongs, overrideMap)

        fun applyAlbumConsensus(song: Song): Song {
            val ov = overrideMap[song.id]
            // Never override an explicit user-saved customAlbumArtist
            if (!ov?.customAlbumArtist.isNullOrBlank()) return song
            val albKey = albumPropagationKey(song.album) ?: return song
            val consensusMds = albumMdConsensus[albKey].orEmpty()
            if (consensusMds.isEmpty()) return song
            val directMds = matchAllKnownDirectors(ov?.customComposer.orEmpty())
                .ifEmpty { matchAllKnownDirectors(song.albumArtist) }
            // Only fill albumArtist when this song has no known music director in its own albumArtist/composer
            // AND its albumArtist is blank, unknown, or merely a copy of the song's singers.
            val aaNorm = canonicalArtistKey(song.albumArtist)
            val artistNorm = canonicalArtistKey(song.artist)
            val looksLikeFallback = song.albumArtist.isBlank() ||
                song.albumArtist.equals("Unknown Artist", true) ||
                song.albumArtist.equals("Various Artists", true) ||
                aaNorm == artistNorm ||
                (directMds.isEmpty() && splitIndividualArtists(song.albumArtist).all { part ->
                    val pk = canonicalArtistKey(part)
                    pk.isNotBlank() && artistNorm.contains(pk)
                })
            return if (directMds.isEmpty() && looksLikeFallback) {
                song.copy(albumArtist = consensusMds.joinToString(", "))
            } else song
        }

        val enrichedSongs = rawEnrichedSongs.map(::applyAlbumConsensus)
        val songById = enrichedSongs.associateBy { it.id }
        songLookupById = songById

        // Single-copy library view used EVERYWHERE except Streams screens:
        //   - Local ALWAYS wins (Telegram & OneDrive copies hidden when local exists).
        //   - If NOT in local: ONE cloud copy only (OneDrive OR Telegram — never both!).
        val librarySongs = deduplicateByPriority(enrichedSongs)

        // Merge duplicate albums cleanly by normalized cleaned album name, guaranteeing UNIQUE Album IDs
        val usedAlbumIds = mutableSetOf<Long>()
        val albumsList = librarySongs
            .groupBy {
                albumPropagationKey(it.album)
                    ?: run {
                        val cleaned = SmartMetadataScanner.cleanMovieName(it.album).lowercase()
                        if (cleaned.isBlank() || cleaned == "unknown album") "id_${it.albumId}" else cleaned
                    }
            }
            .map { (groupKey, trackList) ->
                val sortedTracks = deduplicateByPriority(trackList).sortedWith(
                    compareBy<Song>({ if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }, { it.title.lowercase() })
                )
                val first = sortedTracks.first()
                var uniqueId = first.albumId
                if (!usedAlbumIds.add(uniqueId)) {
                    uniqueId = (groupKey.hashCode().toLong() and 0x7FFFFFFFL) + 1_000_000_000L
                    while (!usedAlbumIds.add(uniqueId)) uniqueId++
                }
                val year = sortedTracks.firstOrNull { it.year > 0 }?.year ?: 0
                val genre = sortedTracks.firstOrNull { it.genre.isNotBlank() && it.genre != "Music" }?.genre ?: "Music"
                val consensusMds = albumPropagationKey(first.album)?.let { albumMdConsensus[it] }.orEmpty()
                val rawAlbumArtist = if (consensusMds.isNotEmpty()) {
                    consensusMds.joinToString(", ")
                } else {
                    // Pick the most frequent clean albumArtist across ALL tracks (not blindly track #1!)
                    sortedTracks
                        .map { it.albumArtist.trim() }
                        .filter { it.isNotBlank() && !it.equals("Unknown Artist", true) && !it.equals("Various Artists", true) }
                        .groupingBy { it }
                        .eachCount()
                        .maxByOrNull { it.value }
                        ?.key
                        ?: first.albumArtist.ifBlank { first.artist }
                }
                val albumArtistParts = splitIndividualArtists(rawAlbumArtist)
                val cleanAlbumArtist = when {
                    albumArtistParts.isEmpty() -> "Unknown Artist"
                    albumArtistParts.size > 5 -> "Various Artists"
                    else -> albumArtistParts.joinToString(", ")
                }
                val cleanAlbumName = SmartMetadataScanner.cleanMovieName(first.album).ifBlank { first.album }
                Album(
                    id = uniqueId,
                    name = cleanAlbumName,
                    artist = cleanAlbumArtist,
                    year = year,
                    genre = genre,
                    songCount = sortedTracks.size,
                    totalDurationMs = sortedTracks.sumOf { it.durationMs },
                    dateAddedSec = sortedTracks.maxOf { it.dateAddedSec },
                    albumArtUri = cachedAlbumCover(cleanAlbumName, sortedTracks.firstOrNull()?.albumArtUri ?: first.albumArtUri),
                    songs = sortedTracks,
                    isLossless = sortedTracks.any { it.isLossless },
                    isHiRes = sortedTracks.any { it.qualityTier == AudioQualityTier.HI_RES_LOSSLESS },
                    isPinned = pinKeys.contains("ALBUM:$uniqueId"),
                    totalPlayCount = sortedTracks.sumOf { it.playCount }
                )
            }
            .sortedBy { it.name.lowercase() }

        // Split into CLEAN INDIVIDUAL Artists (never giant 30-name comma-separated blobs,
        // and never duplicate entries like "Anirudh Ravichander" vs "Anirudh Ravichander, Amogh Balaji"
        // or "S. Thaman" vs "Thaman S"!).
        val artistArtDir = java.io.File(context.filesDir, "artist_art")
        fun cachedArtistPortrait(artistName: String, fallback: Uri): Uri {
            val clean = splitIndividualArtists(artistName).firstOrNull()?.trim().orEmpty()
                .ifBlank { artistName.trim() }
            val slug = clean.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
            val f = java.io.File(artistArtDir, "$slug.jpg")
            return if (slug.isNotBlank() && f.exists() && f.length() > 2048L) Uri.fromFile(f) else fallback
        }

        val songsByArtistKey = linkedMapOf<String, MutableList<Song>>()
        val displayNameCounts = linkedMapOf<String, MutableMap<String, Int>>()
        for (song in librarySongs) {
            val ov = overrideMap[song.id]
            val rawAaParts = splitIndividualArtists(song.albumArtist)
            val rawArtParts = splitIndividualArtists(song.artist)
            val rawComposerParts = splitIndividualArtists(ov?.customComposer.orEmpty())
                .filter { matchAllKnownDirectors(it).isNotEmpty() || it.length >= 3 }
            // Also include consensus Music Directors from the song's movie album (if non-compilation)
            val consensusMdParts = albumPropagationKey(song.album)?.let { albumMdConsensus[it] }.orEmpty()
            // Ignore bloated compilation tags (e.g. 30+ names in a single albumArtist field!)
            val safeAaParts = if (rawAaParts.size in 1..6) rawAaParts else emptyList()
            val safeComposerParts = if (rawComposerParts.size in 1..4) rawComposerParts else emptyList()
            val safeArtParts = rawArtParts.take(6)
            val chosenParts = (safeComposerParts + safeAaParts + consensusMdParts + safeArtParts)
                .ifEmpty { listOf("Unknown Artist") }
            val seenForSong = mutableSetOf<String>()
            for (part in chosenParts) {
                val canonicalDisplay = resolveCanonicalArtistDisplay(part)
                val key = canonicalArtistKey(canonicalDisplay)
                if (key.isBlank() || !seenForSong.add(key)) continue
                songsByArtistKey.getOrPut(key) { mutableListOf() }.add(song)
                val nameMap = displayNameCounts.getOrPut(key) { linkedMapOf() }
                nameMap[canonicalDisplay] = (nameMap[canonicalDisplay] ?: 0) + 1
            }
        }

        val albumsByArtistKey = linkedMapOf<String, MutableList<Album>>()
        for (alb in albumsList) {
            val albKeys = mutableSetOf<String>()
            val albArtParts = splitIndividualArtists(alb.artist)
            val consensusMdParts = albumPropagationKey(alb.name)?.let { albumMdConsensus[it] }.orEmpty()
            consensusMdParts.forEach { p ->
                canonicalArtistKey(p).takeIf { it.isNotBlank() }?.let { albKeys.add(it) }
            }
            if (albArtParts.size in 1..5) {
                albArtParts.forEach { p ->
                    canonicalArtistKey(p).takeIf { it.isNotBlank() }?.let { albKeys.add(it) }
                }
            } else {
                // Compilation album: link by composers/artists of its individual songs (capped)
                alb.songs.forEach { s ->
                    val sParts = splitIndividualArtists(s.albumArtist).takeIf { it.size in 1..4 }
                        ?: splitIndividualArtists(s.artist).take(3)
                    sParts.forEach { p -> canonicalArtistKey(p).takeIf { it.isNotBlank() }?.let { albKeys.add(it) } }
                }
            }
            for (k in albKeys) {
                albumsByArtistKey.getOrPut(k) { mutableListOf() }.add(alb)
            }
        }

        val artistsList = songsByArtistKey.map { (key, trackList) ->
            // Prefer the most frequent clean capitalization for this artist key
            val artistName = displayNameCounts[key]
                ?.entries
                ?.maxWithOrNull(compareBy<Map.Entry<String, Int>>({ it.value }, { if (it.key.contains(".")) 1 else 0 }, { it.key.length }))
                ?.key
                ?.trim()
                .orEmpty()
                .ifBlank { "Unknown Artist" }
            val artistAlbums = albumsByArtistKey[key].orEmpty()
                .distinctBy { it.id }
                .sortedByDescending { it.year }
            val sortedSongs = deduplicateByPriority(trackList).sortedBy { it.title.lowercase() }
            Artist(
                name = artistName,
                albumCount = artistAlbums.size,
                songCount = sortedSongs.size,
                albumArtUri = cachedArtistPortrait(artistName, sortedSongs.first().albumArtUri),
                albums = artistAlbums,
                songs = sortedSongs,
                isPinned = pinKeys.contains("ARTIST:$artistName") || pinKeys.contains("ARTIST:$key"),
                totalPlayCount = sortedSongs.sumOf { it.playCount }
            )
        }.sortedBy { it.name.lowercase() }

        // Inbuilt On-Device AI automatically classifies every deduplicated library song into Genres & Moods
        val genresList = LocalMoodGenreAi.classifyGenres(librarySongs).map { g ->
            val deduped = deduplicateByPriority(g.songs)
            g.copy(songs = deduped, songCount = deduped.size, artworkUri = deduped.firstOrNull()?.albumArtUri ?: g.artworkUri)
        }
        val moodsList = LocalMoodGenreAi.classifyMoods(librarySongs).map { m ->
            val deduped = deduplicateByPriority(m.songs)
            m.copy(
                songs = deduped,
                subtitle = m.subtitle.replace(Regex("""^\d+"""), deduped.size.toString())
            )
        }

        // Favourites (deduplicated so a song starred across Local + Cloud appears once!)
        val favs = deduplicateByPriority(
            librarySongs
                .filter { it.isFavourite }
                .sortedByDescending { it.lastPlayedAt.takeIf { t -> t > 0 } ?: it.dateAddedSec * 1000L }
        )

        // Auto-create & update smart genre/mood/era/favourite playlists directly in Library & Home!
        syncSmartCuratedPlaylists(librarySongs, genresList, moodsList, favs)

        // Custom / Auto-Updated / Imported Playlists (no Local/Telegram/OneDrive triple repetitions!)
        val storedPlaylists = database.getAllPlaylists()
        val playlistsList = storedPlaylists.map { sp ->
            val tracks = deduplicateByPriority(sp.songIds.mapNotNull { songById[it] })
            Playlist(
                id = sp.id,
                name = sp.name,
                description = sp.description,
                createdAt = sp.createdAt,
                updatedAt = sp.updatedAt,
                songIds = sp.songIds,
                songs = tracks,
                sourceName = sp.sourceName,
                isSmart = false,
                isPinned = pinKeys.contains("PLAYLIST:${sp.id}"),
                customArtworkPath = sp.customArtworkPath
            )
        }

        // Play history -> Recently Played (distinct tracks)
        val historyRows = database.getRecentPlayHistory(250)
        val recentlyPlayed = deduplicateByPriority(
            historyRows.mapNotNull { songById[it.songId] }.distinctBy { it.id }
        ).take(24)

        // Recently Added albums & songs (single copy: Local first, else 1 cloud copy)
        val recentAlbums = albumsList.sortedByDescending { it.dateAddedSec }.take(20)
        val recentSongs = librarySongs.sortedByDescending { it.dateAddedSec }.take(30)

        // Heavy Rotation (most played non-suggestLess tracks, deduplicated!)
        val eligible = librarySongs.filter { !it.suggestLess }
        val heavyRotation = eligible
            .filter { it.playCount > 0 }
            .sortedWith(compareByDescending<Song> { it.playCount }.thenByDescending { it.lastPlayedAt })
            .take(25)
            .ifEmpty { eligible.take(15) }

        // Chill Mix (longer melodic/relaxing tracks or acoustic/ambient genres or shuffled slice)
        val chillKeywords = listOf("chill", "lofi", "ambient", "acoustic", "jazz", "classical", "melody", "soft", "piano", "ballad", "indie")
        val chillCandidates = eligible.filter { s ->
            chillKeywords.any { k ->
                s.genre.lowercase().contains(k) || s.album.lowercase().contains(k) || s.title.lowercase().contains(k)
            }
        }
        val chillMix = if (chillCandidates.size >= 8) {
            chillCandidates.take(25)
        } else {
            eligible.sortedByDescending { it.durationMs }.take(25)
        }

        // Rediscover Mix (songs added earlier that haven't been played recently)
        val rediscoverMix = eligible
            .sortedWith(compareBy<Song> { it.playCount }.thenBy { it.lastPlayedAt }.thenBy { it.dateAddedSec })
            .take(25)

        val mixes = listOf(
            HomeMix(
                id = "favourites",
                title = "Favourite Songs",
                subtitle = "Made for You",
                coverRes = R.drawable.art_favourites,
                songs = favs.ifEmpty { emptyList() },
                description = "Every song you've starred across your device, ready offline."
            ),
            HomeMix(
                id = "heavy_rotation",
                title = "Heavy Rotation Mix",
                subtitle = "Most Played Offline",
                coverRes = R.drawable.art_heavy_rotation,
                songs = heavyRotation,
                description = "The local tracks you keep coming back to, updated on-device."
            ),
            HomeMix(
                id = "chill",
                title = "Chill Mix",
                subtitle = "Offline Picks",
                coverRes = R.drawable.art_chill_mix,
                songs = chillMix,
                description = "Unwind with laid-back and longer tracks from your phone library."
            ),
            HomeMix(
                id = "rediscover",
                title = "Rediscover Mix",
                subtitle = "Deep Cuts",
                coverRes = R.drawable.art_rediscover,
                songs = rediscoverMix,
                description = "Forgotten gems sitting quietly in your device storage."
            ),
            HomeMix(
                id = "recently_added",
                title = "Recently Added",
                subtitle = "New on Device",
                coverRes = R.drawable.art_recently_added,
                songs = recentSongs,
                description = "The newest audio files detected in your phone storage."
            )
        )

        // Replay Stats (100% deduplicated single-copy view)
        val totalListenedMs = database.getTotalListenedMs()
        val totalPlays = librarySongs.sumOf { it.playCount }
        val topSongs = librarySongs
            .filter { it.playCount > 0 }
            .sortedByDescending { it.playCount }
            .take(15)
            .map { it to it.playCount }
        val topArtists = artistsList
            .filter { it.totalPlayCount > 0 }
            .sortedByDescending { it.totalPlayCount }
            .take(10)
            .map { it to it.totalPlayCount }
        val topAlbums = albumsList
            .filter { it.totalPlayCount > 0 }
            .sortedByDescending { it.totalPlayCount }
            .take(10)
            .map { it to it.totalPlayCount }

        val stats = ReplayStats(
            totalPlays = totalPlays,
            totalMinutes = totalListenedMs / 60_000L,
            totalSongsInLibrary = librarySongs.size,
            totalArtists = artistsList.size,
            totalAlbums = albumsList.size,
            losslessCount = librarySongs.count { it.isLossless },
            favouriteCount = favs.size,
            topSongs = topSongs,
            topArtists = topArtists,
            topAlbums = topAlbums
        )

        // Enrich pins with fallback drawables if needed
        val enrichedPins = storedPins.map { pin ->
            val fallback = when {
                pin.type == PinType.PLAYLIST && pin.refId == "favourites" -> R.drawable.art_favourites
                else -> null
            }
            pin.copy(fallbackArtRes = fallback)
        }

        // Auto-build Music Director & Film Director playlists (deduplicated single-copy view + album consensus!)
        val (mdList, fdList) = buildDirectorPlaylists(librarySongs, overrideMap, albumMdConsensus, albumFdConsensus)

        // Keep full enrichedSongs in _songs so Streams screens & Settings see ALL Telegram + OneDrive items.
        _songs.value = enrichedSongs
        _librarySongs.value = librarySongs
        _albums.value = albumsList
        _artists.value = artistsList
        _genres.value = genresList
        _moodGroups.value = moodsList
        _musicDirectorPlaylists.value = mdList
        _filmDirectorPlaylists.value = fdList
        _playlists.value = playlistsList

        if (!portraitsFetched && (mdList.isNotEmpty() || fdList.isNotEmpty() || artistsList.isNotEmpty() || albumsList.isNotEmpty())) {
            portraitsFetched = true
            fetchDirectorAndArtistPortraitsAsync(mdList + fdList, artistsList, albumsList)
        }
        val needsCloudEnrich = cloudTracks.any { ct ->
            ct.albumArtUri == Uri.EMPTY ||
                ct.album.isBlank() ||
                ct.album.lowercase() in setOf("mymusiccloud", "telegram channel", "telegram bot dm", "onedrive", "onedrive cloud", "songs", "music") ||
                ct.genre.isBlank() ||
                ct.genre.equals("Cloud", true) ||
                ct.artist.isBlank() ||
                ct.artist.equals("OneDrive", true) ||
                ct.artist.equals("Telegram Cloud", true)
        }
        if (cloudTracks.isNotEmpty() && (!cloudArtCheckedOnce || needsCloudEnrich)) {
            cloudArtCheckedOnce = true
            fetchMissingCloudArtworkAsync()
        }
        _favouriteSongs.value = favs
        _pinnedItems.value = enrichedPins
        _recentlyPlayedSongs.value = recentlyPlayed
        _recentlyAddedAlbums.value = recentAlbums
        _heavyRotationSongs.value = heavyRotation
        _homeMixes.value = mixes
        _replayStats.value = stats
        _recentSearches.value = database.getRecentSearches()
    }

    fun toggleFavourite(song: Song) {
        val newFav = !song.isFavourite
        database.setFavourite(song.id, newFav)
        refreshMetadataOnly()
    }

    fun toggleSuggestLess(song: Song) {
        database.setSuggestLess(song.id, !song.suggestLess)
        refreshMetadataOnly()
    }

    fun recordPlay(songId: Long, listenedMs: Long) {
        database.recordPlay(songId, listenedMs)
        refreshMetadataOnly()
    }

    fun clearHistory() {
        database.clearPlayHistory()
        refreshMetadataOnly()
    }

    fun createPlaylist(
        name: String,
        description: String = "",
        initialSongIds: List<Long> = emptyList(),
        customArtworkPath: String? = null
    ): Long {
        val id = database.createPlaylist(name, description, initialSongIds, customArtworkPath = customArtworkPath)
        refreshMetadataOnly()
        return id
    }

    fun updatePlaylistArtwork(playlistId: Long, artworkPath: String?) {
        database.updatePlaylistArtwork(playlistId, artworkPath)
        refreshMetadataOnly()
    }

    fun renamePlaylist(playlistId: Long, name: String, description: String) {
        database.renamePlaylist(playlistId, name, description)
        refreshMetadataOnly()
    }

    private fun normPlaylistKey(raw: String): String =
        raw.lowercase().replace(Regex("""[^a-z0-9]"""), "")

    /**
     * Automatically creates AND updates playlists across every era (90s, 2000s, 2010s, latest),
     * mood (Gym, Romance, Party, Late Night, Focus & BGM, Calm & Classical, Folk),
     * listening habit (Your Favourites, On Repeat, Lossless Vault, Hidden Gems),
     * and every genre/language with enough songs — updating existing user playlists without duplicating!
     */
    private fun syncSmartCuratedPlaylists(
        songs: List<Song>,
        genres: List<GenreGroup>,
        moods: List<MoodGroup>,
        favs: List<Song>
    ) {
        if (songs.size < 3) return
        val prefs = context.getSharedPreferences("smart_scan_prefs", Context.MODE_PRIVATE)
        val deletedByUser = prefs.getStringSet("deleted_auto_playlists", emptySet()).orEmpty()

        data class SmartSpec(
            val title: String,
            val description: String,
            val tracks: List<Song>,
            val aliases: List<String> = emptyList(),
            val minCount: Int = 3
        )

        val moodMap = moods.associateBy { it.id }
        val recentYear = songs.mapNotNull { it.year.takeIf { y -> y >= 2020 } }.maxOrNull()

        val specs = buildList {
            val nineties = songs.filter { it.year in 1990..1999 }
            if (nineties.isNotEmpty()) {
                add(SmartSpec("90s Vibes", "Golden tracks from the 1990s", nineties, listOf("90s vibe", "90s", "90s hits")))
            }
            val twoThousands = songs.filter { it.year in 2000..2009 }
            if (twoThousands.isNotEmpty()) {
                add(SmartSpec("2000s Nostalgia", "Best songs from the 2000s", twoThousands, listOf("2000s", "2000s vibes", "2000s hits")))
            }
            val tens = songs.filter { it.year in 2010..2019 }
            if (tens.isNotEmpty()) {
                add(SmartSpec("2010s Hits", "Top tracks from the 2010s", tens, listOf("2010s", "2010s vibes")))
            }
            if (recentYear != null) {
                val fresh = songs.filter { it.year >= recentYear - 1 }.sortedByDescending { it.year }.take(60)
                add(SmartSpec("$recentYear Hits & Picks", "Latest releases", fresh, listOf("$recentYear hits")))
            }
            moodMap["mood_workout"]?.let {
                add(SmartSpec("Gym & Workout", "High-energy pump-up tracks", it.songs, listOf("gym", "workout", "workout & power")))
            }
            moodMap["mood_melody"]?.let {
                add(SmartSpec("Romance", "Soulful love songs & melodies", it.songs, listOf("romance", "melody & love", "love", "romantic")))
            }
            moodMap["mood_party"]?.let {
                add(SmartSpec("Party & Dance", "Upbeat party & mass hits", it.songs, listOf("party", "party & mass", "dance")))
            }
            moodMap["mood_night"]?.let {
                add(SmartSpec("Late Night Vibes", "Chill & soul tracks for the night", it.songs, listOf("late night", "chill")))
            }
            moodMap["mood_focus"]?.let {
                add(SmartSpec("Focus & BGM", "Instrumental themes & scores", it.songs, listOf("bgm", "focus", "instrumental")))
            }
            moodMap["mood_devotional"]?.let {
                add(SmartSpec("Calm & Classical", "Serene & classical tracks", it.songs, listOf("classical", "devotional")))
            }
            moodMap["mood_folk"]?.let {
                add(SmartSpec("Folk & Gaana", "Rooted folk & local beats", it.songs, listOf("folk", "gaana")))
            }
            if (favs.isNotEmpty()) {
                add(SmartSpec("Your Favourites", "Songs you starred across your library", favs, listOf("your favorite", "your favorites", "favourite songs", "favorites", "favourites"), minCount = 1))
            }
            val onRepeat = songs.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(40)
            if (onRepeat.isNotEmpty()) {
                add(SmartSpec("On Repeat", "Songs you replay most", onRepeat, listOf("ai on repeat", "most played", "heavy rotation"), minCount = 3))
            }
            val lossless = songs.filter { it.isLossless }.sortedByDescending { it.bitrateKbps }.take(80)
            if (lossless.isNotEmpty()) {
                add(SmartSpec("Hi-Res & Lossless Vault", "Studio-quality tracks", lossless, listOf("lossless", "hi-res", "lossless studio"), minCount = 4))
            }
            val hidden = songs.filter { it.playCount == 0 && !it.suggestLess }.take(30)
            if (hidden.isNotEmpty()) {
                add(SmartSpec("Hidden Gems", "Unplayed songs waiting to be heard", hidden, listOf("hidden gems discovery"), minCount = 6))
            }
            // Every detected genre / language with at least 4 songs
            genres.filter { it.songs.size >= 4 }.forEach { g ->
                add(SmartSpec(g.name, "${g.name} collection", g.songs, minCount = 4))
            }
        }

        val existing = database.getAllPlaylists().toMutableList()
        for (spec in specs) {
            if (spec.tracks.size < spec.minCount) continue
            val targetKeys = (listOf(spec.title) + spec.aliases).map(::normPlaylistKey).toSet()
            if (targetKeys.any { it in deletedByUser }) continue
            val trackIds = spec.tracks.map { it.id }.distinct()
            val match = existing.firstOrNull { normPlaylistKey(it.name) in targetKeys }
            if (match == null) {
                database.createPlaylist(spec.title, spec.description, trackIds)
                // Re-read quickly if needed so same-pass genre duplicates don't double-create
                existing.add(
                    StoredPlaylist(
                        id = -1L,
                        name = spec.title,
                        description = spec.description,
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                        sourceName = null,
                        songIds = trackIds
                    )
                )
            } else if (match.id > 0L) {
                val present = match.songIds.toSet()
                for (sid in trackIds) {
                    if (sid !in present) {
                        database.addSongToPlaylist(match.id, sid)
                    }
                }
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        val target = database.getAllPlaylists().firstOrNull { it.id == playlistId }
        if (target != null) {
            val prefs = context.getSharedPreferences("smart_scan_prefs", Context.MODE_PRIVATE)
            val updated = (prefs.getStringSet("deleted_auto_playlists", emptySet()) ?: emptySet()).toMutableSet()
            updated.add(normPlaylistKey(target.name))
            prefs.edit().putStringSet("deleted_auto_playlists", updated).apply()
        }
        database.deletePlaylist(playlistId)
        refreshMetadataOnly()
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long): Boolean {
        val added = database.addSongToPlaylist(playlistId, songId)
        if (added) refreshMetadataOnly()
        return added
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
        database.removeSongFromPlaylist(playlistId, songId)
        refreshMetadataOnly()
    }

    fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>) {
        database.reorderPlaylistSongs(playlistId, orderedSongIds)
        refreshMetadataOnly()
    }

    fun togglePin(type: PinType, refId: String, title: String, subtitle: String, artworkUri: Uri?): Boolean {
        val pinned = database.togglePin(type, refId, title, subtitle, artworkUri)
        refreshMetadataOnly()
        return pinned
    }

    fun saveSearch(query: String) {
        database.saveSearch(query)
        _recentSearches.value = database.getRecentSearches()
    }

    fun removeSearch(query: String) {
        database.removeSearch(query)
        _recentSearches.value = database.getRecentSearches()
    }

    fun clearSearches() {
        database.clearSearches()
        _recentSearches.value = emptyList()
    }

    fun saveSongOverride(override: StoredSongOverride) {
        val song = getSongByIdFast(override.songId)
        database.upsertSongOverride(override)
        // Mirror exact edited metadata & custom cover image onto matching Telegram & OneDrive tracks and LOCK them!
        TelegramChannelStore.applyLockedMetadataForSong(context, song, override)
        OneDriveStore.applyLockedMetadataForSong(context, song, override)
        // Rebuild immediately on calling IO/main scope so Now Playing & Library update instantly!
        rebuildDerivedState()
    }

    fun revertSongOverride(songId: Long) {
        SmartMetadataScanner.deleteCustomArt(context, songId)
        database.deleteSongOverride(songId)
        refreshMetadataOnly()
    }

    fun clearAllSongOverrides() {
        SmartMetadataScanner.customArtDir(context).listFiles()?.forEach { it.delete() }
        database.clearAllSongOverrides()
        refreshMetadataOnly()
    }

    private fun matchKnownDirector(text: String): String? =
        matchAllKnownDirectors(text).firstOrNull()

    private fun buildAlbumMusicDirectorConsensus(
        allSongs: List<Song>,
        overrideMap: Map<Long, StoredSongOverride>
    ): Map<String, List<String>> {
        val grouped = allSongs.mapNotNull { song ->
            val key = albumPropagationKey(song.album) ?: return@mapNotNull null
            key to song
        }.groupBy({ it.first }, { it.second })

        val result = HashMap<String, List<String>>(grouped.size)
        for ((albKey, tracks) in grouped) {
            val strongCounts = linkedMapOf<String, Int>()
            val explicitComposerCounts = linkedMapOf<String, Int>()
            for (s in tracks) {
                val ov = overrideMap[s.id]
                val compMds = matchAllKnownDirectors(ov?.customComposer.orEmpty())
                val aaMds = if (compMds.isEmpty()) matchAllKnownDirectors(s.albumArtist) else emptyList()
                val chosenStrong = compMds.ifEmpty { aaMds }
                for (md in chosenStrong.distinct()) {
                    strongCounts[md] = (strongCounts[md] ?: 0) + 1
                }
                if (chosenStrong.isEmpty()) {
                    val compRaw = ov?.customComposer.orEmpty().trim()
                    if (compRaw.isNotBlank() &&
                        !compRaw.equals("Unknown Artist", true) &&
                        !compRaw.equals("Various Artists", true) &&
                        canonicalArtistKey(compRaw) != canonicalArtistKey(s.artist)
                    ) {
                        val compParts = splitIndividualArtists(compRaw).take(3)
                        for (part in compParts) {
                            val clean = resolveCanonicalArtistDisplay(part)
                            if (clean.length >= 3) {
                                explicitComposerCounts[clean] = (explicitComposerCounts[clean] ?: 0) + 1
                            }
                        }
                    }
                }
            }
            // Reject multi-composer compilations (e.g. "90s Hits", > 3 distinct composers)
            if (strongCounts.size in 1..3) {
                val topCount = strongCounts.values.maxOrNull() ?: 0
                val chosen = strongCounts.entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
                    .filter { it.value == topCount || strongCounts.size <= 2 }
                    .map { it.key }
                result[albKey] = chosen
            } else if (strongCounts.isEmpty() && explicitComposerCounts.size in 1..2) {
                val topCount = explicitComposerCounts.values.maxOrNull() ?: 0
                result[albKey] = explicitComposerCounts.entries
                    .filter { it.value == topCount }
                    .map { it.key }
            }
        }
        return result
    }

    private fun buildAlbumFilmDirectorConsensus(
        allSongs: List<Song>,
        overrideMap: Map<Long, StoredSongOverride>
    ): Map<String, List<String>> {
        val grouped = allSongs.mapNotNull { song ->
            val key = albumPropagationKey(song.album) ?: return@mapNotNull null
            key to song
        }.groupBy({ it.first }, { it.second })

        val result = HashMap<String, List<String>>(grouped.size)
        for ((albKey, tracks) in grouped) {
            val counts = linkedMapOf<String, Int>()
            for (s in tracks) {
                val dirRaw = overrideMap[s.id]?.customDirector.orEmpty().trim()
                if (dirRaw.isBlank() || dirRaw.equals("Unknown", true)) continue
                for (d in splitIndividualArtists(dirRaw).take(2)) {
                    val clean = d.trim()
                    if (clean.length >= 3) counts[clean] = (counts[clean] ?: 0) + 1
                }
            }
            if (counts.size in 1..2) {
                result[albKey] = counts.entries.sortedByDescending { it.value }.map { it.key }
            }
        }
        return result
    }

    private fun buildDirectorPlaylists(
        songs: List<Song>,
        overrideMap: Map<Long, StoredSongOverride>,
        albumMdConsensus: Map<String, List<String>> = emptyMap(),
        albumFdConsensus: Map<String, List<String>> = emptyMap()
    ): Pair<List<DirectorPlaylist>, List<DirectorPlaylist>> {
        val mdBuckets = linkedMapOf<String, MutableList<Song>>()
        val fdBuckets = linkedMapOf<String, MutableList<Song>>()
        val artDir = java.io.File(context.filesDir, "director_art")

        for (song in songs) {
            val ov = overrideMap[song.id]
            val albKey = albumPropagationKey(song.album)
            // Priority order (multi-director aware + album-level consensus propagation!):
            //   1. Known director(s) in verified customComposer
            //   2. Known director(s) in song.albumArtist (includes customAlbumArtist)
            //   3. Consensus Music Director(s) for this movie album (fixes Varisu/Thaman S & ALL movies!)
            //   4. Non-listed explicit customComposer (only if not merely echoing singers)
            //   5. Known director(s) in song.artist (last resort)
            val compKnown = matchAllKnownDirectors(ov?.customComposer.orEmpty())
            val aaKnown = if (compKnown.isEmpty()) matchAllKnownDirectors(song.albumArtist) else emptyList()
            val albKnown = if (compKnown.isEmpty() && aaKnown.isEmpty() && albKey != null) {
                albumMdConsensus[albKey].orEmpty()
            } else emptyList()
            val explicitComp = if (compKnown.isEmpty() && aaKnown.isEmpty() && albKnown.isEmpty()) {
                val rawComp = ov?.customComposer.orEmpty().trim()
                if (rawComp.isNotBlank() && canonicalArtistKey(rawComp) != canonicalArtistKey(song.artist)) {
                    splitIndividualArtists(rawComp).filter { it.length >= 3 }.take(3)
                        .map(::resolveCanonicalArtistDisplay)
                } else emptyList()
            } else emptyList()
            val artistKnown = if (compKnown.isEmpty() && aaKnown.isEmpty() && albKnown.isEmpty() && explicitComp.isEmpty()) {
                matchAllKnownDirectors(song.artist)
            } else emptyList()

            val matchedMds = compKnown
                .ifEmpty { aaKnown }
                .ifEmpty { albKnown }
                .ifEmpty { explicitComp }
                .ifEmpty { artistKnown }
                .distinctBy { canonicalArtistKey(it) }

            for (md in matchedMds) {
                mdBuckets.getOrPut(md) { mutableListOf() }.add(song)
            }

            // Film Directors: direct customDirector, else propagate from movie album consensus!
            val directDirs = splitIndividualArtists(ov?.customDirector.orEmpty())
                .map { it.trim() }
                .filter { it.length >= 3 }
            val matchedFds = directDirs.ifEmpty {
                if (albKey != null) albumFdConsensus[albKey].orEmpty() else emptyList()
            }.distinctBy { canonicalArtistKey(it) }
            for (dirName in matchedFds) {
                fdBuckets.getOrPut(dirName) { mutableListOf() }.add(song)
            }
        }

        fun cachedArtUri(name: String, fallback: Uri?): Uri? {
            val slug = name.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
            val f = java.io.File(artDir, "$slug.jpg")
            return if (f.exists() && f.length() > 2048L) Uri.fromFile(f) else fallback
        }

        val mdPlaylists = mdBuckets.entries
            .filter { it.value.isNotEmpty() }
            .map { (name, list) ->
                val deduped = deduplicateByPriority(list).sortedBy { it.title.lowercase() }
                val slug = name.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_').ifBlank { "other" }
                DirectorPlaylist(
                    id = "md_$slug",
                    name = name,
                    subtitle = "${deduped.size} ${if (deduped.size == 1) "song" else "songs"} · Music Director",
                    isMusicDirector = true,
                    songs = deduped,
                    artworkUri = cachedArtUri(name, deduped.firstOrNull()?.albumArtUri)
                )
            }
            .sortedByDescending { it.songs.size }
            .distinctBy { it.id }

        val fdPlaylists = fdBuckets.entries
            .filter { it.value.isNotEmpty() }
            .map { (name, list) ->
                val deduped = deduplicateByPriority(list).sortedBy { it.title.lowercase() }
                val slug = name.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_').ifBlank { "other" }
                DirectorPlaylist(
                    id = "fd_$slug",
                    name = name,
                    subtitle = "${deduped.size} ${if (deduped.size == 1) "song" else "songs"} · Film Director",
                    isMusicDirector = false,
                    songs = deduped,
                    artworkUri = cachedArtUri(name, deduped.firstOrNull()?.albumArtUri)
                )
            }
            .sortedByDescending { it.songs.size }
            .distinctBy { it.id }
        return mdPlaylists to fdPlaylists
    }

    @Volatile
    private var cloudArtFetchInProgress = false
    @Volatile
    private var cloudArtCheckedOnce = false

    private fun fetchMissingCloudArtworkAsync() {
        if (cloudArtFetchInProgress) return
        cloudArtFetchInProgress = true
        scope.launch {
            try {
                val tgUpdated = TelegramChannelStore.fetchAndSaveMissingArtwork(context)
                val odUpdated = OneDriveStore.fetchAndSaveMissingArtwork(context)
                if (tgUpdated || odUpdated) rebuildDerivedState()
            } finally {
                cloudArtFetchInProgress = false
            }
        }
    }

    private fun fetchDirectorAndArtistPortraitsAsync(
        directors: List<DirectorPlaylist>,
        artists: List<Artist>,
        albums: List<Album> = emptyList()
    ) {
        scope.launch {
            // Defer artwork downloads briefly so app startup & initial scrolling stay instant
            kotlinx.coroutines.delay(3000L)
            var anyDownloaded = false
            for (alb in albums.sortedByDescending { it.songCount }.take(30)) {
                val file = SmartMetadataScanner.fetchAlbumCoverCached(context, alb.name)
                if (file != null) anyDownloaded = true
            }
            for (d in directors.take(25)) {
                val file = SmartMetadataScanner.fetchDirectorPortraitCached(context, d.name)
                if (file != null) anyDownloaded = true
            }
            for (a in artists.sortedByDescending { it.songCount }.take(35)) {
                val file = SmartMetadataScanner.fetchArtistPortraitCached(context, a.name)
                if (file != null) anyDownloaded = true
            }
            if (anyDownloaded) rebuildDerivedState()
        }
    }

    fun buildLocalMixFrom(seed: Song): List<Song> {
        val all = deduplicateByPriority(_songs.value.filter { !it.suggestLess })
        val sameArtist = all.filter { it.id != seed.id && it.artist.equals(seed.artist, ignoreCase = true) }
        val sameGenre = all.filter {
            it.id != seed.id &&
                !it.artist.equals(seed.artist, ignoreCase = true) &&
                it.genre.equals(seed.genre, ignoreCase = true) &&
                seed.genre != "Music"
        }
        val others = all.filter { it.id != seed.id && it !in sameArtist && it !in sameGenre }.shuffled()
        return buildList {
            add(seed)
            addAll(sameArtist.shuffled().take(8))
            addAll(sameGenre.shuffled().take(10))
            addAll(others.take(10))
        }.distinctBy { it.id }
    }

    /**
     * Immediately removes a deleted song from play history, recent metadata, and in-memory lists,
     * then rebuilds all derived sections (Recently Played, Replay, Playlists, Albums, Artists).
     */
    fun purgeDeletedSong(songId: Long, rescanAfter: Boolean = false) {
        scope.launch {
            database.deleteSongHistoryAndMeta(songId)
            rawSongs = rawSongs.filterNot { it.id == songId }
            rebuildDerivedState()
            if (rescanAfter) {
                scanDevice()
            }
        }
    }

    companion object {
        /**
         * Deduplicates repeated copies of the same song across Local, Telegram & OneDrive:
         *   1. First priority: LOCAL copy (if multiple local copies, prefers Hi-Res/Lossless -> largest size).
         *   2. Between Telegram & OneDrive:
         *        - Focuses on Lossless / Hi-Res first (Hi-Res Lossless > Lossless > Lossy).
         *        - Larger file size wins (so 2nd vs 3rd swaps dynamically by size!).
         *        - On equal quality & size, Telegram (2nd) beats OneDrive (3rd).
         * Preserves the input list order (places each winner at its key's first position).
         */
        private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]""")

        fun deduplicateByPriority(songs: List<Song>): List<Song> {
            if (songs.size <= 1) return songs
            val keyOrder = ArrayList<String>(songs.size)
            val bestByKey = HashMap<String, Song>(songs.size)
            for (song in songs) {
                val cleanedTitle = SmartMetadataScanner.cleanSongTitleOnly(song.title)
                    .ifBlank { song.title }
                val normTitle = NON_ALNUM_REGEX.replace(cleanedTitle.lowercase(), "")
                val key = if (normTitle.length >= 2) normTitle else "id_${song.id}"
                val existing = bestByKey[key]
                if (existing == null) {
                    keyOrder.add(key)
                    bestByKey[key] = song
                } else if (compareSongPriority(song, existing) > 0) {
                    bestByKey[key] = song
                }
            }
            return keyOrder.mapNotNull { bestByKey[it] }
        }

        private fun compareSongPriority(a: Song, b: Song): Int {
            // 1. Local ALWAYS first priority
            val aLocal = !a.isCloudStream
            val bLocal = !b.isCloudStream
            if (aLocal != bLocal) return if (aLocal) 1 else -1

            // 2. Focus on Lossless / Hi-Res first
            val aTier = qualityRank(a)
            val bTier = qualityRank(b)
            if (aTier != bTier) return aTier.compareTo(bTier)

            // 3. Size decides dynamically between Telegram & OneDrive (larger wins)
            if (a.sizeBytes != b.sizeBytes) return a.sizeBytes.compareTo(b.sizeBytes)

            // 4. Tie-breaker: Telegram (2nd priority) before OneDrive (3rd priority)
            val aProv = providerRank(a)
            val bProv = providerRank(b)
            if (aProv != bProv) return aProv.compareTo(bProv)

            // 5. Final tie-breaker: higher bitrate
            return a.bitrateKbps.compareTo(b.bitrateKbps)
        }

        private fun qualityRank(song: Song): Int = when (song.qualityTier) {
            AudioQualityTier.HI_RES_LOSSLESS -> 3
            AudioQualityTier.LOSSLESS -> 2
            else -> 1
        }

        private fun providerRank(song: Song): Int = when {
            !song.isCloudStream -> 3
            song.cloudProvider == "onedrive" -> 1
            else -> 2 // Telegram
        }

        private val ARTIST_SPLIT_REGEX = Regex("""\s*(?:,|;|/|&|\bfeat\.?|\bft\.?|\bfeaturing\b|\bwith\b|\bx\b)\s*""", RegexOption.IGNORE_CASE)
        private val JUNK_ARTIST_NAMES = setOf(
            "unknown", "unknown artist", "various", "various artists",
            "va", "none", "n/a", "null", "others", "soundtrack", "ost"
        )
        private val GENERIC_ALBUM_NAMES = setOf(
            "unknown", "unknown album", "single", "singles", "songs", "song",
            "music", "download", "downloads", "audio", "audios", "mymusiccloud",
            "telegram", "telegram channel", "telegram bot dm", "onedrive",
            "onedrive cloud", "hits", "best of", "greatest hits", "top hits",
            "compilation", "compilations", "various", "various artists",
            "playlist", "playlists", "collection", "collections", "mix", "mixtape",
            "whatsapp audio", "record", "records", "recording", "recordings",
            "voice", "call", "ringtone", "ringtones", "soundtrack", "ost", "bgm",
            "others", "other", "all songs", "new songs", "latest songs", "favorites",
            "favourites", "tamil hits", "telugu hits", "hindi hits", "malayalam hits",
            "kannada hits", "90s hits", "80s hits", "2000s hits", "2010s hits",
            "90s tamil hits", "80s tamil hits", "love songs", "melody hits", "party hits"
        )

        val knownMusicDirectors: List<Pair<String, List<String>>> = listOf(
            "A. R. Rahman" to listOf("a.r. rahman", "a. r. rahman", "ar rahman", "a r rahman", "arr"),
            "Anirudh Ravichander" to listOf("anirudh ravichander", "anirudh"),
            "Ilaiyaraaja" to listOf("ilaiyaraaja", "ilayaraja", "ilaiyaraja"),
            "Harris Jayaraj" to listOf("harris jayaraj"),
            "Yuvan Shankar Raja" to listOf("yuvan shankar raja", "yuvan", "u1"),
            "Santhosh Narayanan" to listOf("santhosh narayanan", "santosh narayanan"),
            "G. V. Prakash Kumar" to listOf("g. v. prakash kumar", "g.v. prakash kumar", "gv prakash kumar", "g.v. prakash", "gv prakash", "g. v. prakash"),
            "Devi Sri Prasad" to listOf("devi sri prasad", "dsp"),
            "Thaman S" to listOf("thaman s", "s. thaman", "s thaman", "s. s. thaman", "ss thaman", "s.s. thaman", "thaman"),
            "D. Imman" to listOf("d. imman", "d imman", "imman"),
            "Vidyasagar" to listOf("vidyasagar"),
            "Deva" to listOf("deva"),
            "Sushin Shyam" to listOf("sushin shyam"),
            "Hiphop Tamizha" to listOf("hiphop tamizha", "hip hop tamizha"),
            "Vijay Antony" to listOf("vijay antony"),
            "Sai Abhyankkar" to listOf("sai abhyankkar", "sai abhyankar"),
            "Sean Roldan" to listOf("sean roldan"),
            "M. M. Keeravani" to listOf("m. m. keeravani", "mm keeravani", "m.m. keeravani", "mm keeravaani", "keeravani", "keeravaani"),
            "Ravi Basrur" to listOf("ravi basrur"),
            "Mani Sharma" to listOf("mani sharma", "manisharma"),
            "Pritam" to listOf("pritam", "pritam chakraborty"),
            "Amit Trivedi" to listOf("amit trivedi"),
            "Shankar-Ehsaan-Loy" to listOf("shankar-ehsaan-loy", "shankar ehsaan loy"),
            "Gopi Sundar" to listOf("gopi sundar", "gopi sunder"),
            "Justin Prabhakaran" to listOf("justin prabhakaran"),
            "Leon James" to listOf("leon james"),
            "Nivas K. Prasanna" to listOf("nivas k. prasanna", "nivas k prasanna", "nivas k"),
            "Ghibran" to listOf("ghibran", "m. ghibran"),
            "Sam C. S." to listOf("sam c. s.", "sam c.s.", "sam cs"),
            "Jakes Bejoy" to listOf("jakes bejoy"),
            "Hesham Abdul Wahab" to listOf("hesham abdul wahab"),
            "Vishnu Vijay" to listOf("vishnu vijay"),
            "Vishal Chandrashekhar" to listOf("vishal chandrashekhar"),
            "Vivek-Mervin" to listOf("vivek-mervin", "vivek mervin"),
            "M. S. Viswanathan" to listOf("m. s. viswanathan", "ms viswanathan", "msv"),
            "R. D. Burman" to listOf("r. d. burman", "rd burman", "r.d. burman"),
            "Vishal-Shekhar" to listOf("vishal-shekhar", "vishal shekhar"),
            "Sachin-Jigar" to listOf("sachin-jigar", "sachin jigar"),
            "Mithoon" to listOf("mithoon"),
            "Sajid-Wajid" to listOf("sajid-wajid", "sajid wajid"),
            "Govind Vasantha" to listOf("govind vasantha"),
            "S. A. Rajkumar" to listOf("s. a. rajkumar", "s.a. rajkumar", "sa rajkumar"),
            "Bharathwaj" to listOf("bharathwaj", "bharadwaj"),
            "Karthik Raja" to listOf("karthik raja"),
            "Sirpy" to listOf("sirpy"),
            "Shaan Rahman" to listOf("shaan rahman"),
            "Deepak Dev" to listOf("deepak dev"),
            "Bijibal" to listOf("bijibal"),
            "Prashant Pillai" to listOf("prashant pillai"),
            "Darbuka Siva" to listOf("darbuka siva"),
            "C. Sathya" to listOf("c. sathya", "c sathya"),
            "Yazin Nizar" to listOf("yazin nizar"),
            "Mickey J. Meyer" to listOf("mickey j. meyer", "mickey j meyer"),
            "Bheems Ceciroleo" to listOf("bheems ceciroleo"),
            "Roshan Saluri" to listOf("roshan saluri"),
            "Chaitan Bharadwaj" to listOf("chaitan bharadwaj"),
            "K. V. Mahadevan" to listOf("k. v. mahadevan", "kv mahadevan"),
            "Ilaiyaraaja" to listOf("raja"),
            "Arjun Janya" to listOf("arjun janya"),
            "Ajaneesh Loknath" to listOf("b. ajaneesh loknath", "ajaneesh loknath"),
            "Charan Raj" to listOf("charan raj")
        ).groupBy { it.first }
            .map { (canon, entries) -> canon to entries.flatMap { it.second }.distinct() }

        private val EXACT_DIRECTOR_ALIAS_MAP: Map<String, String> = buildMap {
            for ((canonical, aliases) in knownMusicDirectors) {
                put(NON_ALNUM_REGEX.replace(canonical.lowercase(), ""), canonical)
                for (a in aliases) {
                    if (a == "raja") continue // never merge standalone "raja" in exact artist key!
                    put(NON_ALNUM_REGEX.replace(a.lowercase(), ""), canonical)
                }
            }
        }

        private val DIRECTOR_REGEXES: List<Pair<String, List<Regex>>> = knownMusicDirectors.map { (canonical, aliases) ->
            canonical to aliases
                .filterNot { it == "raja" } // avoid false positives with "Raja" in names
                .map { alias -> Regex("""\b${Regex.escape(alias)}\b""", RegexOption.IGNORE_CASE) }
        }

        /**
         * Returns ALL known Music Directors mentioned in [text] (supports co-composers!).
         */
        fun matchAllKnownDirectors(text: String): List<String> {
            val clean = text.lowercase().trim()
            if (clean.isBlank() || clean == "unknown artist" || clean == "various artists") return emptyList()
            val hits = mutableListOf<String>()
            for ((canonical, regexes) in DIRECTOR_REGEXES) {
                if (regexes.any { it.containsMatchIn(clean) }) {
                    hits.add(canonical)
                }
            }
            return hits
        }

        /**
         * Returns a canonical display name when a single artist token matches a known director alias
         * (e.g. "S. Thaman" / "Thaman" -> "Thaman S", "GV Prakash" -> "G. V. Prakash Kumar").
         */
        fun resolveCanonicalArtistDisplay(raw: String): String {
            val trimmed = raw.trim()
            val rawKey = NON_ALNUM_REGEX.replace(trimmed.lowercase(), "")
            return EXACT_DIRECTOR_ALIAS_MAP[rawKey] ?: trimmed
        }

        /**
         * Normalized key for grouping tracks belonging to the same real movie/album.
         * Returns null for blank or generic/compilation names so unrelated songs never merge.
         */
        fun albumPropagationKey(albumRaw: String): String? {
            if (albumRaw.isBlank()) return null
            val cleaned = SmartMetadataScanner.cleanMovieName(albumRaw).trim()
            val norm = cleaned.lowercase()
                .replace(Regex("""[^a-z0-9\s]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (norm.length < 2 || norm in GENERIC_ALBUM_NAMES) return null
            if (norm.contains("greatest hits") || norm.contains("best of ") || norm.contains("compilation")) return null
            return norm
        }

        /**
         * Splits a raw comma/ampersand-joined artist string into clean individual artist names,
         * removing blanks and generic junk tags like "Various Artists" / "Unknown Artist".
         */
        fun splitIndividualArtists(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            val cleaned = raw.replace(Regex("""\s*\([^)]*\)\s*"""), " ")
                .replace(Regex("""\s*\[[^\]]*]\s*"""), " ")
                .trim()
            return ARTIST_SPLIT_REGEX.split(cleaned)
                .map { it.trim().trimEnd('.', ',', ';') }
                .filter { it.length >= 2 && it.lowercase() !in JUNK_ARTIST_NAMES }
                .distinctBy { canonicalArtistKey(it) }
        }

        /**
         * Normalizes spacing/punctuation/case AND known composer aliases so
         * "A. R. Rahman", "A.R. Rahman", and "AR Rahman" (or "S. Thaman" vs "Thaman S",
         * "G.V. Prakash" vs "G. V. Prakash Kumar", "Ilayaraja" vs "Ilaiyaraaja")
         * merge into ONE artist entry.
         */
        fun canonicalArtistKey(name: String): String {
            val rawKey = NON_ALNUM_REGEX.replace(name.lowercase(), "")
            val canonical = EXACT_DIRECTOR_ALIAS_MAP[rawKey] ?: return rawKey
            return NON_ALNUM_REGEX.replace(canonical.lowercase(), "")
        }
    }
}
