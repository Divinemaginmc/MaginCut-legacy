package com.example.core.net

import android.content.Context
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * ⚑ LANDMARK Core engine · Net guard (v-2:2): **one allowlist + per-API budgets** in one place.
 *  - [Api]: Groq, NVIDIA, KLIPY, GIPHY each have a per-minute and per-day budget on this phone, so one
 *    phone can't burn the shared free quota (Groq free plan from 14 Dec: 10 RPM / 100 RPD per org).
 *    The owner can change any budget remotely: `budget.<api>` = {"min": n, "day": n} (Owner Console).
 *  - [ALLOWED]: hosts the app's API clients may call. Strict clients (keys inside) refuse anything else.
 *  - [interceptor]: plug into an OkHttp client; a spent budget answers a local 429 (callers already
 *    treat 429 as "bench and fall back"), so no request leaves the phone.
 */
object NetGuard {
    enum class Api(val wire: String, val hosts: Set<String>, val perMin: Int, val perDay: Int) {
        GROQ("groq", setOf("api.groq.com"), 8, 150),
        NVIDIA("nvidia", setOf("integrate.api.nvidia.com"), 40, 1500),
        KLIPY("klipy", setOf("api.klipy.com"), 40, 1500),
        GIPHY("giphy", setOf("api.giphy.com"), 12, 120),
    }

    /** Every host an API client may talk to (media/CDN hosts are fetched by the image loader, not here). */
    val ALLOWED: Set<String> = setOf(
        "api.groq.com", "integrate.api.nvidia.com", "api.klipy.com", "api.giphy.com",
        "api.imgflip.com", "api.openverse.org", "api.openverse.engineering",
        "gen.pollinations.ai", "text.pollinations.ai", "image.pollinations.ai",
        "ykutypzblaanhvxzrmar.supabase.co",
        "firestore.googleapis.com", "firebaseinstallations.googleapis.com", "identitytoolkit.googleapis.com",
        "securetoken.googleapis.com", "www.googleapis.com", "oauth2.googleapis.com",
        "feeds.gamepix.com", "speech.platform.bing.com", "huggingface.co", "github.com",
    )

    fun allowed(host: String?): Boolean {
        val h = host?.lowercase()?.trimEnd('.') ?: return false
        return h in ALLOWED || h.endsWith(".supabase.co") || h.endsWith(".hf.co") || h.endsWith(".githubusercontent.com")
    }

    fun apiFor(host: String?): Api? { val h = host?.lowercase() ?: return null; return Api.entries.firstOrNull { h in it.hosts } }

    // ---------------------------------------------------------------- budgets
    private val minute = HashMap<Api, ArrayDeque<Long>>()
    private val day = HashMap<Api, Int>()
    private var dayKey = ""
    @Volatile private var app: Context? = null
    private const val PREFS = "absolution_net_budget"

    fun init(context: Context) {
        val ctx = context.applicationContext
        app = ctx
        synchronized(this) {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            dayKey = p.getString("day", "") ?: ""
            if (dayKey == today()) Api.entries.forEach { day[it] = p.getInt(it.wire, 0) }
        }
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun limits(api: Api): Pair<Int, Int> {
        val o = runCatching { com.example.engine.ops.RemoteConfig.obj("budget.${api.wire}") }.getOrNull()
        return (o?.optInt("min", api.perMin) ?: api.perMin) to (o?.optInt("day", api.perDay) ?: api.perDay)
    }

    /** Pure rule (unit-tested): may a call happen now? */
    internal fun allows(stamps: List<Long>, usedToday: Int, now: Long, perMin: Int, perDay: Int): Boolean =
        usedToday < perDay && stamps.count { now - it < 60_000L } < perMin

    /** Ask before spending: @return true and counts the call, or false when the budget is spent. */
    fun take(api: Api, now: Long = System.currentTimeMillis()): Boolean = synchronized(this) {
        val t = today()
        if (t != dayKey) { dayKey = t; day.clear() }
        val q = minute.getOrPut(api) { ArrayDeque() }
        while (q.isNotEmpty() && now - q.peekFirst()!! >= 60_000L) q.pollFirst()
        val (perMin, perDay) = limits(api)
        if (!allows(q.toList(), day[api] ?: 0, now, perMin, perDay)) return@synchronized false
        q.addLast(now)
        val used = (day[api] ?: 0) + 1
        day[api] = used
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString("day", dayKey)?.putInt(api.wire, used)?.apply()
        true
    }

    /** What's left today (Owner Console / Engines panel). */
    fun leftToday(api: Api): Int = synchronized(this) { (limits(api).second - (if (dayKey == today()) day[api] ?: 0 else 0)).coerceAtLeast(0) }

    /**
     * OkHttp interceptor. [strict] = refuse hosts outside [ALLOWED] (for clients that carry API keys).
     * Metered hosts are always counted against their budget.
     */
    fun interceptor(strict: Boolean): Interceptor = Interceptor { chain ->
        val req = chain.request()
        val host = req.url.host
        when {
            strict && !allowed(host) -> local(chain, 403, "Blocked by Absolution net allowlist: $host")
            apiFor(host)?.let { !take(it) } == true -> local(chain, 429, "Absolution budget for ${apiFor(host)?.wire} is spent; try later")
            else -> chain.proceed(req)
        }
    }

    private fun local(chain: Interceptor.Chain, code: Int, msg: String): Response =
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message(msg)
            .header("retry-after", "60")
            .body(msg.toResponseBody("text/plain".toMediaType())).build()
}
