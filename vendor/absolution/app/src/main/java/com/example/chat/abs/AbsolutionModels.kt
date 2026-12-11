package com.example.chat.abs

import org.json.JSONArray
import org.json.JSONObject

/**
 * 🏰 Absolutions: Discord-style servers inside Absolution chat.
 *
 * An Absolution has a banner, an icon, categories of chambers (each chamber is an ordinary
 * room conversation, so MAGIN-X, chat effects and voices all work inside it), a Feed,
 * Events with RSVPs, Rules, and roles (Owner / Mod / Member). It syncs over the chat MQTT
 * broker as retained JSON, so every member sees edits instantly.
 */
enum class ChamberKind { TEXT, ANNOUNCE }

enum class AbsRole(val label: String) { OWNER("Owner"), MOD("Mod"), MEMBER("Member") }

data class Chamber(
    val id: String,
    val name: String,
    val emoji: String,
    val topic: String = "",
    val kind: ChamberKind = ChamberKind.TEXT,
    /** Room id of the underlying conversation (abs.<sid>.<cid>; HQ maps to the classic rooms). */
    val room: String
)

data class AbsCategory(val id: String, val name: String, val emoji: String, val chambers: List<Chamber>)

data class AbsEvent(val id: String, val title: String, val at: Long, val details: String, val byName: String, val emoji: String = "📅")

data class Absolution(
    val id: String,
    val name: String,
    val icon: String,
    val color: Long,
    val banner: String,
    val bannerUrl: String = "",
    val iconUrl: String = "",
    val description: String = "",
    val ownerId: String,
    val ownerName: String,
    val public: Boolean,
    val categories: List<AbsCategory>,
    val mods: Set<String> = emptySet(),
    val banned: Set<String> = emptySet(),
    val rules: List<String> = emptyList(),
    val events: List<AbsEvent> = emptyList(),
    val updatedAt: Long,
    val editedBy: String = "",
    val builtIn: Boolean = false,
    val deleted: Boolean = false
) {
    val feedRoom: String get() = if (builtIn) "hq.feed" else "abs.${id.lowercase()}.feed"
    val allChambers: List<Chamber> get() = categories.flatMap { it.chambers }

    fun roleOf(uid: String): AbsRole = when {
        builtIn -> AbsRole.MEMBER
        uid == ownerId -> AbsRole.OWNER
        uid in mods -> AbsRole.MOD
        else -> AbsRole.MEMBER
    }

    fun canManage(uid: String): Boolean = !builtIn && (uid == ownerId || uid in mods)

    fun toJson(): JSONObject = JSONObject().apply {
        put("v", 1); put("id", id); put("name", name); put("icon", icon); put("color", color)
        put("banner", banner); put("bannerUrl", bannerUrl); put("iconUrl", iconUrl); put("desc", description)
        put("ownerId", ownerId); put("ownerName", ownerName); put("public", public)
        put("mods", JSONArray(mods.toList())); put("banned", JSONArray(banned.toList()))
        put("rules", JSONArray(rules)); put("updatedAt", updatedAt); put("editedBy", editedBy); put("deleted", deleted)
        put("cats", JSONArray().apply {
            categories.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("name", c.name); put("emoji", c.emoji)
                    put("ch", JSONArray().apply {
                        c.chambers.forEach { ch ->
                            put(JSONObject().put("id", ch.id).put("name", ch.name).put("emoji", ch.emoji)
                                .put("topic", ch.topic).put("kind", ch.kind.name).put("room", ch.room))
                        }
                    })
                })
            }
        })
        put("events", JSONArray().apply {
            events.forEach { e -> put(JSONObject().put("id", e.id).put("title", e.title).put("at", e.at).put("details", e.details).put("by", e.byName).put("emoji", e.emoji)) }
        })
    }

    companion object {
        fun fromJson(o: JSONObject): Absolution? = runCatching {
            fun strings(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
            val id = o.getString("id")
            val cats = o.optJSONArray("cats") ?: JSONArray()
            Absolution(
                id = id,
                name = o.optString("name").take(40).ifBlank { "Absolution" },
                icon = o.optString("icon").ifBlank { "🏰" },
                color = o.optLong("color", 0xFF7C4DFF),
                banner = o.optString("banner").ifBlank { "aurora" },
                bannerUrl = o.optString("bannerUrl").takeIf { it.startsWith("https://") }.orEmpty(),
                iconUrl = o.optString("iconUrl").takeIf { it.startsWith("https://") }.orEmpty(),
                description = o.optString("desc").take(200),
                ownerId = o.optString("ownerId"),
                ownerName = o.optString("ownerName").take(40),
                public = o.optBoolean("public"),
                mods = strings(o.optJSONArray("mods")).toSet(),
                banned = strings(o.optJSONArray("banned")).toSet(),
                rules = strings(o.optJSONArray("rules")).take(30),
                updatedAt = o.optLong("updatedAt"),
                editedBy = o.optString("editedBy"),
                deleted = o.optBoolean("deleted"),
                categories = (0 until cats.length()).mapNotNull { i ->
                    val c = cats.optJSONObject(i) ?: return@mapNotNull null
                    val chs = c.optJSONArray("ch") ?: JSONArray()
                    AbsCategory(
                        id = c.optString("id"), name = c.optString("name").take(32), emoji = c.optString("emoji"),
                        chambers = (0 until chs.length()).mapNotNull { j ->
                            val h = chs.optJSONObject(j) ?: return@mapNotNull null
                            val cid = h.optString("id").ifBlank { return@mapNotNull null }
                            Chamber(
                                id = cid, name = h.optString("name").take(32), emoji = h.optString("emoji"),
                                topic = h.optString("topic").take(120),
                                kind = runCatching { ChamberKind.valueOf(h.optString("kind")) }.getOrDefault(ChamberKind.TEXT),
                                room = h.optString("room").ifBlank { "abs.${id.lowercase()}.$cid" }
                            )
                        }
                    )
                },
                events = (o.optJSONArray("events") ?: JSONArray()).let { a ->
                    (0 until a.length()).mapNotNull { i ->
                        val e = a.optJSONObject(i) ?: return@mapNotNull null
                        AbsEvent(e.optString("id"), e.optString("title").take(60), e.optLong("at"), e.optString("details").take(300), e.optString("by"), e.optString("emoji").ifBlank { "📅" })
                    }
                }
            )
        }.getOrNull()
    }
}

/** Public directory card (Discover). */
data class AbsCard(
    val id: String, val name: String, val icon: String, val color: Long, val iconUrl: String,
    val description: String, val members: Int, val ownerName: String, val updatedAt: Long
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("icon", icon).put("color", color)
        .put("iconUrl", iconUrl).put("desc", description).put("members", members).put("ownerName", ownerName).put("updatedAt", updatedAt)

    companion object {
        fun fromJson(o: JSONObject): AbsCard? = runCatching {
            AbsCard(o.getString("id"), o.optString("name").take(40), o.optString("icon").ifBlank { "🏰" }, o.optLong("color", 0xFF7C4DFF),
                o.optString("iconUrl"), o.optString("desc").take(200), o.optInt("members"), o.optString("ownerName").take(40), o.optLong("updatedAt"))
        }.getOrNull()
    }
}

data class AbsMember(val id: String, val name: String, val badge: String?, val joinedAt: Long)

/** Banner presets (gradients drawn in Compose) + emoji palettes for quick picking. */
object AbsLook {
    val BANNERS = listOf("aurora", "sunset", "sculk", "void", "sakura", "ocean", "nether", "gold")
    val COLORS = listOf(0xFF7C4DFF, 0xFFF2338F, 0xFF0098C9, 0xFF12A65A, 0xFFFF8A00, 0xFFE5304F, 0xFF00A99D, 0xFF3D5AFE)
    val ICONS = listOf("🏰", "⚔️", "🐉", "🌸", "🎮", "🔥", "🌙", "💎", "👑", "🍺", "🧪", "🎧", "📚", "⚡", "🌊", "🦊")
    val CHAMBER_EMOJI = listOf("💬", "👋", "📣", "❓", "🔗", "🎮", "😂", "🎨", "🎵", "📸", "🧠", "🐛", "📦", "🙋", "🍿", "🏆", "🛠️", "🌐")
    val CATEGORY_EMOJI = listOf("📌", "💬", "🎮", "🚚", "🐛", "🎨", "🔊", "📚", "🌸", "🏆", "🔥", "🛡️")
}

/** Starter layouts for a new Absolution (the owner can change everything afterwards). */
object AbsTemplates {
    data class T(val id: String, val label: String, val emoji: String, val cats: List<Triple<String, String, List<Triple<String, String, ChamberKind>>>>, val rules: List<String>)

    private val text = ChamberKind.TEXT
    private val ann = ChamberKind.ANNOUNCE

    private val startHere = Triple("📌", "Start Here", listOf(Triple("👋", "welcome", ann), Triple("📣", "announcements", ann), Triple("❓", "faq", text), Triple("🔗", "official-links", ann)))

    val ALL = listOf(
        T("friends", "Friends hangout", "🍺", listOf(
            startHere,
            Triple("💬", "Hangout", listOf(Triple("💬", "general", text), Triple("😂", "memes", text), Triple("📸", "pics", text), Triple("🎵", "music", text)))
        ), listOf("Be kind, no hate.", "No spam or self-promo.", "Keep it fun for everyone.")),
        T("gaming", "Gaming squad", "🎮", listOf(
            startHere,
            Triple("🎮", "Gaming", listOf(Triple("🎮", "lfg", text), Triple("🤝", "co-op", text), Triple("🏆", "clips", text), Triple("🛠️", "builds", text))),
            Triple("🐛", "Bug Reports", listOf(Triple("🤖", "android-bugs", text), Triple("🍎", "ios-bugs", text)))
        ), listOf("Respect every player.", "No cheating talk.", "Clips must be your own.")),
        T("anime", "Anime club", "🌸", listOf(
            startHere,
            Triple("🌸", "Anime", listOf(Triple("🌸", "seasonal", text), Triple("📚", "manga", text), Triple("🎨", "fanart", text), Triple("🍿", "watch-party", text)))
        ), listOf("Spoiler-tag new episodes.", "Respect every fandom.", "No NSFW.")),
        T("study", "Study group", "📚", listOf(
            startHere,
            Triple("📚", "Study", listOf(Triple("📚", "homework-help", text), Triple("🧠", "focus-room", text), Triple("📎", "resources", text)))
        ), listOf("Help, don't just copy.", "Stay on topic in study chambers.")),
        T("blank", "Start blank", "✨", listOf(
            Triple("💬", "Chambers", listOf(Triple("💬", "general", text)))
        ), emptyList())
    )
}
