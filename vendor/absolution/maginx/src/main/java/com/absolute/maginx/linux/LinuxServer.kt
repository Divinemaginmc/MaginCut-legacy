package com.absolute.maginx.linux

import com.absolute.maginx.plugins.NativeRuntime
import com.absolute.maginx.plugins.ToolDef
import com.absolute.maginx.plugins.ToolResult
import com.absolute.maginx.plugins.b
import com.absolute.maginx.plugins.bool
import com.absolute.maginx.plugins.int
import com.absolute.maginx.plugins.n
import com.absolute.maginx.plugins.obj
import com.absolute.maginx.plugins.req
import com.absolute.maginx.plugins.s
import com.absolute.maginx.plugins.str

/**
 * The AI's Linux tools: a real shell, files, background processes / dev servers, and npm/pip MCP servers, running in
 * the user's Termux, their Codespace or the cloud sandbox (whichever Settings → Linux connected).
 * Owner Console → Linux decides what runs without asking ([LinuxRules]); blocked commands never reach the Linux.
 * [addMcp] connects an MCP server's tools to MAGIN X (PluginHost.addLinuxMcp).
 */
class LinuxServer(private val addMcp: (name: String, command: String) -> String) : NativeRuntime {

    override val tools = listOf(
        ToolDef(
            "run_command",
            "Run a shell command in the user's Linux and wait for it (max 85 s). Works like a terminal: npm, npx, node, " +
                "python, git, ls, cat, grep… The working folder is the project workspace. For installs or builds that take longer, " +
                "or anything that keeps running (dev servers, watchers), use start_process instead. Commands that install software " +
                "or touch things outside the project ask the user first.",
            obj(
                "command" to s("The shell command, e.g. \"npm create vite@latest app -- --template react\""),
                "cwd" to s("Folder inside the workspace (optional, default the workspace)"),
                "timeout_seconds" to n("Max seconds to wait (default 60, max 85)"),
                required = listOf("command")
            )
        ),
        ToolDef(
            "start_process",
            "Start a long-running command in the background: dev servers (npm run dev, npx serve, python -m http.server), " +
                "watchers, long installs. With a port it waits until the server answers and returns its preview address. " +
                "Read its output with process_logs, stop it with stop_process.",
            obj(
                "command" to s("The command, e.g. \"npm run dev -- --port 3000 --host 0.0.0.0\""),
                "port" to n("Port the server listens on (e.g. 3000). PORT and HOST=0.0.0.0 are set for it."),
                "cwd" to s("Folder inside the workspace (optional)"),
                "name" to s("Short label (optional)"),
                required = listOf("command")
            )
        ),
        ToolDef("process_logs", "Show the latest output of a background process and whether it's still running.",
            obj("id" to s("Process id from start_process, e.g. p1"), "lines" to n("How many lines (default 60, max 300)"), required = listOf("id")), readOnly = true),
        ToolDef("stop_process", "Stop a background process started with start_process.", obj("id" to s("Process id"), required = listOf("id"))),
        ToolDef("read_file", "Read a text file from the Linux (relative paths are inside the workspace).",
            obj("path" to s("File path"), required = listOf("path")), readOnly = true),
        ToolDef("write_file", "Create or overwrite a text file in the Linux (folders are created). Relative paths are inside the workspace.",
            obj("path" to s("File path, e.g. app/src/App.jsx"), "content" to s("The full file content"), "append" to b("Add to the end instead of replacing"),
                required = listOf("path", "content"))),
        ToolDef("list_files", "List a folder in the Linux (relative paths are inside the workspace).", obj("path" to s("Folder (default: the workspace)")), readOnly = true),
        ToolDef("linux_status", "Which Linux is connected (phone or cloud), Node version, running processes and MCP servers.", obj(), readOnly = true),
        ToolDef(
            "add_mcp_server",
            "Start an MCP server from npm or PyPI inside the Linux and connect its tools to MAGIN X (they're available from the " +
                "next message). Give the package or the full command, e.g. \"@modelcontextprotocol/server-everything\" or " +
                "\"uvx mcp-server-fetch\". Servers the owner tested start without asking.",
            obj("name" to s("Short name, e.g. everything"), "command" to s("Package name or full command"), required = listOf("name", "command"))
        )
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult {
        val cfg = LinuxRules.config
        if (!cfg.anyTier()) return ToolResult("The owner turned the Linux off for now. Tell the user it's unavailable.", true)
        val d = LinuxRules.forTool(tool, args, cfg)
        if (d.blocked) return ToolResult("NOT RUN: ${d.reason} Don't try to get around this; tell the user it isn't allowed.", true)
        return try {
            when (tool) {
                "linux_status" -> status()
                "run_command" -> {
                    val cmd = args.req("command")
                    val t = (args.int("timeout_seconds") ?: 60).coerceIn(1, 85)
                    val o = Linux.call("/run", mapOf("cmd" to cmd, "cwd" to args.str("cwd"), "timeout" to t), timeoutMs = t * 1000 + 8_000)
                    ToolResult(LinuxText.run(cmd, o), (o.int("code") ?: -1) != 0)
                }
                "start_process" -> {
                    val body = linkedMapOf<String, Any?>("cmd" to args.req("command"), "cwd" to args.str("cwd"), "name" to args.str("name"))
                    args.int("port")?.let { body["port"] = it; body["wait"] = 60 }
                    val o = Linux.call("/proc/start", body, timeoutMs = 95_000)
                    ToolResult(LinuxText.proc(o, Linux.link?.tier.orEmpty()))
                }
                "process_logs" -> ToolResult(LinuxText.proc(Linux.call("/proc/logs", mapOf("id" to args.req("id"), "lines" to (args.int("lines") ?: 60).coerceIn(5, 300))), Linux.link?.tier.orEmpty()))
                "stop_process" -> { Linux.call("/proc/stop", mapOf("id" to args.req("id"))); ToolResult("Stopped ${args.str("id")}.") }
                "read_file" -> {
                    val o = Linux.call("/read", mapOf("path" to args.req("path"), "max" to 60_000))
                    when {
                        o.bool("binary") == true -> ToolResult("${o.str("path")} is a binary file (${LinuxText.size((o["size"] as? Number)?.toLong() ?: 0)}).")
                        else -> ToolResult(o.str("content").orEmpty() + if (o.bool("truncated") == true) "\n…[file continues; only the first 60,000 characters shown]" else "")
                    }
                }
                "write_file" -> {
                    val content = args["content"]?.toString() ?: return ToolResult("content is required", true)
                    if (content.length > 2_000_000) return ToolResult("That file is too big to write in one go (max 2 MB).", true)
                    val o = Linux.call("/write", mapOf("path" to args.req("path"), "content" to content, "append" to (args.bool("append") ?: false)))
                    ToolResult("${if (o.bool("appended") == true) "Added to" else "Wrote"} ${o.str("path")} (${LinuxText.size((o["bytes"] as? Number)?.toLong() ?: 0)}).")
                }
                "list_files" -> ToolResult(LinuxText.ls(Linux.call("/ls", mapOf("path" to (args.str("path") ?: ".")))))
                "add_mcp_server" -> {
                    val name = Linux.mcpName(args.req("name"))
                    val cmd = Linux.commandFor(args.req("command"))
                    Linux.call("/mcp/start", mapOf("name" to name, "command" to cmd))
                    ToolResult(addMcp(name, cmd))
                }
                else -> ToolResult("Unknown tool: $tool", true)
            }
        } catch (e: Linux.BridgeError) {
            ToolResult(e.message ?: "The Linux didn't answer.", true)
        } catch (e: IllegalArgumentException) {
            ToolResult(e.message ?: "Bad arguments.", true)
        }
    }

    private fun status(): ToolResult {
        val l = try { Linux.ensure() } catch (e: Linux.BridgeError) { return ToolResult(e.message ?: Linux.notSetUp(), true) }
        val h = Linux.health(l) ?: return ToolResult("The Linux didn't answer.", true)
        return ToolResult(LinuxText.status(h, l))
    }
}
