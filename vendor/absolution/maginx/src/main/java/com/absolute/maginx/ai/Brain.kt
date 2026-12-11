package com.absolute.maginx.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * The AI Brain: the owner's memory about people, groups, lore and behaviour rules, edited in the Owner Console
 * (🧠 AI Brain) and downloaded by every phone. Entries can be as long as the owner wants: for each message only the
 * relevant parts go into the prompt (who is mentioned, their groups, and the memory sections that match the message).
 * Pure Kotlin so it can be unit-tested.
 */
object Brain {

    data class Entry(
        val id: String,
        /** person · group · lore · rule */
        val kind: String,
        val name: String,
        val emoji: String = "",
        val aliases: List<String> = emptyList(),
        /** Relationship / role, e.g. "Frag Crew · the Roaster-Mentor". */
        val role: String = "",
        /** Who they are / what it is, in short. */
        val summary: String = "",
        /** How MAGIN X sees / feels about them. */
        val perception: String = "",
        /** How MAGIN X acts or talks when they come up. For rules: the rule itself. */
        val interaction: String = "",
        /** Unlimited notes; "## headings" split it into parts that are picked by relevance. */
        val memory: String = "",
        /** Person -> group ids. */
        val groups: List<String> = emptyList(),
        /** Group -> person ids. */
        val members: List<String> = emptyList(),
        /** Extra words that switch the entry on (lore and rules). */
        val keywords: List<String> = emptyList(),
        /** Always in the prompt (core beliefs, behaviour rules, the most important people). */
        val always: Boolean = false
    ) {
        val names: List<String> get() = (listOf(name) + aliases).map { it.trim() }.filter { it.length >= 2 }.distinct()
        val label: String get() = (if (emoji.isNotBlank()) "$emoji " else "") + name
    }

    data class Data(val ver: Long = 0, val entries: List<Entry> = emptyList()) {
        val isEmpty: Boolean get() = entries.isEmpty()
        private val byId: Map<String, Entry> by lazy { entries.associateBy { it.id } }
        operator fun get(id: String): Entry? = byId[id]

        /** Members of a group: listed on the group, or people who list the group (either side of the link works). */
        fun membersOf(group: Entry): List<Entry> =
            (group.members.mapNotNull { get(it) } + entries.filter { it.kind == "person" && group.id in it.groups }).distinctBy { it.id }

        /** Groups of a person: listed on the person, or groups that list them. */
        fun groupsOf(person: Entry): List<Entry> =
            (person.groups.mapNotNull { get(it) } + entries.filter { it.kind == "group" && person.id in it.members }).distinctBy { it.id }
    }

    val EMPTY = Data()

    // ------------------------------------------------------------------ JSON

    private fun strings(a: JSONArray?, max: Int = 40): List<String> =
        if (a == null) emptyList() else (0 until minOf(a.length(), max)).mapNotNull { a.optString(it).trim().takeIf { s -> s.isNotEmpty() } }

    fun entry(o: JSONObject): Entry? {
        val id = o.optString("id").trim()
        val kind = o.optString("kind").trim().lowercase()
        val name = o.optString("name").trim()
        if (id.isEmpty() || name.isEmpty() || kind !in setOf("person", "group", "lore", "rule")) return null
        return Entry(
            id = id, kind = kind, name = name.take(80), emoji = o.optString("emoji").trim().take(8),
            aliases = strings(o.optJSONArray("aliases")).map { it.take(60) },
            role = o.optString("role").trim().take(300),
            summary = o.optString("summary").trim().take(4000),
            perception = o.optString("perception").trim().take(4000),
            interaction = o.optString("interaction").trim().take(4000),
            memory = o.optString("memory").trim(),
            groups = strings(o.optJSONArray("groups")),
            members = strings(o.optJSONArray("members"), 200),
            keywords = strings(o.optJSONArray("keywords")).map { it.lowercase().take(60) },
            always = o.optBoolean("always", false)
        )
    }

    /** {ver, entries:[…]} from the server (or the copy saved on the phone). */
    fun parse(o: JSONObject): Data {
        val a = o.optJSONArray("entries") ?: return Data(o.optLong("ver"))
        val list = (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { runCatching { entry(it) }.getOrNull() } }
        return Data(o.optLong("ver"), list.distinctBy { it.id })
    }

    // ------------------------------------------------------------------ who is being talked about

    private val rxCache = HashMap<String, Regex>()

    /** Whole-word, case-insensitive match ("Angela" but not "Angelababy"). */
    fun mentions(text: String, phrase: String): Boolean {
        val p = phrase.trim()
        if (p.length < 2) return false
        val rx = synchronized(rxCache) {
            rxCache.getOrPut(p.lowercase()) { Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(p.lowercase()) + "(?![\\p{L}\\p{N}])") }
        }
        return rx.containsMatchIn(text.lowercase())
    }

    /**
     * Entries this message is about, best first: directly named ones, then lore/rules whose keywords appear,
     * then the groups of named people and the members of named groups.
     */
    fun relevant(data: Data, text: String): List<Entry> {
        if (data.isEmpty || text.isBlank()) return emptyList()
        val direct = data.entries.filter { e -> !e.always && e.names.any { mentions(text, it) } }
        val keyed = data.entries.filter { e -> !e.always && e !in direct && e.keywords.any { mentions(text, it) } }
        val linked = mutableListOf<Entry>()
        direct.forEach { e ->
            if (e.kind == "person") linked += data.groupsOf(e)
            if (e.kind == "group") linked += data.membersOf(e)
        }
        return (direct + keyed + linked.filter { !it.always }).distinctBy { it.id }
    }

    // ------------------------------------------------------------------ memory parts

    data class Part(val title: String, val text: String)

    /** Splits a memory at ## / ### headings. Text before the first heading is the "notes" part. */
    fun parts(e: Entry): List<Part> {
        if (e.memory.isBlank()) return emptyList()
        val out = mutableListOf<Part>()
        var title = "Notes"
        val buf = StringBuilder()
        fun flush() {
            if (buf.isNotBlank()) out += Part(title, buf.toString().trim())
            buf.setLength(0)
        }
        e.memory.lineSequence().forEach { line ->
            val t = line.trimStart()
            if (t.startsWith("## ") || t.startsWith("### ")) { flush(); title = t.trimStart('#').trim() }
            else if (!t.startsWith("# ")) buf.append(line).append('\n')
        }
        flush()
        // A huge part without headings is cut into ~2500-character pieces so it can still be picked by relevance.
        return out.flatMap { p ->
            if (p.text.length <= 3000) listOf(p)
            else p.text.chunked(2500).mapIndexed { i, c -> Part("${p.title} (${i + 1})", c) }
        }
    }

    /** The memory parts of [e] that fit [budget], most relevant to [query] first (the first part is always kept). */
    fun pickParts(e: Entry, query: String, budget: Int): List<Part> {
        val ps = parts(e)
        if (ps.isEmpty() || budget <= 0) return emptyList()
        // Each part is written as "**title**\n" + text + "\n\n": count that too, so the budget is exact.
        fun cost(p: Part) = p.text.length + p.title.length + 8
        if (ps.sumOf { cost(it) } <= budget) return ps
        val q = Knowledge.terms(query) - Knowledge.terms(e.names.joinToString(" "))
        val scored = ps.mapIndexed { i, p ->
            val hay = (p.title + "\n" + p.text).lowercase()
            val title = p.title.lowercase()
            var s = 0.0
            for (t in q) {
                if (hay.contains(t)) s += 1.0
                if (title.contains(t)) s += 2.0
            }
            Triple(i, p, s)
        }
        val ranked = listOf(scored.first()) + scored.drop(1).sortedWith(compareByDescending<Triple<Int, Part, Double>> { it.third }.thenBy { it.first })
        val out = mutableListOf<Pair<Int, Part>>()
        var used = 0
        for ((i, p, _) in ranked) {
            val len = cost(p)
            if (used + len > budget) continue
            out += i to p
            used += len
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    // ------------------------------------------------------------------ prompt

    private fun card(e: Entry, data: Data, full: Boolean): String = buildString {
        append("## ").append(e.label).append(" (").append(e.kind)
        if (e.role.isNotBlank()) append(" · ").append(e.role)
        append(")\n")
        if (e.aliases.isNotEmpty()) append("Also called: ").append(e.aliases.joinToString(", ")).append('\n')
        if (e.summary.isNotBlank()) append("Who/what: ").append(if (full) e.summary else e.summary.take(300)).append('\n')
        if (e.perception.isNotBlank()) append("How you see them: ").append(if (full) e.perception else e.perception.take(240)).append('\n')
        if (e.interaction.isNotBlank()) append(if (e.kind == "rule") "Rule: " else "How you act: ").append(if (full) e.interaction else e.interaction.take(240)).append('\n')
        if (e.kind == "person") data.groupsOf(e).map { it.name }.takeIf { it.isNotEmpty() }?.let { append("Groups: ").append(it.joinToString(", ")).append('\n') }
        if (e.kind == "group") data.membersOf(e).map { it.name }.takeIf { it.isNotEmpty() }?.let { append("Members: ").append(it.joinToString(", ")).append('\n') }
    }.trimEnd()

    /** Everyone and everything in the brain, one short line each (so "who do you know?" works). */
    fun roster(data: Data, max: Int = 1600): String {
        val lines = data.entries.filter { it.kind == "person" || it.kind == "group" }.map { e ->
            "- " + e.label + (if (e.role.isNotBlank()) " — " + e.role.take(80) else "")
        }
        val sb = StringBuilder()
        for (l in lines) { if (sb.length + l.length > max) { sb.append("- …"); break }; sb.append(l).append('\n') }
        return sb.toString().trimEnd()
    }

    /**
     * The brain block for this message's system prompt, at most [budget] characters: always-on rules and people,
     * a roster of everyone known, the cards of who/what the message is about, then their most relevant memory parts.
     */
    fun promptBlock(data: Data, query: String, budget: Int = 10_000): String {
        if (data.isEmpty) return ""
        val always = data.entries.filter { it.always }
        val hits = relevant(data, query)
        val sb = StringBuilder()
        sb.append("# YOUR BRAIN (memory the creator edits in the Owner Console; newest, it outranks built-in memory)\n")
        sb.append("Use it naturally when it helps; don't recite it unprompted. Quote stored lines exactly and never invent facts beyond it.\n")
        always.forEach { e ->
            val c = card(e, data, full = true)
            if (sb.length + c.length < budget * 0.35) sb.append('\n').append(c).append('\n')
        }
        val roster = roster(data)
        if (roster.isNotBlank() && hits.isEmpty()) sb.append("\nPeople and groups you know:\n").append(roster).append('\n')
        if (hits.isEmpty()) return sb.toString().trimEnd()
        sb.append("\n# ABOUT THIS MESSAGE\n")
        hits.forEachIndexed { i, e ->
            val c = card(e, data, full = i < 4)
            if (sb.length + c.length <= budget) sb.append('\n').append(c).append('\n')
        }
        // Memory parts: the first-named entries get the biggest share.
        val named = hits.filter { it.memory.isNotBlank() }.take(4)
        named.forEachIndexed { i, e ->
            val left = budget - sb.length
            if (left < 400) return@forEachIndexed
            val share = if (i == named.lastIndex) left else (left * (if (i == 0) 0.6 else 0.5)).toInt()
            val head = "\n### " + e.name + " — memory\n"
            val ps = pickParts(e, query, share - head.length - 4)
            if (ps.isNotEmpty()) {
                sb.append(head)
                ps.forEach { p -> sb.append("**").append(p.title).append("**\n").append(p.text).append("\n\n") }
            }
        }
        return sb.toString().trimEnd().take(budget)
    }
}
