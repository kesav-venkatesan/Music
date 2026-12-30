package com.applemusicoffline.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.min

/**
 * Generates and caches crisp 512x512 Apple Music–style playlist covers:
 *  - Era / Decade playlists ("90s Vibe", "80s Classics", "2000s Nostalgia", "2010s Hits", etc.):
 *    Unique rich color palette per decade with bold centered "90s" / "80s" typography!
 *  - "<Decade> Music" (e.g. "90s Music"): fetches a real relevant retro music image from
 *    Wikipedia / Wikimedia Commons, falling back cleanly to the bold decade poster if unavailable.
 *  - Artist / Actor / Director / Lyricist playlists ("Ilaiyaraaja Hits", "Dhanush Hits",
 *    "Vignesh Shivan Hits", "Ajith Hits", etc.): fetches their real portrait photo from Wikipedia,
 *    top-biased square-cropped so faces never get clipped!
 *  - Mood / Theme playlists ("Love and Romance", "Sad and Heartbreak", "Gym & Workout", etc.):
 *    fetches a real matching photo from Wikimedia Commons with atmospheric color grading, or
 *    renders a rich mood-specific gradient card when offline.
 */
object PlaylistArtworkGenerator {

    private const val COVER_SIZE = 512
    private const val USER_AGENT = "AppleMusicOffline/1.9 (Android music player; contact: local@offline.app)"

    private data class DecadePalette(
        val label: String,
        val topHex: String,
        val midHex: String,
        val accentHex: String,
        val glowHex: String,
        val defaultSubtitle: String
    )

    private val DECADE_PALETTES = mapOf(
        "60s" to DecadePalette("60s", "#2E1A0B", "#6B3F14", "#E09F3E", "#FFD166", "GOLDEN ERA"),
        "70s" to DecadePalette("70s", "#3B150B", "#9A3412", "#F97316", "#FDBA74", "RETRO GOLD"),
        "80s" to DecadePalette("80s", "#240B42", "#6D1A7B", "#FF2D95", "#C084FC", "SYNTH & CLASSIC"),
        "90s" to DecadePalette("90s", "#04262E", "#0B6B65", "#1DE9B6", "#38BDF8", "CLASSIC VIBES"),
        "2000s" to DecadePalette("2000s", "#071A47", "#1445A8", "#38A3FF", "#60A5FA", "NOSTALGIA"),
        "2010s" to DecadePalette("2010s", "#38091A", "#8C163B", "#FF375F", "#FB7185", "MODERN HITS"),
        "2020s" to DecadePalette("2020s", "#120B36", "#3B248A", "#9D7BFF", "#64D2FF", "NEW WAVE")
    )

    private val PERSON_ALIASES = mapOf(
        "ajith" to "Ajith Kumar",
        "thala ajith" to "Ajith Kumar",
        "ak" to "Ajith Kumar",
        "vijay" to "Vijay (actor)",
        "thalapathy" to "Vijay (actor)",
        "thalapathy vijay" to "Vijay (actor)",
        "rajini" to "Rajinikanth",
        "superstar" to "Rajinikanth",
        "kamal" to "Kamal Haasan",
        "suriya" to "Suriya",
        "vikram" to "Vikram (actor)",
        "chiyaan vikram" to "Vikram (actor)",
        "dhanush" to "Dhanush",
        "karthi" to "Karthi",
        "sk" to "Sivakarthikeyan",
        "sivakarthikeyan" to "Sivakarthikeyan",
        "simbu" to "Silambarasan",
        "str" to "Silambarasan",
        "vijay sethupathi" to "Vijay Sethupathi",
        "vs" to "Vijay Sethupathi",
        "madhavan" to "R. Madhavan",
        "nayanthara" to "Nayanthara",
        "trisha" to "Trisha Krishnan",
        "samantha" to "Samantha Ruth Prabhu",
        "rashmika" to "Rashmika Mandanna",
        "sai pallavi" to "Sai Pallavi",
        "ilayaraja" to "Ilaiyaraaja",
        "ilaiyaraaja" to "Ilaiyaraaja",
        "ilaiyaraja" to "Ilaiyaraaja",
        "arr" to "A. R. Rahman",
        "ar rahman" to "A. R. Rahman",
        "a r rahman" to "A. R. Rahman",
        "anirudh" to "Anirudh Ravichander",
        "yuvan" to "Yuvan Shankar Raja",
        "ysr" to "Yuvan Shankar Raja",
        "harris" to "Harris Jayaraj",
        "harris jayaraj" to "Harris Jayaraj",
        "dsp" to "Devi Sri Prasad",
        "gv prakash" to "G. V. Prakash Kumar",
        "g v prakash" to "G. V. Prakash Kumar",
        "santhosh narayanan" to "Santhosh Narayanan",
        "sana" to "Santhosh Narayanan",
        "vignesh shivan" to "Vignesh Shivan",
        "vikky" to "Vignesh Shivan",
        "sai abhyankkar" to "Sai Abhyankkar",
        "sai abhyankar" to "Sai Abhyankkar",
        "spb" to "S. P. Balasubrahmanyam",
        "s p balasubrahmanyam" to "S. P. Balasubrahmanyam",
        "janaki" to "S. Janaki",
        "chithra" to "K. S. Chithra",
        "shreya ghoshal" to "Shreya Ghoshal",
        "sid sriram" to "Sid Sriram",
        "pradeep kumar" to "Pradeep Kumar (singer)",
        "allu arjun" to "Allu Arjun",
        "mahesh babu" to "Mahesh Babu",
        "prabhas" to "Prabhas",
        "jr ntr" to "N. T. Rama Rao Jr.",
        "ram charan" to "Ram Charan",
        "mohanlal" to "Mohanlal",
        "mammootty" to "Mammootty",
        "fahadh faasil" to "Fahadh Faasil",
        "srk" to "Shah Rukh Khan",
        "shah rukh khan" to "Shah Rukh Khan",
        "arijit singh" to "Arijit Singh"
    )

    private val STRIP_SUFFIX_REGEX = Regex(
        """\b(hits?|classics?|evergreen|best of|essentials?|special|vibes?|playlist|collection|melodies|melody|beats?|bangers?|songs?|music|mix|non[\s-]*stop|top|all[\s-]*time|super|golden|retro|ultimate|favourites?|favorites?|mood|tunes?|tracks?|tamil|telugu|malayalam|kannada|hindi|english|indian|mass|kuthu|love|sad|party|workout|gym|chill|actor|director|singer|composer|lyricist|movie|movies|from|the|of|and|&|for|by|with)\b""",
        RegexOption.IGNORE_CASE
    )

    private data class MoodVisualSpec(
        val keywords: List<String>,
        val commonsQueries: List<String>,
        val colors: Triple<String, String, String>,
        val subtitle: String
    )

    private val MOOD_SPECS = listOf(
        MoodVisualSpec(
            keywords = listOf("love", "romance", "romantic", "kadhal", "kaadhal", "heart", "valentine", "prema", "ishq"),
            commonsQueries = listOf("romantic couple sunset silhouette", "red rose bokeh dark", "love heart sunset"),
            colors = Triple("#3B0A1D", "#9B1745", "#FF4D79"),
            subtitle = "LOVE & ROMANCE"
        ),
        MoodVisualSpec(
            keywords = listOf("sad", "heartbreak", "breakup", "pain", "alone", "lonely", "pathos", "melancholy", "tears"),
            commonsQueries = listOf("rain drops window night", "lonely silhouette rain street", "dark moody ocean clouds"),
            colors = Triple("#0E1726", "#23395B", "#5C80BC"),
            subtitle = "SAD & HEARTBREAK"
        ),
        MoodVisualSpec(
            keywords = listOf("gym", "workout", "fitness", "beast", "energy", "run", "power", "motivation"),
            commonsQueries = listOf("dumbbell gym fitness dark", "barbell workout gym", "athlete running silhouette"),
            colors = Triple("#1F1209", "#8A2C0F", "#FF6B1A"),
            subtitle = "ENERGY & WORKOUT"
        ),
        MoodVisualSpec(
            keywords = listOf("mass", "kuthu", "party", "dance", "club", "celebration", "dj", "banger"),
            commonsQueries = listOf("concert crowd stage lights", "music festival neon laser", "nightclub lights crowd"),
            colors = Triple("#2A0845", "#7B1FA2", "#FF2A85"),
            subtitle = "DANCE & ENERGY"
        ),
        MoodVisualSpec(
            keywords = listOf("chill", "night drive", "late night", "lo-fi", "lofi", "relax", "drive", "midnight"),
            commonsQueries = listOf("night highway city lights car", "neon street night rain", "moonlight calm ocean night"),
            colors = Triple("#071426", "#0F3D5E", "#38BDF8"),
            subtitle = "CHILL & NIGHT DRIVE"
        ),
        MoodVisualSpec(
            keywords = listOf("focus", "study", "bgm", "instrumental", "ambient", "work", "calm", "peace"),
            commonsQueries = listOf("headphones minimal dark desk", "vinyl record player dark", "acoustic guitar moody light"),
            colors = Triple("#0E201D", "#1E4D44", "#34D399"),
            subtitle = "FOCUS & BGM"
        ),
        MoodVisualSpec(
            keywords = listOf("rain", "monsoon", "weather"),
            commonsQueries = listOf("raindrops glass window bokeh", "rainy street reflection lights"),
            colors = Triple("#0B1B2B", "#1E3A5F", "#64D2FF"),
            subtitle = "RAINY DAY"
        ),
        MoodVisualSpec(
            keywords = listOf("devotional", "bhakti", "god", "temple", "spiritual", "prayer"),
            commonsQueries = listOf("oil lamp diya flame dark", "south indian temple lamp"),
            colors = Triple("#2E1907", "#7A3B0E", "#F59E0B"),
            subtitle = "DEVOTIONAL"
        ),
        MoodVisualSpec(
            keywords = listOf("folk", "gaana", "village", "classical", "carnatic"),
            commonsQueries = listOf("indian classical musical instrument", "tabla sitar warm light"),
            colors = Triple("#2E1310", "#7D2C1D", "#E76F51"),
            subtitle = "FOLK & ROOTS"
        ),
        MoodVisualSpec(
            keywords = listOf("lossless", "hi-res", "vault", "studio", "audiophile"),
            commonsQueries = listOf("studio headphones microphone dark", "audio mixer console lights"),
            colors = Triple("#121218", "#2B2D42", "#9D7BFF"),
            subtitle = "HI-RES VAULT"
        )
    )

    private fun coversDir(context: Context): File =
        File(context.filesDir, "playlist_covers").apply { if (!exists()) mkdirs() }

    private fun normKey(raw: String): String =
        raw.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_').take(60).ifBlank { "playlist" }

    private fun extractDecadeKey(title: String): String? {
        val low = title.lowercase()
        return when {
            Regex("""\b(1960s?|60s|sixties)\b""").containsMatchIn(low) -> "60s"
            Regex("""\b(1970s?|70s|seventies)\b""").containsMatchIn(low) -> "70s"
            Regex("""\b(1980s?|80s|eighties)\b""").containsMatchIn(low) -> "80s"
            Regex("""\b(1990s?|90s|nineties)\b""").containsMatchIn(low) -> "90s"
            Regex("""\b(2000s?|00s|two thousands)\b""").containsMatchIn(low) -> "2000s"
            Regex("""\b(2010s?|10s)\b""").containsMatchIn(low) -> "2010s"
            Regex("""\b(2020s?|20s)\b""").containsMatchIn(low) -> "2020s"
            else -> null
        }
    }

    /** Returns true when this cover path is a bold generated decade poster (no extra overlay needed). */
    fun isGeneratedEraPoster(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val name = File(path).name
        return name.startsWith("pl_era_")
    }

    /**
     * Synchronously returns a cached cover file path if already generated/fetched for [title].
     */
    fun getCachedCoverPath(context: Context, title: String): String? {
        val key = normKey(title)
        val dir = coversDir(context)
        val era = extractDecadeKey(title)
        if (era != null) {
            val eraFile = File(dir, "pl_era_${key}.jpg")
            if (eraFile.exists() && eraFile.length() > 1024L) return eraFile.absolutePath
        }
        val stdFile = File(dir, "pl_img_${key}.jpg")
        if (stdFile.exists() && stdFile.length() > 1024L) return stdFile.absolutePath
        return null
    }

    /**
     * Ensures a relevant, high-quality cover image exists for [title] on disk and returns its path.
     *  - Cached on disk so repeat calls are instant.
     *  - Pass [forceRefresh] = true to re-fetch/re-render.
     */
    suspend fun fetchOrGenerateCover(
        context: Context,
        title: String,
        category: String = "",
        forceRefresh: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return@withContext null

        if (!forceRefresh) {
            getCachedCoverPath(context, cleanTitle)?.let { return@withContext it }
        }

        val key = normKey(cleanTitle)
        val dir = coversDir(context)
        val low = cleanTitle.lowercase()
        val decadeKey = extractDecadeKey(cleanTitle)

        // 1. DECADE / ERA PLAYLISTS
        if (decadeKey != null) {
            val palette = DECADE_PALETTES[decadeKey] ?: DECADE_PALETTES["90s"]!!
            val wantsMusicPhoto = Regex("""\bmusic\b""").containsMatchIn(low) &&
                !Regex("""\bvibes?\b""").containsMatchIn(low)

            if (wantsMusicPhoto) {
                val photoBmp = fetchWikimediaPhoto(
                    listOf(
                        "${decadeKey.replace("s", "")}0s music cassette",
                        "19${decadeKey.replace("s", "")}s music",
                        "vintage cassette tape retro music"
                    )
                ) ?: fetchWikipediaImage("${decadeKey} music")
                if (photoBmp != null) {
                    val out = File(dir, "pl_img_${key}.jpg")
                    val composed = composePhotoCover(photoBmp, tintHex = palette.accentHex, addScrim = true)
                    if (saveJpeg(composed, out)) return@withContext out.absolutePath
                }
            }

            // Bold colored Apple Music–style decade poster ("90s", "80s", "2000s", etc.!)
            val subtitle = when {
                low.contains("vibe") -> "VIBE"
                low.contains("classic") -> "CLASSICS"
                low.contains("hit") -> "HITS"
                low.contains("love") || low.contains("romance") -> "ROMANCE"
                low.contains("sad") -> "MELANCHOLY"
                low.contains("party") -> "PARTY"
                low.contains("retro") -> "RETRO"
                low.contains("nostalgia") -> "NOSTALGIA"
                low.contains("gold") -> "GOLDEN ERA"
                low.contains("music") -> "MUSIC"
                else -> palette.defaultSubtitle
            }
            val out = File(dir, "pl_era_${key}.jpg")
            val bmp = renderDecadePoster(palette, subtitle)
            if (saveJpeg(bmp, out)) return@withContext out.absolutePath
        }

        // 2. MOOD / ACTIVITY / THEME PLAYLISTS (Love & Romance, Sad & Heartbreak, Gym, Mass, etc.)
        val moodSpec = MOOD_SPECS.firstOrNull { spec ->
            spec.keywords.any { kw -> low.contains(kw) }
        }
        if (moodSpec != null && !category.equals("Actor Hits", true) && !category.equals("Artist Hits", true)) {
            val out = File(dir, "pl_img_${key}.jpg")
            val photoBmp = fetchWikimediaPhoto(moodSpec.commonsQueries)
            val finalBmp = if (photoBmp != null) {
                composePhotoCover(photoBmp, tintHex = moodSpec.colors.third, addScrim = true)
            } else {
                renderMoodPoster(cleanTitle, moodSpec.subtitle, moodSpec.colors)
            }
            if (saveJpeg(finalBmp, out)) return@withContext out.absolutePath
        }

        // 3. PERSON (Actor / Composer / Lyricist / Singer — e.g. Ilaiyaraaja Hits, Dhanush Hits, Vignesh Shivan Hits, Ajith Hits)
        val personQuery = extractPersonSearchName(cleanTitle)
        if (personQuery != null) {
            val out = File(dir, "pl_img_${key}.jpg")
            val resolvedWikiTitle = PERSON_ALIASES[personQuery.lowercase()] ?: resolveWikipediaTitle(personQuery) ?: personQuery
            val portrait = fetchWikipediaImage(resolvedWikiTitle)
                ?: fetchWikipediaImage(personQuery)
                ?: fetchWikimediaPhoto(listOf("$personQuery portrait", "$personQuery indian"))
            if (portrait != null) {
                val composed = composePhotoCover(portrait, tintHex = null, addScrim = true, topBias = true)
                if (saveJpeg(composed, out)) return@withContext out.absolutePath
            }
        }

        // 4. GENERIC SUBJECT PHOTO SEARCH (Wikipedia / Wikimedia Commons)
        val cleanedSubject = cleanTitle.replace(STRIP_SUFFIX_REGEX, " ").replace(Regex("""\s+"""), " ").trim()
        if (cleanedSubject.length >= 3) {
            val out = File(dir, "pl_img_${key}.jpg")
            val bmp = fetchWikipediaImage(cleanedSubject)
                ?: fetchWikimediaPhoto(listOf(cleanedSubject, "$cleanedSubject music"))
            if (bmp != null) {
                val composed = composePhotoCover(bmp, tintHex = null, addScrim = true)
                if (saveJpeg(composed, out)) return@withContext out.absolutePath
            }
        }

        // 5. BEAUTIFUL DETERMINISTIC GRADIENT POSTER FALLBACK
        val out = File(dir, "pl_era_${key}.jpg")
        val fallbackBmp = renderTitlePoster(cleanTitle, category.ifBlank { "PLAYLIST" })
        if (saveJpeg(fallbackBmp, out)) out.absolutePath else null
    }

    private fun extractPersonSearchName(rawTitle: String): String? {
        val low = rawTitle.lowercase().trim()
        // Check exact alias match inside cleaned phrase first
        val stripped = rawTitle
            .replace(STRIP_SUFFIX_REGEX, " ")
            .replace(Regex("""[^A-Za-z.\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (stripped.length < 2) return null
        val strippedLow = stripped.lowercase()
        PERSON_ALIASES[strippedLow]?.let { return stripped }
        PERSON_ALIASES[low]?.let { return it }
        // Accept 1–4 word clean proper names
        val words = stripped.split(" ").filter { it.isNotBlank() }
        return if (words.size in 1..4) stripped else null
    }

    private fun resolveWikipediaTitle(query: String): String? = runCatching {
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "https://en.wikipedia.org/w/api.php?action=opensearch&search=$enc&limit=5&namespace=0&format=json"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4500; readTimeout = 5000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching null }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val arr = org.json.JSONArray(body)
        val titles = arr.optJSONArray(1) ?: return@runCatching null
        val descs = arr.optJSONArray(2)
        // Prefer film/music person entries over unrelated disambiguations
        var fallback: String? = null
        for (i in 0 until titles.length()) {
            val t = titles.optString(i).trim()
            val d = descs?.optString(i)?.lowercase().orEmpty()
            if (t.isBlank()) continue
            if (fallback == null) fallback = t
            if (d.contains("actor") || d.contains("composer") || d.contains("music") ||
                d.contains("singer") || d.contains("lyricist") || d.contains("director") ||
                d.contains("film") || d.contains("musician") || d.contains("indian")
            ) {
                return@runCatching t
            }
        }
        fallback
    }.getOrNull()

    private fun fetchWikipediaImage(pageTitle: String): Bitmap? = runCatching {
        val enc = URLEncoder.encode(pageTitle, "UTF-8")
        val url = "https://en.wikipedia.org/w/api.php?action=query&titles=$enc&redirects=1&prop=pageimages&piprop=thumbnail&pithumbsize=640&format=json"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4500; readTimeout = 6000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching null }
        val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        conn.disconnect()
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return@runCatching null
        val firstKey = pages.keys().asSequence().firstOrNull() ?: return@runCatching null
        val page = pages.optJSONObject(firstKey) ?: return@runCatching null
        if (page.optInt("pageid", -1) <= 0) return@runCatching null
        val src = page.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
            ?: return@runCatching null
        val lowSrc = src.lowercase()
        if (lowSrc.contains(".svg") || lowSrc.contains("logo") || lowSrc.contains("flag") || lowSrc.contains("disambig")) {
            return@runCatching null
        }
        downloadBitmap(src)
    }.getOrNull()

    private fun fetchWikimediaPhoto(queries: List<String>): Bitmap? {
        for (q in queries) {
            val bmp = runCatching {
                val enc = URLEncoder.encode("$q filetype:bitmap", "UTF-8")
                val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$enc&gsrlimit=8&prop=imageinfo&iiprop=url|mime|size&iiurlwidth=640&format=json"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000; readTimeout = 6500
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching null }
                val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                conn.disconnect()
                val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return@runCatching null
                val keys = pages.keys().asSequence().toList()
                for (k in keys) {
                    val p = pages.optJSONObject(k) ?: continue
                    val title = p.optString("title").lowercase()
                    if (title.contains("logo") || title.contains("icon") || title.contains("diagram") ||
                        title.contains("map") || title.contains("chart") || title.contains("coat of arms") ||
                        title.contains("flag") || title.contains("poster") || title.contains("stamp")
                    ) continue
                    val ii = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val mime = ii.optString("mime").lowercase()
                    if (mime != "image/jpeg" && mime != "image/png" && mime != "image/webp") continue
                    val w = ii.optInt("width", 0)
                    val h = ii.optInt("height", 0)
                    if (w < 320 || h < 260) continue
                    val ratio = w.toFloat() / h.toFloat().coerceAtLeast(1f)
                    if (ratio > 2.4f || ratio < 0.45f) continue
                    val imgUrl = ii.optString("thumburl").ifBlank { ii.optString("url") }
                    if (imgUrl.isBlank()) continue
                    val downloaded = downloadBitmap(imgUrl)
                    if (downloaded != null) return@runCatching downloaded
                }
                null
            }.getOrNull()
            if (bmp != null) return bmp
        }
        return null
    }

    private fun downloadBitmap(imageUrl: String): Bitmap? = runCatching {
        val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 5000
            readTimeout = 7000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        if (conn.responseCode !in 200..299) { conn.disconnect(); return@runCatching null }
        val bytes = conn.inputStream.use { it.readBytes() }
        conn.disconnect()
        if (bytes.size < 2048) return@runCatching null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > COVER_SIZE * 2 && opts.outHeight / sample > COVER_SIZE * 2) {
            sample *= 2
        }
        val decOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decOpts)
    }.getOrNull()

    private fun composePhotoCover(
        src: Bitmap,
        tintHex: String? = null,
        addScrim: Boolean = true,
        topBias: Boolean = false
    ): Bitmap {
        val out = Bitmap.createBitmap(COVER_SIZE, COVER_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val minDim = min(src.width, src.height)
        val left = (src.width - minDim) / 2
        val top = if (topBias) ((src.height - minDim) * 0.16f).toInt() else (src.height - minDim) / 2
        val srcRect = Rect(left, top, left + minDim, top + minDim)
        val dstRect = Rect(0, 0, COVER_SIZE, COVER_SIZE)
        canvas.drawBitmap(src, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        if (!tintHex.isNullOrBlank()) {
            val tint = runCatching { Color.parseColor(tintHex) }.getOrDefault(Color.TRANSPARENT)
            if (tint != Color.TRANSPARENT) {
                val wash = Paint().apply {
                    color = Color.argb(36, Color.red(tint), Color.green(tint), Color.blue(tint))
                }
                canvas.drawRect(0f, 0f, COVER_SIZE.toFloat(), COVER_SIZE.toFloat(), wash)
            }
        }
        if (addScrim) {
            val scrim = Paint().apply {
                shader = LinearGradient(
                    0f, COVER_SIZE * 0.45f, 0f, COVER_SIZE.toFloat(),
                    intArrayOf(Color.TRANSPARENT, Color.argb(150, 0, 0, 0)),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, COVER_SIZE.toFloat(), COVER_SIZE.toFloat(), scrim)
        }
        return out
    }

    /**
     * Renders an unmistakable Apple Music–style bold colored decade poster ("90s", "80s", "2000s"...)
     * with unique colors per decade, subtle ambient glow orbs & fine vinyl groove accents.
     */
    private fun renderDecadePoster(palette: DecadePalette, subtitle: String): Bitmap {
        val size = COVER_SIZE.toFloat()
        val bmp = Bitmap.createBitmap(COVER_SIZE, COVER_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val cTop = Color.parseColor(palette.topHex)
        val cMid = Color.parseColor(palette.midHex)
        val cAcc = Color.parseColor(palette.accentHex)
        val cGlow = Color.parseColor(palette.glowHex)

        // Rich diagonal base gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size, size,
                intArrayOf(cTop, cMid, cAcc),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size, size, bgPaint)

        // Soft glowing ambient orbs
        val orb1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                size * 0.18f, size * 0.22f, size * 0.55f,
                intArrayOf(Color.argb(120, Color.red(cGlow), Color.green(cGlow), Color.blue(cGlow)), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(size * 0.18f, size * 0.22f, size * 0.55f, orb1)

        val orb2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                size * 0.85f, size * 0.82f, size * 0.5f,
                intArrayOf(Color.argb(145, Color.red(cAcc), Color.green(cAcc), Color.blue(cAcc)), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(size * 0.85f, size * 0.82f, size * 0.5f, orb2)

        // Subtle vinyl concentric rings in background
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb(30, 255, 255, 255)
        }
        for (r in listOf(148f, 182f, 216f, 250f)) {
            canvas.drawCircle(size * 0.5f, size * 0.5f, r, ringPaint)
        }

        // Top-left subtle pill badge
        val pillText = "ESSENTIALS"
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 255, 255, 255)
        }
        val pillRect = RectF(34f, 34f, 152f, 64f)
        canvas.drawRoundRect(pillRect, 15f, 15f, badgePaint)
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f
            letterSpacing = 0.12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(pillText, pillRect.centerX(), pillRect.centerY() + 5f, pillTextPaint)

        // Huge crisp decade typography ("90s", "80s", "2000s"...)
        val labelLen = palette.label.length
        val bigTextSize = when {
            labelLen <= 3 -> 196f
            labelLen == 4 -> 162f
            else -> 132f
        }
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, 0, 0, 0)
            textSize = bigTextSize
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = -0.04f
        }
        val bigTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = bigTextSize
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = -0.04f
        }
        val textBaseline = size * 0.56f
        canvas.drawText(palette.label, size * 0.5f, textBaseline + 7f, shadowPaint)
        canvas.drawText(palette.label, size * 0.5f, textBaseline, bigTextPaint)

        // Crisp tracked subtitle below ("VIBE", "CLASSICS", "HITS", etc.)
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 255, 255, 255)
            textSize = 26f
            letterSpacing = 0.24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(subtitle.uppercase(), size * 0.5f, textBaseline + 56f, subPaint)

        // Hairline accent bar
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 255, 255, 255)
        }
        canvas.drawRoundRect(RectF(size * 0.42f, textBaseline + 78f, size * 0.58f, textBaseline + 83f), 3f, 3f, barPaint)

        return bmp
    }

    private fun renderMoodPoster(title: String, subtitle: String, colors: Triple<String, String, String>): Bitmap {
        val size = COVER_SIZE.toFloat()
        val bmp = Bitmap.createBitmap(COVER_SIZE, COVER_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val c1 = Color.parseColor(colors.first)
        val c2 = Color.parseColor(colors.second)
        val c3 = Color.parseColor(colors.third)
        canvas.drawRect(
            0f, 0f, size, size,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, size, size, intArrayOf(c1, c2, c3), null, Shader.TileMode.CLAMP)
            }
        )
        canvas.drawCircle(
            size * 0.78f, size * 0.22f, size * 0.48f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    size * 0.78f, size * 0.22f, size * 0.48f,
                    intArrayOf(Color.argb(120, Color.red(c3), Color.green(c3), Color.blue(c3)), Color.TRANSPARENT),
                    null, Shader.TileMode.CLAMP
                )
            }
        )
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 255, 255, 255)
            textSize = 16f
            letterSpacing = 0.20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(subtitle, size * 0.5f, size * 0.38f, subPaint)

        drawWrappedCenteredTitle(canvas, title, size * 0.50f, size * 0.80f, 52f)
        return bmp
    }

    private fun renderTitlePoster(title: String, category: String): Bitmap {
        val palettes = listOf(
            Triple("#2D1136", "#6D28D9", "#EC4899"),
            Triple("#0A2540", "#1D4ED8", "#38BDF8"),
            Triple("#102A22", "#047857", "#34D399"),
            Triple("#3B1510", "#B45309", "#FBBF24"),
            Triple("#2B0A18", "#9F1239", "#FB7185")
        )
        val p = palettes[abs(title.hashCode()) % palettes.size]
        return renderMoodPoster(title, category.uppercase().take(18), p)
    }

    private fun drawWrappedCenteredTitle(canvas: Canvas, title: String, centerY: Float, maxWidth: Float, baseSize: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = baseSize
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val words = title.split(" ").filter { it.isNotBlank() }
        val lines = mutableListOf<String>()
        var current = ""
        for (w in words) {
            val test = if (current.isEmpty()) w else "$current $w"
            if (paint.measureText(test) <= maxWidth) {
                current = test
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = w
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        val showLines = lines.take(3)
        val lineH = baseSize * 1.18f
        var y = centerY - ((showLines.size - 1) * lineH) / 2f + baseSize * 0.35f
        for (line in showLines) {
            canvas.drawText(line, COVER_SIZE / 2f, y, paint)
            y += lineH
        }
    }

    private fun saveJpeg(bmp: Bitmap, dest: File): Boolean = runCatching {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        dest.exists() && dest.length() > 1024L
    }.getOrDefault(false)
}
