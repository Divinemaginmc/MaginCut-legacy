package com.absolute.maginx.plugins

/**
 * Real MAGIN X plugins (v-1:4): each plugin brings TOOLS that the AI decides to call (OpenAI-style tool calling).
 *
 * Three kinds, one store:
 *  - "native": an MCP server built into the app (fetch, memory, sequential-thinking, filesystem, GitHub). Same tool
 *    names and behaviour as the official servers, but runs on the phone, so it needs no npx / Node.
 *  - "mcp":    any remote MCP server (Streamable HTTP or the older SSE transport), added by URL, MCP JSON, or from the
 *    official MCP Registry.
 *  - "http":   a plugin package (maginx-plugin.json) whose tools are plain HTTP calls with {argument} templates.
 *
 * The old keyword tools (weather, crypto, ...) are NOT plugins any more: they live in the "Codex" tab.
 */
data class Setting(
    val key: String,
    val label: String,
    val secret: Boolean = false,
    val required: Boolean = false,
    val hint: String = ""
)

/** How an "http" tool calls its API. {name} = tool argument or plugin setting (URL-encoded inside the URL). */
data class HttpCall(
    val method: String = "GET",
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null
)

data class ToolDef(
    val name: String,
    val description: String,
    /** JSON Schema of the arguments (object). */
    val schema: Map<String, Any?> = mapOf("type" to "object", "properties" to emptyMap<String, Any?>()),
    val http: HttpCall? = null,
    val readOnly: Boolean = false,
    /** MCP Apps / ChatGPT-apps tool with an interactive HTML widget (_meta.ui.resourceUri). MAGIN X can't show those. */
    val widget: Boolean = false
)

data class PluginDef(
    val id: String,
    val name: String,
    val description: String,
    val icon: String = "🧩",
    val kind: String,
    val version: String = "1.0.0",
    val author: String = "",
    val homepage: String = "",
    /** native: which built-in runtime. */
    val native: String? = null,
    /** mcp: server URL. */
    val url: String? = null,
    /** mcp: "streamable-http", "sse" or "auto". */
    val transport: String = "auto",
    /** mcp/http: headers with {setting} templates, e.g. Authorization: Bearer {token}. */
    val headers: Map<String, String> = emptyMap(),
    /** Tools; for MCP servers this is the cached tools/list from the last connect. */
    val tools: List<ToolDef> = emptyList(),
    val settings: List<Setting> = emptyList(),
    /** Where it came from: built-in, featured, registry, github, url, json. */
    val source: String = "",
    /** Short name used to prefix tool names for the model (memory__read_graph). */
    val prefix: String = id
) {
    val kindLabel: String
        get() = when (kind) {
            "native" -> "Built-in MCP"
            "mcp" -> if (transport == "sse") "Remote MCP · SSE" else "Remote MCP"
            else -> "Plugin package"
        }
}

/** An image a tool returned: base64 [data] (MCP "image" content / resource blob) or a web [url]. */
data class ToolImage(val mime: String, val data: String = "", val url: String = "")

data class ToolResult(val text: String, val isError: Boolean = false, val images: List<ToolImage> = emptyList())

/** One tool the model can call, already mapped to a unique function name. */
data class ExposedTool(val fn: String, val plugin: PluginDef, val tool: ToolDef)

/** A tool call the model made (native tool_calls, or the <tool_call> text fallback). */
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
    /** Provider-specific extras to echo back unchanged (e.g. Gemini's thought signature). Raw JSON or null. */
    val extra: String? = null,
    /** false = came from the <tool_call> text fallback. */
    val native: Boolean = true
)

object Manifest {

    const val SCHEMA = "maginx-plugin/1"

    // ------------------------------------------------------------------ ids and names

    fun slug(s: String, max: Int = 24): String {
        val t = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        return t.take(max).trim('-').ifEmpty { "plugin" }
    }

    /** Function names must match ^[a-zA-Z0-9_-]{1,64}$ (OpenAI) and start with a letter (Gemini). */
    fun fnName(prefix: String, tool: String): String {
        val p = prefix.replace(Regex("[^A-Za-z0-9_]+"), "_").trim('_').ifEmpty { "p" }
        val t = tool.replace(Regex("[^A-Za-z0-9_-]+"), "_").ifEmpty { "tool" }
        var n = "${p}__$t"
        if (!n[0].isLetter()) n = "p_$n"
        return if (n.length <= 64) n else n.take(55) + "_" + Integer.toHexString(n.hashCode()).take(8)
    }

    // ------------------------------------------------------------------ schema cleaning

    private val KEEP = setOf(
        "type", "description", "properties", "required", "items", "enum", "format",
        "minimum", "maximum", "minItems", "maxItems", "nullable", "anyOf", "minLength", "maxLength", "pattern"
    )

    /**
     * Makes an MCP inputSchema acceptable to every OpenAI-compatible gateway (Gemini is the strictest):
     * resolves local $refs, drops $schema / additionalProperties / default / examples / title, turns const into enum,
     * collapses ["string","null"] type arrays, and always returns an object schema.
     */
    fun cleanSchema(schema: Map<String, Any?>?): Map<String, Any?> {
        val root = schema ?: emptyMap()
        val defs = (root.obj("\$defs") ?: emptyMap()) + (root.obj("definitions") ?: emptyMap())
        val out = clean(root, defs, 0).toMutableMap()
        if (out["type"] != "object") out["type"] = "object"
        if (out["properties"] !is Map<*, *>) out["properties"] = LinkedHashMap<String, Any?>()
        val props = (out["properties"] as Map<*, *>).keys.map { it.toString() }.toSet()
        val req = out.list("required").mapNotNull { it as? String }.filter { it in props }
        if (req.isEmpty()) out.remove("required") else out["required"] = req
        out.remove("anyOf")
        return out
    }

    private fun clean(node: Map<String, Any?>, defs: Map<String, Any?>, depth: Int): Map<String, Any?> {
        if (depth > 12) return mapOf("type" to "string")
        val ref = node.str("\$ref")
        if (ref != null) {
            val name = ref.substringAfterLast('/')
            val target = defs.obj(name)
            val merged = (target ?: mapOf("type" to "string")) + node.filterKeys { it != "\$ref" }
            return clean(merged, defs, depth + 1)
        }
        val out = LinkedHashMap<String, Any?>()
        for ((k, v) in node) {
            when (k) {
                "const" -> out["enum"] = listOf(v)
                "type" -> {
                    if (v is List<*>) {
                        val types = v.mapNotNull { it as? String }
                        val main = types.firstOrNull { it != "null" } ?: "string"
                        out["type"] = main
                        if ("null" in types) out["nullable"] = true
                    } else if (v is String) out["type"] = v
                }
                "properties" -> {
                    val props = LinkedHashMap<String, Any?>()
                    v.asObj()?.forEach { (pk, pv) -> pv.asObj()?.let { props[pk] = clean(it, defs, depth + 1) } }
                    out["properties"] = props
                }
                "items" -> v.asObj()?.let { out["items"] = clean(it, defs, depth + 1) }
                "anyOf", "oneOf" -> {
                    val opts = v.asList().mapNotNull { it.asObj() }
                    val nonNull = opts.filter { it["type"] != "null" }
                    if (nonNull.size == 1) {
                        clean(nonNull[0], defs, depth + 1).forEach { (ck, cv) -> if (ck !in out) out[ck] = cv }
                        if (nonNull.size != opts.size) out["nullable"] = true
                    } else if (nonNull.isNotEmpty()) {
                        out["anyOf"] = nonNull.map { clean(it, defs, depth + 1) }
                    }
                }
                "enum" -> {
                    val vals = v.asList().filterNotNull()
                    if (vals.isNotEmpty()) out["enum"] = vals.map { it.toString() }
                }
                in KEEP -> out[k] = v
            }
        }
        if (out["enum"] != null && out["type"] != "string") out["type"] = "string"
        if (out["type"] == null) {
            out["type"] = when {
                out["properties"] != null -> "object"
                out["items"] != null -> "array"
                out["anyOf"] != null -> null
                else -> "string"
            }
            if (out["type"] == null) out.remove("type")
        }
        if (out["type"] == "array" && out["items"] == null) out["items"] = mapOf("type" to "string")
        if (out["type"] == "object" && out["properties"] == null) out["properties"] = LinkedHashMap<String, Any?>()
        out.remove("anyOf")?.let { any ->
            // Gemini rejects anyOf next to other keys in older API versions: keep the first option.
            val first = any.asList().firstOrNull().asObj()
            if (first != null) first.forEach { (ck, cv) -> if (ck !in out) out[ck] = cv }
        }
        return out
    }

    /** The OpenAI "tools" entry for one exposed tool. */
    fun openAiTool(t: ExposedTool): Map<String, Any?> = mapOf(
        "type" to "function",
        "function" to mapOf(
            "name" to t.fn,
            "description" to "[${t.plugin.name}] ${t.tool.description}".take(1024),
            "parameters" to cleanSchema(t.tool.schema)
        )
    )

    /** One compact line per tool for the system prompt: memory__search_nodes(query: string) - Search for nodes... */
    fun signature(t: ExposedTool): String {
        val s = cleanSchema(t.tool.schema)
        val req = s.list("required").mapNotNull { it as? String }.toSet()
        val params = s.obj("properties").orEmpty().entries.joinToString(", ") { (k, v) ->
            val type = v.asObj().str("type") ?: "any"
            k + (if (k in req) "" else "?") + ": " + type
        }
        val d = t.tool.description.lineSequence().firstOrNull().orEmpty().take(110)
        return "${t.fn}($params) - $d"
    }

    // ------------------------------------------------------------------ serialisation (installed list + manifests)

    fun toMap(p: PluginDef): Map<String, Any?> = linkedMapOf(
        "schema" to SCHEMA,
        "id" to p.id, "name" to p.name, "description" to p.description, "icon" to p.icon,
        "kind" to p.kind, "version" to p.version, "author" to p.author, "homepage" to p.homepage,
        "native" to p.native, "url" to p.url, "transport" to p.transport, "headers" to p.headers,
        "source" to p.source, "prefix" to p.prefix,
        "settings" to p.settings.map { linkedMapOf("key" to it.key, "label" to it.label, "secret" to it.secret, "required" to it.required, "hint" to it.hint) },
        "tools" to p.tools.map { t ->
            linkedMapOf(
                "name" to t.name, "description" to t.description, "parameters" to t.schema, "readOnly" to t.readOnly, "widget" to t.widget,
                "http" to t.http?.let { h -> linkedMapOf("method" to h.method, "url" to h.url, "headers" to h.headers, "body" to h.body) }
            )
        }
    )

    /** Reads a maginx-plugin.json manifest (also the app's own saved form). Returns null if it isn't one. */
    fun fromMap(m: Map<String, Any?>, source: String = m.str("source") ?: "json"): PluginDef? {
        val name = m.str("name")?.trim().orEmpty()
        val tools = m.list("tools").mapNotNull { it.asObj() }.mapNotNull { t ->
            val tn = t.str("name") ?: return@mapNotNull null
            val h = t.obj("http")
            ToolDef(
                name = tn,
                description = t.str("description").orEmpty(),
                schema = t.obj("parameters") ?: t.obj("inputSchema") ?: t.obj("input_schema") ?: mapOf("type" to "object", "properties" to emptyMap<String, Any?>()),
                http = h?.str("url")?.let { u ->
                    HttpCall(h.str("method")?.uppercase() ?: "GET", u, strMap(h.obj("headers")), h["body"]?.let { b -> if (b is String) b else PJson.str(b) })
                },
                readOnly = t.bool("readOnly") ?: (t.obj("annotations").bool("readOnlyHint") ?: false),
                widget = t.bool("widget") ?: false
            )
        }
        val url = m.str("url") ?: m.obj("mcp").str("url")
        val kind = m.str("kind") ?: when {
            m.str("native") != null -> "native"
            url != null -> "mcp"
            tools.any { it.http != null } -> "http"
            else -> return null
        }
        if (name.isEmpty() && url == null) return null
        val id = m.str("id")?.let { slug(it, 40) } ?: slug(name.ifEmpty { hostOf(url.orEmpty()) })
        return PluginDef(
            id = id,
            name = name.ifEmpty { hostOf(url.orEmpty()) },
            description = m.str("description").orEmpty(),
            icon = m.str("icon")?.takeIf { it.length <= 8 } ?: "🧩",
            kind = kind,
            version = m.str("version") ?: "1.0.0",
            author = m.str("author") ?: m.obj("author").str("name").orEmpty(),
            homepage = m.str("homepage") ?: m.str("websiteUrl").orEmpty(),
            native = m.str("native"),
            url = url,
            transport = m.str("transport") ?: m.obj("mcp").str("transport") ?: "auto",
            headers = strMap(m.obj("headers") ?: m.obj("mcp").obj("headers")),
            tools = tools,
            settings = m.list("settings").mapNotNull { it.asObj() }.mapNotNull { s ->
                val k = s.str("key") ?: return@mapNotNull null
                Setting(k, s.str("label") ?: k, s.bool("secret") ?: false, s.bool("required") ?: false, s.str("hint").orEmpty())
            },
            source = source,
            prefix = m.str("prefix")?.let { slug(it, 16).replace('-', '_') } ?: slug(name.ifEmpty { id }, 16).replace('-', '_')
        )
    }

    private fun strMap(m: Map<String, Any?>?): Map<String, String> =
        m?.entries?.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }?.toMap().orEmpty()

    fun hostOf(url: String): String =
        url.substringAfter("://").substringBefore('/').substringBefore(':').removePrefix("www.").removePrefix("mcp.").ifEmpty { "server" }

    /** Pretty name for a server we only know by URL: mcp.deepwiki.com -> Deepwiki. */
    fun nameFromUrl(url: String): String {
        val host = hostOf(url)
        val parts = host.split('.')
        val core = if (parts.size >= 2) parts[parts.size - 2] else parts.first()
        return core.replaceFirstChar { it.uppercase() }
    }

    // ------------------------------------------------------------------ MCP Registry server.json

    /** One remote server from registry.modelcontextprotocol.io (server.json). Null when it has no remote endpoint. */
    fun fromRegistry(server: Map<String, Any?>): PluginDef? {
        val remotes = server.list("remotes").mapNotNull { it.asObj() }
        val remote = remotes.firstOrNull { it.str("type") == "streamable-http" } ?: remotes.firstOrNull { it.str("type") == "sse" } ?: return null
        val url = remote.str("url") ?: return null
        if (url.contains('{')) return null // URL needs template variables we can't ask for yet
        val settings = ArrayList<Setting>()
        val headers = LinkedHashMap<String, String>()
        remote.list("headers").mapNotNull { it.asObj() }.forEach { h ->
            val hn = h.str("name") ?: return@forEach
            val value = h.str("value")
            val varName = value?.let { Regex("\\{([^}]+)\\}").find(it)?.groupValues?.get(1) }
            val key = varName ?: slug(hn, 30).replace('-', '_')
            headers[hn] = value ?: "{$key}"
            settings += Setting(key, h.str("description")?.take(80) ?: hn, secret = h.bool("isSecret") ?: true, required = h.bool("isRequired") ?: false)
        }
        val fullName = server.str("name").orEmpty()
        val title = server.str("title") ?: fullName.substringAfterLast('/').replace('-', ' ').replace('_', ' ')
            .split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        return PluginDef(
            id = slug(fullName.ifEmpty { url }, 40),
            name = title.ifBlank { nameFromUrl(url) },
            description = server.str("description").orEmpty(),
            icon = "🌐",
            kind = "mcp",
            version = server.str("version") ?: "",
            author = fullName.substringBefore('/'),
            homepage = server.str("websiteUrl") ?: server.obj("repository").str("url").orEmpty(),
            url = url,
            transport = if (remote.str("type") == "sse") "sse" else "streamable-http",
            headers = headers,
            settings = settings,
            source = "registry",
            prefix = slug(title.ifBlank { nameFromUrl(url) }, 16).replace('-', '_')
        )
    }

    // ------------------------------------------------------------------ importing anything the user pastes

    sealed class Import {
        /** Ready to install (no network needed). */
        data class Plugins(val list: List<PluginDef>) : Import()
        /** Needs a download first (manifest URL or GitHub repo). */
        data class Fetch(val urls: List<String>, val label: String) : Import()
        /** A local command (npx / uvx / node / python): can't run on Android, show the bridge instructions. */
        data class Command(val name: String, val command: String, val bridge: String) : Import()
        data class Problem(val message: String) : Import()
        /** What the universal installer found (plugins/Installer.kt): plugins and/or skills, with a one-line explanation. */
        data class Bundle(
            val title: String, val note: String, val plugins: List<PluginDef>, val skills: List<SkillPack>,
            val warnings: List<String> = emptyList()
        ) : Import()
        /** A Claude Code marketplace: the user picks plugins from it. */
        data class Market(val name: String, val repo: String, val description: String, val entries: List<MarketEntry>) : Import()
    }

    /**
     * Understands: an MCP server URL; MCP JSON ({"mcpServers": {...}} / {"servers": {...}} / one server object);
     * a maginx-plugin.json manifest; a registry server.json; a GitHub repo URL; an `npx ...` / `uvx ...` command.
     */
    fun import(raw: String): Import {
        val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        if (text.isEmpty()) return Import.Problem("Paste a server URL, MCP JSON, a GitHub repo or a command.")
        if (text.startsWith("{") || text.startsWith("[")) {
            val json = runCatching { PJson.parse(text) }.getOrElse { return Import.Problem("That JSON doesn't parse: ${it.message}") }
            return importJson(json)
        }
        val first = text.lineSequence().first().trim()
        val cmd = Regex("^(npx|uvx|bunx|pnpm dlx|node|python3?|docker|deno)\\s").find(first)
        if (cmd != null) return command(first.split(' ').filter { it != "-y" && it != "--yes" }.getOrNull(1)?.substringAfterLast('/') ?: "server", first)
        if (first.startsWith("http://") || first.startsWith("https://") || Regex("^[\\w.-]+\\.[a-z]{2,}(/|$)").containsMatchIn(first)) {
            val url = if (first.startsWith("http")) first else "https://$first"
            val gh = Regex("^https?://github\\.com/([\\w.-]+)/([\\w.-]+?)(?:\\.git)?(?:/.*)?$").find(url)
            if (gh != null) {
                val (owner, repo) = gh.destructured
                return Import.Fetch(
                    listOf(
                        "https://raw.githubusercontent.com/$owner/$repo/HEAD/maginx-plugin.json",
                        "https://raw.githubusercontent.com/$owner/$repo/HEAD/.maginx/plugin.json",
                        "https://raw.githubusercontent.com/$owner/$repo/HEAD/server.json"
                    ),
                    "$owner/$repo"
                )
            }
            if (url.substringBefore('?').endsWith(".json")) return Import.Fetch(listOf(url), url)
            return Import.Plugins(listOf(mcpFromUrl(url, nameFromUrl(url), emptyMap(), "url")))
        }
        return Import.Problem("Paste a server URL (https://…/mcp), MCP JSON, a GitHub repo link, or an npx / uvx command.")
    }

    fun importJson(json: Any?): Import {
        val m = json.asObj()
        if (m == null) {
            val list = json.asList().mapNotNull { it.asObj()?.let { o -> fromMap(o, "json") } }
            return if (list.isEmpty()) Import.Problem("No plugins found in that JSON.") else Import.Plugins(list)
        }
        // {"server": {...}} wrapper from the registry API, or a bare server.json
        val reg = m.obj("server") ?: m.takeIf { it.containsKey("remotes") || it.containsKey("packages") }
        if (reg != null && (reg.containsKey("remotes") || reg.containsKey("packages"))) {
            fromRegistry(reg)?.let { return Import.Plugins(listOf(it)) }
            val pkg = reg.list("packages").firstOrNull().asObj()
            if (pkg != null) {
                val id = pkg.str("identifier").orEmpty()
                val runner = if (pkg.str("registryType") == "pypi") "uvx" else "npx -y"
                return command(reg.str("name")?.substringAfterLast('/') ?: id, "$runner $id")
            }
        }
        val servers = m.obj("mcpServers") ?: m.obj("servers") ?: m.obj("mcp").obj("servers") ?: m.obj("context_servers")
        if (servers != null) {
            val plugins = ArrayList<PluginDef>()
            var firstCmd: Import.Command? = null
            servers.forEach { (name, v) ->
                val s = v.asObj() ?: return@forEach
                val url = s.str("url") ?: s.str("serverUrl") ?: s.str("httpUrl")
                if (url != null) {
                    plugins += mcpFromUrl(url, name, strMap(s.obj("headers")), "json", s.str("type") ?: s.str("transport"))
                } else if (s.str("command") != null && firstCmd == null) {
                    val args = s.list("args").mapNotNull { it as? String }
                    firstCmd = command(name, (listOf(s.str("command")!!) + args).joinToString(" "))
                }
            }
            if (plugins.isNotEmpty()) return Import.Plugins(plugins)
            firstCmd?.let { return it }
            return Import.Problem("No servers found in that MCP JSON.")
        }
        fromMap(m, "json")?.let { return Import.Plugins(listOf(it)) }
        val url = m.str("url") ?: m.str("serverUrl")
        if (url != null) return Import.Plugins(listOf(mcpFromUrl(url, m.str("name") ?: nameFromUrl(url), strMap(m.obj("headers")), "json", m.str("type"))))
        if (m.str("command") != null) {
            val args = m.list("args").mapNotNull { it as? String }
            return command(m.str("name") ?: "server", (listOf(m.str("command")!!) + args).joinToString(" "))
        }
        return Import.Problem("That JSON isn't an MCP config or a MAGIN X plugin manifest.")
    }

    fun mcpFromUrl(url: String, name: String, headers: Map<String, String>, source: String, type: String? = null): PluginDef {
        // Literal secrets pasted in MCP JSON become settings so they're stored separately and shown masked.
        val settings = ArrayList<Setting>()
        val h = LinkedHashMap<String, String>()
        headers.forEach { (k, v) ->
            if (v.contains('{')) {
                h[k] = v
                Regex("\\{([^}]+)\\}").findAll(v).forEach { m -> settings += Setting(m.groupValues[1], m.groupValues[1], secret = true) }
            } else {
                val key = slug(k, 30).replace('-', '_')
                h[k] = "{$key}"
                settings += Setting(key, k, secret = true, hint = "set:" + v)
            }
        }
        val transport = when {
            type?.contains("sse", true) == true -> "sse"
            url.substringBefore('?').trimEnd('/').endsWith("/sse") -> "sse"
            type != null && (type.contains("http", true)) -> "streamable-http"
            else -> "auto"
        }
        return PluginDef(
            id = slug(name.ifBlank { hostOf(url) }, 40), name = name.ifBlank { nameFromUrl(url) },
            description = "MCP server at ${hostOf(url)}", icon = "🌐", kind = "mcp", url = url.trim(),
            transport = transport, headers = h, settings = settings.distinctBy { it.key }, source = source,
            prefix = slug(name.ifBlank { nameFromUrl(url) }, 16).replace('-', '_')
        )
    }

    fun command(name: String, command: String): Import.Command {
        val bridge = "npx -y supergateway --stdio \"$command\" --outputTransport streamableHttp --port 8000"
        return Import.Command(name, command, bridge)
    }
}
