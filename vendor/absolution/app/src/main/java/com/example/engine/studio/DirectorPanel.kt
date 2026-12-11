package com.example.engine.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.text.AbsFonts
import com.example.engine.text.AbsText
import com.example.engine.text.TextEffect
import com.example.engine.theme.AbsPalette
import com.example.engine.theme.ThemeEngine
import com.example.engine.ui.NotchCutShape
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Settings ▸ Absolution Director (owner only). Launches the live on-screen editor and holds the
 * app-wide controls: Motion Lab (Animation engine), the welcome intro (Text + Theme engines) and
 * the design pack (export / import / publish to every user).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DirectorPanel(onStartEditing: () -> Unit) {
    val p by ThemeEngine.palette.collectAsState()
    val pack by StudioEngine.pack.collectAsState()
    val admin by StudioEngine.admin.collectAsState()
    val canUndo by StudioEngine.canUndo.collectAsState()
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var confirmReset by remember { mutableStateOf(false) }

    if (!admin) {
        Text("Unlock the Owner console to use the Director.", style = body(Color.White.copy(alpha = 0.7f)))
        return
    }

    Column(Modifier.fillMaxWidth().testTag("director_panel"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ── Hero ──────────────────────────────────────────────────────────────────────────────────
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(p.primary.copy(alpha = 0.55f), p.bg, p.accent.copy(alpha = 0.35f))), NotchCutShape(14.dp))
                .border(1.dp, p.primary, NotchCutShape(14.dp)).padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ADMIN · THEME + ANIMATION ENGINES", style = label(p.accent))
                AbsText(
                    "DIRECTOR", TextStyle(fontFamily = AbsFonts.Hero, fontSize = 40.sp, color = Color.White),
                    intro = TextEffect.KINETIC_POP, loop = TextEffect.CHROME,
                )
                Text(
                    "Tap anything in the app to move, scale, rotate, hide, tint or animate it. Every change is undoable and only you see it until you publish.",
                    style = body(Color.White.copy(alpha = 0.85f)),
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Big("● START LIVE EDIT", p, true, "director_start") {
                        if (StudioEngine.startEditing()) onStartEditing()
                    }
                }
                Text("${pack.editedCount} element(s) edited", style = label(Color.White.copy(alpha = 0.75f)))
            }
        }

        // ── Motion Lab ────────────────────────────────────────────────────────────────────────────
        Section("MOTION LAB", "Animation engine · applies to the whole app", p) {
            Slide("SPEED", "×${"%.2f".format(pack.motion.speed)}", pack.motion.speed, 0.25f..3f, p) { v ->
                StudioEngine.setMotion(record = false) { it.copy(speed = (v * 20).roundToInt() / 20f) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { x ->
                    Chip("×$x", pack.motion.speed == x, p) { StudioEngine.setMotion { it.copy(speed = x) } }
                }
            }
            Toggle("Idle loops (float, pulse, glow…)", pack.motion.idle, p) { on -> StudioEngine.setMotion { it.copy(idle = on) } }
            Toggle("Text effects", pack.motion.textFx, p) { on -> StudioEngine.setMotion { it.copy(textFx = on) } }
            Text("3D STAGE FRAME CAP", style = label(Color.White.copy(alpha = 0.7f)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MotionLab.STAGE_FPS.forEach { f ->
                    Chip(if (f == 0) "AUTO" else "$f FPS", pack.motion.stageFps == f, p) { StudioEngine.setMotion { it.copy(stageFps = f) } }
                }
            }
        }

        // ── Welcome intro ─────────────────────────────────────────────────────────────────────────
        Section("WELCOME INTRO", "The editor-timeline opening everyone sees", p) {
            Toggle("Editor-timeline intro", pack.welcome.editorIntro, p) { on -> StudioEngine.setWelcome { it.copy(editorIntro = on) } }
            Text("TITLE ENTRANCE", style = label(Color.White.copy(alpha = 0.7f)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextEffect.entries.filter { it.intro || it == TextEffect.NONE }.forEach { e ->
                    Chip(e.label, pack.welcome.titleIntro == e, p) { StudioEngine.setWelcome { it.copy(titleIntro = e) } }
                }
            }
            Text("TITLE LOOP", style = label(Color.White.copy(alpha = 0.7f)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextEffect.entries.filter { it.loops || it == TextEffect.NONE }.forEach { e ->
                    Chip(e.label, pack.welcome.titleLoop == e, p) { StudioEngine.setWelcome { it.copy(titleLoop = e) } }
                }
            }
            Text("GREETING", style = label(Color.White.copy(alpha = 0.7f)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextEffect.entries.filter { it.intro || it == TextEffect.NONE }.forEach { e ->
                    Chip(e.label, pack.welcome.greetFx == e, p) { StudioEngine.setWelcome { it.copy(greetFx = e) } }
                }
            }
            Text("LENGTH", style = label(Color.White.copy(alpha = 0.7f)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WelcomeLength.entries.forEach { l -> Chip(l.label, pack.welcome.length == l, p) { StudioEngine.setWelcome { it.copy(length = l) } } }
            }
            Big("▶ PREVIEW INTRO", p, false, "director_preview_welcome") { StudioEngine.previewWelcome(true); onStartEditing() }
        }

        Section("TRANSITIONS", "Screen-to-screen cuts live in Settings ▸ Transition Studio", p) {
            Text("Presets, curves, springs and per-route overrides are edited there; the Motion Lab speed above scales them too.", style = body(Color.White.copy(alpha = 0.7f)))
        }

        // ── Design pack ───────────────────────────────────────────────────────────────────────────
        Section("DESIGN PACK", "Your working copy · publish to push it to every user", p) {
            OutlinedTextField(
                value = note, onValueChange = { note = it.take(120) }, singleLine = true,
                label = { Text("Release note (optional)") },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.primary, focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Big(if (busy) "…" else "⇪ PUBLISH", p, true, "director_publish") {
                    if (busy) return@Big
                    busy = true
                    scope.launch {
                        val err = StudioEngine.publish(note.trim())
                        status = err?.let { "Publish failed: $it" } ?: "Published · every user gets this design on next launch"
                        busy = false
                    }
                }
                Big("UNPUBLISH", p, false, "director_unpublish") {
                    if (busy) return@Big
                    busy = true
                    scope.launch {
                        val err = StudioEngine.unpublish()
                        status = err?.let { "Unpublish failed: $it" } ?: "Unpublished · users are back to the stock design"
                        busy = false
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("COPY PACK", false, p) { clip.setText(AnnotatedString(StudioEngine.export())); status = "Pack copied to clipboard" }
                Chip("PASTE PACK", false, p) {
                    val t = clip.getText()?.text.orEmpty()
                    status = if (StudioEngine.import(t)) "Pack imported (undo to go back)" else "Clipboard doesn't hold a studio pack"
                }
                Chip("REVERT TO PUBLISHED", false, p) { StudioEngine.revertToPublished(); status = "Reverted to the published design" }
                Chip("UNDO", false, p) { if (canUndo) StudioEngine.undo() }
                Chip(if (confirmReset) "TAP AGAIN TO RESET" else "RESET ALL", confirmReset, p) {
                    if (confirmReset) { StudioEngine.resetAll(); status = "All edits cleared (undo to go back)" }
                    confirmReset = !confirmReset
                }
            }
            status?.let { Text(it, style = body(p.accent)) }
        }
    }
}

private fun label(c: Color) = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp, color = c)
private fun body(c: Color) = TextStyle(fontFamily = AbsFonts.Body, fontSize = 12.sp, lineHeight = 17.sp, color = c)

@Composable
private fun Section(title: String, sub: String, p: AbsPalette, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(p.panel, NotchCutShape(12.dp)).border(1.dp, p.line, NotchCutShape(12.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(16.dp).background(p.primary))
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, style = label(Color.White).copy(fontSize = 13.sp))
                Text(sub, style = body(Color.White.copy(alpha = 0.6f)).copy(fontSize = 11.sp))
            }
        }
        content()
    }
}

@Composable
private fun Big(t: String, p: AbsPalette, primary: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.background(if (primary) p.primary else Color.Transparent, NotchCutShape(8.dp))
            .border(1.dp, if (primary) p.primary else Color.White.copy(alpha = 0.4f), NotchCutShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp).testTag(tag),
    ) { Text(t, style = label(if (primary) inkOn(p.primary) else Color.White)) }
}

@Composable
private fun Chip(t: String, on: Boolean, p: AbsPalette, onClick: () -> Unit) {
    Box(
        Modifier.background(if (on) p.primary else Color.White.copy(alpha = 0.08f), NotchCutShape(5.dp)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) { Text(t, style = label(if (on) inkOn(p.primary) else Color.White).copy(fontSize = 10.5.sp)) }
}

@Composable
private fun Toggle(t: String, on: Boolean, p: AbsPalette, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(t, style = body(Color.White), modifier = Modifier.weight(1f))
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = p.primary, checkedThumbColor = Color.White))
    }
}

@Composable
private fun Slide(title: String, shown: String, v: Float, range: ClosedFloatingPointRange<Float>, p: AbsPalette, onChange: (Float) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = label(Color.White.copy(alpha = 0.7f)), modifier = Modifier.width(64.dp))
        Slider(
            value = v.coerceIn(range.start, range.endInclusive),
            onValueChange = { if (!dragging) { StudioEngine.beginGesture(); dragging = true }; onChange(it) },
            onValueChangeFinished = { dragging = false },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = p.primary, activeTrackColor = p.primary, inactiveTrackColor = Color.White.copy(alpha = 0.15f)),
            modifier = Modifier.weight(1f),
        )
        Text(shown, style = label(Color.White), modifier = Modifier.width(54.dp))
    }
}
