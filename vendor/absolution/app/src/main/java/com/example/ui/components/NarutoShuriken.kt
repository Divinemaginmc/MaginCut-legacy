package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Authentic 4-pointed Naruto Shuriken (Fuma Shuriken) icon with curved aerodynamic
 * blades, center hollow ring, and metallic energy bevel.
 */
@Composable
fun NarutoShurikenIcon(
    modifier: Modifier = Modifier,
    tint: Color = Color(0xFFF59E0B),
    ringGleam: Color = Color(0xFF22D3EE),
    rotationDegrees: Float = 0f
) {
    Canvas(
        modifier = modifier
            .rotate(rotationDegrees)
    ) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val radius = size.minDimension / 2f
        val coreRadius = radius * 0.28f
        val holeRadius = radius * 0.14f

        // Draw 4 curved shuriken blades
        for (i in 0 until 4) {
            rotate(degrees = i * 90f, pivot = Offset(centerX, centerY)) {
                val bladePath = Path().apply {
                    // Tip of the blade (Top)
                    moveTo(centerX, centerY - radius)
                    // Outer curved cutting edge down to base right
                    quadraticTo(
                        centerX + radius * 0.32f, centerY - radius * 0.52f,
                        centerX + coreRadius * 0.95f, centerY - coreRadius * 0.3f
                    )
                    // Inner curved return line towards base left
                    lineTo(centerX, centerY - coreRadius)
                    // Left inner hollow
                    quadraticTo(
                        centerX - radius * 0.12f, centerY - radius * 0.45f,
                        centerX, centerY - radius
                    )
                    close()
                }

                // Blade body fill with metallic depth
                drawPath(
                    path = bladePath,
                    brush = Brush.linearGradient(
                        colors = listOf(tint, tint.copy(alpha = 0.72f), Color(0xFF170F28)),
                        start = Offset(centerX, centerY - radius),
                        end = Offset(centerX + coreRadius, centerY)
                    )
                )

                // High-contrast bevel ridge line
                val bevelLine = Path().apply {
                    moveTo(centerX, centerY - radius)
                    lineTo(centerX + coreRadius * 0.2f, centerY - coreRadius * 0.8f)
                }
                drawPath(
                    path = bevelLine,
                    color = ringGleam.copy(alpha = 0.85f),
                    style = Stroke(width = (radius * 0.05f).coerceAtLeast(1.5f), cap = StrokeCap.Round)
                )
            }
        }

        // Center steel ring collar
        drawCircle(
            color = Color(0xFF1E2028),
            radius = coreRadius,
            center = Offset(centerX, centerY)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ringGleam, tint, Color.Transparent),
                center = Offset(centerX, centerY),
                radius = coreRadius * 1.3f
            ),
            radius = coreRadius,
            center = Offset(centerX, centerY),
            style = Stroke(width = (radius * 0.08f).coerceAtLeast(2f))
        )

        // Center hollow ninja hole
        drawCircle(
            color = Color.Black,
            radius = holeRadius,
            center = Offset(centerX, centerY)
        )
        drawCircle(
            color = ringGleam.copy(alpha = 0.9f),
            radius = holeRadius,
            center = Offset(centerX, centerY),
            style = Stroke(width = (radius * 0.04f).coerceAtLeast(1.2f))
        )
    }
}

/**
 * Fullscreen Cinematic Naruto Shuriken Anime Save Effect:
 * - Dims screen into dark vignette scrim
 * - Shuriken zooms to center from 0.4f to 2.8f while spinning rapidly (1080°)
 * - Radiates speed slash sparks and lightning lines
 * - Displays bold modern anime slash text "SAVED TO MEMORY"
 * - Auto-dismisses smoothly after 2.0 seconds
 */
@Composable
fun NarutoCinematicSaveOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    titleText: String = "SAVED TO MEMORY",
    subText: String? = "Recorded in your permanent vault"
) {
    if (!visible) return

    val spinAngle = remember { Animatable(0f) }
    val shurikenScale = remember { Animatable(0.2f) }
    val scrimAlpha = remember { Animatable(0f) }
    val textAlpha = remember { Animatable(0f) }
    val textSlide = remember { Animatable(30f) }

    LaunchedEffect(visible) {
        // Step 1: ink-wash scrim and a whip-spin that settles smoothly (no abrupt stop)
        launch {
            scrimAlpha.animateTo(0.88f, tween(360, easing = InkMotion.EaseOut))
        }
        launch {
            shurikenScale.animateTo(2.35f, tween(520, easing = InkMotion.EaseOut))
            shurikenScale.animateTo(2.1f, tween(520, easing = InkMotion.EaseInOut))
        }
        launch {
            spinAngle.animateTo(1080f, tween(1100, easing = InkMotion.EaseOut))
        }

        // Step 2: impact text drifts up and inks in at the same time
        delay(280L)
        launch { textAlpha.animateTo(1f, tween(360, easing = InkMotion.EaseOut)) }
        launch { textSlide.animateTo(0f, tween(520, easing = InkMotion.EaseOut)) }

        // Step 3: hold, then dissolve outward
        delay(1400L)
        launch {
            scrimAlpha.animateTo(0f, tween(320, easing = InkMotion.EaseIn))
        }
        launch {
            textAlpha.animateTo(0f, tween(240, easing = InkMotion.EaseIn))
        }
        launch {
            shurikenScale.animateTo(3.2f, tween(320, easing = InkMotion.EaseIn))
        }
        delay(330L)
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0x99180C26),
                        Color(0xF00A0612)
                    )
                ).let { Color.Black.copy(alpha = scrimAlpha.value) }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        // Anime speed lines & lightning spark burst radiating from center
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .scale(shurikenScale.value.coerceIn(0.5f, 2.5f))
        ) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val lineCount = 18
            val alpha = scrimAlpha.value.coerceIn(0f, 1f)

            for (i in 0 until lineCount) {
                val angle = (i * (360f / lineCount)) + (spinAngle.value * 0.15f)
                val rad = Math.toRadians(angle.toDouble())
                val innerR = 48.dp.toPx()
                val outerR = 190.dp.toPx() + (i % 3) * 35.dp.toPx()

                val startX = (centerX + innerR * cos(rad)).toFloat()
                val startY = (centerY + innerR * sin(rad)).toFloat()
                val endX = (centerX + outerR * cos(rad)).toFloat()
                val endY = (centerY + outerR * sin(rad)).toFloat()

                val sparkColor = if (i % 2 == 0) Color(0xFF22D3EE).copy(alpha = alpha * 0.8f)
                else Color(0xFFF59E0B).copy(alpha = alpha * 0.75f)

                drawLine(
                    color = sparkColor,
                    start = Offset(startX, startY),
                    end = Offset(endX, endY),
                    strokeWidth = (2.2.dp.toPx()),
                    cap = StrokeCap.Round
                )
            }
        }

        // Center spinning Naruto Shuriken
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .scale(shurikenScale.value)
                .rotate(spinAngle.value)
        ) {
            NarutoShurikenIcon(
                modifier = Modifier.size(72.dp),
                tint = Color(0xFFF59E0B),
                ringGleam = Color(0xFF22D3EE),
                rotationDegrees = 0f
            )
        }

        // Katana slash impact banner & text
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 180.dp)
                .scale(textAlpha.value.coerceAtLeast(0.1f))
        ) {
            Surface(
                shape = nexusCutShape(7.dp),
                color = Color(0xCC110B1E),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFF22D3EE).copy(alpha = 0.85f)),
                shadowElevation = 12.dp
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = titleText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.5.sp,
                        color = Color(0xFFF4F4F5),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    // Slash accent bar
                    Box(
                        modifier = Modifier
                            .size(width = 120.dp, height = 2.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Color(0xFF22D3EE), Color(0xFFF59E0B), Color.Transparent)
                                )
                            )
                    )
                    if (!subText.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = subText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF9CA3AF),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
