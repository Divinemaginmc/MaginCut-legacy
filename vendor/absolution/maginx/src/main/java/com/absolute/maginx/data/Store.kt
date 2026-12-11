package com.absolute.maginx.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Everything MAGIN X keeps lives on the phone: one JSON file per chat, projects and memories in
 * preferences, generated images and library files in app storage.
 */
class Store(context: Context) {
    private val ctx = context.applicationContext
    val threadDir = File(ctx.filesDir, "threads").apply { mkdirs() }
    val imagesDir = File(ctx.filesDir, "images").apply { mkdirs() }
    val libraryDir = File(ctx.filesDir, "library").apply { mkdirs() }
    val photosDir = File(ctx.filesDir, "photos").apply { mkdirs() }
    private val prefs = ctx.getSharedPreferences("maginx", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- settings

    fun str(key: String, def: String = ""): String = prefs.getString(key, def) ?: def
    fun putStr(key: String, value: String) { prefs.edit().putString(key, value).apply() }
    fun bool(key: String, def: Boolean): Boolean = prefs.getBoolean(key, def)
    fun putBool(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }

    fun favorites(): Set<String> = HashSet(prefs.getStringSet("favorites", emptySet()) ?: emptySet())
    fun setFavorites(paths: Set<String>) { prefs.edit().putStringSet("favorites", HashSet(paths)).apply() }

    // ---------------------------------------------------------------- chats

    fun loadThreads(): List<ChatThread> {
        val files = threadDir.listFiles()?.toList() ?: emptyList()
        return files.mapNotNull { f -> runCatching { threadFrom(JSONObject(f.readText())) }.getOrNull() }
            .sortedByDescending { it.updated }
    }

    fun saveThread(t: ChatThread) {
        runCatching { File(threadDir, "${t.id}.json").writeText(threadJson(t).toString()) }
    }

    fun deleteThread(id: String) { File(threadDir, "$id.json").delete() }

    /** Cloud sync: the exact JSON kept on the phone, and back. */
    fun threadBlob(t: ChatThread): String = threadJson(t).toString()
    fun threadFromBlob(blob: String): ChatThread? = runCatching { threadFrom(JSONObject(blob)) }.getOrNull()

    fun deleteAllThreads() { threadDir.listFiles()?.forEach { it.delete() } }

    /** Template previews generated on this phone (fallback when the APK has no bundled preview). */
    val previewDir = File(ctx.filesDir, "tpl").apply { mkdirs() }

    // ---------------------------------------------------------------- projects & memory

    fun loadProjects(): List<Project> = runCatching {
        val arr = JSONArray(str("projects", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Project(o.getString("id"), o.optString("name"), o.optString("emoji", "📁"), o.optString("instructions"), o.optLong("created"))
        }
    }.getOrDefault(emptyList())

    fun saveProjects(list: List<Project>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().put("id", p.id).put("name", p.name).put("emoji", p.emoji).put("instructions", p.instructions).put("created", p.created))
        }
        putStr("projects", arr.toString())
    }

    fun loadMemories(): List<Memory> = runCatching {
        val arr = JSONArray(str("memories", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Memory(o.getString("id"), o.optString("text"), o.optLong("time"))
        }
    }.getOrDefault(emptyList())

    fun saveMemories(list: List<Memory>) {
        val arr = JSONArray()
        list.forEach { m -> arr.put(JSONObject().put("id", m.id).put("text", m.text).put("time", m.time)) }
        putStr("memories", arr.toString())
    }

    // ---------------------------------------------------------------- library

    fun library(): List<LibItem> {
        val images = (imagesDir.listFiles()?.toList() ?: emptyList()).map { f ->
            LibItem(f.absolutePath, f.name, "image", f.lastModified(), f.length())
        }
        val files = (libraryDir.listFiles()?.toList() ?: emptyList()).map { f ->
            val kind = if (f.name.lowercase().let { it.endsWith(".jpg") || it.endsWith(".png") || it.endsWith(".webp") }) "image" else "file"
            LibItem(f.absolutePath, f.name, kind, f.lastModified(), f.length())
        }
        return (images + files).sortedByDescending { it.time }
    }

    // ---------------------------------------------------------------- JSON

    private fun threadJson(t: ChatThread): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("created", t.created)
        put("updated", t.updated)
        put("persona", t.persona)
        put("projectId", t.projectId ?: "")
        put("pinned", t.pinned)
        put("vibe", t.vibe)
        put("archived", t.archived)
        put("locked", t.locked)
        put("messages", JSONArray().apply { t.messages.forEach { put(msgJson(it)) } })
    }

    private fun threadFrom(o: JSONObject): ChatThread {
        val arr = o.optJSONArray("messages") ?: JSONArray()
        return ChatThread(
            id = o.getString("id"),
            title = o.optString("title", "New chat"),
            created = o.optLong("created"),
            updated = o.optLong("updated"),
            persona = o.optString("persona", "default"),
            projectId = o.optString("projectId").takeIf { it.isNotBlank() },
            pinned = o.optBoolean("pinned", false),
            vibe = o.optString("vibe"),
            archived = o.optBoolean("archived", false),
            locked = o.optBoolean("locked", false),
            messages = (0 until arr.length()).map { msgFrom(arr.getJSONObject(it)) }
        )
    }

    private fun msgJson(m: ChatMsg): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("role", m.role)
        put("text", m.text)
        put("time", m.time)
        put("images", JSONArray().apply { m.images.forEach { put(it) } })
        put("fileName", m.fileName ?: "")
        put("fileText", m.fileText ?: "")
        put("reasoning", m.reasoning)
        put("via", m.via)
        put("ms", m.ms)
        put("sources", JSONArray().apply {
            m.sources.forEach { s -> put(JSONObject().put("title", s.title).put("url", s.url).put("snippet", s.snippet)) }
        })
        put("rating", m.rating)
        put("error", m.error)
        put("memoryNote", m.memoryNote ?: "")
        put("crisis", m.crisis)
        if (m.pending) put("pending", true)
        if (m.thinkMs > 0) put("thinkMs", m.thinkMs)
        if (m.research.isNotEmpty()) put("research", m.research)
        if (m.studio.isNotEmpty()) put("studio", m.studio)
        if (m.tools.isNotEmpty()) put("tools", JSONArray().apply {
            m.tools.forEach { t ->
                put(
                    JSONObject().put("plugin", t.plugin).put("icon", t.icon).put("tool", t.tool).put("args", t.args)
                        .put("result", t.result).put("ok", t.ok).put("ms", t.ms)
                )
            }
        })
    }

    private fun msgFrom(o: JSONObject): ChatMsg {
        val imgs = o.optJSONArray("images") ?: JSONArray()
        val src = o.optJSONArray("sources") ?: JSONArray()
        return ChatMsg(
            id = o.getString("id"),
            role = o.optString("role", "user"),
            text = o.optString("text"),
            time = o.optLong("time"),
            images = (0 until imgs.length()).map { imgs.getString(it) },
            fileName = o.optString("fileName").takeIf { it.isNotBlank() },
            fileText = o.optString("fileText").takeIf { it.isNotBlank() },
            reasoning = o.optString("reasoning"),
            via = o.optString("via"),
            ms = o.optLong("ms"),
            sources = (0 until src.length()).map { i ->
                val s = src.getJSONObject(i)
                Source(s.optString("title"), s.optString("url"), s.optString("snippet"))
            },
            rating = o.optInt("rating"),
            error = o.optBoolean("error"),
            memoryNote = o.optString("memoryNote").takeIf { it.isNotBlank() },
            crisis = o.optBoolean("crisis", false),
            pending = o.optBoolean("pending", false),
            thinkMs = o.optLong("thinkMs", 0L),
            research = o.optString("research"),
            studio = o.optString("studio"),
            tools = (o.optJSONArray("tools") ?: JSONArray()).let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val t = a.optJSONObject(i) ?: return@mapNotNull null
                    ToolUse(
                        t.optString("plugin"), t.optString("icon"), t.optString("tool"), t.optString("args"),
                        t.optString("result"), t.optBoolean("ok", true), t.optLong("ms")
                    )
                }
            }
        )
    }
}
