package com.absolute.maginx.plugins

/**
 * The universal "Add" box (v-1:6): paste almost anything and MAGIN X works out what it is and how to run it on a phone.
 *
 *  - Commands: `npx -y @modelcontextprotocol/server-memory`, `uvx mcp-server-fetch`, `npm i @scope/pkg@1.2.0`,
 *    `mcp-get install filesystem`, `npx @smithery/cli install exa`, `docker run -i mcp/fetch`, `npx mcp-remote https://…`.
 *    Phones can't start programs, so each package is matched to: a server BUILT INTO the app (runs on the phone), the
 *    MAGIN X cloud bridge or the vendor's own hosted server (runs in the cloud), or a hosted endpoint listed for that
 *    package in the official MCP Registry. Only when none exists do we fall back to the "run it on a computer" guide.
 *  - Skills: `npx skills add owner/repo --skill pdf`, a GitHub repo / folder with SKILL.md files, a SKILL.md link.
 *    Skills become playbooks wired into the AI's prompt (see ai/Skills.kt).
 *  - Claude Code plugins: `/plugin marketplace add owner/repo`, `/plugin install name@marketplace`, or a repo that holds
 *    a plugin. Their skills, slash commands and remote MCP servers (.mcp.json) are converted; hooks/LSP are skipped.
 *  - GitHub repos with a maginx-plugin.json / server.json, MCP JSON and plain URLs keep working as before (Manifest).
 *
 * Network calls block: call [preview] / [claudePlugin] off the main thread.
 */
data class SkillPack(
    val id: String,
    val name: String,
    val description: String,
    val instruction: String,
    /** Where it came from, e.g. "obra/superpowers" or a URL. */
    val source: String,
    /** "skill" (SKILL.md) or "command" (a Claude slash command turned into a skill). */
    val kind: String = "skill"
)

/** One plugin listed in a Claude Code marketplace.json. [owner]/[repo] empty = can't be fetched from GitHub. */
data class MarketEntry(
    val name: String,
    val description: String,
    val category: String,
    val owner: String,
    val repo: String,
    val ref: String,
    val path: String
) {
    val supported: Boolean get() = owner.isNotEmpty() && repo.isNotEmpty()
}

object Installer {

    /** Claude marketplaces the user added (name -> owner/repo); kept by the view model. */
    @Volatile var markets: Map<String, String> = emptyMap()

    /** https://<project>.supabase.co, for the MAGIN X cloud bridge (maginx-mcp). Set by the view model. */
    @Volatile var cloudBase: String = ""

    val KNOWN_MARKETS = mapOf(
        "claude-plugins-official" to "anthropics/claude-plugins-official",
        "anthropic-agent-skills" to "anthropics/skills",
        "superpowers-marketplace" to "obra/superpowers-marketplace"
    )

    const val MAX_SKILLS = 30
    const val MAX_SKILL_CHARS = 20_000

    // ------------------------------------------------------------------ what did the user paste?

    sealed class Src {
        /** An npm / PyPI / Docker package that normally runs as a local MCP server. */
        data class Package(val pkg: String, val raw: String) : Src()
        /** A remote MCP server wrapped in a local proxy (`npx mcp-remote <url>`, supergateway --sse <url>). */
        data class Remote(val url: String) : Src()
        data class SkillsAdd(val owner: String, val repo: String, val path: String, val only: List<String>) : Src()
        data class MarketAdd(val owner: String, val repo: String) : Src()
        data class ClaudeInstall(val plugin: String, val market: String) : Src()
        data class Repo(val owner: String, val repo: String, val ref: String, val path: String) : Src()
        data class SkillFile(val url: String) : Src()
    }

    private val RUNNERS = setOf("npx", "bunx", "uvx", "pipx", "pnpx")
    private val PKG_RX = Regex("^(@[a-z0-9][\\w.-]*/)?[a-z0-9][\\w.-]*(@[\\w.^~<>=*-]+)?$", RegexOption.IGNORE_CASE)
    private val REPO_RX = Regex("^([A-Za-z0-9][\\w.-]*)/([\\w.-]+?)(?:\\.git)?$")

    /** Understands the commands and links listed above; null = let [Manifest.import] handle it (JSON, URLs, ...). */
    fun detect(raw: String): Src? {
        val text = raw.trim().removePrefix("$").trim()
        if (text.isEmpty() || text.startsWith("{") || text.startsWith("[")) return null
        val line = text.lineSequence().first().trim()
        val w = line.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { it.trim('"', '\'') }
        if (w.isEmpty()) return null

        // Claude Code: "/plugin marketplace add owner/repo", "/plugin install name@market", "claude plugin install ..."
        val cl = when {
            w[0] == "/plugin" -> w.drop(1)
            w[0] == "claude" && w.getOrNull(1) == "plugin" -> w.drop(2)
            else -> null
        }
        if (cl != null) {
            if (cl.getOrNull(0) == "marketplace" && cl.getOrNull(1) == "add") {
                val r = repoOf(cl.getOrNull(2) ?: return null) ?: return null
                return Src.MarketAdd(r.first, r.second)
            }
            if (cl.getOrNull(0) == "install" || cl.getOrNull(0) == "i") {
                val spec = cl.getOrNull(1) ?: return null
                return Src.ClaudeInstall(spec.substringBefore('@'), spec.substringAfter('@', ""))
            }
            return null
        }

        // Links
        if (line.startsWith("http://") || line.startsWith("https://") || line.startsWith("github.com/")) {
            val url = if (line.startsWith("http")) line else "https://$line"
            if (url.substringBefore('?').endsWith("SKILL.md", ignoreCase = true)) {
                return Src.SkillFile(rawUrl(url))
            }
            val gh = Regex("^https?://(?:www\\.)?github\\.com/([\\w.-]+)/([\\w.-]+?)(?:\\.git)?(?:/(?:tree|blob)/([^/]+)(?:/(.*))?)?/?(?:[?#].*)?$").find(url)
            if (gh != null) {
                val (owner, repo, ref, path) = gh.destructured
                if (owner in setOf("settings", "orgs", "topics", "marketplace", "features", "login", "sponsors", "apps")) return null
                return Src.Repo(owner, repo, ref, path.trim('/'))
            }
            return null // other URLs: MCP server or manifest (Manifest.import)
        }

        // Package managers and runners
        val t = w.toMutableList()
        fun firstArg(from: Int): String? = t.drop(from).firstOrNull { !it.startsWith("-") }
        when {
            t[0] in setOf("npm", "pnpm", "yarn", "bun") && t.getOrNull(1) in setOf("i", "install", "add") ->
                return firstArg(2)?.let { Src.Package(it, line) }
            t[0] in setOf("pip", "pip3") && t.getOrNull(1) == "install" -> return firstArg(2)?.let { Src.Package(it, line) }
            t[0] == "uv" && t.getOrNull(1) == "tool" && t.getOrNull(2) in setOf("install", "run") -> return firstArg(3)?.let { Src.Package(it, line) }
            t[0] == "uv" && t.getOrNull(1) == "pip" && t.getOrNull(2) == "install" -> return firstArg(3)?.let { Src.Package(it, line) }
            t[0] == "mcp-get" && t.getOrNull(1) == "install" -> return firstArg(2)?.let { Src.Package(it, line) }
            t[0] == "smithery" && t.getOrNull(1) == "install" -> return firstArg(2)?.let { Src.Package(it, line) }
            t[0] == "docker" -> {
                val image = dockerImage(t) ?: return null
                return Src.Package(image, line)
            }
        }
        val runnerEnd = when {
            t[0] in RUNNERS -> 1
            t[0] in setOf("pnpm", "yarn") && t.getOrNull(1) == "dlx" -> 2
            t[0] == "npm" && t.getOrNull(1) == "exec" -> 2
            t[0] == "pipx" && t.getOrNull(1) == "run" -> 2
            else -> -1
        }
        if (runnerEnd > 0) {
            // skip runner flags: -y, --yes, -q, --from X, -p X, --package X
            var i = runnerEnd
            while (i < t.size && t[i].startsWith("-")) {
                i += if (t[i] in setOf("--from", "-p", "--package", "--python", "--with")) 2 else 1
            }
            val prog = t.getOrNull(i) ?: return null
            val args = t.drop(i + 1)
            val base = norm(prog)
            when {
                base == "skills" || base == "add-skill" -> {
                    val rest = if (base == "skills") args.dropWhile { it != "add" }.drop(1) else args
                    val target = rest.firstOrNull { !it.startsWith("-") } ?: return null
                    val r = repoAndPath(target) ?: return null
                    val only = ArrayList<String>()
                    rest.forEachIndexed { k, a ->
                        if (a == "--skill" || a == "-s") rest.getOrNull(k + 1)?.split(',')?.let { only += it }
                        else if (a.startsWith("--skill=")) only += a.substringAfter('=').split(',')
                    }
                    return Src.SkillsAdd(r.first, r.second, r.third, only.map { it.trim() }.filter { it.isNotEmpty() })
                }
                base == "mcp-remote" || base == "@modelcontextprotocol/remote" -> {
                    return args.firstOrNull { it.startsWith("https://") || it.startsWith("http://") }?.let { Src.Remote(it) }
                }
                base == "supergateway" -> {
                    val k = args.indexOfFirst { it == "--sse" || it == "--streamableHttp" }
                    val u = args.getOrNull(k + 1)
                    return if (k >= 0 && u != null && u.startsWith("http")) Src.Remote(u) else null
                }
                base == "@michaellatman/mcp-get" || base == "mcp-get" || base == "@smithery/cli" || base == "smithery" -> {
                    val k = args.indexOf("install")
                    return args.drop(k + 1).firstOrNull { !it.startsWith("-") }?.let { Src.Package(it, line) }
                }
                else -> return Src.Package(prog, line)
            }
        }
        if (t[0] in setOf("node", "python", "python3", "deno", "bun", "java", "go", "cargo", "./")) return null

        // Bare names: "@scope/package", "mcp-server-fetch", "filesystem" -> package; "owner/repo" -> GitHub repo
        if (w.size == 1) {
            val s = w[0]
            if (s.startsWith("@") && PKG_RX.matches(s)) return Src.Package(s, s)
            REPO_RX.find(s)?.let { return Src.Repo(it.groupValues[1], it.groupValues[2], "", "") }
            if (PKG_RX.matches(s) && !Regex("\\.[a-z]{2,}$").containsMatchIn(s)) return Src.Package(s, s)
        }
        return null
    }

    /** "owner/repo", "github.com/owner/repo", "https://github.com/owner/repo(.git)" -> owner to repo. */
    fun repoOf(s: String): Pair<String, String>? = repoAndPath(s)?.let { it.first to it.second }

    /** Also keeps a folder: "owner/repo/skills/pdf" or ".../tree/main/skills/pdf" -> (owner, repo, "skills/pdf"). */
    fun repoAndPath(s: String): Triple<String, String, String>? {
        val c = s.trim().removePrefix("https://").removePrefix("http://").removePrefix("www.").removePrefix("github.com/").trimEnd('/')
        val parts = c.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val owner = parts[0]
        val repo = parts[1].removeSuffix(".git")
        if (!Regex("^[A-Za-z0-9][\\w.-]*$").matches(owner) || !Regex("^[\\w.-]+$").matches(repo)) return null
        var rest = parts.drop(2)
        if (rest.firstOrNull() in setOf("tree", "blob")) rest = rest.drop(2)
        return Triple(owner, repo, rest.joinToString("/"))
    }

    private fun dockerImage(t: List<String>): String? {
        val valueFlags = setOf("-e", "--env", "-v", "--volume", "--name", "-p", "--publish", "--network", "--mount", "-w", "--workdir", "--env-file", "--user", "-u", "--entrypoint")
        var i = t.indexOf("run").takeIf { it >= 0 }?.plus(1) ?: return null
        while (i < t.size) {
            val a = t[i]
            if (a in valueFlags) { i += 2; continue }
            if (a.startsWith("-")) { i++; continue }
            return a
        }
        return null
    }

    /** github.com/o/r/blob/ref/path -> raw.githubusercontent.com/o/r/ref/path; others unchanged. */
    fun rawUrl(url: String): String {
        val m = Regex("^https?://(?:www\\.)?github\\.com/([\\w.-]+)/([\\w.-]+)/(?:blob|tree)/([^/]+)/(.+)$").find(url) ?: return url
        val (o, r, ref, p) = m.destructured
        return "https://raw.githubusercontent.com/$o/$r/$ref/$p"
    }

    /** Lower-case package id without version / registry prefixes: "@Scope/Pkg@1.2" -> "@scope/pkg", "mcp/fetch:latest" -> "fetch". */
    fun norm(pkg: String): String {
        var p = pkg.trim().lowercase()
        p = p.removePrefix("docker.io/").removePrefix("ghcr.io/").removePrefix("mcp/")
        p = if (p.startsWith("@")) {
            val slash = p.indexOf('/')
            if (slash < 0) p else p.substring(0, slash + 1) + p.substring(slash + 1).substringBefore('@')
        } else p.substringBefore('@')
        p = p.substringBefore("==").substringBefore(">=").substringBefore("~=").substringBefore('[')
        if (!p.startsWith("@") || p.count { it == '/' } > 1) p = p.substringBefore(':') // docker tag
        return p.trim()
    }

    // ------------------------------------------------------------------ packages -> something a phone can run

    private val ALIASES: Map<String, String> = buildMap<String, String> {
        fun alias(key: String, vararg names: String) = names.forEach { this[it] = key }
        alias("filesystem", "@modelcontextprotocol/server-filesystem", "server-filesystem", "filesystem", "mcp-server-filesystem")
        alias("fetch", "@modelcontextprotocol/server-fetch", "mcp-server-fetch", "fetch", "server-fetch", "@kazuph/mcp-fetch", "fetcher-mcp")
        alias("memory", "@modelcontextprotocol/server-memory", "mcp-server-memory", "memory", "server-memory")
        alias("thinking", "@modelcontextprotocol/server-sequential-thinking", "sequential-thinking", "sequentialthinking",
            "mcp-server-sequential-thinking", "server-sequential-thinking")
        alias("github", "@modelcontextprotocol/server-github", "github", "github-mcp-server", "github/github-mcp-server", "server-github")
        alias("time", "mcp-server-time", "time", "@modelcontextprotocol/server-time", "server-time")
        alias("brave", "@modelcontextprotocol/server-brave-search", "@brave/brave-search-mcp-server", "brave-search", "brave-search-mcp",
            "server-brave-search", "brave-search-mcp-server")
        alias("context7", "@upstash/context7-mcp", "context7", "context7-mcp")
        alias("deepwiki", "mcp-deepwiki", "deepwiki", "@regenrek/deepwiki-mcp", "deepwiki-mcp")
        alias("huggingface", "huggingface", "hf-mcp-server", "@llmindset/hf-mcp-server", "@huggingface/mcp-server")
        alias("parallel", "parallel", "parallel-mcp", "parallel-search")
        alias("exa", "exa-mcp-server", "exa", "exa-mcp")
        alias("notion", "@notionhq/notion-mcp-server", "notion", "notion-mcp-server")
        alias("linear", "linear", "linear-mcp-server", "@tacticlaunch/mcp-linear", "mcp-linear")
        alias("sentry", "@sentry/mcp-server", "sentry", "mcp-server-sentry", "sentry-mcp")
    }

    private fun hosted(id: String, name: String, icon: String, url: String, desc: String, home: String) = PluginDef(
        id = id, name = name, icon = icon, kind = "mcp", url = url, transport = "streamable-http", author = name,
        description = desc, homepage = home, source = "cloud", prefix = Manifest.slug(name, 16).replace('-', '_')
    )

    /** A built-in, cloud-bridged or vendor-hosted equivalent for a well-known package, else null. */
    fun known(pkg: String): PluginDef? {
        val key = ALIASES[norm(pkg)] ?: ALIASES[norm(pkg).substringAfterLast('/')] ?: return null
        val featured = { id: String -> Catalog.featuredAll.firstOrNull { it.id == id } }
        return when (key) {
            "filesystem" -> Catalog.filesystem
            "fetch" -> Catalog.fetch
            "memory" -> Catalog.memory
            "thinking" -> Catalog.thinking
            "github" -> Catalog.github
            "time" -> featured("time") ?: cloudBase.takeIf { it.isNotBlank() }?.let {
                hosted("time", "Time", "🕒", "${it.trimEnd('/')}/functions/v1/maginx-mcp/time",
                    "Current time and time-zone conversion (the official time server, run by the MAGIN X cloud).", "https://github.com/modelcontextprotocol/servers/tree/main/src/time")
            }
            "brave" -> featured("brave-search") ?: cloudBase.takeIf { it.isNotBlank() }?.let {
                hosted("brave-search", "Brave Search", "🦁", "${it.trimEnd('/')}/functions/v1/maginx-mcp/brave",
                    "Web, news, image and video search with your own Brave Search API key, run by the MAGIN X cloud.", "https://brave.com/search/api/")
                    .copy(headers = mapOf("X-Brave-Key" to "{brave_key}"),
                        settings = listOf(Setting("brave_key", "Brave Search API key", secret = true, required = true, hint = "Free plan at api-dashboard.search.brave.com")))
            }
            "context7" -> featured("context7")
            "deepwiki" -> featured("deepwiki")
            "huggingface" -> featured("huggingface")
            "parallel" -> featured("parallel-search") ?: featured("parallel-mcp")
            "exa" -> hosted("exa", "Exa Search", "🔍", "https://mcp.exa.ai/mcp", "Web and code search from Exa, hosted by Exa.", "https://exa.ai")
            "notion" -> hosted("notion", "Notion", "📝", "https://mcp.notion.com/mcp", "Search, read and update your Notion pages and databases (sign in with Notion).", "https://developers.notion.com/docs/mcp")
            "linear" -> hosted("linear", "Linear", "📐", "https://mcp.linear.app/mcp", "Find, create and update Linear issues and projects (sign in with Linear).", "https://linear.app/docs/mcp")
            "sentry" -> hosted("sentry", "Sentry", "🛰️", "https://mcp.sentry.dev/mcp", "Look up Sentry errors, issues and releases (sign in with Sentry).", "https://docs.sentry.io/product/sentry-mcp/")
            else -> null
        }
    }

    /** The official MCP Registry entry that publishes this package AND a hosted endpoint, as a plugin. */
    fun fromRegistry(pkg: String): PluginDef? {
        val id = norm(pkg)
        val short = id.substringAfterLast('/')
        val q = short.removePrefix("mcp-server-").removePrefix("server-").removeSuffix("-mcp-server").removeSuffix("-mcp").ifBlank { short }
        val r = runCatching {
            Net.request("${Catalog.REGISTRY}?version=latest&limit=50&search=${Net.enc(q)}", headers = mapOf("Accept" to "application/json"), timeoutMs = 15_000)
        }.getOrNull() ?: return null
        if (!r.ok) return null
        val servers = PJson.obj(r.body).list("servers").mapNotNull { it.asObj()?.obj("server") }
        val exact = servers.firstOrNull { s -> s.list("packages").any { p -> p.asObj().str("identifier")?.let { norm(it) } == id } && s.list("remotes").isNotEmpty() }
            ?: servers.firstOrNull { s -> s.str("name")?.lowercase()?.substringAfterLast('/') == short && s.list("remotes").isNotEmpty() }
            ?: return null
        return Manifest.fromRegistry(exact)?.copy(source = "registry")
    }

    /** A package -> a plugin the phone can use, or the "run it on a computer" guide. */
    fun resolvePackage(pkg: String, raw: String): Manifest.Import {
        known(pkg)?.let { return Manifest.Import.Bundle(norm(pkg), noteFor(it), listOf(it), emptyList()) }
        fromRegistry(pkg)?.let { return Manifest.Import.Bundle(norm(pkg), noteFor(it), listOf(it), emptyList()) }
        return Manifest.command(norm(pkg).substringAfterLast('/'), raw)
    }

    fun noteFor(p: PluginDef): String = when {
        p.kind == "native" -> "📱 Built into MAGIN X: the same tools as this server, running right on your phone. No computer or key needed."
        p.url?.contains("/functions/v1/maginx-mcp/") == true -> "☁ Runs in the MAGIN X cloud, no computer needed."
        else -> "☁ Runs in the cloud on ${Manifest.hostOf(p.url ?: "")}, no computer needed."
    }

    // ------------------------------------------------------------------ the entry point

    fun preview(raw: String): Manifest.Import {
        val text = raw.trim()
        detect(text)?.let { return run(it) }
        if (text.startsWith("{")) {
            val j = PJson.obj(text.removePrefix("```json").removeSuffix("```"))
            if (j != null && serversOf(j) != null) {
                val (plugins, warnings) = fromMcpJson(j, "json")
                if (plugins.isNotEmpty()) return Manifest.Import.Bundle("MCP config", "Converted for your phone: every server below runs on the phone or in the cloud.", plugins, emptyList(), warnings)
            }
        }
        return when (val r = Manifest.import(text)) {
            is Manifest.Import.Fetch -> Catalog.download(r)
            is Manifest.Import.Command -> (detect(r.command) as? Src.Package)?.let { resolvePackage(it.pkg, r.command) } ?: r
            else -> r
        }
    }

    fun run(src: Src): Manifest.Import = when (src) {
        is Src.Package -> resolvePackage(src.pkg, src.raw)
        is Src.Remote -> Manifest.Import.Bundle(Manifest.hostOf(src.url), "☁ A hosted MCP server: MAGIN X connects to it directly, no proxy needed.",
            listOf(Manifest.mcpFromUrl(src.url, Manifest.nameFromUrl(src.url), emptyMap(), "url")), emptyList())
        is Src.SkillsAdd -> scanRepo(src.owner, src.repo, "", src.path, src.only)
        is Src.MarketAdd -> market(src.owner, src.repo)
        is Src.ClaudeInstall -> claudeInstall(src.plugin, src.market)
        is Src.Repo -> scanRepo(src.owner, src.repo, src.ref, src.path)
        is Src.SkillFile -> {
            val r = runCatching { Net.request(src.url, timeoutMs = 20_000, maxBytes = 400_000) }.getOrNull()
            val name = src.url.substringBeforeLast('/').substringAfterLast('/').ifBlank { "skill" }
            val pack = r?.takeIf { it.ok }?.let { parseSkill(it.body, name, src.url) }
            if (pack == null) Manifest.Import.Problem("Couldn't read a skill at ${src.url}${r?.let { " (HTTP ${it.code})" } ?: ""}.")
            else Manifest.Import.Bundle(pack.name, "🧠 A skill: a playbook MAGIN X follows whenever a request fits it.", emptyList(), listOf(pack))
        }
    }

    // ------------------------------------------------------------------ GitHub repos (skills, Claude plugins, manifests)

    private val GH_HEADERS = mapOf("Accept" to "application/vnd.github+json", "User-Agent" to "MAGIN-X")

    private fun raw(owner: String, repo: String, ref: String, path: String) =
        "https://raw.githubusercontent.com/$owner/$repo/${ref.ifBlank { "HEAD" }}/" + path.split('/').joinToString("/") { Net.enc(it) }

    /** All file paths of a repo (one API call). null = the call failed; the Int is the HTTP status. */
    private fun tree(owner: String, repo: String, ref: String): Pair<List<String>?, Int> {
        val r = runCatching {
            Net.request("https://api.github.com/repos/$owner/$repo/git/trees/${Net.enc(ref.ifBlank { "HEAD" })}?recursive=1", headers = GH_HEADERS, timeoutMs = 20_000, maxBytes = 8_000_000)
        }.getOrNull() ?: return null to 0
        if (!r.ok) return null to r.code
        val list = PJson.obj(r.body).list("tree").mapNotNull { it.asObj() }.filter { it.str("type") == "blob" }.mapNotNull { it.str("path") }
        return list to 200
    }

    /**
     * Looks inside a repo (or one folder of it) and converts what it finds:
     * maginx-plugin.json / server.json -> plugin; .claude-plugin/marketplace.json -> marketplace; SKILL.md -> skills;
     * commands/NAME.md -> slash-command skills; .mcp.json -> MCP plugins. Nothing usable -> the repo's docs via GitMCP.
     */
    fun scanRepo(owner: String, repo: String, ref: String, path: String, only: List<String> = emptyList(), label: String = ""): Manifest.Import {
        val title = label.ifBlank { if (path.isBlank()) "$owner/$repo" else "$owner/$repo/$path" }
        val (all, code) = tree(owner, repo, ref)
        if (all == null) {
            if (code == 404) return Manifest.Import.Problem("github.com/$owner/$repo${if (ref.isNotBlank()) " ($ref)" else ""} wasn't found. Check the name, or it may be private.")
            // Rate-limited (60 calls/hour without a token) or offline: fall back to the plain manifest check.
            val f = Manifest.Import.Fetch(listOf("maginx-plugin.json", ".maginx/plugin.json", "server.json").map { raw(owner, repo, ref, if (path.isBlank()) it else "$path/$it") }, "$owner/$repo")
            return when (val d = Catalog.download(f)) {
                is Manifest.Import.Problem -> Manifest.Import.Problem("GitHub didn't answer (HTTP $code; it allows 60 lookups an hour). Try again in a few minutes.")
                else -> d
            }
        }
        val base = path.trim('/')
        val files = all.filter { base.isEmpty() || it == base || it.startsWith("$base/") }.filterNot { skip(it) }
        val rel = { p: String -> if (base.isEmpty()) p else p.removePrefix("$base/") }
        // 1) MAGIN X / registry manifest at the root of that folder
        val manifest = listOf("maginx-plugin.json", ".maginx/plugin.json", "server.json").firstOrNull { m -> files.any { rel(it) == m } }
        if (manifest != null && only.isEmpty()) {
            val d = Catalog.download(Manifest.Import.Fetch(listOf(raw(owner, repo, ref, if (base.isEmpty()) manifest else "$base/$manifest")), "$owner/$repo"))
            if (d !is Manifest.Import.Problem) return d
        }
        // 2) a Claude marketplace
        if (files.any { rel(it) == ".claude-plugin/marketplace.json" } && only.isEmpty() && base.isEmpty()) {
            val m = market(owner, repo, ref)
            if (m is Manifest.Import.Market && m.entries.isNotEmpty()) {
                // A repo that is both a marketplace and one plugin (e.g. obra/superpowers): offer its own skills too.
                val hasOwnSkills = files.any { it.startsWith("skills/") && it.endsWith("/SKILL.md") }
                if (!hasOwnSkills) return m
            }
        }
        // 3) skills, slash commands, MCP configs
        val skillFiles = files.filter { it.endsWith("SKILL.md", ignoreCase = true) }
            .filter { only.isEmpty() || dirName(it).lowercase() in only.map { o -> o.lowercase() } }
            .sortedBy { it.count { c -> c == '/' } }
            .take(MAX_SKILLS)
        val commandFiles = if (only.isEmpty()) files.filter { Regex("(^|/)commands/[^/]+\\.md$").containsMatchIn(it) }.take(20) else emptyList()
        val mcpFiles = if (only.isEmpty()) files.filter { it.endsWith(".mcp.json") }.sortedBy { it.length }.take(6) else emptyList()
        val skills = ArrayList<SkillPack>()
        val warnings = ArrayList<String>()
        for (f in skillFiles) {
            val r = runCatching { Net.request(raw(owner, repo, ref, f), timeoutMs = 15_000, maxBytes = 400_000) }.getOrNull()
            if (r == null || !r.ok) { warnings += "Couldn't download $f"; continue }
            parseSkill(r.body, dirName(f).ifBlank { repo }, "$owner/$repo")?.let { s -> if (skills.none { it.id == s.id }) skills += s }
        }
        for (f in commandFiles) {
            val r = runCatching { Net.request(raw(owner, repo, ref, f), timeoutMs = 15_000, maxBytes = 200_000) }.getOrNull() ?: continue
            if (r.ok) parseCommand(r.body, f.substringAfterLast('/').removeSuffix(".md"), "$owner/$repo")?.let { s -> if (skills.none { it.id == s.id }) skills += s }
        }
        val plugins = ArrayList<PluginDef>()
        for (f in mcpFiles) {
            val r = runCatching { Net.request(raw(owner, repo, ref, f), timeoutMs = 15_000, maxBytes = 200_000) }.getOrNull() ?: continue
            val j = PJson.obj(r.body) ?: continue
            val (p, w) = fromMcpJson(j, "github")
            p.forEach { x -> if (plugins.none { it.id == x.id }) plugins += x.copy(homepage = x.homepage.ifBlank { "https://github.com/$owner/$repo" }) }
            warnings += w
        }
        if (only.isNotEmpty() && skills.isEmpty()) {
            return Manifest.Import.Problem("No skill called ${only.joinToString()} in $owner/$repo.")
        }
        if (skills.isEmpty() && plugins.isEmpty()) {
            return Manifest.Import.Bundle(
                title, "No plugin, skills or MCP config in this repo. You can still add its docs and code as a plugin (GitMCP), so MAGIN X can read and explain it.",
                listOf(Catalog.gitMcpFor(owner, repo)), emptyList(), warnings
            )
        }
        val parts = listOfNotNull(
            skills.count { it.kind == "skill" }.takeIf { it > 0 }?.let { "$it skill${if (it == 1) "" else "s"}" },
            skills.count { it.kind == "command" }.takeIf { it > 0 }?.let { "$it slash command${if (it == 1) "" else "s"}" },
            plugins.size.takeIf { it > 0 }?.let { "$it MCP server${if (it == 1) "" else "s"}" }
        )
        if (files.any { Regex("(^|/)hooks/").containsMatchIn(rel(it)) }) warnings += "Hooks are skipped (they run programs on a computer)."
        if (files.any { rel(it).endsWith(".lsp.json") }) warnings += "Language servers (LSP) are skipped."
        return Manifest.Import.Bundle(title, "Found ${parts.joinToString(", ")}. Skills plug straight into the AI; servers run on your phone or in the cloud.", plugins, skills, warnings.distinct())
    }

    private fun skip(p: String) = p.contains("node_modules/") || p.contains("/test/fixtures/") || p.startsWith(".git/") || p.contains("/__tests__/")

    private fun dirName(file: String): String = file.substringBeforeLast('/', "").substringAfterLast('/')

    // ------------------------------------------------------------------ SKILL.md / commands

    /** Front matter (between --- lines) -> simple key: value map, plus the body. Handles quoted and folded (>, |) values. */
    fun frontMatter(md: String): Pair<Map<String, String>, String> {
        val text = md.replace("\r\n", "\n").trimStart('\uFEFF')
        if (!text.startsWith("---")) return emptyMap<String, String>() to text
        val end = text.indexOf("\n---", 3)
        if (end < 0) return emptyMap<String, String>() to text
        val head = text.substring(3, end).trim('\n')
        val body = text.substring(end + 4).substringAfter('\n', "").trim()
        val out = LinkedHashMap<String, String>()
        val lines = head.split('\n')
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            val m = Regex("^([A-Za-z0-9_-]+):\\s*(.*)$").find(l)
            if (m == null) { i++; continue }
            val key = m.groupValues[1].lowercase()
            var v = m.groupValues[2].trim()
            if (v == ">" || v == "|" || v == ">-" || v == "|-" || v.isEmpty()) {
                val sb = StringBuilder()
                i++
                while (i < lines.size && (lines[i].startsWith(" ") || lines[i].startsWith("\t") || lines[i].isBlank())) {
                    sb.append(lines[i].trim()).append(if (v.startsWith("|")) "\n" else " ")
                    i++
                }
                out[key] = sb.toString().trim()
                continue
            }
            if ((v.startsWith("\"") && v.endsWith("\"") && v.length >= 2) || (v.startsWith("'") && v.endsWith("'") && v.length >= 2)) {
                v = v.substring(1, v.length - 1).replace("\\\"", "\"").replace("''", "'")
            }
            out[key] = v
            i++
        }
        return out to body
    }

    fun parseSkill(md: String, fallbackName: String, source: String): SkillPack? {
        val (fm, body) = frontMatter(md)
        val name = (fm["name"] ?: fallbackName).trim().take(60).ifBlank { return null }
        val desc = (fm["description"] ?: body.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("#") }.orEmpty()).trim().take(400)
        val instruction = body.trim().take(MAX_SKILL_CHARS)
        if (instruction.length < 20) return null
        return SkillPack("u_" + Manifest.slug(name, 40).replace('-', '_'), name, desc, instruction, source, "skill")
    }

    /** A Claude slash command (commands/name.md, $ARGUMENTS placeholders) -> a skill that runs when the user types /name. */
    fun parseCommand(md: String, name: String, source: String): SkillPack? {
        val (fm, body) = frontMatter(md)
        if (body.length < 20) return null
        val desc = (fm["description"] ?: "Runs when you type /$name").take(300)
        val instruction = "SLASH COMMAND /$name: when the user's message starts with /$name, follow these steps. Treat whatever they typed after " +
            "/$name as \$ARGUMENTS (and \$1, \$2 as its words). Skip steps that need tools you don't have and say so.\n\n" + body.take(MAX_SKILL_CHARS)
        return SkillPack("u_cmd_" + Manifest.slug(name, 36).replace('-', '_'), "/$name", desc, instruction, source, "command")
    }

    // ------------------------------------------------------------------ .mcp.json / MCP JSON with commands

    fun serversOf(j: Map<String, Any?>): Map<String, Any?>? =
        j.obj("mcpServers") ?: j.obj("servers") ?: j.obj("mcp").obj("servers")
            ?: j.takeIf { m -> m.isNotEmpty() && m.values.all { v -> v.asObj()?.let { o -> o.containsKey("url") || o.containsKey("command") || o.containsKey("serverUrl") } == true } }

    /** "${GITHUB_TOKEN}" / "$TOKEN" env placeholders -> {github_token} plugin settings. */
    fun envToSetting(v: String): String = v
        .replace(Regex("\\$\\{([A-Za-z_][A-Za-z0-9_]*)(?::-[^}]*)?\\}")) { "{" + it.groupValues[1].lowercase() + "}" }
        .replace(Regex("\\$([A-Z_][A-Z0-9_]{2,})")) { "{" + it.groupValues[1].lowercase() + "}" }

    /** Every server in an MCP config -> plugins (remote ones directly, local commands through [resolvePackage]). */
    fun fromMcpJson(j: Map<String, Any?>, source: String): Pair<List<PluginDef>, List<String>> {
        val servers = serversOf(j) ?: return emptyList<PluginDef>() to emptyList()
        val out = ArrayList<PluginDef>()
        val warn = ArrayList<String>()
        servers.forEach { (name, v) ->
            val s = v.asObj() ?: return@forEach
            val url = s.str("url") ?: s.str("serverUrl") ?: s.str("httpUrl")
            if (url != null) {
                val headers = (s.obj("headers") ?: emptyMap()).mapNotNull { (k, x) -> (x as? String)?.let { k to envToSetting(it) } }.toMap()
                out += Manifest.mcpFromUrl(envToSetting(url), name, headers, source, s.str("type") ?: s.str("transport"))
                return@forEach
            }
            val cmd = s.str("command") ?: return@forEach
            val line = (listOf(cmd) + s.list("args").mapNotNull { it as? String }).joinToString(" ")
            val src = detect(line)
            val res = when (src) {
                is Src.Package -> resolvePackage(src.pkg, line)
                is Src.Remote -> run(src)
                else -> null
            }
            val got = (res as? Manifest.Import.Bundle)?.plugins.orEmpty()
            if (got.isEmpty()) warn += "“$name” runs as a program ($line) and has no hosted version yet, so it needs a computer."
            got.forEach { p -> if (out.none { it.id == p.id }) out += p }
        }
        return out to warn
    }

    // ------------------------------------------------------------------ Claude Code marketplaces

    fun parseMarket(json: Map<String, Any?>, owner: String, repo: String, ref: String): Pair<String, List<MarketEntry>> {
        val name = json.str("name") ?: repo
        val root = json.obj("metadata").str("pluginRoot")?.trim('/')?.removePrefix("./").orEmpty()
        val entries = json.list("plugins").mapNotNull { it.asObj() }.mapNotNull { p ->
            val n = p.str("name") ?: return@mapNotNull null
            val desc = p.str("description").orEmpty()
            val cat = p.str("category").orEmpty()
            val src = p["source"]
            var o = ""; var r = ""; var rf = ""; var path = ""
            when (src) {
                is String -> {
                    val rel = src.trim().removePrefix("./").trim('/')
                    o = owner; r = repo; rf = ref
                    path = if (src.startsWith("./") || root.isEmpty()) rel else "$root/$rel"
                }
                is Map<*, *> -> {
                    val m = src.asObj()
                    when (m.str("source")) {
                        "github" -> repoOf(m.str("repo").orEmpty())?.let { o = it.first; r = it.second; rf = m.str("ref") ?: m.str("sha").orEmpty() }
                        "url", "git" -> repoOf(m.str("url").orEmpty().takeIf { it.contains("github.com") }.orEmpty())?.let { o = it.first; r = it.second; rf = m.str("ref").orEmpty() }
                        "git-subdir" -> repoOf(m.str("url").orEmpty().takeIf { it.contains("github.com") }.orEmpty())?.let {
                            o = it.first; r = it.second; rf = m.str("ref").orEmpty(); path = m.str("path").orEmpty().trim('/').removePrefix("./")
                        }
                    }
                }
            }
            MarketEntry(n, desc, cat, o, r, rf, path)
        }
        return name to entries
    }

    fun market(owner: String, repo: String, ref: String = ""): Manifest.Import {
        val r = runCatching { Net.request(raw(owner, repo, ref, ".claude-plugin/marketplace.json"), timeoutMs = 20_000, maxBytes = 3_000_000) }.getOrNull()
        if (r == null || !r.ok) {
            return Manifest.Import.Problem("No .claude-plugin/marketplace.json in $owner/$repo${r?.let { " (HTTP ${it.code})" } ?: ""}. If it's a single plugin, paste the repo link instead.")
        }
        val j = PJson.obj(r.body) ?: return Manifest.Import.Problem("The marketplace.json in $owner/$repo doesn't parse.")
        val (name, entries) = parseMarket(j, owner, repo, ref)
        return Manifest.Import.Market(name, "$owner/$repo", j.str("description") ?: j.obj("metadata").str("description").orEmpty(), entries)
    }

    fun claudeInstall(plugin: String, marketName: String): Manifest.Import {
        val candidates = if (marketName.isNotBlank()) {
            listOfNotNull(markets[marketName] ?: KNOWN_MARKETS[marketName] ?: repoOf(marketName)?.let { "${it.first}/${it.second}" })
        } else (markets.values + KNOWN_MARKETS.values).distinct()
        if (candidates.isEmpty()) {
            return Manifest.Import.Problem("MAGIN X doesn't know the marketplace “$marketName” yet. Paste its /plugin marketplace add owner/repo command first.")
        }
        for (c in candidates) {
            val (o, r) = repoOf(c) ?: continue
            val m = market(o, r) as? Manifest.Import.Market ?: continue
            val e = m.entries.firstOrNull { it.name.equals(plugin, ignoreCase = true) } ?: continue
            return claudePlugin(e)
        }
        return Manifest.Import.Problem("No plugin called “$plugin” in ${if (marketName.isBlank()) "the known marketplaces" else marketName}.")
    }

    fun claudePlugin(e: MarketEntry): Manifest.Import =
        if (!e.supported) Manifest.Import.Problem("“${e.name}” isn't hosted on GitHub (it installs with a local command), so MAGIN X can't convert it.")
        else scanRepo(e.owner, e.repo, e.ref, e.path, label = e.name)
}
