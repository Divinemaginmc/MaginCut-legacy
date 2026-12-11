package com.absolute.maginx.plugins

/** What the Discover tab offers: the built-in MCP starter pack, featured remote servers, and the official MCP Registry. */
object Catalog {

    // ------------------------------------------------------------------ starter pack (built-in MCP servers)

    val fetch = PluginDef(
        id = "fetch", name = "Fetch", icon = "🌐", kind = "native", native = "fetch", author = "MCP reference server",
        description = "Reads any web page or API and turns it into clean Markdown, so the AI can open links and read the latest info.",
        homepage = "https://github.com/modelcontextprotocol/servers/tree/main/src/fetch", source = "built-in", prefix = "fetch"
    )
    val memory = PluginDef(
        id = "memory", name = "Memory", icon = "🧠", kind = "native", native = "memory", author = "MCP reference server",
        description = "A knowledge graph the AI keeps about you and your projects (people, places, facts, how they're related), saved on this phone.",
        homepage = "https://github.com/modelcontextprotocol/servers/tree/main/src/memory", source = "built-in", prefix = "memory"
    )
    val thinking = PluginDef(
        id = "sequential-thinking", name = "Sequential Thinking", icon = "🪜", kind = "native", native = "thinking", author = "MCP reference server",
        description = "Lets the AI think step by step: plan, revise and branch its reasoning before answering hard problems.",
        homepage = "https://github.com/modelcontextprotocol/servers/tree/main/src/sequentialthinking", source = "built-in", prefix = "thinking"
    )
    val filesystem = PluginDef(
        id = "filesystem", name = "Filesystem", icon = "📁", kind = "native", native = "filesystem", author = "MCP reference server",
        description = "A private workspace folder in the app where the AI can create, read, edit and organise files (notes, code, drafts).",
        homepage = "https://github.com/modelcontextprotocol/servers/tree/main/src/filesystem", source = "built-in", prefix = "fs"
    )
    val github = PluginDef(
        id = "github", name = "GitHub", icon = "🐙", kind = "native", native = "github", author = "MAGIN X",
        description = "Search repositories, read files, issues, pull requests, commits and releases. Free without a token; add one for code search and creating issues.",
        homepage = "https://docs.github.com/rest", source = "built-in", prefix = "github",
        settings = listOf(Setting("token", "GitHub token (optional)", secret = true, hint = "github.com/settings/tokens · fine-grained, read-only is enough for search"))
    )

    val starter: List<PluginDef> = listOf(fetch, memory, thinking, filesystem, github)

    // ------------------------------------------------------------------ Code pack (built-in, keyless developer tools)

    private fun code(id: String, name: String, icon: String, native: String, prefix: String, author: String, desc: String, home: String, settings: List<Setting> = emptyList()) =
        PluginDef(id = id, name = name, icon = icon, kind = "native", native = native, author = author, description = desc, homepage = home, source = "built-in", prefix = prefix, settings = settings)

    /** The AI's Linux (Termux / Codespace / cloud). Set up in Settings → Linux, which also installs this. */
    val linux: PluginDef = code("linux", "Linux", "🐧", "linux", "linux", "MAGIN X",
        "A real Linux for the AI: terminal, npm/npx, Python, files, dev-server previews and npm MCP servers. Runs in Termux on " +
            "your phone or your own free GitHub Codespace. Set it up in Settings → Linux.", "https://termux.dev")

    val code: List<PluginDef> = listOf(
        code("gitingest", "Gitingest", "🧾", "gitingest", "ingest", "MAGIN X (Gitingest-style)",
            "Turns any public GitHub repo or folder into one prompt-ready digest: summary, file tree and the key files' code.", "https://gitingest.com",
            listOf(Setting("token", "GitHub token (optional)", secret = true, hint = "Uses the GitHub plugin's token if empty"))),
        code("jina-reader", "Jina Reader", "📰", "jina", "reader", "Jina AI",
            "Reads any page, doc, GitHub file or forum thread as clean Markdown, even JavaScript-heavy sites.", "https://jina.ai/reader"),
        code("mdn", "MDN Web Docs", "🦖", "mdn", "mdn", "Mozilla",
            "The official HTML, CSS, JavaScript and Web API reference, searched and read live.", "https://developer.mozilla.org"),
        code("devdocs", "DevDocs", "📘", "devdocs", "devdocs", "freeCodeCamp",
            "API docs for 600+ languages and frameworks (React, Python, Kotlin, Rust, Go, Django…) in one place.", "https://devdocs.io"),
        code("jsdelivr", "jsDelivr", "🚀", "jsdelivr", "jsdelivr", "jsDelivr",
            "Exact, working CDN links for any npm package: no more guessed or broken <script> URLs.", "https://www.jsdelivr.com"),
        code("cdnjs", "cdnjs", "☁️", "cdnjs", "cdnjs", "Cloudflare",
            "Finds browser libraries (charts, 3D, animation, UI kits) and their latest CDN URLs.", "https://cdnjs.com"),
        code("npm", "npm Registry", "📦", "npm", "npm", "npm",
            "Real package versions, dependencies, licences, weekly downloads and READMEs from npm.", "https://www.npmjs.com"),
        code("pypi", "PyPI", "🐍", "pypi", "pypi", "Python Software Foundation",
            "Python package versions, supported Python, dependencies and READMEs from PyPI.", "https://pypi.org"),
        code("osv", "OSV Vulnerabilities", "🛡️", "osv", "osv", "Google · OSV.dev",
            "Checks packages against the open vulnerability database (npm, PyPI, Maven, Go, crates…) and tells you the fixed version.", "https://osv.dev"),
        code("stackoverflow", "Stack Overflow", "🧩", "stackoverflow", "so", "Stack Exchange",
            "Top-voted questions and accepted answers for errors and coding problems.", "https://stackoverflow.com"),
        code("vibe-check", "Vibe Check", "🧭", "vibecheck", "vibe", "MAGIN X (after PV-Bhat/vibe-check-mcp)",
            "A guardrail that makes the AI stop and question over-complicated, looping or off-target plans before it codes.", "https://github.com/PV-Bhat/vibe-check-mcp-server"),
        code("serena", "Serena (lite)", "🧠", "codenav", "serena", "MAGIN X (after oraios/serena)",
            "Semantic code navigation and editing in /workspace: find symbols and references, replace a function, insert a method.", "https://github.com/oraios/serena"),
        code("regex-lab", "Regex Lab", "🔣", "regex", "regex", "MAGIN X",
            "Regex101-style tester: every match, capture group and replacement, plus a plain-English explanation.", "https://regex101.com"),
        code("json-schema", "JSON Schema Validator", "🧱", "jsonschema", "json", "MAGIN X",
            "Finds JSON syntax errors and validates data against a JSON Schema with exact error paths.", "https://json-schema.org"),
        code("contrast", "Color Contrast (WCAG)", "🎨", "contrast", "color", "MAGIN X",
            "Checks text/background contrast against WCAG AA/AAA and suggests the nearest accessible colour.", "https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum"),
        code("mermaid", "Mermaid Diagrams", "🧜", "mermaid", "mermaid", "mermaid.ink",
            "Flowcharts, sequence, class, ER, state and Gantt diagrams rendered to images, with an editable link.", "https://mermaid.js.org"),
        code("excalidraw", "Excalidraw & Kroki", "✏️", "kroki", "kroki", "Kroki",
            "Hand-drawn Excalidraw sketches plus PlantUML, D2, Graphviz, BPMN and more, rendered to images.", "https://kroki.io"),
        code("devtools", "DevTools Inspector", "🎭", "webinspect", "devtools", "MAGIN X (Playwright-style)",
            "Opens pages or generated apps in a real mobile browser: console errors, overflow, accessibility and HTML problems.", "https://playwright.dev"),
        code("codesandbox", "CodeSandbox", "📦", "sandbox", "sandbox", "CodeSandbox",
            "Turns generated code into a live, editable sandbox link you can open, run and share.", "https://codesandbox.io"),
        linux
    )

    // ------------------------------------------------------------------ featured remote servers (free)

    val featured: List<PluginDef> = listOf(
        remote("deepwiki", "DeepWiki", "📚", "https://mcp.deepwiki.com/mcp", "Cognition",
            "Ask questions about any public GitHub repo and read its AI-written wiki. Free, no account.", "https://docs.devin.ai/work-with-devin/deepwiki-mcp"),
        remote("context7", "Context7", "📖", "https://mcp.context7.com/mcp", "Upstash",
            "Up-to-date, version-specific docs and code examples for thousands of libraries.", "https://context7.com",
            settings = listOf(Setting("api_key", "Context7 API key (optional, higher limits)", secret = true)),
            headers = mapOf("CONTEXT7_API_KEY" to "{api_key}")),
        remote("parallel-search", "Parallel Web Search", "🔎", "https://mcp.parallel.ai/mcp", "Parallel",
            "Web search with ranked, AI-ready results plus clean page fetching. Free without a key; add a Parallel API key for higher limits.", "https://docs.parallel.ai/integrations/mcp/search-mcp",
            settings = listOf(Setting("api_key", "Parallel API key (optional, higher limits)", secret = true, hint = "platform.parallel.ai → API keys. Leave empty for the free tier.")),
            headers = mapOf("Authorization" to "Bearer {api_key}")),
        remote("ms-learn", "Microsoft Learn", "🪟", "https://learn.microsoft.com/api/mcp", "Microsoft",
            "Searches official Microsoft docs and code samples (Azure, .NET, Windows, Microsoft 365).", "https://learn.microsoft.com/en-us/training/support/mcp"),
        remote("grep-app", "Grep (code search)", "🧬", "https://mcp.grep.app", "Vercel",
            "Search code across about a million public GitHub repos by text or regex.", "https://grep.app"),
        remote("gitmcp", "GitMCP", "🗂️", "https://gitmcp.io/docs", "GitMCP",
            "Docs, llms.txt and code from any public GitHub repo or Pages site, chosen at call time.", "https://gitmcp.io"),
        remote("github-official", "GitHub (official MCP)", "🐙", "https://api.githubcopilot.com/mcp/", "GitHub",
            "GitHub's own hosted server: issues, pull requests, code search, Actions. Needs a personal access token.", "https://github.com/github/github-mcp-server",
            settings = listOf(Setting("token", "GitHub personal access token", secret = true, required = true, hint = "github.com/settings/tokens")),
            headers = mapOf("Authorization" to "Bearer {token}")),
        remote("huggingface", "Hugging Face", "🤗", "https://huggingface.co/mcp", "Hugging Face",
            "Search models, datasets, Spaces and papers on the Hugging Face Hub.", "https://huggingface.co/settings/mcp",
            settings = listOf(Setting("token", "Hugging Face token (optional)", secret = true)),
            headers = mapOf("Authorization" to "Bearer {token}")),
        remote("cloudflare-helper", "Cloudflare helper", "🟧", "{worker}/mcp", "MAGIN X",
            "Your own free Cloudflare Worker: fetches pages from Cloudflare's network, keeps notes in KV, stores files in your " +
                "Telegram channel and runs on a schedule. Deploy it once (2 minutes), then paste its address and key.",
            "https://github.com/Divinemaginmc/Absolution-/tree/main/cloudflare-helper",
            settings = listOf(
                Setting("worker", "Worker address", required = true, hint = "https://maginx-helper.<you>.workers.dev"),
                Setting("key", "Helper key (MX_KEY)", secret = true, required = true, hint = "The MX_KEY secret you set when deploying.")
            ),
            headers = mapOf("Authorization" to "Bearer {key}"))
    )

    private fun remote(
        id: String, name: String, icon: String, url: String, author: String, desc: String, home: String,
        settings: List<Setting> = emptyList(), headers: Map<String, String> = emptyMap()
    ) = PluginDef(
        id = id, name = name, icon = icon, kind = "mcp", url = url, transport = "streamable-http", author = author, description = desc,
        homepage = home, settings = settings, headers = headers, source = "featured", prefix = Manifest.slug(name, 16).replace('-', '_')
    )

    /** MCP servers published from the Owner Console (MxViewModel.syncRemote), listed after the featured ones. */
    @Volatile var remote: List<PluginDef> = emptyList()

    val featuredAll: List<PluginDef>
        get() = featured + remote.filter { r -> featured.none { it.id == r.id || it.url?.trimEnd('/') == r.url?.trimEnd('/') } }

    fun byId(id: String): PluginDef? = (starter + code + featuredAll).firstOrNull { it.id == id }

    /** GitMCP endpoint for one repo ("+ Attach Repo"): docs, llms.txt and code search for exactly that project. */
    fun gitMcpFor(owner: String, repo: String): PluginDef = PluginDef(
        id = "gitmcp-${Manifest.slug("$owner-$repo", 40)}", name = "$owner/$repo", icon = "🗂️", kind = "mcp", url = "https://gitmcp.io/$owner/$repo",
        transport = "streamable-http", author = "GitMCP", description = "Docs and code of github.com/$owner/$repo, via GitMCP.",
        homepage = "https://github.com/$owner/$repo", source = "repo", prefix = Manifest.slug(repo, 12).replace('-', '_') + "_repo"
    )

    /** owner/repo from a pasted github.com link (or "owner/repo"), else null. */
    fun parseRepo(text: String): Pair<String, String>? {
        val m = Regex("""(?:https?://)?(?:www\.)?github\.com/([A-Za-z0-9][\w.-]*)/([\w.-]+?)(?:\.git)?(?:[/?#][^\s]*)?(?=\s|$)""").find(text.trim()) ?: return null
        val owner = m.groupValues[1]
        val repo = m.groupValues[2]
        if (owner in setOf("settings", "orgs", "topics", "marketplace", "features", "login", "sponsors", "apps")) return null
        return owner to repo
    }

    // ------------------------------------------------------------------ network helpers (call off the main thread)

    const val REGISTRY = "https://registry.modelcontextprotocol.io/v0/servers"

    /** Search the official MCP Registry; only servers with a remote endpoint can run on a phone. */
    fun searchRegistry(query: String, limit: Int = 30): List<PluginDef> {
        val q = if (query.isBlank()) "" else "&search=${Net.enc(query.trim())}"
        val r = Net.request("$REGISTRY?version=latest&limit=${limit.coerceIn(1, 100)}$q", headers = mapOf("Accept" to "application/json"), timeoutMs = 20_000)
        if (!r.ok) throw IllegalStateException("The MCP Registry answered HTTP ${r.code}")
        return PJson.obj(r.body).list("servers").mapNotNull { it.asObj() }
            .filter { it.obj("_meta").obj("io.modelcontextprotocol.registry/official").str("status").let { s -> s == null || s == "active" } }
            .mapNotNull { e -> e.obj("server")?.let { Manifest.fromRegistry(it) } }
            .distinctBy { it.url }
    }

    /** Downloads a manifest (GitHub repo / URL) and imports it. */
    fun download(f: Manifest.Import.Fetch): Manifest.Import {
        var lastCode = 0
        for (u in f.urls) {
            val r = runCatching { Net.request(u, headers = mapOf("Accept" to "application/json"), timeoutMs = 20_000, maxBytes = 1_000_000) }.getOrNull() ?: continue
            lastCode = r.code
            if (!r.ok) continue
            val json = PJson.parseOrNull(r.body) ?: continue
            val res = Manifest.importJson(json)
            if (res is Manifest.Import.Plugins) {
                return Manifest.Import.Plugins(res.list.map { p -> p.copy(source = if (u.contains("githubusercontent")) "github" else "url", homepage = p.homepage.ifEmpty { f.label }) })
            }
            if (res !is Manifest.Import.Problem) return res
        }
        return Manifest.Import.Problem(
            if (f.urls.first().contains("githubusercontent")) "No maginx-plugin.json or server.json found in ${f.label}${if (lastCode != 0) " (HTTP $lastCode)" else ""}. " +
                "If it's an MCP server, paste its URL or MCP JSON instead."
            else "Couldn't read a plugin manifest at ${f.label}${if (lastCode != 0) " (HTTP $lastCode)" else ""}."
        )
    }
}
