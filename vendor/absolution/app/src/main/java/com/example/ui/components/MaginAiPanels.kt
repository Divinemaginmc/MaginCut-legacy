package com.example.ui.components

import com.example.engine.studio.absEditable
import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.ai.magin.GeminiNanoCore
import com.example.ai.magin.MaginAction
import com.example.ai.magin.MaginConnectivity
import com.example.ai.magin.MaginMemoryCore
import com.example.ai.magin.MaginX
import com.example.ai.magin.TransformersJsCore
import com.example.ui.chat.ChatFxPrefs
import com.example.ui.chat.MaginExclusiveBadge
import com.example.ui.chat.ChatSounds
import com.example.ui.chat.Sfx
import kotlinx.coroutines.launch
import kotlin.math.sin

private val MaginCyan = Color(0xFF22E5FF)
private val MaginPink = Color(0xFFFF2E9A)
private val MaginViolet = Color(0xFF9B5CFF)

/** Plays a MAGIN sound if the user hasn't muted chat sounds. */
fun maginSfx(context: Context, sfx: Sfx, volume: Float = 1f) {
    if (ChatFxPrefs.sound(context)) ChatSounds.play(context, sfx, volume)
}

// ============================================================================ core tag / reply extras

/** "⚡ ONLINE CORE" / "📴 LOCAL CORE" chip. */
@Composable
fun MaginCoreTag(tag: String, engine: String?, modifier: Modifier = Modifier) {
    val online = tag.contains("ONLINE")
    val color = if (online) MaginCyan else Color(0xFFFFB347)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.absEditable("magin.tag", "MAGIN core tag")
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(tag, color = color, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
        if (!engine.isNullOrBlank()) {
            Text(
                "  ·  $engine",
                color = NeonInk.TextLow,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Everything MAGIN-X attaches under its reply: core tag, executed-action chips, exclusive image. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaginReplyExtras(
    coreTag: String?,
    engineLabel: String?,
    actionChips: List<String>,
    imageQuery: String?,
    imageUrl: String?,
    imageLoading: Boolean,
    onOpenImage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (coreTag == null && actionChips.isEmpty() && imageQuery == null) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.padding(start = 40.dp)) {
        if (imageQuery != null) {
            MaginExclusiveImage(query = imageQuery, url = imageUrl, loading = imageLoading, onOpen = onOpenImage)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            coreTag?.let { MaginCoreTag(it, engineLabel) }
            actionChips.forEach { chip ->
                Text(
                    chip,
                    color = NeonInk.TextHigh,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaginViolet.copy(alpha = 0.18f))
                        .border(1.dp, MaginViolet.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

/** Image brought by `[ACTION:IMAGE:<q>]`, with a scanning placeholder and the glowing "MAGIN EXCLUSIVE" badge. */
@Composable
fun MaginExclusiveImage(query: String, url: String?, loading: Boolean, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier.absEditable("magin.image", "MAGIN images")
            .width(250.dp)
            .heightIn(min = 150.dp, max = 320.dp)
            .clip(shape)
            .background(NeonInk.Panel)
            .border(1.dp, Brush.linearGradient(listOf(MaginPink, MaginViolet, MaginCyan)), shape)
            .clickable(enabled = url != null) { url?.let(onOpen) }
    ) {
        when {
            loading -> ScanningPlaceholder("Summoning \"$query\"…")
            url == null -> Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                Text("No SFW pic worthy of MAGIN-X for \"$query\" 💀", color = NeonInk.TextLow, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
            }
            else -> SubcomposeAsyncImage(
                model = ImageRequest.Builder(context).data(url).crossfade(true).build(),
                contentDescription = query,
                contentScale = ContentScale.FillWidth,
                loading = { ScanningPlaceholder("Rendering…") },
                error = {
                    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                        Text("Image dodged me. Rude.", color = NeonInk.TextLow, fontSize = 12.sp)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        MaginExclusiveBadge(modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
    }
}

@Composable
private fun ScanningPlaceholder(label: String) {
    val tr = rememberInfiniteTransition(label = "scan")
    val p by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "scan_p")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(170.dp)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF1A0A22), Color(0xFF0B1E2A))))
                val y = size.height * p
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, MaginCyan.copy(alpha = 0.45f), Color.Transparent), startY = y - 30f, endY = y + 30f),
                    topLeft = Offset(0f, y - 30f),
                    size = Size(size.width, 60f)
                )
            }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MaginCyan, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(8.dp))
            Text(label, color = MaginCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}

// ============================================================================ "Loading AI Core… N%"

/** Cyberpunk progress bar while the Transformers.js offline core downloads / warms up. */
@Composable
fun MaginCoreLoadingBar(modifier: Modifier = Modifier) {
    val state by TransformersJsCore.state.collectAsState()
    val nanoProgress by GeminiNanoCore.downloadProgress.collectAsState()
    AnimatedVisibility(
        visible = state.busyLoading || nanoProgress != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier.absEditable("magin.loading", "MAGIN loading bar")
    ) {
        val nano = nanoProgress
        val progress = nano ?: state.progress
        val label = when {
            nano != null -> "Downloading Gemini Nano… ${(nano * 100).toInt()}%"
            state.phase == TransformersJsCore.Phase.BOOTING -> "Booting AI Core…"
            state.phase == TransformersJsCore.Phase.LOADING -> "Loading AI Core… ${(state.progress * 100).toInt()}%"
            else -> "Loading AI Core… ${(state.progress * 100).toInt()}%"
        }
        CyberProgressBar(progress = progress, label = label, sub = if (nano != null) "AICore · on-device" else state.model.label)
    }
}

@Composable
fun CyberProgressBar(progress: Float, label: String, sub: String?, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(400), label = "cyber_progress")
    val tr = rememberInfiniteTransition(label = "cyber_bar")
    val sweep by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "cyber_sweep")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xE60B0614))
            .border(1.dp, MaginCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label.uppercase(), color = MaginCyan, fontSize = 11.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            if (sub != null) Text(sub, color = NeonInk.TextLow, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            drawRect(Color(0xFF1C1030))
            val segs = 32
            val gap = 2.dp.toPx()
            val segW = (size.width - gap * (segs - 1)) / segs
            val filled = (animated * segs).toInt()
            for (i in 0 until segs) {
                val x = i * (segW + gap)
                val on = i < filled
                val c = if (on) androidx.compose.ui.graphics.lerp(MaginPink, MaginCyan, i / segs.toFloat()) else Color(0xFF2A1840)
                drawRect(c, topLeft = Offset(x, 0f), size = Size(segW, size.height))
            }
            val sx = size.width * animated * sweep
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), startX = sx - 30f, endX = sx + 30f),
                topLeft = Offset(sx - 30f, 0f),
                size = Size(60f, size.height)
            )
        }
    }
}

/**
 * Auto-starts the first offline-core download — only on Wi-Fi, and only once the chat has been
 * idle for a while, so the 250 MB model never steals bandwidth from a live answer or the memes.
 */
@Composable
fun MaginAutoPreload() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        runCatching { GeminiNanoCore.refreshStatus() }
        if (com.example.ai.magin.OfflineLlmCore.isReady(context) || TransformersJsCore.isModelCached(context)) return@LaunchedEffect
        // Wait for ~45 s of AI silence before touching the network.
        var quietSince = System.currentTimeMillis()
        while (true) {
            kotlinx.coroutines.delay(3_000L)
            if (MaginX.inFlight.value > 0) quietSince = System.currentTimeMillis()
            if (System.currentTimeMillis() - quietSince >= 45_000L) break
        }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val unmetered = cm?.let { !it.isActiveNetworkMetered } ?: false
        if (!unmetered || !MaginConnectivity.isOnline) return@LaunchedEffect
        // Best brain this phone can run (Qwen2.5 via MediaPipe); Transformers.js only for phones
        // without enough RAM for it.
        val best = runCatching { com.example.ai.magin.OfflineLlmCore.bestModelForDevice(context) }.getOrNull()
        if (best != null) {
            if (!com.example.ai.magin.OfflineLlmCore.isReady(context)) {
                runCatching { com.example.ai.magin.OfflineLlmCore.download(context, best, requireUnmetered = true) }
            }
        } else if (!TransformersJsCore.isModelCached(context)) {
            runCatching { TransformersJsCore.preload(context) }
        }
    }
}

// ============================================================================ 🧠 Memory Core sheet

@Composable
fun MaginMemoryCoreSheet(onDismiss: () -> Unit) {
    val facts by MaginMemoryCore.facts.collectAsState()
    var editingId by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var newFact by remember { mutableStateOf("") }
    var confirmWipe by remember { mutableStateOf(false) }

    EdgeToEdgeDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0B0614), NeonInk.Bg)))
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🧠", fontSize = 26.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("MEMORY CORE", color = MaginCyan, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    Text("${facts.size} facts MAGIN-X remembers about you", color = NeonInk.TextLow, fontSize = 12.sp)
                }
                SheetButton("Close", NeonInk.TextHigh, onClick = onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MaginTextField(value = newFact, onValueChange = { newFact = it }, placeholder = "Teach MAGIN-X something…", modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SheetButton("+ Add", MaginCyan) {
                    if (newFact.isNotBlank()) {
                        MaginMemoryCore.add(newFact.trim())
                        newFact = ""
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (facts.isEmpty()) {
                    item {
                        Text(
                            "Memory core is empty. Chat with MAGIN-X — it auto-learns your name, vibe, likes and plans.",
                            color = NeonInk.TextLow,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                }
                items(facts, key = { it.id }) { fact ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x1422E5FF))
                            .border(1.dp, MaginCyan.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        if (editingId == fact.id) {
                            MaginTextField(value = draft, onValueChange = { draft = it }, placeholder = "Fact", modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SheetButton("Save", MaginCyan) {
                                    if (draft.isNotBlank()) MaginMemoryCore.update(fact.id, draft.trim())
                                    editingId = null
                                }
                                SheetButton("Cancel", NeonInk.TextLow) { editingId = null }
                            }
                        } else {
                            Text(fact.text, color = NeonInk.TextHigh, fontSize = 14.sp)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                fact.key?.let { Text("#$it", color = MaginViolet, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                                Spacer(Modifier.weight(1f))
                                SheetButton("Edit", MaginCyan) {
                                    editingId = fact.id
                                    draft = fact.text
                                }
                                SheetButton("Delete", Color(0xFFFF4D6D)) { MaginMemoryCore.delete(fact.id) }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (confirmWipe) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Wipe everything? MAGIN-X forgets you.", color = Color(0xFFFF8FA3), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    SheetButton("Wipe", Color(0xFFFF4D6D)) { MaginMemoryCore.wipe(); confirmWipe = false }
                    SheetButton("Keep", NeonInk.TextHigh) { confirmWipe = false }
                }
            } else {
                SheetButton("🗑 Wipe all memory", Color(0xFFFF4D6D), modifier = Modifier.fillMaxWidth()) { confirmWipe = true }
            }
        }
    }
}

// ============================================================================ ⚙ AI Core settings

@Composable
fun MaginCoreSettingsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val online by MaginConnectivity.online.collectAsState()
    val tjs by TransformersJsCore.state.collectAsState()
    val nano by GeminiNanoCore.status.collectAsState()
    var selected by remember { mutableStateOf(TransformersJsCore.selectedModel(context)) }
    var cacheBytes by remember { mutableLongStateOf(TransformersJsCore.cacheSizeBytes(context)) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh, tjs.phase) {
        cacheBytes = TransformersJsCore.cacheSizeBytes(context)
        runCatching { GeminiNanoCore.refreshStatus(force = refresh > 0) }
    }

    EdgeToEdgeDialog(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0B0614), NeonInk.Bg)))
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("MAGIN-X CORES", color = MaginCyan, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    Text(if (online) "⚡ Online — NVIDIA · Kilo · LLM7 · Pollinations" else "📴 Offline — on-device cores", color = NeonInk.TextLow, fontSize = 12.sp)
                }
                SheetButton("Close", NeonInk.TextHigh, onClick = onDismiss)
            }

            CoreCard(title = "Gemini Nano (AICore)", subtitle = when (nano) {
                GeminiNanoCore.Status.AVAILABLE -> "Ready on this device ✅"
                GeminiNanoCore.Status.DOWNLOADABLE -> "Supported — tap to download"
                GeminiNanoCore.Status.DOWNLOADING -> "Downloading…"
                GeminiNanoCore.Status.UNAVAILABLE -> "Not supported on this phone"
            }) {
                if (nano == GeminiNanoCore.Status.DOWNLOADABLE) {
                    SheetButton("Download", MaginCyan) { scope.launch { GeminiNanoCore.download(); refresh++ } }
                }
            }

            OfflineBrainCard()
            NvidiaBudgetCard()

            Text("OFFLINE MODEL (TRANSFORMERS.JS)", color = NeonInk.TextLow, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            TransformersJsCore.OfflineModel.entries.forEach { model ->
                val isSel = model == selected
                val cached = remember(refresh, tjs.phase, model) { TransformersJsCore.isModelCached(context, model) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSel) MaginCyan.copy(alpha = 0.12f) else Color(0x10FFFFFF))
                        .border(1.dp, if (isSel) MaginCyan else Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                        .clickable {
                            selected = model
                            TransformersJsCore.setSelectedModel(context, model)
                        }
                        .padding(12.dp)
                ) {
                    Text(if (isSel) "◉" else "○", color = if (isSel) MaginCyan else NeonInk.TextLow, fontSize = 16.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(model.label, color = NeonInk.TextHigh, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("~${model.approxMb} MB · ${model.repo}", color = NeonInk.TextLow, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (cached) Text("CACHED", color = Color(0xFF7DFF3A), fontSize = 10.sp, fontWeight = FontWeight.Black)
                }
            }

            MaginCoreLoadingBar()
            if (tjs.phase == TransformersJsCore.Phase.ERROR && tjs.detail.isNotBlank()) {
                Text("Core error: ${tjs.detail}", color = Color(0xFFFF8FA3), fontSize = 12.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetButton(
                    if (TransformersJsCore.isModelCached(context, selected)) "Re-warm core" else "⬇ Download offline core",
                    MaginCyan,
                    modifier = Modifier.weight(1f)
                ) {
                    if (online && !tjs.busyLoading) scope.launch { TransformersJsCore.preload(context); refresh++ }
                }
                SheetButton("Clear cache (${cacheBytes / (1024 * 1024)} MB)", Color(0xFFFF4D6D), modifier = Modifier.weight(1f)) {
                    TransformersJsCore.clearCache(context)
                    refresh++
                }
            }
            Text(
                "The offline core downloads once (Wi-Fi), then MAGIN-X keeps talking with zero signal. Order offline: Gemini Nano → Qwen2.5 (MediaPipe) → Transformers.js → local engine.",
                color = NeonInk.TextLow,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun CoreCard(title: String, subtitle: String, action: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x10FFFFFF))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = NeonInk.TextHigh, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = NeonInk.TextLow, fontSize = 12.sp)
        }
        action()
    }
}

@Composable
fun SheetButton(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MaginTextField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = NeonInk.TextLow) },
        maxLines = 3,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color(0x1AFFFFFF),
            unfocusedContainerColor = Color(0x12FFFFFF),
            focusedIndicatorColor = MaginCyan,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = MaginCyan,
            focusedTextColor = NeonInk.TextHigh,
            unfocusedTextColor = NeonInk.TextHigh
        ),
        modifier = modifier.clip(RoundedCornerShape(12.dp))
    )
}

