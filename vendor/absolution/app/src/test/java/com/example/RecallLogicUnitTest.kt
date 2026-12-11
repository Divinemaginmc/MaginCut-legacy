package com.example

import com.example.ai.RecallAiService
import com.example.model.AlarmSoundPreference
import com.example.model.AppSettings
import com.example.model.AppStartJingle
import com.example.model.AssistantMessage
import com.example.model.HudTone
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MusicTrack
import com.example.ui.components.AbsoluteMaginCodex
import com.example.ui.components.WalkthroughCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecallLogicUnitTest {

    @Test
    fun `manifesto seen gating tracks per signed-in uid and guest id independently`() {
        val initial = AppSettings()
        assertFalse(initial.hasSeenManifestoFor("uid_alice"))
        assertFalse(initial.hasSeenManifestoFor("local_guest"))

        val afterAlice = initial.copy(manifestoSeenUids = setOf("uid_alice"))
        assertTrue(afterAlice.hasSeenManifestoFor("uid_alice"))
        assertFalse(afterAlice.hasSeenManifestoFor("uid_bob"))

        val afterLegacyGuest = initial.copy(hasSeenManifesto = true)
        assertTrue(afterLegacyGuest.hasSeenManifestoFor("local_guest"))
        assertFalse(afterLegacyGuest.hasSeenManifestoFor("uid_alice"))
    }

    @Test
    fun `assistant prioritizes saved memories before suggestions and asks time on open-ended meals`() {
        val mealQuestion = "What do I have to eat today?"
        val noMemReply = RecallAiService.buildLocalAssistantResponse(
            question = mealQuestion,
            memories = emptyList()
        )
        assertFalse(noMemReply.contains("not in your memory", ignoreCase = true))
        assertFalse(noMemReply.contains("0 active self-reminders", ignoreCase = true))
        assertTrue(noMemReply.contains("suggestions", ignoreCase = true) || noMemReply.contains("ideas", ignoreCase = true))
        assertTrue(noMemReply.contains("May I know at what time", ignoreCase = true))

        val savedMeal = MemoryItem(
            id = "m_meal",
            title = "Spicy miso ramen bowls tonight",
            content = "Already prepped soft eggs and chashu in fridge",
            category = MemoryCategory.IDEAS.name,
            tags = listOf("eat", "dinner")
        )
        val withMemReply = RecallAiService.buildLocalAssistantResponse(
            question = mealQuestion,
            memories = listOf(savedMeal)
        )
        assertTrue(withMemReply.contains("Spicy miso ramen bowls tonight"))
    }

    @Test
    fun `conversational time reply creates automatic ai-tagged memory with reminder`() {
        val now = 1_760_000_000_000L
        val history = listOf(
            AssistantMessage(id = "u1", isUser = true, text = "What do I have to eat today?"),
            AssistantMessage(
                id = "a1",
                isUser = false,
                text = "Here are delicious dinner suggestions:\n• Garlic butter pasta\nMay I know at what time so I can remember it for you?"
            )
        )

        val auto = RecallAiService.parseConversationalTimeReply(
            question = "Tomorrow at 7:30 pm",
            recentHistory = history,
            nowMillis = now
        )
        assertNotNull(auto)
        assertTrue(auto!!.tags.contains("ai"))
        assertTrue(auto.tags.contains("automatic"))
        assertTrue(auto.reminderAtMillis > now)
        assertEquals(MemoryCategory.REMINDERS, auto.category)
    }

    @Test
    fun `codex highlights return single entry and music studio includes 10 tracks and 5 startup jingles`() {
        val single = AbsoluteMaginCodex.selectSingleCodexForAction("Opening YouTube")
        assertTrue(single.titleOrChapterNotEmpty())
        assertEquals(4, HudTone.entries.size)

        val playableTracks = MusicTrack.entries.filter { it != MusicTrack.OFF }
        assertTrue(playableTracks.size >= 10)
        val playableJingles = AppStartJingle.entries.filter { it != AppStartJingle.OFF }
        assertTrue(playableJingles.size >= 5)
        assertTrue(AlarmSoundPreference.entries.contains(AlarmSoundPreference.MARIMBA_PHONE))
        assertTrue(AlarmSoundPreference.entries.contains(AlarmSoundPreference.CYBER_RING))
    }

    @Test
    fun `walkthrough seen gating tracks per uid independently and catalog covers core tour stops`() {
        val initial = AppSettings()
        assertFalse(initial.hasSeenWalkthroughFor("uid_alice"))
        assertFalse(initial.hasSeenWalkthroughFor("local_guest"))

        val afterAlice = initial.copy(walkthroughSeenUids = setOf("uid_alice"))
        assertTrue(afterAlice.hasSeenWalkthroughFor("uid_alice"))
        assertFalse(afterAlice.hasSeenWalkthroughFor("uid_bob"))

        assertTrue(WalkthroughCatalog.steps.size >= 6)
        assertTrue(WalkthroughCatalog.steps.all {
            it.title.isNotBlank() && it.subtitle.isNotBlank() && it.codexTag.startsWith("CODEX")
        })
    }

    private fun com.example.model.CodexEntryHighlight.titleOrChapterNotEmpty(): Boolean {
        return chapterRoman.isNotBlank() && subsectionTitle.isNotBlank() && summary.isNotBlank()
    }
}
