package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.social.Lounge
import com.example.social.VoiceRecorder
import com.example.ui.chat.ChatFxPrefs
import com.example.ui.chat.ChatImpact
import com.example.ui.chat.ChatNeon
import com.example.ui.chat.ChatSounds
import com.example.ui.chat.Sfx
import com.example.ui.theme.ChakraPetchFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import kotlin.math.abs
import kotlin.math.sin

/** 🎧 Collapsible Hangout Lounge bar at the top of Public Rooms. */
@Composable
fun HangoutLoungeBar(modifier: Modifier = Modifier, onToast: (String) -> Unit = {}) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        Lounge.open(context)
        onDispose { Lounge.close(context) }
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val now by Lounge.nowPlaying.collectAsState()
    val listeners by Lounge.listeners.collectAsState()
    val listening by Lounge.listening.collectAsState()
    val buffering by Lounge.buffering.collectAsState()
    val playingAudio = (now?.kind == "radio" && listening) || now?.kind == "yt"

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Color(0xE62A0A1E), Color(0xE6120A2A))))
            .border(BorderStroke(1.dp, Brush.horizontalGradient(listOf(ChatNeon.Pink, ChatNeon.Violet, ChatNeon.Cyan))), RoundedCornerShape(18.dp))
            .testTag("hangout_lounge")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text("🎧", fontSize = 20.sp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("HANGOUT LOUNGE", color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    now?.let { (if (it.kind == "yt") "📺 " else "📻 ") + it.title.ifBlank { "Now playing" } + " · by " + it.byName } ?: "Nothing playing — start the vibe",
                    color = ChatNeon.TextMid, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (playingAudio) Equalizer(Modifier.size(width = 22.dp, height = 16.dp))
            Spacer(Modifier.width(8.dp))
            Text("👥 $listeners", color = ChatNeon.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(if (expanded) "▲" else "▼", color = ChatNeon.TextLow, fontSize = 12.sp)
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // ── now playing
                val np = now
                if (np?.kind == "yt") {
                    LoungeYouTube(np, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
                } else if (np?.kind == "radio") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x22000000)).padding(10.dp)
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(ChatNeon.Pink, ChatNeon.Violet)))
                                .clickable { Lounge.setListening(context, !listening) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (buffering) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                            else Text(if (listening) "■" else "▶", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(np.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (listening) (if (buffering) "Tuning in…" else "Live · in sync with the lounge") else "Tap ▶ to listen with everyone", color = ChatNeon.TextMid, fontSize = 11.sp)
                        }
                        if (listening && !buffering) Equalizer(Modifier.size(width = 30.dp, height = 22.dp))
                    }
                }
                if (np != null) {
                    Text("■ Stop for everyone", color = ChatNeon.TextLow, fontSize = 11.sp, modifier = Modifier.clickable { Lounge.stopAll(context) })
                }

                // ── stations
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Lounge.STATIONS, key = { it.id }) { st ->
                        val on = np?.src == st.src
                        Column(
                            Modifier
                                .width(118.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (on) Color(0x33FF2E9A) else Color(0x12FFFFFF))
                                .border(BorderStroke(1.dp, if (on) ChatNeon.Pink else Color(0x22FFFFFF)), RoundedCornerShape(12.dp))
                                .clickable {
                                    Lounge.play(context, st.kind, st.src, st.title)
                                    ChatSounds.play(context, Sfx.AMETHYST_CHIME, 0.5f)
                                }
                                .padding(8.dp)
                        ) {
                            Text(st.emoji, fontSize = 18.sp)
                            Text(st.title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 13.sp)
                        }
                    }
                    item(key = "lofigirl") {
                        Column(
                            Modifier
                                .width(118.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x12FFFFFF))
                                .border(BorderStroke(1.dp, Color(0x22FFFFFF)), RoundedCornerShape(12.dp))
                                .clickable { Lounge.play(context, "yt", "jfKfPfyJRdk", "lofi hip hop radio · Lofi Girl") }
                                .padding(8.dp)
                        ) {
                            Text("📺", fontSize = 18.sp)
                            Text("Lofi Girl (YouTube live)", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, lineHeight = 13.sp)
                        }
                    }
                }

                // ── your YouTube playlists (one Google sign-in → loaded automatically)
                YouTubePlaylistsRow()

                // ── paste a URL
                PasteToPlay(onToast)

                // ── push-to-talk
                PushToTalk(onToast)

                // ── voice notes (long-press a note: report · mute · block)
                VoiceNoteList(onToast)
            }
        }
    }
}

@Composable
private fun Equalizer(modifier: Modifier) {
    val inf = rememberInfiniteTransition(label = "eq")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "t")
    Canvas(modifier) {
        val bars = 4
        val w = size.width / (bars * 2 - 1)
        for (i in 0 until bars) {
            val h = size.height * (0.3f + 0.7f * abs(sin((t * 6.283f) + i * 1.3f)))
            drawRoundRect(
                Brush.verticalGradient(listOf(ChatNeon.Cyan, ChatNeon.Pink)),
                Offset(i * w * 2, size.height - h), Size(w, h), CornerRadius(w / 2, w / 2)
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoungeYouTube(np: Lounge.NowPlaying, modifier: Modifier) {
    val isList = np.src.startsWith("list:")
    val id = remember(np.src) { np.src.removePrefix("list:").replace(Regex("[^A-Za-z0-9_-]"), "") }
    // Everyone seeks to the same moment: seconds since the lounge started this video.
    val start = remember(np.src, np.startedAt) { ((System.currentTimeMillis() - np.startedAt) / 1000L).coerceAtLeast(0L) }
    val html = remember(id, start) {
        val embed = if (isList) "https://www.youtube-nocookie.com/embed/videoseries?list=$id&autoplay=1&playsinline=1&controls=1&modestbranding=1&rel=0&iv_load_policy=3&enablejsapi=1"
            else "https://www.youtube-nocookie.com/embed/$id?autoplay=1&playsinline=1&controls=1&modestbranding=1&rel=0&iv_load_policy=3&enablejsapi=1&start=$start"
        """
        <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
        <style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style>
        </head><body><iframe src="$embed" allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe></body></html>
        """.trimIndent()
    }
    Box(modifier.background(Color.Black)) {
        androidx.compose.runtime.key(id, np.startedAt) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        setBackgroundColor(android.graphics.Color.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.useWideViewPort = false
                        settings.loadWithOverviewMode = false
                        val web: WebView = this
                        runCatching { CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(web, true) } }
                        webViewClient = com.example.util.WebViewSafety.CrashSafeClient()
                        loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "UTF-8", null)
                    }
                },
                onRelease = { w -> runCatching { w.stopLoading(); w.loadUrl("about:blank"); w.destroy() } }
            )
        }
    }
}

@Composable
private fun PasteToPlay(onToast: (String) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var url by remember { mutableStateOf("") }
    fun go() {
        val u = url.trim()
        if (u.isEmpty()) return
        val yt = Lounge.youtubeId(u)
        when {
            yt != null -> { Lounge.play(context, "yt", yt, "YouTube · $yt"); Lounge.lastRefusal?.let(onToast) ?: run { url = "" } }
            Lounge.isStreamUrl(u) -> { Lounge.play(context, "radio", u, u.substringAfter("://").take(40)); Lounge.lastRefusal?.let(onToast) ?: run { url = "" } }
            else -> onToast("Paste a YouTube link or a radio stream URL")
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x14FFFFFF))
                .border(BorderStroke(1.dp, Color(0x26FFFFFF)), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            if (url.isEmpty()) Text("Paste YouTube / radio URL…", color = ChatNeon.TextLow, fontSize = 12.sp)
            BasicTextField(
                value = url,
                onValueChange = { url = it.take(400) },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                cursorBrush = SolidColor(ChatNeon.Cyan),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x22FFFFFF)).clickable {
                clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let { url = it.trim().take(400) } ?: onToast("Clipboard is empty")
            }.padding(horizontal = 10.dp, vertical = 9.dp)
        ) { Text("📋", fontSize = 14.sp) }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.clip(RoundedCornerShape(12.dp)).background(Brush.horizontalGradient(listOf(ChatNeon.Pink, ChatNeon.Violet))).clickable { go() }.padding(horizontal = 12.dp, vertical = 9.dp)
        ) { Text("▶ Play", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun PushToTalk(onToast: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember { VoiceRecorder(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { recorder.stopSilently() } }
    var recording by remember { mutableStateOf(false) }
    var bass by rememberSaveable { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var level by remember { mutableFloatStateOf(0f) }
    val wave = remember { mutableStateListOf<Float>() }
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hasPermission = ok
        if (!ok) onToast("Mic permission is needed for voice notes")
    }

    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        wave.clear()
        while (recording) {
            level = recorder.amplitude()
            elapsed = recorder.elapsedMs()
            wave.add(level)
            if (wave.size > 60) wave.removeAt(0)
            if (elapsed >= Lounge.MAX_VOICE_MS) break
            delay(50)
        }
    }

    fun finish(send: Boolean) {
        if (!recording) return
        recording = false
        val res = recorder.stop()
        if (!send) return
        if (res == null) { onToast("Hold the mic a little longer"); return }
        scope.launch {
            val ok = Lounge.sendVoice(context, res.first, res.second, bass)
            res.first.delete()
            if (ok) {
                ChatSounds.play(context, if (bass) Sfx.WARDEN_BOOM else Sfx.AMETHYST_CHIME, if (bass) 0.6f else 0.6f)
                if (bass && ChatFxPrefs.haptics(context)) ChatImpact.haptic(ChatImpact.Haptic.PULSE)
            } else onToast(Lounge.lastRefusal ?: "Voice note too long or failed")
        }
    }
    LaunchedEffect(elapsed >= Lounge.MAX_VOICE_MS) { if (recording && elapsed >= Lounge.MAX_VOICE_MS) finish(true) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        val inf = rememberInfiniteTransition(label = "mic")
        val pulse by inf.animateFloat(1f, 1.12f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "p")
        Box(
            Modifier
                .size(54.dp)
                .scale(if (recording) pulse + level * 0.25f else 1f)
                .clip(CircleShape)
                .background(
                    if (recording) Brush.radialGradient(listOf(if (bass) Color(0xFF2EF2E2) else ChatNeon.Pink, Color(0xFF3A0A2A)))
                    else Brush.linearGradient(listOf(Color(0x66FF2E9A), Color(0x669B5CFF)))
                )
                .border(BorderStroke(1.5.dp, if (bass) Color(0xFF2EF2E2) else ChatNeon.Pink), CircleShape)
                .pointerInput(hasPermission) {
                    detectTapGestures(
                        onPress = {
                            if (!hasPermission) {
                                permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@detectTapGestures
                            }
                            if (recorder.start()) {
                                recording = true
                                if (ChatFxPrefs.haptics(context)) ChatImpact.haptic(ChatImpact.Haptic.TICK)
                                val released = tryAwaitRelease()
                                finish(send = released)
                            } else onToast("Mic is busy")
                        }
                    )
                }
                .testTag("lounge_ptt"),
            contentAlignment = Alignment.Center
        ) { Text("🎙️", fontSize = 22.sp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (recording) {
                NeonWaveform(wave, if (bass) Color(0xFF2EF2E2) else ChatNeon.Pink, Modifier.fillMaxWidth().height(34.dp))
                Text("● ${"%.1f".format(elapsed / 1000f)}s / 15s · release to send", color = ChatNeon.PinkSoft, fontSize = 11.sp)
            } else {
                Text("Hold to talk", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("Voice notes play for everyone in the lounge", color = ChatNeon.TextMid, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (bass) Color(0x332EF2E2) else Color(0x12FFFFFF))
                .border(BorderStroke(1.dp, if (bass) Color(0xFF2EF2E2) else Color(0x22FFFFFF)), RoundedCornerShape(12.dp))
                .clickable {
                    bass = !bass
                    if (bass) ChatSounds.play(context, Sfx.WARDEN_HEARTBEAT, 0.5f)
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🟦", fontSize = 14.sp)
                Text("Thrum\nDeep Bass", color = if (bass) Color(0xFF2EF2E2) else ChatNeon.TextLow, fontSize = 9.sp, fontWeight = FontWeight.Bold, lineHeight = 10.sp)
            }
        }
    }
}

@Composable
private fun NeonWaveform(levels: List<Float>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val n = 60
        val w = size.width / n
        val mid = size.height / 2
        levels.takeLast(n).forEachIndexed { i, v ->
            val h = (0.08f + v.coerceIn(0f, 1f) * 0.92f) * size.height
            drawRoundRect(color.copy(alpha = 0.25f), Offset(i * w, mid - h / 2 - 2), Size(w * 0.7f, h + 4), CornerRadius(w, w))
            drawRoundRect(Brush.verticalGradient(listOf(Color.White, color)), Offset(i * w, mid - h / 2), Size(w * 0.7f, h), CornerRadius(w, w))
        }
    }
}

@Composable
private fun VoiceNoteList(onToast: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val all by Lounge.voiceNotes.collectAsState()
    val playing by Lounge.playingVoice.collectAsState()
    val muted by com.example.engine.social.LoungeSafety.muted.collectAsState()
    val blocked by com.example.engine.social.LoungeSafety.blocked.collectAsState()
    val cfg by com.example.engine.ops.RemoteConfig.values.collectAsState()
    val notes = remember(all, muted, blocked, cfg) { all.filter { com.example.engine.social.LoungeSafety.visible(it.fromId, it.id) } }
    var menuFor by remember { mutableStateOf<String?>(null) }
    if (notes.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("RECENT VOICE NOTES", color = ChatNeon.TextLow, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
        notes.takeLast(6).reversed().forEach { vn ->
            val on = playing == vn.id
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) Color(0x22FF2E9A) else Color(0x10FFFFFF))
                    .pointerInput(vn.id) {
                        detectTapGestures(
                            onTap = { Lounge.playVoice(context, vn) },
                            onLongPress = { menuFor = vn.id }
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("lounge_vn_${vn.id}")
            ) {
                DropdownMenu(expanded = menuFor == vn.id, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(text = { Text("⚑ Report") }, onClick = {
                        menuFor = null
                        scope.launch {
                            val err = com.example.engine.ops.Reports.submit(
                                com.example.engine.ops.Reports.Kind.LOUNGE,
                                target = "uid:${vn.fromId} vn:${vn.id}",
                                body = "Lounge voice note from ${vn.fromName} (${vn.ms / 1000}s)"
                            )
                            onToast(err ?: "Reported. The owner will review it.")
                        }
                    })
                    DropdownMenuItem(text = { Text("🔇 Mute ${vn.fromName.take(14)}") }, onClick = {
                        menuFor = null; com.example.engine.social.LoungeSafety.mute(context, vn.fromId); onToast("Muted")
                    })
                    DropdownMenuItem(text = { Text("⛔ Block ${vn.fromName.take(14)}") }, onClick = {
                        menuFor = null; com.example.engine.social.LoungeSafety.block(context, vn.fromId); onToast("Blocked")
                    })
                }
                Text(if (on) "🔊" else "▶", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Text(vn.fromName.take(16), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                val seed = vn.id.hashCode()
                Canvas(Modifier.weight(1f).height(16.dp)) {
                    val bars = 26
                    val bw = size.width / bars
                    for (i in 0 until bars) {
                        val h = size.height * (0.25f + 0.75f * (((seed shr (i % 24)) and 7) / 7f))
                        drawRoundRect(if (vn.bass) Color(0xFF2EF2E2) else ChatNeon.Pink, Offset(i * bw, (size.height - h) / 2), Size(bw * 0.6f, h), CornerRadius(bw, bw))
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text("${(vn.ms / 1000).coerceAtLeast(1)}s" + if (vn.bass) " 🟦" else "", color = ChatNeon.TextMid, fontSize = 11.sp)
            }
        }
    }
}

/** 📺 The signed-in user's own YouTube playlists (Liked videos first). Tap = play for the lounge. */
@Composable
private fun YouTubePlaylistsRow() {
    val context = LocalContext.current
    val lists by com.example.auth.YouTubeAuth.playlists.collectAsState()
    val status by com.example.auth.YouTubeAuth.status.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📺 Your YouTube playlists", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                if (lists.isEmpty()) "Connect" else "↻",
                color = ChatNeon.Cyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        val act = context as? android.app.Activity
                        if (com.example.auth.YouTubeAuth.isConnected(context)) com.example.auth.YouTubeAuth.refreshPlaylists(context)
                        else if (act != null) com.example.auth.YouTubeAuth.connectAfterSignIn(act, allowUi = true)
                        else com.example.auth.YouTubeAuth.startSupabaseOAuth(context)
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("lounge_youtube_connect")
            )
        }
        if (status.isNotBlank()) Text(status, color = ChatNeon.TextLow, fontSize = 10.sp)
        if (lists.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lists, key = { "pl_" + it.id }) { pl ->
                    Column(
                        Modifier
                            .width(132.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x12FFFFFF))
                            .border(BorderStroke(1.dp, Color(0x22FFFFFF)), RoundedCornerShape(12.dp))
                            .clickable {
                                Lounge.play(context, "yt", "list:" + pl.id, pl.title)
                                ChatSounds.play(context, Sfx.AMETHYST_CHIME, 0.5f)
                            }
                            .padding(6.dp)
                    ) {
                        if (pl.thumb != null) {
                            coil.compose.AsyncImage(
                                model = pl.thumb,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
                                    .background(Brush.linearGradient(listOf(ChatNeon.Pink, ChatNeon.Violet))),
                                contentAlignment = Alignment.Center
                            ) { Text("▶", color = Color.White, fontSize = 18.sp) }
                        }
                        Text(pl.title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 13.sp)
                        if (pl.count > 0) Text("${pl.count} videos", color = ChatNeon.TextLow, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}
