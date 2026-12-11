package com.absolute.maginx.plugins

import java.io.File

/**
 * Serena-style semantic code tools over the app's /workspace folder (Serena itself needs a desktop + language servers;
 * this "lite" port keeps Serena's tool names and finds symbols with per-language rules instead of an LSP).
 * Lets the AI navigate and edit code by symbol (function, class, method) instead of rewriting whole files.
 */
class CodeNavServer(private val root: File) : NativeRuntime {

    override val tools = listOf(
        ToolDef("get_symbols_overview", "List the top-level symbols (classes, functions, methods, constants) of a code file or every file in a folder of /workspace.",
            obj("path" to s("File or folder under /workspace, e.g. /workspace/app/src"), required = listOf("path")), readOnly = true),
        ToolDef("find_symbol", "Find where a symbol is defined (name or Class/method path) and optionally show its body.",
            obj("name" to s("Symbol name, e.g. 'login' or 'UserRepo/save'"), "path" to s("Limit to this file/folder (optional)"), "include_body" to b("Show the code (default true)"), required = listOf("name")), readOnly = true),
        ToolDef("find_referencing_symbols", "Find every place a symbol is used, with the enclosing symbol and line.",
            obj("name" to s("Symbol name"), "path" to s("Limit to this file/folder (optional)"), required = listOf("name")), readOnly = true),
        ToolDef("search_for_pattern", "Regex search across /workspace code files, with line numbers and a little context.",
            obj("pattern" to s("Regular expression"), "path" to s("Limit to this file/folder (optional)"), "context_lines" to n("Lines of context (default 1)"), required = listOf("pattern")), readOnly = true),
        ToolDef("replace_symbol_body", "Replace the whole definition of a symbol (signature + body) with new code. Returns a diff.",
            obj("name" to s("Symbol name or Class/method path"), "path" to s("The file"), "body" to s("The complete new definition"), required = listOf("name", "path", "body"))),
        ToolDef("insert_after_symbol", "Insert new code right after a symbol's definition (e.g. a new method after an existing one).",
            obj("name" to s("Symbol name"), "path" to s("The file"), "code" to s("Code to insert"), required = listOf("name", "path", "code")))
    )

    data class Sym(val name: String, val kind: String, val file: File, val start: Int, val end: Int, val parent: String?) {
        val path get() = if (parent != null) "$parent/$name" else name
    }

    private val codeExt = setOf("kt", "kts", "java", "js", "jsx", "ts", "tsx", "mjs", "cjs", "py", "go", "rs", "c", "h", "cpp", "hpp", "cs", "swift", "dart", "php", "rb", "scala", "vue", "svelte", "html")

    private fun resolve(p: String?): File {
        val rel = p.orEmpty().trim().removePrefix("/workspace").trim('/')
        val f = File(root, rel).canonicalFile
        if (!f.path.startsWith(root.canonicalPath)) throw IllegalArgumentException("Path must be inside /workspace")
        if (!f.exists()) throw IllegalArgumentException("Not found: /workspace/$rel")
        return f
    }

    private fun show(f: File) = "/workspace/" + f.canonicalFile.relativeTo(root.canonicalFile).path

    private fun files(base: File): List<File> =
        (if (base.isFile) sequenceOf(base) else base.walkTopDown().onEnter { it.name !in setOf("node_modules", ".git", "build", "dist", "__pycache__") })
            .filter { it.isFile && it.extension.lowercase() in codeExt && it.length() < 400_000 }.take(800).toList()

    // ------------------------------------------------------------------ symbol finder

    private val braceDecl = Regex(
        """^\s*(?:(?:export|default|public|private|protected|internal|open|abstract|final|override|static|async|suspend|inline|data|sealed|enum|inner|const|pub|unsafe|virtual|partial|readonly|lateinit)\s+)*""" +
            """(class|interface|object|enum class|struct|trait|impl|fun|function|func|fn|def|record|type|val|var|const|let)\s+(?:<[^>]*>\s*)?(?:[A-Za-z_][\w.]*\.)?([A-Za-z_$][\w$]*)"""
    )
    private val jsArrow = Regex("""^\s*(?:export\s+)?(?:const|let|var)\s+([A-Za-z_$][\w$]*)\s*=\s*(?:async\s*)?(?:\([^)]*\)|[A-Za-z_$][\w$]*)\s*=>""")
    private val method = Regex("""^\s*(?:(?:public|private|protected|static|async|override|final|get|set)\s+)*([A-Za-z_$][\w$]*)\s*\([^;{]*\)\s*(?::\s*[\w<>\[\]|, ?]+)?\s*\{\s*$""")
    private val pyDecl = Regex("""^(\s*)(?:async\s+)?(def|class)\s+([A-Za-z_]\w*)""")

    fun symbols(f: File): List<Sym> {
        val lines = f.readLines()
        val out = ArrayList<Sym>()
        if (f.extension == "py") {
            val stack = ArrayList<Pair<Int, String>>()
            lines.forEachIndexed { i, l ->
                val m = pyDecl.find(l) ?: return@forEachIndexed
                val indent = m.groupValues[1].length
                while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.size - 1)
                var end = i
                for (j in i + 1 until lines.size) {
                    val t = lines[j]
                    if (t.isBlank()) continue
                    if (t.length - t.trimStart().length <= indent) break
                    end = j
                }
                out += Sym(m.groupValues[3], if (m.groupValues[2] == "class") "class" else if (stack.isEmpty()) "function" else "method", f, i, end, stack.lastOrNull()?.second)
                if (m.groupValues[2] == "class") stack += indent to m.groupValues[3]
            }
            return out
        }
        val parents = ArrayList<Pair<Int, Sym>>() // brace depth at which the parent's body is open
        var depth = 0
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            val code = stripStrings(l)
            val decl = braceDecl.find(code)
            val name: String?
            val kind: String?
            val arrow = jsArrow.find(code)
            when {
                arrow != null && depth <= (parents.lastOrNull()?.first ?: 0) -> { name = arrow.groupValues[1]; kind = "function" }
                decl != null && !(decl.groupValues[1] in setOf("val", "var", "let", "const") && depth > (parents.lastOrNull()?.first ?: 0)) -> {
                    name = decl.groupValues[2]; kind = when (decl.groupValues[1]) {
                        "fun", "function", "func", "fn", "def" -> if (parents.isEmpty()) "function" else "method"
                        "val", "var", "let", "const" -> "constant"
                        else -> decl.groupValues[1].removeSuffix(" class")
                    }
                }
                parents.isNotEmpty() && depth == parents.last().first && method.find(code)?.groupValues?.get(1)?.let { it !in setOf("if", "for", "while", "switch", "catch", "return", "function") } == true ->
                    { name = method.find(code)!!.groupValues[1]; kind = "method" }
                else -> { name = null; kind = null }
            }
            if (name != null && kind != null && depth <= (parents.lastOrNull()?.first ?: 0)) {
                val end = blockEnd(lines, i)
                val sym = Sym(name, kind, f, i, end, parents.lastOrNull()?.second?.path)
                out += sym
                if (kind in setOf("class", "interface", "object", "enum", "struct", "trait", "impl", "record") && end > i) {
                    parents += (depth + 1) to sym
                }
            }
            depth += code.count { it == '{' } - code.count { it == '}' }
            while (parents.isNotEmpty() && (depth < parents.last().first || i >= parents.last().second.end)) parents.removeAt(parents.size - 1)
            i++
        }
        return out
    }

    private fun stripStrings(l: String): String = l.replace(Regex("\"(?:\\\\.|[^\"\\\\])*\""), "\"\"").replace(Regex("'(?:\\\\.|[^'\\\\])*'"), "''")
        .replace(Regex("`[^`]*`"), "``").substringBefore("//")

    /** Last line of the declaration starting at [start]: matching brace, or the end of a one-line / expression declaration. */
    private fun blockEnd(lines: List<String>, start: Int): Int {
        var depth = 0
        var opened = false
        var parens = 0
        for (j in start until minOf(lines.size, start + 3000)) {
            val c = stripStrings(lines[j])
            for (ch in c) {
                when (ch) {
                    '(' -> parens++; ')' -> parens--
                    '{' -> { depth++; opened = true }
                    '}' -> { depth--; if (opened && depth == 0) return j }
                }
            }
            if (!opened && parens <= 0) {
                val t = c.trimEnd()
                val next = lines.getOrNull(j + 1)?.trimStart().orEmpty()
                val continues = t.endsWith("=") || t.endsWith(",") || t.endsWith("(") || t.endsWith("->") || t.endsWith("=>") ||
                    t.endsWith(":") && !t.trimStart().startsWith("def ") || next.startsWith("{") || next.startsWith(".") || next.startsWith("?:")
                if (!continues) return j
            }
        }
        return start
    }

    private fun match(syms: List<Sym>, q: String): List<Sym> {
        val parts = q.trim().trim('/').split('/', '.')
        val name = parts.last()
        val parent = parts.dropLast(1).lastOrNull()
        return syms.filter { it.name == name && (parent == null || it.parent?.substringAfterLast('/') == parent) }
            .ifEmpty { syms.filter { it.name.equals(name, true) } }
    }

    private fun numbered(f: File, a: Int, b: Int): String = f.readLines().subList(a, b + 1).mapIndexed { k, l -> "${(a + k + 1).toString().padStart(4)}  $l" }.joinToString("\n")

    // ------------------------------------------------------------------ tools

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = try {
        ToolResult(run(tool, args))
    } catch (e: IllegalArgumentException) {
        ToolResult(e.message ?: "Bad arguments", true)
    } catch (e: Exception) {
        ToolResult("${e.javaClass.simpleName}: ${e.message}", true)
    }

    private fun run(tool: String, args: Map<String, Any?>): String {
        root.mkdirs()
        return when (tool) {
            "get_symbols_overview" -> {
                val fs = files(resolve(args.req("path")))
                if (fs.isEmpty()) return "No code files there."
                fs.take(60).joinToString("\n\n") { f ->
                    val syms = symbols(f)
                    show(f) + ":\n" + if (syms.isEmpty()) "  (no symbols found)" else syms.take(80).joinToString("\n") { sy ->
                        "  ".repeat(1 + (sy.parent?.count { it == '/' }?.plus(1) ?: 0)) + "${sy.kind} ${sy.name}  (lines ${sy.start + 1}-${sy.end + 1})"
                    }
                }
            }
            "find_symbol" -> {
                val q = args.req("name")
                val body = args.bool("include_body") ?: true
                val hits = files(resolve(args.str("path"))).flatMap { f -> match(symbols(f), q) }
                if (hits.isEmpty()) return "No symbol named \"$q\" in ${args.str("path") ?: "/workspace"}. Try search_for_pattern."
                hits.take(8).joinToString("\n\n") { h ->
                    "${h.kind} ${h.path} in ${show(h.file)} lines ${h.start + 1}-${h.end + 1}" + if (body) "\n" + numbered(h.file, h.start, minOf(h.end, h.start + 120)) else ""
                }
            }
            "find_referencing_symbols" -> {
                val name = args.req("name").substringAfterLast('/').substringAfterLast('.')
                val rx = Regex("""(?<![\w$])${Regex.escape(name)}(?![\w$])""")
                val out = ArrayList<String>()
                for (f in files(resolve(args.str("path")))) {
                    val syms = symbols(f)
                    f.readLines().forEachIndexed { i, l ->
                        if (rx.containsMatchIn(stripStrings(l))) {
                            val def = syms.any { it.start == i && it.name == name }
                            if (!def) {
                                val encl = syms.filter { i in it.start..it.end }.minByOrNull { it.end - it.start }
                                out += "${show(f)}:${i + 1}  in ${encl?.let { "${it.kind} ${it.path}" } ?: "top level"}:  ${l.trim().take(160)}"
                            }
                        }
                        if (out.size >= 80) return@forEachIndexed
                    }
                }
                if (out.isEmpty()) "No references to \"$name\" found." else "${out.size} reference(s) to $name:\n" + out.joinToString("\n")
            }
            "search_for_pattern" -> {
                val rx = try { Regex(args.req("pattern")) } catch (e: Exception) { throw IllegalArgumentException("Invalid regex: ${e.message}") }
                val ctx = (args.int("context_lines") ?: 1).coerceIn(0, 5)
                val out = StringBuilder()
                var hits = 0
                for (f in files(resolve(args.str("path")))) {
                    val lines = f.readLines()
                    lines.forEachIndexed { i, l ->
                        if (hits < 60 && rx.containsMatchIn(l)) {
                            hits++
                            out.append(show(f)).append(':').append(i + 1).append('\n')
                            for (k in maxOf(0, i - ctx)..minOf(lines.size - 1, i + ctx)) out.append(if (k == i) "> " else "  ").append((k + 1).toString().padStart(4)).append("  ").append(lines[k]).append('\n')
                        }
                    }
                }
                if (hits == 0) "No matches." else "$hits match(es):\n$out"
            }
            "replace_symbol_body", "insert_after_symbol" -> {
                val f = resolve(args.req("path"))
                if (!f.isFile) throw IllegalArgumentException("path must be a file")
                val hit = match(symbols(f), args.req("name")).firstOrNull() ?: throw IllegalArgumentException("No symbol \"${args.str("name")}\" in ${show(f)}")
                val lines = f.readLines().toMutableList()
                val old = lines.subList(hit.start, hit.end + 1).toList()
                val indent = lines[hit.start].takeWhile { it == ' ' || it == '\t' }
                if (tool == "replace_symbol_body") {
                    val newLines = reindent(args.req("body"), indent)
                    repeat(hit.end - hit.start + 1) { lines.removeAt(hit.start) }
                    lines.addAll(hit.start, newLines)
                    f.writeText(lines.joinToString("\n") + "\n")
                    "Replaced ${hit.kind} ${hit.path} in ${show(f)}:\n" + old.joinToString("\n") { "- $it" } + "\n" + newLines.joinToString("\n") { "+ $it" }
                } else {
                    val newLines = listOf("") + reindent(args.req("code"), indent)
                    lines.addAll(hit.end + 1, newLines)
                    f.writeText(lines.joinToString("\n") + "\n")
                    "Inserted ${newLines.size - 1} line(s) after ${hit.kind} ${hit.path} (line ${hit.end + 1}) in ${show(f)}:\n" + newLines.joinToString("\n") { "+ $it" }
                }
            }
            else -> throw IllegalArgumentException("Unknown tool $tool")
        }
    }

    private fun reindent(code: String, indent: String): List<String> {
        val ls = code.trimEnd().lines().dropWhile { it.isBlank() }
        val common = ls.filter { it.isNotBlank() }.minOfOrNull { it.length - it.trimStart().length } ?: 0
        return ls.map { if (it.isBlank()) "" else indent + it.drop(common) }
    }
}
