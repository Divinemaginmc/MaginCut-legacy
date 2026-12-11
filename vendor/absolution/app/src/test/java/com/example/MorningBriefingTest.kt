package com.example

import com.example.engine.planner.MorningBriefing
import com.example.engine.planner.ReminderScheduler.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MorningBriefingTest {
    private val tz: TimeZone = TimeZone.getTimeZone("Africa/Nairobi")

    private fun at(day: Int, hour: Int, minute: Int): Long = Calendar.getInstance(tz).apply {
        clear()
        set(2026, Calendar.DECEMBER, day, hour, minute, 0)
    }.timeInMillis

    @Test
    fun nextAtIsTodayBeforeSevenThirtyAndTomorrowAfter() {
        assertEquals(at(6, 7, 30), MorningBriefing.nextAt(at(6, 6, 0), tz))
        assertEquals(at(7, 7, 30), MorningBriefing.nextAt(at(6, 7, 30), tz))
        assertEquals(at(7, 7, 30), MorningBriefing.nextAt(at(6, 22, 15), tz))
    }

    @Test
    fun composeListsOnlyTodaysRemindersInOrder() {
        val now = at(6, 7, 30)
        val items = listOf(
            Reminder("b", "Gym", "", at(6, 18, 0)),
            Reminder("a", "Dentist", "", at(6, 9, 5)),
            Reminder("c", "Tomorrow thing", "", at(7, 9, 0))
        )
        val (title, body) = MorningBriefing.compose(items, "12 saved memories (3 photos) organized.", now, tz)
        assertEquals("☀️ Good morning: 2 reminders today", title)
        assertEquals("09:05 · Dentist\n18:00 · Gym\n12 saved memories (3 photos) organized.", body)
    }

    @Test
    fun emptyDayStillSaysSomethingUseful() {
        val (title, body) = MorningBriefing.compose(emptyList(), null, at(6, 7, 30), tz)
        assertEquals("☀️ Good morning: nothing scheduled today", title)
        assertTrue(body.isNotBlank())
    }

    @Test
    fun widgetShowsNextThreeWithDayLabels() {
        val now = at(6, 10, 0)
        val items = listOf(
            Reminder("a", "Call mum", "", at(6, 12, 0)),
            Reminder("b", "Exam", "", at(7, 8, 0)),
            Reminder("c", "Trip", "", at(9, 6, 30)),
            Reminder("d", "Later", "", at(10, 6, 30))
        )
        val (title, body) = MorningBriefing.widgetText(items, null, now, tz)
        assertEquals("Absolution · 1 today", title)
        assertEquals("12:00 · Call mum\nTomorrow 08:00 · Exam\n12-09 06:30 · Trip", body)
    }
}
