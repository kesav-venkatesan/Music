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

enum class PromptRole {
    ACTOR, ACTRESS, MUSIC_DIRECTOR, SINGER, GENRE_MOOD, ERA, GENERAL
}

data class PromptIntent(
    val role: PromptRole,
    val canonicalEntity: String = "",
    val moodBuckets: List<String> = emptyList(),
    val yearRange: IntRange? = null,
    val suggestedTitle: String = "",
    val category: String = "Custom"
)

/**
 * Best-model AI Playlist Curator:
 *  - Dynamically picks the highest-capability Gemini reasoning/text model enabled on the user's
 *    API key (e.g., gemini-2.5-pro / gemini-3.8-flash / gemini-4-hydrogen / gemini-3.6-flash ...),
 *    respecting an explicit user selection if chosen.
 *  - Strictly disambiguates roles & names (e.g. "Vijay" / "actor Vijay" -> Thalapathy Vijay ONLY,
 *    NEVER Vijay Antony, Vijay Deverakonda, Vijay Sethupathi, Vijay Yesudas, Vijay Prakash, or Pa. Vijay!).
 *  - Consumes Firebase Smart Playlists (`/smart_playlists/...`) and per-song enriched metadata
 *    (`actors`, `actresses`, `musicDirector`, `singers`, `genres`) so mood prompts like
 *    "happy for fun song" immediately match & analyze the real vibe playlists!
 *  - Deduplicates songs strictly by normalized song name inside every playlist.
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

    private val DEFAULT_ACTOR_NAMES = setOf(
        "vijay", "vijaydeverakonda", "vijaysethupathi", "ajithkumar", "suriya", "karthi",
        "dhanush", "sivakarthikeyan", "rajinikanth", "kamalhaasan", "vikram", "silambarasantr",
        "jayamravi", "vishal", "arya", "jiiva", "rmadhavan", "prabhas", "alluarjun", "maheshbabu",
        "ramcharan", "jrntr", "pawankalyan", "nani", "yash", "mohanlal", "mammootty",
        "dulquersalmaan", "fahadhfaasil", "prithvirajsukumaran", "shahrukhkhan", "salmankhan",
        "aamirkhan", "ranbirkapoor", "ranveersingh", "hrithikroshan", "akshaykumar", "pradeepranganathan"
    )
    private val DEFAULT_ACTRESS_NAMES = setOf(
        "poojahegde", "rashmikamandanna", "nayanthara", "trisha", "samantha", "saipallavi",
        "keerthysuresh", "kajalaggarwal", "tamannaah", "shrutihaasan", "hansikamotwani",
        "anushkashetty", "jyothika", "simran", "asin", "shriyasaran", "geneliadsouza",
        "sreeleela", "mrunalthakur", "priyankamohan", "malavikamohanan", "meenakshichaudhary",
        "mamithabaiju", "aishwaryarajesh", "aishwaryarai", "deepikapadukone", "aliabhatt",
        "nazriyanazim", "nivethathomas", "anupamaparameswaran", "raashiikhanna", "rakulpreetsingh"
    )
    private val DEFAULT_COMPOSER_NAMES = setOf(
        "arrahman", "anirudhravichander", "ilaiyaraaja", "yuvanshankarraja", "harrisjayaraj",
        "devisriprasad", "santhoshnarayanan", "gvprakashkumar", "thamans", "vidyasagar",
        "deva", "manisharma", "dimman", "hiphoptamizha", "samcs", "saiabhyankkar",
        "vijayantony", "pritam", "amittrivedi", "mmkeeravani", "sushinsyam", "govindvasantha",
        "seanroldan", "ghibran"
    )
    private val DEFAULT_SINGER_NAMES = setOf(
        "spbalasubrahmanyam", "jonitagandhi", "shreyaghoshal", "sidsriram", "kschithra",
        "arijitsingh", "karthik", "vijayprakash", "vijayyesudas", "vijaynarain", "haricharan",
        "chinmayi", "swethamohan", "shwetamohan", "ranjith", "tippu", "uditnarayan", "sonunigam",
        "kailashkher", "bennydayal", "andrea", "dhee", "pradeepkumar", "sujatha", "sujathamohan"
    )

    /**
     * Parses a natural-language playlist request into an explicit Role + Canonical Entity / Moods.
     * Prevents "create a playlist for actor Vijay" or "Vijay" from ever pulling in
     * Vijay Antony, Vijay Deverakonda, Vijay Yesudas, Vijay Prakash, or Pa. Vijay!
     */
    fun parsePromptIntent(userRequest: String): PromptIntent {
        val low = userRequest.lowercase().trim()
        val decade = when {
            Regex("""\b(1960s?|60s|sixties)\b""").containsMatchIn(low) -> Triple("60s Vibes", 1960..1969, "Era")
            Regex("""\b(1970s?|70s|seventies)\b""").containsMatchIn(low) -> Triple("70s Vibes", 1970..1979, "Era")
            Regex("""\b(1980s?|80s|eighties)\b""").containsMatchIn(low) -> Triple("80s Vibes", 1980..1989, "Era")
            Regex("""\b(1990s?|90s|nineties)\b""").containsMatchIn(low) -> Triple("90s Vibes", 1990..1999, "Era")
            Regex("""\b(2000s?|00s)\b""").containsMatchIn(low) -> Triple("2000s Vibes", 2000..2009, "Era")
            Regex("""\b(2010s?|10s)\b""").containsMatchIn(low) -> Triple("2010s Vibes", 2010..2019, "Era")
            Regex("""\b(2020s?|20s)\b""").containsMatchIn(low) -> Triple("2020s Vibes", 2020..2029, "Era")
            else -> null
        }
        if (decade != null) {
            return PromptIntent(
                role = PromptRole.ERA,
                yearRange = decade.second,
                suggestedTitle = decade.first,
                category = decade.third
            )
        }

        // Mood / Vibe buckets (checked BEFORE generic name stripping so "happy for fun song" works flawlessly!)
        val moodBuckets = linkedSetOf<String>()
        if (Regex("""\b(jolly|happy|fun|enjoy|joy|cheerful|feel\s*good|feelgood|upbeat|breezy|smile|comedy|good\s*vibe|vibes?)\b""").containsMatchIn(low)) {
            moodBuckets.add("Jolly & Happy")
            if (Regex("""\b(fun|enjoy|party|dance|vibes?)\b""").containsMatchIn(low)) moodBuckets.add("Party & Dance")
        }
        if (Regex("""\b(love|roman|romantic|kadhal|kaadhal|affection|crush)\b""").containsMatchIn(low)) moodBuckets.add("Love & Romance")
        if (Regex("""\b(sad|heartbreak|breakup|pathos|alone|cry|tears|miss)\b""").containsMatchIn(low)) moodBuckets.add("Sad & Heartbreak")
        if (Regex("""\b(gym|workout|fitness|beast\s*mode|motivat|power|energy|adrenaline)\b""").containsMatchIn(low)) moodBuckets.add("Gym & Workout")
        if (Regex("""\b(mass|kuthu|dappan|hero\s*entry|swag)\b""").containsMatchIn(low)) moodBuckets.add("Mass & Kuthu")
        if (Regex("""\b(party|dance|club|dj|celebrat)\b""").containsMatchIn(low)) moodBuckets.add("Party & Dance")
        if (Regex("""\b(melod|chill|calm|sooth|peace|night\s*drive|relax|sleep)\b""").containsMatchIn(low)) moodBuckets.add("Melody & Chill")
        if (Regex("""\b(devot|bhakt|god|temple|prayer|spirit)\b""").containsMatchIn(low)) moodBuckets.add("Devotional")
        if (Regex("""\b(folk|gaana)\b""").containsMatchIn(low)) moodBuckets.add("Folk & Gaana")
        if (Regex("""\b(rap|hip\s*-?\s*hop)\b""").containsMatchIn(low)) moodBuckets.add("Hip-Hop & Rap")
        if (Regex("""\b(bgm|theme|score|instrumental)\b""").containsMatchIn(low)) moodBuckets.add("BGM & Theme")

        val explicitActor = Regex("""\b(actor|hero|thalapathy|thala|superstar|chiyaan|starring)\b""").containsMatchIn(low)
        val explicitActress = Regex("""\b(actress|heroine)\b""").containsMatchIn(low)
        val explicitDirector = Regex("""\b(music\s+director|composer|music\s+by|bgm\s+by|director)\b""").containsMatchIn(low)
        val explicitSinger = Regex("""\b(singer|sung\s+by|vocalist|voice(?:\s+of)?|artist)\b""").containsMatchIn(low)
        val hasExplicitRole = explicitActor || explicitActress || explicitDirector || explicitSinger

        if (moodBuckets.isNotEmpty() && !hasExplicitRole) {
            val primaryTitle = when {
                "Jolly & Happy" in moodBuckets && Regex("""\b(fun|enjoy)\b""").containsMatchIn(low) -> "Jolly & Happy"
                else -> moodBuckets.first()
            }
            return PromptIntent(
                role = PromptRole.GENRE_MOOD,
                moodBuckets = moodBuckets.toList(),
                suggestedTitle = primaryTitle,
                category = "Mood"
            )
        }

        // Strip command + role filler words cleanly to isolate the exact person name!
        val cleaned = userRequest
            .replace(
                Regex(
                    """\b(create|make|build|generate|give\s+me|please|add|new|a|an|the|my|playlist|songs?|tracks?|hits?|collection|best|top|all|only|just|for|of|with|about|related|to|from|by|movies?|films?|actor|actress|hero|heroine|music\s+director|director|composer|singer|vocalist|artist|sung|voice|starring|thalapathy|thala|superstar|who\s+is|i\s+mean|not)\b""",
                    RegexOption.IGNORE_CASE
                ),
                " "
            )
            .replace(Regex("""[^a-zA-Z0-9.\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val canonical = SongMetaAiAnalyzer.canonicalPersonName(cleaned)
        val key = SongMetaAiAnalyzer.compactKey(canonical)

        val resolvedRole = when {
            explicitActor -> PromptRole.ACTOR
            explicitActress -> PromptRole.ACTRESS
            explicitDirector -> PromptRole.MUSIC_DIRECTOR
            explicitSinger -> PromptRole.SINGER
            key in DEFAULT_COMPOSER_NAMES -> PromptRole.MUSIC_DIRECTOR
            key in DEFAULT_ACTRESS_NAMES -> PromptRole.ACTRESS
            key in DEFAULT_ACTOR_NAMES -> PromptRole.ACTOR
            key in DEFAULT_SINGER_NAMES -> PromptRole.SINGER
            else -> PromptRole.GENERAL
        }
        val title = when {
            canonical.isBlank() -> userRequest.trim()
            canonical.lowercase().endsWith("hits") || canonical.lowercase().endsWith("vibes") -> canonical
            else -> "$canonical Hits"
        }
        val cat = when (resolvedRole) {
            PromptRole.ACTOR -> "Actor Hits"
            PromptRole.ACTRESS -> "Actress Hits"
            PromptRole.MUSIC_DIRECTOR -> "Composer Hits"
            PromptRole.SINGER -> "Artist Hits"
            PromptRole.GENRE_MOOD -> "Mood"
            PromptRole.ERA -> "Era"
            PromptRole.GENERAL -> "Custom"
        }
        return PromptIntent(
            role = resolvedRole,
            canonicalEntity = canonical,
            moodBuckets = moodBuckets.toList(),
            suggestedTitle = title,
            category = cat
        )
    }

    private fun dedupeBySongName(songs: List<Song>): List<Song> {
        val seen = mutableSetOf<String>()
        return songs.filter { s ->
            val k = SongMetaAiAnalyzer.normalizedSongNameKey(s.title)
            k.isNotBlank() && seen.add(k)
        }
    }

    /**
     * Checks whether a song matches an explicit Role+Entity intent strictly using
     * enriched metadata (Firebase smart playlists + AI tags), falling back safely
     * when a song has not been enriched yet.
     */
    private fun matchesStrictRoleIntent(
        song: Song,
        intent: PromptIntent,
        enriched: AnalyzedSongMetadata?,
        smartPlaylistSongKeys: Set<String>
    ): Boolean? {
        val songNameKey = SongMetaAiAnalyzer.normalizedSongNameKey(song.title)
        if (songNameKey in smartPlaylistSongKeys) return true
        if (intent.canonicalEntity.isBlank()) return null

        val target = intent.canonicalEntity
        return when (intent.role) {
            PromptRole.ACTOR -> when {
                enriched != null && enriched.actors.isNotEmpty() ->
                    SongMetaAiAnalyzer.listContainsExactPerson(target, enriched.actors)
                else -> null // unanalyzed song -> let AI decide, never substring-match artist!
            }
            PromptRole.ACTRESS -> when {
                enriched != null && enriched.actresses.isNotEmpty() ->
                    SongMetaAiAnalyzer.listContainsExactPerson(target, enriched.actresses)
                else -> null
            }
            PromptRole.MUSIC_DIRECTOR -> when {
                enriched != null && enriched.musicDirector.isNotBlank() ->
                    SongMetaAiAnalyzer.exactPersonMatches(target, enriched.musicDirector)
                else -> {
                    val split = SongMetaAiAnalyzer.splitCleanPeople("${song.albumArtist}, ${song.artist}")
                    SongMetaAiAnalyzer.listContainsExactPerson(target, split)
                }
            }
            PromptRole.SINGER -> when {
                enriched != null && enriched.singers.isNotEmpty() ->
                    SongMetaAiAnalyzer.listContainsExactPerson(target, enriched.singers)
                else -> {
                    val split = SongMetaAiAnalyzer.splitCleanPeople(song.artist)
                    SongMetaAiAnalyzer.listContainsExactPerson(target, split)
                }
            }
            else -> null
        }
    }

    private fun buildSmartPlaylistSummaryForPrompt(smartPlaylists: List<FirebaseSmartPlaylist>): String {
        if (smartPlaylists.isEmpty()) return "(none synced yet)"
        return smartPlaylists.take(60).joinToString("\n") { pl ->
            val sample = pl.songs.take(25).joinToString(", ") { it.title }
            "${pl.category}|${pl.name}|${pl.songs.size} songs|[$sample]"
        }
    }

    private fun findSmartPlaylistSongKeysForIntent(
        intent: PromptIntent,
        smartPlaylists: List<FirebaseSmartPlaylist>
    ): Set<String> {
        if (smartPlaylists.isEmpty()) return emptySet()
        val out = mutableSetOf<String>()
        when (intent.role) {
            PromptRole.ACTOR -> smartPlaylists
                .filter { it.category == "actors" && SongMetaAiAnalyzer.exactPersonMatches(intent.canonicalEntity, it.name) }
                .forEach { pl -> pl.songs.forEach { out.add(it.songNameKey) } }
            PromptRole.ACTRESS -> smartPlaylists
                .filter { it.category == "actresses" && SongMetaAiAnalyzer.exactPersonMatches(intent.canonicalEntity, it.name) }
                .forEach { pl -> pl.songs.forEach { out.add(it.songNameKey) } }
            PromptRole.MUSIC_DIRECTOR -> smartPlaylists
                .filter { it.category == "directors" && SongMetaAiAnalyzer.exactPersonMatches(intent.canonicalEntity, it.name) }
                .forEach { pl -> pl.songs.forEach { out.add(it.songNameKey) } }
            PromptRole.SINGER -> smartPlaylists
                .filter { it.category == "singers" && SongMetaAiAnalyzer.exactPersonMatches(intent.canonicalEntity, it.name) }
                .forEach { pl -> pl.songs.forEach { out.add(it.songNameKey) } }
            PromptRole.GENRE_MOOD -> {
                val targetBuckets = intent.moodBuckets.map { it.lowercase() }.toSet()
                smartPlaylists
                    .filter { it.category == "genres" }
                    .filter { pl ->
                        val pn = pl.name.lowercase()
                        val canon = SongMetaAiAnalyzer.canonicalizeGenreBucket(pl.name).lowercase()
                        canon in targetBuckets || targetBuckets.any { tb -> pn.contains(tb.substringBefore(" ")) }
                    }
                    .forEach { pl -> pl.songs.forEach { out.add(it.songNameKey) } }
            }
            else -> {}
        }
        return out
    }

    suspend fun curatePlaylists(
        allSongs: List<Song>,
        existingPlaylists: List<Playlist>,
        geminiApiKey: String,
        selectedModel: String = SmartMetadataScanner.MODEL_AUTO,
        firebaseSmartPlaylists: List<FirebaseSmartPlaylist> = emptyList(),
        enrichedMetaMap: Map<String, AnalyzedSongMetadata> = emptyMap()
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

        val prompt = buildCurationPrompt(promptSongs, userPlaylists, firebaseSmartPlaylists, enrichedMetaMap)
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
        selectedModel: String = SmartMetadataScanner.MODEL_AUTO,
        firebaseSmartPlaylists: List<FirebaseSmartPlaylist> = emptyList(),
        enrichedMetaMap: Map<String, AnalyzedSongMetadata> = emptyMap()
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
        val dedupedSongs = dedupeBySongName(MusicRepository.deduplicateByPriority(allSongs))
        if (dedupedSongs.isEmpty()) {
            return@withContext AiPlaylistCurationResult(
                proposals = emptyList(),
                modelUsed = "None",
                usedCloudAi = false,
                statusNote = "No songs found in your library yet."
            )
        }

        val intent = parsePromptIntent(rawReq)
        val smartKeys = findSmartPlaylistSongKeysForIntent(intent, firebaseSmartPlaylists)
        val songById = dedupedSongs.associateBy { it.id }
        val userPlaylists = existingPlaylists.filter { !it.isSmart || it.songs.isNotEmpty() }
        val cleanKey = geminiApiKey.trim()

        // Seed exact Firebase Smart Playlist matches (e.g. actors/vijay OR genres/jolly_happy!)
        val strictFirebaseSongs = dedupedSongs.filter { s ->
            val enr = FirebaseCatalogStore.lookupLocalSongEnrichment(enrichedMetaMap, s.title, s.album)
            val m = matchesStrictRoleIntent(s, intent, enr, smartKeys)
            when (intent.role) {
                PromptRole.ACTOR, PromptRole.ACTRESS, PromptRole.MUSIC_DIRECTOR, PromptRole.SINGER -> m == true
                PromptRole.GENRE_MOOD -> {
                    val snKey = SongMetaAiAnalyzer.normalizedSongNameKey(s.title)
                    val targetLower = intent.moodBuckets.map { it.lowercase() }.toSet()
                    snKey in smartKeys || enr?.genres.orEmpty().any {
                        SongMetaAiAnalyzer.canonicalizeGenreBucket(it).lowercase() in targetLower
                    }
                }
                PromptRole.ERA -> intent.yearRange != null && s.year in intent.yearRange
                PromptRole.GENERAL -> false
            }
        }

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
                    compareByDescending<Song> { SongMetaAiAnalyzer.normalizedSongNameKey(it.title) in smartKeys }
                        .thenByDescending { !it.isCloudStream }
                        .thenByDescending { it.playCount }
                        .thenByDescending { it.year }
                )
                .take(450)

            val promptText = buildSinglePromptCurationPrompt(rawReq, intent, promptSongs, userPlaylists, firebaseSmartPlaylists, enrichedMetaMap)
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
                    // STRICT post-filter guard so AI NEVER sneaks Vijay Antony / Vijay Deverakonda /
                    // Vijay Prakash / wrong-role songs into "actor Vijay" (or vice versa)!
                    val mergedRaw = (strictFirebaseSongs + chosen.songs)
                    val filteredSongs = mergedRaw.filter { s ->
                        if (intent.role in listOf(PromptRole.ACTOR, PromptRole.ACTRESS, PromptRole.MUSIC_DIRECTOR, PromptRole.SINGER)) {
                            val enr = FirebaseCatalogStore.lookupLocalSongEnrichment(enrichedMetaMap, s.title, s.album)
                            val check = matchesStrictRoleIntent(s, intent, enr, smartKeys)
                            check != false // Reject ONLY when structured credits contradict the requested role/person!
                        } else true
                    }
                    val finalSongs = dedupeBySongName(filteredSongs)
                    if (finalSongs.isNotEmpty()) {
                        val finalProposal = chosen.copy(
                            songs = finalSongs,
                            title = chosen.title.ifBlank { intent.suggestedTitle },
                            category = chosen.category.ifBlank { intent.category }
                        )
                        return@withContext AiPlaylistCurationResult(
                            proposals = listOf(finalProposal),
                            modelUsed = model,
                            usedCloudAi = true,
                            statusNote = "Created \"${finalProposal.title}\" (${finalSongs.size} songs) with $model"
                        )
                    }
                } else {
                    lastError = "No matching songs found for \"$rawReq\" in your library"
                }
            }

            // Fall through to strict Firebase + on-device matcher if Gemini had no hits or failed
            val local = buildPromptFallback(rawReq, intent, dedupedSongs, userPlaylists, strictFirebaseSongs, firebaseSmartPlaylists, enrichedMetaMap)
            return@withContext AiPlaylistCurationResult(
                proposals = local,
                modelUsed = if (strictFirebaseSongs.isNotEmpty()) "Firebase + Smart AI" else "On-Device AI",
                usedCloudAi = false,
                statusNote = if (local.isNotEmpty()) {
                    "Matched \"${local.first().title}\" (${local.first().songs.size} songs)"
                } else {
                    lastError ?: "No matching songs found for \"$rawReq\""
                }
            )
        }

        val local = buildPromptFallback(rawReq, intent, dedupedSongs, userPlaylists, strictFirebaseSongs, firebaseSmartPlaylists, enrichedMetaMap)
        AiPlaylistCurationResult(
            proposals = local,
            modelUsed = if (strictFirebaseSongs.isNotEmpty()) "Firebase Smart Playlists" else "On-Device AI",
            usedCloudAi = false,
            statusNote = if (local.isNotEmpty()) {
                "Matched \"${local.first().title}\" (${local.first().songs.size} songs)"
            } else {
                "No local songs matched \"$rawReq\". Add a Gemini key in Settings for smarter movie/actor recognition."
            }
        )
    }

    private fun buildSinglePromptCurationPrompt(
        userRequest: String,
        intent: PromptIntent,
        songs: List<Song>,
        existingPlaylists: List<Playlist>,
        firebaseSmartPlaylists: List<FirebaseSmartPlaylist>,
        enrichedMetaMap: Map<String, AnalyzedSongMetadata>
    ): String {
        val sb = StringBuilder(songs.size * 90 + 2600)
        sb.appendLine("You are an expert music library curator specializing in Indian cinema (Tamil, Telugu, Malayalam, Kannada, Hindi) and global music.")
        sb.appendLine("The user gave you this EXACT playlist request:")
        sb.appendLine("USER REQUEST: \"$userRequest\"")
        sb.appendLine("DETECTED INTENT: role=${intent.role.name}, target=\"${intent.canonicalEntity}\", moods=${intent.moodBuckets}, yearRange=${intent.yearRange ?: "any"}")
        sb.appendLine()
        sb.appendLine("CRITICAL DISAMBIGUATION RULES:")
        sb.appendLine("1. If role is ACTOR and target is \"Vijay\" (or user just says \"Vijay\"), include ONLY Thalapathy Vijay (Joseph Vijay) movies! NEVER include Vijay Antony, Vijay Deverakonda, Vijay Sethupathi, Vijay Yesudas, Vijay Prakash, Vijay Narain, Pa. Vijay, or songs that merely have the word 'Vijay' in artist/title/lyrics!")
        sb.appendLine("2. Always distinguish Actor vs Actress vs Music Director vs Singer! For example, if the user says \"actor Vijay\", do NOT match singers named Vijay; if the user says \"Vijay Antony\", do NOT match Thalapathy Vijay; if the user says \"singer Vijay\", include only songs Vijay actually sang.")
        sb.appendLine("3. If the user asks for mood/vibe (like \"happy for fun song\", \"jolly\", \"enjoy vibe\", \"party\", \"sad\", \"gym\", \"love\"), inspect the FIREBASE SMART PLAYLISTS and each song's `genres` column FIRST, plus your real-world knowledge of each song's true vibe!")
        sb.appendLine("4. Use clean Apple Music-style playlist titles (e.g. \"Vijay Hits\", \"Jolly & Happy\", \"Love & Romance\", \"80s Vibes\", \"90s Vibes\"). NO \"AI\" prefix!")
        sb.appendLine("5. If an EXISTING PLAYLIST clearly matches this request, set action = \"ADD_TO_EXISTING\" with its exact existingPlaylistId and return ONLY songs NOT already in it. Otherwise set action = \"CREATE_NEW\".")
        sb.appendLine("6. Never return duplicate song names. Only include REAL songIds from the SONGS list below. Return exactly 1 playlist object in \"playlists\".")
        sb.appendLine()
        sb.appendLine("FIREBASE SMART PLAYLISTS (category|name|count|[sample titles]):")
        sb.appendLine(buildSmartPlaylistSummaryForPrompt(firebaseSmartPlaylists))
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
        sb.appendLine("SONGS (id|title|artist|album|year|genre|actors|actresses|musicDirector|singers|moods):")
        for (s in songs) {
            val enr = FirebaseCatalogStore.lookupLocalSongEnrichment(enrichedMetaMap, s.title, s.album)
            sb.append(s.id).append('|')
                .append(s.title.replace('|', ' ')).append('|')
                .append(s.artist.replace('|', ' ')).append('|')
                .append(s.album.replace('|', ' ')).append('|')
                .append(if (s.year > 0) s.year else "").append('|')
                .append(s.genre.replace('|', ' ')).append('|')
                .append(enr?.actors?.joinToString(",").orEmpty()).append('|')
                .append(enr?.actresses?.joinToString(",").orEmpty()).append('|')
                .append(enr?.musicDirector.orEmpty()).append('|')
                .append(enr?.singers?.joinToString(",").orEmpty()).append('|')
                .append(enr?.genres?.joinToString(",").orEmpty())
                .append('\n')
        }
        sb.appendLine()
        sb.appendLine("Respond ONLY with valid JSON:")
        sb.appendLine(
            """
            {
              "playlists": [
                {
                  "title": "${intent.suggestedTitle.ifBlank { "Vijay Hits" }}",
                  "description": "Curated playlist matching your request",
                  "category": "${intent.category}",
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
        intent: PromptIntent,
        songs: List<Song>,
        existingPlaylists: List<Playlist>,
        strictFirebaseSongs: List<Song>,
        firebaseSmartPlaylists: List<FirebaseSmartPlaylist>,
        enrichedMetaMap: Map<String, AnalyzedSongMetadata>
    ): List<AiCuratedPlaylistProposal> {
        val (title, category, desc, matched) = when (intent.role) {
            PromptRole.ERA -> {
                val yr = intent.yearRange!!
                Quad(intent.suggestedTitle, intent.category, "Best songs from the ${intent.suggestedTitle.substringBefore(" ")}", songs.filter { it.year in yr })
            }
            PromptRole.GENRE_MOOD -> {
                val lowBuckets = intent.moodBuckets.map { it.lowercase() }.toSet()
                val kwRegex = when {
                    "Jolly & Happy" in intent.moodBuckets -> Regex("""\b(jolly|happy|fun|gymkhana|enjoy|vibe|smile|celebrat|chilla|chillax|party|dance|arabic kuthu|whistle)\b""", RegexOption.IGNORE_CASE)
                    "Love & Romance" in intent.moodBuckets -> Regex("""\b(love|kadhal|kaadhal|neethane|uyire|poove|munbe|unakkaga|vaseegara|romance|romantic|heart|penne|prema|ishq|pyaar|dil|anbe|kannamma)\b""", RegexOption.IGNORE_CASE)
                    "Sad & Heartbreak" in intent.moodBuckets -> Regex("""\b(sad|pain|cry|tears|heartbreak|alone|miss|po nee|kanave|pirai|vida|enna solla|marakkuma|breakup|melancholy|pathos)\b""", RegexOption.IGNORE_CASE)
                    "Gym & Workout" in intent.moodBuckets || "Mass & Kuthu" in intent.moodBuckets -> Regex("""\b(gym|workout|beast|power|mass|kuthu|fire|rage|verithanam|vaathi|badass|hukum|naa ready|aalaporaan|mersal|party|dance|rock|bass|beat|energy|thunder|rise|run)\b""", RegexOption.IGNORE_CASE)
                    else -> Regex("""\b(melod|chill|calm|rain|night|breeze|acoustic|thendral|nilave)\b""", RegexOption.IGNORE_CASE)
                }
                val kwMatches = songs.filter { s ->
                    val enr = FirebaseCatalogStore.lookupLocalSongEnrichment(enrichedMetaMap, s.title, s.album)
                    enr?.genres.orEmpty().any { SongMetaAiAnalyzer.canonicalizeGenreBucket(it).lowercase() in lowBuckets } ||
                        kwRegex.containsMatchIn("${s.title} ${s.genre} ${s.album}")
                }
                val combined = dedupeBySongName(strictFirebaseSongs + kwMatches)
                Quad(intent.suggestedTitle, "Mood", "Curated ${intent.suggestedTitle.lowercase()} songs from Firebase & library", combined)
            }
            PromptRole.ACTOR, PromptRole.ACTRESS -> {
                // STRICT: use ONLY Firebase smart playlists + enriched actor/actress credits!
                // NEVER fall back to loose artist/title substring matching (stops Vijay Antony / Vijay Prakash leaks!).
                Quad(
                    intent.suggestedTitle,
                    intent.category,
                    "Songs starring ${intent.canonicalEntity}",
                    dedupeBySongName(strictFirebaseSongs)
                )
            }
            PromptRole.MUSIC_DIRECTOR, PromptRole.SINGER -> {
                val smartKeys = findSmartPlaylistSongKeysForIntent(intent, firebaseSmartPlaylists)
                val exactHits = songs.filter { s ->
                    val enr = FirebaseCatalogStore.lookupLocalSongEnrichment(enrichedMetaMap, s.title, s.album)
                    matchesStrictRoleIntent(s, intent, enr, smartKeys) == true
                }
                Quad(
                    intent.suggestedTitle,
                    intent.category,
                    "Songs by ${intent.canonicalEntity}",
                    dedupeBySongName(strictFirebaseSongs + exactHits)
                )
            }
            PromptRole.GENERAL -> {
                val target = intent.canonicalEntity
                val exactHits = if (target.length >= 3) {
                    songs.filter { s ->
                        val people = SongMetaAiAnalyzer.splitCleanPeople("${s.artist}, ${s.albumArtist}")
                        SongMetaAiAnalyzer.listContainsExactPerson(target, people) ||
                            SongMetaAiAnalyzer.compactKey(s.album).contains(SongMetaAiAnalyzer.compactKey(target))
                    }
                } else emptyList()
                Quad(intent.suggestedTitle, "Custom", "Songs matching \"$target\"", dedupeBySongName(exactHits))
            }
        }

        if (matched.isEmpty()) return emptyList()
        val uniq = dedupeBySongName(matched.distinctBy { it.id })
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

    private fun buildCurationPrompt(
        songs: List<Song>,
        existingPlaylists: List<Playlist>,
        firebaseSmartPlaylists: List<FirebaseSmartPlaylist>,
        enrichedMetaMap: Map<String, AnalyzedSongMetadata>
    ): String {
        val sb = StringBuilder(songs.size * 90 + 2600)
        sb.appendLine("You are an expert music library curator specializing in Indian cinema (Tamil, Telugu, Malayalam, Kannada, Hindi) and global music.")
        sb.appendLine("Analyze the user's song library, Firebase smart playlists, and existing playlists carefully.")
        sb.appendLine()
        sb.appendLine("YOUR GOALS:")
        sb.appendLine("1. Identify songs by famous MOVIE STARS / ACTORS / ACTRESSES (using real-world knowledge + enriched `actors`/`actresses` tags!) — keep Vijay (Thalapathy Vijay) STRICTLY separate from Vijay Antony, Vijay Deverakonda, Vijay Sethupathi, Vijay Yesudas, Vijay Prakash, and Pa. Vijay!")
        sb.appendLine("2. Identify famous MUSIC DIRECTORS / COMPOSERS (e.g., \"A. R. Rahman Hits\", \"Anirudh Ravichander Hits\", \"Ilaiyaraaja Evergreen\") when at least 3 songs belong to them.")
        sb.appendLine("3. Separate songs accurately by MOOD & ACTIVITY (\"Jolly & Happy\", \"Love & Romance\", \"Gym & Workout\", \"Mass & Kuthu\", \"Sad & Heartbreak\", \"Melody & Chill\", \"90s Vibes\").")
        sb.appendLine("4. REUSE EXISTING PLAYLISTS FIRST (`ADD_TO_EXISTING` with exact existingPlaylistId, listing only songs NOT already inside it). Never duplicate song names.")
        sb.appendLine("5. Only use REAL song IDs from the SONGS list below. Return 4 to 14 crisp Apple Music-style proposals (no \"AI\" prefix!).")
        sb.appendLine()
        sb.appendLine("FIREBASE SMART PLAYLISTS:")
        sb.appendLine(buildSmartPlaylistSummaryForPrompt(firebaseSmartPlaylists))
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
        sb.appendLine("SONGS (id|title|artist|album|year|genre|actors|actresses|musicDirector|singers|moods):")
        for (s in songs) {
            val enr = FirebaseCatalogStore.lookupLocalSongEnrichment(enrichedMetaMap, s.title, s.album)
            sb.append(s.id).append('|')
                .append(s.title.replace('|', ' ')).append('|')
                .append(s.artist.replace('|', ' ')).append('|')
                .append(s.album.replace('|', ' ')).append('|')
                .append(if (s.year > 0) s.year else "").append('|')
                .append(s.genre.replace('|', ' ')).append('|')
                .append(enr?.actors?.joinToString(",").orEmpty()).append('|')
                .append(enr?.actresses?.joinToString(",").orEmpty()).append('|')
                .append(enr?.musicDirector.orEmpty()).append('|')
                .append(enr?.singers?.joinToString(",").orEmpty()).append('|')
                .append(enr?.genres?.joinToString(",").orEmpty())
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
