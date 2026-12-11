package com.example.social

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.floor
import kotlin.math.pow

/**
 * XP: levels 1–100. XP comes from chatting (anti-spam: one award per 8 s and a
 * daily chat cap), winning roasts / roast battles / trivia / arcade matches, and earning Aura.
 */
object XpLedger {
    private const val PREFS = "absolution_progress"
    const val MAX_LEVEL = 100
    private const val CHAT_XP = 4
    private const val CHAT_COOLDOWN_MS = 8_000L
    private const val CHAT_DAILY_CAP = 400

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _xp = MutableStateFlow(0)
    val xp: StateFlow<Int> = _xp.asStateFlow()
    private val _levelUp = MutableStateFlow(0)
    /** Increments on every level-up (UI plays the XP orb burst + chime). */
    val levelUp: StateFlow<Int> = _levelUp.asStateFlow()
    @Volatile private var app: Context? = null
    @Volatile private var lastChatAt = 0L

    fun init(context: Context) {
        app = context.applicationContext
        _xp.value = prefs(context).getInt("xp", 0)
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Total XP needed to *reach* [level] (level 1 = 0 XP). Gentle curve: Lv10 ≈ 1.3k, Lv50 ≈ 20k, Lv100 ≈ 63k. */
    fun xpForLevel(level: Int): Int {
        val l = level.coerceIn(1, MAX_LEVEL)
        return floor(45.0 * (l - 1).toDouble().pow(1.58)).toInt()
    }

    fun levelFor(xp: Int): Int {
        var lo = 1
        var hi = MAX_LEVEL
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (xpForLevel(mid) <= xp) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** 0..1 progress inside the current level. */
    fun progressFor(xp: Int): Float {
        val l = levelFor(xp)
        if (l >= MAX_LEVEL) return 1f
        val a = xpForLevel(l)
        val b = xpForLevel(l + 1)
        return ((xp - a).toFloat() / (b - a).coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    fun add(amount: Int, reason: String = "") {
        val c = app ?: return
        if (amount <= 0) return
        synchronized(this) {
            val p = prefs(c)
            val before = p.getInt("xp", 0)
            val after = (before + amount).coerceAtMost(10_000_000)
            p.edit().putInt("xp", after).apply()
            _xp.value = after
            if (levelFor(after) > levelFor(before)) _levelUp.value++
        }
        pushSoon()
    }

    /** Chat message sent → small XP with anti-spam (cooldown + daily cap). */
    fun onChatMessage(text: String) {
        val c = app ?: return
        val now = System.currentTimeMillis()
        if (text.trim().length < 2 || now - lastChatAt < CHAT_COOLDOWN_MS) return
        val day = now / 86_400_000L
        val p = prefs(c)
        val used = if (p.getLong("chat_day", -1) == day) p.getInt("chat_used", 0) else 0
        if (used >= CHAT_DAILY_CAP) return
        lastChatAt = now
        p.edit().putLong("chat_day", day).putInt("chat_used", used + CHAT_XP).apply()
        add(CHAT_XP, "chat")
    }

    /** Aura earned from MAGIN-X verdicts also feeds XP (half rate). */
    fun onAura(delta: Int) {
        if (delta > 0) add((delta / 2).coerceAtLeast(1), "aura")
    }

    /** A phone restoring the account from the mesh: never lose XP, never double it. */
    fun restoreAtLeast(value: Int) {
        val c = app ?: return
        if (value <= 0) return
        synchronized(this) {
            val p = prefs(c)
            if (value > p.getInt("xp", 0)) {
                p.edit().putInt("xp", value.coerceAtMost(10_000_000)).apply()
                _xp.value = value.coerceAtMost(10_000_000)
            }
        }
    }

    // XP is published to the account's Gun.js graph by mesh.MeshSync (it watches [xp]).
    private fun pushSoon() = Unit

    /** XP + lifetime Aura for a batch of account uids (Discover list) — read from the Gun mesh. */
    suspend fun fetch(uids: List<String>): Map<String, Pair<Int, Int>> =
        runCatching { com.example.mesh.MeshSync.levels(uids) }.getOrDefault(emptyMap())
}

/** Who am I, across Firebase (account uid) and chat (abs_… id). */
object Identity {
    fun accountUid(): String? = runCatching {
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
    }.getOrNull()?.takeIf { it.length >= 6 }

    fun chatId(context: Context): String = runCatching { com.example.chat.ChatEngine.get(context).currentUserId }.getOrDefault("")

    fun displayName(context: Context): String = runCatching { com.example.chat.ChatEngine.get(context).currentUserName }.getOrDefault("")
        .ifBlank { runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.displayName }.getOrNull().orEmpty() }
        .ifBlank { "Player" }

    fun lifetimeAura(context: Context): Int {
        val id = chatId(context)
        return if (id.isBlank()) 0 else com.example.ui.chat.AuraLedger.lifetime(context, id)
    }
}

/** Unlockable chat-bubble skins + Skeleton arrow colours (Settings → Skins). */
object Skins {
    private const val PREFS = "absolution_skins"

    data class BubbleSkin(val id: String, val title: String, val unlockLevel: Int, val top: Color, val bottom: Color, val border: Color)

    val BUBBLES = listOf(
        BubbleSkin("nexus", "Nexus Pink (default)", 1, Color(0xEBFF2E9A), Color(0xE0B04DFF), Color(0x00000000)),
        BubbleSkin("obsidian", "Cyber Obsidian", 3, Color(0xFF1C1527), Color(0xFF0C0812), Color(0xFFB04DFF)),
        BubbleSkin("sculk", "Echo-moss Cyan", 8, Color(0xFF0B3A41), Color(0xFF04171A), Color(0xFF2EF2E2)),
        BubbleSkin("amethyst", "Amethyst Glow", 15, Color(0xFF8E44D9), Color(0xFF4A1A7A), Color(0xFFE0B3FF)),
        BubbleSkin("netherite", "Underdark Gold", 25, Color(0xFF3B3236), Color(0xFF1E1A1C), Color(0xFFFFD24D))
    )

    data class ArrowColor(val id: String, val title: String, val unlockLevel: Int, val hex: String)

    val ARROWS = listOf(
        ArrowColor("cyan", "Soul Cyan", 1, "#8ff7ff"),
        ArrowColor("pink", "Nexus Pink", 2, "#ff7ac1"),
        ArrowColor("gold", "Underdark Gold", 10, "#ffd24d"),
        ArrowColor("ender", "Void Purple", 18, "#c04dff"),
        ArrowColor("toxic", "XP Green", 30, "#7dff4d")
    )

    private val _bubble = MutableStateFlow("nexus")
    val bubble: StateFlow<String> = _bubble.asStateFlow()
    private val _arrow = MutableStateFlow("cyan")
    val arrow: StateFlow<String> = _arrow.asStateFlow()

    fun init(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _bubble.value = p.getString("bubble", "nexus") ?: "nexus"
        _arrow.value = p.getString("arrow", "cyan") ?: "cyan"
    }

    fun setBubble(context: Context, id: String) {
        _bubble.value = id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("bubble", id).apply()
    }

    fun setArrow(context: Context, id: String) {
        _arrow.value = id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("arrow", id).apply()
    }

    fun bubbleSkin(id: String = _bubble.value): BubbleSkin = BUBBLES.firstOrNull { it.id == id } ?: BUBBLES.first()
    fun arrowHex(id: String = _arrow.value): String = ARROWS.firstOrNull { it.id == id }?.hex ?: ARROWS.first().hex
}
