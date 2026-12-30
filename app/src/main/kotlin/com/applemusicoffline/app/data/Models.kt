package com.applemusicoffline.app.data

import android.net.Uri
import androidx.annotation.DrawableRes

enum class MainTab { HOME, LIBRARY, SEARCH, GLOBAL }

enum class LibrarySection(val label: String) {
    PLAYLISTS("Playlists"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    SONGS("Songs"),
    MUSIC_DIRECTORS("Music Directors"),
    GENRES("Genres")
}

enum class SongSortOrder(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    RECENTLY_ADDED("Recently Added"),
    MOST_PLAYED("Most Played"),
    DURATION("Duration")
}

enum class RepeatMode { OFF, ALL, ONE }

enum class PinType { SONG, ALBUM, ARTIST, PLAYLIST }

enum class SleepTimerOption(val label: String, val minutes: Int?) {
    OFF("Off", null),
    END_OF_TRACK("End of Song", -1),
    MIN_5("5 Minutes", 5),
    MIN_15("15 Minutes", 15),
    MIN_30("30 Minutes", 30),
    MIN_45("45 Minutes", 45),
    MIN_60("1 Hour", 60)
}

enum class AudioQualityTier(val badge: String) {
    HI_RES_LOSSLESS("Hi-Res Lossless"),
    LOSSLESS("Lossless"),
    HIGH_QUALITY("AAC"),
    STANDARD("MP3"),
    OTHER("Audio")
}

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val albumId: Long,
    val genre: String,
    val year: Int,
    val trackNumber: Int,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val mimeType: String,
    val displayName: String,
    val relativePath: String,
    val dataPath: String,
    val bitrateKbps: Int,
    val uri: Uri,
    val albumArtUri: Uri,
    val isFavourite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val suggestLess: Boolean = false,
    val isPinned: Boolean = false,
    val isCloudStream: Boolean = false,
    val cloudProvider: String? = null,
    val telegramFileId: String? = null,
    val telegramFileName: String? = null,
    val telegramMime: String? = null,
    val telegramChunkFileIds: List<String> = emptyList(),
    val oneDriveItemId: String? = null,
    val oneDriveAccountId: String? = null,
    val oneDriveFileName: String? = null,
    val oneDriveMime: String? = null
) {
    val qualityTier: AudioQualityTier
        get() {
            val lowerName = displayName.lowercase()
            val lowerMime = mimeType.lowercase()
            val isLossless = lowerName.endsWith(".flac") || lowerName.endsWith(".wav") ||
                lowerName.endsWith(".alac") || lowerName.endsWith(".aiff") ||
                lowerMime.contains("flac") || lowerMime.contains("wav") || lowerMime.contains("x-ms-wma")
            return when {
                isLossless && bitrateKbps >= 1400 -> AudioQualityTier.HI_RES_LOSSLESS
                isLossless -> AudioQualityTier.LOSSLESS
                lowerName.endsWith(".m4a") || lowerName.endsWith(".aac") || lowerMime.contains("mp4") || lowerMime.contains("aac") -> AudioQualityTier.HIGH_QUALITY
                lowerName.endsWith(".mp3") || lowerMime.contains("mpeg") -> AudioQualityTier.STANDARD
                else -> AudioQualityTier.OTHER
            }
        }

    val isLossless: Boolean
        get() = qualityTier == AudioQualityTier.LOSSLESS || qualityTier == AudioQualityTier.HI_RES_LOSSLESS

    val formattedDuration: String
        get() = formatMillis(durationMs)
}

data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val year: Int,
    val genre: String,
    val songCount: Int,
    val totalDurationMs: Long,
    val dateAddedSec: Long,
    val albumArtUri: Uri,
    val songs: List<Song>,
    val isLossless: Boolean = false,
    val isHiRes: Boolean = false,
    val isPinned: Boolean = false,
    val totalPlayCount: Int = 0
)

data class Artist(
    val name: String,
    val albumCount: Int,
    val songCount: Int,
    val albumArtUri: Uri,
    val albums: List<Album>,
    val songs: List<Song>,
    val isPinned: Boolean = false,
    val totalPlayCount: Int = 0
)

data class GenreGroup(
    val name: String,
    val songCount: Int,
    val songs: List<Song>,
    val artworkUri: Uri?
)

data class Playlist(
    val id: Long,
    val name: String,
    val description: String,
    val createdAt: Long,
    val updatedAt: Long,
    val songIds: List<Long>,
    val songs: List<Song>,
    val sourceName: String? = null,
    val isSmart: Boolean = false,
    @DrawableRes val fallbackArtRes: Int? = null,
    val isPinned: Boolean = false,
    val customArtworkPath: String? = null
) {
    val songCount: Int get() = songs.size
    val totalDurationMs: Long get() = songs.sumOf { it.durationMs }
    val artworkUri: Uri?
        get() = customArtworkPath?.takeIf { it.isNotBlank() && java.io.File(it).exists() }
            ?.let { Uri.fromFile(java.io.File(it)) }
            ?: songs.firstOrNull()?.albumArtUri
    val isGeneratedEraCover: Boolean
        get() = PlaylistArtworkGenerator.isGeneratedEraPoster(customArtworkPath)
}

data class PinnedItem(
    val key: String,
    val type: PinType,
    val refId: String,
    val title: String,
    val subtitle: String,
    val artworkUri: Uri?,
    @DrawableRes val fallbackArtRes: Int? = null,
    val pinnedAt: Long
)

data class LyricLine(
    val timeMs: Long?,
    val text: String
)

data class SongLyrics(
    val isSynced: Boolean,
    val lines: List<LyricLine>,
    val sourceLabel: String
)

data class SongCredits(
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val composer: String?,
    val genre: String,
    val year: String?,
    val trackNumber: String?,
    val duration: String,
    val format: String,
    val bitrate: String?,
    val sampleRate: String?,
    val fileSize: String,
    val filePath: String,
    val folder: String
)

data class DirectorPlaylist(
    val id: String,
    val name: String,
    val subtitle: String,
    val isMusicDirector: Boolean,
    val songs: List<Song>,
    val artworkUri: Uri?
)

data class HomeMix(
    val id: String,
    val title: String,
    val subtitle: String,
    @DrawableRes val coverRes: Int,
    val songs: List<Song>,
    val description: String
)

data class ReplayStats(
    val totalPlays: Int,
    val totalMinutes: Long,
    val totalSongsInLibrary: Int,
    val totalArtists: Int,
    val totalAlbums: Int,
    val losslessCount: Int,
    val favouriteCount: Int,
    val topSongs: List<Pair<Song, Int>>,
    val topArtists: List<Pair<Artist, Int>>,
    val topAlbums: List<Pair<Album, Int>>
)

data class PlaylistImportResult(
    val playlistName: String,
    val playlistId: Long,
    val matchedCount: Int,
    val totalEntries: Int,
    val unmatchedNames: List<String>
)

data class QueueEntry(
    val uid: Long,
    val song: Song,
    val isAutoplay: Boolean = false
)

enum class CastProtocol(val label: String) {
    DLNA("Smart TV (DLNA)"),
    GOOGLE_CAST("Google Cast"),
    MEDIA_ROUTER("Wireless Display / Cast")
}

data class CastDevice(
    val id: String,
    val name: String,
    val subtitle: String,
    val protocol: CastProtocol,
    val controlUrl: String? = null,
    val renderingControlUrl: String? = null,
    val serviceType: String? = null,
    val routeId: String? = null
)

data class CastUiState(
    val isScanning: Boolean = false,
    val devices: List<CastDevice> = emptyList(),
    val connectedDevice: CastDevice? = null,
    val isCasting: Boolean = false,
    val isPlayingOnTv: Boolean = false,
    val tvVolume: Int = 50,
    val tvPositionMs: Long = 0L,
    val statusMessage: String? = null,
    val wifiIpAddress: String? = null,
    val localServerUrl: String? = null
)

data class PlaybackUiState(
    val currentSong: Song? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val autoplayEnabled: Boolean = true,
    val history: List<QueueEntry> = emptyList(),
    val queue: List<QueueEntry> = emptyList(),
    val sleepTimer: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingSec: Int? = null
)

sealed interface AppDestination {
    data object Root : AppDestination
    data class AlbumDetail(val albumId: Long) : AppDestination
    data class ArtistDetail(val artistName: String) : AppDestination
    data class PlaylistDetail(val playlistId: Long, val smartMixId: String? = null) : AppDestination
    data class GenreDetail(val genreName: String) : AppDestination
    data class MoodDetail(val moodId: String) : AppDestination
    data class DirectorDetail(val directorId: String) : AppDestination
    data object ReplayDetail : AppDestination
    data object FavouritesDetail : AppDestination
    data object RecentlyAddedDetail : AppDestination
    data object TrimTrashDetail : AppDestination
    data object TelegramStreamDetail : AppDestination
    data object OneDriveStreamDetail : AppDestination
    data object DownloadedDetail : AppDestination
    data object StreamsDetail : AppDestination
    data object DuplicateSongsDetail : AppDestination
    data object LibraryOrganizerDetail : AppDestination
}

fun formatMillis(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) "%.1f MB".format(mb) else "%.0f KB".format(kb)
}
