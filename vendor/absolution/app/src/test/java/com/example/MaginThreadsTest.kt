package com.example

import com.example.ai.magin.MaginThread
import com.example.ai.magin.MaginThreadCodec
import com.example.ai.magin.MaginThreadLogic
import com.example.ai.magin.MaginThreadStore
import com.example.model.AssistantMessage
import com.example.ui.maginx.MaginXBlocks
import com.example.ui.maginx.maginXGreeting
import com.example.ui.maginx.maginXSuggestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

/** v-2:5 MAGIN-X threads: store round-trip, date groups, titles, migration, 200 cap, markdown blocks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MaginThreadsTest {

    private val day = 24L * 60 * 60 * 1000

    private fun msg(id: String, user: Boolean, text: String, ts: Long = 1_000L) =
        AssistantMessage(id = id, isUser = user, text = text, timestampMillis = ts)

    private fun thread(id: String, updated: Long, pinned: Boolean = false, archived: Boolean = false) =
        MaginThread(id = id, title = id, createdAt = updated, updatedAt = updated, pinned = pinned, archived = archived)

    @Test
    fun fallbackTitleUsesFirstSixWords() {
        assertEquals("What should I cook tonight with…", MaginThreadLogic.fallbackTitle("what should I cook tonight with rice and beans"))
        assertEquals("Hello there", MaginThreadLogic.fallbackTitle("  hello   there "))
        assertEquals(MaginThreadLogic.NEW_CHAT_TITLE, MaginThreadLogic.fallbackTitle("   "))
        assertEquals(MaginThreadLogic.NEW_CHAT_TITLE, MaginThreadLogic.fallbackTitle(null))
        assertEquals("Bold words here", MaginThreadLogic.fallbackTitle("**bold** words\nhere"))
    }

    @Test
    fun sanitizeTitleCleansModelOutput() {
        assertEquals("Cooking Rice Tonight", MaginThreadLogic.sanitizeTitle("\"Cooking Rice Tonight.\""))
        assertEquals("Trip plan", MaginThreadLogic.sanitizeTitle("Title: Trip plan\nextra line"))
        assertNull(MaginThreadLogic.sanitizeTitle(""))
        assertNull(MaginThreadLogic.sanitizeTitle(null))
        assertTrue(MaginThreadLogic.sanitizeTitle("x".repeat(80))!!.length <= 48)
    }

    @Test
    fun groupsByDateWithPinnedFirstAndArchivedLast() {
        val now = MaginThreadLogic.startOfDay(System.currentTimeMillis()) + 12 * 60 * 60 * 1000L
        val groups = MaginThreadLogic.group(
            listOf(
                thread("today", now - 1000),
                thread("yest", now - day),
                thread("week", now - 4 * day),
                thread("month", now - 20 * day),
                thread("old", now - 90 * day),
                thread("pin", now - 90 * day, pinned = true),
                thread("arch", now, archived = true)
            ),
            now
        )
        assertEquals(listOf("Pinned", "Today", "Yesterday", "Previous 7 days", "Previous 30 days", "Older", "Archived"), groups.map { it.label })
        assertEquals(listOf("pin"), groups[0].threads.map { it.id })
        assertEquals(listOf("today"), groups[1].threads.map { it.id })
        assertEquals(listOf("yest"), groups[2].threads.map { it.id })
        assertEquals(listOf("old"), groups[5].threads.map { it.id })
        assertEquals(listOf("arch"), groups[6].threads.map { it.id })
    }

    @Test
    fun capArchivesOldestUnpinnedFirst() {
        val list = (1..5).map { thread("t$it", it * 1000L, pinned = it == 1) }
        val capped = MaginThreadLogic.enforceCap(list, max = 3)
        val archived = capped.filter { it.archived }.map { it.id }.toSet()
        // t1 is the oldest but pinned, so t2 and t3 go.
        assertEquals(setOf("t2", "t3"), archived)
        assertEquals(3, capped.count { !it.archived })
        // Under the cap nothing changes.
        assertEquals(list, MaginThreadLogic.enforceCap(list, max = 10))
    }

    @Test
    fun legacySingleChatMovesIntoFirstThread() {
        assertNull(MaginThreadLogic.migrateLegacy(emptyList()))
        val legacy = listOf(msg("1", true, "plan my week please", 5_000L), msg("2", false, "Sure! Here's a plan.", 6_000L))
        val (row, msgs) = MaginThreadLogic.migrateLegacy(legacy, now = 10_000L)!!
        assertEquals("Plan my week please", row.title)
        assertEquals(5_000L, row.createdAt)
        assertEquals(2, row.messageCount)
        assertEquals(legacy, msgs)
    }

    @Test
    fun touchKeepsUserTitlesAndUpdatesPreview() {
        val renamed = thread("a", 1L).copy(title = "My trip", autoTitle = false)
        val t = MaginThreadLogic.touch(renamed, listOf(msg("1", true, "hello"), msg("2", false, "Hi   there")), now = 99L)
        assertEquals("My trip", t.title)
        assertEquals("Hi there", t.preview)
        assertEquals(99L, t.updatedAt)
    }

    @Test
    fun searchMatchesTitleAndPreview() {
        val list = listOf(thread("a", 1L).copy(title = "Rice recipes"), thread("b", 2L).copy(preview = "about RICE"), thread("c", 3L))
        assertEquals(setOf("a", "b"), MaginThreadLogic.search(list, "rice").map { it.id }.toSet())
        assertEquals(3, MaginThreadLogic.search(list, " ").size)
    }

    @Test
    fun messagesRoundTripThroughJson() {
        val m = AssistantMessage(
            id = "m1", isUser = false, text = "Answer with \"quotes\" and\nnew lines",
            suggestedQuery = "cats", imageThumbnails = listOf("https://x/1.jpg"), timestampMillis = 42L,
            autoSavedMemoryId = "mem", autoSavedTitle = "T", autoSavedReminderLabel = "Tomorrow", autoSaveUndone = true,
            coreTag = "⚡ ONLINE CORE", engineLabel = "groq", maginImageQuery = "dragon", maginImageUrl = "https://x/d.png",
            maginImageLoading = true, actionChips = listOf("🐉 Nyxara summoned"), feedback = -1
        )
        val back = MaginThreadCodec.messagesFromJson(MaginThreadCodec.messagesToJson("t", listOf(m, msg("u", true, "q"))))
        assertEquals(2, back.size)
        assertEquals(m.copy(maginImageLoading = false), back[0])
        assertEquals("q", back[1].text)
        assertTrue(MaginThreadCodec.messagesFromJson("not json").isEmpty())
    }

    @Test
    fun storeSavesLoadsDeletesAndSweeps() {
        val dir = Files.createTempDirectory("mx").toFile()
        val store = MaginThreadStore(dir)
        val row = thread("t_abc", 7L).copy(title = "Hello", pinned = true)
        store.saveIndex(listOf(row))
        store.saveMessages(row.id, listOf(msg("1", true, "hello world")))
        store.saveMessages("t_orphan", listOf(msg("2", true, "lost")))
        assertEquals(listOf(row), store.loadIndex())
        assertEquals("hello world", store.loadMessages(row.id).single().text)
        assertEquals(setOf("t_abc"), store.bodyMatches(listOf("t_abc", "t_orphan"), "WORLD"))
        assertTrue(store.bodyMatches(listOf("t_abc"), "he").isEmpty()) // under 3 letters
        store.sweepOrphans(setOf(row.id))
        assertTrue(store.loadMessages("t_orphan").isEmpty())
        store.delete(row.id)
        assertTrue(store.loadMessages(row.id).isEmpty())
        dir.deleteRecursively()
    }

    @Test
    fun transcriptAndRegenerateIndex() {
        val msgs = listOf(msg("1", true, "Q1"), msg("2", false, "A1"), msg("3", true, "Q2"), msg("4", false, "A2"))
        assertEquals(2, MaginThreadLogic.lastUserIndex(msgs))
        assertEquals(-1, MaginThreadLogic.lastUserIndex(emptyList()))
        val text = MaginThreadLogic.transcript("Chat", msgs)
        assertTrue(text.startsWith("MAGIN-X · Chat"))
        assertTrue(text.contains("You: Q2") && text.contains("MAGIN-X: A2"))
    }

    @Test
    fun markdownBlocksParseHeadingsListsCodeTables() {
        val blocks = MaginXBlocks.parse(
            """
            # Title
            Some **text**
            continues here

            - one
              - nested
            2. second
            ```kotlin
            val x = 1
            ```
            | A | B |
            |---|---|
            | 1 | 2 |
            > quoted
            ---
            """.trimIndent()
        )
        assertEquals(MaginXBlocks.Block.Heading(1, "Title"), blocks[0])
        assertEquals(MaginXBlocks.Block.Paragraph("Some **text**\ncontinues here"), blocks[1])
        assertEquals(MaginXBlocks.Block.Bullet("one", 0), blocks[2])
        assertEquals(MaginXBlocks.Block.Bullet("nested", 1), blocks[3])
        assertEquals(MaginXBlocks.Block.Numbered("2", "second"), blocks[4])
        assertEquals(MaginXBlocks.Block.Code("kotlin", "val x = 1"), blocks[5])
        assertEquals(MaginXBlocks.Block.Table(listOf(listOf("A", "B"), listOf("1", "2"))), blocks[6])
        assertEquals(MaginXBlocks.Block.Quote("quoted"), blocks[7])
        assertEquals(MaginXBlocks.Block.Rule, blocks[8])
        assertEquals(9, blocks.size)
    }

    @Test
    fun greetingAndSuggestions() {
        assertEquals("What's on your mind?", maginXGreeting("Jevi", roll = 1))
        assertEquals("What's on your mind?", maginXGreeting("Shadow_01", roll = 0))
        assertTrue(maginXGreeting("Jevi Apex", roll = 0).endsWith(", Jevi, what's on your mind?"))
        val s = maginXSuggestions(listOf("t1" to "Rice", "t2" to "Trip", "t3" to "Extra"))
        assertEquals(4, s.size)
        assertEquals("t1", s[0].threadId)
        assertEquals("t2", s[1].threadId)
        assertFalse(s.drop(2).any { it.threadId != null })
    }
}
