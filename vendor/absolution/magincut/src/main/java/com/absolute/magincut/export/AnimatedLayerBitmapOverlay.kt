package com.absolute.magincut.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.StaticOverlaySettings
import com.absolute.magincut.data.OverlayLayerEntity
import com.absolute.magincut.motion.MotionPreset
import com.absolute.magincut.motion.TitlePlacement
import com.absolute.magincut.motion.motionFrame
import com.absolute.magincut.timeline.StickerPreset

/**
 * Renders a persisted [OverlayLayerEntity] (either animated motion title or sticker badge)
 * directly into Media3 Transformer's OpenGL overlay pipeline during MP4 export.
 */
@UnstableApi
class AnimatedLayerBitmapOverlay(
    private val layer: OverlayLayerEntity,
    private val targetWidth: Int
) : BitmapOverlay() {

    private val preset = MotionPreset.fromId(layer.preset)
    private val placement = TitlePlacement.fromId(layer.placement)
    private val sticker = if (layer.kind == "STICKER") StickerPreset.fromId(layer.text) else null

    private var cachedShownChars = -1
    private var cachedBitmap: Bitmap? = null

    private fun renderBitmapForChars(shownChars: Int): Bitmap {
        val canvasWidth = (targetWidth * 0.86f).toInt().coerceIn(360, 1080)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = layer.colorHex.toInt()
            textSize = if (sticker != null) canvasWidth * 0.052f else canvasWidth * 0.068f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setShadowLayer(6f, 0f, 3f, android.graphics.Color.argb(180, 0, 0, 0))
        }

        val fullText = sticker?.badgeText ?: layer.text
        val visibleText = if (shownChars < 0 || shownChars >= fullText.length) {
            fullText
        } else {
            val cpCount = fullText.codePointCount(0, fullText.length)
            val clamped = shownChars.coerceIn(0, cpCount)
            fullText.substring(0, fullText.offsetByCodePoints(0, clamped)).ifEmpty { " " }
        }

        val maxTextWidth = (canvasWidth - 48).coerceAtLeast(120)
        val layout = StaticLayout.Builder.obtain(visibleText, 0, visibleText.length, textPaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()

        var maxLineW = 0f
        for (i in 0 until layout.lineCount) {
            maxLineW = maxOf(maxLineW, layout.getLineWidth(i))
        }

        val padH = if (sticker != null) 28 else 26
        val padV = if (sticker != null) 14 else 16
        val bmpW = (maxLineW.toInt() + padH * 2).coerceIn(64, canvasWidth)
        val bmpH = (layout.height + padV * 2).coerceIn(48, canvasWidth)

        val bmp = Bitmap.createBitmap(bmpW.coerceAtLeast(2), bmpH.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgInt = (sticker?.bgHex ?: layer.bgColorHex).toInt()
        if ((bgInt ushr 24) > 0) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = bgInt
                style = Paint.Style.FILL
            }
            val radius = if (sticker != null) bmpH * 0.48f else 22f
            canvas.drawRoundRect(RectF(0f, 0f, bmpW.toFloat(), bmpH.toFloat()), radius, radius, bgPaint)
            if (sticker != null) {
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = (sticker.accentHex.toInt() and 0x00FFFFFF) or 0x77000000
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                canvas.drawRoundRect(RectF(2f, 2f, bmpW - 2f, bmpH - 2f), radius, radius, borderPaint)
            }
        }

        if (sticker != null) {
            textPaint.color = sticker.accentHex.toInt()
        }
        canvas.save()
        canvas.translate((bmpW - maxTextWidth) / 2f, padV.toFloat())
        layout.draw(canvas)
        canvas.restore()
        return bmp
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val frame = motionFrame(preset, layer.startUs, layer.endUs, presentationTimeUs)
        val fullText = sticker?.badgeText ?: layer.text
        val cpCount = fullText.codePointCount(0, fullText.length)
        val shown = if (preset == MotionPreset.TYPEWRITER && frame.visible) {
            (cpCount * frame.revealedFraction).toInt().coerceIn(1, cpCount.coerceAtLeast(1))
        } else {
            cpCount
        }
        if (cachedBitmap == null || cachedShownChars != shown) {
            cachedBitmap?.recycle()
            cachedBitmap = renderBitmapForChars(shown)
            cachedShownChars = shown
        }
        return cachedBitmap!!
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val frame = motionFrame(preset, layer.startUs, layer.endUs, presentationTimeUs)
        if (!frame.visible) {
            return StaticOverlaySettings.Builder().setAlphaScale(0f).build()
        }
        val baseX = layer.offsetX.coerceIn(-0.85f, 0.85f)
        val baseY = (placement.anchorY + layer.offsetY).coerceIn(-0.88f, 0.88f)
        val anchorX = (baseX + frame.offsetX * 2f).coerceIn(-0.95f, 0.95f)
        val anchorY = (baseY - frame.offsetY * 2f).coerceIn(-0.95f, 0.95f)
        val finalScale = (layer.scale * frame.scale).coerceIn(0.3f, 3.0f)

        return StaticOverlaySettings.Builder()
            .setAlphaScale(frame.alpha.coerceIn(0f, 1f))
            .setScale(finalScale, finalScale)
            .setBackgroundFrameAnchor(anchorX, anchorY)
            .setOverlayFrameAnchor(0f, 0f)
            .build()
    }

    override fun release() {
        cachedBitmap?.recycle()
        cachedBitmap = null
        super.release()
    }
}
