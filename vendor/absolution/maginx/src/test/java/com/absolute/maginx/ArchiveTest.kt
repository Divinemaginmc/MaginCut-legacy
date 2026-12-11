package com.absolute.maginx

import com.absolute.maginx.ai.CoreIdentity
import com.absolute.maginx.ai.Knowledge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The creator's stored archive (Rolent, Angela, Mishael, the rivalry) is found for the right questions. */
class ArchiveTest {
    private val sections = Knowledge.parse("archive", File("src/main/assets/knowledge/archive.md").readText())

    private fun ask(q: String, persona: String = "default", quick: Boolean = true): List<Knowledge.Section> {
        val (max, budget) = Knowledge.budgetFor(persona, q)
        return Knowledge.pick(sections, q, Knowledge.packsForTurn(persona, q, quick), max, budget)
    }

    @Test
    fun archiveParsesIntoChapters() {
        assertTrue(sections.size >= 15)
        assertTrue(sections.any { it.title.contains("chapter 9", true) })
        assertTrue(sections.all { it.text.length < 9000 })
    }

    @Test
    fun quickQuestionsStillGetTheArchive() {
        val who = ask("who is rolent")
        assertTrue(who.isNotEmpty())
        assertTrue(who.first().title.startsWith("Who is Rolent"))
        assertTrue(ask("Who are Rolent's friends?").any { it.title.contains("friends") })
        assertTrue(ask("what did rolent do").any { it.title.contains("What Rolent did") })
    }

    @Test
    fun enemyAndRivalry() {
        val enemy = ask("who is your enemy")
        assertTrue(enemy.any { it.title.contains("Angela Rivalry") })
        assertTrue(enemy.first { it.title.contains("Angela Rivalry") }.text.contains("Vihenda"))
        assertTrue(ask("tell me about angela vihenda", "psychoroast", quick = false).any { it.title.contains("Rivalry") })
    }

    @Test
    fun fullStoryGetsManyChapters() {
        val story = ask("tell me the full story of rolent and angela, season one chapter by chapter", quick = false)
        assertTrue(story.size >= 4)
        assertTrue(story.sumOf { it.text.length } <= 9000)
    }

    @Test
    fun otherChatsAreUnchanged() {
        assertFalse(Knowledge.aboutArchive("write a poem about the sea"))
        assertTrue(Knowledge.packsForTurn("default", "hi there", quick = true).isEmpty())
        assertEquals(2 to 3200, Knowledge.budgetFor("default", "explain photosynthesis"))
        assertTrue(CoreIdentity.fragCrew.contains("Vihenda"))
        assertTrue(CoreIdentity.fragCrew.contains("stop immediately"))
    }
}
