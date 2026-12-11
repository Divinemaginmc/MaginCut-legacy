package com.example

import com.example.core.net.NetGuard
import com.example.engine.planner.ReminderScheduler
import com.example.engine.social.LoungeSafety
import com.example.engine.studio.DirectorFab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v-2:2 pure rules: Lounge safety, Director icon snapping, Net budgets/allowlist, reminder storage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V22EnginesTest {
    private val now = 1_800_000_000_000L

    @Test
    fun loungeRules() {
        val old = now - 86_400_000L
        assertNull(LoungeSafety.reason(now, old, 0, 0, 4000, 3, true))
        assertEquals("The Lounge is closed for a moment.", LoungeSafety.reason(now, old, 0, 0, 4000, 3, false))
        assertTrue(LoungeSafety.reason(now, old, now + 30 * 60_000L, 0, 4000, 3, true)!!.contains("timed out"))
        assertEquals("You can't talk in the Lounge.", LoungeSafety.reason(now, old, now + 3650L * 86_400_000L, 0, 4000, 3, true))
        assertTrue(LoungeSafety.reason(now, now - 60_000L, 0, 0, 4000, 3, true)!!.startsWith("New here"))
        assertNotNull(LoungeSafety.reason(now, old, 0, now - 2000, 4000, 3, true))
        assertNull(LoungeSafety.reason(now, old, 0, now - 5000, 4000, 3, true))
        // busy lounge doubles the gap
        assertNotNull(LoungeSafety.reason(now, old, 0, now - 5000, 4000, 20, true))
    }

    @Test
    fun directorIconSnapsToEdges() {
        val left = DirectorFab.snap(100f, 5f, 40f, 1080f, 2400f, 44f, 120f, 10f)
        assertEquals(10f, left.x, 0.01f); assertEquals(54f, left.y, 0.01f)
        val right = DirectorFab.snap(900f, 5000f, 40f, 1080f, 2400f, 44f, 120f, 10f)
        assertEquals(1030f, right.x, 0.01f); assertEquals(2230f, right.y, 0.01f)
        val (fx, fy) = DirectorFab.toFraction(right, 1080f, 2400f)
        val back = DirectorFab.fromFraction(fx, fy, 1080f, 2400f)
        assertEquals(right.x, back.x, 0.5f); assertEquals(right.y, back.y, 0.5f)
    }

    @Test
    fun netBudgetsAndAllowlist() {
        assertTrue(NetGuard.allows(emptyList(), 0, now, 2, 10))
        assertFalse(NetGuard.allows(listOf(now - 1000, now - 2000), 2, now, 2, 10))
        assertTrue(NetGuard.allows(listOf(now - 61_000, now - 62_000), 2, now, 2, 10))
        assertFalse(NetGuard.allows(emptyList(), 10, now, 2, 10))
        assertTrue(NetGuard.allowed("api.groq.com"))
        assertTrue(NetGuard.allowed("ykutypzblaanhvxzrmar.supabase.co"))
        assertFalse(NetGuard.allowed("evil.example.com"))
        assertEquals(NetGuard.Api.GIPHY, NetGuard.apiFor("api.giphy.com"))
        assertNull(NetGuard.apiFor("media.giphy.com"))
    }

    @Test
    fun whatsNewOnlyAfterUpdate() {
        assertFalse(com.example.engine.ops.WhatsNew.shouldShow(null, "v-2:2", true))
        assertFalse(com.example.engine.ops.WhatsNew.shouldShow("v-2:2", "v-2:2", true))
        assertTrue(com.example.engine.ops.WhatsNew.shouldShow("v-2:1", "v-2:2", true))
        assertFalse(com.example.engine.ops.WhatsNew.shouldShow("v-2:1", "v-2:3", false))
        assertTrue(com.example.engine.ops.WhatsNew.NOTES.containsKey("v-2:2"))
    }

    @Test
    fun reminderStorageRoundTrip() {
        val list = listOf(ReminderScheduler.Reminder("a", "Title", "Text \"q\"", now), ReminderScheduler.Reminder("b", "", "", now + 1))
        assertEquals(list, ReminderScheduler.decode(ReminderScheduler.encode(list)))
        assertTrue(ReminderScheduler.decode("garbage").isEmpty())
        assertEquals("a@5", ReminderScheduler.key("a", 5))
    }
}
