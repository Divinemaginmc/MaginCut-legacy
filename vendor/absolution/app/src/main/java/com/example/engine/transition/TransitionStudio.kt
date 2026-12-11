package com.example.engine.transition

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.Experimental
import com.example.engine.text.AbsFonts
import com.example.engine.theme.AbsPalette
import com.example.engine.theme.ThemeEngine
import com.example.engine.ui.AbsHeroText
import com.example.engine.ui.HazardStripes
import com.example.engine.ui.HudTag
import com.example.engine.ui.NotchCutShape
import com.example.engine.ui.NotchPanel
import com.example.engine.ui.hudBrackets
import kotlin.math.roundToInt

private const val HOLD_A = 450f
private const val HOLD_B = 650f

/**
 * Settings → **Transition Studio**: edit every screen transition like a clip in a video editor.
 * Pick a moment, drop an effect from the library, shape its timing on the curve editor and watch it on the
 * preview monitor (timeline, playhead, scrub, loop, slow-mo). Presets: built-in + your own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransitionStudio(reducedMotion: Boolean, modifier: Modifier = Modifier) {
    val p by ThemeEngine.palette.collectAsState()
    val specs by TransitionEngine.specs.collectAsState()
    val presetName by TransitionEngine.presetName.collectAsState()
    val custom by TransitionEngine.custom.collectAsState()
    val flags by Experimental.on.collectAsState()
    var momentName by rememberSaveable { mutableStateOf(Moment.TAB.name) }
    val moment = Moment.valueOf(momentName)
    val spec = specs[moment] ?: Presets.DELUXE.spec(moment)
    val dir = if (moment == Moment.BACK) -1 else 1
    // What plays on this phone right now (system / reduce motion / battery / Experimental), for the note.
    val live = rememberResolvedTransition(NavStep(moment, dir), reducedMotion)
    // The preview always plays your design as edited.
    val design = remember(spec, p, dir) {
        ResolvedTransition(
            spec, Downgrade.NONE,
            dx = if (spec.direction == TDirection.AUTO) dir else spec.direction.dx,
            dy = if (spec.direction == TDirection.AUTO) 0 else spec.direction.dy,
            tint = when (spec.color) { TColor.PRIMARY -> p.primary; TColor.ACCENT -> p.accent; TColor.BLACK -> Color.Black; TColor.WHITE -> Color.White },
            blur = Build.VERSION.SDK_INT >= 31,
        )
    }
    val label = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = p.inkDim, letterSpacing = 1.2.sp)
    val body = TextStyle(fontFamily = AbsFonts.Body, fontSize = 11.sp, color = p.inkDim, lineHeight = 15.sp)
    var saving by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth().testTag("transition_studio"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ── Header ────────────────────────────────────────────────────────────────────────────────
        Column {
            AbsHeroText("TRANSITION", 30.sp, p.ink)
            Row(verticalAlignment = Alignment.CenterVertically) {
                AbsHeroText("STUDIO", 30.sp, p.primary)
                Spacer(Modifier.width(10.dp))
                HudTag((presetName ?: "CUSTOM").uppercase(), p.ink, filled = true, ink = p.bg)
                Spacer(Modifier.width(8.dp))
                HazardStripes(p.ink.copy(alpha = 0.8f), Modifier.width(56.dp).height(14.dp))
            }
        }

        // ── Moments ───────────────────────────────────────────────────────────────────────────────
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Moment.entries.forEach { m ->
                val sel = m == moment
                val s = specs[m] ?: Presets.DELUXE.spec(m)
                Column(
                    Modifier
                        .weight(1f)
                        .background(if (sel) p.primary else p.ink.copy(alpha = 0.08f), NotchCutShape(8.dp))
                        .clickable { momentName = m.name }
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                        .testTag("moment_${m.name}"),
                ) {
                    val ink = if (sel) inkOn(p.primary) else p.ink
                    Text(m.label.uppercase(), style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = ink))
                    Text(s.kind.label, style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 10.sp, color = ink.copy(alpha = 0.75f)), maxLines = 1)
                }
            }
        }

        // ── Preview monitor + timeline ─────────────────────────────────────────────────────────────
        PreviewMonitor(moment, design, p)
        if (live.why != Downgrade.NONE) {
            Text("⚠ " + live.why.note, style = body.copy(color = p.accent))
        }

        // ── Effects library ────────────────────────────────────────────────────────────────────────
        Text("EFFECTS", style = label)
        TransitionKind.entries.groupBy { it.group }.forEach { (group, kinds) ->
            Text(group.uppercase(), style = label.copy(fontSize = 9.sp, color = p.inkDim.copy(alpha = 0.7f)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                kinds.forEach { k ->
                    val locked = k.experimental && Experimental.CUBE_CURL.id !in flags
                    Chip(
                        text = k.label + if (locked) "  · EXP" else "",
                        selected = k == spec.kind, p = p,
                        modifier = Modifier.testTag("fx_${k.name}"),
                    ) { TransitionEngine.update(moment) { it.copy(kind = k) } }
                }
            }
        }

        // ── Inspector ──────────────────────────────────────────────────────────────────────────────
        NotchPanel(p.panel.copy(alpha = 0.55f), p.line, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("INSPECTOR · ${spec.kind.label.uppercase()}", style = label.copy(color = p.ink))
                if (spec.kind != TransitionKind.CUT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("CURVE", spec.easing == EasingMode.CURVE, p) { TransitionEngine.update(moment) { it.copy(easing = EasingMode.CURVE) } }
                        Chip("SPRING", spec.easing == EasingMode.SPRING, p) { TransitionEngine.update(moment) { it.copy(easing = EasingMode.SPRING) } }
                    }
                    if (spec.easing == EasingMode.CURVE) {
                        LabeledSlider("DURATION", "${spec.durationMs} ms · ${(spec.durationMs * 60f / 1000f).roundToInt()} f", spec.durationMs.toFloat(),
                            TransitionSpec.MIN_MS.toFloat()..TransitionSpec.MAX_MS.toFloat(), p, moment) { v -> { it.copy(durationMs = (v / 10f).roundToInt() * 10) } }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CurvePreset.entries.forEach { c ->
                                val sel = spec.x1 == c.x1 && spec.y1 == c.y1 && spec.x2 == c.x2 && spec.y2 == c.y2
                                Chip(c.label, sel, p) { TransitionEngine.update(moment) { it.withCurve(c) } }
                            }
                        }
                    } else {
                        LabeledSlider("STIFFNESS", "${spec.stiffness.roundToInt()} · settles in ${spec.lengthMs} ms", spec.stiffness, 50f..1500f, p, moment) { v -> { it.copy(stiffness = v) } }
                        LabeledSlider("BOUNCE", "${(spec.bounce * 100).roundToInt()} %", spec.bounce, 0f..0.8f, p, moment) { v -> { it.copy(bounce = v) } }
                    }
                    CurveEditor(spec, p, moment)
                    Text(
                        if (spec.easing == EasingMode.CURVE) "Drag the two handles to shape the speed. Above the top line = overshoot."
                        else "Spring timing: the curve shows how the screen settles. More bounce = more overshoot.",
                        style = body,
                    )
                }
                if (spec.kind.directional) {
                    Text("DIRECTION", style = label)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TDirection.entries.forEach { d -> Chip(d.label, spec.direction == d, p) { TransitionEngine.update(moment) { it.copy(direction = d) } } }
                    }
                }
                if (spec.kind.hasOrigin) {
                    Text("ORIGIN", style = label)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TOrigin.entries.forEach { o -> Chip(o.label, spec.origin == o, p) { TransitionEngine.update(moment) { it.copy(origin = o) } } }
                    }
                }
                if (spec.kind in INTENSITY_KINDS) {
                    LabeledSlider("INTENSITY", "${(spec.intensity * 100).roundToInt()} %", spec.intensity, 0f..1f, p, moment) { v -> { it.copy(intensity = v) } }
                }
                if (spec.kind.hasColor) {
                    Text("COLOUR", style = label)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TColor.entries.forEach { c -> Chip(c.label, spec.color == c, p) { TransitionEngine.update(moment) { it.copy(color = c) } } }
                    }
                }
                if (spec.kind != TransitionKind.CUT) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("REVERSE", style = label.copy(color = p.ink))
                            Text("Play it backwards: the old screen leaves the way a new one would arrive.", style = body)
                        }
                        Switch(
                            checked = spec.reverse,
                            onCheckedChange = { on -> TransitionEngine.update(moment) { it.copy(reverse = on) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = p.primary, checkedThumbColor = inkOn(p.primary)),
                        )
                    }
                }
            }
        }

        // ── Presets ────────────────────────────────────────────────────────────────────────────────
        Text("PRESETS", style = label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Presets.BUILT_IN.forEach { pr ->
                Chip(pr.name, presetName == pr.name, p, Modifier.testTag("preset_${pr.name}")) { TransitionEngine.applyPreset(pr) }
            }
            custom.forEach { pr ->
                Row(
                    Modifier.background(if (presetName == pr.name) p.accent else p.ink.copy(alpha = 0.10f), NotchCutShape(5.dp)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink = if (presetName == pr.name) inkOn(p.accent) else p.ink
                    Text(pr.name, style = chipStyle(ink), modifier = Modifier.clickable { TransitionEngine.applyPreset(pr) }.padding(start = 9.dp, top = 5.dp, bottom = 5.dp, end = 4.dp))
                    Text("✕", style = chipStyle(ink.copy(alpha = 0.7f)), modifier = Modifier.clickable { TransitionEngine.deleteCustom(pr.name) }.padding(start = 2.dp, end = 8.dp, top = 5.dp, bottom = 5.dp))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("＋ SAVE AS PRESET", false, p, Modifier.testTag("preset_save")) { saving = true }
            Chip("RESET TO DELUXE", false, p) { TransitionEngine.reset() }
        }
        Text(
            "Follows Android \"Remove animations\" (screens cut instantly) and the app's Reduce motion setting. " +
                "On the Battery quality level, blur, glitch and 3D effects use lighter versions.",
            style = body,
        )
    }

    if (saving) SavePresetDialog(p, onDismiss = { saving = false })
}

private val INTENSITY_KINDS = setOf(
    TransitionKind.GLASS_SWIPE, TransitionKind.ZOOM_BLUR, TransitionKind.LIQUID_MORPH, TransitionKind.SHURIKEN_WIPE,
    TransitionKind.IRIS, TransitionKind.INK_BLEED, TransitionKind.GLITCH_CUT, TransitionKind.LIGHT_LEAK,
)

private fun inkOn(c: Color) = if (c.luminance() > 0.45f) Color(0xFF0B0B10) else Color.White
private fun chipStyle(c: Color) = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.5.sp, letterSpacing = 0.4.sp, color = c)

@Composable
private fun Chip(text: String, selected: Boolean, p: AbsPalette, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .background(if (selected) p.primary else p.ink.copy(alpha = 0.10f), NotchCutShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) { Text(text, style = chipStyle(if (selected) inkOn(p.primary) else p.ink)) }
}

/** Slider that edits live while dragging and saves once on release. */
@Composable
private fun LabeledSlider(
    title: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, p: AbsPalette, moment: Moment,
    change: (Float) -> ((TransitionSpec) -> TransitionSpec),
) {
    Column {
        Row {
            Text(title, style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = p.inkDim, letterSpacing = 1.2.sp), modifier = Modifier.weight(1f))
            Text(value, style = TextStyle(fontFamily = AbsFonts.Hud, fontSize = 10.sp, color = p.ink))
        }
        Slider(
            value = current.coerceIn(range.start, range.endInclusive),
            onValueChange = { v -> TransitionEngine.update(moment, persist = false, change(v)) },
            onValueChangeFinished = { TransitionEngine.update(moment) { it } },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = p.primary, activeTrackColor = p.primary, inactiveTrackColor = p.ink.copy(alpha = 0.15f)),
            modifier = Modifier.height(30.dp),
        )
    }
}

// ─────────────────────────────────────────── Preview monitor ───────────────────────────────────────────

@Composable
private fun PreviewMonitor(moment: Moment, r: ResolvedTransition, p: AbsPalette) {
    var playing by remember { mutableStateOf(true) }
    var slow by remember { mutableStateOf(false) }
    var loop by remember { mutableStateOf(true) }
    val ms = remember { mutableFloatStateOf(0f) }
    val len = r.spec.lengthMs.toFloat()
    val total = HOLD_A + len + HOLD_B
    LaunchedEffect(playing, slow, loop, total) {
        var last = 0L
        while (playing) {
            withFrameNanos { now ->
                if (last != 0L) {
                    var t = ms.floatValue + (now - last) / 1_000_000f * (if (slow) 0.25f else 1f)
                    if (t > total) { if (loop) t = 0f else { t = total; playing = false } }
                    ms.floatValue = t
                }
                last = now
            }
        }
    }
    val frac = { if (len <= 0f) (if (ms.floatValue >= HOLD_A) 1f else 0f) else ((ms.floatValue - HOLD_A) / len).coerceIn(0f, 1f) }
    val phase by remember(len) { derivedStateOf { frac().let { if (it <= 0f) 0 else if (it >= 1f) 2 else 1 } } }
    val (a, b) = when (moment) {
        Moment.TAB -> Mock.MEMORY to Mock.MESSAGES
        Moment.OPEN_CHAT -> Mock.INBOX to Mock.THREAD
        Moment.BACK -> Mock.THREAD to Mock.INBOX
    }
    val pathA = remember { Path() }
    val pathB = remember { Path() }

    NotchPanel(Color(0xFF0A0A0F).copy(alpha = 0.92f), p.line, Modifier.fillMaxWidth(), notch = p.primary) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(if (playing) Color(0xFFFF3B3B) else p.inkDim, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text("PREVIEW · ${moment.label.uppercase()}", style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = p.ink, letterSpacing = 1.sp), modifier = Modifier.weight(1f))
                Timecode(ms, p)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Phone-shaped program monitor.
                Box(
                    Modifier
                        .width(138.dp).height(246.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .border(1.5.dp, p.ink.copy(alpha = 0.25f), RoundedCornerShape(16.dp)),
                ) {
                    // Draw order: the new screen (B) under the old one (A) for reverse / Page turn, otherwise on top.
                    val draw = if (r.newUnderOld) listOf(false, true) else listOf(true, false)
                    draw.forEach { isA ->
                        val show = if (isA) phase < 2 else phase > 0
                        if (show) {
                            Box(
                                Modifier.fillMaxSize().then(
                                    if (phase == 1) Modifier.transitionFx(r, incoming = { !isA }, progress = { r.spec.eased(frac()) }, path = if (isA) pathA else pathB)
                                    else Modifier,
                                ),
                            ) { MockScreen(if (isA) a else b, p) }
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(r.spec.kind.label.uppercase(), style = TextStyle(fontFamily = AbsFonts.Hero, fontSize = 17.sp, color = p.ink, lineHeight = 18.sp))
                    Text(
                        (if (r.spec.kind == TransitionKind.CUT) "Instant" else if (r.spec.easing == EasingMode.SPRING) "Spring · ${r.spec.lengthMs} ms" else "${r.spec.durationMs} ms") +
                            (if (r.spec.reverse) " · reversed" else ""),
                        style = TextStyle(fontFamily = AbsFonts.Hud, fontSize = 11.sp, color = p.inkDim),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Transport(if (playing) "❚❚" else "▶", playing, p, "tr_play") {
                            if (!playing && ms.floatValue >= total) ms.floatValue = 0f
                            playing = !playing
                        }
                        Transport("⏮", false, p, "tr_restart") { ms.floatValue = 0f; playing = true }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Transport("SLOW ¼×", slow, p, "tr_slow") { slow = !slow }
                        Transport("LOOP", loop, p, "tr_loop") { loop = !loop }
                    }
                }
            }
            Timeline(ms, total, len, r, a.title, b.title, p) { t -> playing = false; ms.floatValue = t.coerceIn(0f, total) }
        }
    }
}

@Composable
private fun Timecode(ms: androidx.compose.runtime.MutableFloatState, p: AbsPalette) {
    val tc by remember { derivedStateOf { val t = ms.floatValue; val s = (t / 1000f).toInt(); val f = ((t % 1000f) * 60f / 1000f).toInt(); "00:00:%02d:%02d".format(s, f) } }
    Text(tc, style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = p.primary))
}

@Composable
private fun Transport(text: String, on: Boolean, p: AbsPalette, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (on) p.primary else p.ink.copy(alpha = 0.10f), NotchCutShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp)
            .testTag(tag),
    ) { Text(text, style = chipStyle(if (on) inkOn(p.primary) else p.ink)) }
}

/** Editor timeline: ruler, clip A on V1, clip B on V2, the transition on FX with its curve and keyframes, playhead. */
@Composable
private fun Timeline(
    ms: androidx.compose.runtime.MutableFloatState, total: Float, len: Float, r: ResolvedTransition,
    aName: String, bName: String, p: AbsPalette, onScrub: (Float) -> Unit,
) {
    val tm = rememberTextMeasurer()
    val small = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 8.sp, color = p.inkDim)
    val clipText = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 9.sp, color = Color.White)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(104.dp)
            .testTag("timeline")
            .pointerInput(total) { detectTapGestures { onScrub(it.x / size.width * total) } }
            .pointerInput(total) { detectHorizontalDragGestures { change, _ -> change.consume(); onScrub(change.position.x / size.width * total) } },
    ) {
        val w = size.width
        val xOf = { t: Float -> t / total * w }
        val trackH = 20.dp.toPx(); val gap = 4.dp.toPx(); val rulerH = 14.dp.toPx()
        val v2 = rulerH + gap; val v1 = v2 + trackH + gap; val fx = v1 + trackH + gap
        // Ruler.
        var t = 0f
        while (t <= total) {
            val major = (t % 500f) == 0f
            drawLine(p.ink.copy(alpha = if (major) 0.5f else 0.2f), Offset(xOf(t), if (major) 0f else rulerH * 0.5f), Offset(xOf(t), rulerH), 1f)
            if (major && t > 0f) label(tm, "%.1fs".format(t / 1000f), Offset(xOf(t) + 3f, -1f), small)
            t += 100f
        }
        val cr = CornerRadius(4.dp.toPx())
        val tStart = HOLD_A; val tEnd = HOLD_A + max1(len)
        // V2: clip B. V1: clip A.
        drawRoundRect(p.accent.copy(alpha = 0.55f), Offset(xOf(tStart), v2), Size(w - xOf(tStart), trackH), cr)
        label(tm, "V2  B · $bName", Offset(xOf(tStart) + 6f, v2 + trackH * 0.18f), clipText)
        drawRoundRect(p.primary.copy(alpha = 0.6f), Offset(0f, v1), Size(xOf(tEnd), trackH), cr)
        label(tm, "V1  A · $aName", Offset(6f, v1 + trackH * 0.18f), clipText)
        // FX: the transition, with its timing curve drawn inside.
        val bx = xOf(tStart); val bw = (xOf(tEnd) - bx).coerceAtLeast(6.dp.toPx())
        drawRoundRect(Color.White.copy(alpha = 0.14f), Offset(bx, fx), Size(bw, trackH), cr)
        drawRoundRect(Color.White.copy(alpha = 0.6f), Offset(bx, fx), Size(bw, trackH), cr, style = Stroke(1f))
        if (len > 0f) {
            val path = Path()
            for (j in 0..40) {
                val f = j / 40f
                val y = fx + trackH - 3f - (r.spec.eased(f).coerceIn(-0.2f, 1.3f)) * (trackH - 6f)
                if (j == 0) path.moveTo(bx + f * bw, y) else path.lineTo(bx + f * bw, y)
            }
            drawPath(path, p.primary, style = Stroke(1.5.dp.toPx()))
        }
        label(tm, "FX  " + r.spec.kind.label.uppercase(), Offset(bx + bw + 6f, fx + trackH * 0.18f), clipText.copy(color = p.ink))
        // Keyframes.
        listOf(bx, bx + bw).forEach { kx ->
            val d = 4.dp.toPx(); val cy = fx + trackH / 2f
            drawPath(Path().apply { moveTo(kx, cy - d); lineTo(kx + d, cy); lineTo(kx, cy + d); lineTo(kx - d, cy); close() }, Color.White)
        }
        // Playhead.
        val px = xOf(ms.floatValue)
        drawLine(Color(0xFFFF3B3B), Offset(px, 0f), Offset(px, size.height), 2.dp.toPx())
        drawPath(Path().apply { moveTo(px - 5.dp.toPx(), 0f); lineTo(px + 5.dp.toPx(), 0f); lineTo(px, 7.dp.toPx()); close() }, Color(0xFFFF3B3B))
    }
}

private fun max1(v: Float) = if (v <= 0f) 1f else v

/** drawText that never lays out past the canvas edge (a negative width would throw). One line, clipped. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.label(tm: androidx.compose.ui.text.TextMeasurer, text: String, at: Offset, style: TextStyle) {
    val room = size.width - at.x
    if (room < 12f) return
    drawText(tm, text, at, style, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Clip, size = Size(room, size.height - at.y))
}

/** Bézier handle editor (CURVE) or spring response graph (SPRING). */
@Composable
private fun CurveEditor(spec: TransitionSpec, p: AbsPalette, moment: Moment) {
    var drag by remember { mutableStateOf(0) } // 0 none, 1 = P1, 2 = P2
    val yMin = -0.6f; val yMax = 1.6f
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(170.dp)
            .background(Color(0xFF0A0A0F).copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .hudBrackets(p.ink.copy(alpha = 0.35f), arm = 10.dp, stroke = 1.5.dp)
            .testTag("curve_editor")
            .pointerInput(spec.easing, moment) {
                if (spec.easing != EasingMode.CURVE) return@pointerInput
                val pad = 18.dp.toPx()
                fun toX(px: Float) = ((px - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)
                fun toY(py: Float) = (yMax - (py - pad) / (size.height - 2 * pad) * (yMax - yMin)).coerceIn(yMin, yMax)
                fun sx(x: Float) = pad + x * (size.width - 2 * pad)
                fun sy(y: Float) = pad + (yMax - y) / (yMax - yMin) * (size.height - 2 * pad)
                detectDragGestures(
                    onDragStart = { o ->
                        val s = TransitionEngine.spec(moment)
                        val d1 = (Offset(sx(s.x1), sy(s.y1)) - o).getDistance()
                        val d2 = (Offset(sx(s.x2), sy(s.y2)) - o).getDistance()
                        drag = if (minOf(d1, d2) > 44.dp.toPx()) 0 else if (d1 <= d2) 1 else 2
                    },
                    onDragEnd = { if (drag != 0) TransitionEngine.update(moment) { it }; drag = 0 },
                    onDragCancel = { drag = 0 },
                ) { change, _ ->
                    if (drag == 0) return@detectDragGestures
                    change.consume()
                    val x = (toX(change.position.x) * 100).roundToInt() / 100f
                    val y = (toY(change.position.y) * 100).roundToInt() / 100f
                    TransitionEngine.update(moment, persist = false) { if (drag == 1) it.copy(x1 = x, y1 = y) else it.copy(x2 = x, y2 = y) }
                }
            },
    ) {
        val pad = 18.dp.toPx()
        val gw = size.width - 2 * pad; val gh = size.height - 2 * pad
        fun sx(x: Float) = pad + x * gw
        fun sy(y: Float) = pad + (yMax - y) / (yMax - yMin) * gh
        // Grid + the 0 and 1 lines.
        for (j in 0..4) drawLine(p.ink.copy(alpha = 0.07f), Offset(sx(j / 4f), pad), Offset(sx(j / 4f), pad + gh), 1f)
        drawLine(p.ink.copy(alpha = 0.3f), Offset(sx(0f), sy(0f)), Offset(sx(1f), sy(0f)), 1f)
        drawLine(p.ink.copy(alpha = 0.3f), Offset(sx(0f), sy(1f)), Offset(sx(1f), sy(1f)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
        drawLine(p.ink.copy(alpha = 0.12f), Offset(sx(0f), sy(0f)), Offset(sx(1f), sy(1f)), 1f)
        // The curve.
        val path = Path()
        for (j in 0..80) {
            val f = j / 80f
            val y = spec.eased(f).coerceIn(yMin, yMax)
            if (j == 0) path.moveTo(sx(f), sy(y)) else path.lineTo(sx(f), sy(y))
        }
        drawPath(path, Brush.horizontalGradient(listOf(p.accent, p.primary)), style = Stroke(3.dp.toPx()))
        if (spec.easing == EasingMode.CURVE) {
            val p1 = Offset(sx(spec.x1), sy(spec.y1)); val p2 = Offset(sx(spec.x2), sy(spec.y2))
            drawLine(Color.White.copy(alpha = 0.6f), Offset(sx(0f), sy(0f)), p1, 1.5.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.6f), Offset(sx(1f), sy(1f)), p2, 1.5.dp.toPx())
            listOf(p1 to 1, p2 to 2).forEach { (o, id) ->
                drawCircle(if (drag == id) p.primary else Color.White, radius = (if (drag == id) 9 else 7).dp.toPx(), center = o)
                drawCircle(p.bg, radius = 3.dp.toPx(), center = o)
            }
        }
    }
    if (spec.easing == EasingMode.CURVE) {
        Text(
            "cubic-bezier(%.2f, %.2f, %.2f, %.2f)".format(spec.x1, spec.y1, spec.x2, spec.y2),
            style = TextStyle(fontFamily = AbsFonts.Hud, fontSize = 10.sp, color = p.inkDim),
        )
    }
}

// ─────────────────────────────────────────── Mock screens for the monitor ───────────────────────────────

private enum class Mock(val title: String) { MEMORY("MEMORY"), MESSAGES("MESSAGES"), INBOX("INBOX"), THREAD("MAGIN-X") }

@Composable
private fun MockScreen(m: Mock, p: AbsPalette) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg, p.panel)))) {
        Column(Modifier.fillMaxSize().padding(9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(m.title, style = TextStyle(fontFamily = AbsFonts.Hero, fontSize = 15.sp, color = Color.White))
            Box(Modifier.width(44.dp).height(3.dp).background(p.primary))
            when (m) {
                Mock.MEMORY -> repeat(3) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        repeat(2) { col ->
                            Box(
                                Modifier.weight(1f).height(44.dp)
                                    .background((if ((row + col) % 2 == 0) p.primary else p.accent).copy(alpha = 0.55f), NotchCutShape(6.dp)),
                            )
                        }
                    }
                }
                Mock.MESSAGES, Mock.INBOX -> repeat(5) { j ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(18.dp).background(if (j == 0) p.primary else p.ink.copy(alpha = 0.3f), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(Modifier.width((50 + (j * 13) % 30).dp).height(5.dp).background(Color.White.copy(alpha = 0.8f)))
                            Box(Modifier.width((70 - (j * 9) % 25).dp).height(4.dp).background(Color.White.copy(alpha = 0.35f)))
                        }
                    }
                }
                Mock.THREAD -> listOf(true, false, true, false, false).forEachIndexed { j, mine ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Box(
                            Modifier.width((54 + (j * 17) % 28).dp).height(16.dp)
                                .background(if (mine) p.primary else p.ink.copy(alpha = 0.18f), RoundedCornerShape(8.dp)),
                        )
                    }
                }
            }
        }
        MockTabBar(m, p, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun MockTabBar(m: Mock, p: AbsPalette, modifier: Modifier) {
    val active = if (m == Mock.MEMORY) 1 else 3
    Row(
        modifier.padding(8.dp).fillMaxWidth().height(22.dp)
            .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(11.dp))
            .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(11.dp)),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(4) { j -> Box(Modifier.size(width = if (j == active) 20.dp else 6.dp, height = 6.dp).background(if (j == active) p.primary else Color.White.copy(alpha = 0.6f), CircleShape)) }
    }
}

@Composable
private fun SavePresetDialog(p: AbsPalette, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save preset", style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 18.sp)) },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it.take(24); error = null }, singleLine = true, label = { Text("Name") }, modifier = Modifier.testTag("preset_name"))
                error?.let { Text(it, style = TextStyle(color = p.accent, fontSize = 12.sp)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (TransitionEngine.saveAs(name)) onDismiss()
                else error = if (name.isBlank()) "Give it a name." else "That name is taken, or you already have ${Presets.MAX_CUSTOM} presets."
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
