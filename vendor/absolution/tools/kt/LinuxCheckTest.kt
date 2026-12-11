// Local check: runs maginx/src/test/.../LinuxTest.kt, then the real LinuxServer + McpClient against the real node bridge.
import com.absolute.maginx.linux.Linux
import com.absolute.maginx.linux.LinuxLink
import com.absolute.maginx.linux.LinuxServer
import com.absolute.maginx.plugins.McpClient
import java.io.File

var failed = 0
fun check(c: Boolean, what: String) { println((if (c) "  ✅ " else "  ❌ ") + what); if (!c) failed++ }

fun main() {
    println("LinuxTest (JUnit file, via reflection)")
    val cls = Class.forName("com.absolute.maginx.LinuxTest")
    for (m in cls.declaredMethods.filter { it.isAnnotationPresent(org.junit.Test::class.java) }.sortedBy { it.name }) {
        try { m.invoke(cls.getDeclaredConstructor().newInstance()); check(true, m.name) }
        catch (e: java.lang.reflect.InvocationTargetException) { check(false, m.name + " → " + e.targetException.message) }
    }

    println("LinuxServer → real bridge")
    val root = File(System.getProperty("user.dir"))
    val bridge = File(root, "maginx/src/main/assets/linux/mx-bridge.js")
    val tmp = kotlin.io.path.createTempDirectory("mxk").toFile()
    val port = 17000 + (Math.random() * 900).toInt()
    val secret = "kotlin-check-secret-" + System.nanoTime()
    File(tmp, "bridge.json").writeText("""{"port":$port,"secret":"$secret","root":"${tmp.absolutePath}/work"}""")
    File(tmp, "fake-mcp.js").writeText(File(root, "tools/kt/fake-mcp.js").readText())
    val pb = ProcessBuilder("node", bridge.absolutePath).redirectErrorStream(true).redirectOutput(File(tmp, "log.txt"))
    pb.environment()["MX_CONF"] = File(tmp, "bridge.json").absolutePath
    val proc = pb.start()
    try {
        Thread.sleep(800)
        // Not set up yet: a clear message, nothing faked.
        Linux.connect(null); Linux.tier = ""; Linux.wake = null
        val none = LinuxServer { _, _ -> "" }.call("run_command", mapOf("command" to "ls"))
        check(none.isError && none.text.contains("Settings → Linux"), "not set up → tells the user where to set it up")

        // Wake: the link comes back through the wake hook (like the Termux start command).
        Linux.tier = Linux.TERMUX
        var woke = 0
        Linux.wake = { woke++; Linux.connect(LinuxLink(Linux.TERMUX, "http://127.0.0.1:$port", secret)); null }
        var added = ""
        val srv = LinuxServer { name, cmd -> added = "$name|$cmd"; "connected $name" }
        val r1 = srv.call("run_command", mapOf("command" to "echo hello && node -v"))
        check(!r1.isError && r1.text.contains("hello") && r1.text.contains("exit 0") && woke == 1, "run_command via wake: " + r1.text.lines().take(3).joinToString(" | "))
        val r2 = srv.call("run_command", mapOf("command" to "ls nope-nope"))
        check(r2.isError && r2.text.contains("exit 2") && r2.text.contains("stderr:"), "failing command is an error with stderr")
        val blocked = srv.call("run_command", mapOf("command" to "rm -rf /"))
        check(blocked.isError && blocked.text.startsWith("NOT RUN"), "blocked command never reaches the Linux")
        check(!srv.call("write_file", mapOf("path" to "app/index.html", "content" to "<h1>hi</h1>")).isError, "write_file")
        check(srv.call("read_file", mapOf("path" to "app/index.html")).text == "<h1>hi</h1>", "read_file")
        check(srv.call("list_files", mapOf("path" to "app")).text.contains("index.html"), "list_files")
        val sp = srv.call("start_process", mapOf("command" to "node -e \"require('http').createServer((q,s)=>s.end('ok')).listen(process.env.PORT)\"", "port" to port + 1, "name" to "web"))
        check(!sp.isError && sp.text.contains("preview on this phone: http://127.0.0.1:${port + 1}"), "start_process: " + sp.text.lines().first())
        check(srv.call("process_logs", mapOf("id" to "p1")).text.contains("running"), "process_logs")
        val st = srv.call("linux_status", emptyMap())
        check(st.text.contains("Termux") && st.text.contains("p1 web"), "linux_status lists the process")
        check(!srv.call("stop_process", mapOf("id" to "p1")).isError, "stop_process")
        val mcp = srv.call("add_mcp_server", mapOf("name" to "Fake Server", "command" to "node ${tmp.absolutePath}/fake-mcp.js"))
        check(!mcp.isError && added == "fake-server|node ${tmp.absolutePath}/fake-mcp.js", "add_mcp_server → host callback ($added)")

        // The MCP plugin MAGIN X installs points at mxlinux://name; McpClient talks to it through the bridge.
        val (url, headers) = Linux.resolveMcp("mxlinux://fake-server")
        val client = McpClient(url, headers + Linux.mcpHeaders("node ${tmp.absolutePath}/fake-mcp.js"), "streamable-http")
        client.connect()
        val tools = client.listTools()
        check(tools.any { it.name == "echo" }, "McpClient tools/list through the bridge: " + tools.joinToString { it.name })
        val res = client.call("echo", mapOf("text" to "MAGIN X"))
        check(res.text.contains("echo: MAGIN X"), "McpClient tools/call: " + res.text)
        // Bridge forgets the server (restart) → the X-Mx-Cmd header brings it back by itself.
        Linux.call("/mcp/stop", mapOf("name" to "fake-server"))
        val again = McpClient(url, headers + Linux.mcpHeaders("node ${tmp.absolutePath}/fake-mcp.js"), "streamable-http")
        again.connect()
        check(again.call("echo", mapOf("text" to "back")).text.contains("echo: back"), "server comes back after the bridge forgot it")

        hostCheck(port, secret, tmp)
        helperCheck(root, port + 7)

        // Wrong key → readable error.
        val (h, why) = Linux.check(LinuxLink(Linux.TERMUX, "http://127.0.0.1:$port", "wrong-wrong-wrong-wrong"))
        check(h == null && why.contains("different key"), "wrong key: $why")
        val (h2, why2) = Linux.check(LinuxLink(Linux.TERMUX, "http://127.0.0.1:1", secret))
        check(h2 == null && why2.startsWith("Can't reach"), "not running: $why2")
    } finally {
        proc.destroy()
        tmp.deleteRecursively()
    }
    if (failed > 0) { println("\n$failed check(s) failed"); kotlin.system.exitProcess(1) }
    println("\nAll Kotlin Linux checks passed")
}

/** PluginHost end to end: the Linux plugin + an MCP server installed from inside the Linux (called from main). */
fun hostCheck(port: Int, secret: String, tmp: File) {
    println("PluginHost → Linux plugin + mxlinux:// MCP server")
    val dir = File(tmp, "plugins").apply { mkdirs() }
    val host = com.absolute.maginx.plugins.PluginHost(dir, File(tmp, "ws").apply { mkdirs() })
    host.install(com.absolute.maginx.plugins.Catalog.linux)
    // Cloudflare helper: its URL is a {worker} template filled from settings.
    val cf = host.install(com.absolute.maginx.plugins.Catalog.featured.first { it.id == "cloudflare-helper" })
    check(host.resolveUrl(cf) == null && host.exposed().none { it.plugin.id == cf.id }, "Cloudflare helper waits for its address")
    host.setSetting(cf.id, "worker", "https://maginx-helper.me.workers.dev/")
    host.setSetting(cf.id, "key", "k".repeat(20))
    check(host.resolveUrl(cf) == "https://maginx-helper.me.workers.dev/mcp", "Cloudflare helper URL: " + host.resolveUrl(cf))
    check(host.resolveHeaders(cf)["Authorization"] == "Bearer " + "k".repeat(20), "Cloudflare helper key header")
    host.uninstall(cf.id)
    // Owner Console extras add to the default rules instead of replacing them.
    val extra = com.absolute.maginx.linux.LinuxRules.configFrom(org.json.JSONObject("{\"extra_auto\":[\"make\"],\"extra_blocked\":[\"shutdown\"]}"))
    check(com.absolute.maginx.linux.LinuxRules.decide("make all", extra).verdict == com.absolute.maginx.linux.LinuxRules.Verdict.AUTO &&
        com.absolute.maginx.linux.LinuxRules.decide("npm install x", extra).verdict == com.absolute.maginx.linux.LinuxRules.Verdict.ASK &&
        com.absolute.maginx.linux.LinuxRules.decide("shutdown now", extra).verdict == com.absolute.maginx.linux.LinuxRules.Verdict.BLOCK, "Owner Console extra rules")
    val exposed = host.exposed()
    check(exposed.any { it.fn.endsWith("run_command") } && exposed.any { it.fn.endsWith("add_mcp_server") }, "Linux tools exposed: " + exposed.filter { it.plugin.native == "linux" }.joinToString { it.fn })
    val run = exposed.first { it.fn.endsWith("run_command") }
    check(!com.absolute.maginx.ai.Risk.sensitive(run, "{\"command\":\"npm test\"}"), "Risk: npm test runs without asking")
    check(com.absolute.maginx.ai.Risk.sensitive(run, "{\"command\":\"npm install left-pad\"}"), "Risk: npm install asks")
    check(!com.absolute.maginx.ai.Risk.sensitive(run, "{\"command\":\"rm -rf /\"}"), "Risk: blocked is refused by the runtime, not asked")
    val (_, r) = host.call(exposed.first { it.fn.endsWith("add_mcp_server") }.fn, "{\"name\":\"fake\",\"command\":\"node ${tmp.absolutePath}/fake-mcp.js\"}", exposed)
    check(r.text.contains("Connected") && r.text.contains("echo"), "add_mcp_server through PluginHost: " + r.text.take(120))
    val after = host.exposed()
    val echo = after.firstOrNull { it.plugin.id == "linux-fake" && it.tool.name == "echo" }
    check(echo != null, "the new server's tools are exposed: " + after.filter { it.plugin.id == "linux-fake" }.joinToString { it.fn })
    if (echo != null) {
        val (_, res) = host.call(echo.fn, "{\"text\":\"from host\"}", after)
        check(res.text.contains("echo: from host"), "calling it through PluginHost: " + res.text)
        host.dropLinux()
        val (_, res2) = host.call(echo.fn, "{\"text\":\"after drop\"}", host.exposed())
        check(res2.text.contains("echo: after drop"), "reconnects after the Linux moved")
    }
    check(host.linuxServers().map { it.id } == listOf("linux-fake"), "linuxServers()")
}

/** The Cloudflare helper Worker (served by Node) through MAGIN X's real McpClient + PluginHost URL template. */
fun helperCheck(root: File, port: Int) {
    println("Cloudflare helper → McpClient")
    val key = "helper-key-" + System.nanoTime()
    val proc = ProcessBuilder("node", File(root, "tools/cloudflare_helper_serve.mjs").absolutePath, port.toString(), key)
        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
    val tmp = kotlin.io.path.createTempDirectory("mxcf").toFile()
    try {
        Thread.sleep(900)
        val host = com.absolute.maginx.plugins.PluginHost(File(tmp, "plugins").apply { mkdirs() }, File(tmp, "ws").apply { mkdirs() })
        val cf = host.install(com.absolute.maginx.plugins.Catalog.featured.first { it.id == "cloudflare-helper" })
        host.setSetting(cf.id, "worker", "http://127.0.0.1:$port")
        host.setSetting(cf.id, "key", key)
        val c = McpClient(host.resolveUrl(cf)!!, host.resolveHeaders(cf), cf.transport)
        c.connect()
        val tools = c.listTools()
        check(tools.size == 11 && tools.any { it.name == "kv_put" }, "tools/list: ${tools.size} tools")
        check(!c.call("kv_put", mapOf("key" to "k1", "value" to "from kotlin")).isError, "tools/call kv_put")
        check(c.call("kv_get", mapOf("key" to "k1")).text == "from kotlin", "tools/call kv_get")
        val bad = McpClient(host.resolveUrl(cf)!!, mapOf("Authorization" to "Bearer nope"), cf.transport)
        check(runCatching { bad.connect(); bad.listTools() }.isFailure, "wrong key is refused")
    } finally {
        proc.destroy()
        tmp.deleteRecursively()
    }
}
