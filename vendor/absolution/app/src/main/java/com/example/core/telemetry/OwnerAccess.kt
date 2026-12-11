package com.example.core.telemetry

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owner-only access to the monitoring backend. The passphrase is checked server-side (bcrypt,
 * 10 wrong tries → 15 min lockout); after a successful unlock it is remembered in this phone's
 * private storage so the Owner Console opens instantly next time. Nobody else can read any
 * monitoring data: the tables have RLS with no read policies.
 */
object OwnerAccess {
    /** Live web dashboard (same data, bigger screen). */
    const val DASHBOARD_URL = "https://absolution-owner.vercel.app"

    private const val PREFS = "absolution_owner"
    private const val KEY = "k"
    private const val VAULT_KEY = "owner_secret"
    private const val TOKEN_PREFIX = "ost_"

    @Volatile private var appCtx: Context? = null
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        appCtx = ctx
        // v-2:2: the owner secret is encrypted in the Vault (moved out of plain prefs once).
        _unlocked.value = !com.example.engine.settings.Vault.migratePlain(ctx, PREFS, KEY, VAULT_KEY).isNullOrBlank()
    }


    fun lock() {
        val ctx = appCtx
        val tok = ctx?.let { com.example.engine.settings.Vault.get(it, VAULT_KEY) }
        ctx?.let { com.example.engine.settings.Vault.remove(it, VAULT_KEY) }
        _unlocked.value = false
        // v-2:2: "Lock console" also revokes the session token on the server.
        if (tok != null && tok.startsWith(TOKEN_PREFIX)) {
            Thread { runCatching { SupabaseRpc.rpc("admin_logout", JSONObject().put("p_key", tok)) } }.start()
        }
    }

    /** Owner phones from before v-2:2 kept the passphrase: swap it for a session token once. */
    private fun upgradeLegacySecret(): String? {
        val ctx = appCtx ?: return null
        val stored = com.example.engine.settings.Vault.get(ctx, VAULT_KEY) ?: return null
        if (stored.startsWith(TOKEN_PREFIX)) return stored
        val raw = SupabaseRpc.rpc("admin_login", JSONObject().put("p_key", stored)) ?: return stored
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return stored
        val tok = o.optString("token")
        return if (o.optBoolean("ok") && tok.startsWith(TOKEN_PREFIX)) {
            com.example.engine.settings.Vault.put(ctx, VAULT_KEY, tok); tok
        } else { lock(); null }
    }

    /** @return null on success, otherwise a human-readable error. */
    suspend fun login(passphrase: String): String? = withContext(Dispatchers.IO) {
        val p = passphrase.trim()
        if (p.isEmpty()) return@withContext "Enter the owner passphrase."
        val raw = SupabaseRpc.rpc("admin_login", JSONObject().put("p_key", p))
            ?: return@withContext "Can't reach the monitoring server. Check your connection."
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext "Unexpected server reply."
        if (o.optBoolean("ok")) {
            // v-2:2: keep ONLY the 12 h session token (encrypted, excluded from backup), never the passphrase.
            val tok = o.optString("token")
            if (!tok.startsWith(TOKEN_PREFIX)) return@withContext "Server is out of date (no session token)."
            appCtx?.let { com.example.engine.settings.Vault.put(it, VAULT_KEY, tok) }
            _unlocked.value = true
            null
        } else o.optString("error").ifBlank { "Wrong passphrase." }
    }

    private suspend fun call(fn: String, extra: JSONObject.() -> Unit = {}): Result<JSONObject> = withContext(Dispatchers.IO) {
        val k = upgradeLegacySecret() ?: return@withContext Result.failure(IllegalStateException("Console locked."))
        val body = JSONObject().put("p_key", k).apply(extra)
        val raw = SupabaseRpc.rpc(fn, body)
            ?: return@withContext Result.failure(IllegalStateException("Can't reach the monitoring server."))
        val o = runCatching { JSONObject(raw) }.getOrElse {
            return@withContext Result.failure(IllegalStateException("Unexpected server reply."))
        }
        val err = o.optString("error")
        if (o.has("error") && !o.isNull("error") && err.isNotBlank()) {
            if (err.startsWith("Wrong passphrase")) lock()
            Result.failure(IllegalStateException(err))
        } else Result.success(o)
    }

    suspend fun overview(): Result<Overview> = call("admin_overview").map { parseOverview(it) }

    /** Absolution Director: make [pack] the design every user gets. @return null on success. */
    suspend fun publishStudioPack(pack: String, note: String): String? =
        call("admin_studio_publish") { put("p_pack", pack); put("p_note", note.take(120)) }.exceptionOrNull()?.message

    /** Absolution Director: everyone goes back to the built-in design. @return null on success. */
    suspend fun unpublishStudioPack(): String? = call("admin_studio_unpublish").exceptionOrNull()?.message

    suspend fun userEvents(uid: String): Result<List<UserEvent>> =
        call("admin_user_events") { put("p_uid", uid) }.map { o ->
            val arr = o.optJSONArray("events") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let {
                    UserEvent(it.optString("event"), it.optJSONObject("props")?.toString().orEmpty(), parseTs(it.optString("at")))
                }
            }
        }

    suspend fun announce(title: String, body: String, hours: Int): Result<Unit> =
        call("admin_announce") { put("p_title", title); put("p_body", body); put("p_hours", hours) }.map { }

    suspend fun endAnnouncement(id: Long): Result<Unit> = call("admin_end_announcement") { put("p_id", id) }.map { }

    suspend fun clearCrashes(): Result<Unit> = call("admin_clear_crashes").map { }

    // ------------------------------------------------------------------ v-2:2 Control + Reports
    /** Remote switch: [value] = null removes it (phones fall back to built-in defaults). */
    suspend fun setSwitch(k: String, value: Any?): Result<Unit> =
        call("admin_config_set") { put("p_k", k); put("p_v", value ?: JSONObject.NULL) }.map { }

    suspend fun endAllSessions(): Result<Unit> = call("admin_logout_all").map { lock() }

    data class AdminReport(val id: Long, val kind: String, val uid: String, val target: String, val body: String, val version: String, val device: String, val open: Boolean, val at: Long)

    suspend fun reports(): Result<List<AdminReport>> = call("admin_reports").map { o ->
        val a = o.optJSONArray("items") ?: JSONArray()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            fun s(k: String) = if (it.isNull(k)) "" else it.optString(k)
            AdminReport(it.optLong("id"), s("kind"), s("uid"), s("target"), s("body"), s("version"), s("device"), s("status") != "done", parseTs(s("created_at")))
        }
    }

    suspend fun reportDone(id: Long): Result<Unit> = call("admin_report_done") { put("p_id", id) }.map { }

    // ------------------------------------------------------------------ v-2:4 @handles
    data class AdminHandle(val handle: String, val chat: String, val claimed: Long, val seen: Long)

    /** Newest claimed @handles (100 max), optionally filtered; second = total handles. */
    suspend fun handles(query: String = ""): Result<Pair<List<AdminHandle>, Int>> = call("admin_handles") { put("p_query", query) }.map { o ->
        val a = o.optJSONArray("handles") ?: JSONArray()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
            fun s(k: String) = if (it.isNull(k)) "" else it.optString(k)
            AdminHandle(s("handle"), s("chat"), parseTs(s("claimed")), parseTs(s("seen")))
        } to o.optInt("total")
    }

    /** Frees a handle (squatting / impersonation). The owner's phone asks them to pick again. */
    suspend fun releaseHandle(handle: String): Result<Boolean> = call("admin_handle_release") { put("p_handle", handle) }.map { it.optBoolean("ok") }

    // ------------------------------------------------------------------------------- models

    data class DayStat(val day: String, val active: Int, val new: Int)
    data class EventCount(val event: String, val count: Int)
    data class AdminUser(
        val uid: String, val name: String, val email: String, val avatar: String?, val device: String,
        val android: String, val version: String, val guest: Boolean, val firstSeen: Long, val lastSeen: Long,
        val sessions: Int, val lastScreen: String, val nvidiaToday: Int, val ultraToday: Int, val online: Boolean
    )
    data class AdminCrash(
        val id: Long, val uid: String, val name: String, val version: String, val device: String, val android: String,
        val thread: String, val message: String, val stack: String, val fatal: Boolean, val at: Long
    )
    data class AdminAnnouncement(val id: Long, val title: String, val body: String, val active: Boolean, val createdAt: Long, val expiresAt: Long)
    data class UserEvent(val event: String, val props: String, val at: Long)
    data class Overview(
        val generatedAt: Long, val totalUsers: Int, val signedInUsers: Int, val onlineNow: Int, val activeToday: Int,
        val newToday: Int, val crashes24h: Int, val nvidiaToday: Int, val ultraToday: Int,
        val daily: List<DayStat>, val topEvents: List<EventCount>, val users: List<AdminUser>,
        val crashes: List<AdminCrash>, val announcements: List<AdminAnnouncement>
    )

    internal fun parseOverview(o: JSONObject): Overview {
        fun arr(name: String): JSONArray = o.optJSONArray(name) ?: JSONArray()
        fun JSONObject.s(k: String) = if (isNull(k)) "" else optString(k)
        val daily = arr("daily").let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { DayStat(it.s("day"), it.optInt("active"), it.optInt("new")) } }
        val top = arr("top_events").let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { EventCount(it.s("event"), it.optInt("n")) } }
        val users = arr("users").let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
                AdminUser(
                    uid = it.s("uid"), name = it.s("display_name"), email = it.s("email"),
                    avatar = it.s("avatar_url").ifBlank { null }, device = it.s("device"), android = it.s("android"),
                    version = it.s("app_version"), guest = it.optBoolean("guest"), firstSeen = parseTs(it.s("first_seen")),
                    lastSeen = parseTs(it.s("last_seen")), sessions = it.optInt("sessions"), lastScreen = it.s("last_screen"),
                    nvidiaToday = it.optInt("nvidia_today"), ultraToday = it.optInt("ultra_today"), online = it.optBoolean("online")
                )
            }
        }
        val crashes = arr("crashes").let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
                AdminCrash(
                    id = it.optLong("id"), uid = it.s("uid"), name = it.s("display_name"), version = it.s("app_version"),
                    device = it.s("device"), android = it.s("android"), thread = it.s("thread"), message = it.s("message"),
                    stack = it.s("stack"), fatal = it.optBoolean("fatal", true), at = parseTs(it.s("at"))
                )
            }
        }
        val ann = arr("announcements").let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
                AdminAnnouncement(it.optLong("id"), it.s("title"), it.s("body"), it.optBoolean("active"), parseTs(it.s("created_at")), parseTs(it.s("expires_at")))
            }
        }
        return Overview(
            generatedAt = parseTs(o.s("generated_at")), totalUsers = o.optInt("total_users"),
            signedInUsers = o.optInt("signed_in_users"), onlineNow = o.optInt("online_now"),
            activeToday = o.optInt("active_today"), newToday = o.optInt("new_today"),
            crashes24h = o.optInt("crashes_24h"), nvidiaToday = o.optInt("nvidia_today"),
            ultraToday = o.optInt("ultra_today"), daily = daily, topEvents = top, users = users,
            crashes = crashes, announcements = ann
        )
    }

    /** Parses Postgres/ISO timestamps like `2026-11-29T10:04:05.123456+00:00` → epoch ms (0 if blank/bad). */
    internal fun parseTs(raw: String?): Long {
        val s = raw?.trim().orEmpty()
        if (s.length < 19) return 0L
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            val base = fmt.parse(s.substring(0, 19).replace(' ', 'T'))?.time ?: return 0L
            var rest = s.substring(19)
            var millis = 0L
            if (rest.startsWith(".")) {
                val digits = rest.drop(1).takeWhile { it.isDigit() }
                millis = (digits + "000").take(3).toLong()
                rest = rest.drop(1 + digits.length)
            }
            val offsetMs = when {
                rest.isEmpty() || rest == "Z" -> 0L
                rest[0] == '+' || rest[0] == '-' -> {
                    val sign = if (rest[0] == '-') -1 else 1
                    val parts = rest.drop(1).replace(":", "")
                    val h = parts.take(2).toLongOrNull() ?: 0L
                    val m = parts.drop(2).take(2).toLongOrNull() ?: 0L
                    sign * (h * 3_600_000L + m * 60_000L)
                }
                else -> 0L
            }
            base + millis - offsetMs
        }.getOrDefault(0L)
    }

    fun relative(ms: Long, now: Long = System.currentTimeMillis()): String {
        if (ms <= 0L) return "—"
        val d = (now - ms).coerceAtLeast(0L) / 1000
        return when {
            d < 60 -> "just now"
            d < 3600 -> "${d / 60} min ago"
            d < 86_400 -> "${d / 3600} h ago"
            d < 30 * 86_400 -> "${d / 86_400} d ago"
            else -> "${d / (30 * 86_400)} mo ago"
        }
    }
}
