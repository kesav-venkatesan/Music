package com.applemusicoffline.app

import com.applemusicoffline.app.data.GlobalMusicClient
import com.applemusicoffline.app.data.MovieSortOrder
import com.applemusicoffline.app.data.PersonMovie
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverPipelineTest {

    private data class Case(val role: String, val name: String, val isActor: Boolean, val wiki: String?)

    @Test
    fun verifyAllEightPeopleAndSearchAndNonFilmAndSoundtracks() = runBlocking {
        val cases = listOf(
            Case("Director", "A. R. Rahman", false, "A. R. Rahman"),
            Case("Director", "Ilaiyaraaja", false, "Ilaiyaraaja"),
            Case("Actor", "Vijay", true, "Vijay (actor)"),
            Case("Actor", "Suriya", true, "Suriya"),
            Case("Actress", "Pooja Hegde", true, "Pooja Hegde"),
            Case("Actress", "Rashmika Mandanna", true, "Rashmika Mandanna"),
            Case("Artist", "S. P. Balasubrahmanyam", false, "S. P. Balasubrahmanyam"),
            Case("Artist", "Jonita Gandhi", false, "Jonita Gandhi")
        )

        val bannedRegex = Regex(
            """film\s+story|director\s+special|international\s+version|rendition|elroe|elroie|big\s*fm|ungaludan|coke\s+studio|radio\s+mirchi|\bfm\b""",
            RegexOption.IGNORE_CASE
        )
        var vijayList: List<PersonMovie> = emptyList()
        var arrList: List<PersonMovie> = emptyList()

        for (c in cases) {
            val t0 = System.currentTimeMillis()
            val list = GlobalMusicClient.fetchPersonMoviesInstant(
                personName = c.name,
                isActor = c.isActor,
                wikipediaTitle = c.wiki,
                forceRefresh = true
            )
            val totalMs = System.currentTimeMillis() - t0
            val newest = GlobalMusicClient.filterAndSortMovies(list, "All", MovieSortOrder.NEWEST, "")
            val tamil = GlobalMusicClient.filterAndSortMovies(list, "Tamil", MovieSortOrder.NEWEST, "")
            println("=== [${c.role}] ${c.name} === total=${list.size} (${totalMs}ms) | tamil=${tamil.size} | ${GlobalMusicClient.lastPersonLoadSummary}")
            println("  top5 NEWEST: ${newest.take(5).joinToString { "${it.title} (${it.year ?: "?"} ${it.language})" }}")
            assertTrue("${c.name} too few: ${list.size}", list.size >= 10)
            assertTrue("${c.name} too slow: ${totalMs}ms", totalMs < 15_000L)

            val junk = list.filter { bannedRegex.containsMatchIn(it.title) }
            assertTrue("${c.name} has junk playlists: ${junk.map { it.title }}", junk.isEmpty())

            val normCounts = list.groupingBy { it.title.lowercase().replace(Regex("[^a-z0-9]"), "") }.eachCount()
            val dupes = normCounts.filter { it.value > 1 }
            assertTrue("${c.name} has duplicate titles: $dupes", dupes.isEmpty())

            if (c.name == "Vijay") vijayList = list
            if (c.name == "A. R. Rahman") arrList = list
        }

        // Verify A. R. Rahman has ZERO radio/playlist junk like "Big FM Rahman Ungaludan"
        val arrRahmanSelf = arrList.filter { it.title.contains("rahman", ignoreCase = true) }
        println("=== A. R. RAHMAN SELF-NAMED CHECK === count=${arrRahmanSelf.size} titles=${arrRahmanSelf.map { it.title }}")
        assertTrue("A. R. Rahman has branded playlists: ${arrRahmanSelf.map { it.title }}", arrRahmanSelf.isEmpty())

        // Verify Vijay count is realistic AND includes The Greatest of All Time (searchable via "goat"!)
        println("=== VIJAY CHECK === size=${vijayList.size}")
        assertTrue("Vijay count out of realistic range: ${vijayList.size}", vijayList.size in 55..110)
        val goatMatches = GlobalMusicClient.filterAndSortMovies(vijayList, "All", MovieSortOrder.NEWEST, "goat")
        println("=== VIJAY 'goat' SEARCH === ${goatMatches.map { "${it.title} (${it.year} ${it.language})" }}")
        assertTrue("Vijay missing GOAT (The Greatest of All Time)!", goatMatches.any { it.title.contains("Greatest of All Time", ignoreCase = true) })

        // Verify all 6 critical Vijay soundtracks:
        val vijayChecks = listOf(
            Triple("Nanban", 2012, listOf("Ask Laska", "En Frienda", "Irukkana")),
            Triple("Sarkar", 2018, listOf("Simtaangaran", "CEO", "Oru Viral")),
            Triple("Jilla", 2014, listOf("Jingunamani", "Kandangi", "Verasa")),
            Triple("Badri", 2001, listOf("Travelling Soldier", "Ennoda Laila", "Kalakal")),
            Triple("Friends", 2001, listOf("Thendral Varum", "Manjal Poosum", "Kuyil")),
            Triple("Azhagiya Tamil Magan", 2007, listOf("Ella Pugazhum", "Valayapatti", "Ponmagal")),
            Triple("The Greatest of All Time", 2024, listOf("Whistle Podu", "Chinna Chinna", "Spark", "Matta")),
            Triple("Minsara Kanna", 1999, listOf("Oodha Oodha", "Boy Frienda", "Un Per Solla", "Theemukka", "Oh Uncle"))
        )
        var failures = mutableListOf<String>()
        for ((title, fallbackYr, expectedAny) in vijayChecks) {
            val movie = vijayList.firstOrNull { it.title.equals(title, ignoreCase = true) }
                ?: PersonMovie(title, fallbackYr, "Tamil")
            println("=== MOVIE INPUT $title === year=${movie.year} lang='${movie.language}' colId=${movie.collectionId}")
            val t0 = System.currentTimeMillis()
            val (alb, tracks) = GlobalMusicClient.fetchMovieSoundtrack(movie, "Vijay")
            val ms = System.currentTimeMillis() - t0
            val sample = tracks.take(5).joinToString { it.title }
            println("=== SOUNDTRACK $title (${ms}ms) === album='${alb?.name}' colId=${alb?.collectionId} (${alb?.year} ${alb?.genre}) tracks=${tracks.size} previews=${tracks.count { !it.previewUrl.isNullOrBlank() }} | sample=[$sample]")
            if (tracks.isEmpty()) failures.add("$title soundtrack empty")
            if (tracks.any { it.previewUrl.isNullOrBlank() }) failures.add("$title missing previewUrl")
            if (title.equals("Nanban", true) && alb?.name.orEmpty().contains("Oruvan", true)) failures.add("$title matched Nanban Oruvan")
            if (title.equals("Minsara Kanna", true) && tracks.any { it.title.equals("Minsara Kanna", true) || it.artist.contains("Srinivaas", true) }) {
                failures.add("Minsara Kanna leaked Padayappa song! tracks=[${tracks.map { "${it.title}(${it.artist})" }}]")
            }
            val matchedExpected = expectedAny.any { exp -> tracks.any { it.title.contains(exp, ignoreCase = true) } }
            if (!matchedExpected) failures.add("$title WRONG songs: album='${alb?.name}' (${alb?.genre}) tracks=[${tracks.map { it.title }}]")
        }
        if (failures.isNotEmpty()) {
            println("=== FAILURES (${failures.size}) ===")
            failures.forEach { println("  FAIL: $it") }
            assertTrue("Soundtrack failures: $failures", false)
        }

        // Also test cached re-open speed on Sarkar
        val sarkarCached = vijayList.firstOrNull { it.title.equals("Sarkar", ignoreCase = true) } ?: PersonMovie("Sarkar", 2018, "Tamil")
        val tCache = System.currentTimeMillis()
        GlobalMusicClient.fetchMovieSoundtrack(sarkarCached, "Vijay")
        val cacheMs = System.currentTimeMillis() - tCache
        println("=== SOUNDTRACK Sarkar CACHED (${cacheMs}ms) ===")
        assertTrue("Sarkar cached too slow: ${cacheMs}ms", cacheMs < 200L)

        // Also test universal search bar path + A. R. Rahman Albums & Singles folder
        val sArr = GlobalMusicClient.searchGlobal("A. R. Rahman", languageFilter = "All")
        println("=== searchGlobal('A. R. Rahman') === people=${sArr.matchedPeople.size} albums=${sArr.albums.size} tracks=${sArr.tracks.size}")
        assertTrue("searchGlobal A. R. Rahman empty", sArr.albums.isNotEmpty() || sArr.tracks.isNotEmpty())

        val tNonFilm = System.currentTimeMillis()
        val sNonFilm = GlobalMusicClient.fetchDirectorNonFilmAlbums("A. R. Rahman")
        val nonFilmMs = System.currentTimeMillis() - tNonFilm
        println("=== fetchDirectorNonFilmAlbums('A. R. Rahman') (${nonFilmMs}ms) === tracks=${sNonFilm.size} previews=${sNonFilm.count { !it.previewUrl.isNullOrBlank() }}")
        assertTrue("nonFilm empty", sNonFilm.isNotEmpty())
        assertTrue("nonFilm missing demo previewUrl", sNonFilm.all { !it.previewUrl.isNullOrBlank() })

        // Verify exact Screenshot 2 Pokkiri bug: "Tamil Tamil From Pokkiri" (2026, Ranjith, Shweta Mohan, Pa. Vijay)
        val pokkiriInput = com.applemusicoffline.app.data.GlobalTrack(
            trackId = 999L,
            title = "Tamil Tamil From Pokkiri",
            artist = "Mani Sharma, Ranjith, Shweta Mohan, Pa. Vijay",
            album = "Pokkiri",
            collectionId = 0L,
            year = 2026,
            genre = "Tamil",
            durationMs = 292_000L,
            artworkUrl = null,
            previewUrl = null,
            musicDirectorHint = "Mani Sharma"
        )
        val cleanBuilt = GlobalMusicClient.buildTelegramMessage(
            pokkiriInput, includeSongName = true, includeYear = false, includeDirector = false,
            includeArtist = false, includeAlbum = true, language = "None"
        )
        println("=== buildTelegramMessage(Pokkiri) === '$cleanBuilt'")
        assertTrue("buildTelegramMessage corrupted title: $cleanBuilt", cleanBuilt.equals("Tamil Tamil Pokkiri", ignoreCase = true))

        val vRes = GlobalMusicClient.verifyAndCorrectTrackWithAi(
            track = pokkiriInput,
            userQuery = "Tamil Tamil From Pokkiri Pokkiri",
            geminiApiKey = ""
        )
        println("=== VERIFY Pokkiri === title='${vRes.correctedTrack.title}' album='${vRes.correctedTrack.album}' year=${vRes.correctedTrack.year} lang='${vRes.language}' query='${vRes.searchQuery}' summary='${vRes.summary}'")
        assertTrue("Pokkiri did not resolve to Nee Mutham Ondru: ${vRes.correctedTrack.title}", vRes.correctedTrack.title.contains("Nee Mutham Ondru", ignoreCase = true))
        assertTrue("Pokkiri year was not fixed to 2007: ${vRes.correctedTrack.year}", vRes.correctedTrack.year == 2007)
    }

    @Test
    fun verifyFiveMoviesAllSongsFromAppleMusic() = runBlocking {
        data class MovieCase(
            val label: String,
            val collectionId: Long,
            val albumName: String,
            val year: Int,
            val mustMatch: Map<String, String> = emptyMap()
        )
        val suites = listOf(
            // Test 1: Villu (all 8 songs fetched straight from Apple Music)
            MovieCase(
                label = "Test 1: Villu (2009)",
                collectionId = 1705942047L,
                albumName = "Villu",
                year = 2009,
                mustMatch = mapOf(
                    "Hey Rama" to "Hey Rama Rama",
                    "Nee Kobapattal" to "Nee Kobapattaal",
                    "Daddy Mummy" to "Daddy Mummy",
                    "Vaada Maappilley" to "Vaada Maappilley"
                )
            ),
            // Test 2: Pokkiri (all 8 songs — incl. "Tamil Tamil" -> "Nee Mutham Ondru" & Remix!)
            MovieCase(
                label = "Test 2: Pokkiri (2007)",
                collectionId = 1874967020L,
                albumName = "Pokkiri",
                year = 2007,
                mustMatch = mapOf(
                    "Tamil Tamil (From" to "Nee Mutham Ondru",
                    "Tamil Tamil (Remix" to "Nee Mutham Ondru (Remix)",
                    "Dol Dol" to "Dole Dole Than",
                    "Yen Chellaperu" to "En Chella Peru Apple"
                )
            ),
            // Test 3: Ghilli / Gilli (spelling mismatch test — MUST stay Tamil, NEVER Kannada!)
            MovieCase(
                label = "Test 3: Gilli/Ghilli (2004)",
                collectionId = 1874971765L,
                albumName = "Gilli",
                year = 2004,
                mustMatch = mapOf(
                    "Appadipodu" to "Appadi Podu",
                    "Gillie" to "Soora Thenga",
                    "Kokkorakko" to "Kokkarakko"
                )
            ),
            // Test 4: Imaikkaa Nodigal ("Neeyum Naanum Anbe" — MUST stay Tamil, NEVER Telugu dub!)
            MovieCase(
                label = "Test 4: Imaikkaa Nodigal (2018)",
                collectionId = 1403853568L,
                albumName = "Imaikkaa Nodigal",
                year = 2018,
                mustMatch = mapOf(
                    "Neeyum Naanum Anbe" to "Neeyum Naanum Anbe",
                    "Kadhalikathey" to "Kadhalikathey",
                    "Vilambara Idaiveli" to "Vilambara Idaiveli"
                )
            ),
            // Test 5: Azhagiya Tamil Magan (spelling mismatch test!)
            MovieCase(
                label = "Test 5: Azhagiya Tamil Magan (2007)",
                collectionId = 561074823L,
                albumName = "Azagiya Tamilmagan",
                year = 2007,
                mustMatch = mapOf(
                    "Ella Pugazhum" to "Ella Pugazhum",
                    "Valayapatti" to "Valayapatti"
                )
            )
        )

        var totalTracksChecked = 0
        for (suite in suites) {
            var tracks = GlobalMusicClient.fetchAlbumTracks(suite.collectionId)
            if (tracks.isEmpty()) {
                val (_, fallbackTracks) = GlobalMusicClient.fetchMovieSoundtrack(
                    PersonMovie(suite.albumName, suite.year, "Tamil")
                )
                tracks = fallbackTracks
            }
            println("\n=== ${suite.label} (${tracks.size} Apple Music tracks) ===")
            assertTrue("${suite.label} returned 0 tracks", tracks.isNotEmpty())
            for (trk in tracks) {
                totalTracksChecked++
                val res = GlobalMusicClient.verifyAndCorrectTrackWithAi(
                    track = trk,
                    userQuery = GlobalMusicClient.buildTelegramMessage(
                        trk, true, false, false, false, true, "None"
                    ),
                    geminiApiKey = ""
                )
                println("  IN:  '${trk.title}' | artist='${trk.artist}' | yr=${trk.year} | dur=${trk.durationMs / 1000}s")
                println("  OUT: '${res.correctedTrack.title}' | artist='${res.correctedTrack.artist}' | yr=${res.correctedTrack.year} | lang=${res.language} | q='${res.searchQuery}'")
                assertTrue("${suite.label}: empty output title for ${trk.title}", res.correctedTrack.title.isNotBlank())
                assertTrue("${suite.label}: stray quote in title: ${res.correctedTrack.title}", !res.correctedTrack.title.contains('"'))
                assertTrue("${suite.label}: empty artist for ${trk.title}", res.correctedTrack.artist.isNotBlank())
                assertTrue("${suite.label}: year mismatch for ${trk.title}: got ${res.correctedTrack.year}, expected ${suite.year}", res.correctedTrack.year == suite.year)
                assertTrue("${suite.label}: wrong language for ${trk.title}: ${res.language}", res.language == null || res.language.equals("Tamil", true))
                if (suite.albumName == "Villu" && trk.title == "Jalsa Jalsa" && trk.durationMs in 235_000L..245_000L) {
                    assertTrue("Villu Jalsa Jalsa 240s should match Remix, got '${res.correctedTrack.title}'", res.correctedTrack.title.contains("Remix", true))
                }
                for ((inputSubstr, expectedSubstr) in suite.mustMatch) {
                    val isRemixKey = inputSubstr.contains("Remix", true)
                    val isRemixTrack = trk.title.contains("Remix", true)
                    if (trk.title.contains(inputSubstr, ignoreCase = true) && isRemixKey == isRemixTrack) {
                        val normOut = res.correctedTrack.title.lowercase().replace(Regex("[^a-z0-9]"), "")
                        val normExp = expectedSubstr.lowercase().replace(Regex("[^a-z0-9]"), "")
                        assertTrue(
                            "${suite.label}: '${trk.title}' expected '$expectedSubstr' but got '${res.correctedTrack.title}'",
                            normOut == normExp || normOut.contains(normExp) || normExp.contains(normOut)
                        )
                    }
                }
            }
        }
        println("\n=== ALL 5 MOVIE TESTS COMPLETE: $totalTracksChecked tracks verified ===")
    }

    @Test
    fun verifyArtistDurationSpacingAndMusicBrainzEdgeCases() = runBlocking {
        // Case A: Wrong title ("Tamil Tamil") + slightly shifted duration (281s vs official 292s, -11s!) + artists
        val shiftedDur = com.applemusicoffline.app.data.GlobalTrack(
            trackId = 1001L,
            title = "Tamil Tamil",
            artist = "Mani Sharma, Ranjith, Shweta Mohan, Pa. Vijay",
            album = "Pokkiri",
            collectionId = 0L,
            year = 2026,
            genre = "Tamil",
            durationMs = 281_000L,
            artworkUrl = null,
            previewUrl = null,
            musicDirectorHint = "Mani Sharma"
        )
        val resA = GlobalMusicClient.verifyAndCorrectTrackWithAi(shiftedDur, "Tamil Tamil Pokkiri", "")
        println("=== EDGE A (shifted dur -11s) === '${resA.correctedTrack.title}' | yr=${resA.correctedTrack.year} | artist='${resA.correctedTrack.artist}' | summary='${resA.summary}'")
        assertTrue("Edge A failed: ${resA.correctedTrack.title}", resA.correctedTrack.title.contains("Nee Mutham Ondru", true))
        assertTrue("Edge A should report matched title: ${resA.summary}", resA.summary.contains("Matched title", true))
        assertTrue("Edge A wrong year: ${resA.correctedTrack.year}", resA.correctedTrack.year == 2007)

        // Case B: Missing spaces / spelling issue ("NeeMuthamOndru")
        val badSpacing = shiftedDur.copy(trackId = 1002L, title = "NeeMuthamOndru", durationMs = 292_000L)
        val resB = GlobalMusicClient.verifyAndCorrectTrackWithAi(badSpacing, "NeeMuthamOndru Pokkiri", "")
        println("=== EDGE B (bad spacing) === '${resB.correctedTrack.title}' | summary='${resB.summary}'")
        assertTrue("Edge B failed spacing fix: '${resB.correctedTrack.title}'", resB.correctedTrack.title.equals("Nee Mutham Ondru", true))
        assertTrue("Edge B should report spelling/spacing: ${resB.summary}", resB.summary.contains("Spelling/spacing", true))

        // Case C: Single-release album name `Tamil Tamil (From "Pokkiri") - Single`
        val singleAlbum = shiftedDur.copy(
            trackId = 1003L,
            title = "Tamil Tamil (From \"Pokkiri\")",
            album = "Tamil Tamil (From \"Pokkiri\") - Single",
            durationMs = 292_000L
        )
        val resC = GlobalMusicClient.verifyAndCorrectTrackWithAi(singleAlbum, "Tamil Tamil", "")
        println("=== EDGE C (single album extraction) === title='${resC.correctedTrack.title}' album='${resC.correctedTrack.album}' summary='${resC.summary}'")
        assertTrue("Edge C failed album extraction: album='${resC.correctedTrack.album}' title='${resC.correctedTrack.title}'",
            resC.correctedTrack.album.equals("Pokkiri", true) && resC.correctedTrack.title.contains("Nee Mutham Ondru", true))

        // Case D: Missing duration (0L) — match purely via artists inside movie tracklist
        val noDur = shiftedDur.copy(trackId = 1004L, durationMs = 0L)
        val resD = GlobalMusicClient.verifyAndCorrectTrackWithAi(noDur, "Tamil Tamil Pokkiri", "")
        println("=== EDGE D (no duration, artists only) === '${resD.correctedTrack.title}' | summary='${resD.summary}'")
        assertTrue("Edge D failed artist-only match: ${resD.correctedTrack.title}", resD.correctedTrack.title.contains("Nee Mutham Ondru", true))

        // Case E: 30s preview duration ignored (must NOT treat 30s as real song length!)
        val previewDur = shiftedDur.copy(trackId = 1005L, durationMs = 30_000L)
        val resE = GlobalMusicClient.verifyAndCorrectTrackWithAi(previewDur, "Tamil Tamil Pokkiri", "")
        println("=== EDGE E (30s preview ignored) === '${resE.correctedTrack.title}' | summary='${resE.summary}'")
        assertTrue("Edge E failed with 30s preview dur: ${resE.correctedTrack.title}", resE.correctedTrack.title.contains("Nee Mutham Ondru", true))

        // Case F: Spelling/spacing on Ghilli ("Appadipodu" -> "Appadi Podu")
        val ghilliSp = com.applemusicoffline.app.data.GlobalTrack(
            trackId = 1006L,
            title = "Appadipodu",
            artist = "KK, Anuradha Sriram",
            album = "Gilli",
            collectionId = 0L,
            year = 2004,
            genre = "Tamil",
            durationMs = 350_000L,
            artworkUrl = null,
            previewUrl = null,
            musicDirectorHint = "Vidyasagar"
        )
        val resF = GlobalMusicClient.verifyAndCorrectTrackWithAi(ghilliSp, "Appadipodu Gilli", "")
        println("=== EDGE F (Ghilli spacing/spelling) === '${resF.correctedTrack.title}' | summary='${resF.summary}'")
        assertTrue("Edge F failed: '${resF.correctedTrack.title}'", resF.correctedTrack.title.equals("Appadi Podu", true))
        assertTrue("Edge F should report spelling/spacing: ${resF.summary}", resF.summary.contains("Spelling/spacing", true))

        // Case G: Non-working / invalid Gemini key must NEVER return "Verification timed out" or discard Wiki/MB match!
        val tFakeAi = System.currentTimeMillis()
        val resG = GlobalMusicClient.verifyAndCorrectTrackWithAi(shiftedDur, "Tamil Tamil Pokkiri", "INVALID_TEST_KEY_12345")
        val fakeAiMs = System.currentTimeMillis() - tFakeAi
        println("=== EDGE G (invalid Gemini key fallback, ${fakeAiMs}ms) === '${resG.correctedTrack.title}' | summary='${resG.summary}'")
        assertTrue("Edge G returned timeout fallback!", !resG.summary.contains("Verification timed out", true))
        assertTrue("Edge G lost Wikipedia/MB match: ${resG.correctedTrack.title}", resG.correctedTrack.title.contains("Nee Mutham Ondru", true))
        assertTrue("Edge G took too long: ${fakeAiMs}ms", fakeAiMs < 12_000L)
    }
}
