package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.IchigoCrimson
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.IchigoGold
import com.example.ui.theme.IchigoViolet
import com.example.ui.theme.PlayfairDisplayFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class GuideTarget {
    MAGIN_ASSISTANT,
    UNIFIED_CAPTURE_BAR,
    MEDIA_ATTACH,
    GOOGLE_SEARCH,
    NAV_SAVED_TAB,
    NAV_YOUTUBE_TAB,
    SETTINGS_GEAR,
    DOCK_TOGGLE
}

val LocalGuideTargetRegistrar = staticCompositionLocalOf<(GuideTarget, Rect) -> Unit> { { _, _ -> } }

@Composable
fun Modifier.registerGuideTarget(target: GuideTarget): Modifier {
    val registrar = LocalGuideTargetRegistrar.current
    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            registrar(target, coords.boundsInRoot())
        }
    }
}

@Immutable
data class WalkthroughStepSpec(
    val target: GuideTarget,
    val title: String,
    val subtitle: String,
    val gestureHint: String,
    val codexTag: String,
    val accentColor: Color,
    val icon: ImageVector
)

object WalkthroughCatalog {
    val steps: List<WalkthroughStepSpec> = listOf(
        WalkthroughStepSpec(
            target = GuideTarget.MAGIN_ASSISTANT,
            title = "Live Magin AI & Memory Recall",
            subtitle = "Watch your captured thoughts organize automatically with smart tags and recall alerts. Tap 'Full AI' to chat, ask what to eat today, and auto-schedule memories by replying with a time.",
            gestureHint = "Tap 'Full AI' for smart recall & chat",
            codexTag = "CODEX I · INTENT IS DECREE",
            accentColor = IchigoCyan,
            icon = Icons.Rounded.AutoAwesome
        ),
        WalkthroughStepSpec(
            target = GuideTarget.UNIFIED_CAPTURE_BAR,
            title = "Tap to Write or Search Hands-Free",
            subtitle = "Tap the unified capture bar to expand the full-screen Writing Studio where you can write, attach links or reminders, Save to Memory, or tap G for Google Image/Text search. Or tap Mic to dictate.",
            gestureHint = "Tap bar to expand full-screen Writing Studio",
            codexTag = "CODEX II · LUMINOUS STILLNESS",
            accentColor = Color(0xFF38BDF8),
            icon = Icons.Rounded.Mic
        ),
        WalkthroughStepSpec(
            target = GuideTarget.MEDIA_ATTACH,
            title = "Attach Photos & Videos Instantly",
            subtitle = "Tap the plus-circle icon to pick photos or video clips from your gallery. Everything stays indexed cleanly inside your Memory Vault for instant recall.",
            gestureHint = "Tap ⊕ to attach images or videos",
            codexTag = "CODEX III · KEEPER OF CONSTELLATIONS",
            accentColor = IchigoViolet,
            icon = Icons.Rounded.AddCircleOutline
        ),
        WalkthroughStepSpec(
            target = GuideTarget.NAV_SAVED_TAB,
            title = "Pinterest-Style Memory Vault",
            subtitle = "Switch to Memory to browse your staggered masonry board of photos, videos, notes, anime character art, and recalls. Scroll to collapse the header or tap any video to watch.",
            gestureHint = "Tap Memory & scroll your memory grid",
            codexTag = "CODEX III · LIVING MEMORY",
            accentColor = Color(0xFFB366FF),
            icon = Icons.Rounded.PhotoLibrary
        ),
        WalkthroughStepSpec(
            target = GuideTarget.NAV_YOUTUBE_TAB,
            title = "Built-In YouTube Watch Studio",
            subtitle = "Open Watch to browse and play YouTube directly inside Absolution with synced sign-in. Tap the Star button anytime to save videos or creator channels into your vault.",
            gestureHint = "Tap Watch & tap ★ to save clips",
            codexTag = "CODEX V · UNBOUND IMAGINATION",
            accentColor = IchigoCrimson,
            icon = Icons.Rounded.PlayCircle
        ),
        WalkthroughStepSpec(
            target = GuideTarget.DOCK_TOGGLE,
            title = "Pin or Auto-Hide Navigation Dock",
            subtitle = "On the Plus studio tab, the bottom dock fades away after 6.5 seconds for distraction-free focus. Tap this top-right toggle to pin it open until you switch tabs or tap the screen.",
            gestureHint = "Tap corner toggle to pin or hide dock",
            codexTag = "CODEX II · ZERO FRICTION",
            accentColor = IchigoGold,
            icon = Icons.Rounded.Swipe
        )
    )
}

/**
 * Interactive first-launch anime spotlight walkthrough with a smoothly morphing neon
 * cutout, curved energy trajectory arc, and animated moving pointer cursor.
 */
@Composable
fun FirstLaunchGuideOverlay(
    targetBoundsInRoot: Map<GuideTarget, Rect>,
    hasDockToggle: Boolean,
    reducedMotion: Boolean,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSteps = remember(hasDockToggle) {
        if (hasDockToggle) {
            WalkthroughCatalog.steps
        } else {
            WalkthroughCatalog.steps.filterNot { it.target == GuideTarget.DOCK_TOGGLE }
        }
    }

    var currentStepIndex by rememberSaveable { mutableIntStateOf(0) }
    val clampedIndex = currentStepIndex.coerceIn(0, (activeSteps.size - 1).coerceAtLeast(0))
    val currentStep = activeSteps[clampedIndex]

    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }

    BackHandler(enabled = true) {
        if (clampedIndex > 0) {
            currentStepIndex = clampedIndex - 1
        } else {
            onComplete()
        }
    }

    val density = LocalDensity.current
    val paddingPx = with(density) { 8.dp.toPx() }
    val cornerRadiusPx = with(density) { 20.dp.toPx() }

    val rawTarget = targetBoundsInRoot[currentStep.target]
    val fallbackRect = remember(overlaySize) {
        val w = overlaySize.width.toFloat().coerceAtLeast(320f)
        val h = overlaySize.height.toFloat().coerceAtLeast(640f)
        Rect(
            left = w * 0.25f,
            top = h * 0.38f,
            right = w * 0.75f,
            bottom = h * 0.52f
        )
    }

    val resolvedTargetRect = remember(rawTarget, overlayOrigin, overlaySize, paddingPx, fallbackRect) {
        if (rawTarget != null && !rawTarget.isEmpty && overlaySize.width > 0 && overlaySize.height > 0) {
            val local = rawTarget.translate(-overlayOrigin.x, -overlayOrigin.y)
            Rect(
                left = (local.left - paddingPx).coerceIn(4f, overlaySize.width - 24f),
                top = (local.top - paddingPx).coerceIn(4f, overlaySize.height - 24f),
                right = (local.right + paddingPx).coerceIn(28f, overlaySize.width - 4f),
                bottom = (local.bottom + paddingPx).coerceIn(28f, overlaySize.height - 4f)
            )
        } else {
            fallbackRect
        }
    }

    // Spotlight glides between targets like spreading ink (long silky settle, no spring jolt).
    val moveSpring = remember { tween<Float>(640, easing = InkMotion.EaseOut) }

    val animLeft by animateFloatAsState(
        targetValue = resolvedTargetRect.left,
        animationSpec = if (reducedMotion) tween(120) else moveSpring,
        label = "spot_left"
    )
    val animTop by animateFloatAsState(
        targetValue = resolvedTargetRect.top,
        animationSpec = if (reducedMotion) tween(120) else moveSpring,
        label = "spot_top"
    )
    val animRight by animateFloatAsState(
        targetValue = resolvedTargetRect.right,
        animationSpec = if (reducedMotion) tween(120) else moveSpring,
        label = "spot_right"
    )
    val animBottom by animateFloatAsState(
        targetValue = resolvedTargetRect.bottom,
        animationSpec = if (reducedMotion) tween(120) else moveSpring,
        label = "spot_bottom"
    )

    val animSpotRect = Rect(animLeft, animTop, animRight, animBottom)
    val screenH = overlaySize.height.toFloat().coerceAtLeast(800f)
    val screenW = overlaySize.width.toFloat().coerceAtLeast(400f)
    val targetCenter = resolvedTargetRect.center
    val targetInUpperHalf = targetCenter.y < screenH * 0.46f

    // Moving pointer destination just outside the target edge, pointing cleanly into it
    val pointerGapPx = with(density) { 26.dp.toPx() }
    val pointerDest = remember(resolvedTargetRect, targetInUpperHalf, screenW, pointerGapPx) {
        val clampedX = resolvedTargetRect.center.x.coerceIn(screenW * 0.14f, screenW * 0.86f)
        val rawY = if (targetInUpperHalf) {
            resolvedTargetRect.bottom + pointerGapPx
        } else {
            resolvedTargetRect.top - pointerGapPx
        }
        Offset(clampedX, rawY.coerceIn(64f, screenH - 64f))
    }

    val pointerX by animateFloatAsState(
        targetValue = pointerDest.x,
        animationSpec = if (reducedMotion) tween(120) else tween(760, delayMillis = 60, easing = InkMotion.EaseOut),
        label = "pointer_x"
    )
    val pointerY by animateFloatAsState(
        targetValue = pointerDest.y,
        animationSpec = if (reducedMotion) tween(120) else tween(760, delayMillis = 60, easing = InkMotion.EaseOut),
        label = "pointer_y"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "guide_motion")
    val bobProgress by if (reducedMotion) {
        remember { mutableStateOf(0f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(820, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pointer_bob"
        )
    }

    val rippleProgress by if (reducedMotion) {
        remember { mutableStateOf(0.4f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "tap_ripple"
        )
    }

    val orbitAngle by if (reducedMotion) {
        remember { mutableStateOf(0f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(4600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbit_angle"
        )
    }

    val bobDistancePx = with(density) { 10.dp.toPx() }
    val pointerDeltaY = if (targetInUpperHalf) -bobProgress * bobDistancePx else bobProgress * bobDistancePx
    val livePointerPos = Offset(pointerX, pointerY + pointerDeltaY)

    fun advanceOrFinish() {
        if (clampedIndex < activeSteps.lastIndex) {
            currentStepIndex = clampedIndex + 1
        } else {
            onComplete()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                overlayOrigin = coords.positionInRoot()
            }
            .onSizeChanged { overlaySize = it }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {} // Swallow background taps cleanly so users engage with tour controls
            )
            .testTag("first_launch_guide_overlay")
    ) {
        // 1. Offscreen Cutout Dimming Scrim + Neon Targeting Frame + Trajectory Ribbon
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            // Obsidian dark scrim
            drawRect(color = Color(0xFF0A0612).copy(alpha = 0.80f))

            val holeWidth = (animSpotRect.width).coerceAtLeast(16f)
            val holeHeight = (animSpotRect.height).coerceAtLeast(16f)
            val holeTopLeft = Offset(animSpotRect.left, animSpotRect.top)
            val holeSize = Size(holeWidth, holeHeight)

            // Punch clear rounded spotlight cutout
            drawRoundRect(
                color = Color.Transparent,
                topLeft = holeTopLeft,
                size = holeSize,
                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                blendMode = BlendMode.Clear
            )

            // Outer glowing anime border around spotlight
            val accent = currentStep.accentColor
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(accent, IchigoCyan, IchigoViolet, IchigoGold, accent)
                ),
                topLeft = Offset(holeTopLeft.x - 2.dp.toPx(), holeTopLeft.y - 2.dp.toPx()),
                size = Size(holeSize.width + 4.dp.toPx(), holeSize.height + 4.dp.toPx()),
                cornerRadius = CornerRadius(cornerRadiusPx + 2.dp.toPx(), cornerRadiusPx + 2.dp.toPx()),
                style = Stroke(width = (2.4f + 1.2f * bobProgress).dp.toPx())
            )

            // Expanding tap ripple ring centered on the spotlighted UI element
            if (!reducedMotion) {
                val rippleAlpha = (1f - rippleProgress).coerceIn(0f, 1f) * 0.55f
                val rippleRadius = (minOf(holeSize.width, holeSize.height) * 0.35f) + rippleProgress * 26.dp.toPx()
                drawCircle(
                    color = accent.copy(alpha = rippleAlpha),
                    radius = rippleRadius,
                    center = animSpotRect.center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Anime corner HUD targeting brackets expanding smoothly
            val bracketExpand = bobProgress * 4.dp.toPx()
            val bLen = 14.dp.toPx()
            val bStroke = 2.8.dp.toPx()
            val bL = holeTopLeft.x - 6.dp.toPx() - bracketExpand
            val bT = holeTopLeft.y - 6.dp.toPx() - bracketExpand
            val bR = holeTopLeft.x + holeSize.width + 6.dp.toPx() + bracketExpand
            val bB = holeTopLeft.y + holeSize.height + 6.dp.toPx() + bracketExpand

            val bracketPath = Path().apply {
                // Top-left
                moveTo(bL, bT + bLen); lineTo(bL, bT); lineTo(bL + bLen, bT)
                // Top-right
                moveTo(bR - bLen, bT); lineTo(bR, bT); lineTo(bR, bT + bLen)
                // Bottom-right
                moveTo(bR, bB - bLen); lineTo(bR, bB); lineTo(bR - bLen, bB)
                // Bottom-left
                moveTo(bL + bLen, bB); lineTo(bL, bB); lineTo(bL, bB - bLen)
            }
            drawPath(
                path = bracketPath,
                color = IchigoCyan.copy(alpha = 0.92f),
                style = Stroke(width = bStroke, cap = StrokeCap.Round)
            )

            // Curved glowing energy trajectory ribbon from opposite card half toward the moving pointer
            val cardAnchorY = if (targetInUpperHalf) size.height * 0.62f else size.height * 0.36f
            val cardAnchor = Offset(size.width * 0.5f, cardAnchorY)
            val ctrlX = (cardAnchor.x + livePointerPos.x) * 0.5f + if (livePointerPos.x < size.width * 0.5f) 48.dp.toPx() else -48.dp.toPx()
            val ctrlY = (cardAnchor.y + livePointerPos.y) * 0.5f
            val ribbonPath = Path().apply {
                moveTo(cardAnchor.x, cardAnchor.y)
                quadraticTo(ctrlX, ctrlY, livePointerPos.x, livePointerPos.y)
            }
            drawPath(
                path = ribbonPath,
                brush = Brush.linearGradient(
                    colors = listOf(accent.copy(alpha = 0.15f), IchigoCyan.copy(alpha = 0.85f))
                ),
                style = Stroke(
                    width = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), phase = -rippleProgress * 56f)
                )
            )

            // Traveling energy orb along the quadratic Bezier curve
            if (!reducedMotion) {
                val t = rippleProgress
                val inv = 1f - t
                val orbX = inv * inv * cardAnchor.x + 2 * inv * t * ctrlX + t * t * livePointerPos.x
                val orbY = inv * inv * cardAnchor.y + 2 * inv * t * ctrlY + t * t * livePointerPos.y
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, accent, Color.Transparent),
                        center = Offset(orbX, orbY),
                        radius = 12.dp.toPx()
                    ),
                    radius = 12.dp.toPx(),
                    center = Offset(orbX, orbY)
                )
            }

            // Orbiting anime sparks around the pointer tip
            if (!reducedMotion) {
                val baseRad = orbitAngle * (PI / 180.0)
                val r = 24.dp.toPx()
                for (i in 0 until 4) {
                    val ang = baseRad + i * (PI / 2.0)
                    val sx = livePointerPos.x + (cos(ang) * r).toFloat()
                    val sy = livePointerPos.y + (sin(ang) * r).toFloat()
                    drawCircle(
                        color = if (i % 2 == 0) IchigoCyan else accent,
                        radius = 2.5.dp.toPx(),
                        center = Offset(sx, sy)
                    )
                }
            }
        }

        // Transparent tappable overlay over the spotlight hole itself so users can tap the highlighted feature to advance
        Box(
            modifier = Modifier
                .offset { IntOffset(animSpotRect.left.roundToInt(), animSpotRect.top.roundToInt()) }
                .size(
                    width = with(density) { animSpotRect.width.coerceAtLeast(48f).toDp() },
                    height = with(density) { animSpotRect.height.coerceAtLeast(48f).toDp() }
                )
                .clip(nexusCutShape(12.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { advanceOrFinish() }
                )
        )

        // 2. Moving Animated Pointer Cursor Badge pointing directly at the highlighted element
        val pointerBadgeHalfPx = with(density) { 24.dp.toPx() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset {
                    IntOffset(
                        (livePointerPos.x - pointerBadgeHalfPx).roundToInt(),
                        (livePointerPos.y - pointerBadgeHalfPx).roundToInt()
                    )
                }
                .size(48.dp)
                .testTag("walkthrough_moving_pointer")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (targetInUpperHalf) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = IchigoCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0E1424),
                    border = BorderStroke(
                        2.dp,
                        Brush.linearGradient(listOf(IchigoCyan, currentStep.accentColor, IchigoGold))
                    ),
                    shadowElevation = 10.dp,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = "Pointer highlighting ${currentStep.title}",
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
                if (!targetInUpperHalf) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = IchigoCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // 3. Adaptive Neon Instruction Card (positioned opposite the spotlighted target)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(120)) togetherWith fadeOut(tween(100))
                    } else {
                        InkTransitions.swap()
                    }
                },
                label = "guide_step_card",
                modifier = Modifier
                    .align(if (targetInUpperHalf) Alignment.BottomCenter else Alignment.TopCenter)
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
            ) { step ->
                Surface(
                    shape = nexusCutShape(14.dp),
                    color = Color(0xFF120B1F).copy(alpha = 0.96f),
                    border = BorderStroke(
                        1.5.dp,
                        Brush.linearGradient(
                            colors = listOf(step.accentColor, IchigoCyan, IchigoViolet, IchigoGold)
                        )
                    ),
                    shadowElevation = 16.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("walkthrough_instruction_card")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        // Top Meta Row: Codex Tag + Step Counter + Skip
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = step.accentColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, step.accentColor.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "${step.codexTag} · ${clampedIndex + 1}/${activeSteps.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = step.accentColor,
                                    letterSpacing = 0.6.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }

                            TextButton(
                                onClick = onComplete,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("walkthrough_skip_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Skip",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }

                        // Feature Icon + Title
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = nexusCutShape(8.dp),
                                color = step.accentColor.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, step.accentColor.copy(alpha = 0.55f)),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = step.icon,
                                        contentDescription = null,
                                        tint = step.accentColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = PlayfairDisplayFontFamily,
                                    fontSize = 19.sp
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFFF8FAFC)
                            )
                        }

                        // Clear Explanation
                        Text(
                            text = step.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFCBD5E1),
                            lineHeight = 21.sp
                        )

                        // Gesture Cue Pill
                        Surface(
                            shape = nexusCutShape(7.dp),
                            color = Color(0xFF141B2D),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = null,
                                    tint = IchigoCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = step.gestureHint,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = IchigoCyan
                                )
                            }
                        }

                        // Clickable Neon Progress Dots
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            activeSteps.forEachIndexed { idx, s ->
                                val selected = idx == clampedIndex
                                Box(
                                    modifier = Modifier
                                        .height(7.dp)
                                        .width(if (selected) 24.dp else 7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                selected -> s.accentColor
                                                idx < clampedIndex -> IchigoCyan.copy(alpha = 0.55f)
                                                else -> Color.White.copy(alpha = 0.22f)
                                            }
                                        )
                                        .clickable { currentStepIndex = idx }
                                )
                            }
                        }

                        // Action Controls: Back + Next / Enter Vault
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (clampedIndex > 0) {
                                OutlinedButton(
                                    onClick = { currentStepIndex = clampedIndex - 1 },
                                    shape = nexusCutShape(8.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("walkthrough_back_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Previous step",
                                        tint = Color(0xFFF8FAFC),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Back", color = Color(0xFFF8FAFC), fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Button(
                                onClick = { advanceOrFinish() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = step.accentColor,
                                    contentColor = if (step.accentColor == IchigoGold || step.accentColor == IchigoCyan) {
                                        Color(0xFF0B0613)
                                    } else {
                                        Color.White
                                    }
                                ),
                                shape = nexusCutShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("walkthrough_next_btn")
                            ) {
                                Text(
                                    text = if (clampedIndex == activeSteps.lastIndex) "Start Using Vault" else "Next Stop",
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
