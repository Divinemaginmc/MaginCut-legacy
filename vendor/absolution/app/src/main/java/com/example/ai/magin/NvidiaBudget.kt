package com.example.ai.magin

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the keyed NVIDIA endpoint from burning the owner's credit card:
 *  • daily caps (all calls + a much smaller cap for the giant "Ultra" class models),
 *  • a per-minute rate limiter (background work gets a far lower share),
 *  • background jobs (referee, chips) stop using NVIDIA once 60 % of the day is spent,
 *  • an answer cache so asking the same hard question twice costs nothing.
 * Keyless providers keep racing either way, so hitting a cap never breaks MAGIN-X.
 */
object NvidiaBudget {
    enum class Level(val label: String, val dailyTotal: Int, val dailyUltra: Int) {
        SAVER("Saver", 80, 6),
        BALANCED("Balanced", 220, 20),
        GENEROUS("Generous", 450, 50)
    }

    data class Usage(
        val day: String,
        val total: Int,
        val ultra: Int,
        val level: Level,
        val cacheHits: Int,
        val blocked: Int
    ) {
        val totalLeft: Int get() = (level.dailyTotal - total).coerceAtLeast(0)
        val ultraLeft: Int get() = (level.dailyUltra - ultra).coerceAtLeast(0)
    }

    private const val PREFS = "magin_nvidia_budget"
    private const val PER_MINUTE = 18
    private const val PER_MINUTE_BACKGROUND = 5
    private const val BACKGROUND_SHARE = 0.6f
    private const val CACHE_MAX = 48
    private const val CACHE_TTL_MS = 2 * 60 * 60_000L

    @Volatile private var ctx: Context? = null
    private val _usage = MutableStateFlow(Usage(today(), 0, 0, Level.BALANCED, 0, 0))
    val usage: StateFlow<Usage> = _usage.asStateFlow()

    private val minuteWindow = ArrayDeque<Long>()
    private val minuteWindowBg = ArrayDeque<Long>()

    private data class Cached(val text: String, val at: Long)
    private val cache = object : LinkedHashMap<String, Cached>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean = size > CACHE_MAX
    }

    fun init(context: Context) {
        if (ctx != null) return
        val app = context.applicationContext
        ctx = app
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val level = runCatching { Level.valueOf(p.getString("level", Level.BALANCED.name)!!) }.getOrDefault(Level.BALANCED)
        val day = p.getString("day", today()) ?: today()
        _usage.value = if (day == today()) {
            Usage(day, p.getInt("total", 0), p.getInt("ultra", 0), level, p.getInt("hits", 0), p.getInt("blocked", 0))
        } else Usage(today(), 0, 0, level, 0, 0)
    }

    fun setLevel(level: Level) {
        _usage.value = _usage.value.copy(level = level)
        persist()
    }

    /**
     * Reserve one NVIDIA call. [ultra] = a giant model; [background] = not directly asked for by
     * the user. Returns false when the call should skip NVIDIA (keyless racers still answer).
     */
    @Synchronized
    fun tryAcquire(ultra: Boolean, background: Boolean): Boolean {
        rollover()
        val u = _usage.value
        val now = System.currentTimeMillis()
        prune(minuteWindow, now)
        prune(minuteWindowBg, now)
        val deny = when {
            u.total >= u.level.dailyTotal -> true
            ultra && u.ultra >= u.level.dailyUltra -> true
            background && u.total >= (u.level.dailyTotal * BACKGROUND_SHARE).toInt() -> true
            minuteWindow.size >= PER_MINUTE -> true
            background && minuteWindowBg.size >= PER_MINUTE_BACKGROUND -> true
            else -> false
        }
        if (deny) {
            _usage.value = u.copy(blocked = u.blocked + 1)
            return false
        }
        minuteWindow.addLast(now)
        if (background) minuteWindowBg.addLast(now)
        _usage.value = u.copy(total = u.total + 1, ultra = u.ultra + if (ultra) 1 else 0)
        persist()
        return true
    }

    /** Peek: would an Ultra call be allowed right now (without reserving it)? */
    fun ultraAvailable(): Boolean {
        rollover()
        val u = _usage.value
        return u.ultra < u.level.dailyUltra && u.total < u.level.dailyTotal
    }

    // ------------------------------------------------------------------ answer cache

    fun cacheKey(messages: List<MaginMsg>): String? {
        val lastUser = messages.lastOrNull { it.role == "user" } ?: return null
        if (lastUser.images.isNotEmpty()) return null
        val q = lastUser.content.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
        if (q.length < 12) return null
        val prevAssistant = messages.lastOrNull { it.role == "assistant" }?.content?.take(200).orEmpty()
        val digest = MessageDigest.getInstance("SHA-1").digest("$q\u0000$prevAssistant".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    @Synchronized
    fun cached(key: String?): String? {
        key ?: return null
        val c = cache[key] ?: return null
        if (System.currentTimeMillis() - c.at > CACHE_TTL_MS) {
            cache.remove(key)
            return null
        }
        _usage.value = _usage.value.copy(cacheHits = _usage.value.cacheHits + 1)
        return c.text
    }

    @Synchronized
    fun remember(key: String?, text: String) {
        if (key == null || text.length < 40) return
        cache[key] = Cached(text, System.currentTimeMillis())
    }

    // ------------------------------------------------------------------ internals

    private fun prune(q: ArrayDeque<Long>, now: Long) {
        while (q.isNotEmpty() && now - q.first() > 60_000L) q.removeFirst()
    }

    private fun rollover() {
        val t = today()
        val u = _usage.value
        if (u.day != t) {
            _usage.value = Usage(t, 0, 0, u.level, 0, 0)
            persist()
        }
    }

    private fun persist() {
        val c = ctx ?: return
        val u = _usage.value
        runCatching {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("day", u.day)
                .putInt("total", u.total)
                .putInt("ultra", u.ultra)
                .putInt("hits", u.cacheHits)
                .putInt("blocked", u.blocked)
                .putString("level", u.level.name)
                .apply()
        }
    }

    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    /** Test hook. */
    internal fun resetForTest(level: Level = Level.BALANCED) {
        ctx = null
        minuteWindow.clear(); minuteWindowBg.clear()
        synchronized(this) { cache.clear() }
        _usage.value = Usage(today(), 0, 0, level, 0, 0)
    }
}
