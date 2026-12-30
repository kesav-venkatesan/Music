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
    val portraitPath: String? = null,
    val tmdbPersonId: Int? = null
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
    val musicDirectorHint: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 1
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
    val artworkUrl: String? = null,
    val tmdbMovieId: Int? = null,
    val originalTitle: String? = null,
    val originalLanguageCode: String? = null,
    val availableTranslations: Set<String> = emptySet(),
    val localizedTitles: Map<String, String> = emptyMap(),
    val localizedPosters: Map<String, String> = emptyMap(),
    val composerName: String? = null,
    val popularity: Double = 0.0,
    val characterOrJob: String = ""
) {
    fun displayTitleForLanguage(selectedLanguage: String): String {
        val iso = TmdbClient.isoFromLanguage(selectedLanguage) ?: return title
        return localizedTitles[iso]?.takeIf { it.isNotBlank() } ?: title
    }

    fun displayPosterForLanguage(selectedLanguage: String): String? {
        val iso = TmdbClient.isoFromLanguage(selectedLanguage) ?: return artworkUrl
        return localizedPosters[iso]?.takeIf { it.isNotBlank() } ?: artworkUrl
    }

    fun isDubbedIn(selectedLanguage: String): Boolean {
        val iso = TmdbClient.isoFromLanguage(selectedLanguage) ?: return false
        return iso in availableTranslations && !originalLanguageCode.equals(iso, ignoreCase = true)
    }
}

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
    val wikipediaTitle: String? = null,
    val tmdbPersonId: Int? = null
)

data class GlobalSearchResponse(
    val tracks: List<GlobalTrack>,
    val albums: List<GlobalAlbum> = emptyList(),
    val matchedPeople: List<GlobalPersonCollection> = emptyList(),
    val correctedQuery: String? = null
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
    // Separate bounded pool STRICTLY for background portraits & movie posters.
    // fetchPersonMoviesInstant & searchGlobal run directly on Dispatchers.IO so
    // background images can NEVER starve or deadlock actor/director loading or search!
    // Single shared semaphore throttles background portraits so Discover launch never bursts Wikipedia into HTTP 429!
    private val portraitSemaphore = Semaphore(2)
    private val backgroundArtIo = Dispatchers.IO.limitedParallelism(2)
    // Cached daemon pool (never permanently wedges if Android OS TCP sockets stall on mobile data!)
    private val personNetExecutor = java.util.concurrent.Executors.newCachedThreadPool { r ->
        Thread(r, "discover-person-net").apply { isDaemon = true }
    }
    private val WIKI_UA = "AppleMusicOffline/2.2 (Android music player; https://example.org/applemusicoffline)"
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

    suspend fun loadActorPortraits(context: Context): List<GlobalPersonCollection> = withContext(backgroundArtIo) {
        cachedActors?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
        val loaded = coroutineScope {
            CURATED_ACTORS.map { actor ->
                async {
                    portraitSemaphore.withPermit {
                        val file = runCatching {
                            SmartMetadataScanner.fetchDirectorPortraitCached(context, actor.wikipediaTitle ?: actor.name)
                        }.getOrNull()
                        actor.copy(portraitPath = file?.absolutePath)
                    }
                }
            }.awaitAll()
        }
        if (loaded.any { it.portraitPath != null }) cachedActors = loaded
        loaded
    }

    suspend fun loadActressPortraits(context: Context): List<GlobalPersonCollection> = withContext(backgroundArtIo) {
        cachedActresses?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
        val loaded = coroutineScope {
            CURATED_ACTRESSES.map { actress ->
                async {
                    portraitSemaphore.withPermit {
                        val file = runCatching {
                            SmartMetadataScanner.fetchDirectorPortraitCached(context, actress.wikipediaTitle ?: actress.name)
                        }.getOrNull()
                        actress.copy(portraitPath = file?.absolutePath)
                    }
                }
            }.awaitAll()
        }
        if (loaded.any { it.portraitPath != null }) cachedActresses = loaded
        loaded
    }

    suspend fun loadDirectorPortraits(context: Context): List<CuratedMusicDirector> = withContext(backgroundArtIo) {
        cachedDirectors?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
        val loaded = coroutineScope {
            CURATED_DIRECTORS.map { dir ->
                async {
                    portraitSemaphore.withPermit {
                        val file = runCatching {
                            SmartMetadataScanner.fetchDirectorPortraitCached(context, dir.name)
                        }.getOrNull()
                        dir.copy(portraitPath = file?.absolutePath)
                    }
                }
            }.awaitAll()
        }
        if (loaded.any { it.portraitPath != null }) cachedDirectors = loaded
        loaded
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
        locationHint: String = "",
        tmdbApiKey: String = ""
    ): GlobalSearchResponse = withContext(Dispatchers.IO) {
        val q = rawQuery.trim()
        if (q.isBlank()) return@withContext GlobalSearchResponse(emptyList(), emptyList())

        val region = countryCode.trim().uppercase().ifBlank { "IN" }
        val tmdbTag = if (tmdbApiKey.isNotBlank()) "1" else "0"
        val cacheKey = "${q.lowercase()}|$languageFilter|$region|${preferredLanguage.lowercase()}|$tmdbTag"
        synchronized(searchCache) { searchCache[cacheKey] }?.let { return@withContext it }

        // NEVER poison Apple Music search by appending language ("thiruda thiruda Tamil" can fail when album is tagged "Soundtrack"/"Indian"!).
        // Instead, query JioSaavn (primary unrestricted South-Indian & global catalog!) + Apple Music in parallel using the CLEAN query.
        val parallelResult = coroutineScope {
            val saavnAlbumsJob = async { queryJioSaavnAlbums(q, limit = 25) }
            val saavnTracksJob = async { queryJioSaavnSongs(q, limit = 40) }
            val aJob = async { queryItunesAlbums(q, limit = 30, country = region) }
            val tJob = async { queryItunesSongs(q, limit = 40, country = region) }
            val pJob = async { detectPeopleMatches(q, tmdbApiKey) }
            val sJob = async { if (q.length >= 4) fetchSpellingSuggestion(q) else null }
            val mergedAlbums = mergeAlbumsSmart(aJob.await(), saavnAlbumsJob.await())
            val mergedTracks = mergeTracksSmart(tJob.await(), saavnTracksJob.await())
            Pair(Triple(mergedAlbums, mergedTracks, pJob.await()), sJob.await())
        }
        val (initialAlbums, initialTracks, peopleMatches) = parallelResult.first
        val wikiSuggestion = parallelResult.second
        var albums = initialAlbums
        var tracks = initialTracks
        var people = peopleMatches
        var corrected: String? = null

        val normRaw = q.lowercase().replace(Regex("""[^a-z0-9]"""), "")
        val weakInitialResults = !hasStrongMatch(q, albums, tracks) && people.isEmpty()

        // 1) Check free Wikipedia spelling suggestion even when search returned loose/wrong hits!
        val cleanWikiSug = wikiSuggestion?.trim()?.takeIf {
            it.isNotBlank() &&
                !it.equals(q, ignoreCase = true) &&
                it.lowercase().replace(Regex("""[^a-z0-9]"""), "") != normRaw
        }
        if (cleanWikiSug != null) {
            corrected = cleanWikiSug
            if (weakInitialResults) {
                val (retryAlbums, retryTracks, retryPeople) = coroutineScope {
                    val saj = async { queryJioSaavnAlbums(cleanWikiSug, limit = 16) }
                    val stj = async { queryJioSaavnSongs(cleanWikiSug, limit = 30) }
                    val aj = async { queryItunesAlbums(cleanWikiSug, limit = 14, country = region) }
                    val tj = async { queryItunesSongs(cleanWikiSug, limit = 30, country = region) }
                    val pj = async { detectPeopleMatches(cleanWikiSug, tmdbApiKey) }
                    Triple(
                        mergeAlbumsSmart(aj.await(), saj.await()),
                        mergeTracksSmart(tj.await(), stj.await()),
                        pj.await()
                    )
                }
                if (retryTracks.isNotEmpty() || retryAlbums.isNotEmpty() || retryPeople.isNotEmpty()) {
                    albums = mergeAlbumsSmart(retryAlbums, albums)
                    tracks = mergeTracksSmart(retryTracks, tracks)
                    people = (retryPeople + people).distinctBy { it.name.lowercase() }
                }
            }
        }

        // 2) Silent background Gemini spell-corrector when Wikipedia had no suggestion AND results look wrong/empty
        if (corrected == null && weakInitialResults && geminiApiKey.isNotBlank() && q.length >= 4) {
            val aiCanon = silentAiResolveQuery(q, geminiApiKey, selectedGeminiModel, preferredLanguage, locationHint)
            val cleanAi = aiCanon?.trim()?.takeIf {
                it.isNotBlank() &&
                    !it.equals(q, ignoreCase = true) &&
                    it.lowercase().replace(Regex("""[^a-z0-9]"""), "") != normRaw
            }
            if (cleanAi != null) {
                corrected = cleanAi
                val (aa, tt, pp) = coroutineScope {
                    val saj = async { queryJioSaavnAlbums(cleanAi, limit = 16) }
                    val stj = async { queryJioSaavnSongs(cleanAi, limit = 30) }
                    val aj = async { queryItunesAlbums(cleanAi, limit = 14, country = region) }
                    val tj = async { queryItunesSongs(cleanAi, limit = 30, country = region) }
                    val pj = async { detectPeopleMatches(cleanAi, tmdbApiKey) }
                    Triple(
                        mergeAlbumsSmart(aj.await(), saj.await()),
                        mergeTracksSmart(tj.await(), stj.await()),
                        pj.await()
                    )
                }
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

    /**
     * Universal Wikipedia lookup for ANY actor, actress, artist, singer, band, or music director worldwide.
     * Fetches portraits in parallel for snappy response speed!
     */
    private suspend fun detectPeopleMatches(
        rawQuery: String,
        tmdbApiKey: String = ""
    ): List<GlobalPersonCollection> = withContext(Dispatchers.IO) {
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
        // 3. Run TMDB, Apple Music, JioSaavn, Deezer, and Wikipedia artist/actor lookups IN PARALLEL!
        data class DraftPersonWithArt(val person: GlobalPersonCollection, val fallbackArt: String? = null)
        val externalMatches = coroutineScope {
            val tmdbJob = async(Dispatchers.IO) {
                if (tmdbApiKey.isBlank()) return@async emptyList()
                TmdbClient.searchPeopleSync(cleaned, tmdbApiKey, limit = 5).map { tp ->
                    DraftPersonWithArt(tp, fallbackArt = tp.portraitUrl)
                }
            }
            val appleJob = async(Dispatchers.IO) {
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
            val saavnJob = async(Dispatchers.IO) {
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
            val deezerJob = async(Dispatchers.IO) {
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
            val wikiJob = async(Dispatchers.IO) {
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
            wikiJob.await() + tmdbJob.await() + appleJob.await() + saavnJob.await() + deezerJob.await()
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
            } else {
                val cur = draftMatches[existingIdx]
                val bestTmdbId = cur.tmdbPersonId ?: entry.person.tmdbPersonId
                val bestPortraitUrl = cur.portraitUrl ?: entry.person.portraitUrl
                val preferIncoming = (!cur.isActor && entry.person.isActor) || (cur.tmdbPersonId == null && entry.person.tmdbPersonId != null)
                draftMatches[existingIdx] = (if (preferIncoming) entry.person else cur).copy(
                    tmdbPersonId = bestTmdbId,
                    portraitUrl = bestPortraitUrl
                )
            }
        }

        // Fetch portraits in PARALLEL (Wikipedia first, falling back to verified Deezer/JioSaavn artist portraits!)
        coroutineScope {
            draftMatches.distinctBy { it.name.lowercase() }.take(4).map { p ->
                async(Dispatchers.IO) {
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
                    val transSet = buildSet {
                        o.optJSONArray("trans")?.let { ta ->
                            for (j in 0 until ta.length()) {
                                ta.optString(j).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                        }
                    }
                    val locTitles = buildMap {
                        o.optJSONObject("locTitles")?.let { lt ->
                            lt.keys().forEach { lk -> lt.optString(lk).takeIf { it.isNotBlank() }?.let { put(lk, it) } }
                        }
                    }
                    val locPosters = buildMap {
                        o.optJSONObject("locPosters")?.let { lp ->
                            lp.keys().forEach { lk -> lp.optString(lk).takeIf { it.isNotBlank() }?.let { put(lk, it) } }
                        }
                    }
                    add(
                        PersonMovie(
                            title = title,
                            year = o.optInt("year", 0).takeIf { it > 0 },
                            language = o.optString("language"),
                            collectionId = o.optLong("collectionId", 0L).takeIf { it != 0L },
                            artworkUrl = o.optString("artworkUrl").takeIf { it.isNotBlank() },
                            tmdbMovieId = o.optInt("tmdbMovieId", 0).takeIf { it > 0 },
                            originalTitle = o.optString("originalTitle").takeIf { it.isNotBlank() },
                            originalLanguageCode = o.optString("originalLanguageCode").takeIf { it.isNotBlank() },
                            availableTranslations = transSet,
                            localizedTitles = locTitles,
                            localizedPosters = locPosters,
                            composerName = o.optString("composerName").takeIf { it.isNotBlank() },
                            popularity = o.optDouble("popularity", 0.0),
                            characterOrJob = o.optString("characterOrJob")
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
                    m.tmdbMovieId?.let { put("tmdbMovieId", it) }
                    m.originalTitle?.let { put("originalTitle", it) }
                    m.originalLanguageCode?.let { put("originalLanguageCode", it) }
                    if (m.availableTranslations.isNotEmpty()) {
                        put("trans", org.json.JSONArray().apply { m.availableTranslations.forEach { put(it) } })
                    }
                    if (m.localizedTitles.isNotEmpty()) {
                        put("locTitles", JSONObject().apply { m.localizedTitles.forEach { (k, v) -> put(k, v) } })
                    }
                    if (m.localizedPosters.isNotEmpty()) {
                        put("locPosters", JSONObject().apply { m.localizedPosters.forEach { (k, v) -> put(k, v) } })
                    }
                    m.composerName?.let { put("composerName", it) }
                    if (m.popularity > 0.0) put("popularity", m.popularity)
                    if (m.characterOrJob.isNotBlank()) put("characterOrJob", m.characterOrJob)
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
    fun clearTmdbAndPersonCaches() {
        TmdbClient.clearCaches()
        personMoviesCache.clear()
        synchronized(searchCache) { searchCache.clear() }
    }

    suspend fun fetchPersonMoviesInstant(
        personName: String,
        isActor: Boolean,
        wikipediaTitle: String? = null,
        geminiApiKey: String = "",
        selectedGeminiModel: String = SmartMetadataScanner.MODEL_AUTO,
        context: Context? = null,
        forceRefresh: Boolean = false,
        tmdbPersonId: Int? = null,
        tmdbApiKey: String = "",
        onPartial: (List<PersonMovie>) -> Unit = {},
        onStage: (String) -> Unit = {}
    ): List<PersonMovie> {
        val totalStart = System.currentTimeMillis()
        lastPersonLoadError = null
        val tmdbTag = if (tmdbApiKey.isNotBlank()) "_t" else ""
        val cacheKey = "${if (isActor) "a" else "d"}$tmdbTag|${personName.lowercase().trim()}"
        onStage("cache check")

        // 1. RAM cache (instant <1ms)
        if (!forceRefresh) {
            personMoviesCache[cacheKey]?.takeIf { it.isNotEmpty() }?.let {
                lastPersonLoadSummary = "v2.3.0 · RAM cache (${it.size})"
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
                        lastPersonLoadSummary = "v2.3.0 · Disk cache (${disk.size})"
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

        fun dedupClean(raw: List<PersonMovie>): List<PersonMovie> = raw
            .groupBy { NON_ALNUM_REGEX.replace(it.title.lowercase(), "") }
            .filterKeys { it.length >= 2 }
            .values
            .flatMap { grp ->
                grp.distinctBy { it.tmdbMovieId ?: (it.year ?: 0) }
                    .sortedByDescending { it.year ?: 0 }
            }

        val mergeLock = Any()
        val wikiCollected = linkedMapOf<String, PersonMovie>()
        val tmdbCollected = linkedMapOf<String, PersonMovie>()
        val fallbackCollected = linkedMapOf<String, PersonMovie>()

        // Massify 0ms instant curated filmography! Tapping Vijay, Ajith, Trisha, Nayanthara, etc.
        // renders their movie list IMMEDIATELY in 0ms while TMDB + live APIs enrich it in the background.
        val instantCurated = if (isActor) MassifyCatalogIndex.findCuratedMoviesForPerson(personName) else emptyList()
        if (instantCurated.isNotEmpty()) {
            instantCurated.forEach { m ->
                val k = "${NON_ALNUM_REGEX.replace(m.title.lowercase(), "")}|${m.year ?: 0}"
                wikiCollected[k] = m
            }
            onPartial(instantCurated)
            onStage("Curated (${instantCurated.size}) · enriching live…")
        }

        fun mergeMovieInto(prev: PersonMovie?, m: PersonMovie): PersonMovie {
            if (prev == null) return m
            return prev.copy(
                year = prev.year ?: m.year,
                language = prev.language.ifBlank { m.language },
                collectionId = prev.collectionId ?: m.collectionId,
                artworkUrl = prev.artworkUrl ?: m.artworkUrl,
                tmdbMovieId = prev.tmdbMovieId ?: m.tmdbMovieId,
                originalTitle = prev.originalTitle ?: m.originalTitle,
                originalLanguageCode = prev.originalLanguageCode ?: m.originalLanguageCode,
                availableTranslations = prev.availableTranslations + m.availableTranslations,
                localizedTitles = prev.localizedTitles + m.localizedTitles,
                localizedPosters = prev.localizedPosters + m.localizedPosters,
                composerName = prev.composerName ?: m.composerName,
                popularity = maxOf(prev.popularity, m.popularity),
                characterOrJob = prev.characterOrJob.ifBlank { m.characterOrJob }
            )
        }

        fun mergeList(target: LinkedHashMap<String, PersonMovie>, incoming: List<PersonMovie>) {
            synchronized(mergeLock) {
                for (m in incoming) {
                    val k = "${NON_ALNUM_REGEX.replace(m.title.lowercase(), "")}|${m.year ?: 0}"
                    if (k.length < 3) continue
                    target[k] = mergeMovieInto(target[k], m)
                }
            }
        }

        fun buildCombinedSnapshot(): List<PersonMovie> = synchronized(mergeLock) {
            val byTitle = linkedMapOf<String, PersonMovie>()
            // 1. TMDB credits first when present (carries tmdbMovieId, originalLanguageCode, posters, popularity)
            for (tm in tmdbCollected.values) {
                val tk = NON_ALNUM_REGEX.replace(tm.title.lowercase(), "")
                if (tk.length >= 2) byTitle[tk] = mergeMovieInto(byTitle[tk], tm)
            }
            // 2. Wikipedia / curated filmography merges into existing OR appends any missing titles
            for (wm in wikiCollected.values) {
                val tk = NON_ALNUM_REGEX.replace(wm.title.lowercase(), "")
                if (tk.length >= 2) {
                    val prev = byTitle[tk]
                    byTitle[tk] = if (prev != null) mergeMovieInto(prev, wm) else wm
                }
            }
            // 3. JioSaavn / Apple Music enrich collectionId & artwork (and add non-film albums for Directors!)
            val hasPrimary = byTitle.isNotEmpty()
            for (fm in fallbackCollected.values) {
                val tk = NON_ALNUM_REGEX.replace(fm.title.lowercase(), "")
                if (tk.length < 2) continue
                val prev = byTitle[tk]
                if (prev != null) {
                    byTitle[tk] = mergeMovieInto(prev, fm)
                } else if (!isActor || !hasPrimary) {
                    byTitle[tk] = fm
                }
            }
            dedupClean(byTitle.values.toList())
        }

        // Submit ALL tasks directly to dedicated daemon pool `personNetExecutor` (ZERO Dispatchers.IO!)
        val tmdbErrs = java.util.Collections.synchronizedList(mutableListOf<String>())
        val saavnErrs = java.util.Collections.synchronizedList(mutableListOf<String>())
        val appleErrs = java.util.Collections.synchronizedList(mutableListOf<String>())
        val wikiErrs = java.util.Collections.synchronizedList(mutableListOf<String>())

        val tmdbFuture = if (tmdbApiKey.isNotBlank()) {
            runCatching {
                personNetExecutor.submit<List<PersonMovie>> {
                    try {
                        val pid = tmdbPersonId ?: TmdbClient.resolvePersonIdSync(personName, isActor, tmdbApiKey, tmdbErrs)
                        if (pid == null) {
                            tmdbErrs.add("No TMDB person")
                            emptyList()
                        } else {
                            TmdbClient.fetchPersonMovieCreditsSync(
                                personId = pid,
                                isActor = isActor,
                                apiKeyOrToken = tmdbApiKey,
                                context = context,
                                forceRefresh = forceRefresh,
                                errorsOut = tmdbErrs
                            )
                        }
                    } catch (t: Throwable) {
                        tmdbErrs.add("TMDB ${t.javaClass.simpleName}: ${t.message?.take(40).orEmpty()}")
                        emptyList()
                    }
                }
            }.getOrNull()
        } else null

        val saavnFuture = runCatching {
            personNetExecutor.submit<List<PersonMovie>> {
                try {
                    queryJioSaavnAlbums(personName, limit = 25, errorsOut = saavnErrs).map { a ->
                        PersonMovie(
                            title = SmartMetadataScanner.cleanMovieName(a.name).ifBlank { a.name },
                            year = a.year,
                            language = detectLangFromText("${a.genre} ${a.name}"),
                            collectionId = a.collectionId.takeIf { it != 0L },
                            artworkUrl = a.artworkUrl
                        )
                    }
                } catch (t: Throwable) {
                    saavnErrs.add("Saavn ${t.javaClass.simpleName}: ${t.message?.take(40).orEmpty()}")
                    emptyList()
                }
            }
        }.getOrNull()

        val appleFuture = runCatching {
            personNetExecutor.submit<List<PersonMovie>> {
                try {
                    if (!isActor) {
                        fetchArtistAllAlbumsSync(personName, appleErrs)
                    } else {
                        queryItunesAlbums(personName, limit = 25, country = "IN", errorsOut = appleErrs).map { a ->
                            PersonMovie(
                                title = SmartMetadataScanner.cleanMovieName(a.name).ifBlank { a.name },
                                year = a.year,
                                language = detectLangFromText("${a.genre} ${a.name}"),
                                collectionId = a.collectionId.takeIf { it != 0L },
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

        val fastPages = (candidates.take(2) + extraSubPages).distinct()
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

        var tmdbDone = tmdbFuture == null
        var saavnDone = saavnFuture == null
        var appleDone = appleFuture == null
        var wikiSearchStarted = false
        var tmdbStatus = if (tmdbFuture != null) "…" else "off"
        var saavnStatus = "…"
        var appleStatus = "…"
        var wikiStatus = "…"
        var wikiCount = 0
        var partialEmitted = false

        val hardDeadline = totalStart + 10_500L
        val wikiFastDeadline = totalStart + 8_500L
        onStage("T=$tmdbStatus · S=… · A=… · W=…")

        while (System.currentTimeMillis() < hardDeadline) {
            var changed = false

            if (!tmdbDone && tmdbFuture != null && tmdbFuture.isDone) {
                tmdbDone = true
                val list = runCatching { tmdbFuture.get() }.getOrDefault(emptyList())
                val dt = System.currentTimeMillis() - totalStart
                tmdbStatus = if (list.isNotEmpty()) "${list.size}(${dt}ms)" else (tmdbErrs.firstOrNull() ?: "0(${dt}ms)")
                errors.addAll(tmdbErrs)
                if (list.isNotEmpty()) {
                    mergeList(tmdbCollected, list)
                    changed = true
                }
            }

            if (!saavnDone && saavnFuture != null && saavnFuture.isDone) {
                saavnDone = true
                val list = runCatching { saavnFuture.get() }.getOrDefault(emptyList())
                val dt = System.currentTimeMillis() - totalStart
                saavnStatus = if (list.isNotEmpty()) "${list.size}(${dt}ms)" else (saavnErrs.firstOrNull() ?: "0(${dt}ms)")
                errors.addAll(saavnErrs)
                if (list.isNotEmpty()) {
                    mergeList(fallbackCollected, list)
                    changed = true
                }
            }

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

            // If primary Wiki pages finished with < 4 items and TMDB didn't already supply a full filmography, fire search fallback
            val tmdbCountNow = synchronized(mergeLock) { tmdbCollected.size }
            if (wikiFutures.isEmpty() && !wikiSearchStarted && wikiCount < 4 && tmdbCountNow < 4 && (hardDeadline - System.currentTimeMillis()) >= 2_500L) {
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
            onStage("T=$tmdbStatus · S=$saavnStatus · A=$appleStatus · W=$wikiStatus")

            if (tmdbDone && saavnDone && appleDone && wikiFutures.isEmpty()) break
            kotlinx.coroutines.delay(50L)
        }

        // Hard-cap cleanup: NEVER wait past 10.5s!
        if (!tmdbDone) {
            tmdbFuture?.cancel(true)
            tmdbStatus = "timeout"
        }
        if (!saavnDone) {
            saavnFuture?.cancel(true)
            saavnStatus = "timeout"
        }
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

        lastPersonLoadSummary = "v2.3.0 · T=$tmdbStatus · S=$saavnStatus · A=$appleStatus · W=$wikiStatus"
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
     * Step 3B: Lazy-localizes ONLY the currently visible `LazyColumn` movie card via TMDB
     * (`/3/movie/{id}?language=ta-IN&append_to_response=credits,translations`).
     * Uses `personNetExecutor` (Dispatchers.IO-free) and respects cached responses.
     */
    suspend fun localizeVisibleMovieCard(
        movie: PersonMovie,
        selectedLanguage: String,
        tmdbApiKey: String
    ): PersonMovie {
        val mid = movie.tmdbMovieId ?: return movie
        if (tmdbApiKey.isBlank()) return movie
        val targetLang = if (selectedLanguage == "All" || selectedLanguage.isBlank()) {
            movie.language.ifBlank { "English" }
        } else selectedLanguage
        val iso = TmdbClient.isoFromLanguage(targetLang) ?: "en"
        if (movie.localizedTitles.containsKey(iso) && movie.composerName != null && movie.availableTranslations.isNotEmpty()) {
            return movie
        }
        val fut = runCatching {
            personNetExecutor.submit<TmdbMovieLocalization?> {
                TmdbClient.localizeMovieSync(mid, targetLang, tmdbApiKey)
            }
        }.getOrNull() ?: return movie

        val deadline = System.currentTimeMillis() + 5_000L
        while (!fut.isDone && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(35L)
        }
        val loc = if (fut.isDone) runCatching { fut.get() }.getOrNull() else {
            fut.cancel(true); null
        }
        if (loc == null) return movie
        return movie.copy(
            availableTranslations = movie.availableTranslations + loc.availableTranslations,
            localizedTitles = if (!loc.localizedTitle.isNullOrBlank()) movie.localizedTitles + (loc.langIso to loc.localizedTitle) else movie.localizedTitles,
            localizedPosters = if (!loc.localizedPosterUrl.isNullOrBlank()) movie.localizedPosters + (loc.langIso to loc.localizedPosterUrl) else movie.localizedPosters,
            composerName = movie.composerName ?: loc.composerName
        )
    }

    /**
     * Checks TMDB official `translations` for cached movies in batches of 4 so switching
     * e.g. All -> Tamil reveals dubbed Tamil versions of Telugu/Hindi/Malayalam films!
     */
    suspend fun discoverDubbedMoviesForLanguage(
        personName: String,
        isActor: Boolean,
        movies: List<PersonMovie>,
        selectedLanguage: String,
        tmdbApiKey: String,
        context: Context? = null,
        maxToInspect: Int = 24,
        onProgress: (List<PersonMovie>) -> Unit = {}
    ): List<PersonMovie> {
        val targetIso = TmdbClient.isoFromLanguage(selectedLanguage) ?: return movies
        if (tmdbApiKey.isBlank() || selectedLanguage == "All") return movies

        // Prioritize recent / popular movies that have a TMDB ID and haven't checked translations yet
        val toInspect = movies
            .filter {
                it.tmdbMovieId != null &&
                    !it.originalLanguageCode.equals(targetIso, ignoreCase = true) &&
                    targetIso !in it.availableTranslations &&
                    it.availableTranslations.isEmpty()
            }
            .sortedWith(compareByDescending<PersonMovie> { it.popularity }.thenByDescending { it.year ?: 0 })
            .take(maxToInspect)
        if (toInspect.isEmpty()) return movies

        var currentList = movies
        val batches = toInspect.chunked(4)
        for (batch in batches) {
            val futs = batch.mapNotNull { m ->
                val mid = m.tmdbMovieId ?: return@mapNotNull null
                runCatching {
                    personNetExecutor.submit<Pair<Int, Set<String>>> {
                        mid to TmdbClient.fetchMovieTranslationCodesSync(mid, tmdbApiKey)
                    }
                }.getOrNull()
            }
            val deadline = System.currentTimeMillis() + 5_500L
            while (System.currentTimeMillis() < deadline && futs.any { !it.isDone }) {
                kotlinx.coroutines.delay(45L)
            }
            val discoveredMap = mutableMapOf<Int, Set<String>>()
            futs.forEach { f ->
                if (f.isDone) {
                    runCatching { f.get() }.getOrNull()?.let { (id, codes) ->
                        if (codes.isNotEmpty()) discoveredMap[id] = codes
                    }
                } else {
                    f.cancel(true)
                }
            }
            if (discoveredMap.isNotEmpty()) {
                currentList = currentList.map { m ->
                    val codes = m.tmdbMovieId?.let { discoveredMap[it] }
                    if (codes != null) m.copy(availableTranslations = m.availableTranslations + codes) else m
                }
                onProgress(currentList)
            }
        }
        val cacheKey = "${if (isActor) "a" else "d"}_t|${personName.lowercase().trim()}"
        personMoviesCache[cacheKey] = currentList
        if (currentList.size >= 4) {
            personNetExecutor.execute { savePersonMoviesDiskCache(context, cacheKey, currentList) }
        }
        return currentList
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
        val targetIso = TmdbClient.isoFromLanguage(language)
        val filtered = movies.filter { m ->
            val langOk = language == "All" ||
                m.language.equals(language, ignoreCase = true) ||
                (targetIso != null && m.originalLanguageCode.equals(targetIso, ignoreCase = true)) ||
                (targetIso != null && targetIso in m.availableTranslations)
            val locTitle = m.displayTitleForLanguage(language).lowercase()
            val textOk = mf.isBlank() ||
                m.title.lowercase().contains(mf) ||
                locTitle.contains(mf) ||
                (m.originalTitle?.lowercase()?.contains(mf) == true) ||
                (m.composerName?.lowercase()?.contains(mf) == true) ||
                (m.year?.toString()?.contains(mf) == true)
            langOk && textOk
        }
        return when (sortOrder) {
            MovieSortOrder.NEWEST -> filtered.sortedWith(compareByDescending<PersonMovie> { it.year ?: 0 }.thenBy { it.displayTitleForLanguage(language).lowercase() })
            MovieSortOrder.OLDEST -> filtered.sortedWith(compareBy<PersonMovie> { it.year ?: 9999 }.thenBy { it.displayTitleForLanguage(language).lowercase() })
            MovieSortOrder.A_TO_Z -> filtered.sortedBy { it.displayTitleForLanguage(language).lowercase() }
            MovieSortOrder.Z_TO_A -> filtered.sortedByDescending { it.displayTitleForLanguage(language).lowercase() }
        }
    }

    /**
     * Strict album-title matcher: strips soundtrack suffixes ONLY, NEVER letting a short movie
     * like "Om" collide with "Om The Machine" (or vice versa!).
     */
    private fun normalizeAlbumTitleForStrictMatch(raw: String): String =
        raw.lowercase()
            .replace(Regex("""\((?:original\s+(?:motion|music)\s+picture\s+soundtrack|ost|motion\s+picture\s+soundtrack|music\s+picture\s+soundtrack|film\s+soundtrack|soundtrack|tamil|telugu|hindi|malayalam|kannada|english|ep|single|from\s+"[^"]+")\)"""), "")
            .replace(Regex("""\b(?:original\s+(?:motion|music)\s+picture\s+soundtrack|motion\s+picture\s+soundtrack|music\s+picture\s+soundtrack|film\s+soundtrack|soundtrack|bgm|ep|single)\b"""), "")
            .replace(Regex("""[-–]\s*(?:ep|single)\b"""), "")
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
     * Step 4: Two-API Movie Soundtrack Resolver (`Dispatchers.IO`-FREE!):
     *  1. If `tmdbMovieId` is present & `composerName` is missing, fetches TMDB `/3/movie/{id}` with
     *     `append_to_response=credits,translations` to extract `"Original Music Composer"` + localized title.
     *  2. Searches iTunes (`entity=album&country=IN&limit=5`) with language-specific query:
     *     `"{Localized_Movie_Title} {Composer_Name} {Language_Name}"`, falling back cleanly to
     *     `"{original_title} {Composer_Name} {Language_Name}"` and clean title when dubbed platforms keep original titles.
     *  3. Picks best matching album (ignoring karaoke/covers & penalizing wrong-language albums),
     *     then calls `lookup?id={collectionId}&entity=song&country=IN` (`wrapperType == "track"` in order).
     *  4. Runs parallel JioSaavn + Wikipedia safety fallback; songless films cleanly return `emptyList()`.
     */
    suspend fun fetchMovieSoundtrack(
        movie: PersonMovie,
        personHint: String? = null,
        preferredLanguage: String = "",
        tmdbApiKey: String = "",
        isActorPersonHint: Boolean = false
    ): Pair<GlobalAlbum?, List<GlobalTrack>> {
        val activeLang = preferredLanguage.takeIf { it.isNotBlank() && !it.equals("All", true) } ?: movie.language
        val localizedMovie = if (tmdbApiKey.isNotBlank() && movie.tmdbMovieId != null && movie.composerName.isNullOrBlank()) {
            localizeVisibleMovieCard(movie, activeLang.ifBlank { "English" }, tmdbApiKey)
        } else movie

        val locTitle = localizedMovie.displayTitleForLanguage(activeLang)
        val origTitle = localizedMovie.originalTitle?.takeIf { it.isNotBlank() }
        val composer = localizedMovie.composerName?.takeIf { it.isNotBlank() }
            ?: personHint?.takeIf { it.isNotBlank() && !isActorPersonHint }
        val langWord = activeLang.takeIf { it.isNotBlank() && !it.equals("All", true) }

        val normCandidates = listOfNotNull(
            normalizeAlbumTitleForStrictMatch(localizedMovie.title),
            normalizeAlbumTitleForStrictMatch(locTitle),
            origTitle?.let { normalizeAlbumTitleForStrictMatch(it) }
        ).filter { it.length >= 2 }.distinct()
        val normMovie = normalizeAlbumTitleForStrictMatch(localizedMovie.title)

        // Step 4.2 & 4.3 exact iTunes query waterfall (Localized Title + Composer + Language -> Original Title fallback)
        val primaryLocalizedTerm = listOfNotNull(locTitle, composer, langWord).joinToString(" ").trim()
        val origTitleTerm = origTitle?.let { listOfNotNull(it, composer, langWord).joinToString(" ").trim() }
        val romanizedTerm = listOfNotNull(localizedMovie.title, composer, langWord).joinToString(" ").trim()
        val titleComposerTerm = if (!composer.isNullOrBlank()) "${localizedMovie.title} $composer" else null
        val titleLangTerm = if (!langWord.isNullOrBlank()) "${localizedMovie.title} $langWord" else null

        val itunesTerms = listOfNotNull(
            primaryLocalizedTerm.takeIf { it.isNotBlank() },
            origTitleTerm?.takeIf { it.isNotBlank() },
            romanizedTerm.takeIf { it.isNotBlank() },
            titleComposerTerm,
            titleLangTerm,
            "${localizedMovie.title} soundtrack",
            localizedMovie.title
        ).distinct()

        val otherLangs = if (!langWord.isNullOrBlank()) {
            LANGUAGES.filter { it != "All" && !it.equals(langWord, ignoreCase = true) }
        } else emptyList()

        val saavnPrimaryQ = if (localizedMovie.year != null) "${localizedMovie.title} ${localizedMovie.year}" else localizedMovie.title

        val itFut = runCatching {
            personNetExecutor.submit<Pair<GlobalAlbum?, List<GlobalTrack>>> {
                try {
                    val collectedHits = linkedMapOf<Long, GlobalAlbum>()
                    // Query primary Step 4 localized term first (limit=5); fall back to original_title / clean terms when empty
                    for (term in itunesTerms.take(4)) {
                        val batch = queryItunesAlbums(term, limit = 5, country = "IN")
                        batch.forEach { a -> collectedHits.putIfAbsent(a.collectionId, a) }
                        val hasMatchingNonSingle = collectedHits.values.any { a ->
                            !MassifyCatalogIndex.isLikelyCoverOrKaraoke(a.name, "", a.artist) &&
                                normCandidates.any { nc ->
                                    val na = normalizeAlbumTitleForStrictMatch(a.name)
                                    na == nc || (nc.length >= 4 && na.startsWith(nc))
                                } &&
                                !a.name.contains("single", true)
                        }
                        if (hasMatchingNonSingle && (langWord == null || collectedHits.values.any { it.name.contains(langWord, true) || it.genre.contains(langWord, true) })) {
                            break
                        }
                    }
                    if (collectedHits.isEmpty() && itunesTerms.size > 4) {
                        itunesTerms.drop(4).forEach { term ->
                            queryItunesAlbums(term, limit = 6, country = "IN").forEach { a ->
                                collectedHits.putIfAbsent(a.collectionId, a)
                            }
                        }
                    }

                    val strictMatches = collectedHits.values.filter { a ->
                        if (MassifyCatalogIndex.isLikelyCoverOrKaraoke(a.name, "", a.artist)) return@filter false
                        val na = normalizeAlbumTitleForStrictMatch(a.name)
                        val titleOk = normCandidates.any { nc -> na == nc || (nc.length >= 4 && na.startsWith(nc)) }
                        val yearOk = localizedMovie.year == null || a.year == null || kotlin.math.abs(a.year - localizedMovie.year) <= 2
                        titleOk && yearOk
                    }.sortedByDescending { a ->
                        var sc = 0
                        val na = normalizeAlbumTitleForStrictMatch(a.name)
                        if (normCandidates.any { it == na }) sc += 6
                        if (!a.name.contains("single", true) && a.trackCount >= 3) sc += 10
                        if (albumArtistMatchesDirector(a.artist, composer)) sc += 8
                        if (!langWord.isNullOrBlank()) {
                            if (a.name.contains(langWord, true) || a.genre.contains(langWord, true)) sc += 14
                            if (otherLangs.any { ol -> a.name.contains(ol, true) || a.genre.contains(ol, true) }) sc -= 14
                        }
                        sc
                    }
                    val chosen = strictMatches.firstOrNull() ?: return@submit null to emptyList()
                    val tracks = fetchAlbumTracksSync(chosen.collectionId, composer)
                    val bestArt = localizedMovie.displayPosterForLanguage(activeLang) ?: chosen.artworkUrl
                    chosen.copy(
                        artist = composer?.takeIf { it.isNotBlank() } ?: chosen.artist,
                        trackCount = tracks.size,
                        artworkUrl = chosen.artworkUrl ?: bestArt
                    ) to tracks
                } catch (_: Throwable) {
                    null to emptyList()
                }
            }
        }.getOrNull()

        val svFut = runCatching {
            personNetExecutor.submit<Pair<GlobalAlbum?, List<GlobalTrack>>> {
                try {
                    val hits = (queryJioSaavnAlbums(saavnPrimaryQ, limit = 8) +
                        queryJioSaavnAlbums(localizedMovie.title, limit = 8))
                        .distinctBy { it.collectionId }
                    val strictSaavn = hits.filter { a ->
                        val na = normalizeAlbumTitleForStrictMatch(a.name)
                        val titleOk = na == normMovie || (
                            normMovie.length >= 4 &&
                                na.startsWith(normMovie) &&
                                !na.removePrefix(normMovie).trim().matches(Regex("""^\d+.*"""))
                            )
                        val yearOk = localizedMovie.year == null || a.year == null || kotlin.math.abs(a.year - localizedMovie.year) <= 2
                        titleOk && yearOk
                    }.sortedByDescending { a ->
                        var sc = 0
                        if (normalizeAlbumTitleForStrictMatch(a.name) == normMovie) sc += 6
                        if (a.trackCount >= 3) sc += 8
                        if (localizedMovie.year != null && a.year == localizedMovie.year) sc += 5
                        if (!langWord.isNullOrBlank()) {
                            if (a.genre.contains(langWord, true) || a.name.contains(langWord, true)) sc += 12
                            if (otherLangs.any { ol -> a.genre.contains(ol, true) || a.name.contains(ol, true) }) sc -= 12
                        }
                        sc
                    }
                    val chosen = strictSaavn.firstOrNull() ?: return@submit null to emptyList()
                    val sTracks = fetchJioSaavnAlbumTracks(chosen.collectionId, composer)
                    chosen.copy(
                        artist = composer?.takeIf { it.isNotBlank() } ?: chosen.artist,
                        trackCount = sTracks.size
                    ) to sTracks
                } catch (_: Throwable) {
                    null to emptyList()
                }
            }
        }.getOrNull()

        val deadline = System.currentTimeMillis() + 8_500L
        while (System.currentTimeMillis() < deadline &&
            ((itFut != null && !itFut.isDone) || (svFut != null && !svFut.isDone))
        ) {
            kotlinx.coroutines.delay(45L)
        }
        val (itAlb, itTracks) = if (itFut?.isDone == true) runCatching { itFut.get() }.getOrDefault(null to emptyList()) else {
            itFut?.cancel(true); null to emptyList()
        }
        val cleanItTracks = itTracks.filterNot { MassifyCatalogIndex.isLikelyCoverOrKaraoke(it.title, it.album, it.artist) }
        val (svAlb, svTracks) = if (svFut?.isDone == true) runCatching { svFut.get() }.getOrDefault(null to emptyList()) else {
            svFut?.cancel(true); null to emptyList()
        }

        val itMatchesDesiredLang = langWord.isNullOrBlank() || (itAlb != null && !otherLangs.any { ol -> itAlb.name.contains(ol, true) })
        if (itAlb != null && cleanItTracks.size >= 2 && itMatchesDesiredLang &&
            (svTracks.size <= cleanItTracks.size || !itAlb.name.contains("single", true))
        ) {
            return itAlb to cleanItTracks
        }
        if (svAlb != null && svTracks.isNotEmpty()) {
            return svAlb to svTracks
        }
        if (itAlb != null && cleanItTracks.isNotEmpty()) {
            return itAlb to cleanItTracks
        }

        val wikiFut = runCatching {
            personNetExecutor.submit<List<GlobalTrack>> {
                try {
                    val wikiTitles = fetchWikipediaSoundtrackTitles(localizedMovie)
                    wikiTitles.take(8).mapNotNull { sTitle ->
                        val itHits = queryItunesSongs("$sTitle ${localizedMovie.title}", limit = 4, country = "IN", directorHint = composer)
                        itHits.firstOrNull {
                            normalizeAlbumTitleForStrictMatch(it.album).contains(normMovie) ||
                                it.title.lowercase().contains(sTitle.lowercase().take(6))
                        } ?: queryJioSaavnSongs("$sTitle ${localizedMovie.title}", limit = 3).firstOrNull()
                    }.distinctBy { dedupSongKey(it) }
                } catch (_: Throwable) {
                    emptyList()
                }
            }
        }.getOrNull()
        val foundFromWiki = if (wikiFut != null) {
            val wDeadline = System.currentTimeMillis() + 7_500L
            while (!wikiFut.isDone && System.currentTimeMillis() < wDeadline) {
                kotlinx.coroutines.delay(50L)
            }
            if (wikiFut.isDone) runCatching { wikiFut.get() }.getOrDefault(emptyList()) else {
                wikiFut.cancel(true); emptyList()
            }
        } else emptyList()
        if (foundFromWiki.isNotEmpty()) {
            val first = foundFromWiki.first()
            return GlobalAlbum(
                collectionId = first.collectionId,
                name = localizedMovie.displayTitleForLanguage(activeLang),
                artist = composer ?: first.artist,
                year = localizedMovie.year ?: first.year,
                genre = langWord ?: first.genre,
                trackCount = foundFromWiki.size,
                artworkUrl = localizedMovie.displayPosterForLanguage(activeLang) ?: first.artworkUrl
            ) to foundFromWiki
        }
        return null to emptyList()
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
            val saavnJob = async(Dispatchers.IO) {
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

    private fun fetchWikipediaSoundtrackTitles(movie: PersonMovie): List<String> = runCatching {
        val candidates = listOfNotNull(
            "${movie.title} (soundtrack)",
            movie.year?.let { "${movie.title} ($it film)" },
            movie.language.takeIf { it.isNotBlank() }?.let { "${movie.title} ($it film)" },
            "${movie.title} (film)",
            movie.title
        ).distinct()
        val titleRegex = Regex("""(?:title\d*\s*=\s*"?([^"\n|{}]+)|\|\s*"([^"\n|]{3,42})")""")
        for (page in candidates) {
            val url = "https://en.wikipedia.org/w/api.php?action=query&titles=${enc(page)}&redirects=1&prop=revisions&rvprop=content&rvslots=main&format=json"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500; readTimeout = 7000
                setRequestProperty("User-Agent", "AppleMusicOffline/1.7 (Android player)")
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
            if (wikitext.length < 150) continue
            val startIdx = listOf("==Track listing==", "== Track listing ==", "==Soundtrack==", "== Soundtrack ==")
                .mapNotNull { h -> wikitext.indexOf(h, ignoreCase = true).takeIf { it >= 0 } }
                .minOrNull() ?: if (page.contains("soundtrack", true)) 0 else -1
            if (startIdx < 0) continue
            val section = wikitext.substring(startIdx, minOf(wikitext.length, startIdx + 3500))
            val titles = titleRegex.findAll(section)
                .map { m -> (m.groupValues[1].ifBlank { m.groupValues[2] }).replace(Regex("""\[\[(?:[^|\]]+\|)?([^\]]+)\]\]"""), "$1").trim() }
                .filter { it.length in 3..45 && !it.contains("=", true) && !it.equals("title", true) && !it.equals("lyrics", true) && !it.equals("singers", true) && !it.equals("length", true) }
                .distinct()
                .take(12)
                .toList()
            if (titles.isNotEmpty()) return@runCatching titles
        }
        emptyList()
    }.getOrDefault(emptyList())

    private val movieArtUrlCache = mutableMapOf<String, String>()
    private val movieArtSem = Semaphore(3)

    /**
     * Fast cached artwork resolver for each visible movie row:
     * Strict iTunes album match (with composer/year verification) -> Wikipedia poster fallback
     * (tries "<title> (<year> film)", "<title> (<lang> film)", "<title> (soundtrack)", "<title> (film)", "<title>").
     */
    suspend fun fetchMovieArtworkUrl(movie: PersonMovie, directorHint: String? = null): String? = withContext(backgroundArtIo) {
        val key = "${movie.title.lowercase()}|${movie.year ?: 0}|${directorHint.orEmpty().lowercase()}"
        synchronized(movieArtUrlCache) { movieArtUrlCache[key] }?.let { return@withContext it.ifBlank { null } }

        val url = movieArtSem.withPermit {
            val normMovie = normalizeAlbumTitleForStrictMatch(movie.title)
            val searchTerms = listOfNotNull(
                if (!directorHint.isNullOrBlank()) "${movie.title} $directorHint"
                else if (movie.year != null) "${movie.title} ${movie.year}"
                else if (movie.language.isNotBlank()) "${movie.title} ${movie.language}"
                else null,
                movie.title
            ).distinct()
            var found: String? = null
            for (q in searchTerms) {
                val hits = queryItunesAlbums(q, limit = 6, country = "IN")
                val validHits = hits.filter { a ->
                    val na = normalizeAlbumTitleForStrictMatch(a.name)
                    val yearOk = movie.year == null || a.year == null || kotlin.math.abs(a.year - movie.year) <= 1
                    na == normMovie && yearOk && !a.artworkUrl.isNullOrBlank()
                }
                found = validHits.firstOrNull { albumArtistMatchesDirector(it.artist, directorHint) }?.artworkUrl
                    ?: validHits.firstOrNull()?.artworkUrl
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
        // Cache misses too ("") so scrolling up/down never spams failed lookups!
        synchronized(movieArtUrlCache) { movieArtUrlCache[key] = url.orEmpty() }
        url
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
        errorsOut: MutableList<String>? = null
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
            if (MassifyCatalogIndex.isLikelyCoverOrKaraoke(rawAlb, "", artRaw)) return
            val cleanAlb = SmartMetadataScanner.cleanMovieName(rawAlb).ifBlank { rawAlb }
            val k = NON_ALNUM_REGEX.replace(cleanAlb.lowercase(), "")
            if (k.length < 2) return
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

    suspend fun fetchDirectorNonFilmAlbums(directorName: String): List<GlobalTrack> = withContext(Dispatchers.IO) {
        val artistIds = findArtistIds(directorName)
        val rawTracks = coroutineScope {
            val jobs = mutableListOf(
                async { queryItunesSongs("$directorName Single", limit = 60, country = "IN", directorHint = directorName) },
                async { queryItunesSongs(directorName, limit = 100, country = "IN", directorHint = directorName) }
            )
            artistIds.take(2).forEach { aid ->
                jobs.add(async { lookupArtistEntities(aid, "song", 120, "IN", directorName) })
            }
            jobs.awaitAll().flatten()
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
                setRequestProperty("User-Agent", "AppleMusicOffline/2.3")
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
            }.sortedWith(compareBy<GlobalTrack> { it.discNumber }.thenBy { it.trackNumber })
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
    suspend fun findApplePreviewUrl(track: GlobalTrack): String? = withContext(Dispatchers.IO) {
        if (!track.previewUrl.isNullOrBlank()) return@withContext track.previewUrl
        val q = listOfNotNull(track.title, track.album.takeIf { it.isNotBlank() && !it.equals(track.title, true) }).joinToString(" ")
        val target = track.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
        for (region in listOf("IN", "US", "GB")) {
            val hits = queryItunesSongs(q, limit = 8, country = region)
            val matched = hits.firstOrNull {
                val t = it.title.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                !it.previewUrl.isNullOrBlank() && (t == target || (target.length >= 4 && (t.contains(target) || target.contains(t))))
            }?.previewUrl ?: hits.firstOrNull { !it.previewUrl.isNullOrBlank() }?.previewUrl
            if (!matched.isNullOrBlank()) return@withContext matched
        }
        // Fallback: Audius public free music catalog (legal, unencrypted stream)
        findAudiusFreeStreamUrl(track.title, track.artist)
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

    private fun queryJioSaavnAlbums(
        term: String,
        limit: Int,
        errorsOut: MutableList<String>? = null
    ): List<GlobalAlbum> {
        var conn: HttpURLConnection? = null
        return try {
            val url = "https://www.jiosaavn.com/api.php?__call=search.getAlbumResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=${enc(term)}&p=1&n=$limit"
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7000
                setRequestProperty("User-Agent", "Mozilla/5.0")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                errorsOut?.let { synchronized(it) { if (it.size < 6) it.add("Saavn HTTP $code") } }
                return emptyList()
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
            buildList {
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
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Throwable) {
            errorsOut?.let { synchronized(it) { if (it.size < 6) it.add("Saavn ${e.javaClass.simpleName}: ${e.message?.take(45).orEmpty()}") } }
            emptyList()
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun queryJioSaavnSongs(term: String, limit: Int): List<GlobalTrack> = runCatching {
        val url = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=${enc(term)}&p=1&n=$limit"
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
        val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseJioSaavnTrack(obj, null)?.let { add(it) }
            }
        }
    }.getOrDefault(emptyList())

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
        val artHd = if (art100.isNotBlank()) art100.replace("100x100", "600x600") else null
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
            musicDirectorHint = directorHint,
            trackNumber = obj.optInt("trackNumber", 0),
            discNumber = obj.optInt("discNumber", 1)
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
        if (includeSongName && track.title.isNotBlank()) parts.add(track.title)
        if (includeAlbum && track.album.isNotBlank() && !track.album.equals(track.title, ignoreCase = true)) {
            parts.add(track.album)
        }
        if (includeArtist && track.artist.isNotBlank()) parts.add(track.artist)
        if (includeDirector && !track.musicDirectorHint.isNullOrBlank()) parts.add(track.musicDirectorHint)
        if (includeYear && track.year != null) parts.add(track.year.toString())
        if (language.isNotBlank() && language != "None") parts.add(language)
        return parts.joinToString(" ").trim().ifBlank { track.title }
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
