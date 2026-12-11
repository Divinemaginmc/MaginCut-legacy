package com.absolute.maginx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.termux.Guide
import com.absolute.maginx.termux.TermuxConsole
import com.absolute.maginx.termux.TermuxStats
import com.absolute.maginx.termux.TermuxTools
import kotlinx.coroutines.delay

/** Callback allowing chat terminal / monitor cards to jump straight into the live graphical Termux terminal. */
val LocalOpenTermux = compositionLocalOf<((String) -> Unit)?> { null }

private val Good = Color(0xFF34C759)
private val Bad = Color(0xFFFF6B6B)
private val Warn = Color(0xFFFFB020)
private val Plum = Color(0xFFB98CFF)
private val PureBlack = Color(0xFF000000)
private val TermBg = Color(0xFF000000)
private val KeyActive = Color(0xFF2F7CF6)

/**
 * Full Isolated Graphical Termux (`$` toggled ON):
 * Pure #000000 edge-to-edge terminal with live block cursor `█`, direct Android soft-keyboard typing
 * right on the canvas (zero bottom text input box), pure-black Termux extra-keys bar + tiny Paste icon,
 * tiny top-left icons (Terminal, Search, Plugins, Phone, Graphs, +Session) each with its own interface,
 * top-right `$` toggle returning to MAGIN X AI while keeping PTY sessions alive in background, and a
 * failure-only "Diagnose with AI" pill when a command exits non-zero.
 */
@Composable
fun TermuxConsoleScreen(vm: MxViewModel, onBack: () -> Unit, onLinux: () -> Unit, onChat: () -> Unit) {
    val c = vm.termux
    LaunchedEffect(Unit) {
        vm.attachLinux()
        vm.linux.refresh()
        c.ensureInteractiveSession()
        c.phoneCheck()
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3_000)
            vm.linux.poll()
            if (c.tab == TermuxConsole.TAB_PHONE) c.phoneCheck()
        }
    }
    Column(
        Modifier.fillMaxSize().background(PureBlack).statusBarsPadding().navigationBarsPadding().imePadding()
    ) {
        TermuxMicroHeader(
            c = c,
            vm = vm,
            onLinux = onLinux,
            onExitTermux = {
                vm.setTermuxModePref(false)
                onChat()
            }
        )
        when (c.tab) {
            TermuxConsole.TAB_SEARCH -> SearchTab(c, vm)
            TermuxConsole.TAB_PLUGINS -> PluginsTab(c, vm)
            TermuxConsole.TAB_THEMES -> ThemesTab(c)
            TermuxConsole.TAB_PHONE -> PhoneTab(c, vm) {
                vm.setTermuxModePref(false)
                onChat()
            }
            else -> ConsoleTab(c, vm, onLinux)
        }
    }
}

@Composable
private fun TermuxMicroHeader(
    c: TermuxConsole,
    vm: MxViewModel,
    onLinux: () -> Unit,
    onExitTermux: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(PureBlack).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Tiny top-left icon strip: each icon opens its own dedicated interface cleanly.
        TinyTopIcon(
            icon = Icons.Outlined.Terminal,
            active = c.tab == TermuxConsole.TAB_CONSOLE,
            desc = "Terminal"
        ) { c.tab = TermuxConsole.TAB_CONSOLE; c.ensureInteractiveSession() }

        TinyTopIcon(
            icon = Icons.Outlined.Search,
            active = c.tab == TermuxConsole.TAB_SEARCH,
            desc = "Search tools & guides"
        ) { c.tab = TermuxConsole.TAB_SEARCH }

        TinyTopIcon(
            icon = Icons.Outlined.Extension,
            active = c.tab == TermuxConsole.TAB_PLUGINS,
            desc = "Plugins & AI CLIs"
        ) {
            c.tab = TermuxConsole.TAB_PLUGINS
            c.refreshInstalledPlugins()
        }

        TinyTopIcon(
            icon = Icons.Outlined.Palette,
            active = c.tab == TermuxConsole.TAB_THEMES,
            desc = "Themes, font & cursor"
        ) { c.tab = TermuxConsole.TAB_THEMES }

        TinyTopIcon(
            icon = Icons.Outlined.PhoneAndroid,
            active = c.tab == TermuxConsole.TAB_PHONE,
            desc = "Phone link"
        ) { c.tab = TermuxConsole.TAB_PHONE }

        TinyTopIcon(
            icon = Icons.Outlined.Equalizer,
            active = c.showGraphs,
            desc = "CPU & RAM HUD"
        ) {
            c.tab = TermuxConsole.TAB_CONSOLE
            c.toggleGraphs()
        }

        // Multi-session tabs (kept warm in background) + tiny '+' to spawn another shell
        if (c.sessions.size > 1) {
            Row(
                Modifier.padding(start = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                c.sessions.forEachIndexed { idx, sess ->
                    val sel = idx == c.activeSessionIdx && c.tab == TermuxConsole.TAB_CONSOLE
                    Row(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .background(if (sel) Mx.Brand.copy(alpha = 0.22f) else Color(0xFF0B0F17))
                            .clickable { c.selectSession(idx) }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${sess.id}",
                            color = if (sel) Mx.Brand else Mx.Faint,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        if (sel) {
                            Spacer(Modifier.width(3.dp))
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "Close session",
                                tint = Mx.Faint,
                                modifier = Modifier.size(10.dp).clickable { c.closeSession(idx) }
                            )
                        }
                    }
                }
            }
        }
        if (c.sessions.size < 4) {
            TinyTopIcon(
                icon = Icons.Outlined.Add,
                active = false,
                desc = "New shell session"
            ) { c.newSession() }
        }

        Spacer(Modifier.weight(1f))

        // Tiny Linux bridge health indicator (tappable -> Linux bridge setup screen if offline)
        val bridgeOk = vm.linux.connected
        Row(
            Modifier.clip(RoundedCornerShape(50))
                .clickable(onClick = onLinux)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (bridgeOk) Good else Warn))
            if (!bridgeOk) {
                Spacer(Modifier.width(4.dp))
                Text("bridge", color = Warn, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Spacer(Modifier.width(4.dp))

        // `$` toggle: untoggles Full Termux and returns straight to normal MAGIN X AI Chat (keeping PTYs alive in background)
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(50))
                .background(Mx.Brand.copy(alpha = 0.24f))
                .clickable(onClick = onExitTermux),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "$",
                color = Mx.Brand,
                fontSize = 13.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun TinyTopIcon(
    icon: ImageVector,
    active: Boolean,
    desc: String,
    onClick: () -> Unit
) {
    Box(
        Modifier.size(28.dp).clip(RoundedCornerShape(7.dp))
            .background(if (active) Mx.Brand.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) Mx.Brand else Color(0xFF7D8590),
            modifier = Modifier.size(15.5.dp)
        )
    }
}

// ------------------------------------------------------------------ Pure-Black Isolated Graphical Terminal

@Composable
private fun ConsoleTab(c: TermuxConsole, vm: MxViewModel, onLinux: () -> Unit) {
    val ptyVScroll = rememberScrollState()
    val ptyHScroll = rememberScrollState()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = LocalClipboardManager.current
    val tapSource = remember { MutableInteractionSource() }
    var sentinelField by remember { mutableStateOf(TextFieldValue(" ", TextRange(1))) }

    // Auto-focus terminal canvas so user can start typing at the block cursor immediately.
    LaunchedEffect(Unit) {
        c.ensureInteractiveSession()
        delay(120)
        runCatching { focusRequester.requestFocus() }
    }

    Column(Modifier.fillMaxSize().background(PureBlack)) {
        // Optional live CPU / RAM / Swap HUD (toggled via tiny Equalizer icon in top-left)
        if (c.showGraphs) {
            val snap = c.stats
            if (snap != null) {
                Box(Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) {
                    TermuxUsageStrip(snap)
                }
            } else {
                LaunchedEffect(Unit) { c.refreshGraphsOnce() }
            }
        }

        // Multi-step install progress banner (only visible while a 1-tap Plugin/Guide install is actively running)
        if (c.installing != null) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF080D16)).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(Modifier.size(12.dp), color = Mx.Brand, strokeWidth = 1.6.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    c.installNote.ifBlank { "Installing ${c.installing}…" },
                    color = Mx.Sub,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "Stop",
                    color = Bad,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { c.stop() }.padding(start = 8.dp)
                )
            }
        }

        val theme = c.activeTheme()
        val canvasBg = Color(theme.bg)
        val defaultFg = Color(theme.fg)
        val charWidthDp = (c.fontSp * 0.585f).coerceAtLeast(5.5f)
        val rowHeightDp = (c.fontSp + 4.2f)

        // Edge-to-edge themed terminal canvas (defaults to Pure #000000 OLED Black) with direct soft-keyboard input
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().background(canvasBg)
                .clickable(interactionSource = tapSource, indication = null) {
                    runCatching { focusRequester.requestFocus() }
                    keyboard?.show()
                }
        ) {
            val estCols = ((maxWidth.value - 12f) / charWidthDp).toInt().coerceIn(40, 160)
            val estRows = ((maxHeight.value - 8f) / rowHeightDp).toInt().coerceIn(14, 65)
            LaunchedEffect(estCols, estRows, c.activeSessionIdx) {
                c.resizePty(estCols, estRows)
            }
            LaunchedEffect(c.ptyTick) {
                if (ptyVScroll.maxValue > 0) ptyVScroll.scrollTo(ptyVScroll.maxValue)
            }

            // Hidden sentinel BasicTextField: captures soft keyboard keystrokes, Backspace, Samsung IME Enter/Send,
            // and hardware keys without predictive word-buffering, streaming straight into the PTY.
            BasicTextField(
                value = sentinelField,
                onValueChange = { next ->
                    val s = next.text
                    when {
                        s.isEmpty() -> c.sendKey("BKSP")
                        s == " " -> { /* cursor / selection no-op */ }
                        s.startsWith(" ") -> {
                            val typed = s.substring(1).replace("\r\n", "\r").replace('\n', '\r')
                            if (typed.isNotEmpty()) c.sendKey(typed)
                        }
                        else -> {
                            val typed = s.replace("\r\n", "\r").replace('\n', '\r')
                            if (typed.isNotEmpty()) c.sendKey(typed)
                        }
                    }
                    sentinelField = TextFieldValue(" ", TextRange(1))
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(
                    onSend = { c.sendKey("ENTER") },
                    onDone = { c.sendKey("ENTER") },
                    onGo = { c.sendKey("ENTER") },
                    onSearch = { c.sendKey("ENTER") },
                    onNext = { c.sendKey("ENTER") }
                ),
                cursorBrush = SolidColor(Color.Transparent),
                modifier = Modifier.fillMaxWidth().height(2.dp).alpha(0.02f).focusRequester(focusRequester)
                    .onKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (ev.key) {
                            Key.DirectionUp -> { c.sendKey("UP"); true }
                            Key.DirectionDown -> { c.sendKey("DOWN"); true }
                            Key.DirectionLeft -> { c.sendKey("LEFT"); true }
                            Key.DirectionRight -> { c.sendKey("RIGHT"); true }
                            Key.Tab -> { c.sendKey("TAB"); true }
                            Key.Escape -> { c.sendKey("ESC"); true }
                            Key.MoveHome -> { c.sendKey("HOME"); true }
                            Key.MoveEnd -> { c.sendKey("END"); true }
                            Key.PageUp -> { c.sendKey("PGUP"); true }
                            Key.PageDown -> { c.sendKey("PGDN"); true }
                            Key.Delete -> { c.sendKey("BKSP"); true }
                            Key.Enter, Key.NumPadEnter -> { c.sendKey("ENTER"); true }
                            else -> false
                        }
                    }
            )

            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(ptyVScroll)
                    .horizontalScroll(ptyHScroll)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                if (c.ptyGrid.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (vm.linux.connected) "$ " else "Termux bridge offline — tap ",
                            color = if (vm.linux.connected) defaultFg else Warn,
                            fontSize = c.fontSp.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (vm.linux.connected) {
                            Text(
                                when (c.cursorStyle) {
                                    "underline" -> "_"
                                    "bar" -> "▏"
                                    else -> " "
                                },
                                color = if (c.cursorStyle == "block") Color(theme.cursorText) else Color(theme.cursor),
                                fontSize = c.fontSp.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = if (c.cursorStyle == "block") Modifier.background(Color(theme.cursor)) else Modifier
                            )
                        } else {
                            Text(
                                "Linux bridge setup ›",
                                color = Mx.Brand,
                                fontSize = c.fontSp.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable(onClick = onLinux)
                            )
                        }
                    }
                } else {
                    val lineSp = (c.fontSp + 4).sp
                    c.ptyGrid.forEach { row ->
                        Text(
                            renderVtRow(row, defaultFg),
                            fontFamily = FontFamily.Monospace,
                            fontSize = c.fontSp.sp,
                            lineHeight = lineSp,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Failure-ONLY AI Diagnosis Pill: zero AI inside Termux unless a command exits non-zero!
        if (c.failedExitCode != 0) {
            Row(
                Modifier.fillMaxWidth().background(PureBlack).padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(Color(0xFF1A0D10))
                        .border(0.8.dp, Bad.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .clickable { c.askFix() }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "⚡ exit ${c.failedExitCode} · Diagnose with AI ›",
                        color = Bad,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.size(22.dp).clip(CircleShape)
                        .clickable { c.dismissFailure() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Dismiss", tint = Mx.Faint, modifier = Modifier.size(13.dp))
                }
            }
        }

        // Sleek single-row pure-black Termux Extra Keys bar + tiny Paste icon (docked right above the Android keyboard)
        TermuxExtraKeysBar(
            ctrlOn = c.ctrlArmed,
            altOn = c.altArmed,
            fnOn = c.fnArmed,
            onCtrl = { c.ctrlArmed = !c.ctrlArmed },
            onAlt = { c.altArmed = !c.altArmed },
            onFn = { c.fnArmed = !c.fnArmed },
            onPaste = {
                val txt = clipboard.getText()?.text.orEmpty()
                if (txt.isNotEmpty()) c.pasteText(txt)
                runCatching { focusRequester.requestFocus() }
            },
            onKey = { k ->
                c.sendKey(k)
                runCatching { focusRequester.requestFocus() }
            }
        )
    }
}

@Composable
private fun TermuxExtraKeysBar(
    ctrlOn: Boolean,
    altOn: Boolean,
    fnOn: Boolean,
    onCtrl: () -> Unit,
    onAlt: () -> Unit,
    onFn: () -> Unit,
    onPaste: () -> Unit,
    onKey: (String) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(PureBlack).padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (!fnOn) {
            TermKey("CTRL", Modifier.weight(1.15f), active = ctrlOn, onClick = onCtrl)
            TermKey("ESC", Modifier.weight(1.05f)) { onKey("ESC") }
            TermKey("ALT", Modifier.weight(1.0f), active = altOn, onClick = onAlt)
            TermKey("←", Modifier.weight(0.88f)) { onKey("LEFT") }
            TermKey("↓", Modifier.weight(0.88f)) { onKey("DOWN") }
            TermKey("↑", Modifier.weight(0.88f)) { onKey("UP") }
            TermKey("→", Modifier.weight(0.88f)) { onKey("RIGHT") }
            TermKey("F2", Modifier.weight(0.92f)) { onKey("F2") }
            TermKey("FN", Modifier.weight(0.92f), active = false, onClick = onFn)
            // Tiny Paste button right on the extra-keys bar ("No.1 plus tiny paste")
            Box(
                Modifier.weight(0.88f).height(34.dp).clip(RoundedCornerShape(5.dp))
                    .clickable(onClick = onPaste),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.ContentPaste,
                    contentDescription = "Paste",
                    tint = Color(0xFFD0D7DE),
                    modifier = Modifier.size(14.dp)
                )
            }
            TermKey("⌫", Modifier.weight(0.92f)) { onKey("BKSP") }
        } else {
            // FN layer: instant TAB, ^C, /, -, |, HOME, END, PGUP, PGDN without cluttering the 1-row bar
            TermKey("^C", Modifier.weight(1.05f), danger = true) { onFn(); onKey("CTRL_C") }
            TermKey("TAB", Modifier.weight(1.1f)) { onFn(); onKey("TAB") }
            TermKey("/", Modifier.weight(0.85f)) { onFn(); onKey("/") }
            TermKey("-", Modifier.weight(0.85f)) { onFn(); onKey("-") }
            TermKey("|", Modifier.weight(0.85f)) { onFn(); onKey("|") }
            TermKey("HOME", Modifier.weight(1.2f)) { onKey("LEFT") }
            TermKey("PGUP", Modifier.weight(1.2f)) { onKey("UP") }
            TermKey("PGDN", Modifier.weight(1.2f)) { onKey("DOWN") }
            TermKey("END", Modifier.weight(1.1f)) { onKey("RIGHT") }
            TermKey("FN", Modifier.weight(0.95f), active = true, onClick = onFn)
            TermKey("DEL", Modifier.weight(1.0f)) { onFn(); onKey("DEL") }
        }
    }
}

@Composable
private fun TermKey(label: String, modifier: Modifier = Modifier, active: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val bg = when {
        active -> KeyActive.copy(alpha = 0.28f)
        danger -> Color(0xFF220D10)
        else -> PureBlack
    }
    val fg = when {
        active -> Mx.Brand
        danger -> Bad
        else -> Color(0xFFE6EDF3)
    }
    Box(
        modifier.height(34.dp).clip(RoundedCornerShape(5.dp)).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

private fun renderVtRow(row: List<TermuxTools.Cell>, defaultFg: Color = Color(0xFFE6EDF3)): AnnotatedString = buildAnnotatedString {
    var lastIdx = row.lastIndex
    while (lastIdx >= 0 && row[lastIdx].ch == ' ' && row[lastIdx].bg == 0 && !row[lastIdx].underline) lastIdx--
    if (lastIdx < 0) {
        append(" ")
        return@buildAnnotatedString
    }
    var i = 0
    while (i <= lastIdx) {
        val c0 = row[i]
        var j = i + 1
        while (j <= lastIdx && row[j].fg == c0.fg && row[j].bg == c0.bg && row[j].bold == c0.bold && row[j].underline == c0.underline) j++
        val fgColor = if (c0.fg != 0) Color(c0.fg) else defaultFg
        val bgColor = if (c0.bg != 0) Color(c0.bg) else Color.Transparent
        withStyle(
            SpanStyle(
                color = fgColor,
                background = bgColor,
                fontWeight = if (c0.bold) FontWeight.Bold else FontWeight.Normal,
                textDecoration = if (c0.underline) TextDecoration.Underline else null
            )
        ) {
            for (k in i until j) append(row[k].ch)
        }
        i = j
    }
}

// ------------------------------------------------------------------ Shared Termux Live Usage Graphs (Console + Chat `$ htop`)

private fun fmtBytes(bytes: Long): String {
    if (bytes <= 0L) return "0B"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return "%.1fG".format(gb)
    val mb = bytes / (1024.0 * 1024.0)
    return "%.0fM".format(mb)
}

private fun barTint(pct: Int): Color = when {
    pct >= 82 -> Bad
    pct >= 52 -> Color(0xFF5AC8FA)
    else -> Color(0xFF5AF78E)
}

@Composable
private fun UsageBarRow(label: String, pct: Int, rightText: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color(0xFF5AC8FA), fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp))
        Box(Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF141E2E))) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth((pct.coerceIn(0, 100)) / 100f)
                    .clip(RoundedCornerShape(4.dp)).background(color)
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(rightText, color = Mx.Sub, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
    }
}

@Composable
private fun TermuxUsageStrip(snap: TermuxStats.Snapshot) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF070E1A)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (snap.cores.isNotEmpty()) {
            snap.cores.take(8).chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { c ->
                        val right = if (c.mhz > 0) "${c.pct}% ${"%.1f".format(c.mhz / 1000.0)}G" else "${c.pct}%"
                        UsageBarRow("CPU${c.id}", c.pct, right, barTint(c.pct), Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (snap.memTotal > 0L) {
            val memPct = ((snap.memUsed * 100L) / snap.memTotal).toInt().coerceIn(0, 100)
            UsageBarRow("Mem", memPct, "${fmtBytes(snap.memUsed)}/${fmtBytes(snap.memTotal)}", Color(0xFF5AF78E), Modifier.fillMaxWidth())
        }
        if (snap.swapTotal > 0L) {
            val swpPct = ((snap.swapUsed * 100L) / snap.swapTotal).toInt().coerceIn(0, 100)
            UsageBarRow("Swp", swpPct, "${fmtBytes(snap.swapUsed)}/${fmtBytes(snap.swapTotal)}", Warn, Modifier.fillMaxWidth())
        } else if (snap.diskTotal > 0L) {
            val dskPct = ((snap.diskUsed * 100L) / snap.diskTotal).toInt().coerceIn(0, 100)
            UsageBarRow("Dsk", dskPct, "${fmtBytes(snap.diskUsed)}/${fmtBytes(snap.diskTotal)}", Color(0xFF79C0FF), Modifier.fillMaxWidth())
        }
    }
}

/**
 * Rendered directly inside Chat when the user runs `$ htop`, `$ top`, or `$ btop`:
 * borderless Termux-style CPU core bars, Memory/Swap bars, and colored process table + 1-tap `⤢ Live Termux`.
 */
@Composable
fun TermuxMonitorCard(snap: TermuxStats.Snapshot, cmd: String, status: String) {
    val openTermux = LocalOpenTermux.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TermBg).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("$ $cmd", color = Color(0xFF5AF78E), fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            if (snap.load.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Text("load ${snap.load.joinToString(" ") { "%.2f".format(it) }}", color = Mx.Faint, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.weight(1f))
            if (openTermux != null) {
                Text(
                    "⤢ Live Termux",
                    color = Mx.Brand,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Brand.copy(alpha = 0.15f))
                        .clickable { openTermux(cmd) }.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        TermuxUsageStrip(snap)
        if (snap.processes.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(Color(0xFF163222)).padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text("PID", color = Color(0xFF5AF78E), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.width(46.dp))
                Text("USER", color = Color(0xFF5AF78E), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.width(58.dp))
                Text("CPU%", color = Color(0xFF5AF78E), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                Text("MEM%", color = Color(0xFF5AF78E), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                Text("COMMAND", color = Color(0xFF5AF78E), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            snap.processes.take(12).forEach { p ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.5.dp)) {
                    Text("${p.pid}", color = Color(0xFF79C0FF), fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(46.dp))
                    Text(p.user.take(7), color = Color(0xFF5AC8FA), fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(58.dp))
                    Text("%.1f".format(p.cpu), color = if (p.cpu >= 25.0) Bad else Mx.Text, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(44.dp))
                    Text("%.1f".format(p.mem), color = Mx.Sub, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(44.dp))
                    Text(p.cmd, color = Mx.Text, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
        if (status.isNotBlank()) {
            Text(status, color = if (status.startsWith("✓")) Good else Mx.Sub, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun LineText(l: String) {
    if (l.contains('\u001B')) {
        Text(termAnsiSpans(l), fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 1.dp))
        return
    }
    val color = when {
        l.startsWith("$ ") -> Mx.Text
        l.startsWith("✓") -> Good
        l.startsWith("✅") -> Plum
        l.startsWith("✖") -> Bad
        l.startsWith("■") || l.startsWith("…") -> Mx.Faint
        l.startsWith("📦") -> Plum
        else -> Mx.Sub
    }
    Text(
        l, color = color, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
        fontWeight = if (l.startsWith("$ ")) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier.padding(vertical = 1.dp)
    )
}

private val LOG_ANSI_FG = mapOf(
    30 to Color(0xFF6E7681), 31 to Color(0xFFFF6B6B), 32 to Color(0xFF5AF78E), 33 to Color(0xFFF3F99D),
    34 to Color(0xFF6C9EF8), 35 to Color(0xFFFF7AC6), 36 to Color(0xFF5AC8FA), 37 to Color(0xFFE6E6E6),
    90 to Color(0xFF8B949E), 91 to Color(0xFFFF7B72), 92 to Color(0xFF7EE787), 93 to Color(0xFFFFEA7F),
    94 to Color(0xFF79C0FF), 95 to Color(0xFFD2A8FF), 96 to Color(0xFF76E4EA), 97 to Color(0xFFFFFFFF)
)

private fun termAnsiSpans(text: String): AnnotatedString {
    val sb = AnnotatedString.Builder()
    val run = StringBuilder()
    var fg: Color? = null
    var bold = false
    fun flush() {
        if (run.isNotEmpty()) {
            sb.withStyle(SpanStyle(color = fg ?: Mx.Text, fontWeight = if (bold) FontWeight.Bold else null)) { append(run.toString()) }
            run.setLength(0)
        }
    }
    var i = 0
    while (i < text.length) {
        if (text[i] == '\u001B') {
            val m = Regex("\\u001B\\[([0-9;]*)m").find(text, i)
            if (m != null && m.range.first == i) {
                flush()
                val codes = m.groupValues[1].split(';').filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }
                if (codes.isEmpty()) { fg = null; bold = false }
                for (cd in codes) when (cd) {
                    0 -> { fg = null; bold = false }
                    1 -> bold = true
                    22 -> bold = false
                    39 -> fg = null
                    else -> if ((cd in 30..37) || (cd in 90..97)) fg = LOG_ANSI_FG[cd]
                }
                i = m.range.last + 1
                continue
            }
        }
        run.append(text[i])
        i++
    }
    flush()
    return sb.toAnnotatedString()
}

// ------------------------------------------------------------------ Search

@Composable
private fun SearchTab(c: TermuxConsole, vm: MxViewModel) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            MxField(c.search, { c.search = it }, "Search any tool, task or link…", modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(Mx.Text).clickable { c.find(c.search) },
                contentAlignment = Alignment.Center
            ) {
                Text("🔍", fontSize = 15.sp)
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Chip("system monitor") { c.search = "system monitor"; c.find(c.search) }
            Chip("run free llm") { c.search = "run free llm"; c.find(c.search) }
            Chip("username osint") { c.search = "username osint"; c.find(c.search) }
            Chip("paste a link →") { c.search = TermuxTools.SITE + "/bottom-monitor-cpu-ram-processes-and-system-resources/"; c.find(c.search) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
            if (c.searching) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Mx.Sub, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(c.searchNote.ifBlank { "Searching the web…" }, color = Mx.Sub, fontSize = 12.sp)
                }
            } else if (c.searchNote.isNotBlank()) {
                Text(c.searchNote, color = Mx.Sub, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            c.results.forEach { g -> GuideCard(c, vm, g) }
            if (c.results.isEmpty() && !c.searching) {
                Text(
                    "Describe a task (“how to view my performance”), name a tool, or paste any link.\n" +
                        "MAGIN X reads the page, shows what it does, runs every install step automatically, and opens the tool in the graphical terminal.",
                    color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ------------------------------------------------------------------ Plugins Hub (50+ Tools, Collections & Live Detection)

@Composable
private fun PluginsTab(c: TermuxConsole, vm: MxViewModel) {
    LaunchedEffect(Unit) {
        c.refreshInstalledPlugins()
    }
    val totalCount = TermuxTools.catalog.size
    val installedCount = c.installedIds.size
    val q = c.pluginQuery.trim().lowercase()
    val filtered = TermuxTools.catalog.filter { item ->
        val catOk = c.pluginCat == "All" || item.category == c.pluginCat
        val qOk = q.isEmpty() ||
            item.name.lowercase().contains(q) ||
            item.desc.lowercase().contains(q) ||
            item.category.lowercase().contains(q) ||
            item.id.lowercase().contains(q)
        catOk && qOk
    }.let { list ->
        when (c.pluginSort) {
            "A-Z" -> list.sortedBy { it.name.lowercase() }
            "Z-A" -> list.sortedByDescending { it.name.lowercase() }
            "Installed" -> list.sortedWith(
                compareByDescending<TermuxTools.Item> { it.id in c.installedIds }
                    .thenBy { it.name.lowercase() }
            )
            else -> list.sortedWith(
                compareByDescending<TermuxTools.Item> { it.featured }
                    .thenByDescending { it.id in c.installedIds }
                    .thenBy { it.name.lowercase() }
            )
        }
    }

    Column(Modifier.fillMaxSize().background(PureBlack)) {
        // Header: Plugins + live X/54 counter + refresh + close
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Plugins", color = Mx.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(Color(0xFF141B29))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    "$installedCount/$totalCount",
                    color = if (installedCount > 0) Good else Mx.Sub,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (c.probingPlugins) "…" else "↻",
                color = Mx.Sub,
                fontSize = 15.sp,
                modifier = Modifier.clip(CircleShape).clickable { c.refreshInstalledPlugins() }.padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF111622))
                    .clickable { c.tab = TermuxConsole.TAB_CONSOLE; c.ensureInteractiveSession() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Back to terminal", tint = Mx.Sub, modifier = Modifier.size(15.dp))
            }
        }

        // Compact Search Bar
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0D121C))
                .border(0.8.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = Mx.Faint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (c.pluginQuery.isEmpty()) {
                    Text("Search 50+ Termux plugins…", color = Mx.Faint, fontSize = 13.sp)
                }
                BasicTextField(
                    value = c.pluginQuery,
                    onValueChange = { c.pluginQuery = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Mx.Text, fontSize = 13.sp),
                    cursorBrush = SolidColor(Mx.Brand),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (c.pluginQuery.isNotEmpty()) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Clear",
                    tint = Mx.Faint,
                    modifier = Modifier.size(15.dp).clickable { c.pluginQuery = "" }
                )
            }
        }

        // Category Filter Chips (All, AI, Development, Utilities, Security & Net, Media, Fun)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            (listOf("All") + TermuxTools.categories).forEach { cat ->
                val active = c.pluginCat == cat
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (active) Mx.Text else Color(0xFF101622))
                        .border(0.8.dp, if (active) Mx.Text else Color(0xFF1F2937), RoundedCornerShape(50))
                        .clickable { c.pluginCat = cat }
                        .padding(horizontal = 13.dp, vertical = 6.dp)
                ) {
                    Text(
                        cat,
                        color = if (active) PureBlack else Mx.Sub,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        // Sort Pills (Featured / A-Z / Z-A / Installed)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Featured", "A-Z", "Z-A", "Installed").forEach { mode ->
                val active = c.pluginSort == mode
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp))
                        .background(if (active) Color(0xFF1E293B) else Color(0xFF0A0F18))
                        .clickable { c.pluginSort = mode }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        mode,
                        color = if (active) Mx.Text else Mx.Faint,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
            // Collections Carousel (shown on All + empty search)
            if (c.pluginCat == "All" && q.isEmpty()) {
                Text(
                    "Collections",
                    color = Mx.Sub,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TermuxTools.collections.forEach { col ->
                        val have = col.pluginIds.count { it in c.installedIds }
                        val allHave = have == col.pluginIds.size
                        Column(
                            Modifier.width(196.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF0D131F))
                                .border(0.8.dp, if (allHave) Good.copy(alpha = 0.4f) else Color(0xFF1E293B), RoundedCornerShape(14.dp))
                                .clickable { c.installCollection(col) }
                                .padding(12.dp)
                        ) {
                            Text(col.title, color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Spacer(Modifier.height(3.dp))
                            Text(col.subtitle, color = Mx.Sub, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "$have/${col.pluginIds.size} installed",
                                    color = if (allHave) Good else Mx.Faint,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (allHave) "✓ Ready" else "Install ›",
                                    color = if (allHave) Good else Mx.Brand,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            // Compact Plugin Rows
            filtered.forEach { item ->
                val isInstalled = item.id in c.installedIds
                val g = TermuxTools.guideOf(item)
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0xFF0B101A))
                        .border(0.7.dp, Color(0xFF182234), RoundedCornerShape(13.dp))
                        .clickable {
                            if (!vm.linux.connected) {
                                c.tab = TermuxConsole.TAB_CONSOLE
                            } else if (isInstalled && item.usage != null) {
                                c.openInteractive(cmd = item.usage, title = item.name)
                            } else {
                                c.install(g)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(item.emoji, fontSize = 19.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.name, color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier.clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xFF162032))
                                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
                            ) {
                                Text(item.category, color = Mx.Sub, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                            }
                            if (isInstalled) {
                                Spacer(Modifier.width(6.dp))
                                Text("✓ Installed", color = Good, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(item.desc, color = Mx.Sub, fontSize = 11.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (isInstalled) Color(0xFF11261B) else Mx.Brand.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            if (isInstalled && item.usage != null) "Open ▸" else if (isInstalled) "Re-run" else "Install",
                            color = if (isInstalled) Good else Mx.Brand,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                Text(
                    "No plugins match “${c.pluginQuery}”. Try the 🔍 Search tab to auto-extract any tool from the web.",
                    color = Mx.Faint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ------------------------------------------------------------------ Built-in Terminal Themes, Font Size & Cursor Picker

@Composable
private fun ThemesTab(c: TermuxConsole) {
    val active = c.activeTheme()
    Column(Modifier.fillMaxSize().background(PureBlack).verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Terminal Appearance", color = Mx.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF111622))
                    .clickable { c.tab = TermuxConsole.TAB_CONSOLE; c.ensureInteractiveSession() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Back to terminal", tint = Mx.Sub, modifier = Modifier.size(15.dp))
            }
        }

        // Live Interactive Mini Terminal Preview
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(active.bg))
                .border(1.dp, Color(0xFF233044), RoundedCornerShape(14.dp))
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("~/maginx ", color = Color(active.ansi[2]), fontSize = c.fontSp.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Text("git:(main) ", color = Color(active.ansi[4]), fontSize = c.fontSp.sp, fontFamily = FontFamily.Monospace)
                Text("$ fastfetch ", color = Color(active.fg), fontSize = c.fontSp.sp, fontFamily = FontFamily.Monospace)
                Text(
                    when (c.cursorStyle) {
                        "underline" -> "_"
                        "bar" -> "▏"
                        else -> " "
                    },
                    color = if (c.cursorStyle == "block") Color(active.cursorText) else Color(active.cursor),
                    fontSize = c.fontSp.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = if (c.cursorStyle == "block") Modifier.background(Color(active.cursor)) else Modifier
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("OS: Android ARM64", color = Color(active.ansi[6]), fontSize = (c.fontSp - 1).sp, fontFamily = FontFamily.Monospace)
                Text("•", color = Color(active.fg), fontSize = (c.fontSp - 1).sp, fontFamily = FontFamily.Monospace)
                Text("Theme: ${active.name}", color = Color(active.ansi[5]), fontSize = (c.fontSp - 1).sp, fontFamily = FontFamily.Monospace)
            }
        }

        // Font Size & Cursor Style Controls
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Color(0xFF0C121D))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Font Size", color = Mx.Text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text("${c.fontSp} sp monospace", color = Mx.Sub, fontSize = 11.5.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF182234))
                        .clickable { c.stepFontSp(-1) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("−", color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Text("${c.fontSp}", color = Mx.Text, fontSize = 14.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF182234))
                        .clickable { c.stepFontSp(1) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("+", color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Color(0xFF0C121D))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Cursor", color = Mx.Text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("block" to "█ Block", "underline" to "_ Line", "bar" to "▏ Bar").forEach { (id, label) ->
                    val sel = c.cursorStyle == id
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Mx.Brand.copy(alpha = 0.22f) else Color(0xFF162032))
                            .border(0.8.dp, if (sel) Mx.Brand else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { c.selectCursorStyle(id) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(label, color = if (sel) Mx.Brand else Mx.Sub, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Text(
            "Color Themes (${TermuxTools.TERM_THEMES.size})",
            color = Mx.Sub,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )

        TermuxTools.TERM_THEMES.forEach { th ->
            val sel = th.id == c.themeId
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color(th.bg))
                    .border(if (sel) 1.4.dp else 0.8.dp, if (sel) Mx.Brand else Color(0xFF1F2A3C), RoundedCornerShape(13.dp))
                    .clickable { c.selectTheme(th.id) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(th.name, color = Color(th.fg), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        if (sel) {
                            Spacer(Modifier.width(8.dp))
                            Text("✓ Active", color = Mx.Brand, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(th.subtitle, color = Color(th.fg).copy(alpha = 0.68f), fontSize = 11.5.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(th.ansi[1], th.ansi[2], th.ansi[3], th.ansi[4], th.ansi[5]).forEach { colInt ->
                        Box(Modifier.size(13.dp).clip(CircleShape).background(Color(colInt)))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ------------------------------------------------------------------ Phone

/** Phone control: Wireless Debugging pairing + Agent Service Accessibility fast lane. */
@Composable
private fun PhoneTab(c: TermuxConsole, vm: MxViewModel, onChat: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(18.dp))
                .background(Mx.Surface).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(if (c.phoneReady) Good else Warn))
            Spacer(Modifier.width(10.dp))
            Text(
                c.phoneStatus.ifBlank { "Checking…" },
                color = Mx.Text, fontSize = 13.sp, modifier = Modifier.weight(1f)
            )
            Text(
                "↻", color = Mx.Sub, fontSize = 15.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { c.phoneCheck() }.padding(horizontal = 8.dp)
            )
        }

        SectionLabel("Set it up (once)")
        Group {
            StepRow("1", "Install everything in Termux (adb + the agent)")
            WideButton(if (c.phoneBusy) "Working…" else "Install everything") { c.phoneInstallAll() }
            RowDivider()
            StepRow("2", "On the phone: Settings → Developer options → Wireless debugging → \"Pair device with pairing code\"")
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                MxField(c.pairPort, { c.pairPort = it }, "Pairing port", modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                MxField(c.pairCode, { c.pairCode = it }, "6-digit code", modifier = Modifier.weight(1f))
            }
            WideButton("Pair") { c.phonePair() }
            RowDivider()
            StepRow("3", "Copy the MAIN port shown on the Wireless debugging screen")
            MxField(c.phonePort, { c.phonePort = it }, "Wireless debugging port", modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            WideButton("Connect") { c.phoneConnect() }
            RowDivider()
            StepRow("4", "For typing emojis and spaces safely (recommended)")
            Row(Modifier.padding(start = 14.dp, bottom = 10.dp)) {
                CardButton("Install typing keyboard") { c.phoneInstallKeyboard() }
            }
        }

        SectionLabel("Diagnostics")
        Group {
            StepRow("⚡", "Speed Lab — benchmark wireless adb screen reads & taps on this phone")
            WideButton(if (c.speedBusy) "Running…" else "Run speed test") { c.phoneSpeedTest() }
            if (c.speedResult.isNotBlank()) {
                Text(
                    c.speedResult.take(900), color = Mx.Sub, fontSize = 11.sp, lineHeight = 15.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        SectionLabel("Use it")
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(18.dp)).background(Mx.Surface).padding(14.dp)
        ) {
            Text(
                "Say it in the chat — MAGIN X looks, acts and verifies by itself:",
                color = Mx.Sub, fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Suggestion("Open Google and search Minecraft") { vm.setTermuxModePref(false); vm.send("Open Google, search for Minecraft, and tell me what you see on the results screen."); onChat() }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Suggestion("Open Instagram and read my new DMs") { vm.setTermuxModePref(false); vm.send("Open Instagram, check my DMs for new messages, and tell me what they say."); onChat() }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Full hands-off: MAGIN X taps and types without asking. Coordinates are clamped to the screen and every " +
                    "action is verified against the fresh screen before the next step.",
                color = Mx.Faint, fontSize = 11.sp
            )
        }

        Text(
            "■ Emergency stop",
            color = Bad, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(50)).background(Color(0xFF2A1212))
                .clickable { c.phoneStop(); c.tab = TermuxConsole.TAB_CONSOLE }.padding(vertical = 12.dp)
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Suggestion(text: String, onClick: () -> Unit) {
    Text(
        text, color = Mx.Text, fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Surface2)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

// ------------------------------------------------------------------ cards & bits

@Composable
private fun GuideCard(c: TermuxConsole, vm: MxViewModel, g: Guide) {
    val clip = LocalClipboardManager.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp)).background(Mx.Surface).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.emoji, fontSize = 18.sp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(g.title, color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (g.source.isNotBlank()) Text(
                    if (g.url.isBlank()) g.source else "${g.source} · tap to open",
                    color = Mx.Faint, fontSize = 11.sp,
                    modifier = Modifier.clickable(enabled = g.url.isNotBlank()) { vm.openLink(g.url) }
                )
            }
        }
        if (g.description.isNotBlank()) {
            Text(g.description, color = Mx.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        if (c.installing == g.title) {
            LinearProgressIndicator(
                progress = { c.installStep.toFloat() / g.steps.size.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                color = Plum, trackColor = Mx.Surface2
            )
            Text(c.installNote, color = Warn, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }
        g.steps.forEachIndexed { i, s -> StepRow("${i + 1}", s, clip) }
        g.usage?.let { u -> StepRow("▶", u, clip) }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (g.steps.isNotEmpty()) {
                CardButton("Install & Run", primary = true, enabled = c.installing == null && !c.running) { c.install(g, autoRun = true) }
            }
            g.usage?.let { u ->
                val workDir = g.steps.fold<String, String?>(null) { acc, st -> TermuxTools.stepChdir(st, acc) }
                CardButton("Run UI ▸", enabled = c.installing == null && !c.running) {
                    c.openInteractive(cmd = u, cwd = workDir, title = "${g.title} · $u")
                }
            }
            if (c.installing == g.title) {
                CardButton("View progress ▸") { c.tab = TermuxConsole.TAB_CONSOLE }
            }
        }
    }
}

@Composable
private fun StepRow(tag: String, cmd: String, clip: ClipboardManager? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tag, color = Mx.Faint, fontSize = 11.sp, modifier = Modifier.width(20.dp))
        Text(cmd, color = Mx.Text, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
        if (clip != null) Text(
            "copy", color = Mx.Faint, fontSize = 11.sp,
            modifier = Modifier.clickable { clip.setText(AnnotatedString(cmd)) }.padding(horizontal = 6.dp)
        )
    }
}

@Composable
private fun WideButton(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(50)).background(Mx.Text)
            .clickable(onClick = onClick).padding(vertical = 12.dp)
    )
}

@Composable
private fun CardButton(label: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        color = if (primary) Color.Black else Mx.Text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (primary) Mx.Text else Mx.Surface2)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Text(
        text, color = Mx.Sub, fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Surface2)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp)
    )
}
