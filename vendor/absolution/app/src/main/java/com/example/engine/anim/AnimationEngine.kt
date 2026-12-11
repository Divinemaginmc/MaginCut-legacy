package com.example.engine.anim

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.FrameMetrics
import android.view.Window
import com.example.engine.Engine
import com.example.engine.EngineStat
import com.example.engine.MaginVersion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToInt

/** Quality tiers: the 3D stage, cutscenes, particles and (later) shaders scale with these. */
enum class AnimTier(val label: String) { ULTRA("Ultra"), HIGH("High"), BALANCED("Balanced"), BATTERY("Battery") }

/** Refresh-rate request. AUTO = the highest your screen supports (system default on the Battery tier). */
enum class RefreshPref(val label: String, val hz: Float) { AUTO("Auto", 0f), HZ60("60", 60f), HZ90("90", 90f), HZ120("120", 120f) }

/** Live frame numbers from the Choreographer (only measured while someone is watching). */
data class FrameStats(
    val fps: Int = 0,
    val frameMs: Float = 0f,
    /** % of frames that took longer than 1.5 vsync periods. */
    val jankPct: Float = 0f,
    val heapMb: Int = 0,
    val nativeMb: Int = 0,
)

/**
 * **Animation engine**: the frame budget of the whole app.
 *
 * - **Refresh rate**: asks the window for the highest refresh mode the screen supports (60 / 90 / 120 Hz)
 *   at the current resolution, or the rate you pick. 120 Hz only happens on screens that have it.
 * - **Quality tier**: picked from the device (RAM, refresh rate, low-RAM flag, power saver) or set by you.
 *   The 3D mob stage and cutscenes read it (pixel ratio, shadows, a 30 fps cap on Battery).
 * - **Auto step-down**: in Auto, FrameMetrics watches real drawn frames (no extra wake-ups when idle). If
 *   more than 20% of frames run late for three windows in a row, the tier drops one step (never to Battery
 *   on its own; that one follows power saver). It resets when the app restarts.
 * - [FrameMonitor] measures FPS for the HUD and Engines page, only while they're open.
 */
object AnimationEngine : Engine {
    override val id = "animation"
    override val name = "Animation"
    override val role = "Frame clock, quality tiers and refresh rate"
    override val version = MaginVersion(1, 1)
    override val dependsOn = listOf("theme")
    override val mainThread = true

    private const val TAG = "AnimationEngine"
    private const val PREFS = "absolution_anim"

    @Volatile var refreshHz: Float = 60f; private set
    @Volatile var maxRefreshHz: Float = 60f; private set
    @Volatile var totalRamGb: Float = 0f; private set
    /** Last measured share of late frames (0–100) from the auto step-down watcher. */
    @Volatile var lastJankPct: Float = 0f; private set
    @Volatile var stepDowns: Int = 0; private set

    private val _refreshPref = MutableStateFlow(RefreshPref.AUTO)
    val refreshPref: StateFlow<RefreshPref> = _refreshPref.asStateFlow()
    /** null = Auto. */
    private val _tierPref = MutableStateFlow<AnimTier?>(null)
    val tierPref: StateFlow<AnimTier?> = _tierPref.asStateFlow()
    /** The tier in force: your pick, or the auto tier. */
    private val _tier = MutableStateFlow(AnimTier.HIGH)
    val tier: StateFlow<AnimTier> = _tier.asStateFlow()
    @Volatile var autoTier: AnimTier = AnimTier.HIGH; private set

    @Volatile private var app: Context? = null
    @Volatile private var prefsLoaded = false
    private var activity: WeakReference<Activity>? = null
    private var metricsThread: HandlerThread? = null
    private var metricsListener: Any? = null // Window.OnFrameMetricsAvailableListener (API 24+)
    private val main = Handler(Looper.getMainLooper())

    override suspend fun start(ctx: Context) { ensure(ctx) }

    /** Load prefs + detect the device once. Cheap; safe from any thread. */
    @Synchronized
    fun ensure(ctx: Context) {
        if (prefsLoaded) return
        app = ctx.applicationContext
        readDisplay(ctx)
        autoTier = detectTier(ctx)
        val p = prefs(ctx)
        _refreshPref.value = RefreshPref.entries.firstOrNull { it.name == p.getString("refresh", null) } ?: RefreshPref.AUTO
        _tierPref.value = AnimTier.entries.firstOrNull { it.name == p.getString("tier", null) }
        _tier.value = _tierPref.value ?: autoTier
        prefsLoaded = true
    }

    /** MainActivity.onCreate: request the refresh rate and start the auto step-down watcher. */
    fun attach(a: Activity) {
        ensure(a)
        activity = WeakReference(a)
        applyRefresh(a)
        startJankWatch(a.window)
        startThermalWatch(a)
    }

    // ── v-2:2 World Governor: phone heat → lower tier (Android throttles hot phones → stutter) ────
    @Volatile var thermalStatus: Int = 0
        private set
    private var thermalListener: Any? = null

    private fun startThermalWatch(ctx: Context) {
        if (Build.VERSION.SDK_INT < 29 || thermalListener != null) return
        runCatching {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            val l = PowerManager.OnThermalStatusChangedListener { st -> onThermal(st) }
            pm.addThermalStatusListener(ctx.mainExecutor, l)
            thermalListener = l
            onThermal(pm.currentThermalStatus)
        }.onFailure { Log.w(TAG, "thermal status unavailable", it) }
    }

    /** MODERATE+ = one step down (SEVERE+ = straight to Balanced); cool again = back to the detected tier. */
    internal fun onThermal(status: Int) {
        val prev = thermalStatus
        thermalStatus = status
        val c = app ?: return
        when {
            status >= 3 /* SEVERE */ -> { if (autoTier.ordinal < AnimTier.BALANCED.ordinal) { autoTier = AnimTier.BALANCED; stepDowns++; if (_tierPref.value == null) publishTier() } }
            status >= 2 /* MODERATE */ && prev < 2 -> autoStepDown("phone is warm")
            status <= 1 && prev >= 2 -> { autoTier = detectTier(c); Log.i(TAG, "cooled down → ${autoTier.label}"); if (_tierPref.value == null) publishTier() }
        }
    }

    /** MainActivity.onDestroy. */
    fun detach(a: Activity) {
        stopJankWatch(a.window)
        if (activity?.get() === a) activity = null
    }

    fun setRefreshPref(p: RefreshPref) {
        _refreshPref.value = p
        app?.let { prefs(it).edit().putString("refresh", p.name).apply() }
        main.post { activity?.get()?.let { applyRefresh(it) } }
    }

    /** null = Auto. */
    fun setTierPref(t: AnimTier?) {
        _tierPref.value = t
        app?.let { prefs(it).edit().putString("tier", t?.name).apply() }
        publishTier()
    }

    private fun publishTier() {
        val before = _tier.value
        _tier.value = _tierPref.value ?: autoTier
        // Leaving / entering Battery changes the Auto refresh request.
        if (before != _tier.value) main.post { activity?.get()?.let { applyRefresh(it) } }
    }

    // ── refresh rate ─────────────────────────────────────────────────────────────────────────────

    private fun applyRefresh(a: Activity) {
        if (Build.VERSION.SDK_INT < 23) return
        runCatching {
            val d: Display = (if (Build.VERSION.SDK_INT >= 30) a.display else @Suppress("DEPRECATION") a.windowManager.defaultDisplay) ?: return
            val cur = d.mode
            val modes = d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
            maxRefreshHz = modes.maxOfOrNull { it.refreshRate } ?: d.refreshRate
            val pref = _refreshPref.value
            val target = when {
                pref == RefreshPref.AUTO && _tier.value == AnimTier.BATTERY -> null // let the system save power
                pref == RefreshPref.AUTO -> modes.maxByOrNull { it.refreshRate }
                else -> modes.minByOrNull { abs(it.refreshRate - pref.hz) }
            }
            val lp = a.window.attributes
            val id = target?.modeId ?: 0
            if (lp.preferredDisplayModeId != id) {
                lp.preferredDisplayModeId = id
                a.window.attributes = lp
            }
            refreshHz = target?.refreshRate ?: d.refreshRate
            Log.i(TAG, "refresh ${pref.label} → ${refreshHz.roundToInt()} Hz (max ${maxRefreshHz.roundToInt()})")
        }.onFailure { Log.w(TAG, "refresh request failed", it) }
    }

    private fun readDisplay(ctx: Context) {
        val d = (ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        refreshHz = d.refreshRate
        if (Build.VERSION.SDK_INT >= 23) maxRefreshHz = d.supportedModes.maxOfOrNull { it.refreshRate } ?: refreshHz
    }

    // ── tiers ────────────────────────────────────────────────────────────────────────────────────

    private fun detectTier(ctx: Context): AnimTier {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        totalRamGb = mi.totalMem / (1024f * 1024f * 1024f)
        val low = am?.isLowRamDevice == true
        val saver = (ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
        val cores = Runtime.getRuntime().availableProcessors()
        return when {
            saver || low -> AnimTier.BATTERY
            totalRamGb >= 6f && maxRefreshHz >= 89f && cores >= 8 -> AnimTier.ULTRA
            totalRamGb >= 3.5f -> AnimTier.HIGH
            else -> AnimTier.BALANCED
        }
    }

    private fun autoStepDown(why: String) {
        if (autoTier.ordinal >= AnimTier.BALANCED.ordinal) return
        autoTier = AnimTier.entries[autoTier.ordinal + 1]
        stepDowns++
        Log.i(TAG, "auto tier ↓ ${autoTier.label} ($why)")
        if (_tierPref.value == null) publishTier()
    }

    // ── auto step-down watcher (FrameMetrics: only real drawn frames, no extra wake-ups) ─────────

    private var winFrames = 0
    private var winJank = 0
    private var badWindows = 0

    private fun startJankWatch(w: Window) {
        if (Build.VERSION.SDK_INT < 24 || metricsListener != null) return
        runCatching {
            val t = HandlerThread("abs-frame-metrics").apply { start() }
            val l = Window.OnFrameMetricsAvailableListener { _, m, _ -> onFrame(m.getMetric(FrameMetrics.TOTAL_DURATION)) }
            w.addOnFrameMetricsAvailableListener(l, Handler(t.looper))
            metricsThread = t; metricsListener = l
        }.onFailure { Log.w(TAG, "frame metrics unavailable", it) }
    }

    private fun stopJankWatch(w: Window) {
        if (Build.VERSION.SDK_INT < 24) return
        (metricsListener as? Window.OnFrameMetricsAvailableListener)?.let { runCatching { w.removeOnFrameMetricsAvailableListener(it) } }
        metricsListener = null
        metricsThread?.quitSafely(); metricsThread = null
    }

    /** Background thread. */
    private fun onFrame(totalNs: Long) {
        val budgetNs = 1_000_000_000f / refreshHz.coerceAtLeast(30f)
        winFrames++
        if (totalNs > budgetNs * 1.5f) winJank++
        if (winFrames >= 240) {
            val pct = winJank * 100f / winFrames
            lastJankPct = pct
            badWindows = if (pct > 20f) badWindows + 1 else 0
            winFrames = 0; winJank = 0
            if (badWindows >= 3) { badWindows = 0; autoStepDown("${pct.roundToInt()}% late frames") }
        }
    }

    override fun onTrim(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) autoStepDown("memory pressure")
    }

    override fun stats(): List<EngineStat> {
        val f = FrameMonitor.stats.value
        return buildList {
            add(EngineStat("Screen", "${refreshHz.roundToInt()} Hz" + if (maxRefreshHz > refreshHz + 1) " (max ${maxRefreshHz.roundToInt()})" else ""))
            add(EngineStat("Tier", _tier.value.label + if (_tierPref.value == null) " (auto)" else ""))
            add(EngineStat("Heat", listOf("cool", "light", "warm", "hot", "critical", "emergency", "shutdown").getOrElse(thermalStatus) { "?" }))
            if (f.fps > 0) add(EngineStat("FPS", "${f.fps}"))
        }
    }

    /** Hold the frame monitor open; call the returned function to release it. Main thread. */
    fun watch(): () -> Unit = FrameMonitor.acquire()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/**
 * Choreographer-based frame meter for the HUD / Engines page. Reference-counted: the first [acquire] starts it,
 * the last release stops it, so it never keeps the screen ticking when nobody is looking. Main thread only.
 */
object FrameMonitor : Choreographer.FrameCallback {
    private val _stats = MutableStateFlow(FrameStats())
    val stats: StateFlow<FrameStats> = _stats.asStateFlow()

    private var holders = 0
    private var lastNs = 0L
    private var windowStartNs = 0L
    private var frames = 0
    private var janks = 0
    private var sumMs = 0f

    fun acquire(): () -> Unit {
        holders++
        if (holders == 1) { lastNs = 0L; windowStartNs = 0L; frames = 0; janks = 0; sumMs = 0f; Choreographer.getInstance().postFrameCallback(this) }
        var released = false
        return {
            if (!released) {
                released = true
                holders = (holders - 1).coerceAtLeast(0)
                if (holders == 0) { Choreographer.getInstance().removeFrameCallback(this); _stats.value = FrameStats() }
            }
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (holders == 0) return
        if (lastNs != 0L) {
            val ms = (frameTimeNanos - lastNs) / 1_000_000f
            val vsync = 1000f / AnimationEngine.refreshHz.coerceAtLeast(30f)
            frames++; sumMs += ms
            if (ms > vsync * 1.5f) janks++
        }
        if (windowStartNs == 0L) windowStartNs = frameTimeNanos
        lastNs = frameTimeNanos
        val window = frameTimeNanos - windowStartNs
        if (window >= 500_000_000L && frames > 0) {
            val rt = Runtime.getRuntime()
            _stats.value = FrameStats(
                fps = (frames * 1_000_000_000f / window).roundToInt(),
                frameMs = sumMs / frames,
                jankPct = janks * 100f / frames,
                heapMb = ((rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)).toInt(),
                nativeMb = (Debug.getNativeHeapAllocatedSize() / (1024 * 1024)).toInt(),
            )
            frames = 0; janks = 0; sumMs = 0f; windowStartNs = frameTimeNanos
        }
        Choreographer.getInstance().postFrameCallback(this)
    }
}
