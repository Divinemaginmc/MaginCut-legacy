package com.example.engine.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.Experimental
import com.example.engine.anim.AnimationEngine
import com.example.engine.anim.FrameMonitor
import com.example.engine.text.AbsFonts
import kotlin.math.roundToInt

/**
 * Experimental → Performance HUD: live FPS · frame time · jank · memory, floating top-left over the whole app.
 * Draws nothing (and measures nothing) unless the flag is on. It never takes touches.
 */
@Composable
fun PerfHud(modifier: Modifier = Modifier) {
    val on by Experimental.on.collectAsState()
    if (Experimental.PERF_HUD.id !in on) return
    DisposableEffect(Unit) { val release = AnimationEngine.watch(); onDispose { release() } }
    val s by FrameMonitor.stats.collectAsState()
    val tier by AnimationEngine.tier.collectAsState()
    val good = s.fps >= (AnimationEngine.refreshHz * 0.9f)
    val col = when {
        s.fps == 0 -> Color.White
        good -> Color(0xFF39FF88)
        s.fps >= 45 -> Color(0xFFFFC23D)
        else -> Color(0xFFFF4D5E)
    }
    Box(modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp).background(Color.Black.copy(alpha = 0.62f), NotchCutShape(5.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(
            if (s.fps == 0) "measuring…"
            else "${s.fps} FPS · ${"%.1f".format(s.frameMs)} ms · jank ${"%.1f".format(s.jankPct)}% · ${s.heapMb + s.nativeMb} MB · ${AnimationEngine.refreshHz.roundToInt()} Hz ${tier.label}",
            style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = col),
        )
    }
}
