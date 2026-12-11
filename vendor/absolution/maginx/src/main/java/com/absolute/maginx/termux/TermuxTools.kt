package com.absolute.maginx.termux

/**
 * The /termux console's brains (pure Kotlin, unit-tested): the built-in catalog of AI CLIs, Termux packages and
 * monitors, plus the extractor that turns any web page (a tools.termuxcommands.com guide, a GitHub README, any
 * tutorial) into a [Guide] with ready install steps. The console shows the description, the user picks, MAGIN X
 * runs the commands — streaming.
 */
data class Guide(
    val title: String,
    val description: String,
    val url: String,
    /** Commands to run in order (install steps). */
    val steps: List<String>,
    /** The command to run once it's installed (btm, nmap, npm run dev…). */
    val usage: String? = null,
    /** Where it came from ("tools.termuxcommands.com", "built into MAGIN X"). */
    val source: String,
    val emoji: String = "🧰"
)

object TermuxTools {
    const val SITE = "https://tools.termuxcommands.com"

    // ------------------------------------------------------------------ terminal visuals for chat

    /** Programs that draw a full-screen TUI: their raw capture is control-code soup in the chat. */
    private val TUI = setOf("htop", "top", "btop", "atop", "btm", "glances", "vim", "vi", "nvim", "nano", "less", "more", "watch", "iftop", "nethogs", "jnethack")
    private val MONITORS_CMD = setOf("htop", "top", "btop", "atop", "btm", "glances")

    private fun firstWord(cmd: String): String =
        cmd.trim().split(Regex("\\s+")).firstOrNull()?.lowercase()?.trimStart('.', '/')?.substringBefore('.').orEmpty()

    /** True when [cmd] launches a full-screen program (htop, vim, less...). */
    fun isTui(cmd: String): Boolean = firstWord(cmd) in TUI

    /** True when [cmd] is a live system resource monitor (htop, top, btop, atop). */
    fun isMonitor(cmd: String): Boolean = firstWord(cmd) in MONITORS_CMD

    /** Safely quotes a path or token for POSIX sh/bash. */
    fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /**
     * Makes a catalog/guide install step resilient when re-run:
     *  - `git clone <url> [dir]` pulls instead of failing with exit 128 when `<dir>` is already cloned.
     */
    fun prepareStep(step: String): String {
        val trimmed = step.trim()
        val m = Regex("^git\\s+clone\\s+(?:--depth[= ]\\d+\\s+)?(https?://\\S+?)(?:\\.git)?(?:\\s+([A-Za-z0-9._-]+))?$").find(trimmed)
        if (m != null) {
            val url = m.groupValues[1]
            val dir = m.groupValues[2].ifBlank { url.trimEnd('/').substringAfterLast('/').removeSuffix(".git") }
            if (dir.isNotBlank() && !dir.contains('/')) {
                return "if [ -d \"$dir/.git\" ]; then echo \"↻ $dir already cloned — updating…\"; (cd \"$dir\" && git pull --ff-only || true); " +
                    "elif [ -d \"$dir\" ]; then echo \"↻ using existing folder $dir\"; " +
                    "else $trimmed; fi"
            }
        }
        return trimmed
    }

    /** Extracts a trailing or standalone `cd <dir>` target from [step] so multi-step installs keep working dir. */
    fun stepChdir(step: String, currentDir: String?): String? {
        val m = Regex("(?:^|&&|;)\\s*cd\\s+([A-Za-z0-9._/-]+)\\s*(?:$|&&|;)").find(step) ?: return currentDir
        val target = m.groupValues[1].trim()
        if (target.isEmpty() || target == ".") return currentDir
        if (target.startsWith("/") || target.startsWith("~")) return target
        return if (currentDir.isNullOrBlank()) target else "${currentDir.trimEnd('/')}/$target"
    }

    // ------------------------------------------------------------------ 2D VT100/ANSI screen emulator (for graphical Termux UI)

    data class Cell(
        val ch: Char = ' ',
        val fg: Int = 0,
        val bg: Int = 0,
        val bold: Boolean = false,
        val underline: Boolean = false
    )

    data class TermTheme(
        val id: String,
        val name: String,
        val subtitle: String,
        val bg: Int,
        val fg: Int,
        val cursor: Int,
        val cursorText: Int,
        val ansi: IntArray
    )

    val TERM_THEMES: List<TermTheme> = listOf(
        TermTheme(
            "oled_black", "OLED Pure Black", "Default #000000 edge-to-edge contrast",
            0xFF000000.toInt(), 0xFFE6EDF3.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt(),
            intArrayOf(
                0xFF1E222A.toInt(), 0xFFFF6B6B.toInt(), 0xFF5AF78E.toInt(), 0xFFF3F99D.toInt(),
                0xFF6C9EF8.toInt(), 0xFFFF7AC6.toInt(), 0xFF5AC8FA.toInt(), 0xFFE6EDF3.toInt(),
                0xFF6E7681.toInt(), 0xFFFF7B72.toInt(), 0xFF7EE787.toInt(), 0xFFFFEA7F.toInt(),
                0xFF79C0FF.toInt(), 0xFFD2A8FF.toInt(), 0xFF76E4EA.toInt(), 0xFFFFFFFF.toInt()
            )
        ),
        TermTheme(
            "tokyo_night", "Tokyo Night", "Deep indigo neon hacker palette",
            0xFF1A1B26.toInt(), 0xFFC0CAF5.toInt(), 0xFF7AA2F7.toInt(), 0xFF1A1B26.toInt(),
            intArrayOf(
                0xFF15161E.toInt(), 0xFFF7768E.toInt(), 0xFF9ECE6A.toInt(), 0xFFE0AF68.toInt(),
                0xFF7AA2F7.toInt(), 0xFFBB9AF7.toInt(), 0xFF7DCFFF.toInt(), 0xFFA9B1D6.toInt(),
                0xFF414868.toInt(), 0xFFF7768E.toInt(), 0xFF9ECE6A.toInt(), 0xFFE0AF68.toInt(),
                0xFF7AA2F7.toInt(), 0xFFBB9AF7.toInt(), 0xFF7DCFFF.toInt(), 0xFFC0CAF5.toInt()
            )
        ),
        TermTheme(
            "catppuccin", "Catppuccin Mocha", "Warm pastel dark velvet",
            0xFF1E1E2E.toInt(), 0xFFCDD6F4.toInt(), 0xFFF5E0DC.toInt(), 0xFF1E1E2E.toInt(),
            intArrayOf(
                0xFF45475A.toInt(), 0xFFF38BA8.toInt(), 0xFFA6E3A1.toInt(), 0xFFF9E2AF.toInt(),
                0xFF89B4FA.toInt(), 0xFFF5C2E7.toInt(), 0xFF94E2D5.toInt(), 0xFFBAC2DE.toInt(),
                0xFF585B70.toInt(), 0xFFF38BA8.toInt(), 0xFFA6E3A1.toInt(), 0xFFF9E2AF.toInt(),
                0xFF89B4FA.toInt(), 0xFFCBA6F7.toInt(), 0xFF94E2D5.toInt(), 0xFFA6ADC8.toInt()
            )
        ),
        TermTheme(
            "dracula", "Dracula", "Classic vampire purple & electric pink",
            0xFF282A36.toInt(), 0xFFF8F8F2.toInt(), 0xFFFF79C6.toInt(), 0xFF282A36.toInt(),
            intArrayOf(
                0xFF21222C.toInt(), 0xFFFF5555.toInt(), 0xFF50FA7B.toInt(), 0xFFF1FA8C.toInt(),
                0xFFBD93F9.toInt(), 0xFFFF79C6.toInt(), 0xFF8BE9FD.toInt(), 0xFFF8F8F2.toInt(),
                0xFF6272A4.toInt(), 0xFFFF6E6E.toInt(), 0xFF69FF94.toInt(), 0xFFFFFFA5.toInt(),
                0xFFD6ACFF.toInt(), 0xFFFF92DF.toInt(), 0xFFA4FFFF.toInt(), 0xFFFFFFFF.toInt()
            )
        ),
        TermTheme(
            "gruvbox", "Gruvbox Dark", "Retro warm earthy amber & olive",
            0xFF1D2021.toInt(), 0xFFEBDBB2.toInt(), 0xFFFABD2F.toInt(), 0xFF1D2021.toInt(),
            intArrayOf(
                0xFF282828.toInt(), 0xFFCC241D.toInt(), 0xFF98971A.toInt(), 0xFFD79921.toInt(),
                0xFF458588.toInt(), 0xFFB16286.toInt(), 0xFF689D6A.toInt(), 0xFFA89984.toInt(),
                0xFF928374.toInt(), 0xFFFB4934.toInt(), 0xFFB8BB26.toInt(), 0xFFFABD2F.toInt(),
                0xFF83A598.toInt(), 0xFFD3869B.toInt(), 0xFF8EC07C.toInt(), 0xFFEBDBB2.toInt()
            )
        ),
        TermTheme(
            "nord", "Nord", "Arctic frost slate & glacier cyan",
            0xFF2E3440.toInt(), 0xFFD8DEE9.toInt(), 0xFF88C0D0.toInt(), 0xFF2E3440.toInt(),
            intArrayOf(
                0xFF3B4252.toInt(), 0xFFBF616A.toInt(), 0xFFA3BE8C.toInt(), 0xFFEBCB8B.toInt(),
                0xFF81A1C1.toInt(), 0xFFB48EAD.toInt(), 0xFF88C0D0.toInt(), 0xFFE5E9F0.toInt(),
                0xFF4C566A.toInt(), 0xFFBF616A.toInt(), 0xFFA3BE8C.toInt(), 0xFFEBCB8B.toInt(),
                0xFF81A1C1.toInt(), 0xFFB48EAD.toInt(), 0xFF8FBCBB.toInt(), 0xFFECEFF4.toInt()
            )
        ),
        TermTheme(
            "solarized", "Solarized Dark", "Precision lab teal & low-strain contrast",
            0xFF002B36.toInt(), 0xFF93A1A1.toInt(), 0xFF2AA198.toInt(), 0xFF002B36.toInt(),
            intArrayOf(
                0xFF073642.toInt(), 0xFFDC322F.toInt(), 0xFF859900.toInt(), 0xFFB58900.toInt(),
                0xFF268BD2.toInt(), 0xFFD33682.toInt(), 0xFF2AA198.toInt(), 0xFFEEE8D5.toInt(),
                0xFF586E75.toInt(), 0xFFCB4B16.toInt(), 0xFF859900.toInt(), 0xFFB58900.toInt(),
                0xFF268BD2.toInt(), 0xFF6C71C4.toInt(), 0xFF2AA198.toInt(), 0xFFFDF6E3.toInt()
            )
        ),
        TermTheme(
            "monokai", "Monokai Pro", "Charcoal studio gold, coral & lime",
            0xFF19181A.toInt(), 0xFFFCFCFA.toInt(), 0xFFFFD866.toInt(), 0xFF19181A.toInt(),
            intArrayOf(
                0xFF221F22.toInt(), 0xFFFF6188.toInt(), 0xFFA9DC76.toInt(), 0xFFFFD866.toInt(),
                0xFFFC9867.toInt(), 0xFFAB9DF2.toInt(), 0xFF78DCE8.toInt(), 0xFFFCFCFA.toInt(),
                0xFF727072.toInt(), 0xFFFF6188.toInt(), 0xFFA9DC76.toInt(), 0xFFFFD866.toInt(),
                0xFFFC9867.toInt(), 0xFFAB9DF2.toInt(), 0xFF78DCE8.toInt(), 0xFFFFFFFF.toInt()
            )
        ),
        TermTheme(
            "matrix", "Cyberpunk Matrix", "Phosphor green terminal grid on Pitch Black",
            0xFF020804.toInt(), 0xFF00FF66.toInt(), 0xFF00FF66.toInt(), 0xFF020804.toInt(),
            intArrayOf(
                0xFF051A0D.toInt(), 0xFFFF4D6D.toInt(), 0xFF00FF66.toInt(), 0xFFB8FF3B.toInt(),
                0xFF00D9FF.toInt(), 0xFF39FF14.toInt(), 0xFF00F5D4.toInt(), 0xFF99FFCC.toInt(),
                0xFF1B4332.toInt(), 0xFFFF758F.toInt(), 0xFF52FF8F.toInt(), 0xFFD9FF70.toInt(),
                0xFF5CE1E6.toInt(), 0xFF80FF72.toInt(), 0xFF64DFDF.toInt(), 0xFFE8FFF2.toInt()
            )
        ),
        TermTheme(
            "amber_crt", "Amber CRT", "1984 vintage phosphor amber monitor",
            0xFF0A0600.toInt(), 0xFFFFB000.toInt(), 0xFFFFCC00.toInt(), 0xFF0A0600.toInt(),
            intArrayOf(
                0xFF1A1000.toInt(), 0xFFFF5900.toInt(), 0xFFFFB000.toInt(), 0xFFFFD000.toInt(),
                0xFFE09F3E.toInt(), 0xFFFF9505.toInt(), 0xFFFFC300.toInt(), 0xFFFFD166.toInt(),
                0xFF664400.toInt(), 0xFFFF7733.toInt(), 0xFFFFC43D.toInt(), 0xFFFFDF6B.toInt(),
                0xFFF4A261.toInt(), 0xFFFFAA33.toInt(), 0xFFFFD60A.toInt(), 0xFFFFF3B0.toInt()
            )
        ),
        TermTheme(
            "rose_pine", "Rosé Pine", "Soho pine dusk with muted rose gold",
            0xFF191724.toInt(), 0xFFE0DEF4.toInt(), 0xFFEBBCBA.toInt(), 0xFF191724.toInt(),
            intArrayOf(
                0xFF26233A.toInt(), 0xFFEB6F92.toInt(), 0xFF31748F.toInt(), 0xFFF6C177.toInt(),
                0xFF9CCFD8.toInt(), 0xFFC4A7E7.toInt(), 0xFFEBBCBA.toInt(), 0xFFE0DEF4.toInt(),
                0xFF6E6A86.toInt(), 0xFFEB6F92.toInt(), 0xFF31748F.toInt(), 0xFFF6C177.toInt(),
                0xFF9CCFD8.toInt(), 0xFFC4A7E7.toInt(), 0xFFEBBCBA.toInt(), 0xFFFFFFFF.toInt()
            )
        ),
        TermTheme(
            "kanagawa", "Kanagawa Wave", "Hokusai midnight ink & parchment",
            0xFF1F1F28.toInt(), 0xFFDCD7BA.toInt(), 0xFF7E9CD8.toInt(), 0xFF1F1F28.toInt(),
            intArrayOf(
                0xFF090618.toInt(), 0xFFC34043.toInt(), 0xFF76946A.toInt(), 0xFFC0A36E.toInt(),
                0xFF7E9CD8.toInt(), 0xFF957FB8.toInt(), 0xFF6A9589.toInt(), 0xFFC8C093.toInt(),
                0xFF727169.toInt(), 0xFFE82424.toInt(), 0xFF98BB6C.toInt(), 0xFFE6C384.toInt(),
                0xFF7FB4CA.toInt(), 0xFF938AA9.toInt(), 0xFF7AA89F.toInt(), 0xFFDCD7BA.toInt()
            )
        )
    )

    fun themeById(id: String): TermTheme = TERM_THEMES.firstOrNull { it.id == id } ?: TERM_THEMES.first()

    private val ANSI16 = TERM_THEMES.first().ansi

    fun xtermColor(idx: Int, ansi: IntArray = ANSI16): Int {
        if (idx in 0..15) return ansi[idx]
        if (idx in 16..231) {
            val v = idx - 16
            val levels = intArrayOf(0, 95, 135, 175, 215, 255)
            val r = levels[(v / 36) % 6]
            val g = levels[(v / 6) % 6]
            val b = levels[v % 6]
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        if (idx in 232..255) {
            val gray = 8 + (idx - 232) * 10
            return (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
        }
        return 0
    }

    /**
     * Pure-Kotlin 2D terminal screen (VT100 / xterm subset): cursor jumps, erase-in-line/display, alternate
     * screen buffer (`?1049h`), scrollback, and 16/256/truecolor SGR foreground + background + reverse video.
     */
    class VtScreen(colsInit: Int = 80, rowsInit: Int = 26) {
        var cols: Int = colsInit.coerceIn(20, 220)
            private set
        var rows: Int = rowsInit.coerceIn(8, 100)
            private set

        private var mainGrid = Array(rows) { Array(cols) { Cell() } }
        private var altGrid = Array(rows) { Array(cols) { Cell() } }
        private var onAlt = false
        private val scrollback = ArrayDeque<Array<Cell>>()
        var cx = 0
            private set
        var cy = 0
            private set
        var cursorVisible = true
            private set
        var lastExitCode = 0
            private set
        private var scrollTop = 0
        private var scrollBot = rows - 1
        private var savedX = 0
        private var savedY = 0
        private var fg = 0
        private var bg = 0
        private var bold = false
        private var reverse = false
        private var carry = ""

        private val grid: Array<Array<Cell>> get() = if (onAlt) altGrid else mainGrid

        @Synchronized
        fun clearExitError() {
            lastExitCode = 0
        }

        @Synchronized
        fun reset(newCols: Int = cols, newRows: Int = rows) {
            cols = newCols.coerceIn(20, 220)
            rows = newRows.coerceIn(8, 100)
            mainGrid = Array(rows) { Array(cols) { Cell() } }
            altGrid = Array(rows) { Array(cols) { Cell() } }
            onAlt = false
            scrollback.clear()
            cx = 0; cy = 0; savedX = 0; savedY = 0
            cursorVisible = true
            lastExitCode = 0
            scrollTop = 0; scrollBot = rows - 1
            fg = 0; bg = 0; bold = false; reverse = false; carry = ""
        }

        /**
         * Resizes the terminal screen WITHOUT wiping existing text, prompt, or scrollback when the soft keyboard
         * opens or closes on Android (`imePadding()`).
         */
        @Synchronized
        fun resizePreserving(newCols: Int, newRows: Int) {
            val nc = newCols.coerceIn(20, 220)
            val nr = newRows.coerceIn(8, 100)
            if (nc == cols && nr == rows) return
            var startRow = 0
            if (!onAlt && nr < rows && cy >= nr) {
                startRow = (cy - nr + 1).coerceAtMost(rows - 1)
                for (r in 0 until startRow) {
                    scrollback.addLast(mainGrid[r].copyOf())
                    while (scrollback.size > 300) scrollback.removeFirst()
                }
            }
            val nextMain = Array(nr) { r ->
                val srcRow = startRow + r
                Array(nc) { c ->
                    if (srcRow < rows && c < cols) mainGrid[srcRow][c] else Cell()
                }
            }
            val nextAlt = Array(nr) { r ->
                Array(nc) { c ->
                    if (r < rows && c < cols) altGrid[r][c] else Cell()
                }
            }
            cols = nc
            rows = nr
            mainGrid = nextMain
            altGrid = nextAlt
            cy = (cy - startRow).coerceIn(0, nr - 1)
            cx = cx.coerceIn(0, nc - 1)
            savedX = savedX.coerceIn(0, nc - 1)
            savedY = (savedY - startRow).coerceIn(0, nr - 1)
            scrollTop = 0
            scrollBot = nr - 1
        }

        private fun currentBlank(): Cell {
            val effBg = if (reverse) (if (fg != 0) fg else 0xFFE6EDF3.toInt()) else bg
            return Cell(' ', 0, effBg, false)
        }

        private fun scrollUp(top: Int = scrollTop, bot: Int = scrollBot) {
            val g = grid
            val t = top.coerceIn(0, rows - 1)
            val b = bot.coerceIn(t, rows - 1)
            if (!onAlt && t == 0 && b == rows - 1) {
                scrollback.addLast(g[0].copyOf())
                while (scrollback.size > 300) scrollback.removeFirst()
            }
            for (r in t until b) g[r] = g[r + 1]
            g[b] = Array(cols) { Cell() }
        }

        private fun scrollDown(top: Int = scrollTop, bot: Int = scrollBot) {
            val g = grid
            val t = top.coerceIn(0, rows - 1)
            val b = bot.coerceIn(t, rows - 1)
            for (r in b downTo t + 1) g[r] = g[r - 1]
            g[t] = Array(cols) { Cell() }
        }

        private fun putChar(ch: Char) {
            if (cx >= cols) {
                cx = 0
                if (cy == scrollBot) scrollUp()
                else if (cy < rows - 1) cy++
            }
            val effFg = if (reverse) (if (bg != 0) bg else 0xFF000000.toInt()) else fg
            val effBg = if (reverse) (if (fg != 0) fg else 0xFFE6EDF3.toInt()) else bg
            grid[cy][cx] = Cell(ch, effFg, effBg, bold)
            cx++
        }

        @Synchronized
        fun feed(chunk: String) {
            if (chunk.isEmpty()) return
            val s = carry + chunk
            carry = ""
            var i = 0
            val n = s.length
            while (i < n) {
                val c = s[i]
                when {
                    c == '\u001B' -> {
                        if (i + 1 >= n) { carry = s.substring(i); return }
                        when (s[i + 1]) {
                            '[' -> {
                                var j = i + 2
                                while (j < n && s[j].code in 0x20..0x3F) j++
                                if (j >= n) { carry = s.substring(i); return }
                                val fin = s[j]
                                val params = s.substring(i + 2, j)
                                handleCsi(params, fin)
                                i = j + 1
                            }
                            ']' -> {
                                var j = i + 2
                                var closed = false
                                var endIdx = i + 2
                                while (j < n) {
                                    if (s[j] == '\u0007') { endIdx = j; j++; closed = true; break }
                                    if (s[j] == '\u001B' && j + 1 < n && s[j + 1] == '\\') { endIdx = j; j += 2; closed = true; break }
                                    j++
                                }
                                if (!closed) { carry = s.substring(i); return }
                                val osc = s.substring(i + 2, endIdx)
                                if (osc.startsWith("777;mx_exit;")) {
                                    lastExitCode = osc.removePrefix("777;mx_exit;").trim().toIntOrNull() ?: 0
                                }
                                i = j
                            }
                            '(', ')', '*', '+' -> {
                                if (i + 2 >= n) { carry = s.substring(i); return }
                                i += 3
                            }
                            '7' -> { savedX = cx; savedY = cy; i += 2 }
                            '8' -> { cx = savedX.coerceIn(0, cols - 1); cy = savedY.coerceIn(0, rows - 1); i += 2 }
                            'c' -> { reset(cols, rows); i += 2 }
                            'M' -> {
                                if (cy == scrollTop) scrollDown()
                                else if (cy > 0) cy--
                                i += 2
                            }
                            else -> i += 2
                        }
                    }
                    c == '\r' -> { cx = 0; i++ }
                    c == '\n' -> {
                        if (cy == scrollBot) scrollUp()
                        else if (cy < rows - 1) cy++
                        i++
                    }
                    c == '\b' -> { if (cx > 0) cx--; i++ }
                    c == '\t' -> {
                        val next = ((cx / 8) + 1) * 8
                        while (cx < minOf(next, cols)) putChar(' ')
                        i++
                    }
                    c >= ' ' -> { putChar(c); i++ }
                    else -> i++
                }
            }
        }

        private fun handleCsi(rawParams: String, fin: Char) {
            val priv = rawParams.startsWith("?")
            val clean = if (priv) rawParams.drop(1) else rawParams
            val nums = if (clean.isEmpty()) emptyList() else clean.split(';').map { it.toIntOrNull() ?: 0 }
            fun p(idx: Int, def: Int) = nums.getOrNull(idx)?.takeIf { it > 0 } ?: def
            val g = grid
            if (priv) {
                for (mode in nums) {
                    if (fin == 'h' && (mode == 1049 || mode == 47 || mode == 1047)) {
                        savedX = cx; savedY = cy
                        altGrid = Array(rows) { Array(cols) { Cell() } }
                        onAlt = true; cx = 0; cy = 0; scrollTop = 0; scrollBot = rows - 1
                    } else if (fin == 'l' && (mode == 1049 || mode == 47 || mode == 1047)) {
                        onAlt = false; scrollTop = 0; scrollBot = rows - 1
                        cx = savedX.coerceIn(0, cols - 1); cy = savedY.coerceIn(0, rows - 1)
                    } else if (mode == 25) {
                        cursorVisible = (fin == 'h')
                    }
                }
                return
            }
            when (fin) {
                'A' -> cy = (cy - p(0, 1)).coerceAtLeast(0)
                'B' -> cy = (cy + p(0, 1)).coerceAtMost(rows - 1)
                'C' -> cx = (cx + p(0, 1)).coerceAtMost(cols - 1)
                'D' -> cx = (cx - p(0, 1)).coerceAtLeast(0)
                'E' -> { cy = (cy + p(0, 1)).coerceAtMost(rows - 1); cx = 0 }
                'F' -> { cy = (cy - p(0, 1)).coerceAtLeast(0); cx = 0 }
                'G', '`' -> cx = (p(0, 1) - 1).coerceIn(0, cols - 1)
                'd' -> cy = (p(0, 1) - 1).coerceIn(0, rows - 1)
                'H', 'f' -> {
                    cy = (p(0, 1) - 1).coerceIn(0, rows - 1)
                    cx = (p(1, 1) - 1).coerceIn(0, cols - 1)
                }
                'J' -> {
                    val mode = nums.firstOrNull() ?: 0
                    val blank = currentBlank()
                    when (mode) {
                        0 -> {
                            for (x in cx.coerceIn(0, cols - 1) until cols) g[cy][x] = blank
                            for (y in cy + 1 until rows) for (x in 0 until cols) g[y][x] = blank
                        }
                        1 -> {
                            for (y in 0 until cy) for (x in 0 until cols) g[y][x] = blank
                            for (x in 0..cx.coerceIn(0, cols - 1)) g[cy][x] = blank
                        }
                        2, 3 -> {
                            for (y in 0 until rows) for (x in 0 until cols) g[y][x] = blank
                            if (mode == 3) scrollback.clear()
                        }
                    }
                }
                'K' -> {
                    val mode = nums.firstOrNull() ?: 0
                    val blank = currentBlank()
                    val row = g[cy.coerceIn(0, rows - 1)]
                    when (mode) {
                        0 -> for (x in cx.coerceIn(0, cols - 1) until cols) row[x] = blank
                        1 -> for (x in 0..cx.coerceIn(0, cols - 1)) row[x] = blank
                        2 -> for (x in 0 until cols) row[x] = blank
                    }
                }
                'X' -> {
                    val count = p(0, 1)
                    val blank = currentBlank()
                    val row = g[cy.coerceIn(0, rows - 1)]
                    for (x in cx until minOf(cols, cx + count)) row[x] = blank
                }
                'P' -> {
                    val count = p(0, 1)
                    val blank = currentBlank()
                    val row = g[cy.coerceIn(0, rows - 1)]
                    val start = cx.coerceIn(0, cols - 1)
                    for (x in start until cols) {
                        row[x] = if (x + count < cols) row[x + count] else blank
                    }
                }
                '@' -> {
                    val count = p(0, 1)
                    val blank = currentBlank()
                    val row = g[cy.coerceIn(0, rows - 1)]
                    val start = cx.coerceIn(0, cols - 1)
                    for (x in cols - 1 downTo start) {
                        row[x] = if (x - count >= start) row[x - count] else blank
                    }
                }
                'L' -> {
                    val count = p(0, 1)
                    if (cy in scrollTop..scrollBot) repeat(count.coerceAtMost(rows)) { scrollDown(cy, scrollBot) }
                }
                'M' -> {
                    val count = p(0, 1)
                    if (cy in scrollTop..scrollBot) repeat(count.coerceAtMost(rows)) { scrollUp(cy, scrollBot) }
                }
                'r' -> {
                    val top = (p(0, 1) - 1).coerceIn(0, rows - 1)
                    val bot = (p(1, rows) - 1).coerceIn(top, rows - 1)
                    scrollTop = top; scrollBot = bot
                    cx = 0; cy = top
                }
                's' -> { savedX = cx; savedY = cy }
                'u' -> { cx = savedX.coerceIn(0, cols - 1); cy = savedY.coerceIn(0, rows - 1) }
                'm' -> applySgr(if (nums.isEmpty()) listOf(0) else nums)
            }
        }

        @Volatile var ansiPalette: IntArray = ANSI16

        private fun applySgr(codes: List<Int>) {
            val pal = ansiPalette
            var k = 0
            while (k < codes.size) {
                when (val cd = codes[k]) {
                    0 -> { fg = 0; bg = 0; bold = false; reverse = false }
                    1 -> bold = true
                    22 -> bold = false
                    7 -> reverse = true
                    27 -> reverse = false
                    39 -> fg = 0
                    49 -> bg = 0
                    in 30..37 -> fg = pal[cd - 30 + if (bold) 8 else 0]
                    in 90..97 -> fg = pal[cd - 90 + 8]
                    in 40..47 -> bg = pal[cd - 40]
                    in 100..107 -> bg = pal[cd - 100 + 8]
                    38, 48 -> {
                        val isFg = cd == 38
                        val mode = codes.getOrNull(k + 1) ?: 0
                        if (mode == 5 && k + 2 < codes.size) {
                            val col = xtermColor(codes[k + 2], pal)
                            if (isFg) fg = col else bg = col
                            k += 2
                        } else if (mode == 2 && k + 4 < codes.size) {
                            val r = codes[k + 2].coerceIn(0, 255)
                            val g = codes[k + 3].coerceIn(0, 255)
                            val b = codes[k + 4].coerceIn(0, 255)
                            val col = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            if (isFg) fg = col else bg = col
                            k += 4
                        }
                    }
                }
                k++
            }
        }

        /** Snapshot of visible lines (includes scrollback when on main screen, with styled block/underline/bar cursor). */
        @Synchronized
        fun snapshot(
            includeScrollback: Boolean = true,
            renderCursor: Boolean = false,
            cursorStyle: String = "block",
            cursorColor: Int = 0xFFFFFFFF.toInt(),
            cursorTextFg: Int = 0xFF000000.toInt()
        ): List<List<Cell>> {
            val out = ArrayList<List<Cell>>(rows + if (includeScrollback && !onAlt) scrollback.size else 0)
            if (includeScrollback && !onAlt) {
                for (r in scrollback) out.add(r.toList())
            }
            val g = grid
            var lastNonBlank = -1
            for (y in g.indices) {
                if (g[y].any { it.ch != ' ' || it.bg != 0 } || y == cy) lastNonBlank = y
            }
            val limit = if (onAlt) rows - 1 else maxOf(lastNonBlank, cy).coerceAtLeast(0)
            val showCur = renderCursor && cursorVisible
            val curX = cx.coerceIn(0, cols - 1)
            val curY = cy.coerceIn(0, rows - 1)
            for (y in 0..limit.coerceAtMost(rows - 1)) {
                if (showCur && y == curY) {
                    val copy = g[y].copyOf()
                    val orig = copy[curX]
                    copy[curX] = when (cursorStyle) {
                        "underline" -> if (orig.ch == ' ') Cell('_', cursorColor, orig.bg, true)
                        else Cell(orig.ch, cursorColor, orig.bg, true, underline = true)
                        "bar" -> if (orig.ch == ' ') Cell('▏', cursorColor, orig.bg, true)
                        else Cell(orig.ch, cursorColor, orig.bg, true)
                        else -> Cell(orig.ch, cursorTextFg, cursorColor, true)
                    }
                    out.add(copy.toList())
                } else {
                    out.add(g[y].toList())
                }
            }
            return out
        }

        @Synchronized
        fun plainText(): String = snapshot(includeScrollback = !onAlt).joinToString("\n") { row ->
            row.map { it.ch }.joinToString("").trimEnd()
        }.trimEnd()
    }

    /**
     * Keeps the COLORS of a terminal capture and drops the screen-control noise (cursor moves, private
     * modes, window titles, charset switches). SGR (color) sequences are preserved so the chat's terminal
     * block can render them - that is the MAGIN X look: the command output colored like Termux itself.
     */
    fun cleanTerminal(raw: String): String {
        if (!raw.contains('\u001B')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        val n = raw.length
        while (i < n) {
            val c = raw[i]
            if (c != '\u001B') {
                if (c >= ' ' || c == '\n' || c == '\t') sb.append(c)
                i++
                continue
            }
            if (i + 1 >= n) break
            when (raw[i + 1]) {
                '[' -> {
                    var j = i + 2
                    while (j < n && (raw[j] in '0'..'9' || raw[j] == ';' || raw[j] == '?' || raw[j] == ':' || raw[j] == ' ' || raw[j] == '!' || raw[j] == '$' || raw[j] == '"' || raw[j] == '\'')) j++
                    if (j < n) {
                        if (raw[j] == 'm') sb.append('\u001B').append('[').append(raw, i + 2, j + 1)
                        i = j + 1
                    } else i = n
                }
                ']' -> {
                    var j = i + 2
                    while (j < n && raw[j] != '\u0007') {
                        if (raw[j] == '\u001B' && j + 1 < n && raw[j + 1] == '\\') { j++; break }
                        j++
                    }
                    i = if (j < n) j + 1 else n
                }
                '(', ')', '#' -> i += 3
                else -> i += 2
            }
        }
        return sb.toString()
    }

    /** Strips all ANSI/OSC terminal escape sequences for plain-text copy or AI diagnosis prompts. */
    fun stripAnsi(raw: String): String =
        cleanTerminal(raw).replace(Regex("\u001B\\[[0-9;]*m"), "")

    // ------------------------------------------------------------------ built-in 50+ Plugins Hub & Collections

    const val AI_CLIS = "AI"
    const val CAT_DEV = "Development"
    const val CAT_UTIL = "Utilities"
    const val CAT_SEC = "Security & Net"
    const val CAT_MEDIA = "Media"
    const val CAT_FUN = "Fun"
    const val PACKAGES = CAT_DEV
    const val MONITORS = CAT_UTIL

    data class Item(
        val id: String,
        val emoji: String,
        val name: String,
        val category: String,
        val desc: String,
        val install: List<String>,
        val usage: String? = null,
        val checkBin: String = "",
        val featured: Boolean = false
    )

    data class PluginCollection(
        val id: String,
        val title: String,
        val subtitle: String,
        val pluginIds: List<String>
    )

    val catalog: List<Item> = listOf(
        // ---- AI (9)
        Item("ollama", "🦙", "Ollama", AI_CLIS, "Run Llama, Qwen, DeepSeek & Gemma locally on-device.",
            listOf("pkg install -y ollama"), "ollama list", "ollama", featured = true),
        Item("claude-code", "🤖", "Claude Code", AI_CLIS, "Anthropic's agentic coding CLI right inside Termux.",
            listOf("pkg install -y nodejs-lts", "npm install -g @anthropic-ai/claude-code"), "claude", "claude", featured = true),
        Item("codex", "🧠", "OpenAI Codex CLI", AI_CLIS, "OpenAI's terminal coding agent powered by GPT & Codex.",
            listOf("pkg install -y nodejs-lts", "npm install -g @openai/codex"), "codex", "codex", featured = true),
        Item("gemini-cli", "✨", "Gemini CLI", AI_CLIS, "Google's open-source AI terminal agent with generous free tier.",
            listOf("pkg install -y nodejs-lts", "npm install -g @google/gemini-cli"), "gemini", "gemini", featured = true),
        Item("aider", "🧑‍💻", "Aider", AI_CLIS, "AI pair programming inside git repos — edits files & commits cleanly.",
            listOf("pkg install -y python make clang git", "pip install aider-chat"), "aider", "aider", featured = true),
        Item("opencode", "⚡", "OpenCode", AI_CLIS, "Provider-agnostic terminal coding TUI supporting 75+ LLM backends.",
            listOf("pkg install -y nodejs-lts", "npm install -g opencode-ai"), "opencode", "opencode", featured = true),
        Item("llm-cli", "🔮", "SimonW LLM CLI", AI_CLIS, "Prompt OpenAI, Claude, Gemini & local models from shell pipes.",
            listOf("pkg install -y python", "pip install llm"), "llm --version", "llm"),
        Item("tgpt", "💬", "tgpt", AI_CLIS, "Zero-key terminal AI chat & shell command generator in Go.",
            listOf("pkg install -y golang git", "go install github.com/aandrew-me/tgpt/v2@latest"), "tgpt -h", "tgpt"),
        Item("freellmapi", "🛡️", "FreeLLMAPI", AI_CLIS, "Self-hosted free OpenAI-compatible router & dashboard on localhost:3001.",
            listOf(
                "pkg install -y nodejs-lts git",
                "git clone https://github.com/tashfeenahmed/freellmapi.git",
                "cd freellmapi && npm install --no-audit --no-fund"
            ), "npm run dev", "freellmapi"),

        // ---- Development (14)
        Item("git-pkg", "🌿", "Git", CAT_DEV, "Distributed version control for every repo & workflow.",
            listOf("pkg install -y git"), "git --version", "git", featured = true),
        Item("gh-cli", "🐙", "GitHub CLI (gh)", CAT_DEV, "Pull requests, issues, Actions runs & releases from Termux.",
            listOf("pkg install -y gh"), "gh --version", "gh", featured = true),
        Item("python", "🐍", "Python 3", CAT_DEV, "Python interpreter with pip, venv & async stdlib.",
            listOf("pkg install -y python"), "python --version", "python", featured = true),
        Item("uv", "🚀", "uv (Astral)", CAT_DEV, "100x faster Rust-powered Python package & project manager.",
            listOf("pkg install -y uv"), "uv --version", "uv", featured = true),
        Item("nodejs-lts", "🟢", "Node.js (LTS)", CAT_DEV, "JavaScript runtime + npm for servers, CLIs & MCP tools.",
            listOf("pkg install -y nodejs-lts"), "node --version", "node", featured = true),
        Item("rust", "🦀", "Rust & Cargo", CAT_DEV, "Native Rust compiler + Cargo package manager on ARM64.",
            listOf("pkg install -y rust"), "rustc --version", "rustc"),
        Item("golang", "🐹", "Go", CAT_DEV, "Fast compiled Go toolchain & module builder.",
            listOf("pkg install -y golang"), "go version", "go"),
        Item("clang", "⚙️", "Clang / C++", CAT_DEV, "LLVM C/C++ compiler, make & CMake native build suite.",
            listOf("pkg install -y clang make cmake"), "clang --version", "clang"),
        Item("neovim", "🌙", "Neovim", CAT_DEV, "Hyperextensible Lua-powered modal code editor.",
            listOf("pkg install -y neovim"), "nvim --version", "nvim", featured = true),
        Item("vim", "📗", "Vim", CAT_DEV, "Classic ubiquitous modal terminal text editor.",
            listOf("pkg install -y vim"), "vim --version", "vim"),
        Item("micro", "📝", "Micro Editor", CAT_DEV, "Intuitive modern terminal editor with Ctrl+S / Ctrl+C shortcuts.",
            listOf("pkg install -y micro"), "micro -version", "micro"),
        Item("lazygit", "🪵", "Lazygit", CAT_DEV, "Full-screen interactive TUI for staging, rebasing & diffs.",
            listOf("pkg install -y lazygit"), "lazygit --version", "lazygit", featured = true),
        Item("sqlite", "🗄️", "SQLite", CAT_DEV, "Embedded SQL database CLI & analyzer.",
            listOf("pkg install -y sqlite"), "sqlite3 --version", "sqlite3"),
        Item("redis", "🟥", "Redis", CAT_DEV, "In-memory key-value store, cache & pub/sub broker.",
            listOf("pkg install -y redis"), "redis-cli --version", "redis-server"),
        Item("nginx", "🌐", "Nginx", CAT_DEV, "High-performance HTTP web server & reverse proxy.",
            listOf("pkg install -y nginx"), "nginx -v", "nginx"),

        // ---- Utilities & Monitors (14)
        Item("tmux", "🪟", "tmux", CAT_UTIL, "Terminal multiplexer — split panes & persistent sessions.",
            listOf("pkg install -y tmux"), "tmux -V", "tmux", featured = true),
        Item("htop", "⛰️", "htop", CAT_UTIL, "Interactive color process viewer for CPU, RAM & threads.",
            listOf("pkg install -y htop"), "htop", "htop", featured = true),
        Item("btop", "📈", "btop++", CAT_UTIL, "Gorgeous dashboard monitor for CPU cores, memory, disks & net.",
            listOf("pkg install -y btop"), "btop", "btop", featured = true),
        Item("btm", "📊", "Bottom (btm)", CAT_UTIL, "Graphical Rust system monitor with live charts.",
            listOf("pkg install -y bottom"), "btm", "btm"),
        Item("fastfetch", "⚡", "Fastfetch", CAT_UTIL, "Instant C-built system & hardware summary with ASCII logo.",
            listOf("pkg install -y fastfetch"), "fastfetch", "fastfetch", featured = true),
        Item("neofetch", "🖼️", "Neofetch", CAT_UTIL, "The classic ASCII OS & hardware showcase card.",
            listOf("pkg install -y neofetch"), "neofetch", "neofetch"),
        Item("ripgrep", "🔎", "ripgrep (rg)", CAT_UTIL, "Blazing-fast recursive regex code search across huge repos.",
            listOf("pkg install -y ripgrep"), "rg --version", "rg", featured = true),
        Item("fzf", "🎯", "fzf", CAT_UTIL, "Interactive fuzzy finder for files, command history & git.",
            listOf("pkg install -y fzf"), "fzf --version", "fzf", featured = true),
        Item("fd", "🧭", "fd", CAT_UTIL, "Fast, colorized, user-friendly alternative to find.",
            listOf("pkg install -y fd"), "fd --version", "fd"),
        Item("bat", "🦇", "bat", CAT_UTIL, "cat clone with syntax highlighting, line numbers & git gutters.",
            listOf("pkg install -y bat"), "bat --version", "bat"),
        Item("jq", "🧩", "jq", CAT_UTIL, "Slice, filter, map & pretty-print JSON streams.",
            listOf("pkg install -y jq"), "jq --version", "jq", featured = true),
        Item("yazi", "🗂️", "Yazi File Manager", CAT_UTIL, "Blazing async terminal file manager written in Rust.",
            listOf("pkg install -y yazi"), "yazi --version", "yazi"),
        Item("zoxide", "🚀", "zoxide", CAT_UTIL, "Smarter cd command that learns your most-used folders.",
            listOf("pkg install -y zoxide"), "zoxide --version", "zoxide"),
        Item("starship", "🪐", "Starship Prompt", CAT_UTIL, "Minimal, ultra-fast, customizable cross-shell prompt.",
            listOf("pkg install -y starship"), "starship --version", "starship"),
        Item("termux-api", "📱", "Termux:API", CAT_UTIL, "Battery, clipboard, camera, sensors & notifications from bash.",
            listOf("pkg install -y termux-api"), "termux-battery-status", "termux-battery-status", featured = true),

        // ---- Security & Net (8)
        Item("openssh", "🔑", "OpenSSH", CAT_SEC, "SSH client & sshd server, scp, sftp & keygen.",
            listOf("pkg install -y openssh"), "ssh -V", "ssh", featured = true),
        Item("nmap", "🗺️", "Nmap", CAT_SEC, "Network discovery, port scanning & service fingerprinting.",
            listOf("pkg install -y nmap"), "nmap --version", "nmap", featured = true),
        Item("cloudflared", "☁️", "Cloudflared Tunnel", CAT_SEC, "Expose any localhost server to a public HTTPS URL in seconds.",
            listOf("pkg install -y cloudflared"), "cloudflared --version", "cloudflared", featured = true),
        Item("curl", "🌐", "cURL", CAT_SEC, "Swiss-army HTTP/HTTPS/WebSocket request & API inspector.",
            listOf("pkg install -y curl"), "curl --version", "curl"),
        Item("wget", "⬇️", "Wget", CAT_SEC, "Resumable HTTP/HTTPS downloader & site mirror tool.",
            listOf("pkg install -y wget"), "wget --version", "wget"),
        Item("netcat", "🔌", "Netcat (ncat)", CAT_SEC, "TCP/UDP socket swiss-army knife for debugging ports.",
            listOf("pkg install -y netcat-openbsd"), "nc -h", "nc"),
        Item("mtr", "📡", "mtr Traceroute", CAT_SEC, "Live combined traceroute + ping packet-loss diagnostics.",
            listOf("pkg install -y mtr"), "mtr --version", "mtr"),
        Item("age", "🔐", "age Encryption", CAT_SEC, "Simple, modern, audited file encryption tool.",
            listOf("pkg install -y age"), "age --version", "age"),

        // ---- Media (5)
        Item("ffmpeg", "🎬", "FFmpeg", CAT_MEDIA, "Transcode, trim, mux & stream any audio or video format.",
            listOf("pkg install -y ffmpeg"), "ffmpeg -version", "ffmpeg", featured = true),
        Item("yt-dlp", "📺", "yt-dlp", CAT_MEDIA, "Download audio & video from 1,000+ streaming sites.",
            listOf("pkg install -y python ffmpeg", "pip install -U yt-dlp"), "yt-dlp --version", "yt-dlp", featured = true),
        Item("imagemagick", "🪄", "ImageMagick", CAT_MEDIA, "Batch resize, convert, composite & optimize images.",
            listOf("pkg install -y imagemagick"), "magick -version", "magick"),
        Item("sox", "🎚️", "SoX Audio", CAT_MEDIA, "Sound eXchange — waveform synthesis, effects & conversions.",
            listOf("pkg install -y sox"), "sox --version", "sox"),
        Item("exiftool", "📷", "ExifTool", CAT_MEDIA, "Read, edit & strip EXIF/GPS metadata on photos & PDFs.",
            listOf("pkg install -y exiftool"), "exiftool -ver", "exiftool"),

        // ---- Fun (4)
        Item("cmatrix", "🟩", "cmatrix", CAT_FUN, "Scrolling digital rain straight from The Matrix.",
            listOf("pkg install -y cmatrix"), "cmatrix", "cmatrix"),
        Item("cbonsai", "🌳", "cbonsai", CAT_FUN, "Grow procedural ASCII bonsai trees live in your terminal.",
            listOf("pkg install -y cbonsai"), "cbonsai -l", "cbonsai"),
        Item("figlet", "🔤", "FIGlet + lolcat", CAT_FUN, "Giant ASCII banners painted in rainbow gradients.",
            listOf("pkg install -y figlet ruby", "gem install lolcat"), "figlet MAGIN X", "figlet"),
        Item("cowsay", "🐮", "cowsay + fortune", CAT_FUN, "Classic talking ASCII cow paired with Unix fortunes.",
            listOf("pkg install -y cowsay fortune"), "cowsay Ready!", "cowsay")
    )

    val categories: List<String> = listOf(AI_CLIS, CAT_DEV, CAT_UTIL, CAT_SEC, CAT_MEDIA, CAT_FUN)

    val collections: List<PluginCollection> = listOf(
        PluginCollection("web-stack", "Web Stack", "Node, Python, Nginx, SQLite, Redis & HTTPS Tunnels",
            listOf("nodejs-lts", "python", "nginx", "sqlite", "redis", "cloudflared")),
        PluginCollection("python-ai", "Python & AI", "Ollama, Aider, LLM CLI, uv & Python 3",
            listOf("ollama", "python", "uv", "aider", "llm-cli")),
        PluginCollection("coding-agents", "Coding Agents", "Claude Code, Codex, Gemini CLI, OpenCode & GitHub CLI",
            listOf("claude-code", "codex", "gemini-cli", "opencode", "gh-cli")),
        PluginCollection("power-shell", "Terminal Powerpack", "tmux, Neovim, Lazygit, ripgrep, fzf, bat & Starship",
            listOf("tmux", "neovim", "lazygit", "ripgrep", "fzf", "bat", "starship")),
        PluginCollection("sec-net", "Security & Net", "OpenSSH, Nmap, Cloudflared, cURL, Netcat & age",
            listOf("openssh", "nmap", "cloudflared", "curl", "netcat", "age")),
        PluginCollection("media-studio", "Media Studio", "FFmpeg, yt-dlp, ImageMagick, SoX & ExifTool",
            listOf("ffmpeg", "yt-dlp", "imagemagick", "sox", "exiftool"))
    )

    fun inCategory(category: String): List<Guide> = catalog.filter { it.category == category }.map { guideOf(it) }

    fun guideOf(i: Item) = Guide(i.name, i.desc, "", i.install, i.usage, "built into MAGIN X", i.emoji)

    private val NOISE = setOf("how", "install", "the", "in", "on", "for", "termux", "with", "a", "an", "to", "my", "use", "run")

    /** Built-in matches first (instant, offline); "" returns the featured picks. */
    fun searchCatalog(q: String): List<Guide> {
        if (q.isBlank()) return catalog.filter { it.category != PACKAGES }.map { guideOf(it) }
        val words = q.lowercase().split(Regex("[^a-z0-9.+]+")).filter { it.isNotBlank() && it !in NOISE }
        if (words.isEmpty()) return catalog.filter { it.category != PACKAGES }.map { guideOf(it) }
        return catalog.map { i ->
            val hay = (i.name + " " + i.id + " " + i.desc + " " + i.category).lowercase()
            i to words.count { w -> hay.contains(w) }
        }.filter { (_, n) -> n > 0 }.sortedByDescending { (_, n) -> n }.map { (i, _) -> guideOf(i) }
    }

    // ------------------------------------------------------------------ extraction (pure)

    private val preRx = Regex("(?is)<pre[^>]*>(.*?)</pre>")
    private val tagRx = Regex("(?s)<[^>]*>")
    private val fenceRx = Regex("(?s)```[a-zA-Z0-9+#._-]*[ \\t]*\\r?\\n(.*?)```")
    private val titleRx = Regex("(?is)<title[^>]*>(.*?)</title>")
    private val descRx = Regex("(?is)<meta[^>]+(?:name|property)=[\"'](?:description|og:description)[\"'][^>]*content=[\"']([^\"']+)")
    private val h1Rx = Regex("(?m)^#\\s+(.+)$")

    private val FIRST_WORDS = setOf(
        "apt", "apt-get", "apt-add-repository", "pkg", "dpkg", "npm", "npx", "pip", "pip3", "pipx", "python", "python3",
        "node", "git", "curl", "wget", "chmod", "chown", "cargo", "rustup", "go", "gem", "yarn", "pnpm", "bun", "bash",
        "sh", "zsh", "source", "export", "make", "cmake", "gcc", "g++", "clang", "cc", "mv", "cp", "mkdir", "rm",
        "touch", "ln", "tar", "unzip", "zip", "jq", "echo", "cd", "termux-wake-lock", "termux-setup-storage",
        "termux-reload-settings", "pkg-reconfigure", "update-alternatives", "ldd", "patchelf", "proot", "npm-init"
    )

    private val INSTALL_RX = Regex(
        "(^|[\\s;&])(install|--yes|-y([\\s;&]|$)|update|upgrade|clone|wget|chmod|export|cd([\\s;&]|$)|make([\\s;&]|$)|tar |unzip|mkdir|curl |cargo |rustup |pip[23]? |npm[ ]+(i|install|ci)|npx |dpkg|source |>>|>|https?://)",
        RegexOption.IGNORE_CASE
    )

    private val PROSE = setOf(
        "needs", "the", "this", "that", "you", "your", "note", "usage", "example", "examples", "features", "step",
        "how", "what", "when", "click", "visit", "open", "download", "enter", "after", "before", "then", "using",
        "follow", "once", "here", "now", "first", "next", "final", "last", "also", "see", "check"
    )

    /** Lines of [block] that are shell commands (drops output, prose, prompts). */
    fun commandLines(block: String): List<String> = block.lines().mapNotNull { raw ->
        var l = raw.trim().trimStart('$', '#', '>', ' ').trim()
        if (l.startsWith("sudo ")) l = l.removePrefix("sudo ").trim()
        if (l.isEmpty() || l.length > 400) return@mapNotNull null
        if (l.startsWith("http") || l.endsWith("…") || l.contains('\u0000')) return@mapNotNull null
        val first = l.substringBefore(' ').substringBefore('=').lowercase()
        if (first.isEmpty()) return@mapNotNull null
        if (first in FIRST_WORDS) return@mapNotNull l
        // Short lines inside a code block are usually the tool's run command ("btm", "nmap -sV 192.168.1.1");
        // output and prose look different (percentages, colons, full stops, long lines, sentences).
        val tokens = l.split(Regex("\\s+"))
        val toolish = tokens.size <= 3 && !l.contains('%') && !l.endsWith(":") && !l.endsWith(";") &&
            !(l.endsWith(".") && tokens.size > 1) && !first[0].isDigit() && !l.contains(" MB") &&
            first !in PROSE && !first.contains('/')
        if (toolish) l else null
    }

    /** "cd x" lines don't survive on their own (every command runs fresh): join them with the next command. */
    fun mergeCd(cmds: List<String>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < cmds.size) {
            val c = cmds[i]
            if (c.startsWith("cd ") && i + 1 < cmds.size) { out += "$c && ${cmds[i + 1]}"; i += 2 } else { out += c; i++ }
        }
        return out
    }

    fun host(url: String): String = runCatching { java.net.URI(url).host }.getOrNull().orEmpty().removePrefix("www.")

    /** A message that asks the AI to DO something on the phone (open/check/read/tap in a real app or the screen). */
    val PHONE_ASK = Regex(
        "(?i)(open|launch|start|check|read|tap|type|go to|switch to|look at).{0,40}" +
            "(instagram|insta\\b|whatsapp|youtube|tiktok|facebook|telegram|gmail|chrome|camera|settings app|spotify|" +
            "maps|play store|google\\b|\\bdm\\b|\\bdms\\b|direct message|my phone|my screen|this phone)"
    )

    // ------------------------------------------------------------------ Direct Tasks (a real user's speed)

    /** A known phone ask compiled into ONE tool call: zero AI thinking before the phone moves. */
    data class DirectTask(val tool: String, val argsJson: String, val label: String)

    private fun esc(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    private fun step(action: String, fields: List<Pair<String, String>> = emptyList()): String =
        "{" + esc("action") + ":" + esc(action) + fields.joinToString("") { "," + esc(it.first) + ":" + esc(it.second) } + "}"
    private fun stepsJson(steps: List<String>): String = "[" + steps.joinToString(",") + "]"

    /** "/execute <ask>" — the user wants ACTION first, words after. Returns the stripped ask, or null when absent. */
    private val EXECUTE_RX = Regex("(?i)^\\s*/execute\\s+(\\S.*)$")
    fun executeAsk(raw: String): String? = EXECUTE_RX.find(raw.trim())?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    /** "$ <command>" — the Termux shell lives in the chat now: run for real, then MAGIN X reads the output. */
    private val SHELL_RX = Regex("^\\s*\\$\\s*(\\S.*)$")
    fun shellAsk(raw: String): String? = SHELL_RX.find(raw.trim())?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    private val TAIL_CUT = Regex("(?i)\\s*[;,]?\\s*(?:\\b(?:then|and)\\b|,|;)\\s*(?:tell|say|read|check|what|see|summar|give|show|report|open|search|go)\\b.*$")
    private val OPEN_ONLY = Regex("^(?:open|launch|start|go to)\\s+([a-z][a-z .'-]{0,22})$")
    private val SEARCHISH = Regex("(?i)(search(?: for| up| in)?|look up|find|play|google)")

    /**
     * Compiles a known ask into one Direct Task (tool + arguments), or null when it isn't a known flow (the normal
     * AI loop handles it). This is what removes the thinking between steps: "Open Google, search for Minecraft" is
     * ONE google_search call; "Open Instagram and check my DMs" is ONE run_task flow.
     */
    fun directTask(text: String): DirectTask? {
        val t = text.trim()
        if (t.length > 140 || !PHONE_ASK.containsMatchIn(t)) return null
        val low = t.lowercase()

        // Inbox reads: ONE call; the phone opens the inbox like a user when the screen is free, and reports
        // honestly from the notifications when it's off/locked (no more tapping into the keyguard).
        if (Regex("(?i)instagram|insta\\b").containsMatchIn(low) && Regex("(?i)\\b(dm|dms|direct|inbox|messages?)\\b").containsMatchIn(low)) {
            return DirectTask("check_dms", "{\"app\":\"instagram\"}", "Instagram DMs")
        }
        if (low.contains("whatsapp") && Regex("(?i)\\b(dm|dms|message|messages|chat|chats|inbox)\\b").containsMatchIn(low)) {
            return DirectTask("check_dms", "{\"app\":\"whatsapp\"}", "WhatsApp chats")
        }

        // In-app searches with a query: strip the trailing "and tell me…" and jump straight to the results.
        // The LAST verb wins ("open google, search for x" → the search, not the open).
        val m = SEARCHISH.findAll(low).lastOrNull()
        if (m != null) {
            var q = t.substring(m.range.last + 1).trim()
            q = TAIL_CUT.replace(q, "").trim().trim('"', '\'', '?', '.', '!', ' ')
            q = q.replace(Regex("^(?i)(for|up|in|on|about)\\s+"), "").trim()
            if (q.length >= 2) {
                if (low.contains("youtube")) return DirectTask("app_search", "{\"app\":\"youtube\",\"query\":${esc(q)}}", "YouTube search")
                if (Regex("(?i)\\bmaps\\b").containsMatchIn(low)) return DirectTask("app_search", "{\"app\":\"maps\",\"query\":${esc(q)}}", "Maps search")
                if (Regex("(?i)(play store|play\\b)").containsMatchIn(low)) return DirectTask("app_search", "{\"app\":\"play\",\"query\":${esc(q)}}", "Play Store search")
                if (Regex("(?i)google|web|chrome").containsMatchIn(low)) return DirectTask("google_search", "{\"query\":${esc(q)}}", "Google search")
            }
        }

        // A plain "open <app>".
        val open = OPEN_ONLY.find(TAIL_CUT.replace(t, "").trim().lowercase())
        if (open != null) {
            val name = open.groupValues[1].trim().replace(Regex("\\s+app$"), "").trim()
            if (name.isNotBlank()) return DirectTask("open_app", "{\"app\":${esc(name)}}", "Open " + name)
        }
        return null
    }

    private fun cleanTitle(t: String): String = unescape(t).replace(Regex("\\s+"), " ").trim()
        .substringBefore("|").substringBefore("–").substringBefore(" - ").trim()

    private fun unescape(s: String): String = s
        .replace(Regex("&#(\\d{1,6});")) { m -> m.groupValues[1].toIntOrNull()?.let { n -> runCatching { String(Character.toChars(n)) }.getOrNull() } ?: "" }
        .replace(Regex("&#[xX]([0-9a-fA-F]{1,6});")) { m -> m.groupValues[1].toIntOrNull(16)?.let { n -> runCatching { String(Character.toChars(n)) }.getOrNull() } ?: "" }
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    /** A guide out of an HTML page (WordPress/termuxcommands-style: one <pre> per command). */
    fun fromHtml(html: String, url: String): Guide? {
        val title = titleRx.find(html)?.groupValues?.get(1)?.let { cleanTitle(it) }.orEmpty()
        val desc = descRx.find(html)?.groupValues?.get(1)?.let { unescape(it).replace(Regex("\\s+"), " ").trim() }.orEmpty()
        val cmds = preRx.findAll(html).flatMap { m -> commandLines(unescape(m.groupValues[1].replace(tagRx, ""))) }.toList()
        if (cmds.isEmpty()) return null
        return build(title.ifBlank { host(url) }, desc, url, cmds)
    }

    /** A guide out of markdown / plain text (GitHub READMEs, r.jina.ai reader output). */
    fun fromText(text: String, url: String): Guide? {
        val fenced = fenceRx.findAll(text).flatMap { m -> commandLines(m.groupValues[1]) }.toList()
        val cmds = if (fenced.size >= 2) fenced else commandLines(text)
        if (cmds.size < 2) return null
        val title = (h1Rx.find(text)?.groupValues?.get(1) ?: "").let { cleanTitle(it) }.ifBlank { host(url) }
        val desc = text.lines().firstOrNull { it.isNotBlank() && !it.trimStart().startsWith("#") && commandLines(it).isEmpty() }
            ?.trim()?.take(200).orEmpty()
        return build(title, desc, url, cmds)
    }

    /** Steps + the "run this afterwards" command, from the raw command list. */
    fun build(title: String, desc: String, url: String, cmds: List<String>): Guide {
        val steps = mergeCd(cmds).filter { it.isNotBlank() }.map { it.take(400) }
        // The runnable part of a step (after "cd x && ") decides whether the step is the tool's run command.
        val idx = if (steps.size > 1) (1 until steps.size).firstOrNull { i ->
            val c = steps[i].substringAfter("&&", steps[i]).trim()
            c.length <= 40 && c.count { it == ' ' } <= 2 && !INSTALL_RX.containsMatchIn(c) &&
                !c.startsWith("echo") && !c.startsWith("export") && !c.startsWith("cd")
        } ?: -1 else -1
        val usage = if (idx >= 0) steps[idx] else null
        val rest = if (idx >= 0) steps.filterIndexed { i, _ -> i != idx } else steps
        return Guide(title.take(90), desc.take(280), url, rest.take(12), usage, host(url).ifBlank { "web" })
    }
}
