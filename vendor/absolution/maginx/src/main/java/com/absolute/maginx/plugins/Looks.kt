package com.absolute.maginx.plugins

/**
 * How each plugin is presented in the store: a category tag, an accent colour, a typical latency, an example prompt
 * and a small "code" visual (what the plugin does, shown as a terminal / code card).
 */
data class Look(
    val category: String,
    val accent: Long,
    val latencyMs: Int,
    val example: String,
    val code: String,
    val lang: String = "bash"
)

object Looks {
    private const val REPO = 0xFF22C55E
    private const val DOCS = 0xFF38BDF8
    private const val WEB = 0xFFA78BFA
    private const val PKG = 0xFFF59E0B
    private const val SEC = 0xFFEF4444
    private const val THINK = 0xFFEC4899
    private const val CODE = 0xFF14B8A6
    private const val DIAG = 0xFF818CF8
    private const val TEST = 0xFFF97316

    private val map: Map<String, Look> = mapOf(
        // ---- starter
        "fetch" to Look("WEB", WEB, 450, "Open techcrunch.com and tell me the top 3 stories",
            "fetch(\"https://news.site\")\n→ 200 text/html · 48 KB\n→ # Today's top stories\n  1. …", "bash"),
        "memory" to Look("MEMORY", THINK, 15, "Remember that my app is called Nova and uses Kotlin",
            "create_entities([{\n  name: \"Nova\", type: \"project\",\n  observations: [\"Kotlin\", \"Compose\"]\n}])", "js"),
        "sequential-thinking" to Look("THINK", THINK, 10, "Plan a chat app with offline sync step by step",
            "thought 1/5: split into data, sync, UI\nthought 2/5: Room + WorkManager\nthought 3/5 (revises 2): …\n✓ next_thought_needed=false", "bash"),
        "filesystem" to Look("FILES", CODE, 10, "Save this snippet to notes/auth.md",
            "write_file(\"/workspace/notes/auth.md\")\nedit_file(… dryRun) →\n- token = null\n+ token = load()", "diff"),
        "github" to Look("REPO", REPO, 380, "Show the latest release and open issues of facebook/react",
            "GET /repos/facebook/react/releases/latest\n→ v19.2.0 · 3 days ago\nGET /issues?state=open → 912", "bash"),
        // ---- code pack
        "gitingest" to Look("REPO", REPO, 2400, "Digest github.com/square/okhttp and explain how interceptors work",
            "Repository: square/okhttp (main)\nDirectory structure:\n  okhttp/src/…/Interceptor.kt\n==== FILE: README.md ====", "bash"),
        "jina-reader" to Look("WEB", WEB, 1600, "Read this docs page and summarise the API: https://docs.stripe.com/api",
            "GET https://r.jina.ai/https://docs.stripe.com\nTitle: Stripe API Reference\nMarkdown Content:\n## Authentication …", "bash"),
        "mdn" to Look("DOCS", DOCS, 520, "How do I cancel a fetch request? Use MDN",
            "const ctrl = new AbortController();\nfetch(url, { signal: ctrl.signal });\nctrl.abort(); // → AbortError", "js"),
        "devdocs" to Look("DOCS", DOCS, 700, "Look up Python's asyncio.gather in DevDocs",
            "devdocs_search(doc=\"python\", q=\"gather\")\n- asyncio.gather [Coroutines]\n  path: library/asyncio-task", "bash"),
        "jsdelivr" to Look("PKG", PKG, 330, "Give me the CDN link for the latest lucide",
            "<script src=\"https://cdn.jsdelivr.net/\n  npm/lucide@0.469.0/dist/umd/lucide.js\">\n</script>", "html"),
        "cdnjs" to Look("PKG", PKG, 300, "Find a lightweight chart library on cdnjs",
            "chart.js 4.4.1   Simple yet flexible charts\napexcharts 3.45  Interactive SVG charts\n→ https://cdnjs.cloudflare.com/…", "bash"),
        "npm" to Look("PKG", PKG, 400, "Compare zod and yup: versions, size and downloads",
            "$ npm view zod\nzod@3.24.1 · MIT · 0 deps\n31,204,551 downloads last week\nnpm i zod", "bash"),
        "pypi" to Look("PKG", PKG, 380, "What's the latest FastAPI and which Python does it need?",
            "$ pip index versions fastapi\nfastapi 0.115.6\nRequires-Python >=3.8\npip install fastapi", "bash"),
        "osv" to Look("SECURITY", SEC, 450, "Is lodash 4.17.15 safe to use?",
            "POST api.osv.dev/v1/query\n⚠ 3 vulnerabilities\n- GHSA-p6mc-m468-83gw [HIGH]\n  fixed in 4.17.19", "bash"),
        "stackoverflow" to Look("Q&A", DOCS, 600, "Why do I get 'Cannot read properties of undefined (reading map)'?",
            "✓ answered · score 412\nQ: Cannot read property 'map' of undefined\n✅ Accepted: initialise state = []", "bash"),
        "vibe-check" to Look("THINK", THINK, 5, "Before you rewrite everything, vibe check the plan",
            "VIBE CHECK\n1. Does every step serve the goal?\n2. Plan has 9 steps: smallest version?\n3. Kubernetes? The user asked for a form.", "bash"),
        "serena" to Look("CODE", CODE, 40, "In /workspace find every place login() is called",
            "find_symbol(\"UserRepo/login\")\nfun login(email: String) in repo.kt 12-30\nfind_referencing_symbols → 4 refs", "kotlin"),
        "regex-lab" to Look("CODE", CODE, 5, "Write and test a regex for international phone numbers",
            "/^\\+(\\d{1,3})\\s?(\\d{6,12})$/\n\"+81 9012345678\" → match\n  1=\"81\" 2=\"9012345678\"", "regex"),
        "json-schema" to Look("CODE", CODE, 5, "Validate this API response against my schema",
            "❌ 2 schema errors:\n- $.user.email: not a valid email\n- $.items[3]: missing required \"id\"", "bash"),
        "contrast" to Look("A11Y", CODE, 5, "Is #71717A text readable on #09090B?",
            "Contrast #71717A on #09090B = 4.12:1\n- Normal text AA  ❌\n- Large text AA   ✅\n→ use #8B8B94 (4.6:1)", "bash"),
        "mermaid" to Look("DIAGRAM", DIAG, 900, "Draw the login flow as a sequence diagram",
            "sequenceDiagram\n  App->>API: POST /login\n  API-->>App: 200 { token }\n  App->>Store: save(token)", "mermaid"),
        "excalidraw" to Look("DIAGRAM", DIAG, 1100, "Sketch my app architecture in hand-drawn style",
            "render_diagram(type=\"d2\")\nphone -> api: HTTPS\napi -> db: SQL\n→ ![Diagram](kroki.io/d2/png/…)", "bash"),
        "devtools" to Look("TEST", TEST, 4000, "Test the app you just made for errors and overflow",
            "Live browser check (412px)\n❌ 1 error: TypeError: btn is null (line 42)\n❌ Overflow: 530px on 412px\n⚠ 2 icon buttons without aria-label", "bash"),
        "codesandbox" to Look("TEST", TEST, 30, "Put this todo app in a sandbox I can share",
            "create_sandbox({ \"index.html\", \"app.js\" })\n→ codesandbox.io/api/v1/sandboxes/define?\n   parameters=N4Ig…", "bash"),
        // ---- featured remotes
        "deepwiki" to Look("REPO", REPO, 1800, "Ask DeepWiki how vercel/next.js handles caching",
            "ask_question(\"vercel/next.js\",\n  \"How does the fetch cache work?\")\n→ packages/next/src/server/lib/…", "js"),
        "context7" to Look("DOCS", DOCS, 900, "Use Context7: Tailwind v4 dark mode setup",
            "resolve-library-id(\"tailwindcss\")\n→ /tailwindlabs/tailwindcss.com\nget-library-docs(topic=\"dark mode\")", "js"),
        "parallel-search" to Look("WEB", WEB, 1500, "Search the web for Compose 1.8 release notes",
            "web_search(\"Jetpack Compose 1.8\")\n1. developer.android.com/jetpack/…\n2. android-developers.googleblog…", "bash"),
        "ms-learn" to Look("DOCS", DOCS, 1200, "How do I deploy a container to Azure? Use Microsoft Learn",
            "microsoft_docs_search(\"az containerapp up\")\n→ Quickstart: Deploy your first app…", "bash"),
        "grep-app" to Look("REPO", REPO, 1300, "Find real examples of useInfiniteQuery on GitHub",
            "searchGitHub(\"useInfiniteQuery(\")\nTanStack/query · examples/…/page.tsx:14\n  const q = useInfiniteQuery({", "js"),
        "gitmcp" to Look("REPO", REPO, 1400, "Read the docs of any repo, e.g. langchain-ai/langgraph",
            "gitmcp.io/{owner}/{repo}\nfetch_documentation → llms.txt\nsearch_code(\"StateGraph\")", "bash"),
        "github-official" to Look("REPO", REPO, 800, "List my open pull requests and their CI status",
            "list_pull_requests(state=\"open\")\n#42 feat: dark mode · ✓ checks\n#41 fix: crash · ✗ build", "bash"),
        "huggingface" to Look("AI", WEB, 1200, "Find the best small open model for text-to-speech",
            "model_search(task=\"text-to-speech\")\nhexgrad/Kokoro-82M · ♥ 4.1k\nsesame/csm-1b …", "bash")
    )

    fun of(p: PluginDef): Look = map[p.id]
        ?: p.native?.let { nv -> (Catalog.starter + Catalog.code).firstOrNull { it.native == nv }?.let { map[it.id] } }
        ?: map[p.id.substringBeforeLast('-')]
        ?: when {
        p.source == "repo" -> Look("REPO", REPO, 1400, "Explain how ${p.name} is structured",
            "gitmcp.io/${p.name}\nfetch_documentation()\nsearch_code(\"main\")", "bash")
        p.kind == "mcp" -> Look(guessCategory(p), WEB, 1000, "Use ${p.name} to help me",
            "POST ${p.url?.take(36) ?: "mcp"}\n{\"method\": \"tools/call\",\n \"params\": {\"name\": \"${p.tools.firstOrNull()?.name ?: "tool"}\"}}", "js")
        else -> Look(guessCategory(p), CODE, 500, "Use ${p.name} to help me",
            "${p.tools.firstOrNull()?.name ?: "call"}(${p.tools.firstOrNull()?.schema?.obj("properties")?.keys?.firstOrNull()?.let { "$it: …" } ?: ""})\n→ ${p.tools.size} tool(s)", "bash")
    }

    private fun guessCategory(p: PluginDef): String {
        val t = (p.name + " " + p.description).lowercase()
        return when {
            listOf("github", "repo", "git ").any { t.contains(it) } -> "REPO"
            listOf("doc", "wiki", "reference").any { t.contains(it) } -> "DOCS"
            listOf("search", "web", "browse", "scrape").any { t.contains(it) } -> "WEB"
            listOf("test", "browser", "playwright").any { t.contains(it) } -> "TEST"
            listOf("diagram", "chart", "draw").any { t.contains(it) } -> "DIAGRAM"
            listOf("package", "npm", "pip").any { t.contains(it) } -> "PKG"
            else -> "TOOL"
        }
    }

    /** Typical latency label, e.g. "~120ms" or "~2.4s". */
    fun latency(l: Look): String = if (l.latencyMs < 1000) "~${l.latencyMs}ms" else "~${"%.1f".format(l.latencyMs / 1000.0)}s"
}
