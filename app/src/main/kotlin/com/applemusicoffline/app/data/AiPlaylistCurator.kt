package com.applemusicoffline.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class AiPlaylistAction { CREATE_NEW, ADD_TO_EXISTING }

data class AiCuratedPlaylistProposal(
    val id: String,
    val title: String,
    val description: String,
    val action: AiPlaylistAction,
    val existingPlaylistId: Long? = null,
    val existingPlaylistName: String? = null,
    val songs: List<Song>,
    val category: String = "Smart",
    val isApplied: Boolean = false,
    val appliedPlaylistId: Long? = null,
    val customArtworkPath: String? = null
)

data class AiPlaylistCurationResult(
    val proposals: List<AiCuratedPlaylistProposal>,
    val modelUsed: String,
    val usedCloudAi: Boolean,
    val statusNote: String? = null
)

/**
 * Best-model AI Playlist Curator:
 *  - Dynamically picks the highest-capability Gemini reasoning/text model enabled on the user's
 *    API key (e.g., gemini-2.5-pro / gemini-3.8-flash / gemini-4-hydrogen / gemini-3.6-flash ...),
 *    respecting an explicit user selection if chosen.
 *  - Understands Indian & global movie soundtracks, actors/stars ("Vijay Hits", "Dhanush Hits",
 *    "Rashmika Mandanna Hits"), composers ("A.R. Rahman Classics", "Anirudh Hits"), moods &
 *    activities ("Love & Romance", "Gym & Workout", "Mass & Kuthu", "Sad & Heartbreak",
 *    "Chill & Night Drive"), and eras ("90s Vibes").
 *  - Checks ALL existing playlists first and returns `ADD_TO_EXISTING` whenever new songs belong
 *    in a previously created playlist instead of duplicating it!
 *  - Falls back cleanly to a smart on-device heuristic curator if no Gemini key is set or offline.
 */
object AiPlaylistCurator {

    private val BEST_MODEL_PRIORITY = listOf(
        "gemini-2.5-pro",
        "gemini-4-hydrogen",
        "gemini-3.8-flash",
        "gemini-3.6-flash",
        "gemini-2.5-flash",
        "gemini-3-flash-preview",
        "gemini-3.5-flash-lite",
        "gemini-3.1-flash-lite",
        "gemini-helium"
    )

    private fun scoreModelForCuration(model: String): Int {
        val m = model.lowercase()
        val exactIdx = BEST_MODEL_PRIORITY.indexOf(m)
        var score = if (exactIdx >= 0) 200 - exactIdx * 10 else 50
        if (m.contains("pro")) score += 45
        if (m.contains("hydrogen")) score += 35
        if (m.contains("3.8") || m.contains("3.6")) score += 25
        if (m.contains("2.5-flash")) score += 20
        if (m.contains("lite")) score -= 25
        if (m.contains("tts") || m.contains("image") || m.contains("embedding") || m.contains("imagen") || m.contains("veo")) {
            score -= 500
        }
        return score
    }

    suspend fun curatePlaylists(
        allSongs: List<Song>,
        existingPlaylists: List<Playlist>,
        geminiApiKey: String,
        selectedModel: String = SmartMetadataScanner.MODEL_AUTO
    ): AiPlaylistCurationResult = withContext(Dispatchers.IO) {
        val dedupedSongs = MusicRepository.deduplicateByPriority(allSongs)
        if (dedupedSongs.size < 2) {
            return@withContext AiPlaylistCurationResult(
                proposals = emptyList(),
                modelUsed = "None",
                usedCloudAi = false,
                statusNote = "Add at least 2 songs to create AI playlists."
            )
        }

        val songById = dedupedSongs.associateBy { it.id }
        val userPlaylists = existingPlaylists.filter { !it.isSmart || it.songs.isNotEmpty() }

        val cleanKey = geminiApiKey.trim()
        if (cleanKey.isBlank()) {
            val local = buildOnDeviceFallback(dedupedSongs, userPlaylists)
            return@withContext AiPlaylistCurationResult(
                proposals = local,
                modelUsed = "On-Device AI",
                usedCloudAi = false,
                statusNote = "Add a Gemini API key in Settings for smarter movie, star & mood curation."
            )
        }

        // Build ordered model list prioritizing the smartest model enabled on this key
        val isExplicit = selectedModel.isNotBlank() && selectedModel != SmartMetadataScanner.MODEL_AUTO
        val modelsToTry = if (isExplicit) {
            listOf(selectedModel)
        } else {
            val live = runCatching { SmartMetadataScanner.fetchLiveGeminiModels(cleanKey) }
                .getOrDefault(emptyList())
                .filter { m ->
                    val ml = m.lowercase()
                    !ml.contains("embedding") && !ml.contains("imagen") && !ml.contains("veo") && !ml.contains("tts") && !ml.contains("audio-only")
                }
            (live + BEST_MODEL_PRIORITY + SmartMetadataScanner.FREE_GEMINI_MODELS)
                .distinct()
                .sortedByDescending { scoreModelForCuration(it) }
                .take(6)
        }

        // Prioritize local & most-played songs up to 420 compact rows so prompt fits comfortably
        val promptSongs = dedupedSongs
            .sortedWith(
                compareByDescending<Song> { !it.isCloudStream }
                    .thenByDescending { it.playCount }
                    .thenByDescending { it.year }
            )
            .take(420)

        val prompt = buildCurationPrompt(promptSongs, userPlaylists)
        var lastError: String? = null

        for (model in modelsToTry) {
            val rawOutcome = callGeminiTextJson(cleanKey, model, prompt)
            val jsonText = rawOutcome.first
            if (jsonText.isNullOrBlank()) {
                lastError = rawOutcome.second
                continue
            }

            val parsed = parseProposalsFromJson(jsonText, songById, userPlaylists)
            if (parsed.isNotEmpty()) {
                return@withContext AiPlaylistCurationResult(
                    proposals = parsed,
                    modelUsed = model,
                    usedCloudAi = true,
                    statusNote = "Curated ${parsed.size} smart playlist updates with $model"
                )
            } else {
                lastError = "No valid playlist groups returned by $model"
            }
        }

        // Graceful fallback so user ALWAYS gets useful results even during rate limits
        val fallback = buildOnDeviceFallback(dedupedSongs, userPlaylists)
        AiPlaylistCurationResult(
            proposals = fallback,
            modelUsed = "On-Device Fallback",
            usedCloudAi = false,
            statusNote = lastError ?: "Cloud AI busy — showing on-device playlist suggestions."
        )
    }

    /**
     * Natural-language AI playlist creator:
     * Understands requests like "Create 80s playlist", "Create 90s playlist",
     * "Create Ajith playlist", "Vignesh Shivan hits", "Sad heartbreak songs",
     * "Add more Vijay songs to Vijay Hits", etc.
     */
    suspend fun curateFromPrompt(
        userPrompt: String,
        allSongs: List<Song>,
        existingPlaylists: List<Playlist>,
        geminiApiKey: String,
        selectedModel: String = SmartMetadataScanner.MODEL_AUTO
    ): AiPlaylistCurationResult = withContext(Dispatchers.IO) {
        val rawReq = userPrompt.trim()
        if (rawReq.isBlank()) {
            return@withContext AiPlaylistCurationResult(
                proposals = emptyList(),
                modelUsed = "None",
                usedCloudAi = false,
                statusNote = "Type a playlist request, e.g. \"Create 80s playlist\"."
            )
        }
        val dedupedSongs = MusicRepository.deduplicateByPriority(allSongs)
        if (dedupedSongs.isEmpty()) {
            return@withContext AiPlaylistCurationResult(
                proposals = emptyList(),
                modelUsed = "None",
                usedCloudAi = false,
                statusNote = "No songs found in your library yet."
            )
        }

        val songById = dedupedSongs.associateBy { it.id }
        val userPlaylists = existingPlaylists.filter { !it.isSmart || it.songs.isNotEmpty() }
        val cleanKey = geminiApiKey.trim()

        if (cleanKey.isNotBlank()) {
            val isExplicit = selectedModel.isNotBlank() && selectedModel != SmartMetadataScanner.MODEL_AUTO
            val modelsToTry = if (isExplicit) {
                listOf(selectedModel)
            } else {
                val live = runCatching { SmartMetadataScanner.fetchLiveGeminiModels(cleanKey) }
                    .getOrDefault(emptyList())
                    .filter { m ->
                        val ml = m.lowercase()
                        !ml.contains("embedding") && !ml.contains("imagen") && !ml.contains("veo") && !ml.contains("tts") && !ml.contains("audio-only")
                    }
                (live + BEST_MODEL_PRIORITY + SmartMetadataScanner.FREE_GEMINI_MODELS)
                    .distinct()
                    .sortedByDescending { scoreModelForCuration(it) }
                    .take(5)
            }

            val promptSongs = dedupedSongs
                .sortedWith(
                    compareByDescending<Song> { !it.isCloudStream }
                        .thenByDescending { it.playCount }
                        .thenByDescending { it.year }
                )
                .take(450)

            val promptText = buildSinglePromptCurationPrompt(rawReq, promptSongs, userPlaylists)
            var lastError: String? = null
            for (model in modelsToTry) {
                val (jsonText, err) = callGeminiTextJson(cleanKey, model, promptText)
                if (jsonText.isNullOrBlank()) {
                    lastError = err
                    continue
                }
                val parsed = parseProposalsFromJson(jsonText, songById, userPlaylists, allowSingleSong = true)
                if (parsed.isNotEmpty()) {
                    val chosen = parsed.first()
                    return@withContext AiPlaylistCurationResult(
                        proposals = listOf(chosen),
                        modelUsed = model,
                        usedCloudAi = true,
                        statusNote = "Created \"${chosen.title}\" (${chosen.songs.size} songs) with $model"
                    )
                } else {
                    lastError = "No matching songs found for \"$rawReq\" in your library"
                }
            }

            // Fall through to on-device smart matcher if Gemini had no hits or failed
            val local = buildPromptFallback(rawReq, dedupedSongs, userPlaylists)
            return@withContext AiPlaylistCurationResult(
                proposals = local,
                modelUsed = "On-Device AI",
                usedCloudAi = false,
                statusNote = if (local.isNotEmpty()) {
                    "Matched \"${local.first().title}\" (${local.first().songs.size} songs)"
                } else {
                    lastError ?: "No matching songs found for \"$rawReq\""
                }
            )
        }

        val local = buildPromptFallback(rawReq, dedupedSongs, userPlaylists)
        AiPlaylistCurationResult(
            proposals = local,
            modelUsed = "On-Device AI",
            usedCloudAi = false,
            statusNote = if (local.isNotEmpty()) {
                "Matched \"${local.first().title}\" (${local.first().songs.size} songs) offline"
            } else {
                "No local songs matched \"$rawReq\". Add a Gemini key in Settings for actor/movie recognition."
            }
        )
    }

    private fun buildSinglePromptCurationPrompt(
        userRequest: String,
        songs: List<Song>,
        existingPlaylists: List<Playlist>
    ): String {
        val sb = StringBuilder(songs.size * 64 + 1800)
        sb.appendLine("You are an expert music library curator specializing in Indian cinema (Tamil, Telugu, Malayalam, Kannada, Hindi) and global music.")
        sb.appendLine("The user gave you this EXACT playlist request:")
        sb.appendLine("USER REQUEST: \"$userRequest\"")
        sb.appendLine()
        sb.appendLine("INSTRUCTIONS:")
        sb.appendLine("1. Understand EXACTLY what the user wants (decade/era like 80s or 90s or 2000s, actor/star like Ajith, Vijay, Dhanush, Vignesh Shivan, composer like Ilaiyaraaja, A.R. Rahman, singer, mood like Love & Romance, Sad & Heartbreak, Gym & Workout, Mass & Kuthu, movie, language, or adding songs to an existing playlist).")
        sb.appendLine("2. Use your REAL-WORLD knowledge of movies, release years, actors, directors, lyricists, composers, and moods — do NOT rely only on metadata text! For example, if the user asks for \"Ajith playlist\", include all songs from Ajith Kumar movies even if \"Ajith\" is not in the metadata. If the user asks for \"80s playlist\", include genuine 1980–1989 songs even if year is missing.")
        sb.appendLine("3. Choose a clean, Apple Music–style playlist title (examples: \"80s Vibes\", \"90s Vibes\", \"Ajith Hits\", \"Vijay Hits\", \"Ilaiyaraaja Hits\", \"Dhanush Hits\", \"Vignesh Shivan Hits\", \"Love & Romance\", \"Sad & Heartbreak\"). NO \"AI\" prefix!")
        sb.appendLine("4. If an EXISTING PLAYLIST clearly matches this request, set action = \"ADD_TO_EXISTING\" with its exact existingPlaylistId and return ONLY songs NOT already in it. Otherwise set action = \"CREATE_NEW\".")
        sb.appendLine("5. Only include REAL songIds from the SONGS list below. Return exactly 1 playlist object in \"playlists\".")
        sb.appendLine()
        sb.appendLine("EXISTING PLAYLISTS (playlistId|name|songIds):")
        if (existingPlaylists.isEmpty()) {
            sb.appendLine("(none)")
        } else {
            for (p in existingPlaylists.take(40)) {
                sb.appendLine("${p.id}|${p.name.replace('|', ' ')}|${p.songIds.take(120).joinToString(",")}")
            }
        }
        sb.appendLine()
        sb.appendLine("SONGS (id|title|artist|album|year|genre):")
        for (s in songs) {
            sb.append(s.id).append('|')
                .append(s.title.replace('|', ' ')).append('|')
                .append(s.artist.replace('|', ' ')).append('|')
                .append(s.album.replace('|', ' ')).append('|')
                .append(if (s.year > 0) s.year else "").append('|')
                .append(s.genre.replace('|', ' '))
                .append('\n')
        }
        sb.appendLine()
        sb.appendLine("Respond ONLY with valid JSON:")
        sb.appendLine(
            """
            {
              "playlists": [
                {
                  "title": "Ajith Hits",
                  "description": "Best songs from Ajith Kumar movies",
                  "category": "Actor Hits",
                  "action": "CREATE_NEW",
                  "existingPlaylistId": null,
                  "songIds": [101, 102]
                }
              ]
            }
            """.trimIndent()
        )
        return sb.toString()
    }

    private fun buildPromptFallback(
        userRequest: String,
        songs: List<Song>,
        existingPlaylists: List<Playlist>
    ): List<AiCuratedPlaylistProposal> {
        val low = userRequest.lowercase().trim()
        val decadeMatch = when {
            Regex("""\b(1960s?|60s|sixties)\b""").containsMatchIn(low) -> Triple("60s Vibes", 1960..1969, "Era")
            Regex("""\b(1970s?|70s|seventies)\b""").containsMatchIn(low) -> Triple("70s Vibes", 1970..1979, "Era")
            Regex("""\b(1980s?|80s|eighties)\b""").containsMatchIn(low) -> Triple("80s Vibes", 1980..1989, "Era")
            Regex("""\b(1990s?|90s|nineties)\b""").containsMatchIn(low) -> Triple("90s Vibes", 1990..1999, "Era")
            Regex("""\b(2000s?|00s)\b""").containsMatchIn(low) -> Triple("2000s Vibes", 2000..2009, "Era")
            Regex("""\b(2010s?|10s)\b""").containsMatchIn(low) -> Triple("2010s Vibes", 2010..2019, "Era")
            Regex("""\b(2020s?|20s)\b""").containsMatchIn(low) -> Triple("2020s Vibes", 2020..2029, "Era")
            else -> null
        }

        val (title, category, desc, matched) = when {
            decadeMatch != null -> {
                val tracks = songs.filter { it.year in decadeMatch.second }
                Quad(decadeMatch.first, decadeMatch.third, "Best songs from the ${decadeMatch.first.substringBefore(" ")}", tracks)
            }
            Regex("""\b(love|romance|romantic|kadhal|kaadhal)\b""").containsMatchIn(low) -> {
                val r = Regex("""\b(love|kadhal|kaadhal|neethane|nee|uyire|poove|munbe|unakkaga|vaseegara|romance|romantic|heart|penne|prema|ishq|pyaar|dil|anbe|kannamma)\b""", RegexOption.IGNORE_CASE)
                Quad("Love & Romance", "Mood", "Romantic melodies from your library", songs.filter { r.containsMatchIn("${it.title} ${it.genre} ${it.album}") })
            }
            Regex("""\b(sad|heartbreak|breakup|pathos|alone|cry)\b""").containsMatchIn(low) -> {
                val r = Regex("""\b(sad|pain|cry|tears|heartbreak|alone|miss|po nee|kanave|pirai|vida|enna solla|marakkuma|breakup|melancholy|pathos)\b""", RegexOption.IGNORE_CASE)
                Quad("Sad & Heartbreak", "Mood", "Emotional tracks for quiet moments", songs.filter { r.containsMatchIn("${it.title} ${it.genre} ${it.album}") })
            }
            Regex("""\b(gym|workout|fitness|beast|mass|kuthu)\b""").containsMatchIn(low) -> {
                val r = Regex("""\b(gym|workout|beast|power|mass|kuthu|fire|rage|verithanam|vaathi|badass|hukum|naa ready|aalaporan|mersal|party|dance|rock|bass|beat|energy|thunder|rise|run)\b""", RegexOption.IGNORE_CASE)
                Quad(
                    if (low.contains("mass") || low.contains("kuthu")) "Mass & Kuthu" else "Gym & Workout",
                    "Activity",
                    "High-energy tracks from your library",
                    songs.filter { r.containsMatchIn("${it.title} ${it.genre} ${it.album}") }
                )
            }
            else -> {
                val cleaned = userRequest
                    .replace(Regex("""\b(create|make|build|generate|give me|please|add|new|a|an|the|my|playlist|songs?|hits?|for|of|with|about|related|to)\b""", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                val displayName = cleaned.split(" ").filter { it.isNotBlank() }
                    .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
                    .ifBlank { userRequest.trim() }
                val tokens = cleaned.lowercase().split(" ").filter { it.length >= 3 }
                val hits = if (tokens.isNotEmpty()) {
                    songs.filter { s ->
                        val hay = "${s.title} ${s.artist} ${s.albumArtist} ${s.album} ${s.displayName} ${s.genre}".lowercase()
                        tokens.all { hay.contains(it) } || (tokens.size > 1 && tokens.any { hay.contains(it) })
                    }
                } else emptyList()
                val finalTitle = if (displayName.lowercase().endsWith("hits") || displayName.lowercase().endsWith("vibes") || displayName.lowercase().endsWith("music")) {
                    displayName
                } else "$displayName Hits"
                Quad(finalTitle, "Custom", "Songs matching \"$displayName\"", hits)
            }
        }

        if (matched.isEmpty()) return emptyList()
        val uniq = matched.distinctBy { it.id }
        val existingByNorm = existingPlaylists.associateBy { LibraryOrganizerAi.normalizeText(it.name) }
        val existing = existingByNorm[LibraryOrganizerAi.normalizeText(title)]
        return if (existing != null) {
            val newOnly = uniq.filterNot { it.id in existing.songIds.toSet() }
            if (newOnly.isEmpty()) emptyList() else listOf(
                AiCuratedPlaylistProposal(
                    id = "prompt_add_${existing.id}",
                    title = existing.name,
                    description = "Add ${newOnly.size} matching songs to \"${existing.name}\"",
                    action = AiPlaylistAction.ADD_TO_EXISTING,
                    existingPlaylistId = existing.id,
                    existingPlaylistName = existing.name,
                    songs = newOnly,
                    category = category
                )
            )
        } else {
            listOf(
                AiCuratedPlaylistProposal(
                    id = "prompt_new_${LibraryOrganizerAi.normalizeText(title)}",
                    title = title,
                    description = desc,
                    action = AiPlaylistAction.CREATE_NEW,
                    songs = uniq,
                    category = category
                )
            )
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun buildCurationPrompt(songs: List<Song>, existingPlaylists: List<Playlist>): String {
        val sb = StringBuilder(songs.size * 64 + 2200)
        sb.appendLine("You are an expert music library curator specializing in Indian cinema (Tamil, Telugu, Malayalam, Kannada, Hindi) and global music.")
        sb.appendLine("Analyze the user's song library and existing playlists carefully.")
        sb.appendLine()
        sb.appendLine("YOUR GOALS:")
        sb.appendLine("1. Identify songs by famous MOVIE STARS / ACTORS / ACTRESSES (using your real-world knowledge of which actor starred in each movie!) and group them into crisp hit playlists like \"Vijay Hits\", \"Ajith Hits\", \"Suriya Hits\", \"Dhanush Hits\", \"Rajinikanth Hits\", \"Vikram Hits\", \"Allu Arjun Hits\", \"Mahesh Babu Hits\", \"Shah Rukh Khan Hits\", etc. ONLY create a star playlist when at least 2 songs in the library belong to that star.")
        sb.appendLine("2. Identify famous MUSIC DIRECTORS / COMPOSERS (e.g., \"A.R. Rahman Classics\", \"Anirudh Hits\", \"Ilaiyaraaja Evergreen\", \"Yuvan Shankar Raja Hits\", \"Harris Jayaraj Melodies\", \"Devi Sri Prasad Beats\") when at least 3 songs belong to them.")
        sb.appendLine("3. Separate songs accurately by MOOD & ACTIVITY:")
        sb.appendLine("   - \"Love & Romance\" (melodious romantic/love songs)")
        sb.appendLine("   - \"Gym & Workout\" (high-energy, fast beat, motivational, mass, adrenaline tracks suitable for workout)")
        sb.appendLine("   - \"Mass & Kuthu\" (dance, party, kuthu, celebration tracks)")
        sb.appendLine("   - \"Sad & Heartbreak\" (emotional, pathos, breakup songs)")
        sb.appendLine("   - \"Chill & Night Drive\" (calm, acoustic, late-night vibe songs)")
        sb.appendLine("   - \"90s Vibes\" / era playlists if enough songs exist.")
        sb.appendLine("4. CRITICAL — REUSE EXISTING PLAYLISTS FIRST:")
        sb.appendLine("   Check the EXISTING PLAYLISTS list below. If songs clearly belong to an existing playlist (for example, new Vijay songs when a \"Vijay\" or \"Vijay Hits\" playlist already exists, or workout songs when \"Gym\" exists, or romantic songs when \"Love\" exists), set action = \"ADD_TO_EXISTING\", include its exact existingPlaylistId, and list ONLY the songs NOT already inside that playlist!")
        sb.appendLine("   Do NOT create a duplicate playlist if a matching existing playlist already exists.")
        sb.appendLine("5. Only use REAL song IDs from the SONGS list below. Never invent IDs or titles.")
        sb.appendLine("6. Keep playlist titles clean, Apple Music style (no \"AI\" prefix!).")
        sb.appendLine("7. Return between 4 and 14 high-value proposals total, sorted by usefulness.")
        sb.appendLine()
        sb.appendLine("EXISTING PLAYLISTS (playlistId|name|songIds):")
        if (existingPlaylists.isEmpty()) {
            sb.appendLine("(none)")
        } else {
            for (p in existingPlaylists.take(40)) {
                val idsPreview = p.songIds.take(120).joinToString(",")
                sb.appendLine("${p.id}|${p.name.replace('|', ' ')}|$idsPreview")
            }
        }
        sb.appendLine()
        sb.appendLine("SONGS (id|title|artist|album|year|genre):")
        for (s in songs) {
            sb.append(s.id).append('|')
                .append(s.title.replace('|', ' ')).append('|')
                .append(s.artist.replace('|', ' ')).append('|')
                .append(s.album.replace('|', ' ')).append('|')
                .append(if (s.year > 0) s.year else "").append('|')
                .append(s.genre.replace('|', ' '))
                .append('\n')
        }
        sb.appendLine()
        sb.appendLine("Respond ONLY with valid JSON matching this exact schema:")
        sb.appendLine(
            """
            {
              "playlists": [
                {
                  "title": "Vijay Hits",
                  "description": "High-energy and hit songs from Thalapathy Vijay movies",
                  "category": "Actor Hits",
                  "action": "CREATE_NEW",
                  "existingPlaylistId": null,
                  "songIds": [101, 102, 103]
                }
              ]
            }
            """.trimIndent()
        )
        sb.appendLine("Allowed action values: \"CREATE_NEW\" or \"ADD_TO_EXISTING\".")
        return sb.toString()
    }

    private fun callGeminiTextJson(apiKey: String, model: String, prompt: String): Pair<String?, String?> {
        return runCatching {
            val encKey = URLEncoder.encode(apiKey, "UTF-8")
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$encKey"
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                }))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.25)
                    put("responseMimeType", "application/json")
                })
            }.toString()

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 12_000
                readTimeout = 75_000
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                conn.disconnect()
                val apiMsg = runCatching { JSONObject(errBody).optJSONObject("error")?.optString("message") }.getOrNull()
                return@runCatching null to "[$model HTTP $code] ${apiMsg ?: errBody.take(120)}"
            }
            val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val partsArr = JSONObject(resp)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return@runCatching null to "Empty AI response from $model"

            // Reasoning models may put {"thought": true} in parts[0]; pick the real non-thought JSON part!
            var bestText: String? = null
            for (i in 0 until partsArr.length()) {
                val p = partsArr.optJSONObject(i) ?: continue
                if (p.optBoolean("thought", false)) continue
                val txt = p.optString("text").trim()
                if (txt.isNotEmpty() && txt.contains('{')) {
                    bestText = txt
                }
            }
            if (bestText == null) {
                // Last resort: check any part containing JSON
                for (i in 0 until partsArr.length()) {
                    val txt = partsArr.optJSONObject(i)?.optString("text")?.trim().orEmpty()
                    if (txt.contains('{')) bestText = txt
                }
            }
            bestText to if (bestText == null) "No JSON text from $model" else null
        }.getOrElse { ex -> null to "${ex.message}" }
    }

    private fun parseProposalsFromJson(
        rawJson: String,
        songById: Map<Long, Song>,
        existingPlaylists: List<Playlist>,
        allowSingleSong: Boolean = false
    ): List<AiCuratedPlaylistProposal> {
        val cleaned = rawJson
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()

        val root = runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("playlists") ?: return emptyList()
        val existingById = existingPlaylists.associateBy { it.id }
        val existingByNormName = existingPlaylists.associateBy { LibraryOrganizerAi.normalizeText(it.name) }

        val out = mutableListOf<AiCuratedPlaylistProposal>()
        val seenProposalKeys = mutableSetOf<String>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawTitle = obj.optString("title").trim()
            if (rawTitle.isBlank()) continue
            val desc = obj.optString("description").trim()
            val category = obj.optString("category", "Smart").trim().ifBlank { "Smart" }
            val idsArr = obj.optJSONArray("songIds") ?: continue

            val validSongs = mutableListOf<Song>()
            val seenIds = mutableSetOf<Long>()
            for (j in 0 until idsArr.length()) {
                val sid = idsArr.optLong(j, -1L)
                val song = songById[sid] ?: continue
                if (seenIds.add(sid)) validSongs.add(song)
            }
            if (validSongs.isEmpty()) continue

            val reqAction = obj.optString("action", "CREATE_NEW").uppercase()
            val reqExistingId = if (obj.isNull("existingPlaylistId")) null else obj.optLong("existingPlaylistId", -1L).takeIf { it > 0L }

            // Match existing playlist either by explicit ID or normalized title (prevents duplicates!)
            val matchedExisting = reqExistingId?.let { existingById[it] }
                ?: existingByNormName[LibraryOrganizerAi.normalizeText(rawTitle)]

            if (matchedExisting != null) {
                val existingSongSet = matchedExisting.songIds.toSet()
                val newSongsOnly = validSongs.filterNot { it.id in existingSongSet }
                if (newSongsOnly.isEmpty()) continue
                val key = "add_${matchedExisting.id}"
                if (!seenProposalKeys.add(key)) continue
                out.add(
                    AiCuratedPlaylistProposal(
                        id = key,
                        title = matchedExisting.name,
                        description = desc.ifBlank { "Add ${newSongsOnly.size} related songs to \"${matchedExisting.name}\"" },
                        action = AiPlaylistAction.ADD_TO_EXISTING,
                        existingPlaylistId = matchedExisting.id,
                        existingPlaylistName = matchedExisting.name,
                        songs = newSongsOnly,
                        category = category
                    )
                )
            } else if (reqAction == "CREATE_NEW" || validSongs.size >= if (allowSingleSong) 1 else 2) {
                if (validSongs.size < if (allowSingleSong) 1 else 2) continue
                val key = "new_${LibraryOrganizerAi.normalizeText(rawTitle)}"
                if (!seenProposalKeys.add(key)) continue
                out.add(
                    AiCuratedPlaylistProposal(
                        id = key,
                        title = rawTitle,
                        description = desc.ifBlank { "${validSongs.size} curated tracks" },
                        action = AiPlaylistAction.CREATE_NEW,
                        songs = validSongs,
                        category = category
                    )
                )
            }
        }
        return out
    }

    /**
     * Fast offline fallback when no Gemini API key is saved or cloud AI is unreachable.
     */
    private fun buildOnDeviceFallback(
        songs: List<Song>,
        existingPlaylists: List<Playlist>
    ): List<AiCuratedPlaylistProposal> {
        val existingByNorm = existingPlaylists.associateBy { LibraryOrganizerAi.normalizeText(it.name) }
        val results = mutableListOf<AiCuratedPlaylistProposal>()

        fun emit(title: String, desc: String, category: String, matchedSongs: List<Song>, minNew: Int = 2) {
            val uniq = matchedSongs.distinctBy { it.id }
            if (uniq.isEmpty()) return
            val existing = existingByNorm[LibraryOrganizerAi.normalizeText(title)]
            if (existing != null) {
                val existingIds = existing.songIds.toSet()
                val newOnly = uniq.filterNot { it.id in existingIds }
                if (newOnly.isNotEmpty()) {
                    results.add(
                        AiCuratedPlaylistProposal(
                            id = "add_${existing.id}",
                            title = existing.name,
                            description = "Add ${newOnly.size} matching tracks to \"${existing.name}\"",
                            action = AiPlaylistAction.ADD_TO_EXISTING,
                            existingPlaylistId = existing.id,
                            existingPlaylistName = existing.name,
                            songs = newOnly,
                            category = category
                        )
                    )
                }
            } else if (uniq.size >= minNew) {
                results.add(
                    AiCuratedPlaylistProposal(
                        id = "new_${LibraryOrganizerAi.normalizeText(title)}",
                        title = title,
                        description = desc,
                        action = AiPlaylistAction.CREATE_NEW,
                        songs = uniq,
                        category = category
                    )
                )
            }
        }

        // Composer / Star hits by recurring artist/albumArtist token (canonicalized!)
        val byArtist = mutableMapOf<String, MutableList<Song>>()
        val displayByKey = mutableMapOf<String, String>()
        for (s in songs) {
            val parts = (MusicRepository.splitIndividualArtists(s.albumArtist).take(4) +
                MusicRepository.splitIndividualArtists(s.artist).take(6))
                .map { MusicRepository.resolveCanonicalArtistDisplay(it) }
                .distinctBy { MusicRepository.canonicalArtistKey(it) }
            for (p in parts) {
                val clean = p.trim()
                if (clean.length < 3 || clean.equals("Unknown Artist", true) || clean.equals("Various Artists", true)) continue
                val key = MusicRepository.canonicalArtistKey(clean)
                displayByKey.putIfAbsent(key, clean)
                byArtist.getOrPut(displayByKey[key] ?: clean) { mutableListOf() }.add(s)
            }
        }
        byArtist.entries
            .filter { it.value.size >= 4 }
            .sortedByDescending { it.value.size }
            .take(5)
            .forEach { (artist, tracks) ->
                emit(
                    title = "$artist Hits",
                    desc = "Top tracks featuring $artist",
                    category = "Artist Hits",
                    matchedSongs = tracks,
                    minNew = 4
                )
            }

        // Mood / Activity buckets via keyword signals
        val loveRegex = Regex("""\b(love|kadhal|kaadhal|neethane|nee|uyire|poove|munbe|unakkaga|vaseegara|romance|romantic|heart|ennai|penne|prema|ishq|pyaar|dil|pranayam|manasu|anbe|kannamma)\b""", RegexOption.IGNORE_CASE)
        val gymRegex = Regex("""\b(gym|workout|beast|power|mass|kuthu|fire|rage|verithanam|vaathi|badass|hukum|naa ready|aalaporan|mersal|party|dance|rock|bass|beat|energy|thunder|rise|run|billa|don|tiger|vikram|leo)\b""", RegexOption.IGNORE_CASE)
        val sadRegex = Regex("""\b(sad|pain|cry|tears|heartbreak|alone|miss|po nee|kanave|pirai|vida|enna solla|marakkuma|breakup|melancholy|pathos)\b""", RegexOption.IGNORE_CASE)

        val loveTracks = songs.filter { loveRegex.containsMatchIn("${it.title} ${it.genre} ${it.album}") }
        val gymTracks = songs.filter { gymRegex.containsMatchIn("${it.title} ${it.genre} ${it.album}") }
        val sadTracks = songs.filter { sadRegex.containsMatchIn("${it.title} ${it.genre} ${it.album}") }
        val nineties = songs.filter { it.year in 1990..1999 }

        emit("Love & Romance", "Romantic melodies separated from your library", "Mood", loveTracks, 2)
        emit("Gym & Workout", "High-energy & mass beats ideal for workouts", "Activity", gymTracks, 2)
        emit("Sad & Heartbreak", "Emotional tracks for quiet moments", "Mood", sadTracks, 2)
        emit("90s Vibes", "Golden 90s hits from your collection", "Era", nineties, 3)

        return results
    }
}
