package com.applemusicoffline.app.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CuratedMusicDirector(
    val name: String,
    val primaryLanguage: String,
    val portraitPath: String? = null
)

data class GlobalTrack(
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val collectionId: Long,
    val year: Int?,
    val genre: String,
    val durationMs: Long,
    val artworkUrl: String?,
    val previewUrl: String?,
    val musicDirectorHint: String? = null
)

data class VerifiedTrackResult(
    val correctedTrack: GlobalTrack,
    val language: String?,
    val searchQuery: String,
    val summary: String,
    val changed: Boolean,
    val usedAi: Boolean
)

data class GlobalAlbum(
    val collectionId: Long,
    val name: String,
    val artist: String,
    val year: Int?,
    val genre: String,
    val trackCount: Int,
    val artworkUrl: String?
)

data class PersonMovie(
    val title: String,
    val year: Int?,
    val language: String, // "Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English", or ""
    val collectionId: Long? = null,
    val artworkUrl: String? = null
)

enum class MovieSortOrder(val label: String) {
    NEWEST("Newest → Oldest"),
    OLDEST("Oldest → Newest"),
    A_TO_Z("A → Z"),
    Z_TO_A("Z → A")
}

data class GlobalPersonCollection(
    val name: String,
    val roleLabel: String, // "Music Director" or "Actor / Star"
    val isActor: Boolean,
    val portraitUrl: String? = null,
    val portraitPath: String? = null,
    val wikipediaTitle: String? = null
)

data class GlobalSearchResponse(
    val tracks: List<GlobalTrack>,
    val albums: List<GlobalAlbum> = emptyList(),
    val matchedPeople: List<GlobalPersonCollection> = emptyList(),
    val correctedQuery: String? = null
)

data class SaavnAlbumPage(
    val albums: List<GlobalAlbum>,
    val total: Int,
    val hasMore: Boolean
)

data class SaavnSongPage(
    val tracks: List<GlobalTrack>,
    val total: Int,
    val hasMore: Boolean
)

data class PagedPersonMoviesResult(
    val appended: List<PersonMovie>,
    val nextPage: Int,
    val hasMoreRemote: Boolean,
    val error: String? = null
)

data class PagedSearchTracksResult(
    val appended: List<GlobalTrack>,
    val nextPage: Int,
    val hasMoreRemote: Boolean,
    val error: String? = null
)

data class TelegramBotConfig(
    val botUsername: String = "",
    val botToken: String = "",
    val chatId: String = ""
) {
    val cleanUsername: String get() = botUsername.trim().removePrefix("@").removePrefix("https://t.me/").removePrefix("http://t.me/").trimEnd('/')
    val hasUsername: Boolean get() = cleanUsername.isNotBlank()
    val hasOwnBotApi: Boolean get() = botToken.isNotBlank() && chatId.isNotBlank()
}

object GlobalMusicClient {

    val LANGUAGES = listOf("All", "Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English")

    val CURATED_DIRECTORS = listOf(
        CuratedMusicDirector("A. R. Rahman", "Tamil"),
        CuratedMusicDirector("Anirudh Ravichander", "Tamil"),
        CuratedMusicDirector("Ilaiyaraaja", "Tamil"),
        CuratedMusicDirector("Sai Abhyankkar", "Tamil"),
        CuratedMusicDirector("G. V. Prakash Kumar", "Tamil"),
        CuratedMusicDirector("Yuvan Shankar Raja", "Tamil"),
        CuratedMusicDirector("Harris Jayaraj", "Tamil"),
        CuratedMusicDirector("Santhosh Narayanan", "Tamil"),
        CuratedMusicDirector("Vijay Antony", "Tamil"),
        CuratedMusicDirector("Devi Sri Prasad", "Telugu"),
        CuratedMusicDirector("S. Thaman", "Telugu"),
        CuratedMusicDirector("M. M. Keeravani", "Telugu"),
        CuratedMusicDirector("Sushin Shyam", "Malayalam"),
        CuratedMusicDirector("Hesham Abdul Wahab", "Malayalam"),
        CuratedMusicDirector("Vidyasagar", "Tamil"),
        CuratedMusicDirector("D. Imman", "Tamil"),
        CuratedMusicDirector("Pritam", "Hindi"),
        CuratedMusicDirector("Amit Trivedi", "Hindi"),
        CuratedMusicDirector("Vishal-Shekhar", "Hindi"),
        CuratedMusicDirector("Hans Zimmer", "English")
    )

    val CURATED_ACTORS = listOf(
        GlobalPersonCollection("Vijay", "Actor · Star", isActor = true, wikipediaTitle = "Vijay (actor)"),
        GlobalPersonCollection("Ajith Kumar", "Actor · Star", isActor = true, wikipediaTitle = "Ajith Kumar"),
        GlobalPersonCollection("Rajinikanth", "Actor · Star", isActor = true, wikipediaTitle = "Rajinikanth"),
        GlobalPersonCollection("Kamal Haasan", "Actor · Star", isActor = true, wikipediaTitle = "Kamal Haasan"),
        GlobalPersonCollection("Suriya", "Actor · Star", isActor = true, wikipediaTitle = "Suriya"),
        GlobalPersonCollection("Dhanush", "Actor · Star", isActor = true, wikipediaTitle = "Dhanush"),
        GlobalPersonCollection("Vikram", "Actor · Star", isActor = true, wikipediaTitle = "Vikram (actor)"),
        GlobalPersonCollection("Allu Arjun", "Actor · Star", isActor = true, wikipediaTitle = "Allu Arjun"),
        GlobalPersonCollection("Prabhas", "Actor · Star", isActor = true, wikipediaTitle = "Prabhas"),
        GlobalPersonCollection("Mahesh Babu", "Actor · Star", isActor = true, wikipediaTitle = "Mahesh Babu"),
        GlobalPersonCollection("Mohanlal", "Actor · Star", isActor = true, wikipediaTitle = "Mohanlal"),
        GlobalPersonCollection("Mammootty", "Actor · Star", isActor = true, wikipediaTitle = "Mammootty"),
        GlobalPersonCollection("Shah Rukh Khan", "Actor · Star", isActor = true, wikipediaTitle = "Shah Rukh Khan"),
        GlobalPersonCollection("Salman Khan", "Actor · Star", isActor = true, wikipediaTitle = "Salman Khan")
    )

    val CURATED_ACTRESSES = listOf(
        GlobalPersonCollection("Trisha", "Actress · Star", isActor = true, wikipediaTitle = "Trisha (actress)"),
        GlobalPersonCollection("Nayanthara", "Actress · Star", isActor = true, wikipediaTitle = "Nayanthara"),
        GlobalPersonCollection("Samantha", "Actress · Star", isActor = true, wikipediaTitle = "Samantha Ruth Prabhu"),
        GlobalPersonCollection("Sai Pallavi", "Actress · Star", isActor = true, wikipediaTitle = "Sai Pallavi"),
        GlobalPersonCollection("Keerthy Suresh", "Actress · Star", isActor = true, wikipediaTitle = "Keerthy Suresh"),
        GlobalPersonCollection("Rashmika Mandanna", "Actress · Star", isActor = true, wikipediaTitle = "Rashmika Mandanna"),
        GlobalPersonCollection("Anushka Shetty", "Actress · Star", isActor = true, wikipediaTitle = "Anushka Shetty"),
        GlobalPersonCollection("Tamannaah", "Actress · Star", isActor = true, wikipediaTitle = "Tamannaah Bhatia"),
        GlobalPersonCollection("Jyothika", "Actress · Star", isActor = true, wikipediaTitle = "Jyothika"),
        GlobalPersonCollection("Shruti Haasan", "Actress · Star", isActor = true, wikipediaTitle = "Shruti Haasan"),
        GlobalPersonCollection("Pooja Hegde", "Actress · Star", isActor = true, wikipediaTitle = "Pooja Hegde"),
        GlobalPersonCollection("Deepika Padukone", "Actress · Star", isActor = true, wikipediaTitle = "Deepika Padukone"),
        GlobalPersonCollection("Alia Bhatt", "Actress · Star", isActor = true, wikipediaTitle = "Alia Bhatt")
    )

    private val actorCatalogCache = mutableMapOf<String, List<GlobalTrack>>()
    @Volatile var cachedDirectors: List<CuratedMusicDirector>? = null
    @Volatile var cachedActors: List<GlobalPersonCollection>? = null
    @Volatile var cachedActresses: List<GlobalPersonCollection>? = null
    private val searchCache = object : LinkedHashMap<String, GlobalSearchResponse>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GlobalSearchResponse>?): Boolean = size > 40
    }
    // Separate bounded daemon pool STRICTLY for background portraits & movie posters
    // so image loading can NEVER starve or deadlock Discover or Dispatchers.IO!
    private val portraitSemaphore = Semaphore(2)
    private val artNetExecutor = java.util.concurrent.Executors.newFixedThreadPool(3) { r ->
        Thread(r, "discover-art-net").apply { isDaemon = true }
    }
    private val portraitFetchExecutor = java.util.concurrent.Executors.newFixedThreadPool(8) { r ->
        Thread(r, "discover-portrait-net").apply { isDaemon = true }
    }
    // Cached daemon pool for ALL Discover catalog/search/soundtrack network calls
    // (never deadlocks on nested async submits; searchGlobal cancels superseded futures via activeSearchFutures!)
    private val personNetExecutor = java.util.concurrent.Executors.newCachedThreadPool { r ->
        Thread(r, "discover-person-net").apply { isDaemon = true }
    }
    private val personNetDispatcher = personNetExecutor.asCoroutineDispatcher()
    private val activeSearchSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val activeSearchFutures = java.util.Collections.synchronizedList(mutableListOf<java.util.concurrent.Future<*>>())
    private val WIKI_UA = "AppleMusicOffline/2.3 (Android music player; https://example.org/applemusicoffline)"
    @Volatile var lastPersonLoadError: String? = null
    @Volatile var lastPersonLoadSummary: String = ""

    // Pre-compiled regexes for parseWikipediaMoviesPage (avoids ~36,000 Regex allocations per page on Android!)
    private val WIKI_HEADING_REGEX = Regex("""^={2,4}\s*([^=]+?)\s*={2,4}$""")
    private val WIKI_ITALIC_LINK_REGEX = Regex("""''\[\[([^\]|#]+)(?:\|[^\]]+)?\]\]''""")
    private val WIKI_SCOPE_ROW_LINK_REGEX = Regex("""scope\s*=\s*"?row"?[^|]*\|\s*(?:'')?\[\[([^\]|#]+)(?:\|[^\]]+)?\]\](?:'')?""", RegexOption.IGNORE_CASE)
    private val WIKI_INLINE_YEAR_REGEX = Regex("""\((\d{4})[^)]*\)""")
    private val WIKI_ROWSPAN_REGEX = Regex("""rowspan\s*=\s*"?(\d+)"?""", RegexOption.IGNORE_CASE)
    private val WIKI_STRIP_ROWSPAN_REGEX = Regex(""".*?rowspan\s*=\s*"?\d+"?\s*\|""", RegexOption.IGNORE_CASE)
    private val WIKI_BARE_YEAR_REGEX = Regex("""(?:^|\|\s*)(\d{4})(?:\s|\||$)""")
    private val WIKI_LANG_LINK_REGEX = Regex("""\[\[(?:[A-Za-z ]+language\|)?([A-Za-z]+)\]\]""", RegexOption.IGNORE_CASE)
    private val WIKI_STRIP_YEAR_PAREN_REGEX = Regex("""\s*\(\d{4}[^)]*\)\s*$""")
    private val WIKI_STRIP_TAG_PAREN_REGEX = Regex("""\s*\((?:Tamil|Telugu|Hindi|Malayalam|Kannada|English|Indian|film|movie|soundtrack)[^)]*\)\s*$""", RegexOption.IGNORE_CASE)
    private val WIKI_ROW_HEADER_REGEX = Regex("""^!.*scope\s*=\s*"?row"?""", RegexOption.IGNORE_CASE)
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]""")
    private val WIKI_LANG_NAMES = listOf("Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English", "Bengali", "Marathi", "Punjabi")
    private val WIKI_LANG_WORD_REGEXES = WIKI_LANG_NAMES.associateWith { l -> Regex("""\b${l.lowercase()}\b""") }
    private val WIKI_BANNED_SET = setOf(
        "tamil", "telugu", "hindi", "malayalam", "kannada", "english", "bengali", "marathi", "punjabi",
        "india", "indian", "film", "cinema", "actor", "actress", "wikipedia", "category", "list",
        "award", "awards", "filmfare", "unknown", "tba", "untitled", "the hindu", "times of india",
        "indian express", "hindustan times", "deccan chronicle", "film companion"
    )
    private val UNWANTED_COMPILATION_REGEX = Regex(
        """\b(?:hits|best\s+of|all[- ]?time\s+(?:hits|favou?rites?|classics|best|greatest|collection|songs)|(?:hits|song|music|audio|bgm|classic|mp3|golden|mega|super|ultimate)\s+collection|collection\s+of|essentials?|party\s+anthems?|love\s+anthems?|chill\s*out|radio\s+hour|radio\s+mirchi|big\s*fm|red\s*fm|suryan\s*fm|hello\s*fm|air\s*fm|fever\s*fm|my\s*fm|club\s*fm|fm|ungaludan|coke\s+studio|mtv\s+unplugged|back\s+to\s+back|audio\s+jukebox|musical\s+journey|magic\s+of|soul\s+of|sound\s+of|celebration\s+of|memories\s+of|tribute\s+to|live\s+in\s+concert|top\s+\d+|vol\.?\s*\d*|film\s+story|director\s+special|international\s+version|rendition|non[- ]?stop|mash\s*up|jukebox|remix(?:es)?|medley|karaoke|ringtone|lo[- ]?fi|slowed|reverb|playlist|various\s+artists|evergreen|timeless\s+sound|super\s*hits?|megahits?|melodies|favou?rites?|chartbusters?|classics|anthology|birthday\s+special|special\s+edition|unplugged\s+hits?|golden\s+hits?|greatest\s+hits?|hits\s+of)\b""",
        RegexOption.IGNORE_CASE
    )
    private val soundtrackCache = java.util.concurrent.ConcurrentHashMap<String, Pair<GlobalAlbum?, List<GlobalTrack>>>()
    private val nonFilmCache = java.util.concurrent.ConcurrentHashMap<String, List<GlobalTrack>>()

    private fun isUnwantedPlaylistOrJunk(title: String, artist: String = ""): Boolean {
        if (MassifyCatalogIndex.isLikelyCoverOrKaraoke(title, "", artist)) return true
        val t = title.trim()
        if (t.length < 2) return true
        if (artist.equals("Various Artists", ignoreCase = true)) return true
        return UNWANTED_COMPILATION_REGEX.containsMatchIn(t)
    }

    private fun isArtistBrandedPlaylist(rawTitle: String, personName: String): Boolean {
        val surname = personName.trim().split(Regex("""\s+""")).lastOrNull()?.lowercase()?.replace(Regex("""[^a-z]"""), "").orEmpty()
        if (surname.length < 5) return false
        val low = rawTitle.lowercase()
        val hasOst = low.contains("motion picture soundtrack") || low.contains("original soundtrack")
        if (hasOst) return false
        return low.contains(surname)
    }

    private fun southIndianPhoneticKey(raw: String): String {
        val base = normalizeAlbumTitleForStrictMatch(raw)
        if (base.isBlank()) return ""
        return base
            .replace("thamizh", "tamil")
            .replace("tamizh", "tamil")
            .replace("bh", "b")
            .replace("dh", "d")
            .replace("gh", "g")
            .replace("kh", "k")
            .replace("th", "t")
            .replace("zh", "z")
            .replace("sh", "s")
            .replace("ph", "f")
            .replace("aa", "a")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("ou", "u")
            .replace("au", "u")
            .replace(Regex("""([a-z])\1+"""), "$1")
    }

    private fun smallEditDistance(a: String, b: String, maxAllowed: Int): Boolean {
        if (kotlin.math.abs(a.length - b.length) > maxAllowed) return false
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            var rowMin = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            if (rowMin > maxAllowed) return false
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[b.length] <= maxAllowed
    }

    private fun strictMovieTitleMatches(albumName: String, normMovie: String): Boolean {
        val na = normalizeAlbumTitleForStrictMatch(albumName)
        if (na.isBlank() || normMovie.isBlank()) return false
        if (na == normMovie) return true
        val pa = southIndianPhoneticKey(albumName)
        val pm = southIndianPhoneticKey(normMovie)
        if (pa.isNotBlank() && pm.isNotBlank()) {
            if (pa == pm) return true
            if (pm.length >= 6 && pa.length >= 6 && smallEditDistance(pa, pm, if (pm.length >= 10) 2 else 1)) return true
        }
        if (normMovie.length < 4 || !na.startsWith(normMovie)) return false
        val rest = na.removePrefix(normMovie).trim()
        // Reject completely different movies whose names merely share the first word (e.g. "Nanban" != "Nanban Oruvan Vantha Piragu"!)
        return rest.matches(Regex("""^(?:pt\d*|part\d*|vol\d*|chapter\d*|tamil|telugu|hindi|malayalam|kannada|english|ost|bgm|ep|single|deluxe|remaster(?:ed)?|expanded|original|motion|picture|soundtrack|score|edition|version|\d{1,2})*$"""))
    }

    private fun detectCanonicalLang(text: String): String {
        val l = text.lowercase()
        return when {
            l.contains("tamil") -> "Tamil"
            l.contains("telugu") -> "Telugu"
            l.contains("malayalam") -> "Malayalam"
            l.contains("kannada") -> "Kannada"
            l.contains("hindi") || l.contains("bollywood") -> "Hindi"
            l.contains("english") -> "English"
            else -> ""
        }
    }

    private data class WikiTrackEntry(
        val title: String,
        val singers: String = "",
        val lyricist: String = "",
        val durationSec: Int? = null
    )

    private data class OfficialTrackEntry(
        val title: String,
        val singers: String = "",
        val lyricist: String = "",
        val durationSec: Int? = null,
        val sources: Set<String> = emptySet()
    )

    private data class MusicBrainzMovieMeta(
        val releaseId: String,
        val title: String,
        val year: Int?,
        val composer: String?,
        val entries: List<WikiTrackEntry>
    )

    private data class WikiMovieMeta(
        val composer: String?,
        val trackTitles: List<String>,
        val appleAlbumId: Long? = null,
        val year: Int? = null,
        val language: String? = null,
        val trackEntries: List<WikiTrackEntry> = emptyList()
    )

    private val liveGeminiModelsCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    private val wikiMovieMetaCache = java.util.concurrent.ConcurrentHashMap<String, WikiMovieMeta>()
    private val musicBrainzMovieCache = java.util.concurrent.ConcurrentHashMap<String, MusicBrainzMovieMeta>()
    private val musicBrainzMissCache = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val musicBrainzRateLock = Any()
    @Volatile private var lastMusicBrainzCallMs: Long = 0L
    private const val MB_UA = "AppleMusicOffline/2.4.5 (contact: local@offline.app)"

    private suspend fun <T> runOnPool(
        executor: java.util.concurrent.ExecutorService,
        timeoutMs: Long,
        fallback: T,
        block: () -> T
    ): T {
        val future = try {
            executor.submit<T> {
                try { block() } catch (_: Throwable) { fallback }
            }
        } catch (_: Throwable) {
            return fallback
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!future.isDone && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(40L)
        }
        return if (future.isDone) {
            runCatching { future.get() }.getOrDefault(fallback)
        } else {
            future.cancel(true)
            fallback
        }
    }

    suspend fun loadActorPortraits(context: Context): List<GlobalPersonCollection> {
        cachedActors?.takeIf { it.isNotEmpty() }?.let { return it }
        val loaded = runOnPool(personNetExecutor, 15_000L, CURATED_ACTORS) {
            val futs = CURATED_ACTORS.map { actor ->
                runCatching {
                    portraitFetchExecutor.submit<GlobalPersonCollection> {
                        val file = runCatching {
                            SmartMetadataScanner.fetchDirectorPortraitCached(context, actor.wikipediaTitle ?: actor.name)
                        }.getOrNull()
                        actor.copy(portraitPath = file?.absolutePath)
                    }
                }.getOrNull()
            }
            CURATED_ACTORS.zip(futs).map { (actor, f) ->
                f?.let { runCatching { it.get(12, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() } ?: actor
            }
        }
        if (loaded.count { it.portraitPath != null } >= (CURATED_ACTORS.size / 2).coerceAtLeast(1)) cachedActors = loaded
        return loaded
    }

    suspend fun loadActressPortraits(context: Context): List<GlobalPersonCollection> {
        cachedActresses?.takeIf { it.isNotEmpty() }?.let { return it }
        val loaded = runOnPool(personNetExecutor, 15_000L, CURATED_ACTRESSES) {
            val futs = CURATED_ACTRESSES.map { actress ->
                runCatching {
                    portraitFetchExecutor.submit<GlobalPersonCollection> {
                        val file = runCatching {
                            SmartMetadataScanner.fetchDirectorPortraitCached(context, actress.wikipediaTitle ?: actress.name)
                        }.getOrNull()
                        actress.copy(portraitPath = file?.absolutePath)
                    }
                }.getOrNull()
            }
            CURATED_ACTRESSES.zip(futs).map { (actress, f) ->
                f?.let { runCatching { it.get(12, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() } ?: actress
            }
        }
        if (loaded.count { it.portraitPath != null } >= (CURATED_ACTRESSES.size / 2).coerceAtLeast(1)) cachedActresses = loaded
        return loaded
    }

    suspend fun loadDirectorPortraits(context: Context): List<CuratedMusicDirector> {
        cachedDirectors?.takeIf { it.isNotEmpty() }?.let { return it }
        val loaded = runOnPool(personNetExecutor, 15_000L, CURATED_DIRECTORS) {
            val futs = CURATED_DIRECTORS.map { dir ->
                runCatching {
                    portraitFetchExecutor.submit<CuratedMusicDirector> {
                        val file = runCatching {
                            SmartMetadataScanner.fetchDirectorPortraitCached(context, dir.name)
                        }.getOrNull()
                        dir.copy(portraitPath = file?.absolutePath)
                    }
                }.getOrNull()
            }
            CURATED_DIRECTORS.zip(futs).map { (dir, f) ->
                f?.let { runCatching { it.get(12, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() } ?: dir
            }
        }
        if (loaded.count { it.portraitPath != null } >= (CURATED_DIRECTORS.size / 2).coerceAtLeast(1)) cachedDirectors = loaded
        return loaded
    }

    /**
     * Ultra-fast cached universal search:
     * - Returns matching Actors / Actresses / Artists / Music Directors (via Wikipedia worldwide!)
     * - Returns matching Movies / Albums FIRST (tap inside to load songs!)
     * - Returns matching Songs below
     * - Silently uses user's free Gemini key in the background ONLY when Wikipedia/iTunes miss!
     */
    private fun hasStrongMatch(query: String, albums: List<GlobalAlbum>, tracks: List<GlobalTrack>): Boolean {
        val tokens = query.lowercase().split(Regex("""\s+""")).filter { it.length >= 3 }
        if (tokens.isEmpty()) return albums.isNotEmpty() || tracks.isNotEmpty()
        val topTitles = buildList {
            albums.take(6).forEach { add(it.name.lowercase()) }
            tracks.take(10).forEach { add("${it.title} ${it.album} ${it.artist}".lowercase()) }
        }
        if (topTitles.isEmpty()) return false
        // Strict: for 1-3 word queries, ALL tokens must match (catches "mikle madana kamarajan" where 2/3 matched!)
        val requiredRatio = if (tokens.size <= 3) 1.0f else 0.85f
        return topTitles.any { text ->
            val hits = tokens.count { tok -> text.contains(tok) }
            hits.toFloat() / tokens.size.toFloat() >= requiredRatio
        }
    }

    suspend fun searchGlobal(
        rawQuery: String,
        languageFilter: String = "All",
        geminiApiKey: String = "",
        selectedGeminiModel: String = SmartMetadataScanner.MODEL_AUTO,
        countryCode: String = "IN",
        preferredLanguage: String = "All",
        locationHint: String = ""
    ): GlobalSearchResponse = runOnPool(
        executor = personNetExecutor,
        timeoutMs = 11_500L,
        fallback = GlobalSearchResponse(emptyList(), emptyList())
    ) {
        kotlinx.coroutines.runBlocking {
            val q = rawQuery.trim()
            if (q.length < 2) return@runBlocking GlobalSearchResponse(emptyList(), emptyList())
            val mySeq = activeSearchSeq.incrementAndGet()
            // Cancel any in-flight HTTP futures from the previous keystroke so typing never piles up threads!
            synchronized(activeSearchFutures) {
                activeSearchFutures.forEach { runCatching { it.cancel(true) } }
                activeSearchFutures.clear()
            }

            val region = countryCode.trim().uppercase().ifBlank { "IN" }
            val cacheKey = "${q.lowercase()}|$languageFilter|$region|${preferredLanguage.lowercase()}"
            synchronized(searchCache) { searchCache[cacheKey] }?.let { return@runBlocking it }

            // Tight initial page limits so typing in Discovery never hangs the phone!
            // Extra songs load on demand via `fetchMoreSearchTracksPage` as the user scrolls to the end.
            val saavnAlbumsFut = runCatching { personNetExecutor.submit<List<GlobalAlbum>> { queryJioSaavnAlbums(q, limit = 15) } }.getOrNull()
            val saavnTracksFut = runCatching { personNetExecutor.submit<List<GlobalTrack>> { queryJioSaavnSongs(q, limit = 20) } }.getOrNull()
            val aFut = runCatching { personNetExecutor.submit<List<GlobalAlbum>> { queryItunesAlbums(q, limit = 12, country = region) } }.getOrNull()
            val tFut = runCatching { personNetExecutor.submit<List<GlobalTrack>> { queryItunesSongs(q, limit = 20, country = region) } }.getOrNull()
            val pFut = runCatching { personNetExecutor.submit<List<GlobalPersonCollection>> { kotlinx.coroutines.runBlocking { detectPeopleMatches(q) } } }.getOrNull()
            val sFut = if (q.length >= 4) runCatching { personNetExecutor.submit<String?> { fetchSpellingSuggestion(q) } }.getOrNull() else null
            listOfNotNull(saavnAlbumsFut, saavnTracksFut, aFut, tFut, pFut, sFut).let { futs ->
                synchronized(activeSearchFutures) {
                    if (activeSearchSeq.get() == mySeq) activeSearchFutures.addAll(futs)
                    else futs.forEach { runCatching { it.cancel(true) } }
                }
            }

            val mergedAlbums = mergeAlbumsSmart(
                runCatching { aFut?.get(6, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty(),
                runCatching { saavnAlbumsFut?.get(6, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty()
            )
            val mergedTracks = mergeTracksSmart(
                runCatching { tFut?.get(6, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty(),
                runCatching { saavnTracksFut?.get(6, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty()
            )
            val peopleMatches = runCatching { pFut?.get(6, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty()
            val wikiSuggestion = runCatching { sFut?.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull()

            if (activeSearchSeq.get() != mySeq) {
                return@runBlocking GlobalSearchResponse(emptyList(), emptyList())
            }

            var albums = mergedAlbums
            var tracks = mergedTracks
            var people = peopleMatches
            var corrected: String? = null

            val normRaw = q.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val weakInitialResults = !hasStrongMatch(q, albums, tracks) && people.isEmpty()

            val cleanWikiSug = wikiSuggestion?.trim()?.takeIf {
                it.isNotBlank() &&
                    !it.equals(q, ignoreCase = true) &&
                    it.lowercase().replace(Regex("""[^a-z0-9]"""), "") != normRaw
            }
            if (cleanWikiSug != null) {
                corrected = cleanWikiSug
                if (weakInitialResults && activeSearchSeq.get() == mySeq) {
                    val saj = runCatching { personNetExecutor.submit<List<GlobalAlbum>> { queryJioSaavnAlbums(cleanWikiSug, limit = 10) } }.getOrNull()
                    val stj = runCatching { personNetExecutor.submit<List<GlobalTrack>> { queryJioSaavnSongs(cleanWikiSug, limit = 15) } }.getOrNull()
                    val aj = runCatching { personNetExecutor.submit<List<GlobalAlbum>> { queryItunesAlbums(cleanWikiSug, limit = 10, country = region) } }.getOrNull()
                    val tj = runCatching { personNetExecutor.submit<List<GlobalTrack>> { queryItunesSongs(cleanWikiSug, limit = 15, country = region) } }.getOrNull()
                    val pj = runCatching { personNetExecutor.submit<List<GlobalPersonCollection>> { kotlinx.coroutines.runBlocking { detectPeopleMatches(cleanWikiSug) } } }.getOrNull()
                    val retryAlbums = mergeAlbumsSmart(
                        runCatching { aj?.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty(),
                        runCatching { saj?.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty()
                    )
                    val retryTracks = mergeTracksSmart(
                        runCatching { tj?.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty(),
                        runCatching { stj?.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty()
                    )
                    val retryPeople = runCatching { pj?.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull().orEmpty()
                    if (retryTracks.isNotEmpty() || retryAlbums.isNotEmpty() || retryPeople.isNotEmpty()) {
                        albums = mergeAlbumsSmart(retryAlbums, albums)
                        tracks = mergeTracksSmart(retryTracks, tracks)
                        people = (retryPeople + people).distinctBy { it.name.lowercase() }
                    }
                }
            }

            if (weakInitialResults && geminiApiKey.isNotBlank() && q.length >= 4 && activeSearchSeq.get() == mySeq) {
                val aiCanon = silentAiResolveQuery(q, geminiApiKey, selectedGeminiModel, preferredLanguage, locationHint)
                val cleanAi = aiCanon?.trim()?.takeIf {
                    it.isNotBlank() &&
                        !it.equals(q, ignoreCase = true) &&
                        !it.equals(corrected, ignoreCase = true) &&
                        it.lowercase().replace(Regex("""[^a-z0-9]"""), "") != normRaw
                }
                if (cleanAi != null && activeSearchSeq.get() == mySeq) {
                    if (corrected == null) corrected = cleanAi
                    val aa = mergeAlbumsSmart(queryItunesAlbums(cleanAi, limit = 10, country = region), queryJioSaavnAlbums(cleanAi, limit = 10))
                    val tt = mergeTracksSmart(queryItunesSongs(cleanAi, limit = 15, country = region), queryJioSaavnSongs(cleanAi, limit = 15))
                    val pp = detectPeopleMatches(cleanAi)
                    if (aa.isNotEmpty() || tt.isNotEmpty() || pp.isNotEmpty()) {
                        albums = mergeAlbumsSmart(aa, albums)
                        tracks = mergeTracksSmart(tt, tracks)
                        people = (pp + people).distinctBy { it.name.lowercase() }
                    }
                }
            }

            val normQ = (corrected ?: q).lowercase()
            val prefLang = preferredLanguage.takeIf { languageFilter == "All" && it.isNotBlank() && !it.equals("All", true) }
            val filteredAlbums = filterAlbumsByLanguage(albums, languageFilter)
            val sortedAlbums = filteredAlbums.sortedByDescending { a ->
                val na = a.name.lowercase()
                val langBoost = if (prefLang != null && (a.genre.contains(prefLang, true) || a.name.contains(prefLang, true))) 1 else 0
                (when {
                    na == normQ -> 6
                    na.startsWith(normQ) -> 4
                    na.contains(normQ) -> 2
                    else -> 0
                }) + langBoost
            }

            val filteredTracks = filterByLanguage(tracks, languageFilter)
                .sortedByDescending { t ->
                    val nt = t.title.lowercase()
                    val na = t.album.lowercase()
                    val langBoost = if (prefLang != null && (t.genre.contains(prefLang, true) || t.album.contains(prefLang, true))) 1 else 0
                    (when {
                        na == normQ -> 8
                        nt.startsWith(normQ) -> 6
                        nt.contains(normQ) -> 4
                        na.contains(normQ) -> 2
                        else -> 0
                    }) + langBoost
                }
            val response = GlobalSearchResponse(filteredTracks, sortedAlbums, people, corrected)
            if (people.isNotEmpty() || sortedAlbums.isNotEmpty() || filteredTracks.isNotEmpty()) {
                synchronized(searchCache) { searchCache[cacheKey] = response }
            }
            response
        }
    }

    /**
     * Universal Wikipedia lookup for ANY actor, actress, artist, singer, band, or music director worldwide.
     * Fetches portraits in parallel for snappy response speed!
     */
    private suspend fun detectPeopleMatches(rawQuery: String): List<GlobalPersonCollection> = withContext(personNetDispatcher) {
        val cleaned = rawQuery.trim()
            .replace(Regex("""\b(?:songs?|playlist|hits?|tracks?|collection|all|movies?|bgm|album|best\s+of|mp3|audio)\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.length < 3) return@withContext emptyList()
        val norm = cleaned.lowercase().replace(Regex("""[^a-z0-9]"""), "")

        val draftMatches = mutableListOf<GlobalPersonCollection>()
        // 1. Check curated Music Directors
        CURATED_DIRECTORS.forEach { dir ->
            val dn = dir.name.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val isGvpAlias = (norm == "gvp" || norm == "gvprakash") && dir.name.startsWith("G. V. Prakash", true)
            val isSaiAlias = (norm.startsWith("saiabhi") || norm.startsWith("saiabhy")) && dir.name.startsWith("Sai Abhy", true)
            val isArrAlias = (norm == "arr" || norm == "arrahman" || norm == "rahman") && dir.name.contains("Rahman", true)
            if (isGvpAlias || isSaiAlias || isArrAlias || dn.contains(norm) || (norm.length >= 6 && norm.contains(dn))) {
                draftMatches.add(GlobalPersonCollection(dir.name, "Music Director", isActor = false, wikipediaTitle = dir.name))
            }
        }
        // 2. Check curated Movie Actors & Actresses (strict match prevents "Vijay Antony" -> "Vijay")
        (CURATED_ACTORS + CURATED_ACTRESSES).forEach { person ->
            val an = person.name.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val isThalapathyAlias = (norm == "thalapathy" || norm == "thalapathyvijay" || norm == "vijay") && person.name == "Vijay"
            val isThalaAlias = (norm == "thala" || norm == "ajith" || norm == "ajithkumar") && person.name.startsWith("Ajith")
            val isSrkAlias = (norm == "srk" || norm == "shahrukh" || norm == "shahrukhkhan") && person.name == "Shah Rukh Khan"
            val exactOrStarts = (an == norm) || (norm.length >= 4 && an.startsWith(norm))
            val isMultiWordSafeContains = (an.length >= 8 && norm.contains(an))
            if (isThalapathyAlias || isThalaAlias || isSrkAlias || exactOrStarts || isMultiWordSafeContains) {
                if (draftMatches.none { it.name.equals(person.name, true) }) {
                    draftMatches.add(person)
                }
            }
        }
        // 3. Run Apple Music, JioSaavn, Deezer, and Wikipedia artist/actor lookups IN PARALLEL!
        data class DraftPersonWithArt(val person: GlobalPersonCollection, val fallbackArt: String? = null)
        val externalMatches = coroutineScope {
            val appleJob = async(personNetDispatcher) {
                runCatching {
                    val out = mutableListOf<DraftPersonWithArt>()
                    val url = "https://itunes.apple.com/search?term=${enc(cleaned)}&entity=musicArtist&limit=3&country=IN"
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3500; readTimeout = 4500
                        setRequestProperty("User-Agent", "AppleMusicOffline/1.5")
                    }
                    if (conn.responseCode in 200..299) {
                        val arr = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("results")
                        conn.disconnect()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val o = arr.optJSONObject(i) ?: continue
                                val aName = o.optString("artistName").trim()
                                val genre = o.optString("primaryGenreName").trim()
                                if (aName.isBlank()) continue
                                val an = aName.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                                if (!(an == norm || an.contains(norm) || (norm.length >= 4 && norm.contains(an)))) continue
                                out.add(
                                    DraftPersonWithArt(
                                        GlobalPersonCollection(
                                            name = aName,
                                            roleLabel = if (genre.isNotBlank()) "Artist · $genre" else "Artist · Apple Music",
                                            isActor = false,
                                            wikipediaTitle = aName
                                        )
                                    )
                                )
                            }
                        }
                    } else conn.disconnect()
                    out
                }.getOrDefault(emptyList())
            }
            val saavnJob = async(personNetDispatcher) {
                runCatching {
                    val out = mutableListOf<DraftPersonWithArt>()
                    val url = "https://www.jiosaavn.com/api.php?__call=search.getArtistResults&q=${enc(cleaned)}&_format=json&_marker=0&api_version=4&ctx=web6dot0"
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3500; readTimeout = 4500
                        setRequestProperty("User-Agent", "Mozilla/5.0")
                    }
                    if (conn.responseCode in 200..299) {
                        val arr = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("results")
                        conn.disconnect()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val o = arr.optJSONObject(i) ?: continue
                                val aName = o.optString("name").trim()
                                if (aName.isBlank()) continue
                                val an = aName.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                                if (!(an == norm || an.contains(norm) || (norm.length >= 4 && norm.contains(an)))) continue
                                val rawImg = o.optString("image").trim()
                                val pic = rawImg.takeIf { it.isNotBlank() && !it.contains("artist-default") && it.contains("/artists/") }
                                    ?.replace("_50x50.", "_500x500.")
                                    ?.replace("_150x150.", "_500x500.")
                                out.add(
                                    DraftPersonWithArt(
                                        GlobalPersonCollection(
                                            name = aName,
                                            roleLabel = "Artist · JioSaavn",
                                            isActor = false,
                                            wikipediaTitle = aName
                                        ),
                                        fallbackArt = pic
                                    )
                                )
                                if (out.size >= 3) break
                            }
                        }
                    } else conn.disconnect()
                    out
                }.getOrDefault(emptyList())
            }
            val deezerJob = async(personNetDispatcher) {
                runCatching {
                    val out = mutableListOf<DraftPersonWithArt>()
                    val url = "https://api.deezer.com/search/artist?q=${enc(cleaned)}&limit=3"
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3500; readTimeout = 4500
                        setRequestProperty("User-Agent", "AppleMusicOffline/1.5")
                    }
                    if (conn.responseCode in 200..299) {
                        val arr = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("data")
                        conn.disconnect()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val o = arr.optJSONObject(i) ?: continue
                                val aName = o.optString("name").trim()
                                if (aName.isBlank()) continue
                                val an = aName.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                                if (!(an == norm || an.contains(norm) || (norm.length >= 4 && norm.contains(an)))) continue
                                val pic = o.optString("picture_big").takeIf { it.isNotBlank() && !it.contains("/artist//") && !it.contains("default") }
                                out.add(
                                    DraftPersonWithArt(
                                        GlobalPersonCollection(
                                            name = aName,
                                            roleLabel = "Artist",
                                            isActor = false,
                                            wikipediaTitle = aName
                                        ),
                                        fallbackArt = pic
                                    )
                                )
                            }
                        }
                    } else conn.disconnect()
                    out
                }.getOrDefault(emptyList())
            }
            val wikiJob = async(personNetDispatcher) {
                runCatching {
                    val out = mutableListOf<DraftPersonWithArt>()
                    for (qStr in listOf(cleaned, "$cleaned actor", "$cleaned singer")) {
                        val url = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${enc(qStr)}&srlimit=5&format=json"
                        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 3500; readTimeout = 4500
                            setRequestProperty("User-Agent", "AppleMusicOffline/1.1 (Android offline player; contact: local@offline.app)")
                        }
                        if (conn.responseCode !in 200..299) { conn.disconnect(); continue }
                        val arr = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                            .optJSONObject("query")?.optJSONArray("search")
                        conn.disconnect()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val title = obj.optString("title", "").trim()
                                val snippet = obj.optString("snippet", "").lowercase()
                                val isComposer = snippet.contains("composer") || snippet.contains("music director")
                                val isSinger = snippet.contains("singer") || snippet.contains("musician") || snippet.contains("rapper") || snippet.contains("band") || snippet.contains("vocalist")
                                val isActress = snippet.contains("actress")
                                val isActor = snippet.contains("actor") || isActress || snippet.contains("film actor") || snippet.contains("stars in")
                                if (!(isComposer || isSinger || isActor)) continue
                                if (title.contains("filmography", true) || title.contains("discography", true)) continue
                                val titleNorm = title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                                val isRelevantName = titleNorm.contains(norm) ||
                                    cleaned.lowercase().split(" ").any { it.length >= 4 && title.lowercase().contains(it) }
                                if (!isRelevantName) continue
                                val displayName = title.replace(Regex("""\s*\([^)]*\)\s*$"""), "").trim()
                                out.add(
                                    DraftPersonWithArt(
                                        GlobalPersonCollection(
                                            name = displayName,
                                            roleLabel = when {
                                                isComposer && !isActor -> "Music Director"
                                                isSinger && !isActor -> "Artist · Singer"
                                                isActress -> "Actress · Star"
                                                else -> "Actor · Star"
                                            },
                                            isActor = isActor && !isComposer && !isSinger,
                                            wikipediaTitle = title
                                        )
                                    )
                                )
                                if (out.size >= 4) break
                            }
                        }
                        if (out.isNotEmpty()) break
                    }
                    out
                }.getOrDefault(emptyList())
            }
            wikiJob.await() + appleJob.await() + saavnJob.await() + deezerJob.await()
        }

        val fallbackArtMap = mutableMapOf<String, String>()
        externalMatches.forEach { entry ->
            val key = entry.person.name.lowercase()
            if (!entry.fallbackArt.isNullOrBlank() && key !in fallbackArtMap) {
                fallbackArtMap[key] = entry.fallbackArt
            }
            val existingIdx = draftMatches.indexOfFirst { it.name.equals(entry.person.name, true) }
            if (existingIdx == -1) {
                draftMatches.add(entry.person)
            } else if (!draftMatches[existingIdx].isActor && entry.person.isActor) {
                draftMatches[existingIdx] = entry.person
            }
        }

        // Fetch portraits in PARALLEL (Wikipedia first, falling back to verified Deezer/JioSaavn artist portraits!)
        coroutineScope {
            draftMatches.distinctBy { it.name.lowercase() }.take(4).map { p ->
                async(personNetDispatcher) {
                    val fbArt = fallbackArtMap[p.name.lowercase()]
                    val pUrl = fetchWikipediaPortraitUrl(p.wikipediaTitle ?: p.name) ?: fbArt
                    p.copy(portraitUrl = pUrl)
                }
            }.awaitAll()
        }
    }

    private fun fetchWikipediaPortraitUrl(pageTitle: String): String? = runCatching {
        val url = "https://en.wikipedia.org/w/api.php?action=query&titles=${enc(pageTitle)}&redirects=1&prop=pageimages&piprop=original|thumbnail&pithumbsize=600&format=json"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000; readTimeout = 5000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1 (Android offline player; contact: local@offline.app)")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect(); return@runCatching null
        }
        val pages = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            .optJSONObject("query")?.optJSONObject("pages")
        conn.disconnect()
        val k = pages?.keys()?.asSequence()?.firstOrNull() ?: return@runCatching null
        val p = pages.optJSONObject(k) ?: return@runCatching null
        p.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
            ?: p.optJSONObject("original")?.optString("source")?.takeIf { it.endsWith(".jpg", true) || it.endsWith(".png", true) }
    }.getOrNull()

    /**
     * Fetches ALL songs from ANY Movie Actor's real Wikipedia filmography!
     * Parses italicized movie links from "<Actor> filmography" (or main actor page),
     * resolves each movie's soundtrack on iTunes, batch-fetches tracks in parallel,
     * and streams live progress updates so the user watches the song count climb!
     */
    suspend fun fetchSongsByActorProgressive(
        actorName: String,
        wikipediaTitle: String? = null,
        onProgress: suspend (tracks: List<GlobalTrack>, status: String) -> Unit
    ): List<GlobalTrack> = withContext(Dispatchers.IO) {
        val cacheKey = actorName.lowercase().trim()
        actorCatalogCache[cacheKey]?.takeIf { it.isNotEmpty() }?.let { cached ->
            onProgress(cached, "${cached.size} songs")
            return@withContext cached
        }

        onProgress(emptyList(), "Finding $actorName's movies…")
        val movies = fetchActorFilmographyMovies(actorName, wikipediaTitle)
        if (movies.isEmpty()) {
            val fallback = queryItunesSongs("$actorName songs", limit = 100, country = "IN")
            onProgress(fallback, "${fallback.size} songs")
            return@withContext fallback
        }

        val mapByKey = linkedMapOf<String, GlobalTrack>()
        val seenIds = mutableSetOf<Long>()
        val mutex = Mutex()
        val sem = Semaphore(4)
        var doneCount = 0

        suspend fun merge(incoming: List<GlobalTrack>): Int = mutex.withLock {
            for (t in incoming) {
                if (!seenIds.add(t.trackId)) continue
                val key = "${t.title.lowercase()}|${t.album.lowercase()}"
                if (!mapByKey.containsKey(key)) mapByKey[key] = t
            }
            mapByKey.size
        }

        fun snapshot(): List<GlobalTrack> = mapByKey.values
            .sortedWith(compareByDescending<GlobalTrack> { it.year ?: 0 }.thenBy { it.title.lowercase() })

        // Resolve movie soundtrack album IDs with STRICT YEAR verification!
        // Prevents newer remakes/same-name movies (e.g., Youth 2026 / Kaavalan 2026) from polluting Vijay's 2002/2011 films!
        val albumIds = mutableSetOf<Long>()
        val movieSlice = movies.take(70)
        coroutineScope {
            movieSlice.map { (movieTitle, movieYear) ->
                async {
                    sem.withPermit {
                        val searchTerm = if (movieYear != null) "$movieTitle $movieYear" else movieTitle
                        val albums = queryItunesAlbums(searchTerm, limit = 6, country = "IN")
                            .ifEmpty { queryItunesAlbums(movieTitle, limit = 6, country = "IN") }
                        val normMovie = movieTitle.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                        val match = albums.firstOrNull { a ->
                            val na = a.name.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                            val titleMatches = na == normMovie || na.startsWith(normMovie)
                            val yearMatches = movieYear == null || a.year == null || kotlin.math.abs(a.year - movieYear) <= 1
                            titleMatches && yearMatches
                        }
                        if (match != null) {
                            mutex.withLock { albumIds.add(match.collectionId) }
                        }
                        val done = mutex.withLock { doneCount++; doneCount }
                        if (done % 10 == 0 || done == movieSlice.size) {
                            onProgress(snapshot(), "Scanning movies ($done/${movieSlice.size})…")
                        }
                    }
                }
            }.awaitAll()
        }

        val batches = albumIds.toList().chunked(15)
        var batchDone = 0
        coroutineScope {
            batches.map { batch ->
                async {
                    sem.withPermit {
                        val tr = lookupMultipleAlbumsTracks(batch, "IN", actorName)
                        val count = merge(tr)
                        val bd = mutex.withLock { batchDone++; batchDone }
                        onProgress(snapshot(), "Loading songs ($bd/${batches.size})… $count songs")
                    }
                }
            }.awaitAll()
        }

        val finalList = snapshot()
        actorCatalogCache[cacheKey] = finalList
        onProgress(finalList, "${finalList.size} songs")
        finalList
    }

    /**
     * Parses (MovieTitle, ReleaseYear?) pairs from Wikipedia filmography wikitext
     * so we match the EXACT right movie soundtrack (never a different-decade remake!).
     */
    private fun fetchActorFilmographyMovies(actorName: String, wikiTitle: String?): List<Pair<String, Int?>> = runCatching {
        val candidates = listOfNotNull(
            "$actorName filmography",
            wikiTitle?.let { "$it filmography" },
            wikiTitle,
            actorName
        ).distinct()
        val banned = setOf("tamil", "telugu", "hindi", "malayalam", "kannada", "english", "india", "indian", "film", "cinema", "actor", "actress", "wikipedia", "category", "list", "award", "awards", "filmfare")

        for (page in candidates) {
            val url = "https://en.wikipedia.org/w/api.php?action=query&titles=${enc(page)}&redirects=1&prop=revisions&rvprop=content&rvslots=main&format=json"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000; readTimeout = 8000
                setRequestProperty("User-Agent", "AppleMusicOffline/1.1 (Android offline player; contact: local@offline.app)")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect(); continue
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: continue
            val k = pages.keys().asSequence().firstOrNull() ?: continue
            val wikitext = pages.optJSONObject(k)
                ?.optJSONArray("revisions")?.optJSONObject(0)
                ?.optJSONObject("slots")?.optJSONObject("main")
                ?.optString("*").orEmpty()
            if (wikitext.length < 200) continue

            val found = linkedMapOf<String, Int?>()
            var currentYear: Int? = null
            val yearRegex = Regex("""^\|\s*(?:rowspan="?\d+"?\s*\|\s*)?(\d{4})\b""")
            val movieRegex = Regex("""''\[\[([^\]|#]+)(?:\|[^\]]+)?\]\]''""")
            val inlineYearRegex = Regex("""\((\d{4})[^)]*\)""")

            for (line in wikitext.lineSequence()) {
                val ym = yearRegex.find(line.trim())
                if (ym != null) {
                    val y = ym.groupValues[1].toIntOrNull()
                    if (y != null && y in 1950..2030) currentYear = y
                }
                for (m in movieRegex.findAll(line)) {
                    val linkTarget = m.groupValues[1].trim()
                    val inlineYear = inlineYearRegex.find(linkTarget)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    val raw = linkTarget
                        .replace(Regex("""\s*\(\d{4}[^)]*\)\s*$"""), "")
                        .replace(Regex("""\s*\((?:film|movie)\)\s*$""", RegexOption.IGNORE_CASE), "")
                        .trim()
                    val lower = raw.lowercase()
                    if (raw.length in 2..38 &&
                        lower !in banned &&
                        !lower.contains("award") &&
                        !lower.contains("times of india") &&
                        !lower.contains("the hindu") &&
                        !lower.contains("filmography") &&
                        !lower.startsWith("list of") &&
                        !lower.startsWith("category:") &&
                        !lower.startsWith("file:")
                    ) {
                        val yr = inlineYear ?: currentYear
                        if (!found.containsKey(raw) || (found[raw] == null && yr != null)) {
                            found[raw] = yr
                        }
                    }
                }
            }
            if (found.size >= 8) {
                return@runCatching found.entries.map { it.key to it.value }
            }
        }
        emptyList()
    }.getOrDefault(emptyList())

    private fun queryItunesAlbums(
        term: String,
        limit: Int,
        country: String?,
        errorsOut: MutableList<String>? = null
    ): List<GlobalAlbum> {
        var conn: HttpURLConnection? = null
        return try {
            val cParam = if (country != null) "&country=$country" else ""
            val url = "https://itunes.apple.com/search?term=${enc(term)}&entity=album&limit=$limit$cParam"
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7000
                setRequestProperty("User-Agent", "AppleMusicOffline/2.2")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                errorsOut?.let { synchronized(it) { if (it.size < 6) it.add("Apple HTTP $code") } }
                return emptyList()
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val cid = obj.optLong("collectionId", 0L)
                    val rawName = obj.optString("collectionName", "").trim()
                    if (cid == 0L || rawName.isBlank()) continue
                    val art100 = obj.optString("artworkUrl100", "")
                    add(
                        GlobalAlbum(
                            collectionId = cid,
                            name = SmartMetadataScanner.cleanMovieName(rawName).ifBlank { rawName },
                            artist = obj.optString("artistName", "Various Artists").trim(),
                            year = obj.optString("releaseDate", "").take(4).toIntOrNull(),
                            genre = obj.optString("primaryGenreName", "Music").trim(),
                            trackCount = obj.optInt("trackCount", 0),
                            artworkUrl = if (art100.isNotBlank()) art100.replace("100x100bb", "1200x1200bb") else null
                        )
                    )
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Throwable) {
            errorsOut?.let { synchronized(it) { if (it.size < 6) it.add("Apple ${e.javaClass.simpleName}: ${e.message?.take(45).orEmpty()}") } }
            emptyList()
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private val personMoviesCache = java.util.concurrent.ConcurrentHashMap<String, List<PersonMovie>>()
    private const val PERSON_CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L

    private fun personCacheFile(context: Context, cacheKey: String): File {
        val dir = File(context.filesDir, "person_movies_cache").apply { mkdirs() }
        val slug = cacheKey.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_').take(80)
        return File(dir, "$slug.json")
    }

    private fun loadPersonMoviesDiskCache(context: Context?, cacheKey: String): List<PersonMovie>? {
        if (context == null) return null
        return runCatching {
            val f = personCacheFile(context, cacheKey)
            if (!f.exists() || f.length() < 10L) return@runCatching null
            if ((System.currentTimeMillis() - f.lastModified()) > PERSON_CACHE_TTL_MS) return@runCatching null
            val arr = org.json.JSONArray(f.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optString("title").trim()
                    if (title.isBlank()) continue
                    add(
                        PersonMovie(
                            title = title,
                            year = o.optInt("year", 0).takeIf { it > 0 },
                            language = o.optString("language"),
                            collectionId = o.optLong("collectionId", 0L).takeIf { it != 0L },
                            artworkUrl = o.optString("artworkUrl").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun savePersonMoviesDiskCache(context: Context?, cacheKey: String, list: List<PersonMovie>) {
        if (context == null || list.isEmpty()) return
        runCatching {
            val arr = org.json.JSONArray()
            list.forEach { m ->
                arr.put(JSONObject().apply {
                    put("title", m.title)
                    if (m.year != null && m.year > 0) put("year", m.year)
                    if (m.language.isNotBlank()) put("language", m.language)
                    if (m.collectionId != null && m.collectionId != 0L) put("collectionId", m.collectionId)
                    if (!m.artworkUrl.isNullOrBlank()) put("artworkUrl", m.artworkUrl)
                })
            }
            personCacheFile(context, cacheKey).writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    /**
     * Resilient Wikipedia GET with fast mobile timeouts so a stalled carrier/IPv6 socket
     * never traps Discover for 30-50 seconds.
     */
    private fun wikiHttpGetJson(url: String, errorsOut: MutableList<String>? = null): JSONObject? {
        var lastErr: String? = null
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 7000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", WIKI_UA)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                return JSONObject(body)
            }
            lastErr = "Wikipedia HTTP $code"
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            lastErr = e.javaClass.simpleName + (e.message?.take(60)?.let { ": $it" } ?: "")
        } finally {
            runCatching { conn?.disconnect() }
        }
        val errCopy = lastErr
        if (errCopy != null && errorsOut != null) {
            synchronized(errorsOut) { if (errorsOut.size < 4) errorsOut.add(errCopy) }
        }
        return null
    }

    private suspend fun <T> runBoundedAsync(
        timeoutMs: Long,
        fallback: T,
        tag: String = "",
        errorsOut: MutableList<String>? = null,
        block: () -> T
    ): T {
        val future = try {
            personNetExecutor.submit<T> {
                try {
                    block()
                } catch (t: Throwable) {
                    if (tag.isNotBlank() && errorsOut != null) {
                        synchronized(errorsOut) {
                            if (errorsOut.size < 6) errorsOut.add("$tag ${t.javaClass.simpleName}: ${t.message?.take(45).orEmpty()}")
                        }
                    }
                    fallback
                }
            }
        } catch (t: Throwable) {
            if (tag.isNotBlank() && errorsOut != null) {
                synchronized(errorsOut) {
                    if (errorsOut.size < 6) errorsOut.add("$tag submit ${t.javaClass.simpleName}")
                }
            }
            return fallback
        }
        return try {
            val result = withTimeoutOrNull(timeoutMs) {
                while (!future.isDone) {
                    kotlinx.coroutines.delay(40L)
                }
                future.get()
            }
            if (result != null) result else {
                future.cancel(true)
                if (tag.isNotBlank() && errorsOut != null) {
                    synchronized(errorsOut) {
                        if (errorsOut.size < 6) errorsOut.add("$tag timeout>${timeoutMs / 1000}s")
                    }
                }
                fallback
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            future.cancel(true)
            throw ce
        }
    }

    /**
     * COMPLETELY `Dispatchers.IO`-FREE, NON-BLOCKING, HARD-BOUNDED movie-list loader!
     * Runs its coordinator on the caller's Main coroutine (ZERO blocking on Main, polling via
     * `delay(40L)` on DefaultExecutor) while all HTTP work runs on dedicated daemon threads in
     * `personNetExecutor`. Even if all 64 threads of `Dispatchers.IO` are completely deadlocked,
     * this ALWAYS finishes within <= 10.5s (and delivers JioSaavn/Apple hits in ~0.2-0.5s!).
     */
    suspend fun fetchPersonMoviesInstant(
        personName: String,
        isActor: Boolean,
        wikipediaTitle: String? = null,
        geminiApiKey: String = "",
        selectedGeminiModel: String = SmartMetadataScanner.MODEL_AUTO,
        context: Context? = null,
        forceRefresh: Boolean = false,
        onPartial: (List<PersonMovie>) -> Unit = {},
        onStage: (String) -> Unit = {}
    ): List<PersonMovie> {
        val totalStart = System.currentTimeMillis()
        lastPersonLoadError = null
        val cacheKey = "${if (isActor) "a3" else "d3"}|${personName.lowercase().trim()}"
        onStage("cache check")

        // 1. RAM cache (instant <1ms)
        if (!forceRefresh) {
            personMoviesCache[cacheKey]?.takeIf { it.isNotEmpty() }?.let {
                lastPersonLoadSummary = "v2.3.7 · RAM cache (${it.size})"
                return it
            }
            // 2. Disk cache on dedicated daemon thread (max 1.5s, never touches Dispatchers.IO!)
            val diskFuture = runCatching {
                personNetExecutor.submit<List<PersonMovie>?> {
                    loadPersonMoviesDiskCache(context, cacheKey)
                }
            }.getOrNull()
            if (diskFuture != null) {
                val diskDeadline = System.currentTimeMillis() + 1_500L
                while (!diskFuture.isDone && System.currentTimeMillis() < diskDeadline) {
                    kotlinx.coroutines.delay(25L)
                }
                if (diskFuture.isDone) {
                    val disk = runCatching { diskFuture.get() }.getOrNull()
                    if (!disk.isNullOrEmpty()) {
                        personMoviesCache[cacheKey] = disk
                        lastPersonLoadSummary = "v2.3.7 · Disk cache (${disk.size})"
                        return disk
                    }
                } else {
                    diskFuture.cancel(true)
                }
            }
        }

        val lowerPerson = personName.lowercase().trim()
        val errors = java.util.Collections.synchronizedList(mutableListOf<String>())

        val extraDirectorAliases = when {
            !isActor && (lowerPerson == "s. thaman" || lowerPerson == "s thaman") -> listOf("Thaman S discography", "Thaman S")
            !isActor && lowerPerson.contains("gv prakash") -> listOf("G. V. Prakash Kumar discography", "G. V. Prakash Kumar")
            else -> emptyList()
        }

        val candidates = if (isActor) {
            listOfNotNull(
                "$personName filmography",
                wikipediaTitle?.let { "$it filmography" },
                wikipediaTitle,
                personName
            ).distinct()
        } else {
            (extraDirectorAliases + listOfNotNull(
                "$personName discography",
                wikipediaTitle?.let { "$it discography" },
                wikipediaTitle,
                personName
            )).distinct()
        }

        val isIlaiyaraaja = !isActor && (lowerPerson.contains("ilaiyaraaja") || lowerPerson.contains("ilayaraja"))
        val extraSubPages = if (isIlaiyaraaja) {
            listOf(
                "List of films scored by Ilaiyaraaja in the 1970s",
                "List of films scored by Ilaiyaraaja in the 1980s",
                "List of films scored by Ilaiyaraaja in the 1990s",
                "List of films scored by Ilaiyaraaja in the 2000s",
                "List of films scored by Ilaiyaraaja in the 2010s",
                "List of films scored by Ilaiyaraaja in the 2020s"
            )
        } else emptyList()

        // Strict 1-canonical-entry-per-movie deduplication (never duplicate "Nanban" twice!)
        fun dedupClean(raw: List<PersonMovie>): List<PersonMovie> = raw
            .filter { !isUnwantedPlaylistOrJunk(it.title) }
            .groupBy { NON_ALNUM_REGEX.replace(it.title.lowercase(), "") }
            .filterKeys { it.length >= 2 }
            .values
            .map { grp ->
                grp.sortedWith(
                    compareByDescending<PersonMovie> { it.collectionId != null && it.collectionId > 0L }
                        .thenByDescending { it.year != null && it.year in 1940..2028 }
                        .thenByDescending { !it.artworkUrl.isNullOrBlank() }
                        .thenByDescending { it.language.isNotBlank() }
                ).first()
            }

        val mergeLock = Any()
        val wikiCollected = linkedMapOf<String, PersonMovie>()
        val fallbackCollected = linkedMapOf<String, PersonMovie>()
        val officialOstKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

        // Massify 0ms instant curated filmography! Tapping Vijay, Ajith, Trisha, Nayanthara, etc.
        // renders their movie list IMMEDIATELY in 0ms while live APIs enrich it in the background.
        val instantCurated = if (isActor) MassifyCatalogIndex.findCuratedMoviesForPerson(personName) else emptyList()
        if (instantCurated.isNotEmpty()) {
            instantCurated.forEach { m ->
                val k = "${NON_ALNUM_REGEX.replace(m.title.lowercase(), "")}|${m.year ?: 0}"
                wikiCollected[k] = m
            }
            onPartial(instantCurated)
            onStage("Curated (${instantCurated.size}) · enriching live…")
        }

        fun mergeList(target: LinkedHashMap<String, PersonMovie>, incoming: List<PersonMovie>) {
            synchronized(mergeLock) {
                for (m in incoming) {
                    val k = "${NON_ALNUM_REGEX.replace(m.title.lowercase(), "")}|${m.year ?: 0}"
                    if (k.length < 3) continue
                    val prev = target[k]
                    if (prev == null) {
                        target[k] = m
                    } else {
                        target[k] = prev.copy(
                            year = prev.year ?: m.year,
                            language = prev.language.ifBlank { m.language },
                            collectionId = prev.collectionId ?: m.collectionId,
                            artworkUrl = prev.artworkUrl ?: m.artworkUrl
                        )
                    }
                }
            }
        }

        fun buildCombinedSnapshot(): List<PersonMovie> = synchronized(mergeLock) {
            if (wikiCollected.isNotEmpty()) {
                val byTitle = linkedMapOf<String, PersonMovie>()
                for (m in wikiCollected.values) {
                    val tk = NON_ALNUM_REGEX.replace(m.title.lowercase(), "")
                    if (tk.length >= 2) byTitle[tk] = m
                }
                for (fm in fallbackCollected.values) {
                    val tk = NON_ALNUM_REGEX.replace(fm.title.lowercase(), "")
                    if (tk.length < 2) continue
                    val prev = byTitle[tk]
                    if (prev != null) {
                        val langOk = prev.language.isBlank() || fm.language.isBlank() || prev.language.equals(fm.language, ignoreCase = true)
                        val yearOk = prev.year == null || fm.year == null || fm.year >= prev.year - 1
                        if (langOk && yearOk) {
                            byTitle[tk] = prev.copy(
                                year = prev.year ?: fm.year,
                                language = prev.language.ifBlank { fm.language },
                                collectionId = prev.collectionId ?: fm.collectionId,
                                artworkUrl = prev.artworkUrl ?: fm.artworkUrl
                            )
                        }
                    } else if (!isActor) {
                        // For directors/artists with a rich Wikipedia filmography (>=40),
                        // only append verified "Original Motion Picture Soundtrack" releases (never radio playlists!).
                        if (wikiCollected.size < 40 || tk in officialOstKeys) {
                            byTitle[tk] = fm
                        }
                    }
                }
                dedupClean(byTitle.values.toList())
            } else {
                dedupClean(fallbackCollected.values.toList())
            }
        }

        // Submit ONLY Wikipedia + Apple Music (iTunes) tasks — ZERO JioSaavn!
        // Every Apple Music track includes a free 30s AAC previewUrl demo audio, and filtering removes junk playlists!
        val appleErrs = java.util.Collections.synchronizedList(mutableListOf<String>())
        val wikiErrs = java.util.Collections.synchronizedList(mutableListOf<String>())

        val appleFuture = runCatching {
            personNetExecutor.submit<List<PersonMovie>> {
                try {
                    if (!isActor) {
                        fetchArtistAllAlbumsSync(personName, appleErrs, officialOstKeysOut = officialOstKeys)
                            .filterNot { isUnwantedPlaylistOrJunk(it.title) || isArtistBrandedPlaylist(it.title, personName) }
                    } else {
                        queryItunesAlbums(personName, limit = 25, country = "IN", errorsOut = appleErrs)
                            .filterNot { isUnwantedPlaylistOrJunk(it.name, it.artist) }
                            .map { a ->
                                PersonMovie(
                                    title = SmartMetadataScanner.cleanMovieName(a.name).ifBlank { a.name },
                                    year = a.year,
                                    language = detectLangFromText("${a.genre} ${a.name}"),
                                    collectionId = a.collectionId.takeIf { it > 0L },
                                    artworkUrl = a.artworkUrl
                                )
                            }
                    }
                } catch (t: Throwable) {
                    appleErrs.add("Apple ${t.javaClass.simpleName}: ${t.message?.take(40).orEmpty()}")
                    emptyList()
                }
            }
        }.getOrNull()

        val fastPages = (candidates.take(2) + personName + extraSubPages).distinct()
        val wikiFutures = fastPages.mapNotNull { pg ->
            runCatching {
                personNetExecutor.submit<List<PersonMovie>> {
                    try {
                        parseWikipediaMoviesPage(pg, isActor, wikiErrs)
                    } catch (t: Throwable) {
                        wikiErrs.add("Wiki ${t.javaClass.simpleName}: ${t.message?.take(40).orEmpty()}")
                        emptyList()
                    }
                }
            }.getOrNull()
        }.toMutableList()

        var appleDone = appleFuture == null
        var wikiSearchStarted = false
        var appleStatus = "…"
        var wikiStatus = "…"
        var wikiCount = 0
        var partialEmitted = false

        val hardDeadline = totalStart + 10_500L
        val wikiFastDeadline = totalStart + 8_500L
        onStage("A=… · W=…")

        while (System.currentTimeMillis() < hardDeadline) {
            var changed = false

            if (!appleDone && appleFuture != null && appleFuture.isDone) {
                appleDone = true
                val list = runCatching { appleFuture.get() }.getOrDefault(emptyList())
                val dt = System.currentTimeMillis() - totalStart
                appleStatus = if (list.isNotEmpty()) "${list.size}(${dt}ms)" else (appleErrs.firstOrNull() ?: "0(${dt}ms)")
                errors.addAll(appleErrs)
                if (list.isNotEmpty()) {
                    mergeList(fallbackCollected, list)
                    changed = true
                }
            }

            if (wikiFutures.isNotEmpty()) {
                val iter = wikiFutures.iterator()
                while (iter.hasNext()) {
                    val f = iter.next()
                    if (f.isDone) {
                        iter.remove()
                        val list = runCatching { f.get() }.getOrDefault(emptyList())
                        if (list.isNotEmpty()) {
                            mergeList(wikiCollected, list)
                            wikiCount = synchronized(mergeLock) { wikiCollected.size }
                            changed = true
                        }
                    }
                }
                if (wikiFutures.isEmpty()) {
                    val dt = System.currentTimeMillis() - totalStart
                    wikiStatus = if (wikiCount > 0) "$wikiCount(${dt}ms)" else (wikiErrs.firstOrNull() ?: "0(${dt}ms)")
                } else if (System.currentTimeMillis() >= wikiFastDeadline) {
                    wikiFutures.forEach { it.cancel(true) }
                    wikiFutures.clear()
                    wikiStatus = if (wikiCount > 0) "$wikiCount(partial)" else "timeout>8.5s"
                }
            }

            // If primary Wiki pages finished with < 4 items and we still have >= 2.5s left, fire ONE search fallback
            if (wikiFutures.isEmpty() && !wikiSearchStarted && wikiCount < 4 && (hardDeadline - System.currentTimeMillis()) >= 2_500L) {
                wikiSearchStarted = true
                val searchFut = runCatching {
                    personNetExecutor.submit<List<PersonMovie>> {
                        try {
                            val sq = if (isActor) "$personName filmography" else "$personName discography"
                            val sj = wikiHttpGetJson(
                                "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${enc(sq)}&srlimit=3&format=json",
                                wikiErrs
                            )
                            val arr = sj?.optJSONObject("query")?.optJSONArray("search") ?: return@submit emptyList()
                            val hitTitles = buildList {
                                for (i in 0 until arr.length()) {
                                    val t = arr.optJSONObject(i)?.optString("title")?.trim().orEmpty()
                                    if (t.isNotBlank() && t !in fastPages) add(t)
                                }
                            }
                            (candidates.drop(2) + hitTitles).distinct().take(2)
                                .flatMap { pg -> parseWikipediaMoviesPage(pg, isActor, wikiErrs) }
                        } catch (t: Throwable) {
                            wikiErrs.add("WikiSearch ${t.javaClass.simpleName}")
                            emptyList()
                        }
                    }
                }.getOrNull()
                if (searchFut != null) {
                    wikiFutures.add(searchFut)
                    wikiStatus = "search…"
                }
            }

            if (changed) {
                val snap = buildCombinedSnapshot()
                if (snap.isNotEmpty()) {
                    partialEmitted = true
                    onPartial(snap)
                }
            }
            onStage("A=$appleStatus · W=$wikiStatus")

            if (appleDone && wikiFutures.isEmpty()) break
            kotlinx.coroutines.delay(50L)
        }

        // Hard-cap cleanup: NEVER wait past 10.5s!
        if (!appleDone) {
            appleFuture?.cancel(true)
            appleStatus = "timeout"
        }
        if (wikiFutures.isNotEmpty()) {
            wikiFutures.forEach { it.cancel(true) }
            wikiFutures.clear()
            if (wikiCount == 0) wikiStatus = "timeout"
        }
        errors.addAll(wikiErrs)

        lastPersonLoadSummary = "v2.3.7 · A=$appleStatus · W=$wikiStatus"
        var cleaned = buildCombinedSnapshot()

        // Optional silent Gemini fallback ONLY if all web sources returned < 4 items
        if (cleaned.size < 4 && geminiApiKey.isNotBlank()) {
            val aiFut = runCatching {
                personNetExecutor.submit<List<PersonMovie>> {
                    silentAiPersonMovies(personName, isActor, geminiApiKey, selectedGeminiModel)
                }
            }.getOrNull()
            if (aiFut != null) {
                val aiDeadline = System.currentTimeMillis() + 5_000L
                while (!aiFut.isDone && System.currentTimeMillis() < aiDeadline) {
                    kotlinx.coroutines.delay(50L)
                }
                if (aiFut.isDone) {
                    val aiMovies = runCatching { aiFut.get() }.getOrDefault(emptyList())
                    if (aiMovies.isNotEmpty()) {
                        mergeList(wikiCollected, aiMovies)
                        cleaned = buildCombinedSnapshot()
                    }
                } else {
                    aiFut.cancel(true)
                }
            }
        }

        if (cleaned.isNotEmpty()) {
            personMoviesCache[cacheKey] = cleaned
            if (cleaned.size >= 4) {
                personNetExecutor.execute { savePersonMoviesDiskCache(context, cacheKey, cleaned) }
            }
            if (!partialEmitted) onPartial(cleaned)
        } else {
            lastPersonLoadError = lastPersonLoadSummary
        }
        return cleaned
    }

    /**
     * JioSaavn is intentionally NOT used for person movie/album pagination so only
     * canonical Wikipedia + Apple Music albums (with free playable 30s demos) appear!
     */
    suspend fun fetchMorePersonMoviesPage(
        personName: String,
        isActor: Boolean,
        startSaavnPage: Int,
        existingMovies: List<PersonMovie>,
        context: Context? = null
    ): PagedPersonMoviesResult = PagedPersonMoviesResult(
        appended = emptyList(),
        nextPage = startSaavnPage,
        hasMoreRemote = false
    )

    /**
     * Infinite active-scroll song loader for Discover Search (`Dispatchers.IO`-FREE).
     */
    suspend fun fetchMoreSearchTracksPage(
        rawQuery: String,
        languageFilter: String,
        startSaavnPage: Int,
        existingTracks: List<GlobalTrack>
    ): PagedSearchTracksResult {
        val q = rawQuery.trim()
        if (q.isBlank()) return PagedSearchTracksResult(emptyList(), startSaavnPage, false)
        val seenKeys = existingTracks.mapTo(mutableSetOf()) { dedupSongKey(it) }
        val page = startSaavnPage.coerceAtLeast(2)
        val pageResult = runOnPool(
            executor = personNetExecutor,
            timeoutMs = 7_500L,
            fallback = SaavnSongPage(emptyList(), 0, hasMore = false)
        ) {
            queryJioSaavnSongsPaged(q, page = page, pageSize = 20)
        }
        val filtered = filterByLanguage(pageResult.tracks, languageFilter)
        val appended = filtered.filter { t -> seenKeys.add(dedupSongKey(t)) }
        return PagedSearchTracksResult(
            appended = appended,
            nextPage = page + 1,
            hasMoreRemote = pageResult.hasMore
        )
    }

    private fun silentAiResolveQuery(
        query: String,
        apiKey: String,
        selectedModel: String,
        preferredLanguage: String = "All",
        locationHint: String = ""
    ): String? {
        val preferred = selectedModel.takeIf { it.isNotBlank() && it != SmartMetadataScanner.MODEL_AUTO }
        val modelsToTry = buildList {
            if (preferred != null) add(preferred)
            SmartMetadataScanner.FREE_GEMINI_MODELS.forEach { m -> if (m != preferred) add(m) }
        }.take(3)
        val contextLine = buildString {
            if (locationHint.isNotBlank()) append("User location: $locationHint. ")
            if (preferredLanguage.isNotBlank() && !preferredLanguage.equals("All", true)) {
                append("Preferred music language: $preferredLanguage. ")
            }
        }
        val prompt = """${contextLine}Check this music search query (movie, song, actor, actress, singer, or composer) for ANY spelling mistake or typo (including Indian/Tamil/Telugu/Hindi transliterations like "mikle madana kamarajan" -> "Michael Madana Kamarajan").
If it has a spelling mistake, reply with ONLY the exact official corrected name (zero quotes, zero extra words).
If it is already spelled accurately, reply ONLY: NONE
Query: $query"""
        val payload = JSONObject().apply {
            put("contents", org.json.JSONArray().put(JSONObject().apply {
                put("parts", org.json.JSONArray().put(JSONObject().put("text", prompt)))
            }))
        }.toString()

        for (model in modelsToTry) {
            val res = runCatching {
                val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${enc(apiKey.trim())}").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; doOutput = true; connectTimeout = 5000; readTimeout = 9000
                    setRequestProperty("Content-Type", "application/json")
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    return@runCatching if (code in listOf(404, 429, 500, 503)) "RETRY" else null
                }
                val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()
                val raw = JSONObject(resp).optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                    ?.optString("text", "")?.trim()?.lineSequence()?.firstOrNull()
                    ?.trim('"', '\'', '`', ' ', '.')
                    .orEmpty()
                if (raw.isBlank() || raw.equals("NONE", ignoreCase = true)) null
                else raw.takeIf { it.length in 2..70 }
            }.getOrNull()
            if (res == "RETRY") continue
            return res
        }
        return null
    }

    private fun silentAiPersonMovies(
        personName: String,
        isActor: Boolean,
        apiKey: String,
        selectedModel: String
    ): List<PersonMovie> {
        val model = if (selectedModel.isNotBlank() && selectedModel != SmartMetadataScanner.MODEL_AUTO) {
            selectedModel
        } else SmartMetadataScanner.FREE_GEMINI_MODELS.first()
        val role = if (isActor) "actor/actress" else "music composer/artist"
        return runCatching {
            val prompt = "List up to 50 real notable movies or albums of $role \"$personName\". Return ONLY a raw JSON array: [{\"title\":\"Name\",\"year\":2020,\"language\":\"Tamil\"}] with no markdown."
            val payload = JSONObject().apply {
                put("contents", org.json.JSONArray().put(JSONObject().apply {
                    put("parts", org.json.JSONArray().put(JSONObject().put("text", prompt)))
                }))
            }.toString()
            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${enc(apiKey.trim())}").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 6000; readTimeout = 15_000
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            if (conn.responseCode !in 200..299) {
                conn.disconnect(); return@runCatching emptyList()
            }
            val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val text = JSONObject(resp).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                ?.optString("text", "").orEmpty()
            val s = text.indexOf('[')
            val e = text.lastIndexOf(']')
            if (s < 0 || e <= s) return@runCatching emptyList()
            val arr = org.json.JSONArray(text.substring(s, e + 1))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val t = o.optString("title", "").trim()
                    if (t.isBlank()) continue
                    add(PersonMovie(t, o.optInt("year", 0).takeIf { it in 1940..2030 }, o.optString("language", "").trim()))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun filterAndSortMovies(
        movies: List<PersonMovie>,
        language: String,
        sortOrder: MovieSortOrder,
        miniFilter: String = ""
    ): List<PersonMovie> {
        val mf = miniFilter.trim().lowercase()
        val mfCompact = NON_ALNUM_REGEX.replace(mf, "")
        val filtered = movies.filter { m ->
            val langOk = language == "All" || m.language.equals(language, ignoreCase = true)
            val initials = m.title.split(Regex("""\s+""")).mapNotNull { it.firstOrNull()?.lowercaseChar() }.joinToString("")
            val textOk = mf.isBlank() ||
                m.title.lowercase().contains(mf) ||
                (m.year?.toString()?.contains(mf) == true) ||
                (mfCompact.length >= 3 && initials.contains(mfCompact))
            langOk && textOk
        }
        return when (sortOrder) {
            MovieSortOrder.NEWEST -> filtered.sortedWith(compareByDescending<PersonMovie> { it.year ?: 0 }.thenBy { it.title.lowercase() })
            MovieSortOrder.OLDEST -> filtered.sortedWith(compareBy<PersonMovie> { it.year ?: 9999 }.thenBy { it.title.lowercase() })
            MovieSortOrder.A_TO_Z -> filtered.sortedBy { it.title.lowercase() }
            MovieSortOrder.Z_TO_A -> filtered.sortedByDescending { it.title.lowercase() }
        }
    }

    /**
     * Strict album-title matcher: strips soundtrack suffixes ONLY, NEVER letting a short movie
     * like "Om" collide with "Om The Machine" (or vice versa!).
     */
    private fun normalizeAlbumTitleForStrictMatch(raw: String): String =
        raw.lowercase()
            .replace(Regex("""\((?:original\s+(?:motion|motional|music)\s+picture\s+soundtrack|ost|(?:motion|motional|music)\s+picture\s+soundtrack|film\s+soundtrack|soundtrack|tamil|telugu|hindi|malayalam|kannada|english|ep|single|from\s+"[^"]+")\)"""), "")
            .replace(Regex("""[-–]\s*(?:tamil|telugu|hindi|malayalam|kannada|english|ep|single|ost)\b"""), "")
            .replace(Regex("""\b(?:original\s+(?:motion|motional|music)\s+picture(?:\s+soundtrack)?|(?:motion|motional|music)\s+picture(?:\s+soundtrack)?|film\s+soundtrack|soundtrack|background\s+score|ost|bgm|ep|single)\b"""), "")
            .replace(Regex("""[^a-z0-9]"""), "")
            .trim()

    private fun albumArtistMatchesDirector(artist: String, directorHint: String?): Boolean {
        if (directorHint.isNullOrBlank()) return true
        val dirTokens = directorHint.lowercase().replace(Regex("""[^a-z0-9\s]"""), " ").split(" ").filter { it.length >= 3 }
        val artLow = artist.lowercase().replace(Regex("""[^a-z0-9\s]"""), " ")
        if (dirTokens.isEmpty()) return true
        val compactArt = artLow.replace(" ", "")
        val compactDir = dirTokens.joinToString("")
        if (compactArt.contains(compactDir)) return true
        return dirTokens.size >= 2 && dirTokens.all { artLow.contains(it) }
    }

    /**
     * Fetches a SINGLE movie's full soundtrack & cover art with a 3-stage pipeline:
     *  1. Apple Music (iTunes) album match (handles typos like "Original Music Picture Soundtrack" on Jilla!)
     *  2. JioSaavn album + song search fallback
     *  3. Wikipedia soundtrack tracklist parser -> fetches each song from Apple Music / JioSaavn!
     */
    /**
     * Instant cached Apple Music (iTunes-only) movie soundtrack resolver (`Dispatchers.IO`-FREE!):
     *  - Cached in RAM so re-opening any album is 0ms.
     *  - Strict exact title matching so "Nanban" NEVER turns into "Nanban Oruvan Vantha Piragu".
     *  - Zero JioSaavn tracks so every returned song has a real playable free 30s AAC demo preview!
     */
    suspend fun fetchMovieSoundtrack(
        movie: PersonMovie,
        personHint: String? = null,
        geminiApiKey: String = "",
        selectedGeminiModel: String = SmartMetadataScanner.MODEL_AUTO
    ): Pair<GlobalAlbum?, List<GlobalTrack>> {
        val normMovie = normalizeAlbumTitleForStrictMatch(movie.title)
        val cacheKey = "$normMovie|${movie.year ?: 0}|${movie.language.lowercase()}|${personHint.orEmpty().lowercase()}"
        soundtrackCache[cacheKey]?.takeIf { it.second.isNotEmpty() }?.let { return it }

        // If we already have a verified Apple Music collectionId (> 0), fetch tracks immediately in 1 HTTP call!
        if (movie.collectionId != null && movie.collectionId > 0L) {
            val directTracks = fetchAlbumTracks(movie.collectionId, personHint)
                .filterNot { MassifyCatalogIndex.isLikelyCoverOrKaraoke(it.title, it.album, it.artist) }
            if (directTracks.isNotEmpty()) {
                val res = GlobalAlbum(
                    collectionId = movie.collectionId,
                    name = movie.title,
                    artist = personHint?.takeIf { it.isNotBlank() } ?: directTracks.first().artist,
                    year = movie.year ?: directTracks.first().year,
                    genre = movie.language.ifBlank { directTracks.first().genre },
                    trackCount = directTracks.size,
                    artworkUrl = movie.artworkUrl ?: directTracks.first().artworkUrl
                ) to directTracks
                soundtrackCache[cacheKey] = res
                return res
            }
        }

        val res = runOnPool<Pair<GlobalAlbum?, List<GlobalTrack>>>(
            executor = personNetExecutor,
            timeoutMs = 9_000L,
            fallback = null to emptyList()
        ) {
            // Fire Wikipedia movie metadata (composer + tracklist) AND language-aware iTunes queries in parallel!
            val wikiFut = runCatching {
                personNetExecutor.submit<WikiMovieMeta> { fetchWikipediaMovieMeta(movie) }
            }.getOrNull()
            val langQuery = if (movie.language.isNotBlank()) "${movie.title} ${movie.language}" else null
            val hintQuery = if (!personHint.isNullOrBlank()) "${movie.title} $personHint" else "${movie.title} soundtrack"

            val langFut = langQuery?.let { q ->
                runCatching { personNetExecutor.submit<List<GlobalAlbum>> { queryItunesAlbums(q, limit = 10, country = "IN") } }.getOrNull()
            }
            val hintFut = runCatching {
                personNetExecutor.submit<List<GlobalAlbum>> { queryItunesAlbums(hintQuery, limit = 10, country = "IN") }
            }.getOrNull()
            val plainFut = runCatching {
                personNetExecutor.submit<List<GlobalAlbum>> { queryItunesAlbums(movie.title, limit = 10, country = "IN") }
            }.getOrNull()

            val allHitsMap = linkedMapOf<Long, GlobalAlbum>()
            fun absorb(list: List<GlobalAlbum>) {
                list.forEach { if (it.collectionId > 0L) allHitsMap.putIfAbsent(it.collectionId, it) }
            }
            langFut?.let { absorb(runCatching { it.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList())) }
            hintFut?.let { absorb(runCatching { it.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList())) }
            plainFut?.let { absorb(runCatching { it.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList())) }
            val wikiMeta = wikiFut?.let { runCatching { it.get(3500, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrNull() }
                ?: WikiMovieMeta(null, emptyList(), null)

            // Fast official path: if Wikipedia's Soundtrack section links directly to the official Apple Music album ID
            // (e.g. Minsara Kanna -> 1577942825), fetch that verified album immediately!
            val composer = wikiMeta.composer?.takeIf { it.length >= 3 }
            val wikiAppleId = wikiMeta.appleAlbumId
            if (wikiAppleId != null && wikiAppleId > 0L) {
                val directTracks = fetchAlbumTracksSync(wikiAppleId, composer ?: personHint)
                    .filterNot { MassifyCatalogIndex.isLikelyCoverOrKaraoke(it.title, it.album, it.artist) }
                if (directTracks.isNotEmpty()) {
                    val first = directTracks.first()
                    if (strictMovieTitleMatches(first.album, normMovie)) {
                        return@runOnPool GlobalAlbum(
                            collectionId = wikiAppleId,
                            name = movie.title,
                            artist = composer ?: personHint ?: first.artist,
                            year = movie.year ?: first.year,
                            genre = movie.language.ifBlank { first.genre },
                            trackCount = directTracks.size,
                            artworkUrl = first.artworkUrl ?: movie.artworkUrl
                        ) to directTracks
                    }
                }
            }

            // If Wikipedia gave us the real Music Director (e.g. "Ramana Gogula" for Badri, "Ilaiyaraaja" for Friends,
            // "Deva" for Minsara Kanna, "Yuvan Shankar Raja" for The Greatest of All Time), query iTunes with composer + language too!
            if (composer != null && !personHint.orEmpty().contains(composer, ignoreCase = true)) {
                val cq = listOf(movie.title, composer, movie.language).filter { it.isNotBlank() }.joinToString(" ")
                absorb(queryItunesAlbums(cq, limit = 10, country = "IN"))
            }

            fun scoreAlbum(a: GlobalAlbum): Int {
                var sc = 0
                val lowName = a.name.lowercase()
                val na = normalizeAlbumTitleForStrictMatch(a.name)
                if (na == normMovie) sc += 18 else if (southIndianPhoneticKey(a.name) == southIndianPhoneticKey(movie.title)) sc += 14
                if (!lowName.contains("single") && a.trackCount >= 3) sc += 12
                if (lowName.contains("background score") || lowName.contains("bgm") || Regex("""\bost\b""").containsMatchIn(lowName)) sc -= 12
                if (composer != null && albumArtistMatchesDirector(a.artist, composer)) sc += 25
                else if (albumArtistMatchesDirector(a.artist, personHint)) sc += 8

                val albLang = detectCanonicalLang("${a.genre} ${a.name}")
                if (movie.language.isNotBlank() && albLang.isNotBlank()) {
                    if (albLang.equals(movie.language, ignoreCase = true)) sc += 35
                    else sc -= 80
                }
                if (movie.year != null && a.year != null) {
                    val diff = a.year - movie.year
                    sc += when {
                        kotlin.math.abs(diff) <= 2 -> 12
                        diff > 2 -> 0 // Digital re-releases on Apple Music often have later releaseDate (e.g. Tamil Friends 2001 -> 2013!)
                        else -> -25   // Released >2 years BEFORE the movie existed!
                    }
                }
                return sc
            }

            val candidates = allHitsMap.values.filter { a ->
                if (MassifyCatalogIndex.isLikelyCoverOrKaraoke(a.name, "", a.artist)) return@filter false
                strictMovieTitleMatches(a.name, normMovie)
            }
            val nonConflicting = if (movie.language.isNotBlank()) {
                candidates.filter { a ->
                    val albLang = detectCanonicalLang("${a.genre} ${a.name}")
                    albLang.isBlank() || albLang.equals(movie.language, ignoreCase = true)
                }.ifEmpty { candidates }
            } else candidates

            val ranked = nonConflicting.sortedByDescending { scoreAlbum(it) }
            if (ranked.isNotEmpty()) {
                val wikiTrackKeys = wikiMeta.trackTitles
                    .map { southIndianPhoneticKey(SmartMetadataScanner.cleanSongTitleOnly(it)) }
                    .filter { it.length >= 4 }

                // If we have Wikipedia tracklist titles AND multiple plausible candidates (e.g. Tamil vs Malayalam Friends!),
                // inspect the top 3 albums in parallel and choose the one whose songs ACTUALLY match Wikipedia!
                val topToCheck = if (wikiTrackKeys.isNotEmpty()) ranked.take(3) else ranked.take(1)
                val checkedPairs = if (topToCheck.size == 1) {
                    val a = topToCheck.first()
                    val t = fetchAlbumTracksSync(a.collectionId, composer ?: personHint)
                        .filterNot { MassifyCatalogIndex.isLikelyCoverOrKaraoke(it.title, it.album, it.artist) }
                    listOf(a to t)
                } else {
                    val futs = topToCheck.mapNotNull { a ->
                        runCatching {
                            personNetExecutor.submit<Pair<GlobalAlbum, List<GlobalTrack>>> {
                                val t = fetchAlbumTracksSync(a.collectionId, composer ?: personHint)
                                    .filterNot { MassifyCatalogIndex.isLikelyCoverOrKaraoke(it.title, it.album, it.artist) }
                                a to t
                            }
                        }.getOrNull()
                    }
                    futs.mapNotNull { runCatching { it.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() }
                }

                val best = if (checkedPairs.size >= 2 && geminiApiKey.isNotBlank()) {
                    val scored = checkedPairs.filter { it.second.isNotEmpty() }.map { pair ->
                        val (alb, tracks) = pair
                        val overlap = if (wikiTrackKeys.isEmpty()) 0 else tracks.count { tr ->
                            val tk = southIndianPhoneticKey(SmartMetadataScanner.cleanSongTitleOnly(tr.title))
                            tk.length >= 4 && wikiTrackKeys.any { wk ->
                                tk == wk || tk.startsWith(wk) || wk.startsWith(tk) ||
                                    (wk.length >= 6 && tk.length >= 6 && smallEditDistance(tk.take(wk.length), wk, 2))
                            }
                        }
                        val albLang = detectCanonicalLang("${alb.genre} ${alb.name}")
                        val nonSongPenalty = if (tracks.all { it.title.contains("score", true) || it.title.contains("theme", true) }) -15 else 0
                        Triple(pair, overlap, scoreAlbum(alb) + (overlap * 30) + nonSongPenalty + (if (albLang.equals(movie.language, true)) 10 else 0))
                    }.sortedByDescending { it.third }
                    val top = scored.firstOrNull()
                    if (top != null && top.second < 2 && scored.size >= 2) {
                        val aiPick = silentAiPickBestAlbumId(
                            movie = movie,
                            personHint = composer ?: personHint,
                            candidates = scored.map { it.first.first },
                            apiKey = geminiApiKey,
                            selectedModel = selectedGeminiModel
                        )
                        scored.firstOrNull { it.first.first.collectionId == aiPick }?.first ?: top.first
                    } else top?.first
                } else {
                    checkedPairs.filter { it.second.isNotEmpty() }.maxByOrNull { (alb, tracks) ->
                        val overlap = if (wikiTrackKeys.isEmpty()) 0 else tracks.count { tr ->
                            val tk = southIndianPhoneticKey(SmartMetadataScanner.cleanSongTitleOnly(tr.title))
                            tk.length >= 4 && wikiTrackKeys.any { wk ->
                                tk == wk || tk.startsWith(wk) || wk.startsWith(tk) ||
                                    (wk.length >= 6 && tk.length >= 6 && smallEditDistance(tk.take(wk.length), wk, 2))
                            }
                        }
                        val albLang = detectCanonicalLang("${alb.genre} ${alb.name}")
                        val nonSongPenalty = if (tracks.all { it.title.contains("score", true) || it.title.contains("theme", true) }) -15 else 0
                        scoreAlbum(alb) + (overlap * 30) + nonSongPenalty + (if (albLang.equals(movie.language, true)) 10 else 0)
                    }
                }
                if (best != null) {
                    val (chosen, tracks) = best
                    return@runOnPool chosen.copy(trackCount = tracks.size) to tracks
                }
            }

            // Fallback: Wikipedia soundtrack tracklist -> search each song on Apple Music ONLY (playable demos!)
            // STRICTLY verify the song actually belongs to THIS movie (never leak Padayappa's "Minsara Kanna" into Vijay's movie!)
            val wikiTitles = wikiMeta.trackTitles
            if (wikiTitles.isNotEmpty()) {
                val foundFromWiki = wikiTitles.take(10).mapNotNull { sTitle ->
                    val qTerm = listOfNotNull(sTitle, movie.title, composer).joinToString(" ")
                    val itHits = queryItunesSongs(qTerm, limit = 5, country = "IN", directorHint = composer ?: personHint)
                    itHits.firstOrNull { tr ->
                        if (MassifyCatalogIndex.isLikelyCoverOrKaraoke(tr.title, tr.album, tr.artist)) return@firstOrNull false
                        val albumMatchesMovie = strictMovieTitleMatches(tr.album, normMovie)
                        val titleMatchesSong = southIndianPhoneticKey(tr.title).contains(southIndianPhoneticKey(sTitle).take(6))
                        val composerMatches = composer != null && albumArtistMatchesDirector(tr.artist, composer)
                        val isCompilation = Regex("""\b(?:best\s+of|hits|collection|special|melod|love|90'?s|80'?s|evergreen|vol)\b""", RegexOption.IGNORE_CASE).containsMatchIn(tr.album)
                        albumMatchesMovie || (titleMatchesSong && composerMatches && isCompilation)
                    }
                }.distinctBy { dedupSongKey(it) }
                if (foundFromWiki.isNotEmpty()) {
                    val first = foundFromWiki.first()
                    return@runOnPool GlobalAlbum(
                        collectionId = first.collectionId,
                        name = movie.title,
                        artist = composer ?: personHint ?: first.artist,
                        year = movie.year ?: first.year,
                        genre = movie.language.ifBlank { first.genre },
                        trackCount = foundFromWiki.size,
                        artworkUrl = movie.artworkUrl ?: first.artworkUrl
                    ) to foundFromWiki
                }
            }
            null to emptyList()
        }
        if (res.second.isNotEmpty()) soundtrackCache[cacheKey] = res
        return res
    }

    private suspend fun fetchMovieSoundtrackLegacyUnused(movie: PersonMovie, personHint: String? = null): Pair<GlobalAlbum?, List<GlobalTrack>> = withContext(Dispatchers.IO) {
        val normMovie = normalizeAlbumTitleForStrictMatch(movie.title)
        val itunesPrimaryQ = if (!personHint.isNullOrBlank()) "${movie.title} $personHint" else "${movie.title} soundtrack"
        val saavnPrimaryQ = if (movie.year != null) "${movie.title} ${movie.year}" else movie.title

        // Fire iTunes AND JioSaavn SIMULTANEOUSLY (typically completes in ~0.4-1.2s total!)
        val (itResult, saavnResult) = coroutineScope {
            val itJob = async(Dispatchers.IO) {
                runBoundedAsync(6_500L, null to emptyList<GlobalTrack>()) {
                    val hits = (queryItunesAlbums(itunesPrimaryQ, limit = 10, country = "IN") +
                        queryItunesAlbums(movie.title, limit = 10, country = "IN"))
                        .distinctBy { it.collectionId }
                    // NEVER pick a "- Single" when a real soundtrack exists; match strict title + year!
                    val strictMatches = hits.filter { a ->
                        if (MassifyCatalogIndex.isLikelyCoverOrKaraoke(a.name, "", a.artist)) return@filter false
                        val na = normalizeAlbumTitleForStrictMatch(a.name)
                        val titleOk = na == normMovie || (normMovie.length >= 4 && na.startsWith(normMovie))
                        val yearOk = movie.year == null || a.year == null || kotlin.math.abs(a.year - movie.year) <= 2
                        titleOk && yearOk
                    }.sortedByDescending { a ->
                        var sc = 0
                        if (normalizeAlbumTitleForStrictMatch(a.name) == normMovie) sc += 5
                        if (!a.name.contains("single", true) && a.trackCount >= 3) sc += 10
                        if (albumArtistMatchesDirector(a.artist, personHint)) sc += 6
                        if (movie.language.isNotBlank() && (a.genre.contains(movie.language, true) || a.name.contains(movie.language, true))) sc += 3
                        sc
                    }
                    val chosen = strictMatches.firstOrNull() ?: return@runBoundedAsync null to emptyList()
                    val tracks = kotlinx.coroutines.runBlocking { fetchAlbumTracks(chosen.collectionId, personHint) }
                    chosen.copy(trackCount = tracks.size) to tracks
                }
            }
            val saavnJob = async(personNetDispatcher) {
                runBoundedAsync(6_500L, null to emptyList<GlobalTrack>()) {
                    val hits = (queryJioSaavnAlbums(saavnPrimaryQ, limit = 8) +
                        queryJioSaavnAlbums(movie.title, limit = 8))
                        .distinctBy { it.collectionId }
                    val strictSaavn = hits.filter { a ->
                        val na = normalizeAlbumTitleForStrictMatch(a.name)
                        val titleOk = na == normMovie || (
                            normMovie.length >= 4 &&
                                na.startsWith(normMovie) &&
                                !na.removePrefix(normMovie).trim().matches(Regex("""^\d+.*"""))
                            )
                        val yearOk = movie.year == null || a.year == null || kotlin.math.abs(a.year - movie.year) <= 2
                        titleOk && yearOk
                    }.sortedByDescending { a ->
                        var sc = 0
                        if (normalizeAlbumTitleForStrictMatch(a.name) == normMovie) sc += 6
                        if (a.trackCount >= 3) sc += 8
                        if (movie.year != null && a.year == movie.year) sc += 5
                        if (movie.language.isNotBlank() && a.genre.contains(movie.language, true)) sc += 3
                        sc
                    }
                    val chosen = strictSaavn.firstOrNull() ?: return@runBoundedAsync null to emptyList()
                    val sTracks = fetchJioSaavnAlbumTracks(chosen.collectionId, personHint)
                    chosen.copy(trackCount = sTracks.size) to sTracks
                }
            }
            itJob.await() to saavnJob.await()
        }

        val (itAlb, itTracks) = itResult
        val (svAlb, svTracks) = saavnResult

        // Pick whichever source returned a real full soundtrack (fixes Ghilli & 96 where Apple only had a Single!)
        if (itAlb != null && itTracks.size >= 2 && (svTracks.size <= itTracks.size || !itAlb.name.contains("single", true))) {
            return@withContext itAlb to itTracks
        }
        if (svAlb != null && svTracks.isNotEmpty()) {
            return@withContext svAlb to svTracks
        }
        if (itAlb != null && itTracks.isNotEmpty()) {
            return@withContext itAlb to itTracks
        }

        // Stage 3: Wikipedia soundtrack tracklist -> search each song title in Apple Music / JioSaavn (bounded!)
        val wikiSongTitles = runBoundedAsync(6_000L, emptyList()) { fetchWikipediaSoundtrackTitles(movie) }
        if (wikiSongTitles.isNotEmpty()) {
            val foundFromWiki = coroutineScope {
                wikiSongTitles.take(10).map { sTitle ->
                    async(Dispatchers.IO) {
                        runBoundedAsync(5_000L, null) {
                            val itHits = queryItunesSongs("$sTitle ${movie.title}", limit = 4, country = "IN", directorHint = personHint)
                            itHits.firstOrNull {
                                normalizeAlbumTitleForStrictMatch(it.album).contains(normMovie) ||
                                    it.title.lowercase().contains(sTitle.lowercase().take(6))
                            } ?: queryJioSaavnSongs("$sTitle ${movie.title}", limit = 3).firstOrNull()
                        }
                    }
                }.awaitAll().filterNotNull().distinctBy { dedupSongKey(it) }
            }
            if (foundFromWiki.isNotEmpty()) {
                val first = foundFromWiki.first()
                val album = GlobalAlbum(
                    collectionId = first.collectionId,
                    name = movie.title,
                    artist = first.artist,
                    year = movie.year ?: first.year,
                    genre = movie.language.ifBlank { first.genre },
                    trackCount = foundFromWiki.size,
                    artworkUrl = first.artworkUrl
                )
                return@withContext album to foundFromWiki
            }
        }

        // Stage 4: Direct song search fallback (Apple + JioSaavn merged!)
        val qFallback = buildString {
            append(movie.title)
            if (movie.language.isNotBlank()) append(" ${movie.language}")
        }
        val appleHits = queryItunesSongs(qFallback, limit = 25, country = "IN", directorHint = personHint)
        val saavnHits = queryJioSaavnSongs(qFallback, limit = 25)
        val songHits = mergeTracksSmart(appleHits, saavnHits).filter { t ->
            val na = normalizeAlbumTitleForStrictMatch(t.album)
            val yearOk = movie.year == null || t.year == null || kotlin.math.abs(t.year - movie.year) <= 2
            (na == normMovie || (normMovie.length >= 4 && na.contains(normMovie))) && yearOk
        }.distinctBy { dedupSongKey(it) }

        val fallbackAlbum = songHits.firstOrNull()?.let { first ->
            GlobalAlbum(
                collectionId = first.collectionId,
                name = movie.title,
                artist = first.artist,
                year = movie.year ?: first.year,
                genre = movie.language.ifBlank { first.genre },
                trackCount = songHits.size,
                artworkUrl = first.artworkUrl
            )
        }
        fallbackAlbum to songHits
    }

    private fun fetchWikipediaMovieMeta(movie: PersonMovie): WikiMovieMeta {
        val cacheKey = "${southIndianPhoneticKey(movie.title)}|${movie.language.lowercase()}|${movie.year ?: 0}"
        wikiMovieMetaCache[cacheKey]?.let { return it }
        val result = runCatching {
        val candidates = listOfNotNull(
            movie.year?.let { "${movie.title} ($it film)" },
            movie.language.takeIf { it.isNotBlank() }?.let { "${movie.title} ($it film)" },
            "${movie.title} (film)",
            "${movie.title} (soundtrack)",
            movie.title
        ).distinct()

        fun queryWikiPages(pageTitles: List<String>): JSONObject? {
            if (pageTitles.isEmpty()) return null
            val url = "https://en.wikipedia.org/w/api.php?action=query&titles=${enc(pageTitles.joinToString("|"))}&redirects=1&prop=revisions&rvprop=content&rvslots=main&format=json"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000; readTimeout = 5000
                setRequestProperty("User-Agent", WIKI_UA)
            }
            if (conn.responseCode !in 200..299) { conn.disconnect(); return null }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            return JSONObject(body).optJSONObject("query")?.optJSONObject("pages")
        }

        val musicRegex = Regex("""^\|\s*music\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
        val langRegex = Regex("""^\|\s*language\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
        val filmDateYearRegex = Regex("""\{\{\s*film\s+date\s*\|(?:\s*df\s*=\s*[a-z]+\s*\|)?\s*(\d{4})""", RegexOption.IGNORE_CASE)
        val releasedYearRegex = Regex("""^\|\s*released\s*=.*?(\b(?:19|20)\d{2}\b)""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
        val refStripRegex = Regex("""<ref[^>]*>.*?</ref>|<ref[^/]*/>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val wikilinkRegex = Regex("""\[\[(?:[^|\]]+\|)?([^\]]+)\]\]""")
        val durRegex = Regex("""\b(\d{1,2}):(\d{2})\b""")
        val titleRegex = Regex("""(?:title\d+\s*=\s*"?([^"\n|{}]+)|\|\s*"([^"\n|]{3,48})")""")
        val appleAlbumUrlRegex = Regex("""music\.apple\.com/(?:in|[a-z]{2})/album/[^/\s|}\]]+/(\d{6,})""", RegexOption.IGNORE_CASE)

        fun cleanWikiCell(raw: String): String = raw
            .replace(refStripRegex, "")
            .replace(wikilinkRegex, "$1")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), ", ")
            .replace(Regex("""<[^>]+>"""), "")
            .replace(Regex("""''+"""), "")
            .replace("\"", "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '"', '\'', ',', ';')

        fun parseDurSec(raw: String): Int? {
            val m = durRegex.find(raw) ?: return null
            val min = m.groupValues[1].toIntOrNull() ?: return null
            val sec = m.groupValues[2].toIntOrNull() ?: return null
            return if (sec in 0..59 && min in 0..25) min * 60 + sec else null
        }

        data class ParsedWikiPage(val score: Int, val meta: WikiMovieMeta)
        fun parsePagesObject(pagesObj: JSONObject): ParsedWikiPage? {
            val parsed = mutableListOf<ParsedWikiPage>()
            for (k in pagesObj.keys()) {
                val pObj = pagesObj.optJSONObject(k) ?: continue
                val pTitle = pObj.optString("title").lowercase()
                val pBaseTitle = pTitle.replace(Regex("""\s*\([^)]*\)\s*$"""), "").trim()
                val targetPhon = southIndianPhoneticKey(movie.title)
                val pagePhon = southIndianPhoneticKey(pBaseTitle)
                // Reject unrelated search hits like "Gilli Bambaram Goli", "Yuvan Shankar Raja discography", "Kalasipalya"!
                if (pTitle.contains("discography") || pTitle.contains("filmography") || pTitle.startsWith("list of ")) continue
                val titleSim = if (targetPhon.length >= 3 && pagePhon.length >= 3) {
                    MassifyCatalogIndex.diceSimilarity(targetPhon, pagePhon)
                } else 0.0
                val titleMatchesMovie = pagePhon == targetPhon ||
                    (targetPhon.length >= 5 && pagePhon.length >= 5 && smallEditDistance(pagePhon, targetPhon, 2)) ||
                    titleSim >= 0.72
                if (!titleMatchesMovie) continue
                val wt = pObj.optJSONArray("revisions")?.optJSONObject(0)
                    ?.optJSONObject("slots")?.optJSONObject("main")?.optString("*").orEmpty()
                if (wt.length < 150) continue
                val rawLang = langRegex.find(wt)?.groupValues?.getOrNull(1).orEmpty().lowercase()
                val detectedLang = detectCanonicalLang(rawLang).ifBlank {
                    detectCanonicalLang(wt.take(1000))
                }.takeIf { it.isNotBlank() }
                val wikiYear = filmDateYearRegex.find(wt)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1940..2030 }
                    ?: releasedYearRegex.find(wt)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1940..2030 }
                val leadLow = wt.take(1200).lowercase()
                var sc = (titleSim * 30).toInt()
                if (pagePhon == targetPhon) sc += 25
                if (movie.language.isNotBlank()) {
                    val ml = movie.language.lowercase()
                    if (rawLang.contains(ml) || leadLow.contains("$ml-language") || leadLow.contains("$ml film")) sc += 40
                    else if (rawLang.isNotBlank() && detectCanonicalLang(rawLang).isNotBlank()) sc -= 50
                }
                if (movie.year != null && (pTitle.contains("(${movie.year}") || wikiYear == movie.year || leadLow.contains("${movie.year}"))) sc += 25
                if (pTitle.contains("soundtrack")) sc += 15
                if (wt.contains("Infobox film", ignoreCase = true) || wt.contains("Infobox album", ignoreCase = true)) sc += 10

                val rawMusic = musicRegex.find(wt)?.groupValues?.getOrNull(1).orEmpty()
                    .replace(refStripRegex, "")
                    .replace(Regex("""<br\s*/?>.*$""", RegexOption.IGNORE_CASE), "")
                    .replace(wikilinkRegex, "$1")
                    .replace(Regex("""\([^)]*\)"""), "")
                    .replace(Regex("""[{}']"""), "")
                    .trim()
                val composer = rawMusic.takeIf { it.length in 3..45 }

                val sectionHeadings = listOf(
                    "==Track listing==", "== Track listing ==",
                    "==Soundtrack==", "== Soundtrack ==",
                    "==Music==", "== Music =="
                )
                val startIdx = sectionHeadings
                    .mapNotNull { h -> wt.indexOf(h, ignoreCase = true).takeIf { it >= 0 } }
                    .minOrNull() ?: if (pTitle.contains("soundtrack")) 0 else -1
                val rawSection = if (startIdx >= 0) {
                    val afterHeading = wt.indexOf('\n', startIdx).takeIf { it >= 0 } ?: startIdx
                    val nextL2 = Regex("""\n==[^=].*?==""").find(wt, afterHeading + 1)?.range?.first
                    val endIdx = minOf(wt.length, nextL2 ?: (startIdx + 12_000), startIdx + 12_000)
                    wt.substring(startIdx, endIdx)
                } else ""
                val appleAlbumId = appleAlbumUrlRegex.find(rawSection)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    ?: appleAlbumUrlRegex.find(wt)?.groupValues?.getOrNull(1)?.toLongOrNull()
                val cleanSection = rawSection.replace(refStripRegex, "")

                val entries = mutableListOf<WikiTrackEntry>()
                // 1) Parse {{Track listing}} template blocks SEPARATELY so dubbed blocks (e.g. Telugu in Imaikkaa Nodigal!)
                //    NEVER overwrite original Tamil track1..trackN!
                val tplSplitRegex = Regex("""\{\{\s*track\s+listing\b""", RegexOption.IGNORE_CASE)
                val tplStarts = tplSplitRegex.findAll(cleanSection).map { it.range.first }.toList()
                if (tplStarts.isNotEmpty()) {
                    val targetLang = movie.language.ifBlank { detectedLang.orEmpty() }.lowercase()
                    val blocks = tplStarts.mapIndexed { idx, bStart ->
                        val bEnd = if (idx + 1 < tplStarts.size) tplStarts[idx + 1] else cleanSection.length
                        val headerCtx = cleanSection.substring(maxOf(0, bStart - 160), bStart).lowercase()
                        val blockText = cleanSection.substring(bStart, bEnd).substringBefore("\n}}")
                        Triple(idx, headerCtx, blockText)
                    }
                    val chosenBlock = if (targetLang.isNotBlank()) {
                        blocks.firstOrNull { (_, ctx, txt) ->
                            ctx.contains(targetLang) || txt.take(300).lowercase().contains(targetLang)
                        } ?: blocks.firstOrNull { (_, ctx, _) ->
                            val otherDubs = listOf("telugu", "hindi", "malayalam", "kannada", "tamil").filter { it != targetLang }
                            otherDubs.none { ctx.contains(it) }
                        } ?: blocks.first()
                    } else blocks.first()
                    val blk = chosenBlock.third
                    val tplTitleRegex = Regex("""^\|\s*title(\d+)\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
                    val tplMap = linkedMapOf<Int, String>()
                    for (m in tplTitleRegex.findAll(blk)) {
                        val n = m.groupValues[1].toIntOrNull() ?: continue
                        val t = cleanWikiCell(m.groupValues[2])
                        if (t.length in 2..60 && !t.contains("=")) tplMap.putIfAbsent(n, t)
                    }
                    for ((n, rawT) in tplMap) {
                        val note = Regex("""^\|\s*note$n\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
                            .find(blk)?.groupValues?.getOrNull(1)?.let(::cleanWikiCell).orEmpty()
                        val t = if (note.contains("remix", true) && !rawT.contains("remix", true)) "$rawT (Remix)" else rawT
                        val singers = Regex("""^\|\s*extra$n\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
                            .find(blk)?.groupValues?.getOrNull(1)?.let(::cleanWikiCell).orEmpty()
                        val lyricist = Regex("""^\|\s*lyrics$n\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
                            .find(blk)?.groupValues?.getOrNull(1)?.let(::cleanWikiCell).orEmpty()
                        val dur = Regex("""^\|\s*length$n\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
                            .find(blk)?.groupValues?.getOrNull(1)?.let(::parseDurSec)
                        entries.add(WikiTrackEntry(t, singers, lyricist, dur))
                    }
                }
                // 2) Parse wikitable rows (e.g. Pokkiri: `| "Nee Mutham Ondru" || Ranjith, [[Swetha Mohan]] || 4:52 || Pa. Vijay`)
                if (entries.isEmpty() && cleanSection.contains("{|")) {
                    val rowBlocks = cleanSection.substringAfter("{|").substringBefore("|}").split(Regex("""\n\|-[^\n]*"""))
                    for (rb in rowBlocks) {
                        val flat = rb.replace('\n', ' ').trim()
                        if (!flat.contains("|") || flat.startsWith("!")) continue
                        val cells = flat.split("||").flatMap { c ->
                            c.split(Regex("""\s+(?=\|\s*["'])"""))
                        }.map { it.trim().removePrefix("|").trim() }.filter { it.isNotBlank() }
                        if (cells.size < 2) continue
                        val rawTitleCell = cells.firstOrNull { c ->
                            c.startsWith("\"") || c.startsWith("'") || Regex("""^\d+\.?$""").matches(cells.first()).not()
                        } ?: continue
                        val titleIdx = cells.indexOf(rawTitleCell)
                        val cleanTitle = cleanWikiCell(rawTitleCell)
                        if (cleanTitle.length !in 2..60 || cleanTitle.equals("song", true) || cleanTitle.equals("title", true)) continue
                        val tailCells = cells.drop(titleIdx + 1)
                        val durSec = tailCells.firstNotNullOfOrNull { parseDurSec(it) }
                        val durIdx = tailCells.indexOfFirst { parseDurSec(it) != null }
                        val singers = tailCells.getOrNull(0)?.takeIf { durIdx != 0 }?.let(::cleanWikiCell).orEmpty()
                        val lyricist = when {
                            durIdx >= 1 -> tailCells.getOrNull(durIdx + 1)?.let(::cleanWikiCell).orEmpty()
                            tailCells.size >= 2 -> tailCells.getOrNull(1)?.let(::cleanWikiCell).orEmpty()
                            else -> ""
                        }
                        entries.add(WikiTrackEntry(cleanTitle, singers, lyricist, durSec))
                    }
                }

                val titles = if (entries.isNotEmpty()) {
                    entries.map { it.title }.distinct().take(16)
                } else if (cleanSection.isNotBlank()) {
                    titleRegex.findAll(cleanSection)
                        .map { m -> cleanWikiCell(m.groupValues[1].ifBlank { m.groupValues[2] }) }
                        .filter { it.length in 3..45 && !it.contains("=", true) && !it.equals("title", true) && !it.equals("lyrics", true) && !it.equals("singers", true) && !it.equals("length", true) }
                        .distinct()
                        .take(12)
                        .toList()
                } else emptyList()

                if (composer != null || titles.isNotEmpty() || appleAlbumId != null) {
                    val hasTracksBonus = if (entries.isNotEmpty()) 20 else if (titles.isNotEmpty()) 10 else 0
                    parsed.add(ParsedWikiPage(sc + hasTracksBonus, WikiMovieMeta(composer, titles, appleAlbumId, wikiYear, detectedLang, entries)))
                }
            }
            return parsed.maxByOrNull { it.score }
        }

        val directBest = queryWikiPages(candidates)?.let(::parsePagesObject)
        val directLangOk = directBest != null && (
            movie.language.isBlank() ||
                directBest.meta.language.isNullOrBlank() ||
                directBest.meta.language.equals(movie.language, ignoreCase = true)
            )
        if (directBest != null && directLangOk && directBest.score >= 20 && directBest.meta.trackEntries.isNotEmpty()) {
            return@runCatching directBest.meta
        }
        // Fallback: Wikipedia search handles spelling differences (e.g. Gilli -> Ghilli, Villi -> Villu, Badhri -> Badri!)
        // AND avoids returning a wrong-language remake whose title matched literally (e.g. Kannada Gilli 2009)!
        val sq = listOf(movie.title, movie.language.ifBlank { "film" }, "soundtrack").joinToString(" ")
        val searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${enc(sq)}&srlimit=5&format=json"
        val searchJson = wikiHttpGetJson(searchUrl) ?: run {
            Thread.sleep(300L)
            wikiHttpGetJson(searchUrl)
        }
        val hits = searchJson?.optJSONObject("query")?.optJSONArray("search")
        val searchTitles = buildList {
            if (hits != null) {
                for (i in 0 until hits.length()) {
                    val t = hits.optJSONObject(i)?.optString("title")?.trim().orEmpty()
                    if (t.isNotBlank() && t !in candidates) add(t)
                }
            }
        }
        val searchBest = queryWikiPages(searchTitles)?.let(::parsePagesObject)
        val allCandidates = listOfNotNull(directBest, searchBest)
        val langMatched = if (movie.language.isNotBlank()) {
            allCandidates.filter {
                it.meta.language.isNullOrBlank() || it.meta.language.equals(movie.language, ignoreCase = true)
            }
        } else allCandidates
        langMatched.maxByOrNull { it.score }?.meta ?: WikiMovieMeta(null, emptyList(), null)
    }.getOrDefault(WikiMovieMeta(null, emptyList(), null))
        if (result.composer != null || result.trackEntries.isNotEmpty() || result.trackTitles.isNotEmpty() || result.appleAlbumId != null) {
            wikiMovieMetaCache[cacheKey] = result
        }
        return result
    }

    private fun stripFromMovieSuffix(raw: String, album: String): String {
        var t = raw.replace(Regex("""[\(\[\{]\s*from\s+[^\)\]\}]*[\)\]\}]""", RegexOption.IGNORE_CASE), " ")
        if (album.isNotBlank()) {
            t = t.replace(Regex("""(?:^|\s+)from\s+["']?${Regex.escape(album)}["']?\b.*$""", RegexOption.IGNORE_CASE), "")
        }
        return t.replace(Regex("""\s+from\s+.+$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    /**
     * Extracts the true movie name from Apple Music single-release album tags like
     * `Tamil Tamil (From "Pokkiri") - Single` before falling back to `cleanMovieName`.
     */
    private fun extractMovieFromAlbumRaw(rawAlbum: String): String {
        val fromMatch = Regex("""\bfrom\s+["'“‘]([^"'”’\)\]]+)["'”’]""", RegexOption.IGNORE_CASE).find(rawAlbum)
            ?: Regex("""[\(\[\{]\s*from\s+([^\)\]\},–—-]+)""", RegexOption.IGNORE_CASE).find(rawAlbum)
        if (fromMatch != null) {
            val extracted = SmartMetadataScanner.cleanMovieName(fromMatch.groupValues[1]).trim()
            if (extracted.length >= 2) return extracted
        }
        return SmartMetadataScanner.cleanMovieName(rawAlbum).ifBlank { rawAlbum.trim() }
    }

    /**
     * Cleans stray quotes, extra spaces, and normalizes common soundtrack version tags
     * like `(remix)` -> `(Remix)`, `(theme)` -> `(Theme)`.
     */
    private fun normalizeOfficialTrackTitle(raw: String): String {
        var t = decodeHtmlEntities(raw)
            .replace("\"", "")
            .replace('“', ' ')
            .replace('”', ' ')
            .replace(Regex("""\s*\(\s*"""), " (")
            .replace(Regex("""\s*\)\s*"""), ") ")
            .replace(Regex("""\s+([,;:])"""), "$1")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–', '—', ',', ';')
        val tagWords = listOf("remix", "theme", "reprise", "unplugged", "acoustic", "sad", "instrumental", "bit", "duet", "solo")
        for (w in tagWords) {
            val cap = w.replaceFirstChar { it.titlecase() }
            t = t.replace(Regex("""\($w\)""", RegexOption.IGNORE_CASE), "($cap)")
        }
        return t
    }

    private fun musicBrainzGetJson(url: String): JSONObject? {
        repeat(2) { attempt ->
            if (Thread.currentThread().isInterrupted) return null
            val waitMs = synchronized(musicBrainzRateLock) {
                val now = System.currentTimeMillis()
                val elapsed = now - lastMusicBrainzCallMs
                val gap = 1_150L
                val sleep = if (elapsed < gap) gap - elapsed else 0L
                lastMusicBrainzCallMs = now + sleep
                sleep
            }
            if (waitMs > 0L) {
                try { Thread.sleep(waitMs) } catch (_: InterruptedException) { return null }
            }
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3000
                    readTimeout = 4000
                    setRequestProperty("User-Agent", MB_UA)
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    return JSONObject(body)
                }
                if ((code == 503 || code == 429) && attempt == 0 && !Thread.currentThread().isInterrupted) {
                    try { Thread.sleep(900L) } catch (_: InterruptedException) { return null }
                } else {
                    return null
                }
            } catch (_: Throwable) {
                if (attempt == 1) return null
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return null
    }

    /**
     * Queries MusicBrainz's free official public JSON API (`ws/2/release`) for a movie's
     * complete tracklist with exact song titles, singer credits, and durations in seconds.
     */
    private fun fetchMusicBrainzMovieMeta(
        movie: PersonMovie,
        composerHint: String? = null
    ): MusicBrainzMovieMeta? {
        val normTitle = southIndianPhoneticKey(movie.title)
        if (normTitle.length < 2) return null
        val cacheKey = "$normTitle|${movie.language.lowercase()}|${movie.year ?: 0}"
        musicBrainzMovieCache[cacheKey]?.let { return it }
        val missAt = musicBrainzMissCache[cacheKey]
        if (missAt != null && (System.currentTimeMillis() - missAt) < 5 * 60_000L) return null

        val safeTitle = movie.title.replace("\"", "").trim()
        val searchUrl = "https://musicbrainz.org/ws/2/release/?query=${enc("release:\"$safeTitle\"")}&fmt=json&limit=12"
        val searchJson = musicBrainzGetJson(searchUrl) ?: run {
            musicBrainzMissCache[cacheKey] = System.currentTimeMillis()
            return null
        }
        val releases = searchJson.optJSONArray("releases") ?: run {
            musicBrainzMissCache[cacheKey] = System.currentTimeMillis()
            return null
        }

        val badReleaseRegex = Regex(
            """\b(?:background\s+score|bgm|karaoke|instrumental|tribute|cover|best\s+of|greatest\s+hits|hits|collection|anthology)\b""",
            RegexOption.IGNORE_CASE
        )
        data class MbCandidate(val id: String, val title: String, val year: Int?, val artist: String, val score: Int)
        val candidates = mutableListOf<MbCandidate>()
        for (i in 0 until releases.length()) {
            val r = releases.optJSONObject(i) ?: continue
            val id = r.optString("id").trim()
            val rTitle = r.optString("title").trim()
            if (id.isBlank() || rTitle.isBlank()) continue
            val baseTitle = normalizeAlbumTitleForStrictMatch(rTitle)
            val rPhon = southIndianPhoneticKey(baseTitle)
            val dice = MassifyCatalogIndex.diceSimilarity(normTitle, rPhon)
            val titleOk = rPhon == normTitle ||
                (normTitle.length >= 5 && rPhon.length >= 5 && smallEditDistance(normTitle, rPhon, 2)) ||
                dice >= 0.72
            if (!titleOk) continue
            val trackCount = r.optInt("track-count", 0)
            val country = r.optString("country", "").uppercase()
            val relYear = r.optString("date", "").take(4).toIntOrNull()?.takeIf { it in 1940..2030 }
            val acArr = r.optJSONArray("artist-credit")
            val artistStr = buildString {
                if (acArr != null) {
                    for (j in 0 until acArr.length()) {
                        val ac = acArr.optJSONObject(j) ?: continue
                        append(ac.optString("name", ""))
                        append(ac.optString("joinphrase", ""))
                    }
                }
            }.trim()

            var sc = (dice * 20).toInt()
            if (rPhon == normTitle) sc += 30
            if (country == "IN") sc += 20
            if (rTitle.contains("original motion picture soundtrack", true) || rTitle.contains("soundtrack", true)) sc += 18
            if (badReleaseRegex.containsMatchIn(rTitle)) sc -= 45
            if (trackCount >= 4) sc += 14 else if (trackCount >= 2) sc += 6 else if (trackCount == 1) sc -= 18
            if (movie.year != null && relYear != null) {
                val diff = relYear - movie.year
                sc += when {
                    kotlin.math.abs(diff) <= 1 -> 25
                    kotlin.math.abs(diff) <= 2 -> 12
                    diff < -3 -> -20
                    else -> -5
                }
            }
            if (!composerHint.isNullOrBlank() && albumArtistMatchesDirector(artistStr, composerHint)) {
                sc += 24
            }
            candidates.add(MbCandidate(id, rTitle, relYear, artistStr, sc))
        }

        val best = candidates.maxByOrNull { it.score } ?: run {
            musicBrainzMissCache[cacheKey] = System.currentTimeMillis()
            return null
        }
        val detailUrl = "https://musicbrainz.org/ws/2/release/${enc(best.id)}?inc=recordings+artist-credits&fmt=json"
        val detailJson = musicBrainzGetJson(detailUrl) ?: return null
        val mediaArr = detailJson.optJSONArray("media") ?: return null
        val entries = mutableListOf<WikiTrackEntry>()
        for (mi in 0 until mediaArr.length()) {
            val tracks = mediaArr.optJSONObject(mi)?.optJSONArray("tracks") ?: continue
            for (ti in 0 until tracks.length()) {
                val tr = tracks.optJSONObject(ti) ?: continue
                val rec = tr.optJSONObject("recording")
                val rawT = tr.optString("title").ifBlank { rec?.optString("title").orEmpty() }
                val cleanT = normalizeOfficialTrackTitle(rawT)
                if (cleanT.length < 2) continue
                val lenMs = tr.optLong("length", 0L).takeIf { it > 0L } ?: rec?.optLong("length", 0L) ?: 0L
                val durSec = (lenMs / 1000L).toInt().takeIf { it in 45..1200 }
                val acArr = tr.optJSONArray("artist-credit") ?: rec?.optJSONArray("artist-credit")
                val singers = buildString {
                    if (acArr != null) {
                        for (j in 0 until acArr.length()) {
                            val ac = acArr.optJSONObject(j) ?: continue
                            append(ac.optString("name", ""))
                            append(ac.optString("joinphrase", ""))
                        }
                    }
                }.replace(Regex("""\s+"""), " ").trim(' ', ',', '&', '/')
                entries.add(WikiTrackEntry(cleanT, singers, "", durSec))
            }
        }
        if (entries.isEmpty()) return null
        val meta = MusicBrainzMovieMeta(
            releaseId = best.id,
            title = best.title,
            year = best.year,
            composer = best.artist.takeIf { it.isNotBlank() && !it.equals("Various Artists", true) },
            entries = entries
        )
        musicBrainzMovieCache[cacheKey] = meta
        return meta
    }

    private fun extractDistinctPeopleTokens(raw: String, excludeTokens: Set<String> = emptySet()): Set<String> {
        if (raw.isBlank()) return emptySet()
        val rawParts = raw
            .replace(Regex("""\b(?:and|feat\.?|ft\.?|with)\b""", RegexOption.IGNORE_CASE), ",")
            .split(Regex("""[,&/;·+]"""))
        val out = linkedSetOf<String>()
        for (part in rawParts) {
            val cleaned = part.lowercase().replace(Regex("""\b[a-z]\.\s*"""), "").trim()
            val fullKey = southIndianPhoneticKey(part)
            val mainKey = southIndianPhoneticKey(cleaned)
            val words = cleaned.split(Regex("""\s+""")).map { southIndianPhoneticKey(it) }.filter { it.length >= 4 }
            val chosen = when {
                mainKey.length >= 4 && mainKey !in excludeTokens -> mainKey
                fullKey.length >= 4 && fullKey !in excludeTokens -> fullKey
                else -> words.firstOrNull { it !in excludeTokens }
            }
            if (chosen != null) out.add(chosen)
        }
        return out
    }

    private fun countMatchingPeople(inputTokens: Set<String>, candidatePeopleRaw: String): Int {
        if (inputTokens.isEmpty() || candidatePeopleRaw.isBlank()) return 0
        val candTokens = extractDistinctPeopleTokens(candidatePeopleRaw)
        val candCompact = southIndianPhoneticKey(candidatePeopleRaw)
        var hits = 0
        for (tok in inputTokens) {
            val matched = candTokens.any { ct ->
                ct == tok ||
                    (minOf(ct.length, tok.length) >= 5 && (ct.contains(tok) || tok.contains(ct))) ||
                    (minOf(ct.length, tok.length) >= 6 && smallEditDistance(ct, tok, 2))
            } || (tok.length >= 5 && candCompact.contains(tok))
            if (matched) hits++
        }
        return hits
    }

    /**
     * Merges Wikipedia and MusicBrainz tracklists into a single authoritative movie tracklist
     * (keeping Wikipedia's official title/lyricist/casing when available, filling missing
     * durations, singers, and omitted tracks from MusicBrainz).
     */
    private fun mergeMovieTracklists(
        wikiEntries: List<WikiTrackEntry>,
        mbEntries: List<WikiTrackEntry>
    ): List<OfficialTrackEntry> {
        val merged = wikiEntries.map { w ->
            OfficialTrackEntry(
                title = normalizeOfficialTrackTitle(w.title),
                singers = w.singers.trim(),
                lyricist = w.lyricist.trim(),
                durationSec = w.durationSec,
                sources = setOf("Wikipedia")
            )
        }.toMutableList()

        for (mb in mbEntries) {
            val mbTitle = normalizeOfficialTrackTitle(mb.title)
            val mbNoRemix = mbTitle.replace(Regex("""\s*\([^)]*remix[^)]*\)""", RegexOption.IGNORE_CASE), "").trim()
            val mbKey = southIndianPhoneticKey(mbNoRemix)
            val mbRemix = mbTitle.contains("remix", true)
            val mbPeople = extractDistinctPeopleTokens(mb.singers)

            val matchIdx = merged.indexOfFirst { ex ->
                val exRemix = ex.title.contains("remix", true)
                if (exRemix != mbRemix) return@indexOfFirst false
                val exNoRemix = ex.title.replace(Regex("""\s*\([^)]*remix[^)]*\)""", RegexOption.IGNORE_CASE), "").trim()
                val exKey = southIndianPhoneticKey(exNoRemix)
                val titleMatch = (mbKey.length >= 3 && mbKey == exKey) ||
                    (mbKey.length >= 5 && exKey.length >= 5 && smallEditDistance(mbKey, exKey, 2)) ||
                    (MassifyCatalogIndex.diceSimilarity(mbKey, exKey) >= 0.78)
                if (titleMatch) return@indexOfFirst true

                val singerOverlap = countMatchingPeople(mbPeople, ex.singers)
                val durClose = mb.durationSec != null && ex.durationSec != null &&
                    kotlin.math.abs(mb.durationSec - ex.durationSec) <= 10
                (singerOverlap >= 2 && durClose) ||
                    (singerOverlap >= 1 && mb.durationSec != null && ex.durationSec != null &&
                        kotlin.math.abs(mb.durationSec - ex.durationSec) <= 4)
            }

            if (matchIdx >= 0) {
                val ex = merged[matchIdx]
                merged[matchIdx] = ex.copy(
                    singers = ex.singers.ifBlank { mb.singers.trim() },
                    durationSec = ex.durationSec ?: mb.durationSec,
                    sources = ex.sources + "MusicBrainz"
                )
            } else {
                merged.add(
                    OfficialTrackEntry(
                        title = mbTitle,
                        singers = mb.singers.trim(),
                        lyricist = "",
                        durationSec = mb.durationSec,
                        sources = setOf("MusicBrainz")
                    )
                )
            }
        }
        return merged
    }

    /**
     * Verifies and corrects a song's title, singers, movie/album, music director, year, language,
     * and Telegram bot search query using the movie's official Wikipedia tracklist + Gemini AI.
     * Handles lyric-line / alternate Apple Music titles (e.g. inside "Pokkiri" resolving to the
     * official soundtrack title + full verified metadata).
     */
    private fun fetchLiveGeminiModelsDirect(apiKey: String): List<String> = runCatching {
        val url = "https://generativelanguage.googleapis.com/v1beta/models?key=${enc(apiKey.trim())}"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 5000
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect(); return@runCatching emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(body).optJSONArray("models") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                var supportsGen = false
                for (m in 0 until methods.length()) {
                    if (methods.optString(m) == "generateContent") {
                        supportsGen = true; break
                    }
                }
                if (!supportsGen) continue
                val name = obj.optString("name", "").removePrefix("models/").trim()
                val low = name.lowercase()
                if (low.startsWith("gemini-") &&
                    low.contains("flash") &&
                    !low.contains("embedding") &&
                    !low.contains("tts") &&
                    !low.contains("image") &&
                    !low.contains("audio") &&
                    !low.contains("robotics") &&
                    !low.contains("veo") &&
                    !low.contains("lite-preview")
                ) add(name)
            }
        }.distinct()
            .sortedWith(
                compareByDescending<String> { it.contains("flash-lite") }
                    .thenByDescending { it.contains("gemini-3") || it.contains("gemini-4") }
                    .thenByDescending { it == "gemini-flash-latest" }
                    .thenByDescending { it.contains("2.5") }
                    .thenBy { it.length }
            )
    }.getOrDefault(emptyList())

    suspend fun verifyAndCorrectTrackWithAi(
        track: GlobalTrack,
        userQuery: String,
        geminiApiKey: String,
        selectedGeminiModel: String = SmartMetadataScanner.MODEL_AUTO
    ): VerifiedTrackResult {
        val cleanAlbum = extractMovieFromAlbumRaw(track.album)
        val cleanInputTitle = normalizeOfficialTrackTitle(stripFromMovieSuffix(track.title, cleanAlbum).ifBlank { track.title.trim() })
        val inputLang = detectCanonicalLang("${track.genre} ${track.album}").ifBlank { "" }
        val movieProbe = PersonMovie(cleanAlbum, track.year, inputLang)

        // Phase 1: Parallel Wikipedia + MusicBrainz with shared wall-clock budget (max 6.5s).
        // If Wikipedia already returns tracks, wait at most 1.8s extra grace for MusicBrainz.
        // Results are NEVER discarded even if Phase 2 (Gemini AI) later times out or fails!
        val (wikiMeta, mbMeta) = if (cleanAlbum.length >= 2) {
            val wikiFut = runCatching {
                personNetExecutor.submit<WikiMovieMeta> { fetchWikipediaMovieMeta(movieProbe) }
            }.getOrNull()
            val mbFut = runCatching {
                personNetExecutor.submit<MusicBrainzMovieMeta?> {
                    fetchMusicBrainzMovieMeta(movieProbe, track.musicDirectorHint)
                }
            }.getOrNull()
            val phase1Deadline = System.currentTimeMillis() + 6_500L
            var wikiDoneWithTracksAt: Long? = null
            while (System.currentTimeMillis() < phase1Deadline) {
                val wDone = wikiFut == null || wikiFut.isDone
                val mDone = mbFut == null || mbFut.isDone
                if (wDone && mDone) break
                if (wDone && !mDone) {
                    val hasWikiTracks = wikiFut?.let { runCatching { it.get().trackEntries.isNotEmpty() }.getOrDefault(false) } == true
                    if (hasWikiTracks) {
                        val graceStart = wikiDoneWithTracksAt ?: System.currentTimeMillis().also { wikiDoneWithTracksAt = it }
                        if (System.currentTimeMillis() - graceStart >= 1_800L) break
                    }
                }
                kotlinx.coroutines.delay(40L)
            }
            val w = if (wikiFut != null && wikiFut.isDone) {
                runCatching { wikiFut.get() }.getOrNull() ?: WikiMovieMeta(null, emptyList(), null)
            } else {
                wikiFut?.cancel(true)
                WikiMovieMeta(null, emptyList(), null)
            }
            val m = if (mbFut != null && mbFut.isDone) {
                runCatching { mbFut.get() }.getOrNull()
            } else {
                mbFut?.cancel(true)
                null
            }
            w to m
        } else WikiMovieMeta(null, emptyList(), null) to null

        val officialEntries = mergeMovieTracklists(wikiMeta.trackEntries, mbMeta?.entries.orEmpty())
        val effectiveYear = wikiMeta.year ?: mbMeta?.year ?: track.year
        val effectiveComposer = wikiMeta.composer ?: mbMeta?.composer ?: track.musicDirectorHint
        val effectiveSources = buildList {
            if (wikiMeta.trackEntries.isNotEmpty() || wikiMeta.year != null || wikiMeta.composer != null) add("Wikipedia")
            if (mbMeta != null && mbMeta.entries.isNotEmpty()) add("MusicBrainz")
        }

        // Check Remix on RAW title BEFORE stripping "(Remix / From ...)"!
        val wantsRemix = track.title.contains("remix", true) || userQuery.contains("remix", true)
        val inputTitleNoRemix = cleanInputTitle.replace(Regex("""\s*\([^)]*remix[^)]*\)""", RegexOption.IGNORE_CASE), "").trim()

        val composerExclude = effectiveComposer?.let { extractDistinctPeopleTokens(it) }.orEmpty()
        val rawArtistTokens = extractDistinctPeopleTokens(track.artist)
        val singerTokens = rawArtistTokens.filterNot { it in composerExclude }.toSet().ifEmpty { rawArtistTokens }
        val queryPhon = southIndianPhoneticKey(userQuery.ifBlank { inputTitleNoRemix })
        val titlePhon = southIndianPhoneticKey(inputTitleNoRemix)
        val titleWords = inputTitleNoRemix.lowercase().split(Regex("""\s+""")).map { southIndianPhoneticKey(it) }.filter { it.length >= 3 }
        // Ignore 30s demo preview lengths; only compare real full song durations (45s..20m)
        val inputDurSec = (track.durationMs / 1000L).toInt().takeIf { it in 45..1200 }

        data class ScoredOfficial(
            val entry: OfficialTrackEntry,
            val totalScore: Int,
            val titleScore: Int,
            val matchedSingers: Int,
            val durDiff: Int?
        )

        fun scoreOfficialEntry(e: OfficialTrackEntry): ScoredOfficial {
            val rawEntryNoRemix = e.title.replace(Regex("""\s*\([^)]*remix[^)]*\)""", RegexOption.IGNORE_CASE), "").trim()
            val wk = southIndianPhoneticKey(rawEntryNoRemix)
            val entryWords = rawEntryNoRemix.lowercase().split(Regex("""\s+""")).map { southIndianPhoneticKey(it) }.filter { it.length >= 3 }
            val dice = MassifyCatalogIndex.diceSimilarity(wk, titlePhon)

            var titleScore = 0
            if (wk.length >= 3 && (wk == titlePhon || wk == queryPhon)) titleScore += 52
            else if (wk.length >= 4 && titlePhon.length >= 4 && (wk.contains(titlePhon) || titlePhon.contains(wk))) titleScore += 32
            else if (wk.length >= 6 && titlePhon.length >= 6 && smallEditDistance(wk, titlePhon, 2)) titleScore += 30
            else if (dice >= 0.55) titleScore += (dice * 35).toInt()
            val wordHits = titleWords.count { tw -> entryWords.any { ew -> ew == tw || (minOf(ew.length, tw.length) >= 4 && (ew.contains(tw) || tw.contains(ew))) } }
            titleScore += wordHits * 10

            val matchedSingers = countMatchingPeople(singerTokens, e.singers)
            val matchedLyricists = if (e.lyricist.isNotBlank()) countMatchingPeople(singerTokens, e.lyricist) else 0
            val peopleScore = (matchedSingers * 24) + (matchedLyricists * 14)

            val durDiff = if (e.durationSec != null && inputDurSec != null) kotlin.math.abs(e.durationSec - inputDurSec) else null
            val durScore = when {
                durDiff == null -> 0
                durDiff <= 5 -> 36
                durDiff <= 12 -> 26
                durDiff <= 22 -> 14
                durDiff <= 32 -> 6
                durDiff > 50 -> -14
                else -> 0
            }

            val isRemixRow = e.title.contains("remix", true)
            val durExact = durDiff != null && durDiff <= 6
            val versionScore = when {
                isRemixRow && wantsRemix -> 28
                isRemixRow && !wantsRemix && !durExact -> -22
                !isRemixRow && wantsRemix -> -12
                else -> 0
            }
            return ScoredOfficial(
                entry = e,
                totalScore = titleScore + peopleScore + durScore + versionScore,
                titleScore = titleScore,
                matchedSingers = matchedSingers,
                durDiff = durDiff
            )
        }

        val rankedOfficial = officialEntries.map(::scoreOfficialEntry).sortedByDescending { it.totalScore }
        val topCandidate = rankedOfficial.firstOrNull()
        val runnerUp = rankedOfficial.getOrNull(1)
        val bestScored = topCandidate?.takeIf { cand ->
            val strongTitleMatch = cand.titleScore >= 28 && cand.totalScore >= 32
            val strongArtistDurMatch =
                (cand.matchedSingers >= 2 && cand.totalScore >= 44) ||
                    (cand.matchedSingers >= 1 && (cand.durDiff ?: 999) <= 15 && cand.totalScore >= 42 &&
                        (runnerUp == null || cand.totalScore - runnerUp.totalScore >= 10))
            strongTitleMatch || strongArtistDurMatch
        }
        val bestEntry = bestScored?.entry

        fun describeTitleFix(inputT: String, outT: String): String {
            if (inputT.equals(outT, ignoreCase = false)) return "Verified"
            val inPhon = southIndianPhoneticKey(inputT)
            val outPhon = southIndianPhoneticKey(outT)
            val dice = MassifyCatalogIndex.diceSimilarity(inPhon, outPhon)
            return if (inPhon == outPhon || dice >= 0.80) {
                "Spelling/spacing: $inputT → $outT"
            } else {
                "Matched title: $inputT → $outT"
            }
        }

        fun formatSourcesTag(usedAiFlag: Boolean, entry: OfficialTrackEntry?): String {
            val parts = buildList {
                if (usedAiFlag) add("AI")
                when {
                    entry != null && entry.sources.isNotEmpty() -> {
                        if ("Wikipedia" in entry.sources) add("Wikipedia")
                        if ("MusicBrainz" in entry.sources) add("MusicBrainz")
                    }
                    else -> addAll(effectiveSources)
                }
            }.distinct()
            return if (parts.isNotEmpty()) " [${parts.joinToString(" + ")}]" else ""
        }

        val phase1HadData = bestEntry != null ||
            wikiMeta.year != null ||
            wikiMeta.composer != null ||
            (mbMeta != null && mbMeta.entries.isNotEmpty())

        // Phase 2: Fast Gemini AI cross-check (NEVER blocks on model listing, NEVER discards Phase 1!).
        val kHash = geminiApiKey.trim().hashCode().toString()
        val cachedLiveModels = if (geminiApiKey.isNotBlank()) liveGeminiModelsCache[kHash].orEmpty() else emptyList()
        if (geminiApiKey.isNotBlank() && cachedLiveModels.isEmpty()) {
            // Warm cache asynchronously for next tap without blocking this request!
            runCatching {
                personNetExecutor.execute {
                    val fetched = fetchLiveGeminiModelsDirect(geminiApiKey)
                    if (fetched.isNotEmpty()) liveGeminiModelsCache[kHash] = fetched
                }
            }
        }

        val modelsToTry = buildList {
            if (selectedGeminiModel.isNotBlank() && selectedGeminiModel != SmartMetadataScanner.MODEL_AUTO) add(selectedGeminiModel)
            addAll(cachedLiveModels.take(3))
            addAll(SmartMetadataScanner.FREE_GEMINI_MODELS.take(3))
            add("gemini-2.5-flash")
        }.distinct().take(3)

        val lastAiErrRef = java.util.concurrent.atomic.AtomicReference<String?>(null)
        if (geminiApiKey.isNotBlank()) {
            val qText = userQuery.trim().ifBlank { cleanInputTitle }
            val trackListLine = when {
                officialEntries.isNotEmpty() -> officialEntries.joinToString("\n") { e ->
                    "  - ${e.title} | singers: ${e.singers.ifBlank { "?" }} | lyrics: ${e.lyricist.ifBlank { "?" }} | len: ${e.durationSec?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" } ?: "?"} | src: ${e.sources.joinToString("+")}"
                }
                wikiMeta.trackTitles.isNotEmpty() -> wikiMeta.trackTitles.joinToString(", ")
                else -> "(not available)"
            }
            val prompt = """
You are verifying an Indian/global movie song for a Telegram music bot search.
Compare the Apple Music song against the official movie tracklist below by checking:
1) Artists / singers (ignore composer/lyricist differences or slight spelling variations like Shweta vs Swetha)
2) Duration (may differ slightly by ±15 seconds)
3) Spelling, word spacing, and capitalization (e.g. "Appadipodu" -> "Appadi Podu", "NeeMuthamOndru" -> "Nee Mutham Ondru")
4) Alternate, partial, or lyric-line titles (e.g. "Tamil Tamil" with Ranjith & Shweta Mohan from Pokkiri -> "Nee Mutham Ondru")

Input:
- User query: "$qText"
- Apple Music title: "$cleanInputTitle" (raw: "${track.title}")
- Movie / Playlist: "$cleanAlbum"
- Current artist / singers / lyricist: "${track.artist}"
- Current music director: "${effectiveComposer ?: "unknown"}"
- Current year: "${track.year ?: "unknown"}" (Official year: "${effectiveYear ?: "unknown"}")
- Duration: "${inputDurSec?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" } ?: "unknown"}"
- Official composer: "${effectiveComposer ?: "unknown"}"
- Official language: "${wikiMeta.language ?: "unknown"}"
- Official movie tracklist (Wikipedia + MusicBrainz):
$trackListLine

Rules:
- Compare artists & duration against the official movie tracklist; replace the title with the EXACT official soundtrack title (correct spelling, word spacing, and Remix/Theme tag if matching).
- Replace artist with the official singer list if cleaner.
- Use the real movie release year (NOT a 2026 digital re-release date).
- Build `searchQuery`: clean short Telegram bot query with the official song title + movie name ONCE (no "From", no duplicate movie name, no "OST").
- Return ONLY a raw JSON object with no markdown:
{"title":"...","artist":"...","album":"...","year":2007,"musicDirector":"...","language":"Tamil","searchQuery":"...","note":"short explanation"}
""".trimIndent()

            val phase2Deadline = System.currentTimeMillis() + 10_000L
            for (model in modelsToTry) {
                val remainingMs = phase2Deadline - System.currentTimeMillis()
                if (remainingMs < 1_200L) {
                    if (lastAiErrRef.get() == null) lastAiErrRef.set("AI timed out")
                    break
                }
                val budgetMs = minOf(5_500L, remainingMs)
                val parsed = runOnPool<VerifiedTrackResult?>(personNetExecutor, budgetMs, null) {
                    runCatching {
                        val payload = JSONObject().apply {
                            put("contents", org.json.JSONArray().put(JSONObject().apply {
                                put("parts", org.json.JSONArray().put(JSONObject().put("text", prompt)))
                            }))
                            put("generationConfig", JSONObject().apply {
                                put("temperature", 0.1)
                                put("maxOutputTokens", 256)
                            })
                        }.toString()
                        val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${enc(geminiApiKey.trim())}").openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            doOutput = true
                            connectTimeout = minOf(3_000L, budgetMs).toInt()
                            readTimeout = minOf(5_000L, budgetMs).toInt()
                            setRequestProperty("Content-Type", "application/json")
                        }
                        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                        val code = conn.responseCode
                        if (code !in 200..299) {
                            lastAiErrRef.set(if (code == 429) "AI quota reached" else "AI HTTP $code")
                            conn.disconnect(); return@runCatching null
                        }
                        val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        conn.disconnect()
                        val text = JSONObject(resp).optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                            ?.optString("text", "").orEmpty()
                        val s = text.indexOf('{')
                        val e = text.lastIndexOf('}')
                        if (s < 0 || e <= s) return@runCatching null
                        val o = JSONObject(text.substring(s, e + 1))
                        val rawAiTitle = normalizeOfficialTrackTitle(o.optString("title", "").trim())
                            .ifBlank { bestEntry?.title ?: cleanInputTitle }
                        // Snap AI's spelling/spacing cleanly to the official tracklist entry if it matches phonetically
                        val snappedEntry = officialEntries.firstOrNull { oe ->
                            southIndianPhoneticKey(oe.title) == southIndianPhoneticKey(rawAiTitle) &&
                                oe.title.contains("remix", true) == rawAiTitle.contains("remix", true)
                        } ?: bestEntry?.takeIf {
                            rawAiTitle.equals(cleanInputTitle, true) &&
                                bestScored != null && bestScored.totalScore >= 58 &&
                                (bestScored.matchedSingers >= 2 || (bestScored.matchedSingers >= 1 && (bestScored.durDiff ?: 999) <= 12))
                        }
                        val newTitle = snappedEntry?.title ?: rawAiTitle
                        val newArtist = o.optString("artist", "").trim()
                            .ifBlank { snappedEntry?.singers?.takeIf { it.isNotBlank() } ?: track.artist }
                        val newAlbum = o.optString("album", "").trim().ifBlank { cleanAlbum.ifBlank { track.album } }
                        val newYear = effectiveYear ?: o.optInt("year", 0).takeIf { it in 1940..2030 } ?: track.year
                        val newDir = o.optString("musicDirector", "").trim()
                            .takeIf { it.isNotBlank() && !it.equals("unknown", true) }
                            ?: effectiveComposer ?: track.musicDirectorHint
                        val newLang = o.optString("language", "").trim()
                            .takeIf { it in listOf("Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English") }
                            ?: wikiMeta.language
                        val rawQ = if (snappedEntry != null && !rawAiTitle.equals(newTitle, true)) {
                            listOf(newTitle, newAlbum).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.joinToString(" ")
                        } else {
                            o.optString("searchQuery", "").trim()
                                .ifBlank { listOf(newTitle, newAlbum).filter { it.isNotBlank() }.joinToString(" ") }
                        }
                        val cleanQ = rawQ.replace(Regex("""\b(${Regex.escape(newAlbum)})\s+\1\b""", RegexOption.IGNORE_CASE), "$1").trim()
                        val note = o.optString("note", "").trim()
                        val updated = track.copy(
                            title = newTitle,
                            artist = newArtist,
                            album = newAlbum,
                            year = newYear,
                            genre = newLang ?: track.genre,
                            musicDirectorHint = newDir
                        )
                        val changed = updated.title != track.title ||
                            updated.artist != track.artist ||
                            updated.album != track.album ||
                            updated.year != track.year ||
                            updated.musicDirectorHint != track.musicDirectorHint ||
                            !cleanQ.equals(qText, ignoreCase = true)
                        val headline = describeTitleFix(cleanInputTitle, newTitle)
                        val summary = buildString {
                            append(headline)
                            if (newAlbum.isNotBlank()) append(" · $newAlbum")
                            if (newYear != null) append(" ($newYear)")
                            append(formatSourcesTag(true, snappedEntry ?: bestEntry))
                            if (note.isNotBlank() && note.length <= 72) append("\n$note")
                        }
                        VerifiedTrackResult(
                            correctedTrack = updated,
                            language = newLang,
                            searchQuery = cleanQ,
                            summary = summary,
                            changed = changed,
                            usedAi = true
                        )
                    }.getOrElse { ex ->
                        lastAiErrRef.set("AI ${ex.javaClass.simpleName}")
                        null
                    }
                }
                if (parsed != null) return parsed
            }
            if (lastAiErrRef.get() == null) lastAiErrRef.set("AI timed out")
        }
        val lastAiErr = lastAiErrRef.get()

        // High-accuracy Wikipedia + MusicBrainz fallback (NEVER discarded on AI timeout!)
        val finalTitle = bestEntry?.title ?: cleanInputTitle
        val finalSingers = bestEntry?.singers?.takeIf { it.isNotBlank() } ?: track.artist
        val finalDir = effectiveComposer ?: track.musicDirectorHint
        val finalYear = effectiveYear ?: track.year
        val finalLang = wikiMeta.language?.takeIf { it in listOf("Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English") }
        val updated = track.copy(
            title = finalTitle,
            artist = finalSingers,
            album = cleanAlbum.ifBlank { track.album },
            year = finalYear,
            genre = finalLang ?: track.genre,
            musicDirectorHint = finalDir
        )
        val newQuery = listOf(finalTitle, cleanAlbum)
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .joinToString(" ")
        val changed = updated != track || !newQuery.equals(userQuery.trim(), ignoreCase = true)
        val srcTag = formatSourcesTag(false, bestEntry)
        val summary = when {
            bestEntry != null -> {
                val head = describeTitleFix(cleanInputTitle, finalTitle)
                "$head${if (cleanAlbum.isNotBlank()) " · $cleanAlbum" else ""}${finalYear?.let { " ($it)" } ?: ""}$srcTag"
            }
            phase1HadData ->
                "Verified: $finalTitle${if (cleanAlbum.isNotBlank()) " · $cleanAlbum" else ""}${finalYear?.let { " ($it)" } ?: ""}$srcTag${lastAiErr?.let { "\n($it)" } ?: ""}"
            geminiApiKey.isBlank() ->
                "Add a Gemini key in Settings for lyric/alternate-title matching."
            lastAiErr != null ->
                "Could not verify automatically ($lastAiErr) — retry or edit manually."
            else ->
                "Could not verify automatically — retry or edit manually."
        }
        return VerifiedTrackResult(
            correctedTrack = updated,
            language = finalLang,
            searchQuery = newQuery,
            summary = summary,
            changed = changed,
            usedAi = false
        )
    }

    private fun silentAiPickBestAlbumId(
        movie: PersonMovie,
        personHint: String?,
        candidates: List<GlobalAlbum>,
        apiKey: String,
        selectedModel: String
    ): Long? {
        if (apiKey.isBlank() || candidates.size < 2) return null
        val model = if (selectedModel.isNotBlank() && selectedModel != SmartMetadataScanner.MODEL_AUTO) {
            selectedModel
        } else SmartMetadataScanner.FREE_GEMINI_MODELS.first()
        return runCatching {
            val listText = candidates.take(6).joinToString("\n") {
                "${it.collectionId} | ${it.name} | ${it.artist} | ${it.year ?: "?"} | ${it.genre} | ${it.trackCount} tracks"
            }
            val prompt = "Pick the EXACT official movie soundtrack collectionId for the movie \"${movie.title}\" (${movie.year ?: "?"}, ${movie.language.ifBlank { "Indian" }}, associated person: ${personHint ?: "unknown"}). Do NOT pick a song from a different movie, a dubbed wrong-language version, or a compilation. Return ONLY the numeric collectionId or 0.\n$listText"
            val payload = JSONObject().apply {
                put("contents", org.json.JSONArray().put(JSONObject().apply {
                    put("parts", org.json.JSONArray().put(JSONObject().put("text", prompt)))
                }))
            }.toString()
            val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${enc(apiKey.trim())}").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 4000; readTimeout = 6000
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching null }
            val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val text = JSONObject(resp).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                ?.optString("text", "").orEmpty()
            val id = Regex("""(\d{6,})""").find(text)?.groupValues?.getOrNull(1)?.toLongOrNull()
            id?.takeIf { picked -> candidates.any { it.collectionId == picked } }
        }.getOrNull()
    }

    private fun fetchWikipediaSoundtrackTitles(movie: PersonMovie): List<String> =
        fetchWikipediaMovieMeta(movie).trackTitles

    private val movieArtUrlCache = mutableMapOf<String, String>()
    private val movieArtSem = Semaphore(3)

    /**
     * Fast cached artwork resolver for each visible movie row:
     * Strict iTunes album match (with composer/year verification) -> Wikipedia poster fallback
     * (tries "<title> (<year> film)", "<title> (<lang> film)", "<title> (soundtrack)", "<title> (film)", "<title>").
     */
    suspend fun fetchMovieArtworkUrl(movie: PersonMovie, directorHint: String? = null): String? {
        val key = "${movie.title.lowercase()}|${movie.year ?: 0}|${directorHint.orEmpty().lowercase()}"
        synchronized(movieArtUrlCache) { movieArtUrlCache[key] }?.let { return it.ifBlank { null } }

        val url = runOnPool<String?>(artNetExecutor, 6_500L, null) {
            val normMovie = normalizeAlbumTitleForStrictMatch(movie.title)
            val searchTerms = listOfNotNull(
                if (!directorHint.isNullOrBlank()) "${movie.title} $directorHint"
                else if (movie.language.isNotBlank()) "${movie.title} ${movie.language}"
                else if (movie.year != null) "${movie.title} ${movie.year}"
                else null,
                movie.title
            ).distinct()
            var found: String? = null
            for (q in searchTerms) {
                val hits = queryItunesAlbums(q, limit = 8, country = "IN")
                val validHits = hits.filter { a ->
                    if (MassifyCatalogIndex.isLikelyCoverOrKaraoke(a.name, "", a.artist)) return@filter false
                    val titleOk = strictMovieTitleMatches(a.name, normMovie)
                    val yearOk = movie.year == null || a.year == null || a.year >= movie.year - 1
                    val albLang = detectCanonicalLang("${a.genre} ${a.name}")
                    val langOk = movie.language.isBlank() || albLang.isBlank() || albLang.equals(movie.language, ignoreCase = true)
                    titleOk && yearOk && langOk && !a.artworkUrl.isNullOrBlank()
                }.sortedByDescending { a ->
                    var sc = 0
                    if (albumArtistMatchesDirector(a.artist, directorHint)) sc += 20
                    if (movie.language.isNotBlank() && detectCanonicalLang("${a.genre} ${a.name}").equals(movie.language, true)) sc += 15
                    if (movie.year != null && a.year != null && kotlin.math.abs(a.year - movie.year) <= 1) sc += 10
                    if (a.trackCount >= 3 && !a.name.contains("single", true)) sc += 8
                    sc
                }
                found = validHits.firstOrNull()?.artworkUrl
                if (!found.isNullOrBlank()) break
            }

            if (found.isNullOrBlank()) {
                val wikiTitles = listOfNotNull(
                    movie.year?.let { "${movie.title} ($it film)" },
                    "${movie.title} (film)"
                ).distinct()
                for (wt in wikiTitles) {
                    val img = fetchWikipediaPortraitUrl(wt)
                    if (!img.isNullOrBlank()) {
                        found = img
                        break
                    }
                }
            }
            found
        }
        synchronized(movieArtUrlCache) { movieArtUrlCache[key] = url.orEmpty() }
        return url
    }

    /**
     * Fetches ONLY independent/non-film Album Songs & Singles for a Music Director
     * (e.g., Sai Abhyankkar's "Katchi Sera", "Aasa Kooda"; A. R. Rahman's "Vande Mataram", "Raunaq"; Anirudh's singles!).
     */
    /**
     * Fetches the COMPLETE Apple Music album catalog for ANY artist, singer, band, or composer:
     *  1. Resolves Apple Music `artistId` (`entity=musicArtist`) and fetches up to 200 official albums (`lookup?entity=album&limit=200`).
     *  2. Also fetches up to 200 songs sung by the artist (`entity=song&attribute=artistTerm&limit=200`) and extracts unique
     *     movie/compilation soundtrack albums so songs where the artist is a guest/playback singer appear too!
     */
    private fun fetchArtistAllAlbumsSync(
        artistName: String,
        errorsOut: MutableList<String>? = null,
        officialOstKeysOut: MutableSet<String>? = null
    ): List<PersonMovie> {
        val clean = artistName.trim()
        if (clean.length < 2) return emptyList()
        val normTarget = NON_ALNUM_REGEX.replace(clean.lowercase(), "")
        val artistId: Long? = runCatching {
            for (country in listOf("IN", null)) {
                val cParam = if (country != null) "&country=$country" else ""
                val url = "https://itunes.apple.com/search?term=${enc(clean)}&entity=musicArtist&limit=5$cParam"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000; readTimeout = 5500
                    setRequestProperty("User-Agent", "AppleMusicOffline/2.2")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    errorsOut?.add("Apple HTTP $code")
                    continue
                }
                val arr = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }).optJSONArray("results")
                conn.disconnect()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val nm = NON_ALNUM_REGEX.replace(o.optString("artistName").lowercase(), "")
                        if (nm == normTarget || nm.contains(normTarget) || (normTarget.length >= 5 && normTarget.contains(nm))) {
                            val id = o.optLong("artistId", 0L)
                            if (id > 0L) return@runCatching id
                        }
                    }
                }
            }
            null
        }.getOrNull()

        val resultMap = linkedMapOf<String, PersonMovie>()
        fun ingestAlbumJson(o: JSONObject) {
            val rawAlb = o.optString("collectionName").trim()
            if (rawAlb.isBlank()) return
            val artRaw = o.optString("artistName").trim()
            val trkCount = o.optInt("trackCount", 0)
            if (o.optString("wrapperType") == "collection" && trkCount > 24) return
            if (isUnwantedPlaylistOrJunk(rawAlb, artRaw) || isArtistBrandedPlaylist(rawAlb, clean)) return
            val cleanAlb = SmartMetadataScanner.cleanMovieName(rawAlb).ifBlank { rawAlb }
            val k = NON_ALNUM_REGEX.replace(cleanAlb.lowercase(), "")
            if (k.length < 2) return
            if (rawAlb.contains("motion picture soundtrack", true) || rawAlb.contains("original soundtrack", true)) {
                officialOstKeysOut?.add(k)
            }
            val colId = o.optLong("collectionId", 0L).takeIf { it > 0L }
            val year = o.optString("releaseDate").take(4).toIntOrNull()?.takeIf { it in 1940..2030 }
            val genre = o.optString("primaryGenreName").trim()
            val art = o.optString("artworkUrl100").trim().takeIf { it.isNotBlank() }?.replace("100x100bb", "600x600bb")
            val lang = detectLangFromText("$genre $rawAlb")
            val prev = resultMap[k]
            if (prev == null || (prev.collectionId == null && colId != null) || (prev.year == null && year != null)) {
                resultMap[k] = PersonMovie(
                    title = cleanAlb,
                    year = year ?: prev?.year,
                    language = lang.ifBlank { prev?.language.orEmpty() },
                    collectionId = colId ?: prev?.collectionId,
                    artworkUrl = art ?: prev?.artworkUrl
                )
            }
        }
        if (artistId != null) {
            runCatching {
                val url = "https://itunes.apple.com/lookup?id=$artistId&entity=album&limit=200&country=IN"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000; readTimeout = 6000
                    setRequestProperty("User-Agent", "AppleMusicOffline/2.2")
                }
                if (conn.responseCode in 200..299) {
                    val arr = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }).optJSONArray("results")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            if (o.optString("wrapperType") == "collection") ingestAlbumJson(o)
                        }
                    }
                }
                conn.disconnect()
            }.onFailure { errorsOut?.add("Apple lookup ${it.javaClass.simpleName}") }
        }
        runCatching {
            val url = "https://itunes.apple.com/search?term=${enc(clean)}&entity=song&attribute=artistTerm&limit=200&country=IN"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000; readTimeout = 6000
                setRequestProperty("User-Agent", "AppleMusicOffline/2.2")
            }
            if (conn.responseCode in 200..299) {
                val arr = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }).optJSONArray("results")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val artName = NON_ALNUM_REGEX.replace(o.optString("artistName").lowercase(), "")
                        if (artName.contains(normTarget) || (normTarget.length >= 5 && normTarget.contains(artName))) {
                            ingestAlbumJson(o)
                        }
                    }
                }
            }
            conn.disconnect()
        }.onFailure { errorsOut?.add("Apple songs ${it.javaClass.simpleName}") }
        return resultMap.values.toList()
    }

    suspend fun fetchArtistAllAlbumsViaAppleMusic(artistName: String): List<PersonMovie> = withContext(Dispatchers.IO) {
        val clean = artistName.trim()
        if (clean.length < 2) return@withContext emptyList()
        val normTarget = clean.lowercase().replace(Regex("""[^a-z0-9]"""), "")

        val artistId: Long? = runCatching {
            for (country in listOf("IN", null)) {
                val cParam = if (country != null) "&country=$country" else ""
                val url = "https://itunes.apple.com/search?term=${enc(clean)}&entity=musicArtist&limit=5$cParam"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3500; readTimeout = 5000
                    setRequestProperty("User-Agent", "AppleMusicOffline/1.5")
                }
                if (conn.responseCode !in 200..299) { conn.disconnect(); continue }
                val arr = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("results")
                conn.disconnect()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val nm = o.optString("artistName").lowercase().replace(Regex("""[^a-z0-9]"""), "")
                        if (nm == normTarget || nm.contains(normTarget) || (normTarget.length >= 5 && normTarget.contains(nm))) {
                            val id = o.optLong("artistId", 0L)
                            if (id > 0L) return@runCatching id
                        }
                    }
                }
            }
            null
        }.getOrNull()

        val resultMap = linkedMapOf<String, PersonMovie>()
        fun ingestAlbumJson(o: org.json.JSONObject) {
            val rawAlb = o.optString("collectionName").trim()
            if (rawAlb.isBlank()) return
            val cleanAlb = SmartMetadataScanner.cleanMovieName(rawAlb).ifBlank { rawAlb }
            val k = cleanAlb.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            if (k.length < 2) return
            val colId = o.optLong("collectionId", 0L).takeIf { it > 0L }
            val year = o.optString("releaseDate").take(4).toIntOrNull()?.takeIf { it in 1940..2030 }
            val genre = o.optString("primaryGenreName").trim()
            val art = o.optString("artworkUrl100").trim()
                .takeIf { it.isNotBlank() }
                ?.replace("100x100bb", "600x600bb")
            val lang = detectLangFromText("$genre $rawAlb")
            val prev = resultMap[k]
            if (prev == null || (prev.collectionId == null && colId != null) || (prev.year == null && year != null)) {
                resultMap[k] = PersonMovie(
                    title = cleanAlb,
                    year = year ?: prev?.year,
                    language = lang.ifBlank { prev?.language.orEmpty() },
                    collectionId = colId ?: prev?.collectionId,
                    artworkUrl = art ?: prev?.artworkUrl
                )
            }
        }

        coroutineScope {
            val lookupJob = async(Dispatchers.IO) {
                if (artistId == null) return@async emptyList<org.json.JSONObject>()
                runCatching {
                    val out = mutableListOf<org.json.JSONObject>()
                    val url = "https://itunes.apple.com/lookup?id=$artistId&entity=album&limit=200&country=IN"
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3500; readTimeout = 5500
                        setRequestProperty("User-Agent", "AppleMusicOffline/1.5")
                    }
                    if (conn.responseCode in 200..299) {
                        val arr = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("results")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val o = arr.optJSONObject(i) ?: continue
                                if (o.optString("wrapperType") == "collection") out.add(o)
                            }
                        }
                    }
                    conn.disconnect()
                    out
                }.getOrDefault(emptyList())
            }
            val songsJob = async(Dispatchers.IO) {
                runCatching {
                    val out = mutableListOf<org.json.JSONObject>()
                    val url = "https://itunes.apple.com/search?term=${enc(clean)}&entity=song&attribute=artistTerm&limit=200&country=IN"
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3500; readTimeout = 5500
                        setRequestProperty("User-Agent", "AppleMusicOffline/1.5")
                    }
                    if (conn.responseCode in 200..299) {
                        val arr = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optJSONArray("results")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val o = arr.optJSONObject(i) ?: continue
                                val artName = o.optString("artistName").lowercase().replace(Regex("""[^a-z0-9]"""), "")
                                if (artName.contains(normTarget) || (normTarget.length >= 5 && normTarget.contains(artName))) {
                                    out.add(o)
                                }
                            }
                        }
                    }
                    conn.disconnect()
                    out
                }.getOrDefault(emptyList())
            }
            lookupJob.await().forEach { ingestAlbumJson(it) }
            songsJob.await().forEach { ingestAlbumJson(it) }
        }
        resultMap.values.toList()
    }

    suspend fun fetchDirectorNonFilmAlbums(directorName: String): List<GlobalTrack> {
        val cacheKey = directorName.lowercase().trim()
        nonFilmCache[cacheKey]?.takeIf { it.isNotEmpty() }?.let { return it }
        val result = runOnPool(
            executor = personNetExecutor,
            timeoutMs = 9_500L,
            fallback = emptyList()
        ) {
            // Fire song searches AND artistId lookup concurrently so slow artistId resolution never blocks results!
            val singleFut = runCatching {
                personNetExecutor.submit<List<GlobalTrack>> {
                    queryItunesSongs("$directorName Single", limit = 60, country = "IN", directorHint = directorName)
                }
            }.getOrNull()
            val allFut = runCatching {
                personNetExecutor.submit<List<GlobalTrack>> {
                    queryItunesSongs(directorName, limit = 100, country = "IN", directorHint = directorName)
                }
            }.getOrNull()
            val idsFut = runCatching {
                personNetExecutor.submit<List<Long>> { findArtistIds(directorName) }
            }.getOrNull()

            val artistIds = idsFut?.let { runCatching { it.get(4, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList()) }.orEmpty()
            val lookupFuts = artistIds.take(2).mapNotNull { aid ->
                runCatching {
                    personNetExecutor.submit<List<GlobalTrack>> {
                        lookupArtistEntities(aid, "song", 120, "IN", directorName)
                    }
                }.getOrNull()
            }

            val rawTracks = (listOfNotNull(singleFut, allFut) + lookupFuts).flatMap { f ->
                runCatching { f.get(5, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList())
            }
            rawTracks
                .filter { t ->
                    val isOwn = trackMatchesDirector(t, directorName)
                    val albLower = t.album.lowercase()
                    val looksNonFilm = albLower.contains("single") ||
                        albLower.contains("ep") ||
                        albLower == t.title.lowercase() ||
                        albLower.contains("vande mataram") ||
                        albLower.contains("connections") ||
                        albLower.contains("raunaq") ||
                        albLower.contains("jana gana mana") ||
                        albLower.contains("album") ||
                        (!albLower.contains("motion picture") && !albLower.contains("soundtrack") && !albLower.contains("original score") && !albLower.contains("bgm"))
                    isOwn && looksNonFilm
                }
                .distinctBy { dedupSongKey(it) }
                .sortedWith(compareByDescending<GlobalTrack> { it.year ?: 0 }.thenBy { it.title.lowercase() })
        }
        if (result.isNotEmpty()) nonFilmCache[cacheKey] = result
        return result
    }

    private fun parseWikipediaMoviesPage(
        page: String,
        isActor: Boolean,
        errorsOut: MutableList<String>? = null
    ): List<PersonMovie> {
        val url = "https://en.wikipedia.org/w/api.php?action=query&titles=${enc(page)}&redirects=1&prop=revisions&rvprop=content&rvslots=main&format=json"
        val json = wikiHttpGetJson(url, errorsOut) ?: return emptyList()
        return try {
        val pages = json.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val k = pages.keys().asSequence().firstOrNull() ?: return emptyList()
        val wikitext = pages.optJSONObject(k)
            ?.optJSONArray("revisions")?.optJSONObject(0)
            ?.optJSONObject("slots")?.optJSONObject("main")
            ?.optString("*").orEmpty()
        if (wikitext.length < 200) return emptyList()

        // NEVER stop at "Original soundtracks"! Only skip non-movie end sections.
        val stopSections = setOf(
            "references", "external links", "see also", "awards", "awards and nominations",
            "bibliography", "notes", "further reading", "television", "other works",
            "live performances", "concerts", "as playback singer", "as lyricist",
            "as producer", "as writer", "singles", "music videos"
        )
        val found = linkedMapOf<String, PersonMovie>()
        val headingRegex = WIKI_HEADING_REGEX
        val movieItalicLinkRegex = WIKI_ITALIC_LINK_REGEX
        val scopeRowLinkRegex = WIKI_SCOPE_ROW_LINK_REGEX
        val inlineYearRegex = WIKI_INLINE_YEAR_REGEX
        val rowspanRegex = WIKI_ROWSPAN_REGEX
        val bareYearRegex = WIKI_BARE_YEAR_REGEX
        val langNames = WIKI_LANG_NAMES

        var currentSectionLang = ""
        var inIgnoredSection = false

        // Infer default primary cinema language from intro lead (fixes Vijay/Ajith/Suriya/etc.
        // filmography tables that don't repeat a "Tamil" column on every row!)
        val leadText = wikitext.take(2500).lowercase()
        val defaultLeadLang = when {
            leadText.contains("tamil cinema") || leadText.contains("tamil films") || leadText.contains("tamil actor") || leadText.contains("tamil actress") -> "Tamil"
            leadText.contains("telugu cinema") || leadText.contains("telugu films") || leadText.contains("telugu actor") || leadText.contains("telugu actress") -> "Telugu"
            leadText.contains("malayalam cinema") || leadText.contains("malayalam films") || leadText.contains("malayalam actor") || leadText.contains("malayalam actress") -> "Malayalam"
            leadText.contains("kannada cinema") || leadText.contains("kannada films") || leadText.contains("kannada actor") || leadText.contains("kannada actress") -> "Kannada"
            leadText.contains("hindi cinema") || leadText.contains("hindi films") || leadText.contains("bollywood") -> "Hindi"
            else -> ""
        }

        // Proper rowspan tracking fixes A. R. Rahman's rowspan="8" | Tamil tables AND Vijay's rowspan="5" | 1996 tables!
        var rowspanYear: Int? = null
        var rowspanYearLeft = 0
        var rowspanLang = ""
        var rowspanLangLeft = 0

        val rowLines = mutableListOf<String>()

        fun processRow(lines: List<String>) {
            if (lines.isEmpty() || inIgnoredSection) return
            val fullRow = lines.joinToString(" || ")
            // Skip table openers and column-header rows (scope="col"), NOT movie rows (!scope="row")!
            if (fullRow.contains("{|") || fullRow.contains("scope=\"col\"", ignoreCase = true) || fullRow.contains("scope=col", ignoreCase = true)) return

            val yrCells = fullRow.split("||")
            var rowYear: Int? = if (rowspanYearLeft > 0) rowspanYear else null
            var rowLang: String = if (rowspanLangLeft > 0) rowspanLang else ""
            var matchedYearSpan = false
            var matchedLangSpan = false

            for (rawCell in yrCells) {
                val cell = rawCell.trim()
                val cellLower = cell.lowercase()
                val spanCount = rowspanRegex.find(cell)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1

                if (!cellLower.contains("http") && !cellLower.contains("cite ") && !cellLower.contains("scope=") && rowYear == null) {
                    val stripped = cell.replace(WIKI_STRIP_ROWSPAN_REGEX, "").trim()
                    val ym = bareYearRegex.find(if (cell.contains("rowspan", true)) stripped else cell)
                    val y = ym?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (y != null && y in 1950..2030) {
                        rowYear = y
                        if (spanCount > 1) {
                            rowspanYear = y
                            rowspanYearLeft = spanCount
                            matchedYearSpan = true
                        }
                    }
                }

                if (!cellLower.contains("http") && !cellLower.contains("cite ") && !cellLower.contains("ref>") && !cellLower.contains("director") && !cellLower.contains("scope=")) {
                    val cellTextOnly = cell.replace(WIKI_STRIP_ROWSPAN_REGEX, "")
                        .replace(WIKI_LANG_LINK_REGEX, "$1")
                        .trim(' ', '|', '\t', '.')
                    val matchedLang = langNames.firstOrNull { l ->
                        cellTextOnly.equals(l, ignoreCase = true) ||
                            ((WIKI_LANG_WORD_REGEXES[l]?.containsMatchIn(cellTextOnly.lowercase()) == true) && cellTextOnly.length <= 24)
                    }
                    if (matchedLang != null) {
                        rowLang = matchedLang
                        if (spanCount > 1) {
                            rowspanLang = matchedLang
                            rowspanLangLeft = spanCount
                            matchedLangSpan = true
                        }
                    }
                }
            }

            if (!matchedYearSpan && rowspanYearLeft > 0) rowspanYearLeft--
            if (!matchedLangSpan && rowspanLangLeft > 0) rowspanLangLeft--

            val links = buildList {
                movieItalicLinkRegex.findAll(fullRow).forEach { add(it.groupValues[1]) }
                if (isEmpty()) scopeRowLinkRegex.findAll(fullRow).forEach { add(it.groupValues[1]) }
            }
            for (linkTarget in links) {
                val trimmedTarget = linkTarget.trim()
                val inlineYear = inlineYearRegex.find(trimmedTarget)?.groupValues?.getOrNull(1)?.toIntOrNull()
                val raw = trimmedTarget
                    .replace(WIKI_STRIP_YEAR_PAREN_REGEX, "")
                    .replace(WIKI_STRIP_TAG_PAREN_REGEX, "")
                    .trim()
                val lower = raw.lowercase()
                if (raw.length !in 2..48 ||
                    lower in WIKI_BANNED_SET ||
                    lower.contains("award") ||
                    lower.contains("times of india") ||
                    lower.contains("the hindu") ||
                    lower.contains("filmography") ||
                    lower.contains("discography") ||
                    lower.contains("wikipedia") ||
                    lower.startsWith("list of") ||
                    lower.startsWith("category:") ||
                    lower.startsWith("file:")
                ) continue

                val finalYr = inlineYear ?: rowYear
                val finalLang = detectLangFromText(trimmedTarget)
                    .ifBlank { rowLang }
                    .ifBlank { currentSectionLang }
                    .ifBlank { defaultLeadLang }
                val key = lower.replace(Regex("""[^a-z0-9]"""), "")
                val existing = found[key]
                if (existing == null ||
                    (existing.year == null && finalYr != null) ||
                    (existing.language.isBlank() && finalLang.isNotBlank())
                ) {
                    found[key] = PersonMovie(raw, finalYr, finalLang)
                }
            }
        }

        for (rawLine in wikitext.lineSequence()) {
            val line = rawLine.trim()
            val hm = headingRegex.find(line)
            if (hm != null) {
                processRow(rowLines); rowLines.clear()
                rowspanYearLeft = 0; rowspanLangLeft = 0
                val hText = hm.groupValues[1].trim()
                val hLower = hText.lowercase()
                inIgnoredSection = stopSections.any { hLower == it || hLower.contains("reference") || hLower.contains("award") || hLower.contains("external link") || hLower.contains("see also") }
                val secLang = langNames.firstOrNull { hText.contains(it, ignoreCase = true) }
                if (secLang != null) currentSectionLang = secLang
                continue
            }
            if (line.startsWith("|-") || line.startsWith("|}")) {
                processRow(rowLines); rowLines.clear()
                if (line.startsWith("|}")) {
                    rowspanYearLeft = 0; rowspanLangLeft = 0
                }
                continue
            }
            // Include BOTH data cells ("| ...") AND featured-list row headers with ANY attribute before scope="row"
            // (fixes Rashmika Mandanna & others whose Wikipedia tables use `! align="left" scope="row" | ''[[Movie]]''`!)
            val isRowHeader = WIKI_ROW_HEADER_REGEX.containsMatchIn(line) ||
                (line.startsWith("!") && !line.contains("scope=\"col\"", true) && !line.contains("scope=col", true) && line.contains("''[["))
            if (!inIgnoredSection && (line.startsWith("|") || isRowHeader)) {
                rowLines.add(line.removePrefix("|").trim())
            }
        }
        processRow(rowLines)

        // Keep ALL valid movies (don't discard rows whose year lived in a different column/rowspan!)
        found.values.toList()
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (errorsOut != null) {
                synchronized(errorsOut) { if (errorsOut.size < 4) errorsOut.add("Parse: ${e.javaClass.simpleName}") }
            }
            emptyList()
        }
    }

    private fun detectLangFromCell(line: String, langs: List<String>): String {
        val clean = line.lowercase()
        if (clean.contains("[[") && !clean.contains("film") && !clean.contains("language") && clean.length > 60) return ""
        return langs.firstOrNull { l ->
            Regex("""(?:\|\s*|\[\[\s*)${l.lowercase()}(?:\s+language)?(?:\s*\]\]|\s*\||\s*$)""", RegexOption.IGNORE_CASE)
                .containsMatchIn(clean)
        }.orEmpty()
    }

    private fun detectLangFromText(text: String): String {
        val lower = text.lowercase()
        return when {
            lower.contains("tamil") -> "Tamil"
            lower.contains("telugu") -> "Telugu"
            lower.contains("malayalam") -> "Malayalam"
            lower.contains("kannada") -> "Kannada"
            lower.contains("hindi") -> "Hindi"
            lower.contains("english") -> "English"
            else -> ""
        }
    }

    private val directorCatalogCache = mutableMapOf<String, List<GlobalTrack>>()

    /**
     * Checks whether a track genuinely belongs to [directorName] (prevents Apple's search padding
     * from injecting hundreds of unrelated movies into newer composers like Sai Abhyankkar!).
     */
    private fun trackMatchesDirector(track: GlobalTrack, directorName: String): Boolean {
        val artistNorm = track.artist.lowercase().replace(Regex("""[^a-z0-9\s]"""), " ")
        val dirNorm = directorName.lowercase().replace(Regex("""[^a-z0-9\s]"""), " ").trim()
        if (dirNorm.isBlank()) return true
        val dirCompact = dirNorm.replace(" ", "")
        val artistCompact = artistNorm.replace(" ", "")
        if (artistCompact.contains(dirCompact)) return true
        // Require matching key words (e.g. "Sai Abhyankkar" -> both "sai" and "abhyankkar", or distinctive surname >= 6 chars)
        val tokens = dirNorm.split(" ").filter { it.length >= 3 }
        if (tokens.size >= 2) {
            val allMatch = tokens.all { artistNorm.contains(it) }
            if (allMatch) return true
            val surname = tokens.last()
            if (surname.length >= 6 && artistNorm.contains(surname)) return true
        }
        return false
    }

    /**
     * Smart song-level dedup key: collapses identical songs across Singles, Movie Soundtracks,
     * and Compilation albums (keeping the richer Soundtrack/Album version) while preserving
     * distinct language/remix versions.
     */
    private fun dedupSongKey(track: GlobalTrack): String {
        val normTitle = SmartMetadataScanner.cleanSongTitleOnly(track.title)
            .lowercase()
            .replace(Regex("""[^a-z0-9]"""), "")
        val langTag = when {
            track.genre.contains("tamil", true) || track.album.contains("tamil", true) || track.title.contains("tamil", true) -> "ta"
            track.genre.contains("telugu", true) || track.album.contains("telugu", true) || track.title.contains("telugu", true) -> "te"
            track.genre.contains("hindi", true) || track.album.contains("hindi", true) || track.title.contains("hindi", true) -> "hi"
            track.genre.contains("malayalam", true) || track.album.contains("malayalam", true) || track.title.contains("malayalam", true) -> "ml"
            track.genre.contains("kannada", true) || track.album.contains("kannada", true) || track.title.contains("kannada", true) -> "kn"
            else -> ""
        }
        return "$normTitle|$langTag"
    }

    private fun isBetterVersion(candidate: GlobalTrack, existing: GlobalTrack): Boolean {
        val cSingle = candidate.album.contains("single", true)
        val eSingle = existing.album.contains("single", true)
        if (!cSingle && eSingle) return true
        if (candidate.previewUrl != null && existing.previewUrl == null) return true
        if ((candidate.year ?: 0) > 0 && (existing.year ?: 0) == 0) return true
        return false
    }

    /**
     * Deep progressive Music Director catalog fetcher (STRICTLY filtered & deduplicated!):
     * Only keeps songs belonging to the verified artistId OR genuinely credited to [directorName],
     * eliminating Apple Search padding (e.g., Sai Abhyankkar inflating from real catalog to 1,821!).
     */
    suspend fun fetchSongsByDirectorProgressive(
        directorName: String,
        forceRefresh: Boolean = false,
        onProgress: suspend (tracks: List<GlobalTrack>, status: String) -> Unit
    ): List<GlobalTrack> = withContext(Dispatchers.IO) {
        val cacheKey = directorName.lowercase().trim()
        if (!forceRefresh) {
            directorCatalogCache[cacheKey]?.takeIf { it.isNotEmpty() }?.let { cached ->
                onProgress(cached, "${cached.size} songs")
                return@withContext cached
            }
        }

        val mapByKey = linkedMapOf<String, GlobalTrack>()
        val seenIds = mutableSetOf<Long>()
        val mutex = Mutex()

        suspend fun mergeTracks(incoming: List<GlobalTrack>, alreadyVerifiedByArtistId: Boolean): Int {
            if (incoming.isEmpty()) return mapByKey.size
            return mutex.withLock {
                for (t in incoming) {
                    if (!seenIds.add(t.trackId)) continue
                    if (!alreadyVerifiedByArtistId && !trackMatchesDirector(t, directorName)) continue
                    val key = dedupSongKey(t)
                    val existing = mapByKey[key]
                    if (existing == null || isBetterVersion(t, existing)) {
                        mapByKey[key] = t
                    }
                }
                mapByKey.size
            }
        }

        fun snapshotSorted(): List<GlobalTrack> = mapByKey.values
            .sortedWith(compareByDescending<GlobalTrack> { it.year ?: 0 }.thenBy { it.title.lowercase() })

        // STAGE 1: Find STRICT official iTunes artistId(s) + top 200 direct songs
        val artistIds = findArtistIds(directorName)
        val verifiedAlbumIds = mutableSetOf<Long>()
        val searchedAlbumIds = mutableSetOf<Long>()
        coroutineScope {
            val verifiedJobs = artistIds.take(2).flatMap { aid ->
                listOf(
                    async { lookupArtistEntities(aid, "song", 200, "IN", directorName) },
                    async { lookupArtistEntities(aid, "song", 200, "US", directorName) }
                )
            }
            val searchJobs = listOf(
                async { queryItunesSongs(directorName, limit = 200, country = "IN", directorHint = directorName) },
                async { queryItunesSongs(directorName, limit = 200, country = "US", directorHint = directorName) }
            )
            val vTracks = verifiedJobs.awaitAll().flatten()
            vTracks.forEach { if (it.collectionId > 0L) verifiedAlbumIds.add(it.collectionId) }
            // Still verify trackMatchesDirector so compilation/guest tracks don't pollute composer playlists!
            mergeTracks(vTracks, alreadyVerifiedByArtistId = false)

            val sTracks = searchJobs.awaitAll().flatten().filter { trackMatchesDirector(it, directorName) }
            sTracks.forEach { if (it.collectionId > 0L) searchedAlbumIds.add(it.collectionId) }
            mergeTracks(sTracks, alreadyVerifiedByArtistId = false)
        }
        onProgress(snapshotSorted(), "Loading catalog… ${mapByKey.size} songs")

        // STAGE 2: Discover ALL albums from verified artistId(s) ONLY (prevents unrelated movie spam!)
        coroutineScope {
            val jobs = artistIds.take(2).flatMap { aid ->
                listOf(
                    async { lookupArtistAlbumIds(aid, limit = 200, country = "IN") },
                    async { lookupArtistAlbumIds(aid, limit = 200, country = "US") }
                )
            }
            jobs.awaitAll().forEach { ids -> verifiedAlbumIds.addAll(ids) }
        }
        val onlyVerifiedAlbums = verifiedAlbumIds.toList()
        val extraSearchAlbums = (searchedAlbumIds - verifiedAlbumIds).toList()

        // Batch-lookup albums — ALWAYS verify trackMatchesDirector so compilation albums
        // (like "Tamil Hits 2023" containing both A. R. Rahman and Anirudh's Jailer!) NEVER leak wrong songs!
        val sem = Semaphore(4)
        val allBatches = onlyVerifiedAlbums.chunked(15)
        var doneBatches = 0
        coroutineScope {
            allBatches.map { batch ->
                async {
                    sem.withPermit {
                        val tracks = lookupMultipleAlbumsTracks(batch, "IN", directorName)
                        val count = mergeTracks(tracks, alreadyVerifiedByArtistId = false)
                        val bDone = mutex.withLock { doneBatches++; doneBatches }
                        if (bDone % 2 == 0 || bDone == allBatches.size) {
                            onProgress(snapshotSorted(), "Loading albums ($bDone/${allBatches.size})… $count songs")
                        }
                    }
                }
            }.awaitAll()
        }

        // Batch-lookup extra search-matched albums (STRICTLY verifying artistName matches director!)
        if (extraSearchAlbums.isNotEmpty()) {
            coroutineScope {
                extraSearchAlbums.take(90).chunked(15).map { batch ->
                    async {
                        sem.withPermit {
                            val tracks = lookupMultipleAlbumsTracks(batch, "IN", directorName)
                            mergeTracks(tracks, alreadyVerifiedByArtistId = false)
                        }
                    }
                }.awaitAll()
            }
        }

        // STAGE 3: Verified multi-language sweep (strictly filtered so ONLY director's own songs enter!)
        val langSweeps = coroutineScope {
            listOf("Tamil", "Hindi", "Telugu", "Malayalam", "Kannada", "English").map { lang ->
                async {
                    sem.withPermit {
                        queryItunesSongs("$directorName $lang", limit = 150, country = "IN", directorHint = directorName)
                    }
                }
            }.awaitAll().flatten()
        }
        mergeTracks(langSweeps, alreadyVerifiedByArtistId = false)

        val finalList = snapshotSorted()
        directorCatalogCache[cacheKey] = finalList
        onProgress(finalList, "${finalList.size} songs")
        finalList
    }

    /**
     * In-memory language filter for instant switching across an already-loaded full director catalog!
     */
    fun filterDirectorCatalogByLanguage(tracks: List<GlobalTrack>, language: String): List<GlobalTrack> {
        if (language == "All" || language.isBlank()) return tracks
        val l = language.lowercase()
        return tracks.filter { t ->
            t.genre.lowercase().contains(l) ||
                t.album.lowercase().contains(l) ||
                t.title.lowercase().contains(l)
        }
    }

    private fun findArtistIds(name: String): List<Long> = runCatching {
        val url = "https://itunes.apple.com/search?term=${enc(name)}&entity=musicArtist&limit=6&country=IN"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000; readTimeout = 7000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect(); return@runCatching emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
        val normTarget = name.lowercase().replace(Regex("""[^a-z0-9]"""), "")
        val exact = mutableListOf<Long>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val aid = obj.optLong("artistId", 0L)
            val aName = obj.optString("artistName", "").lowercase().replace(Regex("""[^a-z0-9]"""), "")
            if (aid <= 0L) continue
            // STRICT exact/contains match ONLY — never include unrelated loose artists!
            if (aName == normTarget || aName.contains(normTarget) || (normTarget.length >= 6 && normTarget.contains(aName))) {
                exact.add(aid)
            }
        }
        exact.distinct()
    }.getOrDefault(emptyList())

    private fun lookupArtistEntities(
        artistId: Long,
        entity: String,
        limit: Int,
        country: String,
        directorHint: String
    ): List<GlobalTrack> = runCatching {
        val url = "https://itunes.apple.com/lookup?id=$artistId&entity=$entity&limit=$limit&country=$country"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 10_000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect(); return@runCatching emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("wrapperType") != "track") continue
                parseTrack(obj, directorHint)?.let { add(it) }
            }
        }
    }.getOrDefault(emptyList())

    private fun lookupArtistAlbumIds(artistId: Long, limit: Int, country: String): List<Long> = runCatching {
        val url = "https://itunes.apple.com/lookup?id=$artistId&entity=album&limit=$limit&country=$country"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 10_000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect(); return@runCatching emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("wrapperType") != "collection") continue
                val cid = obj.optLong("collectionId", 0L)
                if (cid > 0L) add(cid)
            }
        }
    }.getOrDefault(emptyList())

    private fun queryItunesAlbumIds(term: String, limit: Int, country: String): List<Long> = runCatching {
        val url = "https://itunes.apple.com/search?term=${enc(term)}&entity=album&limit=$limit&country=$country"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 10_000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect(); return@runCatching emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val cid = obj.optLong("collectionId", 0L)
                if (cid > 0L) add(cid)
            }
        }
    }.getOrDefault(emptyList())

    private fun lookupMultipleAlbumsTracks(
        collectionIds: List<Long>,
        country: String,
        directorHint: String
    ): List<GlobalTrack> = runCatching {
        if (collectionIds.isEmpty()) return@runCatching emptyList()
        val idsParam = collectionIds.joinToString(",")
        val url = "https://itunes.apple.com/lookup?id=$idsParam&entity=song&country=$country"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 12_000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect(); return@runCatching emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("wrapperType") != "track") continue
                parseTrack(obj, directorHint)?.let { add(it) }
            }
        }
    }.getOrDefault(emptyList())

    /**
     * Fetches songs composed/performed by a specific Music Director (convenience wrapper).
     */
    suspend fun fetchSongsByDirector(
        directorName: String,
        languageFilter: String = "All"
    ): List<GlobalTrack> = filterDirectorCatalogByLanguage(
        fetchSongsByDirectorProgressive(directorName) { _, _ -> },
        languageFilter
    )

    /**
     * Fetches all tracks in a movie/album from JioSaavn (negative collectionId) or iTunes Lookup API —
     * `Dispatchers.IO`-FREE with a hard 7.5s ceiling!
     */
    private fun fetchAlbumTracksSync(collectionId: Long, directorHint: String? = null): List<GlobalTrack> {
        if (collectionId == 0L) return emptyList()
        if (collectionId < 0L) return fetchJioSaavnAlbumTracks(collectionId, directorHint)
        return runCatching {
            val url = "https://itunes.apple.com/lookup?id=$collectionId&entity=song&country=IN"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7000
                setRequestProperty("User-Agent", "AppleMusicOffline/2.2")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@runCatching emptyList()
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optString("wrapperType") != "track") continue
                    parseTrack(obj, directorHint)?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchAlbumTracks(collectionId: Long, directorHint: String? = null): List<GlobalTrack> {
        if (collectionId == 0L) return emptyList()
        val fut = runCatching {
            personNetExecutor.submit<List<GlobalTrack>> {
                try { fetchAlbumTracksSync(collectionId, directorHint) } catch (_: Throwable) { emptyList() }
            }
        }.getOrNull() ?: return emptyList()
        val deadline = System.currentTimeMillis() + 7_500L
        while (!fut.isDone && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(40L)
        }
        return if (fut.isDone) runCatching { fut.get() }.getOrDefault(emptyList()) else {
            fut.cancel(true); emptyList()
        }
    }

    private suspend fun fetchAlbumTracksLegacyUnused(collectionId: Long, directorHint: String? = null): List<GlobalTrack> = withContext(Dispatchers.IO) {
        if (collectionId == 0L) return@withContext emptyList()
        if (collectionId < 0L) {
            return@withContext fetchJioSaavnAlbumTracks(collectionId, directorHint)
        }
        runCatching {
            val url = "https://itunes.apple.com/lookup?id=$collectionId&entity=song&country=IN"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7000
                setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@runCatching emptyList()
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
            val out = mutableListOf<GlobalTrack>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("wrapperType") != "track") continue
                parseTrack(obj, directorHint)?.let { out.add(it) }
            }
            out
        }.getOrDefault(emptyList())
    }

    /**
     * Multi-source free legal demo preview resolver:
     *  1. Apple Music IN -> US -> GB storefronts (unencrypted 30s AAC preview)
     *  2. Audius public free streaming API fallback (when Apple has no preview available)
     */
    suspend fun findApplePreviewUrl(track: GlobalTrack): String? {
        if (!track.previewUrl.isNullOrBlank()) return track.previewUrl
        return runOnPool<String?>(personNetExecutor, 7_000L, null) {
            val q = listOfNotNull(track.title, track.album.takeIf { it.isNotBlank() && !it.equals(track.title, true) }).joinToString(" ")
            val target = track.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            for (region in listOf("IN", "US", "GB")) {
                val hits = queryItunesSongs(q, limit = 8, country = region)
                val matched = hits.firstOrNull {
                    val t = it.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                    !it.previewUrl.isNullOrBlank() && (t == target || (target.length >= 4 && (t.contains(target) || target.contains(t))))
                }?.previewUrl ?: hits.firstOrNull { !it.previewUrl.isNullOrBlank() }?.previewUrl
                if (!matched.isNullOrBlank()) return@runOnPool matched
            }
            findAudiusFreeStreamUrl(track.title, track.artist)
        }
    }

    private fun findAudiusFreeStreamUrl(title: String, artist: String): String? = runCatching {
        val q = listOf(title, artist.substringBefore(",").trim()).filter { it.isNotBlank() }.joinToString(" ")
        val url = "https://discoveryprovider.audius.co/v1/tracks/search?query=${enc(q)}&app_name=AppleMusicOffline"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000; readTimeout = 7000
            setRequestProperty("Accept", "application/json")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect(); return@runCatching null
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val data = JSONObject(body).optJSONArray("data") ?: return@runCatching null
        val target = title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
        for (i in 0 until minOf(data.length(), 5)) {
            val o = data.optJSONObject(i) ?: continue
            val t = o.optString("title").lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val id = o.optString("id").trim()
            if (id.isNotBlank() && (t == target || (target.length >= 5 && (t.contains(target) || target.contains(t))))) {
                return@runCatching "https://discoveryprovider.audius.co/v1/tracks/${enc(id)}/stream?app_name=AppleMusicOffline"
            }
        }
        null
    }.getOrNull()

    private fun decodeHtmlEntities(raw: String): String =
        raw.replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun saavnCollectionId(saavnId: String): Long {
        val numeric = saavnId.trim().toLongOrNull()
        return if (numeric != null && numeric > 0L) -numeric
        else -(kotlin.math.abs(saavnId.hashCode().toLong()) + 500_000_000L)
    }

    private fun saavnTrackId(saavnId: String): Long =
        -(kotlin.math.abs(saavnId.hashCode().toLong()) + 1_000_000_000L)

    private val saavnAlbumIdLookup = java.util.concurrent.ConcurrentHashMap<Long, String>()

    private fun queryJioSaavnAlbumsPaged(
        term: String,
        page: Int = 1,
        pageSize: Int = 40,
        errorsOut: MutableList<String>? = null
    ): SaavnAlbumPage {
        var conn: HttpURLConnection? = null
        return try {
            val safePage = page.coerceAtLeast(1)
            val safeSize = pageSize.coerceIn(1, 50)
            val url = "https://www.jiosaavn.com/api.php?__call=search.getAlbumResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=${enc(term)}&p=$safePage&n=$safeSize"
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7000
                setRequestProperty("User-Agent", "Mozilla/5.0")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                errorsOut?.let { synchronized(it) { if (it.size < 6) it.add("Saavn HTTP $code") } }
                return SaavnAlbumPage(emptyList(), 0, hasMore = false)
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(body)
            val total = root.optInt("total", 0)
            val arr = root.optJSONArray("results") ?: return SaavnAlbumPage(emptyList(), total, hasMore = false)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawId = obj.optString("id", "").trim()
                    val rawTitle = decodeHtmlEntities(obj.optString("title", ""))
                    if (rawId.isBlank() || rawTitle.isBlank()) continue
                    val cid = saavnCollectionId(rawId)
                    saavnAlbumIdLookup[cid] = rawId
                    val more = obj.optJSONObject("more_info")
                    val artist = decodeHtmlEntities(
                        obj.optString("subtitle", "").ifBlank { more?.optString("music", "").orEmpty() }
                    ).ifBlank { "Various Artists" }
                    val lang = obj.optString("language", "").trim()
                        .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                        .ifBlank { "Music" }
                    val img = obj.optString("image", "").trim()
                        .replace("150x150", "500x500")
                        .replace("50x50", "500x500")
                        .takeIf { it.startsWith("http", true) }
                    add(
                        GlobalAlbum(
                            collectionId = cid,
                            name = SmartMetadataScanner.cleanMovieName(rawTitle).ifBlank { rawTitle },
                            artist = artist,
                            year = obj.optString("year", "").take(4).toIntOrNull(),
                            genre = lang,
                            trackCount = more?.optString("song_count", "0")?.toIntOrNull() ?: 0,
                            artworkUrl = img
                        )
                    )
                }
            }
            val hasMore = arr.length() >= 10 && safePage < 50 && (total <= 0 || safePage * arr.length() < total)
            SaavnAlbumPage(list, total, hasMore)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Throwable) {
            errorsOut?.let { synchronized(it) { if (it.size < 6) it.add("Saavn ${e.javaClass.simpleName}: ${e.message?.take(45).orEmpty()}") } }
            SaavnAlbumPage(emptyList(), 0, hasMore = false)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun queryJioSaavnAlbums(
        term: String,
        limit: Int,
        errorsOut: MutableList<String>? = null
    ): List<GlobalAlbum> = queryJioSaavnAlbumsPaged(term, page = 1, pageSize = limit.coerceAtMost(40), errorsOut = errorsOut).albums

    private fun queryJioSaavnSongsPaged(
        term: String,
        page: Int = 1,
        pageSize: Int = 40
    ): SaavnSongPage = runCatching {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 50)
        val url = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=${enc(term)}&p=$safePage&n=$safeSize"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 8000
            setRequestProperty("User-Agent", "Mozilla/5.0")
            setRequestProperty("Accept", "application/json")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return@runCatching SaavnSongPage(emptyList(), 0, hasMore = false)
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val root = JSONObject(body)
        val total = root.optInt("total", 0)
        val arr = root.optJSONArray("results") ?: return@runCatching SaavnSongPage(emptyList(), total, hasMore = false)
        val list = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseJioSaavnTrack(obj, null)?.let { add(it) }
            }
        }
        val hasMore = arr.length() >= 10 && safePage < 50 && (total <= 0 || safePage * arr.length() < total)
        SaavnSongPage(list, total, hasMore)
    }.getOrDefault(SaavnSongPage(emptyList(), 0, hasMore = false))

    private fun queryJioSaavnSongs(term: String, limit: Int): List<GlobalTrack> =
        queryJioSaavnSongsPaged(term, page = 1, pageSize = limit.coerceAtMost(40)).tracks

    private fun fetchJioSaavnAlbumTracks(collectionId: Long, directorHint: String?): List<GlobalTrack> = runCatching {
        val saavnId = saavnAlbumIdLookup[collectionId]
            ?: if (collectionId < 0L && collectionId > -500_000_000L) (-collectionId).toString() else return@runCatching emptyList()
        val url = "https://www.jiosaavn.com/api.php?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=web6dot0&albumid=${enc(saavnId)}"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 8000
            setRequestProperty("User-Agent", "Mozilla/5.0")
            setRequestProperty("Accept", "application/json")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return@runCatching emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val list = JSONObject(body).optJSONArray("list") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until list.length()) {
                val obj = list.optJSONObject(i) ?: continue
                parseJioSaavnTrack(obj, directorHint)?.let { add(it) }
            }
        }
    }.getOrDefault(emptyList())

    private fun parseJioSaavnTrack(obj: JSONObject, directorHint: String?): GlobalTrack? {
        val rawId = obj.optString("id", "").trim()
        val rawTitle = decodeHtmlEntities(obj.optString("title", ""))
        if (rawId.isBlank() || rawTitle.isBlank()) return null
        val more = obj.optJSONObject("more_info")
        val rawAlbumId = more?.optString("album_id", "").orEmpty().trim()
        val colId = if (rawAlbumId.isNotBlank()) {
            val id = saavnCollectionId(rawAlbumId)
            saavnAlbumIdLookup[id] = rawAlbumId
            id
        } else 0L
        val albumName = decodeHtmlEntities(more?.optString("album", "").orEmpty())
        val musicDir = decodeHtmlEntities(more?.optString("music", "").orEmpty()).takeIf { it.isNotBlank() }
        val singersArr = more?.optJSONObject("artistMap")?.optJSONArray("primary_artists")
        val artistNames = buildList {
            if (singersArr != null) {
                for (j in 0 until singersArr.length()) {
                    val nm = decodeHtmlEntities(singersArr.optJSONObject(j)?.optString("name", "").orEmpty())
                    if (nm.isNotBlank() && nm !in this) add(nm)
                }
            }
        }
        val fallbackSub = decodeHtmlEntities(obj.optString("subtitle", "").substringBefore(" - "))
        val artist = if (artistNames.isNotEmpty()) artistNames.joinToString(", ")
        else fallbackSub.ifBlank { musicDir ?: "Unknown Artist" }
        val lang = obj.optString("language", "").trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            .ifBlank { "Music" }
        val durSec = more?.optString("duration", "0")?.toLongOrNull() ?: 0L
        val img = obj.optString("image", "").trim()
            .replace("150x150", "500x500")
            .replace("50x50", "500x500")
            .takeIf { it.startsWith("http", true) }
        return GlobalTrack(
            trackId = saavnTrackId(rawId),
            title = SmartMetadataScanner.cleanSongTitleOnly(rawTitle).ifBlank { rawTitle },
            artist = artist,
            album = SmartMetadataScanner.cleanMovieName(albumName).ifBlank { albumName },
            collectionId = colId,
            year = obj.optString("year", "").take(4).toIntOrNull(),
            genre = lang,
            durationMs = durSec * 1000L,
            artworkUrl = img,
            previewUrl = null, // Never decrypt/bypass third-party DRM media URLs!
            musicDirectorHint = directorHint ?: musicDir
        )
    }

    private fun mergeAlbumsSmart(primary: List<GlobalAlbum>, secondary: List<GlobalAlbum>): List<GlobalAlbum> {
        val out = linkedMapOf<String, GlobalAlbum>()
        fun key(a: GlobalAlbum): String =
            "${a.name.lowercase().replace(Regex("""[^a-z0-9]"""), "")}|${a.artist.lowercase().take(12).replace(Regex("""[^a-z0-9]"""), "")}"
        for (a in primary) {
            val k = key(a)
            if (k.length >= 2 && !out.containsKey(k)) out[k] = a
        }
        for (a in secondary) {
            val k = key(a)
            if (k.length >= 2 && !out.containsKey(k)) out[k] = a
        }
        return out.values.toList()
    }

    private fun mergeTracksSmart(primary: List<GlobalTrack>, secondary: List<GlobalTrack>): List<GlobalTrack> {
        val out = linkedMapOf<String, GlobalTrack>()
        fun key(t: GlobalTrack): String =
            "${t.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")}|${t.album.lowercase().replace(Regex("""[^a-z0-9]"""), "")}"
        for (t in primary) {
            val k = key(t)
            if (k.length >= 2 && !out.containsKey(k)) out[k] = t
        }
        for (t in secondary) {
            val k = key(t)
            val prev = out[k]
            if (prev == null) {
                if (k.length >= 2) out[k] = t
            } else if (prev.musicDirectorHint.isNullOrBlank() && !t.musicDirectorHint.isNullOrBlank()) {
                out[k] = prev.copy(musicDirectorHint = t.musicDirectorHint)
            }
        }
        return out.values.toList()
    }

    private fun filterAlbumsByLanguage(albums: List<GlobalAlbum>, lang: String): List<GlobalAlbum> {
        if (lang == "All" || lang.isBlank()) return albums
        val l = lang.lowercase()
        val matches = albums.filter { a ->
            a.genre.lowercase().contains(l) ||
                a.name.lowercase().contains(l) ||
                a.genre.equals("Soundtrack", ignoreCase = true) ||
                a.genre.equals("Music", ignoreCase = true)
        }
        return if (matches.isNotEmpty()) matches else albums
    }

    private fun queryItunesSongs(
        term: String,
        limit: Int,
        country: String?,
        directorHint: String? = null
    ): List<GlobalTrack> = runCatching {
        val cParam = if (country != null) "&country=$country" else ""
        val url = "https://itunes.apple.com/search?term=${enc(term)}&entity=song&limit=$limit$cParam"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 8000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return@runCatching emptyList()
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseTrack(obj, directorHint)?.let { add(it) }
            }
        }
    }.getOrDefault(emptyList())

    private fun parseTrack(obj: JSONObject, directorHint: String?): GlobalTrack? {
        val id = obj.optLong("trackId", 0L)
        val rawTitle = obj.optString("trackName", "").trim()
        if (id == 0L || rawTitle.isBlank()) return null
        val art100 = obj.optString("artworkUrl100", "")
        val artHd = if (art100.isNotBlank()) art100.replace("100x100bb", "1200x1200bb") else null
        return GlobalTrack(
            trackId = id,
            title = SmartMetadataScanner.cleanSongTitleOnly(rawTitle).ifBlank { rawTitle },
            artist = obj.optString("artistName", "Unknown Artist").trim(),
            album = SmartMetadataScanner.cleanMovieName(obj.optString("collectionName", "")).ifBlank { obj.optString("collectionName", "") },
            collectionId = obj.optLong("collectionId", 0L),
            year = obj.optString("releaseDate", "").take(4).toIntOrNull(),
            genre = obj.optString("primaryGenreName", "Music").trim(),
            durationMs = obj.optLong("trackTimeMillis", 0L),
            artworkUrl = artHd,
            previewUrl = obj.optString("previewUrl", "").takeIf { it.startsWith("http", true) },
            musicDirectorHint = directorHint
        )
    }

    private fun filterByLanguage(tracks: List<GlobalTrack>, lang: String): List<GlobalTrack> {
        if (lang == "All" || lang.isBlank()) return tracks
        val l = lang.lowercase()
        val matches = tracks.filter { t ->
            t.genre.lowercase().contains(l) ||
                t.album.lowercase().contains(l) ||
                t.title.lowercase().contains(l)
        }
        return if (matches.isNotEmpty()) matches else tracks
    }

    private fun fetchSpellingSuggestion(query: String): String? = runCatching {
        val url = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${enc(query)}&srlimit=1&srinfo=suggestion&format=json"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 5000
            setRequestProperty("User-Agent", "AppleMusicOffline/1.1")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return@runCatching null
        }
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val qObj = JSONObject(body).optJSONObject("query") ?: return@runCatching null
        val sugg = qObj.optJSONObject("searchinfo")?.optString("suggestion")?.trim()
        if (!sugg.isNullOrBlank()) return@runCatching sugg
        val firstTitle = qObj.optJSONArray("search")?.optJSONObject(0)?.optString("title")?.trim()
        firstTitle?.replace(Regex("""\s*\([^)]*\)\s*$"""), "")?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun buildTelegramMessage(
        track: GlobalTrack,
        includeSongName: Boolean,
        includeYear: Boolean,
        includeDirector: Boolean,
        includeArtist: Boolean,
        includeAlbum: Boolean,
        language: String
    ): String {
        val parts = mutableListOf<String>()
        val cleanAlb = SmartMetadataScanner.cleanMovieName(track.album).ifBlank { track.album.trim() }
        val cleanTitle = stripFromMovieSuffix(track.title, cleanAlb).ifBlank { track.title.trim() }
        if (includeSongName && cleanTitle.isNotBlank()) parts.add(cleanTitle)
        if (includeAlbum && cleanAlb.isNotBlank() && !cleanAlb.equals(cleanTitle, ignoreCase = true) && !cleanTitle.contains(cleanAlb, ignoreCase = true)) {
            parts.add(cleanAlb)
        }
        if (includeArtist && track.artist.isNotBlank()) parts.add(track.artist)
        if (includeDirector && !track.musicDirectorHint.isNullOrBlank()) parts.add(track.musicDirectorHint)
        if (includeYear && track.year != null) parts.add(track.year.toString())
        if (language.isNotBlank() && language != "None") parts.add(language)
        return parts.joinToString(" ").trim().ifBlank { cleanTitle }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    /**
     * Copies the formatted message as a backup AND opens Telegram directly to the configured bot
     * using the native `tg://resolve` URI + RFC-3986 `%20` encoding + `CLEAR_TASK` so Telegram
     * ALWAYS pre-fills the message input box — whether Telegram was closed OR already open
     * (even if the exact same bot chat is already on screen)!
     */
    fun openTelegramBotChat(context: Context, botUsername: String, message: String): Boolean {
        copyToClipboard(context, "Telegram Song Query", message)
        val cleanUser = botUsername.trim()
            .removePrefix("@")
            .removePrefix("https://t.me/")
            .removePrefix("http://t.me/")
            .trimEnd('/')
        if (cleanUser.isBlank()) return false

        val encodedText = Uri.encode(message)
        val tgUri = Uri.parse("tg://resolve?domain=${Uri.encode(cleanUser)}&text=$encodedText")
        val webUri = Uri.parse("https://t.me/${Uri.encode(cleanUser)}?text=$encodedText")
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK

        val telegramPackages = listOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.telegram.messenger.beta",
            "org.telegram.plus",
            "org.thunderdog.challegram"
        )

        // 1. Target known Telegram Android clients directly with native tg://resolve + fresh launch
        for (pkg in telegramPackages) {
            val launched = runCatching {
                val intent = Intent(Intent.ACTION_VIEW, tgUri).apply {
                    setPackage(pkg)
                    addFlags(flags)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return true
        }

        // 2. Fallback: any app handling tg://resolve (e.g. forks like Nekogram / Forkgram / AyuGram)
        val untargetedTg = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, tgUri).addFlags(flags)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (untargetedTg) return true

        // 3. Final fallback: https://t.me deep link with proper %20 encoding
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, webUri).addFlags(flags)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Sends a message directly using the user's OWN Telegram Bot Token + Chat ID (official Bot API).
     */
    suspend fun sendViaOwnBotApi(config: TelegramBotConfig, message: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!config.hasOwnBotApi) {
            return@withContext false to "Add your own Bot Token & Chat ID in Telegram Settings first."
        }
        runCatching {
            val url = "https://api.telegram.org/bot${config.botToken.trim()}/sendMessage"
            val payload = JSONObject().apply {
                put("chat_id", config.chatId.trim())
                put("text", message)
            }.toString()
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (code in 200..299) true to "Sent to your Telegram bot!"
            else false to "Telegram HTTP $code: ${body.take(120)}"
        }.getOrElse { ex -> false to (ex.message ?: "Network error") }
    }

    /**
     * Downloads the newest audio/document sent to the user's OWN Telegram Bot via official Bot API (<= 20 MB limit).
     * Saves cleanly into Music/Telegram Downloads/.
     */
    suspend fun downloadLatestAudioFromOwnBot(context: Context, config: TelegramBotConfig): Pair<String?, String> = withContext(Dispatchers.IO) {
        if (!config.hasOwnBotApi) {
            return@withContext null to "Add your own Bot Token & Chat ID first."
        }
        runCatching {
            val updatesUrl = "https://api.telegram.org/bot${config.botToken.trim()}/getUpdates?limit=15"
            val conn = (URL(updatesUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 12000
            }
            val code = conn.responseCode
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            if (code !in 200..299) return@withContext null to "Telegram getUpdates HTTP $code"

            val arr = JSONObject(body).optJSONArray("result") ?: return@withContext null to "No messages in bot"
            var fileId: String? = null
            var fileName: String? = null
            var mime = "audio/mpeg"
            for (i in arr.length() - 1 downTo 0) {
                val msg = arr.optJSONObject(i)?.optJSONObject("message") ?: continue
                val audio = msg.optJSONObject("audio")
                val doc = msg.optJSONObject("document")
                if (audio != null) {
                    fileId = audio.optString("file_id").takeIf { it.isNotBlank() }
                    fileName = audio.optString("file_name").ifBlank { "tg_${System.currentTimeMillis()}.mp3" }
                    mime = audio.optString("mime_type").ifBlank { "audio/mpeg" }
                    break
                } else if (doc != null && doc.optString("mime_type").startsWith("audio/", true)) {
                    fileId = doc.optString("file_id").takeIf { it.isNotBlank() }
                    fileName = doc.optString("file_name").ifBlank { "tg_${System.currentTimeMillis()}.flac" }
                    mime = doc.optString("mime_type").ifBlank { "audio/flac" }
                    break
                }
            }
            if (fileId == null || fileName == null) {
                return@withContext null to "No audio file received by your bot yet."
            }

            val fileMetaUrl = "https://api.telegram.org/bot${config.botToken.trim()}/getFile?file_id=${enc(fileId)}"
            val metaConn = (URL(fileMetaUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 10000
            }
            val metaBody = metaConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            metaConn.disconnect()
            val filePath = JSONObject(metaBody).optJSONObject("result")?.optString("file_path")
                ?.takeIf { it.isNotBlank() } ?: return@withContext null to "File exceeds Telegram Bot API 20 MB download limit."

            val dlUrl = "https://api.telegram.org/file/bot${config.botToken.trim()}/$filePath"
            val dlConn = (URL(dlUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000; readTimeout = 30000
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cv = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Telegram Downloads/")
                }
                val uri = context.contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        dlConn.inputStream.use { it.copyTo(out) }
                    }
                    dlConn.disconnect()
                    return@withContext fileName to "Downloaded to Music/Telegram Downloads/$fileName"
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Telegram Downloads").apply { mkdirs() }
                val dest = File(dir, fileName)
                dlConn.inputStream.use { input -> dest.outputStream().use { out -> input.copyTo(out) } }
                dlConn.disconnect()
                return@withContext fileName to "Downloaded to Music/Telegram Downloads/$fileName"
            }
            dlConn.disconnect()
            null to "Could not save downloaded audio"
        }.getOrElse { ex -> null to (ex.message ?: "Download failed") }
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
}
