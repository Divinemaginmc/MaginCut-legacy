package com.example.ui.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.json.JSONObject

/** How a chat bubble physically reacts to a mob (arrow thud, anticipation pulse, planted sign…). */
enum class BubbleKickKind { PULSE, RECOIL_LEFT, RECOIL_RIGHT, BOUNCE }

@Immutable
data class BubbleKick(val kind: BubbleKickKind, val nonce: Long)

/**
 * MOBS-3D stage: one transparent, touch-through WebView running the bundled three.js mob engine
 * (assets/mobs3d), laid over the whole activity above the Compose UI. It is created once (warm,
 * every model + shader pre-built) so a reaction starts on the very next frame.
 *
 * Kotlin → JS: [play]. JS → Kotlin: cues at the exact animation beats ([Bridge.cue]) so the chat
 * shake, bubble recoil and the (deliberately minimal) haptics land in sync with the 3D action.
 */
object MobStage {
    private const val TAG = "MobStage"
    private const val URL = "file:///android_asset/mobs3d/index.html"

    private val main = Handler(Looper.getMainLooper())
    private var webView: MobWebView? = null
    private var hostActivity: Activity? = null
    @Volatile private var ready = false
    private val pending = ArrayDeque<String>()
    private var active = false
    private var appContext: Context? = null
    private var rebuilds = 0

    /** messageId → latest physical kick (MessageBubble animates it). */
    val kicks = mutableStateMapOf<String, BubbleKick>()

    /** Called from any screen that may show mobs soon (warms the engine in the background). */
    fun attach(activity: Activity) {
        appContext = activity.applicationContext
        if (webView != null && hostActivity === activity) return
        detach()
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val wv = runCatching { MobWebView(activity) }.getOrElse {
            Log.w(TAG, "WebView unavailable: ${it.message}")
            return
        }
        configure(wv)
        hostActivity = activity
        webView = wv
        ready = false
        content.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        wv.visibility = if (active) View.VISIBLE else View.INVISIBLE
        (activity as? LifecycleOwner)?.lifecycle?.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) { runCatching { webView?.onResume() } }
            override fun onPause(owner: LifecycleOwner) { runCatching { webView?.onPause() } }
            override fun onDestroy(owner: LifecycleOwner) {
                if (hostActivity === activity) detach()
                owner.lifecycle.removeObserver(this)
            }
        })
        wv.loadUrl(URL)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(wv: WebView) {
        wv.setBackgroundColor(AndroidColor.TRANSPARENT)
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        wv.isFocusable = false
        wv.isFocusableInTouchMode = false
        wv.isClickable = false
        wv.isLongClickable = false
        wv.isHapticFeedbackEnabled = false
        wv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false // Web Audio synth starts without a tap
            allowFileAccess = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            textZoom = 100
            useWideViewPort = true
            loadWithOverviewMode = false
        }
        runCatching {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        }
        wv.addJavascriptInterface(Bridge, "MobBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                // Never let the mob layer take the app down: drop it, rebuild on next use.
                Log.w(TAG, "mob renderer gone (crash=${detail?.didCrash()})")
                val host = hostActivity
                main.post {
                    detach()
                    // …and bring the cast straight back (bounded, so a broken GPU driver can't loop).
                    if (host != null && rebuilds < 3) {
                        rebuilds++
                        main.postDelayed({
                            if (!host.isFinishing && !host.isDestroyed && webView == null) {
                                attach(host)
                                setActive(active)
                            }
                        }, 1200L)
                    }
                }
                return true
            }
        }
    }

    fun detach() {
        val wv = webView ?: return
        webView = null
        ready = false
        pushedKey = ""
        pending.clear()
        runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
        runCatching { wv.removeJavascriptInterface("MobBridge") }
        runCatching { wv.stopLoading(); wv.destroy() }
        hostActivity = null
    }

    /** A chat is on screen → the stage is visible and the resident cast moves in (mobs are always part of the chat). */
    fun setActive(on: Boolean) {
        active = on
        val wv = webView ?: return
        wv.visibility = if (on) View.VISIBLE else View.INVISIBLE
        if (!on) eval("window.Mobs && window.Mobs.clear()")
        pushLayout(force = true)
    }

    // Last chat layout (root px) so residents stand exactly on the input bar, even as the keyboard moves it.
    private var layoutHeaderPx = 0f
    private var layoutInputPx = 0f
    private var layoutSound = true
    private var pushedKey = ""

    /**
     * Tells the stage where the chat header ends and the input bar starts (root/window px). Cheap to
     * call on every layout pass: only real changes cross the bridge.
     */
    /** Settings → Skins: recolour the Skeleton arrows right away. */
    fun setArrowColor(hex: String) {
        if (!Regex("^#[0-9a-fA-F]{6}$").matches(hex)) return
        eval("window.Mobs && window.Mobs.layout && window.Mobs.layout(" + JSONObject.quote(JSONObject().put("arrow", hex).toString()) + ")")
    }

    fun layout(headerPx: Float, inputPx: Float, sound: Boolean) {
        layoutHeaderPx = headerPx
        layoutInputPx = inputPx
        layoutSound = sound
        pushLayout(force = false)
    }

    private fun pushLayout(force: Boolean) {
        val wv = webView ?: return
        if (!ready) return
        val d = wv.resources.displayMetrics.density.coerceAtLeast(0.5f)
        val w = wv.width / d
        val h = wv.height / d
        val header = layoutHeaderPx / d
        val input = layoutInputPx / d
        val chaos = appContext?.let { ChatFxPrefs.mobChaos(it) } ?: 1
        val key = "${active}|${w.toInt()}|${h.toInt()}|${header.toInt()}|${input.toInt()}|$layoutSound|$chaos|${runCatching { com.example.social.Skins.arrowHex() }.getOrDefault("")}"
        if (!force && key == pushedKey) return
        pushedKey = key
        val o = JSONObject()
            .put("residents", active)
            .put("sound", layoutSound)
            .put("chaos", chaos)
            .put("arrow", runCatching { com.example.social.Skins.arrowHex() }.getOrDefault("#8ff7ff"))
        if (w > 1f && h > 1f) o.put("w", w.toDouble()).put("h", h.toDouble())
        if (header > 0f) o.put("header", header.toDouble())
        if (input > 0f) o.put("input", input.toDouble())
        eval("window.Mobs && window.Mobs.layout && window.Mobs.layout(${JSONObject.quote(o.toString())})")
    }

    /** Settings → "Mob Chaos Level" changed (0 Chill · 1 Alive · 2 Full GTA Madness). */
    fun setChaos(level: Int) {
        eval("window.Mobs && window.Mobs.chaos && window.Mobs.chaos(${level.coerceIn(0, 2)})")
        pushedKey = ""
    }

    private var lastTypingLen = -1

    /** Composer length changed: mobs watch you type, forge at the anvil, HRMMM at heavy backspacing. */
    fun typing(len: Int) {
        if (!active || !ready || len == lastTypingLen) return
        lastTypingLen = len
        eval("window.Mobs && window.Mobs.typing && window.Mobs.typing({len:$len})")
    }

    private var lastFocusAt = 0L

    /** Any finger on the chat (root px → css px done by the caller): mobs glance at it. */
    internal fun focus(xCss: Float, yCss: Float) {
        if (!active || !ready) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastFocusAt < 120) return
        lastFocusAt = now
        eval("window.Mobs && window.Mobs.focus && window.Mobs.focus({x:${xCss.toInt()},y:${yCss.toInt()}})")
    }

    private var bubbleKey = ""
    @Volatile private var visibleBubbles: List<String> = emptyList()

    /**
     * Visible bubble rects (root px) so mobs can stand on, sit on, jump between and mine bubbles.
     * Only real changes cross the bridge.
     */
    fun bubbles(rects: List<Pair<String, Rect>>) {
        val wv = webView ?: return
        if (!active || !ready) return
        val d = wv.resources.displayMetrics.density.coerceAtLeast(0.5f)
        val arr = org.json.JSONArray()
        val sb = StringBuilder()
        rects.take(16).forEach { (id, r) ->
            if (!(r.width > 1f && r.height > 1f && r.left.isFinite() && r.top.isFinite())) return@forEach
            val l = (r.left / d).toInt(); val t = (r.top / d).toInt(); val rr = (r.right / d).toInt(); val b = (r.bottom / d).toInt()
            sb.append(id).append(':').append(l).append(',').append(t).append(',').append(rr).append(',').append(b).append('|')
            arr.put(JSONObject().put("id", id).put("l", l).put("t", t).put("r", rr).put("b", b))
        }
        val key = sb.toString()
        if (key == bubbleKey) return
        bubbleKey = key
        visibleBubbles = rects.take(16).map { it.first }
        eval("window.Mobs && window.Mobs.layout && window.Mobs.layout(${JSONObject.quote(JSONObject().put("bubbles", arr).toString())})")
    }

    /** Lounge / radio music playing → the Allay dances. */
    fun music(on: Boolean) {
        eval("window.Mobs && window.Mobs.music && window.Mobs.music($on)")
    }

    /** Run one living-mob skit now (sleep, foam, coop, anvil, xp, selfie, gossip, tnt, dragonCircle, dragonPeek, ender, hrmm, kneel, orbit, boom, sniff, creeperHype, dance). */
    fun skit(name: String) {
        if (!Regex("^[A-Za-z]{2,20}$").matches(name)) return
        eval("window.Mobs && window.Mobs.skit && window.Mobs.skit(${JSONObject.quote(name)})")
    }

    /**
     * A message just landed in the open chat. [kind] = "mine" | "theirs" | "mention".
     * [why] is the [MobContext] hint (typo, weak, sad, laugh, link, hype, meme, argument, vault…).
     * Ordinary messages never get an arrow; incoming ones send a sculk pulse to the wolf.
     */
    fun ping(kind: String, messageId: String, rectPx: Rect?, why: String? = null) {
        val wv = webView ?: return
        if (!active || !ready) return
        val d = wv.resources.displayMetrics.density.coerceAtLeast(0.5f)
        val o = JSONObject().put("k", kind).put("id", messageId)
        if (!why.isNullOrBlank()) o.put("why", why)
        rectPx?.let { r ->
            if (r.width > 1f && r.height > 1f && r.left.isFinite() && r.top.isFinite()) {
                o.put("rect", JSONObject().put("l", (r.left / d).toDouble()).put("t", (r.top / d).toDouble()).put("r", (r.right / d).toDouble()).put("b", (r.bottom / d).toDouble()))
            }
        }
        eval("window.Mobs && window.Mobs.ping && window.Mobs.ping(${JSONObject.quote(o.toString())})")
    }

    val isReady: Boolean get() = ready

    /**
     * Plays one reaction. [rectPx] = target bubble in root (window) pixels.
     * [side] "left" for incoming bubbles, "right" for mine.
     */
    fun play(
        event: String,
        messageId: String? = null,
        rectPx: Rect? = null,
        side: String = "left",
        headerPx: Float = 0f,
        inputPx: Float = 0f,
        sign: String? = null,
        aura: Int = 0,
        savage: Boolean = false,
        sound: Boolean = true,
        emoji: String? = null,
        extra: JSONObject? = null,
        rectsPx: List<Rect> = emptyList(),
        cheer: Boolean = true
    ) {
        if (cheer) runCatching { MaginCheer.onActivity(event, sign) }
        val wv = webView ?: return
        if (!active) return
        val d = wv.resources.displayMetrics.density.coerceAtLeast(0.5f)
        val o = JSONObject()
            .put("ev", event)
            .put("id", messageId.orEmpty())
            .put("side", side)
            .put("savage", savage)
            .put("sound", sound)
            .put("w", (wv.width / d).toDouble())
            .put("h", (wv.height / d).toDouble())
        if (headerPx > 0f) o.put("header", (headerPx / d).toDouble())
        if (inputPx > 0f) o.put("input", (inputPx / d).toDouble())
        if (!sign.isNullOrBlank()) o.put("sign", sign)
        if (aura != 0) o.put("aura", aura)
        if (!emoji.isNullOrBlank()) o.put("emoji", emoji)
        rectPx?.let { r -> cssRect(r, d)?.let { o.put("rect", it) } }
        if (rectsPx.isNotEmpty()) {
            val arr = org.json.JSONArray()
            rectsPx.take(8).forEach { r -> cssRect(r, d)?.let { arr.put(it) } }
            if (arr.length() > 0) o.put("rects", arr)
        }
        extra?.let { x ->
            x.keys().forEach { k ->
                val v = x.get(k)
                // Rects inside extra (loserRect / winnerRect) arrive in root px like everything else.
                if (v is Rect) cssRect(v, d)?.let { o.put(k, it) } else o.put(k, v)
            }
        }
        val js = "window.Mobs && window.Mobs.play(${JSONObject.quote(o.toString())})"
        if (ready) eval(js) else {
            pending.addLast(js)
            while (pending.size > 2) pending.removeFirst()
        }
    }

    private fun cssRect(r: Rect, d: Float): JSONObject? {
        if (!(r.width > 1f && r.height > 1f && r.left.isFinite() && r.top.isFinite())) return null
        return JSONObject().put("l", (r.left / d).toDouble()).put("t", (r.top / d).toDouble()).put("r", (r.right / d).toDouble()).put("b", (r.bottom / d).toDouble())
    }

    /** Walk-on cameo of a resident mob ("warden" | "allay" | "villager"). */
    fun cameo(kind: String) {
        if (!active) return
        eval("window.Mobs && window.Mobs.cameo(${JSONObject.quote(kind)})")
    }

    val isActive: Boolean get() = active

    // ---------------------------------------------------------------- touch: poke / drag-flick / double-tap pose
    /** Screen boxes of the touchable mobs, CSS px: l,t,r,b repeated. Updated by JS ~9×/s. */
    @Volatile private var hitBoxes = FloatArray(0)

    internal fun hitTest(xCss: Float, yCss: Float): Boolean {
        if (!active || !ready) return false
        val b = hitBoxes
        var i = 0
        while (i + 3 < b.size) {
            if (xCss >= b[i] && xCss <= b[i + 2] && yCss >= b[i + 1] && yCss <= b[i + 3]) return true
            i += 4
        }
        return false
    }

    internal fun touch(type: String, xCss: Float, yCss: Float) {
        val o = JSONObject().put("t", type).put("x", xCss.toDouble()).put("y", yCss.toDouble())
        eval("window.Mobs && window.Mobs.touch && window.Mobs.touch(${JSONObject.quote(o.toString())})")
    }

    private fun parseHits(raw: String) {
        if (raw.isBlank()) { hitBoxes = FloatArray(0); return }
        val out = ArrayList<Float>()
        raw.split('|').forEach { box ->
            val p = box.split(',').mapNotNull { it.trim().toFloatOrNull() }
            if (p.size == 4) out.addAll(p)
        }
        hitBoxes = out.toFloatArray()
    }

    private fun eval(js: String) {
        val wv = webView ?: return
        main.post { runCatching { wv.evaluateJavascript(js, null) } }
    }

    private fun onCue(kind: String, id: String) {
        val now = System.nanoTime()
        val haptics = appContext?.let { ChatFxPrefs.haptics(it) } ?: true
        when (kind) {
            "anticip" -> if (id.isNotBlank()) kicks[id] = BubbleKick(BubbleKickKind.PULSE, now)
            "glasses" -> {
                ChatImpact.punch(0.03f, 320)
                if (haptics) ChatImpact.haptic(ChatImpact.Haptic.TAP)
            }
            "boom" -> {
                ChatImpact.shake(0.7f, 620)
                ChatImpact.flash(Color(0xFF2EF2E2), 0.14f, 420)
                if (haptics) ChatImpact.haptic(ChatImpact.Haptic.PULSE) // sound + one small buzz, nothing more
            }
            "hitL", "hitR" -> {
                if (id.isNotBlank()) kicks[id] = BubbleKick(if (kind == "hitL") BubbleKickKind.RECOIL_LEFT else BubbleKickKind.RECOIL_RIGHT, now)
                ChatImpact.shake(0.25f, 220)
                if (haptics) ChatImpact.haptic(ChatImpact.Haptic.TAP) // one crisp 25 ms tap
            }
            "plant", "laugh" -> if (id.isNotBlank()) kicks[id] = BubbleKick(BubbleKickKind.BOUNCE, now)
            "roar" -> ChatImpact.shake(0.35f, 900, freq = 0.8f)
            "beam" -> ChatImpact.flash(Color(0xFFB04DFF), 0.12f, 520)
            // The Skeleton you poked shot back at the glass: one crisp tap, like any arrow hit.
            "hitGlass" -> {
                ChatImpact.shake(0.3f, 240)
                if (haptics) ChatImpact.haptic(ChatImpact.Haptic.TAP)
            }
            "poke", "flick" -> if (Math.random() < 0.3) MaginCheer.onActivity(if (kind == "poke") "POKE" else "FLICK", null)
            "wasted" -> {
                ChatImpact.shake(0.9f, 900, freq = 0.6f)
                GtaHud.showWasted(id)
            }
            "passed" -> GtaHud.showPassed(id)
            // Living mobs: one small buzz at most (Warden stays at a single PULSE).
            "haptic" -> if (haptics) ChatImpact.haptic(if (id == "tap") ChatImpact.Haptic.TAP else ChatImpact.Haptic.PULSE)
            "sonic" -> {
                ChatImpact.shake(0.8f, 700)
                ChatImpact.flash(Color(0xFF2EF2E2), 0.16f, 420)
                visibleBubbles.forEachIndexed { i, b -> kicks[b] = BubbleKick(if (i % 2 == 0) BubbleKickKind.RECOIL_LEFT else BubbleKickKind.RECOIL_RIGHT, now + i) }
            }
            "pound" -> {
                ChatImpact.shake(0.3f, 200)
                visibleBubbles.takeLast(2).forEach { b -> kicks[b] = BubbleKick(BubbleKickKind.BOUNCE, now) }
            }
            "siren" -> GtaHud.sirenPulse()
            else -> Unit
        }
    }

    /** Arrow/recoil direction override from the director (incoming bubbles recoil left). */
    fun kick(id: String, kind: BubbleKickKind) {
        kicks[id] = BubbleKick(kind, System.nanoTime())
    }

    private object Bridge {
        @JavascriptInterface
        fun cue(kind: String?, id: String?) {
            val k = kind ?: return
            main.post { runCatching { onCue(k, id.orEmpty()) } }
        }

        @JavascriptInterface
        fun ready() {
            main.post {
                ready = true
                pushLayout(force = true) // residents move in the moment the engine is warm
                while (pending.isNotEmpty()) eval(pending.removeFirst())
            }
        }

        @JavascriptInterface
        fun hits(raw: String?) {
            parseHits(raw.orEmpty())
        }

        @JavascriptInterface
        fun idle() {
            main.post {
                // Old kicks are never needed again once the stage is quiet.
                if (kicks.size > 24) kicks.clear()
            }
        }

        @JavascriptInterface
        fun log(msg: String?) {
            Log.d(TAG, msg.orEmpty())
        }
    }
}

/**
 * A WebView that only takes gestures which START on a 3D mob (poke, drag-flick, double-tap pose).
 * Every other touch returns false on ACTION_DOWN, so it falls straight through to the chat.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class MobWebView(context: Context) : WebView(context) {
    private var captured = false

    override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
        val e = event ?: return false
        val d = resources.displayMetrics.density.coerceAtLeast(0.5f)
        val x = e.x / d
        val y = e.y / d
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                captured = MobStage.hitTest(x, y)
                if (!captured) { MobStage.focus(x, y); return false }
                parent?.requestDisallowInterceptTouchEvent(true)
                MobStage.touch("down", x, y)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (captured) { MobStage.touch("move", x, y); return true }
            MotionEvent.ACTION_UP -> if (captured) { captured = false; MobStage.touch("up", x, y); return true }
            MotionEvent.ACTION_CANCEL -> if (captured) { captured = false; MobStage.touch("cancel", x, y); return true }
        }
        return captured
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean = false
    override fun onGenericMotionEvent(event: MotionEvent?): Boolean = false
    override fun onCheckIsTextEditor(): Boolean = false
}
