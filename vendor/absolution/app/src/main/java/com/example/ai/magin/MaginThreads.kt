package com.example.ai.magin

import com.example.model.AssistantMessage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.UUID

/**
 * ⚑ LANDMARK — MAGIN-X threads (v-2:5, Storage engine).
 *
 * One small JSON file per thread (`magin_threads/<id>.json`) plus an index (`magin_threads/index.json`)
 * so the drawer opens without reading every conversation.
 *
 *  - [MaginThread]        index row: id, title, pinned, archived, created/updated, auto-title flag.
 *  - [MaginThreadLogic]   pure rules: first-6-words title, date groups, 200-thread cap, search,
 *                         title sanitising, legacy single-chat migration. Unit-tested.
 *  - [MaginThreadCodec]   org.json encode/decode of the index and of messages.
 *  - [MaginThreadStore]   file IO (callers run it on Dispatchers.IO).
 */
data class MaginThread(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    /** True while the title is still the first-6-words fallback (Groq may replace it once). */
    val autoTitle: Boolean = true,
    val messageCount: Int = 0,
    /** Short preview of the last message, shown under the title in the drawer. */
    val preview: String = ""
)

data class MaginThreadGroup(val label: String, val threads: List<MaginThread>)

object MaginThreadLogic {
    const val MAX_THREADS = 200
    const val FALLBACK_WORDS = 6
    const val NEW_CHAT_TITLE = "New chat"

    fun newId(): String = "t_" + UUID.randomUUID().toString().replace("-", "").take(16)

    /** Offline / fallback title: the first 6 words of the first question, cleaned up. */
    fun fallbackTitle(firstQuestion: String?): String {
        val words = firstQuestion.orEmpty()
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("[*_`#>\\[\\]]"), "")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        if (words.isEmpty()) return NEW_CHAT_TITLE
        val head = words.take(FALLBACK_WORDS).joinToString(" ")
        val title = if (words.size > FALLBACK_WORDS) "$head…" else head
        return title.replaceFirstChar { it.uppercaseChar() }.take(60)
    }

    /** Cleans a model-written title: one line, no quotes/emoji-noise/trailing dot, max 48 chars. */
    fun sanitizeTitle(raw: String?): String? {
        var t = raw.orEmpty().lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return null
        t = t.removePrefix("Title:").removePrefix("title:").trim()
        t = t.trim('"', '\'', '“', '”', '*', '#', ' ', '.')
        if (t.length < 2) return null
        if (t.length > 48) t = t.take(47).trimEnd() + "…"
        return t
    }

    /** Pinned first, then Today / Yesterday / Previous 7 days / Previous 30 days / Older, then Archived. */
    fun group(threads: List<MaginThread>, now: Long = System.currentTimeMillis()): List<MaginThreadGroup> {
        val startToday = startOfDay(now)
        val day = 24L * 60 * 60 * 1000
        val live = threads.filter { !it.archived }.sortedByDescending { it.updatedAt }
        val pinned = live.filter { it.pinned }
        val rest = live.filter { !it.pinned }
        val today = rest.filter { it.updatedAt >= startToday }
        val yesterday = rest.filter { it.updatedAt in (startToday - day) until startToday }
        val week = rest.filter { it.updatedAt in (startToday - 7 * day) until (startToday - day) }
        val month = rest.filter { it.updatedAt in (startToday - 30 * day) until (startToday - 7 * day) }
        val older = rest.filter { it.updatedAt < startToday - 30 * day }
        val archived = threads.filter { it.archived }.sortedByDescending { it.updatedAt }
        return listOf(
            MaginThreadGroup("Pinned", pinned),
            MaginThreadGroup("Today", today),
            MaginThreadGroup("Yesterday", yesterday),
            MaginThreadGroup("Previous 7 days", week),
            MaginThreadGroup("Previous 30 days", month),
            MaginThreadGroup("Older", older),
            MaginThreadGroup("Archived", archived)
        ).filter { it.threads.isNotEmpty() }
    }

    fun startOfDay(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /**
     * 200-thread cap: returns the list with the oldest UNPINNED live threads archived until at most
     * [max] live threads remain. Pinned threads are never archived.
     */
    fun enforceCap(threads: List<MaginThread>, max: Int = MAX_THREADS): List<MaginThread> {
        val live = threads.filter { !it.archived }
        val excess = live.size - max
        if (excess <= 0) return threads
        val victims = live.filter { !it.pinned }.sortedBy { it.updatedAt }.take(excess).map { it.id }.toSet()
        return threads.map { if (it.id in victims) it.copy(archived = true) else it }
    }

    /** Case-insensitive search over title and preview (bodies are matched by the store when available). */
    fun search(threads: List<MaginThread>, query: String): List<MaginThread> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return threads
        return threads.filter { it.title.lowercase().contains(q) || it.preview.lowercase().contains(q) }
            .sortedWith(compareByDescending<MaginThread> { it.pinned }.thenByDescending { it.updatedAt })
    }

    /** Builds/refreshes an index row from a thread's messages. */
    fun touch(thread: MaginThread, messages: List<AssistantMessage>, now: Long = System.currentTimeMillis()): MaginThread {
        val firstQ = messages.firstOrNull { it.isUser && it.text.isNotBlank() }?.text
        val title = if (thread.autoTitle && (thread.title == NEW_CHAT_TITLE || thread.title.isBlank())) fallbackTitle(firstQ) else thread.title
        val last = messages.lastOrNull { it.text.isNotBlank() }?.text.orEmpty()
        return thread.copy(
            title = title,
            updatedAt = now,
            messageCount = messages.size,
            preview = last.replace(Regex("\\s+"), " ").trim().take(90)
        )
    }

    /** Moves the old single in-memory chat into the first thread (returns null when it was empty). */
    fun migrateLegacy(legacy: List<AssistantMessage>, now: Long = System.currentTimeMillis()): Pair<MaginThread, List<AssistantMessage>>? {
        if (legacy.isEmpty()) return null
        val created = legacy.minOf { it.timestampMillis }.coerceAtMost(now)
        val base = MaginThread(id = newId(), title = NEW_CHAT_TITLE, createdAt = created, updatedAt = created)
        val t = touch(base, legacy, now = legacy.maxOf { it.timestampMillis })
        return t to legacy
    }

    /** Plain-text transcript used by Share. */
    fun transcript(title: String, messages: List<AssistantMessage>): String = buildString {
        append("MAGIN-X · ").append(title).append("\n\n")
        messages.filter { it.text.isNotBlank() }.forEach { m ->
            append(if (m.isUser) "You: " else "MAGIN-X: ").append(m.text.trim()).append("\n\n")
        }
    }.trimEnd()

    /** Index of the last user message, used by Regenerate; -1 when none. */
    fun lastUserIndex(messages: List<AssistantMessage>): Int = messages.indexOfLast { it.isUser }
}

object MaginThreadCodec {
    fun threadToJson(t: MaginThread): JSONObject = JSONObject()
        .put("id", t.id).put("title", t.title).put("created", t.createdAt).put("updated", t.updatedAt)
        .put("pinned", t.pinned).put("archived", t.archived).put("auto", t.autoTitle)
        .put("count", t.messageCount).put("preview", t.preview)

    fun threadFromJson(o: JSONObject): MaginThread? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        return MaginThread(
            id = id,
            title = o.optString("title", MaginThreadLogic.NEW_CHAT_TITLE),
            createdAt = o.optLong("created", 0L),
            updatedAt = o.optLong("updated", 0L),
            pinned = o.optBoolean("pinned", false),
            archived = o.optBoolean("archived", false),
            autoTitle = o.optBoolean("auto", true),
            messageCount = o.optInt("count", 0),
            preview = o.optString("preview", "")
        )
    }

    fun indexToJson(threads: List<MaginThread>): String =
        JSONObject().put("v", 1).put("threads", JSONArray().apply { threads.forEach { put(threadToJson(it)) } }).toString()

    fun indexFromJson(raw: String?): List<MaginThread> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONObject(raw).optJSONArray("threads") ?: JSONArray()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::threadFromJson) }
        }.getOrDefault(emptyList())
    }

    private fun strings(list: List<String>) = JSONArray().apply { list.forEach { put(it) } }
    private fun JSONObject.optStr(key: String): String? = if (has(key) && !isNull(key)) optString(key) else null
    private fun JSONObject.strList(key: String): List<String> {
        val a = optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    fun messageToJson(m: AssistantMessage): JSONObject = JSONObject().apply {
        put("id", m.id); put("u", m.isUser); put("t", m.text); put("ts", m.timestampMillis)
        m.suggestedQuery?.let { put("q", it) }
        if (m.imageThumbnails.isNotEmpty()) put("imgs", strings(m.imageThumbnails))
        m.autoSavedMemoryId?.let { put("asId", it) }
        m.autoSavedTitle?.let { put("asTitle", it) }
        m.autoSavedReminderLabel?.let { put("asRem", it) }
        if (m.autoSaveUndone) put("asUndone", true)
        m.coreTag?.let { put("core", it) }
        m.engineLabel?.let { put("engine", it) }
        m.maginImageQuery?.let { put("miq", it) }
        m.maginImageUrl?.let { put("miu", it) }
        if (m.actionChips.isNotEmpty()) put("chips", strings(m.actionChips))
        if (m.feedback != 0) put("fb", m.feedback)
    }

    fun messageFromJson(o: JSONObject): AssistantMessage? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        return AssistantMessage(
            id = id,
            isUser = o.optBoolean("u", false),
            text = o.optString("t", ""),
            suggestedQuery = o.optStr("q"),
            imageThumbnails = o.strList("imgs"),
            timestampMillis = o.optLong("ts", 0L),
            autoSavedMemoryId = o.optStr("asId"),
            autoSavedTitle = o.optStr("asTitle"),
            autoSavedReminderLabel = o.optStr("asRem"),
            autoSaveUndone = o.optBoolean("asUndone", false),
            coreTag = o.optStr("core"),
            engineLabel = o.optStr("engine"),
            maginImageQuery = o.optStr("miq"),
            maginImageUrl = o.optStr("miu"),
            // A half-finished image search is never resumed after a restart.
            maginImageLoading = false,
            actionChips = o.strList("chips"),
            feedback = o.optInt("fb", 0)
        )
    }

    fun messagesToJson(threadId: String, messages: List<AssistantMessage>): String =
        JSONObject().put("v", 1).put("id", threadId)
            .put("messages", JSONArray().apply { messages.forEach { put(messageToJson(it)) } }).toString()

    fun messagesFromJson(raw: String?): List<AssistantMessage> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONObject(raw).optJSONArray("messages") ?: JSONArray()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::messageFromJson) }
        }.getOrDefault(emptyList())
    }
}

/** File IO for threads. Not thread-safe by itself: the ViewModel serialises calls on one IO dispatcher. */
class MaginThreadStore(private val dir: File) {
    private val index get() = File(dir, "index.json")
    private fun file(id: String) = File(dir, "${id.filter { it.isLetterOrDigit() || it == '_' }}.json")

    private fun ensureDir() { if (!dir.exists()) dir.mkdirs() }

    /** Atomic-ish write: temp file then rename, so a crash never leaves half a JSON file. */
    private fun write(f: File, text: String) {
        ensureDir()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
    }

    fun loadIndex(): List<MaginThread> = runCatching {
        if (index.exists()) MaginThreadCodec.indexFromJson(index.readText()) else emptyList()
    }.getOrDefault(emptyList())

    fun saveIndex(threads: List<MaginThread>) = runCatching { write(index, MaginThreadCodec.indexToJson(threads)) }

    fun loadMessages(id: String): List<AssistantMessage> = runCatching {
        val f = file(id)
        if (f.exists()) MaginThreadCodec.messagesFromJson(f.readText()) else emptyList()
    }.getOrDefault(emptyList())

    fun saveMessages(id: String, messages: List<AssistantMessage>) =
        runCatching { write(file(id), MaginThreadCodec.messagesToJson(id, messages)) }

    fun delete(id: String) { runCatching { file(id).delete() } }

    /** Full-text search inside thread bodies (drawer search falls back to this for 3+ letters). */
    fun bodyMatches(ids: List<String>, query: String): Set<String> {
        val q = query.trim().lowercase()
        if (q.length < 3) return emptySet()
        return ids.filter { id -> loadMessages(id).any { it.text.lowercase().contains(q) } }.toSet()
    }

    /** Removes thread files that are no longer in the index (e.g. an Undo window cut short by a crash). */
    fun sweepOrphans(known: Set<String>) {
        runCatching {
            dir.listFiles()?.forEach { f ->
                val n = f.name
                if (n == "index.json") return@forEach
                if (n.endsWith(".tmp")) { f.delete(); return@forEach }
                if (n.endsWith(".json") && n.removeSuffix(".json") !in known) f.delete()
            }
        }
    }
}
