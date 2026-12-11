package com.absolute.maginx.plugins

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater

/*
 * The "Code" plugin pack (v-1:4): built-in MCP-style servers for developers. All keyless, all run on the phone and
 * talk straight to public APIs: Jina Reader, MDN, jsDelivr + cdnjs, DevDocs, Stack Overflow, npm, PyPI, OSV,
 * a Gitingest-style repo digest, Mermaid / Kroki diagrams, a regex lab, a JSON Schema validator, a WCAG contrast
 * checker, Vibe Check and a CodeSandbox launcher.
 */

private fun getJson(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 20_000, maxBytes: Int = 6_000_000): Any? {
    val r = Net.request(url, headers = mapOf("Accept" to "application/json") + headers, timeoutMs = timeoutMs, maxBytes = maxBytes)
    if (r.code == 404) throw IllegalStateException("Not found (404): $url")
    if (r.code == 429) throw IllegalStateException("Rate limited by ${hostOf(url)} (429). Try again in a minute.")
    if (!r.ok) throw IllegalStateException("${hostOf(url)} answered HTTP ${r.code}: ${r.body.take(200)}")
    return PJson.parseOrNull(r.body) ?: throw IllegalStateException("${hostOf(url)} returned something that isn't JSON.")
}

private fun postJson(url: String, body: Any?): Any? {
    val r = Net.request(url, "POST", mapOf("Accept" to "application/json", "Content-Type" to "application/json"), PJson.str(body), timeoutMs = 20_000)
    if (!r.ok) throw IllegalStateException("${hostOf(url)} answered HTTP ${r.code}: ${r.body.take(200)}")
    return PJson.parseOrNull(r.body)
}

private fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/')

private fun clip(s: String, n: Int): String = if (s.length <= n) s else s.take(n) + "…"

private fun oneLine(s: String?): String = s.orEmpty().replace(Regex("\\s+"), " ").trim()

/** Runs [block] and turns any exception into a readable error result. */
private inline fun safely(block: () -> String): ToolResult = try {
    ToolResult(block())
} catch (e: IllegalArgumentException) {
    ToolResult(e.message ?: "Bad arguments", true)
} catch (e: Exception) {
    ToolResult(e.message ?: e.javaClass.simpleName, true)
}

// =========================================================================== Jina Reader

/** Any web page, doc, GitHub file or Stack Overflow thread as clean Markdown, via r.jina.ai (falls back to Fetch). */
class JinaReaderServer : NativeRuntime {
    override val tools = listOf(
        ToolDef(
            "read_url", "Read any web page, documentation page, GitHub file or Stack Overflow thread as clean Markdown (Jina Reader). " +
                "Better than fetch for JavaScript-heavy sites.",
            obj("url" to s("The page URL"), "max_length" to n("Max characters to return (default 8000)"), required = listOf("url")), readOnly = true
        )
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        val url = args.req("url").let { if (it.startsWith("http")) it else "https://$it" }
        val max = (args.int("max_length") ?: 8000).coerceIn(500, 15_000)
        val r = runCatching {
            Net.request("https://r.jina.ai/$url", headers = mapOf("Accept" to "text/plain", "X-Return-Format" to "markdown"), timeoutMs = 30_000)
        }.getOrNull()
        val text = if (r != null && r.ok && r.body.isNotBlank()) r.body else {
            val f = FetchServer().call("fetch", mapOf("url" to url, "max_length" to max.toLong()))
            if (f.isError) throw IllegalStateException(f.text)
            f.text
        }
        clip(text, max) + if (text.length > max) "\n\n[Truncated at $max characters]" else ""
    }
}

// =========================================================================== MDN

class MdnServer : NativeRuntime {
    override val tools = listOf(
        ToolDef("search_mdn", "Search MDN Web Docs (official HTML, CSS, JavaScript and Web API reference).",
            obj("query" to s("What to look up, e.g. 'fetch abort signal' or 'css container queries'"), required = listOf("query")), readOnly = true),
        ToolDef("read_mdn", "Read one MDN page as Markdown (syntax, parameters, examples, browser support notes).",
            obj("path" to s("MDN path or URL, e.g. /en-US/docs/Web/API/fetch"), "max_length" to n("Max characters (default 9000)"), required = listOf("path")), readOnly = true)
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        when (tool) {
            "search_mdn" -> {
                val q = args.req("query")
                val docs = getJson("https://developer.mozilla.org/api/v1/search?q=${Net.enc(q)}&locale=en-US&size=8").asObj().list("documents")
                if (docs.isEmpty()) "No MDN results for \"$q\"."
                else docs.mapNotNull { it.asObj() }.joinToString("\n\n") { d ->
                    "**${d.str("title")}** - ${d.str("mdn_url")}\n${clip(oneLine(d.str("summary")), 240)}"
                } + "\n\nRead one with read_mdn(path)."
            }
            else -> {
                val raw = args.req("path").trim()
                val path = raw.substringAfter("developer.mozilla.org").substringBefore('#').substringBefore('?').trimEnd('/')
                    .let { if (it.startsWith("/")) it else "/en-US/docs/$it" }
                val max = (args.int("max_length") ?: 9000).coerceIn(1000, 15_000)
                val doc = runCatching { getJson("https://developer.mozilla.org$path/index.json").asObj().obj("doc") }.getOrNull()
                val md = if (doc != null) buildString {
                    append("# ").append(doc.str("title")).append("\n\n")
                    doc.list("body").mapNotNull { it.asObj() }.forEach { sec ->
                        val v = sec.obj("value")
                        val title = v.str("title")
                        when (sec.str("type")) {
                            "prose" -> {
                                if (!title.isNullOrBlank()) append("## ").append(title).append("\n\n")
                                append(HtmlMd.convert(v.str("content").orEmpty(), "https://developer.mozilla.org$path/")).append("\n\n")
                            }
                            "browser_compatibility" -> append("## Browser compatibility\n\nSee https://developer.mozilla.org$path#browser_compatibility\n\n")
                            "specifications" -> v.list("specifications").mapNotNull { it.asObj() }.firstOrNull()?.let { sp ->
                                append("## Specification\n\n").append(sp.str("title")).append(" - ").append(sp.str("bcdSpecificationURL")).append("\n\n")
                            }
                        }
                    }
                } else {
                    val r = Net.request("https://developer.mozilla.org$path", timeoutMs = 20_000)
                    if (!r.ok) throw IllegalStateException("MDN page not found: $path")
                    HtmlMd.convert(r.body, r.url)
                }
                clip(md.trim(), max) + "\n\nSource: https://developer.mozilla.org$path"
            }
        }
    }
}

// =========================================================================== jsDelivr + cdnjs

class CdnServer(private val which: String = "both") : NativeRuntime {
    private val all = listOf(
        ToolDef("find_library", "Search cdnjs for browser libraries and get their latest CDN URLs.",
            obj("query" to s("Library name or keyword, e.g. 'chart', 'three', 'alpine'"), required = listOf("query")), readOnly = true),
        ToolDef("npm_cdn_link", "Resolve an npm package's latest (or a given) version on jsDelivr and get ready-to-paste <script>/<link> tags.",
            obj("package" to s("npm package name, e.g. 'lucide' or '@picocss/pico'"), "version" to s("Version or range (default latest)"), required = listOf("package")), readOnly = true)
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        when (tool) {
            "find_library" -> {
                val q = args.req("query")
                val res = getJson("https://api.cdnjs.com/libraries?search=${Net.enc(q)}&fields=version,description,homepage&limit=8").asObj().list("results")
                if (res.isEmpty()) "No cdnjs libraries match \"$q\"."
                else res.mapNotNull { it.asObj() }.joinToString("\n\n") { l ->
                    "**${l.str("name")}** ${l.str("version").orEmpty()} - ${clip(oneLine(l.str("description")), 140)}\n${l.str("latest")}"
                }
            }
            else -> {
                val pkg = args.req("package").trim()
                val spec = args.str("version")?.takeIf { it.isNotBlank() } ?: "latest"
                val ver = getJson("https://data.jsdelivr.com/v1/packages/npm/$pkg/resolved?specifier=${Net.enc(spec)}").asObj().str("version")
                    ?: throw IllegalStateException("jsDelivr has no version '$spec' of $pkg.")
                val ep = runCatching { getJson("https://data.jsdelivr.com/v1/packages/npm/$pkg@$ver/entrypoints").asObj().obj("entrypoints") }.getOrNull()
                val js = ep.obj("js").str("file")
                val css = ep.obj("css").str("file")
                buildString {
                    append("$pkg@$ver on jsDelivr\n")
                    if (js != null) append("<script src=\"https://cdn.jsdelivr.net/npm/$pkg@$ver$js\"></script>\n")
                    if (css != null) append("<link rel=\"stylesheet\" href=\"https://cdn.jsdelivr.net/npm/$pkg@$ver$css\">\n")
                    if (js == null && css == null) append("Package root: https://cdn.jsdelivr.net/npm/$pkg@$ver/\n")
                    append("ES module: import ... from \"https://cdn.jsdelivr.net/npm/$pkg@$ver/+esm\"\n")
                    append("Files: https://www.jsdelivr.com/package/npm/$pkg")
                }
            }
        }
    }

    override val tools = when (which) {
        "cdnjs" -> all.filter { it.name == "find_library" }
        "jsdelivr" -> all.filter { it.name == "npm_cdn_link" }
        else -> all
    }
}

// =========================================================================== DevDocs

class DevDocsServer : NativeRuntime {
    private var catalog: List<Map<String, Any?>>? = null
    private val indexes = ConcurrentHashMap<String, List<Map<String, Any?>>>()

    override val tools = listOf(
        ToolDef("devdocs_search", "Search DevDocs.io API documentation for one language/framework (react, python, kotlin, rust, go, node, css, tailwindcss, django, flutter...).",
            obj("doc" to s("Documentation set, e.g. 'react', 'python', 'kotlin', 'typescript'"), "query" to s("Function, class or topic"), required = listOf("doc", "query")), readOnly = true),
        ToolDef("devdocs_read", "Read one DevDocs page found with devdocs_search.",
            obj("doc" to s("Doc slug from the search result, e.g. 'python~3.12'"), "path" to s("Page path from the search result"), required = listOf("doc", "path")), readOnly = true)
    )

    private fun docs(): List<Map<String, Any?>> = catalog ?: getJson("https://devdocs.io/docs.json", maxBytes = 8_000_000).asList().mapNotNull { it.asObj() }.also { catalog = it }

    private fun resolve(doc: String): Map<String, Any?> {
        val q = doc.trim().lowercase().replace(' ', '~')
        val all = docs()
        return all.firstOrNull { it.str("slug") == q }
            ?: all.filter { it.str("slug").orEmpty().startsWith("$q~") || it.str("name").orEmpty().lowercase() == q }.maxByOrNull { it.str("mtime")?.toLongOrNull() ?: 0 }
            ?: all.firstOrNull { it.str("slug").orEmpty().startsWith(q) }
            ?: throw IllegalArgumentException("DevDocs has no '$doc' docs. Examples: react, python~3.12, kotlin, javascript, css, node, rust, go, django.")
    }

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        val d = resolve(args.req("doc"))
        val slug = d.str("slug")!!
        when (tool) {
            "devdocs_search" -> {
                val q = args.req("query").lowercase()
                val entries = indexes.getOrPut(slug) {
                    getJson("https://documents.devdocs.io/$slug/index.json?${d.str("mtime").orEmpty()}").asObj().list("entries").mapNotNull { it.asObj() }
                }
                val words = q.split(Regex("[\\s.]+")).filter { it.isNotBlank() }
                val hits = entries.map { e ->
                    val name = e.str("name").orEmpty().lowercase()
                    val score = when {
                        name == q -> 100
                        name.startsWith(q) -> 60
                        name.contains(q) -> 40
                        words.all { name.contains(it) } -> 20
                        else -> 0
                    } - name.length / 10
                    e to score
                }.filter { it.second > 0 }.sortedByDescending { it.second }.take(10)
                if (hits.isEmpty()) "Nothing in ${d.str("name")} ${d.str("version").orEmpty()} matches \"$q\"."
                else "${d.str("name")} ${d.str("version").orEmpty()} (doc '$slug'):\n" + hits.joinToString("\n") { (e, _) -> "- ${e.str("name")} [${e.str("type")}] path: ${e.str("path")}" } +
                    "\n\nRead one with devdocs_read(doc, path)."
            }
            else -> {
                val path = args.req("path").substringBefore('#')
                val r = Net.request("https://documents.devdocs.io/$slug/$path.html", timeoutMs = 20_000)
                if (!r.ok) throw IllegalStateException("DevDocs page not found: $slug/$path")
                clip(HtmlMd.convert("<article>${r.body}</article>", "https://devdocs.io/$slug/"), 12_000) + "\n\nSource: https://devdocs.io/$slug/$path"
            }
        }
    }
}

// =========================================================================== Stack Overflow

class StackOverflowServer : NativeRuntime {
    private val api = "https://api.stackexchange.com/2.3"

    override val tools = listOf(
        ToolDef("search_stackoverflow", "Search Stack Overflow for top-voted questions about an error or coding problem.",
            obj("query" to s("Error message or problem"), "tags" to s("Optional tags separated by ';', e.g. 'kotlin;android'"), required = listOf("query")), readOnly = true),
        ToolDef("get_answers", "Get the top answers (accepted first) of a Stack Overflow question, as Markdown.",
            obj("question_id" to n("Question id from search_stackoverflow"), required = listOf("question_id")), readOnly = true)
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        when (tool) {
            "search_stackoverflow" -> {
                val q = args.req("query")
                val tags = args.str("tags")?.takeIf { it.isNotBlank() }?.let { "&tagged=${Net.enc(it)}" }.orEmpty()
                val items = getJson("$api/search/advanced?order=desc&sort=relevance&q=${Net.enc(q.take(140))}$tags&site=stackoverflow&pagesize=8").asObj().list("items")
                if (items.isEmpty()) "No Stack Overflow questions match \"$q\"."
                else items.mapNotNull { it.asObj() }.joinToString("\n\n") { i ->
                    val ok = if (i.bool("is_answered") == true) "✓ answered" else "unanswered"
                    "**${unescape(i.str("title"))}** (id ${i.str("question_id")}, score ${i.str("score")}, ${i.str("answer_count")} answers, $ok)\n" +
                        "tags: ${i.list("tags").joinToString()} · ${i.str("link")}"
                } + "\n\nGet answers with get_answers(question_id)."
            }
            else -> {
                val id = args.int("question_id") ?: throw IllegalArgumentException("question_id is required")
                val items = getJson("$api/questions/$id/answers?order=desc&sort=votes&site=stackoverflow&pagesize=4&filter=withbody").asObj().list("items")
                    .mapNotNull { it.asObj() }.sortedByDescending { if (it.bool("is_accepted") == true) 1 else 0 }
                if (items.isEmpty()) "That question has no answers yet: https://stackoverflow.com/q/$id"
                else items.take(3).joinToString("\n\n---\n\n") { a ->
                    "${if (a.bool("is_accepted") == true) "✅ Accepted · " else ""}score ${a.str("score")}\n\n" + clip(HtmlMd.convert(a.str("body").orEmpty()), 4500)
                } + "\n\nSource: https://stackoverflow.com/q/$id (CC BY-SA)"
            }
        }
    }

    private fun unescape(s: String?): String = s.orEmpty().replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
}

// =========================================================================== npm + PyPI

class NpmServer : NativeRuntime {
    override val tools = listOf(
        ToolDef("npm_search", "Search the npm registry for packages.", obj("query" to s("Keywords"), required = listOf("query")), readOnly = true),
        ToolDef("npm_package", "Get an npm package's latest version, description, dependencies, licence, weekly downloads and (optionally) README.",
            obj("name" to s("Package name"), "readme" to b("Include the README (default false)"), required = listOf("name")), readOnly = true)
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        when (tool) {
            "npm_search" -> {
                val q = args.req("query")
                val objs = getJson("https://registry.npmjs.org/-/v1/search?text=${Net.enc(q)}&size=8").asObj().list("objects")
                if (objs.isEmpty()) "No npm packages match \"$q\"."
                else objs.mapNotNull { it.asObj()?.obj("package") }.joinToString("\n") { p ->
                    "- **${p.str("name")}** ${p.str("version")} - ${clip(oneLine(p.str("description")), 120)}"
                }
            }
            else -> {
                val name = args.req("name").trim()
                val p = getJson("https://registry.npmjs.org/${name.replace("/", "%2F")}/latest").asObj()
                    ?: throw IllegalStateException("npm has no package $name")
                val dl = runCatching { getJson("https://api.npmjs.org/downloads/point/last-week/$name").asObj().str("downloads") }.getOrNull()
                val deps = p.obj("dependencies")?.entries?.joinToString { "${it.key} ${it.value}" }.orEmpty()
                val repo = p.obj("repository").str("url") ?: p.str("repository")
                buildString {
                    append("**${p.str("name")}** ${p.str("version")}\n").append(oneLine(p.str("description"))).append('\n')
                    append("Licence: ${p.str("license") ?: "?"}")
                    if (dl != null) append(" · ${"%,d".format(dl.toLong())} downloads last week")
                    append('\n')
                    p.str("homepage")?.let { append("Homepage: $it\n") }
                    repo?.let { append("Repo: ${it.removePrefix("git+")}\n") }
                    p.obj("engines")?.let { append("Engines: ${it.entries.joinToString { e -> "${e.key} ${e.value}" }}\n") }
                    append("Dependencies: ${deps.ifBlank { "none" }}\n")
                    append("Install: npm i ${p.str("name")}")
                    if (args.bool("readme") == true) {
                        val readme = listOf("README.md", "readme.md", "Readme.md").firstNotNullOfOrNull { f ->
                            Net.request("https://cdn.jsdelivr.net/npm/$name@${p.str("version")}/$f", timeoutMs = 15_000).takeIf { it.ok }?.body
                        }
                        append("\n\n## README\n").append(clip(readme ?: "(no README)", 7000))
                    }
                }
            }
        }
    }
}

class PyPiServer : NativeRuntime {
    override val tools = listOf(
        ToolDef("pypi_package", "Get a Python package from PyPI: latest version, summary, Python versions, dependencies, links, recent releases and (optionally) README.",
            obj("name" to s("Package name"), "readme" to b("Include the README/long description (default false)"), required = listOf("name")), readOnly = true)
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        val name = args.req("name").trim()
        val j = getJson("https://pypi.org/pypi/${Net.enc(name)}/json", maxBytes = 12_000_000).asObj()
        val info = j.obj("info") ?: throw IllegalStateException("PyPI has no package $name")
        val releases = j.obj("releases")?.keys?.toList().orEmpty()
        buildString {
            append("**${info.str("name")}** ${info.str("version")}\n").append(oneLine(info.str("summary"))).append('\n')
            append("Requires Python: ${info.str("requires_python") ?: "any"} · Licence: ${clip(oneLine(info.str("license_expression") ?: info.str("license")), 60).ifBlank { "?" }}\n")
            info.obj("project_urls")?.entries?.take(5)?.forEach { append("${it.key}: ${it.value}\n") }
            val deps = info.list("requires_dist").mapNotNull { it as? String }
            append("Dependencies: ${if (deps.isEmpty()) "none" else deps.take(20).joinToString()}\n")
            append("Recent releases: ${releases.takeLast(6).reversed().joinToString()}\n")
            append("Install: pip install ${info.str("name")}")
            if (args.bool("readme") == true) append("\n\n## README\n").append(clip(info.str("description").orEmpty(), 7000))
        }
    }
}

// =========================================================================== OSV

class OsvServer : NativeRuntime {
    override val tools = listOf(
        ToolDef("osv_check", "Check a package (and version) against the OSV open-source vulnerability database.",
            obj(
                "name" to s("Package name, e.g. 'lodash', 'django', 'com.squareup.okhttp3:okhttp'"),
                "ecosystem" to mapOf("type" to "string", "enum" to listOf("npm", "PyPI", "Maven", "Go", "crates.io", "RubyGems", "NuGet", "Packagist", "Pub"), "description" to "Package ecosystem"),
                "version" to s("Exact version (optional: without it, all known vulnerabilities are listed)"),
                required = listOf("name", "ecosystem")
            ), readOnly = true),
        ToolDef("osv_get", "Get the details of one vulnerability (GHSA-..., CVE-..., PYSEC-...).", obj("id" to s("Vulnerability id"), required = listOf("id")), readOnly = true)
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        when (tool) {
            "osv_check" -> {
                val name = args.req("name")
                val eco = args.req("ecosystem")
                val ver = args.str("version")?.takeIf { it.isNotBlank() }
                val q = linkedMapOf<String, Any?>("package" to mapOf("name" to name, "ecosystem" to eco))
                if (ver != null) q["version"] = ver
                val vulns = postJson("https://api.osv.dev/v1/query", q).asObj().list("vulns").mapNotNull { it.asObj() }
                if (vulns.isEmpty()) "✅ No known vulnerabilities for $eco $name${ver?.let { "@$it" }.orEmpty()} in OSV."
                else "⚠ ${vulns.size} known vulnerabilit${if (vulns.size == 1) "y" else "ies"} for $eco $name${ver?.let { "@$it" }.orEmpty()}:\n" +
                    vulns.take(12).joinToString("\n") { v ->
                        val sev = v.obj("database_specific").str("severity") ?: v.list("severity").firstOrNull().asObj().str("score")?.let { "CVSS" } ?: "?"
                        val fixed = v.list("affected").mapNotNull { it.asObj() }.flatMap { a -> a.list("ranges").mapNotNull { it.asObj() } }
                            .flatMap { r -> r.list("events").mapNotNull { it.asObj()?.str("fixed") } }.distinct()
                        "- ${v.str("id")} [$sev] ${clip(oneLine(v.str("summary") ?: v.str("details")), 140)}" +
                            (if (fixed.isNotEmpty()) " · fixed in ${fixed.take(3).joinToString()}" else " · no fix listed")
                    } + "\n\nDetails: osv_get(id) or https://osv.dev/list?q=$name"
            }
            else -> {
                val id = args.req("id").trim()
                val v = getJson("https://api.osv.dev/v1/vulns/${Net.enc(id)}").asObj()
                buildString {
                    append("**${v.str("id")}** ${v.str("summary").orEmpty()}\n")
                    append("Aliases: ${v.list("aliases").joinToString().ifBlank { "none" }} · Published ${v.str("published")?.take(10)}\n\n")
                    append(clip(v.str("details").orEmpty(), 3500)).append("\n\n")
                    v.list("references").mapNotNull { it.asObj()?.str("url") }.take(4).forEach { append("- $it\n") }
                    append("https://osv.dev/vulnerability/${v.str("id")}")
                }
            }
        }
    }
}

// =========================================================================== Repo digest (Gitingest-style)

/** Compresses a public GitHub repo into one prompt-friendly digest: summary, directory tree, then file contents. */
class RepoDigestServer(private val token: () -> String) : NativeRuntime {
    override val tools = listOf(
        ToolDef(
            "digest_repo", "Turn a public GitHub repository (or one folder of it) into a single text digest: summary, file tree and the most " +
                "important files' contents (Gitingest-style). Use it before explaining or changing someone's code.",
            obj(
                "repo" to s("owner/repo or a github.com URL"),
                "path" to s("Only this folder (optional), e.g. 'src/main'"),
                "include" to s("Only files whose path contains one of these comma-separated parts, e.g. '.kt,.gradle' (optional)"),
                "max_chars" to n("Size of the digest (default 14000, max 15000)"),
                required = listOf("repo")
            ), readOnly = true
        )
    )

    private val textExt = setOf(
        "kt", "kts", "java", "js", "jsx", "ts", "tsx", "mjs", "cjs", "py", "rb", "go", "rs", "c", "h", "cpp", "hpp", "cs", "swift", "dart", "php",
        "html", "css", "scss", "vue", "svelte", "json", "yaml", "yml", "toml", "xml", "gradle", "md", "txt", "sh", "sql", "lua", "ex", "exs", "properties", "cfg", "ini"
    )
    private val skipDirs = listOf("node_modules/", "dist/", "build/", ".git/", "vendor/", ".idea/", "__pycache__/", ".next/", "target/", "out/", "coverage/", ".gradle/")
    private val keyFiles = listOf("readme.md", "package.json", "build.gradle.kts", "build.gradle", "settings.gradle.kts", "pyproject.toml", "requirements.txt", "cargo.toml", "go.mod", "pom.xml", "androidmanifest.xml", "pubspec.yaml", "index.html", "main.py", "app.py")

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        val m = Regex("""(?:github\.com/)?([\w.-]+)/([\w.-]+?)(?:\.git)?(?:/(?:tree|blob)/([^/\s]+)(/[^\s]*)?)?/?$""").find(args.req("repo").trim().removePrefix("https://").removePrefix("http://"))
            ?: throw IllegalArgumentException("Give the repo as owner/repo or a github.com link.")
        val (owner, repo) = m.destructured
        val urlPath = m.groupValues[4].trim('/')
        val h = linkedMapOf("Accept" to "application/vnd.github+json")
        token().trim().takeIf { it.isNotEmpty() }?.let { h["Authorization"] = "Bearer $it" }
        // GitHub API first (details + exact tree); if it refuses (hourly limit) the keyless file list keeps this working.
        val api = runCatching {
            val meta = getJson("https://api.github.com/repos/$owner/$repo", h).asObj()
            val b = m.groupValues[3].ifBlank { meta.str("default_branch") ?: "main" }
            val tree = getJson("https://api.github.com/repos/$owner/$repo/git/trees/$b?recursive=1", h, maxBytes = 15_000_000).asObj()
            Triple(meta, b, tree.list("tree").mapNotNull { it.asObj() }.filter { it.str("type") == "blob" }
                .map { it.str("path").orEmpty() to (it.str("size")?.toLongOrNull() ?: 0L) })
        }.getOrNull()
        val meta = api?.first
        val branch = api?.second ?: m.groupValues[3].ifBlank { "HEAD" }
        val allFiles = api?.third ?: GitHubAccess.snapshot(owner, repo, m.groupValues[3]).files
        val folder = (args.str("path")?.trim('/')?.takeIf { it.isNotBlank() } ?: urlPath).let { if (it.isBlank()) "" else "$it/" }
        val include = args.str("include")?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotBlank() }.orEmpty()
        val files = allFiles
            .filter { (p, _) -> p.startsWith(folder) && skipDirs.none { d -> p.startsWith(d) || p.contains("/$d") } }
        val max = (args.int("max_chars") ?: 14_000).coerceIn(2000, 15_000)
        val treeText = files.take(400).joinToString("\n") { "  " + it.first.removePrefix(folder) } + if (files.size > 400) "\n  … ${files.size - 400} more" else ""
        val candidates = files.filter { (p, size) ->
            val ext = p.substringAfterLast('.', "").lowercase()
            size in 1..60_000 && ext in textExt && !p.endsWith(".min.js") && !p.endsWith("lock.json") && !p.endsWith(".lock") &&
                (include.isEmpty() || include.any { p.lowercase().contains(it) })
        }.sortedWith(compareBy({ (p, _) -> keyFiles.indexOf(p.substringAfterLast('/').lowercase()).let { if (it < 0) 99 else it } }, { (p, _) -> p.count { it == '/' } }, { it.second }))
        val out = StringBuilder()
        out.append("Repository: $owner/$repo (branch $branch)").append(if (folder.isNotEmpty()) " · folder $folder" else "").append('\n')
        if (meta != null) out.append("${oneLine(meta.str("description"))}\n★ ${meta.str("stargazers_count")} · ${meta.str("language") ?: "?"} · ${files.size} files\n\n")
        else out.append("${files.size} files (read without the GitHub API: its hourly limit is used up)\n\n")
        out.append("Directory structure:\n").append(clip(treeText, max / 3)).append("\n\n")
        var used = 0
        for ((p, _) in candidates) {
            if (out.length > max - 400) break
            val body = GitHubAccess.readFile(owner, repo, branch, p) ?: continue
            val room = max - out.length - 120
            if (room < 300) break
            out.append("================ FILE: $p ================\n").append(clip(body, room)).append("\n\n")
            used++
        }
        out.append("[Digest: $used of ${candidates.size} text files included. Ask for a folder or include filter to see others.]")
        out.toString()
    }
}

// =========================================================================== Diagrams (Mermaid / Kroki)

class DiagramServer(private val which: String = "both") : NativeRuntime {
    private val kinds = listOf("plantuml", "graphviz", "d2", "excalidraw", "c4plantuml", "bpmn", "nomnoml", "svgbob", "ditaa", "erd", "vegalite", "wavedrom", "structurizr", "dbml", "blockdiag", "seqdiag")

    private val all = listOf(
        ToolDef(
            "render_mermaid", "Render a Mermaid diagram (flowchart, sequenceDiagram, classDiagram, erDiagram, stateDiagram-v2, gantt, mindmap, timeline, gitGraph, pie...) " +
                "to an image. Returns Markdown to show in your reply plus an editor link.",
            obj("code" to s("Mermaid source (no ``` fences)"), "theme" to mapOf("type" to "string", "enum" to listOf("dark", "default", "forest", "neutral")), required = listOf("code")), readOnly = true
        ),
        ToolDef(
            "render_diagram", "Render other diagram languages with Kroki: ${kinds.joinToString()}. Returns Markdown to show the image.",
            obj("type" to mapOf("type" to "string", "enum" to kinds), "source" to s("Diagram source"), required = listOf("type", "source")), readOnly = true
        )
    )

    override val tools = when (which) {
        "mermaid" -> all.filter { it.name == "render_mermaid" }
        "kroki" -> all.filter { it.name == "render_diagram" }
        else -> all
    }

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        when (tool) {
            "render_mermaid" -> {
                val code = args.req("code").trim().removePrefix("```mermaid").removePrefix("```").removeSuffix("```").trim()
                val theme = args.str("theme") ?: "dark"
                val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(code.toByteArray())
                val url = "https://mermaid.ink/img/$b64?type=png&theme=$theme" + if (theme == "dark") "&bgColor=0D1117" else ""
                val check = runCatching { Net.request(url, timeoutMs = 25_000, maxBytes = 200_000) }.getOrNull()
                if (check != null && check.code in 400..499) throw IllegalArgumentException("Mermaid syntax error (mermaid.ink HTTP ${check.code}). Fix the diagram code and try again.")
                val state = PJson.str(mapOf("code" to code, "mermaid" to PJson.str(mapOf("theme" to theme))))
                val edit = "https://mermaid.live/edit#base64:" + Base64.getEncoder().encodeToString(state.toByteArray())
                "Show the diagram with exactly this Markdown:\n![Diagram]($url)\n\nEditable version: $edit"
            }
            else -> {
                val type = args.req("type").lowercase()
                if (type !in kinds) throw IllegalArgumentException("Unknown type $type. Use one of: ${kinds.joinToString()}")
                val src = args.req("source")
                val d = Deflater(9)
                d.setInput(src.toByteArray()); d.finish()
                val bos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (!d.finished()) bos.write(buf, 0, d.deflate(buf))
                d.end()
                val enc = Base64.getUrlEncoder().encodeToString(bos.toByteArray())
                val url = "https://kroki.io/$type/png/$enc"
                val check = runCatching { Net.request(url, timeoutMs = 25_000, maxBytes = 200_000) }.getOrNull()
                if (check != null && check.code == 400) throw IllegalArgumentException("Kroki couldn't render that $type source: ${check.body.take(300)}")
                "Show the diagram with exactly this Markdown:\n![Diagram]($url)\n\nSVG version: https://kroki.io/$type/svg/$enc"
            }
        }
    }
}

// =========================================================================== Regex lab

class RegexServer : NativeRuntime {
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "regex-lab").apply { isDaemon = true } }

    override val tools = listOf(
        ToolDef("test_regex", "Test a regular expression against sample strings: shows every match, its position and capture groups, and an optional replacement. (Java/PCRE-style syntax, close to JavaScript.)",
            obj(
                "pattern" to s("The regex, without slashes"),
                "tests" to arr(s(), "Sample strings to test"),
                "flags" to s("Any of: i (ignore case), m (multiline), s (dot matches newline), x (comments), u (unicode)"),
                "replace" to s("Optional replacement, e.g. '$1-$2'"),
                required = listOf("pattern", "tests")
            ), readOnly = true),
        ToolDef("explain_regex", "Explain a regular expression token by token in plain English.", obj("pattern" to s("The regex"), required = listOf("pattern")), readOnly = true)
    )

    /** Lets a runaway (catastrophic backtracking) match be stopped. */
    private class Interruptible(private val s: CharSequence) : CharSequence {
        override val length get() = s.length
        override fun get(index: Int): Char { if (Thread.currentThread().isInterrupted) throw IllegalStateException("timeout"); return s[index] }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = Interruptible(s.subSequence(startIndex, endIndex))
        override fun toString() = s.toString()
    }

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        val pattern = args.req("pattern").let { p -> Regex("^/(.*)/([a-z]*)$").find(p)?.groupValues?.get(1) ?: p }
        if (tool == "explain_regex") return@safely explain(pattern)
        val flagsStr = args.str("flags").orEmpty() + (Regex("^/.*/([a-z]*)$").find(args.req("pattern"))?.groupValues?.get(1).orEmpty())
        var flags = 0
        if ('i' in flagsStr) flags = flags or java.util.regex.Pattern.CASE_INSENSITIVE or java.util.regex.Pattern.UNICODE_CASE
        if ('m' in flagsStr) flags = flags or java.util.regex.Pattern.MULTILINE
        if ('s' in flagsStr) flags = flags or java.util.regex.Pattern.DOTALL
        if ('x' in flagsStr) flags = flags or java.util.regex.Pattern.COMMENTS
        if ('u' in flagsStr) flags = flags or java.util.regex.Pattern.UNICODE_CHARACTER_CLASS
        val p = try { java.util.regex.Pattern.compile(pattern, flags) } catch (e: java.util.regex.PatternSyntaxException) {
            throw IllegalArgumentException("Invalid regex: ${e.description} at index ${e.index}\n${e.pattern}\n${" ".repeat(maxOf(0, e.index))}^")
        }
        val names = Regex("""\(\?<([a-zA-Z][a-zA-Z0-9]*)>""").findAll(pattern).map { it.groupValues[1] }.toList()
        val tests = args.list("tests").mapNotNull { it?.toString() }.take(20)
        val replace = args.str("replace")
        val task = pool.submit<String> {
            buildString {
                append("Pattern: /$pattern/$flagsStr · ${p.matcher("").groupCount()} capture groups\n\n")
                tests.forEachIndexed { idx, t ->
                    val mt = p.matcher(Interruptible(t))
                    val found = ArrayList<String>()
                    while (mt.find() && found.size < 25) {
                        val groups = (1..mt.groupCount()).joinToString { g -> "$g=" + (mt.group(g)?.let { "\"$it\"" } ?: "null") }
                        val named = names.joinToString { nm -> "$nm=" + (runCatching { mt.group(nm) }.getOrNull()?.let { "\"$it\"" } ?: "null") }
                        found += "\"${mt.group()}\" at ${mt.start()}-${mt.end()}" + (if (groups.isNotEmpty()) " [$groups]" else "") + (if (named.isNotEmpty()) " {$named}" else "")
                        if (mt.end() == mt.start() && mt.end() >= t.length) break
                    }
                    val full = p.matcher(Interruptible(t)).matches()
                    append("${idx + 1}. \"${clip(t, 120)}\" -> ${if (found.isEmpty()) "no match" else "${found.size} match${if (found.size > 1) "es" else ""}"}${if (full) " (whole string matches)" else ""}\n")
                    found.forEach { append("   • ").append(it).append('\n') }
                    if (replace != null) append("   replaced: \"").append(clip(runCatching { p.matcher(t).replaceAll(replace) }.getOrElse { "error: ${it.message}" }, 200)).append("\"\n")
                }
                append("\nNote: Java regex. JavaScript differences: JS has no possessive quantifiers or \\A/\\Z; use (?<name>) in both.")
            }
        }
        try { task.get(3, TimeUnit.SECONDS) } catch (e: java.util.concurrent.TimeoutException) {
            task.cancel(true)
            throw IllegalStateException("The regex took longer than 3 seconds (catastrophic backtracking). Avoid nested quantifiers like (a+)+ or (.*)*.")
        }
    }

    private fun explain(p: String): String {
        val out = ArrayList<String>()
        var i = 0
        fun q(next: Int): Pair<String, Int> {
            if (next >= p.length) return "" to next
            var j = next
            val base = when (p[j]) {
                '*' -> "zero or more times"; '+' -> "one or more times"; '?' -> "optional (zero or one)"
                '{' -> { val e = p.indexOf('}', j); if (e < 0) return "" to next; val body = p.substring(j + 1, e); j = e
                    when { !body.contains(',') -> "exactly $body times"; body.endsWith(",") -> "${body.dropLast(1)} or more times"; else -> "between ${body.replace(",", " and ")} times" } }
                else -> return "" to next
            }
            j++
            val mode = when (p.getOrNull(j)) { '?' -> { j++; ", as few as possible (lazy)" }; '+' -> { j++; ", possessive" }; else -> "" }
            return " - $base$mode" to j
        }
        while (i < p.length) {
            val c = p[i]
            val (desc, next) = when {
                c == '^' -> "start of line/string" to i + 1
                c == '$' -> "end of line/string" to i + 1
                c == '.' -> "any character" to i + 1
                c == '|' -> "OR (alternative)" to i + 1
                c == '\\' && i + 1 < p.length -> {
                    val e = p[i + 1]
                    (when (e) {
                        'd' -> "a digit 0-9"; 'D' -> "a non-digit"; 'w' -> "a word character (letter, digit, _)"; 'W' -> "a non-word character"
                        's' -> "whitespace"; 'S' -> "non-whitespace"; 'b' -> "a word boundary"; 'B' -> "not a word boundary"
                        'n' -> "a newline"; 't' -> "a tab"; 'A' -> "start of input"; 'z', 'Z' -> "end of input"
                        in '1'..'9' -> "the same text as group $e"
                        else -> "the literal character '$e'"
                    }) to i + 2
                }
                c == '[' -> {
                    var e = i + 1
                    if (p.getOrNull(e) == '^') e++
                    if (p.getOrNull(e) == ']') e++
                    while (e < p.length && p[e] != ']') { if (p[e] == '\\') e++; e++ }
                    val body = p.substring(i + 1, minOf(e, p.length))
                    (if (body.startsWith("^")) "any character NOT in [${body.drop(1)}]" else "one character from [$body]") to e + 1
                }
                c == '(' -> {
                    val rest = p.substring(i)
                    when {
                        rest.startsWith("(?:") -> "start of a non-capturing group" to i + 3
                        rest.startsWith("(?=") -> "start of a lookahead (must be followed by…)" to i + 3
                        rest.startsWith("(?!") -> "start of a negative lookahead (must NOT be followed by…)" to i + 3
                        rest.startsWith("(?<=") -> "start of a lookbehind (must come after…)" to i + 4
                        rest.startsWith("(?<!") -> "start of a negative lookbehind" to i + 4
                        rest.startsWith("(?<") -> { val e = p.indexOf('>', i); "start of capture group named '${p.substring(i + 3, e)}'" to e + 1 }
                        rest.startsWith("(?") -> { val e = p.indexOf(')', i); "inline flags ${p.substring(i + 2, e)}" to e + 1 }
                        else -> "start of capture group ${p.substring(0, i + 1).count { it == '(' } - Regex("""\(\?""").findAll(p.substring(0, i + 1)).count()}" to i + 1
                    }
                }
                c == ')' -> "end of group" to i + 1
                else -> "the literal '$c'" to i + 1
            }
            val token = p.substring(i, minOf(next, p.length))
            val (quant, after) = q(next)
            out += "`${token}${p.substring(minOf(next, p.length), minOf(after, p.length))}` - $desc$quant"
            i = maxOf(after, next)
        }
        return out.joinToString("\n")
    }
}

// =========================================================================== JSON + JSON Schema

class JsonCheckServer : NativeRuntime {
    override val tools = listOf(
        ToolDef("validate_json", "Check JSON for syntax errors and, if a JSON Schema is given, validate it (type, required, properties, items, enum, const, " +
            "min/max, pattern, formats, anyOf/oneOf/allOf/not, \$ref). Returns every error with its JSON path, or the pretty-printed JSON.",
            obj("json" to s("The JSON text"), "schema" to s("Optional JSON Schema text"), required = listOf("json")), readOnly = true)
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        val text = args.req("json")
        val data = try { PJson.parse(text) } catch (e: Exception) { throw IllegalArgumentException("❌ Invalid JSON: ${e.message}${hint(text)}") }
        val schemaText = args.str("schema")?.takeIf { it.isNotBlank() }
            ?: return@safely "✅ Valid JSON (${kind(data)}).\n\n" + clip(PJson.str(data, pretty = true), 6000)
        val schema = try { PJson.parse(schemaText) } catch (e: Exception) { throw IllegalArgumentException("❌ The schema itself isn't valid JSON: ${e.message}") }
        val errors = ArrayList<String>()
        validate(data, schema, "$", schema, errors)
        if (errors.isEmpty()) "✅ Valid: the JSON matches the schema."
        else "❌ ${errors.size} schema error${if (errors.size > 1) "s" else ""}:\n" + errors.take(40).joinToString("\n") { "- $it" }
    }

    private fun hint(t: String): String = when {
        Regex(",\\s*[}\\]]").containsMatchIn(t) -> "\nHint: there is a trailing comma before a } or ]."
        t.contains('\'') && !t.contains('"') -> "\nHint: JSON needs double quotes, not single quotes."
        Regex("""[{,]\s*[A-Za-z_]\w*\s*:""").containsMatchIn(t) -> "\nHint: object keys must be in double quotes."
        else -> ""
    }

    private fun kind(v: Any?): String = when (v) {
        null -> "null"; is Map<*, *> -> "object with ${v.size} keys"; is List<*> -> "array of ${v.size}"; is String -> "string"
        is Boolean -> "boolean"; is Long -> "integer"; is Number -> "number"; else -> "value"
    }

    private fun typeOk(v: Any?, t: String): Boolean = when (t) {
        "null" -> v == null; "string" -> v is String; "boolean" -> v is Boolean; "object" -> v is Map<*, *>; "array" -> v is List<*>
        "integer" -> v is Long || (v is Double && v % 1.0 == 0.0); "number" -> v is Number; else -> true
    }

    private fun resolveRef(ref: String, root: Any?): Any? {
        if (!ref.startsWith("#")) return null
        var cur: Any? = root
        ref.removePrefix("#").split('/').filter { it.isNotEmpty() }.forEach { part -> cur = cur.asObj()?.get(part.replace("~1", "/").replace("~0", "~")) }
        return cur
    }

    private fun validate(v: Any?, schemaAny: Any?, path: String, root: Any?, errs: MutableList<String>, depth: Int = 0) {
        if (depth > 40 || errs.size > 60) return
        if (schemaAny == false) { errs += "$path: not allowed"; return }
        val sc = schemaAny.asObj() ?: return
        sc.str("\$ref")?.let { ref -> resolveRef(ref, root)?.let { validate(v, it, path, root, errs, depth + 1) } ?: errs.add("$path: can't resolve \$ref $ref"); return }
        when (val t = sc["type"]) {
            is String -> if (!typeOk(v, t)) { errs += "$path: expected $t, got ${kind(v)}"; return }
            is List<*> -> if (t.none { typeOk(v, it.toString()) }) { errs += "$path: expected one of ${t.joinToString()}, got ${kind(v)}"; return }
        }
        sc["enum"]?.let { e -> if (e is List<*> && e.none { PJson.str(it) == PJson.str(v) }) errs += "$path: must be one of ${PJson.str(e)}" }
        if (sc.containsKey("const") && PJson.str(sc["const"]) != PJson.str(v)) errs += "$path: must equal ${PJson.str(sc["const"])}"
        if (v is String) {
            sc.int("minLength")?.let { if (v.length < it) errs += "$path: shorter than $it characters" }
            sc.int("maxLength")?.let { if (v.length > it) errs += "$path: longer than $it characters" }
            sc.str("pattern")?.let { pt -> if (runCatching { !Regex(pt).containsMatchIn(v) }.getOrDefault(false)) errs += "$path: doesn't match pattern $pt" }
            sc.str("format")?.let { f ->
                val ok = when (f) {
                    "email" -> Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(v)
                    "uri", "url" -> Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:\\S+$").matches(v)
                    "date" -> Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(v)
                    "date-time" -> Regex("^\\d{4}-\\d{2}-\\d{2}[Tt ]\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?([Zz]|[+-]\\d{2}:?\\d{2})?$").matches(v)
                    "uuid" -> Regex("^[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$").matches(v)
                    "ipv4" -> Regex("^((25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1?\\d?\\d)$").matches(v)
                    else -> true
                }
                if (!ok) errs += "$path: not a valid $f"
            }
        }
        if (v is Number) {
            val d = v.toDouble()
            (sc["minimum"] as? Number)?.let { if (d < it.toDouble()) errs += "$path: must be >= $it" }
            (sc["maximum"] as? Number)?.let { if (d > it.toDouble()) errs += "$path: must be <= $it" }
            (sc["exclusiveMinimum"] as? Number)?.let { if (d <= it.toDouble()) errs += "$path: must be > $it" }
            (sc["exclusiveMaximum"] as? Number)?.let { if (d >= it.toDouble()) errs += "$path: must be < $it" }
            (sc["multipleOf"] as? Number)?.let { m -> if (m.toDouble() != 0.0 && (d / m.toDouble()) % 1.0 != 0.0) errs += "$path: must be a multiple of $m" }
        }
        if (v is Map<*, *>) {
            sc.list("required").forEach { r -> if (!v.containsKey(r)) errs += "$path: missing required property \"$r\"" }
            val props = sc.obj("properties").orEmpty()
            props.forEach { (k, ps) -> if (v.containsKey(k)) validate(v[k], ps, "$path.$k", root, errs, depth + 1) }
            val extra = v.keys.map { it.toString() }.filter { it !in props }
            when (val ap = sc["additionalProperties"]) {
                false -> extra.forEach { errs += "$path: unexpected property \"$it\"" }
                is Map<*, *> -> extra.forEach { validate(v[it], ap, "$path.$it", root, errs, depth + 1) }
            }
            sc.int("minProperties")?.let { if (v.size < it) errs += "$path: needs at least $it properties" }
            sc.int("maxProperties")?.let { if (v.size > it) errs += "$path: allows at most $it properties" }
        }
        if (v is List<*>) {
            sc.int("minItems")?.let { if (v.size < it) errs += "$path: needs at least $it items" }
            sc.int("maxItems")?.let { if (v.size > it) errs += "$path: allows at most $it items" }
            if (sc.bool("uniqueItems") == true && v.map { PJson.str(it) }.toSet().size != v.size) errs += "$path: items must be unique"
            when (val items = sc["items"]) {
                is Map<*, *> -> v.forEachIndexed { i, x -> validate(x, items, "$path[$i]", root, errs, depth + 1) }
                is List<*> -> v.forEachIndexed { i, x -> items.getOrNull(i)?.let { validate(x, it, "$path[$i]", root, errs, depth + 1) } }
            }
        }
        sc.list("allOf").forEach { validate(v, it, path, root, errs, depth + 1) }
        val any = sc.list("anyOf")
        if (any.isNotEmpty() && any.none { s -> ArrayList<String>().also { validate(v, s, path, root, it, depth + 1) }.isEmpty() }) errs += "$path: doesn't match any of the anyOf options"
        val one = sc.list("oneOf")
        if (one.isNotEmpty()) {
            val n = one.count { s -> ArrayList<String>().also { validate(v, s, path, root, it, depth + 1) }.isEmpty() }
            if (n != 1) errs += "$path: must match exactly one oneOf option (matched $n)"
        }
        sc["not"]?.let { s -> if (ArrayList<String>().also { validate(v, s, path, root, it, depth + 1) }.isEmpty()) errs += "$path: must NOT match the 'not' schema" }
    }
}

// =========================================================================== WCAG contrast

class ContrastServer : NativeRuntime {
    override val tools = listOf(
        ToolDef("check_contrast", "Check the WCAG 2.2 contrast ratio of a text colour on a background (AA / AAA for normal and large text, and 3:1 for UI parts).",
            obj("foreground" to s("Text colour: #hex, rgb(...) or a CSS name"), "background" to s("Background colour"), required = listOf("foreground", "background")), readOnly = true),
        ToolDef("fix_contrast", "Find the closest accessible version of a colour (same hue) that reaches a target contrast on a background.",
            obj("foreground" to s("Colour to adjust"), "background" to s("Background colour"), "target" to mapOf("type" to "number", "description" to "Ratio to reach (default 4.5)"), required = listOf("foreground", "background")), readOnly = true)
    )

    private val names = mapOf(
        "white" to "ffffff", "black" to "000000", "red" to "ff0000", "green" to "008000", "blue" to "0000ff", "gray" to "808080", "grey" to "808080",
        "yellow" to "ffff00", "orange" to "ffa500", "purple" to "800080", "pink" to "ffc0cb", "navy" to "000080", "teal" to "008080", "silver" to "c0c0c0"
    )

    fun parse(c: String, bg: DoubleArray? = null): DoubleArray {
        val t = c.trim().lowercase()
        names[t]?.let { return parse("#$it") }
        Regex("""rgba?\(\s*(\d+)[,\s]+(\d+)[,\s]+(\d+)(?:[,\s/]+([\d.]+%?))?\s*\)""").find(t)?.let { m ->
            val a = m.groupValues[4].let { if (it.isEmpty()) 1.0 else if (it.endsWith("%")) it.dropLast(1).toDouble() / 100 else it.toDouble() }
            return blend(doubleArrayOf(m.groupValues[1].toDouble(), m.groupValues[2].toDouble(), m.groupValues[3].toDouble()), a, bg)
        }
        var h = t.removePrefix("#")
        if (h.length == 3 || h.length == 4) h = h.map { "$it$it" }.joinToString("")
        if (!Regex("^[0-9a-f]{6}([0-9a-f]{2})?$").matches(h)) throw IllegalArgumentException("Can't read the colour \"$c\". Use #RRGGBB, rgb(r, g, b) or a CSS name.")
        val rgb = doubleArrayOf(h.substring(0, 2).toInt(16).toDouble(), h.substring(2, 4).toInt(16).toDouble(), h.substring(4, 6).toInt(16).toDouble())
        return if (h.length == 8) blend(rgb, h.substring(6, 8).toInt(16) / 255.0, bg) else rgb
    }

    private fun blend(rgb: DoubleArray, a: Double, bg: DoubleArray?): DoubleArray {
        if (a >= 1.0 || bg == null) return rgb
        return DoubleArray(3) { rgb[it] * a + bg[it] * (1 - a) }
    }

    private fun lum(c: DoubleArray): Double {
        fun ch(v: Double): Double { val s = v / 255.0; return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch(c[0]) + 0.7152 * ch(c[1]) + 0.0722 * ch(c[2])
    }

    fun ratio(a: DoubleArray, b: DoubleArray): Double {
        val l1 = lum(a); val l2 = lum(b)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun hex(c: DoubleArray) = "#" + c.joinToString("") { "%02X".format(it.coerceIn(0.0, 255.0).toInt()) }

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        val bg = parse(args.req("background"))
        val fg = parse(args.req("foreground"), bg)
        val r = ratio(fg, bg)
        fun mark(ok: Boolean) = if (ok) "✅ pass" else "❌ fail"
        when (tool) {
            "check_contrast" -> "Contrast ${hex(fg)} on ${hex(bg)} = ${"%.2f".format(r)}:1\n" +
                "- Normal text AA (4.5:1): ${mark(r >= 4.5)}\n- Normal text AAA (7:1): ${mark(r >= 7.0)}\n" +
                "- Large text AA (3:1): ${mark(r >= 3.0)}\n- Large text AAA (4.5:1): ${mark(r >= 4.5)}\n- UI components & icons (3:1): ${mark(r >= 3.0)}"
            else -> {
                val target = ((args["target"] as? Number)?.toDouble() ?: 4.5).coerceIn(1.0, 21.0)
                if (r >= target) return@safely "${hex(fg)} already reaches ${"%.2f".format(r)}:1 on ${hex(bg)} (target $target)."
                val darkBg = lum(bg) < 0.5
                var best: DoubleArray? = null
                for (step in 1..100) {
                    val t = step / 100.0
                    val cand = DoubleArray(3) { Math.round(if (darkBg) fg[it] + (255 - fg[it]) * t else fg[it] * (1 - t)).toDouble() }
                    if (ratio(cand, bg) >= target) { best = cand; break }
                }
                val b = best ?: if (darkBg) doubleArrayOf(255.0, 255.0, 255.0) else doubleArrayOf(0.0, 0.0, 0.0)
                "Closest accessible colour: ${hex(b)} (${"%.2f".format(ratio(b, bg))}:1 on ${hex(bg)}, target $target). Original ${hex(fg)} was ${"%.2f".format(r)}:1. " +
                    "It was made ${if (darkBg) "lighter" else "darker"} keeping the same hue."
            }
        }
    }
}

// =========================================================================== Vibe Check

/** A metacognitive guardrail (like the Vibe Check MCP): makes the AI pause and question an over-complicated plan. */
class VibeCheckServer(private val file: File) : NativeRuntime {
    override val tools = listOf(
        ToolDef("vibe_check", "Pause and sanity-check your plan BEFORE doing something big or after going in circles. Returns pointed questions about " +
            "scope creep, over-engineering, assumptions and whether the plan still matches what the user actually asked.",
            obj("goal" to s("What the user wants, in their words"), "plan" to s("Your current plan"), "uncertainties" to s("What you're unsure about (optional)"), required = listOf("goal", "plan")), readOnly = true),
        ToolDef("vibe_learn", "Record a mistake pattern you made and how it was fixed, so it isn't repeated.",
            obj("mistake" to s("What went wrong"), "category" to mapOf("type" to "string", "enum" to listOf("Complex Solution Bias", "Feature Creep", "Premature Implementation", "Misalignment", "Overtooling", "Other")), "solution" to s("What fixed it"), required = listOf("mistake", "category")))
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        if (tool == "vibe_learn") {
            val cat = args.str("category") ?: "Other"
            file.parentFile?.mkdirs()
            file.appendText(PJson.str(mapOf("t" to System.currentTimeMillis(), "category" to cat, "mistake" to args.req("mistake"), "solution" to args.str("solution"))) + "\n")
            val counts = file.readLines().mapNotNull { PJson.obj(it)?.str("category") }.groupingBy { it }.eachCount()
            return@safely "Logged. Patterns so far: " + counts.entries.joinToString { "${it.key} ×${it.value}" }
        }
        val goal = args.req("goal")
        val plan = args.req("plan")
        val steps = plan.lines().count { it.trim().matches(Regex("^(\\d+[.)]|[-*•]).*")) }.let { if (it == 0) plan.split(Regex("[.;]\\s+")).size else it }
        val goalWords = goal.lowercase().split(Regex("\\W+")).filter { it.length > 3 }.toSet()
        val planWords = plan.lowercase().split(Regex("\\W+")).toSet()
        val overlap = if (goalWords.isEmpty()) 1.0 else goalWords.count { it in planWords }.toDouble() / goalWords.size
        val creep = listOf("rewrite", "refactor", "migrate", "framework", "microservice", "architecture", "abstraction", "generic", "also add", "while we're at it", "redesign", "from scratch", "kubernetes", "database")
            .filter { plan.lowercase().contains(it) && !goal.lowercase().contains(it) }
        val qs = ArrayList<String>()
        qs += "Restate the goal in one sentence. Does every step of the plan serve it?"
        if (steps > 6) qs += "The plan has about $steps steps. What is the smallest version (2-3 steps) that would already satisfy the user?"
        if (overlap < 0.4) qs += "The plan barely mentions the user's own words (${goalWords.take(6).joinToString()}). Are you solving the problem they asked about, or a nearby one?"
        if (creep.isNotEmpty()) qs += "The plan brings in ${creep.joinToString()} that the user never asked for. Is that necessary right now?"
        if (plan.length > 4 * goal.length + 600) qs += "The plan is far longer than the request. What can be cut?"
        args.str("uncertainties")?.takeIf { it.isNotBlank() }?.let { qs += "You're unsure about: $it. Can you check that with a quick tool call or by asking the user instead of guessing?" }
        qs += "What is the simplest thing that could possibly work, using what already exists?"
        qs += "What would make you stop and ask the user before continuing?"
        val past = runCatching { file.readLines().takeLast(30).mapNotNull { PJson.obj(it)?.str("category") }.groupingBy { it }.eachCount() }.getOrDefault(emptyMap())
        val pattern = past.maxByOrNull { it.value }?.let { "\nYour most common past mistake: ${it.key} (×${it.value}). Watch for it." }.orEmpty()
        "VIBE CHECK (answer these honestly before continuing):\n" + qs.mapIndexed { i, q -> "${i + 1}. $q" }.joinToString("\n") + pattern
    }
}

// =========================================================================== CodeSandbox launcher

class SandboxServer : NativeRuntime {
    override val tools = listOf(
        ToolDef("create_sandbox", "Put web code into a live CodeSandbox the user can open, run and edit in the browser. Best for small apps " +
            "(a few files). For a single HTML file you can also just reply with a ```html block: MAGIN X shows a ▶ Preview button.",
            obj(
                "files" to mapOf("type" to "object", "description" to "Map of file path to file content, e.g. {\"index.html\": \"<!doctype html>...\", \"style.css\": \"...\"}", "additionalProperties" to mapOf("type" to "string")),
                "title" to s("Sandbox title"),
                required = listOf("files")
            ), readOnly = true)
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = safely {
        val files = args.obj("files")?.mapValues { it.value?.toString().orEmpty() }?.filterKeys { it.isNotBlank() }
            ?: throw IllegalArgumentException("files must be an object of path -> content")
        if (files.isEmpty()) throw IllegalArgumentException("No files given.")
        val all = LinkedHashMap<String, Any?>()
        files.forEach { (p, c) -> all[p.trimStart('/')] = mapOf("content" to c) }
        if (!all.containsKey("package.json")) {
            all["sandbox.config.json"] = mapOf("content" to PJson.str(mapOf("template" to "static")))
            if (!all.containsKey("index.html")) all.keys.firstOrNull { it.endsWith(".html") }?.let { first -> all["index.html"] = all[first] }
        }
        val params = Lz.compressToBase64(PJson.str(mapOf("files" to all))).replace('+', '-').replace('/', '_').trimEnd('=')
        val entry = files.keys.firstOrNull { it.endsWith("index.html") } ?: files.keys.first()
        val url = "https://codesandbox.io/api/v1/sandboxes/define?parameters=$params&query=file=/${entry.trimStart('/')}"
        if (url.length > 60_000) throw IllegalArgumentException("Too big for a link (${url.length} chars). Send the code as a ```html block for the in-app ▶ Preview instead.")
        "Live sandbox ready${args.str("title")?.let { " ($it)" }.orEmpty()}. Give the user this link:\n$url\n(${files.size} file${if (files.size > 1) "s" else ""}; it opens an editable, runnable copy on CodeSandbox.)"
    }
}

/** lz-string's compressToBase64 (what the CodeSandbox define API expects). Ported from the public lz-string algorithm. */
object Lz {
    private const val KEY = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/="

    fun compressToBase64(input: String): String {
        val res = compress(input, 6) { KEY[it] }
        return when (res.length % 4) { 0 -> res; 1 -> "$res==="; 2 -> "$res=="; else -> "$res=" }
    }

    private fun compress(uncompressed: String, bitsPerChar: Int, getChar: (Int) -> Char): String {
        val dictionary = HashMap<String, Int>()
        val toCreate = HashSet<String>()
        var w = ""
        var enlargeIn = 2
        var dictSize = 3
        var numBits = 2
        val data = StringBuilder()
        var dataVal = 0
        var dataPos = 0
        fun writeBit(bit: Int) {
            dataVal = (dataVal shl 1) or bit
            if (dataPos == bitsPerChar - 1) { dataPos = 0; data.append(getChar(dataVal)); dataVal = 0 } else dataPos++
        }
        fun writeBits(n: Int, value: Int) { var v = value; repeat(n) { writeBit(v and 1); v = v shr 1 } }
        fun emitW() {
            if (w in toCreate) {
                val code = w[0].code
                if (code < 256) { writeBits(numBits, 0); writeBits(8, code) } else { writeBits(numBits, 1); writeBits(16, code) }
                enlargeIn--
                if (enlargeIn == 0) { enlargeIn = 1 shl numBits; numBits++ }
                toCreate.remove(w)
            } else writeBits(numBits, dictionary[w]!!)
            enlargeIn--
            if (enlargeIn == 0) { enlargeIn = 1 shl numBits; numBits++ }
        }
        for (ch in uncompressed) {
            val c = ch.toString()
            if (!dictionary.containsKey(c)) { dictionary[c] = dictSize++; toCreate.add(c) }
            val wc = w + c
            if (dictionary.containsKey(wc)) w = wc
            else {
                emitW()
                dictionary[wc] = dictSize++
                w = c
            }
        }
        if (w.isNotEmpty()) emitW()
        writeBits(numBits, 2)
        while (true) {
            dataVal = dataVal shl 1
            if (dataPos == bitsPerChar - 1) { data.append(getChar(dataVal)); break } else dataPos++
        }
        return data.toString()
    }
}
