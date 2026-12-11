package com.example

import com.example.engine.EngineGraph
import com.example.engine.EngineGraph.Node
import com.example.engine.MaginVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** AbsoluteMagin core: release naming (v-MAJOR:MINOR · date) and engine boot ordering. */
class AbsoluteMaginTest {

    // ── MaginVersion ──────────────────────────────────────────────────────────────────────────────

    @Test fun labelFormat() {
        val v = MaginVersion.of(2, 0, "2026-11-29")
        assertEquals("v-2:0", v.tag)
        assertEquals("29 Nov 2026", v.dateLabel)
        assertEquals("v-2:0 · 29 Nov 2026", v.label)
        assertEquals("Absolution v-2:0 · 29 Nov 2026", v.full())
    }

    @Test fun bumpRules() {
        val v = MaginVersion(2, 3)
        assertEquals(MaginVersion(3, 0), v.bumpMajor())   // big update: major + 1, minor resets
        assertEquals(MaginVersion(2, 4), v.bumpMinor())   // improvement: minor + 1
        assertEquals("v-2:1", MaginVersion(2, 0).bumpMinor().tag)
    }

    @Test fun orderingIgnoresDate() {
        assertTrue(MaginVersion.of(2, 1, "2026-01-01") > MaginVersion.of(2, 0, "2026-12-31"))
        assertTrue(MaginVersion(3, 0) > MaginVersion(2, 9))
        assertEquals(0, MaginVersion.of(2, 0, "2026-01-01").compareTo(MaginVersion.of(2, 0, "2027-01-01")))
    }

    @Test fun parseForms() {
        assertEquals(MaginVersion(2, 1), MaginVersion.parse("v-2:1"))
        assertEquals(MaginVersion(1, 1), MaginVersion.parse("Absolution v-1:1".substringAfter(" ")))
        assertEquals(MaginVersion(2, 0), MaginVersion.parse("2.0"))
        assertEquals(MaginVersion(10, 12), MaginVersion.parse("v10:12"))
        assertEquals(MaginVersion.of(2, 1, "2026-11-29"), MaginVersion.parse("v-2:1 · 2026-11-29"))
        assertNull(MaginVersion.parse("banana"))
    }

    @Test fun badDateIsDroppedNotFatal() {
        val v = MaginVersion.of(2, 0, "2026-13-40")
        assertEquals("v-2:0", v.label)
        assertEquals("v-2:0", MaginVersion.of(2, 0, null).label)
        assertEquals("v-2:0", MaginVersion.of(2, 0, "yesterday").label)
    }

    // ── EngineGraph ───────────────────────────────────────────────────────────────────────────────

    private fun ok(r: EngineGraph.Result): EngineGraph.Result.Ok {
        assertTrue("expected Ok, got $r", r is EngineGraph.Result.Ok)
        return r as EngineGraph.Result.Ok
    }

    /** The real tree, as AbsoluteMagin registers it. */
    private val tree = listOf(
        Node("storage", critical = true),
        Node("theme", listOf("storage"), critical = true),
        Node("animation", listOf("theme")),
        Node("text", listOf("theme"), critical = true),
        Node("maginx", listOf("storage")),
        Node("voice", listOf("maginx")),
        Node("cinema", listOf("animation", "voice")),
    )

    @Test fun dependenciesStartFirst() {
        val order = ok(EngineGraph.order(tree)).order
        assertEquals(tree.size, order.size)
        tree.forEach { n -> n.dependsOn.forEach { d -> assertTrue("$d before ${n.id} in $order", order.indexOf(d) < order.indexOf(n.id)) } }
    }

    @Test fun criticalEnginesComeFirst() {
        val order = ok(EngineGraph.order(tree)).order
        assertEquals(listOf("storage", "theme", "text"), order.take(3))
    }

    @Test fun criticalPullsItsDependenciesEarly() {
        // "ui" is critical and needs "net", which isn't: net must still boot before the non-critical rest.
        val order = ok(EngineGraph.order(listOf(Node("other"), Node("net"), Node("ui", listOf("net"), critical = true)))).order
        assertEquals(listOf("net", "ui", "other"), order)
    }

    @Test fun missingDependencyIsReportedNotFatal() {
        val r = ok(EngineGraph.order(listOf(Node("a"), Node("plugin", listOf("a", "ghost")))))
        assertEquals(listOf("a", "plugin"), r.order)
        assertEquals(mapOf("plugin" to listOf("ghost")), r.missing)
    }

    @Test fun cycleIsDetected() {
        val r = EngineGraph.order(listOf(Node("a", listOf("b")), Node("b", listOf("c")), Node("c", listOf("a")), Node("d")))
        assertTrue(r is EngineGraph.Result.Cycle)
        val path = (r as EngineGraph.Result.Cycle).path
        assertEquals(path.first(), path.last())
        assertTrue(path.containsAll(listOf("a", "b", "c")))
    }

    @Test fun duplicatesKeepFirstAndInstallOrderIsStable() {
        val order = ok(EngineGraph.order(listOf(Node("x"), Node("y"), Node("x", listOf("y")), Node("z")))).order
        assertEquals(listOf("x", "y", "z"), order)
    }
}
