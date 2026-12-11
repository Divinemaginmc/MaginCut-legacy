package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color as AColor
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.chat.ChatEngine
import com.example.social.ArcadeGame
import com.example.social.ArcadeGames
import com.example.social.ArcadeHub
import com.example.social.Identity
import com.example.ui.chat.ChatFxPrefs
import com.example.ui.chat.ChatImpact
import com.example.ui.chat.ChatNeon
import com.example.ui.chat.ChatSounds
import com.example.ui.chat.Sfx
import com.example.ui.theme.ChakraPetchFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

// =====================================================================================  game host

/**
 * App-level host: whenever [ArcadeHub.launch] holds a match (live lobby start, vs bot or
 * pass-and-play) the full-screen game opens on top of everything — even if the player is on
 * another tab when the host presses START.
 */
@Composable
fun ArcadeHost() {
    val launch by ArcadeHub.launch.collectAsState()
    val current = launch ?: return
    ArcadeGameDialog(current)
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
private fun ArcadeGameDialog(launch: ArcadeHub.Launch) {
    val context = LocalContext.current
    var loading by remember(launch.matchId) { mutableStateOf(true) }
    var webRef by remember(launch.matchId) { mutableStateOf<WebView?>(null) }
    val main = remember { Handler(Looper.getMainLooper()) }

    fun js(code: String) {
        val w = webRef ?: return
        main.post { runCatching { w.evaluateJavascript(code, null) } }
    }

    fun close() {
        // A host who leaves mid-match ends it for everyone (the JS shows "The host left").
        if (launch.mode == ArcadeHub.Mode.LIVE && launch.isHost) {
            runCatching { ArcadeHub.gameSend(context, launch, JSONObject().put("k", "quit")) }
        }
        ArcadeHub.closeGame()
    }

    val bootJson = remember(launch.matchId) {
        val players = JSONArray().apply { launch.players.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) } }
        JSONObject()
            .put("game", launch.gameId)
            .put("players", players)
            .put("me", launch.meId)
            .put("host", launch.hostId)
            .put("mode", when (launch.mode) { ArcadeHub.Mode.LIVE -> "live"; ArcadeHub.Mode.BOT -> "bot"; ArcadeHub.Mode.LOCAL -> "local" })
            .put("seed", launch.seed)
            .put("delay", launch.startDelayMs)
            .put("sound", ChatFxPrefs.sound(context))
            .toString()
    }

    // Live traffic → the running game.
    LaunchedEffect(launch.matchId, webRef) {
        if (webRef == null || launch.mode != ArcadeHub.Mode.LIVE) return@LaunchedEffect
        ArcadeHub.gameInbox.collect { d -> js("window.Arcade&&Arcade.net(" + JSONObject.quote(d.toString()) + ")") }
    }
    // Official result (payout) → result overlay.
    LaunchedEffect(launch.matchId, webRef) {
        if (webRef == null) return@LaunchedEffect
        ArcadeHub.victories.collect { v ->
            if (v.matchId != launch.matchId) return@collect
            val r = JSONObject().put("w", v.winnerId).put("pay", v.payout).put("detail", "")
            js("window.Arcade&&Arcade.result(" + JSONObject.quote(r.toString()) + ")")
        }
    }
    // Never strand the player on a spinner.
    LaunchedEffect(launch.matchId) {
        delay(6_000)
        loading = false
    }

    EdgeToEdgeDialog(
        onDismissRequest = { close() },
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    ) {
        BackHandler { close() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF14040D))
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(AColor.rgb(20, 4, 13))
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        overScrollMode = View.OVER_SCROLL_NEVER
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.allowFileAccess = true
                        settings.setSupportZoom(false)
                        settings.builtInZoomControls = false
                        settings.textZoom = 100
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(m: ConsoleMessage?): Boolean {
                                if (m?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) android.util.Log.w("Arcade", "${m.message()} @${m.lineNumber()}")
                                return true
                            }
                        }
                        webViewClient = object : com.example.util.WebViewSafety.CrashSafeClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                // Fallback boot in case ready() fired before the bridge was attached.
                                main.postDelayed({
                                    runCatching { view?.evaluateJavascript("window.__booted||(window.__booted=1,Arcade.boot(" + JSONObject.quote(bootJson) + "))", null) }
                                    loading = false
                                }, 350)
                            }
                        }
                        addJavascriptInterface(
                            ArcadeBridge(
                                context = ctx.applicationContext,
                                launch = launch,
                                onReady = {
                                    main.post {
                                        runCatching { evaluateJavascript("window.__booted||(window.__booted=1,Arcade.boot(" + JSONObject.quote(bootJson) + "))", null) }
                                        loading = false
                                    }
                                },
                                onExit = { main.post { close() } }
                            ),
                            "ArcadeBridge"
                        )
                        loadUrl("file:///android_asset/arcade/index.html")
                        webRef = this
                    }
                },
                onRelease = { w ->
                    runCatching {
                        w.removeJavascriptInterface("ArcadeBridge")
                        w.stopLoading()
                        w.loadUrl("about:blank")
                        w.destroy()
                    }
                }
            )
            AnimatedVisibility(visible = loading, enter = fadeIn(), exit = fadeOut(tween(260))) {
                ArcadeLoading(ArcadeGames.byId(launch.gameId))
            }
        }
    }
}

@Composable
private fun ArcadeLoading(game: ArcadeGame?) {
    val inf = rememberInfiniteTransition(label = "arcadeLoad")
    val pulse by inf.animateFloat(0.85f, 1.12f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2A0A1E), Color(0xFF14040D), Color(0xFF07020A)))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(game?.emoji ?: "🎮", fontSize = 64.sp, modifier = Modifier.scale(pulse))
            Spacer(Modifier.height(18.dp))
            Text(
                (game?.title ?: "Battle Arcade").uppercase(),
                color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp
            )
            Spacer(Modifier.height(14.dp))
            CircularProgressIndicator(color = ChatNeon.Pink, trackColor = Color(0x22FFFFFF), strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(10.dp))
            Text("Loading arena…", color = ChatNeon.TextMid, fontFamily = ChakraPetchFontFamily, fontSize = 13.sp)
        }
    }
}

/** JS → Kotlin. Methods run on a WebView binder thread — keep them tiny and thread-safe. */
private class ArcadeBridge(
    private val context: Context,
    private val launch: ArcadeHub.Launch,
    private val onReady: () -> Unit,
    private val onExit: () -> Unit
) {
    @Volatile private var resultSent = false

    @JavascriptInterface
    fun send(json: String?) {
        val o = runCatching { JSONObject(json ?: return) }.getOrNull() ?: return
        ArcadeHub.gameSend(context, launch, o)
    }

    @JavascriptInterface
    fun result(json: String?) {
        if (resultSent) return
        val o = runCatching { JSONObject(json ?: return) }.getOrNull() ?: return
        resultSent = true
        val r = o.optJSONArray("r")
        val ranking = if (r == null) emptyList() else (0 until r.length()).map { r.optString(it) }.filter { it.isNotBlank() }
        val winner = o.optString("w")
        runCatching { ArcadeHub.reportResult(context, launch, winner, ranking, o.optString("detail")) }
    }

    /** Minimal haptics only (user rule): one light tap for a win/goal, one small pulse for a boom. */
    @JavascriptInterface
    fun haptic(kind: String?) {
        if (!ChatFxPrefs.haptics(context)) return
        when (kind) {
            "win", "goal" -> ChatImpact.haptic(ChatImpact.Haptic.TAP)
            "boom" -> ChatImpact.haptic(ChatImpact.Haptic.PULSE)
            else -> Unit
        }
    }

    @JavascriptInterface
    fun exit() = onExit()

    @JavascriptInterface
    fun ready() = onReady()

    @JavascriptInterface
    fun log(msg: String?) {
        android.util.Log.d("Arcade", msg?.take(300) ?: "")
    }
}

// =====================================================================================  launcher

private val STAKES = listOf(50, 100, 250)

/**
 * Dark-glass Arcade launcher (🎮 button in the chat input bar): pick a game + Aura stake, then
 * open a live lobby in this chat, play MAGIN-X bots, or pass-and-play on one phone.
 */
@Composable
fun ArcadeLauncherSheet(conversationId: String, onDismiss: () -> Unit, initialGameId: String? = null) {
    val context = LocalContext.current
    val liveOk = remember(conversationId) { runCatching { ChatEngine.get(context).sharedTopic(conversationId) != null }.getOrDefault(false) }
    var selected by remember { mutableStateOf(ArcadeGames.byId(initialGameId) ?: ArcadeGames.ALL.first()) }
    var stake by remember { mutableIntStateOf(100) }
    val myAura = remember { Identity.lifetimeAura(context) }

    EdgeToEdgeDialog(onDismissRequest = onDismiss, dimBehind = true) {
        BackHandler { onDismiss() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xCC07020A))
                .clickable(onClick = onDismiss, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() })
        ) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xF22A0A1E), Color(0xFA12061A), Color(0xFF0A0510))))
                    .border(BorderStroke(1.dp, Brush.horizontalGradient(listOf(ChatNeon.Pink, ChatNeon.Violet, ChatNeon.Cyan))), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(4.dp).clip(CircleShape).background(Color(0x44FFFFFF)))
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🎮", fontSize = 26.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("BATTLE ARCADE", color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("Wager Aura · winner takes the pot + 100–250 bonus", color = ChatNeon.TextMid, fontSize = 12.sp)
                    }
                    Text("✨ $myAura", color = Color(0xFFFFD24D), fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.height(14.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().height(330.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(ArcadeGames.ALL, key = { it.id }) { g ->
                        GameTile(g, selected.id == g.id) {
                            selected = g
                            ChatSounds.play(context, Sfx.TYPE_TICK, 0.5f)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(selected.blurb, color = ChatNeon.TextMid, fontSize = 12.sp, maxLines = 2)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("STAKE", color = ChatNeon.TextLow, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Spacer(Modifier.width(10.dp))
                    STAKES.forEach { s ->
                        val on = stake == s
                        Box(
                            Modifier
                                .padding(end = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (on) Color(0x33FFD24D) else Color(0x14FFFFFF))
                                .border(BorderStroke(1.dp, if (on) Color(0xFFFFD24D) else Color(0x26FFFFFF)), RoundedCornerShape(12.dp))
                                .clickable { stake = s }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("✨ $s", color = if (on) Color(0xFFFFD24D) else Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                NeonActionButton(
                    label = if (liveOk) "⚔️  OPEN LIVE LOBBY (${selected.minPlayers}–${selected.maxPlayers} players)" else "⚔️  Live lobbies work in rooms & DMs",
                    enabled = liveOk,
                    brush = Brush.horizontalGradient(listOf(ChatNeon.Pink, ChatNeon.Violet))
                ) {
                    ArcadeHub.createLobby(context, conversationId, selected.id, stake)
                    ChatSounds.play(context, Sfx.AMETHYST_CHIME, 0.7f)
                    onDismiss()
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NeonActionButton(
                        label = "🤖  vs MAGIN-X",
                        modifier = Modifier.weight(1f),
                        brush = Brush.horizontalGradient(listOf(Color(0xFF0E5A66), Color(0xFF1B2B7A)))
                    ) {
                        ArcadeHub.launchOffline(context, conversationId, selected.id, ArcadeHub.Mode.BOT)
                        onDismiss()
                    }
                    NeonActionButton(
                        label = if (selected.passAndPlay) "👥  Pass & Play" else "👥  2-phone only",
                        enabled = selected.passAndPlay,
                        modifier = Modifier.weight(1f),
                        brush = Brush.horizontalGradient(listOf(Color(0xFF5A0F33), Color(0xFF3B1A66)))
                    ) {
                        ArcadeHub.launchOffline(context, conversationId, selected.id, ArcadeHub.Mode.LOCAL)
                        onDismiss()
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Offline modes give XP only. Live wins pay Aura to your profile + 👑 leaderboard.",
                    color = ChatNeon.TextLow, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun GameTile(g: ArcadeGame, selected: Boolean, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "tile")
    val glow by inf.animateFloat(0.45f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "g")
    val border = if (selected) Brush.linearGradient(listOf(ChatNeon.Pink.copy(alpha = glow), ChatNeon.Cyan.copy(alpha = glow)))
    else Brush.linearGradient(listOf(Color(0x26FFFFFF), Color(0x14FFFFFF)))
    Column(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color(0x2EFF2E9A) else Color(0x10FFFFFF))
            .border(BorderStroke(if (selected) 1.6.dp else 1.dp, border), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.emoji, fontSize = 24.sp)
            Spacer(Modifier.weight(1f))
            Text(
                if (g.minPlayers == g.maxPlayers) "1v1" else "${g.minPlayers}–${g.maxPlayers}",
                color = if (selected) ChatNeon.Cyan else ChatNeon.TextLow, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp
            )
        }
        Text(g.title, color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
    }
}

@Composable
private fun NeonActionButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, brush: Brush, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(16.dp))
            .background(brush)
            .border(BorderStroke(1.dp, Color(0x40FFFFFF)), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 10.dp))
    }
}

/** Glowing 🎮 button for the chat input bar. */
@Composable
fun ArcadeInputButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "arcadeBtn")
    val g by inf.animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "g")
    Box(
        modifier
            .size(40.dp)
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(ChatNeon.Pink.copy(alpha = 0.55f * g), Color.Transparent), center = center, radius = size.minDimension * 0.85f), radius = size.minDimension * 0.85f)
            }
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0x55FF2E9A), Color(0x559B5CFF))))
            .border(BorderStroke(1.dp, Brush.linearGradient(listOf(ChatNeon.Pink, ChatNeon.Cyan))), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text("🎮", fontSize = 18.sp) }
}

// =====================================================================================  lobby card

/** ⚔️ LIVE CHALLENGE / GAME LOBBY glass card rendered in the chat feed. */
@Composable
fun ArcadeLobbyCard(conversationId: String, card: JSONObject, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val matchId = card.optString("m")
    LaunchedEffect(matchId) { ArcadeHub.ensureKnown(context, conversationId, card) }
    val lobbies by ArcadeHub.lobbies.collectAsState()
    val lobby = lobbies[matchId]
    val game = ArcadeGames.byId(lobby?.gameId ?: card.optString("g"))
    val myId = remember { Identity.chatId(context) }
    val players = lobby?.players ?: emptyList()
    val max = game?.maxPlayers ?: card.optInt("max", 8)
    val min = game?.minPlayers ?: card.optInt("min", 2)
    val state = lobby?.state ?: "open"
    val isHost = (lobby?.hostId ?: card.optString("h")) == myId
    val joined = players.any { it.id == myId }
    val stake = lobby?.stake ?: card.optInt("s")
    val stale = state == "open" && lobby != null && System.currentTimeMillis() - lobby.createdAt > 45 * 60_000L && players.size <= 1

    val inf = rememberInfiniteTransition(label = "lobby")
    val sweep by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "s")
    val accent = when (state) { "live" -> ChatNeon.Cyan; "done" -> Color(0xFFFFD24D); else -> ChatNeon.Pink }

    Column(
        modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xE62A0A1E), Color(0xF012061A))))
            .drawBehind {
                // moving neon sheen
                val x = size.width * (sweep * 1.6f - 0.3f)
                drawRect(Brush.linearGradient(listOf(Color.Transparent, accent.copy(alpha = 0.14f), Color.Transparent), start = Offset(x - 120f, 0f), end = Offset(x + 120f, size.height)))
            }
            .border(BorderStroke(1.2.dp, Brush.linearGradient(listOf(accent, ChatNeon.Violet, ChatNeon.Cyan))), RoundedCornerShape(20.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (state) { "live" -> "🔴 MATCH LIVE"; "done" -> "👑 MATCH OVER"; else -> "⚔️ LIVE CHALLENGE" },
                color = accent, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp
            )
            Spacer(Modifier.weight(1f))
            if (stake > 0) Text("✨ $stake Aura", color = Color(0xFFFFD24D), fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(game?.emoji ?: "🎮", fontSize = 30.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(game?.title ?: "Arcade match", color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Host: " + (lobby?.hostName ?: card.optString("hn", "?")), color = ChatNeon.TextMid, fontSize = 12.sp, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${players.size.coerceAtLeast(1)}/$max", color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("players", color = ChatNeon.TextLow, fontSize = 10.sp)
            }
        }
        if (players.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                players.joinToString("  ·  ") { (if (it.id == lobby?.hostId) "★ " else "") + it.name.take(14) },
                color = ChatNeon.TextMid, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(12.dp))
        when {
            state == "done" -> Text(
                "👑 ${lobby?.winnerName ?: "Winner"} took it" + (if ((lobby?.payout ?: 0) > 0) " · +${lobby?.payout} Aura" else ""),
                color = Color(0xFFFFD24D), fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp
            )
            state == "live" -> Text(
                if (joined) "Match in progress — good luck!" else "Match in progress · spectators get the result here",
                color = ChatNeon.Cyan, fontSize = 12.sp
            )
            stale -> Text("Lobby expired", color = ChatNeon.TextLow, fontSize = 12.sp)
            isHost -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val canStart = players.size >= min
                NeonActionButton(
                    label = if (canStart) "▶ START MATCH" else "Waiting for ${min - players.size} more…",
                    enabled = canStart,
                    modifier = Modifier.weight(1f),
                    brush = Brush.horizontalGradient(listOf(ChatNeon.Pink, ChatNeon.Violet))
                ) { ArcadeHub.startMatch(context, matchId) }
            }
            joined -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonActionButton(label = "✓ Joined · waiting for host", enabled = false, modifier = Modifier.weight(1f), brush = Brush.horizontalGradient(listOf(Color(0xFF0E5A66), Color(0xFF1B2B7A)))) {}
                NeonActionButton(label = "Leave", modifier = Modifier.width(86.dp), brush = Brush.horizontalGradient(listOf(Color(0x33FFFFFF), Color(0x22FFFFFF)))) { ArcadeHub.leave(context, matchId) }
            }
            players.size >= max -> Text("Lobby full", color = ChatNeon.TextLow, fontSize = 12.sp)
            else -> NeonActionButton(
                label = "⚔️ JOIN" + (if (stake > 0) " · stake $stake" else ""),
                brush = Brush.horizontalGradient(listOf(ChatNeon.Cyan.copy(alpha = 0.9f), ChatNeon.Violet))
            ) {
                ArcadeHub.join(context, matchId)
                ChatSounds.play(context, Sfx.SCULK_CLICK, 0.7f)
            }
        }
    }
}

// =====================================================================================  victory banner

/**
 * Chat-level victory celebration: banner + chord + minimal haptic. The mob reactions (COOL wolf /
 * Warden boom) are triggered by the caller through [onCelebrate].
 */
@Composable
fun ArcadeVictoryBanner(conversationId: String?, onCelebrate: (ArcadeHub.Victory) -> Unit) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<ArcadeHub.Victory?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(conversationId) {
        ArcadeHub.victories.collect { v ->
            if (conversationId != null && v.conversationId != conversationId) return@collect
            shown = v
            if (v.iWon) ChatSounds.play(context, Sfx.LEVEL_UP, 0.9f) else if (v.iPlayed) ChatSounds.play(context, Sfx.VILLAGER_HMMM, 0.7f)
            onCelebrate(v)
            scope.launch {
                delay(4_200)
                if (shown?.matchId == v.matchId) shown = null
            }
        }
    }
    AnimatedVisibility(
        visible = shown != null,
        enter = slideInVertically { -it } + fadeIn() + scaleIn(initialScale = 0.9f),
        exit = slideOutVertically { -it } + fadeOut()
    ) {
        val v = shown ?: return@AnimatedVisibility
        Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.TopCenter) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xF02A1A00), Color(0xF012061A))))
                    .border(BorderStroke(1.2.dp, Brush.horizontalGradient(listOf(Color(0xFFFFD24D), ChatNeon.Pink))), RoundedCornerShape(18.dp))
                    .clickable { shown = null }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (v.iWon) "👑" else "⚔️", fontSize = 26.sp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        if (v.iWon) "VICTORY!" else "${v.winnerName} WINS",
                        color = Color(0xFFFFD24D), fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp
                    )
                    Text(
                        ArcadeHub.titleFor(v.gameId) + if (v.payout > 0) " · +${v.payout} Aura" else if (v.iWon) " · +40 XP" else "",
                        color = Color.White, fontSize = 12.sp
                    )
                }
            }
        }
    }
}
