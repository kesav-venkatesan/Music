package com.applemusicoffline.app

import com.applemusicoffline.app.data.AiPlaylistCurator
import com.applemusicoffline.app.data.AnalyzedSongMetadata
import com.applemusicoffline.app.data.PromptRole
import com.applemusicoffline.app.data.SongMetaAiAnalyzer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartPlaylistAndDisambiguationTest {

    @Test
    fun verifyStrictPersonDisambiguationForVijay() {
        assertTrue(SongMetaAiAnalyzer.exactPersonMatches("Vijay", "Vijay"))
        assertTrue(SongMetaAiAnalyzer.exactPersonMatches("Vijay", "Thalapathy Vijay"))
        assertTrue(SongMetaAiAnalyzer.exactPersonMatches("Vijay", "Joseph Vijay"))

        // Must strictly exclude every other Vijay!
        val blocked = listOf(
            "Vijay Antony",
            "Vijay Deverakonda",
            "Vijay Devarakonda",
            "Vijay Sethupathi",
            "Vijay Yesudas",
            "Vijay Prakash",
            "Vijay Narain",
            "Pa. Vijay",
            "Vijayalakshmi",
            "Vijay Kumar"
        )
        for (other in blocked) {
            assertFalse("Vijay MUST NOT match '$other'", SongMetaAiAnalyzer.exactPersonMatches("Vijay", other))
        }
        assertFalse("Vijay Antony MUST NOT match standalone Vijay", SongMetaAiAnalyzer.exactPersonMatches("Vijay Antony", "Vijay"))
        assertTrue(SongMetaAiAnalyzer.exactPersonMatches("Vijay Devarakonda", "Vijay Deverakonda"))
        assertTrue(SongMetaAiAnalyzer.exactPersonMatches("Anirudh", "Anirudh Ravichander"))
    }

    @Test
    fun verifyPromptIntentParsing() {
        val actorVijay = AiPlaylistCurator.parsePromptIntent("create a playlist for actor Vijay")
        assertEquals(PromptRole.ACTOR, actorVijay.role)
        assertEquals("Vijay", actorVijay.canonicalEntity)

        val bareVijay = AiPlaylistCurator.parsePromptIntent("Vijay hits")
        assertEquals(PromptRole.ACTOR, bareVijay.role)
        assertEquals("Vijay", bareVijay.canonicalEntity)

        val vijayAntony = AiPlaylistCurator.parsePromptIntent("Vijay Antony")
        assertEquals(PromptRole.MUSIC_DIRECTOR, vijayAntony.role)
        assertEquals("Vijay Antony", vijayAntony.canonicalEntity)

        val vijayDev = AiPlaylistCurator.parsePromptIntent("Vijay Devarakonda")
        assertEquals(PromptRole.ACTOR, vijayDev.role)
        assertEquals("Vijay Deverakonda", vijayDev.canonicalEntity)

        val singerVijay = AiPlaylistCurator.parsePromptIntent("singer Vijay")
        assertEquals(PromptRole.SINGER, singerVijay.role)
        assertEquals("Vijay", singerVijay.canonicalEntity)

        val happyFun = AiPlaylistCurator.parsePromptIntent("happy for fun song")
        assertEquals(PromptRole.GENRE_MOOD, happyFun.role)
        assertTrue("Expected Jolly & Happy in ${happyFun.moodBuckets}", "Jolly & Happy" in happyFun.moodBuckets)

        val anirudh = AiPlaylistCurator.parsePromptIntent("Anirudh")
        assertEquals(PromptRole.MUSIC_DIRECTOR, anirudh.role)
        assertEquals("Anirudh Ravichander", anirudh.canonicalEntity)

        val pooja = AiPlaylistCurator.parsePromptIntent("Pooja Hegde")
        assertEquals(PromptRole.ACTRESS, pooja.role)
        assertEquals("Pooja Hegde", pooja.canonicalEntity)
    }

    @Test
    fun verifySongNameDedupAndRoleFiltering() {
        // Dedup check: "Jolly O Gymkhana" and "Jolly O Gymkhana (From \"Beast\")" share identical song-name key
        val k1 = SongMetaAiAnalyzer.normalizedSongNameKey("Jolly O Gymkhana")
        val k2 = SongMetaAiAnalyzer.normalizedSongNameKey("Jolly O Gymkhana (From \"Beast\")")
        assertEquals(k1, k2)

        val beastMeta = AnalyzedSongMetadata(
            genres = listOf("Jolly & Happy", "Party & Dance"),
            singers = listOf("Vijay", "Anirudh Ravichander"),
            actors = listOf("Vijay"),
            actresses = listOf("Pooja Hegde"),
            musicDirector = "Anirudh Ravichander"
        )
        val nakkaMeta = AnalyzedSongMetadata(
            genres = listOf("Mass & Kuthu"),
            singers = listOf("Vijay Antony"),
            actors = listOf("Nakul"),
            musicDirector = "Vijay Antony"
        )
        val inkemMeta = AnalyzedSongMetadata(
            genres = listOf("Love & Romance"),
            singers = listOf("Sid Sriram"),
            actors = listOf("Vijay Deverakonda"),
            actresses = listOf("Rashmika Mandanna"),
            musicDirector = "Gopi Sundar"
        )
        val prakashMeta = AnalyzedSongMetadata(
            genres = listOf("Love & Romance"),
            singers = listOf("Vijay Prakash", "Suzanne"),
            actors = listOf("Silambarasan TR"),
            musicDirector = "A. R. Rahman"
        )

        val catalog = listOf("Jolly O Gymkhana" to beastMeta, "Naaka Mukka" to nakkaMeta, "Inkem Inkem" to inkemMeta, "Hosanna" to prakashMeta)
        val actorVijayHits = catalog.filter { SongMetaAiAnalyzer.listContainsExactPerson("Vijay", it.second.actors) }.map { it.first }
        assertEquals(listOf("Jolly O Gymkhana"), actorVijayHits)

        val singerVijayHits = catalog.filter { SongMetaAiAnalyzer.listContainsExactPerson("Vijay", it.second.singers) }.map { it.first }
        assertEquals(listOf("Jolly O Gymkhana"), singerVijayHits)

        val vijayAntonyHits = catalog.filter { SongMetaAiAnalyzer.exactPersonMatches("Vijay Antony", it.second.musicDirector) }.map { it.first }
        assertEquals(listOf("Naaka Mukka"), vijayAntonyHits)

        val poojaHits = catalog.filter { SongMetaAiAnalyzer.listContainsExactPerson("Pooja Hegde", it.second.actresses) }.map { it.first }
        assertEquals(listOf("Jolly O Gymkhana"), poojaHits)

        val jollyHits = catalog.filter { it.second.genres.any { g -> SongMetaAiAnalyzer.canonicalizeGenreBucket(g) == "Jolly & Happy" } }.map { it.first }
        assertEquals(listOf("Jolly O Gymkhana"), jollyHits)
    }

    @Test
    fun verifyLiveBeastJollyOGymkhanaAnalysis() = runBlocking {
        val meta = SongMetaAiAnalyzer.analyzeSong(
            title = "Jolly O Gymkhana",
            artist = "Vijay, Anirudh Ravichander",
            albumArtist = "Anirudh Ravichander",
            album = "Beast",
            year = 2022,
            genre = "Tamil",
            geminiApiKey = ""
        )
        println("=== LIVE BEAST ANALYSIS === genres=${meta.genres} actors=${meta.actors} actresses=${meta.actresses} composer='${meta.musicDirector}' singers=${meta.singers} yr=${meta.year} lang='${meta.language}'")
        assertTrue("Expected Jolly & Happy in ${meta.genres}", "Jolly & Happy" in meta.genres)
        assertTrue("Expected Vijay in actors ${meta.actors}", "Vijay" in meta.actors)
        assertTrue("Expected Pooja Hegde in actresses ${meta.actresses}", "Pooja Hegde" in meta.actresses)
        assertTrue("Expected Anirudh in composer '${meta.musicDirector}'", meta.musicDirector.contains("Anirudh", true))
        assertTrue("Expected Vijay in singers ${meta.singers}", "Vijay" in meta.singers)
    }
}
