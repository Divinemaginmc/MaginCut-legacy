package com.absolute.maginx.data

import com.absolute.maginx.ai.Cat
import com.absolute.maginx.ai.Skill
import com.absolute.maginx.ai.Skills
import com.absolute.maginx.ai.Template
import com.absolute.maginx.plugins.Manifest
import com.absolute.maginx.plugins.PluginDef
import com.absolute.maginx.plugins.Setting
import com.absolute.maginx.plugins.ToolDef
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the Owner Console publishes to every phone (public.mx_remote): plugins, skills, image templates and whether the
 * MAGIN X cloud engine is on. Parsing is defensive: one bad item is skipped, never the whole config.
 * It never carries engine or model names.
 */
data class RemoteConfig(
    val ver: Long,
    val cloud: Boolean,
    val cloudVision: Boolean,
    val plugins: List<PluginDef>,
    val skills: List<Skill>,
    val templates: List<Template>
) {
    companion object {
        val EMPTY = RemoteConfig(0, false, false, emptyList(), emptyList(), emptyList())

        private val ID = Regex("^[a-z0-9_-]{2,48}$")

        fun parse(o: JSONObject): RemoteConfig = RemoteConfig(
            ver = o.optLong("ver"),
            cloud = o.optBoolean("cloud"),
            cloudVision = o.optBoolean("cloud_vision"),
            plugins = list(o.optJSONArray("plugins")) { plugin(it) },
            skills = list(o.optJSONArray("skills")) { skill(it) },
            templates = list(o.optJSONArray("templates")) { template(it) }
        )

        private fun <T> list(a: JSONArray?, f: (JSONObject) -> T?): List<T> {
            if (a == null) return emptyList()
            return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { runCatching { f(it) }.getOrNull() } }
        }

        private fun strings(a: JSONArray?): List<String> =
            if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { s -> s.isNotEmpty() } }

        private fun plugin(o: JSONObject): PluginDef? {
            val id = o.optString("id")
            val url = o.optString("url").trim()
            val name = o.optString("name").trim()
            if (!ID.matches(id) || !url.startsWith("https://") || name.isEmpty()) return null
            val headers = LinkedHashMap<String, String>()
            o.optJSONObject("headers")?.let { h -> h.keys().forEach { k -> headers[k] = h.optString(k) } }
            val settings = list(o.optJSONArray("settings")) { s ->
                val key = s.optString("key").trim()
                if (key.isEmpty()) null else Setting(key, s.optString("label").ifBlank { key }, s.optBoolean("secret", true), s.optBoolean("required", false), s.optString("hint"))
            }
            val tools = list(o.optJSONArray("tools")) { t ->
                val n = t.optString("name").trim()
                if (n.isEmpty()) null else ToolDef(n, t.optString("description").take(400))
            }
            val transport = o.optString("transport").let { if (it == "sse" || it == "streamable-http") it else "auto" }
            return PluginDef(
                id = "cx-$id", name = name.take(40), description = o.optString("description").take(240),
                icon = o.optString("icon").ifBlank { "🧩" }.take(8), kind = "mcp", url = url, transport = transport,
                author = o.optString("author"), homepage = o.optString("homepage").takeIf { it.startsWith("https://") }.orEmpty(),
                headers = headers, settings = settings, tools = tools, source = "featured",
                prefix = Manifest.slug(name, 16).replace('-', '_')
            )
        }

        private fun skill(o: JSONObject): Skill? {
            val id = o.optString("id")
            val name = o.optString("name").trim()
            val media = runCatching { com.absolute.maginx.ai.Pictures.mediaFromJson(o) }.getOrNull()
            // A pictures-only skill may come with a short instruction: give it a default one.
            val instruction = o.optString("instruction").trim().let { if (it.length < 20 && media != null) "Use this skill's pictures and picture rules whenever it is active." else it }
            if (!ID.matches(id) || name.isEmpty() || instruction.length < 20) return null
            return Skill(
                id = "cx_$id", name = name.take(40), category = o.optString("category").ifBlank { "Planning" }.take(20),
                icon = o.optString("icon").ifBlank { "✨" }.take(8), description = o.optString("description").take(200),
                instruction = instruction.take(2000), defaultOn = o.optBoolean("default_on", true),
                personas = strings(o.optJSONArray("personas")).toSet(),
                trigger = Skills.triggerOf(strings(o.optJSONArray("triggers"))),
                media = media
            )
        }

        private fun template(o: JSONObject): Template? {
            val id = o.optString("id")
            val name = o.optString("name").trim()
            val prompt = o.optString("prompt").trim()
            if (!ID.matches(id) || name.isEmpty() || prompt.length < 8) return null
            val cat = runCatching { Cat.valueOf(o.optString("cat")) }.getOrDefault(Cat.TEMPLATES)
            val edit = o.optString("edit").trim()
            if (cat == Cat.PHOTO && edit.isEmpty()) return null
            return Template(
                id = "cx_$id", name = name.take(30), emoji = o.optString("emoji").ifBlank { "🎨" }.take(8), cat = cat, prompt = prompt.take(1500),
                edit = if (cat == Cat.PHOTO) "$edit Keep the person's face, identity, expression and pose recognisable. High quality, no text, no watermark." else null,
                image = o.optString("image").takeIf { it.startsWith("https://") }
            )
        }
    }
}

/** What a message footer may show: the mode (Auto's persona) and speed, never an engine, provider or model. Pure. */
fun publicVia(via: String): String {
    if (via.isBlank()) return ""
    if (via.contains("· HD")) return "HD"
    val first = via.substringBefore(" · ").trim()
    val c = first.firstOrNull() ?: return ""
    return if (!c.isLetterOrDigit()) first else ""
}
