package com.absolute.maginx

import com.absolute.maginx.ai.Pictures
import com.absolute.maginx.ai.WebImages
import com.absolute.maginx.data.RemoteConfig
import com.absolute.maginx.ui.ChatLine
import com.absolute.maginx.ui.MdBlock
import com.absolute.maginx.ui.MdParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Owner Console skills → Pictures & media: parsing, prompt rules, codes in replies, placement, web photo parsers. */
class PicturesTest {

    private fun media(json: String) = Pictures.mediaFromJson(JSONObject(json))

    @Test
    fun readsSkillMediaAndIgnoresPlainSkills() {
        val m = media(
            """{"pics":[{"url":"https://x.io/a.jpg","label":"Angela","when":"Angela appears"},{"url":"http://insecure.io/b.jpg"}],
               "pics_mode":"both","pics_count":9,"pics_chance":40,"draw":true,"draw_rule":"After every chapter draw the scene","image_style":"soft anime"}"""
        )
        assertNotNull(m)
        m!!
        assertEquals(1, m.pics.size) // http links are refused
        assertEquals("Angela", m.pics[0].label)
        assertEquals("both", m.mode)
        assertEquals(4, m.count) // capped
        assertEquals(40, m.chance)
        assertTrue(m.usesRules && m.usesRandom && m.draw)
        assertNull(media("""{"name":"CV helper","instruction":"Make it ATS friendly."}"""))
    }

    @Test
    fun consoleSkillWithPicturesOnlyStillArrives() {
        val rc = RemoteConfig.parse(
            JSONObject("""{"skills":[{"id":"story_pics","name":"Story pics","instruction":"","always":true,"pics":[{"url":"https://x.io/a.jpg","label":"A","when":"w"}]}]}""")
        )
        assertEquals(1, rc.skills.size)
        val s = rc.skills[0]
        assertTrue(s.instruction.length >= 20)
        assertTrue(s.media!!.always)
        assertTrue(s.applies("default", "hello")) // "In every chat"
    }

    @Test
    fun webSwitchTurnsSkillOnOnlyWhenTheWebWasUsed() {
        val rc = RemoteConfig.parse(JSONObject("""{"skills":[{"id":"web_rules","name":"Web rules","instruction":"x","on_web":true,"web_rule":"End with a sources table."}]}"""))
        val s = rc.skills[0]
        assertFalse(s.applies("default", "hi"))
        assertTrue(s.applies("default", "hi", web = true))
    }

    @Test
    fun promptListsPicturesDrawingWebAndCards() {
        val a = media("""{"pics":[{"url":"https://x.io/a.jpg","label":"Angela","when":"Angela appears"}],"draw":true,"draw_rule":"Draw each chapter","image_style":"anime"}""")!!
        val b = media("""{"web_photos":true,"web_rule":"Show 2 photos and a sources table","cards":true,"pics_max":6}""")!!
        val t = Pictures.turn(listOf("Story" to a, "Web" to b))
        assertEquals(setOf("p1"), t.pics.keys)
        assertEquals(6, t.max)
        val p = Pictures.promptBlock(t, usedWeb = true)
        assertTrue(p.contains("[[pic:p1]]"))
        assertTrue(p.contains("show when: Angela appears"))
        assertTrue(p.contains("```image"))
        assertTrue(p.contains("Draw each chapter"))
        assertTrue(p.contains("Picture style for everything you draw: anime"))
        assertTrue(p.contains("[[web: short search words]]"))
        assertTrue(p.contains("You searched / read the web"))
        assertTrue(p.contains("language is chat"))
        assertEquals("", Pictures.promptBlock(Pictures.Turn(), usedWeb = true))
    }

    @Test
    fun findsReplacesAndLimitsCodes() {
        val text = "# Chapter 1\n\n[[pic:p1]]\n\nText.\n\n[[web: eiffel tower]]\n\n```image\nA fox in snow, anime\n```\n\n[[pic:p2]]"
        val needs = Pictures.extract(text)
        assertEquals(4, needs.size)
        assertTrue(needs[0] is Pictures.Need.Board)
        assertTrue(needs[1] is Pictures.Need.Web)
        assertEquals("eiffel tower", (needs[1] as Pictures.Need.Web).query)
        assertEquals("A fox in snow, anime", (needs[2] as Pictures.Need.Draw).prompt)
        assertEquals(listOf("[[pic:p2]]"), Pictures.extra(text, 3))
        val out = Pictures.apply(text, mapOf("[[pic:p1]]" to "![Angela](https://x.io/a.jpg)", "[[web: eiffel tower]]" to null), listOf("[[pic:p2]]"))
        assertTrue(out.contains("![Angela](https://x.io/a.jpg)"))
        assertFalse(out.contains("[[web"))
        assertFalse(out.contains("[[pic:p2]]"))
        assertTrue(out.contains("```image")) // drawings untouched unless resolved
    }

    @Test
    fun picturesGoUnderHeadingsThenBetweenParagraphs() {
        val md = "![a](https://x.io/a.jpg)"
        val story = "# Chapter 1\n\nHe walked.\n\n# Chapter 2\n\nShe waited."
        val one = Pictures.sprinkle(story, listOf(md))
        assertTrue(one.indexOf(md) > one.indexOf("# Chapter 1") && one.indexOf(md) < one.indexOf("He walked."))
        val two = Pictures.sprinkle(story, listOf(md, "![b](https://x.io/b.jpg)"))
        assertTrue(two.indexOf("![b]") > two.indexOf("# Chapter 2") && two.indexOf("![b]") < two.indexOf("She waited."))
        val plain = Pictures.sprinkle("P1.\n\nP2.\n\nP3.", listOf(md))
        assertTrue(plain.indexOf(md) > plain.indexOf("P1.") && plain.indexOf(md) < plain.indexOf("P3."))
        assertTrue(Pictures.sprinkle("Short.", listOf(md)).endsWith(md))
        // A heading that already has a picture under it is skipped.
        val taken = Pictures.sprinkle("# A\n\n![x](https://x.io/x.jpg)\n\nText.\n\n# B\n\nMore.", listOf(md))
        assertTrue(taken.indexOf(md) > taken.indexOf("# B"))
    }

    @Test
    fun randomPicksFollowChanceAndCount() {
        val pool = media("""{"pics":[{"url":"https://x.io/1.jpg"},{"url":"https://x.io/2.jpg"},{"url":"https://x.io/3.jpg"}],"pics_mode":"random","pics_count":2,"pics_chance":100}""")!!
        val t = Pictures.turn(listOf("Random" to pool))
        assertTrue(t.pics.isEmpty()) // random-only pictures are never listed for the AI
        assertEquals(2, Pictures.randomPicks(t, 50, emptySet(), Random(1)).size)
        val rare = Pictures.turn(listOf("Rare" to pool.copy(chance = 50)))
        assertTrue(Pictures.randomPicks(rare, 100, emptySet(), Random(1)).isEmpty()) // short replies skip "sometimes"
        assertEquals(1, Pictures.randomPicks(t, 900, setOf("https://x.io/1.jpg", "https://x.io/2.jpg"), Random(3)).size)
    }

    @Test
    fun helpers() {
        assertEquals("A fox, anime style", Pictures.styled("A fox.", "anime style"))
        assertEquals("A fox, anime style", Pictures.styled("A fox, anime style", "anime style"))
        assertEquals("![a b](https://x.io \"pint\")", Pictures.mdImage("a]b", "https://x.io", "pin\"t"))
        assertEquals("Look\n\n[picture: Angela]", Pictures.forHistory("Look\n\n![Angela](https://x.io/y.jpg \"pinterest\")"))
        assertEquals("Hi.\n\nBye.", Pictures.plain("Hi.\n\n[[web: cats]]\n\n```image\nA cat\n```\n\nBye."))
        val q = Pictures.autoQuery("please search the latest news about Nairobi floods")
        assertTrue(q.contains("Nairobi floods"))
        assertFalse(q.contains("search"))
    }

    @Test
    fun markdownShowsBadgesLocalPicturesCodesAndChatCards() {
        assertEquals(MdBlock.Picture("Angela", "https://x.io/a.jpg", "pinterest"), MdParser.parse("![Angela](https://x.io/a.jpg \"pinterest\")")[0])
        assertEquals(MdBlock.Picture("d", "file:///data/x.jpg"), MdParser.parse("![d](file:///data/x.jpg)")[0])
        assertEquals(MdBlock.Pending("web", "eiffel tower"), MdParser.parse("[[web: eiffel tower]]")[0])
        assertEquals(MdBlock.Pending("pic", "p1"), MdParser.parse("Intro\n\n[[pic:p1]]")[1])
        val chat = MdParser.parse("```chat\nAngela (11:47 PM): Hey Rolent. Can we talk?\n~ The next morning\nRolent: About what?\n```")[0]
        assertEquals(
            MdBlock.Chat(listOf(ChatLine("Angela", "11:47 PM", "Hey Rolent. Can we talk?"), ChatLine("", "", "The next morning", true), ChatLine("Rolent", "", "About what?"))),
            chat
        )
    }

    @Test
    fun webPhotoParsers() {
        assertEquals("pinterest", WebImages.sourceOf("https://www.pinterest.com/pin/123/"))
        assertEquals("wikipedia", WebImages.sourceOf("https://en.wikipedia.org/wiki/X"))
        assertEquals("bbc", WebImages.sourceOf("https://www.bbc.co.uk/news"))
        assertEquals("4-12345_abc", WebImages.vqd("""...vqd="4-12345_abc"..."""))
        val ddg = WebImages.parseDdg("""{"results":[{"image":"http://i.pinimg.com/a.jpg","thumbnail":"https://tse.mm.bing.net/t","url":"https://www.pinterest.com/pin/1","title":"Tower"}]}""")
        assertEquals("https://i.pinimg.com/a.jpg", ddg[0].url)
        assertEquals("pinterest", ddg[0].source)
        val ov = WebImages.parseOpenverse("""{"results":[{"url":"https://live.staticflickr.com/a.jpg","thumbnail":"https://api.openverse.org/t","source":"flickr","title":"T"}]}""")
        assertEquals("flickr", ov[0].source)
        val cm = WebImages.parseCommons("""{"query":{"pages":{"9":{"index":2,"title":"File:B.jpg","imageinfo":[{"thumburl":"https://upload.wikimedia.org/b.jpg"}]},"7":{"index":1,"title":"File:A.jpg","imageinfo":[{"thumburl":"https://upload.wikimedia.org/a.jpg"}]}}}}""")
        assertEquals(listOf("https://upload.wikimedia.org/a.jpg", "https://upload.wikimedia.org/b.jpg"), cm.map { it.url })
        assertEquals("wikimedia", cm[0].source)
    }
}
