package com.example.engine.ops

import android.content.Context
import com.example.core.telemetry.SupabaseRpc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * ⚑ LANDMARK Ops engine · Remote switches (v-2:2). Reads the Supabase `app_config` table at start-up
 * and every 10 minutes while the app runs. Safe defaults: last saved copy → built-in default; a
 * missing or broken config never breaks the app.
 *
 * Known switches (Owner Console → Control):
 *  - `gif.klipy`, `gif.giphy`, `gif.imgflip`  (bool, default true): meme providers
 *  - `ai.groq`                                (bool, default true): all Groq use
 *  - `feature.lounge`                         (bool, default true)
 *  - `lounge.slow_ms`                         (int, default 4000): min gap between Lounge posts
 *  - `lounge.timeouts`                        ({uid: untilEpochMs}): owner time-outs / bans
 *  - `film.url`                               (string): base URL of the film parts
 *  - `upload.limit_mb`                        (int, default 500)
 *  - `app.min_version`                        (int): versionCode below which "Update" is shown
 */
object RemoteConfig {
    private const val PREFS = "absolution_remote_config"
    private const val KEY = "json"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var started = false

    private val _values = MutableStateFlow(JSONObject())
    val values: StateFlow<JSONObject> = _values.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.let { _values.value = JSONObject(it) } }
        if (started) return
        started = true
        scope.launch {
            while (isActive) {
                refresh(ctx)
                delay(10 * 60_000L)
            }
        }
    }

    fun refresh(context: Context) {
        val raw = SupabaseRpc.rpc("app_config_get", JSONObject()) ?: return
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return
        apply(o)
        runCatching { context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, o.toString()).apply() }
    }

    /** Same as [refresh], safe to call from the UI thread / a Compose scope. */
    suspend fun refreshNow(context: Context) = kotlinx.coroutines.withContext(Dispatchers.IO) { refresh(context) }

    /** Visible for tests. */
    internal fun apply(o: JSONObject) { _values.value = o }

    fun bool(k: String, default: Boolean): Boolean = _values.value.let { if (it.has(k) && !it.isNull(k)) it.optBoolean(k, default) else default }
    fun int(k: String, default: Int): Int = _values.value.let { if (it.has(k) && !it.isNull(k)) it.optInt(k, default) else default }
    fun long(k: String, default: Long): Long = _values.value.let { if (it.has(k) && !it.isNull(k)) it.optLong(k, default) else default }
    fun string(k: String, default: String): String = _values.value.let { if (it.has(k) && !it.isNull(k)) it.optString(k, default) else default }
    fun obj(k: String): JSONObject? = _values.value.optJSONObject(k)

    /** Owner time-out / ban for [uid]: epoch ms until which this user can't talk in the Lounge (0 = none). */
    fun timedOutUntil(uid: String, now: Long = System.currentTimeMillis()): Long {
        if (uid.isBlank()) return 0
        val until = obj("lounge.timeouts")?.optLong(uid, 0L) ?: 0L
        return if (until > now) until else 0L
    }
}
