package com.example.ai.magin

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** One remembered fact about the user. [key] groups facts that replace each other (e.g. "name"). */
data class MemoryFact(val id: String, val text: String, val key: String?, val createdAt: Long)

/**
 * MAGIN-X "Memory Core": facts about the user stored in SharedPreferences (key `magin_ai_memory`),
 * auto-extracted from chat and injected into every prompt as `[USER MEMORY]`.
 * Users can view / edit / delete single entries or wipe everything from the 🧠 Memory Core sheet.
 */
object MaginMemoryCore {
    private const val PREFS = "magin_ai_memory"
    private const val KEY = "magin_ai_memory"
    private const val MAX_FACTS = 60

    private const val KEY_REV = "magin_ai_memory_rev"

    private var prefs: SharedPreferences? = null
    private val _facts = MutableStateFlow<List<MemoryFact>>(emptyList())
    val facts: StateFlow<List<MemoryFact>> = _facts.asStateFlow()

    /**
     * Revision of the local memory (epoch ms of the last local change). The encrypted cloud copy
     * ([MaginMemoryCloud]) keeps the same number: newest revision wins, so deletes sync too.
     */
    @Volatile var rev: Long = 0L
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _facts.value = decode(p.getString(KEY, null))
        rev = p.getLong(KEY_REV, 0L)
        // Installs from before cloud sync: give existing facts a revision so they get backed up.
        if (rev == 0L && _facts.value.isNotEmpty()) rev = 1L
    }

    fun add(text: String, key: String? = null): MemoryFact? {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(160)
        if (clean.length < 2) return null
        val current = _facts.value
        val lower = clean.lowercase(Locale.ROOT)
        if (current.any { it.text.lowercase(Locale.ROOT) == lower }) return null
        val fact = MemoryFact(UUID.randomUUID().toString().take(12), clean, key, System.currentTimeMillis())
        val withoutSameKey = if (key != null) current.filterNot { it.key == key } else current
        save((withoutSameKey + fact).takeLast(MAX_FACTS))
        return fact
    }

    fun update(id: String, text: String) {
        val clean = text.trim().take(160)
        if (clean.isBlank()) return delete(id)
        save(_facts.value.map { if (it.id == id) it.copy(text = clean) else it })
    }

    fun delete(id: String) = save(_facts.value.filterNot { it.id == id })

    fun wipe() = save(emptyList())

    /** Facts as a JSON array (mesh sync). */
    fun exportJson(): JSONArray = JSONArray(encode(_facts.value))

    /**
     * Facts from the user's account graph. [replace] = the account is the source of truth (this
     * phone was linked before); otherwise both sides are merged (first link of a phone).
     */
    fun mergeRemote(arr: JSONArray, replace: Boolean) {
        val remote = decode(arr.toString())
        if (replace) {
            if (remote.map { it.id } != _facts.value.map { it.id }) save(remote.takeLast(MAX_FACTS))
            return
        }
        val current = _facts.value
        val ids = current.map { it.id }.toMutableSet()
        val texts = current.map { it.text.lowercase(Locale.ROOT) }.toMutableSet()
        val merged = current.toMutableList()
        remote.forEach { f ->
            if (f.id !in ids && f.text.lowercase(Locale.ROOT) !in texts) {
                merged.add(f); ids.add(f.id); texts.add(f.text.lowercase(Locale.ROOT))
            }
        }
        if (merged.size != current.size) save(merged.sortedBy { it.createdAt }.takeLast(MAX_FACTS))
    }

    /** The `[USER MEMORY]` block body. */
    fun promptBlock(limit: Int = 40): String =
        _facts.value.takeLast(limit).joinToString("\n") { "- ${it.text}" }

    // ------------------------------------------------------------------ auto-extraction

    private data class Rule(val regex: Regex, val key: String?, val format: (MatchResult) -> String?)

    private const val CLAUSE = "([^.,!?;\\n]{2,60}?)(?=\\s+(?:and|but|because|so|lol|lmao)\\b|[.,!?;\\n]|$)"

    private val rules: List<Rule> = listOf(
        Rule(Regex("\\b(?:my name is|call me|i'?m called|they call me)\\s+([\\p{L}0-9_' -]{2,30}?)(?=[.,!?;\\n]|\\s+(?:and|but)\\b|$)", RegexOption.IGNORE_CASE), "name") {
            "Name: ${it.groupValues[1].trim().replaceFirstChar { c -> c.titlecase(Locale.ROOT) }}"
        },
        Rule(Regex("\\bi(?:'m| am)\\s+(\\d{1,2})\\s*(?:years? old|yo|y/o)?\\b(?![:.]\\d)", RegexOption.IGNORE_CASE), "age") { m ->
            val n = m.groupValues[1].toIntOrNull() ?: 0
            if (n in 6..99 && (m.value.contains("year", true) || m.value.contains("yo", true) || m.value.contains("y/o", true))) "Age: $n" else null
        },
        Rule(Regex("\\bmy fav(?:ou?rite)?\\s+([\\p{L} ]{2,24}?)\\s+(?:is|are|=)\\s+$CLAUSE", RegexOption.IGNORE_CASE), null) {
            "Favorite ${it.groupValues[1].trim()}: ${it.groupValues[2].trim()}"
        },
        Rule(Regex("\\bi\\s+(?:really\\s+|totally\\s+|absolutely\\s+)?(?:love|like|enjoy|adore|am into|'m into|am obsessed with|'m obsessed with)\\s+$CLAUSE", RegexOption.IGNORE_CASE), null) {
            val v = it.groupValues[1].trim()
            if (v.startsWith("it ") || v == "it" || v == "that" || v == "this" || v == "you") null else "Likes $v"
        },
        Rule(Regex("\\bi\\s+(?:really\\s+)?(?:hate|dislike|can'?t stand|despise)\\s+$CLAUSE", RegexOption.IGNORE_CASE), null) {
            val v = it.groupValues[1].trim()
            if (v == "it" || v == "that" || v == "this" || v == "you") null else "Dislikes $v"
        },
        Rule(Regex("\\bi\\s+(?:main|play|grind)\\s+$CLAUSE", RegexOption.IGNORE_CASE), null) {
            "Plays ${it.groupValues[1].trim()}"
        },
        Rule(Regex("\\bi(?:'m| am)\\s+from\\s+$CLAUSE", RegexOption.IGNORE_CASE), "home") { "From ${it.groupValues[1].trim()}" },
        Rule(Regex("\\bi\\s+live\\s+in\\s+$CLAUSE", RegexOption.IGNORE_CASE), "home") { "Lives in ${it.groupValues[1].trim()}" },
        Rule(Regex("\\bi(?:'m| am)\\s+(?:a|an)\\s+([\\p{L} -]{3,32}?)(?=[.,!?;\\n]|\\s+(?:and|but|who)\\b|$)", RegexOption.IGNORE_CASE), null) { m ->
            val v = m.groupValues[1].trim()
            val first = v.substringBefore(' ').lowercase(Locale.ROOT)
            if (first in setOf("bit", "little", "lot", "huge", "big", "fan", "kind", "sort", "very", "real")) {
                if (first == "fan" && v.contains(" of ")) "Fan of ${v.substringAfter(" of ").trim()}" else null
            } else "Is a $v"
        },
        Rule(Regex("\\b(?:remember|don'?t forget)\\s+(?:that\\s+)?$CLAUSE", RegexOption.IGNORE_CASE), null) {
            val v = it.groupValues[1].trim()
            if (v.split(' ').size < 2) null else v.replaceFirstChar { c -> c.titlecase(Locale.ROOT) }
        },
        Rule(Regex("\\bmy\\s+(birthday|bday)\\s+is\\s+(?:on\\s+)?$CLAUSE", RegexOption.IGNORE_CASE), "birthday") { "Birthday: ${it.groupValues[2].trim()}" }
    )

    /** Pulls user facts out of a chat message and stores new ones. Returns the facts added. */
    fun learnFrom(userText: String): List<MemoryFact> {
        if (userText.isBlank() || userText.length > 600) return emptyList()
        if (userText.trimStart().startsWith("/")) return emptyList()
        val added = mutableListOf<MemoryFact>()
        rules.forEach { rule ->
            rule.regex.findAll(userText).take(2).forEach { m ->
                val text = runCatching { rule.format(m) }.getOrNull()?.trim()?.trimEnd('.', '!')
                if (!text.isNullOrBlank() && text.length in 4..120) add(text, rule.key)?.let { added += it }
            }
        }
        return added
    }

    // ------------------------------------------------------------------ storage

    private fun save(list: List<MemoryFact>) {
        rev = maxOf(System.currentTimeMillis(), rev + 1)
        _facts.value = list
        prefs?.edit()?.putString(KEY, encode(list))?.putLong(KEY_REV, rev)?.apply()
    }

    /** Cloud copy is newer: adopt it wholesale (keeps the cloud's revision, so it doesn't bounce back up). */
    fun replaceFromCloud(arr: JSONArray, cloudRev: Long) {
        val list = decode(arr.toString()).takeLast(MAX_FACTS)
        rev = cloudRev
        _facts.value = list
        prefs?.edit()?.putString(KEY, encode(list))?.putLong(KEY_REV, cloudRev)?.apply()
    }

    private fun encode(list: List<MemoryFact>): String = JSONArray().apply {
        list.forEach { f ->
            put(JSONObject().apply {
                put("id", f.id)
                put("text", f.text)
                f.key?.let { put("key", it) }
                put("ts", f.createdAt)
            })
        }
    }.toString()

    private fun decode(raw: String?): List<MemoryFact> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val text = o.optString("text").trim()
                if (text.isBlank()) null
                else MemoryFact(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString().take(12) },
                    text = text,
                    key = o.optString("key").takeIf { it.isNotBlank() },
                    createdAt = o.optLong("ts", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }
}
