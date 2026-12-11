package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.chat.ChatFxPrefs
import com.example.ui.chat.ChatGrouping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v-2:6 Messages redesign: grouping (same sender within 3 minutes), date breaks, white wallpaper default. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Messages2027Test {

    private val min = 60_000L

    @Test
    fun sameSenderWithinThreeMinutesGroups() {
        assertFalse(ChatGrouping.startsGroup("a", 0L, "a", 3 * min, newDay = false))
        assertTrue(ChatGrouping.startsGroup("a", 0L, "a", 3 * min + 1, newDay = false))
        assertTrue(ChatGrouping.startsGroup("a", 0L, "b", 10L, newDay = false))
        assertTrue(ChatGrouping.startsGroup(null, null, "a", 10L, newDay = false))
        assertTrue(ChatGrouping.startsGroup("a", 0L, "a", 10L, newDay = true))
    }

    @Test
    fun flagsGiveOneTimePerGroup() {
        val items = listOf(
            Triple("a", 0L, "Today"),
            Triple("a", 1 * min, "Today"),
            Triple("b", 2 * min, "Today"),
            Triple("b", 10 * min, "Today"),   // > 3 min gap → new group
            Triple("b", 11 * min, "Tomorrow") // new day → new group
        )
        val f = ChatGrouping.flags(items)
        assertEquals(listOf(true to false, false to true, true to true, true to true, true to true), f)
        assertTrue(ChatGrouping.flags(emptyList()).isEmpty())
    }

    @Test
    fun whiteWallpaperIsTheDefaultAndToggles() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(ChatFxPrefs.whiteWallpaper(ctx))
        ChatFxPrefs.setWhiteWallpaper(ctx, false)
        assertFalse(ChatFxPrefs.whiteWallpaper(ctx))
        ChatFxPrefs.setWhiteWallpaper(ctx, true)
        assertTrue(ChatFxPrefs.whiteWallpaper(ctx))
    }
}
