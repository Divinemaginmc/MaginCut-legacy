package com.example

import com.example.core.telemetry.Announcements
import com.example.core.telemetry.OwnerAccess
import com.example.core.telemetry.Telemetry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MonitoringTest {

    @Test
    fun eventNamesAreFirebaseSafe() {
        assertEquals("ai_reply", Telemetry.sanitizeEventName("ai_reply"))
        assertEquals("screen_view_now", Telemetry.sanitizeEventName("Screen View-now!"))
        assertEquals("e_3d_mob", Telemetry.sanitizeEventName("3d mob"))
        assertTrue(Telemetry.sanitizeEventName("x".repeat(90)).length <= 40)
        assertEquals("event", Telemetry.sanitizeEventName("   "))
    }

    @Test
    fun buildEventKeepsTypesAndCapsStrings() {
        val e = Telemetry.buildEvent("game_open", mapOf("game" to "y".repeat(500), "n" to 3, "ok" to true, "skip" to null), 42L)
        assertEquals("game_open", e.getString("e"))
        assertEquals(42L, e.getLong("t"))
        val p = e.getJSONObject("p")
        assertEquals(200, p.getString("game").length)
        assertEquals(3, p.getInt("n"))
        assertTrue(p.getBoolean("ok"))
        assertFalse(p.has("skip"))
    }

    @Test
    fun crashDescriptionIncludesRootCauseAndScreen() {
        val err = RuntimeException("outer", IllegalStateException("inner boom"))
        val d = Telemetry.describe(err, "messages")
        assertTrue(d, d.startsWith("RuntimeException: outer"))
        assertTrue(d, d.contains("IllegalStateException: inner boom"))
        assertTrue(d, d.endsWith("@ messages"))
        assertTrue(Telemetry.stackOf(err).contains("inner boom"))
    }

    @Test
    fun parsesPostgresTimestamps() {
        assertEquals(1_764_410_645_123L, OwnerAccess.parseTs("2025-11-29T10:04:05.123456+00:00"))
        assertEquals(1_764_410_645_000L, OwnerAccess.parseTs("2025-11-29T10:04:05Z"))
        assertEquals(1_764_410_645_000L, OwnerAccess.parseTs("2025-11-29T13:04:05+03:00"))
        assertEquals(0L, OwnerAccess.parseTs(""))
        assertEquals(0L, OwnerAccess.parseTs(null))
    }

    @Test
    fun relativeTimes() {
        val now = 10_000_000_000L
        assertEquals("just now", OwnerAccess.relative(now - 5_000, now))
        assertEquals("5 min ago", OwnerAccess.relative(now - 5 * 60_000, now))
        assertEquals("3 h ago", OwnerAccess.relative(now - 3 * 3_600_000L, now))
        assertEquals("—", OwnerAccess.relative(0L, now))
    }

    @Test
    fun parsesAdminOverview() {
        val raw = """
            {"generated_at":"2025-11-29T10:00:00+00:00","total_users":2,"signed_in_users":1,"online_now":1,
             "active_today":2,"new_today":1,"crashes_24h":1,"nvidia_today":7,"ultra_today":1,
             "daily":[{"day":"2025-11-28","active":1,"new":1},{"day":"2025-11-29","active":2,"new":1}],
             "top_events":[{"event":"ai_reply","n":9}],
             "users":[{"uid":"u1","display_name":"Magin","email":"m@x.com","avatar_url":null,"device":"Pixel 8",
                       "android":"15","app_version":"1.0 (114)","guest":false,"first_seen":"2025-11-28T10:00:00+00:00",
                       "last_seen":"2025-11-29T10:00:00+00:00","sessions":4,"last_screen":"messages",
                       "nvidia_today":7,"ultra_today":1,"online":true}],
             "crashes":[{"id":5,"uid":"u1","display_name":"Magin","app_version":"1.0","device":"Pixel","android":"15",
                         "thread":"main","message":"NPE","stack":"at x","fatal":true,"at":"2025-11-29T09:00:00+00:00"}],
             "announcements":[{"id":3,"title":"Hi","body":"Update","active":true,"created_at":"2025-11-29T08:00:00+00:00","expires_at":null}]}
        """.trimIndent()
        val o = OwnerAccess.parseOverview(JSONObject(raw))
        assertEquals(2, o.totalUsers)
        assertEquals(1, o.onlineNow)
        assertEquals(7, o.nvidiaToday)
        assertEquals(2, o.daily.size)
        assertEquals("ai_reply", o.topEvents.single().event)
        val u = o.users.single()
        assertEquals("Magin", u.name)
        assertNull(u.avatar)
        assertTrue(u.online)
        assertEquals(4, u.sessions)
        assertEquals("NPE", o.crashes.single().message)
        assertEquals(0L, o.announcements.single().expiresAt)
    }

    @Test
    fun parsesLatestAnnouncement() {
        val a = Announcements.parseLatest("""[{"id":9,"title":"New update","body":"Stage 3 is live"}]""")
        assertEquals(9L, a?.id)
        assertEquals("New update", a?.title)
        assertNull(Announcements.parseLatest("[]"))
        assertNull(Announcements.parseLatest("not json"))
    }
}
