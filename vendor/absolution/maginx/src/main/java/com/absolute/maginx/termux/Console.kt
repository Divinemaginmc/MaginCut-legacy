package com.absolute.maginx.termux

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.ai.WebSearch
import com.absolute.maginx.linux.Linux
import com.absolute.maginx.linux.LinuxRules
import com.absolute.maginx.plugins.Net
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.asObj
import com.absolute.maginx.plugins.list
import com.absolute.maginx.plugins.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The /termux console: state + actions (like [com.absolute.maginx.linux.LinuxController], UI state lives here so
 * MxViewModel stays small). Runs commands in the user's Linux with live streamed output, finds tools on the web
 * (any site) as ready-to-run cards, and installs the built-in catalog with one tap. Safety stays with the owner:
 * every command goes through [LinuxRules] (blocked ones never run).
 */
class TermuxConsole(private val vm: MxViewModel, private val scope: CoroutineScope) {

    companion object {
        const val TAB_CONSOLE = "console"
        const val TAB_SEARCH = "search"
        const val TAB_PLUGINS = "plugins"
        const val TAB_THEMES = "themes"
        const val TAB_PHONE = "phone"
        val QUICK = listOf("neofetch", "node --version", "pkg update", "ls", "df -h", "uname -a")
        private val ANSI = Regex("\u001B\\[[0-9;]*[A-Za-z]")
        private val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
        private const val MAX_MS = 900_000L
    }

    var tab by mutableStateOf(TAB_CONSOLE)
    var input by mutableStateOf("")
    var search by mutableStateOf("")
    var searching by mutableStateOf(false)
    var searchNote by mutableStateOf("")
    val results = mutableStateListOf<Guide>()

    val lines = mutableStateListOf<String>()
    var running by mutableStateOf(false)
    var statusLine by mutableStateOf("")
    var installing by mutableStateOf<String?>(null)
    var installStep by mutableIntStateOf(0)
    var installNote by mutableStateOf("")
    val history = mutableStateListOf<String>()

    // Graphical interactive Termux sessions (multi-session background keep-alive + 2D VT100 screen + live block cursor)
    class PtySession(
        val id: Int,
        val pty: TermuxPty = TermuxPty(cols = 82, rows = 28),
        var title: String = "bash",
        var running: Boolean = false,
        var job: Job? = null,
        val typedBuf: StringBuilder = StringBuilder(),
        var lastCmd: String = ""
    )

    val sessions = mutableStateListOf<PtySession>()
    var activeSessionIdx by mutableIntStateOf(0)
    private var nextSessionId = 1

    var ptyActive by mutableStateOf(true)
    var ptyRunning by mutableStateOf(false)
    var ptyTitle by mutableStateOf("bash")
    var ptyGrid by mutableStateOf<List<List<TermuxTools.Cell>>>(emptyList())
    var ptyTick by mutableIntStateOf(0)
    var ctrlArmed by mutableStateOf(false)
    var altArmed by mutableStateOf(false)
    var fnArmed by mutableStateOf(false)
    var showGraphs by mutableStateOf(false)
    var stats by mutableStateOf<TermuxStats.Snapshot?>(null)
    var failedExitCode by mutableIntStateOf(0)
    var failedCmd by mutableStateOf("")

    // Built-in Terminal Themes + Font Size + Cursor Style (persisted in Store, defaulting to Pure #000000 OLED Black)
    var themeId by mutableStateOf(vm.store.str("tx_theme_id", "oled_black").ifBlank { "oled_black" })
    var fontSp by mutableIntStateOf((vm.store.str("tx_font_sp", "13").toIntOrNull() ?: 13).coerceIn(10, 18))
    var cursorStyle by mutableStateOf(vm.store.str("tx_cursor", "block").ifBlank { "block" })

    // Plugins Hub UI + live installed binary detection
    var pluginQuery by mutableStateOf("")
    var pluginCat by mutableStateOf("All")
    var pluginSort by mutableStateOf("Featured")
    var installedIds by mutableStateOf<Set<String>>(emptySet())
    var probingPlugins by mutableStateOf(false)

    fun activeTheme(): TermuxTools.TermTheme = TermuxTools.themeById(themeId)

    fun selectTheme(id: String) {
        val t = TermuxTools.themeById(id)
        themeId = t.id
        vm.store.putStr("tx_theme_id", t.id)
        sessions.forEach { it.pty.screen.ansiPalette = t.ansi }
        syncActiveSnapshot()
    }

    fun stepFontSp(delta: Int) {
        fontSp = (fontSp + delta).coerceIn(10, 18)
        vm.store.putStr("tx_font_sp", fontSp.toString())
    }

    fun selectCursorStyle(style: String) {
        if (style !in setOf("block", "underline", "bar")) return
        cursorStyle = style
        vm.store.putStr("tx_cursor", style)
        syncActiveSnapshot()
    }

    /** Single fast batch check over `/run` (~40ms) detecting which of the 50+ catalog tools are already installed. */
    fun refreshInstalledPlugins() {
        if (probingPlugins) return
        probingPlugins = true
        scope.launch {
            try {
                val bins = TermuxTools.catalog.map { it.checkBin }.filter { it.isNotBlank() && it.matches(Regex("[A-Za-z0-9._+-]+")) }.distinct()
                if (bins.isEmpty()) return@launch
                val probeCmd = "export PATH=\"\$HOME/.cargo/bin:\$HOME/go/bin:\$HOME/.local/bin:\$PATH\"; for b in ${bins.joinToString(" ")}; do command -v \"\$b\" >/dev/null 2>&1 && echo \"\$b\"; done; [ -d \"\$HOME/freellmapi\" ] && echo freellmapi || true"
                val foundBins = withContext(Dispatchers.IO) {
                    runCatching {
                        Linux.call("/run", mapOf("cmd" to probeCmd, "timeout" to 8), timeoutMs = 10_000)
                            .str("stdout").orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    }.getOrDefault(emptySet())
                }
                installedIds = TermuxTools.catalog.filter { it.checkBin in foundBins }.map { it.id }.toSet()
            } finally {
                probingPlugins = false
            }
        }
    }

    /** Installs all missing plugins in a Collection (e.g. Web Stack, Python & AI, Coding Agents) in one tap. */
    fun installCollection(col: TermuxTools.PluginCollection) {
        val items = col.pluginIds.mapNotNull { id -> TermuxTools.catalog.firstOrNull { it.id == id } }
        val missing = items.filter { it.id !in installedIds }.ifEmpty { items }
        val mergedSteps = missing.flatMap { it.install }.distinct()
        if (mergedSteps.isEmpty()) return
        val g = Guide(
            title = "${col.title} (${missing.size} tool${if (missing.size == 1) "" else "s"})",
            description = col.subtitle,
            url = "",
            steps = mergedSteps,
            usage = null,
            source = "MAGIN X Collection",
            emoji = "📦"
        )
        install(g, autoRun = false)
    }

    private var job: Job? = null
    private var statsJob: Job? = null
    @Volatile private var cur: TermuxJob? = null

    private fun activeSession(): PtySession? = sessions.getOrNull(activeSessionIdx.coerceIn(0, (sessions.size - 1).coerceAtLeast(0)))

    private fun syncActiveSnapshot() {
        val s = activeSession()
        if (s == null) {
            ptyRunning = false
            ptyTitle = "bash"
            ptyGrid = emptyList()
            ptyTick++
            return
        }
        val th = activeTheme()
        s.pty.screen.ansiPalette = th.ansi
        ptyRunning = s.running
        ptyTitle = s.title
        ptyGrid = s.pty.screen.snapshot(
            includeScrollback = true,
            renderCursor = true,
            cursorStyle = cursorStyle,
            cursorColor = th.cursor,
            cursorTextFg = th.cursorText
        )
        val ec = s.pty.screen.lastExitCode
        if (ec != 0 && ec != 130) {
            failedExitCode = ec
            if (s.lastCmd.isNotBlank()) failedCmd = s.lastCmd
        } else if (ec == 0 && installing == null && !running) {
            failedExitCode = 0
        }
        ptyTick++
    }

    fun dismissFailure() {
        failedExitCode = 0
        activeSession()?.pty?.screen?.clearExitError()
    }

    fun append(s: String) {
        val clean = TermuxTools.cleanTerminal(s.replace("\t", "  "))
        lines.add(clean.trimEnd())
        while (lines.size > 500) lines.removeAt(0)
        activeSession()?.let { sess ->
            sess.pty.screen.feed(s.replace("\n", "\r\n") + "\r\n")
            syncActiveSnapshot()
        }
    }

    private fun remember(cmd: String) {
        if (cmd.isBlank() || history.firstOrNull() == cmd) return
        history.add(0, cmd)
        while (history.size > 12) history.removeAt(history.lastIndex)
    }

    // ------------------------------------------------------------------ graphical interactive Termux sessions

    /** Ensures at least one live interactive bash PTY session is running (kept warm in background across `$` toggles). */
    fun ensureInteractiveSession() {
        ptyActive = true
        val existing = activeSession()
        if (existing != null && (existing.running || existing.job?.isActive == true)) {
            syncActiveSnapshot()
            return
        }
        if (existing != null && !existing.running) {
            startSessionLoop(existing, cmd = "", cwd = null)
            return
        }
        newSession(cmd = "", cwd = null, title = "bash")
    }

    /** Spawns a new interactive PTY tab (up to 4 background-persistent sessions). */
    fun newSession(cmd: String = "", cwd: String? = null, title: String = "") {
        if (sessions.size >= 4) {
            selectSession(sessions.lastIndex)
            if (cmd.isNotBlank()) sendInputLine(cmd)
            return
        }
        val trimmed = cmd.trim()
        if (trimmed.isNotEmpty()) {
            val d = LinuxRules.decide(trimmed)
            if (d.blocked) {
                tab = TAB_CONSOLE
                append("✖ Blocked by owner's Linux rules: ${d.reason}")
                return
            }
            remember(trimmed)
        }
        val id = nextSessionId++
        val sess = PtySession(
            id = id,
            title = title.ifBlank { trimmed.ifBlank { "bash #$id" } },
            lastCmd = trimmed
        )
        sessions.add(sess)
        activeSessionIdx = sessions.lastIndex
        tab = TAB_CONSOLE
        ptyActive = true
        if (TermuxTools.isMonitor(trimmed)) {
            showGraphs = true
            refreshGraphsLoop()
        }
        startSessionLoop(sess, trimmed, cwd)
    }

    fun selectSession(idx: Int) {
        if (idx !in sessions.indices) return
        activeSessionIdx = idx
        tab = TAB_CONSOLE
        ptyActive = true
        syncActiveSnapshot()
    }

    fun closeSession(idx: Int = activeSessionIdx) {
        val sess = sessions.getOrNull(idx) ?: return
        sess.job?.cancel()
        sess.running = false
        sessions.removeAt(idx)
        scope.launch(Dispatchers.IO) { runCatching { sess.pty.stop() } }
        if (sessions.isEmpty()) {
            activeSessionIdx = 0
            ensureInteractiveSession()
        } else {
            activeSessionIdx = activeSessionIdx.coerceIn(0, sessions.lastIndex)
            syncActiveSnapshot()
        }
    }

    private fun startSessionLoop(sess: PtySession, cmd: String, cwd: String?) {
        sess.job?.cancel()
        sess.running = true
        sess.pty.screen.clearExitError()
        failedExitCode = 0
        syncActiveSnapshot()
        statusLine = "● live · ${sess.title.take(40)}"
        sess.job = scope.launch {
            try {
                // Always start an interactive login bash shell so the session stays usable even after a command finishes;
                // if the running Termux bridge is older (< 1.1.0 without /pty/start), silently hot-upgrade it in ~500ms first,
                // and fall back to interactive line-shell mode only if a remote read-only bridge cannot be upgraded!
                withContext(Dispatchers.IO) {
                    try {
                        sess.pty.start("", cwd, allowLineFallback = false)
                    } catch (e: Exception) {
                        if ((e.message ?: "").contains("Unknown endpoint", ignoreCase = true)) {
                            statusLine = "⚡ Auto-upgrading Termux bridge to ${Linux.BRIDGE_VERSION}…"
                            vm.linux.hotUpgradeTermuxBridge()
                            sess.pty.start("", cwd, allowLineFallback = true)
                        } else {
                            sess.pty.start("", cwd, allowLineFallback = true)
                        }
                    }
                    if (cmd.isNotBlank()) {
                        sess.lastCmd = cmd
                        delay(120)
                        sess.pty.send("$cmd\r")
                    }
                }
                statusLine = "● live · ${sess.title.take(40)}"
                refreshInstalledPlugins()
                syncActiveSnapshot()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    delay(180)
                    val alive = withContext(Dispatchers.IO) { sess.pty.poll() }
                    if (sess === activeSession()) syncActiveSnapshot()
                    if (!alive) break
                }
                val ex = sess.pty.exit ?: 0
                if (ex != 0 && ex != 130) {
                    failedExitCode = ex
                    if (sess.lastCmd.isNotBlank()) failedCmd = sess.lastCmd
                }
                statusLine = if (ex == 0) "✓ exited (0)" else "✖ exited ($ex)"
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message ?: "Termux bridge offline — open Termux once or check Linux bridge"
                sess.pty.screen.feed("\r\n\u001B[31m✖ $msg\u001B[0m\r\n")
                statusLine = "✖ $msg"
            } finally {
                sess.running = false
                if (sess === activeSession()) syncActiveSnapshot()
            }
        }
    }

    /** Opens or sends [cmd] into the live Graphical Termux session without killing existing shells unless needed. */
    fun openInteractive(cmd: String = "", cwd: String? = null, title: String = "") {
        val trimmed = cmd.trim()
        tab = TAB_CONSOLE
        ptyActive = true
        if (trimmed.isEmpty()) {
            ensureInteractiveSession()
            return
        }
        val d = LinuxRules.decide(trimmed)
        if (d.blocked) {
            ensureInteractiveSession()
            append("✖ Blocked by owner's Linux rules: ${d.reason}")
            return
        }
        remember(trimmed)
        val curSess = activeSession()
        if (curSess != null && curSess.running) {
            curSess.lastCmd = trimmed
            if (title.isNotBlank()) curSess.title = title
            curSess.pty.screen.clearExitError()
            failedExitCode = 0
            val runLine = if (!cwd.isNullOrBlank()) "cd ${TermuxTools.shellQuote(cwd)} && $trimmed" else trimmed
            if (TermuxTools.isMonitor(trimmed)) {
                showGraphs = true
                refreshGraphsLoop()
            }
            sendKey("$runLine\r")
        } else {
            newSession(cmd = trimmed, cwd = cwd, title = title)
        }
    }

    fun toggleGraphs() {
        showGraphs = !showGraphs
        refreshGraphsLoop()
    }

    fun refreshGraphsOnce() {
        scope.launch {
            val snap = withContext(Dispatchers.IO) { runCatching { TermuxStats.fetch() }.getOrNull() }
            if (snap != null) stats = snap
        }
    }

    private fun refreshGraphsLoop() {
        statsJob?.cancel()
        if (!showGraphs) return
        statsJob = scope.launch {
            while (showGraphs && (ptyActive || tab == TAB_CONSOLE)) {
                val snap = withContext(Dispatchers.IO) { runCatching { TermuxStats.fetch() }.getOrNull() }
                if (snap != null) stats = snap
                delay(2_000)
            }
        }
    }

    /** Resizes the live PTY grid dynamically to match the phone's screen columns & rows. */
    fun resizePty(cols: Int, rows: Int) {
        val c = cols.coerceIn(36, 180)
        val r = rows.coerceIn(12, 75)
        val sess = activeSession() ?: return
        if (sess.pty.screen.cols == c && sess.pty.screen.rows == r) return
        scope.launch(Dispatchers.IO) {
            runCatching { sess.pty.resize(c, r) }
            withContext(Dispatchers.Main) { syncActiveSnapshot() }
        }
    }

    /** Sends raw character(s) or Termux extra-key token (`ESC`, `TAB`, `UP`, `F2`, `BKSP`, etc.) straight to the active PTY. */
    fun sendKey(rawKey: String) {
        var sess = activeSession()
        if (sess == null || !sess.running) {
            ensureInteractiveSession()
            sess = activeSession() ?: return
        }
        val seq = when (rawKey) {
            "ESC" -> "\u001B"
            "TAB" -> "\t"
            "ENTER" -> "\r"
            "BKSP" -> "\u007F"
            "DEL" -> "\u001B[3~"
            "UP" -> if (fnArmed) { fnArmed = false; "\u001B[5~" } else "\u001B[A"
            "DOWN" -> if (fnArmed) { fnArmed = false; "\u001B[6~" } else "\u001B[B"
            "RIGHT" -> if (fnArmed) { fnArmed = false; "\u001B[F" } else "\u001B[C"
            "LEFT" -> if (fnArmed) { fnArmed = false; "\u001B[H" } else "\u001B[D"
            "HOME" -> "\u001B[H"
            "END" -> "\u001B[F"
            "PGUP" -> "\u001B[5~"
            "PGDN" -> "\u001B[6~"
            "F1" -> "\u001BOP"
            "F2" -> "\u001BOQ"
            "F3" -> "\u001BOR"
            "F4" -> "\u001BOS"
            "CTRL_C" -> { sess.pty.screen.clearExitError(); failedExitCode = 0; "\u0003" }
            "CTRL_D" -> "\u0004"
            "CTRL_Z" -> "\u001A"
            "CTRL_L" -> "\u000C"
            else -> {
                var out = rawKey
                if (fnArmed && out.length == 1 && out[0] in '1'..'9') {
                    fnArmed = false
                    out = when (out[0]) {
                        '1' -> "\u001BOP"
                        '2' -> "\u001BOQ"
                        '3' -> "\u001BOR"
                        '4' -> "\u001BOS"
                        '5' -> "\u001B[15~"
                        '6' -> "\u001B[17~"
                        '7' -> "\u001B[18~"
                        '8' -> "\u001B[19~"
                        else -> "\u001B[20~"
                    }
                } else {
                    if (ctrlArmed && out.length == 1) {
                        val ch = out[0].uppercaseChar()
                        if (ch == 'C') { sess.pty.screen.clearExitError(); failedExitCode = 0 }
                        if (ch in '@'..'_') out = (ch.code - 64).toChar().toString()
                        ctrlArmed = false
                    }
                    if (altArmed) {
                        out = "\u001B$out"
                        altArmed = false
                    }
                }
                out
            }
        }
        // Track user's typed command line locally so if the command exits non-zero, the Diagnose button knows what ran!
        for (ch in seq) {
            when (ch) {
                '\r', '\n' -> {
                    val line = sess.typedBuf.toString().trim()
                    if (line.isNotEmpty()) {
                        sess.lastCmd = line
                        remember(line)
                    }
                    sess.typedBuf.clear()
                    sess.pty.screen.clearExitError()
                    failedExitCode = 0
                }
                '\u007F', '\b' -> {
                    if (sess.typedBuf.isNotEmpty()) sess.typedBuf.deleteCharAt(sess.typedBuf.length - 1)
                }
                '\u0003', '\u0015' -> sess.typedBuf.clear()
                else -> if (ch >= ' ' && seq.length <= 64 && !seq.startsWith("\u001B")) {
                    sess.typedBuf.append(ch)
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            runCatching {
                sess.pty.send(seq)
                delay(45)
                sess.pty.poll()
            }
            withContext(Dispatchers.Main) {
                if (sess === activeSession()) syncActiveSnapshot()
            }
        }
    }

    /** Pastes clipboard text cleanly into the active PTY (without auto-executing unless text contains newline). */
    fun pasteText(clip: String) {
        if (clip.isEmpty()) return
        val normalized = clip.replace("\r\n", "\r").replace('\n', '\r')
        sendKey(normalized)
    }

    /** Sends a typed input line into the active PTY (or launches a session if none is active). */
    fun sendInputLine(line: String) {
        val sess = activeSession()
        if (sess != null && sess.running) {
            sendKey("$line\r")
        } else {
            openInteractive(line)
        }
    }

    fun closeInteractive() {
        // Keep sessions alive when untoggling `$`; only explicit session close kills a PTY.
        ctrlArmed = false
        altArmed = false
        fnArmed = false
    }

    // ------------------------------------------------------------------ run

    /** Runs one command: full-screen TUIs / monitors open straight in the graphical Termux view; plain commands stream. */
    fun run(raw: String) {
        val cmd = raw.trim().replace(Regex("\\s+"), " ")
        if (cmd.isEmpty() || running || installing != null) return
        if (TermuxTools.isTui(cmd) || ptyActive) {
            openInteractive(cmd)
            return
        }
        val d = LinuxRules.decide(cmd)
        if (d.blocked) { append("✖ Blocked by the owner's Linux rules: ${d.reason}"); return }
        remember(cmd)
        tab = TAB_CONSOLE
        running = true
        statusLine = "● starting…"
        job?.cancel()
        job = scope.launch {
            stream(cmd)
            running = false
            job = null
        }
    }

    /** Stops the running command (sends SIGINT ^C to active PTY and stops any background install job). */
    fun stop() {
        val j = cur
        job?.cancel()
        job = null
        running = false
        installing = null
        if (statusLine.startsWith("●")) statusLine = "■ stopped"
        if (j != null) scope.launch(Dispatchers.IO) { j.stop() }
        if (activeSession()?.running == true) sendKey("CTRL_C")
    }

    /** One command: start, then poll the bridge every 0.7 s, streaming new lines. Returns the exit code. */
    private suspend fun stream(cmd: String, cwd: String? = null): Int? {
        val j = TermuxJob(cmd, color = true, cwd = cwd)
        cur = j
        append("$ $cmd")
        val t0 = System.currentTimeMillis()
        try {
            withContext(Dispatchers.IO) { j.start() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            cur = null
            val m = e.message ?: "the Linux didn't answer"
            append("✖ $m")
            statusLine = "✖ $m"
            return null
        }
        while (true) {
            currentCoroutineContext().ensureActive()
            delay(700)
            val still = try {
                withContext(Dispatchers.IO) { j.poll { ls -> ls.forEach { append(it) } } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = e.message ?: "lost the Linux"
                append("✖ $m"); statusLine = "✖ $m"; cur = null; return null
            }
            if (!still) break
            val secs = ((System.currentTimeMillis() - t0) / 1000L).toString()
            statusLine = "● running ${secs} s · ${cmd.take(48)}"
            if (System.currentTimeMillis() - t0 > MAX_MS) {
                withContext(Dispatchers.IO) { j.stop() }
                append("… stopped: 15 minute limit")
                statusLine = "■ stopped at the 15 minute limit"
                cur = null
                return null
            }
        }
        cur = null
        val e = j.exit
        val s = "%.1f".format((System.currentTimeMillis() - t0) / 1000.0)
        val line = when (e) {
            0 -> "✓ done · $s s"
            null -> "■ stopped"
            else -> "✖ exit $e · $s s"
        }
        append(line)
        statusLine = line
        return e
    }

    // ------------------------------------------------------------------ search the web

    /** Search box: built-in matches instantly, then web pages (any site) become Install / Run cards. */
    fun find(qRaw: String) {
        val q = qRaw.trim()
        if (q.isEmpty() || searching) return
        results.clear()
        searchNote = ""
        tab = TAB_SEARCH
        TermuxTools.searchCatalog(q).forEach { results.add(it) }
        val isUrl = q.startsWith("http://") || q.startsWith("https://")
        searching = true
        scope.launch {
            var added = 0
            try {
                val urls: List<String> = if (isUrl) {
                    searchNote = "Reading the page…"
                    listOf(q)
                } else {
                    val hits = WebSearch.search("$q termux commands").filter { s ->
                        val h = TermuxTools.host(s.url)
                        s.url.startsWith("http") && h != "tavily.com" && !h.endsWith("wikipedia.org") && h != "duckduckgo.com"
                    }.take(4)
                    if (hits.isEmpty()) searchNote = "Nothing found on the web — try other words, or paste a link."
                    hits.map { it.url }
                }
                val pages = coroutineScope { urls.map { u -> async(Dispatchers.IO) { fetchGuide(u) } }.awaitAll().filterNotNull() }
                for (g in pages) {
                    if (results.any { it.title == g.title && it.url == g.url } || added >= 6) continue
                    results.add(g)
                    added++
                    if (!isUrl) searchNote = "Found ${results.size} guides…"
                }
                if (!isUrl && added == 0 && searchNote.isBlank()) searchNote = "No ready-made commands on those pages — try other words or paste a link."
            } catch (e: Exception) {
                searchNote = "Web search failed (${e.message ?: "offline"}) — the built-in tools below still work."
            }
            searching = false
        }
    }

    /** Fetches one page and pulls the commands out (HTML, or the free r.jina.ai reader for JavaScript pages). */
    private fun fetchGuide(url: String): Guide? {
        val u = url.trim().trimEnd('/')
        val r = runCatching {
            Net.request(u, headers = mapOf("User-Agent" to UA, "Accept" to "text/html,application/xhtml+xml,*/*"), timeoutMs = 25_000, maxBytes = 1_500_000)
        }.getOrNull() ?: return null
        if (r.ok) {
            val body = r.body
            if (body != null) {
                val g = if (body.trimStart().startsWith("<")) TermuxTools.fromHtml(body, u) else TermuxTools.fromText(body, u)
                if (g != null) return g
            }
        }
        val j = runCatching { Net.request("https://r.jina.ai/$u", headers = mapOf("Accept" to "text/plain"), timeoutMs = 25_000, maxBytes = 1_200_000) }.getOrNull() ?: return null
        return if (j.ok) TermuxTools.fromText(j.body ?: "", u) else null
    }

    // ------------------------------------------------------------------ install from a card

    /** Installs a guide: every step runs in order in a persistent cwd, then auto-launches the tool in the Graphical Termux UI. */
    fun install(g: Guide, autoRun: Boolean = true) {
        if (running || installing != null || g.steps.isEmpty()) return
        ensureInteractiveSession()
        tab = TAB_CONSOLE
        installing = g.title
        installStep = 0
        failedExitCode = 0
        val n = g.steps.size
        append("📦 ${g.emoji} ${g.title} — $n step${if (n == 1) "" else "s"}${if (g.source.isNotBlank() && g.source != "web") " · ${g.source}" else ""}")
        job?.cancel()
        job = scope.launch {
            var exit: Int? = 0
            var workDir: String? = null
            var failedStep = ""
            for ((i, step) in g.steps.withIndex()) {
                ensureActive()
                val d = LinuxRules.decide(step)
                if (d.blocked) { append("✖ Step ${i + 1} is blocked by the owner's rules: ${d.reason}"); exit = null; break }
                installStep = i + 1
                installNote = "Step ${i + 1}/$n · ${step.take(70)}"
                val prepared = TermuxTools.prepareStep(step)
                remember(step)
                exit = stream(prepared, cwd = workDir)
                if (exit != 0) { failedStep = step; break }
                workDir = TermuxTools.stepChdir(step, workDir)
                delay(250)
            }
            installing = null
            installNote = when {
                exit == null -> "stopped"
                exit == 0 && g.usage != null -> "Installed ✓ — launching ${g.usage}…"
                exit == 0 -> "Installed ✓"
                else -> "Step failed — tap Diagnose with AI"
            }
            job = null
            refreshInstalledPlugins()
            if (exit == 0 && g.usage != null) {
                append("✅ Installed ${g.title}. Opening ${g.usage} in Termux terminal…")
                if (autoRun) {
                    delay(350)
                    openInteractive(cmd = g.usage, cwd = workDir, title = "${g.title} · ${g.usage}")
                }
            } else if (exit != null && exit != 0 && failedStep.isNotBlank()) {
                failedExitCode = exit
                failedCmd = failedStep
                append("✖ Failed (exit $exit): $failedStep")
            }
        }
    }

    /** Sends a failed command + exit code + terminal tail to MAGIN X AI and switches cleanly out of Termux mode. */
    fun askFix() {
        val code = failedExitCode
        val sess = activeSession()
        val cmd = failedCmd.ifBlank { sess?.lastCmd.orEmpty() }.ifBlank { history.firstOrNull().orEmpty() }.ifBlank { "(last terminal command)" }
        val screenTail = sess?.pty?.screen?.plainText()
            ?.lines()
            ?.filter { it.isNotBlank() }
            ?.takeLast(24)
            ?.joinToString("\n")
            .orEmpty()
        val logTail = lines.takeLast(14).joinToString("\n")
        val tail = (if (screenTail.isNotBlank()) screenTail else logTail).takeLast(1400)
        dismissFailure()
        vm.setTermuxModePref(false)
        vm.send(
            "This command failed in my Termux terminal${if (code != 0) " (exit $code)" else ""}:\n" +
                "`\$ $cmd`\n\n```\n$tail\n```\n" +
                "Diagnose exactly why it failed on Android Termux, explain the fix clearly, and give the best working Termux command or alternative."
        )
    }

    // ------------------------------------------------------------------ phone control (adb over wireless debugging)

    var phoneStatus by mutableStateOf("")
    var adbOk by mutableStateOf(false)
    var kbOk by mutableStateOf(false)
    /** adb connected and the agent server connected: the AI can see and act on the phone. */
    var phoneReady by mutableStateOf(false)
    var phonePort by mutableStateOf("")
    var pairPort by mutableStateOf("")
    var pairCode by mutableStateOf("")
    var phoneBusy by mutableStateOf(false)
    /** The in-app Agent Service (fast path): Android's accessibility toggle, checked on the spot. */
    var agentOn by mutableStateOf(false)
    /** Speed Lab output: the same ops timed on every path (adb vs the Agent Service). */
    var speedResult by mutableStateOf("")
    var speedBusy by mutableStateOf(false)

    private fun phoneSet(s: String) { phoneStatus = s }

    /** Quick status: adb connected? helper keyboard installed? */
    fun phoneCheck() {
        if (phoneBusy) return
        agentOn = com.absolute.maginx.agent.AgentService.live != null
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val l = Linux.ensure()
                    val d = Linux.call("/run", mapOf("cmd" to "adb devices", "timeout" to 15), timeoutMs = 25_000, l = l)
                    adbOk = PhoneSetup.devices(d.str("stdout").orEmpty()) > 0
                    val ime = Linux.call("/run", mapOf("cmd" to "ime list -s", "timeout" to 15), timeoutMs = 25_000, l = l)
                    kbOk = PhoneSetup.hasKeyboard(ime.str("stdout").orEmpty())
                    // The toggle flipped off again (ROM dropped the service after an update/close)? With adb up,
                    // quietly re-enable the service AND clear the restriction, so it sticks.
                    if (adbOk && !agentOn) runCatching {
                        Linux.call("/run", mapOf("cmd" to PhoneSetup.agentHealScript(), "timeout" to 20), timeoutMs = 30_000, l = l)
                    }
                    phoneReady = adbOk
                    phoneSet(
                        when {
                            adbOk && agentOn -> "Connected · fast agent ON · tell MAGIN X a task in the chat"
                            adbOk && kbOk -> "Connected · typing ready · enable the Agent Service below for full speed"
                            adbOk -> "Connected · install the typing keyboard for full control"
                            else -> "Not connected — install, pair and connect below"
                        }
                    )
                } catch (e: Exception) {
                    adbOk = false
                    phoneReady = false
                    phoneSet("Needs the Linux running (${(e.message ?: "no connection").take(50)})")
                }
            }
        }
    }

    /** The Agent Service toggle flipped off again (Android re-locks it after every app update): clear the
     * restricted-settings flag over the adb link, so the toggle sticks — the ashell command, in-app. */
    fun phoneAgentFix() {
        if (phoneBusy || speedBusy) return
        tab = TAB_CONSOLE
        append("$ ${PhoneSetup.restrictFixScript()}")
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val l = Linux.ensure()
                    val d = Linux.call("/run", mapOf("cmd" to "adb devices", "timeout" to 15), timeoutMs = 25_000, l = l)
                    if (PhoneSetup.devices(d.str("stdout").orEmpty()) == 0) {
                        append("✖ adb isn't connected — tap Connect first (the fix rides the wireless-debugging link)")
                    } else {
                        val fix = Linux.call("/run", mapOf("cmd" to PhoneSetup.agentHealScript(), "timeout" to 20), timeoutMs = 30_000, l = l)
                        val out = fix.str("stdout").orEmpty()
                        append(out.take(600).ifBlank { "(no output)" })
                        val restriction = PhoneSetup.restrictOk(out)
                        val service = PhoneSetup.a11yOk(out)
                        when {
                            restriction && service -> {
                                append("✓ healed — the Agent Service is enabled and the restriction cleared (flip it once if the toggle still shows off)")
                                vm.toast = "Fast lane healed"
                            }
                            restriction -> {
                                append("✓ restriction cleared — flip the Agent Service toggle now (it stays on)")
                                vm.toast = "Cleared — now flip the toggle"
                            }
                            else -> append("⚠ Android refused (output above). Last resort: install any MAGIN X build with adb install — that clears it for good.")
                        }
                    }
                } catch (e: Exception) {
                    append("✖ ${(e.message ?: "failed").take(120)}")
                }
            }
            agentOn = com.absolute.maginx.agent.AgentService.live != null
        }
    }

    /** Speed Lab: the SAME operations timed on every path (no side effects), straight into the console. */
    fun phoneSpeedTest() {
        if (speedBusy || phoneBusy) return
        tab = TAB_CONSOLE
        speedBusy = true
        speedResult = ""
        append("$ python ~/.maginx/phone-mcp.py --bench")
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val r = Linux.call("/run", mapOf("cmd" to "python ~/.maginx/phone-mcp.py --bench", "timeout" to 60), timeoutMs = 90_000)
                    val out = r.str("stdout").orEmpty().trim()
                    speedResult = out.ifBlank { "(no output — run Install everything + Connect first)" }
                    append(speedResult.take(900))
                } catch (e: Exception) {
                    speedResult = "✖ Speed test failed: ${(e.message ?: "").take(120)}"
                    append(speedResult)
                }
            }
            speedBusy = false
            agentOn = com.absolute.maginx.agent.AgentService.live != null
        }
    }

    /** One-tap setup: adb + python in Termux, the agent server written, keyboard APK after. */
    fun phoneInstallAll() {
        if (running || installing != null || phoneBusy) return
        tab = TAB_CONSOLE
        installing = "Phone control"
        phoneBusy = true
        append("📱 Phone control — installing adb, python and the agent server")
        job?.cancel()
        job = scope.launch {
            var exit = stream("pkg install -y python android-tools")
            if (exit == 0) {
                try {
                    withContext(Dispatchers.IO) {
                        Linux.call("/write", mapOf("path" to PhoneSetup.SERVER_PATH, "content" to vm.phoneServerAsset()), timeoutMs = 40_000)
                    }
                    append("✓ agent server written to ~/.maginx/phone-mcp.py")
                } catch (e: Exception) {
                    append("✖ ${e.message}")
                    exit = null
                }
            }
            installing = null
            phoneBusy = false
            installNote = if (exit == 0) "Next: Developer options → Wireless debugging → Pair device with pairing code"
                else if (exit == null) "stopped" else "The adb install failed — ask MAGIN X for another way"
            phoneCheck()
            job = null
        }
    }

    /** Pairs once, with the code from Developer options → Wireless debugging → "Pair device with pairing code". */
    fun phonePair() {
        val port = PhoneSetup.cleanPort(pairPort)
        val code = pairCode.trim().replace(" ", "")
        if (running || installing != null || phoneBusy) return
        if (port.length < 4 || code.length < 6) {
            tab = TAB_CONSOLE
            append("✖ Pairing needs the pairing port AND the 6-digit code from \"Pair device with pairing code\"")
            return
        }
        tab = TAB_CONSOLE
        phoneBusy = true
        statusLine = "● pairing…"
        job?.cancel()
        job = scope.launch {
            try {
                val o = withContext(Dispatchers.IO) {
                    Linux.call("/run", mapOf("cmd" to PhoneSetup.pairScript(port, code), "timeout" to 20), timeoutMs = 30_000)
                }
                val out = o.str("stdout").orEmpty()
                val good = PhoneSetup.pairOk(out)
                append(if (good) "✓ paired — now tap Connect" else out.ifBlank { "Pairing didn't succeed — check the code and port, try again" })
                statusLine = if (good) "✓ paired" else "✖ pairing failed"
            } catch (e: Exception) {
                append("✖ ${e.message}")
                statusLine = "✖ pairing failed"
            }
            phoneBusy = false
            phoneCheck()
            job = null
        }
    }

    /** Connects to the phone, switches the typing keyboard on and starts the agent server (the AI's tools). */
    fun phoneConnect() {
        val port = PhoneSetup.cleanPort(phonePort)
        if (running || installing != null || phoneBusy) return
        if (port.length < 4) {
            tab = TAB_CONSOLE
            append("✖ Type the MAIN port from Developer options → Wireless debugging (e.g. 43517), not the pairing port")
            return
        }
        tab = TAB_CONSOLE
        phoneBusy = true
        statusLine = "● connecting…"
        job?.cancel()
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Linux.call("/write", mapOf("path" to PhoneSetup.PORT_FILE, "content" to PhoneSetup.confJson(port.toInt(), vm.agentKey())), timeoutMs = 30_000)
                    val c = Linux.call("/run", mapOf("cmd" to PhoneSetup.connectScript(port), "timeout" to 20), timeoutMs = 30_000)
                    val out = c.str("stdout").orEmpty()
                    append("$ adb connect 127.0.0.1:$port")
                    append(out.ifBlank { "(no output)" })
                    if (PhoneSetup.connectOk(out)) {
                        // The Agent Service toggle "keeps turning off" while Android's restricted-settings flag is
                        // denied (every in-app update re-locks it). adb (shell uid) may clear it — do it now, so the
                        // toggle sticks without any ashell.
                        runCatching {
                            val fix = Linux.call("/run", mapOf("cmd" to PhoneSetup.agentHealScript(), "timeout" to 20), timeoutMs = 30_000)
                            val out = fix.str("stdout").orEmpty()
                            append(if (PhoneSetup.restrictOk(out) && PhoneSetup.a11yOk(out))
                                "✓ fast lane healed — restriction cleared and the Agent Service is enabled (it sticks now)"
                            else "⚠ couldn't fully heal the fast lane (Android refused part of it) — tap \"Fix: keep the toggle on\" for details")
                        }
                        val ime = Linux.call("/run", mapOf("cmd" to PhoneSetup.enableKeyboardScript(), "timeout" to 20), timeoutMs = 30_000)
                        kbOk = ime.str("stdout").orEmpty().contains("MX_KB_ON")
                        if (!kbOk) append("⚠ the typing keyboard isn't on yet — tap \"Install typing keyboard\", then Connect again")
                        Linux.call("/mcp/start", mapOf("name" to PhoneSetup.MCP_NAME, "command" to PhoneSetup.SERVER_CMD), timeoutMs = 40_000)
                        append("✓ agent server started — connecting it to MAGIN X…")
                        val msg = vm.addLinuxMcp(PhoneSetup.MCP_NAME, PhoneSetup.SERVER_CMD)
                        append(msg.take(220))
                        adbOk = true
                        phoneReady = true
                        statusLine = "✓ phone connected — tell MAGIN X a task in the chat"
                    } else {
                        statusLine = "✖ couldn't connect — check the port"
                        append("tip: the port changes whenever wireless debugging turns off — copy the current one")
                    }
                }
            } catch (e: Exception) {
                append("✖ ${e.message}")
                statusLine = "✖ ${(e.message ?: "connect failed").take(60)}"
            }
            phoneBusy = false
            phoneCheck()
            job = null
        }
    }

    /** Downloads ADBKeyBoard (free, open source) and opens Android's installer — one tap. */
    fun phoneInstallKeyboard() {
        if (running || installing != null || phoneBusy) return
        tab = TAB_CONSOLE
        phoneBusy = true
        statusLine = "● downloading the typing keyboard…"
        append("⌨ downloading ADBKeyBoard (free, open source)…")
        job?.cancel()
        job = scope.launch {
            try {
                val f = withContext(Dispatchers.IO) { vm.keyboardApkDownload() }
                vm.installApk(f)
                append("📲 Android is opening the installer — tap Install, then Connect again")
                statusLine = "✓ keyboard downloaded"
                installNote = "After installing, tap Connect (it switches the keyboard on)"
            } catch (e: Exception) {
                append("✖ ${e.message}")
                statusLine = "✖ keyboard download failed"
            }
            phoneBusy = false
            phoneCheck()
            job = null
        }
    }

    /** The big red brake: stops the agent server and disconnects adb — nothing controls the phone after this. */
    fun phoneStop() {
        job?.cancel()
        job = null
        running = false
        installing = null
        cur = null
        statusLine = "■ phone control stopped"
        append("■ STOP — stopping the agent server and disconnecting adb")
        phoneReady = false
        adbOk = false
        scope.launch(Dispatchers.IO) {
            runCatching {
                Linux.call("/run", mapOf("cmd" to "pkill -f 'phone-mcp[.]py'; adb disconnect", "timeout" to 15), timeoutMs = 25_000)
            }
        }
    }
}
