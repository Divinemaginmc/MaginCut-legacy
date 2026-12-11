package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.social.ArcadeGames
import com.example.social.Identity
import com.example.social.ShareCard
import com.example.social.SocialTokens
import com.example.social.VaultItem
import com.example.social.VaultStore
import com.example.ui.chat.ChatNeon
import com.example.ui.chat.ChatSounds
import com.example.ui.chat.Sfx
import com.example.ui.theme.ChakraPetchFontFamily
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Renders a ⟦ABX:…⟧ chat token as a rich card. Falls back to plain text for unknown kinds. */
@Composable
fun SocialTokenCard(
    conversationId: String,
    token: SocialTokens.Token,
    outgoing: Boolean,
    timestampMillis: Long,
    onToast: (String) -> Unit = {}
) {
    when (token.kind) {
        "lobby" -> ArcadeLobbyCard(conversationId, token.data)
        "drop" -> VaultDropCard(token.data, outgoing, fresh = System.currentTimeMillis() - timestampMillis < 15_000L, onToast = onToast)
        "result" -> ResultCard(token.data)
        "battle" -> RoastBattleBanner(token.data)
        "share" -> ShareTokenCard(token.data)
        else -> Text("✨ Absolution card", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(10.dp))
    }
}

// =====================================================================================  🎁 Vault drop

@Composable
fun VaultDropCard(data: JSONObject, outgoing: Boolean, fresh: Boolean, onToast: (String) -> Unit) {
    val context = LocalContext.current
    val item = remember(data.toString()) { VaultItem.fromDrop(data) }
    val lid = remember { Animatable(if (fresh) 0f else 1f) }
    var saved by remember { mutableStateOf(VaultStore.contains(item.content)) }
    LaunchedEffect(Unit) {
        VaultStore.init(context)
        saved = VaultStore.contains(item.content)
        if (lid.value < 1f) {
            kotlinx.coroutines.delay(250)
            lid.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
            if (!outgoing) ChatSounds.play(context, Sfx.AMETHYST_CHIME, 0.9f)
        }
    }
    Column(
        Modifier
            .widthIn(max = 300.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF0241034), Color(0xF00E0616))))
            .border(BorderStroke(1.2.dp, Brush.linearGradient(listOf(Color(0xFFB04DFF), ChatNeon.Cyan))), RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EnderChest(open = lid.value, modifier = Modifier.size(54.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("🎁 VAULT DROP", color = Color(0xFFD9A6FF), fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(
                    (data.optString("from").ifBlank { "Someone" }) + " sent a " + VaultItem.typeLabel(item.type).lowercase(),
                    color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (lid.value > 0.6f) {
            Spacer(Modifier.height(10.dp))
            VaultItemPreview(item)
            if (!outgoing) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (saved) Brush.horizontalGradient(listOf(Color(0x2222E5FF), Color(0x2222E5FF)))
                            else Brush.horizontalGradient(listOf(Color(0xFF7A2BD9), Color(0xFF1B6C88)))
                        )
                        .clickable(enabled = !saved) {
                            if (VaultStore.saveItem(context, item)) onToast("Saved to your Vault 🗄️")
                            saved = true
                        }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (saved) "✓ In your Vault" else "⬇ Save to my Vault", color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun VaultItemPreview(item: VaultItem, compact: Boolean = false) {
    val context = LocalContext.current
    when (item.type) {
        "meme" -> AsyncImage(
            model = item.content,
            contentDescription = item.title.ifBlank { "Meme" },
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().heightIn(max = if (compact) 120.dp else 260.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x22000000))
        )
        "roast" -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x33FF2E9A)).border(BorderStroke(1.dp, Color(0x66FF2E9A)), RoundedCornerShape(12.dp)).padding(10.dp)
        ) {
            Text("🔥 MAGIN-X ROAST", color = ChatNeon.PinkSoft, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text(item.content, color = Color.White, fontSize = 14.sp, maxLines = if (compact) 3 else 12, overflow = TextOverflow.Ellipsis)
        }
        "link" -> Text(
            "🔗 " + item.content,
            color = ChatNeon.Cyan, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.content)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        )
        else -> Text(item.content, color = Color.White, fontSize = 14.sp, maxLines = if (compact) 3 else 14, overflow = TextOverflow.Ellipsis)
    }
}

/** Pixel Ender Chest: obsidian body, cyan latch, lid swings open with a purple light burst. */
@Composable
fun EnderChest(open: Float, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "chest")
    val shimmer by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "s")
    Canvas(modifier) {
        val px = size.minDimension / 16f
        val ox = (size.width - px * 16f) / 2f
        val oy = (size.height - px * 16f) / 2f
        fun block(x: Int, y: Int, w: Int, h: Int, c: Color) = drawRect(c, Offset(ox + x * px, oy + y * px), Size(w * px, h * px))
        // light burst
        if (open > 0.05f) {
            val cx = ox + 8f * px
            val cy = oy + 8f * px
            drawCircle(Brush.radialGradient(listOf(Color(0xFFD27BFF).copy(alpha = 0.75f * open), Color.Transparent), Offset(cx, cy), px * 11f), px * 11f, Offset(cx, cy))
            for (i in 0 until 8) {
                val a = (i / 8f + shimmer * 0.12f) * 2f * PI.toFloat()
                val r1 = px * 3f
                val r2 = px * (6f + 3f * open)
                drawLine(Color(0xFFE6B3FF).copy(alpha = 0.5f * open), Offset(cx + cos(a) * r1, cy - 2 * px + sin(a) * r1), Offset(cx + cos(a) * r2, cy - 2 * px + sin(a) * r2), strokeWidth = px * 0.6f)
            }
        }
        // body
        block(2, 8, 12, 7, Color(0xFF1A1126))
        block(2, 8, 12, 1, Color(0xFF3B2160))
        block(3, 10, 10, 4, Color(0xFF140C1F))
        block(4, 11, 2, 1, Color(0xFF3B2160)); block(10, 12, 2, 1, Color(0xFF3B2160))
        // lid (rotates around back hinge)
        rotate(degrees = -70f * open, pivot = Offset(ox + 2f * px, oy + 8f * px)) {
            drawRect(Color(0xFF241634), Offset(ox + 2 * px, oy + 4 * px), Size(12 * px, 4 * px))
            drawRect(Color(0xFF3B2160), Offset(ox + 2 * px, oy + 4 * px), Size(12 * px, px))
            drawRect(Color(0xFF2EF2E2), Offset(ox + 7 * px, oy + 7 * px), Size(2 * px, 2 * px))
        }
        // eye glints
        drawEyeGlint(ox, oy, px, shimmer)
    }
}

private fun DrawScope.drawEyeGlint(ox: Float, oy: Float, px: Float, t: Float) {
    val a = (sin(t * 2f * PI.toFloat()) * 0.5f + 0.5f)
    drawRect(Color(0xFF2EF2E2).copy(alpha = 0.3f + 0.5f * a), Offset(ox + 7 * px, oy + 9 * px), Size(2 * px, px))
}

// =====================================================================================  results / battle

@Composable
private fun ResultCard(data: JSONObject) {
    val context = LocalContext.current
    val me = remember { Identity.chatId(context) }
    val kind = data.optString("kind")
    val iWon = data.optString("w") == me
    Column(
        Modifier
            .widthIn(max = 300.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Color(0xF0102A0A), Color(0xF00A1A10))))
            .border(BorderStroke(1.2.dp, Brush.linearGradient(listOf(ChatNeon.XpGreen, ChatNeon.Cyan))), RoundedCornerShape(18.dp))
            .drawBehind { drawXpOrbs(this) }
            .padding(14.dp)
    ) {
        Text(if (kind == "trivia") "🧠 TRIVIA — CORRECT!" else "👑 RESULT", color = ChatNeon.XpGreen, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            (if (iWon) "You" else data.optString("wn", "Someone")) + " nailed it first",
            color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp
        )
        if (data.has("a")) Text("Answer: " + data.optString("a"), color = ChatNeon.TextMid, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Text("+${data.optInt("xp", 50)} XP", color = ChatNeon.XpGreen, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

private fun drawXpOrbs(scope: DrawScope) = with(scope) {
    val seeds = listOf(0.12f to 0.3f, 0.82f to 0.22f, 0.7f to 0.8f, 0.9f to 0.6f, 0.3f to 0.85f)
    seeds.forEachIndexed { i, (x, y) ->
        val r = (6 + i * 2).dp.toPx()
        drawCircle(Brush.radialGradient(listOf(Color(0x887DFF3A), Color.Transparent), Offset(size.width * x, size.height * y), r * 2), r * 2, Offset(size.width * x, size.height * y))
        drawCircle(Color(0xFFB9FF5C).copy(alpha = 0.55f), r * 0.45f, Offset(size.width * x, size.height * y))
    }
}

@Composable
private fun RoastBattleBanner(data: JSONObject) {
    val inf = rememberInfiniteTransition(label = "battle")
    val flame by inf.animateFloat(0.6f, 1f, infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "f")
    val r = data.optInt("r", 1)
    Column(
        Modifier
            .widthIn(max = 310.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF3A0A06), Color(0xFF1A0410))))
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFFFF5A1F).copy(alpha = 0.35f * flame)), startY = size.height * 0.4f, endY = size.height))
            }
            .border(BorderStroke(1.5.dp, Brush.horizontalGradient(listOf(Color(0xFFFF5A1F), ChatNeon.Pink, Color(0xFFFFD24D)))), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🔥 ROAST BATTLE 🔥", color = Color(0xFFFFD24D), fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(data.optString("an", "A").take(14), color = ChatNeon.PinkSoft, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("  VS  ", color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(data.optString("bn", "B").take(14), color = ChatNeon.Cyan, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text("ROUND $r / ${data.optInt("of", 3)} — both fighters, drop your roast!", color = Color.White, fontSize = 12.sp)
        Text("MAGIN-X judges after round 3 · winner +150 Aura", color = ChatNeon.TextMid, fontSize = 11.sp)
    }
}

@Composable
private fun ShareTokenCard(data: JSONObject) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(
        Modifier
            .widthIn(max = 300.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xE612061A))
            .border(BorderStroke(1.dp, ChatNeon.Pink.copy(alpha = 0.7f)), RoundedCornerShape(16.dp))
            .clickable {
                scope.launch {
                    ShareCard.share(context, ShareCard.Spec(data.optString("kicker", "✨ ABSOLUTION"), data.optString("title"), data.optString("body")))
                }
            }
            .padding(12.dp)
    ) {
        Text(data.optString("kicker", "📸 SHARE CARD"), color = ChatNeon.PinkSoft, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        Text(data.optString("title"), color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(data.optString("body"), color = ChatNeon.TextMid, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
        Text("Tap to share PNG", color = ChatNeon.Cyan, fontSize = 11.sp)
    }
}

/** Helper for game titles in other screens. */
fun gameTitle(id: String?): String = ArcadeGames.byId(id)?.title ?: "Arcade"
