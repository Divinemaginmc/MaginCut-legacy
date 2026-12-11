package com.example.ui.chat

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================ pixel art

/** Original pixel-art sprites (Minecraft-inspired), turned into crisp nearest-neighbour bitmaps. */
object PixelSprites {
    private val palette = mapOf(
        'W' to 0xFFE9E7DD.toInt(), // bone
        'L' to 0xFFC4C2B8.toInt(), // bone shade
        'D' to 0xFF77756C.toInt(), // dark bone
        'K' to 0xFF141218.toInt(), // eye sockets / dragon body
        'B' to 0xFF7A4A1E.toInt(), // bow wood
        'S' to 0xFFE0E0E0.toInt(), // bow string
        'T' to 0xFF0F3E47.toInt(), // warden body
        'U' to 0xFF082A31.toInt(), // warden shade
        'C' to 0xFF2EF2E2.toInt(), // soul core / sculk cyan
        'P' to 0xFF3A1D5C.toInt(), // dragon wing membrane
        'E' to 0xFFE45CFF.toInt(), // dragon eye
        'G' to 0xFF8A8A8A.toInt(), // arrow tip
        'R' to 0xFF8B5A2B.toInt(), // arrow shaft
        'F' to 0xFFF4F4F4.toInt()  // fletching
    )

    private fun bitmap(rows: List<String>): ImageBitmap {
        val w = rows.maxOf { it.length }
        val h = rows.size
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        rows.forEachIndexed { y, row ->
            for (x in 0 until w) {
                val c = row.getOrNull(x) ?: '.'
                bmp.setPixel(x, y, palette[c] ?: 0)
            }
        }
        return bmp.asImageBitmap()
    }

    private val skeletonTop = listOf(
        "..WWWWWW....",
        "..WLLLLW....",
        "..WLLKKW....",
        "..WLLKKW....",
        "..WLLLLW....",
        "..WDDDDW....",
        "...WWWW.....",
        "....WW......",
        "...WWWW.....",
        "..WDWWDW....",
        "..W.WW.W....",
        "..W.WW.W....",
        "..W.WW.W....",
        "....WW......",
        "...WWWW....."
    )

    val skeletonWalkA: ImageBitmap by lazy {
        bitmap(skeletonTop + listOf(
            "...W..W.....",
            "..W....W....",
            "..W....W....",
            ".W......W...",
            ".WW.....WW.."
        ))
    }

    val skeletonWalkB: ImageBitmap by lazy {
        bitmap(skeletonTop + listOf(
            "...W..W.....",
            "...W..W.....",
            "...W..W.....",
            "...W..W.....",
            "...WW.WW...."
        ))
    }

    /** Arms raised, bow pointed up. */
    val skeletonAim: ImageBitmap by lazy {
        bitmap(listOf(
            "....BBBB....",
            "...B.SS.B...",
            "..B..SS..B..",
            "..W..SS..W..",
            "..W.WWWW.W..",
            "..WWWLLWWW..",
            "....WKKW....",
            "....WKKW....",
            "....WLLW....",
            "....WDDW....",
            ".....WW.....",
            "....WWWW....",
            "....WWWW....",
            ".....WW.....",
            "....WWWW....",
            "....W..W....",
            "....W..W....",
            "....W..W....",
            "....W..W....",
            "...WW..WW..."
        ))
    }

    val arrow: ImageBitmap by lazy {
        bitmap(listOf(
            ".G.",
            "GGG",
            ".R.",
            ".R.",
            ".R.",
            ".R.",
            ".R.",
            "FRF",
            "F.F"
        ))
    }

    val warden: ImageBitmap by lazy {
        bitmap(listOf(
            ".CT............TC.",
            ".CT............TC.",
            "..TT..........TT..",
            "...TTTTTTTTTTTT...",
            "...TUUUUUUUUUUT...",
            "...TUTTTTTTTTUT...",
            "...TUTTTTTTTTUT...",
            "...TUTUUUUUUTUT...",
            "...TTTTTTTTTTTT...",
            ".TTTTTTTTTTTTTTTT.",
            "TTUTTTTTCCTTTTTUTT",
            "TTUTTTTCCCCTTTTUTT",
            "TTUTTTTTCCTTTTTUTT",
            "TTU.TTTTTTTTTT.UTT",
            "TTU.TTUTTTTUTT.UTT",
            "TTT.TTTTTTTTTT.TTT",
            "....TTTTT.TTTT....",
            "....TTTT..TTTT....",
            "....UUUU..UUUU...."
        ))
    }

    /** Warden mid-ROAR: tendrils flared, jaw open with sculk light, chest cracked wide. */
    val wardenRoar: ImageBitmap by lazy {
        bitmap(listOf(
            ".C..............C.",
            "CT..............TC",
            ".TT............TT.",
            "...TTTTTTTTTTTT...",
            "...TUUUUUUUUUUT...",
            "...TUCTTTTTTCUT...",
            "...TUKKKKKKKKUT...",
            "...TUKCCCCCCKUT...",
            "...TTKKKKKKKKTT...",
            ".TTTTTTTTTTTTTTTT.",
            "TTUTTTTCCCCTTTTUTT",
            "TTUTTTCCCCCCTTTUTT",
            "TTUTTTTCCCCTTTTUTT",
            "TTU.TTTTTTTTTT.UTT",
            "TTU.TTUTTTTUTT.UTT",
            "TTT.TTTTTTTTTT.TTT",
            "....TTTTT.TTTT....",
            "....TTTT..TTTT....",
            "....UUUU..UUUU...."
        ))
    }

    val dragonUp: ImageBitmap by lazy {
        bitmap(listOf(
            "..........KK..................",
            ".........KPPK.................",
            "........KPPPPK................",
            ".......KPPPPPPK...............",
            "......KPPPPPPPPK..........KK..",
            "KKKKKKKKKKKKKKKKKKKKKKKKKKKKKK",
            "..KKKKKKKKKKKKKKKKKKKKKKKKKKEK",
            ".....KK..KK...........KKKKKK..",
            "....KK....KK..................",
            "..............................",
            ".............................."
        ))
    }

    val dragonDown: ImageBitmap by lazy {
        bitmap(listOf(
            "..............................",
            "..............................",
            "..............................",
            "..............................",
            "..........................KK..",
            "KKKKKKKKKKKKKKKKKKKKKKKKKKKKKK",
            "..KKKKKKKKKKKKKKKKKKKKKKKKKKEK",
            ".....KPPPPPPPPK.......KKKKKK..",
            "......KPPPPPPK................",
            ".......KPPPPK.................",
            "........KKKK.................."
        ))
    }
}

/** Draws a sprite scaled by whole pixels with no smoothing (crisp pixel art). */
fun DrawScope.drawSprite(img: ImageBitmap, topLeft: Offset, pixel: Float, alpha: Float = 1f, flipX: Boolean = false) {
    val dst = IntSize((img.width * pixel).roundToInt(), (img.height * pixel).roundToInt())
    val drawIt: DrawScope.() -> Unit = {
        drawImage(
            image = img,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
            dstSize = dst,
            alpha = alpha,
            filterQuality = FilterQuality.None
        )
    }
    if (flipX) {
        scale(-1f, 1f, pivot = Offset(topLeft.x + dst.width / 2f, topLeft.y + dst.height / 2f)) { drawIt() }
    } else drawIt()
}

// ============================================================================ controller

internal class Particle(var x: Float, var y: Float, val vx: Float, val vy: Float, val born: Long, val life: Float, val size: Float, val color: Color)
internal class Wave(val start: Long, val origin: Offset)

/**
 * State + frame clock for the chat's Minecraft mode. Events ([shoot], [vibrate], [dragon]) are
 * fire-and-forget; all animation is computed per frame from the clock, so it stays at display
 * refresh rate without recomposing the chat.
 */
@Stable
class MinecraftFxController {
    internal val frame = mutableLongStateOf(0L)
    var typing by mutableStateOf(false)

    /** Y (px, in the FX layer) of the top edge of the message input bar — where the Skeleton walks. */
    var inputTopPx by mutableFloatStateOf(0f)
    /** Y (px) of the bottom of the header — where the Warden lurks. */
    var headerBottomPx by mutableFloatStateOf(0f)

    // skeleton
    internal var skelX = -1f
    internal var skelDir = 1f
    internal var aimUntil = 0L
    internal var shotAt = 0L
    internal var lastFrame = 0L
    internal var walkPhase = 0f

    // arrows: launch time + x
    internal val arrows = ArrayList<Pair<Long, Float>>()
    internal val waves = ArrayList<Wave>()
    internal var wardenAlertAt = 0L
    internal var dragonStart = 0L
    internal val particles = ArrayList<Particle>()
    internal val dragonRenderer by lazy { PixelDragonRenderer() }
    internal var landedAt = 0L
    internal var lastShotFired = 0L

    private fun now() = System.nanoTime()

    /** Skeleton stops, aims and shoots an arrow up into the chat. */
    fun shoot() {
        val t = now()
        aimUntil = t + 700_000_000L
        shotAt = t + 260_000_000L
        ChatImpact.recoil()
    }

    /** Sculk vibration from a new message (origin as a fraction of the layer) up to the Warden. */
    fun vibrate(originFraction: Offset = Offset(0.28f, -1f)) {
        waves += Wave(now(), originFraction)
    }

    /** Ender Dragon glides across the screen. */
    fun dragon() {
        dragonStart = now()
        ChatImpact.dragonRoar(DRAGON_NS / 1_000_000L)
    }

    internal val dragonActive: Boolean get() = dragonStart != 0L && now() - dragonStart < DRAGON_NS

    companion object {
        const val DRAGON_NS = 3_400_000_000L
        const val WAVE_NS = 1_000_000_000L
    }
}

/** Drives the frame clock while Minecraft mode is visible. */
@Composable
fun rememberMinecraftFx(enabled: Boolean): MinecraftFxController {
    val controller = remember { MinecraftFxController() }
    if (enabled) {
        LaunchedEffect(controller) {
            while (true) {
                withFrameNanos { controller.frame.longValue = it }
            }
        }
    }
    return controller
}

// ============================================================================ layers

/** Behind the messages: the Warden with its pulsing soul-core, and sculk vibration waves. */
@Composable
fun MinecraftBackdropLayer(fx: MinecraftFxController, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        fx.frame.longValue // redraw every frame
        val t = System.nanoTime()
        val px = 3.6.dp.toPx()
        val img = PixelSprites.warden
        val wardenW = img.width * px
        val bob = sin(t / 1_000_000_000.0 * 1.4).toFloat() * 3.dp.toPx()
        val wardenTopLeft = Offset(size.width - wardenW - 14.dp.toPx(), fx.headerBottomPx + 18.dp.toPx() + bob)
        val core = Offset(wardenTopLeft.x + 9f * px, wardenTopLeft.y + 11.5f * px)

        // Heartbeat pulse (lub-dub every 1.6 s) plus a flare when a vibration arrives.
        val beat = ((t / 1_000_000L) % 1600L) / 1600f
        fun bump(at: Float) = exp(-((beat - at) * 18f).let { it * it })
        val alert = if (fx.wardenAlertAt != 0L) exp(-(t - fx.wardenAlertAt) / 350_000_000f).coerceIn(0f, 1f) else 0f
        val pulse = (0.35f + 0.5f * bump(0.1f) + 0.35f * bump(0.28f) + alert).coerceIn(0f, 1.4f)

        drawCircle(
            brush = Brush.radialGradient(
                listOf(ChatNeon.SculkGlow.copy(alpha = 0.45f * pulse), Color.Transparent),
                center = core,
                radius = 70.dp.toPx() * (0.8f + 0.3f * pulse)
            ),
            radius = 70.dp.toPx() * (0.8f + 0.3f * pulse),
            center = core
        )
        // Alive: breathes with the heartbeat, flinches + snaps its head toward every vibration.
        val sniff = sin(t / 1_000_000_000.0 * 0.9).toFloat() * 3f
        val flinch = alert * 9f * sin((t - fx.wardenAlertAt) / 40_000_000f)
        drawPixelImage(
            if (alert > 0.6f) PixelSprites.wardenRoar else img,
            wardenTopLeft, px,
            alpha = 0.6f + 0.35f * alert,
            rotation = sniff - flinch - alert * 8f,
            scaleX = 1f + 0.03f * pulse + alert * 0.08f,
            scaleY = 1f + 0.04f * pulse - alert * 0.05f,
            pivot = Offset(wardenTopLeft.x + wardenW / 2f, wardenTopLeft.y + img.height * px)
        )
        drawRect(
            color = ChatNeon.SculkGlow.copy(alpha = (0.5f + 0.5f * pulse).coerceAtMost(1f)),
            topLeft = Offset(core.x - px * 1.5f, core.y - px * 1.5f),
            size = Size(px * 3f, px * 3f),
            blendMode = BlendMode.Plus
        )

        // Sculk vibrations: a cyan particle travelling from the message to the Warden.
        val it = fx.waves.iterator()
        while (it.hasNext()) {
            val w = it.next()
            val age = (t - w.start).toFloat() / MinecraftFxController.WAVE_NS
            if (age >= 1f) {
                it.remove()
                fx.wardenAlertAt = t
                ChatImpact.shake(0.12f, 200)
                ChatImpact.haptic(ChatImpact.Haptic.TICK)
                continue
            }
            val origin = Offset(
                size.width * w.origin.x,
                if (w.origin.y < 0f) fx.inputTopPx - 44.dp.toPx() else size.height * w.origin.y
            )
            // ring at the origin
            if (age < 0.45f) {
                val a = age / 0.45f
                drawCircle(
                    color = ChatNeon.SculkGlow.copy(alpha = 0.7f * (1f - a)),
                    radius = 10.dp.toPx() + a * 40.dp.toPx(),
                    center = origin,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
            for (k in 0 until 7) {
                val pa = (age - k * 0.035f).coerceIn(0f, 1f)
                val pos = Offset(origin.x + (core.x - origin.x) * pa, origin.y + (core.y - origin.y) * pa - sin(pa * PI).toFloat() * 30.dp.toPx())
                val s = (5.dp.toPx() - k * 0.55.dp.toPx()).coerceAtLeast(1.dp.toPx())
                drawRect(
                    color = ChatNeon.SculkGlow.copy(alpha = (1f - k / 7f) * (1f - age * 0.4f)),
                    topLeft = Offset(pos.x - s / 2, pos.y - s / 2),
                    size = Size(s, s),
                    blendMode = BlendMode.Plus
                )
            }
            if (age > 0.75f) {
                val a = (age - 0.75f) / 0.25f
                drawCircle(
                    color = ChatNeon.SculkGlow.copy(alpha = 0.8f * (1f - a)),
                    radius = 8.dp.toPx() + a * 30.dp.toPx(),
                    center = core,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}

/** Above everything (touch-transparent): the walking Skeleton + arrows, and the Ender Dragon flyby. */
@Composable
fun MinecraftForegroundLayer(fx: MinecraftFxController, onStep: () -> Unit = {}, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        fx.frame.longValue
        val t = System.nanoTime()
        val dt = if (fx.lastFrame == 0L) 0f else ((t - fx.lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
        fx.lastFrame = t
        drawSkeleton(fx, t, dt, onStep)
        drawDragon(fx, t, dt)
    }
}

private fun DrawScope.drawSkeleton(fx: MinecraftFxController, t: Long, dt: Float, onStep: () -> Unit) {
    if (fx.inputTopPx <= 0f) return
    val px = 2.2.dp.toPx()
    val walkA = PixelSprites.skeletonWalkA
    val spriteW = walkA.width * px
    val spriteH = walkA.height * px
    val minX = 10.dp.toPx()
    val maxX = size.width - spriteW - 10.dp.toPx()
    if (fx.skelX < 0f) fx.skelX = minX + (maxX - minX) * 0.3f
    val aiming = t < fx.aimUntil
    if (!aiming && maxX > minX) {
        val speed = (if (fx.typing) 78.dp else 34.dp).toPx()
        fx.skelX += fx.skelDir * speed * dt
        if (fx.skelX > maxX) { fx.skelX = maxX; fx.skelDir = -1f }
        if (fx.skelX < minX) { fx.skelX = minX; fx.skelDir = 1f }
        val before = fx.walkPhase
        fx.walkPhase += dt * (if (fx.typing) 9f else 5f)
        if (fx.typing && before.toInt() != fx.walkPhase.toInt() && fx.walkPhase.toInt() % 2 == 0) onStep()
    }
    val img = when {
        aiming -> PixelSprites.skeletonAim
        fx.walkPhase.toInt() % 2 == 0 -> walkA
        else -> PixelSprites.skeletonWalkB
    }
    val bob = if (!aiming && fx.walkPhase.toInt() % 2 == 0) -px * 1.5f else 0f
    val topLeft = Offset(fx.skelX, fx.inputTopPx - img.height * px + bob + 1.dp.toPx())
    // Anticipation: crouch + stretch while drawing; recoil kick after release; bouncy walk.
    val drawK = if (aiming && fx.shotAt != 0L) (1f - (fx.shotAt - t) / 260_000_000f).coerceIn(0f, 1f) else 0f
    val sinceShot = if (fx.lastShotFired != 0L) (t - fx.lastShotFired) / 1e9f else 9f
    val kick = if (sinceShot < 0.5f) exp(-sinceShot * 9f) else 0f
    val walkSquash = if (!aiming) (if (fx.walkPhase.toInt() % 2 == 0) 0.06f else -0.04f) else 0f
    val tremble = if (drawK > 0f) sin(t / 6e6f) * 1.2f.dp.toPx() * drawK else 0f
    // soft shadow on the input bar edge
    drawOval(Color.Black.copy(alpha = 0.35f), topLeft = Offset(fx.skelX + spriteW * 0.15f, fx.inputTopPx - 2.dp.toPx()), size = Size(spriteW * 0.7f, 4.dp.toPx()))
    drawPixelImage(
        img, Offset(topLeft.x + tremble, topLeft.y + kick * 4.dp.toPx()), px,
        scaleX = 1f + drawK * 0.1f - walkSquash * 0.6f + kick * 0.12f,
        scaleY = 1f - drawK * 0.12f + walkSquash - kick * 0.14f,
        rotation = if (aiming) 0f else fx.skelDir * (if (fx.typing) 6f else 3f) * sin(fx.walkPhase * PI.toFloat()),
        pivot = Offset(fx.skelX + spriteW / 2f, fx.inputTopPx),
        flipX = !aiming && fx.skelDir < 0f
    )
    if (drawK > 0f) {
        val bow = Offset(fx.skelX + spriteW / 2f, topLeft.y)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.5f * drawK), Color.Transparent), center = bow, radius = 22.dp.toPx() * drawK), radius = 22.dp.toPx() * drawK, center = bow)
    }

    // Launch the arrow when the draw finishes.
    if (fx.shotAt != 0L && t >= fx.shotAt) {
        fx.arrows += t to (fx.skelX + PixelSprites.skeletonAim.width * px / 2f)
        fx.shotAt = 0L
        fx.lastShotFired = t
        // muzzle burst
        repeat(10) {
            fx.particles += Particle(
                x = fx.skelX + spriteW / 2f, y = topLeft.y,
                vx = (Random.nextFloat() - 0.5f) * 160.dp.toPx(), vy = -(40 + Random.nextFloat() * 160).dp.toPx(),
                born = t, life = 0.35f + Random.nextFloat() * 0.3f, size = 2.5f.dp.toPx(),
                color = if (it % 2 == 0) Color.White else ChatNeon.SculkGlow
            )
        }
    }
    val arrowImg = PixelSprites.arrow
    val apx = 2.4.dp.toPx()
    val it = fx.arrows.iterator()
    while (it.hasNext()) {
        val (born, x) = it.next()
        val age = (t - born) / 1_000_000_000f
        val y = fx.inputTopPx - spriteH - age * 2200.dp.toPx() * (0.6f + age)
        if (y < -arrowImg.height * apx * 2) { it.remove(); continue }
        // motion trail + speed lines
        for (k in 1..8) {
            drawRect(
                color = (if (k % 2 == 0) ChatNeon.SculkGlow else Color.White).copy(alpha = 0.35f / k),
                topLeft = Offset(x - apx / 2, y + arrowImg.height * apx + k * 9.dp.toPx()),
                size = Size(apx, 9.dp.toPx()),
                blendMode = BlendMode.Plus
            )
        }
        drawLine(Color.White.copy(alpha = 0.25f), Offset(x - 8.dp.toPx(), y + 40.dp.toPx()), Offset(x - 8.dp.toPx(), y + 110.dp.toPx()), strokeWidth = 1.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.25f), Offset(x + 8.dp.toPx(), y + 30.dp.toPx()), Offset(x + 8.dp.toPx(), y + 90.dp.toPx()), strokeWidth = 1.dp.toPx())
        drawSprite(arrowImg, Offset(x - arrowImg.width * apx / 2f, y), apx)
    }
}

private fun DrawScope.drawDragon(fx: MinecraftFxController, t: Long, dt: Float) {
    val active = fx.dragonStart != 0L && t - fx.dragonStart < MinecraftFxController.DRAGON_NS
    if (active) {
        val p = (t - fx.dragonStart).toFloat() / MinecraftFxController.DRAGON_NS
        val e = p * p * (3f - 2f * p) * 0.6f + p * 0.4f // ease in-out-ish glide
        val px = 4.4.dp.toPx()
        val r = fx.dragonRenderer
        val w = r.width * px
        drawDragonPass(p, r, (t - fx.dragonStart) / 1e9f, px, yFrac = 0.14f, roarAt = 0.32f)
        val x = -w + (size.width + 2 * w) * e
        val y = size.height * (0.14f + 0.3f * e)
        // trailing ender particles
        repeat(3) {
            fx.particles += Particle(
                x = x + Random.nextFloat() * w * 0.3f,
                y = y + 5 * px + (Random.nextFloat() - 0.5f) * 6 * px,
                vx = -(20 + Random.nextFloat() * 60).dp.toPx(),
                vy = (Random.nextFloat() - 0.3f) * 50.dp.toPx(),
                born = t,
                life = 0.7f + Random.nextFloat() * 0.6f,
                size = (2 + Random.nextInt(3)) * 1.6f.dp.toPx(),
                color = if (Random.nextBoolean()) Color(0xFFB04DFF) else Color(0xFFE45CFF)
            )
        }
    } else if (fx.dragonStart != 0L && fx.particles.isEmpty()) {
        fx.dragonStart = 0L
    }
    if (fx.particles.isEmpty()) return
    val it = fx.particles.iterator()
    while (it.hasNext()) {
        val pt = it.next()
        val age = (t - pt.born) / 1_000_000_000f
        if (age > pt.life) { it.remove(); continue }
        pt.x += pt.vx * dt
        pt.y += pt.vy * dt
        val a = 1f - age / pt.life
        drawRect(pt.color.copy(alpha = a), topLeft = Offset(pt.x, pt.y), size = Size(pt.size * a.coerceAtLeast(0.4f), pt.size * a.coerceAtLeast(0.4f)), blendMode = BlendMode.Plus)
    }
}
