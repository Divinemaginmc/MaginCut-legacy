package com.example.ui.chat

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ChakraPetchFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PlayfairDisplayFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * GTA SA/V-style HUD state for the open chat: ⭐ wanted level + 💚 $AURA respect cash, plus the
 * WASTED / MISSION PASSED full-screen moments. Fed by [VibeScanner] (through the referee) and by
 * the 3D stage cues, so manual Director triggers get the same overlays.
 */
object GtaHud {
    sealed class Moment(val at: Long) {
        class Wasted(at: Long, val messageId: String) : Moment(at)
        class Passed(at: Long, val messageId: String, val aura: Int) : Moment(at)
    }

    data class Gain(val amount: Int, val at: Long)

    private const val PREFS = "absolution_gta_hud"
    private val _wanted = MutableStateFlow(0f)
    val wanted: StateFlow<Float> = _wanted.asStateFlow()
    private val _respect = MutableStateFlow(0L)
    val respect: StateFlow<Long> = _respect.asStateFlow()
    private val _gain = MutableStateFlow<Gain?>(null)
    val gain: StateFlow<Gain?> = _gain.asStateFlow()
    private val _moment = MutableStateFlow<Moment?>(null)
    val moment: StateFlow<Moment?> = _moment.asStateFlow()
    private val _siren = MutableStateFlow(0L)
    val siren: StateFlow<Long> = _siren.asStateFlow()

    @Volatile private var app: Context? = null
    @Volatile private var conversation: String = ""
    @Volatile private var pendingAura = 0

    fun attach(context: Context) { app = context.applicationContext }

    fun hudOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("hud_on", true)
    fun setHudOn(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("hud_on", on).apply()

    fun savedWanted(context: Context, conv: String) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat("w_$conv", 0f)
    fun savedRespect(context: Context, conv: String) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("r_$conv", 0L)

    /** The referee of [conv] pushes the scanner's numbers here. */
    fun update(conv: String, wanted: Float, respect: Long) {
        val switched = conv != conversation
        conversation = conv
        val gained = (respect - _respect.value).toInt()
        _wanted.value = wanted.coerceIn(0f, 5f)
        _respect.value = respect
        if (!switched && gained > 0) _gain.value = Gain(gained, System.currentTimeMillis())
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putFloat("w_$conv", wanted)?.putLong("r_$conv", respect)?.apply()
    }

    /** Respect for wins outside the chat text (mini-games, Director "Mission passed"…). */
    fun addRespect(amount: Int) {
        if (amount == 0) return
        val conv = conversation
        val next = (_respect.value + amount).coerceIn(0L, 999_999L)
        val c = app
        if (c != null && conv.isNotBlank()) c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("r_$conv", next).apply()
        _respect.value = next
        if (amount > 0) _gain.value = Gain(amount, System.currentTimeMillis())
        pendingAura += amount
    }

    /** Lets the referee's scanner pick up respect added from outside (mini-game wins). */
    fun drainPendingAura(): Int = pendingAura.also { pendingAura = 0 }

    fun showWasted(messageId: String) {
        val now = System.currentTimeMillis()
        val cur = _moment.value
        if (cur is Moment.Wasted && now - cur.at < 1_600L) return
        _moment.value = Moment.Wasted(now, messageId)
    }

    fun showPassed(messageId: String, aura: Int = 0) {
        val now = System.currentTimeMillis()
        val cur = _moment.value
        if (cur is Moment.Passed && now - cur.at < 1_600L) {
            if (aura > cur.aura) _moment.value = Moment.Passed(cur.at, cur.messageId.ifBlank { messageId }, aura)
            return
        }
        _moment.value = Moment.Passed(now, messageId, aura)
    }

    fun sirenPulse() { _siren.value = System.currentTimeMillis() }

    fun clearMoment() { _moment.value = null }
}

private val GtaGreen = Color(0xFF6BBF3A)
private val GtaGreenDark = Color(0xFF2E7D32)
private val GtaGold = Color(0xFFFFC93C)
private val GtaWastedRed = Color(0xFFC0182A)

private val outline = Shadow(color = Color.Black, offset = Offset(2.5f, 2.5f), blurRadius = 1.5f)

/** ⭐⭐⭐☆☆  $AURA 000450, pinned top-right of the chat. */
@Composable
fun GtaWantedHud(modifier: Modifier = Modifier) {
    val wanted by GtaHud.wanted.collectAsState()
    val respect by GtaHud.respect.collectAsState()
    val gain by GtaHud.gain.collectAsState()
    val stars = kotlin.math.floor(wanted + 1e-4f).toInt().coerceIn(0, 5)
    val partial = (wanted - stars).coerceIn(0f, 1f)
    val shown = remember { Animatable(respect.toFloat()) }
    LaunchedEffect(respect) {
        // Cash ticks up digit-by-digit like the GTA money counter.
        val dist = kotlin.math.abs(respect - shown.value)
        shown.animateTo(respect.toFloat(), tween(durationMillis = (300 + dist * 2.2f).toInt().coerceAtMost(1_800), easing = LinearEasing))
    }
    val flash = rememberInfiniteTransition(label = "wantedFlash")
    val blink by flash.animateFloat(
        initialValue = 1f, targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "blink"
    )
    Column(horizontalAlignment = Alignment.End, modifier = modifier.testTag("gta_hud")) {
        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            for (i in 0 until 5) {
                val lit = i < stars
                val alpha = when {
                    lit && stars >= 3 -> blink.coerceAtLeast(0.55f) // pursuit: stars flash like GTA
                    lit -> 1f
                    i == stars && partial > 0.5f -> 0.55f
                    else -> 0.32f
                }
                GtaStar(lit = lit, size = 15.dp, modifier = Modifier.graphicsLayer { this.alpha = alpha })
            }
        }
        Box(contentAlignment = Alignment.CenterEnd) {
            Text(
                text = "\$AURA " + shown.value.toLong().coerceIn(0L, 999_999L).toString().padStart(6, '0'),
                style = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    letterSpacing = 0.5.sp,
                    brush = Brush.verticalGradient(listOf(Color(0xFF9BE36A), GtaGreen, GtaGreenDark)),
                    shadow = outline
                )
            )
        }
        GainPop(gain)
    }
}

@Composable
private fun GainPop(gain: GtaHud.Gain?) {
    var visible by remember { mutableStateOf<GtaHud.Gain?>(null) }
    LaunchedEffect(gain?.at) {
        val g = gain ?: return@LaunchedEffect
        if (System.currentTimeMillis() - g.at > 2_000L) return@LaunchedEffect
        visible = g
        delay(1_600L)
        if (visible?.at == g.at) visible = null
    }
    AnimatedVisibility(visible = visible != null, enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut()) {
        val g = visible ?: return@AnimatedVisibility
        Text(
            "+\$${g.amount}",
            style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = GtaGold, shadow = outline)
        )
    }
}

@Composable
fun GtaStar(lit: Boolean, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val ro = this.size.minDimension / 2f
        val ri = ro * 0.45f
        val p = Path()
        for (k in 0 until 10) {
            val r = if (k % 2 == 0) ro else ri
            val a = -PI / 2 + k * PI / 5
            val x = cx + (r * cos(a)).toFloat()
            val y = cy + (r * sin(a)).toFloat()
            if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        drawPath(p, if (lit) Color.White else Color(0xFF3A3A3A), style = Fill)
        drawPath(p, Color.Black, style = Stroke(width = this.size.minDimension * 0.11f))
    }
}

/**
 * Wrap the chat content: while WASTED is on screen everything underneath drains to grayscale
 * (offscreen compositing only during the moment, so it costs nothing otherwise).
 */
fun Modifier.gtaWastedGrade(): Modifier = composed {
    val moment by GtaHud.moment.collectAsState()
    val m = moment as? GtaHud.Moment.Wasted
    val amount = remember { Animatable(0f) }
    LaunchedEffect(m?.at) {
        if (m == null) { amount.snapTo(0f); return@LaunchedEffect }
        amount.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        delay(1_450L)
        amount.animateTo(0f, tween(420))
    }
    val a = amount.value
    if (a <= 0.001f) this
    else this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Saturation blend with a grey source = take the luminance only → grayscale.
                drawRect(Color.Gray, alpha = a, blendMode = BlendMode.Saturation)
            } else {
                drawRect(Color(0xFF606060), alpha = 0.55f * a, blendMode = BlendMode.Multiply)
            }
            drawRect(Color.Black, alpha = 0.18f * a)
        }
}

/** Full-screen WASTED stamp + gold MISSION PASSED banner. Draw it above the chat, below dialogs. */
@Composable
fun GtaMomentOverlay(modifier: Modifier = Modifier) {
    val moment by GtaHud.moment.collectAsState()
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (val m = moment) {
            is GtaHud.Moment.Wasted -> WastedStamp(m)
            is GtaHud.Moment.Passed -> MissionPassed(m)
            null -> Unit
        }
    }
}

@Composable
private fun WastedStamp(m: GtaHud.Moment.Wasted) {
    val p = remember(m.at) { Animatable(0f) }
    LaunchedEffect(m.at) {
        // 2 s slow-motion: the stamp drifts in slowly, holds, then fades.
        p.animateTo(1f, tween(2_000, easing = LinearEasing))
        if (GtaHud.moment.value?.at == m.at) GtaHud.clearMoment()
    }
    val t = p.value
    val inP = (t / 0.22f).coerceIn(0f, 1f)
    val outP = ((t - 0.86f) / 0.14f).coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f * (1f - outP)))))
            .testTag("gta_wasted"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "wasted",
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = PlayfairDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 64.sp,
                letterSpacing = 1.sp,
                color = GtaWastedRed,
                shadow = Shadow(Color.Black, Offset(5f, 5f), 3f)
            ),
            modifier = Modifier.graphicsLayer {
                val s = 1.35f - 0.35f * FastOutSlowInEasing.transform(inP) - 0.04f * t
                scaleX = s; scaleY = s
                alpha = inP * (1f - outP)
            }
        )
    }
}

@Composable
private fun MissionPassed(m: GtaHud.Moment.Passed) {
    val p = remember(m.at) { Animatable(0f) }
    LaunchedEffect(m.at) {
        p.animateTo(1f, tween(3_200, easing = LinearEasing))
        if (GtaHud.moment.value?.at == m.at) GtaHud.clearMoment()
    }
    val t = p.value
    val inP = (t / 0.12f).coerceIn(0f, 1f)
    val outP = ((t - 0.85f) / 0.15f).coerceIn(0f, 1f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .graphicsLayer { alpha = inP * (1f - outP); translationY = (1f - inP) * 40f }
            .testTag("gta_mission_passed")
    ) {
        Text(
            "MISSION PASSED!",
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = ChakraPetchFontFamily,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic,
                fontSize = 38.sp,
                brush = Brush.verticalGradient(listOf(Color(0xFFFFF3B0), GtaGold, Color(0xFFB8860B))),
                shadow = Shadow(Color.Black, Offset(4f, 4f), 2f)
            )
        )
        Text(
            if (m.aura > 0) "+RESPECT   \$${m.aura}" else "+RESPECT",
            style = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color.White,
                shadow = outline
            )
        )
    }
}
