package com.absolute.maginx.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.maginx.R

object Mx {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF171717)
    val Surface2 = Color(0xFF212121)
    val Pill = Color(0xFF2A2A2A)
    val Line = Color(0xFF303030)
    val Text = Color(0xFFECECEC)
    val Sub = Color(0xFF9B9B9B)
    val Faint = Color(0xFF6B6B6B)
    val Blue = Color(0xFF2F7CF6)
    val BlueSoft = Color(0xFF1E3A66)
    val Danger = Color(0xFFFF6B6B)
    val UserBubble = Color(0xFF2F2F2F)
    // MAGIN X is strip BLACK + BLUE - the owner's call. Ok (live dots) and the cyan glitch ghost are
    // the only colours outside the family.
    val Brand = Color(0xFF2F7CF6)
    val Teal = Color(0xFF2F7CF6)
    val Ok = Color(0xFF34C759)
}

private val scheme = darkColorScheme(
    primary = Mx.Blue,
    onPrimary = Color.White,
    background = Mx.Bg,
    onBackground = Mx.Text,
    surface = Mx.Surface,
    onSurface = Mx.Text,
    surfaceVariant = Mx.Surface2,
    onSurfaceVariant = Mx.Sub,
    outline = Mx.Line,
    error = Mx.Danger
)

private val type = Typography(
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun MxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}

/** MAGIN X's face — the anime terminal boy the owner picked. Used on splash, welcome and voice mode. */
@Composable
fun MxFace(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.mx_face),
        contentDescription = "MAGIN X",
        modifier = modifier.size(size).clip(CircleShape),
        contentScale = ContentScale.Crop
    )
}

private val PIXELS: Map<Char, List<String>> = mapOf(
    'M' to listOf("X...X", "XX.XX", "X.X.X", "X...X", "X...X"),
    'A' to listOf(".XXX.", "X...X", "XXXXX", "X...X", "X...X"),
    'G' to listOf(".XXXX", "X....", "X..XX", "X...X", ".XXX."),
    'I' to listOf("XXX", ".X.", ".X.", ".X.", "XXX"),
    'N' to listOf("X...X", "XX..X", "X.X.X", "X..XX", "X...X"),
    ' ' to listOf("..", "..", "..", "..", ".."),
    'X' to listOf("X...X", ".X.X.", "..X..", ".X.X.", "X...X")
)

/**
 * The wordmark, hand-drawn as a pixel font (no font asset needed): blocky red glyphs with a dark-red
 * echo and a cyan ghost — the glitch look the owner drew. ~34 columns wide, 5 tall.
 */
@Composable
fun PixelWordmark(height: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.width((height / 5f) * 34f).height(height)) {
        val p = size.height / 5f
        val gap = p * 0.14f
        val layers: List<Pair<Color, Offset>> = listOf(
            Color(0xFF12275A) to Offset(p * 0.30f, p * 0.26f),
            Color(0xFF19C6D1).copy(alpha = 0.22f) to Offset(-p * 0.22f, -p * 0.18f),
            Mx.Brand to Offset(0f, 0f)
        )
        var col = 0f
        for (ch in "MAGIN X") {
            val rows = PIXELS[ch] ?: continue
            for ((r, row) in rows.withIndex()) for ((c, cell) in row.withIndex()) {
                if (cell != 'X') continue
                for ((color, off) in layers) {
                    drawRect(
                        color,
                        topLeft = Offset((col + c) * p + off.x, r * p + off.y),
                        size = Size(p - gap, p - gap)
                    )
                }
            }
            col += rows[0].length + 1
        }
    }
}
