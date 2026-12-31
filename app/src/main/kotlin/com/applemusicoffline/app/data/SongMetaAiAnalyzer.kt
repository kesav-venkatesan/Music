package com.applemusicoffline.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class AnalyzedSongMetadata(
    val genres: List<String> = emptyList(),
    val singers: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val actresses: List<String> = emptyList(),
    val musicDirector: String = "",
    val movie: String = "",
    val year: Int = 0,
    val language: String = "",
    val analyzedAtMs: Long = System.currentTimeMillis(),
    val usedAi: Boolean = false
) {
    val hasStructuredData: Boolean
        get() = genres.isNotEmpty() || actors.isNotEmpty() || actresses.isNotEmpty() ||
            musicDirector.isNotBlank() || singers.isNotEmpty()
}

/**
 * AI + Wikipedia analyzer that runs BEFORE uploading a song to Telegram (and during Firebase
 * sync of previously uploaded songs) to classify:
 *  - Mood / Vibe / Genre buckets (e.g., "Jolly & Happy", "Fun & Vibe", "Love & Romance", ...)
 *  - Split individual Singers / Artists (including actor-singers like Vijay when he sings)
 *  - Exact Lead Actors & Actresses (strictly keeping Vijay distinct from Vijay Antony /
 *    Vijay Deverakonda / Vijay Sethupathi / Vijay Yesudas / Vijay Prakash / Pa. Vijay!)
 *  - Music Director / Composer
 *  - Clean movie name, year & language
 */
object SongMetaAiAnalyzer {

    private const val WIKI_UA = "AppleMusicOffline/2.5 (contact: local@offline.app)"

    private val movieCreditsCache = ConcurrentHashMap<String, WikiFilmCredits>()
    private val songAnalysisCache = ConcurrentHashMap<String, AnalyzedSongMetadata>()

    private data class WikiFilmCredits(
        val starring: List<String> = emptyList(),
        val composer: String = "",
        val year: Int = 0,
        val language: String = ""
    )

    // Curated South Indian / Bollywood star role registries for crisp zero-ambiguity classification
    private val KNOWN_ACTORS = mapOf(
        "vijay" to "Vijay",
        "josephvijay" to "Vijay",
        "thalapathyvijay" to "Vijay",
        "vijaydeverakonda" to "Vijay Deverakonda",
        "vijaydevarakonda" to "Vijay Deverakonda",
        "vijaysethupathi" to "Vijay Sethupathi",
        "vijayantony" to "Vijay Antony",
        "ajith" to "Ajith Kumar",
        "ajithkumar" to "Ajith Kumar",
        "thalaajith" to "Ajith Kumar",
        "suriya" to "Suriya",
        "surya" to "Suriya",
        "karthi" to "Karthi",
        "dhanush" to "Dhanush",
        "sivakarthikeyan" to "Sivakarthikeyan",
        "rajinikanth" to "Rajinikanth",
        "kamalhaasan" to "Kamal Haasan",
        "vikram" to "Vikram",
        "chiyaanvikram" to "Vikram",
        "silambarasan" to "Silambarasan TR",
        "simbu" to "Silambarasan TR",
        "str" to "Silambarasan TR",
        "jayamravi" to "Jayam Ravi",
        "ravimohan" to "Jayam Ravi",
        "vishal" to "Vishal",
        "arya" to "Arya",
        "jiiva" to "Jiiva",
        "madhavan" to "R. Madhavan",
        "rmadhavan" to "R. Madhavan",
        "prabhas" to "Prabhas",
        "alluarjun" to "Allu Arjun",
        "maheshbabu" to "Mahesh Babu",
        "ramcharan" to "Ram Charan",
        "jrntr" to "Jr NTR",
        "ntr" to "Jr NTR",
        "pawankalyan" to "Pawan Kalyan",
        "nani" to "Nani",
        "dhananjaya" to "Dhananjaya",
        "yash" to "Yash",
        "mohanlal" to "Mohanlal",
        "mammootty" to "Mammootty",
        "dulquersalmaan" to "Dulquer Salmaan",
        "fahadhfaasil" to "Fahadh Faasil",
        "prithviraj" to "Prithviraj Sukumaran",
        "prithvirajsukumaran" to "Prithviraj Sukumaran",
        "shahrukhkhan" to "Shah Rukh Khan",
        "salmankhan" to "Salman Khan",
        "aamirkhan" to "Aamir Khan",
        "ranbirkapoor" to "Ranbir Kapoor",
        "ranveersingh" to "Ranveer Singh",
        "hrithikroshan" to "Hrithik Roshan",
        "akshaykumar" to "Akshay Kumar",
        "pradeep" to "Pradeep Ranganathan",
        "pradeepranganathan" to "Pradeep Ranganathan",
        "ashokselvan" to "Ashok Selvan",
        "arjun" to "Arjun Sarja"
    )

    private val KNOWN_ACTRESSES = mapOf(
        "poojahegde" to "Pooja Hegde",
        "rashmikamandanna" to "Rashmika Mandanna",
        "nayanthara" to "Nayanthara",
        "trisha" to "Trisha",
        "trishakrishnan" to "Trisha",
        "samantha" to "Samantha",
        "samantharuthprabhu" to "Samantha",
        "samanthaprabhu" to "Samantha",
        "saipallavi" to "Sai Pallavi",
        "keerthysuresh" to "Keerthy Suresh",
        "kajalaggarwal" to "Kajal Aggarwal",
        "tamannaah" to "Tamannaah",
        "tamannaahbhatia" to "Tamannaah",
        "shrutihaasan" to "Shruti Haasan",
        "hansikamotwani" to "Hansika Motwani",
        "anushkashetty" to "Anushka Shetty",
        "jyothika" to "Jyothika",
        "simran" to "Simran",
        "asin" to "Asin",
        "shriya" to "Shriya Saran",
        "shriyasaran" to "Shriya Saran",
        "genelia" to "Genelia D'Souza",
        "srileela" to "Sreeleela",
        "sreeleela" to "Sreeleela",
        "mrunalthakur" to "Mrunal Thakur",
        "priyankamohan" to "Priyanka Mohan",
        "priyankaarulmohan" to "Priyanka Mohan",
        "malavikamohanan" to "Malavika Mohanan",
        "meenakshichaudhary" to "Meenakshi Chaudhary",
        "mammitha" to "Mamitha Baiju",
        "mamithabaiju" to "Mamitha Baiju",
        "aishwaryarajesh" to "Aishwarya Rajesh",
        "aishwaryarai" to "Aishwarya Rai",
        "deepikapadukone" to "Deepika Padukone",
        "aliabhatt" to "Alia Bhatt",
        "nazriyanazim" to "Nazriya Nazim",
        "nivethathomas" to "Nivetha Thomas",
        "anupamaparameswaran" to "Anupama Parameswaran",
        "raashi" to "Raashii Khanna",
        "raashiikhanna" to "Raashii Khanna",
        "rakulpreetsingh" to "Rakul Preet Singh",
        "aditiraohydari" to "Aditi Rao Hydari",
        "kayadulohar" to "Kayadu Lohar"
    )

    private val KNOWN_COMPOSERS = mapOf(
        "arrahman" to "A. R. Rahman",
        "rahman" to "A. R. Rahman",
        "anirudh" to "Anirudh Ravichander",
        "anirudhravichander" to "Anirudh Ravichander",
        "ilaiyaraaja" to "Ilaiyaraaja",
        "ilayaraja" to "Ilaiyaraaja",
        "yuvanshankarraja" to "Yuvan Shankar Raja",
        "yuvan" to "Yuvan Shankar Raja",
        "harrisjayaraj" to "Harris Jayaraj",
        "devisriprasad" to "Devi Sri Prasad",
        "dsp" to "Devi Sri Prasad",
        "santhoshnarayanan" to "Santhosh Narayanan",
        "gvprakash" to "G. V. Prakash Kumar",
        "gvprakashkumar" to "G. V. Prakash Kumar",
        "thaman" to "Thaman S",
        "thamans" to "Thaman S",
        "ssthaman" to "Thaman S",
        "vidyasagar" to "Vidyasagar",
        "deva" to "Deva",
        "manisharma" to "Mani Sharma",
        "dimman" to "D. Imman",
        "hiphoptamizha" to "Hiphop Tamizha",
        "samcs" to "Sam C. S.",
        "saiabhyankkar" to "Sai Abhyankkar",
        "saiabhyankar" to "Sai Abhyankkar",
        "vijayantony" to "Vijay Antony",
        "pritam" to "Pritam",
        "arijitsingh" to "Arijit Singh",
        "amittrivedi" to "Amit Trivedi",
        "shankar" to "Shankar-Ehsaan-Loy",
        "mmkeeravani" to "M. M. Keeravani",
        "keeravani" to "M. M. Keeravani",
        "sushinsyam" to "Sushin Shyam",
        "govindvasantha" to "Govind Vasantha",
        "seanroldan" to "Sean Roldan",
        "ghibran" to "Ghibran",
        "bharadwaj" to "Bharadwaj",
        "karthikraja" to "Karthik Raja",
        "leonjames" to "Leon James"
    )

    private val KNOWN_SINGERS_NOT_HERO_VIJAY = setOf(
        "vijayprakash", "vijayyesudas", "vijaynarain", "pavijay", "vijayalakshmi", "vijaygopal"
    )

    private val DISTINCT_VIJAY_QUALIFIERS = setOf(
        "antony", "anthony", "deverakonda", "devarakonda", "sethupathi", "yesudas",
        "prakash", "narain", "narayan", "varma", "raaj", "babu", "raghavendra",
        "gopal", "tv", "krishna", "alakshmi", "lakshmi", "kumar"
    )

    fun compactKey(raw: String): String =
        raw.lowercase().replace(Regex("""[^a-z0-9]"""), "")

    fun normalizedSongNameKey(title: String): String {
        val clean = SmartMetadataScanner.cleanSongTitleOnly(title).ifBlank { title }
        return clean.lowercase()
            .replace(Regex("""\s*\(from\s+[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[^a-z0-9]"""), "")
            .ifBlank { compactKey(title) }
    }

    /**
     * Canonicalizes a person's display name so "Thalapathy Vijay"/"Joseph Vijay" -> "Vijay",
     * "Vijay Devarakonda" -> "Vijay Deverakonda", "A.R. Rahman" -> "A. R. Rahman", etc.
     * NEVER collapses "Vijay Antony" or "Vijay Deverakonda" or "Vijay Yesudas" into "Vijay"!
     */
    fun canonicalPersonName(raw: String): String {
        val trimmed = raw.trim().replace(Regex("""\s+"""), " ")
        if (trimmed.isBlank()) return ""
        val key = compactKey(trimmed)
        KNOWN_ACTORS[key]?.let { return it }
        KNOWN_ACTRESSES[key]?.let { return it }
        KNOWN_COMPOSERS[key]?.let { return it }
        if (key == "spb" || key == "spbalasubrahmanyam" || key == "spbalasubramaniam") return "S. P. Balasubrahmanyam"
        if (key == "kschithra" || key == "chithra" || key == "chitra") return "K. S. Chithra"
        return trimmed
    }

    /**
     * STRICT exact-person matcher preventing substring collisions:
     *  - target "Vijay" MATCHES "Vijay", "Joseph Vijay", "Thalapathy Vijay"
     *  - target "Vijay" REJECTS "Vijay Antony", "Vijay Deverakonda", "Vijay Sethupathi",
     *    "Vijay Yesudas", "Vijay Prakash", "Vijay Narain", "Pa. Vijay", "Vijayalakshmi"!
     */
    fun exactPersonMatches(targetCanonical: String, candidateRaw: String): Boolean {
        val tNorm = canonicalPersonName(targetCanonical)
        val cNorm = canonicalPersonName(candidateRaw)
        if (tNorm.isBlank() || cNorm.isBlank()) return false
        val tKey = compactKey(tNorm)
        val cKey = compactKey(cNorm)
        if (tKey == cKey) return true

        // Special ironclad guard for standalone "Vijay"
        if (tKey == "vijay") {
            if (cKey in KNOWN_SINGERS_NOT_HERO_VIJAY) return false
            val cWords = candidateRaw.lowercase().split(Regex("""[^a-z0-9]+""")).filter { it.isNotBlank() }
            if (cWords.any { it in DISTINCT_VIJAY_QUALIFIERS }) return false
            if (cWords.any { it == "pa" || it == "p" } && cWords.contains("vijay")) return false
            return cKey == "vijay" || cKey == "josephvijay" || cKey == "thalapathyvijay" || cKey == "ilayathalapathyvijay"
        }

        // Prevent reverse leak: target "Vijay Antony" must NEVER match standalone "Vijay"
        if (cKey == "vijay" && tKey != "vijay") return false

        val tTokens = tNorm.lowercase().split(Regex("""[^a-z0-9]+""")).filter { it.length >= 2 }
        val cTokens = cNorm.lowercase().split(Regex("""[^a-z0-9]+""")).filter { it.length >= 2 }
        if (tTokens.isEmpty() || cTokens.isEmpty()) return false
        return tTokens.size == cTokens.size && tTokens.all { it in cTokens }
    }

    /**
     * Checks if a raw credit list / string contains the exact target person (no partial leaks).
     */
    fun listContainsExactPerson(targetCanonical: String, list: List<String>): Boolean =
        list.any { exactPersonMatches(targetCanonical, it) }

    fun canonicalizeGenreBucket(raw: String): String {
        val l = raw.lowercase().trim()
        return when {
            l.contains("jolly") || l.contains("happy") || l.contains("fun") || l.contains("enjoy") ||
                l.contains("joy") || l.contains("cheerful") || l.contains("feel good") || l.contains("feelgood") ||
                l.contains("upbeat") || l.contains("breezy") || l.contains("festiv") -> "Jolly & Happy"
            l.contains("love") || l.contains("roman") || l.contains("kadhal") || l.contains("kaadhal") ||
                l.contains("affection") || l.contains("duet") -> "Love & Romance"
            l.contains("mass") || l.contains("kuthu") || l.contains("dappan") || l.contains("item") ||
                l.contains("hero entry") || l.contains("swag") -> "Mass & Kuthu"
            l.contains("party") || l.contains("dance") || l.contains("club") || l.contains("edm") ||
                l.contains("dj") || l.contains("celebration") -> "Party & Dance"
            l.contains("sad") || l.contains("heartbreak") || l.contains("breakup") || l.contains("pathos") ||
                l.contains("melanchol") || l.contains("pain") || l.contains("emotional") -> "Sad & Heartbreak"
            l.contains("gym") || l.contains("workout") || l.contains("fitness") || l.contains("motivat") ||
                l.contains("energetic") || l.contains("adrenaline") || l.contains("power") -> "Gym & Workout"
            l.contains("melod") || l.contains("chill") || l.contains("calm") || l.contains("sooth") ||
                l.contains("peace") || l.contains("night") || l.contains("acoustic") || l.contains("ambient") -> "Melody & Chill"
            l.contains("devot") || l.contains("bhakt") || l.contains("spirit") || l.contains("god") ||
                l.contains("temple") || l.contains("prayer") -> "Devotional"
            l.contains("folk") || l.contains("gaana") || l.contains("gramiya") -> "Folk & Gaana"
            l.contains("80s") || l.contains("198") -> "80s Classics"
            l.contains("90s") || l.contains("199") -> "90s Vibe"
            l.contains("2000s") || l.contains("00s") -> "2000s Hits"
            l.contains("rap") || l.contains("hip hop") || l.contains("hiphop") -> "Hip-Hop & Rap"
            l.contains("bgm") || l.contains("score") || l.contains("theme") || l.contains("instrumental") -> "BGM & Theme"
            else -> raw.trim().split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
        }
    }

    fun splitCleanPeople(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val junk = setOf("unknown", "unknown artist", "various artists", "various", "ost", "soundtrack")
        return raw
            .replace(Regex("""\b(?:feat\.?|ft\.?|with|and)\b""", RegexOption.IGNORE_CASE), ",")
            .split(Regex("""[,&/;·|\n+]"""))
            .map { it.replace(Regex("""\([^)]*\)"""), "").trim() }
            .filter { it.length >= 2 && it.lowercase() !in junk }
            .map { canonicalPersonName(it) }
            .distinctBy { compactKey(it) }
    }

    private fun fetchWikipediaFilmCredits(movie: String, year: Int, langHint: String): WikiFilmCredits {
        val cleanMovie = SmartMetadataScanner.cleanMovieName(movie).ifBlank { movie.trim() }
        if (cleanMovie.length < 2) return WikiFilmCredits()
        val cacheKey = "${compactKey(cleanMovie)}|${if (year > 0) year else 0}|${langHint.lowercase()}"
        movieCreditsCache[cacheKey]?.let { return it }

        val result = runCatching {
            val candidates = listOfNotNull(
                year.takeIf { it in 1940..2030 }?.let { "$cleanMovie ($it Indian film)" },
                year.takeIf { it in 1940..2030 && langHint.isNotBlank() }?.let { "$cleanMovie ($it $langHint film)" },
                year.takeIf { it in 1940..2030 }?.let { "$cleanMovie ($it film)" },
                langHint.takeIf { it.isNotBlank() }?.let { "$cleanMovie ($it film)" },
                "$cleanMovie (film)",
                cleanMovie
            ).distinct()
            val titlesParam = URLEncoder.encode(candidates.joinToString("|"), "UTF-8")
            val url = "https://en.wikipedia.org/w/api.php?action=query&titles=$titlesParam&redirects=1&prop=revisions&rvprop=content&rvslots=main&format=json"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500; readTimeout = 6000
                setRequestProperty("User-Agent", WIKI_UA)
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect(); return@runCatching WikiFilmCredits()
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: return@runCatching WikiFilmCredits()

            val refRegex = Regex("""<ref[^>]*>.*?</ref>|<ref[^/]*/>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val linkRegex = Regex("""\[\[(?:[^|\]]+\|)?([^\]]+)\]\]""")
            val starringRegex = Regex("""^\|\s*starring\s*=\s*(.+?)(?=\n\|\s*[a-z_]+\s*=|\n\}\})""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val musicRegex = Regex("""^\|\s*music\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
            val langRegex = Regex("""^\|\s*language\s*=\s*(.+)$""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
            val yearRegex = Regex("""\{\{\s*film\s+date\s*\|(?:\s*df\s*=\s*[a-z]+\s*\|)?\s*(\d{4})""", RegexOption.IGNORE_CASE)

            var bestCredits: WikiFilmCredits? = null
            var bestScore = -1
            val keys = pages.keys()
            while (keys.hasNext()) {
                val p = pages.optJSONObject(keys.next()) ?: continue
                val wt = p.optJSONArray("revisions")?.optJSONObject(0)
                    ?.optJSONObject("slots")?.optJSONObject("main")?.optString("*").orEmpty()
                if (!wt.contains("Infobox film", ignoreCase = true) && wt.length < 250) continue
                val pTitle = p.optString("title").lowercase()
                val rawStars = starringRegex.find(wt)?.groupValues?.getOrNull(1).orEmpty()
                    .replace(refRegex, "")
                    .replace(Regex("""\{\{\s*(?:Plainlist|Plain list|ubl|Unbulleted list|hlist)\s*\|""", RegexOption.IGNORE_CASE), "")
                    .replace("}}", "")
                    .replace(linkRegex, "$1")
                    .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), ",")
                    .replace(Regex("""^\s*\*\s*""", RegexOption.MULTILINE), ",")
                    .replace("|", ",")
                    .replace(Regex("""<[^>]+>"""), "")
                    .replace(Regex("""''+"""), "")
                val stars = splitCleanPeople(rawStars).take(8)
                val rawMusic = musicRegex.find(wt)?.groupValues?.getOrNull(1).orEmpty()
                    .replace(refRegex, "")
                    .replace(Regex("""<br\s*/?>.*$""", RegexOption.IGNORE_CASE), "")
                    .replace(linkRegex, "$1")
                    .replace(Regex("""\([^)]*\)"""), "")
                    .replace(Regex("""[{}']"""), "")
                    .trim()
                val composer = splitCleanPeople(rawMusic).firstOrNull().orEmpty()
                val rawLang = langRegex.find(wt)?.groupValues?.getOrNull(1).orEmpty()
                    .replace(refRegex, "").replace(linkRegex, "$1").trim()
                val wikiLang = listOf("Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English")
                    .firstOrNull { rawLang.contains(it, true) }.orEmpty()
                val wikiYear = yearRegex.find(wt)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?.takeIf { it in 1940..2030 } ?: 0

                var sc = 0
                if (stars.isNotEmpty()) sc += 20
                if (composer.isNotBlank()) sc += 15
                if (year > 0 && wikiYear == year) sc += 20
                if (langHint.isNotBlank() && wikiLang.equals(langHint, true)) sc += 20
                if (pTitle.contains(cleanMovie.lowercase())) sc += 10
                if (sc > bestScore && (stars.isNotEmpty() || composer.isNotBlank())) {
                    bestScore = sc
                    bestCredits = WikiFilmCredits(stars, composer, wikiYear, wikiLang)
                }
            }
            bestCredits ?: WikiFilmCredits()
        }.getOrDefault(WikiFilmCredits())

        if (result.starring.isNotEmpty() || result.composer.isNotBlank()) {
            movieCreditsCache[cacheKey] = result
        }
        return result
    }

    /**
     * Analyzes a single song before upload or during Firebase sync.
     * Uses Wikipedia film credits + Gemini AI (if configured) with smart zero-failure offline fallback.
     */
    suspend fun analyzeSong(
        title: String,
        artist: String,
        albumArtist: String,
        album: String,
        year: Int,
        genre: String,
        geminiApiKey: String,
        selectedModel: String = SmartMetadataScanner.MODEL_AUTO
    ): AnalyzedSongMetadata = withContext(Dispatchers.IO) {
        val cleanMovie = SmartMetadataScanner.cleanMovieName(album).ifBlank { album.trim() }
        val cleanTitle = SmartMetadataScanner.cleanSongTitleOnly(title).ifBlank { title.trim() }
        val cacheKey = "${normalizedSongNameKey(cleanTitle)}|${compactKey(cleanMovie)}|${if (geminiApiKey.isNotBlank()) "ai" else "local"}"
        songAnalysisCache[cacheKey]?.let { return@withContext it }

        val langHint = listOf("Tamil", "Telugu", "Malayalam", "Kannada", "Hindi", "English")
            .firstOrNull { genre.contains(it, true) || album.contains(it, true) }.orEmpty()
        val wiki = fetchWikipediaFilmCredits(cleanMovie, year, langHint)

        val splitInputArtists = (splitCleanPeople(artist) + splitCleanPeople(albumArtist))
            .distinctBy { compactKey(it) }

        if (geminiApiKey.isNotBlank()) {
            val aiResult = runGeminiAnalysis(
                title = cleanTitle,
                rawArtist = artist,
                albumArtist = albumArtist,
                movie = cleanMovie,
                year = if (wiki.year > 0) wiki.year else year,
                genre = genre,
                wikiStarring = wiki.starring,
                wikiComposer = wiki.composer,
                wikiLang = wiki.language.ifBlank { langHint },
                apiKey = geminiApiKey.trim(),
                selectedModel = selectedModel
            )
            if (aiResult != null) {
                songAnalysisCache[cacheKey] = aiResult
                return@withContext aiResult
            }
        }

        // Smart on-device fallback (splits singers, separates actor/actress/composer via Wikipedia + registries, infers mood/vibe!)
        val composer = wiki.composer.ifBlank {
            splitInputArtists.firstOrNull { compactKey(it) in KNOWN_COMPOSERS }.orEmpty()
        }.let(::canonicalPersonName)

        val actors = mutableListOf<String>()
        val actresses = mutableListOf<String>()
        for (star in wiki.starring.take(6)) {
            val k = compactKey(star)
            when {
                k in KNOWN_ACTRESSES -> actresses.add(KNOWN_ACTRESSES[k]!!)
                k in KNOWN_ACTORS -> actors.add(KNOWN_ACTORS[k]!!)
                actors.size < 2 -> actors.add(canonicalPersonName(star))
                else -> actresses.add(canonicalPersonName(star))
            }
        }

        val singers = splitInputArtists
            .filterNot { s -> composer.isNotBlank() && exactPersonMatches(composer, s) && splitInputArtists.size > 1 }
            .ifEmpty { splitInputArtists }
            .map(::canonicalPersonName)
            .distinctBy { compactKey(it) }

        val genres = inferGenresHeuristic(cleanTitle, cleanMovie, genre, if (wiki.year > 0) wiki.year else year)

        val fallback = AnalyzedSongMetadata(
            genres = genres,
            singers = singers,
            actors = actors.distinctBy { compactKey(it) }.take(3),
            actresses = actresses.distinctBy { compactKey(it) }.take(3),
            musicDirector = composer,
            movie = cleanMovie,
            year = if (wiki.year > 0) wiki.year else year,
            language = wiki.language.ifBlank { langHint },
            analyzedAtMs = System.currentTimeMillis(),
            usedAi = false
        )
        songAnalysisCache[cacheKey] = fallback
        fallback
    }

    private fun runGeminiAnalysis(
        title: String,
        rawArtist: String,
        albumArtist: String,
        movie: String,
        year: Int,
        genre: String,
        wikiStarring: List<String>,
        wikiComposer: String,
        wikiLang: String,
        apiKey: String,
        selectedModel: String
    ): AnalyzedSongMetadata? {
        val models = buildList {
            if (selectedModel.isNotBlank() && selectedModel != SmartMetadataScanner.MODEL_AUTO) add(selectedModel)
            addAll(SmartMetadataScanner.FREE_GEMINI_MODELS.take(3))
            add("gemini-2.5-flash")
        }.distinct().take(3)

        val prompt = """
Analyze this song for smart playlists (especially Indian cinema like Tamil, Telugu, Malayalam, Kannada, Hindi + global music).
Split every person cleanly into the RIGHT role! Never mix up actors, actresses, music directors, and singers.
Example: "Jolly O Gymkhana" from "Beast" (2022):
- genres: ["Jolly & Happy", "Party & Dance"]
- actors: ["Vijay"] (only lead actor who appears — NOT Vijay Antony, NOT Vijay Deverakonda!)
- actresses: ["Pooja Hegde"]
- musicDirector: "Anirudh Ravichander"
- singers: ["Vijay", "Anirudh Ravichander"] (include actor Vijay here ONLY because he actually sang it!)

Song input:
- Title: "$title"
- Raw Artist: "$rawArtist"
- Album Artist: "$albumArtist"
- Movie / Album: "$movie"
- Year: "$year"
- Genre tag: "$genre"
- Wikipedia starring hint: "${wikiStarring.joinToString(", ")}"
- Wikipedia composer hint: "$wikiComposer"
- Language hint: "$wikiLang"

Use canonical mood/genre names from:
"Jolly & Happy", "Love & Romance", "Mass & Kuthu", "Party & Dance", "Sad & Heartbreak", "Melody & Chill", "Gym & Workout", "Devotional", "Folk & Gaana", "90s Vibe", "80s Classics", "Hip-Hop & Rap", "BGM & Theme"
(pick 1 to 3 best matching vibes).

Return ONLY raw JSON (no markdown):
{"genres":["..."],"singers":["..."],"actors":["..."],"actresses":["..."],"musicDirector":"...","movie":"...","year":2022,"language":"Tamil"}
""".trimIndent()

        for (model in models) {
            val res = runCatching {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${URLEncoder.encode(apiKey, "UTF-8")}"
                val payload = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    }))
                    put("generationConfig", JSONObject().apply {
                        put("temperature", 0.1)
                        put("maxOutputTokens", 280)
                    })
                }.toString()
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; doOutput = true
                    connectTimeout = 4000; readTimeout = 8000
                    setRequestProperty("Content-Type", "application/json")
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                if (conn.responseCode !in 200..299) {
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

                fun readArr(key: String): List<String> {
                    val a = o.optJSONArray(key) ?: return emptyList()
                    return buildList {
                        for (i in 0 until a.length()) {
                            val v = a.optString(i).trim()
                            if (v.length >= 2 && !v.equals("unknown", true) && !v.equals("none", true)) add(v)
                        }
                    }
                }

                val genres = readArr("genres").map(::canonicalizeGenreBucket).distinct().take(3)
                val singers = readArr("singers").map(::canonicalPersonName).distinctBy { compactKey(it) }
                val actors = readArr("actors").map(::canonicalPersonName).distinctBy { compactKey(it) }
                val actresses = readArr("actresses").map(::canonicalPersonName).distinctBy { compactKey(it) }
                val composer = o.optString("musicDirector").trim()
                    .takeIf { it.length >= 2 && !it.equals("unknown", true) && !it.equals("none", true) }
                    ?.let(::canonicalPersonName)
                    ?: wikiComposer
                val outMovie = o.optString("movie").trim().ifBlank { movie }
                val outYear = o.optInt("year", 0).takeIf { it in 1940..2030 } ?: year
                val outLang = o.optString("language").trim().ifBlank { wikiLang }

                AnalyzedSongMetadata(
                    genres = genres.ifEmpty { inferGenresHeuristic(title, outMovie, genre, outYear) },
                    singers = singers,
                    actors = actors,
                    actresses = actresses,
                    musicDirector = composer,
                    movie = outMovie,
                    year = outYear,
                    language = outLang,
                    analyzedAtMs = System.currentTimeMillis(),
                    usedAi = true
                )
            }.getOrNull()
            if (res != null && res.hasStructuredData) return res
        }
        return null
    }

    private fun inferGenresHeuristic(title: String, movie: String, rawGenre: String, year: Int): List<String> {
        val hay = "$title $movie $rawGenre".lowercase()
        val out = linkedSetOf<String>()
        if (Regex("""\b(jolly|happy|fun|gymkhana|enjoy|vibe|smile|celebrat|chilla|chillax|kalyanam|wedding|holiday|good)\b""").containsMatchIn(hay)) {
            out.add("Jolly & Happy")
        }
        if (Regex("""\b(love|kadhal|kaadhal|neethane|uyire|poove|munbe|unakkaga|vaseegara|roman|heart|penne|prema|ishq|pyaar|dil|anbe|kannamma)\b""").containsMatchIn(hay)) {
            out.add("Love & Romance")
        }
        if (Regex("""\b(mass|kuthu|verithanam|vaathi|badass|hukum|naa ready|aalaporaan|mersal|don|beast|rowdy|arabic kuthu|dappan)\b""").containsMatchIn(hay)) {
            out.add("Mass & Kuthu")
        }
        if (Regex("""\b(party|dance|disco|dj|club|nach|beat|whistle|gymkhana|arabic kuthu|dheem)\b""").containsMatchIn(hay)) {
            out.add("Party & Dance")
        }
        if (Regex("""\b(sad|pain|cry|tears|heartbreak|alone|miss|po nee|kanave|pirai|marakkuma|breakup|pathos|melanchol)\b""").containsMatchIn(hay)) {
            out.add("Sad & Heartbreak")
        }
        if (Regex("""\b(gym|workout|power|fire|rage|thunder|rise|run|beast mode|unstoppable|motivation)\b""").containsMatchIn(hay)) {
            out.add("Gym & Workout")
        }
        if (Regex("""\b(melod|chill|calm|rain|night|breeze|lullaby|acoustic|thendral|nilave)\b""").containsMatchIn(hay)) {
            out.add("Melody & Chill")
        }
        if (Regex("""\b(devot|bhakt|temple|shiva|muruga|amman|krishna|allah|jesus|prayer|om)\b""").containsMatchIn(hay)) {
            out.add("Devotional")
        }
        if (Regex("""\b(theme|bgm|score|instrumental|symphony)\b""").containsMatchIn(hay)) {
            out.add("BGM & Theme")
        }
        if (year in 1980..1989) out.add("80s Classics")
        else if (year in 1990..1999) out.add("90s Vibe")
        if (out.isEmpty() && rawGenre.isNotBlank() && !rawGenre.equals("music", true) &&
            rawGenre.lowercase() !in setOf("tamil", "telugu", "malayalam", "kannada", "hindi", "english", "soundtrack", "indian")
        ) {
            out.add(canonicalizeGenreBucket(rawGenre))
        }
        return out.take(3)
    }
}
