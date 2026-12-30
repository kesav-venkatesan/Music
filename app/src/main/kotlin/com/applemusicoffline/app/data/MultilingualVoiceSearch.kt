package com.applemusicoffline.app.data

import android.content.Intent
import android.speech.RecognizerIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class VoiceLanguageOption(val label: String, val localeTag: String)

/**
 * Multilingual voice search helper:
 *  - Launches Android's system Speech Recognizer in any selected or auto language
 *    (Tamil, Telugu, Malayalam, Kannada, Hindi, English — works without RECORD_AUDIO permission!).
 *  - Converts/transliterates ANY spoken Indian or global script AND fixes rough phonetic spelling
 *    into clean, standard ENGLISH (Romanized Latin alphabet) song/movie/artist spelling via Gemini,
 *    with a built-in instant Unicode transliterator fallback when offline or without an API key.
 */
object MultilingualVoiceSearch {

    val LANGUAGE_OPTIONS = listOf(
        VoiceLanguageOption("Auto", "en-IN"),
        VoiceLanguageOption("Tamil", "ta-IN"),
        VoiceLanguageOption("Telugu", "te-IN"),
        VoiceLanguageOption("Malayalam", "ml-IN"),
        VoiceLanguageOption("Kannada", "kn-IN"),
        VoiceLanguageOption("Hindi", "hi-IN"),
        VoiceLanguageOption("English", "en-US")
    )

    fun localeForLanguageName(name: String?): String {
        val clean = name?.trim()?.lowercase().orEmpty()
        return when {
            clean.contains("tamil") -> "ta-IN"
            clean.contains("telugu") -> "te-IN"
            clean.contains("malayalam") -> "ml-IN"
            clean.contains("kannada") -> "kn-IN"
            clean.contains("hindi") -> "hi-IN"
            clean.contains("english") -> "en-US"
            else -> "en-IN"
        }
    }

    fun buildSpeechIntent(
        languageLabel: String? = null,
        preferredProfileLanguage: String? = null
    ): Intent {
        val chosen = if (!languageLabel.isNullOrBlank() && !languageLabel.equals("All", true) && !languageLabel.equals("Auto", true)) {
            localeForLanguageName(languageLabel)
        } else if (!preferredProfileLanguage.isNullOrBlank() && !preferredProfileLanguage.equals("English", true)) {
            localeForLanguageName(preferredProfileLanguage)
        } else {
            "en-IN"
        }
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, chosen)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, chosen)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                if (languageLabel.isNullOrBlank() || languageLabel.equals("All", true) || languageLabel.equals("Auto", true)) {
                    "Speak a song, movie, or artist name…"
                } else {
                    "Speak in $languageLabel (converts to English)…"
                }
            )
        }
    }

    fun extractBestSpokenText(data: Intent?): String? {
        val list = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) ?: return null
        return list.firstOrNull { it.isNotBlank() }?.trim()
    }

    /**
     * Converts any spoken text (native Tamil/Telugu/Malayalam/Kannada/Hindi script OR phonetic
     * English) into clean English/Romanized song search spelling.
     */
    suspend fun toCleanEnglishQuery(
        spokenText: String,
        geminiApiKey: String,
        selectedModel: String = SmartMetadataScanner.MODEL_AUTO,
        languageHint: String = "Auto"
    ): String = withContext(Dispatchers.IO) {
        val cleanedRaw = spokenText
            .replace(Regex("""[।.,!?"“”‘’]+$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleanedRaw.isBlank()) return@withContext ""

        val key = geminiApiKey.trim()
        if (key.isNotBlank()) {
            val aiResult = callGeminiTransliterate(
                apiKey = key,
                selectedModel = selectedModel,
                spoken = cleanedRaw,
                languageHint = languageHint
            )
            if (!aiResult.isNullOrBlank()) {
                return@withContext aiResult
            }
        }

        // Offline fallback: transliterate native Indic scripts directly into readable Latin letters
        if (hasIndicScript(cleanedRaw)) {
            transliterateIndicToLatin(cleanedRaw)
        } else {
            cleanedRaw
        }
    }

    private fun hasIndicScript(s: String): Boolean = s.any { ch ->
        ch.code in 0x0900..0x0DFF
    }

    private fun callGeminiTransliterate(
        apiKey: String,
        selectedModel: String,
        spoken: String,
        languageHint: String
    ): String? {
        val isExplicit = selectedModel.isNotBlank() && selectedModel != SmartMetadataScanner.MODEL_AUTO
        val candidates = if (isExplicit) {
            listOf(selectedModel)
        } else {
            listOf(
                "gemini-2.5-flash",
                "gemini-3.5-flash-lite",
                "gemini-3.1-flash-lite",
                "gemini-3-flash-preview",
                "gemini-2.0-flash"
            )
        }
        val prompt = """
            The user spoke a song, movie, album, actor, or music director name using voice search.
            Language hint: $languageHint
            Spoken transcript: "$spoken"

            Task:
            1. If the transcript is in Tamil, Telugu, Malayalam, Kannada, Hindi, or any non-English script, transliterate it into its OFFICIAL, widely searched ENGLISH (Romanized Latin alphabet) spelling — do NOT literally translate song titles!
            2. If it is rough/misspelled English or Tanglish/Hinglish phonetics, fix it to the exact clean official English spelling of that song, movie, album, or artist.
            3. Output ONLY the clean English search query — no quotes, no punctuation, no explanation, no extra lines.

            Examples:
            "வெண்ணிலவே வெண்ணிலவே" -> Vennilave Vennilave
            "திருடா திருடா" -> Thiruda Thiruda
            "నాటు నాటు" -> Naatu Naatu
            "तुम ही हो" -> Tum Hi Ho
            "mikle madana kamarajan" -> Michael Madana Kamarajan
            "paavala mazhli" -> Paavala Mazhai
        """.trimIndent()

        val encKey = URLEncoder.encode(apiKey, "UTF-8")
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.1)
                put("maxOutputTokens", 48)
            })
        }.toString()

        for (model in candidates) {
            val out = runCatching {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$encKey"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 5_000
                    readTimeout = 7_000
                    setRequestProperty("Content-Type", "application/json")
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    return@runCatching null
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()
                val parts = JSONObject(body)
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: return@runCatching null
                var text: String? = null
                for (i in 0 until parts.length()) {
                    val p = parts.optJSONObject(i) ?: continue
                    if (p.optBoolean("thought", false)) continue
                    val t = p.optString("text").trim()
                    if (t.isNotEmpty()) {
                        text = t
                        break
                    }
                }
                text
                    ?.lineSequence()
                    ?.firstOrNull { it.isNotBlank() }
                    ?.trim()
                    ?.trim('"', '\'', '.', '!', '?')
                    ?.takeIf { it.isNotBlank() && it.length <= 100 }
            }.getOrNull()
            if (!out.isNullOrBlank()) return out
        }
        return null
    }

    /**
     * Lightweight offline Unicode transliterator for Tamil, Devanagari (Hindi), Telugu, Malayalam & Kannada.
     */
    private fun transliterateIndicToLatin(input: String): String {
        val sb = StringBuilder(input.length * 2)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val code = ch.code
            val blockBase = when (code) {
                in 0x0900..0x097F -> 0x0900 // Devanagari (Hindi)
                in 0x0B80..0x0BFF -> 0x0B80 // Tamil
                in 0x0C00..0x0C7F -> 0x0C00 // Telugu
                in 0x0C80..0x0CFF -> 0x0C80 // Kannada
                in 0x0D00..0x0D7F -> 0x0D00 // Malayalam
                else -> -1
            }
            if (blockBase == -1) {
                sb.append(ch)
                i++
                continue
            }
            val off = code - blockBase
            val mapped = indicOffsetToLatin(off, blockBase == 0x0B80)
            val nextOff = if (i + 1 < input.length) input[i + 1].code - blockBase else -1
            val isConsonant = off in 0x15..0x39
            if (isConsonant && nextOff == 0x4D) {
                // Virama / pulli: drop inherent 'a'
                sb.append(mapped.removeSuffix("a"))
                i += 2
            } else if (isConsonant && nextOff in 0x3E..0x4C) {
                // Explicit vowel sign follows: replace inherent 'a' with vowel sign
                sb.append(mapped.removeSuffix("a"))
                sb.append(indicVowelSignToLatin(nextOff))
                i += 2
            } else {
                sb.append(mapped)
                i++
            }
        }
        return sb.toString()
            .replace(Regex("""\s+"""), " ")
            .trim()
            .split(" ")
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
    }

    private fun indicOffsetToLatin(off: Int, isTamil: Boolean): String = when (off) {
        0x02, 0x03 -> "n"
        0x05 -> "a"
        0x06 -> "aa"
        0x07 -> "i"
        0x08 -> "ee"
        0x09 -> "u"
        0x0A -> "oo"
        0x0B -> "ri"
        0x0E -> "e"
        0x0F -> "e"
        0x10 -> "ai"
        0x12 -> "o"
        0x13 -> "o"
        0x14 -> "au"
        0x15 -> "ka"
        0x16 -> "kha"
        0x17 -> "ga"
        0x18 -> "gha"
        0x19 -> "nga"
        0x1A -> "cha"
        0x1B -> "chha"
        0x1C -> "ja"
        0x1D -> "jha"
        0x1E -> "nja"
        0x1F -> "ta"
        0x20 -> "tha"
        0x21 -> "da"
        0x22 -> "dha"
        0x23 -> "na"
        0x24 -> if (isTamil) "tha" else "ta"
        0x25 -> "tha"
        0x26 -> "da"
        0x27 -> "dha"
        0x28, 0x29 -> "na"
        0x2A -> "pa"
        0x2B -> "pha"
        0x2C -> "ba"
        0x2D -> "bha"
        0x2E -> "ma"
        0x2F -> "ya"
        0x30 -> "ra"
        0x31 -> "ra"
        0x32 -> "la"
        0x33 -> "la"
        0x34 -> "zha"
        0x35 -> "va"
        0x36 -> "sha"
        0x37 -> "sha"
        0x38 -> "sa"
        0x39 -> "ha"
        0x4D -> ""
        else -> indicVowelSignToLatin(off)
    }

    private fun indicVowelSignToLatin(off: Int): String = when (off) {
        0x3E -> "a"
        0x3F -> "i"
        0x40 -> "ee"
        0x41 -> "u"
        0x42 -> "oo"
        0x43 -> "ri"
        0x46 -> "e"
        0x47 -> "e"
        0x48 -> "ai"
        0x4A -> "o"
        0x4B -> "o"
        0x4C -> "au"
        else -> ""
    }
}
