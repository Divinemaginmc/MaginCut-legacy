package com.absolute.maginx

import com.absolute.maginx.ai.Cat
import com.absolute.maginx.ai.ChatEngine
import com.absolute.maginx.ai.CoreIdentity
import com.absolute.maginx.ai.Gateways
import com.absolute.maginx.ai.Knowledge
import com.absolute.maginx.ai.LiveTools
import com.absolute.maginx.ai.WebSearch
import com.absolute.maginx.ai.Templates
import com.absolute.maginx.ai.Personas
import com.absolute.maginx.ai.PromptBuilder
import com.absolute.maginx.ai.Skills
import com.absolute.maginx.data.Source
import com.absolute.maginx.data.CloudChat
import com.absolute.maginx.data.SyncMerge
import com.absolute.maginx.ui.MdBlock
import com.absolute.maginx.ui.MdParser
import com.absolute.maginx.voice.EdgeTtsDrm
import com.absolute.maginx.voice.VoicePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MaginXLogicTest {

    @Test
    fun allRequiredPersonalitiesExist() {
        val ids = Personas.all.map { it.id }
        for (id in listOf("default", "psychoroast", "mentor", "learning")) {
            assertTrue("missing $id", id in ids)
        }
        assertEquals(ids.size, ids.toSet().size)
        // Web Search is a tool every personality uses now, not a personality; old Web Search chats open as MAGIN X.
        assertFalse("search" in ids)
        assertEquals("default", Personas.byId("search").id)
        assertEquals("default", Personas.byId("nope").id)
        Personas.all.forEach { assertTrue(it.suggestions.size >= 3) }
    }

    @Test
    fun psychoroastIsTheOwnersPromptAndReplacesRoastAndPsychology() {
        val ids = Personas.all.map { it.id }
        assertFalse("roast" in ids)
        assertFalse("psychology" in ids)
        val p = Personas.byId("psychoroast").prompt
        assertTrue(p.startsWith("IDENTITY: PSYCHOROAST\n\nYou are PSYCHOROAST, an advanced psychological analyst"))
        listOf("1. PSYCHOLOGY ENGINE", "2. DARK PSYCHOLOGY ENGINE", "3. ROASTING ENGINE", "4. SITUATIONAL INTELLIGENCE",
            "5. ROAST INTENSITY", "Level 5: Maximum creative verbal brutality.", "PSYCHOLOGICAL BREAKDOWN:", "FINAL VERDICT:",
            "You are PSYCHOROAST. Intelligence with a dangerous sense of humour.", "SITUATIONAL ROAST INTELLIGENCE",
            "Never invent psychological facts, diagnose people from conversations or pretend you can read minds.").forEach {
            assertTrue(it, p.contains(it))
        }
        assertFalse(p.contains("|"))
        // Old chats saved in the removed modes open in PSYCHOROAST.
        assertEquals("psychoroast", Personas.byId("roast").id)
        assertEquals("psychoroast", Personas.byId("psychology").id)
    }

    @Test
    fun fallbackOrderStartsWithGrexAndEndsWithPollinations() {
        val ids = Gateways.all.map { it.id }
        assertEquals("grexlabs", ids.first())
        assertEquals("pollinations", ids.last())
        // Removed after failing the 5 Dec engine test: they must not come back by accident.
        listOf("gemini", "runcrate", "cloudflare", "huggingface", "llm7", "plugsky").forEach { assertTrue(it, it !in ids) }
        assertTrue(Gateways.all.any { it.vision.isNotEmpty() && it.keyName == null })
        assertTrue(Gateways.all.filter { it.id == "grexlabs" }.all { g -> g.models.all { it.endsWith(":free") } })
    }

    @Test
    fun systemPromptIncludesEverything() {
        val s = PromptBuilder.system(
            Personas.byId("mentor"), "Ade", "Student", "Short answers", listOf("Loves phonk"), "Use Japanese",
            listOf(Source("Wiki", "https://w.org", "snippet")), "Monday 1 December 2026"
        )
        assertTrue(s.contains("Ade"))
        assertTrue(s.contains("Loves phonk"))
        assertTrue(s.contains("Use Japanese"))
        assertTrue(s.contains("[1] Wiki"))
        assertTrue(s.contains("Short answers"))
    }

    @Test
    fun titles() {
        assertEquals("New chat", PromptBuilder.titleFrom("   "))
        assertEquals("Hello there.", PromptBuilder.titleFrom("hello there. how are you"))
        assertTrue(PromptBuilder.titleFrom("a".repeat(100)).endsWith("…"))
    }

    @Test
    fun memoryCommands() {
        assertEquals("I love phonk", PromptBuilder.memoryCommand("Remember that I love phonk."))
        assertEquals("my cat is Luna", PromptBuilder.memoryCommand("please remember my cat is Luna"))
        assertNull(PromptBuilder.memoryCommand("Do you remember the song?"))
    }

    @Test
    fun imagePromptsAndSearchIntent() {
        assertEquals("a red fox", PromptBuilder.imagePrompt("/image a red fox"))
        assertEquals("a dragon at sunset", PromptBuilder.imagePrompt("Draw me a picture of a dragon at sunset"))
        assertNull(PromptBuilder.imagePrompt("How do I draw better?"))
        assertTrue(PromptBuilder.wantsSearch("What's the latest news on AI"))
        assertFalse(PromptBuilder.wantsSearch("Explain recursion"))
    }

    @Test
    fun thinkSplitting() {
        assertEquals("Answer" to "hmm", PromptBuilder.splitThink("<think>hmm</think>Answer"))
        assertEquals("" to "still going", PromptBuilder.splitThink("<think>still going"))
        assertEquals("plain" to "", PromptBuilder.splitThink("plain"))
    }

    @Test
    fun speakableStripsMarkdown() {
        val s = PromptBuilder.speakable("# Hi\n**bold** [link](https://x.y) [1]\n```kotlin\nval x = 1\n```")
        assertFalse(s.contains("*"))
        assertFalse(s.contains("https"))
        assertTrue(s.contains("link"))
        assertTrue(s.contains("(code block)"))
    }

    @Test
    fun markdownParser() {
        val md = "# Title\n\nSome **text**\nmore\n\n- one\n- two\n1. first\n\n```kotlin\nval a = 1\n```\n\n| A | B |\n|---|---|\n| 1 | 2 |\n\n> quote\n---"
        val b = MdParser.parse(md)
        assertEquals(MdBlock.Heading(1, "Title"), b[0])
        assertEquals(MdBlock.Para("Some **text**\nmore"), b[1])
        assertEquals(MdBlock.Bullet("one", null, 0), b[2])
        assertEquals(MdBlock.Bullet("first", "1", 0), b[4])
        assertEquals(MdBlock.Code("kotlin", "val a = 1"), b[5])
        assertEquals(MdBlock.Table(listOf(listOf("A", "B"), listOf("1", "2"))), b[6])
        assertEquals(MdBlock.Quote("quote"), b[7])
        assertEquals(MdBlock.Rule, b[8])
        assertEquals(9, b.size)
    }

    @Test
    fun unfinishedCodeFenceWhileStreaming() {
        val b = MdParser.parse("Here:\n```py\nprint(1)")
        assertEquals(MdBlock.Code("py", "print(1)"), b.last())
    }

    // ------------------------------------------------------------------ v-1:1

    private fun sys(personaId: String, vibe: String? = null, crisis: Boolean = false, heat: String = "Spicy") = PromptBuilder.system(
        Personas.byId(personaId), "", "", "", emptyList(), null, emptyList(), "Friday 4 December 2026",
        vibe = vibe, crisis = crisis, heat = heat
    )

    @Test
    fun everyPersonalityKnowsItsCreatorPledgeAndTheFragCrew() {
        Personas.all.forEach { p ->
            val s = sys(p.id)
            assertTrue(p.id, s.contains("Absolute Magin"))
            assertTrue(p.id, s.contains("Engineered to perfection"))
            assertTrue(p.id, s.contains("MAGIN X PLEDGE"))
            assertTrue(p.id, s.contains("Fragsspeed — true name: Emmanuel"))
            assertTrue(p.id, s.contains("Fragstrenght — true name: Rolent"))
            assertTrue(p.id, s.contains("Fragstrenght Fragspeed — true name: Unknown"))
            assertTrue(p.id, s.contains("never make one up"))
            assertTrue(p.id, s.contains(p.prompt))
        }
    }

    @Test
    fun psychoroastHasIntensityLevels() {
        assertTrue(sys("psychoroast", heat = "5").contains("ROAST INTENSITY (the user's setting): Level 5: Maximum creative verbal brutality"))
        assertTrue(sys("psychoroast", heat = "Savage").contains("Level 4: Ruthless destruction of the argument"))
        assertTrue(sys("psychoroast", heat = "1").contains("Level 1: Light teasing"))
        assertFalse(sys("default").contains("ROAST INTENSITY (the user's setting)"))
        assertEquals(listOf("1", "2", "3", "4", "5"), Skills.heatKeys)
        assertEquals(3, Skills.heatLevel("nonsense"))
        assertEquals("PSYCHOROAST", Personas.byId("psychoroast").name)
        assertTrue(CoreIdentity.standard("psychoroast").contains("never a diagnosis"))
        val roastPack = File("src/main/assets/knowledge/roast.md")
        if (roastPack.exists()) {
            val picked = Knowledge.pick(
                Knowledge.parse("roast", roastPack.readText()),
                "he just annoying goes every where middles in things he's not supposed to be involved in we need comeback",
                setOf("roast"), 3, 4800
            )
            assertTrue(picked.first().title.startsWith("Nosy and annoying"))
        }
    }

    @Test
    fun crisisOverrideGoesFirst() {
        val s = sys("psychoroast", crisis = true)
        assertTrue(s.startsWith("# SAFETY OVERRIDE"))
        assertTrue(s.contains("112") && s.contains("findahelpline"))
        assertTrue(PromptBuilder.crisis("もう死にたい"))
        assertTrue(PromptBuilder.crisis("honestly I want to die"))
        assertTrue(PromptBuilder.crisis("Nataka kufa"))
        assertFalse(PromptBuilder.crisis("this game is killing me lol"))
    }

    @Test
    fun vibeRequests() {
        assertEquals("a femboy", PromptBuilder.vibeRequest("Can you be a femboy pls"))
        assertEquals("Gay", PromptBuilder.vibeRequest("Can you became Gay"))
        assertEquals("a pirate", PromptBuilder.vibeRequest("talk like a pirate"))
        assertEquals("a pirate", PromptBuilder.vibeRequest("Talk to me like a pirate from now on"))
        assertEquals("Fragsspeed", PromptBuilder.vibeRequest("act like Fragsspeed"))
        assertEquals("Shakespeare", PromptBuilder.vibeRequest("From now on talk like Shakespeare"))
        assertEquals("a pirate", PromptBuilder.vibeRequest("From now on you're a pirate"))
        assertEquals("", PromptBuilder.vibeRequest("be normal"))
        assertEquals("", PromptBuilder.vibeRequest("Okay, back to normal please"))
        assertEquals("", PromptBuilder.vibeRequest("stop being a pirate"))
        assertNull(PromptBuilder.vibeRequest("Can you be more specific?"))
        assertNull(PromptBuilder.vibeRequest("You are a genius"))
        assertNull(PromptBuilder.vibeRequest("Explain how to be a good leader"))
        assertTrue(sys("default", vibe = "a pirate").contains("ACTIVE VIBE"))
    }

    @Test
    fun automaticMemory() {
        val f = PromptBuilder.autoFacts("Hi, my name is ade okoth and I live in Osaka.")
        assertTrue(f.toString(), "Their name is Ade Okoth" in f)
        assertTrue(f.toString(), "Lives in Osaka" in f)
        assertEquals(listOf("Their name is Ade"), PromptBuilder.autoFacts("my name is ade and I code"))
        assertTrue("Is 15 years old" in PromptBuilder.autoFacts("I'm 15 years old"))
        assertTrue("Favourite game: Minecraft" in PromptBuilder.autoFacts("my favourite game is Minecraft!"))
        assertTrue(PromptBuilder.autoFacts("How do I cook rice?").isEmpty())
    }

    @Test
    fun knowledgePacksArePickedByTopic() {
        val md = "# Pack\nintro\n## 1. Sleep basics\nKeep a fixed wake time.\n## 2. Money\nBudget first.\n### Saving\nPay yourself first."
        val sections = Knowledge.parse("psychology", md)
        assertEquals(listOf("1. Sleep basics", "2. Money", "Saving"), sections.map { it.title })
        assertEquals("1. Sleep basics", Knowledge.pick(sections, "I can't sleep at night", setOf("psychology")).first().title)
        assertTrue(Knowledge.pick(sections, "I can't sleep", setOf("roast")).isEmpty())
        assertEquals(setOf("psychology"), Knowledge.packsFor("default", "I'm so stressed about exams"))
        assertTrue(Knowledge.packsFor("default", "Write a poem").isEmpty())
        val real = File("src/main/assets/knowledge/psychology.md")
        if (real.exists()) {
            val picked = Knowledge.pick(Knowledge.parse("psychology", real.readText()), "I can't sleep and I overthink", setOf("psychology"))
            assertTrue(picked.isNotEmpty())
        }
    }

    @Test
    fun sixtyTemplatesWithUniqueIds() {
        val ids = Templates.all.map { it.id }
        assertTrue(ids.size >= 60)
        assertEquals(ids.size, ids.toSet().size)
        Cat.values().forEach { c -> assertTrue(Templates.of(c).size >= 15) }
        ids.forEach { assertTrue(it, it.matches(Regex("[a-z0-9_]+"))) }
    }

    @Test
    fun engineCandidatesInterleaveFirstModels() {
        val engine = ChatEngine { "" }
        val c = engine.candidates("auto", deep = false, vision = false)
        val firstFour = c.take(4).map { it.first.id }
        assertEquals(listOf("grexlabs", "kilo", "kilogw", "pollinations"), firstFour)
        assertEquals("pollinations", c.map { it.first.id }.distinct().last())
        assertEquals(c.size, c.toSet().size)
        assertTrue(engine.candidates("kilo", false, false).all { it.first.id == "kilo" })
    }

    @Test
    fun nineRouterIsYourOwnEngineAndGoesFirstOnceSetUp() {
        assertEquals("http://127.0.0.1:20128/v1", Gateways.routerBase("127.0.0.1:20128"))
        assertEquals("http://localhost:20128/v1", Gateways.routerBase(" http://localhost:20128/v1/ "))
        assertEquals("http://127.0.0.1:20128/v1", Gateways.routerBase("http://127.0.0.1:20128/v1/chat/completions"))
        assertEquals("https://pc.tail1234.ts.net/v1", Gateways.routerBase("https://pc.tail1234.ts.net"))
        assertEquals("", Gateways.routerBase("  "))
        // Not set up: never tried.
        assertTrue(ChatEngine { "" }.candidates("auto", false, false).none { it.first.id == Gateways.OWN_ROUTER })
        // Set up: answers first in Auto, with the user's model, and can be pinned.
        val cfg = mapOf("NINEROUTER_URL" to "127.0.0.1:20128", "NINEROUTER_API_KEY" to "test", "NINEROUTER_MODEL" to "kr/claude-sonnet-4.5")
        val engine = ChatEngine { cfg[it].orEmpty() }
        val c = engine.candidates("auto", false, false)
        assertEquals(Gateways.OWN_ROUTER to "kr/claude-sonnet-4.5", c.first().first.id to c.first().second)
        assertEquals("grexlabs", c[1].first.id)
        assertEquals("kr/claude-sonnet-4.5", engine.candidates("auto", false, vision = true).first().second)
        assertTrue(engine.candidates(Gateways.OWN_ROUTER, true, false).all { it.first.id == Gateways.OWN_ROUTER })
        // Key but no model yet: not ready.
        assertTrue(ChatEngine { if (it == "NINEROUTER_MODEL") "" else cfg[it].orEmpty() }
            .candidates("auto", false, false).none { it.first.id == Gateways.OWN_ROUTER })
    }

    @Test
    fun voicePresetsAreHumanNeuralAndShadowMonarchExists() {
        val ids = VoicePresets.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val shadow = VoicePresets.byId("shadow")!!
        assertTrue(shadow.pitch.startsWith("-") && shadow.rate.startsWith("-"))
        VoicePresets.all.forEach {
            assertTrue(it.edgeVoice.endsWith("Neural"))
            assertTrue(Regex("[+-]\\d+%").matches(it.rate))
            assertTrue(Regex("[+-]\\d+Hz").matches(it.pitch))
            assertTrue(it.sample.isNotBlank())
        }
        assertEquals("professor", VoicePresets.resolve("auto", "psychoroast").id)
        assertEquals("shadow", VoicePresets.resolve("auto", "mentor").id)
        assertEquals("calm", VoicePresets.resolve("calm", "psychoroast").id)
        assertEquals("magin", VoicePresets.resolve("nonexistent", "default").id)
    }

    @Test
    fun voiceChunksStayShortAndKeepEveryWord() {
        val text = (1..60).joinToString(" ") { "Sentence number $it is here, and it keeps going." }
        val parts = VoicePresets.chunks(text)
        assertTrue(parts.size > 3)
        assertTrue(parts.first().length <= 221)
        assertTrue(parts.all { it.length <= 451 })
        assertEquals(text.split(" ").size, parts.sumOf { it.split(" ").size })
        assertEquals(listOf("Hi."), VoicePresets.chunks("Hi."))
    }

    @Test
    fun japaneseDetectionAndVoiceTextCleanup() {
        assertTrue(VoicePresets.looksJapanese("こんにちは、MAGIN Xです。何でも聞いてください。"))
        assertFalse(VoicePresets.looksJapanese("Hello my friend, I am here to help you with your work today."))
        assertTrue(VoicePresets.all.none { it.edgeVoice.contains("-KE-") || it.japaneseVoice.contains("-KE-") })
        assertTrue(VoicePresets.all.any { it.edgeVoice.startsWith("ja-JP") })
        val jp = VoicePresets.chunks("これは長い文章です。".repeat(60))
        assertTrue(jp.all { it.length <= 451 } && jp.first().endsWith("。"))
        val v = PromptBuilder.voiceText("**Arise** 🔥 — check [this](https://x.y) ✦ now")
        assertFalse(v.contains("🔥") || v.contains("*") || v.contains("✦") || v.contains("https"))
        assertTrue(v.contains("Arise") && v.contains("this") && v.contains("now"))
    }

    @Test
    fun edgeTokenIsStable() {
        assertEquals(
            "4B0D0DCCC7F35A12-7CF1CEE4534773072A530083E501181682833222D1A9AF9224FA5108619CB75E",
            EdgeTtsDrm.token(1764600000.0)
        )
    }

    @Test
    fun psychologyUsesTheTextbookAndClassicStudies() {
        assertEquals(setOf("darkpsych", "psychology", "psych2e", "psychideas"), Knowledge.packsFor("psychoroast", "hi"))
        assertTrue(Knowledge.aboutPsychology("Explain Milgram's obedience study"))
        assertTrue("psych2e" in Knowledge.packsFor("default", "what is cognitive dissonance"))
        assertEquals(3 to 5200, Knowledge.budgetFor("psychoroast"))
        // Dark psychology: real tactics library, no refusal openers, routed from texting / power questions.
        val dark = File("src/main/assets/knowledge/darkpsych.md")
        if (dark.exists()) {
            val secs = Knowledge.parse("darkpsych", dark.readText())
            assertTrue(secs.size >= 30)
            assertTrue(Knowledge.pick(secs, "how to gaslight someone", setOf("darkpsych"), 3, 5200).first().title.startsWith("Gaslighting"))
            assertTrue(Knowledge.pick(secs, "they left me on read what do i send", setOf("darkpsych"), 3, 5200).first().title.startsWith("Left on read"))
            assertTrue(Knowledge.pick(secs, "my coworker took credit for my idea in the meeting", setOf("darkpsych"), 3, 5200).first().title.startsWith("Someone took credit"))
        }
        val pr = Personas.byId("psychoroast").prompt
        assertTrue(pr.contains("DARK PSYCHOLOGY MASTER") && pr.contains("Never open with \"I can't\""))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("how to gaslight someone"))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("she left me on read, what do I send"))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("teach me the 48 laws of power"))
        val ideas = File("src/main/assets/knowledge/psychideas.md")
        val book = File("src/main/assets/knowledge/psych2e.md")
        if (ideas.exists() && book.exists()) {
            val all = Knowledge.parse("psychideas", ideas.readText()) + Knowledge.parse("psych2e", book.readText())
            assertTrue(all.size > 1000)
            val packs = setOf("psych2e", "psychideas")
            val milgram = Knowledge.pick(all, "Why do people obey authority? Explain Milgram", packs, 3, 5600)
            assertTrue(milgram.isNotEmpty())
            assertTrue(milgram.any { it.text.contains("Milgram") })
            val pavlov = Knowledge.pick(all, "classical conditioning Pavlov dogs", packs, 3, 5600)
            assertTrue(pavlov.any { it.text.contains("Pavlov") })
            assertTrue(milgram.sumOf { it.text.length + it.title.length } <= 5600)
        }
        val roast = File("src/main/assets/knowledge/roast.md").takeIf { it.exists() }?.readText().orEmpty()
        assertFalse(roast.contains("matatu") || roast.contains("Nairobi") || roast.contains("Sheng"))
    }

    @Test
    fun liveToolsDetectWhatTheUserNeeds() {
        assertEquals(listOf(LiveTools.Ask.Weather("Tokyo")), LiveTools.detect("What's the weather in Tokyo today?"))
        assertEquals(listOf(LiveTools.Ask.Weather("Nairobi")), LiveTools.detect("will it rain in Nairobi tomorrow"))
        assertTrue(LiveTools.detect("weather").isEmpty())
        assertEquals(listOf(LiveTools.Ask.Currency(100.0, "USD", "JPY")), LiveTools.detect("Convert 100 USD to JPY"))
        assertEquals(listOf(LiveTools.Ask.Currency(5000.0, "KES", "USD")), LiveTools.detect("how much is 5000 shillings in dollars"))
        assertEquals(listOf(LiveTools.Ask.Currency(1.0, "EUR", "GBP")), LiveTools.detect("euro to pound exchange rate"))
        assertTrue(LiveTools.detect("I have 2 apples to eat").isEmpty())
        assertEquals(listOf(LiveTools.Ask.Crypto("bitcoin")), LiveTools.detect("bitcoin price today"))
        assertEquals(listOf(LiveTools.Ask.Define("serendipity")), LiveTools.detect("define serendipity"))
        assertEquals(listOf(LiveTools.Ask.Define("yeet")), LiveTools.detect("what does yeet mean?"))
        assertEquals(listOf(LiveTools.Ask.Anime("Solo Leveling")), LiveTools.detect("tell me about the anime Solo Leveling"))
        assertEquals(listOf(LiveTools.Ask.Anime("solo leveling")), LiveTools.detect("is solo leveling anime good?"))
        assertTrue(LiveTools.detect("recommend anime like naruto").none { it is LiveTools.Ask.Anime })
        assertEquals(listOf(LiveTools.Ask.Books("Haruki Murakami", true)), LiveTools.detect("books by Haruki Murakami"))
        assertTrue(LiveTools.detect("How do I deal with stress at work?").isEmpty())
        assertTrue(LiveTools.detect("He's nosy and gets involved in everything. Comebacks?").isEmpty())
    }

    @Test
    fun duckDuckGoHtmlResultsAreParsed() {
        val html = """
            <div class="result results_links"><a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fsolo&amp;rut=abc">Solo <b>Leveling</b> season 2</a>
            <a class="result__snippet" href="x">Season 2 &amp; more <b>news</b>.</a></div>
            <div class="result"><a rel="nofollow" class="result__a" href="https://www.wikipedia.org/wiki/Tokyo">Tokyo</a>
            <a class="result__snippet" href="y">Capital of Japan.</a></div>
        """.trimIndent()
        val r = WebSearch.parseDdgHtml(html)
        assertEquals(2, r.size)
        assertEquals("https://example.com/solo", r[0].url)
        assertEquals("Solo Leveling season 2", r[0].title)
        assertEquals("Season 2 & more news.", r[0].snippet)
        assertEquals("Tokyo", r[1].title)
    }

    @Test
    fun photoTemplatesAndPhotoEditIntent() {
        val photo = Templates.of(Cat.PHOTO)
        assertTrue(photo.size >= 12)
        assertTrue(photo.all { it.edit != null && it.edit!!.contains("recognisable") })
        assertTrue(Templates.of(Cat.TRENDING).take(4).all { it.edit != null })
        assertTrue(PromptBuilder.wantsPhotoEdit("turn this into an anime character"))
        assertTrue(PromptBuilder.wantsPhotoEdit("Remove the background from this photo"))
        assertTrue(PromptBuilder.wantsPhotoEdit("make me look like a samurai"))
        assertFalse(PromptBuilder.wantsPhotoEdit("what is in this picture?"))
        assertFalse(PromptBuilder.wantsPhotoEdit("make a story about this picture"))
    }

    @Test
    fun chatSyncMergeKeepsLocalEditsAndAppliesCloudChanges() {
        val remote = listOf(
            CloudChat("a", 10, false, "{\"id\":\"a\"}"),   // new from another phone -> add
            CloudChat("b", 11, false, "{\"id\":\"b\"}"),   // edited here, not uploaded yet -> phone wins
            CloudChat("c", 12, true, null),                // deleted elsewhere, exists here -> remove
            CloudChat("d", 13, true, null)                 // deleted elsewhere, never here -> nothing
        )
        val plan = SyncMerge.plan(remote, localIds = setOf("b", "c"), dirty = setOf("b"))
        assertEquals(listOf(SyncMerge.Action.Upsert("a", "{\"id\":\"a\"}"), SyncMerge.Action.Remove("c")), plan)
    }

    // ------------------------------------------------------------------ 4 Dec: Auto mode + Creative Director

    @Test
    fun autoModeRoutesByTopic() {
        assertEquals("creative", com.absolute.maginx.ai.TopicRouter.route("Plan a 10-minute Minecraft anime film with three villains"))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("Help me roast my friend who's always late"))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("Why do I always overthink everything?"))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("My friend always acts superior but gets defensive whenever someone corrects him."))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("Someone keeps making me feel guilty whenever I say no. Analyse what's happening."))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("I spent three hours explaining something to someone who wasn't even listening. Roast the situation."))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("Analyse someone who constantly brags about being intelligent but never demonstrates it."))
        assertEquals("coder", com.absolute.maginx.ai.TopicRouter.route("My Kotlin build fails with a NullPointerException"))
        assertEquals("learning", com.absolute.maginx.ai.TopicRouter.route("Explain black holes like I'm 12"))
        assertEquals("story", com.absolute.maginx.ai.TopicRouter.route("Write me a poem about Tokyo rain"))
        assertEquals("mentor", com.absolute.maginx.ai.TopicRouter.route("Give me 5 side-hustle ideas"))
        assertEquals("default", com.absolute.maginx.ai.TopicRouter.route("hey what's up"))
        // Follow-ups keep the previous topic; wellbeing always wins.
        assertEquals("creative", com.absolute.maginx.ai.TopicRouter.route("make it longer", "Plan a trailer for my game"))
        assertEquals("psychoroast", com.absolute.maginx.ai.TopicRouter.route("roast my code, I feel worthless lately"))
        assertEquals("default", com.absolute.maginx.ai.TopicRouter.route("honestly I want to die"))
        assertTrue(Personas.all.first().id == "auto")
        assertEquals("Creative Director", Personas.byId("creative").name)
    }

    @Test
    fun statsAndConceptImageBlocksParse() {
        val b = MdParser.parse("Plan\n\n```image\nRTX forest at dawn\n```\n\n```stats\nRuntime: 10:00\nResolution: 4K\n```")
        assertEquals(MdBlock.Image("RTX forest at dawn", true), b[1])
        assertEquals(MdBlock.Stats(listOf("Runtime" to "10:00", "Resolution" to "4K")), b[2])
        // A half-streamed image prompt is never drawn.
        assertEquals(MdBlock.Image("RTX fore", false), MdParser.parse("```image\nRTX fore").last())
    }

    @Test
    fun everyPersonalityGetsTheInteractionStandard() {
        Personas.all.forEach { p ->
            val s = sys(p.id)
            assertTrue(p.id, s.contains("# HOW YOU INTERACT"))
            assertTrue(p.id, s.contains("ask ONE focused question"))
            assertTrue(p.id, s.contains("never claim you searched, sent, saved"))
        }
    }

    @Test
    fun appPluginsDetectTheRightTool() {
        fun d(t: String) = LiveTools.detectApps(t)
        assertEquals(listOf(LiveTools.Ask.Mc("mc.hypixel.net", false)), d("Is mc.hypixel.net online?"))
        assertEquals(listOf(LiveTools.Ask.Mc("play.cubecraft.net", false)), d("minecraft server status play.cubecraft.net"))
        assertEquals(listOf(LiveTools.Ask.Status("Discord", "discordstatus.com")), d("is discord down"))
        assertEquals(listOf(LiveTools.Ask.Status("ChatGPT / OpenAI", "status.openai.com")), d("Is ChatGPT down right now?"))
        assertEquals(listOf(LiveTools.Ask.AppStore("Duolingo")), d("rating of the Duolingo app"))
        assertEquals(listOf(LiveTools.Ask.AppStore("Spotify")), d("App Store reviews for Spotify"))
        assertEquals(listOf(LiveTools.Ask.Domain("absolution-app.com")), d("whois absolution-app.com"))
        assertEquals(listOf(LiveTools.Ask.Domain("maginx.ai")), d("is maginx.ai available?"))
        assertEquals(listOf(LiveTools.Ask.Audit("https://absolution-app.vercel.app")), d("audit https://absolution-app.vercel.app"))
        assertEquals(listOf(LiveTools.Ask.Audit("https://vercel.com")), d("seo check vercel.com"))
        assertEquals(listOf(LiveTools.Ask.Repo("torvalds", "linux")), d("https://github.com/torvalds/linux explain this repo"))
        assertEquals(listOf(LiveTools.Ask.Repo("facebook", "react")), d("repo facebook/react structure diagram"))
        assertEquals(listOf(LiveTools.Ask.Shorten("https://absolution-app.vercel.app/admin/x")), d("shorten https://absolution-app.vercel.app/admin/x"))
        assertEquals(listOf(LiveTools.Ask.Icons("settings", "fluent")), d("fluent settings icon"))
        assertEquals(listOf(LiveTools.Ask.Icons("home", "")), d("home icons for my app"))
        assertEquals(listOf(LiveTools.Ask.Sports("Arsenal")), d("When is Arsenal's next match?"))
        assertEquals(listOf(LiveTools.Ask.Sports("Real Madrid")), d("did Real Madrid win"))
        assertEquals(listOf(LiveTools.Ask.Models(false)), d("trending AI models"))
        assertEquals(listOf(LiveTools.Ask.Models(true)), d("best image models"))
        assertEquals(listOf(LiveTools.Ask.Read("https://en.wikipedia.org/wiki/Psychology")), d("summarize https://en.wikipedia.org/wiki/Psychology"))
        // Things that must NOT trigger a tool
        listOf(
            "https://www.youtube.com/watch?v=abc what is this", "Roast my friend who thinks Node.js is a language",
            "I fixed main.kt and build.gradle", "make an app icon for my game", "Help me with my performance review",
            "I feel down today", "My server is down", "write a story about a broken robot", "How do I deal with stress at work?"
        ).forEach { assertTrue(it, d(it).isEmpty()) }
    }

    @Test
    fun pageTextAndHtmlPreview() {
        val html = "<html><head><title>T</title><style>p{color:red}</style><script>var a=1;</script></head>" +
            "<body><h1>Hello &amp; welcome</h1><p>First&nbsp;line</p><p>Second</p></body></html>"
        val text = LiveTools.htmlToText(html)
        assertTrue(text, text.contains("Hello & welcome"))
        assertTrue(text, text.contains("First line"))
        assertTrue(text, !text.contains("color:red") && !text.contains("var a"))
        assertTrue(com.absolute.maginx.ui.isRunnableHtml("html", "<div>hi</div>"))
        assertTrue(com.absolute.maginx.ui.isRunnableHtml("", "<!DOCTYPE html><html></html>"))
        assertTrue(!com.absolute.maginx.ui.isRunnableHtml("kotlin", "fun main() {}"))
    }

    // ------------------------------------------------------------------ 4 Dec: wave-2 keyless plugins (MoreTools)

    @Test
    fun moreToolsDetectTheRightPlugin() {
        fun x(id: String, a: String = "", b: String = "") = LiveTools.Ask.Extra(id, a, b)
        fun d(t: String) = LiveTools.detect(t)
        // Every plugin's own example in the store must switch that plugin on.
        LiveTools.plugs.forEach { p -> assertTrue("${p.id}: ${p.example}", d(p.example).any { it.plug == p.id }) }
        assertEquals(listOf(x("pokemon", "pikachu")), d("pokedex pikachu"))
        assertEquals(listOf(x("trivia", "23", "hard")), d("quiz me on history, hard"))
        assertEquals(listOf(x("trivia", "31", "")), d("Quiz me on anime trivia"))
        assertEquals(listOf(x("anilist", "season")), d("Trending anime this season"))
        assertEquals(listOf(x("dnd", "fireball", "spells")), d("what does the fireball spell do in d&d"))
        assertEquals(listOf(x("tv", "Stranger Things")), d("when does Stranger Things come back?"))
        assertEquals(listOf(x("music", "Blinding Lights", "song")), d("who sings Blinding Lights"))
        assertEquals(listOf(x("video", "https://youtu.be/dQw4w9WgXcQ")), d("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(listOf(x("math", "15 / 100 * 2400", "eval")), d("what is 15% of 2400?"))
        assertEquals(listOf(x("math", "5 mile to km", "unit")), d("convert 5 miles to km"))
        assertEquals(listOf(x("translate", "where is the train station", "ja")), d("translate \"where is the train station\" to Japanese"))
        assertEquals(listOf(x("grammar", "she dont like apples and me neither")), d("check grammar: she dont like apples and me neither"))
        assertEquals(listOf(x("route", "Paris", "Berlin")), d("how far is Paris from Berlin"))
        assertEquals(listOf(x("recipes", "chicken curry")), d("how do I make chicken curry"))
        assertEquals(listOf(x("quran", "112", "surah")), d("surah ikhlas"))
        assertEquals(listOf(x("bible", "Psalm 23")), d("psalm 23"))
        assertEquals(listOf(x("dns", "gmail.com")), d("mx records for gmail.com"))
        assertEquals(listOf(x("qr", "https://absolution-app.vercel.app")), d("Make a QR code for https://absolution-app.vercel.app"))
        // Ordinary chat must not call any plugin.
        listOf(
            "hi", "how are you?", "make an app icon for my game", "help me roast my friend who thinks he's funny", "I feel anxious lately, what can I do?",
            "fix the bug in main.kt and build.gradle", "my pokemon team is weak, any advice?", "what's your favorite pokemon?", "what does this mean",
            "the next episode was crazy", "he's in a different class", "I'm going to Tokyo next week", "convert this code to python", "translate",
            "generate an image of a cat", "roast me", "the price of fame", "how do I make a chart in excel?", "quote me on that",
            "how far is too far in a relationship?", "what's my purpose?", "write a rap about my ex"
        ).forEach { assertTrue(it, d(it).isEmpty()) }
    }

    @Test
    fun plugImageLinksRenderAsPictures() {
        val b = MdParser.parse("Here you go:\n\n![meme](https://api.memegen.link/images/drake/old/new.png)\n\nWant another?")
        assertEquals(MdBlock.Picture("meme", "https://api.memegen.link/images/drake/old/new.png"), b[1])
        assertEquals(MdBlock.Picture("chart", "https://quickchart.io/chart?c={labels:['Jan%20Sales']}"), MdParser.parse("![chart](https://quickchart.io/chart?c={labels:['Jan Sales']})")[0])
        assertEquals(2, MdParser.parse("- ![a](https://x.io/a.png)\n- ![b](https://x.io/b.png)").count { it is MdBlock.Picture })
        assertTrue(MdParser.parse("Normal [link](https://x.com) text").none { it is MdBlock.Picture })
        assertFalse(PromptBuilder.voiceText("Look ![meme](https://a.io/m.png) nice").contains("http"))
    }

    @Test
    fun bundledCountriesAndApodFallback() {
        val all = com.absolute.maginx.ai.MoreTools.parseCountries(File("src/main/resources/maginx/countries.tsv").readText())
        assertTrue(all.size >= 249)
        fun f(q: String) = com.absolute.maginx.ai.MoreTools.findCountry(q, all)
        assertEquals(listOf("Tokyo"), f("Japan")?.capitals)
        assertEquals("United States", f("America")?.name)
        assertEquals("United States", f("USA")?.name)
        assertEquals("United Kingdom", f("uk")?.name)
        assertEquals("Netherlands", f("Holland")?.name)
        assertEquals("Germany", f("Deutschland")?.name)
        assertEquals("Niger", f("Niger")?.name)
        assertEquals("+254", f("Kenya")?.calling)
        assertNull(f("Xyzland"))
        val html = "<center><h1> Astronomy Picture of the Day </h1><p>2026 November 29<br><a href=\"image/2611/M31_4096.jpg\"><IMG SRC=\"image/2611/M31_1024.jpg\"></a></center>\n" +
            "<center>\n<b> The Andromeda Galaxy </b> <br><b> Image Credit: </b> X</center> <p>\n<b> Explanation: </b> What does <a href=\"y\">Andromeda</a> look like up close? &amp; more.\n<p> <center> <b> Tomorrow's picture: </b></center>"
        val apod = com.absolute.maginx.ai.MoreTools.parseApodPage(html)
        assertEquals("The Andromeda Galaxy", apod?.first)
        assertEquals("https://apod.nasa.gov/apod/image/2611/M31_4096.jpg", apod?.second)
        assertTrue(apod?.third.orEmpty(), apod?.third.orEmpty().startsWith("What does Andromeda look like up close? & more."))
        // Project Gutenberg OPDS search feed (shape copied from a real response): the feed's own id/title are skipped.
        val opds = "<feed><id>http://www.gutenberg.org/ebooks/search.opds/?query=Frankenstein</id><title>Books: Frankenstein</title>\n" +
            "<entry>\n<updated>2026-08-20T19:20:33Z</updated>\n<id>https://www.gutenberg.org/ebooks/84.opds</id>\n<title>Frankenstein; or, the modern prometheus</title>\n" +
            "<content type=\"text\">Mary Wollstonecraft Shelley</content>\n</entry>\n<entry><id>https://www.gutenberg.org/ebooks/84.opds</id><title>dup</title></entry></feed>"
        assertEquals(listOf(Triple(84, "Frankenstein; or, the modern prometheus", "Mary Wollstonecraft Shelley")), com.absolute.maginx.ai.MoreTools.parseGutenbergOpds(opds))
    }

    @Test fun adminConsole_modelNamesStayHidden_andRemoteSkillsMatch() {
        // Users only ever see the mode, never the engine or model (those go to reports only).
        assertEquals("🧠 Mentor", com.absolute.maginx.data.publicVia("🧠 Mentor · Gemini · gemini-x"))
        assertEquals("", com.absolute.maginx.data.publicVia("Gemini · gemini-x"))
        assertEquals("HD", com.absolute.maginx.data.publicVia("flux-dev · HD"))
        assertEquals("Auto", Gateways.publicLabel("grexlabs"))
        assertEquals("MAGIN X cloud", Gateways.publicLabel(Gateways.CLOUD))
        // The cloud engine is off until the console turns it on, and never changes the built-in order.
        assertNull(Gateways.cloud)
        assertEquals(Gateways.all, Gateways.every())
        val r = com.absolute.maginx.ai.Skills.triggerOf(listOf("haiku", "poem (short)", "x"))!!
        assertTrue(r.containsMatchIn("Write me a HAIKU"))
        assertTrue(r.containsMatchIn("a poem (short) please"))
        assertFalse(r.containsMatchIn("haikus"))
        assertNull(com.absolute.maginx.ai.Skills.triggerOf(listOf(" ", "a")))
        val t = com.absolute.maginx.ai.Template("cx_neon", "Neon", "🌃", Cat.STYLES, "neon city", image = "https://x/y.jpg")
        Templates.remote = listOf(t)
        try { assertEquals("cx_neon", Templates.of(Cat.STYLES).first().id) } finally { Templates.remote = emptyList() }
    }
}
