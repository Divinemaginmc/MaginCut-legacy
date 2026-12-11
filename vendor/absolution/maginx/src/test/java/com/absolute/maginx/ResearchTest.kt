package com.absolute.maginx

import com.absolute.maginx.ai.Reddit
import com.absolute.maginx.ai.Research
import com.absolute.maginx.ai.YouTube
import com.absolute.maginx.ui.Links
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Research mode: when it triggers, the plan, YouTube / Reddit parsing, citations, the deck and short links. */
class ResearchTest {

    // ------------------------------------------------------------------ when to research

    @Test
    fun triggersOnAdviceAndProblemsNotOnChat() {
        val c = Research.Config()
        assertTrue(Research.wants("In my group chat it's only me talking, others aren't interested.", "psychoroast", c))
        assertTrue(Research.wants("What are the best techniques to make someone miss you after a breakup?", "psychoroast", c))
        assertTrue(Research.wants("find me some shorts about body language", "default", c))
        assertTrue(Research.wants("how do I stop overthinking every message I send to people?", "mentor", c))
        assertTrue(Research.wants("my friends never reply to my texts in the group anymore", "auto", c))
        assertFalse(Research.wants("hi", "psychoroast", c))
        assertFalse(Research.wants("thanks", "psychoroast", c))
        assertFalse(Research.wants("what is the capital of france", "default", c))
        assertFalse(Research.wants("Draw a cat wearing a hat in space", "default", c))
        assertFalse(Research.wants("Write a poem about the sea for my girlfriend tonight please", "default", c))
        assertFalse(Research.wants("explain photosynthesis in simple words for a 10 year old", "learning", c))
    }

    @Test
    fun ownerSwitchesDecide() {
        val q = "What are the best techniques to make someone miss you after a breakup?"
        assertFalse("coder is off by default", Research.wants(q, "coder", Research.Config()))
        assertFalse("master switch", Research.wants(q, "psychoroast", Research.Config(on = false)))
        assertFalse("not automatic", Research.wants(q, "psychoroast", Research.Config(auto = false)))
        assertTrue("+ menu forces it", Research.wants("hi there", "coder", Research.Config(auto = false), forced = true))
        assertFalse("forced but switched off", Research.wants("hi there", "coder", Research.Config(on = false), forced = true))
        val off = Research.configFrom(JSONObject().put("personas", JSONObject().put("psychoroast", false)))
        assertFalse(Research.wants(q, "psychoroast", off))
        assertTrue(Research.wants(q, "mentor", off))
    }

    @Test
    fun configIsClamped() {
        val c = Research.configFrom(JSONObject().put("shorts", 99).put("pages", -3).put("seconds", 5).put("reddit", false)
            .put("personas", JSONObject().put("BAD KEY!", true).put("coder", true)))
        assertEquals(8, c.shorts)
        assertEquals(0, c.pages)
        assertEquals(15, c.seconds)
        assertFalse(c.reddit)
        assertTrue(c.allows("coder"))
        assertFalse(c.personas.containsKey("BAD KEY!"))
        assertEquals(Research.Config(), Research.configFrom(null))
    }

    // ------------------------------------------------------------------ the plan

    @Test
    fun heuristicPlanAndPlannerJson() {
        val q = "Hey, can you tell me how do I get people in my group chat to reply more?"
        val h = Research.heuristicPlan(q, Research.Config())
        assertFalse(h.yt.first().lowercase().startsWith("hey"))
        assertTrue(h.yt.first().length <= 70)
        assertEquals("deck", h.layout)
        assertEquals(Research.defaultSections("deck"), h.sections)

        val raw = "Sure! {\"title\":\"Revive a dead group chat\",\"depth\":\"deep\",\"youtube\":[\"dead group chat\",\"make friends reply\",\"x\",\"group chat tips\",\"more\"]," +
            "\"web\":[\"how to revive a dead group chat\"],\"reddit\":[\"group chat nobody replies\"],\"layout\":\"briefing\"," +
            "\"sections\":[\"Verdict\",\"What works\",\"Messages to send\",\"Avoid\"],\"angle\":\"concrete openers\"}"
        val p = Research.parsePlan(raw, q, Research.Config(shorts = 5, pages = 2, seconds = 60))
        assertEquals("Revive a dead group chat", p.title)
        assertEquals("deep", p.depth)
        assertEquals(listOf("dead group chat", "make friends reply", "group chat tips"), p.yt) // "x" too short, max 3 for deep
        assertEquals("briefing", p.layout)
        assertEquals(4, p.sections.size)
        assertEquals(5, p.shorts)
        assertEquals(2, p.pages)
        assertEquals(60, p.seconds)
        // Garbage from the planner → the instant plan.
        val g = Research.parsePlan("sorry, I can't", q, Research.Config())
        assertEquals(h.yt, g.yt)
        // Round trip through the stored JSON.
        assertEquals(p, Research.Plan.fromJson(p.toJson()))
    }

    @Test
    fun stateRoundTrip() {
        val plan = Research.heuristicPlan("best ways to make friends reply in a group chat", Research.Config())
        val st = Research.State(
            "done", plan, Research.initialSteps(plan),
            listOf(Research.VideoCard("abcdefghijk", "Revive any group chat", "Coach", 42, "1.2M", true, true, 12, "ask open questions", "ok")),
            listOf(Research.PostCard("socialskills", "How I fixed our dead chat", "https://www.reddit.com/r/socialskills/comments/abc123/x/", 900, 120, "Memes first", 300)),
            listOf(Research.PageCard("Guide", "https://example.com/guide", "example.com")),
            31_000L
        )
        val back = Research.parseState(st.toJson())
        assertEquals(st, back)
        assertNull(Research.parseState(""))
        assertNull(Research.parseState("not json"))
        assertEquals("https://m.youtube.com/watch?v=abcdefghijk&t=30s", st.link("V1", 30))
        assertEquals("https://m.youtube.com/shorts/abcdefghijk", st.link("V1"))
        assertEquals("https://example.com/guide", st.link("W1"))
        assertNull(st.link("V9"))
    }

    // ------------------------------------------------------------------ citations and the deck

    private val state = Research.State(
        "done", Research.heuristicPlan("best ways to make friends reply", Research.Config()), emptyList(),
        listOf(Research.VideoCard("abcdefghijk", "T", "C", 300, "", false, true, 0, "", "ok")),
        listOf(Research.PostCard("socialskills", "t", "https://www.reddit.com/r/socialskills/comments/abc/x/", 1, 1, "", 0)),
        listOf(Research.PageCard("p", "https://www.psychologytoday.com/a", "psychologytoday.com"))
    )

    @Test
    fun citationsBecomeChips() {
        val out = Research.linkRefs("Ask open questions [V1 0:41]. Memes work [R1]. Science agrees [W1]. Unknown [V7].", state)
        assertTrue(out, out.contains("[▶ 0:41](https://m.youtube.com/watch?v=abcdefghijk&t=41s)"))
        assertTrue(out, out.contains("[👥 r/socialskills](https://www.reddit.com/r/socialskills/comments/abc/x/)"))
        assertTrue(out, out.contains("[🌐 psychologytoday.com](https://www.psychologytoday.com/a)"))
        assertTrue(out, out.contains("[V7]"))
        val grouped = Research.linkRefs("Both agree [V1, R1] and [V1 at 1:05].", state)
        assertTrue(grouped, grouped.contains("[▶ V1](") && grouped.contains("[👥 r/socialskills]("))
        assertTrue(grouped, grouped.contains("[▶ 1:05](https://m.youtube.com/watch?v=abcdefghijk&t=65s)"))
        assertEquals("Ask open questions. Memes work.", Research.stripRefs("Ask open questions [V1 0:41]. Memes work [R1, W1]."))
        assertEquals("same", Research.linkRefs("same", null))
    }

    @Test
    fun deckSlides() {
        val text = "**Verdict: stop carrying the chat.**\n\n## 🎯 Ask, don't tell\nOpen questions get replies [V1].\n\n## 🤐 Go quiet\nSilence makes them notice.\n\n## ✍️ Send this\n> Who's free Friday?"
        val (intro, slides) = Research.slides(text)
        assertEquals("**Verdict: stop carrying the chat.**", intro)
        assertEquals(3, slides.size)
        assertTrue(slides[0].startsWith("## 🎯 Ask"))
        assertTrue(slides[2].contains("Who's free Friday?"))
        assertEquals(0, Research.slides("Just a normal answer.").second.size)
    }

    @Test
    fun verifyParsing() {
        val raw = "{\"items\":[{\"name\":\"Ask open questions\",\"verdict\":\"proven\",\"why\":\"3 threads confirm\",\"refs\":[\"R1\",\"V2\",\"bad\"]}," +
            "{\"name\":\"Spam memes\",\"verdict\":\"BACKFIRES\",\"why\":\"people mute\",\"refs\":[]},{\"name\":\"\",\"verdict\":\"proven\"}," +
            "{\"name\":\"Polls\",\"verdict\":\"great\",\"why\":\"\"}],\"best\":\"Ask one easy question\",\"caution\":\"don't double text\"}"
        val (items, best, caution) = Research.parseVerify(raw)!!
        assertEquals(3, items.size)
        assertEquals(listOf("R1", "V2"), items[0].refs)
        assertEquals("backfires", items[1].verdict)
        assertEquals("unverified", items[2].verdict)
        assertEquals("Ask one easy question", best)
        assertEquals("don't double text", caution)
        assertNull(Research.parseVerify("no json here"))
        val block = Research.verifyBlock(Research.parseVerify(raw))
        assertTrue(block.contains("✅ Ask open questions") && block.contains("❌ Spam memes") && block.contains("[R1] [V2]"))
    }

    @Test
    fun writerRulesFollowTheLayout() {
        val plan = Research.heuristicPlan("best ways to make friends reply", Research.Config())
        val deck = Research.writerRules(plan.copy(layout = "deck"))
        assertTrue(deck.contains("SWIPE DECK") && deck.contains("## <emoji>"))
        val brief = Research.writerRules(plan.copy(layout = "briefing", angle = "openers"))
        assertTrue(brief.contains("BRIEFING") && brief.contains("**Verdict:**") && brief.contains("openers"))
        assertTrue(brief.contains("Never invent"))
    }

    @Test
    fun contextBlockNumbersEverythingAndRespectsBudget() {
        val g = Research.Gathered()
        val lines = (0 until 400).map { YouTube.Line(it * 3_000L, "line $it about group chats and replies and friendship energy") }
        g.clips += Research.Clip(YouTube.Video("abcdefghijk", "Long talk", "Prof", 1200, "50K views"), lines, "ok")
        g.clips += Research.Clip(YouTube.Video("bbbbbbbbbbb", "Silent short", short = true), emptyList(), "no captions (no speech or turned off)")
        g.posts += Reddit.Post("socialskills", "Dead chat", "https://www.reddit.com/r/socialskills/comments/a/b/", 10, 5, "help", listOf(Reddit.Comment(50, "Ask questions")))
        g.pages += Research.Page("Guide", "https://example.com/g", "Some page text")
        val ctx = Research.contextBlock("how to get replies in a group chat", g, 6_000)
        assertTrue(ctx.contains("[V1] \"Long talk\""))
        assertTrue(ctx.contains("[V2] \"Silent short\"") && ctx.contains("NO TRANSCRIPT"))
        assertTrue(ctx.contains("[R1] r/socialskills") && ctx.contains("▲50: Ask questions"))
        assertTrue(ctx.contains("[W1] Guide (example.com)"))
        assertTrue(ctx.length <= 6_600)
        val (videos, posts, pages) = Research.cards(g, "group chat replies")
        assertEquals(2, videos.size)
        assertTrue(videos[0].heard && videos[0].keySec >= 0)
        assertFalse(videos[1].heard)
        assertEquals("Ask questions", posts[0].quote)
        assertEquals("example.com", pages[0].host)
        assertTrue(Research.contextBlock("x", Research.Gathered()).contains("Nothing could be fetched"))
    }

    // ------------------------------------------------------------------ YouTube

    @Test
    fun youtubeBasics() {
        assertEquals("LLDp5zcphWg", YouTube.videoId("https://m.youtube.com/watch?v=LLDp5zcphWg&t=10s"))
        assertEquals("abcdefghijk", YouTube.videoId("https://youtube.com/shorts/abcdefghijk?feature=share"))
        assertEquals("abcdefghijk", YouTube.videoId("https://youtu.be/abcdefghijk"))
        assertNull(YouTube.videoId("https://example.com/watch?v=abcdefghijk"))
        assertEquals(3723, YouTube.parseDuration("1:02:03"))
        assertEquals(45, YouTube.parseDuration("0:45"))
        assertEquals(0, YouTube.parseDuration("SHORTS"))
        assertEquals("1:05", YouTube.clock(65))
        assertEquals("1:00:05", YouTube.clock(3605))
    }

    @Test
    fun youtubeSearchParsing() {
        val video = JSONObject().put(
            "videoRenderer", JSONObject().put("videoId", "aaaaaaaaaaa")
                .put("title", JSONObject().put("runs", JSONArray().put(JSONObject().put("text", "Dark Psychology "))
                    .put(JSONObject().put("text", "Explained"))))
                .put("ownerText", JSONObject().put("runs", JSONArray().put(JSONObject().put("text", "20MinProfessor"))))
                .put("lengthText", JSONObject().put("simpleText", "19:20"))
                .put("viewCountText", JSONObject().put("simpleText", "51K views"))
        )
        val reel = JSONObject().put("reelItemRenderer", JSONObject().put("videoId", "bbbbbbbbbbb")
            .put("headline", JSONObject().put("simpleText", "One trick")).put("viewCountText", JSONObject().put("simpleText", "2M views")))
        val lockup = JSONObject().put(
            "shortsLockupViewModel", JSONObject()
                .put("onTap", JSONObject().put("innertubeCommand", JSONObject().put("reelWatchEndpoint", JSONObject().put("videoId", "ccccccccccc"))))
                .put("overlayMetadata", JSONObject().put("primaryText", JSONObject().put("content", "Mirror them")).put("secondaryText", JSONObject().put("content", "800K views")))
        )
        val root = JSONObject().put("contents", JSONArray().put(video).put(JSONObject().put("items", JSONArray().put(reel).put(lockup).put(reel))))
        val v = YouTube.parseSearch(root)
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb", "ccccccccccc"), v.map { it.id })
        assertEquals("Dark Psychology Explained", v[0].title)
        assertEquals("20MinProfessor", v[0].channel)
        assertEquals(1160, v[0].seconds)
        assertFalse(v[0].short)
        assertTrue(v[1].short && v[2].short)
        assertEquals("Mirror them", v[2].title)
        assertEquals("800K views", v[2].views)

        val html = "<script>var ytInitialData = " + root.toString().replace("Mirror them", "Mirror {them} \\\"now\\\"") + ";</script>"
        val parsed = YouTube.initialData(html)
        assertNotNull(parsed)
        assertEquals(3, YouTube.parseSearch(parsed!!).size)
    }

    @Test
    fun youtubeTranscriptFormats() {
        val xml = "<?xml version=\"1.0\"?><transcript><text start=\"0.5\" dur=\"2\">Hello &amp;amp; welcome</text>" +
            "<text start=\"3.2\" dur=\"1\">[Music]</text><text start=\"4\" dur=\"2\">it&#39;s &lt;b&gt;time&lt;/b&gt;</text></transcript>"
        val a = YouTube.parseTimedText(xml)
        assertEquals(2, a.size)
        assertEquals(500L, a[0].ms)
        assertEquals("Hello & welcome", a[0].text)
        assertEquals("it's time", a[1].text)
        val srv3 = "<timedtext format=\"3\"><body><p t=\"1200\" d=\"900\">first <s>part</s></p><p t=\"2500\" d=\"800\">second</p></body></timedtext>"
        val b = YouTube.parseTimedText(srv3)
        assertEquals(listOf(1200L, 2500L), b.map { it.ms })
        assertEquals("first part", b[0].text)
        val json3 = JSONObject().put("events", JSONArray()
            .put(JSONObject().put("tStartMs", 0).put("segs", JSONArray().put(JSONObject().put("utf8", "Hey ")).put(JSONObject().put("utf8", "there"))))
            .put(JSONObject().put("tStartMs", 900)))
        assertEquals(listOf(YouTube.Line(0, "Hey there")), YouTube.parseTimedText(json3.toString()))
        assertTrue(YouTube.parseTimedText("").isEmpty())

        val tracks = YouTube.tracksOf(JSONObject().put("captions", JSONObject().put("playerCaptionsTracklistRenderer", JSONObject().put("captionTracks", JSONArray()
            .put(JSONObject().put("baseUrl", "https://x/a").put("languageCode", "es").put("isTranslatable", true))
            .put(JSONObject().put("baseUrl", "https://x/b").put("languageCode", "en").put("kind", "asr"))))))
        assertEquals(2, tracks.size)
        assertEquals("https://x/b", YouTube.pickTrack(tracks, "en")!!.first.baseUrl)
        assertEquals("https://x/a" to true, YouTube.pickTrack(tracks.take(1), "en")!!.let { it.first.baseUrl to it.second })

        val panel = JSONObject().put("x", JSONArray().put(JSONObject().put("transcriptSegmentRenderer", JSONObject().put("startMs", "4000")
            .put("snippet", JSONObject().put("runs", JSONArray().put(JSONObject().put("text", "panel line")))))))
        assertEquals(listOf(YouTube.Line(4000, "panel line")), YouTube.parsePanel(panel))
    }

    @Test
    fun transcriptTrimmingKeepsTheRelevantMoments() {
        val lines = (0 until 300).map { i -> YouTube.Line(i * 4_000L, if (i == 150) "the mirroring technique makes people reply" else "filler sentence number $i about nothing") }
        val picked = YouTube.pickLines(lines, "mirroring technique reply", 1_200)
        assertTrue(picked.sumOf { it.text.length + 8 } <= 1_200)
        assertEquals(0L, picked.first().ms)
        assertTrue(picked.any { it.text.contains("mirroring") })
        assertEquals(picked.map { it.ms }.sorted(), picked.map { it.ms })
        val key = YouTube.keyMoment(lines, "mirroring technique")!!
        assertTrue(key.second.contains("mirroring"))
        assertTrue(key.first in 590..600)
        val short = lines.take(5)
        assertEquals(YouTube.merge(short), YouTube.pickLines(short, "anything", 5_000))
    }

    // ------------------------------------------------------------------ Reddit

    @Test
    fun redditParsing() {
        fun post(title: String, extra: JSONObject.() -> Unit = {}) = JSONObject().put("kind", "t3").put("data", JSONObject()
            .put("title", title).put("subreddit", "socialskills").put("permalink", "/r/socialskills/comments/abc/x/")
            .put("score", 120).put("num_comments", 40).put("selftext", "Nobody &amp; nothing").apply(extra))
        val listing = JSONObject().put("data", JSONObject().put("children", JSONArray()
            .put(post("Dead group chat"))
            .put(post("nsfw one") { put("over_18", true) })
            .put(post("removed") { put("removed_by_category", "moderator") })))
        val posts = Reddit.parseListing(listing.toString())
        assertEquals(1, posts.size)
        assertEquals("https://www.reddit.com/r/socialskills/comments/abc/x/", posts[0].url)
        assertEquals("Nobody & nothing", posts[0].body)
        assertTrue(Reddit.parseListing("<html>blocked</html>").isEmpty())

        fun c(score: Int, body: String, author: String = "u") = JSONObject().put("kind", "t1").put("data", JSONObject().put("score", score).put("body", body).put("author", author))
        val thread = JSONArray().put(listing).put(JSONObject().put("data", JSONObject().put("children", JSONArray()
            .put(c(5, "Short")).put(c(10, "Ask them about [this](https://x.com) thing they love"))
            .put(c(99, "I am a bot, this action was performed automatically", "AutoModerator"))
            .put(c(300, "Post memes first, then a question")).put(JSONObject().put("kind", "more")))))
        val top = Reddit.parseComments(thread.toString())
        assertEquals(listOf(300, 10), top.map { it.score })
        assertEquals("Ask them about this thing they love", top[1].text)

        assertEquals("https://old.reddit.com/r/socialskills/comments/abc123/my_title.json?limit=20&depth=1&sort=top&raw_json=1",
            Reddit.threadJsonUrl("https://www.reddit.com/r/socialskills/comments/abc123/my_title/?utm=1", "https://old.reddit.com"))
        assertNull(Reddit.threadJsonUrl("https://www.reddit.com/r/socialskills/"))
    }

    // ------------------------------------------------------------------ short links

    @Test
    fun shortLinkLabels() {
        assertEquals("▶ YouTube 0:41", Links.short("https://m.youtube.com/watch?v=abcdefghijk&t=41s"))
        assertEquals("▶ Short", Links.short("https://www.youtube.com/shorts/abcdefghijk"))
        assertEquals("▶ YouTube", Links.short("https://youtu.be/abcdefghijk"))
        assertEquals("👥 r/socialskills", Links.short("https://www.reddit.com/r/socialskills/comments/abc/x/"))
        assertEquals("📖 Wikipedia · Dark triad", Links.short("https://en.wikipedia.org/wiki/Dark_triad"))
        assertEquals("🐙 jevibeapexer/Manux", Links.short("https://github.com/jevibeapexer/Manux/pull/3"))
        assertEquals("🔗 psychologytoday.com › how to revive a group chat", Links.short("https://www.psychologytoday.com/us/blog/how-to-revive-a-group-chat"))
        assertEquals("🔗 example.com", Links.short("https://example.com/"))
        assertEquals("Read this", Links.label("Read this", "https://example.com/a"))
        assertEquals("🔗 example.com", Links.label("https://example.com/", "https://example.com/"))
        assertEquals(65, Links.seconds("1m5s"))
        assertEquals(41, Links.seconds("41"))
        assertEquals(-1, Links.seconds("abc"))
    }

    @Test
    fun bareLinksAndWhereTheyOpen() {
        assertEquals("https://x.com/a", Links.trimUrl("https://x.com/a)."))
        assertEquals("https://en.wikipedia.org/wiki/Foo_(bar)", Links.trimUrl("https://en.wikipedia.org/wiki/Foo_(bar)"))
        assertEquals("https://x.com/a?b=1", Links.trimUrl("https://x.com/a?b=1,"))
        val found = Links.bare.findAll("see https://x.com/a, and http://y.org.").map { Links.trimUrl(it.value) }.toList()
        assertEquals(listOf("https://x.com/a", "http://y.org"), found)
        assertTrue(Links.external("https://accounts.google.com/signin"))
        assertTrue(Links.external("mailto:a@b.c"))
        assertTrue(Links.external("https://play.google.com/store/apps/details?id=x"))
        assertFalse(Links.external("https://www.youtube.com/watch?v=abcdefghijk"))
        assertEquals("abcdefghijk", Links.youtubeId("https://m.youtube.com/shorts/abcdefghijk"))
        assertEquals("https://example.com", Links.resolve("example.com"))
        assertTrue(Links.resolve("dark psychology tips").startsWith("https://www.google.com/search?q=dark+psychology+tips"))
    }
}
