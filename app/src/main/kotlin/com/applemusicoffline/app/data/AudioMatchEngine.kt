package com.applemusicoffline.app.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class IdentityConfidence(val label: String) {
    HIGH("High Match"),
    MEDIUM("Likely Match"),
    UNCERTAIN("Check Manually"),
    LOW("Low / Alt Version")
}

data class AudioMatchScores(
    val searchRelevanceScore: Int, // 0..100: title + artist token & fuzzy similarity
    val audioQualityScore: Int,    // 0..100: actual codec/tier quality score
    val identityConfidence: IdentityConfidence,
    val shouldAutoSelect: Boolean,
    val warnings: List<String> = emptyList()
)

data class TelegramBotCandidate(
    val id: String,
    val title: String,
    val artist: String,
    val fileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val durationSec: Int,
    val chatId: Long,
    val messageId: Long,
    val tdlibFileId: Int?,          // Real TDLib file.id when message already contains audio/document
    val callbackData: ByteArray?,   // Set when result came from a bot inline keyboard button (e.g. Lossless Music Bot!)
    val botButtonText: String?,     // Exact raw button text for transparency
    val audioSpec: RealAudioSpec,
    val scores: AudioMatchScores
) {
    val isInlineButton: Boolean get() = tdlibFileId == null && callbackData != null
}

/**
 * Reliable, separated scoring engine for Telegram audio matching:
 *  1. Search relevance score (title/artist normalization, tokens, Levenshtein fuzzy similarity)
 *  2. Audio quality score (derived strictly from AudioQualityAnalyzer — never filename hype!)
 *  3. Audio identity confidence (penalizes remixes, live, karaoke, covers, slowed/reverb, compilations,
 *     and duration mismatches unless the user explicitly searched for them!)
 *
 * NEVER treats a high fuzzy match as proof that the audio is correct — uncertain matches
 * always set `shouldAutoSelect = false` so the user explicitly chooses the right candidate.
 */
object AudioMatchEngine {

    private val ALT_VERSION_MARKERS = listOf(
        "remix", "live", "karaoke", "cover", "slowed", "reverb", "lofi", "lo-fi",
        "instrumental", "acapella", "a cappella", "mashup", "tribute", "ringtone",
        "8d audio", "sped up", "nightcore", "greatest hits", "best of", "compilation",
        "non-stop", "jukebox", "unplugged"
    )

    private val NOISE_WORDS = setOf(
        "official", "audio", "video", "lyrics", "lyric", "full", "song", "hd", "hq",
        "flac", "mp3", "wav", "m4a", "lossless", "hires", "hi-res", "cd", "24bit", "16bit",
        "from", "the", "feat", "ft"
    )

    fun normalize(raw: String): String =
        raw.lowercase()
            .replace(Regex("""\[[^\]]*\]|\([^)]*\)"""), " ")
            .replace(Regex("""[^a-z0-9\s]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    fun tokenize(raw: String): Set<String> =
        normalize(raw).split(' ')
            .filter { it.length >= 2 && it !in NOISE_WORDS }
            .toSet()

    fun scoreCandidate(
        query: String,
        title: String,
        artist: String,
        fileName: String,
        audioSpec: RealAudioSpec,
        expectedDurationSec: Int? = null
    ): AudioMatchScores {
        val qLow = query.lowercase()
        val combinedRaw = "$title $artist $fileName".lowercase()
        val qTokens = tokenize(query)
        val cTitleNorm = normalize(title.ifBlank { fileName.substringBeforeLast('.') })
        val cArtistNorm = normalize(artist)
        val cTokens = tokenize("$title $artist ${fileName.substringBeforeLast('.')}")

        // 1. Search relevance score (0..100)
        val tokenOverlap = if (qTokens.isEmpty()) 0.0 else {
            qTokens.count { qt -> cTokens.any { ct -> ct == qt || fuzzySimilarity(ct, qt) >= 0.84 } }.toDouble() / qTokens.size.toDouble()
        }
        val titleFuzzy = max(
            fuzzySimilarity(normalize(query), cTitleNorm),
            fuzzySimilarity(normalize(query), normalize("$artist $title"))
        )
        val exactSubstring = if (cTitleNorm.isNotBlank() && normalize(query).contains(cTitleNorm) && cTitleNorm.length >= 4) 0.15 else 0.0
        val artistHit = if (cArtistNorm.isNotBlank() && normalize(query).contains(cArtistNorm) && cArtistNorm.length >= 3) 0.12 else 0.0
        var relevance = ((tokenOverlap * 55.0) + (titleFuzzy * 35.0) + ((exactSubstring + artistHit) * 100.0)).toInt()

        // 2. Detect unwanted alternate versions unless user asked for them
        val warnings = mutableListOf<String>()
        var penalty = 0
        for (marker in ALT_VERSION_MARKERS) {
            if (combinedRaw.contains(marker) && !qLow.contains(marker)) {
                penalty += 28
                warnings.add("Alternate version ($marker)")
            }
        }
        relevance = (relevance - penalty).coerceIn(0, 100)

        // 3. Duration consistency check when reference duration is available
        var durationMismatch = false
        if (expectedDurationSec != null && expectedDurationSec > 0 && audioSpec.durationMs > 0L) {
            val candSec = (audioSpec.durationMs / 1000L).toInt()
            val diff = abs(candSec - expectedDurationSec)
            if (diff > 25) {
                durationMismatch = true
                warnings.add("Duration differs by ${diff}s")
            } else if (diff > 10) {
                warnings.add("Duration differs slightly (${diff}s)")
            }
        }

        // 4. Separate Audio Quality Score (strictly from AudioQualityAnalyzer!)
        val qualityScore = when {
            audioSpec.tier == RealAudioTier.HI_RES_LOSSLESS && audioSpec.metadataVerified -> 98
            audioSpec.tier == RealAudioTier.CD_LOSSLESS && audioSpec.metadataVerified -> 85
            audioSpec.tier == RealAudioTier.HIGH_QUALITY_LOSSY && audioSpec.metadataVerified -> 70
            audioSpec.tier == RealAudioTier.HIGH_QUALITY_LOSSY -> 58
            audioSpec.isLosslessContainer && !audioSpec.metadataVerified -> 55 // Unverified until downloaded!
            audioSpec.bitrateKbps >= 192 -> 48
            audioSpec.bitrateKbps > 0 -> 30
            else -> 15
        }

        // 5. Separate Audio Identity Confidence (never trusts fuzzy alone for uncertain matches!)
        val confidence = when {
            warnings.any { it.startsWith("Alternate version") } || durationMismatch -> IdentityConfidence.LOW
            tokenOverlap >= 0.85 && relevance >= 82 -> IdentityConfidence.HIGH
            tokenOverlap >= 0.65 && relevance >= 65 -> IdentityConfidence.MEDIUM
            else -> IdentityConfidence.UNCERTAIN
        }

        val canAutoSelect = confidence == IdentityConfidence.HIGH && warnings.isEmpty() && audioSpec.metadataVerified
        return AudioMatchScores(
            searchRelevanceScore = relevance,
            audioQualityScore = qualityScore,
            identityConfidence = confidence,
            shouldAutoSelect = canAutoSelect,
            warnings = warnings
        )
    }

    /**
     * Detects ALL Telegram bot Hi-Res / Lossless square-box Unicode emoji characters & text tags:
     *  - Squared white-box:        🄷 (`U+1F137`), 🄻 (`U+1F13B`), 🅁 (`U+1F141`)
     *  - Negative squared box:     🅷 (`U+1F177`), 🅻 (`U+1F17B`), 🆁 (`U+1F181`)
     *  - Regional indicator boxes: 🇭 (`U+1F1ED`), 🇱 (`U+1F1F1`)
     *  - Bracket/text tags:        `[H]`, `[HR]`, `[L]`, `[FLAC]`, `[HI-RES]`, `lossless`, `flac`, `24-bit`, etc.
     * Note: `[E]` / `🅴` / `🄴` alone indicates Explicit (NOT Hi-Res!).
     */
    fun hasHiResQualityMarker(rawText: String): Boolean {
        val low = rawText.lowercase()
        val hasSquaredHOrL = rawText.contains("\uD83C\uDD37") || // 🄷 white-box H
            rawText.contains("\uD83C\uDD3B") || // 🄻 white-box L
            rawText.contains("\uD83C\uDD77") || // 🅷 dark-box H
            rawText.contains("\uD83C\uDD7B") || // 🅻 dark-box L
            rawText.contains("\uD83C\uDDED") || // 🇭 regional H
            rawText.contains("\uD83C\uDDF1") || // 🇱 regional L
            Regex("""\[(?:H|HR|L|FLAC|HI-?RES)\]|^(?:H|HR|L)\s+""", RegexOption.IGNORE_CASE).containsMatchIn(rawText.trim())
        if (hasSquaredHOrL) return true
        return low.contains("lossless") || low.contains("hi-res") || low.contains("hires") ||
            low.contains("flac") || low.contains("wav") || low.contains("wavpack") ||
            low.contains("alac") || low.contains("aiff") || low.contains("dsd") ||
            low.contains("dsf") || low.contains("dff") || low.contains("96khz") ||
            low.contains("192khz") || low.contains("24-bit") || low.contains("24bit") ||
            low.contains("16-bit") || low.contains("16bit") ||
            Regex("""\b(?:aif|wv)\b""", RegexOption.IGNORE_CASE).containsMatchIn(low)
    }

    /**
     * Parses inline keyboard button text from both bot styles:
     *  - Lossless Music Bot: `"1. Olli Belli Jelli Belli · Vijay Prakash, Javed Ali · CD lossless"`
     *  - Hi-Fi Audio Bot:    `"[H] [E] A.R. Rahman - Veera Raja Veera [05:21]"` or `"Vinyl Williams - 2026 [03:00]"`
     */
    fun parseInlineButtonLabel(rawText: String): Triple<String, String, String> {
        val cleaned = rawText.trim()
        val hasHiResBadge = hasHiResQualityMarker(cleaned)

        // Strip ALL squared-box emoji badges (H, L, E, R, M) + leading numbering + trailing [MM:SS]
        val noBadges = cleaned
            .replace(Regex("""[\uD83C][\uDD30-\uDD49\uDD70-\uDD89\uDDE6-\uDDFF]"""), " ")
            .replace("\u24C7", " ") // Ⓡ
            .replace("\u24C2", " ") // Ⓜ
            .replace(Regex("""\[(?:H|HR|E|L|R|M)\]""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""^\d+[\.\)]\s*"""), "")
            .replace(Regex("""\s*\[\d{1,2}:\d{2}\]\s*$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        // Hi-Fi Audio Bot style uses "Artist - Title"
        if (noBadges.contains(" - ") && !noBadges.contains("·")) {
            val idx = noBadges.indexOf(" - ")
            val artist = noBadges.substring(0, idx).trim()
            val title = noBadges.substring(idx + 3).trim()
            val qHint = if (hasHiResBadge) "Hi-Res" else "Standard"
            return Triple(title.ifBlank { noBadges }, artist, qHint)
        }

        // Dot-separated style uses "Title · Artist · CD lossless"
        val segments = noBadges.split(Regex("""\s*[·•|]\s*"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val title = segments.getOrNull(0) ?: noBadges
        val artist = segments.getOrNull(1)?.takeUnless { isQualityHint(it) }.orEmpty()
        val qualityHint = when {
            hasHiResBadge -> "Hi-Res"
            else -> segments.firstOrNull { isQualityHint(it) }.orEmpty()
        }
        return Triple(title, artist, qualityHint)
    }

    fun parseDurationFromButtonLabel(rawText: String): Int {
        val m = Regex("""\[(\d{1,2}):(\d{2})\]""").find(rawText) ?: return 0
        val min = m.groupValues[1].toIntOrNull() ?: return 0
        val sec = m.groupValues[2].toIntOrNull() ?: return 0
        return min * 60 + sec
    }

    private fun isQualityHint(text: String): Boolean {
        val l = text.lowercase()
        return l.contains("lossless") || l.contains("hi-res") || l.contains("hires") ||
            l.contains("flac") || l.contains("24-bit") || l.contains("24bit") ||
            l.contains("16-bit") || l.contains("kbps") || l.contains("dsd") || l.contains("mp3")
    }

    fun fuzzySimilarity(a: String, b: String): Double {
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dist = levenshtein(a.take(64), b.take(64))
        return (1.0 - dist.toDouble() / min(maxLen, 64).toDouble()).coerceIn(0.0, 1.0)
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[n]
    }
}
