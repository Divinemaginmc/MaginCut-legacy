package com.absolute.maginx.live

import com.absolute.maginx.ai.Reddit
import com.absolute.maginx.ai.YouTube
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * LIVE probe of research mode's sources with the app's real code: YouTube search (Shorts + videos), one transcript,
 * Reddit search + comments. Report only (CI's servers are blocked far more often than phones), never fails the build.
 * CI only (MX_LIVE=1); writes build/live-research-report.md.
 */
class LiveResearchTest {
    @Test
    fun probeSources() {
        assumeTrue(System.getenv("MX_LIVE") == "1")
        val r = StringBuilder("\n## Research sources (from CI)\n\n")
        fun log(s: String) { println(s); r.append(s).append('\n') }
        runCatching {
            val (shorts, why) = YouTube.search("how to revive a dead group chat", shorts = true, max = 6)
            log("- YouTube Shorts search: ${shorts.size} (${why}) · " + shorts.take(3).joinToString(" | ") { "${it.id} ${if (it.short) "short" else "video"} \"${it.title.take(40)}\"" })
            val (videos, why2) = YouTube.search("dark psychology explained", shorts = false, max = 4)
            log("- YouTube video search: ${videos.size} (${why2}) · " + videos.take(2).joinToString(" | ") { "${it.id} ${YouTube.clock(it.seconds)} \"${it.title.take(40)}\"" })
            val f = YouTube.fetch("LLDp5zcphWg")
            log("- Transcript LLDp5zcphWg: ${f.why} · ${f.transcript?.lines?.size ?: 0} lines via ${f.transcript?.via ?: "-"} · title \"${f.details?.title?.take(50) ?: "-"}\"")
            f.transcript?.lines?.take(2)?.forEach { log("  - ${YouTube.clock((it.ms / 1000).toInt())} ${it.text.take(80)}") }
            shorts.firstOrNull()?.let { s ->
                val fs = YouTube.fetch(s.id)
                log("- Transcript of first Short ${s.id}: ${fs.why} · ${fs.transcript?.lines?.size ?: 0} lines")
            }
        }.onFailure { log("- YouTube probe crashed: ${it.javaClass.simpleName}: ${it.message}") }
        runCatching {
            val (posts, why) = Reddit.search("group chat nobody replies", 6)
            log("- Reddit search: ${posts.size} ($why) · " + posts.take(2).joinToString(" | ") { "r/${it.sub} ▲${it.score} \"${it.title.take(40)}\"" })
            posts.firstOrNull()?.let { p -> log("- Reddit comments of first thread: ${Reddit.comments(p.url, 5).size}") }
        }.onFailure { log("- Reddit probe crashed: ${it.javaClass.simpleName}: ${it.message}") }
        File("build").mkdirs()
        File("build/live-research-report.md").writeText(r.toString())
    }
}
