package com.example.social

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 🗄️ Absolution Vault — your personal stash of memes, MAGIN-X roast cards, links and text.
 * Stored on-device (prefs `absolution_vault`), newest first, capped so it can never bloat.
 */
data class VaultItem(
    val id: String,
    /** meme | roast | link | text */
    val type: String,
    val title: String,
    /** Image/GIF url for memes, the roast text for roasts, the url for links, the body for text. */
    val content: String,
    val source: String = "",
    val savedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("type", type).put("title", title).put("content", content)
        .put("source", source).put("savedAt", savedAt)

    /** Payload that travels inside a ⟦ABX:drop⟧ chat token. */
    fun toDrop(fromName: String): JSONObject = JSONObject()
        .put("type", type).put("title", title.take(120)).put("content", content.take(2_000))
        .put("source", source.take(200)).put("from", fromName.take(40))

    companion object {
        fun typeLabel(type: String?): String = when (type) {
            "meme" -> "Meme"
            "roast" -> "Roast card"
            "link" -> "Link"
            "text" -> "Note"
            else -> "Item"
        }

        fun typeEmoji(type: String?): String = when (type) {
            "meme" -> "🖼️"
            "roast" -> "🔥"
            "link" -> "🔗"
            "text" -> "📝"
            else -> "🎁"
        }

        fun fromJson(o: JSONObject): VaultItem? {
            val id = o.optString("id").ifBlank { return null }
            return VaultItem(
                id, o.optString("type", "text"), o.optString("title"), o.optString("content"),
                o.optString("source"), o.optLong("savedAt", System.currentTimeMillis())
            )
        }

        fun fromDrop(o: JSONObject): VaultItem = VaultItem(
            UUID.randomUUID().toString().take(12), o.optString("type", "text"),
            o.optString("title"), o.optString("content"), o.optString("source")
        )

        /** Best guess of the type for free text the user pasted. */
        fun guessType(content: String): String {
            val c = content.trim().lowercase()
            val isUrl = c.startsWith("http://") || c.startsWith("https://")
            return when {
                isUrl && Regex("\\.(gif|png|jpe?g|webp)(\\?.*)?$").containsMatchIn(c) -> "meme"
                isUrl && (c.contains("giphy.com/media") || c.contains("i.redd.it") || c.contains("i.imgur.com")) -> "meme"
                isUrl -> "link"
                else -> "text"
            }
        }
    }
}

object VaultStore {
    private const val PREFS = "absolution_vault"
    private const val KEY = "items_v1"
    private const val MAX_ITEMS = 300

    private val _items = MutableStateFlow<List<VaultItem>>(emptyList())
    val items: StateFlow<List<VaultItem>> = _items.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            val arr = runCatching { JSONArray(raw ?: "[]") }.getOrDefault(JSONArray())
            _items.value = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { VaultItem.fromJson(it) } }
            loaded = true
        }
    }

    private fun persist(context: Context, list: List<VaultItem>) {
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** Saves an item (skips exact duplicates of the same content). Returns true when added. */
    fun save(context: Context, type: String, title: String, content: String, source: String = ""): Boolean {
        init(context)
        val body = content.trim()
        if (body.isBlank()) return false
        synchronized(this) {
            if (_items.value.any { it.content == body && it.type == type }) return false
            val item = VaultItem(UUID.randomUUID().toString().take(12), type, title.trim().take(120), body.take(4_000), source.take(200))
            val next = (listOf(item) + _items.value).take(MAX_ITEMS)
            _items.value = next
            persist(context, next)
        }
        return true
    }

    fun saveItem(context: Context, item: VaultItem): Boolean = save(context, item.type, item.title, item.content, item.source)

    fun remove(context: Context, id: String) {
        init(context)
        synchronized(this) {
            val next = _items.value.filterNot { it.id == id }
            _items.value = next
            persist(context, next)
        }
    }

    /** An item from the account's mesh graph (another phone saved it). */
    fun mergeRemote(context: Context, item: VaultItem) {
        init(context)
        synchronized(this) {
            if (_items.value.any { it.id == item.id || (it.content == item.content && it.type == item.type) }) return
            val next = (_items.value + item).sortedByDescending { it.savedAt }.take(MAX_ITEMS)
            _items.value = next
            persist(context, next)
        }
    }

    /** Deleted on another phone. */
    fun removeRemote(context: Context, id: String) {
        init(context)
        synchronized(this) {
            if (_items.value.none { it.id == id }) return
            val next = _items.value.filterNot { it.id == id }
            _items.value = next
            persist(context, next)
        }
    }

    fun contains(content: String): Boolean = _items.value.any { it.content == content.trim() }
}
