package com.absolute.maginx

import com.absolute.maginx.ai.Brain
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The AI Brain from the Owner Console: parsing, who a message is about, linked groups, memory parts and the budget. */
class BrainTest {

    /** The same entries the server seeds (supabase/migrations/20261209b_maginx_brain_seed.sql), shaped like mx_brain(). */
    private val seed: Brain.Data by lazy {
        val sql = File("../supabase/migrations/20261209b_maginx_brain_seed.sql").readText()
        val row = Regex(
            "\\('([a-z_]+)', '([a-z]+)', \\\$j\\\$(.*?)\\\$j\\\$::jsonb(?: \\|\\| jsonb_build_object\\('memory', \\\$m\\\$(.*?)\\\$m\\\$\\))?, \\d+\\)",
            RegexOption.DOT_MATCHES_ALL
        )
        val arr = JSONArray()
        row.findAll(sql).forEach { m ->
            val o = JSONObject(m.groupValues[3]).put("id", m.groupValues[1]).put("kind", m.groupValues[2])
            if (m.groupValues[4].isNotEmpty()) o.put("memory", m.groupValues[4])
            arr.put(o)
        }
        Brain.parse(JSONObject().put("ok", true).put("ver", 7L).put("entries", arr))
    }

    private fun ids(list: List<Brain.Entry>) = list.map { it.id }

    @Test
    fun seedParses() {
        assertEquals(7L, seed.ver)
        assertEquals(8, seed.entries.size)
        assertEquals("person", seed["rolent"]?.kind)
        assertTrue(seed["rolent"]!!.memory.contains("## Quotes"))
        assertTrue(seed["brain_style"]!!.always)
        assertEquals(listOf("Angela Vihenda", "Vihenda"), seed["angela"]!!.aliases)
    }

    @Test
    fun badEntriesAreSkipped() {
        val d = Brain.parse(JSONObject("""{"ver":1,"entries":[{"id":"a1","kind":"alien","name":"X"},{"id":"","kind":"person","name":"Y"},
            {"id":"ok","kind":"person","name":"Okay"},{"id":"ok","kind":"person","name":"Dup"},"junk",{"id":"n","kind":"group"}]}"""))
        assertEquals(listOf("ok"), ids(d.entries))
        assertEquals("Okay", d["ok"]?.name)
        assertTrue(Brain.parse(JSONObject("{}")).isEmpty)
        assertEquals("", Brain.promptBlock(Brain.EMPTY, "who is rolent"))
    }

    @Test
    fun namesAndNicknamesAreWholeWords() {
        assertTrue(Brain.mentions("who is Rolent?", "Rolent"))
        assertTrue(Brain.mentions("tell me about FRAGSTRENGHT", "Fragstrenght"))
        assertTrue(Brain.mentions("is angela vihenda real", "Angela Vihenda"))
        assertFalse(Brain.mentions("angelababy is a singer", "Angela"))
        assertFalse(Brain.mentions("enrolent", "Rolent"))
        assertTrue(Brain.mentions("rolent's story", "Rolent"))
    }

    @Test
    fun personBringsTheirGroupAndGroupBringsMembers() {
        val r = ids(Brain.relevant(seed, "what does Fragsspeed think"))
        assertEquals("emmanuel", r.first())
        assertTrue("group comes along", "frag_crew" in r)
        val g = ids(Brain.relevant(seed, "who is in the frag crew"))
        assertEquals("frag_crew", g.first())
        assertTrue(g.containsAll(listOf("emmanuel", "rolent", "frag_unknown")))
        // Link stored only on the person side still works both ways.
        val d = Brain.parse(JSONObject("""{"entries":[{"id":"g1","kind":"group","name":"Night Owls"},
            {"id":"p1","kind":"person","name":"Zawadi","groups":["g1"]}]}"""))
        assertEquals(listOf("g1", "p1"), ids(Brain.relevant(d, "tell me about the night owls")))
        assertEquals(listOf("p1", "g1"), ids(Brain.relevant(d, "how is zawadi")))
    }

    @Test
    fun keywordsBringLoreAndAlwaysEntriesAreNotRepeated() {
        val r = ids(Brain.relevant(seed, "tell me the full story"))
        assertEquals(listOf("season_one"), r)
        assertFalse("brain_style" in ids(Brain.relevant(seed, "how mag in x uses its brain")))
        assertTrue(Brain.relevant(seed, "what's the weather").isEmpty())
        assertEquals(listOf("angela"), ids(Brain.relevant(seed, "who is your enemy?")))
    }

    @Test
    fun promptHasPerceptionInteractionAndTheRightMemory() {
        val p = Brain.promptBlock(seed, "who is your enemy angela? what are her quotes", 10_000)
        assertTrue(p.startsWith("# YOUR BRAIN"))
        assertTrue("always-on rule", p.contains("How MAGIN X uses its brain"))
        assertTrue(p.contains("How you see them: Your arch-nemesis"))
        assertTrue(p.contains("Second name: “Vihenda.”"))
        assertTrue(p.contains("The Angela Dossier"))
        assertTrue(p.length <= 10_000)
        // No one named: only the roster, so "who do you know?" works.
        val q = Brain.promptBlock(seed, "who do you know?")
        assertTrue(q.contains("People and groups you know"))
        assertTrue(q.contains("Rolent"))
        assertFalse(q.contains("## Quotes"))
    }

    @Test
    fun hugeMemoriesStayInsideTheBudgetAndPickTheMatchingPart() {
        val big = StringBuilder()
        repeat(400) { i -> big.append("## Day $i\n").append("Ordinary day number $i at school, nothing special happened. ".repeat(20)).append("\n\n") }
        big.append("## The volcano trip\nZuri climbed Mount Longonot with her cousin and saw the crater at sunrise.\n")
        val o = JSONObject().put("entries", JSONArray().put(JSONObject().put("id", "zuri").put("kind", "person").put("name", "Zuri")
            .put("perception", "A close friend.").put("memory", big.toString())))
        val d = Brain.parse(o)
        assertTrue(d["zuri"]!!.memory.length > 400_000)
        val p = Brain.promptBlock(d, "what happened when Zuri went to the volcano crater?", 8_000)
        assertTrue(p.length <= 8_000)
        assertTrue("the matching part is picked", p.contains("Mount Longonot"))
        assertTrue(p.contains("How you see them: A close friend."))
    }

    @Test
    fun partsSplitAtHeadingsAndChunkLongNotes() {
        val e = Brain.Entry("x", "person", "X", memory = "intro line\n## A\none\n### B\ntwo\n# Title ignored\n")
        val ps = Brain.parts(e)
        assertEquals(listOf("Notes", "A", "B"), ps.map { it.title })
        val long = Brain.Entry("y", "person", "Y", memory = "word ".repeat(2000))
        assertTrue(Brain.parts(long).size >= 3)
        assertTrue(Brain.parts(long).all { it.text.length <= 2500 })
    }
}
