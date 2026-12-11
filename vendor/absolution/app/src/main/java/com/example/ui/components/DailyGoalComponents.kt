package com.example.ui.components

import com.example.engine.studio.absEditable
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.ui.theme.IchigoCrimson
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.IchigoGold
import com.example.ui.theme.IchigoViolet
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.YtEmerald
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

@Immutable
data class DailyTaskStats(
    val completedTasks: Int = 0,
    val totalTasks: Int = 0,
    val tasksProgress: Float = 0f
) {
    val progressPercent: Int get() = (tasksProgress * 100f).roundToInt().coerceIn(0, 100)
    val isAchieved: Boolean get() = totalTasks > 0 && tasksProgress >= 1f
}

fun computeDailyTaskStats(memories: List<MemoryItem>): DailyTaskStats {
    val taskItems = memories.filter {
        it.actionableTask ||
            it.reminderAtMillis != null ||
            it.subtasks.isNotEmpty() ||
            it.statusEnum == MemoryStatus.COMPLETED
    }
    val total = taskItems.size
    val completed = taskItems.count { it.statusEnum == MemoryStatus.COMPLETED }
    val progress = if (total > 0) (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    return DailyTaskStats(
        completedTasks = completed,
        totalTasks = total,
        tasksProgress = progress
    )
}

/**
 * Compact Daily Goal progress card shown in the Memory tab.
 * Pulses a visual "Daily Goal" indicator when 0 tasks are completed yet.
 */
@Composable
fun DailyTaskProgressCard(
    stats: DailyTaskStats,
    reducedMotion: Boolean = false,
    onCelebrateClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = stats.tasksProgress,
        animationSpec = if (reducedMotion) tween(120) else tween(900, easing = InkMotion.EaseOut),
        label = "daily_tasks_progress_bar"
    )

    val needsFirstTaskPulse = stats.completedTasks == 0 && !reducedMotion
    val pulseTransition = rememberInfiniteTransition(label = "daily_goal_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (needsFirstTaskPulse) 1.12f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = InkMotion.EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "daily_goal_pulse_scale"
    )
    val pulseGlowAlpha by pulseTransition.animateFloat(
        initialValue = if (needsFirstTaskPulse) 0.25f else 0.14f,
        targetValue = if (needsFirstTaskPulse) 0.72f else 0.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = InkMotion.EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "daily_goal_pulse_alpha"
    )

    val accentColor = when {
        stats.isAchieved -> YtEmerald
        stats.completedTasks == 0 -> IchigoGold
        else -> IchigoCyan
    }

    Surface(
        shape = nexusCutShape(11.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (stats.isAchieved) {
                YtEmerald.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier.absEditable("card.dailygoal", "Daily goal card")
            .fillMaxWidth()
            .then(
                if (stats.isAchieved) {
                    Modifier
                        .clip(nexusCutShape(11.dp))
                        .clickable(onClick = onCelebrateClick)
                } else {
                    Modifier
                }
            )
            .testTag("progress_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Pulsing Daily Goal indicator when no tasks are completed yet
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .graphicsLayer {
                                scaleX = if (needsFirstTaskPulse) pulseScale else 1f
                                scaleY = if (needsFirstTaskPulse) pulseScale else 1f
                            }
                            .testTag("daily_goal_pulse_indicator")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = pulseGlowAlpha * 0.45f))
                        )
                        Surface(
                            shape = CircleShape,
                            color = accentColor.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = pulseGlowAlpha)),
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when {
                                        stats.isAchieved -> Icons.Rounded.CheckCircle
                                        stats.completedTasks == 0 -> Icons.Rounded.Flag
                                        else -> Icons.Rounded.Bolt
                                    },
                                    contentDescription = "Daily Goal",
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = if (stats.isAchieved) "Daily Goal Achieved" else "Daily Goal",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                stats.totalTasks == 0 -> "Complete a reminder or task to spark momentum"
                                stats.completedTasks == 0 -> "Tap a task check to start today's streak"
                                stats.isAchieved -> "All ${stats.totalTasks} tasks cleared · Tap to celebrate"
                                else -> "${stats.completedTasks} of ${stats.totalTasks} completed · Keep going"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(50),
                    color = accentColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "${stats.progressPercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Black,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Sleek horizontal progress track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                colors = if (stats.isAchieved) {
                                    listOf(IchigoCyan, YtEmerald)
                                } else {
                                    listOf(accentColor, IchigoCyan)
                                }
                            )
                        )
                )
            }
        }
    }
}

private data class CelebrationParticle(
    val angleRad: Float,
    val speedFactor: Float,
    val radiusDp: Float,
    val color: Color,
    val spinSpeed: Float
)

/**
 * Full-screen celebratory modal animation triggered automatically when `tasksProgress` reaches 100%.
 */
@Composable
fun DailyGoalAchievedModal(
    completedTasks: Int,
    totalTasks: Int,
    reducedMotion: Boolean = false,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val cardScale = remember { Animatable(if (reducedMotion) 1f else 0.76f) }
    val cardAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val burstProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val percentCounter = remember { Animatable(if (reducedMotion) 100f else 0f) }

    val particles = remember {
        val palette = listOf(IchigoCyan, IchigoGold, YtEmerald, IchigoCrimson, IchigoViolet, Color.White)
        List(34) { idx ->
            val angleDeg = (idx * (360f / 34f)) + ((idx % 3) * 5f)
            CelebrationParticle(
                angleRad = (angleDeg * PI / 180.0).toFloat(),
                speedFactor = 0.62f + ((idx * 17) % 10) * 0.06f,
                radiusDp = (3.5f + (idx % 4) * 1.6f),
                color = palette[idx % palette.size],
                spinSpeed = if (idx % 2 == 0) 240f else -200f
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "goal_modal_halo")
    val haloRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "goal_modal_halo_spin"
    )
    val ringPulse by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = InkMotion.EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "goal_modal_ring_pulse"
    )

    LaunchedEffect(Unit) {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (!reducedMotion) {
            launch {
                cardAlpha.animateTo(1f, tween(320, easing = InkMotion.EaseOut))
            }
            launch {
                cardScale.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(620, easing = InkMotion.EaseOut)
                )
            }
            launch {
                burstProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(1500, easing = InkMotion.EaseOut)
                )
            }
            launch {
                percentCounter.animateTo(
                    targetValue = 100f,
                    animationSpec = tween(720, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                )
            }
        }
    }

    BackHandler(onBack = onDismiss)

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ImmersiveDialogSystemBarsEffect()

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .clickable(onClick = onDismiss)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp)
                .testTag("daily_goal_achieved_modal")
        ) {
            // Celebratory particle burst + shockwave rings behind modal card
            if (!reducedMotion) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val p = burstProgress.value
                    val maxRadius = size.minDimension * 0.56f

                    if (p < 0.96f) {
                        val ringAlpha = (1f - p).coerceIn(0f, 1f) * 0.55f
                        drawCircle(
                            color = IchigoCyan.copy(alpha = ringAlpha),
                            radius = maxRadius * p,
                            center = center,
                            style = Stroke(width = 3.dp.toPx() * (1f - p * 0.5f))
                        )
                        drawCircle(
                            color = IchigoGold.copy(alpha = ringAlpha * 0.7f),
                            radius = (maxRadius * 0.72f * p),
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }

                    val particleFade = when {
                        p < 0.15f -> p / 0.15f
                        p > 0.75f -> ((1f - p) / 0.25f).coerceIn(0f, 1f)
                        else -> 1f
                    }
                    if (particleFade > 0.01f) {
                        particles.forEachIndexed { idx, pt ->
                            val dist = maxRadius * pt.speedFactor * p
                            val gravityY = 64.dp.toPx() * p * p
                            val x = center.x + cos(pt.angleRad) * dist
                            val y = center.y + sin(pt.angleRad) * dist + gravityY
                            rotate(degrees = pt.spinSpeed * p, pivot = Offset(x, y)) {
                                if (idx % 2 == 0) {
                                    drawCircle(
                                        color = pt.color.copy(alpha = particleFade * 0.92f),
                                        radius = pt.radiusDp.dp.toPx(),
                                        center = Offset(x, y)
                                    )
                                } else {
                                    val side = pt.radiusDp.dp.toPx() * 1.65f
                                    drawRect(
                                        color = pt.color.copy(alpha = particleFade * 0.9f),
                                        topLeft = Offset(x - side / 2f, y - side / 2f),
                                        size = androidx.compose.ui.geometry.Size(side, side)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = nexusCutShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(IchigoCyan, YtEmerald, IchigoGold)
                    )
                ),
                shadowElevation = 18.dp,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = cardScale.value
                        scaleY = cardScale.value
                        alpha = cardAlpha.value
                    }
                    .clickable(enabled = false) {}
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp)
                ) {
                    // Rotating Neon Crest & Trophy
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(96.dp)
                            .graphicsLayer {
                                if (!reducedMotion) {
                                    scaleX = ringPulse
                                    scaleY = ringPulse
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            rotate(if (reducedMotion) 0f else haloRotation) {
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        listOf(IchigoCyan, YtEmerald, IchigoGold, IchigoCyan)
                                    ),
                                    startAngle = 0f,
                                    sweepAngle = 300f,
                                    useCenter = false,
                                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = YtEmerald.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.55f)),
                            modifier = Modifier.size(72.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.EmojiEvents,
                                    contentDescription = "Daily Goal Trophy",
                                    tint = IchigoGold,
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = YtEmerald.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, YtEmerald.copy(alpha = 0.45f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = YtEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "DAILY GOAL ACHIEVED · ${percentCounter.value.roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.9.sp,
                                color = YtEmerald
                            )
                        }
                    }

                    Text(
                        text = "Every Task Cleared!",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = PlayfairDisplayFontFamily
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "You completed $completedTasks of $totalTasks tasks today (100%). Your Absolution memory streak is locked in.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(Modifier.height(4.dp))

                    Button(
                        onClick = onDismiss,
                        shape = nexusCutShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IchigoCyan,
                            contentColor = Color(0xFF110B1E)
                        ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("daily_goal_dismiss_btn")
                    ) {
                        Text(
                            text = "Keep Momentum",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
