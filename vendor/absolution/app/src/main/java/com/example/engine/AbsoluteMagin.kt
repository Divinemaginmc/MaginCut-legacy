package com.example.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import com.example.BuildConfig
import com.example.engine.anim.AnimationEngine
import com.example.engine.maginx.MaginXEngine
import com.example.engine.plugins.CinemaEngine
import com.example.engine.plugins.VoiceEngine
import com.example.engine.storage.StorageEngine
import com.example.engine.text.TextEngine
import com.example.engine.theme.ThemeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One engine of the AbsoluteMagin tree (MAGIN-X, Storage, Theme, Animation, Text, plug-ins…). */
interface Engine {
    val id: String
    val name: String
    /** One line: what this engine owns. */
    val role: String
    val version: MaginVersion
    val dependsOn: List<String> get() = emptyList()
    /** Critical engines start before the first frame; keep their [start] cheap (prefs reads only). */
    val critical: Boolean get() = false
    /** Run [start] on the main thread (Choreographer, views). Otherwise it runs on a background thread. */
    val mainThread: Boolean get() = false
    /** Plug-in engines are the upgrade slots: installed on top of the five core branches. */
    val plugin: Boolean get() = false

    suspend fun start(ctx: Context)
    fun stop() {}
    /** Memory pressure from Android: drop caches, lower quality. */
    fun onTrim(level: Int) {}
    /** Live numbers for the Engines panel. Must be cheap: called about once a second while visible. */
    fun stats(): List<EngineStat> = emptyList()
}

data class EngineStat(val label: String, val value: String)

enum class EngineState { INSTALLED, STARTING, RUNNING, FAILED, STOPPED }

data class EngineSlot(
    val engine: Engine,
    val state: EngineState = EngineState.INSTALLED,
    val error: String? = null,
    val startMs: Long = 0L,
)

/**
 * **AbsoluteMagin**: the root engine. It installs, boots, upgrades and supervises every engine of the app.
 *
 * - Boot order comes from each engine's `dependsOn` ([EngineGraph]). Critical engines (Theme, Text) start
 *   right away; everything else starts after the first frame is drawn, so launch stays fast.
 * - [install] adds an engine at runtime: that's the upgrade path (a new engine = a major update).
 * - [trim] forwards Android memory pressure to every engine.
 * - One engine failing never takes the app down: it's marked FAILED with the reason and the rest carry on.
 */
object AbsoluteMagin {
    private const val TAG = "AbsoluteMagin"

    /** The app's release version, from /version.properties + the CI build date. */
    val version: MaginVersion by lazy { MaginVersion.of(BuildConfig.ABS_MAJOR, BuildConfig.ABS_MINOR, BuildConfig.ABS_BUILD_DATE) }
    val buildNumber: Int get() = BuildConfig.ABS_BUILD_NUMBER

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val engines = LinkedHashMap<String, Engine>()
    private val _slots = MutableStateFlow<List<EngineSlot>>(emptyList())
    val slots: StateFlow<List<EngineSlot>> = _slots.asStateFlow()

    @Volatile private var app: Context? = null
    @Volatile var booted: Boolean = false
        private set
    @Volatile var bootMs: Long = 0L
        private set

    /** The five core branches + the first two plug-ins. */
    private fun builtIns(): List<Engine> = listOf(
        StorageEngine, ThemeEngine, AnimationEngine, TextEngine, MaginXEngine,
        VoiceEngine, CinemaEngine,
    )

    /** Call once from MainActivity.onCreate (main thread). Safe to call again: later calls do nothing. */
    @Synchronized
    fun boot(ctx: Context) {
        if (booted) return
        booted = true
        val t0 = SystemClock.elapsedRealtime()
        app = ctx.applicationContext
        builtIns().forEach { register(it) }

        val order = when (val r = EngineGraph.order(engines.values.map { EngineGraph.Node(it.id, it.dependsOn, it.critical) })) {
            is EngineGraph.Result.Cycle -> {
                val msg = "dependency loop: " + r.path.joinToString(" → ")
                Log.e(TAG, msg)
                r.path.forEach { id -> setState(id, EngineState.FAILED, msg) }
                engines.keys.filter { it !in r.path }.toList()
            }
            is EngineGraph.Result.Ok -> {
                r.missing.forEach { (id, gone) -> Log.w(TAG, "$id: missing ${gone.joinToString()} (ignored)") }
                r.order
            }
        }
        val critical = order.filter { engines[it]?.critical == true }
        val deferred = order.filter { it !in critical }

        scope.launch {
            critical.forEach { startOne(it) }
            // Everything else waits for the first frame, so the UI shows up first.
            withContext(Dispatchers.Main) {
                Choreographer.getInstance().postFrameCallback {
                    scope.launch {
                        deferred.forEach { startOne(it) }
                        bootMs = SystemClock.elapsedRealtime() - t0
                        Log.i(TAG, "${version.full()} · ${engines.size} engines up in ${bootMs} ms")
                    }
                }
            }
        }
    }

    /**
     * Install an engine at runtime (the upgrade path). Returns false if an engine with the same id is
     * already installed. Once booted, it starts as soon as its dependencies are running.
     */
    @Synchronized
    fun install(engine: Engine): Boolean {
        if (engines.containsKey(engine.id)) return false
        register(engine)
        if (booted) scope.launch { startOne(engine.id) }
        return true
    }

    fun engine(id: String): Engine? = engines[id]
    fun slot(id: String): EngineSlot? = _slots.value.firstOrNull { it.engine.id == id }

    /** Forward Android memory pressure (ComponentCallbacks2.TRIM_MEMORY_*) to every engine. */
    fun trim(level: Int) {
        engines.values.forEach { e -> runCatching { e.onTrim(level) }.onFailure { Log.w(TAG, "${e.id} trim", it) } }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) Log.i(TAG, "trim $level forwarded to ${engines.size} engines")
    }

    /** Retry a FAILED engine (Engines panel button). */
    fun restart(id: String) {
        val e = engines[id] ?: return
        runCatching { e.stop() }
        scope.launch { startOne(id) }
    }

    // ── internals ────────────────────────────────────────────────────────────────────────────────

    private fun register(e: Engine) {
        engines[e.id] = e
        _slots.update { list -> list.filter { it.engine.id != e.id } + EngineSlot(e) }
    }

    private suspend fun startOne(id: String) {
        val e = engines[id] ?: return
        val ctx = app ?: return
        val cur = slot(id)?.state
        if (cur == EngineState.RUNNING || cur == EngineState.STARTING) return
        if (cur == EngineState.FAILED && slot(id)?.error?.startsWith("dependency loop") == true) return
        val notReady = e.dependsOn.filter { dep -> engines.containsKey(dep) && slot(dep)?.state != EngineState.RUNNING }
        if (notReady.isNotEmpty()) {
            setState(id, EngineState.FAILED, "needs " + notReady.joinToString { engines[it]?.name ?: it })
            return
        }
        setState(id, EngineState.STARTING)
        val t = SystemClock.elapsedRealtime()
        try {
            if (e.mainThread) withContext(Dispatchers.Main) { e.start(ctx) } else withContext(Dispatchers.Default) { e.start(ctx) }
            setState(id, EngineState.RUNNING, startMs = SystemClock.elapsedRealtime() - t)
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t2: Throwable) {
            Log.e(TAG, "${e.id} failed to start", t2)
            setState(id, EngineState.FAILED, t2.message ?: t2.javaClass.simpleName)
        }
    }

    private fun setState(id: String, s: EngineState, error: String? = null, startMs: Long = 0L) {
        _slots.update { list -> list.map { if (it.engine.id == id) it.copy(state = s, error = error, startMs = startMs) else it } }
    }
}
