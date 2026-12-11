package com.example.engine.studio

import android.content.Context
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Rect
import com.example.core.telemetry.OwnerAccess
import com.example.ui.chat.ChatFxPrefs
import com.example.ui.chat.ChatSounds
import com.example.ui.chat.Sfx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * **Absolution Director**: the Theme engine's admin level. Holds the live [StudioPack] (every element
 * override + Motion Lab + welcome), the live-edit session (selection, undo/redo, element bounds) and
 * publishing. Editing needs the owner passphrase (OwnerAccess); everyone receives the published design.
 *
 * Layers: the published pack (from the server, cached) is the base for everyone. On the owner's phone the
 * local working copy replaces it, so the owner sees their edits immediately and publishes when ready.
 */
object StudioEngine {
    private const val PREFS = "absolution_studio"
    private const val K_LOCAL = "local_pack"
    private const val K_PUBLISHED = "published_pack"
    private const val K_USE_LOCAL = "use_local"

    /**
     * One on-screen instance of an editable element. Several instances can share an [id] (every memory card,
     * every chat bubble): they share one style, so editing one edits the whole group. [key] is unique per instance.
     */
    data class Registered(val id: String, val key: String, val label: String, val bounds: Rect, val text: Boolean)

    private val instanceSeq = java.util.concurrent.atomic.AtomicInteger()
    /** A unique key for a newly composed instance of [id]. */
    fun newInstanceKey(id: String): String = "$id#${instanceSeq.incrementAndGet()}"

    /** Every element label seen this session (id → label), so Layers can list edits made on other screens. */
    private val _catalog = MutableStateFlow<Map<String, String>>(emptyMap())
    val catalog: StateFlow<Map<String, String>> = _catalog.asStateFlow()

    private val _pack = MutableStateFlow(StudioPack())
    /** What the app renders right now. */
    val pack: StateFlow<StudioPack> = _pack.asStateFlow()

    private val _editing = MutableStateFlow(false)
    val editing: StateFlow<Boolean> = _editing.asStateFlow()

    /** "Use app" during an edit session: touches go to the app (to switch tabs) instead of selecting. */
    private val _passThrough = MutableStateFlow(false)
    val passThrough: StateFlow<Boolean> = _passThrough.asStateFlow()

    private val _selected = MutableStateFlow<String?>(null)
    val selected: StateFlow<String?> = _selected.asStateFlow()

    /** Element instances on screen right now, by instance key (only tracked while editing). */
    private val _registry = MutableStateFlow<Map<String, Registered>>(emptyMap())
    val registry: StateFlow<Map<String, Registered>> = _registry.asStateFlow()

    /** Bumped by "Replay" so enter animations play again. */
    // ⚑ LANDMARK: Director screen jump. The Screens tool asks the app shell (RecallHomeScreen) to open a tab
    // while editing stays on, so the owner can edit every tab without leaving the Director.
    /** App screens the Director can jump to: tab name (RecallTab.name) → label. */
    val screens: List<Pair<String, String>> = listOf("ADD" to "Plus", "MEMORIES" to "Memory", "YOUTUBE" to "Watch", "MESSAGES" to "Messages")
    private val _jump = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Tab names the app shell should switch to. */
    val jump: SharedFlow<String> = _jump.asSharedFlow()
    private val _screen = MutableStateFlow("ADD")
    /** The tab the app shell is showing now (reported by RecallHomeScreen). */
    val screen: StateFlow<String> = _screen.asStateFlow()
    fun jumpTo(tab: String) { _selected.value = null; _passThrough.value = false; _jump.tryEmit(tab) }
    fun reportScreen(tab: String) { _screen.value = tab }

    private val _replay = MutableStateFlow(0)
    val replay: StateFlow<Int> = _replay.asStateFlow()

    /** Studio asks MainActivity to show the welcome intro again. */
    private val _welcomePreview = MutableStateFlow(false)
    val welcomePreview: StateFlow<Boolean> = _welcomePreview.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val history = History<StudioPack>()
    private var published: StudioPack = StudioPack()
    private var local: StudioPack? = null
    @Volatile private var app: Context? = null
    @Volatile private var loaded = false

    /**
     * Timeline playhead (ms) while the timeline editor is open; -1 = live, where every element runs its own clock.
     * Compose snapshot state (not a flow) so reading it inside graphicsLayer only re-draws layers when scrubbing.
     */
    val playheadMs = mutableFloatStateOf(-1f)

    private val lastCue = HashMap<String, Long>()

    /** Plays an element's enter sound (once per group per 300 ms, so ×12 memory cards make one sound). */
    fun cue(id: String, sfx: String?) {
        val name = sfx ?: return
        val ctx = app ?: return
        val now = System.currentTimeMillis()
        synchronized(lastCue) {
            if (now - (lastCue[id] ?: 0L) < 300L) return
            lastCue[id] = now
        }
        val fx = Sfx.entries.firstOrNull { it.name == name } ?: return
        runCatching { if (ChatFxPrefs.sound(ctx)) ChatSounds.play(ctx, fx, 0.8f) }
    }

    /** Admin level = owner passphrase unlocked on this phone. */
    val admin: StateFlow<Boolean> get() = OwnerAccess.unlocked

    @Synchronized
    fun ensure(ctx: Context) {
        if (loaded) return
        app = ctx.applicationContext
        val p = prefs(ctx)
        published = StudioCodec.decode(p.getString(K_PUBLISHED, null)) ?: StudioPack()
        local = if (p.getBoolean(K_USE_LOCAL, false)) StudioCodec.decode(p.getString(K_LOCAL, null)) else null
        _pack.value = effective()
        loaded = true
    }

    private fun effective(): StudioPack = if (OwnerAccess.unlocked.value) local ?: published else published

    fun style(id: String): ElementStyle = _pack.value.style(id)

    /** Owner unlocked / locked on this phone: switch between the working copy and the published design. */
    fun refreshEffective() { if (!_editing.value) _pack.value = effective() else if (!OwnerAccess.unlocked.value) { stopEditing(); _pack.value = effective() } }

    // ── Editing ─────────────────────────────────────────────────────────────────────────────────────

    /** Change the working copy. [record] = add an undo point (false while a drag/slider is in progress). */
    fun edit(record: Boolean = true, change: (StudioPack) -> StudioPack) {
        if (!OwnerAccess.unlocked.value) return
        val before = _pack.value
        val next = change(before)
        if (next == before) return
        if (record) history.record(before)
        local = next
        _pack.value = next
        syncHistory()
        save()
    }

    fun editStyle(id: String, record: Boolean = true, change: (ElementStyle) -> ElementStyle) =
        edit(record) { it.with(id, change(it.style(id))) }

    /** Call once when a drag starts so the whole drag is one undo step. */
    fun beginGesture() { history.record(_pack.value); syncHistory() }

    fun undo() { history.undo(_pack.value)?.let { apply(it) } }
    fun redo() { history.redo(_pack.value)?.let { apply(it) } }

    private fun apply(p: StudioPack) {
        local = p; _pack.value = p; syncHistory(); save()
    }

    private fun syncHistory() { _canUndo.value = history.canUndo; _canRedo.value = history.canRedo }

    fun resetElement(id: String) = edit { it.with(id, ElementStyle()) }
    /** Clears every element edit (Motion Lab, welcome and theme colours stay). */
    fun resetAll() = edit { it.copy(elements = emptyMap()) }

    // ── Theme colours (Theme engine admin) ──────────────────────────────────────────────────────────

    fun setTheme(record: Boolean = true, change: (ThemeTweak) -> ThemeTweak) = edit(record) { it.copy(theme = change(it.theme)) }
    fun resetTheme() = edit { it.copy(theme = ThemeTweak()) }

    /** Throw away local edits and go back to what everyone sees. */
    fun revertToPublished() = edit { published }

    fun startEditing(): Boolean {
        if (!OwnerAccess.unlocked.value) return false
        _pack.value = effective()
        _passThrough.value = false
        _editing.value = true
        return true
    }

    fun stopEditing() {
        playheadMs.floatValue = -1f
        _editing.value = false
        _selected.value = null
        _passThrough.value = false
        _registry.value = emptyMap()
    }

    fun select(id: String?) { _selected.value = id }
    fun setPassThrough(on: Boolean) { _passThrough.value = on; if (on) _selected.value = null }

    // ⚑ LANDMARK Director hide (v-2:2): hidden = the Director draws only its small icon and takes no touches
    // or Back presses; edits keep showing live. (Same state as the old "use the app" mode, which it replaces.)
    val hidden: StateFlow<Boolean> get() = passThrough
    fun hide() = setPassThrough(true)
    fun show() = setPassThrough(false)

    /** Red dot on the icon: the working copy differs from what everyone sees. */
    fun hasUnpublishedEdits(): Boolean = _pack.value != published

    /** Icon position as screen fractions (saved; default right edge, 62 % down). */
    fun fabPosition(): Pair<Float, Float> {
        val p = app?.let { prefs(it) } ?: return 1f to 0.62f
        return p.getFloat("fab_fx", 1f) to p.getFloat("fab_fy", 0.62f)
    }
    fun saveFabPosition(fx: Float, fy: Float) { app?.let { prefs(it).edit().putFloat("fab_fx", fx).putFloat("fab_fy", fy).apply() } }
    fun replay() { _replay.value++ }
    fun previewWelcome(on: Boolean) { _welcomePreview.value = on }

    fun register(id: String, key: String, label: String, bounds: Rect, text: Boolean) {
        if (_catalog.value[id] != label) _catalog.value = _catalog.value + (id to label)
        // Off-screen / zero-size instances (scrolled away, collapsed) can't be selected.
        if (bounds.width < 1f || bounds.height < 1f) { unregister(key); return }
        val cur = _registry.value[key]
        if (cur != null && cur.bounds == bounds && cur.label == label) return
        _registry.value = _registry.value + (key to Registered(id, key, label, bounds, text))
    }

    fun unregister(key: String) {
        if (key in _registry.value) _registry.value = _registry.value - key
    }

    /** Remembers an element's label without needing it on screen (called on first composition). */
    fun noteLabel(id: String, label: String) {
        if (_catalog.value[id] != label) _catalog.value = _catalog.value + (id to label)
    }

    // ── Motion Lab (Animation engine admin) ─────────────────────────────────────────────────────────

    fun setMotion(record: Boolean = true, change: (MotionLab) -> MotionLab) = edit(record) { it.copy(motion = change(it.motion).clamped()) }
    fun setWelcome(change: (WelcomeConfig) -> WelcomeConfig) = edit { it.copy(welcome = change(it.welcome)) }

    // ── Share / publish ─────────────────────────────────────────────────────────────────────────────

    fun export(): String = StudioCodec.encode(_pack.value)

    /** @return false if [text] isn't a studio pack. */
    fun import(text: String): Boolean {
        val p = StudioCodec.decode(text) ?: return false
        edit { p }
        return true
    }

    /** Pushes the working copy to every user. @return null on success, else an error for the UI. */
    suspend fun publish(note: String): String? {
        val text = StudioCodec.encode(_pack.value)
        val err = OwnerAccess.publishStudioPack(text, note)
        if (err == null) {
            published = _pack.value
            app?.let { prefs(it).edit().putString(K_PUBLISHED, text).apply() }
        }
        return err
    }

    suspend fun unpublish(): String? {
        val err = OwnerAccess.unpublishStudioPack()
        if (err == null) {
            published = StudioPack()
            app?.let { prefs(it).edit().remove(K_PUBLISHED).apply() }
            if (!OwnerAccess.unlocked.value || local == null) _pack.value = effective()
        }
        return err
    }

    /** Boot (deferred, IO): fetch the published design so every user gets the owner's latest. */
    suspend fun refreshPublished() = withContext(Dispatchers.IO) {
        val raw = com.example.core.telemetry.SupabaseRpc.rpc("studio_pack_get", JSONObject()) ?: return@withContext
        val text = runCatching { JSONObject(raw).optString("pack") }.getOrNull()
        val p = if (text.isNullOrBlank()) StudioPack() else StudioCodec.decode(text) ?: return@withContext
        if (p == published) return@withContext
        published = p
        app?.let { prefs(it).edit().putString(K_PUBLISHED, if (text.isNullOrBlank()) "" else text).apply() }
        withContext(Dispatchers.Main) { if (!_editing.value) _pack.value = effective() }
    }

    private fun save() {
        val c = app ?: return
        prefs(c).edit().putString(K_LOCAL, local?.let { StudioCodec.encode(it) }).putBoolean(K_USE_LOCAL, local != null).apply()
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
