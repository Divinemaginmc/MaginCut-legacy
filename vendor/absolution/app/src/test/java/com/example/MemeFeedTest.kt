package com.example

import com.example.data.MemeFeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v-2:2 meme feed: KLIPY / GIPHY parsing, "send what you saw", allowlist, honest paging. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MemeFeedTest {

    private val klipy = """
        {"result":true,"data":{"data":[
          {"id":1,"slug":"hello-hi-662","title":"Hello","type":"gif","file":{
            "hd":{"gif":{"url":"https://static.klipy.com/ii/a/hd.gif","width":498,"height":498,"size":4001918}},
            "md":{"gif":{"url":"https://static.klipy.com/ii/a/md.gif","width":498,"height":498,"size":3721260},
                  "webp":{"url":"https://static.klipy.com/ii/a/md.webp","width":498,"height":498,"size":643490}},
            "sm":{"gif":{"url":"https://static.klipy.com/ii/a/sm.gif","width":220,"height":220,"size":314884},
                  "webp":{"url":"https://static.klipy.com/ii/a/sm.webp","width":220,"height":220,"size":80118}}}},
          {"id":2,"slug":"small","title":"Small","type":"gif","file":{
            "md":{"gif":{"url":"https://static1.klipy.com/ii/b/md.gif","width":400,"height":200,"size":900000}},
            "sm":{"webp":{"url":"https://static1.klipy.com/ii/b/sm.webp","width":220,"height":110,"size":20000}}}},
          {"id":3,"type":"ad","file":{}},
          {"id":4,"slug":"evil","title":"Evil host","type":"gif","file":{
            "md":{"gif":{"url":"https://evil.example.com/x.gif","width":1,"height":1,"size":10}}}}
        ],"current_page":1,"per_page":24,"has_next":true}}
    """.trimIndent()

    @Test
    fun klipySendsBubbleSizedGifAndKeepsOrder() {
        val page = MemeFeed.parseKlipy(klipy, "gifs")
        val items = page.items!!
        assertEquals(2, items.size) // ad + foreign host dropped
        // md.gif is 3.7 MB (> 2.5 MB) → the sm.gif rendition is what gets sent.
        assertEquals("https://static.klipy.com/ii/a/sm.gif", items[0].url)
        assertEquals("https://static.klipy.com/ii/a/sm.webp", items[0].thumb)
        assertEquals("hello-hi-662", items[0].slug)
        assertEquals("KLIPY", items[0].source)
        // 900 KB md.gif fits → sent as-is, aspect from the sent file.
        assertEquals("https://static1.klipy.com/ii/b/md.gif", items[1].url)
        assertEquals(2f, items[1].aspect!!, 0.01f)
        assertTrue(page.hasNext)
    }

    @Test
    fun klipyFailureIsNotAnEmptyResult() {
        assertNull(MemeFeed.parseKlipy("""{"result":false}""", "gifs").items)
        assertNull(MemeFeed.parseKlipy("not json", "gifs").items)
        val empty = MemeFeed.parseKlipy("""{"result":true,"data":{"data":[],"has_next":false}}""", "gifs")
        assertEquals(0, empty.items!!.size)
        assertFalse(empty.hasNext)
    }

    @Test
    fun giphyParsesAndPagesHonestly() {
        val body = """
            {"data":[{"title":"Cat","images":{
               "downsized":{"url":"https://media2.giphy.com/media/abc/giphy-downsized.gif?cid=1&rid=giphy-downsized.gif"},
               "fixed_width":{"url":"https://media2.giphy.com/media/abc/200w.gif?cid=1","webp":"https://media2.giphy.com/media/abc/200w.webp?cid=1","width":"200","height":"100"}}}],
             "pagination":{"total_count":120,"count":1,"offset":0}}
        """.trimIndent()
        val page = MemeFeed.parseGiphy(body, "gifs", 0)
        val m = page.items!!.single()
        assertTrue(m.url.startsWith("https://media2.giphy.com/media/abc/giphy-downsized.gif"))
        assertEquals("GIPHY", m.source)
        assertEquals(2f, m.aspect!!, 0.01f)
        assertTrue(page.hasNext)
        val last = MemeFeed.parseGiphy(body.replace("\"offset\":0", "\"offset\":119"), "gifs", 119)
        assertFalse(last.hasNext)
    }

    @Test
    fun onlyKnownMediaHostsAreAccepted() {
        assertTrue(MemeFeed.hostAllowed("https://static2.klipy.com/a.gif"))
        assertTrue(MemeFeed.hostAllowed("https://media.giphy.com/a.gif"))
        assertTrue(MemeFeed.hostAllowed("https://i.imgflip.com/1bij.jpg"))
        assertFalse(MemeFeed.hostAllowed("https://i.redd.it/x.jpg"))
        assertFalse(MemeFeed.hostAllowed("https://evil.example.com/x.gif"))
    }

    @Test
    fun picturesFromNewHostsRenderAsImages() {
        assertTrue(com.example.ui.chat.isImageMessage("https://static.klipy.com/ii/a/sm.gif"))
        assertTrue(com.example.ui.chat.isImageMessage("https://media2.giphy.com/media/abc/giphy-downsized.gif?cid=1"))
        assertTrue(com.example.ui.chat.isImageMessage("https://api.openverse.org/v1/images/x/thumb/#.jpg"))
    }
}
