package com.example.social

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * 📸 Share Card: renders a roast / leaderboard / victory card as a 1080×1350 PNG with the
 * "Absolution • Powered by MAGIN-X" footer, then opens the system share sheet.
 */
object ShareCard {
    private const val W = 1080
    private const val H = 1350

    data class Spec(
        val kicker: String,       // "🔥 MAGIN-X ROAST", "👑 LEADERBOARD"
        val title: String,        // main line
        val body: String,         // quote / list
        val accent: Int = 0xFFFF2E9A.toInt()
    )

    private fun typeface(context: Context): Typeface = runCatching {
        val id = context.resources.getIdentifier("chakra_petch_bold", "font", context.packageName)
        if (id != 0) ResourcesCompat.getFont(context, id) else null
    }.getOrNull() ?: Typeface.DEFAULT_BOLD

    fun render(context: Context, spec: Spec): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val tf = typeface(context)
        // background
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, 0f, H.toFloat(), intArrayOf(0xFF2A0A1E.toInt(), 0xFF14040D.toInt(), 0xFF07020A.toInt()), null, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)
        val glow = Paint().apply { shader = RadialGradient(W * 0.8f, H * 0.15f, 620f, intArrayOf((spec.accent and 0x00FFFFFF) or 0x66000000, 0x00000000), null, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), glow)
        val glow2 = Paint().apply { shader = RadialGradient(W * 0.1f, H * 0.9f, 560f, intArrayOf(0x5522E5FF, 0x00000000), null, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), glow2)
        // pixel grid
        val grid = Paint().apply { color = 0x0FFFFFFF }
        var x = 0f
        while (x < W) { c.drawRect(x, 0f, x + 2f, H.toFloat(), grid); x += 54f }
        var y = 0f
        while (y < H) { c.drawRect(0f, y, W.toFloat(), y + 2f, grid); y += 54f }
        // card glass
        val card = RectF(70f, 150f, W - 70f, H - 210f)
        c.drawRoundRect(card, 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26FFFFFF })
        c.drawRoundRect(card, 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 5f
            shader = LinearGradient(card.left, card.top, card.right, card.bottom, intArrayOf(spec.accent, 0xFF9B5CFF.toInt(), 0xFF22E5FF.toInt()), null, Shader.TileMode.CLAMP)
        })
        // header brand
        val brand = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 44f; color = 0xFFFFFFFF.toInt(); letterSpacing = 0.18f }
        c.drawText("ABSOLUTION", 90f, 105f, brand)
        // kicker
        val kick = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 46f; color = spec.accent; letterSpacing = 0.06f }
        c.drawText(spec.kicker.take(40), card.left + 60f, card.top + 110f, kick)
        // title
        val titleP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 76f; color = 0xFFFFFFFF.toInt() }
        val tl = layout(spec.title.take(120), titleP, (card.width() - 120f).toInt(), 1.05f)
        c.save(); c.translate(card.left + 60f, card.top + 150f); tl.draw(c); c.restore()
        // body
        val bodyP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(tf, Typeface.NORMAL); textSize = 48f; color = 0xFFD9CBE6.toInt() }
        val maxBodyH = card.bottom - (card.top + 190f + tl.height) - 60f
        var body = spec.body.take(600)
        var bl = layout(body, bodyP, (card.width() - 120f).toInt(), 1.2f)
        while (bl.height > maxBodyH && body.length > 40) {
            body = body.dropLast(40).trimEnd() + "…"
            bl = layout(body, bodyP, (card.width() - 120f).toInt(), 1.2f)
        }
        c.save(); c.translate(card.left + 60f, card.top + 190f + tl.height); bl.draw(c); c.restore()
        // footer
        val foot = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 42f; color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER }
        c.drawText("Absolution • Powered by MAGIN-X", W / 2f, H - 110f, foot)
        val bar = Paint().apply { shader = LinearGradient(W * 0.25f, 0f, W * 0.75f, 0f, intArrayOf(0x00FF2E9A, 0xFFFF2E9A.toInt(), 0xFF22E5FF.toInt(), 0x0022E5FF), null, Shader.TileMode.CLAMP) }
        c.drawRect(W * 0.2f, H - 80f, W * 0.8f, H - 74f, bar)
        return bmp
    }

    @Suppress("DEPRECATION")
    private fun layout(text: String, paint: TextPaint, width: Int, spacing: Float): StaticLayout =
        if (Build.VERSION.SDK_INT >= 23) StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setLineSpacing(0f, spacing).build()
        else StaticLayout(text, paint, width, Layout.Alignment.ALIGN_NORMAL, spacing, 0f, false)

    /** Renders, saves to cache/share_cards and opens the share sheet. Returns false on failure. */
    suspend fun share(context: Context, spec: Spec): Boolean {
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "share_cards").apply { mkdirs() }
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(8)?.forEach { it.delete() }
                val f = File(dir, "absolution_${System.currentTimeMillis()}.png")
                val bmp = render(context, spec)
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                f
            }.getOrNull()
        } ?: return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "${spec.title} — Absolution • Powered by MAGIN-X")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share card").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
