package com.example.ui.chat

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================ procedural pixel dragon

/**
 * A living, breathing pixel-art Ender Dragon. Instead of two stiff flip-book frames, it is redrawn
 * every frame at low resolution (wing flap angle, tail wave, neck bob, opening jaw, glowing eye)
 * and scaled up with nearest-neighbour filtering — so it keeps the crisp pixel look but moves
 * like a real creature.
 */
class PixelDragonRenderer(private val w: Int = 80, private val h: Int = 50) {
    private val bmp: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    private val c = android.graphics.Canvas(bmp)
    private val image: ImageBitmap = bmp.asImageBitmap()
    private fun paint(color: Long, stroke: Boolean = false) = Paint().apply {
        isAntiAlias = false
        this.color = color.toInt()
        if (stroke) { style = Paint.Style.STROKE; strokeWidth = 1f }
    }
    private val body = paint(0xFF141218)
    private val rim = paint(0xFF2E2840)
    private val belly = paint(0xFF231E2E)
    private val wingFar = paint(0xFF22113A)
    private val wingNear = paint(0xFF3A1D5C)
    private val wingHi = paint(0xFF5E2F91)
    private val boneLine = paint(0xFF0A090D, stroke = true)
    private val eye = paint(0xFFFF7BFF)
    private val eyeGlow = paint(0x88E45CFF)
    private val tooth = paint(0xFFEDEBE2)
    private val mouthGlow = paint(0xFFE45CFF)
    private val path = Path()

    val width get() = w
    val height get() = h

    /** Mouth position (in sprite pixels) for the last render — breath FX spawn here. */
    var mouthX = 0f; private set
    var mouthY = 0f; private set

    /** [flap] −1 (wings down) … +1 (wings up); [jaw] 0 closed … 1 wide open. */
    fun render(time: Float, flap: Float, jaw: Float): ImageBitmap {
        bmp.eraseColor(0)
        val cx = w * 0.42f
        val cy = h * 0.58f

        drawWing(cx - 1f, cy - 3f, flap * 0.85f + 0.08f, wingFar, far = true)

        // tail — a travelling wave
        for (i in 0 until 16) {
            val t = i / 15f
            val x = cx - 9f - i * 2.3f
            val y = cy + 1f + sin(time * 4.6f - i * 0.5f) * (0.6f + t * 4f)
            c.drawCircle(x, y, (3.8f - t * 2.9f).coerceAtLeast(0.7f), body)
            if (i % 3 == 0 && i < 13) {
                path.reset(); path.moveTo(x - 1f, y - 2.6f + t); path.lineTo(x, y - 4.8f + t * 2f); path.lineTo(x + 1f, y - 2.6f + t); path.close()
                c.drawPath(path, body)
            }
        }
        // body
        c.drawOval(RectF(cx - 12f, cy - 5f, cx + 9f, cy + 4.6f), body)
        c.drawRect(cx - 10f, cy - 5f, cx + 6f, cy - 4f, rim)
        c.drawRect(cx - 8f, cy + 2.6f, cx + 6f, cy + 3.6f, belly)
        // back spikes
        for (i in 0 until 6) {
            val x = cx - 10f + i * 3.2f
            path.reset(); path.moveTo(x, cy - 4.6f); path.lineTo(x + 1.4f, cy - 7.8f); path.lineTo(x + 2.8f, cy - 4.6f); path.close()
            c.drawPath(path, body)
        }
        // legs tucked
        c.drawRect(cx - 7f, cy + 4f, cx - 5f, cy + 7f, body); c.drawRect(cx - 8f, cy + 6.5f, cx - 4.5f, cy + 7.5f, body)
        c.drawRect(cx + 3f, cy + 4f, cx + 5f, cy + 7f, body); c.drawRect(cx + 2f, cy + 6.5f, cx + 5.5f, cy + 7.5f, body)

        // neck (bobs and pulls back when roaring)
        val roarPull = jaw * 2.5f
        val hx = cx + 18f - roarPull
        val hy = cy - 5f + sin(time * 2.6f) * 1.4f - jaw * 1.5f
        for (i in 0..9) {
            val t = i / 9f
            val x = (cx + 7f) + (hx - (cx + 7f)) * t
            val y = (cy - 1.5f) + (hy - (cy - 1.5f)) * t - sin(t * PI.toFloat()) * 2.2f
            c.drawCircle(x, y, 3.3f - t * 0.9f, body)
        }
        // skull
        path.reset()
        path.moveTo(hx - 2.5f, hy - 3.2f); path.lineTo(hx + 8f, hy - 2.4f); path.lineTo(hx + 12.5f, hy - 0.6f)
        path.lineTo(hx + 12.5f, hy + 0.8f); path.lineTo(hx - 2.5f, hy + 1.6f); path.close()
        c.drawPath(path, body)
        c.drawRect(hx - 1f, hy - 3.2f, hx + 7f, hy - 2.4f, rim)
        // horns
        path.reset(); path.moveTo(hx - 2f, hy - 3f); path.lineTo(hx - 5.5f, hy - 6.5f); path.lineTo(hx, hy - 3f); path.close(); c.drawPath(path, body)
        path.reset(); path.moveTo(hx + 1f, hy - 3f); path.lineTo(hx - 1.5f, hy - 7f); path.lineTo(hx + 3f, hy - 3f); path.close(); c.drawPath(path, rim)
        // eye
        c.drawRect(hx + 4f, hy - 2f, hx + 6.5f, hy - 0.8f, eyeGlow)
        c.drawRect(hx + 4.5f, hy - 1.8f, hx + 6f, hy - 1f, eye)
        // upper teeth (visible when the jaw opens)
        if (jaw > 0.12f) for (k in 0 until 4) c.drawRect(hx + 4f + k * 2.2f, hy + 0.8f, hx + 5f + k * 2.2f, hy + 2f, tooth)
        // jaw
        c.save()
        c.rotate(jaw * 30f, hx, hy + 1.2f)
        path.reset(); path.moveTo(hx - 1.5f, hy + 1.2f); path.lineTo(hx + 11.5f, hy + 1.2f); path.lineTo(hx + 9f, hy + 3.6f); path.lineTo(hx - 1.5f, hy + 3.4f); path.close()
        c.drawPath(path, body)
        if (jaw > 0.12f) for (k in 0 until 4) c.drawRect(hx + 3f + k * 2.2f, hy + 0.3f, hx + 4f + k * 2.2f, hy + 1.3f, tooth)
        c.restore()
        mouthX = hx + 12f
        mouthY = hy + 1.2f + jaw * 2.4f
        if (jaw > 0.25f) c.drawCircle(hx + 9.5f, hy + 1.6f + jaw * 1.2f, 1.2f + jaw * 1.4f, mouthGlow)

        drawWing(cx + 1.5f, cy - 2.5f, flap, wingNear, far = false)
        return image
    }

    private fun drawWing(rx: Float, ry: Float, flap: Float, fill: Paint, far: Boolean) {
        val span = if (far) 24f else 31f
        val lift = if (far) 18f else 23f
        val elbowX = rx - span * 0.18f
        val elbowY = ry - flap * lift * 0.62f - 3f
        val tipX = rx - span * 0.62f
        val tipY = ry - flap * lift
        val f1x = rx - span * 0.9f; val f1y = ry + 1f - flap * lift * 0.38f
        val f2x = rx - span * 0.62f; val f2y = ry + 3f - flap * lift * 0.12f
        val f3x = rx - span * 0.32f; val f3y = ry + 3.5f
        path.reset()
        path.moveTo(rx + 4f, ry)
        path.lineTo(elbowX, elbowY)
        path.lineTo(tipX, tipY)
        path.lineTo(f1x, f1y)
        path.lineTo((f1x + f2x) / 2f, (f1y + f2y) / 2f - 1.5f) // scalloped trailing edge
        path.lineTo(f2x, f2y)
        path.lineTo((f2x + f3x) / 2f, (f2y + f3y) / 2f - 1.5f)
        path.lineTo(f3x, f3y)
        path.lineTo(rx - 3f, ry + 2.5f)
        path.close()
        c.drawPath(path, fill)
        if (!far) {
            path.reset()
            path.moveTo(rx + 3f, ry - 0.5f); path.lineTo(elbowX, elbowY); path.lineTo(tipX, tipY)
            path.lineTo((tipX + elbowX) / 2f, (tipY + elbowY) / 2f + 3f); path.lineTo(rx - 1f, ry + 1f); path.close()
            c.drawPath(path, wingHi)
        }
        // finger bones
        c.drawLine(elbowX, elbowY, f1x, f1y, boneLine)
        c.drawLine(elbowX, elbowY, f2x, f2y, boneLine)
        c.drawLine(elbowX, elbowY, f3x, f3y, boneLine)
        c.drawLine(rx + 4f, ry, elbowX, elbowY, boneLine)
        c.drawLine(elbowX, elbowY, tipX, tipY, boneLine)
    }
}

/** Draws [img] scaled by [px] with crisp pixels, optional rotation and squash/stretch. */
fun DrawScope.drawPixelImage(
    img: ImageBitmap,
    topLeft: Offset,
    px: Float,
    alpha: Float = 1f,
    rotation: Float = 0f,
    scaleX: Float = 1f,
    scaleY: Float = 1f,
    pivot: Offset? = null,
    flipX: Boolean = false
) {
    val dw = (img.width * px).roundToInt()
    val dh = (img.height * px).roundToInt()
    val pv = pivot ?: Offset(topLeft.x + dw / 2f, topLeft.y + dh / 2f)
    withTransform({
        if (rotation != 0f) rotate(rotation, pv)
        if (scaleX != 1f || scaleY != 1f || flipX) scale(if (flipX) -scaleX else scaleX, scaleY, pv)
    }) {
        drawImage(
            image = img,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
            dstSize = IntSize(dw, dh),
            alpha = alpha.coerceIn(0f, 1f),
            filterQuality = FilterQuality.None
        )
    }
}

private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
private fun backOut(t: Float): Float {
    val c1 = 1.9f; val c3 = c1 + 1f; val x = t.coerceIn(0f, 1f) - 1f
    return 1f + c3 * x * x * x + c1 * x * x
}

/** Wing beat with a fast, powerful downstroke and a slower recovery. */
fun dragonFlap(timeSec: Float, hz: Float = 1.35f): Float {
    val ph = (timeSec * hz) % 1f
    return if (ph < 0.38f) 1f - 2f * smooth(ph / 0.38f) else -1f + 2f * smooth((ph - 0.38f) / 0.62f)
}

/**
 * A full cinematic dragon pass across the screen: swoops in, ROARS (jaw open, purple breath cloud,
 * optional beam to [breathTarget]), banks and leaves trailing ender embers.
 * [p] 0…1 progress, [roarAt] when (0…1) the roar peaks.
 */
fun DrawScope.drawDragonPass(
    p: Float,
    renderer: PixelDragonRenderer,
    timeSec: Float,
    px: Float,
    yFrac: Float = 0.22f,
    roarAt: Float = 0.34f,
    breathTarget: Offset? = null
) {
    val sw = renderer.width * px
    val sh = renderer.height * px
    fun pathX(q: Float) = -sw + (size.width + sw * 2f) * (q * 0.85f + 0.15f * smooth(q))
    fun pathY(q: Float) = size.height * yFrac + sin(q * PI.toFloat()) * size.height * 0.14f + sin(q * 9f) * 6.dp.toPx()
    val x = pathX(p)
    val y = pathY(p)
    val dx = pathX((p + 0.01f).coerceAtMost(1f)) - x
    val dy = pathY((p + 0.01f).coerceAtMost(1f)) - y
    val tilt = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble().coerceAtLeast(0.001))).toFloat().coerceIn(-22f, 22f)
    val roar = exp(-((p - roarAt) / 0.09f).let { it * it })
    val jaw = (roar * 1.15f).coerceIn(0f, 1f)
    // roaring: wings flare up and hold, body rears back
    val flap = if (roar > 0.5f) 0.9f else dragonFlap(timeSec)
    val img = renderer.render(timeSec, flap, jaw)
    val rear = -roar * 14f

    // ground shadow + under-glow
    drawOval(
        Color.Black.copy(alpha = 0.28f),
        topLeft = Offset(x + sw * 0.15f, y + sh * 1.15f + 30.dp.toPx()),
        size = Size(sw * 0.7f, 18.dp.toPx())
    )
    drawCircle(
        Brush.radialGradient(listOf(Color(0x77B04DFF), Color.Transparent), center = Offset(x + sw * 0.5f, y + sh * 0.6f), radius = sw * 0.55f),
        radius = sw * 0.55f,
        center = Offset(x + sw * 0.5f, y + sh * 0.6f)
    )
    // motion smear (ghost frames behind it)
    for (k in 3 downTo 1) {
        val q = (p - k * 0.012f).coerceAtLeast(0f)
        drawPixelImage(img, Offset(pathX(q), pathY(q)), px, alpha = 0.10f * (4 - k), rotation = tilt + rear)
    }
    drawPixelImage(img, Offset(x, y), px, rotation = tilt + rear, scaleX = 1f + roar * 0.06f, scaleY = 1f + roar * 0.08f)

    // mouth in screen space (approximate: ignore rotation for spawn point)
    val mouth = Offset(x + renderer.mouthX * px, y + renderer.mouthY * px)
    // breath: a churning purple cloud jetting from the mouth
    if (roar > 0.05f) {
        val rnd = Random(11)
        repeat(26) { k ->
            val life = 0.18f + rnd.nextFloat() * 0.12f
            val born = roarAt - 0.1f + k * 0.008f
            val age = (p - born) / life
            if (age <= 0f || age >= 1f) return@repeat
            val bornMouth = Offset(pathX(born) + renderer.mouthX * px, pathY(born) + renderer.mouthY * px)
            val dir = breathTarget?.let { (it - bornMouth).let { v -> v / v.getDistance().coerceAtLeast(1f) } } ?: Offset(1f, 0.35f)
            val dist = age * (140 + rnd.nextInt(120)).dp.toPx()
            val wob = Offset(-dir.y, dir.x) * (sin(age * 9f + k) * 18.dp.toPx() * age)
            val c = bornMouth + dir * dist + wob
            val r = (10 + rnd.nextInt(14)).dp.toPx() * (0.4f + age)
            val a = (1f - age) * 0.6f
            drawCircle(Brush.radialGradient(listOf(Color(0xFFF28CFF).copy(alpha = a), Color(0xFF8A2BE2).copy(alpha = a * 0.6f), Color.Transparent), center = c, radius = r), radius = r, center = c, blendMode = BlendMode.Plus)
        }
        if (breathTarget != null && roar > 0.3f) {
            drawLine(
                Brush.linearGradient(listOf(Color(0xFFFFB3FF).copy(alpha = roar), Color(0xFF9B5CFF).copy(alpha = roar * 0.6f)), start = mouth, end = breathTarget),
                start = mouth, end = breathTarget, strokeWidth = 14.dp.toPx() * roar, cap = StrokeCap.Round, blendMode = BlendMode.Plus
            )
        }
    }
    // ender embers trailing off the tail
    val rnd = Random(5)
    repeat(30) { k ->
        val born = rnd.nextFloat()
        val age = (p - born) / 0.25f
        if (age <= 0f || age >= 1f) return@repeat
        val bx = pathX(born) + sw * 0.1f
        val by = pathY(born) + sh * 0.6f
        val c = Offset(bx - age * 40.dp.toPx(), by + age * (rnd.nextFloat() - 0.3f) * 90.dp.toPx())
        val s = (2 + rnd.nextInt(4)).dp.toPx() * (1f - age)
        drawRect(if (k % 2 == 0) Color(0xFFE45CFF) else Color(0xFFB04DFF), topLeft = c, size = Size(s, s), alpha = 1f - age, blendMode = BlendMode.Plus)
    }
}

// ============================================================================ warden sonic boom

/** ROAST_WIN — the Warden erupts from the ground, charges its chest and SONIC BOOMs the message. */
fun DrawScope.drawWardenSonicBoom(p: Float, now: Long, target: Rect?, tCenter: Offset) {
    val px = 5.4.dp.toPx()
    val roaring = p in 0.28f..0.66f
    val img = if (roaring) PixelSprites.wardenRoar else PixelSprites.warden
    val w = img.width * px
    val h = img.height * px
    val rise = backOut((p / 0.2f).coerceIn(0f, 1f))
    val sink = smooth(((1f - p) / 0.16f).coerceIn(0f, 1f))
    val vis = (rise * sink)
    val baseY = size.height - 64.dp.toPx()
    val x = size.width - w - 14.dp.toPx()
    val tremble = if (p in 0.12f..0.35f) sin(now / 9e6f) * 2.5f.dp.toPx() * ((p - 0.12f) / 0.23f) else 0f
    val y = baseY - h * vis
    val boomK = if (p > 0.35f) exp(-(p - 0.35f) * 14f) else 0f
    val chest = Offset(x + 9f * px + tremble, y + 11f * px)

    // eruption debris
    if (p < 0.3f) {
        val rnd = Random(21)
        repeat(22) { k ->
            val q = (p / 0.3f)
            val ang = -PI.toFloat() / 2f + (rnd.nextFloat() - 0.5f) * 1.6f
            val sp = (120 + rnd.nextInt(260)).dp.toPx()
            val c = Offset(x + w / 2f + cos(ang) * sp * q, baseY + sin(ang) * sp * q + 400.dp.toPx() * q * q)
            val s = (3 + rnd.nextInt(5)).dp.toPx()
            drawRect(if (k % 3 == 0) Color(0xFF0F3E47) else Color(0xFF3B2A1A), topLeft = c, size = Size(s, s), alpha = 1f - q)
        }
    }
    // charge: sculk particles spiralling into the chest
    if (p in 0.1f..0.36f) {
        val q = (p - 0.1f) / 0.26f
        val rnd = Random(4)
        repeat(30) { k ->
            val a0 = rnd.nextFloat() * 2f * PI.toFloat()
            val r0 = (90 + rnd.nextInt(170)).dp.toPx()
            val local = ((q * 1.4f) - rnd.nextFloat() * 0.4f).coerceIn(0f, 1f)
            val r = r0 * (1f - local)
            val a = a0 + local * 3f
            val c = chest + Offset(cos(a) * r, sin(a) * r)
            drawRect(ChatNeon.SculkGlow, topLeft = c, size = Size(4.dp.toPx(), 4.dp.toPx()), alpha = local, blendMode = BlendMode.Plus)
        }
        drawCircle(Brush.radialGradient(listOf(ChatNeon.SculkGlow.copy(alpha = 0.8f * q), Color.Transparent), center = chest, radius = 30.dp.toPx() + 50.dp.toPx() * q), radius = 30.dp.toPx() + 50.dp.toPx() * q, center = chest, blendMode = BlendMode.Plus)
    }
    // the beam — thick shockwave with travelling rings
    val to = target?.center ?: tCenter
    if (p in 0.35f..0.6f) {
        val q = (p - 0.35f) / 0.25f
        val fade = 1f - smooth(q)
        drawLine(ChatNeon.SculkGlow.copy(alpha = 0.55f * fade), chest, to, strokeWidth = 34.dp.toPx() * fade, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
        drawLine(Color.White.copy(alpha = 0.9f * fade), chest, to, strokeWidth = 9.dp.toPx() * fade, cap = StrokeCap.Round)
        val dir = to - chest
        val len = dir.getDistance().coerceAtLeast(1f)
        val n = dir / len
        repeat(7) { k ->
            val tt = ((q * 2.2f) - k * 0.14f).coerceIn(0f, 1f)
            if (tt <= 0f || tt >= 1f) return@repeat
            val c = chest + n * (len * tt)
            withTransform({ rotate(Math.toDegrees(atan2(n.y.toDouble(), n.x.toDouble())).toFloat(), c) }) {
                drawOval(Color.White.copy(alpha = 0.8f * (1f - tt)), topLeft = Offset(c.x - 8.dp.toPx(), c.y - 24.dp.toPx()), size = Size(16.dp.toPx(), 48.dp.toPx()), style = Stroke(3.dp.toPx()))
                drawOval(ChatNeon.SculkGlow.copy(alpha = 0.9f * (1f - tt)), topLeft = Offset(c.x - 5.dp.toPx(), c.y - 16.dp.toPx()), size = Size(10.dp.toPx(), 32.dp.toPx()), style = Stroke(2.dp.toPx()), blendMode = BlendMode.Plus)
            }
        }
    }
    // impact on the message
    if (p > 0.38f) {
        val q = ((p - 0.38f) / 0.5f).coerceIn(0f, 1f)
        val maxR = size.width * 0.9f
        for (k in 0 until 5) {
            val pk = (q * 1.25f - k * 0.1f).coerceIn(0f, 1f)
            if (pk <= 0f || pk >= 1f) continue
            drawCircle(
                color = (if (k % 2 == 0) ChatNeon.SculkGlow else Color.White).copy(alpha = (1f - pk) * 0.8f),
                radius = 14.dp.toPx() + pk * maxR,
                center = to,
                style = Stroke(width = (9.dp.toPx() * (1f - pk)).coerceAtLeast(1f))
            )
        }
        target?.let { drawRect(Color(0xFFFF7A1A).copy(alpha = 0.35f * (1f - q)), topLeft = it.topLeft, size = it.size, blendMode = BlendMode.Plus) }
        val rnd = Random(7)
        repeat(26) {
            val ang = rnd.nextFloat() * 2f * PI.toFloat()
            val dist = (50 + rnd.nextInt(220)).dp.toPx() * smooth(q)
            val sz = (3 + rnd.nextInt(6)).dp.toPx() * (1f - q)
            drawRect(if (it % 3 == 0) Color(0xFFFF7A1A) else ChatNeon.SculkGlow, topLeft = Offset(to.x + cos(ang) * dist, to.y + sin(ang) * dist + 120.dp.toPx() * q * q), size = Size(sz, sz), alpha = 1f - q, blendMode = BlendMode.Plus)
        }
    }
    // the Warden itself (recoils on the blast)
    drawCircle(Brush.radialGradient(listOf(ChatNeon.SculkGlow.copy(alpha = 0.35f * vis), Color.Transparent), center = chest, radius = w), radius = w, center = chest)
    drawPixelImage(img, Offset(x + tremble, y), px, alpha = vis.coerceIn(0f, 1f), scaleX = 1f + boomK * 0.14f, scaleY = 1f - boomK * 0.1f, pivot = Offset(x + w / 2f, baseY))
    drawRect(ChatNeon.SculkGlow.copy(alpha = (0.6f + 0.4f * boomK) * vis), topLeft = Offset(chest.x - px * 2f, chest.y - px * 1.5f), size = Size(px * 4f, px * 3f), blendMode = BlendMode.Plus)
}

/** ARGUMENT — the Warden wakes, sniffs, and its whole body throbs with the heartbeat. */
fun DrawScope.drawWardenAwakeCinematic(now: Long, headerBottom: Float, remain: Float) {
    val beatMs = 1_000L
    val beat = ((now / 1_000_000L) % beatMs) / beatMs.toFloat()
    val lub = exp(-((beat - 0.08f) * 14f).let { it * it })
    val dub = 0.6f * exp(-((beat - 0.26f) * 14f).let { it * it })
    val pulse = lub + dub
    val roar = beat in 0.06f..0.2f
    val img = if (roar) PixelSprites.wardenRoar else PixelSprites.warden
    val px = 4.4.dp.toPx()
    val w = img.width * px
    val rise = (1f - remain).coerceIn(0f, 1f)
    val slide = smooth(if (rise < 0.1f) rise / 0.1f else if (remain < 0.1f) remain / 0.1f else 1f)
    val sniff = sin(now / 1e9f * 1.7f) * 5f
    val x = size.width - w * slide - 6.dp.toPx()
    val y = headerBottom + 10.dp.toPx() + sin(now / 1e9f * 2f) * 2.dp.toPx()
    val core = Offset(x + 9f * px, y + 11.5f * px)
    drawCircle(
        Brush.radialGradient(listOf(ChatNeon.SculkGlow.copy(alpha = 0.6f * (0.4f + pulse) * slide), Color.Transparent), center = core, radius = 90.dp.toPx() * (0.8f + 0.4f * pulse)),
        radius = 90.dp.toPx() * (0.8f + 0.4f * pulse),
        center = core
    )
    // sculk tendrils of light creeping out on every beat
    val rnd = Random(9)
    repeat(8) {
        val ang = rnd.nextFloat() * 2f * PI.toFloat()
        val len = (40 + rnd.nextInt(60)).dp.toPx() * (0.3f + pulse)
        drawLine(ChatNeon.SculkGlow.copy(alpha = 0.35f * pulse * slide), core, core + Offset(cos(ang) * len, sin(ang) * len), strokeWidth = 2.dp.toPx(), blendMode = BlendMode.Plus)
    }
    drawPixelImage(img, Offset(x, y), px, alpha = slide, rotation = sniff, scaleX = 1f + 0.05f * pulse, scaleY = 1f + 0.07f * pulse, pivot = Offset(x + w / 2f, y + img.height * px))
    drawRect(ChatNeon.SculkGlow.copy(alpha = (0.5f + 0.5f * pulse).coerceAtMost(1f) * slide), topLeft = Offset(core.x - px * 1.5f, core.y - px * 1.5f), size = Size(px * 3, px * 3), blendMode = BlendMode.Plus)
}

// ============================================================================ skeleton snipe

/**
 * SKELETON_FIX — leaps in, lands hard, draws the bow with a trembling laser sight (anticipation),
 * releases, the arrow screams across with speed lines and CRACKS into the message.
 * Timeline (2.0 s): land 0–0.1 · aim 0.1–0.21 · flight 0.21–0.5 · impact 0.5 · exit 0.85–1.
 */
fun DrawScope.drawSkeletonSnipe(p: Float, now: Long, target: Rect?, tCenter: Offset) {
    val px = 3.8.dp.toPx()
    val aim = PixelSprites.skeletonAim
    val sw = aim.width * px
    val sh = aim.height * px
    val groundY = size.height - 88.dp.toPx()
    val landX = 16.dp.toPx()
    val jump = (p / 0.1f).coerceIn(0f, 1f)
    val exit = smooth(((p - 0.85f) / 0.15f).coerceIn(0f, 1f))
    val sx = -sw + (landX + sw) * smooth(jump) - exit * (sw + 40.dp.toPx())
    val arc = sin(jump * PI.toFloat()) * 90.dp.toPx()
    val victoryHop = if (p in 0.56f..0.68f) sin(((p - 0.56f) / 0.12f) * PI.toFloat()) * 26.dp.toPx() else 0f
    val sy = groundY - sh - arc - victoryHop
    val landSquash = if (p in 0.1f..0.18f) exp(-((p - 0.1f) / 0.03f)) else 0f
    val drawing = p in 0.1f..0.21f
    val drawK = if (drawing) (p - 0.1f) / 0.11f else 0f
    val recoil = if (p in 0.21f..0.3f) exp(-((p - 0.21f) * 30f)) else 0f
    val img = if (p < 0.08f || p > 0.6f) PixelSprites.skeletonWalkA else aim
    val tremble = if (drawing) sin(now / 7e6f) * 1.6f.dp.toPx() * drawK else 0f

    // landing dust
    if (p in 0.09f..0.3f) {
        val q = (p - 0.09f) / 0.21f
        val rnd = Random(2)
        repeat(12) {
            val dir = if (it % 2 == 0) -1f else 1f
            val c = Offset(landX + sw / 2f + dir * q * (30 + rnd.nextInt(50)).dp.toPx(), groundY - q * (10 + rnd.nextInt(24)).dp.toPx())
            drawCircle(Color(0xFFD9D4C7).copy(alpha = 0.45f * (1f - q)), radius = (4 + rnd.nextInt(6)).dp.toPx() * (0.5f + q), center = c)
        }
    }
    drawOval(Color.Black.copy(alpha = 0.35f), topLeft = Offset(sx + sw * 0.1f, groundY - 3.dp.toPx()), size = Size(sw * 0.8f, 6.dp.toPx()))
    drawPixelImage(
        img, Offset(sx + tremble - recoil * 10.dp.toPx(), sy), px,
        scaleX = 1f + landSquash * 0.25f - drawK * 0.04f,
        scaleY = 1f - landSquash * 0.22f + drawK * 0.06f,
        pivot = Offset(sx + sw / 2f, groundY)
    )
    val bow = Offset(sx + sw / 2f, sy + 2f * px)
    val to = target?.let { Offset(it.right - 12.dp.toPx(), it.center.y) } ?: tCenter
    // laser sight (anticipation)
    if (drawing) {
        val a = drawK
        drawLine(Color(0xFFFF3B3B).copy(alpha = 0.25f + 0.55f * a), bow, to, strokeWidth = (1f + 2f * a).dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 10f), phase = now / 2e6f))
        drawCircle(Color(0xFFFF3B3B).copy(alpha = 0.5f * a), radius = (10 + 14 * (1 - a)).dp.toPx(), center = to, style = Stroke(2.dp.toPx()))
        drawCircle(Color(0xFFFF3B3B).copy(alpha = 0.9f * a), radius = 3.dp.toPx(), center = to)
    }
    // flight
    val launchAt = 0.21f
    val hitAt = 0.5f
    fun pos(q: Float) = Offset(bow.x + (to.x - bow.x) * q, bow.y + (to.y - bow.y) * q - sin(q * PI.toFloat()) * 40.dp.toPx())
    if (p in launchAt..hitAt) {
        val q = ((p - launchAt) / (hitAt - launchAt)).let { it * it * 0.4f + it * 0.6f }
        val at = pos(q)
        val nxt = pos((q + 0.02f).coerceAtMost(1f))
        val ang = Math.toDegrees(atan2((nxt.y - at.y).toDouble(), (nxt.x - at.x).toDouble())).toFloat() + 90f
        // speed lines
        val dir = (nxt - at).let { it / it.getDistance().coerceAtLeast(0.001f) }
        repeat(6) { k ->
            val off = Offset(-dir.y, dir.x) * ((k - 2.5f) * 5.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.5f - k * 0.06f), at + off - dir * (30 + k * 8).dp.toPx(), at + off - dir * (90 + k * 14).dp.toPx(), strokeWidth = 1.5f.dp.toPx())
        }
        for (k in 1..10) {
            val tp = pos((q - k * 0.025f).coerceAtLeast(0f))
            drawCircle(ChatNeon.SculkGlow.copy(alpha = 0.55f / k), radius = (7 - k * 0.5f).coerceAtLeast(1f).dp.toPx(), center = tp, blendMode = BlendMode.Plus)
        }
        val apx = 3.2.dp.toPx()
        rotate(ang, pivot = at) {
            drawCircle(Brush.radialGradient(listOf(ChatNeon.SculkGlow.copy(alpha = 0.8f), Color.Transparent), center = at, radius = 22.dp.toPx()), radius = 22.dp.toPx(), center = at)
            drawSprite(PixelSprites.arrow, Offset(at.x - PixelSprites.arrow.width * apx / 2f, at.y - PixelSprites.arrow.height * apx / 2f), apx)
        }
    } else if (p > hitAt) {
        val q = ((p - hitAt) / (1f - hitAt)).coerceIn(0f, 1f)
        val wobble = sin(q * 60f) * 14f * exp(-q * 8f)
        val apx = 3.2.dp.toPx()
        rotate(60f + wobble, pivot = to) {
            drawSprite(PixelSprites.arrow, Offset(to.x - PixelSprites.arrow.width * apx / 2f, to.y - PixelSprites.arrow.height * apx * 0.9f), apx, alpha = 1f - q * 0.6f)
        }
        // crack flash + shards
        if (q < 0.25f) {
            val f = 1f - q / 0.25f
            target?.let { drawRect(Color.White.copy(alpha = 0.45f * f), topLeft = it.topLeft, size = it.size, blendMode = BlendMode.Plus) }
            drawCircle(Color.White.copy(alpha = f), radius = 26.dp.toPx() * (1f - f) + 8.dp.toPx(), center = to, style = Stroke(4.dp.toPx() * f))
        }
        drawCircle(ChatNeon.SculkGlow.copy(alpha = (1f - q) * 0.8f), radius = 10.dp.toPx() + q * 70.dp.toPx(), center = to, style = Stroke(3.dp.toPx()))
        val rnd = Random(3)
        repeat(18) {
            val ang = rnd.nextFloat() * 2f * PI.toFloat()
            val d = smooth(q * 2f) * (30 + rnd.nextInt(70)).dp.toPx()
            val c = Offset(to.x + cos(ang) * d, to.y + sin(ang) * d + 90.dp.toPx() * q * q)
            drawRect(if (it % 2 == 0) Color(0xFFE9E7DD) else ChatNeon.SculkGlow, topLeft = c, size = Size(4.dp.toPx(), 4.dp.toPx()), alpha = (1f - q), blendMode = BlendMode.Plus)
        }
    }
}

/** True if any float is non-finite (defensive for odd layout sizes). */
internal fun Offset.isSane() = x.isFinite() && y.isFinite() && abs(x) < 1e6f && abs(y) < 1e6f
