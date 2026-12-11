package com.absolute.maginx.linux

import org.json.JSONArray
import org.json.JSONObject

/**
 * Owner Console → Linux: which Linux tiers are on, the safety rules for commands the AI runs, the list of plugins
 * known to work, cloud quotas. And the pure decision "run it / ask the user first / never run it" for one command.
 * No Android code here, so it's unit-tested on the JVM.
 */
object LinuxRules {

    enum class Verdict { AUTO, ASK, BLOCK }

    data class Decision(val verdict: Verdict, val reason: String) {
        val needsOk: Boolean get() = verdict == Verdict.ASK
        val blocked: Boolean get() = verdict == Verdict.BLOCK
    }

    /** A plugin the owner tested: MAGIN X may start it without asking. */
    data class KnownPlugin(val id: String, val name: String, val command: String, val description: String, val icon: String = "🧩")

    data class Config(
        val on: Boolean = true,
        val termux: Boolean = true,
        val codespaces: Boolean = true,
        /** Owner's Vercel Sandbox: off until the owner turns it on. */
        val cloud: Boolean = false,
        /** Command prefixes (or "re:<regex>") that run without asking. */
        val auto: List<String> = DEFAULT_AUTO,
        /** Prefixes / regexes that always ask first (they win over a shorter auto match). */
        val ask: List<String> = DEFAULT_ASK,
        /** Regexes that never run. */
        val blocked: List<String> = DEFAULT_BLOCKED,
        val plugins: List<KnownPlugin> = DEFAULT_PLUGINS,
        /** Minutes of cloud Linux per person per month, and per session. */
        val cloudMinutes: Int = 30,
        val cloudSession: Int = 15,
        /** Shown on the Linux page (e.g. "Cloud is paused this week"). */
        val notice: String = ""
    ) {
        fun anyTier(): Boolean = on && (termux || codespaces || cloud)
    }

    val DEFAULT_AUTO = listOf(
        "ls", "pwd", "echo", "cat", "head", "tail", "wc", "grep", "rg", "find", "tree", "du", "df", "which", "whoami", "uname",
        "date", "file", "stat", "sort", "uniq", "cut", "diff", "cd", "mkdir", "touch", "cp", "mv", "true", "sleep", "printf",
        "basename", "dirname", "realpath", "jq", "sed", "awk", "tr", "xargs ls", "test", "[",
        "node", "python", "python3", "deno", "bun",
        "npm -v", "npm --version", "npm ls", "npm list", "npm view", "npm info", "npm run", "npm test", "npm start", "npm init -y", "npm outdated",
        "npx tsc", "npx prettier", "npx eslint", "npx vite build", "npx serve", "npx http-server",
        "pip list", "pip show", "pip3 list", "pip3 show",
        "git status", "git log", "git diff", "git show", "git branch", "git init", "git add", "git commit", "git checkout", "git switch",
        "git stash", "git remote -v", "git clone",
        "zip", "unzip", "tar", "gzip", "gunzip",
        "re:^curl\\s+(-[a-zA-Z]+\\s+)*['\"]?https?://(localhost|127\\.0\\.0\\.1)(:|/|['\"]?\\s*$)"
    )

    val DEFAULT_ASK = listOf(
        "npm install", "npm i", "npm ci", "npm add", "npm uninstall", "npm update", "npm publish", "npm exec", "npm link",
        "npx", "pnpm", "yarn", "bunx", "pip install", "pip3 install", "pip uninstall", "pipx", "uv", "uvx",
        "pkg", "apt", "apt-get", "dpkg",
        "git push", "git reset", "git clean", "git rebase", "git config",
        "rm", "rmdir", "chmod", "chown", "ln", "kill", "pkill", "killall", "curl", "wget", "ssh", "scp", "rsync", "nc",
        "env", "printenv", "set", "export", "sudo", "su", "crontab", "systemctl", "service", "docker",
        "termux-", "am ", "pm ", "cmd ", "settings ", "gh ",
        "node -e", "node --eval", "python -c", "python3 -c", "sed -i", "find / ", "xargs", "eval", "exec", "source", "."
    )

    val DEFAULT_BLOCKED = listOf(
        // rm -rf of the root, the home folder, or everything in the current folder's parent
        "rm\\s+(-[a-zA-Z]*\\s+)*-[a-zA-Z]*[rR][a-zA-Z]*\\s+(-[a-zA-Z]*\\s+)*(/|/\\*|~|~/|~/\\*|\\\$HOME|\\\$HOME/|\\\$HOME/\\*|\\.\\.|\\.\\./\\*)(\\s|;|&|\\||$)",
        ":\\s*\\(\\s*\\)\\s*\\{",                         // fork bomb
        "(^|[\\s;&|])mkfs",
        "dd\\s+[^;&|]*of=/dev/",
        ">\\s*/dev/(sd|block|mmcblk|nvme)",
        "chmod\\s+(-[a-zA-Z]+\\s+)*[0-7]{3,4}\\s+/(\\s|$)",
        // the bridge's own key and MAGIN X's private storage
        "\\.maginx/(bridge|config)\\.json", "MX_SECRET", "/data/data/com\\.absolute", "/data/user/0/com\\.absolute",
        // the phone's private data through Termux:API
        "termux-(sms-send|sms-list|telephony-call|call-log|contact-list|location|camera-photo|microphone-record)",
        // reverse shells
        "(bash|sh)\\s+-i\\s+[^;&|]*>&\\s*/dev/tcp/", "/dev/tcp/[0-9]",
        // GitHub tokens in the codespace
        "(echo|printf|cat)\\s+[^;&|]*\\$\\{?(GITHUB_TOKEN|GH_TOKEN)"
    )

    val DEFAULT_PLUGINS = listOf(
        KnownPlugin("everything", "Everything (test server)", "npx -y @modelcontextprotocol/server-everything", "Echo, sums and sample data: checks that Linux plugins work.", "🧪"),
        KnownPlugin("puppeteer-free-fetch", "Fetch (Python)", "uvx mcp-server-fetch", "Reads web pages as markdown (needs uv).", "🌐"),
        KnownPlugin("sqlite", "SQLite", "uvx mcp-server-sqlite --db-path data.db", "A small database the AI can query.", "🗄️"),
        KnownPlugin("git", "Git", "uvx mcp-server-git --repository .", "Git history and diffs for the workspace.", "🌿")
    )

    /** Declared after the defaults on purpose (objects initialise top to bottom). Set from the Owner Console config (mx_remote → linux). */
    @Volatile
    var config: Config = Config()

    // ------------------------------------------------------------------ Owner Console JSON

    /** Owner Console JSON → settings, every value clamped. null = defaults. */
    fun configFrom(o: JSONObject?): Config {
        if (o == null) return Config()
        fun list(key: String, def: List<String>): List<String> {
            val a = o.optJSONArray(key) ?: return def
            return (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { s -> s.isNotEmpty() && s.length <= 300 } }.take(300)
        }
        val plugins = o.optJSONArray("plugins")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val p = a.optJSONObject(i) ?: return@mapNotNull null
                val id = p.optString("id").trim().lowercase()
                val cmd = p.optString("command").trim()
                if (!Regex("^[a-z0-9][a-z0-9_-]{0,39}$").matches(id) || cmd.isEmpty() || cmd.length > 400) null
                else KnownPlugin(id, p.optString("name").ifBlank { id }.take(60), cmd, p.optString("description").take(200), p.optString("icon").ifBlank { "🧩" }.take(8))
            }.take(40)
        } ?: DEFAULT_PLUGINS
        return Config(
            on = o.optBoolean("on", true),
            termux = o.optBoolean("termux", true),
            codespaces = o.optBoolean("codespaces", true),
            cloud = o.optBoolean("cloud", false),
            // "extra_*" (what the Owner Console sends) add to the defaults; "auto"/"ask"/"blocked" replace them.
            auto = (list("auto", DEFAULT_AUTO) + list("extra_auto", emptyList())).distinct(),
            ask = (list("ask", DEFAULT_ASK) + list("extra_ask", emptyList())).distinct(),
            blocked = (list("blocked", DEFAULT_BLOCKED) + list("extra_blocked", emptyList())).distinct(),
            plugins = plugins,
            cloudMinutes = o.optInt("cloud_minutes", 30).coerceIn(0, 600),
            cloudSession = o.optInt("cloud_session", 15).coerceIn(5, 45),
            notice = o.optString("notice").take(300)
        )
    }

    fun toJson(c: Config): JSONObject = JSONObject()
        .put("on", c.on).put("termux", c.termux).put("codespaces", c.codespaces).put("cloud", c.cloud)
        .put("auto", JSONArray(c.auto)).put("ask", JSONArray(c.ask)).put("blocked", JSONArray(c.blocked))
        .put("cloud_minutes", c.cloudMinutes).put("cloud_session", c.cloudSession).put("notice", c.notice)

    // ------------------------------------------------------------------ decisions

    /** Splits a shell line into simple commands at ; && || | & and newlines, outside quotes. */
    fun segments(command: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var quote = '\u0000'
        var i = 0
        fun flush() { cur.toString().trim().takeIf { it.isNotEmpty() }?.let { out += it }; cur.setLength(0) }
        while (i < command.length) {
            val c = command[i]
            if (quote != '\u0000') {
                if (c == '\\' && quote == '"' && i + 1 < command.length) { cur.append(c).append(command[i + 1]); i += 2; continue }
                if (c == quote) quote = '\u0000'
                cur.append(c)
            } else when {
                c == '\'' || c == '"' -> { quote = c; cur.append(c) }
                c == '\\' && i + 1 < command.length -> { cur.append(c).append(command[i + 1]); i++ }
                c == ';' || c == '\n' || c == '|' || c == '&' -> {
                    // "2>&1" and ">&2" are redirections, not separators.
                    if (c == '&' && (cur.endsWith(">") || (i + 1 < command.length && command[i + 1] == '>'))) cur.append(c) else flush()
                }
                else -> cur.append(c)
            }
            i++
        }
        flush()
        return out
    }

    private val envAssign = Regex("^([A-Za-z_][A-Za-z0-9_]*=(\"[^\"]*\"|'[^']*'|\\S*)\\s+)+")

    /** "FOO=1 BAR=2 npm test" → "npm test"; "( cd x )" → "cd x". */
    fun core(segment: String): String = segment.trim().trimStart('(', '{', ' ').trimEnd(')', '}', ' ').replace(envAssign, "").trim()

    private fun matches(rule: String, seg: String): Int {
        if (rule.startsWith("re:")) {
            val rx = runCatching { Regex(rule.removePrefix("re:")) }.getOrNull() ?: return -1
            return if (rx.containsMatchIn(seg)) rule.length else -1
        }
        val r = rule.trim()
        if (r.isEmpty()) return -1
        // "termux-" / "am " style rules match as raw prefixes; plain words need a word end.
        val raw = r.endsWith("-") || rule.endsWith(" ")
        return when {
            seg == r -> r.length
            raw && seg.startsWith(rule.trimStart()) -> r.length
            seg.startsWith("$r ") || seg.startsWith("$r\t") -> r.length
            else -> -1
        }
    }

    /** Run without asking, ask first, or never run: one shell command. */
    fun decide(command: String, cfg: Config = config): Decision {
        val cmd = command.trim()
        if (cmd.isEmpty()) return Decision(Verdict.BLOCK, "Empty command.")
        if (cmd.length > 20_000) return Decision(Verdict.BLOCK, "That command is too long.")
        for (b in cfg.blocked) {
            val rx = runCatching { Regex(b) }.getOrNull() ?: continue
            if (rx.containsMatchIn(cmd)) return Decision(Verdict.BLOCK, "Blocked by the safety rules (${b.take(60)}).")
        }
        if (cmd.contains("$(") || cmd.contains('`')) return Decision(Verdict.ASK, "It runs a command inside another command.")
        var worst = Decision(Verdict.AUTO, "Only safe commands.")
        val segs = segments(cmd)
        for ((i, raw) in segs.withIndex()) {
            val seg = core(raw)
            if (seg.isEmpty()) continue
            val bestAuto = cfg.auto.maxOfOrNull { matches(it, seg) } ?: -1
            val bestAsk = cfg.ask.maxOfOrNull { matches(it, seg) } ?: -1
            val d = when {
                bestAsk >= 0 && bestAsk >= bestAuto -> Decision(Verdict.ASK, "\"${seg.take(60)}\" can change things outside the project or install software.")
                bestAuto >= 0 -> Decision(Verdict.AUTO, "safe")
                else -> Decision(Verdict.ASK, "\"${seg.take(60)}\" isn't on the safe list.")
            }
            // Something piped into a shell or interpreter runs whatever came before it.
            val pipedInto = i > 0 && Regex("^(sudo\\s+)?(ba|z|da)?sh(\\s|$)|^(node|python3?|perl|ruby)(\\s*$|\\s+-\\s*$)").containsMatchIn(seg)
            // "> ~/.bashrc" writes outside the project even with a harmless command in front.
            val target = redirect.findAll(raw).map { it.groupValues[2].trim('"', '\'') }.firstOrNull { it != "/dev/null" && !pathInWorkspace(it) }
            val dd = when {
                pipedInto -> Decision(Verdict.ASK, "It pipes into a shell.")
                target != null && d.verdict == Verdict.AUTO -> Decision(Verdict.ASK, "It writes outside the project folder ($target).")
                else -> d
            }
            if (dd.verdict.ordinal > worst.verdict.ordinal) worst = dd
        }
        return worst
    }

    private val redirect = Regex("(^|[^0-9&<>])>{1,2}\\s*([^\\s;&|<>]+)")

    private val outside = Regex("^(/|~|\\\$HOME)")

    /** Paths the AI may read and write freely: inside the workspace (relative) or /tmp. */
    fun pathInWorkspace(path: String): Boolean {
        val p = path.trim()
        if (p.isEmpty()) return true
        if (p.split('/').any { it == ".." }) return false
        if (p.startsWith("/tmp/") || p == "/tmp") return true
        if (p.startsWith("~/maginx/") || p == "~/maginx" || p.startsWith("/workspaces/maginx-linux/work")) return true
        return !outside.containsMatchIn(p)
    }

    /** The decision for one Linux tool call (args already parsed). */
    fun forTool(tool: String, args: Map<String, Any?>, cfg: Config = config): Decision {
        fun str(k: String) = args[k]?.toString().orEmpty()
        return when (tool) {
            "run_command" -> decide(str("command"), cfg)
            "start_process" -> decide(str("command"), cfg)
            "read_file", "list_files" -> {
                val p = str("path")
                if (cfg.blocked.any { b -> runCatching { Regex(b).containsMatchIn(p) }.getOrDefault(false) }) Decision(Verdict.BLOCK, "That file is private.")
                else Decision(Verdict.AUTO, "reading")
            }
            "write_file" -> {
                val p = str("path")
                when {
                    cfg.blocked.any { b -> runCatching { Regex(b).containsMatchIn(p) }.getOrDefault(false) } -> Decision(Verdict.BLOCK, "That file is private.")
                    pathInWorkspace(p) -> Decision(Verdict.AUTO, "inside the project")
                    else -> Decision(Verdict.ASK, "It writes outside the project folder ($p).")
                }
            }
            "add_mcp_server" -> {
                val c = str("command").trim()
                if (cfg.plugins.any { it.command == c }) Decision(Verdict.AUTO, "a plugin the owner tested")
                else decide(c, cfg).let { if (it.verdict == Verdict.AUTO) Decision(Verdict.ASK, "It starts a program that stays running.") else it }
            }
            else -> Decision(Verdict.AUTO, "status")
        }
    }

    /** Owner Console → Linux "known plugin" for an MCP name; null when the owner hasn't listed it. */
    fun known(command: String, cfg: Config = config): KnownPlugin? = cfg.plugins.firstOrNull { it.command == command.trim() }
}
