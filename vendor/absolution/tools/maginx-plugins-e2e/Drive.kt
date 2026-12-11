import com.absolute.maginx.ai.ChatEngine
import com.absolute.maginx.ai.Gateways
import com.absolute.maginx.ai.PluginAgent
import com.absolute.maginx.plugins.PluginHost
import com.absolute.maginx.plugins.ToolText
import kotlinx.coroutines.runBlocking
import java.io.File

var fails = 0
fun check(n: String, ok: Boolean, d: Any? = null) { if (!ok) fails++; println((if (ok) "PASS " else "FAIL ") + n + if (!ok) "  -> $d" else "") }

fun main() = runBlocking {
    val dir = File(System.getProperty("java.io.tmpdir"), "mx-e2e").apply { deleteRecursively(); mkdirs() }
    val host = PluginHost(File(dir, "plugins"), File(dir, "ws"))
    host.ensureStarter()
    val exposed = host.exposed()
    for (model in listOf("native", "gemini", "notools", "json")) {
        val engine = ChatEngine { k -> mapOf("NINEROUTER_URL" to "127.0.0.1:8130", "NINEROUTER_API_KEY" to "k", "NINEROUTER_MODEL" to model)[k] ?: "" }
        val base = listOf(ChatEngine.Msg("system", "You are MAGIN X.\n\n" + ToolText.rules(exposed)), ChatEngine.Msg("user", "remember I love Solo Leveling"))
        val statuses = ArrayList<String>()
        var lastTools = 0
        var deltas = 0
        val out = PluginAgent(engine, host).run(base, 0.7, Gateways.OWN_ROUTER, false, exposed,
            onText = { _, _ -> deltas++ }, onStatus = { statuses += it }, onTools = { lastTools = it.size })
        val text = out.result?.text
        println("[$model] text=$text | tools=${out.tools.map { it.plugin + ":" + it.tool + ":" + it.ok + ":" + it.args }} | status=$statuses | via=${out.result?.via}")
        when (model) {
            "native" -> check("native: 2 calls assembled, ids echoed, result fed back", text != null && text.contains("ids_ok=True") && out.tools.size == 2 && out.tools.all { it.ok } && text.contains("result="), text)
            "gemini" -> check("gemini: extra_content echoed", text?.contains("sig=SIG123") == true, text)
            "notools" -> check("400 -> text protocol, tool_result returned as user msg", text?.contains("FOUND role=user") == true && out.tools.size == 1 && out.tools[0].tool == "search_nodes", text)
            "json" -> check("non-streaming JSON tool call + fs write", text?.startsWith("Wrote it") == true && File(dir, "ws/notes/a.md").readText() == "# hi", text)
        }
        check("[$model] no <tool_call> leaks", text?.contains("<tool_call>") != true)
    }
    val mem = File(dir, "plugins/memory.jsonl").readText()
    check("memory saved by the model's call", mem.contains("Solo Leveling"), mem)
    println(if (fails == 0) "ALL E2E OK" else "$fails E2E FAILED")
}
