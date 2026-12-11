package com.example

import com.example.engine.identity.Handles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v-2:4 unique @handles: the app-side rules must match the SQL `handle_ok` (supabase/migrations/20261203_v2_4_handles.sql). */
class HandlesTest {
    @Test fun cleanStripsAtSpacesAndJunk() {
        assertEquals("raven_512", Handles.clean("  @raven 512 "))
        assertEquals("Kai.dev", Handles.clean("Kai.dev!!"))
        assertEquals(Handles.MAX, Handles.clean("a".repeat(40)).length)
    }

    @Test fun rulesMatchTheServer() {
        listOf("raven", "Raven_512", "kai.dev", "abc", "x1y", "a".repeat(20)).forEach { assertNull(it, Handles.problem(it)) }
        listOf(
            "ab",                 // too short
            "_raven", "raven_",   // must start/end with a letter or digit
            ".kai", "kai.",
            "kai..dev",           // double dots
            "rav-en", "ráven",    // only a–z 0–9 _ .
            "Shadow_01",          // the old default is reserved
            "maginfan", "the_admin", "absolution", "real_owner", "staff1"  // can't look official
        ).forEach { assertNotNull(it, Handles.problem(it)) }
    }

    @Test fun defaultAndBrokenHandlesMustBePicked() {
        assertTrue(Handles.needsPick("Shadow_01"))
        assertTrue(Handles.needsPick("shadow_01"))
        assertTrue(Handles.needsPick(""))
        assertTrue(Handles.needsPick("a"))
        assertFalse(Handles.needsPick("raven_512"))
        assertFalse(Handles.needsPick("@raven_512"))
    }
}
