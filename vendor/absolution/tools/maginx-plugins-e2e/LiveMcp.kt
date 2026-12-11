import com.absolute.maginx.plugins.*
import java.io.File

var fails = 0
var passes = 0
fun check(name: String, ok: Boolean, detail: Any? = null) {
    if (ok) passes++ else fails++
    println((if (ok) "PASS " else "FAIL ") + name + if (!ok && detail != null) "  -> $detail" else "")
}

@Suppress("UNCHECKED_CAST")
fun main(args: Array<String>) {
    val live = args.contains("live")
    val tmp = File("/tmp/ptest/run").apply { deleteRecursively(); mkdirs() }

    // ---------------- JSON
    val j = PJson.parse("""{"a":[1,2.5,-3e2,true,null,"x\u00e9\n"],"b":{"c":"d"},"big":12345678901234}""") as Map<String, Any?>
    check("json parse", j.list("a").size == 6 && (j.list("a")[0] == 1L) && j.list("a")[5] == "xé\n" && j["big"] == 12345678901234L, j)
    check("json roundtrip", PJson.str(PJson.parse(PJson.str(j))) == PJson.str(j))
    check("json escapes", PJson.str(mapOf("q" to "a\"b\\c\u0001")) == "{\"q\":\"a\\\"b\\\\c\\u0001\"}", PJson.str(mapOf("q" to "a\"b\\c\u0001")))
    check("json bad -> null", PJson.parseOrNull("{oops") == null)

    // ---------------- schema cleaning
    val raw = PJson.parse("""{"${'$'}schema":"http://json-schema.org/draft-07/schema#","type":"object","additionalProperties":false,
      "properties":{"q":{"type":["string","null"],"default":"x","title":"Q"},"mode":{"const":"fast"},"n":{"anyOf":[{"type":"integer"},{"type":"null"}]},
      "item":{"${'$'}ref":"#/${'$'}defs/Item"},"tags":{"type":"array"}},"required":["q","ghost"],
      "${'$'}defs":{"Item":{"type":"object","properties":{"id":{"type":"string"}},"additionalProperties":false}}}""") as Map<String, Any?>
    val c = Manifest.cleanSchema(raw)
    val cs = PJson.str(c)
    check("schema drops \$schema/additionalProperties/default/title", !cs.contains("schema\"") && !cs.contains("additionalProperties") && !cs.contains("default") && !cs.contains("title"), cs)
    check("schema type array -> nullable", c.obj("properties").obj("q").str("type") == "string" && c.obj("properties").obj("q").bool("nullable") == true, cs)
    check("schema const -> enum", c.obj("properties").obj("mode").list("enum") == listOf("fast"), cs)
    check("schema anyOf null collapsed", c.obj("properties").obj("n").str("type") == "integer", cs)
    check("schema \$ref resolved", c.obj("properties").obj("item").obj("properties").obj("id").str("type") == "string", cs)
    check("schema array gets items", c.obj("properties").obj("tags").obj("items") != null, cs)
    check("schema required filtered", c.list("required") == listOf("q"), cs)
    check("schema empty -> object", Manifest.cleanSchema(null) == mapOf("type" to "object", "properties" to emptyMap<String, Any?>()), Manifest.cleanSchema(null))

    // ---------------- names
    val fn = Manifest.fnName("sequential-thinking", "sequentialthinking")
    check("fn name valid", fn.matches(Regex("^[A-Za-z][A-Za-z0-9_-]{0,63}$")), fn)
    val long = Manifest.fnName("x".repeat(40), "y".repeat(40))
    check("fn name <=64", long.length <= 64, long)
    check("fn name starts with letter", Manifest.fnName("9router", "chat")[0].isLetter(), Manifest.fnName("9router", "chat"))

    // ---------------- import
    val i1 = Manifest.import("https://mcp.deepwiki.com/mcp")
    check("import url", i1 is Manifest.Import.Plugins && (i1 as Manifest.Import.Plugins).list[0].url == "https://mcp.deepwiki.com/mcp" && i1.list[0].name == "Deepwiki", i1)
    val i2 = Manifest.import("""{"mcpServers":{"gh":{"url":"https://api.githubcopilot.com/mcp/","headers":{"Authorization":"Bearer ghp_SECRET"}},"local":{"command":"npx","args":["-y","x"]}}}""")
    val p2 = (i2 as? Manifest.Import.Plugins)?.list?.firstOrNull()
    check("import mcp json + secret becomes setting", p2 != null && p2.headers["Authorization"] == "{authorization}" && p2.settings.any { it.hint == "set:Bearer ghp_SECRET" }, i2)
    val i3 = Manifest.import("npx -y @modelcontextprotocol/server-filesystem /tmp")
    check("import npx -> bridge", i3 is Manifest.Import.Command && (i3 as Manifest.Import.Command).bridge.contains("supergateway") && i3.name == "server-filesystem", i3)
    val i4 = Manifest.import("https://github.com/owner/repo")
    check("import github -> fetch manifest", i4 is Manifest.Import.Fetch && (i4 as Manifest.Import.Fetch).urls[0].endsWith("/owner/repo/HEAD/maginx-plugin.json"), i4)
    val i5 = Manifest.import("""{"servers":[]}""")
    check("import junk -> problem", i5 is Manifest.Import.Problem, i5)
    val reg = PJson.parse("""{"server":{"name":"ai.sidetrip.connect/github","title":"Sidetrip GitHub","description":"Read-only","version":"1.0.0","remotes":[{"type":"streamable-http","url":"https://demo-github.sidetrip.ai/mcp"}]}}""")
    val i6 = Manifest.importJson(reg)
    check("import registry entry", i6 is Manifest.Import.Plugins && (i6 as Manifest.Import.Plugins).list[0].name == "Sidetrip GitHub" && i6.list[0].transport == "streamable-http", i6)
    val reg2 = PJson.parse("""{"name":"ai.smithery/x","description":"d","version":"0.4.0","remotes":[{"type":"streamable-http","url":"https://server.smithery.ai/x/mcp","headers":[{"description":"Bearer token","isRequired":true,"value":"Bearer {smithery_api_key}","isSecret":true,"name":"Authorization"}]}]}""") as Map<String, Any?>
    val r2 = Manifest.fromRegistry(reg2)
    check("registry headers -> required setting", r2 != null && r2.headers["Authorization"] == "Bearer {smithery_api_key}" && r2.settings.single().key == "smithery_api_key" && r2.settings.single().required, r2)
    val manifest = """{"schema":"maginx-plugin/1","id":"open-meteo","name":"Open-Meteo","icon":"🌦️","description":"Weather",
       "tools":[{"name":"forecast","description":"Weather forecast","parameters":{"type":"object","properties":{"latitude":{"type":"number"},"longitude":{"type":"number"}},"required":["latitude","longitude"]},
       "http":{"method":"GET","url":"https://api.open-meteo.com/v1/forecast?latitude={latitude}&longitude={longitude}&current_weather=true&unit={unit}"}}]}"""
    val i7 = Manifest.import(manifest)
    val p7 = (i7 as? Manifest.Import.Plugins)?.list?.firstOrNull()
    check("import maginx-plugin manifest", p7 != null && p7.kind == "http" && p7.tools.single().http != null && p7.icon == "🌦️", i7)

    // ---------------- text tool calls
    val (clean, calls) = ToolText.parse("Let me check.\n<tool_call>{\"name\": \"fetch__fetch\", \"arguments\": {\"url\": \"https://a.b\"}}</tool_call>", setOf("fetch__fetch"))
    check("text tool call parsed", calls.size == 1 && calls[0].name == "fetch__fetch" && PJson.obj(calls[0].arguments).str("url") == "https://a.b" && clean == "Let me check." && !calls[0].native, calls)
    val (_, none) = ToolText.parse("<tool_call>{\"name\":\"evil\"}</tool_call>", setOf("fetch__fetch"))
    check("unknown text tool ignored", none.isEmpty())
    check("parseArgs double-encoded", PluginHost.parseArgs("\"{\\\"a\\\":1}\"") == mapOf("a" to 1L))
    check("parseArgs empty", PluginHost.parseArgs("") == emptyMap<String, Any?>())

    // ---------------- memory
    val mem = MemoryServer(File(tmp, "memory.jsonl"))
    mem.call("create_entities", PJson.parse("""{"entities":[{"name":"Magin","entityType":"person","observations":["creator of MAGIN X"]},{"name":"Nairobi","entityType":"city","observations":[]}]}""") as Map<String, Any?>)
    val dup = mem.call("create_entities", PJson.parse("""{"entities":[{"name":"Magin","entityType":"person","observations":["x"]}]}""") as Map<String, Any?>)
    check("memory skip duplicates", dup.text.contains("skipped"), dup.text)
    val rel = mem.call("create_relations", PJson.parse("""{"relations":[{"from":"Magin","to":"Nairobi","relationType":"lives in"}]}""") as Map<String, Any?>)
    check("memory relation", !rel.isError, rel)
    val bad = mem.call("create_relations", PJson.parse("""{"relations":[{"from":"Magin","to":"Mars","relationType":"visits"}]}""") as Map<String, Any?>)
    check("memory relation to missing entity errors", bad.isError && bad.text.contains("Mars"), bad)
    mem.call("add_observations", PJson.parse("""{"observations":[{"entityName":"Magin","contents":["likes phonk","creator of MAGIN X"]}]}""") as Map<String, Any?>)
    val search = mem.call("search_nodes", mapOf("query" to "PHONK"))
    check("memory search", search.text.contains("likes phonk") && search.text.contains("lives in"), search.text)
    check("memory jsonl format", File(tmp, "memory.jsonl").readLines().first().startsWith("{\"type\":\"entity\""), File(tmp, "memory.jsonl").readText())
    mem.call("delete_entities", mapOf("entityNames" to listOf("Nairobi")))
    val g = mem.call("read_graph", emptyMap())
    check("memory delete cascades relations", !g.text.contains("lives in") && g.text.contains("Magin"), g.text)

    // ---------------- thinking
    val th = ThinkingServer()
    val t1 = th.call("sequentialthinking", mapOf("thought" to "step", "nextThoughtNeeded" to true, "thoughtNumber" to 3L, "totalThoughts" to 2L))
    check("thinking adjusts total", PJson.obj(t1.text).int("totalThoughts") == 3 && PJson.obj(t1.text).int("thoughtHistoryLength") == 1, t1.text)
    val t2 = th.call("sequentialthinking", mapOf("thought" to "b", "nextThoughtNeeded" to "false", "thoughtNumber" to "4", "totalThoughts" to "4", "branchFromThought" to 2L, "branchId" to "alt"))
    check("thinking coerces strings + branches", PJson.obj(t2.text).list("branches") == listOf("alt") && PJson.obj(t2.text).bool("nextThoughtNeeded") == false, t2.text)

    // ---------------- filesystem
    val ws = File(tmp, "workspace")
    val fs = FilesystemServer(ws)
    check("fs write", !fs.call("write_file", mapOf("path" to "/workspace/notes/todo.md", "content" to "# Todo\n- one\n- two\n")).isError)
    check("fs read", fs.call("read_text_file", mapOf("path" to "notes/todo.md")).text == "# Todo\n- one\n- two\n")
    check("fs head", fs.call("read_text_file", mapOf("path" to "notes/todo.md", "head" to 1L)).text == "# Todo")
    check("fs tail", fs.call("read_text_file", mapOf("path" to "notes/todo.md", "tail" to 1L)).text == "- two", fs.call("read_text_file", mapOf("path" to "notes/todo.md", "tail" to 1L)).text)
    val ed = fs.call("edit_file", PJson.parse("""{"path":"notes/todo.md","edits":[{"oldText":"- two","newText":"- 2\n- three"}]}""") as Map<String, Any?>)
    check("fs edit diff", ed.text.contains("-- two") && ed.text.contains("+- three") && File(ws, "notes/todo.md").readText().contains("- three"), ed.text)
    val loose = fs.call("edit_file", PJson.parse("""{"path":"notes/todo.md","edits":[{"oldText":"  - one  ","newText":"- uno"}]}""") as Map<String, Any?>)
    check("fs edit whitespace-tolerant", !loose.isError && File(ws, "notes/todo.md").readText().contains("- uno"), loose.text)
    val miss = fs.call("edit_file", PJson.parse("""{"path":"notes/todo.md","edits":[{"oldText":"nope","newText":"x"}]}""") as Map<String, Any?>)
    check("fs edit miss errors", miss.isError)
    check("fs escape ../ blocked", fs.call("read_text_file", mapOf("path" to "../../../../etc/passwd")).let { it.isError && it.text.contains("outside") })
    check("fs absolute host path stays inside", fs.call("read_text_file", mapOf("path" to "/etc/passwd")).isError)
    fs.call("write_file", mapOf("path" to "src/a/Main.kt", "content" to "fun main() {}"))
    fs.call("write_file", mapOf("path" to "src/b.kt", "content" to "x"))
    val sr = fs.call("search_files", mapOf("path" to "/workspace", "pattern" to "**/*.kt"))
    check("fs glob **", sr.text.contains("/workspace/src/a/Main.kt") && sr.text.contains("/workspace/src/b.kt"), sr.text)
    val sr2 = fs.call("search_files", mapOf("path" to "src", "pattern" to "*.kt"))
    check("fs glob * one level", sr2.text.trim() == "/workspace/src/b.kt", sr2.text)
    check("fs list", fs.call("list_directory", mapOf("path" to "/workspace")).text.contains("[DIR] notes"))
    check("fs move", !fs.call("move_file", mapOf("source" to "src/b.kt", "destination" to "src/c.kt")).isError && File(ws, "src/c.kt").exists())
    check("fs tree", fs.call("directory_tree", mapOf("path" to "/")).text.contains("\"Main.kt\""))
    check("fs allowed", fs.call("list_allowed_directories", emptyMap()).text.contains("/workspace"))

    // ---------------- html
    val md = HtmlMd.convert("""<html><head><title>T</title><script>evil()</script></head><body><nav>menu</nav><article><h1>Hello &amp; welcome</h1>
        <p>Read <a href="/docs">the docs</a> and <b>enjoy</b>.</p><ul><li>one</li><li>two</li></ul><pre><code class="language-kotlin">val x = 1
  val y = 2</code></pre>""" + "<p>" + "filler text ".repeat(60) + "</p></article></body></html>", "https://ex.com/a/")
    check("html->md", md.contains("# Hello & welcome") && md.contains("[the docs](https://ex.com/docs)") && md.contains("**enjoy**") && md.contains("- one") &&
        md.contains("```kotlin\nval x = 1\n  val y = 2\n```") && !md.contains("evil") && !md.contains("menu"), md)

    // ---------------- net guard
    check("private 127", runCatching { Net.checkPublic("http://127.0.0.1:20128/v1") }.isFailure)
    check("private localhost", runCatching { Net.checkPublic("http://localhost/") }.isFailure)
    check("private 192.168", runCatching { Net.checkPublic("http://192.168.1.1/") }.isFailure)
    check("private tailscale 100.64", runCatching { Net.checkPublic("http://100.100.1.2/") }.isFailure)
    check("fetch blocks local", FetchServer().call("fetch", mapOf("url" to "http://127.0.0.1:8101/mcp")).isError)

    // ---------------- host
    val host = PluginHost(File(tmp, "plugins"), ws)
    check("starter installs once", host.ensureStarter() && !host.ensureStarter())
    check("starter = 5 plugins", host.installed().map { it.id } == listOf("fetch", "memory", "sequential-thinking", "filesystem", "github"), host.installed().map { it.id })
    val ex = host.exposed()
    check("exposed tool count", ex.size == 1 + 9 + 1 + 12 + 13, ex.size)
    check("exposed names unique+valid", ex.map { it.fn }.toSet().size == ex.size && ex.all { it.fn.matches(Regex("^[A-Za-z][A-Za-z0-9_-]{0,63}$")) }, ex.map { it.fn })
    val tools = host.openAiTools(ex)
    val toolsJson = PJson.str(tools)
    check("openai tools json clean", toolsJson.contains("\"memory__create_entities\"") && !toolsJson.contains("additionalProperties"), toolsJson.take(200))
    println("  tools payload: ${toolsJson.length} chars (~${toolsJson.length / 4} tokens); prompt list: ${ToolText.fallback(ex).length} chars")
    val (et, res) = host.call("memory__create_entities", """{"entities":[{"name":"Host test","entityType":"test","observations":["ok"]}]}""")
    check("host routes call", et?.plugin?.id == "memory" && !res.isError && host.memoryFile.readText().contains("Host test"), res)
    check("host unknown tool", host.call("nope__x", "{}").second.isError)
    check("host bad args", host.call("memory__read_graph", "{bad").second.isError)
    host.setEnabled("github", false)
    check("disable hides tools", host.exposed().none { it.plugin.id == "github" })
    host.install(Catalog.featured.first { it.id == "github-official" })
    check("required setting hides tools until set", host.exposed().none { it.plugin.id == "github-official" } && host.missingSettings(host.get("github-official")!!).size == 1)
    host.setSetting("github-official", "token", "abc")
    check("headers resolved from settings", host.resolveHeaders(host.get("github-official")!!) == mapOf("Authorization" to "Bearer abc"))
    val reloaded = PluginHost(File(tmp, "plugins"), ws)
    check("persisted", reloaded.installed().size == 6 && !reloaded.isEnabled("github") && reloaded.setting("github-official", "token") == "abc")
    reloaded.uninstall("github-official")
    check("uninstall", !reloaded.isInstalled("github-official") && reloaded.setting("github-official", "token").isEmpty())
    val dupPrefix = reloaded.install(Manifest.mcpFromUrl("https://memory.example.com/mcp", "Memory", emptyMap(), "url"))
    check("id+prefix collision avoided", dupPrefix.prefix != "memory" && dupPrefix.id == "memory-2" && reloaded.get("memory")!!.kind == "native", dupPrefix)

    if (live) {
        println("---- live")
        val gh = GitHubServer { "" }
        val s1 = gh.call("search_repositories", mapOf("query" to "modelcontextprotocol servers", "perPage" to 3L))
        check("github search", !s1.isError && s1.text.contains("★"), s1.text.take(300))
        val s2 = gh.call("get_file_contents", mapOf("owner" to "modelcontextprotocol", "repo" to "servers", "path" to "README.md"))
        check("github file", !s2.isError && s2.text.contains("Model Context Protocol"), s2.text.take(200))
        val s3 = gh.call("get_file_contents", mapOf("owner" to "modelcontextprotocol", "repo" to "servers", "path" to "src"))
        check("github dir", s3.text.contains("[DIR] src/memory"), s3.text.take(300))
        val s4 = gh.call("search_code", mapOf("query" to "x"))
        check("github code search needs token", s4.isError && s4.text.contains("token"))
        val s5 = gh.call("get_repository", mapOf("owner" to "decolua", "repo" to "9router"))
        check("github repo", !s5.isError, s5.text.take(200))
        val f = FetchServer().call("fetch", mapOf("url" to "https://github.com/modelcontextprotocol/servers", "max_length" to 1500L))
        check("fetch page", !f.isError && f.text.startsWith("Contents of https://github.com/modelcontextprotocol/servers") && f.text.contains("start_index"), f.text.take(400))
        println(f.text.take(700))

        // Streamable HTTP (official memory server behind supergateway)
        val c1 = McpClient("http://127.0.0.1:8101/mcp")
        c1.connect()
        val tl = c1.listTools()
        check("mcp http connect+list", c1.mode == "streamable-http" && tl.map { it.name }.containsAll(listOf("create_entities", "read_graph", "search_nodes")), "${c1.mode} ${tl.map { it.name }}")
        val cr = c1.call("create_entities", PJson.parse("""{"entities":[{"name":"Kotlin client","entityType":"test","observations":["works"]}]}""") as Map<String, Any?>)
        check("mcp http call", !cr.isError && cr.text.contains("Kotlin client"), cr.text)
        val rg = c1.call("read_graph", emptyMap())
        check("mcp http read", rg.text.contains("Kotlin client"), rg.text.take(200))
        c1.close()

        // Legacy SSE (official everything server behind supergateway)
        for (tr in listOf("sse", "auto")) {
            val c2 = McpClient("http://127.0.0.1:8102/sse", transport = tr)
            c2.connect()
            val tl2 = c2.listTools()
            check("mcp sse[$tr] connect+list", c2.mode == "sse" && tl2.any { it.name == "echo" }, "${c2.mode} ${tl2.map { it.name }}")
            val e = c2.call("echo", mapOf("message" to "hello MAGIN X"))
            check("mcp sse[$tr] echo", e.text.contains("hello MAGIN X"), e.text)
            val sum = c2.call("get-sum", mapOf("a" to 2, "b" to 40)).text
            check("mcp sse[$tr] sum", sum.contains("42"), sum)
            c2.close()
        }

        // Through the host, like the app does
        val h2 = PluginHost(File(tmp, "plugins2"), ws)
        val def = (Manifest.import("http://127.0.0.1:8101/mcp") as Manifest.Import.Plugins).list[0]
        h2.install(def.copy(name = "Test memory", prefix = "tmem"))
        val got = h2.refresh(def.id)
        check("host refresh mcp", got.size >= 9 && h2.status[def.id]!!.contains("tools"), h2.status[def.id])
        val fnName = h2.exposed().first { it.plugin.id == def.id && it.tool.name == "search_nodes" }.fn
        val hr = h2.call(fnName, """{"query":"Kotlin"}""")
        check("host calls remote mcp", !hr.second.isError && hr.second.text.contains("Kotlin client"), hr.second.text.take(200))
        val bad2 = PluginHost(File(tmp, "plugins3"), ws)
        bad2.install(Manifest.mcpFromUrl("http://127.0.0.1:8199/mcp", "Dead", emptyMap(), "url"))
        check("dead server -> readable error", runCatching { bad2.refresh("dead") }.isFailure && bad2.status["dead"]!!.startsWith("⚠"), bad2.status["dead"])
    }

    println("\n$passes passed, $fails failed")
    if (fails > 0) System.exit(1)
}
