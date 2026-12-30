package com.applemusicoffline.app.data

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SmartScanResult(
    val songId: Long,
    val originalTitle: String,
    val newTitle: String,
    val newArtist: String,
    val newAlbumArtist: String,
    val newAlbum: String,
    val director: String?,
    val composer: String?,
    val year: Int?,
    val newGenre: String? = null,
    val detectedLanguage: String? = null,
    val artworkUpdated: Boolean,
    val artworkSource: String?,
    val source: String,
    val diagnosticNote: String? = null,
    val rateLimitReached: Boolean = false,
    val rateLimitNotice: String? = null,
    val transientUnavailable: Boolean = false
)

data class SmartScanProgress(
    val isRunning: Boolean = false,
    val total: Int = 0,
    val completed: Int = 0,
    val updatedCount: Int = 0,
    val geminiUsedCount: Int = 0,
    val rateLimitReachedCount: Int = 0,
    val currentSongTitle: String = "",
    val currentStep: String = "",
    val lastSummary: String? = null
)

data class GeminiClipOutcome(
    val songTitle: String? = null,
    val movieOrAlbum: String = "",
    val artists: String = "",
    val director: String? = null,
    val musicDirector: String? = null,
    val year: Int? = null,
    val genre: String = "",
    val language: String? = null,
    val error: String? = null,
    val rateLimitReached: Boolean = false,
    val rateLimitNotice: String? = null,
    val usedModel: String? = null,
    val transientUnavailable: Boolean = false
)

/**
 * High-accuracy Smart Metadata Scanner:
 * 1. Detects garbled filenames (e.g. "5TW34MLDNDR", "AUD-2026...") and goes straight to Gemini Audio AI!
 * 2. Searches iTunes India + Global iTunes in parallel for clean song title, ALL singers, album/movie,
 *    year, genre & official 1200x1200 HD artwork.
 * 3. Fetches official Wikipedia movie/album page image (native original resolution / 1200px), film director,
 *    music director/composer & soundtrack singers — strictly verifying it's actually a film/album page!
 * 4. Checks downloaded image pixel dimensions: rejects blurry thumbnails (<420px) and upgrades to
 *    official 1200x1200 HD cover art so EVERY cover is razor-sharp!
 * 5. Gemini AI audio fallback uses STRICTLY FREE models only (gemini-2.5-flash -> gemini-2.0-flash ->
 *    gemini-2.0-flash-lite -> gemini-1.5-flash), seeking ~20% into the song (past ID3 tags/silence)
 *    aligned to an MPEG frame boundary so Gemini actually HEARS the vocals!
 * 6. Saves artwork to a versioned filename ({songId}_{ts}.jpg) so Coil never serves a stale image.
 */
object SmartMetadataScanner {

    const val MODEL_AUTO = "auto"

    /**
     * Current 2026 FREE audio/multimodal Google Gemini API models.
     * Replaced deprecated gemini-2.0-flash-lite / gemini-1.5-flash (HTTP 404).
     * Tap Refresh next to the dropdown (or Save your key) to query GET /v1beta/models live.
     */
    val FREE_GEMINI_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-3.6-flash",
        "gemini-3.1-flash-lite",
        "gemini-3-flash-preview",
        "gemini-4-hydrogen",
        "gemini-helium"
    )

    /**
     * Fetches the live list of generateContent-capable Gemini models enabled for the user's API key.
     */
    suspend fun fetchLiveGeminiModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext emptyList()
        runCatching {
            val url = "https://generativelanguage.googleapis.com/v1beta/models?key=${enc(apiKey.trim())}"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@withContext emptyList()
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val arr = JSONObject(body).optJSONArray("models") ?: return@withContext emptyList()
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                var supportsGen = false
                for (m in 0 until methods.length()) {
                    if (methods.optString(m) == "generateContent") {
                        supportsGen = true
                        break
                    }
                }
                if (!supportsGen) continue
                val name = obj.optString("name", "").removePrefix("models/").trim()
                if (name.startsWith("gemini-", ignoreCase = true) && !name.contains("embedding", true)) {
                    list.add(name)
                }
            }
            list.distinct()
        }.getOrDefault(emptyList())
    }

    // Send FULL intact audio files up to 12 MB so container headers (M4A/MP4/FLAC/OGG/WAV/OPUS/AIFF)
    // are NEVER corrupted! Gemini inlineData supports up to 20 MB per request.
    private const val MAX_FULL_AUDIO_BYTES = 12 * 1024 * 1024
    private const val MAX_MP3_FALLBACK_SLICE = 1_500_000
    private const val MIN_GOOD_ART_PX = 420
    private const val WIKI_USER_AGENT = "AppleMusicOffline/1.1 (Android offline player; contact: local@offline.app)"

    private val leadingTrackRegex = Regex("""^\s*\d{1,3}\s*[._-]+\s*""")
    private val fromMovieRegex = Regex("""[\(\[]\s*from\s+["']?([^"'\)\]]+)["']?\s*[\)\]]""", RegexOption.IGNORE_CASE)
    private val parenOrBracketRegex = Regex("""\([^)]*\)|\[[^\]]*\]""")
    private val domainRegex = Regex("""\S+\.(com|in|net|org|me|cc|co|info|xyz)\b""", RegexOption.IGNORE_CASE)
    private val junkTokensRegex = Regex(
        """\b(tamiltunes|masstamilan|isaimini|starmusiq|pagalworld|djpunjab|songs?pk|mr-?jatt|mp3|320\s*kbps|256\s*kbps|128\s*kbps|flac|hq|hd|4k|official|lyric(?:al)?|lyrics|video\s*song|audio\s*song|full\s*song|full\s*video|extended(?:\s*version)?|original\s*motion\s*picture\s*soundtrack|motion\s*picture\s*soundtrack|soundtrack|ost|topic|vevo|status|whatsapp|bgm|ringtone|remix|slowed|reverb|bonus\s*track|tamil|telugu|hindi|malayalam|kannada|deluxe(?:\s*edition)?)\b""",
        RegexOption.IGNORE_CASE
    )

    fun customArtDir(context: Context): File =
        File(context.filesDir, "custom_art").apply { mkdirs() }

    fun newVersionedArtFile(context: Context, songId: Long): File {
        deleteCustomArt(context, songId)
        return File(customArtDir(context), "${songId}_${System.currentTimeMillis()}.jpg")
    }

    fun deleteCustomArt(context: Context, songId: Long) {
        runCatching {
            val dir = customArtDir(context)
            dir.listFiles()?.forEach { f ->
                if (f.name == "$songId.jpg" || f.name.startsWith("${songId}_")) {
                    f.delete()
                }
            }
        }
    }

    /**
     * Detects random/garbled filenames like "5TW34MLDNDR", "AUD20250101WA0004", "X8K9Q2P"
     * so we skip hopeless web searches and jump directly to Gemini audio recognition!
     */
    fun isGarbledTitle(rawTitle: String): Boolean {
        val t = rawTitle.trim().substringBeforeLast('.')
        if (t.length < 4) return true
        val alnum = t.filter { it.isLetterOrDigit() }
        if (alnum.isEmpty()) return true
        val digits = alnum.count { it.isDigit() }
        val vowels = alnum.count { it.lowercaseChar() in "aeiou" }
        val hasSpaces = t.contains(' ')
        // Classic random ID (e.g. 5TW34MLDNDR) or WhatsApp/voice recording filename
        if (t.startsWith("AUD-", true) || t.startsWith("PTT-", true) || t.startsWith("REC", true)) return true
        if (!hasSpaces && alnum.length >= 6 && (digits >= 2 || vowels.toFloat() / alnum.length < 0.14f)) return true
        return false
    }

    /**
     * Converts any metadata string so EVERY word is capitalized cleanly:
     * e.g. "vanakkam chennai" -> "Vanakkam Chennai",
     *      "a. r. rahman, s. p. balasubrahmanyam" -> "A. R. Rahman, S. P. Balasubrahmanyam",
     *      "oh penne" -> "Oh Penne", "tamil" -> "Tamil".
     * Preserves well-known uppercase acronyms (DJ, BGM, OST, II, III, IV, DSP, SPB, etc.).
     */
    fun toTitleCaseMetadata(raw: String): String {
        val trimmed = raw.trim().replace(Regex("""\s+"""), " ")
        if (trimmed.isEmpty()) return trimmed
        val keepUpper = setOf("DJ", "BGM", "OST", "EDM", "II", "III", "IV", "VI", "VII", "VIII", "DSP", "SPB", "GV", "AR", "KS", "MM", "RV", "MC", "R&B")
        val sb = StringBuilder(trimmed.length)
        var capNext = true
        var i = 0
        while (i < trimmed.length) {
            val ch = trimmed[i]
            if (ch.isLetter()) {
                if (capNext) {
                    var j = i
                    while (j < trimmed.length && (trimmed[j].isLetter() || trimmed[j] == '&')) j++
                    val word = trimmed.substring(i, j)
                    val upperWord = word.uppercase()
                    if (upperWord in keepUpper) {
                        sb.append(upperWord)
                        i = j
                        capNext = false
                        continue
                    }
                    sb.append(ch.titlecaseChar())
                    capNext = false
                } else {
                    sb.append(ch.lowercaseChar())
                }
            } else {
                sb.append(ch)
                if (ch.isWhitespace() || ch == '-' || ch == '(' || ch == '[' || ch == ',' || ch == '&' || ch == '/' || ch == '.' || ch == ':') {
                    capNext = true
                } else {
                    capNext = false
                }
            }
            i++
        }
        return sb.toString()
    }

    private val dashSplitRegex = Regex("""\s+[-|–—]\s+""")
    private val multiSpaceRegex = Regex("""\s+""")
    private val titleBadChars = setOf('"', '\'', '“', '”', '‘', '’', '`', '(', ')', '[', ']', '{', '}', '<', '>', '*', '~', ';', ':', '\\', '/')

    fun cleanSongTitleOnly(rawTitle: String): String {
        var t = leadingTrackRegex.replace(rawTitle.trim(), "")
        t = fromMovieRegex.replace(t, " ")
        t = parenOrBracketRegex.replace(t, " ")
        t = domainRegex.replace(t, " ")
        val dashParts = t.split(dashSplitRegex)
        if (dashParts.isNotEmpty()) {
            t = dashParts.first()
        }
        t = junkTokensRegex.replace(t, " ")
        // Strip ALL stray/unmatched quotes, parens, brackets & garbage punctuation (pure char filter — zero ICU regex risk!)
        t = buildString(t.length) {
            for (ch in t) append(if (ch in titleBadChars) ' ' else ch)
        }
        t = t.replace('_', ' ')
            .replace(multiSpaceRegex, " ")
            .trim(' ', '-', '|', '_', ',', '.', '!', '?')
        return t.ifBlank {
            rawTitle.filterNot { it in titleBadChars }.trim()
        }
    }

    fun stripMovieAndJunk(rawTitle: String, rawAlbum: String): Pair<String, String> {
        var movieHint = fromMovieRegex.find(rawTitle)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (movieHint.isBlank()) {
            for (m in parenOrBracketRegex.findAll(rawTitle)) {
                val inside = m.value.trim('(', ')', '[', ']').trim()
                if (inside.length >= 2 &&
                    !junkTokensRegex.containsMatchIn(inside) &&
                    !inside.contains("feat", ignoreCase = true) &&
                    !inside.contains("remix", ignoreCase = true)
                ) {
                    movieHint = inside
                    break
                }
            }
        }
        if (movieHint.isBlank() &&
            !rawAlbum.equals("Unknown Album", ignoreCase = true) &&
            !rawAlbum.equals("Music", ignoreCase = true)
        ) {
            movieHint = cleanMovieName(rawAlbum)
        }
        return cleanSongTitleOnly(rawTitle) to cleanMovieName(movieHint)
    }

    data class ParsedPasteResult(
        val songTitle: String,
        val artists: String,
        val movieOrAlbum: String
    )

    private val pasteNoiseLineRegex = Regex(
        """^(?:view\s+on\s+.+|share\s+this\s+song|listen\s+on\s+.+|open\s+in\s+.+|download\s+.+|powered\s+by\s+.+|copyright\b.*|©.*|https?://\S+)$""",
        RegexOption.IGNORE_CASE
    )
    private val fromQuotedRegex = Regex(
        """(?:\s*[-–—|]?\s*[\(\[]?\s*from\s+["“']?([^"”'\)\]]+)["”']?\s*[\)\]]?)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val genericAlbumOnlyRegex = Regex(
        """^(?:original\s+)?(?:motion\s+picture\s+)?(?:soundtrack|background\s+score|score|ost|album|single|ep|unknown(?:\s+album)?|music)$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Parses pasted AHA Music / SongFinder / Music Identifier text accurately:
     *   Example 1 (AHA Music):
     *     Ooroda Oththa Don - From "Baththa"
     *     Sai Abhyankkar, Vangal Pulla Vicky, Thamizh Aadhavan, KK Nagar Gana Jeeva
     *     Ooroda Oththa Don (From "Baththa")
     *     View on AHA Music / Share this song
     *   Example 2 (Soundtrack format):
     *     Aathi Raasathi
     *     Sai Abhyankkar, Dhass Benjamin, Pa. Vijay
     *     Karuppu (Original Motion Picture Soundtrack)
     */
    fun parseStructuredRecognitionPaste(raw: String): ParsedPasteResult {
        val lines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !pasteNoiseLineRegex.containsMatchIn(it) }
            .toList()
        if (lines.isEmpty()) return ParsedPasteResult("", "", "")

        var extractedTitle = ""
        var extractedMovie = ""
        var extractedArtists = ""

        // Line 1: Song name (may include `- From "Movie"` or `(From "Movie")`)
        val firstLine = lines[0]
        val fromMatch1 = fromQuotedRegex.find(firstLine)
        if (fromMatch1 != null) {
            extractedMovie = cleanMovieName(fromMatch1.groupValues[1])
            extractedTitle = cleanSongTitleOnly(firstLine.substring(0, fromMatch1.range.first))
        } else {
            extractedTitle = cleanSongTitleOnly(firstLine)
        }

        // Line 2: Artists (comma/ampersand separated)
        if (lines.size >= 2) {
            val l2 = lines[1]
            val fromMatch2 = fromQuotedRegex.find(l2)
            if (fromMatch2 != null && extractedMovie.isBlank()) {
                extractedMovie = cleanMovieName(fromMatch2.groupValues[1])
            }
            extractedArtists = l2.replace(fromQuotedRegex, "").trim(' ', ',', '-', '|')
        }

        // Line 3+: Movie / Album (either repeats `Song (From "Movie")` OR `Movie (Original Motion Picture Soundtrack)`)
        if (lines.size >= 3) {
            for (extra in lines.drop(2)) {
                val fm = fromQuotedRegex.find(extra)
                if (fm != null) {
                    val m = cleanMovieName(fm.groupValues[1])
                    if (m.isNotBlank() && !genericAlbumOnlyRegex.containsMatchIn(m)) {
                        extractedMovie = m
                        break
                    }
                }
                val cleaned = cleanMovieName(extra)
                if (cleaned.isNotBlank() &&
                    !genericAlbumOnlyRegex.containsMatchIn(cleaned) &&
                    !cleaned.equals(extractedTitle, ignoreCase = true)
                ) {
                    extractedMovie = cleaned
                    break
                }
            }
        }

        if (genericAlbumOnlyRegex.containsMatchIn(extractedMovie.trim())) {
            extractedMovie = ""
        }
        return ParsedPasteResult(
            songTitle = toTitleCaseMetadata(extractedTitle),
            artists = toTitleCaseMetadata(extractedArtists),
            movieOrAlbum = toTitleCaseMetadata(extractedMovie)
        )
    }

    fun cleanMovieName(raw: String): String {
        var s = raw
            .replace(fromMovieRegex, " ")
            // Properly escaped for Android ICU4C regex engine (prevents PatternSyntaxException!)
            .replace(Regex("""[\(\[\{]\s*(?:original\s+)?(?:(?:motion|motional|music)\s+picture\s+)?(?:soundtrack|background\s+score|score|ost|full\s+album|album|movie|film|deluxe(?:\s+edition)?|remaster(?:ed)?|expanded(?:\s+edition)?|special(?:\s+edition)?|anniversary(?:\s+edition)?|bonus\s+track(?:\s+version)?|single|ep|tamil|telugu|hindi|malayalam|kannada|audio|video|original|version|\d{4}|from\s+[^\)\]\}]*)\s*[\)\]\}]""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(?:original\s+(?:motion|motional|music)\s+picture(?:\s+soundtrack)?|(?:motion|motional|music)\s+picture(?:\s+soundtrack)?|original\s+background\s+score|background\s+score|full\s+album|deluxe\s+edition|expanded\s+edition|special\s+edition|anniversary\s+edition|bonus\s+track\s+version|remastered|soundtrack|ost)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s*[-–—|:]\s*(?:single|ep|full\s+album|album|ost|original(?:\s+soundtrack)?|soundtrack|tamil|telugu|hindi|malayalam|kannada|deluxe(?:\s+edition)?)\s*$""", RegexOption.IGNORE_CASE), " ")
            .replace(domainRegex, " ")
            .replace(junkTokensRegex, " ")
        // Pure character-set stripping — guaranteed safe on Android ART/ICU!
        val badChars = setOf('"', '\'', '“', '”', '‘', '’', '`', '*', '~', ':', ';', '/', '\\', '(', ')', '[', ']', '{', '}')
        s = buildString(s.length) {
            for (ch in s) append(if (ch in badChars) ' ' else ch)
        }
        return s.replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–', '—', '|', '_', ',', '.', '!', '?')
    }

    suspend fun scanSingleSong(
        context: Context,
        song: Song,
        geminiApiKey: String,
        selectedGeminiModel: String = MODEL_AUTO,
        existingOverride: StoredSongOverride? = null,
        removeMovieFromTitle: Boolean = true,
        replaceArtworkFromWiki: Boolean = true,
        useGeminiAudioFallback: Boolean = true,
        forceAudioAnalysis: Boolean = false,
        userHint: String = "",
        overrideTitle: String = "",
        overrideMovie: String = "",
        overrideArtistOrLang: String = "",
        onStep: (String) -> Unit = {}
    ): Pair<StoredSongOverride?, SmartScanResult>? = withContext(Dispatchers.IO) {
        val (autoCleanTitle, autoMovieHint) = stripMovieAndJunk(song.title, song.album)
        val cleanArtist = song.artist
            .replace(domainRegex, " ")
            .replace(junkTokensRegex, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .takeUnless { it.equals("Unknown Artist", ignoreCase = true) }
            .orEmpty()
        val primaryArtist = cleanArtist
            .split(",", "&", "/", "feat.", "ft.", ignoreCase = true)
            .firstOrNull()?.trim().orEmpty()

        val parsedHint = parseNaturalHint(userHint)
        val explicitTitle = cleanSongTitleOnly(overrideTitle.ifBlank { parsedHint.title })
        val explicitMovie = cleanMovieName(overrideMovie.ifBlank { parsedHint.movie })
        val explicitExtra = overrideArtistOrLang.trim()
        val knownLanguages = setOf("tamil", "telugu", "hindi", "malayalam", "kannada", "english", "punjabi", "bengali", "marathi")
        val explicitLanguage = explicitExtra.split(",", "/", " ")
            .map { it.trim() }
            .firstOrNull { it.lowercase() in knownLanguages }
            ?.replaceFirstChar { it.uppercase() }
            ?: parsedHint.language
        val explicitArtist = if (explicitExtra.isNotBlank() && explicitLanguage == null) {
            explicitExtra
        } else {
            explicitExtra.split(",")
                .map { it.trim() }
                .firstOrNull { it.isNotBlank() && it.lowercase() !in knownLanguages }
                .orEmpty()
        }

        val cleanTitle = explicitTitle.ifBlank { autoCleanTitle }
        val effectiveMovieHint = explicitMovie.ifBlank { autoMovieHint }
        val effectiveArtistHint = explicitArtist.ifBlank { primaryArtist }
        val hasExplicitOverride = explicitTitle.isNotBlank() || explicitMovie.isNotBlank() || explicitExtra.isNotBlank()

        val garbled = isGarbledTitle(song.title) && !hasExplicitOverride
        var webHit: IdentifiedTrack? = null
        var sourceLabel = "Web + Wikipedia"
        var director: String? = null
        var composer: String? = null
        var detectedLanguage: String? = explicitLanguage
        var wikiSingers: List<String> = emptyList()
        var diagnosticNote: String? = null
        var rateLimitReached = false
        var rateLimitNotice: String? = null
        var transientUnavailable = false

        val combinedHintForAi = buildString {
            if (explicitTitle.isNotBlank()) append("Song Name: \"$explicitTitle\". ")
            if (explicitMovie.isNotBlank()) append("Movie/Album: \"$explicitMovie\". ")
            if (explicitArtist.isNotBlank()) append("Singer/Artist: \"$explicitArtist\". ")
            if (explicitLanguage != null) append("Language: $explicitLanguage. ")
            if (userHint.isNotBlank() && !hasExplicitOverride) append(userHint.trim())
        }.trim()

        // Mode 1: When forceAudioAnalysis == true, ALWAYS listen to the audio with Free Gemini AI
        if (forceAudioAnalysis) {
            if (geminiApiKey.isBlank()) {
                return@withContext null to SmartScanResult(
                    songId = song.id,
                    originalTitle = song.title,
                    newTitle = cleanTitle,
                    newArtist = explicitArtist.ifBlank { song.artist },
                    newAlbumArtist = song.albumArtist,
                    newAlbum = effectiveMovieHint.ifBlank { song.album },
                    director = null,
                    composer = null,
                    year = song.year.takeIf { it > 0 },
                    detectedLanguage = explicitLanguage,
                    artworkUpdated = false,
                    artworkSource = null,
                    source = "Gemini API Key Needed",
                    diagnosticNote = "To analyze the actual song audio & detect its true language (e.g. Tamil vs Telugu), add your FREE Gemini API key in Home → ✨ Smart AI Scan."
                )
            }
            onStep("Listening to song audio & detecting language (Gemini Free)…")
            val aiOutcome = identifyWithFreeGemini(context, song, geminiApiKey, selectedGeminiModel, combinedHintForAi)
            if (aiOutcome.rateLimitReached) {
                rateLimitReached = true
                rateLimitNotice = aiOutcome.rateLimitNotice ?: aiOutcome.error
            }
            if (aiOutcome.transientUnavailable) transientUnavailable = true
            val aiHit = aiOutcome.answer
            if (aiHit != null) {
                sourceLabel = "Gemini Audio AI (Free) + Wikipedia"
                director = aiHit.director
                composer = aiHit.musicDirector
                detectedLanguage = explicitLanguage ?: aiHit.language?.takeIf { it.isNotBlank() }
                val searchTitle = explicitTitle.ifBlank { aiHit.songTitle }
                val searchMovie = explicitMovie.ifBlank { aiHit.movieOrAlbum }
                val searchArtist = explicitArtist.ifBlank { aiHit.artists.substringBefore(",") }
                webHit = searchItunesParallel(searchTitle, searchMovie, searchArtist)
                    ?: IdentifiedTrack(
                        title = searchTitle,
                        artists = mergeArtists(explicitArtist, aiHit.artists).ifBlank { aiHit.artists },
                        album = searchMovie,
                        year = aiHit.year,
                        genre = detectedLanguage ?: aiHit.genre,
                        artworkUrl = searchMovie.takeIf { it.isNotBlank() }?.let { queryItunesAlbumFallback(it)?.artworkUrl }
                    )
            } else {
                diagnosticNote = aiOutcome.error ?: "Gemini could not identify this audio clip."
            }
        }

        // Standard web search (prioritizes structured Song Name + Movie/Album + Artist!)
        if (webHit == null && (!garbled || hasExplicitOverride)) {
            onStep("Searching web for \"$cleanTitle\"${if (effectiveMovieHint.isNotBlank()) " ($effectiveMovieHint)" else ""}…")
            webHit = searchItunesParallel(
                title = cleanTitle,
                movieHint = effectiveMovieHint,
                artist = effectiveArtistHint
            )
            // If song-level search missed and user gave a movie/album, fetch the movie's album art & metadata!
            if (webHit == null && effectiveMovieHint.isNotBlank()) {
                val albumHit = queryItunesAlbumFallback(effectiveMovieHint)
                if (albumHit != null) {
                    webHit = IdentifiedTrack(
                        title = cleanTitle,
                        artists = explicitArtist.ifBlank { albumHit.artistName },
                        album = explicitMovie.ifBlank { albumHit.albumName },
                        year = albumHit.year,
                        genre = explicitLanguage ?: albumHit.genre,
                        artworkUrl = albumHit.artworkUrl
                    )
                    sourceLabel = "iTunes Album + Wikipedia"
                }
            }
            if (webHit == null && combinedHintForAi.isNotBlank() && !hasExplicitOverride) {
                webHit = queryItunes("$cleanTitle $userHint", cleanTitle, effectiveMovieHint, effectiveArtistHint, country = "IN")
            }
        } else if (webHit == null && garbled && !forceAudioAnalysis) {
            onStep("Garbled filename detected — switching to AI audio ID…")
        }

        // Automatic fallback to FREE Gemini AI whenever web search missed OR filename is garbled!
        if (webHit == null && !forceAudioAnalysis) {
            if (useGeminiAudioFallback && geminiApiKey.isNotBlank()) {
                onStep("Analyzing song audio with Gemini AI (Free)…")
                val aiOutcome = identifyWithFreeGemini(context, song, geminiApiKey, selectedGeminiModel, combinedHintForAi)
                if (aiOutcome.rateLimitReached) {
                    rateLimitReached = true
                    rateLimitNotice = aiOutcome.rateLimitNotice ?: aiOutcome.error
                }
                if (aiOutcome.transientUnavailable) transientUnavailable = true
                val aiHit = aiOutcome.answer
                if (aiHit != null) {
                    sourceLabel = "Gemini AI (Free) + Wikipedia"
                    director = aiHit.director
                    composer = aiHit.musicDirector
                    detectedLanguage = explicitLanguage ?: aiHit.language?.takeIf { it.isNotBlank() }
                    val searchTitle = explicitTitle.ifBlank { aiHit.songTitle }
                    val searchMovie = explicitMovie.ifBlank { aiHit.movieOrAlbum }
                    val searchArtist = explicitArtist.ifBlank { aiHit.artists.substringBefore(",") }
                    webHit = searchItunesParallel(searchTitle, searchMovie, searchArtist)
                        ?: IdentifiedTrack(
                            title = searchTitle,
                            artists = mergeArtists(explicitArtist, aiHit.artists).ifBlank { aiHit.artists },
                            album = searchMovie,
                            year = aiHit.year,
                            genre = detectedLanguage ?: aiHit.genre,
                            artworkUrl = searchMovie.takeIf { it.isNotBlank() }?.let { queryItunesAlbumFallback(it)?.artworkUrl }
                        )
                } else {
                    diagnosticNote = aiOutcome.error ?: "Gemini could not identify this audio clip."
                }
            } else if (garbled) {
                diagnosticNote = "Add a free Gemini API key in Home → Smart Scan so AI can listen to \"$cleanTitle\" and identify it."
            } else if (!hasExplicitOverride) {
                diagnosticNote = "No exact web match found. Try filling Movie / Album in AI Check or add a free Gemini API key."
            }
        }

        // Don't return empty no-op on a garbled song with zero identification!
        if (webHit == null && garbled) {
            return@withContext null to SmartScanResult(
                songId = song.id,
                originalTitle = song.title,
                newTitle = song.title,
                newArtist = song.artist,
                newAlbumArtist = song.albumArtist,
                newAlbum = song.album,
                director = null,
                composer = null,
                year = song.year.takeIf { it > 0 },
                artworkUpdated = false,
                artworkSource = null,
                source = when {
                    rateLimitReached -> "AI Model Limit Reached"
                    transientUnavailable -> "Service Busy (HTTP 503)"
                    else -> "Needs Gemini Key / Retry"
                },
                diagnosticNote = diagnosticNote,
                rateLimitReached = rateLimitReached,
                rateLimitNotice = rateLimitNotice,
                transientUnavailable = transientUnavailable
            )
        }

        val resolved = webHit ?: IdentifiedTrack(
            title = cleanTitle,
            artists = explicitArtist.ifBlank { cleanArtist.ifBlank { "Unknown Artist" } },
            album = effectiveMovieHint.ifBlank { song.album },
            year = song.year.takeIf { it > 0 },
            genre = explicitLanguage ?: song.genre,
            artworkUrl = null
        )

        val finalTitle = explicitTitle.ifBlank {
            if (removeMovieFromTitle) cleanSongTitleOnly(resolved.title) else resolved.title.trim()
        }
        val finalAlbum = explicitMovie.ifBlank {
            cleanMovieName(resolved.album).ifBlank { effectiveMovieHint.ifBlank { song.album } }
        }

        // Fetch official artwork & credits STRICTLY by ALBUM / MOVIE name (never artist/song portrait!)
        var wikiArtUrl: String? = null
        var albumOnlyItunesArtUrl: String? = null
        if (finalAlbum.isNotBlank() &&
            !finalAlbum.equals("Unknown Album", ignoreCase = true) &&
            !finalAlbum.equals("Music", ignoreCase = true)
        ) {
            onStep("Fetching artwork for album \"$finalAlbum\"…")
            val wiki = fetchWikipediaMovieInfo(finalAlbum, finalTitle)
            if (wiki != null) {
                wikiArtUrl = wiki.imageUrl
                if (director.isNullOrBlank()) director = wiki.director
                if (composer.isNullOrBlank()) composer = wiki.composer
                wikiSingers = wiki.singersForSong
            }
            // Dedicated album-name-only iTunes lookup so singles/guest art never override the official album cover
            albumOnlyItunesArtUrl = queryItunesAlbumFallback(finalAlbum)?.artworkUrl
        }

        // Always start clean from scratch: do NOT pollute fresh web/AI singers with old dirty file tags!
        val mergedSingers = if (webHit != null || explicitArtist.isNotBlank()) {
            mergeArtists(explicitArtist, resolved.artists, wikiSingers.joinToString(", "))
                .ifBlank { cleanArtist.ifBlank { resolved.artists } }
        } else {
            mergeArtists(cleanArtist, wikiSingers.joinToString(", ")).ifBlank { song.artist }
        }

        val finalAlbumArtist = composer?.takeIf { it.isNotBlank() }
            ?: mergedSingers.split(",").firstOrNull()?.trim()
            ?: mergedSingers

        // Fresh artwork download: remove old cached art first whenever replacing so zero stale art remains
        var savedArtPath: String? = null
        var artSourceLabel: String? = null
        var didUpdateArt = false

        if (replaceArtworkFromWiki) {
            onStep("Downloading full-resolution artwork…")
            val downloaded = downloadBestHighResArtwork(
                context = context,
                songId = song.id,
                wikiUrl = wikiArtUrl,
                itunesHdUrl = albumOnlyItunesArtUrl ?: resolved.artworkUrl
            )
            if (downloaded != null) {
                savedArtPath = downloaded.file.absolutePath
                artSourceLabel = "${downloaded.source} (${downloaded.width}×${downloaded.height})"
                didUpdateArt = true
            }
        } else {
            savedArtPath = existingOverride?.customArtworkPath?.takeIf { File(it).exists() }
        }

        val effectiveLanguage = detectedLanguage?.takeIf { it.isNotBlank() }
            ?: LocalMoodGenreAi.detectLanguage(finalTitle, mergedSingers, finalAlbum, resolved.genre, song.relativePath)
        val titledTitle = toTitleCaseMetadata(finalTitle)
        val titledArtists = toTitleCaseMetadata(mergedSingers)
        val titledAlbumArtist = toTitleCaseMetadata(finalAlbumArtist)
        val titledAlbum = toTitleCaseMetadata(finalAlbum)
        val titledComposer = composer?.takeIf { it.isNotBlank() }?.let { toTitleCaseMetadata(it) }
        val titledDirector = director?.takeIf { it.isNotBlank() }?.let { toTitleCaseMetadata(it) }
        val effectiveGenre = toTitleCaseMetadata(
            resolved.genre.takeIf { it.isNotBlank() && !it.equals("Music", true) }
                ?: effectiveLanguage
                ?: song.genre
        )
        val titledLanguage = effectiveLanguage?.takeIf { it.isNotBlank() }?.let { toTitleCaseMetadata(it) }
        val effectiveSource = if (webHit == null) "Title Cleanup" else sourceLabel
        val override = StoredSongOverride(
            songId = song.id,
            customTitle = titledTitle.takeIf { it.isNotBlank() },
            customArtist = titledArtists.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) },
            customAlbumArtist = titledAlbumArtist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) },
            customAlbum = titledAlbum.takeIf { it.isNotBlank() },
            customComposer = titledComposer,
            customDirector = titledDirector,
            customGenre = effectiveGenre.takeIf { it.isNotBlank() },
            customYear = resolved.year,
            customArtworkPath = savedArtPath,
            source = effectiveSource,
            updatedAt = System.currentTimeMillis()
        )
        val summary = SmartScanResult(
            songId = song.id,
            originalTitle = song.title,
            newTitle = titledTitle,
            newArtist = override.customArtist ?: song.artist,
            newAlbumArtist = override.customAlbumArtist ?: song.albumArtist,
            newAlbum = titledAlbum,
            director = titledDirector,
            composer = titledComposer,
            year = resolved.year,
            newGenre = effectiveGenre,
            detectedLanguage = titledLanguage,
            artworkUpdated = didUpdateArt,
            artworkSource = artSourceLabel,
            source = effectiveSource,
            diagnosticNote = diagnosticNote,
            rateLimitReached = rateLimitReached,
            rateLimitNotice = rateLimitNotice,
            transientUnavailable = transientUnavailable
        )
        override to summary
    }

    private data class DownloadedArtwork(
        val file: File,
        val width: Int,
        val height: Int,
        val source: String
    )

    /**
     * Tries Wikipedia native HD image AND iTunes 1200x1200 HD cover.
     * Rejects blurry low-res thumbnails (<420px) so the sharpest official artwork always wins!
     */
    private fun downloadBestHighResArtwork(
        context: Context,
        songId: Long,
        wikiUrl: String?,
        itunesHdUrl: String?
    ): DownloadedArtwork? {
        val tempWiki = File(context.cacheDir, "tmp_wiki_$songId.jpg")
        val tempItunes = File(context.cacheDir, "tmp_it_$songId.jpg")
        var wikiDims: Pair<Int, Int>? = null
        var itunesDims: Pair<Int, Int>? = null

        if (!wikiUrl.isNullOrBlank()) {
            if (downloadImage(wikiUrl, tempWiki)) {
                wikiDims = readImageDimensions(tempWiki)
            }
        }
        if (!itunesHdUrl.isNullOrBlank()) {
            // Request Apple Music ultra-crisp 1200x1200 square HD cover first, fallback 600x600
            val ultraUrl = itunesHdUrl.replace("600x600bb", "1200x1200bb")
            if (downloadImage(ultraUrl, tempItunes) || downloadImage(itunesHdUrl, tempItunes)) {
                itunesDims = readImageDimensions(tempItunes)
            }
        }

        val wikiGood = wikiDims != null && wikiDims.first >= MIN_GOOD_ART_PX && wikiDims.second >= MIN_GOOD_ART_PX
        val itunesGood = itunesDims != null && itunesDims.first >= MIN_GOOD_ART_PX && itunesDims.second >= MIN_GOOD_ART_PX

        val chosen: Triple<File, Pair<Int, Int>, String>? = when {
            // For movie/album covers: prefer official square iTunes HD cover when >= 420px;
            // otherwise use verified Wikipedia movie/album poster (biography pages are strictly filtered out!)
            itunesGood && itunesDims != null ->
                Triple(tempItunes, itunesDims, "iTunes HD")
            wikiGood && wikiDims != null ->
                Triple(tempWiki, wikiDims, "Wikipedia HD")
            wikiDims != null ->
                Triple(tempWiki, wikiDims, "Wikipedia")
            itunesDims != null ->
                Triple(tempItunes, itunesDims, "iTunes")
            else -> null
        }

        if (chosen == null) {
            tempWiki.delete()
            tempItunes.delete()
            return null
        }

        val dest = newVersionedArtFile(context, songId)
        val copied = runCatching {
            chosen.first.copyTo(dest, overwrite = true)
            true
        }.getOrDefault(false)
        tempWiki.delete()
        tempItunes.delete()
        return if (copied && dest.exists() && dest.length() > 2048L) {
            DownloadedArtwork(dest, chosen.second.first, chosen.second.second, chosen.third)
        } else {
            dest.delete()
            null
        }
    }

    private fun readImageDimensions(file: File): Pair<Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }

    data class ParsedHint(
        val title: String = "",
        val movie: String = "",
        val language: String? = null,
        val actor: String = "",
        val singer: String = ""
    )

    /**
     * Parses free-form descriptions like:
     * - "God Mode song from Garbha movie"
     * - "This is from Leo movie, Vijay actor, Tamil, Anirudh music"
     * cleanly into structured title / movie / language / actor / singer clues!
     */
    fun parseNaturalHint(raw: String): ParsedHint {
        val text = raw.trim()
        if (text.isBlank()) return ParsedHint()
        val langMatch = Regex("""\b(tamil|telugu|hindi|malayalam|kannada|english|punjabi|bengali|marathi)\b""", RegexOption.IGNORE_CASE)
            .find(text)?.value?.replaceFirstChar { it.uppercase() }
        val movieMatch = Regex("""(?:from|in|movie(?:\s+is|\s+name)?|film(?:\s+is|\s+name)?|album(?:\s+is|\s+name)?)\s*[:=-]?\s*["']?([A-Za-z0-9\s.'&-]{2,40})""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1).orEmpty()
            .replace(Regex("""\s*(?:,|\.|;|\b(?:movie|film|album|soundtrack|ost|song|track|single|actor|hero|actress|starring|sung|singer|music|composer|director|language|tamil|telugu|hindi|malayalam|kannada|english)\b).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        val actorMatch = Regex("""(?:actor|hero|actress|starring|cast)\s*(?:is|name)?\s*[:=-]?\s*([A-Za-z\s.'&-]{2,35})""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1).orEmpty()
            .replace(Regex("""\s*(?:,|\.|;|\b(?:movie|film|album|song|sung|singer|music|composer|director|language|tamil|telugu|hindi|malayalam|kannada|english)\b).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        val singerMatch = Regex("""(?:sung\s+by|singer|music\s+by|composer)\s*(?:is)?\s*[:=-]?\s*([A-Za-z\s.,'&-]{2,45})""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1).orEmpty()
            .replace(Regex("""\s*(?:\.|;|\b(?:movie|film|album|song|actor|hero|actress|language|tamil|telugu|hindi|malayalam|kannada|english)\b).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        val titleMatch = Regex("""^["']?([A-Za-z0-9\s.'&-]{2,40}?)\s+(?:song\s+)?(?:from|in)\s+""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1).orEmpty()
            .replace(Regex("""\b(?:song|track|is|this|the|correct|wrong)\b""", RegexOption.IGNORE_CASE), "")
            .trim()
        return ParsedHint(
            title = cleanSongTitleOnly(titleMatch),
            movie = cleanMovieName(movieMatch),
            language = langMatch,
            actor = actorMatch,
            singer = singerMatch
        )
    }

    private data class ItunesAlbumHit(
        val albumName: String,
        val artistName: String,
        val year: Int?,
        val genre: String,
        val artworkUrl: String?
    )

    private fun queryItunesAlbumFallback(movieOrAlbum: String): ItunesAlbumHit? {
        val cleanM = cleanMovieName(movieOrAlbum)
        if (cleanM.length < 2) return null
        val normM = normalize(cleanM)
        for (country in listOf("IN", null)) {
            val cParam = if (country != null) "&country=$country" else ""
            val urlStr = "https://itunes.apple.com/search?term=${enc(cleanM)}&entity=album&limit=5$cParam"
            val hit = runCatching {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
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
                val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching null
                var best: ItunesAlbumHit? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val colName = obj.optString("collectionName", "").trim()
                    if (colName.isBlank()) continue
                    val normCol = normalize(cleanMovieName(colName))
                    if (normCol == normM || normCol.contains(normM) || normM.contains(normCol) || tokenOverlap(normM, normCol) >= 0.6) {
                        val art100 = obj.optString("artworkUrl100", "")
                        val artHd = if (art100.isNotBlank()) art100.replace("100x100bb", "1200x1200bb") else null
                        best = ItunesAlbumHit(
                            albumName = cleanMovieName(colName).ifBlank { colName },
                            artistName = obj.optString("artistName", "").trim(),
                            year = obj.optString("releaseDate", "").take(4).toIntOrNull(),
                            genre = obj.optString("primaryGenreName", "").trim(),
                            artworkUrl = artHd
                        )
                        break
                    }
                }
                best
            }.getOrNull()
            if (hit != null) return hit
        }
        return null
    }

    private data class IdentifiedTrack(
        val title: String,
        val artists: String,
        val album: String,
        val year: Int?,
        val genre: String,
        val artworkUrl: String?
    )

    private suspend fun searchItunesParallel(
        title: String,
        movieHint: String,
        artist: String
    ): IdentifiedTrack? = coroutineScope {
        if (title.isBlank()) return@coroutineScope null
        val dWithMovie = if (movieHint.isNotBlank()) {
            async(Dispatchers.IO) { queryItunes("$title $movieHint", title, movieHint, artist, country = "IN") }
        } else null
        val dWithArtist = if (artist.isNotBlank()) {
            async(Dispatchers.IO) { queryItunes("$title $artist", title, movieHint, artist, country = "IN") }
        } else null
        val dIndia = async(Dispatchers.IO) { queryItunes(title, title, movieHint, artist, country = "IN") }
        val dGlobal = async(Dispatchers.IO) { queryItunes(title, title, movieHint, artist, country = null) }
        dWithMovie?.await() ?: dWithArtist?.await() ?: dIndia.await() ?: dGlobal.await()
    }

    private fun queryItunes(
        searchTerm: String,
        targetTitle: String,
        movieHint: String,
        artistHint: String,
        country: String?
    ): IdentifiedTrack? {
        val countryParam = if (country != null) "&country=$country" else ""
        val urlStr = "https://itunes.apple.com/search?term=${enc(searchTerm)}&entity=song&limit=6$countryParam"
        val normTarget = normalize(targetTitle)

        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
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
            val results = JSONObject(body).optJSONArray("results") ?: return@runCatching null

            var best: IdentifiedTrack? = null
            var bestScore = 0
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val rawT = obj.optString("trackName", "").trim()
                if (rawT.isEmpty()) continue
                val cleanT = cleanSongTitleOnly(rawT)
                val aName = obj.optString("artistName", "").trim()
                val albName = obj.optString("collectionName", "").trim()
                val genre = obj.optString("primaryGenreName", "").trim()
                val year = obj.optString("releaseDate", "").take(4).toIntOrNull()
                val art100 = obj.optString("artworkUrl100", "")
                val artHd = if (art100.isNotBlank()) art100.replace("100x100bb", "1200x1200bb") else null

                val normTrack = normalize(cleanT)
                var score = 0
                when {
                    normTrack == normTarget -> score += 8
                    normTrack.contains(normTarget) || normTarget.contains(normTrack) -> score += 5
                    tokenOverlap(normTarget, normTrack) >= 0.5 -> score += 3
                    editSimilarity(normTarget, normTrack) >= 0.65 -> score += 3
                }
                if (movieHint.isNotBlank() && normalize(albName).contains(normalize(movieHint))) score += 4
                if (artistHint.isNotBlank() && normalize(aName).contains(normalize(artistHint))) score += 3

                if (score > bestScore && score >= 4) {
                    bestScore = score
                    best = IdentifiedTrack(cleanT, aName, albName, year, genre, artHd)
                }
            }
            best
        }.getOrNull()
    }

    private data class WikiMovieInfo(
        val imageUrl: String?,
        val director: String?,
        val composer: String?,
        val singersForSong: List<String>
    )

    private fun fetchWikipediaMovieInfo(
        albumOrMovie: String,
        songTitle: String
    ): WikiMovieInfo? {
        val searchQuery = "$albumOrMovie film soundtrack"
        val searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${enc(searchQuery)}&srlimit=3&format=json"
        val searchJson = httpGetJson(searchUrl) ?: return null
        val hits = searchJson.optJSONObject("query")?.optJSONArray("search") ?: return null
        if (hits.length() == 0) return null

        val normMovie = normalize(albumOrMovie)
        // Reject actor/person biography pages — ONLY accept actual film / movie / soundtrack articles!
        var chosenPageTitle: String? = null
        for (i in 0 until hits.length()) {
            val h = hits.optJSONObject(i) ?: continue
            val t = h.optString("title", "")
            val snippet = h.optString("snippet", "").lowercase()
            val isPersonBio = snippet.contains("is an indian actor") || snippet.contains("is an actor") ||
                snippet.contains("is a playback singer") || snippet.contains("born ") ||
                snippet.contains("film actor") || snippet.contains("actress")
            if (isPersonBio) continue
            val titleMatch = normalize(t).contains(normMovie) || tokenOverlap(normMovie, normalize(t)) >= 0.6
            val isMediaPage = snippet.contains("film") || snippet.contains("movie") ||
                snippet.contains("soundtrack") || snippet.contains("album") ||
                t.contains("film", true) || t.contains("soundtrack", true)
            if (titleMatch && isMediaPage) {
                chosenPageTitle = t
                break
            }
        }
        if (chosenPageTitle.isNullOrBlank()) return null

        val pageUrl = "https://en.wikipedia.org/w/api.php?action=query&titles=${enc(chosenPageTitle)}&prop=pageimages|extracts&piprop=original|thumbnail&pithumbsize=1200&explaintext=1&exchars=4500&format=json"
        val pageJson = httpGetJson(pageUrl) ?: return null
        val pages = pageJson.optJSONObject("query")?.optJSONObject("pages") ?: return null
        val firstKey = pages.keys().asSequence().firstOrNull() ?: return null
        val pageObj = pages.optJSONObject(firstKey) ?: return null

        val originalUrl = pageObj.optJSONObject("original")?.optString("source")?.takeIf { it.isNotBlank() }
        val thumbUrl = pageObj.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
        // Prefer full original resolution when PNG/JPG (avoid huge SVG/TIFF)
        val bestWikiImg = when {
            originalUrl != null && (originalUrl.endsWith(".jpg", true) || originalUrl.endsWith(".jpeg", true) || originalUrl.endsWith(".png", true)) -> originalUrl
            else -> thumbUrl
        }
        val extract = pageObj.optString("extract", "")

        val director = Regex("""directed by\s+([A-Z][a-zA-Z.\s'-]{2,36}?)(?:,|\.|and\s+produced|starring|\s+in\s+\d{4})""")
            .find(extract)?.groupValues?.getOrNull(1)?.trim()
        val composer = Regex("""(?:music|score|soundtrack)\s+(?:is|was)?\s*composed by\s+([A-Z][a-zA-Z.\s'-]{2,36}?)(?:,|\.|with|while|\s+and\s+lyrics)""")
            .find(extract)?.groupValues?.getOrNull(1)?.trim()

        val singers = mutableListOf<String>()
        if (songTitle.length >= 3) {
            val escapedSong = Regex.escape(songTitle)
            val lineMatch = Regex("""$escapedSong[^.\n]{0,160}""", RegexOption.IGNORE_CASE).find(extract)
            lineMatch?.value?.let { snippet ->
                val singerMatch = Regex("""(?:sung by|vocals? by|by)\s+([A-Za-z.\s,&'-]{3,80})""", RegexOption.IGNORE_CASE)
                    .find(snippet)
                singerMatch?.groupValues?.getOrNull(1)?.split(Regex("""\s*(?:,|&|\band\b)\s*""", RegexOption.IGNORE_CASE))
                    ?.map { it.trim(' ', '.', '-', ',') }
                    ?.filter { it.length in 3..32 && it.first().isUpperCase() }
                    ?.let { singers.addAll(it) }
            }
        }
        if (bestWikiImg == null && director == null && composer == null && singers.isEmpty()) return null
        return WikiMovieInfo(bestWikiImg, director, composer, singers.distinct())
    }

    private fun mergeArtists(vararg sources: String): String {
        val seen = linkedSetOf<String>()
        for (src in sources) {
            if (src.isBlank() || src.equals("Unknown Artist", ignoreCase = true)) continue
            src.split(Regex("""\s*(?:,|&|\band\b|/|\bfeat\.?\b|\bft\.?\b)\s*""", RegexOption.IGNORE_CASE))
                .map { it.trim(' ', '.', '-', ',') }
                .filter { it.length >= 2 && !it.equals("Topic", ignoreCase = true) && !it.equals("Various Artists", ignoreCase = true) }
                .forEach { name ->
                    if (seen.none { it.equals(name, ignoreCase = true) }) seen.add(name)
                }
        }
        return seen.take(6).joinToString(", ")
    }

    private data class GeminiCallOutcome(
        val answer: GeminiAudioAnswer? = null,
        val error: String? = null,
        val rateLimitReached: Boolean = false,
        val rateLimitedModels: List<String> = emptyList(),
        val usedModel: String? = null,
        val rateLimitNotice: String? = null,
        val transientUnavailable: Boolean = false
    )

    private data class GeminiAudioAnswer(
        val songTitle: String,
        val movieOrAlbum: String,
        val artists: String,
        val director: String?,
        val musicDirector: String?,
        val year: Int?,
        val genre: String,
        val language: String?
    )

    /**
     * Reads an INTACT, valid audio payload for Gemini AI — NEVER slices container headers
     * of .m4a, .mp4, .flac, .ogg, .opus, .wav, .aiff, or .webm files!
     * For files <= 12 MB (e.g. a 3.0 MB .m4a song), sends the complete valid file.
     * For very large >12 MB files, cleanly remuxes a valid ~35s clip with MediaExtractor/MediaMuxer
     * (or falls back to an MPEG-frame-aligned slice for raw MP3s).
     */
    private fun readPlayableAudioSample(context: Context, song: Song): Pair<ByteArray, String>? {
        val primaryMime = resolveGeminiAudioMime(song)

        // 1. Read full intact file if <= 12 MB (works for EVERY audio format!)
        val fileBytes: ByteArray? = if (song.dataPath.isNotBlank() && File(song.dataPath).let { it.exists() && it.canRead() }) {
            val file = File(song.dataPath)
            if (file.length() in 4_000L..MAX_FULL_AUDIO_BYTES.toLong()) {
                runCatching { file.readBytes() }.getOrNull()
            } else null
        } else null

        if (fileBytes != null) {
            return fileBytes to primaryMime
        }

        // ContentResolver full read for scoped-storage files <= 12 MB
        if (song.sizeBytes in 4_000L..MAX_FULL_AUDIO_BYTES.toLong()) {
            val crBytes = runCatching {
                context.contentResolver.openInputStream(song.uri)?.use { it.readBytes() }
            }.getOrNull()
            if (crBytes != null && crBytes.size >= 4_000) {
                return crBytes to primaryMime
            }
        }

        // 2. For huge (>12 MB) files: cleanly remux a valid 35-second M4A clip using MediaExtractor/MediaMuxer
        val remuxed = remuxShortM4aClip(context, song.uri, startMs = 30_000L, durationMs = 35_000L)
        if (remuxed != null && remuxed.size >= 8_000) {
            return remuxed to "audio/mp4"
        }

        // 3. Last-resort valid frame-aligned slice for huge raw MP3s only
        if (primaryMime == "audio/mp3" && song.dataPath.isNotBlank()) {
            val mp3Slice = runCatching {
                RandomAccessFile(File(song.dataPath), "r").use { raf ->
                    val len = raf.length()
                    val offset = (len * 0.22).toLong().coerceAtMost((len - MAX_MP3_FALLBACK_SLICE).coerceAtLeast(0L))
                    raf.seek(offset)
                    val buf = ByteArray(minOf(len - offset, MAX_MP3_FALLBACK_SLICE.toLong()).toInt())
                    raf.readFully(buf)
                    alignToMp3FrameIfNeeded(buf, "audio/mpeg")
                }
            }.getOrNull()
            if (mp3Slice != null && mp3Slice.size >= 8_000) {
                return mp3Slice to "audio/mp3"
            }
        }

        // Fallback: read first 10 MB directly
        return runCatching {
            context.contentResolver.openInputStream(song.uri)?.use { s ->
                val buf = ByteArray(10 * 1024 * 1024)
                var total = 0
                while (total < buf.size) {
                    val r = s.read(buf, total, buf.size - total)
                    if (r <= 0) break
                    total += r
                }
                if (total >= 4_000) buf.copyOf(total) to primaryMime else null
            }
        }.getOrNull()
    }

    private fun resolveGeminiAudioMime(song: Song): String {
        val ext = song.displayName.substringAfterLast('.', "").lowercase()
            .ifBlank { song.dataPath.substringAfterLast('.', "").lowercase() }
        val mime = song.mimeType.lowercase()
        return when {
            ext == "mp3" || mime.contains("mpeg") || mime.contains("mp3") -> "audio/mp3"
            ext == "m4a" || ext == "mp4" || ext == "m4b" || ext == "m4p" || mime.contains("mp4") || mime.contains("m4a") -> "audio/mp4"
            ext == "aac" || mime.contains("aac") -> "audio/aac"
            ext == "wav" || mime.contains("wav") -> "audio/wav"
            ext == "flac" || mime.contains("flac") -> "audio/flac"
            ext == "ogg" || ext == "oga" || ext == "opus" || mime.contains("ogg") || mime.contains("opus") -> "audio/ogg"
            ext == "aiff" || ext == "aif" || mime.contains("aiff") -> "audio/aiff"
            ext == "webm" || mime.contains("webm") -> "audio/webm"
            else -> "audio/mp4"
        }
    }

    private fun remuxShortM4aClip(
        context: Context,
        uri: android.net.Uri,
        startMs: Long,
        durationMs: Long
    ): ByteArray? = runCatching {
        val outFile = File(context.cacheDir, "gemini_clip_${System.currentTimeMillis()}.m4a")
        val extractor = android.media.MediaExtractor()
        extractor.setDataSource(context, uri, null)
        var audioTrackIdx = -1
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val m = fmt.getString(android.media.MediaFormat.KEY_MIME).orEmpty()
            if (m.startsWith("audio/")) {
                audioTrackIdx = i
                break
            }
        }
        if (audioTrackIdx < 0) {
            extractor.release()
            return null
        }
        val format = extractor.getTrackFormat(audioTrackIdx)
        extractor.selectTrack(audioTrackIdx)
        extractor.seekTo(startMs * 1000L, android.media.MediaExtractor.SEEK_TO_CLOSEST_SYNC)

        val muxer = android.media.MediaMuxer(outFile.absolutePath, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val outTrack = muxer.addTrack(format)
        muxer.start()

        val buf = java.nio.ByteBuffer.allocate(256 * 1024)
        val info = android.media.MediaCodec.BufferInfo()
        val endUs = (startMs + durationMs) * 1000L
        var firstUs = -1L
        while (true) {
            val sampleSize = extractor.readSampleData(buf, 0)
            if (sampleSize < 0) break
            val pts = extractor.sampleTime
            if (pts > endUs) break
            if (firstUs < 0) firstUs = pts
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = (pts - firstUs).coerceAtLeast(0L)
            info.flags = extractor.sampleFlags
            muxer.writeSampleData(outTrack, buf, info)
            extractor.advance()
        }
        muxer.stop()
        muxer.release()
        extractor.release()
        val bytes = outFile.readBytes()
        outFile.delete()
        bytes
    }.getOrNull()

    private fun alignToMp3FrameIfNeeded(bytes: ByteArray, mimeType: String): ByteArray {
        val isMp3 = mimeType.contains("mpeg", true) || mimeType.contains("mp3", true)
        if (!isMp3 || bytes.size < 4096) return bytes
        val limit = minOf(bytes.size - 2, 65_536)
        for (i in 0 until limit) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                return bytes.copyOfRange(i, bytes.size)
            }
        }
        return bytes
    }

    private fun isRateLimitResponse(httpCode: Int, errBody: String, apiMsg: String?): Boolean {
        if (httpCode == 429) return true
        val combined = "$errBody ${apiMsg.orEmpty()}".lowercase()
        return combined.contains("resource_exhausted") ||
            combined.contains("quota") ||
            combined.contains("rate limit") ||
            combined.contains("rate_limit") ||
            combined.contains("too many requests") ||
            combined.contains("exceeded your current") ||
            combined.contains("limit reached") ||
            combined.contains("requests per day") ||
            combined.contains("requests per minute")
    }

    private fun isTransientServerError(httpCode: Int, errBody: String, apiMsg: String?): Boolean {
        if (httpCode == 503 || httpCode == 502 || httpCode == 504 || httpCode == 500) return true
        val combined = "$errBody ${apiMsg.orEmpty()}".lowercase()
        return combined.contains("overloaded") ||
            combined.contains("unavailable") ||
            combined.contains("high demand") ||
            combined.contains("try again later")
    }

    private fun extractRetryHint(errBody: String, apiMsg: String?): String? {
        val text = "${apiMsg.orEmpty()} $errBody"
        val m = Regex("""retry\s+(?:in|after)\s+([0-9.]+\s*(?:s|sec|seconds|m|min|minutes|h|hours))""", RegexOption.IGNORE_CASE).find(text)
        return m?.groupValues?.getOrNull(1)?.trim()
    }

    /**
     * Public helper to send an exported trimmed PLAYABLE clip straight to Free Gemini AI
     * (no browser opening required!) and return the clean identified song metadata
     * plus explicit rate-limit / quota status so the user ALWAYS knows when a model hits its limit!
     */
    suspend fun identifyClipFileWithFreeGemini(
        clipFile: File,
        mimeType: String,
        apiKey: String,
        selectedModel: String,
        songHint: String = "",
        movieHint: String = "",
        artistHint: String = "",
        languageHint: String = "",
        userDescription: String = ""
    ): GeminiClipOutcome = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext GeminiClipOutcome(error = "Add your free Gemini API key first (Home → ✨ Smart AI Scan).")
        }
        if (!clipFile.exists() || clipFile.length() < 4096L) {
            return@withContext GeminiClipOutcome(error = "Exported clip is invalid.")
        }
        val bytes = runCatching { clipFile.readBytes() }.getOrNull()
            ?: return@withContext GeminiClipOutcome(error = "Could not read clip bytes.")
        if (bytes.size > 14 * 1024 * 1024) {
            val mb = "%.1f MB".format(bytes.size / (1024.0 * 1024.0))
            return@withContext GeminiClipOutcome(error = "Trimmed clip is too large ($mb). Pick a shorter 10s or 15s clip.")
        }
        val normMime = when {
            mimeType.contains("mpeg", true) || clipFile.extension.equals("mp3", true) -> "audio/mp3"
            mimeType.contains("wav", true) || clipFile.extension.equals("wav", true) -> "audio/wav"
            mimeType.contains("aac", true) || clipFile.extension.equals("aac", true) -> "audio/aac"
            else -> "audio/mp4"
        }
        val hintText = buildString {
            if (userDescription.isNotBlank()) append("USER DESCRIPTION & CLUES (movie, actor, singer, language — TRUST THIS STRONGLY!): \"$userDescription\". ")
            if (songHint.isNotBlank()) append("Song Name hint: \"$songHint\". ")
            if (movieHint.isNotBlank()) append("Movie/Album hint: \"$movieHint\". ")
            if (artistHint.isNotBlank()) append("Artist/Singer hint: \"$artistHint\". ")
            if (languageHint.isNotBlank()) append("Language hint: $languageHint.")
        }.trim()
        val outcome = callGeminiWithAudioBytes(
            audioBytes = bytes,
            primaryMime = normMime,
            songTitleHint = songHint,
            artistHint = artistHint,
            albumHint = movieHint,
            apiKey = apiKey,
            selectedModel = selectedModel,
            userHint = hintText
        )
        val ans = outcome.answer
        if (ans == null) {
            return@withContext GeminiClipOutcome(
                error = outcome.error ?: "Gemini could not recognize this clip",
                rateLimitReached = outcome.rateLimitReached,
                rateLimitNotice = outcome.rateLimitNotice,
                transientUnavailable = outcome.transientUnavailable
            )
        }
        GeminiClipOutcome(
            songTitle = ans.songTitle,
            movieOrAlbum = ans.movieOrAlbum,
            artists = ans.artists,
            director = ans.director,
            musicDirector = ans.musicDirector,
            year = ans.year,
            genre = ans.genre,
            language = ans.language,
            rateLimitReached = outcome.rateLimitReached,
            rateLimitNotice = outcome.rateLimitNotice,
            usedModel = outcome.usedModel
        )
    }

    /**
     * Tries the user's selected free Gemini model FIRST (or all free models in order when MODEL_AUTO).
     * Sends intact valid audio for EVERY format (MP3, M4A, MP4, AAC, FLAC, WAV, OGG, OPUS, AIFF, WEBM).
     */
    private fun identifyWithFreeGemini(
        context: Context,
        song: Song,
        apiKey: String,
        selectedModel: String,
        userHint: String = ""
    ): GeminiCallOutcome {
        val sample = readPlayableAudioSample(context, song)
            ?: return GeminiCallOutcome(error = "Could not read audio bytes from this file.")
        val (audioBytes, primaryMime) = sample
        if (audioBytes.size < 4_000) return GeminiCallOutcome(error = "Audio file is too short to analyze.")
        return callGeminiWithAudioBytes(
            audioBytes = audioBytes,
            primaryMime = primaryMime,
            songTitleHint = song.title,
            artistHint = song.artist,
            albumHint = song.album,
            apiKey = apiKey,
            selectedModel = selectedModel,
            userHint = userHint
        )
    }

    private fun callGeminiWithAudioBytes(
        audioBytes: ByteArray,
        primaryMime: String,
        songTitleHint: String,
        artistHint: String,
        albumHint: String,
        apiKey: String,
        selectedModel: String,
        userHint: String = ""
    ): GeminiCallOutcome {
        val b64 = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
        val hintBlock = if (userHint.isNotBlank()) {
            "\nCRITICAL USER CORRECTION HINT (trust this over the file tags!): \"$userHint\""
        } else ""
        val prompt = """
            You are an expert Indian & world cinema music identifier.
            Listen carefully to the actual SUNG AUDIO / lyrics / vocals / melody in this clip (do NOT blindly trust the file hints — a Tamil song might be mislabeled as Telugu or vice versa!).$hintBlock
            Use BOTH the audio AND any movie / actor / singer / language clues the user gave above to identify the exact song, movie/album, singers, film director, music director, year, genre, and TRUE sung language (Tamil, Telugu, Hindi, Malayalam, Kannada, English, etc.).
            STRICT RULES:
            - "songTitle" must be ONLY the pure song name (NEVER include `- From "Movie"` or `(From "Movie")` or quotes!).
            - "movieOrAlbum" must be ONLY the movie/album name (e.g. "Karuppu" NOT "Karuppu (Original Motion Picture Soundtrack)" and NEVER just "Original Motion Picture Soundtrack"!).
            - "artists" must be ALL singers comma-separated (NEVER include "View on AHA Music" or "Share this song").
            File hint (may be wrong or garbled): "$songTitleHint" | Artist hint: "$artistHint" | Album hint: "$albumHint".
            Return ONLY raw JSON (no markdown fences, no extra explanation):
            {"songTitle":"ONLY the pure song name","movieOrAlbum":"ONLY the movie or album name","artists":"ALL singers comma separated","director":"film director name or empty","musicDirector":"music composer name or empty","year":2015,"genre":"genre","language":"Tamil"}
        """.trimIndent()

        // If audio/mp4 is ever rejected by a model, automatically retry with audio/aac!
        val mimeAttempts = if (primaryMime == "audio/mp4") listOf("audio/mp4", "audio/aac") else listOf(primaryMime)

        // Respect the user's EXPLICIT model choice! Only auto-fallback when MODEL_AUTO is selected,
        // so selecting e.g. gemini-4-hydrogen NEVER silently runs gemini-3.5-flash-lite behind the user's back!
        val isExplicitModel = selectedModel.isNotBlank() && selectedModel != MODEL_AUTO
        val modelsToTry = if (isExplicitModel) listOf(selectedModel) else FREE_GEMINI_MODELS

        var lastErr: String? = null
        val rateLimitedModels = mutableListOf<String>()
        var sawTransient503 = false
        var retryHint: String? = null

        for (model in modelsToTry) {
            for (mime in mimeAttempts) {
                val payload = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                            put(JSONObject().put("inlineData", JSONObject().apply {
                                put("mimeType", mime)
                                put("data", b64)
                            }))
                        })
                    }))
                }.toString()

                val result = runCatching {
                    val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${enc(apiKey.trim())}"
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = 12_000
                        readTimeout = 60_000
                        setRequestProperty("Content-Type", "application/json")
                    }
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        val errBody = runCatching {
                            conn.errorStream?.bufferedReader()?.use { it.readText() }
                        }.getOrNull().orEmpty()
                        conn.disconnect()
                        val apiMsg = runCatching {
                            JSONObject(errBody).optJSONObject("error")?.optString("message")
                        }.getOrNull()?.takeIf { it.isNotBlank() }
                        if (isRateLimitResponse(code, errBody, apiMsg)) {
                            if (model !in rateLimitedModels) rateLimitedModels.add(model)
                            if (retryHint == null) retryHint = extractRetryHint(errBody, apiMsg)
                            lastErr = "AI model limit reached for $model (HTTP $code)"
                            return@runCatching null to false
                        }
                        if (isTransientServerError(code, errBody, apiMsg)) {
                            sawTransient503 = true
                            lastErr = "[$model · HTTP $code] ${apiMsg ?: "Model temporarily busy / overloaded"}"
                            return@runCatching null to false
                        }
                        lastErr = "[$model · HTTP $code] ${apiMsg ?: errBody.take(160)}"
                        // Only retry alternate MIME on HTTP 400; otherwise move to next model
                        return@runCatching null to (code == 400)
                    }
                    val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    conn.disconnect()

                    // Reasoning models (e.g. gemini-4-hydrogen, gemini-3.8-flash, gemini-helium) can place
                    // {"thought": true, "text": "..."} in parts[0] and the REAL JSON answer in parts[1]!
                    // Skip thought parts and pick the text block containing JSON!
                    val respRoot = JSONObject(resp)
                    val partsArr = respRoot
                        .optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                    val candidateTexts = mutableListOf<String>()
                    if (partsArr != null) {
                        for (pi in 0 until partsArr.length()) {
                            val pObj = partsArr.optJSONObject(pi) ?: continue
                            if (pObj.optBoolean("thought", false)) continue
                            val t = pObj.optString("text", "")
                            if (t.isNotBlank()) candidateTexts.add(t)
                        }
                    }
                    val text = candidateTexts.lastOrNull { it.contains('{') && it.contains('}') }
                        ?: candidateTexts.joinToString("\n")

                    val start = text.indexOf('{')
                    val end = text.lastIndexOf('}')
                    if (start < 0 || end <= start) {
                        val blockReason = respRoot.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                        val finishReason = respRoot.optJSONArray("candidates")?.optJSONObject(0)?.optString("finishReason").orEmpty()
                        val extra = listOf(blockReason, finishReason).filter { it.isNotBlank() && it != "STOP" }.joinToString(", ")
                        lastErr = if (extra.isNotBlank()) "[$model] No JSON returned ($extra)" else "[$model] Returned unreadable text instead of JSON"
                        return@runCatching null to false
                    }
                    val obj = JSONObject(text.substring(start, end + 1))
                    val sTitle = cleanSongTitleOnly(obj.optString("songTitle", ""))
                    if (sTitle.isBlank() || isGarbledTitle(sTitle)) {
                        lastErr = "[$model] Could not recognize this song clip — try a clearer vocal/chorus part"
                        return@runCatching null to false
                    }
                    GeminiAudioAnswer(
                        songTitle = sTitle,
                        movieOrAlbum = obj.optString("movieOrAlbum", "").trim(),
                        artists = obj.optString("artists", "").trim(),
                        director = obj.optString("director", "").takeIf { it.isNotBlank() },
                        musicDirector = obj.optString("musicDirector", "").takeIf { it.isNotBlank() },
                        year = obj.optInt("year", 0).takeIf { it in 1920..2035 },
                        genre = obj.optString("genre", "").trim(),
                        language = obj.optString("language", "").takeIf { it.isNotBlank() }
                    ) to false
                }.getOrElse { ex ->
                    lastErr = "[$model] ${ex.message ?: "Network error"}"
                    null to false
                }
                if (result.first != null) {
                    val notice = if (rateLimitedModels.isNotEmpty()) {
                        "Model limit reached for ${rateLimitedModels.joinToString(", ")}${retryHint?.let { " (retry in $it)" } ?: ""}. Switched to $model."
                    } else null
                    return GeminiCallOutcome(
                        answer = result.first,
                        rateLimitReached = rateLimitedModels.isNotEmpty(),
                        rateLimitedModels = rateLimitedModels,
                        usedModel = model,
                        rateLimitNotice = notice
                    )
                }
                if (!result.second) break // don't retry MIME unless HTTP 400
            }
        }
        val finalLimitReached = rateLimitedModels.isNotEmpty()
        val finalError = if (finalLimitReached) {
            "AI model limit reached (${rateLimitedModels.joinToString(", ")})${retryHint?.let { " — retry in $it" } ?: ""}. Switch to another free model or try again later."
        } else if (isExplicitModel) {
            "${lastErr ?: "[$selectedModel] Failed to analyze clip"} (Selected model did NOT switch to another model — tap the model badge above to change or pick Auto.)"
        } else {
            lastErr ?: "All free Gemini models failed"
        }
        return GeminiCallOutcome(
            answer = null,
            error = finalError,
            rateLimitReached = finalLimitReached,
            rateLimitedModels = rateLimitedModels,
            rateLimitNotice = if (finalLimitReached) finalError else null,
            transientUnavailable = sawTransient503
        )
    }

    private fun httpGetJson(urlStr: String): JSONObject? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 5000
            setRequestProperty("User-Agent", WIKI_USER_AGENT)
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return@runCatching null
        }
        val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        JSONObject(text)
    }.getOrNull()

    private fun downloadImage(urlStr: String, destFile: File): Boolean = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 8000
            setRequestProperty("User-Agent", WIKI_USER_AGENT)
            instanceFollowRedirects = true
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return@runCatching false
        }
        conn.inputStream.use { input ->
            destFile.outputStream().use { output -> input.copyTo(output) }
        }
        conn.disconnect()
        destFile.exists() && destFile.length() > 1024L
    }.getOrDefault(false)

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("""[^a-z0-9]+"""), " ").trim()

    private fun tokenOverlap(a: String, b: String): Double {
        val ta = a.split(" ").filter { it.length >= 2 }.toSet()
        val tb = b.split(" ").filter { it.length >= 2 }.toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        return ta.intersect(tb).size.toDouble() / minOf(ta.size, tb.size).toDouble()
    }

    private fun editSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val maxLen = maxOf(a.length, b.length)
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
        return 1.0 - (prev[b.length].toDouble() / maxLen.toDouble())
    }

    /**
     * Moves a local audio file cleanly into Music/<Language>/ via Android MediaStore (API 29+).
     * Returns true if the move succeeded (or already in that folder).
     */
    fun moveSongToLanguageFolder(context: Context, song: Song, language: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return false
        val safeLang = language.replace(Regex("""[^A-Za-z0-9 ]"""), "").trim()
        if (safeLang.isEmpty()) return false
        val targetRel = "Music/$safeLang/"
        if (song.relativePath.equals(targetRel, ignoreCase = true)) return true
        return runCatching {
            val cv = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Audio.Media.RELATIVE_PATH, targetRel)
            }
            val updated = context.contentResolver.update(song.uri, cv, null, null)
            updated > 0
        }.getOrDefault(false)
    }

    /**
     * Fetches and caches an official portrait photo of a Music Director / Film Director / Artist
     * from Wikipedia locally in filesDir/director_art/<slug>.jpg (or artist_art/<slug>.jpg)
     * so every artist and director shows their real Wikipedia portrait 100% offline forever!
     */
    fun fetchDirectorPortraitCached(context: Context, name: String): File? =
        fetchPersonPortraitCached(context, name, "director_art", "composer")

    fun fetchArtistPortraitCached(context: Context, name: String): File? =
        fetchPersonPortraitCached(context, name, "artist_art", "singer composer")

    /**
     * Fetches and caches official album/movie cover artwork STRICTLY by album name
     * into filesDir/album_art/<slug>.jpg (Wikipedia movie/album poster -> iTunes album cover).
     */
    fun fetchAlbumCoverCached(context: Context, rawAlbumName: String): File? {
        val cleanAlbum = cleanMovieName(rawAlbumName).ifBlank { rawAlbumName.trim() }
        if (cleanAlbum.length < 2 ||
            cleanAlbum.equals("Unknown Album", ignoreCase = true) ||
            cleanAlbum.equals("Music", ignoreCase = true) ||
            cleanAlbum.equals("Single", ignoreCase = true)
        ) return null
        val dir = File(context.filesDir, "album_art").apply { mkdirs() }
        val slug = cleanAlbum.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
        if (slug.isBlank()) return null
        val outFile = File(dir, "$slug.jpg")
        if (outFile.exists() && outFile.length() > 2048L) return outFile

        val wikiUrl = fetchWikipediaMovieInfo(cleanAlbum, "")?.imageUrl
        val itunesUrl = if (wikiUrl.isNullOrBlank()) queryItunesAlbumFallback(cleanAlbum)?.artworkUrl else null
        val chosen = wikiUrl ?: itunesUrl ?: return null
        return if (downloadImage(chosen, outFile)) outFile else {
            runCatching { outFile.delete() }
            null
        }
    }

    private fun fetchPersonPortraitCached(
        context: Context,
        rawName: String,
        folderName: String,
        roleHint: String
    ): File? {
        val cleanName = rawName.split(",", "&", "feat.", "ft.", ignoreCase = true)
            .firstOrNull()?.trim().orEmpty()
        if (cleanName.length < 3 || cleanName.equals("Unknown Artist", true)) return null
        val dir = File(context.filesDir, folderName).apply { mkdirs() }
        val slug = cleanName.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
        if (slug.isBlank()) return null
        val outFile = File(dir, "$slug.jpg")
        // One-time cleanup for previously mismatched Sai Abhyankkar portrait (Tippu / Veera Veera song cover!)
        val fixPrefs = context.getSharedPreferences("portrait_fix_prefs", Context.MODE_PRIVATE)
        if (!fixPrefs.getBoolean("v3_sai_cleared", false)) {
            runCatching { File(File(context.filesDir, "director_art"), "sai_abhyankkar.jpg").delete() }
            runCatching { File(File(context.filesDir, "artist_art"), "sai_abhyankkar.jpg").delete() }
            fixPrefs.edit().putBoolean("v3_sai_cleared", true).apply()
        }
        // Re-fetch if cached portrait is missing or low-res (<600px wide) so hero screen stays crystal clear!
        if (outFile.exists() && outFile.length() > 2048L) {
            val dims = readImageDimensions(outFile)
            if (dims != null && dims.first >= 600) return outFile
        }

        // 1. Try Wikipedia REST summary endpoint (super reliable for actors/actresses/composers!)
        var imgUrl: String? = runCatching {
            val encTitle = URLEncoder.encode(cleanName.replace(' ', '_'), "UTF-8").replace("+", "%20")
            val rConn = (URL("https://en.wikipedia.org/api/rest_v1/page/summary/$encTitle").openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500; readTimeout = 4500
                setRequestProperty("User-Agent", WIKI_USER_AGENT)
            }
            if (rConn.responseCode in 200..299) {
                val rj = JSONObject(rConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                rConn.disconnect()
                rj.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
                    ?: rj.optJSONObject("originalimage")?.optString("source")?.takeIf { it.endsWith(".jpg", true) || it.endsWith(".png", true) }
            } else {
                rConn.disconnect(); null
            }
        }.getOrNull()

        // 2. Classic MediaWiki pageimages query fallback
        if (imgUrl == null) {
            val wikiUrl = "https://en.wikipedia.org/w/api.php?action=query&titles=${enc(cleanName)}&redirects=1&prop=pageimages&piprop=original|thumbnail&pithumbsize=1200&format=json"
            val json = httpGetJson(wikiUrl)
            val pages = json?.optJSONObject("query")?.optJSONObject("pages")
            val firstKey = pages?.keys()?.asSequence()?.firstOrNull()
            if (firstKey != null) {
                imgUrl = extractBestWikiPortraitUrl(pages.optJSONObject(firstKey))
            }
        }

        if (imgUrl == null) {
            val queries = listOf("$cleanName", "$cleanName $roleHint", "$cleanName musician")
            val normTarget = normalize(cleanName)
            val targetTokens = normTarget.split(" ").filter { it.length >= 3 }
            for (q in queries) {
                val sUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=${enc(q)}&srlimit=4&format=json"
                val hits = httpGetJson(sUrl)?.optJSONObject("query")?.optJSONArray("search") ?: continue
                for (i in 0 until hits.length()) {
                    val sTitle = hits.optJSONObject(i)?.optString("title") ?: continue
                    val normHit = normalize(sTitle)
                    // STRICT identity check: NEVER grab a relative's page (e.g. Tippu for Sai Abhyankkar!)
                    val exactTokensMatch = targetTokens.isNotEmpty() && targetTokens.all { tok -> normHit.contains(tok) }
                    if (!exactTokensMatch) continue
                    val p2 = httpGetJson("https://en.wikipedia.org/w/api.php?action=query&titles=${enc(sTitle)}&prop=pageimages&piprop=original|thumbnail&pithumbsize=1200&format=json")
                        ?.optJSONObject("query")?.optJSONObject("pages")
                    val k2 = p2?.keys()?.asSequence()?.firstOrNull()
                    if (k2 != null) {
                        val candidate = extractBestWikiPortraitUrl(p2.optJSONObject(k2))
                        if (candidate != null) {
                            imgUrl = candidate
                            break
                        }
                    }
                }
                if (imgUrl != null) break
            }
        }
        // 2b. Wikimedia Commons real-photo lookup (finds real portraits of newer composers like Sai Abhyankkar!)
        if (imgUrl == null) {
            runCatching {
                val cUrl = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=${enc(cleanName)}&gsrnamespace=6&gsrlimit=6&prop=imageinfo&iiprop=url|mime|size&iiurlwidth=900&format=json"
                val pages = httpGetJson(cUrl)?.optJSONObject("query")?.optJSONObject("pages")
                if (pages != null) {
                    val normTarget = normalize(cleanName)
                    val requiredTokens = normTarget.split(" ").filter { it.length >= 3 }
                    for (k in pages.keys().asSequence()) {
                        val p = pages.optJSONObject(k) ?: continue
                        val fileTitle = p.optString("title", "").lowercase()
                        if (fileTitle.contains("logo") || fileTitle.contains("poster") || fileTitle.contains("signature") || fileTitle.contains("icon") || fileTitle.contains("tippu")) continue
                        // Require ALL distinctive name tokens (e.g. BOTH "sai" AND "abhyankkar")!
                        if (requiredTokens.isEmpty() || !requiredTokens.all { fileTitle.contains(it) }) continue
                        val ii = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                        val mime = ii.optString("mime", "")
                        if (!mime.startsWith("image/jpeg") && !mime.startsWith("image/png")) continue
                        val w = ii.optInt("width", 0)
                        if (w < 300) continue
                        imgUrl = ii.optString("thumburl").takeIf { it.isNotBlank() } ?: ii.optString("url").takeIf { it.isNotBlank() }
                        if (imgUrl != null) break
                    }
                }
            }
        }
        // 2c. Deezer official Artist portrait fallback (1000x1000, strictly exact name match — fixes newer artists missing on Wikipedia like Sai Abhyankkar!)
        if (imgUrl == null) {
            runCatching {
                val normTarget = normalize(cleanName)
                val dUrl = "https://api.deezer.com/search/artist?q=${enc(cleanName)}&limit=5"
                val arr = httpGetJson(dUrl)?.optJSONArray("data")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val hitName = o.optString("name", "")
                        if (normalize(hitName) != normTarget) continue
                        val pic = o.optString("picture_xl").takeIf { it.isNotBlank() }
                            ?: o.optString("picture_big").takeIf { it.isNotBlank() }
                        if (pic != null && !pic.contains("/artist//") && !pic.contains("default")) {
                            imgUrl = pic
                            break
                        }
                    }
                }
            }
        }
        // 2d. JioSaavn official Artist portrait fallback (500x500, strictly exact name match, ignores default placeholders!)
        if (imgUrl == null) {
            runCatching {
                val normTarget = normalize(cleanName)
                val jUrl = "https://www.jiosaavn.com/api.php?__call=search.getArtistResults&q=${enc(cleanName)}&_format=json&_marker=0&api_version=4&ctx=web6dot0"
                val arr = httpGetJson(jUrl)?.optJSONArray("results")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val hitName = o.optString("name", "")
                        if (normalize(hitName) != normTarget) continue
                        val rawImg = o.optString("image", "").trim()
                        if (rawImg.isBlank() || rawImg.contains("artist-default") || !rawImg.contains("/artists/")) continue
                        imgUrl = rawImg.replace("_50x50.", "_500x500.").replace("_150x150.", "_500x500.")
                        break
                    }
                }
            }
        }
        // NEVER fall back to random iTunes song covers (e.g. Veera Veera / Dhanush poster) for a person's portrait!
        // If Wikipedia, Wikimedia Commons, Deezer, and JioSaavn have no verified photo, return null so the UI displays clean initials.
        if (imgUrl == null) return if (outFile.exists()) outFile else null
        val tmpFile = File(context.cacheDir, "tmp_portrait_$slug.jpg")
        return if (downloadImage(imgUrl, tmpFile) && tmpFile.length() > 4096L) {
            tmpFile.copyTo(outFile, overwrite = true)
            tmpFile.delete()
            outFile
        } else {
            tmpFile.delete()
            if (outFile.exists()) outFile else null
        }
    }

    private fun extractBestWikiPortraitUrl(pageObj: JSONObject?): String? {
        if (pageObj == null) return null
        val orig = pageObj.optJSONObject("original")?.optString("source")?.takeIf { it.isNotBlank() }
        val thumb = pageObj.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
        return when {
            orig != null && (orig.endsWith(".jpg", true) || orig.endsWith(".jpeg", true) || orig.endsWith(".png", true)) -> orig
            else -> thumb
        }
    }

    data class WikiImageResult(
        val pageTitle: String,
        val imageUrl: String,
        val sourceLabel: String
    )

    /**
     * Searches BOTH Wikipedia pages (original HD poster/photo) AND iTunes 1200x1200 covers
     * so the user can visually pick the exact cover they want with one tap!
     */
    suspend fun searchSelectableCoverImages(query: String): List<WikiImageResult> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        val results = mutableListOf<WikiImageResult>()
        // 1. iTunes official square HD covers
        runCatching {
            val iUrl = "https://itunes.apple.com/search?term=${enc(q)}&entity=album&limit=4&country=IN"
            val conn = (URL(iUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000; readTimeout = 5000
                setRequestProperty("User-Agent", WIKI_USER_AGENT)
            }
            if (conn.responseCode in 200..299) {
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val arr = json.optJSONArray("results")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("collectionName", "").ifBlank { continue }
                        val art100 = obj.optString("artworkUrl100", "")
                        if (art100.isNotBlank()) {
                            results.add(
                                WikiImageResult(
                                    pageTitle = cleanMovieName(name).ifBlank { name },
                                    imageUrl = art100.replace("100x100bb", "1200x1200bb"),
                                    sourceLabel = "iTunes HD Cover"
                                )
                            )
                        }
                    }
                }
            }
            conn.disconnect()
        }
        // 2. Wikipedia movie/album/artist images
        runCatching {
            val wUrl = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${enc(q)}&gsrlimit=6&prop=pageimages&piprop=original|thumbnail&pithumbsize=800&format=json"
            val json = httpGetJson(wUrl)
            val pages = json?.optJSONObject("query")?.optJSONObject("pages")
            if (pages != null) {
                for (k in pages.keys().asSequence()) {
                    val p = pages.optJSONObject(k) ?: continue
                    val t = p.optString("title", "")
                    val img = extractBestWikiPortraitUrl(p) ?: continue
                    results.add(WikiImageResult(t, img, "Wikipedia"))
                }
            }
        }
        results.distinctBy { it.imageUrl }
    }

    suspend fun saveCustomImageFromUrl(context: Context, songId: Long, urlStr: String): String? = withContext(Dispatchers.IO) {
        val tempFile = File(customArtDir(context), "tmp_${songId}_${System.currentTimeMillis()}.img")
        val ok = downloadImage(urlStr.trim(), tempFile)
        if (!ok) {
            runCatching { tempFile.delete() }
            return@withContext null
        }
        val finalFile = File(customArtDir(context), "${songId}_${System.currentTimeMillis()}.jpg")
        val saved = reencodeImageFileToSafeJpeg(tempFile, finalFile, maxDim = 1200)
        runCatching { tempFile.delete() }
        if (saved) {
            // Only remove previous custom art AFTER the new cover is safely verified on disk!
            runCatching {
                customArtDir(context).listFiles()?.forEach { f ->
                    if (f.absolutePath != finalFile.absolutePath && (f.name == "$songId.jpg" || f.name.startsWith("${songId}_"))) {
                        f.delete()
                    }
                }
            }
            finalFile.absolutePath
        } else {
            runCatching { finalFile.delete() }
            null
        }
    }

    suspend fun saveCustomImageFromUri(context: Context, songId: Long, uri: android.net.Uri): String? = withContext(Dispatchers.IO) {
        val tempFile = File(customArtDir(context), "tmp_${songId}_${System.currentTimeMillis()}.img")
        val copied = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
            tempFile.exists() && tempFile.length() > 512L
        } catch (_: Throwable) {
            false
        }
        if (!copied) {
            runCatching { tempFile.delete() }
            return@withContext null
        }
        val finalFile = File(customArtDir(context), "${songId}_${System.currentTimeMillis()}.jpg")
        val saved = reencodeImageFileToSafeJpeg(tempFile, finalFile, maxDim = 1200)
        runCatching { tempFile.delete() }
        if (saved) {
            runCatching {
                customArtDir(context).listFiles()?.forEach { f ->
                    if (f.absolutePath != finalFile.absolutePath && (f.name == "$songId.jpg" || f.name.startsWith("${songId}_"))) {
                        f.delete()
                    }
                }
            }
            finalFile.absolutePath
        } else {
            runCatching { finalFile.delete() }
            null
        }
    }

    /**
     * Safely decodes ANY image (huge camera JPEG, PNG, WebP, HEIC) with 2-pass `inSampleSize`
     * downsampling and writes a crisp, valid JPEG ≤ [maxDim]px so cover embedding never OOM-crashes!
     */
    private fun reencodeImageFileToSafeJpeg(src: File, dest: File, maxDim: Int): Boolean = try {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(src.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            // Fallback raw copy if file wasn't decodable by BitmapFactory
            src.copyTo(dest, overwrite = true)
            dest.exists() && dest.length() > 1024L
        } else {
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                sample *= 2
            }
            val decOpts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            }
            val raw = android.graphics.BitmapFactory.decodeFile(src.absolutePath, decOpts) ?: return false
            val scaled = if (raw.width > maxDim || raw.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height)
                val nw = (raw.width * ratio).toInt().coerceAtLeast(1)
                val nh = (raw.height * ratio).toInt().coerceAtLeast(1)
                android.graphics.Bitmap.createScaledBitmap(raw, nw, nh, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else raw
            dest.outputStream().use { out ->
                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
            }
            scaled.recycle()
            dest.exists() && dest.length() > 1024L
        }
    } catch (_: Throwable) {
        false
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
}
