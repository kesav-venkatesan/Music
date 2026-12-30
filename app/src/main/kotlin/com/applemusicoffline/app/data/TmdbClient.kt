package com.applemusicoffline.app.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class TmdbLanguageSpec(
    val iso639: String,
    val locale: String,
    val displayName: String
)

data class TmdbMovieLocalization(
    val tmdbMovieId: Int,
    val langIso: String,
    val localizedTitle: String?,
    val localizedPosterUrl: String?,
    val composerName: String?,
    val availableTranslations: Set<String>
)

/**
 * Free TMDB v3/v4 REST client (user-supplied API key or Read Access Token; zero hardcoded secrets).
 *
 * Powers Steps 1–3 of the two-API discovery pipeline:
 *  1. Search Person (`/3/search/person`)
 *  2. Cached Person Movie Credits (`/3/person/{id}/movie_credits`)
 *  3. On-demand visible batch localization & dubbed translations (`/3/movie/{id}?language=...&append_to_response=credits,translations`)
 */
object TmdbClient {

    private const val BASE_URL = "https://api.themoviedb.org/3"
    private const val IMG_POSTER_BASE = "https://image.tmdb.org/t/p/w342"
    private const val IMG_PROFILE_BASE = "https://image.tmdb.org/t/p/w342"
    private const val PERSON_CREDITS_TTL_MS = 7L * 24L * 60L * 60L * 1000L

    private val LANGUAGE_MAP = mapOf(
        "tamil" to TmdbLanguageSpec("ta", "ta-IN", "Tamil"),
        "telugu" to TmdbLanguageSpec("te", "te-IN", "Telugu"),
        "malayalam" to TmdbLanguageSpec("ml", "ml-IN", "Malayalam"),
        "kannada" to TmdbLanguageSpec("kn", "kn-IN", "Kannada"),
        "hindi" to TmdbLanguageSpec("hi", "hi-IN", "Hindi"),
        "english" to TmdbLanguageSpec("en", "en-US", "English")
    )

    private val ISO_TO_NAME = mapOf(
        "ta" to "Tamil",
        "te" to "Telugu",
        "ml" to "Malayalam",
        "kn" to "Kannada",
        "hi" to "Hindi",
        "en" to "English",
        "mr" to "Marathi",
        "bn" to "Bengali",
        "pa" to "Punjabi"
    )

    private val personIdCache = ConcurrentHashMap<String, Int>()
    private val personCreditsCache = ConcurrentHashMap<String, List<PersonMovie>>()
    private val movieLocalizationCache = ConcurrentHashMap<String, TmdbMovieLocalization>()
    private val movieTranslationsCache = ConcurrentHashMap<Int, Set<String>>()

    @Volatile
    var lastError: String? = null

    fun clearCaches() {
        personIdCache.clear()
        personCreditsCache.clear()
        movieLocalizationCache.clear()
        movieTranslationsCache.clear()
        lastError = null
    }

    fun languageSpecFor(language: String?): TmdbLanguageSpec? =
        language?.trim()?.lowercase()?.let { LANGUAGE_MAP[it] }

    fun isoFromLanguage(language: String?): String? =
        languageSpecFor(language)?.iso639

    fun isoToLanguageName(iso: String?): String =
        iso?.trim()?.lowercase()?.let { ISO_TO_NAME[it] } ?: ""

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun openTmdbGetJson(
        pathAndQuery: String,
        apiKeyOrToken: String,
        errorsOut: MutableList<String>? = null
    ): JSONObject? {
        val key = apiKeyOrToken.trim()
        if (key.isBlank()) return null
        val isBearerToken = key.count { it == '.' } >= 2 || key.length > 48
        val fullUrl = if (isBearerToken) {
            "$BASE_URL$pathAndQuery"
        } else {
            val sep = if (pathAndQuery.contains('?')) '&' else '?'
            "$BASE_URL$pathAndQuery${sep}api_key=${enc(key)}"
        }

        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7500
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "AppleMusicOffline/2.3")
                if (isBearerToken) {
                    setRequestProperty("Authorization", "Bearer $key")
                }
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                JSONObject(body)
            } else {
                val msg = if (code == 401) "TMDB HTTP 401 (Invalid key)" else "TMDB HTTP $code"
                lastError = msg
                errorsOut?.let { synchronized(it) { if (it.size < 4) it.add(msg) } }
                null
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = "TMDB ${t.javaClass.simpleName}: ${t.message?.take(40).orEmpty()}"
            lastError = msg
            errorsOut?.let { synchronized(it) { if (it.size < 4) it.add(msg) } }
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * Step 1: Search TMDB `/3/search/person` for any actor, actress, composer, or singer.
     */
    fun searchPeopleSync(
        query: String,
        apiKeyOrToken: String,
        limit: Int = 5,
        errorsOut: MutableList<String>? = null
    ): List<GlobalPersonCollection> {
        val clean = query.trim()
        if (clean.length < 2 || apiKeyOrToken.isBlank()) return emptyList()
        val json = openTmdbGetJson(
            "/search/person?query=${enc(clean)}&include_adult=false&language=en-US",
            apiKeyOrToken,
            errorsOut
        ) ?: return emptyList()
        val arr = json.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<GlobalPersonCollection>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("id", 0)
            val name = o.optString("name").trim()
            if (id <= 0 || name.isBlank()) continue
            val dept = o.optString("known_for_department").trim()
            val gender = o.optInt("gender", 0) // 1 = Female, 2 = Male
            val profilePath = o.optString("profile_path").trim().takeIf { it.isNotBlank() && it != "null" }
            val isSound = dept.equals("Sound", ignoreCase = true)
            val isActor = !isSound
            val roleLabel = when {
                isSound -> "Music Director · TMDB"
                gender == 1 -> "Actress · TMDB"
                dept.equals("Acting", true) -> "Actor · TMDB"
                dept.isNotBlank() -> "$dept · TMDB"
                else -> "Artist · TMDB"
            }
            out.add(
                GlobalPersonCollection(
                    name = name,
                    roleLabel = roleLabel,
                    isActor = isActor,
                    portraitUrl = profilePath?.let { "$IMG_PROFILE_BASE$it" },
                    wikipediaTitle = name,
                    tmdbPersonId = id
                )
            )
            if (out.size >= limit) break
        }
        return out
    }

    /**
     * Resolves and caches the best TMDB person ID for a curated actor, actress, or composer.
     */
    fun resolvePersonIdSync(
        personName: String,
        isActor: Boolean,
        apiKeyOrToken: String,
        errorsOut: MutableList<String>? = null
    ): Int? {
        if (apiKeyOrToken.isBlank()) return null
        val cacheKey = "${if (isActor) "a" else "d"}|${personName.lowercase().trim()}"
        personIdCache[cacheKey]?.let { return it }

        val json = openTmdbGetJson(
            "/search/person?query=${enc(personName.trim())}&include_adult=false&language=en-US",
            apiKeyOrToken,
            errorsOut
        ) ?: return null
        val arr = json.optJSONArray("results") ?: return null
        val normTarget = personName.lowercase().replace(Regex("""[^a-z0-9]"""), "")

        data class ScoredCandidate(val id: Int, val score: Double)
        val candidates = mutableListOf<ScoredCandidate>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("id", 0)
            val name = o.optString("name").trim()
            if (id <= 0 || name.isBlank()) continue
            val dept = o.optString("known_for_department").trim()
            val pop = o.optDouble("popularity", 0.0)
            val normName = name.lowercase().replace(Regex("""[^a-z0-9]"""), "")

            var score = pop.coerceAtMost(50.0)
            if (normName == normTarget) score += 200.0
            else if (normName.contains(normTarget) || normTarget.contains(normName)) score += 90.0
            val expectedDept = if (isActor) "Acting" else "Sound"
            if (dept.equals(expectedDept, ignoreCase = true)) score += 120.0
            candidates.add(ScoredCandidate(id, score))
        }
        val bestId = candidates.maxByOrNull { it.score }?.id
        if (bestId != null) personIdCache[cacheKey] = bestId
        return bestId
    }

    private fun creditsCacheFile(context: Context, personId: Int, isActor: Boolean): File {
        val dir = File(context.filesDir, "tmdb_credits_cache").apply { mkdirs() }
        return File(dir, "${if (isActor) "a" else "d"}_$personId.json")
    }

    /**
     * Step 2: Fetch & cache TMDB `/3/person/{personId}/movie_credits` locally (RAM + disk)
     * so toggling language chips uses ZERO extra API calls.
     */
    fun fetchPersonMovieCreditsSync(
        personId: Int,
        isActor: Boolean,
        apiKeyOrToken: String,
        context: Context? = null,
        forceRefresh: Boolean = false,
        errorsOut: MutableList<String>? = null
    ): List<PersonMovie> {
        if (personId <= 0 || apiKeyOrToken.isBlank()) return emptyList()
        val cacheKey = "${if (isActor) "a" else "d"}|$personId"
        if (!forceRefresh) {
            personCreditsCache[cacheKey]?.takeIf { it.isNotEmpty() }?.let { return it }
            val disk = readCreditsDiskCache(context, personId, isActor)
            if (!disk.isNullOrEmpty()) {
                personCreditsCache[cacheKey] = disk
                return disk
            }
        }

        val json = openTmdbGetJson(
            "/person/$personId/movie_credits?language=en-US",
            apiKeyOrToken,
            errorsOut
        ) ?: return emptyList()

        val resultMap = linkedMapOf<Int, PersonMovie>()
        if (isActor) {
            val castArr = json.optJSONArray("cast")
            if (castArr != null) {
                for (i in 0 until castArr.length()) {
                    val o = castArr.optJSONObject(i) ?: continue
                    val character = o.optString("character").trim()
                    if (isNoiseAppearance(character, o)) continue
                    parseCreditMovie(o, character)?.let { movie ->
                        val mid = movie.tmdbMovieId ?: return@let
                        if (!resultMap.containsKey(mid)) resultMap[mid] = movie
                    }
                }
            }
        } else {
            val crewArr = json.optJSONArray("crew")
            if (crewArr != null) {
                for (i in 0 until crewArr.length()) {
                    val o = crewArr.optJSONObject(i) ?: continue
                    val dept = o.optString("department").trim()
                    val job = o.optString("job").trim()
                    val jl = job.lowercase()
                    val isMusicRole = dept.equals("Sound", ignoreCase = true) ||
                        jl.contains("composer") ||
                        jl.contains("music") ||
                        jl.contains("singer") ||
                        jl.contains("playback") ||
                        jl.contains("songs")
                    if (!isMusicRole) continue
                    parseCreditMovie(o, job)?.let { movie ->
                        val mid = movie.tmdbMovieId ?: return@let
                        if (!resultMap.containsKey(mid)) resultMap[mid] = movie
                    }
                }
            }
        }

        val sorted = resultMap.values.sortedWith(
            compareByDescending<PersonMovie> { it.year ?: 0 }
                .thenByDescending { it.popularity }
                .thenBy { it.title.lowercase() }
        )
        if (sorted.isNotEmpty()) {
            personCreditsCache[cacheKey] = sorted
            writeCreditsDiskCache(context, personId, isActor, sorted)
        }
        return sorted
    }

    private fun isNoiseAppearance(character: String, obj: JSONObject): Boolean {
        val cLow = character.lowercase()
        if (cLow == "self" || cLow.startsWith("self ") || cLow.contains("(archive footage") ||
            cLow == "himself" || cLow == "herself" || cLow == "self (uncredited)"
        ) {
            return true
        }
        val genreIds = obj.optJSONArray("genre_ids")
        if (genreIds != null) {
            for (i in 0 until genreIds.length()) {
                if (genreIds.optInt(i) == 99 && (character.isBlank() || cLow.contains("self"))) {
                    return true
                }
            }
        }
        return false
    }

    private fun parseCreditMovie(o: JSONObject, role: String): PersonMovie? {
        val mid = o.optInt("id", 0)
        val title = o.optString("title").trim().ifBlank { o.optString("original_title").trim() }
        if (mid <= 0 || title.isBlank()) return null
        val origTitle = o.optString("original_title").trim().takeIf { it.isNotBlank() }
        val origIso = o.optString("original_language").trim().lowercase().takeIf { it.isNotBlank() }
        val langName = isoToLanguageName(origIso)
        val year = o.optString("release_date").take(4).toIntOrNull()?.takeIf { it in 1940..2032 }
        val posterPath = o.optString("poster_path").trim().takeIf { it.isNotBlank() && it != "null" }
        val pop = o.optDouble("popularity", 0.0)
        return PersonMovie(
            title = title,
            year = year,
            language = langName,
            artworkUrl = posterPath?.let { "$IMG_POSTER_BASE$it" },
            tmdbMovieId = mid,
            originalTitle = origTitle,
            originalLanguageCode = origIso,
            popularity = pop,
            characterOrJob = role
        )
    }

    /**
     * Step 3A: Lightweight official translations check (`/3/movie/{id}/translations`) for dubbed detection.
     */
    fun fetchMovieTranslationCodesSync(tmdbMovieId: Int, apiKeyOrToken: String): Set<String> {
        if (tmdbMovieId <= 0 || apiKeyOrToken.isBlank()) return emptySet()
        movieTranslationsCache[tmdbMovieId]?.let { return it }

        val json = openTmdbGetJson("/movie/$tmdbMovieId/translations", apiKeyOrToken) ?: return emptySet()
        val arr = json.optJSONArray("translations") ?: return emptySet()
        val codes = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val iso = arr.optJSONObject(i)?.optString("iso_639_1")?.trim()?.lowercase().orEmpty()
            if (iso.isNotBlank()) codes.add(iso)
        }
        movieTranslationsCache[tmdbMovieId] = codes
        return codes
    }

    /**
     * Step 3B & Step 4.1: Fetches localized title, localized poster, official translations,
     * AND `Original Music Composer` from `credits.crew` in a SINGLE cached TMDB call!
     */
    fun localizeMovieSync(
        tmdbMovieId: Int,
        languageName: String,
        apiKeyOrToken: String
    ): TmdbMovieLocalization? {
        if (tmdbMovieId <= 0 || apiKeyOrToken.isBlank()) return null
        val spec = languageSpecFor(languageName)
        val langIso = spec?.iso639 ?: "en"
        val locale = spec?.locale ?: "en-US"
        val cacheKey = "$tmdbMovieId|$langIso"
        movieLocalizationCache[cacheKey]?.let { return it }

        val json = openTmdbGetJson(
            "/movie/$tmdbMovieId?language=$locale&append_to_response=credits,translations&include_image_language=$langIso,en,null",
            apiKeyOrToken
        ) ?: return null

        val origIso = json.optString("original_language").trim().lowercase()
        val translations = mutableSetOf<String>()
        if (origIso.isNotBlank()) translations.add(origIso)
        var localizedFromTranslations: String? = null

        val tArr = json.optJSONObject("translations")?.optJSONArray("translations")
        if (tArr != null) {
            for (i in 0 until tArr.length()) {
                val tObj = tArr.optJSONObject(i) ?: continue
                val iso = tObj.optString("iso_639_1").trim().lowercase()
                if (iso.isNotBlank()) translations.add(iso)
                if (iso == langIso && localizedFromTranslations.isNullOrBlank()) {
                    val dataTitle = tObj.optJSONObject("data")?.optString("title")?.trim()
                    if (!dataTitle.isNullOrBlank()) localizedFromTranslations = dataTitle
                }
            }
        }
        movieTranslationsCache[tmdbMovieId] = translations

        val apiTitle = json.optString("title").trim().takeIf { it.isNotBlank() }
        val resolvedTitle = localizedFromTranslations ?: apiTitle
        val posterPath = json.optString("poster_path").trim().takeIf { it.isNotBlank() && it != "null" }
        val posterUrl = posterPath?.let { "$IMG_POSTER_BASE$it" }

        // Extract `job == "Original Music Composer"` (with safe Sound fallback) from credits.crew
        var composerName: String? = null
        val crewArr = json.optJSONObject("credits")?.optJSONArray("crew")
        if (crewArr != null) {
            var fallbackMusic: String? = null
            for (i in 0 until crewArr.length()) {
                val c = crewArr.optJSONObject(i) ?: continue
                val job = c.optString("job").trim()
                val dept = c.optString("department").trim()
                val name = c.optString("name").trim()
                if (name.isBlank()) continue
                if (job.equals("Original Music Composer", ignoreCase = true)) {
                    composerName = name
                    break
                }
                if (fallbackMusic == null && (dept.equals("Sound", true) && (job.contains("Music", true) || job.contains("Composer", true)))) {
                    fallbackMusic = name
                }
            }
            if (composerName == null) composerName = fallbackMusic
        }

        val loc = TmdbMovieLocalization(
            tmdbMovieId = tmdbMovieId,
            langIso = langIso,
            localizedTitle = resolvedTitle,
            localizedPosterUrl = posterUrl,
            composerName = composerName,
            availableTranslations = translations
        )
        movieLocalizationCache[cacheKey] = loc
        return loc
    }

    private fun readCreditsDiskCache(context: Context?, personId: Int, isActor: Boolean): List<PersonMovie>? {
        if (context == null) return null
        return runCatching {
            val f = creditsCacheFile(context, personId, isActor)
            if (!f.exists() || f.length() < 10L) return@runCatching null
            if ((System.currentTimeMillis() - f.lastModified()) > PERSON_CREDITS_TTL_MS) return@runCatching null
            val arr = org.json.JSONArray(f.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val mid = o.optInt("id", 0)
                    val title = o.optString("title").trim()
                    if (mid <= 0 || title.isBlank()) continue
                    val transArr = o.optJSONArray("trans")
                    val transSet = buildSet {
                        if (transArr != null) {
                            for (j in 0 until transArr.length()) {
                                transArr.optString(j).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                        }
                    }
                    add(
                        PersonMovie(
                            title = title,
                            year = o.optInt("year", 0).takeIf { it > 0 },
                            language = o.optString("lang"),
                            artworkUrl = o.optString("art").takeIf { it.isNotBlank() },
                            tmdbMovieId = mid,
                            originalTitle = o.optString("origTitle").takeIf { it.isNotBlank() },
                            originalLanguageCode = o.optString("origIso").takeIf { it.isNotBlank() },
                            availableTranslations = transSet,
                            composerName = o.optString("composer").takeIf { it.isNotBlank() },
                            popularity = o.optDouble("pop", 0.0),
                            characterOrJob = o.optString("role")
                        )
                    )
                }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun writeCreditsDiskCache(
        context: Context?,
        personId: Int,
        isActor: Boolean,
        list: List<PersonMovie>
    ) {
        if (context == null || list.isEmpty()) return
        runCatching {
            val arr = org.json.JSONArray()
            list.forEach { m ->
                arr.put(JSONObject().apply {
                    m.tmdbMovieId?.let { put("id", it) }
                    put("title", m.title)
                    m.year?.let { put("year", it) }
                    if (m.language.isNotBlank()) put("lang", m.language)
                    m.artworkUrl?.let { put("art", it) }
                    m.originalTitle?.let { put("origTitle", it) }
                    m.originalLanguageCode?.let { put("origIso", it) }
                    if (m.availableTranslations.isNotEmpty()) {
                        put("trans", org.json.JSONArray().apply { m.availableTranslations.forEach { put(it) } })
                    }
                    m.composerName?.let { put("composer", it) }
                    if (m.popularity > 0.0) put("pop", m.popularity)
                    if (m.characterOrJob.isNotBlank()) put("role", m.characterOrJob)
                })
            }
            creditsCacheFile(context, personId, isActor).writeText(arr.toString(), Charsets.UTF_8)
        }
    }
}
