package com.example.core.telemetry

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owner monitoring: usage analytics, presence ("who's online now") and crash reports.
 *
 * Two independent pipelines so one failing never blinds the owner:
 *  1. Firebase Analytics + Crashlytics (DAU, countries, devices, versions, symbolised crashes) —
 *     only when Firebase is configured in the build.
 *  2. Our own Supabase backend (users list, online now, last seen, AI/NVIDIA usage, crashes) that
 *     powers the Vercel owner dashboard and the hidden in-app Owner Console.
 *
 * Everything here is best-effort and fully guarded: it never throws, never blocks the UI thread
 * and batches network calls (one heartbeat per minute while the app is open, events in batches).
 * Users can switch it off in Settings → Privacy & diagnostics.
 */
object Telemetry {
    private const val TAG = "Telemetry"
    private const val PREFS = "absolution_telemetry"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_INSTALL = "install_id"
    private const val KEY_PENDING_CRASHES = "pending_crashes"
    private const val KEY_QUEUE = "queue"
    private const val KEY_LAST_BG = "last_background_at"
    private const val KEY_LAST_SCREEN = "last_screen"
    private const val KEY_LAST_EXIT = "last_exit_reported_at"
    private const val HEARTBEAT_MS = 60_000L
    private const val ANNOUNCE_EVERY_TICKS = 5
    private const val NEW_SESSION_GAP_MS = 30 * 60_000L
    private const val FLUSH_AT = 25
    private const val MAX_QUEUE = 200
    private const val MAX_PENDING_CRASHES = 3
    private const val MAX_NON_FATALS_PER_SESSION = 5

    @Volatile private var app: Context? = null
    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = ArrayDeque<JSONObject>()
    private val sendLock = Mutex()
    private var heartbeatJob: Job? = null
    @Volatile private var pendingNewSession = true
    @Volatile private var nonFatals = 0
    @Volatile private var firebaseReady = false
    @Volatile var currentScreen: String? = null
        private set

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val analytics: FirebaseAnalytics? by lazy {
        val ctx = app ?: return@lazy null
        if (!firebaseReady) return@lazy null
        runCatching { FirebaseAnalytics.getInstance(ctx) }.getOrNull()
    }

    private val crashlytics: FirebaseCrashlytics? by lazy {
        if (!firebaseReady) return@lazy null
        runCatching { FirebaseCrashlytics.getInstance() }.getOrNull()
    }

    // ------------------------------------------------------------------------------------ setup

    fun init(context: Context) {
        if (app != null) return
        val ctx = context.applicationContext
        app = ctx
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _enabled.value = p.getBoolean(KEY_ENABLED, true)
        firebaseReady = runCatching { FirebaseApp.getApps(ctx).isNotEmpty() }.getOrDefault(false)
        installCrashHandler()
        applyCollectionFlags()
        restoreQueue()
        runCatching {
            if (firebaseReady) {
                FirebaseAuth.getInstance().addAuthStateListener { auth ->
                    val u = auth.currentUser
                    identify()
                    if (u != null) event("sign_in_state", mapOf("signed_in" to true))
                    scope.launch { heartbeat(newSession = false) }
                }
            }
        }
        identify()
        event("app_open", mapOf("version" to versionLabel()))
        scope.launch {
            uploadPendingCrashes()
            runCatching { reportNativeExits(ctx) }
        }
    }

    fun setEnabled(on: Boolean) {
        _enabled.value = on
        prefs?.edit()?.putBoolean(KEY_ENABLED, on)?.apply()
        applyCollectionFlags()
        if (!on) synchronized(queue) { queue.clear(); persistQueueLocked() }
    }

    private fun applyCollectionFlags() {
        val on = _enabled.value
        runCatching { analytics?.setAnalyticsCollectionEnabled(on) }
        runCatching { crashlytics?.setCrashlyticsCollectionEnabled(on) }
    }

    // ------------------------------------------------------------------------------ identity

    data class Identity(
        val uid: String,
        val name: String?,
        val email: String?,
        val avatar: String?,
        val guest: Boolean
    )

    fun identity(): Identity {
        val user = if (firebaseReady) runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() else null
        return if (user != null) {
            Identity(user.uid, user.displayName, user.email, user.photoUrl?.toString(), guest = false)
        } else {
            Identity("anon-${installId()}", null, null, null, guest = true)
        }
    }

    private fun identify() {
        val id = identity()
        runCatching { analytics?.setUserId(id.uid) }
        runCatching { analytics?.setUserProperty("signed_in", (!id.guest).toString()) }
        runCatching {
            crashlytics?.setUserId(id.uid)
            crashlytics?.setCustomKey("guest", id.guest)
            crashlytics?.setCustomKey("version", versionLabel())
        }
    }

    private fun installId(): String {
        val p = prefs ?: return "unknown"
        p.getString(KEY_INSTALL, null)?.let { return it }
        val id = UUID.randomUUID().toString().replace("-", "").take(20)
        p.edit().putString(KEY_INSTALL, id).apply()
        return id
    }

    fun versionLabel(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    private fun deviceLabel(): String =
        "${Build.MANUFACTURER.replaceFirstChar { it.titlecase(Locale.US) }} ${Build.MODEL}".trim().take(80)

    // ----------------------------------------------------------------------------- lifecycle

    /** Activity became visible: start the presence heartbeat (once per minute). */
    fun onForeground() {
        if (app == null) return
        val lastBg = prefs?.getLong(KEY_LAST_BG, 0L) ?: 0L
        if (lastBg == 0L || System.currentTimeMillis() - lastBg > NEW_SESSION_GAP_MS) pendingNewSession = true
        if (pendingNewSession) event("session_start")
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            var tick = 0
            while (isActive) {
                val newSession = pendingNewSession
                pendingNewSession = false
                heartbeat(newSession)
                flush()
                if (tick % ANNOUNCE_EVERY_TICKS == 0) Announcements.refresh()
                tick++
                delay(HEARTBEAT_MS)
            }
        }
    }

    /** Activity left the screen: last heartbeat (marks last-seen) and flush queued events. */
    fun onBackground() {
        if (app == null) return
        heartbeatJob?.cancel()
        heartbeatJob = null
        prefs?.edit()?.putLong(KEY_LAST_BG, System.currentTimeMillis())?.apply()
        synchronized(queue) { persistQueueLocked() }
        scope.launch {
            heartbeat(newSession = false)
            flush()
        }
    }

    // -------------------------------------------------------------------------------- events

    fun screen(name: String) {
        if (currentScreen == name) return
        currentScreen = name
        // Remembered across a process death so a native crash report can say where it happened.
        runCatching { prefs?.edit()?.putString(KEY_LAST_SCREEN, name)?.apply() }
        runCatching {
            if (_enabled.value) analytics?.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, name.take(100))
            })
        }
        runCatching { crashlytics?.setCustomKey("screen", name) }
        enqueue("screen", mapOf("screen" to name))
    }

    /** Log an event to Firebase Analytics and the owner backend. Never throws. */
    fun event(name: String, props: Map<String, Any?> = emptyMap()) {
        if (!_enabled.value || app == null) return
        val clean = sanitizeEventName(name)
        runCatching {
            analytics?.logEvent(clean, Bundle().apply {
                props.entries.take(20).forEach { (k, v) ->
                    val key = sanitizeEventName(k)
                    when (v) {
                        null -> Unit
                        is Int -> putLong(key, v.toLong())
                        is Long -> putLong(key, v)
                        is Double -> putDouble(key, v)
                        is Float -> putDouble(key, v.toDouble())
                        is Boolean -> putString(key, v.toString())
                        else -> putString(key, v.toString().take(100))
                    }
                }
            })
        }
        enqueue(clean, props)
    }

    private fun enqueue(name: String, props: Map<String, Any?>) {
        if (!_enabled.value) return
        val e = buildEvent(name, props, System.currentTimeMillis())
        val size = synchronized(queue) {
            queue.addLast(e)
            while (queue.size > MAX_QUEUE) queue.removeFirst()
            queue.size
        }
        if (size >= FLUSH_AT) scope.launch { flush() }
    }

    /** Record a caught exception (rate limited) — shows in Crashlytics and the dashboard. */
    fun nonFatal(t: Throwable, where: String) {
        if (!_enabled.value || app == null) return
        if (nonFatals >= MAX_NON_FATALS_PER_SESSION) return
        nonFatals++
        runCatching { crashlytics?.log(where); crashlytics?.recordException(t) }
        val crash = crashJson(Thread.currentThread().name, t, fatal = false, where = where)
        scope.launch { sendCrash(crash) }
    }

    // --------------------------------------------------------------------------- networking

    private suspend fun heartbeat(newSession: Boolean) {
        if (!_enabled.value || !SupabaseRpc.configured()) return
        val id = identity()
        val nv = runCatching { com.example.ai.magin.NvidiaBudget.usage.value }.getOrNull()
        val body = JSONObject()
            .put("p_uid", id.uid)
            .put("p_name", id.name ?: JSONObject.NULL)
            .put("p_email", id.email ?: JSONObject.NULL)
            .put("p_avatar", id.avatar ?: JSONObject.NULL)
            .put("p_device", deviceLabel())
            .put("p_android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            .put("p_version", versionLabel())
            .put("p_locale", Locale.getDefault().toLanguageTag())
            .put("p_screen", currentScreen ?: JSONObject.NULL)
            .put("p_nvidia", nv?.total ?: 0)
            .put("p_ultra", nv?.ultra ?: 0)
            .put("p_guest", id.guest)
            .put("p_new_session", newSession)
        sendLock.withLock { SupabaseRpc.rpc("track_heartbeat", body) }
    }

    suspend fun flush() {
        if (!_enabled.value || !SupabaseRpc.configured()) return
        val batch = synchronized(queue) {
            val out = ArrayList<JSONObject>(minOf(queue.size, 60))
            while (queue.isNotEmpty() && out.size < 60) out.add(queue.removeFirst())
            out
        }
        if (batch.isEmpty()) return
        val body = JSONObject().put("p_uid", identity().uid).put("p_events", JSONArray(batch))
        val ok = sendLock.withLock { SupabaseRpc.rpc("track_events", body) } != null
        if (!ok) synchronized(queue) {
            // Put them back (oldest first) so a flaky network doesn't lose the batch.
            batch.asReversed().forEach { queue.addFirst(it) }
            while (queue.size > MAX_QUEUE) queue.removeLast()
            persistQueueLocked()
        } else synchronized(queue) { persistQueueLocked() }
    }

    private fun persistQueueLocked() {
        runCatching { prefs?.edit()?.putString(KEY_QUEUE, JSONArray(queue.toList()).toString())?.apply() }
    }

    private fun restoreQueue() {
        val raw = prefs?.getString(KEY_QUEUE, null) ?: return
        runCatching {
            val arr = JSONArray(raw)
            synchronized(queue) {
                for (i in 0 until minOf(arr.length(), MAX_QUEUE)) arr.optJSONObject(i)?.let { queue.addLast(it) }
            }
        }
    }

    // ------------------------------------------------------------------------------- crashes

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                if (_enabled.value) {
                    val p = prefs
                    if (p != null) {
                        val arr = runCatching { JSONArray(p.getString(KEY_PENDING_CRASHES, "[]")) }.getOrDefault(JSONArray())
                        val keep = JSONArray()
                        val start = maxOf(0, arr.length() - (MAX_PENDING_CRASHES - 1))
                        for (i in start until arr.length()) keep.put(arr.get(i))
                        keep.put(crashJson(thread.name, error, fatal = true, where = currentScreen))
                        synchronized(queue) { queue.addLast(buildEvent("crash", mapOf("screen" to currentScreen), System.currentTimeMillis())) }
                        // commit(): the process is about to die, apply() could be lost.
                        p.edit()
                            .putString(KEY_PENDING_CRASHES, keep.toString())
                            .putString(KEY_QUEUE, synchronized(queue) { JSONArray(queue.toList()).toString() })
                            .commit()
                    }
                }
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    private suspend fun uploadPendingCrashes() {
        val p = prefs ?: return
        val raw = p.getString(KEY_PENDING_CRASHES, null) ?: return
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: run { p.edit().remove(KEY_PENDING_CRASHES).apply(); return }
        val failed = JSONArray()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            if (!sendCrash(c)) failed.put(c)
        }
        if (failed.length() == 0) p.edit().remove(KEY_PENDING_CRASHES).apply()
        else p.edit().putString(KEY_PENDING_CRASHES, failed.toString()).apply()
    }

    /**
     * Native crashes (WebView / RenderThread / GPU driver) and ANRs never reach the Kotlin crash handler, so
     * on start ask Android (API 30+) why the previous process ended and report those through report_crash.
     */
    private suspend fun reportNativeExits(ctx: Context) {
        if (Build.VERSION.SDK_INT < 30 || !_enabled.value) return
        val p = prefs ?: return
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
        val since = p.getLong(KEY_LAST_EXIT, 0L)
        val exits = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5)
            .filter { it.timestamp > since }
            .filter { it.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE || it.reason == android.app.ApplicationExitInfo.REASON_ANR }
        val newest = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull()?.timestamp ?: since
        if (since == 0L) { p.edit().putLong(KEY_LAST_EXIT, newest).apply(); return } // first run: don't report history
        val lastScreen = p.getString(KEY_LAST_SCREEN, null)
        var allSent = true
        for (e in exits.sortedBy { it.timestamp }) {
            val anr = e.reason == android.app.ApplicationExitInfo.REASON_ANR
            val trace = if (anr) runCatching { e.traceInputStream?.bufferedReader()?.use { r -> CharArray(6000).let { b -> String(b, 0, maxOf(0, r.read(b))) } } }.getOrNull() else null
            val c = JSONObject()
                .put("uid", identity().uid).put("version", versionLabel()).put("device", deviceLabel())
                .put("android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                .put("thread", if (anr) "anr" else "native")
                .put("message", (if (anr) "ANR" else "Native crash") + " · ${e.description ?: "no description"} · screen=${lastScreen ?: "?"} · pss=${e.pss / 1024}MB")
                .put("stack", trace ?: "exit status ${e.status}, importance ${e.importance}")
                .put("fatal", true).put("at", e.timestamp)
            if (!sendCrash(c)) allSent = false
        }
        if (allSent) p.edit().putLong(KEY_LAST_EXIT, maxOf(newest, since)).apply()
    }

    private suspend fun sendCrash(c: JSONObject): Boolean {
        if (!_enabled.value) return true
        if (!SupabaseRpc.configured()) return false
        val body = JSONObject()
            .put("p_uid", c.optString("uid", identity().uid))
            .put("p_version", c.optString("version"))
            .put("p_device", c.optString("device"))
            .put("p_android", c.optString("android"))
            .put("p_thread", c.optString("thread"))
            .put("p_message", c.optString("message"))
            .put("p_stack", c.optString("stack"))
            .put("p_fatal", c.optBoolean("fatal", true))
            .put("p_at", c.optLong("at", System.currentTimeMillis()))
        return sendLock.withLock { SupabaseRpc.rpc("report_crash", body) } != null
    }

    private fun crashJson(thread: String, error: Throwable, fatal: Boolean, where: String?): JSONObject =
        JSONObject()
            .put("uid", identity().uid)
            .put("version", versionLabel())
            .put("device", deviceLabel())
            .put("android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            .put("thread", thread.take(80))
            .put("message", describe(error, where))
            .put("stack", stackOf(error))
            .put("fatal", fatal)
            .put("at", System.currentTimeMillis())

    // --------------------------------------------------------------------------- pure helpers

    internal fun sanitizeEventName(raw: String): String {
        val cleaned = raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9_]"), "_").trim('_')
        if (cleaned.isEmpty()) return "event"
        val start = if (cleaned.firstOrNull()?.isLetter() == true) cleaned else "e_$cleaned"
        return start.take(40).ifBlank { "event" }
    }

    internal fun buildEvent(name: String, props: Map<String, Any?>, at: Long): JSONObject {
        val p = JSONObject()
        props.entries.take(20).forEach { (k, v) ->
            when (v) {
                null -> Unit
                is Number, is Boolean -> p.put(k.take(40), v)
                else -> p.put(k.take(40), v.toString().take(200))
            }
        }
        return JSONObject().put("e", name.take(60)).put("p", p).put("t", at)
    }

    internal fun describe(error: Throwable, where: String?): String {
        val root = generateSequence(error) { it.cause }.take(8).last()
        val base = "${error.javaClass.simpleName}: ${error.message.orEmpty()}".trim()
        val rootPart = if (root !== error) " ← ${root.javaClass.simpleName}: ${root.message.orEmpty()}" else ""
        val wherePart = if (!where.isNullOrBlank()) " @ $where" else ""
        return (base + rootPart + wherePart).take(600)
    }

    internal fun stackOf(error: Throwable): String {
        val sw = StringWriter()
        runCatching { error.printStackTrace(PrintWriter(sw)) }
        return sw.toString().take(12_000)
    }

    internal fun debugLog(msg: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, msg)
    }
}
