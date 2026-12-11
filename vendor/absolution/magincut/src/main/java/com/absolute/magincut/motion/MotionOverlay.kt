package com.absolute.magincut.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.magincut.data.OverlayLayerEntity
import com.absolute.magincut.timeline.StickerPreset

/** Drawn inside the fitted video aspect rectangle during live CompositionPlayer preview. */
@Composable
fun MotionOverlay(
    layers: List<OverlayLayerEntity>,
    timelineUs: Long,
    selectedOverlayId: String?,
    onSelectOverlay: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier) {
        val viewportWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewportHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val baseTitleSize = (maxWidth.value / 13f).coerceIn(13f, 30f)

        layers.forEach { layer ->
            val preset = MotionPreset.fromId(layer.preset)
            val placement = TitlePlacement.fromId(layer.placement)
            val frame = motionFrame(preset, layer.startUs, layer.endUs, timelineUs)
            if (!frame.visible) return@forEach

            val sticker = if (layer.kind == "STICKER") StickerPreset.fromId(layer.text) else null
            val fullText = sticker?.badgeText ?: layer.text
            val count = fullText.codePointCount(0, fullText.length)
            val shown = (count * frame.revealedFraction).toInt().coerceIn(0, count)
            val displayed = fullText.substring(0, fullText.offsetByCodePoints(0, shown))
            val isSelected = layer.id == selectedOverlayId

            val align = when (placement) {
                TitlePlacement.TOP -> Alignment.TopCenter
                TitlePlacement.CENTER -> Alignment.Center
                TitlePlacement.BOTTOM -> Alignment.BottomCenter
            }

            val textColor = sticker?.let { Color(it.accentHex) } ?: Color(layer.colorHex)
            val bgColor = sticker?.let { Color(it.bgHex) } ?: Color(layer.bgColorHex)
            val shape = if (sticker != null) RoundedCornerShape(50) else RoundedCornerShape(8.dp)
            val borderMod = when {
                isSelected -> Modifier.border(1.5.dp, Color(0xFF00CAE0), shape)
                sticker != null -> Modifier.border(1.dp, Color(sticker.accentHex).copy(alpha = 0.45f), shape)
                else -> Modifier
            }

            Box(
                modifier = Modifier
                    .align(align)
                    .padding(horizontal = 12.dp, vertical = maxHeight * 0.09f)
                    .graphicsLayer {
                        alpha = frame.alpha
                        scaleX = frame.scale * layer.scale
                        scaleY = frame.scale * layer.scale
                        translationX = viewportWidthPx * (layer.offsetX * 0.5f + frame.offsetX)
                        translationY = viewportHeightPx * (layer.offsetY * 0.5f + frame.offsetY)
                    }
                    .then(borderMod)
                    .background(bgColor, shape)
                    .clickable { onSelectOverlay(layer.id) }
                    .padding(horizontal = if (sticker != null) 12.dp else 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = displayed,
                    style = TextStyle(
                        color = textColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (if (sticker != null) baseTitleSize * 0.82f else baseTitleSize).sp,
                        textAlign = TextAlign.Center,
                        shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(1f, 2f), 4f)
                    ),
                    maxLines = 4
                )
            }
        }
    }
}
