package com.absolute.maginx.live

import com.absolute.maginx.BuildKeys
import com.absolute.maginx.ai.ChatEngine
import com.absolute.maginx.ai.PluginAgent
import com.absolute.maginx.data.ToolUse
import com.absolute.maginx.plugins.Catalog
import com.absolute.maginx.plugins.ExposedTool
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.PluginHost
import com.absolute.maginx.plugins.ToolText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * LIVE end-to-end proof of the tool-calling loop, with the app's real classes (PluginHost + McpClient + ChatEngine +
 * PluginAgent), real remote MCP servers and real AI engines. No mocks, no simulated results.
 *
 * Runs only in CI's "MAGIN X - live tool-calling test" step (MX_LIVE=1, internet + engine keys); skipped everywhere
 * else. Writes build/live-agent-report.md, which CI shows in the run summary and as annotations.
 */
@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
class LiveAgentTest {
    private val report = StringBuilder()
    private var realOk = 0

    private fun log(s: String = "") {
        println(s)
        report.append(s).append('\n')
    }

    private fun oneLine(s: String, n: Int) = s.replace(Regex("\\s+"), " ").trim().take(n)

    @Test
    fun realMcpToolCallsEndToEnd() {
        assumeTrue("live test: CI only (MX_LIVE=1)", System.getenv("MX_LIVE") == "1")
        val main = newSingleThreadContext("mx-main")
        Dispatchers.setMain(main)
        try {
            runBlocking { body() }
        } finally {
            Dispatchers.resetMain()
            main.close()
            File("build").mkdirs()
            File("build/live-agent-report.md").writeText(report.toString())
        }
        assertTrue("expected at least 3 successful real MCP tool calls, got $realOk", realOk >= 3)
    }

    private suspend fun body() {
        val tmp = Files.createTempDirectory("mxlive").toFile()
        val host = PluginHost(File(tmp, "plugins"), File(tmp, "ws"))

        // ---------------------------------------------------------------- 1+2. discovery + registration
        log("## 1. Tool discovery (live MCP servers)")
        for (id in listOf("deepwiki", "context7", "ms-learn", "grep-app")) {
            val def = Catalog.byId(id) ?: run { log("- $id: not in catalog"); null } ?: continue
            host.install(def)
            val t0 = System.currentTimeMillis()
            val tools = withContext(Dispatchers.IO) { runCatching { host.refresh(id) } }
            tools.onSuccess { list ->
                log("- **${def.name}** (${def.url}): ${list.size} tools in ${System.currentTimeMillis() - t0} ms")
                list.forEach { t ->
                    val props = (t.schema["properties"] as? Map<*, *>)?.keys?.joinToString().orEmpty()
                    log("  - `${t.name}`(${props}) ${if (t.readOnly) "[read-only]" else ""} — ${oneLine(t.description, 90)}")
                }
            }.onFailure { e -> log("- **${def.name}**: ⚠ ${e.message?.take(160)}") }
        }
        val exposed = host.exposed()
        val specs = host.openAiTools(exposed)
        log()
        log("Registered ${exposed.size} tools as model function declarations. Example declaration:")
        specs.firstOrNull()?.let { log("```json\n" + PJson.str(it).take(700) + "\n```") }

        // ---------------------------------------------------------------- 5. direct execution through the MCP client
        log()
        log("## 2. Direct MCP calls (PluginHost.call → McpClient → server)")
        suspend fun direct(name: String, args: Map<String, Any?>) {
            val t = exposed.firstOrNull { it.tool.name == name } ?: run { log("- `$name`: server not connected, skipped"); return }
            val t0 = System.currentTimeMillis()
            val (_, r) = withContext(Dispatchers.IO) { host.call(t.fn, PJson.str(args), exposed) }
            if (!r.isError) realOk++
            log("- ${if (r.isError) "❌" else "✅"} `${t.fn}` ${PJson.str(args)} · ${System.currentTimeMillis() - t0} ms · ${r.text.length} chars")
            log("  > ${oneLine(r.text, 260)}")
        }
        direct("read_wiki_structure", mapOf("repoName" to "square/okhttp"))
        direct("microsoft_docs_search", mapOf("query" to "Kotlin coroutines on Android"))
        direct("searchGitHub", mapOf("query" to "HttpLoggingInterceptor()"))
        direct("resolve-library-id", mapOf("libraryName" to "okhttp", "query" to "okhttp interceptors"))
        // Error handling: wrong arguments and an unknown tool come back as readable errors, never a crash.
        exposed.firstOrNull { it.tool.name == "read_wiki_structure" }?.let { t ->
            val (_, bad) = withContext(Dispatchers.IO) { host.call(t.fn, "{not json", exposed) }
            log("- invalid JSON arguments → error=${bad.isError}: ${oneLine(bad.text, 120)}")
        }
        val (_, unknown) = host.call("no_such_tool", "{}", exposed)
        log("- unknown tool → error=${unknown.isError}: ${oneLine(unknown.text, 120)}")

        // ---------------------------------------------------------------- 3-8. the autonomous loop with a real model
        val engine = ChatEngine { name -> System.getenv(name)?.takeIf { it.isNotBlank() } ?: BuildKeys.get(name) }
        suspend fun task(title: String, ask: String, only: (ExposedTool) -> Boolean) {
            val tools = exposed.filter(only)
            log()
            log("## $title")
            log("**User:** $ask")
            if (tools.isEmpty()) { log("(no tools connected for this task, skipped)"); return }
            val system = "You are MAGIN X, an assistant that uses tools to get real facts. Today is ${java.time.LocalDate.now()}.\n\n" + ToolText.rules(tools)
            val statuses = ArrayList<String>()
            var uses: List<ToolUse> = emptyList()
            val t0 = System.currentTimeMillis()
            val out = PluginAgent(engine, host).run(
                listOf(ChatEngine.Msg("system", system), ChatEngine.Msg("user", ask)), 0.3, "auto", false, tools,
                onText = { _, _ -> },
                onStatus = { s -> if (statuses.lastOrNull() != s) statuses += s },
                onTools = { list -> uses = list }
            )
            uses = out.tools
            log("Status shown in the app: ${statuses.joinToString(" → ")}")
            log("Tool calls made by the model (in order):")
            uses.forEachIndexed { i, u ->
                if (u.ok) realOk++
                log("${i + 1}. ${if (u.ok) "✅" else "❌"} ${u.icon} ${u.plugin} · `${u.tool}`(${u.args}) · ${u.ms} ms")
                log("   > ${oneLine(u.result, 200)}")
            }
            if (uses.isEmpty()) log("(the model answered without calling a tool)")
            val r = out.result
            log("**Engine:** ${r?.via ?: "none answered"} · total ${System.currentTimeMillis() - t0} ms")
            log("**Final answer:** ${oneLine(r?.text ?: "(no answer)", 700)}")
        }
        task(
            "3. Autonomous task: two dependent calls (Context7)",
            "Use your tools. First find the Context7 library ID for OkHttp. Then use that exact ID to fetch OkHttp's documentation " +
                "about interceptors. Then explain in 3 sentences how to add a logging interceptor, based only on what the docs returned."
        ) { it.plugin.id == "context7" }
        task(
            "4. Autonomous task: sequential research (DeepWiki)",
            "Using DeepWiki, look at the wiki structure of the GitHub repo square/okhttp, then ask DeepWiki how OkHttp's connection " +
                "pooling works. Give me 3 bullet points from the results and name the tools you used."
        ) { it.plugin.id == "deepwiki" }
        task(
            "5. Autonomous task: the model picks the tools itself (all servers)",
            "Find real Kotlin code on GitHub that creates an HttpLoggingInterceptor, and find the official Microsoft Learn page about " +
                "Kotlin on Android. Show one code line you found and the page title + URL."
        ) { true }
        log()
        log("**Total successful real tool calls: $realOk**")
        host.closeAll()
    }
}
