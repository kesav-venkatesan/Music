package com.applemusicoffline.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class OnlineLyricCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val syncedLyrics: String?,
    val plainLyrics: String?,
    val isEnglishOrLatin: Boolean,
    val detectedLanguage: String = "English",
    val matchesSongLanguage: Boolean = false,
    val scriptMismatch: Boolean = false
) {
    val hasSynced: Boolean get() = !syncedLyrics.isNullOrBlank()
    val rawBestLyrics: String get() = syncedLyrics?.takeIf { it.isNotBlank() } ?: plainLyrics.orEmpty()
    val needsTransliteration: Boolean get() = OnlineLyricsDownloader.containsIndicScript(rawBestLyrics)
}

/**
 * Language-aware offline lyrics downloader backed by LRCLIB (free, no API key):
 * - Matches results strictly to the SONG'S language (Telugu / Tamil / Hindi / Malayalam / Kannada / Punjabi / Bengali / English).
 * - Always saves lyrics in ENGLISH letters (romanized words of that language — e.g. Telugu song -> English-letter Telugu lyrics!).
 * - Never corrupts LRC `[mm:ss.xx]` timestamps during phonetic transliteration.
 */
object OnlineLyricsDownloader {

    private val junkPatterns = listOf(
        Regex("""\(?\bfrom\s+["']?([^"')]+)["']?\)?""", RegexOption.IGNORE_CASE),
        Regex("""\b(tamiltunes|masstamilan|isaimini|starmusiq|pagalworld|djpunjab|songs?pk|mr-?jatt|mp3|320\s*kbps|128\s*kbps|hq|hd|4k|official|lyric(?:al)?|lyrics|video\s*song|audio\s*song|full\s*song|extended(?:\s*version)?|original\s*motion\s*picture\s*soundtrack|ost|topic|vevo|status|whatsapp|bgm|ringtone)\b""", RegexOption.IGNORE_CASE),
        Regex("""www\.\S+\.\S+""", RegexOption.IGNORE_CASE),
        Regex("""\S+\.(com|in|net|org|me|cc)\b""", RegexOption.IGNORE_CASE)
    )

    private val KNOWN_LANGUAGES = listOf(
        "Telugu", "Tamil", "Hindi", "Malayalam", "Kannada", "Punjabi", "Bengali", "Marathi", "English"
    )

    fun lyricsCacheFile(context: Context, songId: Long): File {
        val dir = File(context.filesDir, "lyrics").apply { mkdirs() }
        return File(dir, "$songId.lrc")
    }

    fun detectSongLanguage(song: Song): String? {
        val hay = "${song.genre} ${song.title} ${song.album}".lowercase()
        for (lang in KNOWN_LANGUAGES) {
            if (Regex("""\b${lang.lowercase()}\b""").containsMatchIn(hay)) return lang
        }
        return null
    }

    fun saveLyricsOffline(
        context: Context,
        songId: Long,
        rawLrcOrPlain: String,
        transliterateToEnglish: Boolean
    ): File {
        val processed = if (transliterateToEnglish && containsIndicScript(rawLrcOrPlain)) {
            transliterateIndicToEnglish(rawLrcOrPlain)
        } else {
            rawLrcOrPlain
        }
        val file = lyricsCacheFile(context, songId)
        file.writeText(processed, Charsets.UTF_8)
        return file
    }

    fun deleteCachedLyrics(context: Context, songId: Long) {
        runCatching { lyricsCacheFile(context, songId).delete() }
    }

    suspend fun searchLyrics(song: Song): List<OnlineLyricCandidate> = withContext(Dispatchers.IO) {
        val cleanTitle = cleanQuery(song.title)
        val cleanArtist = cleanArtist(song.artist)
        val cleanAlbum = cleanQuery(song.album).takeUnless {
            it.equals("unknown album", ignoreCase = true) || it.equals("music", ignoreCase = true)
        }.orEmpty()
        val songLang = detectSongLanguage(song)

        val queryUrls = buildList {
            if (cleanTitle.isNotBlank() && cleanAlbum.isNotBlank() && songLang != null && songLang != "English") {
                add("https://lrclib.net/api/search?q=${enc("$cleanTitle $cleanAlbum $songLang")}")
            }
            if (cleanTitle.isNotBlank() && cleanAlbum.isNotBlank()) {
                add("https://lrclib.net/api/search?q=${enc("$cleanTitle $cleanAlbum")}")
            }
            if (cleanTitle.isNotBlank() && cleanArtist.isNotBlank()) {
                add("https://lrclib.net/api/search?track_name=${enc(cleanTitle)}&artist_name=${enc(cleanArtist)}")
            }
            if (cleanTitle.isNotBlank() && songLang != null && songLang != "English") {
                add("https://lrclib.net/api/search?q=${enc("$cleanTitle $songLang")}")
            }
            if (cleanTitle.isNotBlank()) {
                add("https://lrclib.net/api/search?q=${enc(cleanTitle)}")
            }
        }

        val collected = linkedMapOf<Long, OnlineLyricCandidate>()
        for (urlStr in queryUrls) {
            val items = fetchArray(urlStr, songLang, cleanAlbum)
            for (c in items) {
                if (c.rawBestLyrics.isNotBlank()) {
                    collected.putIfAbsent(c.id, c)
                }
            }
            // Stop early once we have strong synced Latin/English-letter matches in the right language
            if (collected.values.count { it.hasSynced && it.isEnglishOrLatin && !it.scriptMismatch && (songLang == null || it.matchesSongLanguage) } >= 2) {
                break
            }
        }

        val targetSec = (song.durationMs / 1000L).toInt()
        collected.values.sortedWith(
            compareBy<OnlineLyricCandidate> { it.scriptMismatch }
                .thenByDescending { it.matchesSongLanguage }
                .thenByDescending { it.hasSynced }
                .thenByDescending { it.isEnglishOrLatin }
                .thenBy { kotlin.math.abs(it.durationSec - targetSec) }
        ).take(14)
    }

    private fun fetchArray(
        urlStr: String,
        songLang: String?,
        cleanAlbum: String
    ): List<OnlineLyricCandidate> {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 8000
                setRequestProperty("User-Agent", "AppleMusicOffline/1.0 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return emptyList()
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val arr = JSONArray(body)
            val normAlbum = cleanAlbum.lowercase().replace(Regex("""[^a-z0-9]"""), "")
            val list = mutableListOf<OnlineLyricCandidate>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                if (synced == null && plain == null) continue
                val sample = (synced ?: plain).orEmpty()
                val trackName = obj.optString("trackName", "Unknown")
                val artistName = obj.optString("artistName", "Unknown")
                val albumName = obj.optString("albumName", "")
                val scriptLang = detectScriptLanguage(sample)
                val metaText = "$trackName $albumName $artistName".lowercase()
                val candAlbumNorm = albumName.lowercase().replace(Regex("""[^a-z0-9]"""), "")
                val albumMatches = normAlbum.length >= 3 && (candAlbumNorm.contains(normAlbum) || normAlbum.contains(candAlbumNorm))

                val langInMeta = KNOWN_LANGUAGES.firstOrNull {
                    Regex("""\b${it.lowercase()}\b""").containsMatchIn(metaText)
                }
                val resolvedLang = scriptLang ?: langInMeta ?: "English/Latin"
                val matchesSongLang = when {
                    songLang == null -> true
                    scriptLang != null -> sameLanguageFamily(scriptLang, songLang)
                    langInMeta != null -> langInMeta.equals(songLang, ignoreCase = true)
                    else -> albumMatches
                }
                val scriptMismatch = when {
                    songLang == null -> false
                    scriptLang != null -> !sameLanguageFamily(scriptLang, songLang)
                    langInMeta != null -> !langInMeta.equals(songLang, ignoreCase = true)
                    else -> false
                }

                list.add(
                    OnlineLyricCandidate(
                        id = obj.optLong("id", i.toLong()),
                        trackName = trackName,
                        artistName = artistName,
                        albumName = albumName,
                        durationSec = obj.optDouble("duration", 0.0).toInt(),
                        syncedLyrics = synced,
                        plainLyrics = plain,
                        isEnglishOrLatin = !containsIndicScript(sample) && !containsHeavyNonLatin(sample),
                        detectedLanguage = resolvedLang,
                        matchesSongLanguage = matchesSongLang,
                        scriptMismatch = scriptMismatch
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun sameLanguageFamily(scriptLang: String, songLang: String): Boolean {
        if (scriptLang.equals(songLang, ignoreCase = true)) return true
        // Devanagari script is shared by Hindi & Marathi
        return scriptLang == "Hindi" && songLang.equals("Marathi", ignoreCase = true)
    }

    private fun cleanQuery(raw: String): String {
        var s = raw
        s = s.replace(Regex("""\[[^\]]*\]"""), " ")
        s = s.replace(Regex("""\([^)]*(lyric|video|audio|official|from|320|128|hq|hd|extended|tamil|telugu|hindi|malayalam|kannada|version|mix|status)[^)]*\)""", RegexOption.IGNORE_CASE), " ")
        for (p in junkPatterns) s = p.replace(s, " ")
        return s.replace(Regex("""[-_|]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanArtist(raw: String): String {
        val cleaned = cleanQuery(raw)
        return cleaned.split(",", "&", "/", "feat.", "ft.", ignoreCase = true)
            .firstOrNull()?.trim().orEmpty()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun containsTamil(text: String): Boolean = text.any { it in '\u0B80'..'\u0BFF' }
    fun containsTelugu(text: String): Boolean = text.any { it in '\u0C00'..'\u0C7F' }
    fun containsKannada(text: String): Boolean = text.any { it in '\u0C80'..'\u0CFF' }
    fun containsMalayalam(text: String): Boolean = text.any { it in '\u0D00'..'\u0D7F' }
    fun containsDevanagari(text: String): Boolean = text.any { it in '\u0900'..'\u097F' }
    fun containsBengali(text: String): Boolean = text.any { it in '\u0980'..'\u09FF' }
    fun containsGurmukhi(text: String): Boolean = text.any { it in '\u0A00'..'\u0A7F' }

    fun containsIndicScript(text: String): Boolean =
        containsTelugu(text) || containsTamil(text) || containsMalayalam(text) ||
            containsKannada(text) || containsDevanagari(text) || containsBengali(text) ||
            containsGurmukhi(text)

    fun detectScriptLanguage(text: String): String? {
        val counts = listOf(
            "Telugu" to text.count { it in '\u0C00'..'\u0C7F' },
            "Tamil" to text.count { it in '\u0B80'..'\u0BFF' },
            "Malayalam" to text.count { it in '\u0D00'..'\u0D7F' },
            "Kannada" to text.count { it in '\u0C80'..'\u0CFF' },
            "Hindi" to text.count { it in '\u0900'..'\u097F' },
            "Bengali" to text.count { it in '\u0980'..'\u09FF' },
            "Punjabi" to text.count { it in '\u0A00'..'\u0A7F' }
        )
        val best = counts.maxByOrNull { it.second } ?: return null
        return if (best.second >= 6) best.first else null
    }

    private fun containsHeavyNonLatin(text: String): Boolean {
        val letters = text.count { it.isLetter() }
        if (letters == 0) return false
        val nonLatin = text.count { it.isLetter() && it.code > 0x024F }
        return nonLatin.toFloat() / letters > 0.25f
    }

    /**
     * Converts Telugu, Tamil, Malayalam, Kannada, Hindi/Devanagari, Bengali, or Punjabi script
     * into readable ENGLISH letters (romanized phonetic spelling of the original language words —
     * e.g., Telugu song -> English-letter Telugu lyrics!) while leaving LRC `[mm:ss.xx]` timestamps untouched.
     */
    fun transliterateIndicToEnglish(input: String): String {
        val out = StringBuilder(input.length + input.length / 4)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val next = input.getOrNull(i + 1)
            val consumed = when {
                ch in '\u0B80'..'\u0BFF' -> emitIndic(out, ch, next, TAMIL_VOWELS, TAMIL_CONSONANTS, TAMIL_MATRAS, '\u0BCD', emptyMap())
                ch in '\u0C00'..'\u0C7F' -> emitIndic(out, ch, next, TELUGU_VOWELS, TELUGU_CONSONANTS, TELUGU_MATRAS, '\u0C4D', TELUGU_SIGNS)
                ch in '\u0C80'..'\u0CFF' -> emitIndic(out, ch, next, KANNADA_VOWELS, KANNADA_CONSONANTS, KANNADA_MATRAS, '\u0CCD', KANNADA_SIGNS)
                ch in '\u0D00'..'\u0D7F' -> emitIndic(out, ch, next, MALAYALAM_VOWELS, MALAYALAM_CONSONANTS, MALAYALAM_MATRAS, '\u0D4D', MALAYALAM_SIGNS)
                ch in '\u0900'..'\u097F' -> emitIndic(out, ch, next, DEVA_VOWELS, DEVA_CONSONANTS, DEVA_MATRAS, '\u094D', DEVA_SIGNS, suppressFinalSchwa = isWordEnd(input, i + 1))
                ch in '\u0980'..'\u09FF' -> emitIndic(out, ch, next, BENGALI_VOWELS, BENGALI_CONSONANTS, BENGALI_MATRAS, '\u09CD', BENGALI_SIGNS)
                ch in '\u0A00'..'\u0A7F' -> emitIndic(out, ch, next, GURMUKHI_VOWELS, GURMUKHI_CONSONANTS, GURMUKHI_MATRAS, '\u0A4D', GURMUKHI_SIGNS, suppressFinalSchwa = isWordEnd(input, i + 1))
                else -> { out.append(ch); 1 }
            }
            i += consumed
        }
        return out.toString()
    }

    fun transliterateTamilToEnglish(input: String): String = transliterateIndicToEnglish(input)

    private fun isWordEnd(s: String, idx: Int): Boolean {
        val nxt = s.getOrNull(idx) ?: return true
        return !nxt.isLetterOrDigit() && nxt !in '\u0900'..'\u0DFF'
    }

    private fun emitIndic(
        out: StringBuilder,
        ch: Char,
        next: Char?,
        vowels: Map<Char, String>,
        consonants: Map<Char, String>,
        matras: Map<Char, String>,
        virama: Char,
        signs: Map<Char, String>,
        suppressFinalSchwa: Boolean = false
    ): Int {
        val c = consonants[ch]
        if (c != null) {
            out.append(c)
            return when {
                next == virama -> 2
                next != null && matras.containsKey(next) -> {
                    out.append(matras[next])
                    2
                }
                suppressFinalSchwa -> 1
                else -> {
                    out.append('a')
                    1
                }
            }
        }
        vowels[ch]?.let { out.append(it); return 1 }
        signs[ch]?.let { out.append(it); return 1 }
        matras[ch]?.let { out.append(it); return 1 }
        if (ch == virama) return 1
        out.append(ch)
        return 1
    }

    // --- Tamil ---
    private val TAMIL_VOWELS = mapOf(
        'அ' to "a", 'ஆ' to "aa", 'இ' to "i", 'ஈ' to "ee",
        'உ' to "u", 'ஊ' to "oo", 'எ' to "e", 'ஏ' to "ae",
        'ஐ' to "ai", 'ஒ' to "o", 'ஓ' to "oo", 'ஔ' to "au", 'ஃ' to "h"
    )
    private val TAMIL_CONSONANTS = mapOf(
        'க' to "k", 'ங' to "ng", 'ச' to "s", 'ஞ' to "nj",
        'ட' to "t", 'ண' to "n", 'த' to "th", 'ந' to "n",
        'ப' to "p", 'ம' to "m", 'ய' to "y", 'ர' to "r",
        'ல' to "l", 'வ' to "v", 'ழ' to "zh", 'ள' to "l",
        'ற' to "r", 'ன' to "n", 'ஜ' to "j", 'ஷ' to "sh",
        'ஸ' to "s", 'ஹ' to "h"
    )
    private val TAMIL_MATRAS = mapOf(
        'ா' to "aa", 'ி' to "i", 'ீ' to "ee", 'ு' to "u",
        'ூ' to "oo", 'ெ' to "e", 'ே' to "ae", 'ை' to "ai",
        'ொ' to "o", 'ோ' to "oo", 'ௌ' to "au"
    )

    // --- Telugu (English-letter Telugu words!) ---
    private val TELUGU_VOWELS = mapOf(
        'అ' to "a", 'ఆ' to "aa", 'ఇ' to "i", 'ఈ' to "ee",
        'ఉ' to "u", 'ఊ' to "oo", 'ఋ' to "ru", 'ఎ' to "e",
        'ఏ' to "ae", 'ఐ' to "ai", 'ఒ' to "o", 'ఓ' to "oo", 'ఔ' to "au"
    )
    private val TELUGU_CONSONANTS = mapOf(
        'క' to "k", 'ఖ' to "kh", 'గ' to "g", 'ఘ' to "gh", 'ఙ' to "ng",
        'చ' to "ch", 'ఛ' to "chh", 'జ' to "j", 'ఝ' to "jh", 'ఞ' to "nj",
        'ట' to "t", 'ఠ' to "th", 'డ' to "d", 'ఢ' to "dh", 'ణ' to "n",
        'త' to "th", 'థ' to "thh", 'ద' to "d", 'ధ' to "dh", 'న' to "n",
        'ప' to "p", 'ఫ' to "ph", 'బ' to "b", 'భ' to "bh", 'మ' to "m",
        'య' to "y", 'ర' to "r", 'ఱ' to "r", 'ల' to "l", 'ళ' to "l",
        'వ' to "v", 'శ' to "sh", 'ష' to "sh", 'స' to "s", 'హ' to "h"
    )
    private val TELUGU_MATRAS = mapOf(
        'ా' to "aa", 'ి' to "i", 'ీ' to "ee", 'ు' to "u", 'ూ' to "oo",
        'ృ' to "ru", 'ె' to "e", 'ే' to "ae", 'ై' to "ai",
        'ొ' to "o", 'ో' to "oo", 'ౌ' to "au"
    )
    private val TELUGU_SIGNS = mapOf('ం' to "m", 'ఁ' to "n", 'ః' to "h")

    // --- Kannada ---
    private val KANNADA_VOWELS = mapOf(
        'ಅ' to "a", 'ಆ' to "aa", 'ಇ' to "i", 'ಈ' to "ee",
        'ಉ' to "u", 'ಊ' to "oo", 'ಋ' to "ru", 'ಎ' to "e",
        'ಏ' to "ae", 'ಐ' to "ai", 'ಒ' to "o", 'ಓ' to "oo", 'ಔ' to "au"
    )
    private val KANNADA_CONSONANTS = mapOf(
        'ಕ' to "k", 'ಖ' to "kh", 'ಗ' to "g", 'ಘ' to "gh", 'ಙ' to "ng",
        'ಚ' to "ch", 'ಛ' to "chh", 'ಜ' to "j", 'ಝ' to "jh", 'ಞ' to "nj",
        'ಟ' to "t", 'ಠ' to "th", 'ಡ' to "d", 'ಢ' to "dh", 'ಣ' to "n",
        'ತ' to "th", 'ಥ' to "thh", 'ದ' to "d", 'ಧ' to "dh", 'ನ' to "n",
        'ಪ' to "p", 'ಫ' to "ph", 'ಬ' to "b", 'ಭ' to "bh", 'ಮ' to "m",
        'ಯ' to "y", 'ರ' to "r", 'ಱ' to "r", 'ಲ' to "l", 'ಳ' to "l",
        'ವ' to "v", 'ಶ' to "sh", 'ಷ' to "sh", 'ಸ' to "s", 'ಹ' to "h"
    )
    private val KANNADA_MATRAS = mapOf(
        'ಾ' to "aa", 'ಿ' to "i", 'ೀ' to "ee", 'ು' to "u", 'ೂ' to "oo",
        'ೃ' to "ru", 'ೆ' to "e", 'ೇ' to "ae", 'ೈ' to "ai",
        'ೊ' to "o", 'ೋ' to "oo", 'ೌ' to "au"
    )
    private val KANNADA_SIGNS = mapOf('ಂ' to "m", 'ಃ' to "h")

    // --- Malayalam ---
    private val MALAYALAM_VOWELS = mapOf(
        'അ' to "a", 'ആ' to "aa", 'ഇ' to "i", 'ഈ' to "ee",
        'ഉ' to "u", 'ഊ' to "oo", 'ഋ' to "ru", 'എ' to "e",
        'ഏ' to "ae", 'ഐ' to "ai", 'ഒ' to "o", 'ഓ' to "oo", 'ഔ' to "au"
    )
    private val MALAYALAM_CONSONANTS = mapOf(
        'ക' to "k", 'ഖ' to "kh", 'ഗ' to "g", 'ഘ' to "gh", 'ങ' to "ng",
        'ച' to "ch", 'ഛ' to "chh", 'ജ' to "j", 'ഝ' to "jh", 'ഞ' to "nj",
        'ട' to "t", 'ഠ' to "th", 'ഡ' to "d", 'ഢ' to "dh", 'ണ' to "n",
        'ത' to "th", 'ഥ' to "thh", 'ദ' to "d", 'ധ' to "dh", 'ന' to "n",
        'പ' to "p", 'ഫ' to "ph", 'ബ' to "b", 'ഭ' to "bh", 'മ' to "m",
        'യ' to "y", 'ര' to "r", 'റ' to "r", 'ല' to "l", 'ള' to "l",
        'ഴ' to "zh", 'വ' to "v", 'ശ' to "sh", 'ഷ' to "sh", 'സ' to "s", 'ഹ' to "h",
        'ൻ' to "n", 'ർ' to "r", 'ൽ' to "l", 'ൾ' to "l", 'ൺ' to "n"
    )
    private val MALAYALAM_MATRAS = mapOf(
        'ാ' to "aa", 'ി' to "i", 'ീ' to "ee", 'ു' to "u", 'ൂ' to "oo",
        'ൃ' to "ru", 'െ' to "e", 'േ' to "ae", 'ൈ' to "ai",
        'ൊ' to "o", 'ോ' to "oo", 'ൌ' to "au", 'ൗ' to "au"
    )
    private val MALAYALAM_SIGNS = mapOf('ം' to "m", 'ഃ' to "h")

    // --- Devanagari (Hindi / Marathi) ---
    private val DEVA_VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
        'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ए' to "e",
        'ऐ' to "ai", 'ओ' to "o", 'औ' to "au"
    )
    private val DEVA_CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "nj",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z", '\u095E' to "f",
        '\u095C' to "r", '\u095D' to "rh"
    )
    private val DEVA_MATRAS = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au"
    )
    private val DEVA_SIGNS = mapOf('ं' to "n", 'ँ' to "n", 'ः' to "h", '\u093C' to "")

    // --- Bengali ---
    private val BENGALI_VOWELS = mapOf(
        'অ' to "o", 'আ' to "aa", 'ই' to "i", 'ঈ' to "ee",
        'উ' to "u", 'ঊ' to "oo", 'ঋ' to "ri", 'এ' to "e",
        'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou"
    )
    private val BENGALI_CONSONANTS = mapOf(
        'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
        'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "nj",
        'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
        'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
        'প' to "p", 'ফ' to "ph", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
        'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh",
        'স' to "s", 'হ' to "h", '\u09DC' to "r", '\u09DD' to "rh", '\u09DF' to "y"
    )
    private val BENGALI_MATRAS = mapOf(
        'া' to "aa", 'ি' to "i", 'ী' to "ee", 'ু' to "u", 'ূ' to "oo",
        'ৃ' to "ri", 'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou"
    )
    private val BENGALI_SIGNS = mapOf('ং' to "ng", 'ঁ' to "n", 'ঃ' to "h", 'ৎ' to "t", '\u09BC' to "")

    // --- Punjabi (Gurmukhi) ---
    private val GURMUKHI_VOWELS = mapOf(
        'ਅ' to "a", 'ਆ' to "aa", 'ਇ' to "i", 'ਈ' to "ee",
        'ਉ' to "u", 'ਊ' to "oo", 'ਏ' to "e", 'ਐ' to "ai", 'ਓ' to "o", 'ਔ' to "au"
    )
    private val GURMUKHI_CONSONANTS = mapOf(
        'ਕ' to "k", 'ਖ' to "kh", 'ਗ' to "g", 'ਘ' to "gh", 'ਙ' to "ng",
        'ਚ' to "ch", 'ਛ' to "chh", 'ਜ' to "j", 'ਝ' to "jh", 'ਞ' to "nj",
        'ਟ' to "t", 'ਠ' to "th", 'ਡ' to "d", 'ਢ' to "dh", 'ਣ' to "n",
        'ਤ' to "t", 'ਥ' to "th", 'ਦ' to "d", 'ਧ' to "dh", 'ਨ' to "n",
        'ਪ' to "p", 'ਫ' to "ph", 'ਬ' to "b", 'ਭ' to "bh", 'ਮ' to "m",
        'ਯ' to "y", 'ਰ' to "r", 'ਲ' to "l", 'ਵ' to "v", 'ੜ' to "r",
        'ਸ' to "s", '\u0A36' to "sh", 'ਹ' to "h"
    )
    private val GURMUKHI_MATRAS = mapOf(
        'ਾ' to "aa", 'ਿ' to "i", 'ੀ' to "ee", 'ੁ' to "u", 'ੂ' to "oo",
        'ੇ' to "e", 'ੈ' to "ai", 'ੋ' to "o", 'ੌ' to "au"
    )
    private val GURMUKHI_SIGNS = mapOf('ਂ' to "n", 'ੰ' to "n", 'ੱ' to "", 'ਃ' to "h", '\u0A3C' to "")
}
