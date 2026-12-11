// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah

package app.concat.editor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.concat.editor.ui.theme.ConcatColors

/** MaginCut's neon M: a precise cut mark framed by a dark, glassy tile. */
@Composable
fun MaginCutMark(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val shape = RoundedCornerShape(size * 0.28f)
    val neon = Brush.linearGradient(
        colors = listOf(ConcatColors.accentCyan, ConcatColors.accentViolet, ConcatColors.accent),
    )
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF1B142B), Color(0xFF0D101A), Color(0xFF101A22)),
                ),
            )
            .border(1.dp, neon, shape)
            .padding(size * 0.1f),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val width = this.size.width
            val height = this.size.height
            val mark = Path().apply {
                moveTo(width * 0.18f, height * 0.77f)
                lineTo(width * 0.18f, height * 0.26f)
                lineTo(width * 0.50f, height * 0.58f)
                lineTo(width * 0.82f, height * 0.26f)
                lineTo(width * 0.82f, height * 0.77f)
            }
            val glow = Brush.linearGradient(
                colors = listOf(
                    ConcatColors.accentCyan.copy(alpha = 0.18f),
                    ConcatColors.accentViolet.copy(alpha = 0.18f),
                    ConcatColors.accent.copy(alpha = 0.18f),
                ),
                start = Offset(0f, 0f),
                end = Offset(width, height),
            )
            drawPath(
                mark,
                brush = glow,
                style = Stroke(width = width * 0.21f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                mark,
                brush = Brush.linearGradient(
                    colors = listOf(ConcatColors.accentCyan, ConcatColors.accentViolet, ConcatColors.accent),
                    start = Offset(0f, 0f),
                    end = Offset(width, height),
                ),
                style = Stroke(width = width * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            // A short edit-bar under the monogram makes the mark feel like a timeline.
            drawRoundRect(
                brush = neon,
                topLeft = Offset(width * 0.28f, height * 0.90f),
                size = Size(width * 0.44f, height * 0.045f),
                cornerRadius = CornerRadius(width * 0.03f),
            )
        }
    }
}
