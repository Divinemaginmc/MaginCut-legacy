package com.example.engine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.text.AbsFonts

/*
 * The Absolution HUD kit: the shapes and marks from the reference boards, shared by every engine screen.
 * - NotchCutShape: panel with chamfered top-left / bottom-right corners (magenta game hero).
 * - Modifier.notches: the small filled corner triangles on those panels.
 * - HazardStripes: diagonal warning stripes ([ DANGER ] box).
 * - Modifier.hudBrackets: corner brackets around a frame (anime stories).
 * - AbsHeroText: giant slanted ultra-bold words.
 * - HudTag: small boxed label ("ABSOLUTEMAGIN v-2:0", "PLUG-IN", "SOON").
 * All are plain Canvas draws: no bitmaps, no allocation per frame beyond the path.
 */

/** Panel outline: chamfer [cut] on the top-left and bottom-right corners. */
class NotchCutShape(private val cut: Dp = 12.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val c = with(density) { cut.toPx() }.coerceAtMost(minOf(size.width, size.height) / 2f)
        val p = Path().apply {
            moveTo(c, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - c)
            lineTo(size.width - c, size.height)
            lineTo(0f, size.height)
            lineTo(0f, c)
            close()
        }
        return Outline.Generic(p)
    }
}

/** The small filled corner triangles: top-left and bottom-right, inside a NotchCutShape panel. */
fun Modifier.notches(color: Color, size: Dp = 9.dp, inset: Dp = 4.dp): Modifier = drawWithContent {
    drawContent()
    val s = size.toPx(); val i = inset.toPx()
    drawPath(Path().apply { moveTo(i, i); lineTo(i + s, i); lineTo(i, i + s); close() }, color)
    val w = this.size.width; val h = this.size.height
    drawPath(Path().apply { moveTo(w - i, h - i); lineTo(w - i - s, h - i); lineTo(w - i, h - i - s); close() }, color)
}

/** Corner brackets [ ] around the content, like a camera viewfinder. */
fun Modifier.hudBrackets(color: Color, arm: Dp = 14.dp, stroke: Dp = 2.dp): Modifier = drawWithContent {
    drawContent()
    val a = arm.toPx(); val t = stroke.toPx(); val w = size.width; val h = size.height
    fun l(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(x1, y1), Offset(x2, y2), t)
    l(0f, 0f, a, 0f); l(0f, 0f, 0f, a)
    l(w, 0f, w - a, 0f); l(w, 0f, w, a)
    l(0f, h, a, h); l(0f, h, 0f, h - a)
    l(w, h, w - a, h); l(w, h, w, h - a)
}

/** Dashed outline (the "+ INSTALL ENGINE" slot). */
fun Modifier.dashedBorder(color: Color, shape: Shape, stroke: Dp = 1.5.dp, dash: Dp = 7.dp): Modifier = drawWithContent {
    drawContent()
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = when (outline) {
        is Outline.Generic -> outline.path
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
    }
    drawPath(path, color, style = Stroke(stroke.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), dash.toPx() * 0.7f))))
}

/** Diagonal hazard stripes filling [modifier]'s bounds. */
@Composable
fun HazardStripes(color: Color, modifier: Modifier = Modifier, stripe: Dp = 7.dp) {
    Canvas(modifier.clipToBounds()) {
        val s = stripe.toPx()
        var x = -size.height
        while (x < size.width + size.height) {
            drawPath(Path().apply {
                moveTo(x, size.height); lineTo(x + s, size.height); lineTo(x + s + size.height, 0f); lineTo(x + size.height, 0f); close()
            }, color)
            x += s * 2f
        }
    }
}

/** Giant slanted ultra-bold word (Archivo Black, sheared like the reference hero type). */
@Composable
fun AbsHeroText(text: String, size: TextUnit, color: Color, modifier: Modifier = Modifier, maxLines: Int = 1) {
    Text(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        softWrap = maxLines > 1,
        style = TextStyle(
            fontFamily = AbsFonts.Hero,
            fontWeight = FontWeight.Black,
            fontSize = size,
            lineHeight = size * 0.92f,
            color = color,
            letterSpacing = (-0.5).sp,
            textGeometricTransform = TextGeometricTransform(skewX = -0.22f),
        ),
    )
}

/** Small boxed HUD label. [filled] = solid background (ink on colour) instead of an outline. */
@Composable
fun HudTag(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false, ink: Color = Color.Black) {
    Box(
        modifier
            .then(if (filled) Modifier.background(color) else Modifier.border(1.dp, color))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text,
            style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.sp, color = if (filled) ink else color),
        )
    }
}

/** A NotchCutShape panel with border + corner notches: the basic Absolution card. */
@Composable
fun NotchPanel(
    fill: Color,
    line: Color,
    modifier: Modifier = Modifier,
    notch: Color = line,
    cut: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = NotchCutShape(cut)
    Box(
        modifier
            .background(fill, shape)
            .border(1.dp, line, shape)
            .notches(notch),
        content = content,
    )
}
