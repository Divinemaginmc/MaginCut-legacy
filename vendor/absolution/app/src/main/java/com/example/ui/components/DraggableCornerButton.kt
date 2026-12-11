package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.RecallTab
import com.example.ui.theme.IchigoCyan
import kotlin.math.roundToInt

/**
 * Freeform Draggable Floating Corner Back / Dock Control.
 * - Positioned cleanly at top-left (or saved custom location).
 * - Can be freely dragged across the screen and remembers its location.
 * - Back button on Memory & YouTube tabs returns immediately to Plus tab.
 * - On Plus tab, toggles the floating action bars.
 */
@Composable
fun DraggableCornerButton(
    currentTab: RecallTab,
    showFloatingBars: Boolean,
    showDockGlowPulse: Boolean,
    showDockRevealTooltip: Boolean,
    initialOffsetX: Float,
    initialOffsetY: Float,
    onOffsetChanged: (Float, Float) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var offsetX by remember(initialOffsetX) { mutableFloatStateOf(initialOffsetX) }
    var offsetY by remember(initialOffsetY) { mutableFloatStateOf(initialOffsetY) }

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                        offsetY += dragAmount.y
                    },
                    onDragEnd = {
                        onOffsetChanged(offsetX, offsetY)
                    }
                )
            }
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                    .testTag(
                        if (currentTab == RecallTab.ADD) "toggle_floating_bars_btn"
                        else "corner_back_to_plus_btn"
                    )
            ) {
                if (currentTab == RecallTab.ADD && showDockGlowPulse) {
                    // The pulse animation only runs while the ring is shown (it used to tick every
                    // frame for the whole session, keeping the UI thread busy).
                    DockGlowRing()
                }

                Surface(
                    shape = CircleShape,
                    color = if (currentTab == RecallTab.ADD && showDockGlowPulse) {
                        IchigoCyan.copy(alpha = 0.24f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                    },
                    border = BorderStroke(
                        width = if (currentTab == RecallTab.ADD && showDockGlowPulse) 1.5.dp else 1.dp,
                        color = if (currentTab == RecallTab.ADD && showDockGlowPulse) {
                            IchigoCyan
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
                        }
                    ),
                    shadowElevation = 4.dp,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when {
                                currentTab != RecallTab.ADD -> Icons.AutoMirrored.Rounded.ArrowBack
                                showFloatingBars -> Icons.Rounded.Close
                                else -> Icons.Rounded.MoreHoriz
                            },
                            contentDescription = when {
                                currentTab != RecallTab.ADD -> "Back to Plus tab"
                                showFloatingBars -> "Hide bottom bar"
                                else -> "Show bottom bar"
                            },
                            tint = when {
                                currentTab == RecallTab.ADD && showDockGlowPulse -> IchigoCyan
                                currentTab == RecallTab.ADD && showFloatingBars -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = currentTab == RecallTab.ADD && showDockRevealTooltip,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(250))
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF101827),
                    border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.7f)),
                    shadowElevation = 6.dp
                ) {
                    Text(
                        text = "Tap icon to show bar",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = IchigoCyan,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DockGlowRing() {
    val glowTransition = rememberInfiniteTransition(label = "dock_toggle_glow")
    val glowScale by glowTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "dock_glow_scale"
    )
    val glowAlpha by glowTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "dock_glow_alpha"
    )
    Box(
        modifier = Modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = glowScale
                scaleY = glowScale
                alpha = glowAlpha
            }
            .border(2.5.dp, IchigoCyan, CircleShape)
    )
}
