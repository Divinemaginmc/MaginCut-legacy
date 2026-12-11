package com.example.engine.identity

import android.content.Context
import com.example.core.telemetry.SupabaseRpc
import java.security.SecureRandom
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * ⚑ LANDMARK Identity engine · Unique @handles (v-2:4, IDENTITY_ENGINE §3).
 *
 * Owner rule: everyone picks their own @handle; nothing is auto-made, and people still on the old
 * default `Shadow_01` must pick one on their next launch.
 *
 * - Server: `app_handles` + `handle_check` / `handle_claim` / `handle_release_mine` (Supabase,
 *   migration `20261203_v2_4_handles.sql`). A claim is atomic per name, so two people can never
 *   end up with the same handle. Display names can still repeat.
 * - Ownership = a random per-install secret ([key]); the server only keeps its SHA-256. Knowing
 *   someone's chat id or account id is not enough to take or free their name. The key rides along
 *   in the JSON identity backup, so a restore keeps the name. Handles unused for 180 days free up,
 *   and the Owner Console can release one (squatting / impersonation).
 * - The rules in [problem] mirror the SQL `handle_ok`, so the picker can explain instantly.
 */
object Handles {
    const val DEFAULT = "Shadow_01"
    const val MIN = 3
    const val MAX = 20

    private const val PREFS = "abs_identity_handle"
    private const val K_KEY = "key"
    private const val K_CLAIMED = "claimed"
    private const val K_SEEN_DAY = "seen_day"

    private val SHAPE = Regex("^[a-z0-9][a-z0-9_.]{1,18}[a-z0-9]$")
    private val OFFICIAL = Regex("(magin|admin|absolution|official|moderator|support|owner|staff)")
    private val RESERVED = setOf("shadow_01", "shadow01", "root", "system", "help", "null", "undefined", "me", "you", "everyone", "here")

    /** What the user typed → the handle we'd claim (no @, no spaces, lowercase for comparisons kept separately). */
    fun clean(raw: String): String =
        raw.trim().removePrefix("@").replace(Regex("\\s+"), "_").filter { it.isLetterOrDigit() || it == '_' || it == '.' }.take(MAX)

    /** Null when [handle] is allowed; otherwise a short reason to show under the field. */
    fun problem(handle: String): String? {
        val h = handle.lowercase(Locale.ROOT)
        return when {
            h.length < MIN -> "At least $MIN characters"
            h.length > MAX -> "At most $MAX characters"
            h.any { !(it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.') } -> "Letters, numbers, _ and . only"
            !h.first().isLetterOrDigit() || !h.last().isLetterOrDigit() -> "Start and end with a letter or number"
            ".." in h -> "No double dots"
            h in RESERVED -> "That one's reserved — pick your own"
            OFFICIAL.containsMatchIn(h) -> "Can't look official (magin, admin, absolution…)"
            !SHAPE.matches(h) -> "Letters, numbers, _ and . only"
            else -> null
        }
    }

    /** True when [current] can't be kept: blank, the old default `Shadow_01`, or against the rules. */
    fun needsPick(current: String): Boolean {
        val c = current.trim().removePrefix("@")
        return c.isBlank() || c.equals(DEFAULT, ignoreCase = true) || problem(c) != null
    }

    /**
     * Launch check for a handle that passes [needsPick]: claims it silently the first time (existing
     * users keep their name if nobody else has it) and refreshes it at most once a day afterwards.
     * Returns [Check.Taken] when someone else owns it, so the caller shows the picker.
     */
    suspend fun ensure(context: Context, current: String, chatId: String?): Check {
        val h = clean(current)
        val p = prefs(context)
        val today = System.currentTimeMillis() / 86_400_000L
        if (claimed(context) == h.lowercase(Locale.ROOT) && p.getLong(K_SEEN_DAY, -1L) == today) return Check.Yours
        val out = claim(context, h, chatId)
        if (out is Check.Yours) p.edit().putLong(K_SEEN_DAY, today).apply()
        return out
    }

    /** The handle this install has confirmed with the server (lowercase), or null. */
    fun claimed(context: Context): String? = prefs(context).getString(K_CLAIMED, null)?.takeIf { it.isNotBlank() }

    /** The per-install ownership secret (created once). */
    fun key(context: Context): String {
        val p = prefs(context)
        p.getString(K_KEY, null)?.takeIf { it.length >= 32 }?.let { return it }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val k = "hk1_" + bytes.joinToString("") { "%02x".format(it) }
        p.edit().putString(K_KEY, k).apply()
        return k
    }

    /** Restore from the JSON identity backup (only replaces a key when the backup has a valid one). */
    fun restoreKey(context: Context, backupKey: String?) {
        val k = backupKey?.trim().orEmpty()
        if (k.length >= 32) prefs(context).edit().putString(K_KEY, k).remove(K_CLAIMED).apply()
    }

    sealed class Check {
        data object Free : Check()
        data object Yours : Check()
        data class Taken(val suggest: String?) : Check()
        data class Invalid(val reason: String) : Check()
        data object Busy : Check()
        /** Server unreachable / not configured. */
        data object Offline : Check()
    }

    suspend fun check(context: Context, raw: String): Check = withContext(Dispatchers.IO) {
        val h = clean(raw)
        problem(h)?.let { return@withContext Check.Invalid(it) }
        val res = SupabaseRpc.rpc("handle_check", JSONObject().put("p_handle", h).put("p_key", key(context)))
            ?: return@withContext Check.Offline
        parse(res)
    }

    /** Claims [raw] for this install; on success remembers it and returns [Check.Yours]. */
    suspend fun claim(context: Context, raw: String, chatId: String?): Check = withContext(Dispatchers.IO) {
        val h = clean(raw)
        problem(h)?.let { return@withContext Check.Invalid(it) }
        val res = SupabaseRpc.rpc(
            "handle_claim",
            JSONObject().put("p_handle", h).put("p_key", key(context)).put("p_chat", chatId.orEmpty())
        ) ?: return@withContext Check.Offline
        val out = parse(res)
        if (out is Check.Yours) prefs(context).edit().putString(K_CLAIMED, h.lowercase(Locale.ROOT)).apply()
        out
    }

    /** Account deletion: free my handle on the server (best effort). */
    fun releaseMine(context: Context) {
        runCatching { SupabaseRpc.rpc("handle_release_mine", JSONObject().put("p_key", key(context))) }
        prefs(context).edit().remove(K_CLAIMED).apply()
    }

    internal fun parse(raw: String): Check {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return Check.Offline
        return when (o.optString("status")) {
            "free" -> Check.Free
            "yours", "ok" -> Check.Yours
            "taken" -> Check.Taken(o.optString("suggest").takeIf { it.isNotBlank() && it != "null" })
            "invalid" -> Check.Invalid("That handle isn't allowed")
            "busy" -> Check.Busy
            else -> Check.Offline
        }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
