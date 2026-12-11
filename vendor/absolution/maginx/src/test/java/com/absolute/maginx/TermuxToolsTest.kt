package com.absolute.maginx

import com.absolute.maginx.termux.Guide
import com.absolute.maginx.termux.TermuxTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The /termux console's pure brain: the extractor that turns web pages into install/run cards, and the catalog. */
class TermuxToolsTest {
    // A real-shape sample of a tools.termuxcommands.com guide page (WordPress: one <pre> per command).
    private val html = """
        <!doctype html><html><head><title>Bottom | Monitor CPU, RAM, Processes and System Resources</title>
        <meta name="description" content="Bottom is a customizable system monitor for the Linux terminal. It displays CPU usage, memory and processes.">
        </head><body>
        <p>First, update and upgrade the packages:</p>
        <pre><code>apt update &amp;&amp; apt upgrade -y</code></pre>
        <p>Install Rust:</p>
        <pre><code>apt install rust -y</code></pre>
        <p>Install Bottom using Cargo:</p>
        <pre><code>cargo install --locked bottom --no-default-features</code></pre>
        <pre><code>echo 'export PATH="${'$'}HOME/.cargo/bin:${'$'}PATH"' &gt;&gt; ~/.bashrc &amp;&amp; source ~/.bashrc</code></pre>
        <h2>Usage</h2><p>Start Bottom:</p>
        <pre><code>btm</code></pre>
        <pre><code>   1  [|||     12.3%]  Tasks: 93 total   Load average: 1.2</code></pre>
        </body></html>
    """.trimIndent()

    @Test
    fun htmlGuideExtractsStepsAndUsage() {
        val g = TermuxTools.fromHtml(html, "https://tools.termuxcommands.com/bottom-monitor-cpu-ram-processes-and-system-resources/")
        assertTrue("extracted a guide", g != null)
        g!!
        assertEquals("Bottom", g.title)
        assertTrue(g.description.startsWith("Bottom is a customizable"))
        assertEquals("tools.termuxcommands.com", g.source)
        assertEquals(listOf("apt update && apt upgrade -y", "apt install rust -y", "cargo install --locked bottom --no-default-features", "echo 'export PATH=\"\$HOME/.cargo/bin:\$PATH\"' >> ~/.bashrc && source ~/.bashrc"), g.steps)
        assertEquals("btm", g.usage)
    }

    @Test
    fun outputLinesAndSudoAreDropped() {
        val lines = TermuxTools.commandLines(
            """
            $ sudo apt install nmap -y
            Reading package lists... Done
            Total 95% [##########] 3.2 MB/s
            $ nmap -sV 192.168.1.1
            https://example.com/some/post
            pkg install -y python
            """.trimIndent()
        )
        assertEquals(listOf("apt install nmap -y", "nmap -sV 192.168.1.1", "pkg install -y python"), lines)
    }

    @Test
    fun cdLinesMergeWithTheNextCommand() {
        val g = TermuxTools.build(
            "FreeLLMAPI", "", "https://github.com/x/y",
            listOf("git clone https://github.com/t/freellmapi.git", "cd freellmapi", "npm install --no-audit --no-fund")
        )
        assertEquals(listOf("git clone https://github.com/t/freellmapi.git", "cd freellmapi && npm install --no-audit --no-fund"), g.steps)
        assertTrue("npm install is not a run command", g.usage == null)
    }

    @Test
    fun markdownFencedBlocksBecomeAGuide() {
        val md = """
            # Sherlock
            Find usernames across social networks.
            ```bash
            pkg install -y git python
            git clone https://github.com/sherlock-project/sherlock.git
            cd sherlock && python sherlock user
            ```
            Needs Python 3.8+.
        """.trimIndent()
        val g = TermuxTools.fromText(md, "https://github.com/sherlock-project/sherlock")
        assertTrue(g != null)
        g!!
        assertEquals("Sherlock", g.title)
        assertEquals(2, g.steps.size)
        assertEquals("cd sherlock && python sherlock user", g.usage)
        assertEquals("github.com", g.source)
    }

    @Test
    fun plainTextWithoutCommandsIsRejected() {
        assertTrue(TermuxTools.fromHtml("<html><title>Blog</title><p>no commands here</p></html>", "https://x.com/a") == null)
        assertTrue(TermuxTools.fromText("Just some text.\nNothing runnable.", "https://x.com/a") == null)
    }

    @Test
    fun catalogMatchesAndSanity() {
        assertTrue(TermuxTools.searchCatalog("claude code").first().title.contains("Claude"))
        assertTrue(TermuxTools.searchCatalog("free llm").any { it.title.contains("FreeLLMAPI") })
        assertTrue(TermuxTools.searchCatalog("").isNotEmpty())
        val all = TermuxTools.catalog.flatMap { it.install }
        assertTrue("covers the AI CLIs", all.any { it.contains("claude-code") } && all.any { it.contains("@openai/codex") } && all.any { it.contains("gemini-cli") })
        all.forEach { step ->
            assertTrue("step is single-line: $step", !step.contains('\n'))
            assertTrue("step is not empty", step.isNotBlank())
            assertFalse("no sudo (doesn't exist in Termux): $step", step.startsWith("sudo "))
        }
        TermuxTools.catalog.forEach { i -> i.usage?.let { u -> assertFalse("usage is not an install step: ${i.id}", i.install.contains(u)) } }
        assertTrue(TermuxTools.inCategory(TermuxTools.AI_CLIS).size >= 5)
    }

    @Test
    fun stepsAreCappedAndTruncated() {
        val many = (1..20).map { "pkg install -y p$it" }
        val g = TermuxTools.build("Many", "", "https://x.com/many", many)
        assertEquals(12, g.steps.size)
        val huge = TermuxTools.build("Big", "", "https://x.com/big", listOf("pkg install -y x", "echo " + "y".repeat(600)))
        assertTrue(huge.steps.all { it.length <= 400 })
    }

    @Test
    fun dataClassHoldsWhatItGets() {
        val g = Guide("T", "d", "", listOf("x".repeat(500)), null, "s")
        assertEquals(500, g.steps[0].length)
    }

    // ------------------------------------------------------------------ phone control (PhoneSetup)

    @Test
    fun adbDeviceParsingAndPorts() {
        val out = "List of devices attached\n127.0.0.1:43517\tdevice\n127.0.0.1:1\tunauthorized\n\nemulator-5554\tdevice"
        assertEquals(2, com.absolute.maginx.termux.PhoneSetup.devices(out))
        assertEquals(0, com.absolute.maginx.termux.PhoneSetup.devices(""))
        assertEquals("43517", com.absolute.maginx.termux.PhoneSetup.cleanPort(" port 43517 "))
        assertTrue(com.absolute.maginx.termux.PhoneSetup.cleanPort("abc").length < 4)
        assertEquals("{\"port\":43517}", com.absolute.maginx.termux.PhoneSetup.confJson(43517))
    }

    @Test
    fun confJsonCarriesTheAgentFastPath() {
        val ps = com.absolute.maginx.termux.PhoneSetup
        assertEquals("{\"port\":43517}", ps.confJson(43517))
        val j = ps.confJson(43517, "secret-key-1")
        assertTrue(j.contains("\"port\":43517"))
        assertTrue("agent port baked", j.contains("\"agent_port\":" + ps.AGENT_PORT))
        assertTrue("agent key baked", j.contains("\"agent_key\":\"secret-key-1\""))
        assertTrue("quotes and backslashes stripped from the key", !ps.confJson(1, "a\"b\\c").contains("\\"))
    }

    @Test
    fun restrictedSettingsFixParses() {
        val ps = com.absolute.maginx.termux.PhoneSetup
        val script = ps.restrictFixScript()
        assertTrue(script.contains("appops set ${ps.AGENT_PKG} ${ps.RESTRICT_OP} allow"))
        assertTrue("verify right after setting", script.contains("appops get ${ps.AGENT_PKG} ${ps.RESTRICT_OP}"))
        assertTrue("allow = cleared", ps.restrictOk("ACCESS_RESTRICTED_SETTINGS: allow"))
        assertTrue("no such op = nothing restricts here", ps.restrictOk("No operation ACCESS_RESTRICTED_SETTINGS"))
        assertFalse("default/deny = still restricted", ps.restrictOk("ACCESS_RESTRICTED_SETTINGS: default"))
        assertFalse("empty output is not success", ps.restrictOk(""))
    }

    @Test
    fun accessibilitySelfHealAppendsNeverOverwrites() {
        val ps = com.absolute.maginx.termux.PhoneSetup
        val script = ps.a11yEnableScript()
        assertTrue("reads the current list", script.contains("settings get secure enabled_accessibility_services"))
        assertTrue("appends ours", script.contains(ps.AGENT_COMPONENT))
        assertTrue("enables accessibility globally", script.contains("settings put secure accessibility_enabled 1"))
        val other = "com.android.talkback/com.android.talkback.TalkBackService"
        val healed = "$other:${ps.AGENT_COMPONENT}"
        assertTrue("a list with ours is success", ps.a11yOk(healed))
        assertFalse("a list without ours means not healed", ps.a11yOk(other))
        assertTrue("the heal rides both fixes", ps.agentHealScript().contains("appops set") && ps.agentHealScript().contains("settings put secure"))
    }

    @Test
    fun pairAndConnectOutcomeDetection() {
        assertTrue(com.absolute.maginx.termux.PhoneSetup.pairOk("Successfully paired with 127.0.0.1:5555"))
        assertFalse(com.absolute.maginx.termux.PhoneSetup.pairOk("error: failed to pair"))
        assertTrue(com.absolute.maginx.termux.PhoneSetup.connectOk("connected to 127.0.0.1:43517"))
        assertTrue(com.absolute.maginx.termux.PhoneSetup.connectOk("already connected to 127.0.0.1:43517"))
        assertFalse(com.absolute.maginx.termux.PhoneSetup.connectOk("failed to connect to '127.0.0.1:43517'"))
        assertFalse(com.absolute.maginx.termux.PhoneSetup.connectOk("cannot connect to 127.0.0.1:43517"))
    }

    @Test
    fun typingScriptsAreSafe() {
        val p = com.absolute.maginx.termux.PhoneSetup
        assertTrue(p.hasKeyboard("com.android.adbkeyboard\ntouch.keyboard\n"))
        assertFalse(p.hasKeyboard("some.other.ime\n"))
        assertTrue(p.enableKeyboardScript().contains(p.IME_ID))
        assertTrue(p.enableKeyboardScript().endsWith("echo MX_KB_ON"))
        // ADBKeyBoard typing is a base64 broadcast (emojis/spaces never break)
        assertEquals("am broadcast -a ADB_INPUT_B64 --es msg aGVsbG8=", p.keyboardBroadcast("hello"))
        // input text fallback: quotes and spaces survive one adb shell hop
        val s = p.inputTextScript("it's a test")
        assertTrue(s.startsWith("input text '"))
        assertFalse(s.contains(" it's a test'")) // raw unescaped quote would break the shell
        assertEquals("input text 'a%sb'", p.inputTextScript("a b"))
    }

    @Test
    fun serverCommandsAndPaths() {
        val p = com.absolute.maginx.termux.PhoneSetup
        assertEquals("adb pair 127.0.0.1:5555 123456", p.pairScript("5555", "123456"))
        assertEquals("adb pair 127.0.0.1:5555 123456", p.pairScript("5555", " 12 34 56 "))
        assertEquals("adb connect 127.0.0.1:43517", p.connectScript("43517"))
        assertEquals("python ~/.maginx/phone-mcp.py", p.SERVER_CMD)
        assertEquals("mxlinux://phone", com.absolute.maginx.linux.Linux.MCP_SCHEME + p.MCP_NAME)
    }

    @Test
    fun phoneTaskRequestsAreRecognised() {
        val rx = TermuxTools.PHONE_ASK
        assertTrue(rx.containsMatchIn("Open Instagram and check my DMs"))
        assertTrue(rx.containsMatchIn("Open Google, search for Minecraft"))
        assertTrue(rx.containsMatchIn("read my dms"))
        assertTrue(rx.containsMatchIn("check whatsapp for new messages"))
        assertTrue(rx.containsMatchIn("go to my phone settings"))
        assertFalse("no verb → not a phone task", rx.containsMatchIn("what is instagram"))
        assertFalse("no app/screen target → not a phone task", rx.containsMatchIn("check the weather tomorrow"))
        assertFalse("plain web research is not a phone task", rx.containsMatchIn("search the web for termux"))
    }

    @Test
    fun directTasksCompileKnownAsks() {
        val google = TermuxTools.directTask("Open Google, search for Minecraft, and tell me what you see")!!
        assertEquals("google_search", google.tool)
        assertTrue(google.argsJson.contains("\"query\":\"Minecraft\""))
        assertFalse("no trailing clause in the query", google.argsJson.contains("tell me"))

        val yt = TermuxTools.directTask("Open youtube and search lofi beats")!!
        assertEquals("app_search", yt.tool)
        assertTrue(yt.argsJson.contains("\"app\":\"youtube\"") && yt.argsJson.contains("lofi beats"))

        val ig = TermuxTools.directTask("Open Instagram and check my DMs")!!
        assertEquals("check_dms", ig.tool)
        assertTrue(ig.argsJson.contains("\"app\":\"instagram\""))

        val open = TermuxTools.directTask("Open spotify")!!
        assertEquals("open_app", open.tool)
        assertTrue(open.argsJson.contains("spotify"))

        // Not a known flow (no app target), or too long/weird → the AI loop handles it.
        assertTrue(TermuxTools.directTask("check the weather tomorrow") == null)
        assertTrue(TermuxTools.directTask("what is instagram") == null)
        assertTrue(TermuxTools.directTask("search the web for termux") == null)
    }

    @Test
    fun executePrefixStripsToTheAsk() {
        assertEquals("open instagram and check my dms", TermuxTools.executeAsk("/Execute open instagram and check my dms"))
        assertEquals("open google, search minecraft", TermuxTools.executeAsk("  /execute   open google, search minecraft"))
        assertTrue("bare /execute is not an ask", TermuxTools.executeAsk("/execute") == null)
        assertTrue("no prefix → not execute mode", TermuxTools.executeAsk("open spotify") == null)
        val viaExec = TermuxTools.directTask(TermuxTools.executeAsk("/execute open youtube and search lofi beats")!!)
        assertEquals("app_search", viaExec?.tool)
    }

    @Test
    fun vtScreenMonitorAndStatsRoundTrip() {
        assertTrue(TermuxTools.isMonitor("htop"))
        assertTrue(TermuxTools.isMonitor("btop --utf-force"))
        assertTrue(TermuxTools.isMonitor("btm"))
        assertFalse(TermuxTools.isMonitor("ls -la"))

        val prep = TermuxTools.prepareStep("git clone https://github.com/t/freellmapi.git")
        assertTrue(prep.contains("[ -d \"freellmapi/.git\" ]"))
        assertEquals("freellmapi", TermuxTools.stepChdir("cd freellmapi && pip install -r requirements.txt", null))
        assertEquals("freellmapi/sub", TermuxTools.stepChdir("cd sub && python main.py", "freellmapi"))

        val vt = TermuxTools.VtScreen(20, 4)
        vt.feed("\u001B[?1049h\u001B[2J\u001B[1;1H\u001B[1;32mCPU\u001B[0m \u001B[7m48%\u001B[27m\u001B[2;5HOK")
        val snap = vt.snapshot()
        assertEquals('C', snap[0][0].ch)
        assertTrue(snap[0][0].bold)
        assertTrue(snap[0][0].fg != 0)
        assertTrue("reverse video sets bg", snap[0][4].bg != 0)
        assertEquals('O', snap[1][4].ch)
        vt.feed("\u001B[?1049l")
        assertEquals(' ', vt.snapshot()[0][0].ch)

        val stats = com.absolute.maginx.termux.TermuxStats.Snapshot(
            uptimeSec = 9400L,
            load = listOf(1.25, 0.98, 0.70),
            cores = listOf(com.absolute.maginx.termux.TermuxStats.Core(0, 42, 1800, 2400), com.absolute.maginx.termux.TermuxStats.Core(1, 75, 2400, 3000)),
            memUsed = 4_200_000_000L,
            memTotal = 8_000_000_000L,
            swapUsed = 512_000_000L,
            swapTotal = 2_000_000_000L,
            diskUsed = 32_000_000_000L,
            diskTotal = 128_000_000_000L,
            processes = listOf(com.absolute.maginx.termux.TermuxStats.Proc(1234, "u0_a312", 14.5, 3.2, 65_000L, "00:12", "node mx-bridge.js"))
        )
        val enc = com.absolute.maginx.termux.TermuxStats.encode(stats, "htop", "✓ live")
        val (dec, meta) = com.absolute.maginx.termux.TermuxStats.decode(enc)!!
        assertEquals("htop", meta.first)
        assertEquals("✓ live", meta.second)
        assertEquals(2, dec.cores.size)
        assertEquals(42, dec.cores[0].pct)
        assertEquals(4_200_000_000L, dec.memUsed)
        assertEquals("node mx-bridge.js", dec.processes.single().cmd)
        assertEquals("hi ok", TermuxTools.stripAnsi("\u001B[32mhi\u001B[0m \u001B[1mok\u001B[0m"))
    }

    @Test
    fun vtCursorOscExitAndMidlineEdit() {
        val vt = TermuxTools.VtScreen(24, 5)
        vt.feed("% min")
        assertEquals(5, vt.cx)
        assertEquals(0, vt.cy)
        assertEquals(0, vt.lastExitCode)

        // Block cursor rendered right after `% min` -> `% min█`
        val withCursor = vt.snapshot(renderCursor = true)
        assertEquals(0xFFFFFFFF.toInt(), withCursor[0][5].bg)
        assertEquals(0xFF000000.toInt(), withCursor[0][5].fg)

        // ?25l hides cursor (e.g. inside htop), ?25h restores it
        vt.feed("\u001B[?25l")
        assertEquals(0, vt.snapshot(renderCursor = true)[0][5].bg)
        vt.feed("\u001B[?25h")
        assertEquals(0xFFFFFFFF.toInt(), vt.snapshot(renderCursor = true)[0][5].bg)

        // Silent OSC 777;mx_exit;<code> records non-zero command failures without printing noise
        vt.feed("\r\ncommand not found\r\n\u001B]777;mx_exit;127\u0007% ")
        assertEquals(127, vt.lastExitCode)
        assertFalse(vt.plainText().contains("777"))

        // Readline mid-line insert (@) and delete (P)
        vt.feed("ac\u001B[D\u001B[@b")
        assertTrue(vt.plainText().lines().last().endsWith("% abc"))
        vt.feed("\u001B[D\u001B[P")
        assertTrue(vt.plainText().lines().last().endsWith("% ac"))

        // Next successful prompt clears exit error
        vt.feed("\u001B]777;mx_exit;0\u0007")
        assertEquals(0, vt.lastExitCode)
        assertEquals("'a'\\''b'", TermuxTools.shellQuote("a'b"))
    }

    @Test
    fun pluginsHubThemesAndRoastProtocol() {
        // 50+ Plugins Hub & Collections integrity
        assertTrue("50+ plugins in hub", TermuxTools.catalog.size >= 50)
        val ids = TermuxTools.catalog.map { it.id }.toSet()
        assertEquals("unique plugin IDs", TermuxTools.catalog.size, ids.size)
        TermuxTools.categories.forEach { cat ->
            assertTrue("non-empty category $cat", TermuxTools.inCategory(cat).isNotEmpty())
        }
        TermuxTools.collections.forEach { col ->
            assertTrue("collection ${col.id} has valid plugin IDs", col.pluginIds.isNotEmpty() && col.pluginIds.all { it in ids })
        }

        // 12 Built-in Terminal Themes defaulting to Pure #000000 OLED Black + cursor styles
        assertEquals(12, TermuxTools.TERM_THEMES.size)
        val def = TermuxTools.themeById("oled_black")
        assertEquals(0xFF000000.toInt(), def.bg)
        val vt = TermuxTools.VtScreen(20, 4)
        vt.feed("$ ")
        val ul = vt.snapshot(renderCursor = true, cursorStyle = "underline", cursorColor = 0xFF00FF66.toInt())
        assertEquals('_', ul[0][2].ch)
        val bar = vt.snapshot(renderCursor = true, cursorStyle = "bar", cursorColor = 0xFF7AA2F7.toInt())
        assertEquals('▏', bar[0][2].ch)

        // /roast cheat-code preserves roast intent and injects ROAST PROTOCOL
        val p = com.absolute.maginx.ai.Commands.parse("/roast gemini")!!
        assertEquals("roast", p.cmd.id)
        assertEquals("Roast gemini", com.absolute.maginx.ai.Commands.ask(p))
        assertTrue(com.absolute.maginx.ai.Commands.rule(p).contains("ROAST PROTOCOL"))
        assertEquals("1.1.0", com.absolute.maginx.linux.Linux.BRIDGE_VERSION)

        // VtScreen.resizePreserving keeps prompt & output intact when soft keyboard changes rows/cols
        val rvt = TermuxTools.VtScreen(40, 12)
        rvt.feed("line-1\r\nline-2\r\nline-3\r\nline-4\r\nline-5\r\n~/maginx $ ls -la")
        rvt.resizePreserving(36, 8) // keyboard opens -> fewer rows
        val shrunk = rvt.plainText()
        assertTrue("preserves active prompt on keyboard open", shrunk.contains("~/maginx $ ls -la"))
        assertTrue("preserves scrollback lines", shrunk.contains("line-1") && shrunk.contains("line-5"))
        rvt.resizePreserving(44, 16) // keyboard closes -> more rows
        val grown = rvt.plainText()
        assertTrue("preserves prompt on keyboard close", grown.contains("~/maginx $ ls -la"))
    }
}
