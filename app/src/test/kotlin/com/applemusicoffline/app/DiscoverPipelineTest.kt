package com.applemusicoffline.app

import com.applemusicoffline.app.data.GlobalMusicClient
import com.applemusicoffline.app.data.MovieSortOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverPipelineTest {

    private data class Case(val role: String, val name: String, val isActor: Boolean, val wiki: String?)

    @Test
    fun verifyAllEightPeopleAndSearchAndNonFilmAndLanguageFilters() = runBlocking {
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
            println("=== [${c.role}] ${c.name} === total=${list.size} (${totalMs}ms) | tamil=${tamil.size}")
            println("  top5 NEWEST: ${newest.take(5).joinToString { "${it.title} (${it.year ?: "?"} ${it.language})" }}")
            assertTrue("${c.name} too few: ${list.size}", list.size >= 10)
            assertTrue("${c.name} too slow: ${totalMs}ms", totalMs < 15_000L)
        }

        // Also test universal search bar path + A. R. Rahman Albums & Singles folder
        val sArr = GlobalMusicClient.searchGlobal("A. R. Rahman", languageFilter = "All")
        println("=== searchGlobal('A. R. Rahman') === people=${sArr.matchedPeople.size} albums=${sArr.albums.size} tracks=${sArr.tracks.size}")
        assertTrue("searchGlobal A. R. Rahman empty", sArr.albums.isNotEmpty() || sArr.tracks.isNotEmpty())

        val sNonFilm = GlobalMusicClient.fetchDirectorNonFilmAlbums("A. R. Rahman")
        println("=== fetchDirectorNonFilmAlbums('A. R. Rahman') === tracks=${sNonFilm.size}")
        assertTrue("nonFilm empty", sNonFilm.isNotEmpty())
    }
}
