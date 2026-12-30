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

        val bannedRegex = Regex("""film\s+story|director\s+special|international\s+version|rendition|elroe|elroie""", RegexOption.IGNORE_CASE)
        var vijayList: List<PersonMovie> = emptyList()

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
        }

        // Verify Vijay count is realistic (~69 films, NOT 229!)
        println("=== VIJAY CHECK === size=${vijayList.size}")
        assertTrue("Vijay count out of realistic range: ${vijayList.size}", vijayList.size in 55..110)

        // Verify Nanban resolves to real Nanban (2012), NOT "Nanban Oruvan Vantha Piragu"
        val nanbanMovie = vijayList.firstOrNull { it.title.equals("Nanban", ignoreCase = true) }
            ?: PersonMovie("Nanban", 2012, "Tamil")
        val tNanban = System.currentTimeMillis()
        val (nanbanAlb, nanbanTracks) = GlobalMusicClient.fetchMovieSoundtrack(nanbanMovie, "Vijay")
        val nanbanMs = System.currentTimeMillis() - tNanban
        println("=== SOUNDTRACK Nanban (${nanbanMs}ms) === album='${nanbanAlb?.name}' (${nanbanAlb?.year}) tracks=${nanbanTracks.size} previews=${nanbanTracks.count { !it.previewUrl.isNullOrBlank() }}")
        assertTrue("Nanban soundtrack empty", nanbanTracks.isNotEmpty())
        assertFalse("Nanban matched wrong movie: ${nanbanAlb?.name}", nanbanAlb?.name.orEmpty().contains("Oruvan", ignoreCase = true))
        assertTrue("Nanban missing demo previewUrl", nanbanTracks.all { !it.previewUrl.isNullOrBlank() })

        // Verify Sarkar (2018) loads quickly + cached re-open is instant + all have previewUrl
        val sarkarMovie = vijayList.firstOrNull { it.title.equals("Sarkar", ignoreCase = true) }
            ?: PersonMovie("Sarkar", 2018, "Tamil")
        val tSarkar = System.currentTimeMillis()
        val (sarkarAlb, sarkarTracks) = GlobalMusicClient.fetchMovieSoundtrack(sarkarMovie, "Vijay")
        val sarkarMs = System.currentTimeMillis() - tSarkar
        val tSarkarCache = System.currentTimeMillis()
        GlobalMusicClient.fetchMovieSoundtrack(sarkarMovie, "Vijay")
        val sarkarCacheMs = System.currentTimeMillis() - tSarkarCache
        println("=== SOUNDTRACK Sarkar (${sarkarMs}ms, cached=${sarkarCacheMs}ms) === album='${sarkarAlb?.name}' (${sarkarAlb?.year}) tracks=${sarkarTracks.size} previews=${sarkarTracks.count { !it.previewUrl.isNullOrBlank() }}")
        assertTrue("Sarkar soundtrack empty", sarkarTracks.isNotEmpty())
        assertTrue("Sarkar too slow: ${sarkarMs}ms", sarkarMs < 6_000L)
        assertTrue("Sarkar missing demo previewUrl", sarkarTracks.all { !it.previewUrl.isNullOrBlank() })

        // Verify Jilla (2014) soundtrack
        val jillaMovie = vijayList.firstOrNull { it.title.equals("Jilla", ignoreCase = true) }
            ?: PersonMovie("Jilla", 2014, "Tamil")
        val tJilla = System.currentTimeMillis()
        val (jillaAlb, jillaTracks) = GlobalMusicClient.fetchMovieSoundtrack(jillaMovie, "Vijay")
        val jillaMs = System.currentTimeMillis() - tJilla
        println("=== SOUNDTRACK Jilla (${jillaMs}ms) === album='${jillaAlb?.name}' (${jillaAlb?.year}) tracks=${jillaTracks.size} previews=${jillaTracks.count { !it.previewUrl.isNullOrBlank() }}")
        assertTrue("Jilla soundtrack empty", jillaTracks.isNotEmpty())
        assertTrue("Jilla missing demo previewUrl", jillaTracks.all { !it.previewUrl.isNullOrBlank() })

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
    }
}
