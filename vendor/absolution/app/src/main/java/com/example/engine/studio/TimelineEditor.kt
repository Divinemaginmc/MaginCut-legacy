package com.example.engine.studio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.text.AbsFonts
import com.example.engine.theme.AbsPalette
import com.example.engine.theme.ThemeEngine
import com.example.engine.transition.CurvePreset
import com.example.engine.transition.Moment
import com.example.engine.transition.TransitionEngine
import com.example.engine.transition.TransitionSpec
import com.example.engine.transition.TransitionStudio
import com.example.engine.ui.NotchCutShape
import com.example.ui.chat.Sfx
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Absolution Director v-2:1 — a CapCut-style timeline editor over the live app.
 *
 * Top: close · title · LIVE menu · PUBLISH. Middle: the live app is the preview (tap = select, drag = move,
 * pinch = scale, twist = rotate; with keyframes the drag edits the keyframe at the playhead). Bottom dock:
 * transport (timecode, play, keyframe, undo/redo), the timeline (Screen transition, one track per element on
 * screen, Sound, + add element) and the tool bar, whose tools open as sheets over the timeline.
 */

internal enum class DirTool(val label: String, val glyph: String) {
    SCREENS("Screens", "▦"), EDIT("Edit", "✥"), ANIMATION("Animation", "◐"), TEXT("Text", "T"), EFFECTS("Effects", "✦"), SOUND("Sound", "♪"),
    LAYERS("Layers", "☰"), THEME("Theme", "◑"), TRANSITIONS("Transitions", "⧉"),
}

/** On-screen box of an element after its override and its keyframe motion at timeline time [t]. */
internal fun shownRect(r: StudioEngine.Registered, s: ElementStyle, density: Float, t: Float): Rect {
    val k = StudioTimeline.keyAt(s.keys, t)
    val c = r.bounds.center + Offset((s.dx + k.tx) * density, (s.dy + k.ty) * density)
    val w = r.bounds.width * s.scale * k.scale; val h = r.bounds.height * s.scale * k.scale
    return Rect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f)
}

private const val SCREEN_TRACK = "__screen"
private val LABEL_W = 78.dp
private val TRACK_H = 36.dp
private val RULER_H = 22.dp
private val DOCK = Color(0xF50A0A10)

private fun sfxLabel(name: String) = name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimelineEditor() {
    val p by ThemeEngine.palette.collectAsState()
    val pack by StudioEngine.pack.collectAsState()
    val reg by StudioEngine.registry.collectAsState()
    val sel by StudioEngine.selected.collectAsState()
    val pass by StudioEngine.passThrough.collectAsState()
    val screenNow by StudioEngine.screen.collectAsState()
    val canUndo by StudioEngine.canUndo.collectAsState()
    val canRedo by StudioEngine.canRedo.collectAsState()
    val replay by StudioEngine.replay.collectAsState()
    val specs by TransitionEngine.specs.collectAsState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val slop = LocalViewConfiguration.current.touchSlop
    val ph = StudioEngine.playheadMs

    var tool by remember { mutableStateOf<DirTool?>(null) }
    var collapsed by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var phTouched by remember { mutableStateOf(false) }
    var selKey by remember { mutableStateOf<String?>(null) }
    var guideX by remember { mutableStateOf(false) }
    var guideY by remember { mutableStateOf(false) }
    var showPublish by remember { mutableStateOf(false) }

    // Tracks: one per element group on screen, top to bottom as they sit in the app.
    val groups = remember(reg) {
        reg.values.groupBy { it.id }.entries.sortedBy { e -> e.value.minOf { it.bounds.top } }
            .map { e -> Triple(e.key, e.value.first().label, e.value) }
    }
    val screenSpec = specs[Moment.TAB] ?: TransitionEngine.spec(Moment.TAB)
    val length = StudioTimeline.length(groups.map { pack.style(it.first) }, screenSpec.durationMs)

    val regNow by rememberUpdatedState(reg)
    val packNow by rememberUpdatedState(pack)
    val selNow by rememberUpdatedState(sel)
    val groupsNow by rememberUpdatedState(groups)
    val lengthNow by rememberUpdatedState(length)

    // The preview rests on the last frame (everything arrived) until the owner scrubs or plays.
    LaunchedEffect(length, pass) {
        if (pass) { playing = false; ph.floatValue = -1f } else if (!phTouched && !playing) ph.floatValue = length.toFloat()
    }
    DisposableEffect(Unit) { onDispose { ph.floatValue = -1f } }
    // Picking an animation in a sheet calls StudioEngine.replay(): play the timeline from the start.
    var firstReplay by remember { mutableIntStateOf(replay) }
    LaunchedEffect(replay) { if (replay != firstReplay) { firstReplay = replay; ph.floatValue = 0f; phTouched = true; playing = true } }

    // Transport: real-time playback; element sounds fire as the playhead crosses their IN clip.
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        phTouched = true
        if (ph.floatValue >= lengthNow - 1f || ph.floatValue < 0f) ph.floatValue = 0f
        var last = withFrameNanos { it }
        while (playing) {
            withFrameNanos { now ->
                val dt = (now - last) / 1_000_000f
                last = now
                val prev = ph.floatValue
                val next = (prev + dt).coerceAtMost(lengthNow.toFloat())
                groupsNow.forEach { (id, _, _) ->
                    val st = packNow.style(id)
                    if (st.sfx != null && prev <= st.enterDelayMs && next > st.enterDelayMs) StudioEngine.cue(id, st.sfx)
                }
                ph.floatValue = next
                if (next >= lengthNow) playing = false
            }
        }
    }

    // While using the app, Back belongs to the app (leave a chat, close a sheet…).
    BackHandler(enabled = !pass) {
        when {
            showPublish -> showPublish = false
            tool != null -> tool = null
            sel != null -> StudioEngine.select(null)
            else -> StudioEngine.stopEditing()
        }
    }

    fun phSnapped() = StudioTimeline.snap(ph.floatValue.coerceAtLeast(0f))
    fun hit(pos: Offset): StudioEngine.Registered? {
        val t = ph.floatValue
        return regNow.values.filter { shownRect(it, packNow.style(it.id), density, t).contains(pos) }
            .minByOrNull { shownRect(it, packNow.style(it.id), density, t).let { r -> r.width * r.height } }
    }

    Box(Modifier.fillMaxSize().testTag("director_overlay")) {
        // ── Preview gestures: select / move / pinch / twist (keyframe-aware) ──────────────────────────
        if (!pass) {
            Box(
                Modifier.fillMaxSize().pointerInput(density) {
                    var lastTapAt = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        playing = false
                        val hitReg = hit(down.position)
                        val hitId = hitReg?.id
                        if (hitId != selNow) {
                            StudioEngine.select(hitId)
                            if (hitId != null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        selKey = hitReg?.key
                        val hr = hitReg ?: return@awaitEachGesture
                        val id = hr.id
                        val key = hr.key
                        val t = phSnapped()
                        var moved = 0f
                        var began = false
                        var snapX = false; var snapY = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.none { it.pressed }) break
                            val pan = ev.calculatePan(); val zoomBy = ev.calculateZoom(); val rot = ev.calculateRotation()
                            moved += pan.getDistance() + abs(zoomBy - 1f) * 100f + abs(rot)
                            if (moved < slop && ev.changes.size < 2) continue
                            if (!began) { StudioEngine.beginGesture(); began = true }
                            ev.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                            val r = regNow[key] ?: break
                            StudioEngine.editStyle(id, record = false) { s0 ->
                                StudioTimeline.editAt(s0, t, base = { b ->
                                    var s = b.copy(dx = b.dx + pan.x / density, dy = b.dy + pan.y / density, scale = b.scale * zoomBy, rotation = b.rotation + rot)
                                    val screenW = size.width.toFloat(); val screenH = size.height.toFloat()
                                    val cx = r.bounds.center.x + s.dx * density; val cy = r.bounds.center.y + s.dy * density
                                    val nx = abs(cx - screenW / 2f) < 7 * density; val ny = abs(cy - screenH / 2f) < 7 * density
                                    if (nx) s = s.copy(dx = (screenW / 2f - r.bounds.center.x) / density)
                                    if (ny) s = s.copy(dy = (screenH / 2f - r.bounds.center.y) / density)
                                    if (nx && !snapX || ny && !snapY) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    snapX = nx; snapY = ny
                                    if (abs(s.rotation) < 3f) s = s.copy(rotation = 0f)
                                    if (abs(s.scale - 1f) < 0.025f) s = s.copy(scale = 1f)
                                    s
                                }) { k -> k.copy(dx = k.dx + pan.x / density, dy = k.dy + pan.y / density, scale = k.scale * zoomBy, rot = k.rot + rot) }
                            }
                            guideX = snapX; guideY = snapY
                        }
                        guideX = false; guideY = false
                        if (!began) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapAt < 300 && hitId == selNow) {
                                StudioEngine.editStyle(id) { it.copy(dx = 0f, dy = 0f, scale = 1f, rotation = 0f) }
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            lastTapAt = now
                        }
                    }
                },
            )
        }

        // ── Outlines + selection box (hidden while playing so the motion reads clean) ──────────────────
        val phStill by remember { derivedStateOf { if (playing) -1f else ph.floatValue } }
        if (!pass && !playing) {
            val selReg = sel?.let { id -> reg[selKey]?.takeIf { it.id == id } ?: reg.values.firstOrNull { it.id == id } }
            val groupSize = sel?.let { id -> reg.values.count { it.id == id } } ?: 0
            val selStyle = sel?.let { pack.style(it) } ?: ElementStyle()
            val keyRot = StudioTimeline.keyAt(selStyle.keys, phStill).rot
            val box = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
            val pop = remember { Animatable(0f) }
            var lastSel by remember { mutableStateOf<String?>(null) }
            val target = selReg?.let { shownRect(it, selStyle, density, phStill) }
            LaunchedEffect(target, sel) {
                if (target == null) return@LaunchedEffect
                if (sel != lastSel || box.value == Rect.Zero) {
                    val from = if (box.value == Rect.Zero) target.inflate(24 * density) else box.value
                    box.snapTo(from); lastSel = sel; pop.snapTo(0f)
                    coroutineScope {
                        launch { pop.animateTo(1f, spring(0.55f, Spring.StiffnessMediumLow)) }
                        box.animateTo(target, spring(0.78f, Spring.StiffnessMedium))
                    }
                } else box.snapTo(target)
            }
            val dash = rememberInfiniteTransition(label = "dash").animateFloat(0f, 24f, infiniteRepeatable(tween(900), RepeatMode.Restart), label = "d")
            Canvas(Modifier.fillMaxSize()) {
                reg.values.forEach { r ->
                    if (r.key == selReg?.key) return@forEach
                    val st = pack.style(r.id)
                    val rr = shownRect(r, st, density, phStill)
                    if (r.id == sel) {
                        rotate(st.rotation + StudioTimeline.keyAt(st.keys, phStill).rot, pivot = rr.center) {
                            drawRect(p.primary.copy(alpha = 0.08f), rr.topLeft, rr.size)
                            drawRect(p.primary.copy(alpha = 0.75f), rr.topLeft, rr.size, style = Stroke(1.5f * density))
                        }
                    } else drawRect(Color.White.copy(alpha = 0.28f), rr.topLeft, rr.size, style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 7f))))
                }
                if (guideX) drawLine(p.accent, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1.5f * density)
                if (guideY) drawLine(p.accent, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.5f * density)
                if (selReg != null && box.value != Rect.Zero) {
                    val b = box.value
                    rotate(selStyle.rotation + keyRot, pivot = b.center) {
                        drawRect(p.primary.copy(alpha = 0.10f), b.topLeft, b.size)
                        drawRect(p.primary, b.topLeft, b.size, style = Stroke(2f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f), dash.value)))
                        val hs = 9f * density * pop.value
                        listOf(b.topLeft, b.topRight, b.bottomLeft, b.bottomRight).forEach { c ->
                            drawRect(Color.White, Offset(c.x - hs / 2, c.y - hs / 2), Size(hs, hs))
                            drawRect(p.primary, Offset(c.x - hs / 2, c.y - hs / 2), Size(hs, hs), style = Stroke(2f))
                        }
                        val top = Offset(b.center.x, b.top)
                        drawLine(p.primary, top, top - Offset(0f, 26f * density * pop.value), 2f)
                        drawCircle(Color.White, 8f * density * pop.value, top - Offset(0f, 30f * density * pop.value))
                        drawCircle(p.primary, 8f * density * pop.value, top - Offset(0f, 30f * density * pop.value), style = Stroke(2f))
                    }
                }
            }
            // Scale corners + rotate knob (edit the keyframe at the playhead once the element has keys).
            if (selReg != null && box.value != Rect.Zero) {
                val b = box.value
                val rad = Math.toRadians((selStyle.rotation + keyRot).toDouble())
                fun rotated(o: Offset): Offset {
                    val d = o - b.center
                    return b.center + Offset((d.x * cos(rad) - d.y * sin(rad)).toFloat(), (d.x * sin(rad) + d.y * cos(rad)).toFloat())
                }
                val id = selReg.id
                val baseDiag = hypot(selReg.bounds.width, selReg.bounds.height) / 2f
                listOf(b.topLeft, b.topRight, b.bottomLeft, b.bottomRight).forEach { corner ->
                    Handle(rotated(corner), density, "scale") { pos ->
                        val total = (hypot(pos.x - b.center.x, pos.y - b.center.y) / baseDiag).let { s -> if (abs(s - 1f) < 0.03f) 1f else s }
                        StudioEngine.editStyle(id, record = false) { s0 ->
                            StudioTimeline.editAt(s0, phSnapped(), { it.copy(scale = total) }) { k -> k.copy(scale = total / s0.scale.coerceAtLeast(0.05f)) }
                        }
                    }
                }
                Handle(rotated(Offset(b.center.x, b.top - 30f * density)), density, "rotate") { pos ->
                    val ang = Math.toDegrees(atan2((pos.x - b.center.x).toDouble(), -(pos.y - b.center.y).toDouble())).toFloat()
                    val snapped = listOf(0f, 90f, -90f, 180f, -180f).firstOrNull { abs(ang - it) < 4f } ?: ang
                    StudioEngine.editStyle(id, record = false) { s0 ->
                        StudioTimeline.editAt(s0, phSnapped(), { it.copy(rotation = snapped) }) { k -> k.copy(rot = snapped - s0.rotation) }
                    }
                }
                Box(Modifier.offset { IntOffset(b.left.roundToInt(), (b.top - 66f * density).roundToInt().coerceAtLeast(0)) }) {
                    Text(
                        (if (groupSize > 1) "${selReg.label} ×$groupSize" else selReg.label) + " · ${(selStyle.scale * 100).roundToInt()}% · ${selStyle.rotation.roundToInt()}°" +
                            (if (selStyle.keys.isNotEmpty()) " · ◆${selStyle.keys.size}" else ""),
                        style = chip(inkOn(p.primary)),
                        modifier = Modifier.background(p.primary, NotchCutShape(4.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
        }

        // ── Top bar ───────────────────────────────────────────────────────────────────────────────────
        if (!pass) DirTopBar(
            p = p, pass = pass,
            subtitle = when {
                pass -> "Using the app · switch screens, then EDIT"
                sel != null -> groups.firstOrNull { it.first == sel }?.let { (_, l, list) -> if (list.size > 1) "$l ×${list.size} · edits all" else l } ?: (StudioEngine.catalog.value[sel] ?: sel!!)
                else -> (StudioEngine.screens.firstOrNull { it.first == screenNow }?.second ?: "Screen") + " · tap anything · ▦ Screens to switch"
            },
            onClose = { StudioEngine.stopEditing() },
            onPublish = { showPublish = true },
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // ── Bottom dock: transport · timeline or tool sheet · tool bar ────────────────────────────────
        if (pass) {
            DirectorFabButton(p, onPublish = { showPublish = true })
        } else Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(DOCK, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .navigationBarsPadding().padding(top = 6.dp)
                .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }, // the dock isn't the preview
        ) {
            if (!pass) {
                TransportRow(
                    p = p, ph = ph, length = length, playing = playing, collapsed = collapsed,
                    canKey = sel != null, hasKeyHere = sel?.let { StudioTimeline.keyNear(pack.style(it).keys, phStill.coerceAtLeast(0f)) >= 0 } == true,
                    canUndo = canUndo, canRedo = canRedo, zoom = zoom,
                    onPlay = { playing = !playing },
                    onKey = {
                        val id = sel ?: return@TransportRow
                        playing = false; phTouched = true
                        StudioEngine.editStyle(id) { StudioTimeline.toggleKey(it, phSnapped()) }
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onCollapse = { collapsed = !collapsed },
                    onZoom = { zoom = if (zoom >= 4f) 1f else zoom * 2f },
                )
                val sheet = tool
                AnimatedContent(
                    targetState = if (sheet != null) sheet.name else if (collapsed) "collapsed" else "timeline",
                    transitionSpec = { (fadeIn(tween(180)) + slideInVertically(spring(0.85f, Spring.StiffnessMediumLow)) { it / 5 }) togetherWith fadeOut(tween(90)) },
                    label = "dock",
                ) { mode ->
                    when (mode) {
                        "timeline" -> TimelinePanel(
                            p = p, pack = pack, groups = groups, sel = sel, ph = ph, length = length, zoom = zoom, screenSpec = screenSpec,
                            onScrub = { t -> playing = false; phTouched = true; ph.floatValue = t.coerceIn(0f, length.toFloat()) },
                            onSelect = { id -> StudioEngine.select(id); selKey = null },
                            onTool = { tool = it },
                            haptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        )
                        "collapsed" -> Spacer(Modifier.height(2.dp))
                        else -> ToolSheet(DirTool.valueOf(mode), p, pack, reg, sel, ph, onDone = { tool = null })
                    }
                }
            }
            ToolBar(p, pass, tool) { t -> tool = if (tool == t) null else t }
        }

        if (showPublish) PublishDialog(p) { showPublish = false }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════ screens

/** ⚑ LANDMARK: Director Screens tool. Jump to any tab and keep editing, or hand the touch back to the app. */
@Composable
private fun ScreensSheet(p: AbsPalette, onDone: () -> Unit) {
    val current by StudioEngine.screen.collectAsState()
    Text("Open a screen to edit it. Your edits on every screen are kept and PUBLISH sends them all.", style = hint())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioEngine.screens.forEach { (name, label) ->
            val on = name == current
            Box(
                Modifier.weight(1f).background(if (on) p.primary else Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    .clickable { StudioEngine.jumpTo(name); onDone() }.padding(vertical = 12.dp).testTag("dir_screen_$name"),
                contentAlignment = Alignment.Center,
            ) { Text(label, style = chip(if (on) inkOn(p.primary) else Color.White).copy(fontSize = 12.sp), maxLines = 1) }
        }
    }
    Box(
        Modifier.fillMaxWidth().border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
            .clickable { onDone(); StudioEngine.hide() }.padding(vertical = 11.dp).testTag("dir_use_app"),
        contentAlignment = Alignment.Center,
    ) { Text("◐ Hide Director (use the app · small ✎ icon brings it back)", style = chip(Color.White).copy(fontSize = 11.5.sp)) }
}

/**
 * ⚑ LANDMARK Director hide (v-2:2): the only thing drawn while the Director is hidden. 40 dp glass button
 * with the wand glyph and a theme ring; red dot = unpublished edits. Drag anywhere → snaps to the nearest
 * edge (clear of system bars + the app dock), position saved; fades to 45 % after 3 s; tap = Director back
 * on this screen; long-press = Screens · Publish… · Exit. Sibling overlay (never wraps a WebView).
 */
@Composable
private fun DirectorFabButton(p: AbsPalette, onPublish: () -> Unit) {
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    var touchTick by remember { mutableIntStateOf(0) }
    var dim by remember { mutableStateOf(false) }
    LaunchedEffect(touchTick) { dim = false; kotlinx.coroutines.delay(3000); dim = true }
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (dim && !menu) 0.45f else 1f, tween(260), label = "fabA")
    val dirty = remember(touchTick) { StudioEngine.hasUnpublishedEdits() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val size = 40f * density; val margin = 10f * density
        val topInset = 44f * density; val bottomInset = 120f * density // status bar · nav bar + app dock
        val start = remember(w, h) {
            val (fx, fy) = StudioEngine.fabPosition()
            val f = DirectorFab.fromFraction(fx, fy, w, h)
            DirectorFab.snap(f.x, f.y, size, w, h, topInset, bottomInset, margin)
        }
        val pos = remember(w, h) { Animatable(Offset(start.x, start.y), Offset.VectorConverter) }
        val scope = rememberCoroutineScope()
        Box(
            Modifier
                .offset { IntOffset(pos.value.x.roundToInt(), pos.value.y.roundToInt()) }
                .size(40.dp)
                .graphicsLayer { this.alpha = alpha }
                .background(Color(0xCC15151F), CircleShape)
                .border(1.5.dp, p.primary.copy(alpha = 0.85f), CircleShape)
                .pointerInput(w, h) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        touchTick++
                        val downAt = System.currentTimeMillis()
                        var moved = 0f
                        var longFired = false
                        while (true) {
                            // A finger held still sends no events, so wait with a timeout to fire the long-press.
                            val waitLong = !longFired && moved <= 8f * density
                            val ev = if (waitLong) {
                                withTimeoutOrNull((480L - (System.currentTimeMillis() - downAt)).coerceAtLeast(1L)) { awaitPointerEvent() }
                            } else awaitPointerEvent()
                            if (ev == null) {
                                longFired = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menu = true
                                continue
                            }
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            val d = ch.positionChange()
                            moved += d.getDistance()
                            if (moved > 8f * density) {
                                ch.consume()
                                scope.launch { pos.snapTo(Offset((pos.value.x + d.x).coerceIn(0f, w - size), (pos.value.y + d.y).coerceIn(0f, h - size))) }
                            } else if (!longFired && System.currentTimeMillis() - downAt > 480) {
                                longFired = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menu = true
                            }
                        }
                        if (moved > 8f * density) {
                            val t = DirectorFab.snap(pos.value.x, pos.value.y, size, w, h, topInset, bottomInset, margin)
                            scope.launch { pos.animateTo(Offset(t.x, t.y), spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
                            val (fx, fy) = DirectorFab.toFraction(t, w, h)
                            StudioEngine.saveFabPosition(fx, fy)
                        } else if (!longFired) {
                            StudioEngine.show()
                        }
                        touchTick++
                    }
                }
                .testTag("dir_fab"),
            contentAlignment = Alignment.Center,
        ) {
            Text("✎", style = TextStyle(fontSize = 17.sp, color = Color.White))
            if (dirty) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(8.dp).background(Color(0xFFFF3B3B), CircleShape))
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false; touchTick++ }) {
                StudioEngine.screens.forEach { (name, label) ->
                    DropdownMenuItem(text = { Text("▦ $label") }, onClick = { menu = false; StudioEngine.jumpTo(name) })
                }
                DropdownMenuItem(text = { Text("⇪ Publish…") }, onClick = { menu = false; onPublish() })
                DropdownMenuItem(text = { Text("✕ Exit Director") }, onClick = { menu = false; StudioEngine.stopEditing() })
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════ top bar

@Composable
private fun DirTopBar(p: AbsPalette, pass: Boolean, subtitle: String, onClose: () -> Unit, onPublish: () -> Unit, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    val blink = rememberInfiniteTransition(label = "rec").animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "b")
    Row(
        modifier.statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp).fillMaxWidth()
            .background(DOCK, RoundedCornerShape(16.dp)).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopBtn("✕", true, p, "dir_close", onClose)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text("ABSOLUTION DIRECTOR", style = chip(Color.White).copy(fontSize = 11.5.sp, letterSpacing = 1.4.sp), maxLines = 1)
            Text(subtitle, style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 10.sp, color = Color.White.copy(alpha = 0.65f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            Row(
                Modifier.background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)).clickable { menu = true }
                    .padding(horizontal = 10.dp, vertical = 7.dp).testTag("dir_live_menu"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).graphicsLayer { alpha = blink.value }.background(Color(0xFFFF3B3B), CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(if (pass) "APP ▾" else "LIVE ▾", style = chip(Color.White))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(if (pass) "✎ Back to editing" else "◐ Hide Director") },
                    onClick = { menu = false; if (pass) StudioEngine.show() else StudioEngine.hide() },
                )
                DropdownMenuItem(text = { Text("▶ Preview the welcome intro") }, onClick = { menu = false; StudioEngine.previewWelcome(true) })
                DropdownMenuItem(text = { Text("⟲ Revert to the published design") }, onClick = { menu = false; StudioEngine.revertToPublished() })
                DropdownMenuItem(text = { Text("✕ Reset every element (undoable)") }, onClick = { menu = false; StudioEngine.resetAll() })
            }
        }
        Spacer(Modifier.width(6.dp))
        // ◐ Hide: the whole Director disappears, leaving a small ✎ icon.
        TopBtn("◐", true, p, "dir_hide") { StudioEngine.hide() }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.background(p.primary, RoundedCornerShape(14.dp)).clickable(onClick = onPublish)
                .padding(horizontal = 12.dp, vertical = 7.dp).testTag("dir_publish"),
        ) { Text("PUBLISH", style = chip(inkOn(p.primary))) }
    }
}

@Composable
private fun PublishDialog(p: AbsPalette, onDismiss: () -> Unit) {
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Color(0xFF111118),
        title = { Text("Publish design", style = chip(Color.White).copy(fontSize = 15.sp)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Every user gets this design (placement, animation, keyframes, sounds, theme) on their next launch. Until then only you see it.",
                    style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f)),
                )
                OutlinedTextField(
                    value = note, onValueChange = { note = it.take(120) }, singleLine = true, label = { Text("Release note (optional)") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.primary, focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                    modifier = Modifier.fillMaxWidth().testTag("dir_publish_note"),
                )
                status?.let { Text(it, style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 11.sp, color = p.accent)) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (busy) return@TextButton
                    busy = true
                    scope.launch {
                        val err = StudioEngine.publish(note.trim())
                        status = err?.let { "Publish failed: $it" } ?: "Published ✓ every user gets this design on next launch"
                        busy = false
                    }
                },
                modifier = Modifier.testTag("dir_publish_confirm"),
            ) { Text(if (busy) "Publishing…" else "PUBLISH", color = p.primary) }
        },
        dismissButton = { TextButton(onClick = { if (!busy) onDismiss() }) { Text("Close", color = Color.White) } },
    )
}

// ═══════════════════════════════════════════════════════════════════════════════════ transport

@Composable
private fun TransportRow(
    p: AbsPalette, ph: MutableFloatState, length: Int, playing: Boolean, collapsed: Boolean, canKey: Boolean, hasKeyHere: Boolean,
    canUndo: Boolean, canRedo: Boolean, zoom: Float,
    onPlay: () -> Unit, onKey: () -> Unit, onCollapse: () -> Unit, onZoom: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Timecode(ph, length) }
        TopBtn(if (playing) "❚❚" else "▶", true, p, "dir_play", onPlay)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clickable(enabled = canKey, onClick = onKey).testTag("dir_keyframe"),
                contentAlignment = Alignment.Center,
            ) { Text(if (hasKeyHere) "◆" else "◇+", style = TextStyle(fontSize = 15.sp, color = if (!canKey) Color.White.copy(alpha = 0.3f) else if (hasKeyHere) p.accent else Color.White)) }
            TopBtn("↶", canUndo, p, "dir_undo") { StudioEngine.undo() }
            TopBtn("↷", canRedo, p, "dir_redo") { StudioEngine.redo() }
            Box(Modifier.size(34.dp).clickable(onClick = onZoom).testTag("dir_zoom"), contentAlignment = Alignment.Center) {
                Text("${zoom.roundToInt()}×", style = chip(Color.White.copy(alpha = 0.8f)))
            }
            TopBtn(if (collapsed) "⌃" else "⌄", true, p, "dir_collapse", onCollapse)
        }
    }
}

/** Only this text recomposes per frame while playing. */
@Composable
private fun Timecode(ph: MutableFloatState, length: Int) {
    val now by remember { derivedStateOf { (ph.floatValue.coerceAtLeast(0f) / 10f).toInt() * 10 } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(StudioTimeline.timecode(now.coerceAtMost(length)), style = chip(Color.White).copy(fontSize = 12.sp))
        Text(" / ${StudioTimeline.timecode(length)}", style = chip(Color.White.copy(alpha = 0.45f)).copy(fontSize = 11.sp))
    }
}

// ═══════════════════════════════════════════════════════════════════════════════════ timeline

private enum class Drag { NONE, MOVE, TRIM_L, TRIM_R, KEY }

@Composable
private fun TimelinePanel(
    p: AbsPalette, pack: StudioPack, groups: List<Triple<String, String, List<StudioEngine.Registered>>>, sel: String?,
    ph: MutableFloatState, length: Int, zoom: Float, screenSpec: TransitionSpec,
    onScrub: (Float) -> Unit, onSelect: (String) -> Unit, onTool: (DirTool) -> Unit, haptic: () -> Unit,
) {
    val hs = rememberScrollState()
    val tm = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("dir_timeline")) {
        val d = LocalDensity.current
        val pad = with(d) { 10.dp.toPx() }
        val areaPx = with(d) { (maxWidth - LABEL_W).toPx() }
        // Fit to width, but never below 160 dp per second so short clips stay grabbable (then it scrolls, like CapCut).
        val minPxPerMs = with(d) { 0.16.dp.toPx() }
        val pxPerMs = maxOf((areaPx - 2 * pad) / length.coerceAtLeast(1), minPxPerMs) * zoom
        val contentW = with(d) { (length * pxPerMs + 2 * pad).toDp() }
        Column {
            // Ruler: tap / drag to move the playhead.
            Row {
                Box(Modifier.width(LABEL_W).height(RULER_H).padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
                    Text("TRACKS", style = chip(Color.White.copy(alpha = 0.4f)).copy(fontSize = 9.sp))
                }
                Box(Modifier.weight(1f).horizontalScroll(hs)) {
                    Canvas(
                        Modifier.width(contentW).height(RULER_H).testTag("dir_ruler").pointerInput(pxPerMs) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                onScrub((down.position.x - pad) / pxPerMs)
                                down.consume()
                                while (true) {
                                    val ev = awaitPointerEvent(); val ch = ev.changes.first()
                                    if (!ch.pressed) break
                                    ch.consume(); onScrub((ch.position.x - pad) / pxPerMs)
                                }
                            }
                        },
                    ) {
                        val minor = if (pxPerMs * 100f >= 7f * density) 100 else 250
                        var t = 0
                        while (t <= length) {
                            val x = pad + t * pxPerMs
                            val major = t % 500 == 0
                            drawLine(Color.White.copy(alpha = if (major) 0.5f else 0.22f), Offset(x, size.height - (if (major) 9f else 5f) * density), Offset(x, size.height), 1f * density)
                            if (major) label(tm, if (t % 1000 == 0) "${t / 1000}s" else "", Offset(x + 3 * density, 1 * density), chip(Color.White.copy(alpha = 0.55f)).copy(fontSize = 9.sp), 40f * density)
                            t += minor
                        }
                        playhead(p, pad + ph.floatValue.coerceAtLeast(0f) * pxPerMs, head = true)
                    }
                }
            }
            Column(Modifier.heightIn(max = 236.dp).verticalScroll(rememberScrollState())) {
                // Screen transition (Transition Studio · Tab switch). Trim the right edge to change its length.
                TrackRow(p, "SCREEN", "tab switch", false, onLabel = { onTool(DirTool.TRANSITIONS) }) {
                    ScreenTrack(p, tm, screenSpec, hs, contentW, pad, pxPerMs, ph, onTool, onScrub)
                }
                groups.forEach { (id, label, list) ->
                    val s = pack.style(id)
                    TrackRow(p, label, if (list.size > 1) "×${list.size}" else (if (list.first().text) "text" else ""), id == sel, onLabel = { onSelect(id) }) {
                        ElementTrack(p, tm, id, s, id == sel, hs, contentW, pad, pxPerMs, length, ph, onScrub, onSelect, haptic)
                    }
                }
                TrackRow(p, "SOUND", "on enter", false, onLabel = { onTool(DirTool.SOUND) }) {
                    SoundTrack(p, tm, groups.map { it.first to pack.style(it.first) }, hs, contentW, pad, pxPerMs, ph, onSelect, onTool)
                }
                Row(
                    Modifier.fillMaxWidth().clickable { onTool(DirTool.LAYERS) }.padding(horizontal = 10.dp, vertical = 9.dp).testTag("dir_add_element"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("+ ADD ELEMENT", style = chip(p.primary))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (groups.isEmpty()) "No editable elements on this screen · switch screens from LIVE ▾" else "elements on other screens are in Layers",
                        style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 10.sp, color = Color.White.copy(alpha = 0.5f)), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackRow(p: AbsPalette, label: String, sub: String, selected: Boolean, onLabel: () -> Unit, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(TRACK_H), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.width(LABEL_W).height(TRACK_H).clickable(onClick = onLabel)
                .background(if (selected) p.primary.copy(alpha = 0.16f) else Color.Transparent)
                .padding(start = 10.dp, end = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(label.uppercase(), style = chip(if (selected) p.primary else Color.White).copy(fontSize = 9.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 8.5.sp, color = Color.White.copy(alpha = 0.45f)), maxLines = 1)
        }
        Box(Modifier.weight(1f).height(TRACK_H)) { content() }
    }
}

@Composable
private fun ElementTrack(
    p: AbsPalette, tm: TextMeasurer, id: String, s: ElementStyle, selected: Boolean, hs: ScrollState, contentW: androidx.compose.ui.unit.Dp,
    pad: Float, pxPerMs: Float, length: Int, ph: MutableFloatState, onScrub: (Float) -> Unit, onSelect: (String) -> Unit, haptic: () -> Unit,
) {
    val sNow by rememberUpdatedState(s)
    val clipColor = if (s.textFx != null) p.accent2 else p.primary
    Box(Modifier.fillMaxSize().horizontalScroll(hs)) {
        Canvas(
            Modifier.width(contentW).fillMaxSize().testTag("track_$id").pointerInput(id, pxPerMs) {
                val edge = 14.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val s0 = sNow
                    val x = down.position.x
                    val tAt = (x - pad) / pxPerMs
                    onSelect(id)
                    val keyIdx = s0.keys.indexOfFirst { abs(pad + it.t * pxPerMs - x) < 12.dp.toPx() && abs(down.position.y - size.height / 2f) < 12.dp.toPx() }
                    val hasClip = s0.enter != EnterFx.NONE
                    val l = pad + s0.enterDelayMs * pxPerMs; val r = pad + (s0.enterDelayMs + s0.enterMs) * pxPerMs
                    // Short clips: trim zones shrink so the middle third always moves the clip.
                    val e = minOf(edge, (r - l) / 3f)
                    val mode = when {
                        keyIdx >= 0 -> Drag.KEY
                        hasClip && abs(x - r) < e -> Drag.TRIM_R
                        hasClip && abs(x - l) < e -> Drag.TRIM_L
                        hasClip && x in l..r -> Drag.MOVE
                        else -> Drag.NONE
                    }
                    if (mode == Drag.NONE) {
                        // Empty track: a tap moves the playhead; a drag scrolls the timeline (not consumed).
                        if (waitForUpOrCancellation() != null) onScrub(tAt)
                        return@awaitEachGesture
                    }
                    down.consume()
                    val dragged = dragX(down, viewConfiguration.touchSlop) { dx, first ->
                        if (first) { StudioEngine.beginGesture(); haptic() }
                        val dMs = dx / pxPerMs
                        StudioEngine.editStyle(id, record = false) {
                            when (mode) {
                                Drag.MOVE -> StudioTimeline.moveClip(s0, s0.enterDelayMs + dMs)
                                Drag.TRIM_L -> StudioTimeline.trimStart(s0, s0.enterDelayMs + dMs)
                                Drag.TRIM_R -> StudioTimeline.trimEnd(s0, s0.enterMs + dMs)
                                Drag.KEY -> StudioTimeline.moveKey(s0, keyIdx, s0.keys[keyIdx].t + dMs)
                                Drag.NONE -> it
                            }
                        }
                        val now = StudioEngine.style(id)
                        onScrub(
                            when (mode) {
                                Drag.TRIM_L -> now.enterDelayMs.toFloat()
                                Drag.KEY -> StudioTimeline.snap(s0.keys[keyIdx].t + dMs).toFloat()
                                else -> (now.enterDelayMs + now.enterMs).toFloat()
                            },
                        )
                    }
                    if (!dragged) onScrub(if (mode == Drag.KEY) s0.keys[keyIdx].t.toFloat() else tAt)
                }
            },
        ) {
            val h = size.height
            val top = 5f * density; val bh = h - 10f * density
            // Lane
            drawRoundRect(Color.White.copy(alpha = if (selected) 0.07f else 0.035f), Offset(pad, top), Size(length * pxPerMs, bh), CornerRadius(6f * density))
            val clipEnd = if (s.enter == EnterFx.NONE) 0f else (s.enterDelayMs + s.enterMs).toFloat()
            // Idle loop: hatched from the end of IN to the end of the timeline.
            if (s.idle != IdleFx.NONE) {
                val lx = pad + clipEnd * pxPerMs; val rx = pad + length * pxPerMs
                if (rx - lx > 2f) {
                    clipRect(lx, top, rx, top + bh) {
                        drawRect(p.accent.copy(alpha = 0.10f), Offset(lx, top), Size(rx - lx, bh))
                        var x = lx - bh
                        while (x < rx) { drawLine(p.accent.copy(alpha = 0.35f), Offset(x, top + bh), Offset(x + bh, top), 1.2f * density); x += 7f * density }
                    }
                    label(tm, "∞ ${s.idle.label.uppercase()}", Offset(lx + 6f * density, top + bh / 2f - 6.5f * density), chip(p.accent).copy(fontSize = 9.sp), rx - lx - 8f * density)
                }
            }
            // IN clip with trim handles.
            if (s.enter != EnterFx.NONE) {
                val lx = pad + s.enterDelayMs * pxPerMs; val w = (s.enterMs * pxPerMs).coerceAtLeast(4f)
                drawRoundRect(clipColor.copy(alpha = if (selected) 0.95f else 0.7f), Offset(lx, top), Size(w, bh), CornerRadius(6f * density))
                if (selected) {
                    drawRoundRect(Color.White, Offset(lx, top), Size(w, bh), CornerRadius(6f * density), style = Stroke(1.5f * density))
                    val hw = 5f * density
                    drawRoundRect(Color.White, Offset(lx - hw / 2, top + bh * 0.2f), Size(hw, bh * 0.6f), CornerRadius(2f * density))
                    drawRoundRect(Color.White, Offset(lx + w - hw / 2, top + bh * 0.2f), Size(hw, bh * 0.6f), CornerRadius(2f * density))
                }
                val txt = s.enter.label.uppercase() + (s.textFx?.let { " · ${it.label.uppercase()}" } ?: "") + " · ${s.enterMs}ms"
                label(tm, txt, Offset(lx + 7f * density, top + bh / 2f - 6.5f * density), chip(inkOn(clipColor)).copy(fontSize = 9.sp), w - 12f * density)
            } else if (s.textFx != null) {
                label(tm, "T · ${s.textFx.label.uppercase()}", Offset(pad + 6f * density, top + bh / 2f - 6.5f * density), chip(p.accent2).copy(fontSize = 9.sp), 200f * density)
            } else if (selected) {
                label(tm, "+ add IN animation in Animation", Offset(pad + 6f * density, top + bh / 2f - 6.5f * density), chip(Color.White.copy(alpha = 0.45f)).copy(fontSize = 9.sp), 260f * density)
            }
            // Effects badge (glow) and sound marker.
            if (s.glow > 0f) drawCircle(p.accent2, 3.5f * density, Offset(pad + length * pxPerMs - 8f * density, top + 7f * density))
            if (s.sfx != null) drawCircle(Color(0xFFFFD34D), 3f * density, Offset(pad + s.enterDelayMs * pxPerMs, top + bh - 3f * density))
            // Keyframes + the motion path between them.
            if (s.keys.size > 1) drawLine(Color.White.copy(alpha = 0.5f), Offset(pad + s.keys.first().t * pxPerMs, h / 2f), Offset(pad + s.keys.last().t * pxPerMs, h / 2f), 1.5f * density)
            s.keys.forEach { k ->
                val c = Offset(pad + k.t * pxPerMs, h / 2f)
                diamond(c, 6f * density, Color.White)
                diamond(c, 4f * density, p.accent)
            }
            playhead(p, pad + ph.floatValue.coerceAtLeast(0f) * pxPerMs, head = false)
        }
    }
}

@Composable
private fun ScreenTrack(
    p: AbsPalette, tm: TextMeasurer, spec: TransitionSpec, hs: ScrollState, contentW: androidx.compose.ui.unit.Dp, pad: Float, pxPerMs: Float,
    ph: MutableFloatState, onTool: (DirTool) -> Unit, onScrub: (Float) -> Unit,
) {
    val specNow by rememberUpdatedState(spec)
    Box(Modifier.fillMaxSize().horizontalScroll(hs)) {
        Canvas(
            Modifier.width(contentW).fillMaxSize().testTag("track_screen").pointerInput(pxPerMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val s0 = specNow
                    val r = pad + s0.durationMs * pxPerMs
                    if (abs(down.position.x - r) < 16.dp.toPx()) {
                        down.consume()
                        val dragged = dragX(down, viewConfiguration.touchSlop) { dx, _ ->
                            val ms = StudioTimeline.snap(s0.durationMs + dx / pxPerMs, 10).coerceIn(80, 2500)
                            TransitionEngine.update(Moment.TAB, persist = false) { it.copy(durationMs = ms) }
                            onScrub(ms.toFloat())
                        }
                        if (dragged) TransitionEngine.update(Moment.TAB, persist = true) { it } else onTool(DirTool.TRANSITIONS)
                    } else if (waitForUpOrCancellation() != null) {
                        if (down.position.x < r) onTool(DirTool.TRANSITIONS) else onScrub((down.position.x - pad) / pxPerMs)
                    }
                }
            },
        ) {
            val top = 5f * density; val bh = size.height - 10f * density
            val w = (spec.durationMs * pxPerMs).coerceAtLeast(4f)
            drawRoundRect(p.accent.copy(alpha = 0.85f), Offset(pad, top), Size(w, bh), CornerRadius(6f * density))
            val hw = 5f * density
            drawRoundRect(Color.White, Offset(pad + w - hw / 2, top + bh * 0.2f), Size(hw, bh * 0.6f), CornerRadius(2f * density))
            label(tm, "${spec.kind.label.uppercase()} · ${spec.durationMs}ms", Offset(pad + 7f * density, top + bh / 2f - 6.5f * density), chip(inkOn(p.accent)).copy(fontSize = 9.sp), w - 12f * density)
            playhead(p, pad + ph.floatValue.coerceAtLeast(0f) * pxPerMs, head = false)
        }
    }
}

@Composable
private fun SoundTrack(
    p: AbsPalette, tm: TextMeasurer, styles: List<Pair<String, ElementStyle>>, hs: ScrollState, contentW: androidx.compose.ui.unit.Dp, pad: Float, pxPerMs: Float,
    ph: MutableFloatState, onSelect: (String) -> Unit, onTool: (DirTool) -> Unit,
) {
    val cues = styles.filter { it.second.sfx != null }
    val cuesNow by rememberUpdatedState(cues)
    val gold = Color(0xFFFFD34D)
    Box(Modifier.fillMaxSize().horizontalScroll(hs)) {
        Canvas(
            Modifier.width(contentW).fillMaxSize().testTag("track_sound").pointerInput(pxPerMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (waitForUpOrCancellation() == null) return@awaitEachGesture
                    val hitCue = cuesNow.firstOrNull { (_, s) -> down.position.x in (pad + s.enterDelayMs * pxPerMs - 6.dp.toPx())..(pad + s.enterDelayMs * pxPerMs + 84.dp.toPx()) }
                    hitCue?.let { onSelect(it.first) }
                    onTool(DirTool.SOUND)
                }
            },
        ) {
            val top = 5f * density; val bh = size.height - 10f * density
            if (cues.isEmpty()) label(tm, "No sounds · tap to add one to the selected element", Offset(pad + 4f * density, top + bh / 2f - 6.5f * density), chip(Color.White.copy(alpha = 0.35f)).copy(fontSize = 9.sp), size.width - pad * 2)
            cues.forEachIndexed { i, (_, s) ->
                val x = pad + s.enterDelayMs * pxPerMs
                val y = top + (i % 2) * 3f * density
                // A little waveform block per cue.
                val w = 80f * density
                drawRoundRect(gold.copy(alpha = 0.22f), Offset(x, y), Size(w, bh - 3f * density), CornerRadius(5f * density))
                var bx = x + 4f * density; var n = 0
                while (bx < x + 26f * density) {
                    val a = (4f + 7f * abs(sin((n + i) * 1.7f))) * density
                    drawLine(gold, Offset(bx, y + bh / 2f - a / 2f), Offset(bx, y + bh / 2f + a / 2f), 1.6f * density); bx += 3.5f * density; n++
                }
                label(tm, sfxLabel(s.sfx!!).uppercase(), Offset(x + 29f * density, y + bh / 2f - 7f * density), chip(gold).copy(fontSize = 8.5.sp), w - 32f * density)
            }
            playhead(p, pad + ph.floatValue.coerceAtLeast(0f) * pxPerMs, head = false)
        }
    }
}

/** Follows a horizontal drag after touch slop; [onDx] gets the total dx (and true on the first move). @return whether it dragged. */
private suspend fun AwaitPointerEventScope.dragX(down: PointerInputChange, slop: Float, onDx: (Float, Boolean) -> Unit): Boolean {
    var began = false
    while (true) {
        val ev = awaitPointerEvent()
        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
        if (!ch.pressed) break
        val dx = ch.position.x - down.position.x
        if (!began && abs(dx) < slop) continue
        ch.consume()
        onDx(dx, !began)
        began = true
    }
    return began
}

private fun DrawScope.playhead(p: AbsPalette, x: Float, head: Boolean) {
    drawLine(Color.White, Offset(x, if (head) size.height * 0.35f else 0f), Offset(x, size.height), 1.6f * density)
    if (head) {
        val w = 6f * density
        val path = Path().apply { moveTo(x - w, 0f); lineTo(x + w, 0f); lineTo(x + w, size.height * 0.3f); lineTo(x, size.height * 0.5f); lineTo(x - w, size.height * 0.3f); close() }
        drawPath(path, Color.White)
    }
}

private fun DrawScope.diamond(c: Offset, r: Float, color: Color) {
    val path = Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close() }
    drawPath(path, color)
}

/** Single-line label clipped to [maxW] (skips when there's no room, so drawText never gets a negative width). */
private fun DrawScope.label(tm: TextMeasurer, text: String, at: Offset, style: TextStyle, maxW: Float) {
    if (text.isEmpty() || maxW < 14f * density || at.x >= size.width) return
    val w = minOf(maxW, size.width - at.x)
    if (w < 14f * density) return
    drawText(tm, text, at, style, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false, size = Size(w, 16f * density))
}

// ═══════════════════════════════════════════════════════════════════════════════════ tool bar + sheets

@Composable
private fun ToolBar(p: AbsPalette, pass: Boolean, tool: DirTool?, onTool: (DirTool) -> Unit) {
    if (pass) {
        Box(Modifier.fillMaxWidth().padding(10.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.background(p.primary, RoundedCornerShape(22.dp)).clickable { StudioEngine.setPassThrough(false) }
                    .padding(horizontal = 22.dp, vertical = 11.dp).testTag("dir_edit"),
            ) { Text("✎ BACK TO EDITING", style = chip(inkOn(p.primary)).copy(fontSize = 12.sp)) }
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        DirTool.entries.forEach { t ->
            val on = tool == t
            Column(
                Modifier.width(62.dp).background(if (on) p.primary.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { onTool(t) }.padding(vertical = 6.dp).testTag("tool_${t.name}"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(t.glyph, style = TextStyle(fontSize = 17.sp, color = if (on) p.primary else Color.White))
                Text(t.label, style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 9.5.sp, color = if (on) p.primary else Color.White.copy(alpha = 0.75f)), maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolSheet(
    tool: DirTool, p: AbsPalette, pack: StudioPack, reg: Map<String, StudioEngine.Registered>, sel: String?, ph: MutableFloatState, onDone: () -> Unit,
) {
    val needsSel = tool !in setOf(DirTool.SCREENS, DirTool.LAYERS, DirTool.THEME, DirTool.TRANSITIONS)
    val label = sel?.let { id -> reg.values.firstOrNull { it.id == id }?.label ?: StudioEngine.catalog.value[id] ?: id }
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp).testTag("dir_sheet_${tool.name}")) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tool.label.uppercase(), style = chip(p.primary).copy(fontSize = 12.sp, letterSpacing = 1.2.sp))
            if (needsSel && label != null) Text("  ·  $label", style = chip(Color.White.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            else Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(32.dp).background(Color.White.copy(alpha = 0.1f), CircleShape).clickable(onClick = onDone).testTag("dir_sheet_done"),
                contentAlignment = Alignment.Center,
            ) { Text("✓", style = TextStyle(fontSize = 15.sp, color = Color.White)) }
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val id = sel
            if (needsSel && id == null) {
                Text("Tap an element on the preview, or its track, to edit it.", style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f)))
                return@Column
            }
            val s = id?.let { pack.style(it) } ?: ElementStyle()
            when (tool) {
                DirTool.SCREENS -> ScreensSheet(p, onDone)
                DirTool.EDIT -> MovePanel(id!!, s, p)
                DirTool.ANIMATION -> AnimationSheet(id!!, s, p, ph)
                DirTool.TEXT -> TextPanel(id!!, s, p, reg.values.any { it.id == id && it.text })
                DirTool.EFFECTS -> StylePanel(id!!, s, p)
                DirTool.SOUND -> SoundSheet(id!!, s, p)
                DirTool.LAYERS -> LayersPanel(reg, pack, sel, p)
                DirTool.THEME -> ThemeColorsPanel(pack.theme, p)
                DirTool.TRANSITIONS -> TransitionStudio(reducedMotion = false)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnimationSheet(id: String, s: ElementStyle, p: AbsPalette, ph: MutableFloatState) {
    var tab by remember { mutableIntStateOf(0) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("IN", "LOOP", "TOUCH", "KEYFRAMES").forEachIndexed { i, t -> Pick(t, tab == i, p) { tab = i } }
    }
    when (tab) {
        0 -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EnterFx.entries.forEach { e -> Pick(e.label, s.enter == e, p) { StudioEngine.editStyle(id) { it.copy(enter = e) }; StudioEngine.replay() } }
            }
            if (s.enter != EnterFx.NONE) {
                EditSlider("DURATION", "${s.enterMs} ms", s.enterMs.toFloat(), 80f..2500f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(enterMs = (v / 10).roundToInt() * 10) } }
                EditSlider("START", "${s.enterDelayMs} ms", s.enterDelayMs.toFloat(), 0f..3000f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(enterDelayMs = (v / 10).roundToInt() * 10) } }
                Text("EASING", style = chip(Color.White.copy(alpha = 0.7f)))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CurvePreset.entries.forEach { c -> Pick(c.label, s.enterCurve == c, p) { StudioEngine.editStyle(id) { it.copy(enterCurve = c) }; StudioEngine.replay() } }
                }
                Text("Tip: drag the clip on its track to move it, drag its edges to trim.", style = hint())
            }
        }
        1 -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                IdleFx.entries.forEach { e -> Pick(e.label, s.idle == e, p) { StudioEngine.editStyle(id) { it.copy(idle = e) }; StudioEngine.replay() } }
            }
            if (s.idle != IdleFx.NONE) {
                EditSlider("AMOUNT", "${(s.idleAmount * 100).roundToInt()}%", s.idleAmount, 0f..1f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(idleAmount = v) } }
                EditSlider("PERIOD", "${s.idlePeriodMs} ms", s.idlePeriodMs.toFloat(), 300f..6000f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(idlePeriodMs = (v / 50).roundToInt() * 50) } }
            }
        }
        2 -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PressFx.entries.forEach { e -> Pick(e.label, s.press == e, p) { StudioEngine.editStyle(id) { it.copy(press = e) } } }
            }
            Text("Touch feedback plays in the app; it's paused while the Director is open.", style = hint())
        }
        else -> KeyframesTab(id, s, p, ph)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyframesTab(id: String, s: ElementStyle, p: AbsPalette, ph: MutableFloatState) {
    val at by remember { derivedStateOf { StudioTimeline.snap(ph.floatValue.coerceAtLeast(0f)) } }
    val here = StudioTimeline.keyNear(s.keys, at.toFloat())
    Text(
        "Keyframes animate placement over time. Add one, move the playhead, then drag, pinch or twist the element on the preview: a new keyframe is made there.",
        style = hint(),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pick(if (here >= 0) "◆ REMOVE AT ${StudioTimeline.timecode(at)}" else "◇ ADD AT ${StudioTimeline.timecode(at)}", here >= 0, p) {
            StudioEngine.editStyle(id) { StudioTimeline.toggleKey(it, at) }
        }
        if (s.keys.isNotEmpty()) Pick("CLEAR ALL", false, p) { StudioEngine.editStyle(id) { it.copy(keys = emptyList()) } }
        if (s.keys.size >= 2) Pick("▶ PLAY", false, p) { StudioEngine.replay() }
    }
    s.keys.forEachIndexed { i, k ->
        Row(
            Modifier.fillMaxWidth().background(if (i == here) p.primary.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f), NotchCutShape(5.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("◆ ${StudioTimeline.timecode(k.t)}", style = chip(p.accent), modifier = Modifier.width(84.dp))
            Text(
                "x ${k.dx.roundToInt()}  y ${k.dy.roundToInt()}  ${(k.scale * 100).roundToInt()}%  ${k.rot.roundToInt()}°  α ${(k.alpha * 100).roundToInt()}%",
                style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 10.sp, color = Color.White.copy(alpha = 0.8f)), modifier = Modifier.weight(1f), maxLines = 1,
            )
            Text("GO", style = chip(Color.White), modifier = Modifier.clickable { ph.floatValue = k.t.toFloat() }.padding(6.dp))
            Text("✕", style = chip(Color.White), modifier = Modifier.clickable { StudioEngine.editStyle(id) { StudioTimeline.removeKey(it, i) } }.padding(6.dp))
        }
    }
    if (here >= 0) {
        val k = s.keys[here]
        EditSlider("OPACITY", "${(k.alpha * 100).roundToInt()}%", k.alpha, 0f..1f, p) { v ->
            StudioEngine.editStyle(id, false) { st -> st.copy(keys = st.keys.mapIndexed { j, o -> if (j == here) o.copy(alpha = v) else o }) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundSheet(id: String, s: ElementStyle, p: AbsPalette) {
    Text("Plays when this element's IN animation starts (${StudioTimeline.timecode(s.enterDelayMs)}). Respects the user's chat-sound setting.", style = hint())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pick("SILENT", s.sfx == null, p) { StudioEngine.editStyle(id) { it.copy(sfx = null) } }
        Sfx.entries.forEach { fx ->
            Pick("♪ " + sfxLabel(fx.name), s.sfx == fx.name, p) {
                StudioEngine.editStyle(id) { it.copy(sfx = fx.name) }
                StudioEngine.cue("__preview", fx.name)
            }
        }
    }
}

private fun hint() = TextStyle(fontFamily = AbsFonts.Body, fontSize = 10.5.sp, color = Color.White.copy(alpha = 0.6f))
