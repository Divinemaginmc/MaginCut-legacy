package com.absolute.maginx.plugins

import com.absolute.maginx.ai.Skills
import org.junit.Assert.assertTrue
import org.junit.Test

/** The universal installer without a network: command detection, package mapping, SKILL.md, .mcp.json and marketplaces. */
class InstallerTest {
    private val failures = ArrayList<String>()
    private var passes = 0

    private fun check(name: String, ok: Boolean, detail: Any? = null) {
        if (ok) passes++ else failures += name + if (detail != null) "  -> " + detail.toString().take(400) else ""
    }

    @Test
    fun offlineChecks() {
        // ---------------- detect
        val d1 = Installer.detect("npx -y @modelcontextprotocol/server-memory")
        check("npx -> package", d1 is Installer.Src.Package && d1.pkg == "@modelcontextprotocol/server-memory", d1)
        val d2 = Installer.detect("npx skills add anthropics/skills --skill pdf")
        check("skills add", d2 is Installer.Src.SkillsAdd && d2.owner == "anthropics" && d2.repo == "skills" && d2.only == listOf("pdf"), d2)
        val d3 = Installer.detect("/plugin marketplace add anthropics/claude-plugins-official")
        check("marketplace add", d3 is Installer.Src.MarketAdd && d3.repo == "claude-plugins-official", d3)
        val d4 = Installer.detect("/plugin install superpowers@superpowers-marketplace")
        check("plugin install", d4 is Installer.Src.ClaudeInstall && d4.plugin == "superpowers" && d4.market == "superpowers-marketplace", d4)
        val d5 = Installer.detect("https://github.com/nextlevelbuilder/ui-ux-pro-max-skill")
        check("github repo", d5 is Installer.Src.Repo && d5.owner == "nextlevelbuilder" && d5.path == "", d5)
        val d6 = Installer.detect("npm i @scope/package@1.2.0")
        check("npm i", d6 is Installer.Src.Package && Installer.norm(d6.pkg) == "@scope/package", d6)
        val d7 = Installer.detect("uvx mcp-server-time --local-timezone=Africa/Nairobi")
        check("uvx", d7 is Installer.Src.Package && d7.pkg == "mcp-server-time", d7)
        val d8 = Installer.detect("npx -y mcp-remote https://mcp.linear.app/sse")
        check("mcp-remote -> remote", d8 is Installer.Src.Remote && d8.url == "https://mcp.linear.app/sse", d8)
        val d9 = Installer.detect("docker run -i --rm -e TOKEN mcp/fetch")
        check("docker image", d9 is Installer.Src.Package && Installer.norm(d9.pkg) == "fetch", d9)
        val d10 = Installer.detect("https://github.com/anthropics/skills/tree/main/skills/pdf")
        check("github folder", d10 is Installer.Src.Repo && d10.ref == "main" && d10.path == "skills/pdf", d10)
        val d11 = Installer.detect("https://github.com/o/r/blob/main/skills/x/SKILL.md")
        check("SKILL.md link -> raw", d11 is Installer.Src.SkillFile && d11.url == "https://raw.githubusercontent.com/o/r/main/skills/x/SKILL.md", d11)
        check("owner/repo", Installer.detect("obra/superpowers") is Installer.Src.Repo)
        check("mcp url left to Manifest", Installer.detect("https://mcp.deepwiki.com/mcp") == null)
        check("json left to Manifest", Installer.detect("{\"mcpServers\":{}}") == null)
        check("pip install", (Installer.detect("pip install mcp-server-fetch==1.0") as? Installer.Src.Package)?.let { Installer.norm(it.pkg) } == "mcp-server-fetch")

        // ---------------- packages -> phone
        check("memory -> native", Installer.known("@modelcontextprotocol/server-memory")?.native == Catalog.memory.native)
        check("filesystem -> native", Installer.known("@modelcontextprotocol/server-filesystem@latest")?.kind == "native")
        check("context7 -> hosted", Installer.known("@upstash/context7-mcp")?.url == "https://mcp.context7.com/mcp")
        Installer.cloudBase = "https://x.supabase.co"
        check("time -> cloud bridge", Installer.known("mcp-server-time")?.url == "https://x.supabase.co/functions/v1/maginx-mcp/time", Installer.known("mcp-server-time"))
        check("unknown -> null", Installer.known("@someone/totally-unknown") == null)

        // ---------------- SKILL.md
        val md = "---\nname: pdf\ndescription: >\n  Work with PDF files:\n  fill forms, merge.\nlicense: MIT\n---\n# PDF\n\nUse pypdf to read and merge PDF files step by step.\n"
        val sk = Installer.parseSkill(md, "fallback", "anthropics/skills")
        check("skill parsed", sk != null && sk.name == "pdf" && sk.description == "Work with PDF files: fill forms, merge." && sk.instruction.startsWith("# PDF"), sk)
        val quoted = Installer.frontMatter("---\nname: \"brainstorming\"\ndescription: 'It''s for ideas'\n---\nbody").first
        check("front matter quotes", quoted["name"] == "brainstorming" && quoted["description"] == "It's for ideas", quoted)
        val cmd = Installer.parseCommand("---\ndescription: Review a PR\n---\nReview the pull request \$ARGUMENTS carefully and list issues.", "review", "x/y")
        check("command skill", cmd != null && cmd.name == "/review" && cmd.kind == "command", cmd)
        check("command trigger", Skills.userTrigger("/review", true).containsMatchIn("/review 42") && !Skills.userTrigger("/review", true).containsMatchIn("please review"))
        val tr = Skills.userTrigger("executing-plans", false)
        check("skill trigger", tr.containsMatchIn("Executing plans now") && tr.containsMatchIn("let's execute this") && !tr.containsMatchIn("hello there"), tr.pattern)

        // ---------------- .mcp.json
        check("env -> setting", Installer.envToSetting("Bearer \${GITHUB_PERSONAL_ACCESS_TOKEN}") == "Bearer {github_personal_access_token}")
        val mcp = PJson.obj("""{"github":{"type":"http","url":"https://api.githubcopilot.com/mcp/","headers":{"Authorization":"Bearer ${'$'}{GITHUB_TOKEN}"}},"mem":{"command":"npx","args":["-y","@modelcontextprotocol/server-memory"]},"weird":{"command":"node","args":["x.js"]}}""")!!
        val (ps, warn) = Installer.fromMcpJson(mcp, "github")
        val gh = ps.firstOrNull { it.url?.contains("githubcopilot") == true }
        check("mcp.json http", gh != null && gh.headers["Authorization"] == "Bearer {github_token}" && gh.settings.any { it.key == "github_token" }, gh)
        check("mcp.json stdio -> native", ps.any { it.kind == "native" && it.native == Catalog.memory.native }, ps.map { it.id })
        check("mcp.json unknown warns", warn.any { it.contains("weird") }, warn)

        // ---------------- marketplace
        val market = PJson.obj("""{"name":"m","plugins":[
            {"name":"rel","description":"d","source":"./plugins/rel"},
            {"name":"url","source":{"source":"url","url":"https://github.com/o/r.git"}},
            {"name":"sub","source":{"source":"git-subdir","url":"https://github.com/a/b.git","path":"plugins/sub","ref":"main"}},
            {"name":"gh","source":{"source":"github","repo":"c/d"}},
            {"name":"cmd","source":{"source":"command","command":"x"}}]}""")!!
        val (mn, es) = Installer.parseMarket(market, "own", "mk", "")
        check("market name", mn == "m")
        check("market relative", es[0].owner == "own" && es[0].repo == "mk" && es[0].path == "plugins/rel", es[0])
        check("market url", es[1].owner == "o" && es[1].repo == "r" && es[1].path == "", es[1])
        check("market git-subdir", es[2].owner == "a" && es[2].path == "plugins/sub" && es[2].ref == "main", es[2])
        check("market github", es[3].owner == "c" && es[3].repo == "d", es[3])
        check("market command unsupported", !es[4].supported, es[4])

        // ---------------- skills index / block budget
        val big = com.absolute.maginx.ai.Skill("u_x", "x", "Installed", "🧠", "desc", "y".repeat(30_000), true, source = "a/b")
        check("block bounded", Skills.block(listOf(big)).length < 25_000)
        check("index lists", Skills.index(listOf(big), true).contains("- x: desc") && Skills.index(listOf(big), true).contains("mx__load_skill"))

        println("InstallerTest: $passes passed, ${failures.size} failed")
        failures.forEach { println("FAIL: $it") }
        assertTrue("Installer checks failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
