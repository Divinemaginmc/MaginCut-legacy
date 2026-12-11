package com.example.engine.studio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.text.AbsFonts
import com.example.engine.text.TextEffect
import com.example.engine.theme.AbsPalette
import com.example.engine.theme.ThemeEngine
import com.example.engine.transition.CurvePreset
import com.example.engine.transition.TColor
import com.example.engine.ui.NotchCutShape
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The Absolution Director (v-2:1 timeline editor), drawn above the whole app while the owner edits.
 * Put it last in the root Box. See [TimelineEditor].
 */
@Composable
fun StudioOverlay() {
    val admin by StudioEngine.admin.collectAsState()
    LaunchedEffect(admin) { StudioEngine.refreshEffective() }
    val editing by StudioEngine.editing.collectAsState()
    AnimatedVisibility(editing, enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) { TimelineEditor() }
}

@Composable
internal fun Handle(at: Offset, density: Float, tag: String, onDrag: (Offset) -> Unit) {
    val half = 18f * density
    var pos by remember { mutableStateOf(at) }
    val atNow by rememberUpdatedState(at)
    val dragNow by rememberUpdatedState(onDrag)
    Box(
        Modifier
            .offset { IntOffset((at.x - half).roundToInt(), (at.y - half).roundToInt()) }
            .size(36.dp)
            .testTag("handle_$tag")
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { StudioEngine.beginGesture(); pos = atNow }) { change, drag ->
                    change.consume(); pos += drag; dragNow(pos)
                }
            },
    )
}

internal fun inkOn(c: Color) = if (c.luminance() > 0.45f) Color(0xFF0B0B10) else Color.White
internal fun chip(c: Color) = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.5.sp, letterSpacing = 0.5.sp, color = c)

@Composable
internal fun TopBtn(t: String, enabled: Boolean, p: AbsPalette, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clickable(enabled = enabled, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(t, style = TextStyle(fontSize = 18.sp, color = if (enabled) Color.White else Color.White.copy(alpha = 0.3f))) }
}

@Composable
internal fun ToolBtn(t: String, on: Boolean, p: AbsPalette, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.background(if (on) p.primary else Color.Transparent, RoundedCornerShape(20.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp).testTag(tag),
    ) { Text(t, style = chip(if (on) inkOn(p.primary) else Color.White)) }
}

@Composable
internal fun Pick(t: String, on: Boolean, p: AbsPalette, onClick: () -> Unit) {
    Box(
        Modifier.background(if (on) p.primary else Color.White.copy(alpha = 0.10f), NotchCutShape(5.dp)).clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 5.dp),
    ) { Text(t, style = chip(if (on) inkOn(p.primary) else Color.White)) }
}

/** Slider whose whole drag is one undo step. */
@Composable
internal fun EditSlider(title: String, shown: String, v: Float, range: ClosedFloatingPointRange<Float>, p: AbsPalette, onChange: (Float) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = chip(Color.White.copy(alpha = 0.7f)), modifier = Modifier.width(74.dp))
        Slider(
            value = v.coerceIn(range.start, range.endInclusive),
            onValueChange = { if (!dragging) { StudioEngine.beginGesture(); dragging = true }; onChange(it) },
            onValueChangeFinished = { dragging = false },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = p.primary, activeTrackColor = p.primary, inactiveTrackColor = Color.White.copy(alpha = 0.15f)),
            modifier = Modifier.weight(1f).height(28.dp),
        )
        Text(shown, style = chip(Color.White), modifier = Modifier.width(52.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MovePanel(id: String, s: ElementStyle, p: AbsPalette) {
    EditSlider("X", "${s.dx.roundToInt()} dp", s.dx, -300f..300f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(dx = v) } }
    EditSlider("Y", "${s.dy.roundToInt()} dp", s.dy, -600f..600f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(dy = v) } }
    EditSlider("SCALE", "${(s.scale * 100).roundToInt()}%", s.scale, 0.2f..3f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(scale = v) } }
    EditSlider("ROTATE", "${s.rotation.roundToInt()}°", s.rotation, -180f..180f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(rotation = v) } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pick("←", false, p) { StudioEngine.editStyle(id) { it.copy(dx = it.dx - 2f) } }
        Pick("↑", false, p) { StudioEngine.editStyle(id) { it.copy(dy = it.dy - 2f) } }
        Pick("↓", false, p) { StudioEngine.editStyle(id) { it.copy(dy = it.dy + 2f) } }
        Pick("→", false, p) { StudioEngine.editStyle(id) { it.copy(dx = it.dx + 2f) } }
        Pick("TURN 180°", false, p) { StudioEngine.editStyle(id) { it.copy(rotation = it.rotation + 180f) } }
        Pick("⇋ MIRROR", s.flipX, p) { StudioEngine.editStyle(id) { it.copy(flipX = !it.flipX) } }
        Pick("⇵ FLIP", s.flipY, p) { StudioEngine.editStyle(id) { it.copy(flipY = !it.flipY) } }
        Pick("RESET PLACEMENT", false, p) { StudioEngine.editStyle(id) { it.copy(dx = 0f, dy = 0f, scale = 1f, rotation = 0f) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StylePanel(id: String, s: ElementStyle, p: AbsPalette) {
    EditSlider("OPACITY", "${(s.alpha * 100).roundToInt()}%", s.alpha, 0f..1f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(alpha = v) } }
    EditSlider("BLUR", "${s.blur.roundToInt()} dp", s.blur, 0f..24f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(blur = v) } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pick(if (s.hidden) "👁 SHOW" else "🚫 HIDE", s.hidden, p) { StudioEngine.editStyle(id) { it.copy(hidden = !it.hidden) } }
        Pick("LAYER −", false, p) { StudioEngine.editStyle(id) { it.copy(z = it.z - 1) } }
        Text("Z ${s.z}", style = chip(Color.White), modifier = Modifier.padding(5.dp))
        Pick("LAYER +", false, p) { StudioEngine.editStyle(id) { it.copy(z = it.z + 1) } }
    }
    Text("TINT", style = chip(Color.White.copy(alpha = 0.7f)))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pick("NONE", s.tint == null, p) { StudioEngine.editStyle(id) { it.copy(tint = null) } }
        TColor.entries.forEach { c -> Pick(c.label.uppercase(), s.tint == c, p) { StudioEngine.editStyle(id) { it.copy(tint = c) } } }
    }
    if (s.tint != null) EditSlider("STRENGTH", "${(s.tintAmount * 100).roundToInt()}%", s.tintAmount, 0f..1f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(tintAmount = v) } }
    Text("NEON GLOW", style = chip(Color.White.copy(alpha = 0.7f)))
    EditSlider("GLOW", "${(s.glow * 100).roundToInt()}%", s.glow, 0f..1f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(glow = v) } }
    if (s.glow > 0f) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TColor.entries.forEach { c -> Pick(c.label.uppercase(), s.glowColor == c, p) { StudioEngine.editStyle(id) { it.copy(glowColor = c) } } }
    }
    Pick("RESET ELEMENT", false, p) { StudioEngine.resetElement(id) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnimatePanel(id: String, s: ElementStyle, p: AbsPalette) {
    Text("ENTER", style = chip(Color.White.copy(alpha = 0.7f)))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EnterFx.entries.forEach { e -> Pick(e.label, s.enter == e, p) { StudioEngine.editStyle(id) { it.copy(enter = e) }; StudioEngine.replay() } }
    }
    if (s.enter != EnterFx.NONE) {
        EditSlider("DELAY", "${s.enterDelayMs} ms", s.enterDelayMs.toFloat(), 0f..2000f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(enterDelayMs = (v / 10).roundToInt() * 10) } }
        EditSlider("DURATION", "${s.enterMs} ms", s.enterMs.toFloat(), 80f..2000f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(enterMs = (v / 10).roundToInt() * 10) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CurvePreset.entries.forEach { c -> Pick(c.label, s.enterCurve == c, p) { StudioEngine.editStyle(id) { it.copy(enterCurve = c) }; StudioEngine.replay() } }
        }
    }
    Text("ON TOUCH", style = chip(Color.White.copy(alpha = 0.7f)))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PressFx.entries.forEach { e -> Pick(e.label, s.press == e, p) { StudioEngine.editStyle(id) { it.copy(press = e) } } }
    }
    if (s.press != PressFx.NONE) Text("Try it after DONE ✓ — touch feedback is off while editing.", style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 10.sp, color = Color.White.copy(alpha = 0.55f)))
    Text("IDLE LOOP", style = chip(Color.White.copy(alpha = 0.7f)))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        IdleFx.entries.forEach { e -> Pick(e.label, s.idle == e, p) { StudioEngine.editStyle(id) { it.copy(idle = e) } } }
    }
    if (s.idle != IdleFx.NONE) {
        EditSlider("AMOUNT", "${(s.idleAmount * 100).roundToInt()}%", s.idleAmount, 0f..1f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(idleAmount = v) } }
        EditSlider("PERIOD", "${s.idlePeriodMs} ms", s.idlePeriodMs.toFloat(), 300f..6000f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(idlePeriodMs = (v / 50).roundToInt() * 50) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextPanel(id: String, s: ElementStyle, p: AbsPalette, isText: Boolean) {
    if (!isText) {
        Text("This element isn't drawn by the Text engine, so it has no text effects. Titles in the welcome intro and the Director are.", style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f)))
        return
    }
    EditSlider("SIZE", "${(s.textScale * 100).roundToInt()}%", s.textScale, 0.5f..2.5f, p) { v -> StudioEngine.editStyle(id, false) { it.copy(textScale = (v * 20).roundToInt() / 20f) } }
    Text("TEXT EFFECT", style = chip(Color.White.copy(alpha = 0.7f)))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pick("DEFAULT", s.textFx == null, p) { StudioEngine.editStyle(id) { it.copy(textFx = null) } }
        TextEffect.entries.forEach { e -> Pick(e.label, s.textFx == e, p) { StudioEngine.editStyle(id) { it.copy(textFx = e) }; StudioEngine.replay() } }
    }
}

@Composable
internal fun LayersPanel(reg: Map<String, StudioEngine.Registered>, pack: StudioPack, sel: String?, p: AbsPalette) {
    val catalog by StudioEngine.catalog.collectAsState()
    // One row per element group (all memory cards = one row, ×N).
    val groups = reg.values.groupBy { it.id }
    Text("LAYERS ON THIS SCREEN", style = chip(Color.White.copy(alpha = 0.7f)))
    groups.values.sortedWith(compareByDescending<List<StudioEngine.Registered>> { pack.style(it[0].id).z }.thenBy { g -> g.minOf { it.bounds.top } }).forEach { g ->
        LayerRow(g[0].id, g[0].label, g.size, pack.style(g[0].id), g[0].id == sel, p)
    }
    if (groups.isEmpty()) Text("Nothing editable on this screen yet.", style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f)))
    // Edits that live on other screens, so they can be found and reset from here.
    val elsewhere = pack.elements.filter { (id, st) -> id !in groups && !st.isDefault }.keys.sorted()
    if (elsewhere.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text("EDITED ON OTHER SCREENS", style = chip(Color.White.copy(alpha = 0.7f)))
        elsewhere.forEach { id -> LayerRow(id, catalog[id] ?: id, 0, pack.style(id), false, p, offScreen = true) }
    }
}

@Composable
private fun LayerRow(id: String, label: String, count: Int, s: ElementStyle, selected: Boolean, p: AbsPalette, offScreen: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) p.primary.copy(alpha = 0.25f) else Color.Transparent, NotchCutShape(5.dp))
            .then(if (offScreen) Modifier else Modifier.clickable { StudioEngine.select(id) }).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(if (s.isDefault) Color.Transparent else p.accent, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(label, style = chip(if (offScreen) Color.White.copy(alpha = 0.6f) else Color.White), modifier = Modifier.weight(1f))
        if (count > 1) Text("×$count  ", style = chip(Color.White.copy(alpha = 0.55f)))
        if (s.enter != EnterFx.NONE || s.idle != IdleFx.NONE || s.press != PressFx.NONE) Text("◆ ", style = chip(p.accent))
        if (s.glow > 0f) Text("✦ ", style = chip(p.primary))
        if (offScreen) Text("RESET", style = chip(p.accent), modifier = Modifier.clickable { StudioEngine.resetElement(id) }.padding(4.dp))
        else Text(if (s.hidden) "🚫" else "👁", modifier = Modifier.clickable { StudioEngine.editStyle(id) { it.copy(hidden = !it.hidden) } }.padding(4.dp))
    }
}

private enum class ThemeSlot(val label: String) { PRIMARY("Primary"), ACCENT("Accent"), ACCENT2("Accent 2"), BG("Background") }

private fun ThemeTweak.get(slot: ThemeSlot): Int? = when (slot) {
    ThemeSlot.PRIMARY -> primary; ThemeSlot.ACCENT -> accent; ThemeSlot.ACCENT2 -> accent2; ThemeSlot.BG -> bg
}
private fun ThemeTweak.set(slot: ThemeSlot, v: Int?): ThemeTweak = when (slot) {
    ThemeSlot.PRIMARY -> copy(primary = v); ThemeSlot.ACCENT -> copy(accent = v); ThemeSlot.ACCENT2 -> copy(accent2 = v); ThemeSlot.BG -> copy(bg = v)
}

/** Director ▸ Theme: re-colour the whole app (published to everyone with the pack). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeColorsPanel(t: ThemeTweak, p: AbsPalette) {
    val base by com.example.engine.theme.ThemeEngine.basePalette.collectAsState()
    var slot by remember { mutableStateOf(ThemeSlot.PRIMARY) }
    fun baseOf(sl: ThemeSlot): Int = when (sl) {
        ThemeSlot.PRIMARY -> base.primary; ThemeSlot.ACCENT -> base.accent; ThemeSlot.ACCENT2 -> base.accent2; ThemeSlot.BG -> base.bg
    }.toArgb()
    val cur = t.get(slot) ?: baseOf(slot)
    val hsv = ColorMath.toHsv(cur)

    Text("APP COLOURS · EVERY SCREEN", style = chip(Color.White.copy(alpha = 0.7f)))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ThemeSlot.entries.forEach { sl ->
            val c = Color(t.get(sl) ?: baseOf(sl))
            Column(
                Modifier.weight(1f).background(if (slot == sl) Color.White.copy(alpha = 0.14f) else Color.Transparent, NotchCutShape(5.dp))
                    .clickable { slot = sl }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(26.dp).background(c, CircleShape).border(if (slot == sl) 2.dp else 1.dp, if (slot == sl) Color.White else Color.White.copy(alpha = 0.3f), CircleShape))
                Spacer(Modifier.height(3.dp))
                Text(sl.label.uppercase() + if (t.get(sl) != null) " •" else "", style = chip(Color.White).copy(fontSize = 8.5.sp))
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        (if (slot == ThemeSlot.BG) ColorMath.BG_SWATCHES else ColorMath.SWATCHES).forEach { sw ->
            Box(
                Modifier.size(24.dp).background(Color(sw), CircleShape)
                    .border(if ((cur and 0xFFFFFF) == (sw and 0xFFFFFF)) 2.dp else 1.dp, if ((cur and 0xFFFFFF) == (sw and 0xFFFFFF)) Color.White else Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable { StudioEngine.setTheme { it.set(slot, sw) } },
            )
        }
    }
    // Fine tune: hue / saturation / brightness.
    EditSlider("HUE", "${hsv[0].roundToInt()}°", hsv[0], 0f..360f, p) { v -> StudioEngine.setTheme(false) { it.set(slot, ColorMath.hsv(v, hsv[1], hsv[2])) } }
    EditSlider("SATURATION", "${(hsv[1] * 100).roundToInt()}%", hsv[1], 0f..1f, p) { v -> StudioEngine.setTheme(false) { it.set(slot, ColorMath.hsv(hsv[0], v, hsv[2])) } }
    EditSlider("BRIGHT", "${(hsv[2] * 100).roundToInt()}%", hsv[2], 0f..1f, p) { v -> StudioEngine.setTheme(false) { it.set(slot, ColorMath.hsv(hsv[0], hsv[1], v)) } }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(ColorMath.hex(cur), style = chip(Color.White), modifier = Modifier.weight(1f))
        if (t.get(slot) != null) Pick("RESET ${slot.label.uppercase()}", false, p) { StudioEngine.setTheme { it.set(slot, null) } }
        if (!t.isDefault) Pick("RESET ALL", false, p) { StudioEngine.resetTheme() }
    }
    if (slot == ThemeSlot.BG && ColorMath.luminance(cur) > 0.35f)
        Text("Light backgrounds can make white text hard to read.", style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 10.sp, color = p.accent))
}
