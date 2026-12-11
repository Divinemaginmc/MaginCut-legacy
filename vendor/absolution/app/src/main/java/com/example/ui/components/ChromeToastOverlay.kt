package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianPrimaryText

internal val ChromeBorderBrush = Brush.linearGradient(
    listOf(
        IchigoCyan.copy(alpha = 0.62f),
        com.example.ui.theme.NeonViolet.copy(alpha = 0.34f),
        com.example.ui.theme.NeonMagenta.copy(alpha = 0.58f)
    )
)

/** Small animated pill toast with a spinning shuriken, used inside full-screen dialogs. */
@Composable
fun ChromeToastOverlay(
    message: String?,
    modifier: Modifier = Modifier
) {
    var lastText by remember { mutableStateOf("") }
    if (!message.isNullOrBlank()) lastText = message

    val spinTransition = rememberInfiniteTransition(label = "chrome_toast_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "chrome_toast_angle"
    )

    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it },
        exit = fadeOut(tween(320)) + slideOutVertically(tween(320)) { it },
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = Color(0xFF141B29).copy(alpha = 0.96f),
            border = BorderStroke(1.dp, ChromeBorderBrush),
            tonalElevation = 8.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                NarutoShurikenIcon(
                    tint = IchigoCyan,
                    rotationDegrees = spinAngle,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = message ?: lastText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = ObsidianPrimaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
