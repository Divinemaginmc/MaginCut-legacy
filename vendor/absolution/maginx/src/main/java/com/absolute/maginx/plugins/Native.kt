package com.absolute.maginx.plugins

import java.io.File

/** A built-in MCP server running inside the app. */
interface NativeRuntime {
    val tools: List<ToolDef>
    fun call(tool: String, args: Map<String, Any?>): ToolResult
}

internal fun obj(vararg props: Pair<String, Map<String, Any?>>, required: List<String> = emptyList()): Map<String, Any?> {
    val m = linkedMapOf<String, Any?>("type" to "object", "properties" to linkedMapOf(*props))
    if (required.isNotEmpty()) m["required"] = required
    return m
}

internal fun s(desc: String = ""): Map<String, Any?> = if (desc.isEmpty()) mapOf("type" to "string") else mapOf("type" to "string", "description" to desc)
internal fun n(desc: String): Map<String, Any?> = mapOf("type" to "integer", "description" to desc)
internal fun b(desc: String): Map<String, Any?> = mapOf("type" to "boolean", "description" to desc)
internal fun arr(items: Map<String, Any?>, desc: String = ""): Map<String, Any?> =
    if (desc.isEmpty()) mapOf("type" to "array", "items" to items) else mapOf("type" to "array", "items" to items, "description" to desc)

internal fun Map<String, Any?>.req(k: String): String = str(k)?.takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("Missing required argument: $k")
internal fun Map<String, Any?>.strList(k: String): List<String> = list(k).mapNotNull { it?.toString() }

// =========================================================================== fetch

/** Same tool as the official mcp-server-fetch: fetch(url, max_length, start_index, raw). Blocks local addresses. */
class FetchServer : NativeRuntime {
    override val tools = listOf(
        ToolDef(
            "fetch",
            "Fetches a URL from the internet and optionally extracts its contents as markdown.\n\n" +
                "Although originally you did not have internet access, and were advised to refuse and tell the user this, " +
                "this tool now grants you internet access. Now you can fetch the most up-to-date information and let the user know that.",
            obj(
                "url" to s("URL to fetch"),
                "max_length" to n("Maximum number of characters to return (default 5000)."),
                "start_index" to n("On return output starting at this character index, useful if a previous fetch was truncated and more context is required."),
                "raw" to b("Get the actual HTML content of the requested page, without simplification."),
                required = listOf("url")
            ),
            readOnly = true
        )
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult {
        val url = args.req("url").let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
        val maxLen = (args.int("max_length") ?: 5000).coerceIn(1, 100_000)
        val start = (args.int("start_index") ?: 0).coerceAtLeast(0)
        val raw = args.bool("raw") ?: false
        val r = try {
            Net.request(
                url, headers = mapOf("Accept" to "text/html,application/xhtml+xml,application/json;q=0.9,text/plain;q=0.8,*/*;q=0.5"),
                timeoutMs = 25_000, maxBytes = 4_000_000, publicOnly = true
            )
        } catch (e: Net.Blocked) {
            return ToolResult(e.message ?: "Blocked", true)
        } catch (e: Exception) {
            return ToolResult("Failed to fetch $url: ${e.message ?: e.javaClass.simpleName}", true)
        }
        if (r.code >= 400) return ToolResult("Failed to fetch $url - status code ${r.code}", true)
        val isHtml = r.type.contains("html", true) || (r.type.isEmpty() && r.body.trimStart().take(100).contains("<html", true))
        val isPdf = r.type.contains("pdf", true) || PdfText.isPdf(r.raw)
        val (content, prefix) = when {
            isPdf -> PdfText.extract(r.raw).ifBlank {
                return ToolResult("The PDF at $url has no selectable text (it is probably scanned images).", true)
            } to "PDF text:\n"
            isHtml && !raw -> {
                val title = HtmlMd.title(r.body)
                val md = HtmlMd.convert(r.body, r.url)
                (if (title.isNotEmpty()) "# $title\n\n$md" else md).ifBlank { "<error>Page failed to be simplified from HTML</error>" } to ""
            }
            isHtml || r.type.contains("json") || r.type.startsWith("text") || r.type.isEmpty() -> r.body to
                (if (!isHtml || raw) "" else "Content type ${r.type} cannot be simplified to markdown, but here is the raw content:\n")
            else -> return ToolResult("Content type ${r.type} at $url is binary and can't be shown as text.", true)
        }
        val total = content.length
        val body = if (start >= total) "<error>No more content available.</error>" else {
            val part = content.substring(start, minOf(total, start + maxLen))
            val rest = total - (start + part.length)
            if (rest > 0) part + "\n\n<error>Content truncated. Call the fetch tool with a start_index of ${start + part.length} to get more content.</error>" else part
        }
        return ToolResult("${prefix}Contents of ${r.url}:\n$body")
    }
}

// =========================================================================== memory

/** Knowledge-graph memory, compatible with the official server-memory (same tools, same JSONL file format). */
class MemoryServer(private val file: File) : NativeRuntime {

    data class Entity(val name: String, val entityType: String, val observations: MutableList<String>)
    data class Relation(val from: String, val to: String, val relationType: String)
    class Graph(val entities: MutableList<Entity> = ArrayList(), val relations: MutableList<Relation> = ArrayList())

    private val entitySchema = obj(
        "name" to s("The name of the entity"),
        "entityType" to s("The type of the entity"),
        "observations" to arr(s(), "An array of observation contents associated with the entity"),
        required = listOf("name", "entityType", "observations")
    )
    private val relationSchema = obj(
        "from" to s("The name of the entity where the relation starts"),
        "to" to s("The name of the entity where the relation ends"),
        "relationType" to s("The type of the relation"),
        required = listOf("from", "to", "relationType")
    )

    override val tools = listOf(
        ToolDef("create_entities", "Create multiple new entities in the knowledge graph. An entity whose name already exists is skipped; use add_observations to add observations to an existing entity.",
            obj("entities" to arr(entitySchema), required = listOf("entities"))),
        ToolDef("create_relations", "Create multiple new relations between entities in the knowledge graph. Relations should be in active voice",
            obj("relations" to arr(relationSchema), required = listOf("relations"))),
        ToolDef("add_observations", "Add new observations to existing entities in the knowledge graph",
            obj("observations" to arr(obj(
                "entityName" to s("The name of the entity to add the observations to"),
                "contents" to arr(s(), "An array of observation contents to add"),
                required = listOf("entityName", "contents")
            )), required = listOf("observations"))),
        ToolDef("delete_entities", "Delete multiple entities and their associated relations from the knowledge graph",
            obj("entityNames" to arr(s(), "An array of entity names to delete"), required = listOf("entityNames"))),
        ToolDef("delete_observations", "Delete specific observations from entities in the knowledge graph",
            obj("deletions" to arr(obj(
                "entityName" to s("The name of the entity containing the observations"),
                "observations" to arr(s(), "An array of observations to delete"),
                required = listOf("entityName", "observations")
            )), required = listOf("deletions"))),
        ToolDef("delete_relations", "Delete multiple relations from the knowledge graph",
            obj("relations" to arr(relationSchema, "An array of relations to delete"), required = listOf("relations"))),
        ToolDef("read_graph", "Read the entire knowledge graph", obj(), readOnly = true),
        ToolDef("search_nodes", "Search for nodes in the knowledge graph based on a query",
            obj("query" to s("The search query to match against entity names, types, and observation content"), required = listOf("query")), readOnly = true),
        ToolDef("open_nodes", "Open specific nodes in the knowledge graph by their names",
            obj("names" to arr(s(), "An array of entity names to retrieve"), required = listOf("names")), readOnly = true)
    )

    @Synchronized
    fun load(): Graph {
        val g = Graph()
        if (!file.exists()) return g
        file.readLines().forEach { line ->
            val m = PJson.parseOrNull(line).asObj() ?: return@forEach
            when (m.str("type")) {
                "entity" -> g.entities += Entity(m.str("name") ?: return@forEach, m.str("entityType").orEmpty(), m.strList("observations").toMutableList())
                "relation" -> g.relations += Relation(m.str("from") ?: return@forEach, m.str("to") ?: return@forEach, m.str("relationType").orEmpty())
            }
        }
        return g
    }

    @Synchronized
    private fun save(g: Graph) {
        file.parentFile?.mkdirs()
        val lines = g.entities.map { e -> PJson.str(linkedMapOf("type" to "entity", "name" to e.name, "entityType" to e.entityType, "observations" to e.observations)) } +
            g.relations.map { r -> PJson.str(linkedMapOf("type" to "relation", "from" to r.from, "to" to r.to, "relationType" to r.relationType)) }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(lines.joinToString("\n") + if (lines.isEmpty()) "" else "\n")
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }

    private fun graphJson(entities: List<Entity>, relations: List<Relation>): String = PJson.str(
        linkedMapOf(
            "entities" to entities.map { linkedMapOf("name" to it.name, "entityType" to it.entityType, "observations" to it.observations) },
            "relations" to relations.map { linkedMapOf("from" to it.from, "to" to it.to, "relationType" to it.relationType) }
        ), pretty = true
    )

    private fun relOf(m: Map<String, Any?>) = Relation(m.req("from"), m.req("to"), m.req("relationType"))

    @Synchronized
    override fun call(tool: String, args: Map<String, Any?>): ToolResult {
        val g = load()
        return when (tool) {
            "create_entities" -> {
                val incoming = args.list("entities").mapNotNull { it.asObj() }.map { Entity(it.req("name"), it.str("entityType").orEmpty(), it.strList("observations").toMutableList()) }
                val added = ArrayList<Entity>()
                val skipped = ArrayList<String>()
                incoming.forEach { e -> if (g.entities.any { it.name == e.name } || added.any { it.name == e.name }) skipped += e.name else added += e }
                g.entities += added
                save(g)
                val res = linkedMapOf<String, Any?>("entities" to added.map { linkedMapOf("name" to it.name, "entityType" to it.entityType, "observations" to it.observations) })
                if (skipped.isNotEmpty()) res["skipped"] = skipped
                ToolResult(PJson.str(res, pretty = true) + if (skipped.isNotEmpty()) "\n\nSkipped (already exist): ${skipped.joinToString()}. Use add_observations to add to them." else "")
            }
            "create_relations" -> {
                val names = g.entities.map { it.name }.toSet()
                val incoming = args.list("relations").mapNotNull { it.asObj() }.map { relOf(it) }
                incoming.forEach { r ->
                    if (r.from !in names) return ToolResult("Entity with name ${r.from} not found", true)
                    if (r.to !in names) return ToolResult("Entity with name ${r.to} not found", true)
                }
                val added = incoming.distinct().filter { it !in g.relations }
                g.relations += added
                save(g)
                ToolResult(PJson.str(added.map { linkedMapOf("from" to it.from, "to" to it.to, "relationType" to it.relationType) }, pretty = true))
            }
            "add_observations" -> {
                val results = args.list("observations").mapNotNull { it.asObj() }.map { o ->
                    val name = o.req("entityName")
                    val e = g.entities.firstOrNull { it.name == name } ?: return ToolResult("Entity with name $name not found", true)
                    val fresh = o.strList("contents").filter { it !in e.observations }.distinct()
                    e.observations += fresh
                    linkedMapOf("entityName" to name, "addedObservations" to fresh)
                }
                save(g)
                ToolResult(PJson.str(results, pretty = true))
            }
            "delete_entities" -> {
                val names = args.strList("entityNames")
                val present = g.entities.map { it.name }.toSet()
                g.entities.removeAll { it.name in names }
                g.relations.removeAll { it.from in names || it.to in names }
                save(g)
                val notFound = names.filter { it !in present }
                ToolResult("Entities deleted successfully" + if (notFound.isNotEmpty()) " (not found: ${notFound.joinToString()})" else "")
            }
            "delete_observations" -> {
                var count = 0
                args.list("deletions").mapNotNull { it.asObj() }.forEach { d ->
                    val e = g.entities.firstOrNull { it.name == d.str("entityName") } ?: return@forEach
                    val del = d.strList("observations").toSet()
                    val before = e.observations.size
                    e.observations.removeAll { it in del }
                    count += before - e.observations.size
                }
                save(g)
                ToolResult("Observations deleted successfully ($count removed)")
            }
            "delete_relations" -> {
                val del = args.list("relations").mapNotNull { it.asObj() }.map { relOf(it) }.toSet()
                val before = g.relations.size
                g.relations.removeAll { it in del }
                save(g)
                ToolResult("Relations deleted successfully (${before - g.relations.size} removed)")
            }
            "read_graph" -> ToolResult(graphJson(g.entities, g.relations))
            "search_nodes" -> {
                val q = args.req("query").lowercase()
                val es = g.entities.filter { e -> e.name.lowercase().contains(q) || e.entityType.lowercase().contains(q) || e.observations.any { it.lowercase().contains(q) } }
                val ns = es.map { it.name }.toSet()
                ToolResult(graphJson(es, g.relations.filter { it.from in ns || it.to in ns }))
            }
            "open_nodes" -> {
                val names = args.strList("names").toSet()
                val es = g.entities.filter { it.name in names }
                val ns = es.map { it.name }.toSet()
                ToolResult(graphJson(es, g.relations.filter { it.from in ns || it.to in ns }))
            }
            else -> ToolResult("Unknown tool: $tool", true)
        }
    }
}

// =========================================================================== sequential thinking

/** Same tool as the official server-sequential-thinking. History lives for the app session ([reset] per chat). */
class ThinkingServer : NativeRuntime {
    private val history = ArrayList<Map<String, Any?>>()
    private val branches = LinkedHashMap<String, MutableList<Map<String, Any?>>>()

    override val tools = listOf(
        ToolDef(
            "sequentialthinking",
            """A detailed tool for dynamic and reflective problem-solving through thoughts.
This tool helps analyze problems through a flexible thinking process that can adapt and evolve.
Each thought can build on, question, or revise previous insights as understanding deepens.

When to use this tool:
- Breaking down complex problems into steps
- Planning and design with room for revision
- Analysis that might need course correction
- Problems that require a multi-step solution

You should:
1. Start with an initial estimate of needed thoughts, but be ready to adjust
2. Feel free to question or revise previous thoughts
3. Don't hesitate to add more thoughts if needed, even at the "end"
4. Mark thoughts that revise previous thinking or branch into new paths
5. Generate a solution hypothesis and verify it based on the Chain of Thought steps
6. Only set nextThoughtNeeded to false when truly done and a satisfactory answer is reached
7. Provide a single, ideally correct answer as the final output""",
            obj(
                "thought" to s("Your current thinking step"),
                "nextThoughtNeeded" to b("Whether another thought step is needed"),
                "thoughtNumber" to n("Current thought number (numeric value, e.g., 1, 2, 3)"),
                "totalThoughts" to n("Estimated total thoughts needed (numeric value, e.g., 5, 10)"),
                "isRevision" to b("Whether this revises previous thinking"),
                "revisesThought" to n("Which thought is being reconsidered"),
                "branchFromThought" to n("Branching point thought number"),
                "branchId" to s("Branch identifier"),
                "needsMoreThoughts" to b("If more thoughts are needed"),
                required = listOf("thought", "nextThoughtNeeded", "thoughtNumber", "totalThoughts")
            )
        )
    )

    @Synchronized
    fun reset() { history.clear(); branches.clear() }

    @Synchronized
    override fun call(tool: String, args: Map<String, Any?>): ToolResult {
        val thought = args.str("thought") ?: return ToolResult(PJson.str(mapOf("error" to "Missing thought", "status" to "failed")), true)
        val num = (args.int("thoughtNumber") ?: (history.size + 1)).coerceAtLeast(1)
        val total = maxOf(num, args.int("totalThoughts") ?: num)
        val next = args.bool("nextThoughtNeeded") ?: false
        val entry = LinkedHashMap(args)
        entry["thought"] = thought; entry["thoughtNumber"] = num; entry["totalThoughts"] = total
        history += entry
        val branchFrom = args.int("branchFromThought")
        val branchId = args.str("branchId")
        if (branchFrom != null && branchId != null) branches.getOrPut(branchId) { ArrayList() } += entry
        return ToolResult(
            PJson.str(
                linkedMapOf(
                    "thoughtNumber" to num, "totalThoughts" to total, "nextThoughtNeeded" to next,
                    "branches" to branches.keys.toList(), "thoughtHistoryLength" to history.size
                ), pretty = true
            )
        )
    }
}

// =========================================================================== filesystem

/**
 * The official server-filesystem's tools, sandboxed to the app's own workspace folder (shown to the model as /workspace).
 * Nothing outside it can be read or written.
 */
class FilesystemServer(private val root: File) : NativeRuntime {

    private val canonicalRoot: File by lazy { root.mkdirs(); root.canonicalFile }

    override val tools = listOf(
        ToolDef("read_text_file", "Read the complete contents of a file from the file system as text. Use the 'head' parameter to read only the first N lines of a file, or the 'tail' parameter to read only the last N lines of a file. Only works within allowed directories.",
            obj("path" to s(), "tail" to n("If provided, returns only the last N lines of the file"), "head" to n("If provided, returns only the first N lines of the file"), required = listOf("path")), readOnly = true),
        ToolDef("read_multiple_files", "Read the contents of multiple files simultaneously. Each file's content is returned with its path as a reference. Failed reads for individual files won't stop the entire operation. Only works within allowed directories.",
            obj("paths" to arr(s(), "Array of file paths to read."), required = listOf("paths")), readOnly = true),
        ToolDef("write_file", "Create a new file or completely overwrite an existing file with new content. Use with caution as it will overwrite existing files without warning. Only works within allowed directories.",
            obj("path" to s(), "content" to s(), required = listOf("path", "content"))),
        ToolDef("edit_file", "Make line-based edits to a text file. Each edit replaces exact line sequences with new content. Returns a git-style diff showing the changes made. Only works within allowed directories.",
            obj(
                "path" to s(),
                "edits" to arr(obj("oldText" to s("Text to search for - must match exactly"), "newText" to s("Text to replace with"), required = listOf("oldText", "newText"))),
                "dryRun" to b("Preview changes using git-style diff format"),
                required = listOf("path", "edits")
            )),
        ToolDef("create_directory", "Create a new directory or ensure a directory exists. Can create multiple nested directories in one operation. Only works within allowed directories.",
            obj("path" to s(), required = listOf("path"))),
        ToolDef("list_directory", "Get a detailed listing of all files and directories in a specified path. Results clearly distinguish between files and directories with [FILE] and [DIR] prefixes. Only works within allowed directories.",
            obj("path" to s(), required = listOf("path")), readOnly = true),
        ToolDef("list_directory_with_sizes", "Get a detailed listing of all files and directories in a specified path, including sizes. Only works within allowed directories.",
            obj("path" to s(), "sortBy" to mapOf("type" to "string", "enum" to listOf("name", "size"), "description" to "Sort entries by name or size"), required = listOf("path")), readOnly = true),
        ToolDef("directory_tree", "Get a recursive tree view of files and directories as a JSON structure. Each entry includes 'name', 'type' (file/directory), and 'children' for directories. Only works within allowed directories.",
            obj("path" to s(), "excludePatterns" to arr(s()), required = listOf("path")), readOnly = true),
        ToolDef("move_file", "Move or rename files and directories. If the destination exists, the operation will fail. Both source and destination must be within allowed directories.",
            obj("source" to s(), "destination" to s(), required = listOf("source", "destination"))),
        ToolDef("search_files", "Recursively search for files and directories matching a pattern. Use pattern like '*.ext' to match files in current directory, and '**/*.ext' to match files in all subdirectories. Returns full paths to all matching items. Only searches within allowed directories.",
            obj("path" to s(), "pattern" to s(), "excludePatterns" to arr(s()), required = listOf("path", "pattern")), readOnly = true),
        ToolDef("get_file_info", "Retrieve detailed metadata about a file or directory: size, last modified time and type. Only works within allowed directories.",
            obj("path" to s(), required = listOf("path")), readOnly = true),
        ToolDef("list_allowed_directories", "Returns the list of directories that this server is allowed to access. Subdirectories within these allowed directories are also accessible.", obj(), readOnly = true)
    )

    /** /workspace/a/b.txt, a/b.txt, ./a, /, "" -> a real File inside the sandbox (or an error). */
    fun resolve(path: String?): File {
        var p = (path ?: "").trim().replace('\\', '/')
        val rootPath = canonicalRoot.path
        if (p.startsWith(rootPath)) p = p.removePrefix(rootPath)
        p = p.removePrefix(VIRTUAL).removePrefix("~").trimStart('/')
        val f = File(canonicalRoot, p).canonicalFile
        if (f != canonicalRoot && !f.path.startsWith(rootPath + File.separator)) throw SecurityException("Access denied - path outside allowed directories: $path")
        return f
    }

    fun virtual(f: File): String {
        val rel = f.canonicalFile.path.removePrefix(canonicalRoot.path).replace(File.separatorChar, '/')
        return VIRTUAL + rel
    }

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = try {
        run(tool, args)
    } catch (e: SecurityException) {
        ToolResult(e.message ?: "Access denied", true)
    } catch (e: IllegalArgumentException) {
        ToolResult(e.message ?: "Bad arguments", true)
    } catch (e: Exception) {
        ToolResult("Error: ${e.message ?: e.javaClass.simpleName}", true)
    }

    private fun readText(f: File): String {
        if (!f.isFile) throw IllegalArgumentException("Not a file: ${virtual(f)}")
        if (f.length() > MAX_READ) throw IllegalArgumentException("File is too big to read as text (${f.length() / 1024} KB).")
        return f.readText()
    }

    private fun run(tool: String, a: Map<String, Any?>): ToolResult = when (tool) {
        "read_text_file", "read_file" -> {
            val f = resolve(a.req("path"))
            val head = a.int("head")
            val tail = a.int("tail")
            if (head != null && tail != null) throw IllegalArgumentException("Cannot specify both head and tail parameters simultaneously")
            val text = readText(f)
            ToolResult(
                when {
                    head != null -> text.lines().take(head).joinToString("\n")
                    tail != null -> text.lines().let { l -> l.drop(maxOf(0, l.size - tail - if (l.lastOrNull() == "") 1 else 0)) }.joinToString("\n").trimEnd('\n')
                    else -> text
                }
            )
        }
        "read_multiple_files" -> ToolResult(a.strList("paths").joinToString("\n---\n") { p ->
            try { "$p:\n${readText(resolve(p))}\n" } catch (e: Exception) { "$p: Error - ${e.message}" }
        })
        "write_file" -> {
            val f = resolve(a.req("path"))
            val content = a.str("content") ?: throw IllegalArgumentException("Missing required argument: content")
            if (content.length > MAX_WRITE) throw IllegalArgumentException("Content is too large to write (${content.length / 1024} KB).")
            if (f.isDirectory) throw IllegalArgumentException("${virtual(f)} is a directory")
            f.parentFile?.mkdirs()
            f.writeText(content)
            ToolResult("Successfully wrote to ${a.req("path")}")
        }
        "edit_file" -> {
            val f = resolve(a.req("path"))
            val edits = a.list("edits").mapNotNull { it.asObj() }.map { (it.str("oldText") ?: "") to (it.str("newText") ?: "") }
            if (edits.isEmpty()) throw IllegalArgumentException("No edits given")
            val (diff, updated) = applyEdits(readText(f), edits, virtual(f))
            if (a.bool("dryRun") != true) f.writeText(updated)
            ToolResult(diff)
        }
        "create_directory" -> {
            val f = resolve(a.req("path"))
            if (f.exists() && !f.isDirectory) throw IllegalArgumentException("${virtual(f)} exists and is a file")
            f.mkdirs()
            ToolResult("Successfully created directory ${a.req("path")}")
        }
        "list_directory" -> {
            val f = dir(a.req("path"))
            val list = f.listFiles().orEmpty().sortedBy { it.name.lowercase() }
            ToolResult(if (list.isEmpty()) "(empty directory)" else list.joinToString("\n") { (if (it.isDirectory) "[DIR] " else "[FILE] ") + it.name })
        }
        "list_directory_with_sizes" -> {
            val f = dir(a.req("path"))
            val list = f.listFiles().orEmpty().let { l -> if (a.str("sortBy") == "size") l.sortedByDescending { it.length() } else l.sortedBy { it.name.lowercase() } }
            val files = list.filter { it.isFile }
            ToolResult(
                list.joinToString("\n") { (if (it.isDirectory) "[DIR]  " else "[FILE] ") + it.name.padEnd(30) + if (it.isFile) size(it.length()).padStart(10) else "" } +
                    "\n\nTotal: ${files.size} files, ${list.size - files.size} directories\nCombined size: ${size(files.sumOf { it.length() })}"
            )
        }
        "directory_tree" -> {
            val f = dir(a.req("path"))
            val ex = a.strList("excludePatterns").map { globRegex(it) }
            fun tree(d: File, depth: Int): List<Map<String, Any?>> = d.listFiles().orEmpty().sortedBy { it.name }.filter { c ->
                val rel = c.path.removePrefix(f.path).trimStart(File.separatorChar).replace(File.separatorChar, '/')
                ex.none { it.matches(rel) || it.matches(c.name) }
            }.map { c ->
                if (c.isDirectory) linkedMapOf("name" to c.name, "type" to "directory", "children" to if (depth < 12) tree(c, depth + 1) else emptyList<Any?>())
                else linkedMapOf("name" to c.name, "type" to "file")
            }
            ToolResult(PJson.str(tree(f, 0), pretty = true))
        }
        "move_file" -> {
            val src = resolve(a.req("source"))
            val dst = resolve(a.req("destination"))
            if (!src.exists()) throw IllegalArgumentException("Source does not exist: ${a.req("source")}")
            if (dst.exists()) throw IllegalArgumentException("Destination already exists: ${a.req("destination")}")
            dst.parentFile?.mkdirs()
            if (!src.renameTo(dst)) throw IllegalArgumentException("Could not move ${a.req("source")}")
            ToolResult("Successfully moved ${a.req("source")} to ${a.req("destination")}")
        }
        "search_files" -> {
            val base = dir(a.req("path"))
            val pattern = a.req("pattern")
            val rx = globRegex(pattern)
            val plain = !pattern.any { it == '*' || it == '?' || it == '[' }
            val ex = a.strList("excludePatterns").map { globRegex(it) }
            val hits = base.walkTopDown().filter { it != base }.filter { f ->
                val rel = f.path.removePrefix(base.path).trimStart(File.separatorChar).replace(File.separatorChar, '/')
                ex.none { it.matches(rel) || it.matches(f.name) } && (rx.matches(rel) || (plain && f.name.lowercase().contains(pattern.lowercase())))
            }.take(500).map { virtual(it) }.toList()
            ToolResult(if (hits.isEmpty()) "No matches found" else hits.joinToString("\n"))
        }
        "get_file_info" -> {
            val f = resolve(a.req("path"))
            if (!f.exists()) throw IllegalArgumentException("No such file or directory: ${a.req("path")}")
            ToolResult(
                listOf(
                    "size: ${f.length()}", "modified: ${java.util.Date(f.lastModified())}", "isDirectory: ${f.isDirectory}",
                    "isFile: ${f.isFile}", "permissions: ${if (f.canRead()) "r" else "-"}${if (f.canWrite()) "w" else "-"}"
                ).joinToString("\n")
            )
        }
        "list_allowed_directories" -> ToolResult("Allowed directories:\n$VIRTUAL")
        else -> ToolResult("Unknown tool: $tool", true)
    }

    private fun dir(p: String): File {
        val f = resolve(p)
        if (!f.isDirectory) throw IllegalArgumentException("Not a directory: $p")
        return f
    }

    companion object {
        const val VIRTUAL = "/workspace"
        private const val MAX_READ = 2_000_000L
        private const val MAX_WRITE = 2_000_000

        fun size(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "%.2f KB".format(bytes / 1024.0)
            else -> "%.2f MB".format(bytes / 1024.0 / 1024.0)
        }

        /** Glob -> regex over relative paths: ** any depth, * within a segment, ? one char. */
        fun globRegex(glob: String): Regex {
            val sb = StringBuilder()
            var i = 0
            val g = glob.trim().removePrefix("./")
            while (i < g.length) {
                val c = g[i]
                when {
                    c == '*' && i + 1 < g.length && g[i + 1] == '*' -> {
                        i++
                        if (i + 1 < g.length && g[i + 1] == '/') { i++; sb.append("(?:.*/)?") } else sb.append(".*")
                    }
                    c == '*' -> sb.append("[^/]*")
                    c == '?' -> sb.append("[^/]")
                    c == '{' -> sb.append("(?:")
                    c == '}' -> sb.append(")")
                    c == ',' -> sb.append("|")
                    "\\.[]()+^$|".indexOf(c) >= 0 -> sb.append('\\').append(c)
                    else -> sb.append(c)
                }
                i++
            }
            return Regex(sb.toString(), RegexOption.IGNORE_CASE)
        }

        /** Same rules as the official server: exact match first, then a whitespace-tolerant line match. */
        fun applyEdits(original: String, edits: List<Pair<String, String>>, path: String): Pair<String, String> {
            val crlf = original.contains("\r\n")
            val content = original.replace("\r\n", "\n")
            var text = content
            for ((oldRaw, newRaw) in edits) {
                val old = oldRaw.replace("\r\n", "\n")
                val new = newRaw.replace("\r\n", "\n")
                val at = text.indexOf(old)
                if (old.isNotEmpty() && at >= 0) {
                    text = text.substring(0, at) + new + text.substring(at + old.length)
                    continue
                }
                val oldLines = old.split('\n')
                val lines = text.split('\n').toMutableList()
                var done = false
                for (i in 0..(lines.size - oldLines.size)) {
                    if (oldLines.indices.all { j -> lines[i + j].trim() == oldLines[j].trim() }) {
                        val indent = lines[i].takeWhile { it == ' ' || it == '\t' }
                        val oldIndent = oldLines[0].takeWhile { it == ' ' || it == '\t' }
                        val newLines = new.split('\n').map { l -> if (l.startsWith(oldIndent)) indent + l.removePrefix(oldIndent) else l }
                        repeat(oldLines.size) { lines.removeAt(i) }
                        lines.addAll(i, newLines)
                        text = lines.joinToString("\n")
                        done = true
                        break
                    }
                }
                if (!done) throw IllegalArgumentException("Could not find exact match for edit:\n$oldRaw")
            }
            val diff = "```diff\n" + unifiedDiff(content, text, path) + "```\n\n"
            return diff to if (crlf) text.replace("\n", "\r\n") else text
        }

        /** One-hunk unified diff (common prefix/suffix trimmed). */
        fun unifiedDiff(a: String, b: String, path: String): String {
            val x = a.split('\n')
            val y = b.split('\n')
            var p = 0
            while (p < x.size && p < y.size && x[p] == y[p]) p++
            var s = 0
            while (s < x.size - p && s < y.size - p && x[x.size - 1 - s] == y[y.size - 1 - s]) s++
            val ctx = 3
            val from = maxOf(0, p - ctx)
            val xEnd = minOf(x.size, x.size - s + ctx)
            val yEnd = minOf(y.size, y.size - s + ctx)
            val sb = StringBuilder()
            sb.append("Index: $path\n===================================================================\n--- $path\toriginal\n+++ $path\tmodified\n")
            if (a == b) return sb.toString()
            sb.append("@@ -${from + 1},${xEnd - from} +${from + 1},${yEnd - from} @@\n")
            for (i in from until p) sb.append(' ').append(x[i]).append('\n')
            for (i in p until x.size - s) sb.append('-').append(x[i]).append('\n')
            for (i in p until y.size - s) sb.append('+').append(y[i]).append('\n')
            for (i in (x.size - s) until xEnd) sb.append(' ').append(x[i]).append('\n')
            return sb.toString()
        }
    }
}

// =========================================================================== GitHub

/** GitHub REST as MCP tools. Works without a token (public data, 60 requests/hour); a token unlocks code search and writing. */
class GitHubServer(private val token: () -> String) : NativeRuntime {

    private val ownerRepo = arrayOf("owner" to s("Repository owner (user or organisation)"), "repo" to s("Repository name"))

    override val tools = listOf(
        ToolDef("search_repositories", "Search GitHub repositories. Supports GitHub search syntax, e.g. 'android chat language:kotlin stars:>100'.",
            obj("query" to s("Search query"), "perPage" to n("Results per page (max 30)"), required = listOf("query")), readOnly = true),
        ToolDef("get_repository", "Get a repository's details: description, stars, forks, language, topics, licence, default branch.",
            obj(*ownerRepo, required = listOf("owner", "repo")), readOnly = true),
        ToolDef("get_file_contents", "Get the contents of a file, or list a directory, in a repository.",
            obj(*ownerRepo, "path" to s("Path to file or directory (empty = repository root)"), "ref" to s("Branch, tag or commit (optional)"), required = listOf("owner", "repo")), readOnly = true),
        ToolDef("list_issues", "List issues in a repository (pull requests excluded).",
            obj(*ownerRepo, "state" to mapOf("type" to "string", "enum" to listOf("open", "closed", "all")), "labels" to s("Comma-separated labels"), "perPage" to n("Max 30"), required = listOf("owner", "repo")), readOnly = true),
        ToolDef("get_issue", "Get one issue or pull request with its latest comments.",
            obj(*ownerRepo, "issue_number" to n("Issue number"), required = listOf("owner", "repo", "issue_number")), readOnly = true),
        ToolDef("search_issues", "Search issues and pull requests across GitHub (search syntax, e.g. 'repo:owner/name is:open crash').",
            obj("query" to s("Search query"), "perPage" to n("Max 30"), required = listOf("query")), readOnly = true),
        ToolDef("list_pull_requests", "List pull requests in a repository.",
            obj(*ownerRepo, "state" to mapOf("type" to "string", "enum" to listOf("open", "closed", "all")), "perPage" to n("Max 30"), required = listOf("owner", "repo")), readOnly = true),
        ToolDef("list_commits", "List recent commits of a branch.",
            obj(*ownerRepo, "sha" to s("Branch or commit (optional)"), "perPage" to n("Max 30"), required = listOf("owner", "repo")), readOnly = true),
        ToolDef("get_latest_release", "Get the latest release of a repository with its notes and download assets.",
            obj(*ownerRepo, required = listOf("owner", "repo")), readOnly = true),
        ToolDef("search_code", "Search code. Signed in: across GitHub. Not signed in: inside one repo only, so put repo:owner/name in the query.",
            obj("query" to s("Code search query, e.g. 'fun main repo:owner/name'"), "perPage" to n("Max 30"), required = listOf("query")), readOnly = true),
        ToolDef("get_me", "Get the signed-in GitHub user (needs a token).", obj(), readOnly = true),
        ToolDef("create_issue", "Create an issue in a repository (needs a token with repo access). Only do this when the user asked for it.",
            obj(*ownerRepo, "title" to s("Issue title"), "body" to s("Issue body (markdown)"), "labels" to arr(s()), required = listOf("owner", "repo", "title"))),
        ToolDef("add_issue_comment", "Comment on an issue or pull request (needs a token). Only do this when the user asked for it.",
            obj(*ownerRepo, "issue_number" to n("Issue number"), "body" to s("Comment (markdown)"), required = listOf("owner", "repo", "issue_number", "body")))
    )

    private fun api(path: String, method: String = "GET", body: Map<String, Any?>? = null): Any? {
        val h = linkedMapOf("Accept" to "application/vnd.github+json", "X-GitHub-Api-Version" to "2022-11-28")
        val t = token().trim()
        if (t.isNotEmpty()) h["Authorization"] = "Bearer $t"
        val r = Net.request("https://api.github.com$path", method, h, body?.let { PJson.str(it) }, timeoutMs = 20_000)
        if (GitHubAccess.limited(r)) throw RateLimited()
        if (r.code == 401) throw IllegalStateException("GitHub rejected the sign-in (401). Sign in again in Settings → GitHub.")
        if (r.code == 404) throw IllegalStateException("Not found on GitHub: $path")
        if (!r.ok) throw IllegalStateException("GitHub HTTP ${r.code}: " + (PJson.obj(r.body).str("message") ?: r.body.take(160)))
        return PJson.parseOrNull(r.body)
    }

    private fun needToken(): ToolResult? =
        if (token().isBlank()) ToolResult("This needs the user to sign in with GitHub (Settings → GitHub). Tell them; meanwhile use the read tools.", true) else null

    private class RateLimited : IllegalStateException(GitHubAccess.limitMessage())

    /**
     * Reading public repos keeps working when GitHub's API limit is used up: files and folders come from jsDelivr /
     * raw.githubusercontent.com (or the repo zip), and code search runs over the zip. null = no keyless way for [tool].
     */
    private fun keyless(tool: String, a: Map<String, Any?>): ToolResult? {
        val note = "\n\n[Read without the GitHub API (${if (token().isBlank()) "free limit used up or not signed in" else "limit used up"}).]"
        return when (tool) {
            "get_file_contents" -> {
                val o = a.str("owner") ?: return null
                val r = a.str("repo") ?: return null
                val ref = a.str("ref").orEmpty()
                val path = a.str("path").orEmpty().trim('/')
                val snap = runCatching { GitHubAccess.snapshot(o, r, ref) }.getOrNull()
                if (path.isEmpty() || snap?.dirs?.contains(path) == true) {
                    val list = snap?.let { GitHubAccess.listDir(it, path) }.orEmpty()
                    if (list.isEmpty()) null else ToolResult(list + note)
                } else {
                    val text = GitHubAccess.readFile(o, r, ref, path) ?: return ToolResult("Not found: $path in $o/$r", true)
                    ToolResult((if (text.length > 60_000) text.take(60_000) + "\n\n[truncated: file is ${text.length} characters]" else text) + note)
                }
            }
            "get_repository" -> {
                val o = a.str("owner") ?: return null
                val r = a.str("repo") ?: return null
                val snap = GitHubAccess.snapshot(o, r, "")
                val readme = snap.files.map { it.first }.firstOrNull { it.equals("README.md", true) || it.equals("readme", true) }
                    ?.let { GitHubAccess.readFile(o, r, "", it) }.orEmpty()
                ToolResult(
                    "$o/$r · ${snap.files.size} files (stars and other details need the GitHub API, unavailable right now)\n" +
                        "Top level:\n${GitHubAccess.listDir(snap, "")}\n\n" + (if (readme.isNotBlank()) "README:\n${readme.take(4000)}" else "") + note
                )
            }
            "search_code" -> {
                val (o, r, q) = GitHubAccess.repoInQuery(a.req("query")) ?: return null
                val snap = GitHubAccess.snapshot(o, r, "", needText = true)
                val hits = GitHubAccess.grep(snap, q, per(a, 30) * 2)
                ToolResult(
                    (if (hits.isEmpty()) "No matches for \"$q\" in $o/$r." else "${hits.size} matches for \"$q\" in $o/$r:\n" + hits.joinToString("\n")) +
                        (if (snap.truncated) "\n[Only the first part of this very large repo was searched.]" else "") + note
                )
            }
            else -> null
        }
    }

    private fun per(a: Map<String, Any?>, def: Int = 10) = (a.int("perPage") ?: def).coerceIn(1, 30)

    private fun repoLine(r: Map<String, Any?>?): String =
        "- ${r.str("full_name")} ★${r.str("stargazers_count") ?: 0}" + (r.str("language")?.let { " · $it" } ?: "") +
            (r.str("description")?.let { " — ${it.take(140)}" } ?: "") + " (${r.str("html_url")})"

    private fun issueLine(i: Map<String, Any?>?): String =
        "- #${i.str("number")} [${i.str("state")}] ${i.str("title")} · ${i.obj("user").str("login")} · ${i.str("comments") ?: 0} comments · ${i.str("updated_at")?.take(10)}" +
            (if (i.obj("pull_request") != null) " · PR" else "") + " (${i.str("html_url")})"

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = try {
        if (tool == "search_code" && token().isBlank()) keyless(tool, args) ?: run(tool, args) else run(tool, args)
    } catch (e: RateLimited) {
        runCatching { keyless(tool, args) }.getOrNull() ?: ToolResult(
            e.message + " Don't call GitHub API tools again this hour; for reading code use get_file_contents (it works without the API) or digest_repo.", true
        )
    } catch (e: IllegalStateException) {
        ToolResult(e.message ?: "GitHub error", true)
    } catch (e: IllegalArgumentException) {
        ToolResult(e.message ?: "Bad arguments", true)
    } catch (e: Exception) {
        ToolResult("GitHub request failed: ${e.message ?: e.javaClass.simpleName}", true)
    }

    private fun run(tool: String, a: Map<String, Any?>): ToolResult {
        val owner = { Net.enc(a.req("owner")) }
        val repo = { Net.enc(a.req("repo")) }
        return when (tool) {
            "search_repositories" -> {
                val r = api("/search/repositories?q=${Net.enc(a.req("query"))}&per_page=${per(a)}").asObj()
                ToolResult("${r.str("total_count")} repositories found\n" + r.list("items").joinToString("\n") { repoLine(it.asObj()) })
            }
            "get_repository" -> {
                val r = api("/repos/${owner()}/${repo()}").asObj()
                ToolResult(
                    "${r.str("full_name")} — ${r.str("description").orEmpty()}\n★ ${r.str("stargazers_count")} · forks ${r.str("forks_count")} · open issues ${r.str("open_issues_count")}\n" +
                        "Language: ${r.str("language")} · Licence: ${r.obj("license").str("spdx_id") ?: "none"} · Default branch: ${r.str("default_branch")}\n" +
                        "Topics: ${r.list("topics").joinToString()}\nUpdated: ${r.str("pushed_at")} · ${r.str("html_url")}" +
                        (r.str("homepage")?.takeIf { it.isNotBlank() }?.let { "\nHomepage: $it" } ?: "")
                )
            }
            "get_file_contents" -> {
                val path = a.str("path").orEmpty().trim('/').split('/').filter { it.isNotEmpty() }.joinToString("/") { Net.enc(it) }
                val ref = a.str("ref")?.takeIf { it.isNotBlank() }?.let { "?ref=${Net.enc(it)}" }.orEmpty()
                when (val r = api("/repos/${owner()}/${repo()}/contents/$path$ref")) {
                    is List<*> -> ToolResult(r.mapNotNull { it.asObj() }.sortedBy { (if (it.str("type") == "dir") "0" else "1") + it.str("name") }
                        .joinToString("\n") { (if (it.str("type") == "dir") "[DIR] " else "[FILE] ") + it.str("path") + if (it.str("type") == "file") " (${it.str("size")} B)" else "" })
                    else -> {
                        val o = r.asObj()
                        val text = o.str("content")?.let { Base64Lite.decode(it.replace("\n", "")) }?.let { String(it, Charsets.UTF_8) }
                        when {
                            text == null -> ToolResult("${o.str("path")}: ${o.str("type")} (${o.str("size")} B) — download: ${o.str("download_url")}")
                            text.length > 60_000 -> ToolResult(text.take(60_000) + "\n\n[truncated: file is ${text.length} characters]")
                            else -> ToolResult(text)
                        }
                    }
                }
            }
            "list_issues" -> {
                val state = a.str("state") ?: "open"
                val labels = a.str("labels")?.let { "&labels=${Net.enc(it)}" }.orEmpty()
                val list = api("/repos/${owner()}/${repo()}/issues?state=$state&per_page=${per(a)}$labels").asList().mapNotNull { it.asObj() }.filter { it.obj("pull_request") == null }
                ToolResult(if (list.isEmpty()) "No $state issues." else list.joinToString("\n") { issueLine(it) })
            }
            "get_issue" -> {
                val num = a.int("issue_number") ?: throw IllegalArgumentException("Missing required argument: issue_number")
                val i = api("/repos/${owner()}/${repo()}/issues/$num").asObj()
                val comments = if ((i.int("comments") ?: 0) > 0) api("/repos/${owner()}/${repo()}/issues/$num/comments?per_page=10").asList().mapNotNull { it.asObj() } else emptyList()
                ToolResult(
                    "#${i.str("number")} [${i.str("state")}] ${i.str("title")}\nby ${i.obj("user").str("login")} · ${i.str("created_at")} · labels: ${i.list("labels").joinToString { it.asObj().str("name").orEmpty() }}\n${i.str("html_url")}\n\n" +
                        i.str("body").orEmpty().take(8000) +
                        comments.joinToString("") { c -> "\n\n--- ${c.obj("user").str("login")} (${c.str("created_at")?.take(10)}):\n${c.str("body").orEmpty().take(2000)}" }
                )
            }
            "search_issues" -> {
                val r = api("/search/issues?q=${Net.enc(a.req("query"))}&per_page=${per(a)}").asObj()
                ToolResult("${r.str("total_count")} results\n" + r.list("items").joinToString("\n") { issueLine(it.asObj()) })
            }
            "list_pull_requests" -> {
                val list = api("/repos/${owner()}/${repo()}/pulls?state=${a.str("state") ?: "open"}&per_page=${per(a)}").asList().mapNotNull { it.asObj() }
                ToolResult(if (list.isEmpty()) "No pull requests." else list.joinToString("\n") { p ->
                    "- #${p.str("number")} [${p.str("state")}] ${p.str("title")} · ${p.obj("user").str("login")} · ${p.obj("head").str("ref")} → ${p.obj("base").str("ref")} (${p.str("html_url")})"
                })
            }
            "list_commits" -> {
                val sha = a.str("sha")?.takeIf { it.isNotBlank() }?.let { "&sha=${Net.enc(it)}" }.orEmpty()
                val list = api("/repos/${owner()}/${repo()}/commits?per_page=${per(a)}$sha").asList().mapNotNull { it.asObj() }
                ToolResult(list.joinToString("\n") { c ->
                    "- ${c.str("sha")?.take(7)} ${c.obj("commit").str("message")?.lineSequence()?.firstOrNull()?.take(100)} · ${c.obj("commit").obj("author").str("name")} · ${c.obj("commit").obj("author").str("date")?.take(10)}"
                })
            }
            "get_latest_release" -> {
                val r = api("/repos/${owner()}/${repo()}/releases/latest").asObj()
                ToolResult(
                    "${r.str("name") ?: r.str("tag_name")} (${r.str("tag_name")}) · ${r.str("published_at")?.take(10)}\n${r.str("html_url")}\n\n${r.str("body").orEmpty().take(6000)}\n\nAssets:\n" +
                        r.list("assets").joinToString("\n") { x -> x.asObj().let { "- ${it.str("name")} (${(it.int("size") ?: 0) / 1024} KB) ${it.str("browser_download_url")}" } }
                )
            }
            "search_code" -> needToken() ?: run {
                val r = api("/search/code?q=${Net.enc(a.req("query"))}&per_page=${per(a)}").asObj()
                ToolResult("${r.str("total_count")} files\n" + r.list("items").joinToString("\n") { x -> x.asObj().let { "- ${it.obj("repository").str("full_name")}: ${it.str("path")} (${it.str("html_url")})" } })
            }
            "get_me" -> needToken() ?: run {
                val u = api("/user").asObj()
                ToolResult("${u.str("login")} (${u.str("name").orEmpty()}) · ${u.str("public_repos")} public repos · followers ${u.str("followers")} · ${u.str("html_url")}")
            }
            "create_issue" -> needToken() ?: run {
                val body = linkedMapOf<String, Any?>("title" to a.req("title"), "body" to a.str("body").orEmpty())
                val labels = a.strList("labels")
                if (labels.isNotEmpty()) body["labels"] = labels
                val i = api("/repos/${owner()}/${repo()}/issues", "POST", body).asObj()
                ToolResult("Created issue #${i.str("number")}: ${i.str("html_url")}")
            }
            "add_issue_comment" -> needToken() ?: run {
                val num = a.int("issue_number") ?: throw IllegalArgumentException("Missing required argument: issue_number")
                val c = api("/repos/${owner()}/${repo()}/issues/$num/comments", "POST", mapOf("body" to a.req("body"))).asObj()
                ToolResult("Comment added: ${c.str("html_url")}")
            }
            else -> ToolResult("Unknown tool: $tool", true)
        }
    }
}

/** Base64 decoding without java.util.Base64 (API 26+) or android.util (not in unit tests). */
object Base64Lite {
    private val table = IntArray(256) { -1 }.also { t ->
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".forEachIndexed { i, c -> t[c.code] = i }
        t['-'.code] = 62; t['_'.code] = 63
    }

    fun decode(s: String): ByteArray {
        val out = java.io.ByteArrayOutputStream(s.length * 3 / 4)
        var buf = 0
        var bits = 0
        for (c in s) {
            if (c == '=') break
            val v = if (c.code < 256) table[c.code] else -1
            if (v < 0) continue
            buf = (buf shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buf shr bits) and 0xff)
            }
        }
        return out.toByteArray()
    }
}
