package com.example

import com.example.chat.ChatProtocol
import com.example.chat.abs.AbsCard
import com.example.chat.abs.AbsCategory
import com.example.chat.abs.AbsEvent
import com.example.chat.abs.AbsRole
import com.example.chat.abs.AbsTemplates
import com.example.chat.abs.Absolution
import com.example.chat.abs.AbsolutionHub
import com.example.chat.abs.Chamber
import com.example.chat.abs.ChamberKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AbsolutionsTest {

    private fun sample() = Absolution(
        id = "K7Q2M9XD", name = "Night Owls", icon = "🦊", color = 0xFFF2338F, banner = "sakura",
        description = "late night crew", ownerId = "alice", ownerName = "Alice", public = false,
        categories = listOf(
            AbsCategory("c0", "Start Here", "📌", listOf(
                Chamber("k0x0", "welcome", "👋", "hi", ChamberKind.ANNOUNCE, "abs.k7q2m9xd.k0x0"),
                Chamber("k0x1", "faq", "❓", room = "abs.k7q2m9xd.k0x1")
            )),
            AbsCategory("c1", "Bug Reports", "🐛", listOf(Chamber("k1x0", "android-bugs", "🤖", room = "abs.k7q2m9xd.k1x0")))
        ),
        mods = setOf("bob"), banned = setOf("mallory"), rules = listOf("Be kind"),
        events = listOf(AbsEvent("e1", "Watch party", 1_800_000_000_000L, "bring snacks", "Alice", "🍿")),
        updatedAt = 42L, editedBy = "alice"
    )

    @Test
    fun jsonRoundTripKeepsEverything() {
        val s = sample()
        val back = Absolution.fromJson(JSONObject(s.toJson().toString()))
        assertEquals(s, back)
    }

    @Test
    fun deletedTombstoneSurvivesRoundTrip() {
        val back = Absolution.fromJson(JSONObject(sample().copy(deleted = true, categories = emptyList()).toJson().toString()))!!
        assertTrue(back.deleted)
        assertTrue(back.allChambers.isEmpty())
    }

    @Test
    fun badJsonIsRejectedNotCrashing() {
        assertNull(Absolution.fromJson(JSONObject("{\"name\":\"no id\"}")))
        assertNull(AbsCard.fromJson(JSONObject("{}")))
    }

    @Test
    fun rolesAndPermissions() {
        val s = sample()
        assertEquals(AbsRole.OWNER, s.roleOf("alice"))
        assertEquals(AbsRole.MOD, s.roleOf("bob"))
        assertEquals(AbsRole.MEMBER, s.roleOf("carol"))
        assertTrue(s.canManage("alice"))
        assertTrue(s.canManage("bob"))
        assertFalse(s.canManage("carol"))
        // Nobody manages the built-in HQ.
        assertFalse(s.copy(builtIn = true).canManage("alice"))
    }

    @Test
    fun chambersAndFeedRoomsAreValidRoomIds() {
        val s = sample()
        (s.allChambers.map { it.room } + s.feedRoom).forEach { room ->
            assertEquals(room, ChatProtocol.normalizeId(room))
            assertTrue(room.length <= 40)
        }
        assertEquals("abs.k7q2m9xd.feed", s.feedRoom)
    }

    @Test
    fun inviteCodesParseFromCodesAndLinks() {
        assertEquals("K7Q2M9XD", AbsolutionHub.parseCode("k7q2m9xd"))
        assertEquals("K7Q2M9XD", AbsolutionHub.parseCode("  absolution://join/K7Q2M9XD "))
        assertEquals("K7Q2M9XD", AbsolutionHub.parseCode(AbsolutionHub.inviteText(sample())))
        assertNull(AbsolutionHub.parseCode("hello"))
        assertNull(AbsolutionHub.parseCode("HQ"))
        // I, L, O, 0 and 1 are never used in codes.
        assertNull(AbsolutionHub.parseCode("ILOVE101"))
        repeat(50) {
            val c = AbsolutionHub.newCode()
            assertEquals(8, c.length)
            assertEquals(c, AbsolutionHub.parseCode(c))
        }
    }

    @Test
    fun templatesStartWithStartHere() {
        assertTrue(AbsTemplates.ALL.size >= 4)
        AbsTemplates.ALL.filter { it.id != "blank" }.forEach { t ->
            assertEquals("Start Here", t.cats.first().second)
            assertTrue(t.cats.first().third.any { it.second == "welcome" })
        }
    }

    @Test
    fun announceLockOnlyForMembers() {
        val hq = AbsolutionHub.servers.value.first()
        assertTrue(hq.builtIn)
        assertNotNull(hq.allChambers.firstOrNull { it.room == "general" })
        // HQ chambers are open to everyone.
        assertNull(AbsolutionHub.postLock("general"))
    }
}
