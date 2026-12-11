package com.absolute.maginx.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.ai.Research
import com.absolute.maginx.ai.YouTube
import kotlinx.coroutines.launch

private val Green = Color(0xFF22C55E)
private val Amber = Color(0xFFF59E0B)
private val CardBg = Color(0xFF111827)
private val CardLine = Color(0xFF1F2A44)

/** Opens a link in the in-app browser (or the phone's browser if there is none). */
@Composable
private fun rememberOpen(): (String) -> Unit {
    val open = LocalOpenLink.current
    val uri = LocalUriHandler.current
    return remember<(String) -> Unit>(open, uri) {
        { url: String ->
            if (open != null && !Links.external(url)) open(url) else { runCatching { uri.openUri(url) } }
            Unit
        }
    }
}

private fun depthLabel(d: String) = when (d) {
    "light" -> "⚡ Quick look"
    "deep" -> "🧠 Deep dive"
    else -> "🔬 Research"
}

@Composable
private fun Chip(text: String, color: Color = Mx.Sub, bg: Color = Mx.Pill) {
    Text(text, color = color, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 9.dp, vertical = 3.dp))
}

/**
 * The research card at the top of a reply: the plan (Go / Edit / Just answer), then live progress, then a one-line
 * summary that opens the steps again.
 */
@Composable
fun ResearchCard(vm: MxViewModel, m: com.absolute.maginx.data.ChatMsg, st: Research.State, live: Boolean, isLast: Boolean) {
    when (st.stage) {
        "planning", "plan" -> PlanCard(vm, m.id, st, live && st.stage == "plan")
        "running", "writing" -> ProgressCard(st, open = true)
        "done" -> ProgressCard(st, open = false)
        "quick" -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
            Text("⚡ Quick answer · research skipped", color = Mx.Faint, fontSize = 12.sp)
            if (isLast && !vm.streaming) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "🔬 Research this", color = Color(0xFF9EC3FF), fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF16263F)).clickable { vm.researchRetry() }.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun PlanCard(vm: MxViewModel, msgId: String, st: Research.State, active: Boolean) {
    val p = st.plan
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF13203A), CardBg)))
            .border(1.dp, CardLine, shape).padding(14.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(depthLabel(p.depth), color = Color(0xFF9EC3FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            if (st.stage == "planning") {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Mx.Sub)
                Spacer(Modifier.width(6.dp))
                Text("planning…", color = Mx.Sub, fontSize = 12.sp)
            } else Text("~${p.seconds}s max", color = Mx.Faint, fontSize = 12.sp)
        }
        Text(p.title, color = Mx.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        PlanLine("📺", "YouTube", "${p.shorts} Shorts" + (if (p.full) " (+ a full video if needed)" else "") + " · " + p.yt.joinToString(" · ") { "“$it”" })
        if (p.web.isNotEmpty()) PlanLine("🌐", "Web", (if (p.pages > 0) "read ${p.pages} pages · " else "") + p.web.joinToString(" · ") { "“$it”" })
        if (p.useReddit) PlanLine("👥", "Real people", "Reddit threads + top comments · " + p.reddit.joinToString(" · ") { "“$it”" })
        PlanLine("⚖️", "Cross-check", "what videos claim vs what people say worked")
        Row(verticalAlignment = Alignment.Top) {
            Text(if (p.layout == "deck") "🃏" else "📋", fontSize = 15.sp, modifier = Modifier.width(26.dp))
            Column {
                Text(if (p.layout == "deck") "Swipe deck" else "Briefing", color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(p.sections.joinToString("  →  "), color = Mx.Sub, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
        if (active) {
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Go", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable { vm.researchAnswer(msgId, "go") }
                        .padding(horizontal = 22.dp, vertical = 9.dp)
                )
                Text(
                    "Edit", color = Mx.Text, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Pill).clickable { vm.researchEditOpen(msgId) }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                )
                Text(
                    "Just answer quickly", color = Mx.Sub, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { vm.researchAnswer(msgId, "quick") }.padding(horizontal = 10.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@Composable
private fun PlanLine(icon: String, title: String, detail: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(icon, fontSize = 15.sp, modifier = Modifier.width(26.dp))
        Column {
            Text(title, color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(detail, color = Mx.Sub, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ProgressCard(st: Research.State, open: Boolean) {
    var expanded by remember(open) { mutableStateOf(open) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(CardBg).border(1.dp, CardLine, shape)
            .clickable { expanded = !expanded }.padding(horizontal = 12.dp, vertical = 10.dp).animateContentSize()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (st.stage != "done") {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Color(0xFF9EC3FF))
                Spacer(Modifier.width(8.dp))
            }
            val summary = if (st.stage == "done") {
                listOfNotNull(
                    "🔬 Researched" + (if (st.ms > 0) " in ${(st.ms / 1000).coerceAtLeast(1)}s" else ""),
                    st.videos.size.takeIf { it > 0 }?.let { "$it video" + if (it > 1) "s" else "" },
                    st.posts.size.takeIf { it > 0 }?.let { "$it thread" + if (it > 1) "s" else "" },
                    st.pages.size.takeIf { it > 0 }?.let { "$it page" + if (it > 1) "s" else "" }
                ).joinToString(" · ")
            } else "Researching · ${st.plan.title}"
            Text(summary, color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (expanded) "▴" else "▾", color = Mx.Sub, fontSize = 13.sp)
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            st.steps.forEach { s ->
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                        when (s.state) {
                            "run" -> CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = Color(0xFF9EC3FF))
                            "ok" -> Text("✓", color = Green, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            "fail" -> Text("!", color = Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            "skip" -> Text("–", color = Mx.Faint, fontSize = 13.sp)
                            else -> Text("·", color = Mx.Faint, fontSize = 13.sp)
                        }
                    }
                    Text("${s.icon} ${s.label}", color = if (s.state == "wait") Mx.Faint else Mx.Text, fontSize = 13.sp)
                    if (s.detail.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(s.detail, color = if (s.state == "fail") Amber else Mx.Sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

// --------------------------------------------------------------------------- results under the answer

/** Videos (Shorts first, key moment), what real people said, and the pages: tap any to open it in the app. */
@Composable
fun ResearchResults(st: Research.State) {
    val open = rememberOpen()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (st.videos.isNotEmpty()) {
            Text("Videos", color = Mx.Sub, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                st.videos.forEachIndexed { i, v -> VideoTile(i + 1, v, open) }
            }
        }
        if (st.posts.isNotEmpty()) {
            Text("What real people say", color = Mx.Sub, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                st.posts.forEachIndexed { i, p -> PostTile(i + 1, p, open) }
            }
        }
        if (st.pages.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                st.pages.forEachIndexed { i, p ->
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Mx.Surface2).clickable { open(p.url) }.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("W${i + 1}", color = Mx.Faint, fontSize = 11.sp)
                        Spacer(Modifier.width(6.dp))
                        Text("🌐 " + p.host.ifBlank { "page" }, color = Mx.Text, fontSize = 13.sp, maxLines = 1)
                        Spacer(Modifier.width(6.dp))
                        Text(p.title, color = Mx.Sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoTile(n: Int, v: Research.VideoCard, open: (String) -> Unit) {
    val w = if (v.short) 132.dp else 220.dp
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.width(w).clip(shape).background(Mx.Surface).clickable { open(v.video.url()) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (v.short) 9f / 14f else 16f / 9f).background(Color(0xFF0B0B0B))) {
            AsyncImage(
                model = "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg", contentDescription = v.title,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
            Text(
                "V$n", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xAA000000)).padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Text(
                if (v.short) "Short" else if (v.seconds > 0) YouTube.clock(v.seconds) else "Video", color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Box(Modifier.align(Alignment.Center).size(36.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Text("▶", color = Color.White, fontSize = 15.sp)
            }
        }
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(v.title, color = Mx.Text, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(v.channel, v.views).filter { it.isNotBlank() }.joinToString(" · "), color = Mx.Faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (v.keySec >= 0 && v.keyText.isNotBlank()) {
                Text(
                    "▶ ${YouTube.clock(v.keySec)}  “${v.keyText.take(70)}”", color = Color(0xFF9EC3FF), fontSize = 11.sp, lineHeight = 15.sp, maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF16263F)).clickable { open(v.video.url(v.keySec)) }.padding(6.dp)
                )
            } else if (!v.heard) Text("🔇 no speech found · title only", color = Mx.Faint, fontSize = 11.sp)
        }
    }
}

@Composable
private fun PostTile(n: Int, p: Research.PostCard, open: (String) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.width(250.dp).heightIn(min = 120.dp).clip(shape).background(Mx.Surface).border(1.dp, Mx.Line, shape).clickable { open(p.url) }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("R$n", color = Mx.Faint, fontSize = 11.sp)
            Spacer(Modifier.width(6.dp))
            Text("r/${p.sub}", color = Color(0xFFFF8A4C), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            if (p.score > 0) Text("▲ ${p.score}", color = Mx.Sub, fontSize = 11.sp)
            if (p.comments > 0) Text("  💬 ${p.comments}", color = Mx.Sub, fontSize = 11.sp)
        }
        Text(p.title, color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (p.quote.isNotBlank()) {
            Row {
                Box(Modifier.width(2.dp).height(42.dp).background(Color(0xFFFF8A4C)))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("“${p.quote}”", color = Mx.Sub, fontSize = 12.sp, lineHeight = 17.sp, fontStyle = FontStyle.Italic, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    if (p.quoteScore > 0) Text("top comment · ▲ ${p.quoteScore}", color = Mx.Faint, fontSize = 10.sp)
                }
            }
        }
    }
}

// --------------------------------------------------------------------------- swipe deck

/** A deck answer: the verdict, then one slide per "## " section, swiped sideways, with dots. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ResearchDeck(text: String, previous: Map<String, String> = emptyMap()) {
    val (intro, slides) = remember(text) { Research.slides(text) }
    if (slides.size < 2) {
        Markdown(text, previous = previous)
        return
    }
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (intro.isNotBlank()) Markdown(intro, previous = previous)
        HorizontalPager(state = pager, pageSpacing = 10.dp, modifier = Modifier.fillMaxWidth()) { i ->
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier.fillMaxWidth().heightIn(min = 220.dp).clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF14213A), Mx.Surface)))
                    .border(1.dp, CardLine, shape).padding(16.dp)
            ) {
                Text("${i + 1} / ${slides.size}", color = Mx.Faint, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Markdown(slides[i], previous = previous)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹", color = if (pager.currentPage > 0) Mx.Text else Mx.Faint, fontSize = 20.sp,
                modifier = Modifier.clip(CircleShape).clickable(enabled = pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }.padding(horizontal = 12.dp)
            )
            repeat(slides.size) { i ->
                Box(
                    Modifier.padding(horizontal = 3.dp).size(if (i == pager.currentPage) 8.dp else 6.dp).clip(CircleShape)
                        .background(if (i == pager.currentPage) Color(0xFF9EC3FF) else Mx.Line)
                        .clickable { scope.launch { pager.animateScrollToPage(i) } }
                )
            }
            Text(
                "›", color = if (pager.currentPage < slides.size - 1) Mx.Text else Mx.Faint, fontSize = 20.sp,
                modifier = Modifier.clip(CircleShape).clickable(enabled = pager.currentPage < slides.size - 1) { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }.padding(horizontal = 12.dp)
            )
        }
    }
}

// --------------------------------------------------------------------------- Edit the plan

@Composable
fun ResearchEditDialog(vm: MxViewModel) {
    val (msgId, plan) = vm.researchEdit ?: return
    var yt by remember(msgId) { mutableStateOf(plan.yt.joinToString("\n")) }
    var web by remember(msgId) { mutableStateOf(plan.web.joinToString("\n")) }
    var rd by remember(msgId) { mutableStateOf(plan.reddit.joinToString("\n")) }
    var useReddit by remember(msgId) { mutableStateOf(plan.useReddit) }
    var deck by remember(msgId) { mutableStateOf(plan.layout == "deck") }
    var shorts by remember(msgId) { mutableStateOf(plan.shorts) }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Mx.Text, unfocusedTextColor = Mx.Text, focusedBorderColor = Mx.Blue, unfocusedBorderColor = Mx.Line,
        focusedLabelColor = Mx.Sub, unfocusedLabelColor = Mx.Sub, cursorColor = Mx.Blue
    )
    fun lines(s: String, len: Int) = s.split('\n').map { it.trim().take(len) }.filter { it.length >= 3 }.distinct().take(3)
    AlertDialog(
        onDismissRequest = { vm.researchEdit = null },
        containerColor = Mx.Surface,
        title = { Text("Edit the research", color = Mx.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(yt, { yt = it }, label = { Text("YouTube searches (one per line)") }, colors = colors, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Videos to watch", color = Mx.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("−", color = Mx.Text, fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable { if (shorts > 1) shorts-- }.padding(horizontal = 12.dp))
                    Text("$shorts", color = Mx.Text, fontSize = 15.sp)
                    Text("+", color = Mx.Text, fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable { if (shorts < 8) shorts++ }.padding(horizontal = 12.dp))
                }
                OutlinedTextField(web, { web = it }, label = { Text("Web searches") }, colors = colors, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Check Reddit (real people)", color = Mx.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(useReddit, { useReddit = it }, colors = SwitchDefaults.colors(checkedTrackColor = Mx.Blue))
                }
                if (useReddit) OutlinedTextField(rd, { rd = it }, label = { Text("Reddit search") }, colors = colors, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (deck) "Layout: swipe deck" else "Layout: briefing", color = Mx.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(deck, { deck = it }, colors = SwitchDefaults.colors(checkedTrackColor = Mx.Blue))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val layout = if (deck) "deck" else "briefing"
                val edited = plan.copy(
                    yt = lines(yt, 70).ifEmpty { plan.yt }, web = lines(web, 100), reddit = lines(rd, 70).ifEmpty { plan.reddit },
                    useReddit = useReddit, shorts = shorts, layout = layout,
                    sections = if (layout != plan.layout) Research.defaultSections(layout) else plan.sections
                )
                vm.researchAnswer(msgId, "go", edited)
            }) { Text("Go", color = Green, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = { vm.researchEdit = null }) { Text("Back", color = Mx.Sub) } }
    )
}
