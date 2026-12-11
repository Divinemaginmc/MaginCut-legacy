package com.absolute.maginx

import com.absolute.maginx.ai.Cite
import com.absolute.maginx.ai.Commands
import com.absolute.maginx.ai.LiveTools
import com.absolute.maginx.ai.Personas
import com.absolute.maginx.ai.Pictures
import com.absolute.maginx.ai.PromptBuilder
import com.absolute.maginx.ai.Quiz
import com.absolute.maginx.ai.Reddit
import com.absolute.maginx.ai.Research
import com.absolute.maginx.ai.Studio
import com.absolute.maginx.ai.YouTube
import com.absolute.maginx.data.ChatMsg
import com.absolute.maginx.data.Source
import com.absolute.maginx.ui.MdBlock
import com.absolute.maginx.ui.boardGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v-1:18: cheat codes, receipts, quiz cards, Vibe Studio, personality signatures, Web Search as a tool. */
class VibeTest {

    // ------------------------------------------------------------------ cheat codes

    @Test
    fun cheatCodesParse() {
        val pro = Commands.parse("/pro write my boss an email")
        assertNotNull(pro)
        assertEquals("pro", pro!!.cmd.id)
        assertEquals("write my boss an email", pro.rest)
        assertEquals("factcheck", Commands.parse("/fc cold showers boost testosterone")?.cmd?.id)
        assertEquals("pro", Commands.parse("/PRO hi")?.cmd?.id)
        assertEquals("", Commands.parse("/help")?.rest)
        // Not codes: paths, unknown words, a slash in the middle.
        assertNull(Commands.parse("/sdcard/Download/x.png"))
        assertNull(Commands.parse("/notacode hello"))
        assertNull(Commands.parse("hello /pro"))
        assertNull(Commands.parse("plain text"))
    }

    @Test
    fun cheatMenuSuggestions() {
        assertEquals(Commands.all.size, Commands.suggest("/").size)
        assertEquals("factcheck", Commands.suggest("/f").first().id)
        assertTrue(Commands.suggest("/pro write").isEmpty())
        assertTrue(Commands.suggest("hello").isEmpty())
        // Every name (id or alias) belongs to exactly one code.
        val names = Commands.all.flatMap { listOf(it.id) + it.aliases }
        assertEquals(names.size, names.toSet().size)
        val help = Commands.helpText()
        Commands.all.forEach { assertTrue("help lists /${it.id}", help.contains("/" + it.id)) }
        listOf("factcheck", "pro", "deep", "quick", "web", "image", "eli5", "tldr", "roast", "story", "vibe", "sources", "translate", "help")
            .forEach { assertNotNull("missing /$it", Commands.byId(it)) }
    }

    @Test
    fun cheatCodeEffects() {
        assertEquals("psychoroast", Commands.persona("roast"))
        assertEquals("story", Commands.persona("story"))
        assertEquals("coder", Commands.persona("vibe"))
        assertNull(Commands.persona("pro"))
        assertTrue(Commands.rule(Commands.parse("/pro x")!!).contains("PROFESSIONAL"))
        assertEquals("Summarise your last answer.", Commands.ask(Commands.parse("/tldr")!!))
        assertEquals("a dragon", Commands.ask(Commands.parse("/story a dragon")!!))
        assertTrue(Commands.usage(Commands.byId("pro")!!).contains("/pro"))
    }

    // ------------------------------------------------------------------ receipts

    private val srcs = listOf(
        Source("BBC News", "https://www.bbc.com/news/x", ""),
        Source("Wikipedia", "https://en.wikipedia.org/wiki/Y", "")
    )

    @Test
    fun roastFactCheckTrigger() {
        assertFalse(Cite.roastCheck("lol", 5))
        assertTrue(Cite.roastCheck("is it true that sharks never sleep at all", 1))
        // Savage and up always check; low levels only for checkable facts.
        assertTrue(Cite.roastCheck("roast my friend because she never replies on time", 3))
        assertFalse(Cite.roastCheck("roast my friend because she never replies on time", 1))
        assertTrue(Cite.checkable("He said Andrew Tate is the richest man alive"))
        val q = Cite.query("roast him, he claims he earns 5 million a year https://x.com/a")
        assertTrue(q.contains("5 million"))
        assertFalse(q.contains("roast"))
        assertFalse(q.contains("http"))
    }

    @Test
    fun citationsBecomeSiteChips() {
        val out = Cite.link("He is 5 foot 7 [2]. Rich [1, 2].", srcs)
        assertTrue(out, out.contains("[🌐 en.wikipedia.org](https://en.wikipedia.org/wiki/Y)"))
        assertTrue(out, out.contains("[🌐 bbc.com](https://www.bbc.com/news/x)"))
        assertEquals("Out of range [3].", Cite.link("Out of range [3].", srcs))
        val code = "```\nval x = arr[1]\n```"
        assertEquals(code, Cite.link(code, srcs))
        assertEquals("Tall.", Cite.strip("Tall [2].", srcs))
        assertTrue(Cite.sourcesReply(emptyList(), emptyList()).contains("/web"))
        assertTrue(Cite.sourcesReply(srcs, emptyList()).contains("bbc.com"))
        assertTrue(Cite.receiptsRule(2).contains("[2]"))
    }

    // ------------------------------------------------------------------ quiz cards

    @Test
    fun quizBlockParses() {
        val block = "Q: What does DNA stand for?\nA) Deoxyribonucleic acid\nB) Dynamic nuclear atom\nC) Double nitrogen acid\n" +
            "Answer: A\nWhy: It stores genes.\n\nQ: 2 + 2?\nA) 3\nB) 4\nAnswer: B\nWhy: Maths."
        val qs = Quiz.parse(block)
        assertEquals(2, qs.size)
        assertEquals("What does DNA stand for?", qs[0].q)
        assertEquals(3, qs[0].options.size)
        assertEquals(0, qs[0].answer)
        assertEquals("It stores genes.", qs[0].why)
        assertEquals(1, qs[1].answer)
        // No answer = not a usable question.
        assertTrue(Quiz.parse("Q: x?\nA) 1\nB) 2").isEmpty())
    }

    // ------------------------------------------------------------------ Vibe Studio

    private val v1Reply = "Built it!\n\n```html\n<!-- index.html -->\n<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"style.css\"></head>" +
        "<body><h1>Hi</h1><script src=\"app.js\"></script></body></html>\n```\n\n```css\n/* style.css */\nh1 { color: red; }\n```\n\n" +
        "```javascript\n// app.js\nconsole.log('hi');\n```\nNext: dark mode | sounds | high scores"
    private val v2Reply = "The heading glows now.\n\n```css\n/* style.css */\nh1 { color: red; text-shadow: 0 0 12px red; }\n```\nNext: pulse | colours | font"

    private fun msg(id: String, role: String, text: String, studio: String = "") = ChatMsg(id = id, role = role, text = text, time = 1L, studio = studio)

    @Test
    fun studioKnowsBuildRequests() {
        assertTrue(Studio.wants("build me a neon pomodoro timer app"))
        assertTrue(Studio.wants("Make a website for my bakery"))
        assertFalse(Studio.wants("how do I create a website?"))
        assertFalse(Studio.wants("what's the weather today"))
        assertEquals(0, Studio.start(listOf(msg("u", "user", "/vibe a todo list")), "learning"))
        assertEquals(-1, Studio.start(listOf(msg("u", "user", "build me a timer app")), "story"))
    }

    @Test
    fun studioFilesVersionsAndRestore() {
        val files = Studio.filesIn(v1Reply)
        assertEquals(setOf("index.html", "style.css", "app.js"), files.keys)
        assertFalse(files["style.css"]!!.contains("style.css"))
        val chat = listOf(
            msg("u1", "user", "build me a neon timer app"),
            msg("a1", "assistant", v1Reply),
            msg("u2", "user", "make the heading glow"),
            msg("a2", "assistant", v2Reply)
        )
        val p = Studio.project(chat, "coder")
        assertEquals(2, p.versions.size)
        assertEquals(listOf("style.css"), p.head!!.changed)
        assertEquals(3, p.head!!.files.size)
        assertTrue(p.head!!.files["style.css"]!!.contains("text-shadow"))
        // Restore version 1: a new version with v1's files.
        val restored = Studio.project(chat + msg("a3", "assistant", "Restored", Studio.RESTORE + "a1"), "coder")
        assertEquals(3, restored.versions.size)
        assertEquals(1, restored.head!!.restoredFrom)
        assertFalse(restored.head!!.files["style.css"]!!.contains("text-shadow"))
        // Not a build chat.
        assertTrue(Studio.project(listOf(msg("u", "user", "hi"), msg("a", "assistant", v1Reply)), "default").versions.isEmpty())
    }

    @Test
    fun studioBundleDisplayAndIdeas() {
        val html = Studio.bundle(Studio.filesIn(v1Reply))
        assertTrue(html.contains("h1 { color: red; }"))
        assertTrue(html.contains("console.log('hi')"))
        assertFalse(html.contains("href=\"style.css\""))
        assertFalse(html.contains("src=\"app.js\""))
        assertEquals("Built it!", Studio.display(v1Reply))
        assertEquals(listOf("dark mode", "sounds", "high scores"), Studio.ideas(v1Reply))
        assertEquals("style.css", Studio.writing("Here:\n```css\n/* style.css */\nh1 {"))
        assertNull(Studio.writing(v1Reply))
        assertEquals("my-neon-timer", Studio.slug("My Neon Timer!"))
        assertTrue(Studio.promptBlock(Studio.Project(emptyList())).contains("NEW PROJECT"))
        val p = Studio.project(listOf(msg("u1", "user", "build me a neon timer app"), msg("a1", "assistant", v1Reply)), "coder")
        assertTrue(Studio.promptBlock(p).contains("--- index.html ---"))
    }

    // ------------------------------------------------------------------ personalities

    @Test
    fun webSearchIsAToolNotAPersonality() {
        assertFalse(Personas.all.any { it.id == "search" })
        assertEquals("default", Personas.byId("search").id)
        assertTrue(PromptBuilder.wantsSearch("what's the price of bitcoin today", "default"))
        assertTrue(PromptBuilder.wantsSearch("is it true that bananas are radioactive", "mentor"))
        // Story / Creative only search when asked: "today" alone is a plot detail there, not a news question.
        assertFalse(PromptBuilder.wantsSearch("write a story about a dragon who wakes up today", "story"))
        assertTrue(PromptBuilder.wantsSearch("write a story about a dragon who wakes up today", "default"))
        assertTrue(PromptBuilder.wantsSearch("look it up: real dragon myths in Japan", "story"))
        assertFalse(Research.DEFAULT_PERSONAS.containsKey("search"))
    }

    @Test
    fun everyPersonalityHasItsOwnSignature() {
        assertTrue(Personas.byId("mentor").prompt.contains("Dojo task"))
        assertTrue(Personas.byId("learning").prompt.contains("quiz"))
        assertTrue(Personas.byId("coder").prompt.contains("Vibe Studio"))
        assertTrue(Personas.byId("default").prompt.contains("TL;DR"))
        val story = Pictures.personaTurn("story")
        assertTrue(story.web)
        assertEquals(Pictures.STORY_NOTE, story.webNote)
        // default used to ship with no pictures; since 8 Dec it carries the EXPLAINER signature.
        val explain = Pictures.personaTurn("default")
        assertTrue(explain.web)
        assertEquals(Pictures.EXPLAIN_NOTE, explain.webNote)
        assertEquals(6, Pictures.merge(Pictures.Turn(), Pictures.personaTurn("creative")).max)
        assertTrue(Pictures.promptBlock(Pictures.personaTurn("creative"), false).contains("Mood board"))
        assertTrue(Pictures.promptBlock(Pictures.personaTurn("story"), false).contains("ILLUSTRATED STORY"))
    }

    @Test
    fun moodBoardGroupsPictureRuns() {
        val pic = { n: Int -> MdBlock.Picture("ref $n", "https://img.example/$n.jpg") }
        val blocks = listOf(MdBlock.Heading(2, "Mood board"), pic(1), pic(2), pic(3), pic(4), MdBlock.Para("Palette"), pic(5), pic(6))
        val groups = boardGroups(blocks)
        assertEquals(listOf(1, 4, 1, 1, 1), groups.map { it.size })
    }

    // ------------------------------------------------------------------ research fixes (b422e8b)

    @Test
    fun researchKeepsOnlyOnTopicVideos() {
        val terms = setOf("groupchat", "active")
        assertFalse(Research.relevantVideo(YouTube.Video("a", "Talent show winner shocks judges", "TV"), terms))
        assertTrue(Research.relevantVideo(YouTube.Video("b", "How to revive a dead #GroupChat", "Tips"), terms))
        assertTrue(Research.relevantVideo(YouTube.Video("c", "Anything"), emptySet()))
        val v = { k: String -> Research.Verdict("x", k, "", emptyList()) }
        assertEquals("2 proven · 1 mixed", Research.verdictLine(listOf(v("proven"), v("mixed"), v("proven"))))
        assertEquals("1 claim checked, none proven", Research.verdictLine(listOf(v("unverified"))))
    }

    @Test
    fun readerTextIsCleaned() {
        assertEquals("How do I fix a dead group chat?", Reddit.cleanTitle("r/socialskills on Reddit: How do I fix a dead group chat?"))
        assertEquals("I found out the truth", Reddit.cleanTitle("I found out the truth : r/Advice"))
        assertEquals(
            "The real advice is to ask questions often.",
            Reddit.quote("Title: x\nURL Source: y\nThe real advice is to [ask questions](https://a.b) often.")
        )
        assertEquals("Hello", LiveTools.stripReader("Title: A\nURL Source: b\nMarkdown Content:\nHello"))
        val (body, comments) = Reddit.fromReader(
            "Title: t\n\nLog in to Reddit\n\nMy group chat went completely silent after I moved away and I don't know how to restart it.\n\n" +
                "Send a meme that only your group understands, then ask one easy question everyone can answer."
        )
        assertTrue(body.startsWith("My group chat went completely silent"))
        assertEquals(1, comments.size)
    }
}
