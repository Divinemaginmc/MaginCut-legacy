package com.example.ui.abs

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.chat.ChatKind
import com.example.chat.ChatEngine
import com.example.chat.Conversation
import com.example.chat.abs.AbsCategory
import com.example.chat.abs.Absolution
import com.example.chat.abs.AbsolutionHub
import com.example.chat.abs.Chamber
import com.example.chat.abs.ChamberKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** ☁️ Same light airy neon palette as the Messages tab. */
internal object AbsSky {
    val Ink = Color(0xFF16213E)
    val Glass = Color(0xC7FFFFFF)
    val GlassStrong = Color(0xEDFFFFFF)
    val GlassBorder = Color(0x335B7BD6)
    val Pink = Color(0xFFF2338F)
    val Cyan = Color(0xFF0098C9)
    val Violet = Color(0xFF7C4DFF)
    val TextMid = Color(0xFF3E4C6B)
    val TextLow = Color(0xFF7A88A6)
    val Green = Color(0xFF12A65A)
    val Danger = Color(0xFFE5304F)
    val Gold = Color(0xFFFFB300)
    val Sheet = Color(0xFFF8FBFF)
}

/** Pointy-top hexagon crest (the Absolution icon shape). */
internal val HexShape: Shape = GenericShape { size, _ ->
    val cx = size.width / 2f; val cy = size.height / 2f; val r = minOf(size.width, size.height) / 2f
    for (i in 0 until 6) {
        val a = PI / 180.0 * (60.0 * i - 90.0)
        val x = cx + r * cos(a).toFloat(); val y = cy + r * sin(a).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Banner with a scalloped bottom edge (like a torn parchment / cloud hem). */
internal val ScallopShape: Shape = GenericShape { size, _ ->
    val bump = 9f * (size.width / 360f).coerceIn(0.8f, 2.5f)
    val n = 12
    moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height - bump)
    val w = size.width / n
    for (i in n - 1 downTo 0) {
        val x0 = (i + 1) * w; val x1 = i * w
        quadraticBezierTo((x0 + x1) / 2f, size.height + bump * 0.6f, x1, size.height - bump)
    }
    close()
}

internal fun bannerBrush(key: String): Brush = Brush.linearGradient(
    when (key) {
        "sunset" -> listOf(Color(0xFFFF5F6D), Color(0xFFFF9A5A), Color(0xFFFFC371))
        "sculk" -> listOf(Color(0xFF052E2B), Color(0xFF00A99D), Color(0xFF0B1F33))
        "void" -> listOf(Color(0xFF0F0C29), Color(0xFF302B63), Color(0xFF24243E))
        "sakura" -> listOf(Color(0xFFFFC3E1), Color(0xFFFF7AB8), Color(0xFFB388FF))
        "ocean" -> listOf(Color(0xFF2193B0), Color(0xFF6DD5ED), Color(0xFF3D5AFE))
        "nether" -> listOf(Color(0xFF3A0000), Color(0xFFB31217), Color(0xFFFF6A00))
        "gold" -> listOf(Color(0xFFF7971E), Color(0xFFFFD200), Color(0xFFFF8A00))
        else -> listOf(Color(0xFF7C4DFF), Color(0xFF00C6FF), Color(0xFFF2338F))
    }
)

private enum class Page { HOME, EVENTS, RULES, MEMBERS }

/**
 * 🏰 The Absolutions tab: a Discord-style server rail on the left and the selected
 * Absolution (banner, Feed / Events / Rules / Members, categories of chambers) on the right.
 */
@Composable
fun AbsolutionsPane(
    conversations: List<Conversation>,
    onOpenConversation: (String) -> Unit,
    onStartDm: (String) -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AbsolutionHub.start(context) }
    val servers by AbsolutionHub.servers.collectAsState()
    val pendingJoins by AbsolutionHub.pendingJoins.collectAsState()
    var selected by rememberSaveable { mutableStateOf(AbsolutionHub.lastServer(context)) }
    val server = servers.firstOrNull { it.id == selected } ?: servers.first()
    var page by rememberSaveable(server.id) { mutableStateOf(Page.HOME) }
    var showCreate by remember { mutableStateOf(false) }
    var showDiscover by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<Absolution?>(null) }
    val unreadByRoom = remember(conversations) {
        conversations.filter { it.kind == ChatKind.ROOM }.associate { it.targetId to it.unread }
    }

    LaunchedEffect(servers.map { it.id }) {
        if (servers.none { it.id == selected }) selected = AbsolutionHub.HQ_ID
    }

    Row(modifier = modifier.fillMaxSize().testTag("absolutions_pane")) {
        ServerRail(
            servers = servers,
            pending = pendingJoins,
            selected = server.id,
            unreadByRoom = unreadByRoom,
            onSelect = { selected = it.id; page = Page.HOME; AbsolutionHub.setLastServer(context, it.id) },
            onLongPress = { actionsFor = it },
            onCreate = { showCreate = true },
            onDiscover = { showDiscover = true }
        )
        AnimatedContent(
            targetState = server.id to page,
            transitionSpec = {
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 6 } + fadeIn(tween(160))) togetherWith fadeOut(tween(110))
            },
            label = "abs_panel",
            modifier = Modifier.weight(1f).fillMaxHeight()
        ) { (_, pg) ->
            when (pg) {
                Page.HOME -> ServerHome(
                    server = server,
                    unreadByRoom = unreadByRoom,
                    onOpenChamber = { ch -> onOpenConversation(AbsolutionHub.openChamber(server, ch)) },
                    onOpenFeed = { onOpenConversation(AbsolutionHub.openFeed(server)) },
                    onPage = { page = it },
                    onMenu = { actionsFor = server },
                    onShowToast = onShowToast
                )
                Page.EVENTS -> EventsPage(server, onBack = { page = Page.HOME })
                Page.RULES -> RulesPage(server, onBack = { page = Page.HOME })
                Page.MEMBERS -> MembersPage(server, onBack = { page = Page.HOME }, onStartDm = onStartDm)
            }
        }
    }

    if (showCreate) CreateJoinSheet(
        onDismiss = { showCreate = false },
        onCreated = { s -> showCreate = false; selected = s.id; page = Page.HOME; AbsolutionHub.setLastServer(context, s.id); onShowToast("${s.icon} ${s.name} is live! Invite code ${s.id}") },
        onJoin = { code -> if (AbsolutionHub.join(code)) { showCreate = false; onShowToast("Looking for that Absolution…") } }
    )
    if (showDiscover) DiscoverSheet(
        joinedIds = servers.map { it.id }.toSet(),
        onDismiss = { showDiscover = false },
        onJoin = { code -> AbsolutionHub.join(code); showDiscover = false },
        onOpen = { sid -> selected = sid; page = Page.HOME; showDiscover = false }
    )
    actionsFor?.let { s ->
        ServerActionsSheet(
            server = s,
            onDismiss = { actionsFor = null },
            onDeleted = { if (selected == s.id) selected = AbsolutionHub.HQ_ID },
            onShowToast = onShowToast
        )
    }
}

// ============================================================================ rail

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerRail(
    servers: List<Absolution>,
    pending: Set<String>,
    selected: String,
    unreadByRoom: Map<String, Int>,
    onSelect: (Absolution) -> Unit,
    onLongPress: (Absolution) -> Unit,
    onCreate: () -> Unit,
    onDiscover: () -> Unit
) {
    LazyColumn(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 120.dp),
        modifier = Modifier
            .width(74.dp)
            .fillMaxHeight()
            .background(Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x33FFFFFF))))
            .testTag("abs_rail")
    ) {
        items(servers, key = { "srv_${it.id}" }) { s ->
            val unread = if (s.builtIn) 0 else s.allChambers.sumOf { unreadByRoom[it.room] ?: 0 } + (unreadByRoom[s.feedRoom] ?: 0)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RailIcon(
                    server = s,
                    selected = s.id == selected,
                    unread = unread,
                    modifier = Modifier.combinedClickable(onClick = { onSelect(s) }, onLongClick = { onLongPress(s) })
                )
                if (s.builtIn) {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.width(30.dp).height(2.dp).clip(CircleShape).background(AbsSky.GlassBorder))
                }
            }
        }
        items(pending.toList(), key = { "pend_$it" }) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(52.dp).clip(HexShape).background(AbsSky.Glass)) {
                CircularProgressIndicator(strokeWidth = 2.dp, color = AbsSky.Violet, modifier = Modifier.size(22.dp))
            }
        }
        item(key = "add") {
            RailButton("Create or join an Absolution", Icons.Rounded.Add, AbsSky.Green, onCreate, Modifier.testTag("abs_create_btn"))
        }
        item(key = "discover") {
            RailButton("Discover public Absolutions", Icons.Rounded.Explore, AbsSky.Cyan, onDiscover, Modifier.testTag("abs_discover_btn"))
        }
    }
}

@Composable
internal fun AbsIcon(server: Absolution, size: Dp, modifier: Modifier = Modifier) = AbsIconRaw(server.icon, server.iconUrl, server.color, size, modifier)

@Composable
internal fun AbsIconRaw(icon: String, iconUrl: String, color: Long, size: Dp, modifier: Modifier = Modifier) {
    val c = Color(color)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(HexShape)
            .background(Brush.linearGradient(listOf(c.copy(alpha = 0.95f), c.copy(alpha = 0.55f), Color.White.copy(alpha = 0.7f))))
    ) {
        if (iconUrl.isNotBlank()) {
            AsyncImage(model = iconUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(icon, fontSize = (size.value * 0.46f).sp)
        }
    }
}

@Composable
private fun RailIcon(server: Absolution, selected: Boolean, unread: Int, modifier: Modifier = Modifier) {
    val pill by animateDpAsState(if (selected) 36.dp else if (unread > 0) 10.dp else 0.dp, spring(dampingRatio = 0.6f), label = "pill")
    val scale by animateFloatAsState(if (selected) 1f else 0.92f, spring(dampingRatio = 0.55f), label = "scale")
    Box(contentAlignment = Alignment.Center, modifier = Modifier.width(74.dp).testTag("abs_rail_${server.id}")) {
        // Discord-style selection pill on the left edge
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .width(5.dp)
                .height(pill)
                .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                .background(Brush.verticalGradient(listOf(AbsSky.Pink, AbsSky.Violet)))
        )
        Box(contentAlignment = Alignment.Center, modifier = modifier.size((56 * scale).dp)) {
            Box(
                Modifier
                    .size((56 * scale).dp)
                    .clip(HexShape)
                    .background(if (selected) Brush.linearGradient(listOf(AbsSky.Pink, AbsSky.Violet, AbsSky.Cyan)) else Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x55FFFFFF))))
            )
            AbsIcon(server, (50 * scale).dp)
            if (unread > 0) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(AbsSky.Danger)
                        .border(2.dp, Color.White, CircleShape)
                ) { Text(if (unread > 9) "9+" else "$unread", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black) }
            }
        }
    }
}

@Composable
private fun RailButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(50.dp)
            .clip(HexShape)
            .background(AbsSky.GlassStrong)
            .clickable(onClick = onClick)
    ) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(26.dp)) }
}

// ============================================================================ server home

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerHome(
    server: Absolution,
    unreadByRoom: Map<String, Int>,
    onOpenChamber: (Chamber) -> Unit,
    onOpenFeed: () -> Unit,
    onPage: (Page) -> Unit,
    onMenu: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val me = remember { ChatEngine.get(context).me }
    val canManage = server.canManage(me)
    var collapsed by remember(server.id) { mutableStateOf(AbsolutionHub.collapsed(context, server.id)) }
    var editChamber by remember { mutableStateOf<Pair<AbsCategory, Chamber?>?>(null) }
    var editCategory by remember { mutableStateOf<AbsCategory?>(null) }
    var newCategory by remember { mutableStateOf(false) }
    val members by AbsolutionHub.members.collectAsState()
    val memberCount = members[server.id]?.size ?: 0
    val upcoming = server.events.count { it.at > System.currentTimeMillis() - 3 * 3600_000L }
    val rulesNew = server.rules.isNotEmpty() && !AbsolutionHub.rulesAccepted(context, server)

    LazyColumn(
        contentPadding = PaddingValues(bottom = 130.dp),
        modifier = Modifier.fillMaxSize().testTag("abs_home_${server.id}")
    ) {
        item(key = "banner") { Banner(server, onMenu) }
        item(key = "nav") {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                NavRow(Icons.Rounded.Newspaper, "Feed", trailing = if ((unreadByRoom[server.feedRoom] ?: 0) > 0) "•" else null, onClick = onOpenFeed)
                NavRow(Icons.Rounded.CalendarMonth, "Events", trailing = if (upcoming > 0) "$upcoming" else null) { onPage(Page.EVENTS) }
                NavRow(Icons.Rounded.MenuBook, "Rules", trailing = if (rulesNew) "NEW" else null) { onPage(Page.RULES) }
                if (!server.builtIn) {
                    NavRow(Icons.Rounded.Groups, "Members", trailing = if (memberCount > 0) "$memberCount" else null) { onPage(Page.MEMBERS) }
                    NavRow(Icons.Rounded.PersonAdd, "Invite friends", trailing = server.id, accent = true) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, AbsolutionHub.inviteText(server))
                        runCatching { context.startActivity(Intent.createChooser(send, "Invite to ${server.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure { onShowToast("Invite code: ${server.id}") }
                    }
                }
            }
        }
        server.categories.forEach { cat ->
            val isCollapsed = cat.id in collapsed
            item(key = "cat_${cat.id}") {
                CategoryHeader(
                    cat = cat,
                    collapsed = isCollapsed,
                    canManage = canManage,
                    unread = if (isCollapsed) cat.chambers.sumOf { unreadByRoom[it.room] ?: 0 } else 0,
                    onToggle = {
                        AbsolutionHub.setCollapsed(context, server.id, cat.id, !isCollapsed)
                        collapsed = AbsolutionHub.collapsed(context, server.id)
                    },
                    onLongPress = { if (canManage) editCategory = cat },
                    onAdd = { editChamber = cat to null }
                )
            }
            if (!isCollapsed) {
                items(cat.chambers, key = { "ch_${cat.id}_${it.id}" }) { ch ->
                    ChamberRow(
                        chamber = ch,
                        unread = unreadByRoom[ch.room] ?: 0,
                        active = remember(ch.room) { ChatEngine.get(context).activeIn(ch.room) },
                        modifier = Modifier
                            .animateItem()
                            .padding(horizontal = 10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = { onOpenChamber(ch) },
                                onLongClick = { if (canManage) editChamber = cat to ch else onShowToast("${ch.emoji} ${ch.name}: ${ch.topic.ifBlank { "no topic yet" }}") }
                            )
                            .testTag("abs_chamber_${ch.id}")
                    )
                }
            }
        }
        if (canManage) {
            item(key = "add_cat") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(BorderStroke(1.dp, AbsSky.Violet.copy(alpha = 0.4f)), RoundedCornerShape(14.dp))
                        .clickable { newCategory = true }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("abs_add_category")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = AbsSky.Violet)
                    Spacer(Modifier.width(6.dp))
                    Text("Add category", color = AbsSky.Violet, fontWeight = FontWeight.Bold)
                }
            }
        } else if (server.builtIn) {
            item(key = "hq_hint") {
                Text(
                    "Tip: tap ＋ on the left to build your own Absolution, with categories, chambers, roles and invites.",
                    color = AbsSky.TextLow, fontSize = 12.sp, modifier = Modifier.padding(16.dp)
                )
            }
        }
    }

    editChamber?.let { (cat, ch) -> ChamberSheet(server, cat, ch, onDismiss = { editChamber = null }) }
    editCategory?.let { cat -> CategorySheet(server, cat, onDismiss = { editCategory = null }, onAddChamber = { editCategory = null; editChamber = cat to null }) }
    if (newCategory) CategorySheet(server, null, onDismiss = { newCategory = false }, onAddChamber = {})
}

@Composable
private fun Banner(server: Absolution, onMenu: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(ScallopShape)
            .background(bannerBrush(server.banner))
            .clickable(onClick = onMenu)
            .testTag("abs_banner")
    ) {
        if (server.bannerUrl.isNotBlank()) {
            AsyncImage(model = server.bannerUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            BannerDecor(server)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x66000000), Color.Transparent, Color(0x22000000)))))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 12.dp)
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(server.color).copy(alpha = 0.95f), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(server.name, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = onMenu, modifier = Modifier.testTag("abs_menu_btn")) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Absolution menu", tint = Color.White)
            }
        }
        if (server.description.isNotBlank()) {
            Text(
                server.description, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 70.dp, bottom = 22.dp)
            )
        }
    }
}

@Composable
private fun BoxScope.BannerDecor(server: Absolution) {
    // Big tilted crest + sparkles: every Absolution banner looks hand-made without needing an image.
    Text(server.icon, fontSize = 92.sp, modifier = Modifier.align(Alignment.CenterEnd).offset(x = 14.dp, y = 10.dp).rotate(-12f))
    Box(Modifier.fillMaxSize().drawBehind {
        val seed = server.id.hashCode()
        for (i in 0 until 26) {
            val x = ((seed * (i + 3) * 7919) and 0x7fffffff) % 1000 / 1000f * size.width
            val y = ((seed * (i + 11) * 104729) and 0x7fffffff) % 1000 / 1000f * size.height
            drawCircle(Color.White.copy(alpha = 0.10f + (i % 4) * 0.06f), radius = 1.5f + (i % 3) * 1.6f, center = Offset(x, y))
        }
    })
}

@Composable
private fun NavRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, trailing: String? = null, accent: Boolean = false, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp)
            .testTag("abs_nav_${label.lowercase().replace(' ', '_')}")
    ) {
        Icon(icon, contentDescription = null, tint = if (accent) AbsSky.Pink else AbsSky.TextMid, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = if (accent) AbsSky.Pink else AbsSky.Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing?.let {
            Text(
                it, color = if (it == "NEW" || it == "•") AbsSky.Pink else AbsSky.TextLow, fontSize = if (it == "•") 22.sp else 12.sp,
                fontWeight = FontWeight.ExtraBold, letterSpacing = if (it.length == 8) 1.sp else 0.sp
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryHeader(cat: AbsCategory, collapsed: Boolean, canManage: Boolean, unread: Int, onToggle: () -> Unit, onLongPress: () -> Unit, onAdd: () -> Unit) {
    val rot by animateFloatAsState(if (collapsed) -90f else 0f, label = "cat_rot")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 4.dp, top = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onToggle, onLongClick = onLongPress)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag("abs_category_${cat.id}")
    ) {
        Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = AbsSky.TextLow, modifier = Modifier.size(18.dp).rotate(rot))
        Spacer(Modifier.width(4.dp))
        if (cat.emoji.isNotBlank()) { Text(cat.emoji, fontSize = 15.sp); Spacer(Modifier.width(6.dp)) }
        Text(cat.name, color = AbsSky.TextMid, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (unread > 0) Box(Modifier.size(8.dp).clip(CircleShape).background(AbsSky.Pink))
        if (canManage) {
            IconButton(onClick = onAdd, modifier = Modifier.size(30.dp).testTag("abs_add_chamber_${cat.id}")) {
                Icon(Icons.Rounded.Add, contentDescription = "Add chamber", tint = AbsSky.TextLow, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ChamberRow(chamber: Chamber, unread: Int, active: Int, modifier: Modifier = Modifier) {
    val hot = unread > 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(if (hot) Color(0x22F2338F) else Color.Transparent)
            .padding(start = 20.dp, end = 10.dp, top = 9.dp, bottom = 9.dp)
            .animateContentSize()
    ) {
        Text(chamber.emoji.ifBlank { "#" }, fontSize = 19.sp)
        Spacer(Modifier.width(10.dp))
        Text(
            chamber.name, color = if (hot) AbsSky.Ink else AbsSky.TextMid, fontSize = 17.sp,
            fontWeight = if (hot) FontWeight.ExtraBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (chamber.kind == ChamberKind.ANNOUNCE) Text("📣", fontSize = 11.sp, modifier = Modifier.padding(end = 6.dp))
        if (active > 0) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(AbsSky.Green))
            Spacer(Modifier.width(3.dp))
            Text("$active", color = AbsSky.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
        }
        if (hot) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.height(20.dp).clip(CircleShape).background(AbsSky.Danger).padding(horizontal = 7.dp)
            ) { Text(if (unread > 99) "99+" else "$unread", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black) }
        }
    }
}

// ============================================================================ shared page chrome

@Composable
internal fun PageHeader(title: String, subtitle: String, onBack: () -> Unit, action: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 2.dp, end = 8.dp, top = 6.dp, bottom = 4.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("abs_page_back")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = AbsSky.Ink)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = AbsSky.Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Text(subtitle, color = AbsSky.TextLow, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        action?.invoke()
    }
}

internal fun Modifier.absGlass(shape: Shape = RoundedCornerShape(18.dp)): Modifier =
    this.clip(shape).background(AbsSky.Glass).border(BorderStroke(1.dp, AbsSky.GlassBorder), shape)
