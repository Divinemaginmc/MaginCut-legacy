package com.example.engine.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.text.AbsFonts
import com.example.engine.theme.AbsPalette
import com.example.engine.theme.AbsPalettes
import com.example.engine.theme.ThemeEngine

/**
 * The three Deluxe palettes as cut-corner swatch tiles. Picking one re-colours the whole app at once.
 * [onPicked] lets the caller also switch the theme to Deluxe when you pick from a classic theme.
 */
@Composable
fun DeluxePalettePicker(modifier: Modifier = Modifier, onPicked: (AbsPalette) -> Unit = {}) {
    val cur by ThemeEngine.palette.collectAsState()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AbsPalettes.ALL.forEach { p ->
            val sel = p.id == cur.id
            val shape = NotchCutShape(9.dp)
            Box(
                Modifier
                    .weight(1f)
                    .height(78.dp)
                    .background(Brush.linearGradient(listOf(p.bg, p.panel, p.primary.copy(alpha = 0.85f))), shape)
                    .border(if (sel) 2.dp else 1.dp, if (sel) p.primary else Color.White.copy(alpha = 0.22f), shape)
                    .clickable { ThemeEngine.setPalette(p); onPicked(p) }
                    .testTag("palette_${p.id}")
                    .padding(8.dp),
            ) {
                Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf(p.primary, p.accent, p.accent2).forEach { Box(Modifier.size(8.dp).background(it)) }
                }
                Column(Modifier.align(Alignment.BottomStart)) {
                    if (sel) Text("✓ ACTIVE", style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 9.sp, color = p.primary, letterSpacing = 1.sp))
                    Text(
                        p.name.uppercase(),
                        style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = p.ink, letterSpacing = 0.5.sp),
                    )
                }
            }
        }
    }
}
