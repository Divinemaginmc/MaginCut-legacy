package com.absolute.maginx.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * Research mode: YouTube (Shorts first, real transcripts) → web pages → what real people say (Reddit) → cross-check →
 * a planned presentation. The phone does all the fetching, in parallel, with a time limit per step and for the whole
 * run; a step that fails is shown as failed and skipped, never faked.
 *
 * Flow in the app: [wants] decides; the planner (AI, [plannerPrompt] / [parsePlan], or [heuristicPlan]) makes a
 * [Plan] that the user sees as a card (Go / Edit / Just answer); [collect] gathers; [verifyPrompt] cross-checks;
 * [contextBlock] + [writerRules] go to the answering AI; [State] is what the chat stores and draws.
 */
object Research {

    // ------------------------------------------------------------------ Owner Console settings

    data class Config(
        val on: Boolean = true,
        /** Offer research automatically when a question needs it (else only with the + menu switch or "research …"). */
        val auto: Boolean = true,
        val personas: Map<String, Boolean> = DEFAULT_PERSONAS,
        /** Most Shorts / videos to read per research. */
        val shorts: Int = 4,
        /** Also read 1–2 normal videos when Shorts aren't enough. */
        val fullVideos: Boolean = true,
        val reddit: Boolean = true,
        /** Web pages to read in full. */
        val pages: Int = 3,
        /** Hard time limit for gathering, seconds. */
        val seconds: Int = 45
    ) {
        fun allows(persona: String): Boolean = on && (personas[persona] ?: (persona !in OFF_BY_DEFAULT))
    }

    val OFF_BY_DEFAULT = setOf("coder", "story", "creative")
    val DEFAULT_PERSONAS: Map<String, Boolean> = linkedMapOf(
        "auto" to true, "default" to true, "mentor" to true, "psychoroast" to true, "learning" to true,
        "coder" to false, "story" to false, "creative" to false
    )

    /** Set from the Owner Console config (mx_remote → settings.research). */
    @Volatile
    var config: Config = Config()

    /** Owner Console JSON → settings, every value clamped to a safe range. Pure. */
    fun configFrom(o: JSONObject?): Config {
        if (o == null) return Config()
        val p = LinkedHashMap(DEFAULT_PERSONAS)
        o.optJSONObject("personas")?.let { j -> j.keys().forEach { k -> if (Regex("^[a-z0-9_-]{2,30}$").matches(k)) p[k] = j.optBoolean(k, p[k] ?: true) } }
        return Config(
            on = o.optBoolean("on", true),
            auto = o.optBoolean("auto", true),
            personas = p,
            shorts = o.optInt("shorts", 4).coerceIn(1, 8),
            fullVideos = o.optBoolean("full_videos", true),
            reddit = o.optBoolean("reddit", true),
            pages = o.optInt("pages", 3).coerceIn(0, 5),
            seconds = o.optInt("seconds", 45).coerceIn(15, 120)
        )
    }

    // ------------------------------------------------------------------ when to research

    private val explicit = Regex(
        "(?i)(?<![a-z])(research|deep research|look (it|this|that) up|find (me )?(some )?(videos?|shorts|clips)|on youtube|youtube|reddit|" +
            "what do (people|users|others) (say|think|recommend)|what (actually )?works|search (the )?(web|internet)|deep dive)(?![a-z])"
    )
    private val advice = Regex(
        "(?i)(?<![a-z])(best (way|ways|technique|techniques|method|methods|strategy|strategies|tips?|tactics?)|how (do|can|should|would) (i|we|you) " +
            "(get|make|stop|deal|handle|become|improve|grow|win|fix|start|revive|keep|build|attract|convince|persuade|learn|beat)|techniques?|" +
            "strategies|tactics|tips|what should i do|any advice|help me (with|figure)|ways to)(?![a-z])"
    )
    private val problem = Regex(
        "(?i)(?<![a-z])(nobody|no one|people (are ?n.t|don.t|never|rarely)|is ?n.t working|keeps? (ignoring|happening)|struggl(e|ing)|" +
            "stuck|rarely|ignor(e|es|ed|ing)|left on read|dead (chat|group)|((are|is|was|were) ?n.t|not|never) interested|only me (talking|texting|replying|posting)|" +
            "(don.t|doesn.t|never|won.t|rarely) (reply|replies|respond|text back|answer|talk)|no (one|body) (replies|responds|talks|cares)|keeps? failing|doesn.t work)(?![a-z])"
    )
    private val never = Regex(
        "(?i)(^\\s*(hi|hey|hello|yo|thanks|thank you|ok|okay|lol|good (morning|night))\\W*$|```|(?<![a-z])(write|fix|debug|refactor) (this|my|the) (code|function|bug)|" +
            "(?<![a-z])(translate|summari[sz]e this|rewrite this|draw|generate an? (image|picture)|make an? (image|picture|logo))(?![a-z]))"
    )

    /**
     * Should MAGIN X offer research for this message? [forced] = the + menu switch. Simple chat, code, images,
     * translations and short one-liners never trigger it. Pure.
     */
    fun wants(text: String, persona: String, cfg: Config = config, forced: Boolean = false): Boolean {
        val t = text.trim()
        if (t.isEmpty() || !cfg.on) return false
        if (forced) return true
        if (!cfg.allows(persona) || !cfg.auto) return false
        if (never.containsMatchIn(t) || t.length < 18) return false
        if (explicit.containsMatchIn(t)) return true
        val words = t.split(Regex("\\s+")).count { it.isNotBlank() }
        if (words < 7) return false
        if (advice.containsMatchIn(t) && t.length >= 35) return true
        return problem.containsMatchIn(t) && t.length >= 40
    }

    // ------------------------------------------------------------------ the plan

    data class Plan(
        val title: String,
        /** "light", "normal" or "deep". */
        val depth: String,
        val yt: List<String>,
        val web: List<String>,
        val reddit: List<String>,
        val shorts: Int,
        val full: Boolean,
        val pages: Int,
        val useReddit: Boolean,
        /** "briefing" or "deck". */
        val layout: String,
        val sections: List<String>,
        val angle: String,
        val seconds: Int
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("title", title).put("depth", depth).put("yt", JSONArray(yt)).put("web", JSONArray(web)).put("reddit", JSONArray(reddit))
            .put("shorts", shorts).put("full", full).put("pages", pages).put("useReddit", useReddit).put("layout", layout)
            .put("sections", JSONArray(sections)).put("angle", angle).put("seconds", seconds)

        companion object {
            fun fromJson(o: JSONObject?): Plan? {
                if (o == null) return null
                return Plan(
                    o.optString("title"), o.optString("depth", "normal"), strings(o.optJSONArray("yt")), strings(o.optJSONArray("web")),
                    strings(o.optJSONArray("reddit")), o.optInt("shorts", 4), o.optBoolean("full", true), o.optInt("pages", 3),
                    o.optBoolean("useReddit", true), o.optString("layout", "briefing"), strings(o.optJSONArray("sections")),
                    o.optString("angle"), o.optInt("seconds", 35)
                )
            }
        }
    }

    private fun strings(a: JSONArray?): List<String> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { s -> s.isNotEmpty() } }

    private val filler = Regex(
        "(?i)^(hey|hi|yo|ok|okay|so|um|please|pls|bro|bruh)[,!. ]+|(?<![a-z])(can you|could you|would you|please|pls|i want you to|help me|tell me|" +
            "i need|i wanna|i want to know|do you know)(?![a-z])"
    )

    /** The core search phrase of a message (filler removed, at most ~12 words). Pure. */
    fun core(text: String): String {
        val first = text.trim().replace(Regex("\\s+"), " ").replace(filler, " ").replace(Regex("\\s+"), " ").trim(' ', ',', '.', '!', '?', ':')
        val words = first.split(' ').filter { it.isNotBlank() }
        return words.take(12).joinToString(" ").take(90).ifBlank { text.take(90) }
    }

    private val deckWords = Regex("(?i)(?<![a-z])(how (to|do|can|should)|steps?|techniques?|strategies|tactics|ways|tips|plan|guide|routine|method)(?![a-z])")

    fun depthOf(text: String, deep: Boolean): String = when {
        deep || text.length > 400 -> "deep"
        text.length < 70 -> "light"
        else -> "normal"
    }

    /** Counts and time for a depth, inside the owner's limits. Pure. */
    fun budget(depth: String, cfg: Config): Triple<Int, Int, Int> = when (depth) {
        "light" -> Triple(minOf(2, cfg.shorts), minOf(1, cfg.pages), minOf(25, cfg.seconds))
        "deep" -> Triple(cfg.shorts.coerceAtMost(8), cfg.pages, cfg.seconds)
        else -> Triple(minOf(4, cfg.shorts), minOf(3, cfg.pages), minOf(40, cfg.seconds))
    }

    fun defaultSections(layout: String): List<String> =
        if (layout == "deck") listOf("The verdict", "What actually works", "Messages you can send", "What backfires", "Your next move")
        else listOf("Verdict", "Top techniques, ranked", "What real people say", "Copy-ready examples", "Avoid this")

    /** A plan without the AI (instant): used while the planner thinks, and when it fails. Pure. */
    fun heuristicPlan(text: String, cfg: Config = config, deep: Boolean = false): Plan {
        val q = core(text)
        val depth = depthOf(text, deep)
        val (n, pages, secs) = budget(depth, cfg)
        val layout = if (deckWords.containsMatchIn(text)) "deck" else "briefing"
        return Plan(
            title = q.replaceFirstChar { it.uppercase() }.take(60), depth = depth,
            yt = listOf(q.take(70)), web = listOf(q), reddit = listOf(q.take(70)),
            shorts = n, full = cfg.fullVideos && depth != "light", pages = pages, useReddit = cfg.reddit,
            layout = layout, sections = defaultSections(layout), angle = "", seconds = secs
        )
    }

    /** Messages for the planner call (small, fast, JSON only). */
    fun plannerPrompt(text: String, previous: String, persona: String): List<ChatEngine.Msg> = listOf(
        ChatEngine.Msg(
            "system",
            "You plan quick online research for MAGIN X, an AI assistant. Output ONLY one JSON object, no prose, no code fence:\n" +
                "{\"title\":\"3-7 word card title\",\"depth\":\"light|normal|deep\",\"youtube\":[\"1-2 YouTube searches, 2-6 words, how people search Shorts\"]," +
                "\"web\":[\"1-2 web searches\"],\"reddit\":[\"1 search for real people's experiences\"],\"layout\":\"briefing|deck\"," +
                "\"sections\":[\"3-6 short section titles in the order the answer should use\"],\"angle\":\"one line: what the answer must deliver\"}\n" +
                "Rules: depth light = a simple fact or tip, normal = most advice questions, deep = big or high-stakes problems. " +
                "layout deck = step-by-step / techniques / how-to (swipe slides); briefing = verdicts, comparisons, explanations. " +
                "Write searches in English even if the user doesn't. The answer persona is \"$persona\"."
        ),
        ChatEngine.Msg("user", (if (previous.isNotBlank()) "Earlier message: ${previous.take(300)}\n\n" else "") + "Message to research:\n${text.take(1500)}")
    )

    private fun firstJson(s: String?): JSONObject? {
        if (s.isNullOrBlank()) return null
        val start = s.indexOf('{')
        val end = s.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(s.substring(start, end + 1)) }.getOrNull()
    }

    private fun queries(a: JSONArray?, max: Int, len: Int): List<String> =
        strings(a).map { it.replace(Regex("[\"\\n\\r]"), " ").replace(Regex("\\s+"), " ").trim().take(len) }.filter { it.length >= 3 }.distinct().take(max)

    /** The planner's JSON → a [Plan] inside the owner's limits; anything missing comes from [heuristicPlan]. Pure. */
    fun parsePlan(raw: String?, text: String, cfg: Config = config, deep: Boolean = false): Plan {
        val h = heuristicPlan(text, cfg, deep)
        val o = firstJson(raw) ?: return h
        val depth = o.optString("depth").lowercase().takeIf { it in setOf("light", "normal", "deep") }?.let { if (deep) "deep" else it } ?: h.depth
        val (n, pages, secs) = budget(depth, cfg)
        val layout = o.optString("layout").lowercase().takeIf { it == "deck" || it == "briefing" } ?: h.layout
        val sections = strings(o.optJSONArray("sections")).map { it.take(40) }.take(6).takeIf { it.size >= 3 } ?: defaultSections(layout)
        return Plan(
            title = o.optString("title").trim().take(60).ifBlank { h.title }, depth = depth,
            yt = queries(o.optJSONArray("youtube"), if (depth == "deep") 3 else 2, 70).ifEmpty { h.yt },
            web = queries(o.optJSONArray("web"), 2, 100).ifEmpty { h.web },
            reddit = queries(o.optJSONArray("reddit"), 1, 70).ifEmpty { h.reddit },
            shorts = n, full = cfg.fullVideos && depth != "light", pages = pages, useReddit = cfg.reddit,
            layout = layout, sections = sections, angle = o.optString("angle").trim().take(200), seconds = secs
        )
    }

    // ------------------------------------------------------------------ what the chat stores and draws

    data class Step(val id: String, val icon: String, val label: String, val state: String = "wait", val detail: String = "")

    data class VideoCard(
        val id: String, val title: String, val channel: String, val seconds: Int, val views: String, val short: Boolean,
        /** Speech was found and read. */
        val heard: Boolean, val keySec: Int, val keyText: String, val why: String
    ) {
        val video: YouTube.Video get() = YouTube.Video(id, title, channel, seconds, views, short)
    }

    data class PostCard(val sub: String, val title: String, val url: String, val score: Int, val comments: Int, val quote: String, val quoteScore: Int)

    data class PageCard(val title: String, val url: String, val host: String)

    data class State(
        /** planning → plan → running → writing → done; or quick (the user skipped research). */
        val stage: String,
        val plan: Plan,
        val steps: List<Step> = emptyList(),
        val videos: List<VideoCard> = emptyList(),
        val posts: List<PostCard> = emptyList(),
        val pages: List<PageCard> = emptyList(),
        val ms: Long = 0L
    ) {
        fun toJson(): String = JSONObject()
            .put("stage", stage).put("plan", plan.toJson()).put("ms", ms)
            .put("steps", JSONArray().apply { steps.forEach { put(JSONObject().put("id", it.id).put("icon", it.icon).put("label", it.label).put("state", it.state).put("detail", it.detail)) } })
            .put("videos", JSONArray().apply {
                videos.forEach {
                    put(
                        JSONObject().put("id", it.id).put("title", it.title).put("channel", it.channel).put("seconds", it.seconds).put("views", it.views)
                            .put("short", it.short).put("heard", it.heard).put("keySec", it.keySec).put("keyText", it.keyText).put("why", it.why)
                    )
                }
            })
            .put("posts", JSONArray().apply {
                posts.forEach {
                    put(JSONObject().put("sub", it.sub).put("title", it.title).put("url", it.url).put("score", it.score).put("comments", it.comments).put("quote", it.quote).put("quoteScore", it.quoteScore))
                }
            })
            .put("pages", JSONArray().apply { pages.forEach { put(JSONObject().put("title", it.title).put("url", it.url).put("host", it.host)) } })
            .toString()

        /** Reference id ("V1", "R2", "W3") → link. */
        fun link(ref: String, at: Int = -1): String? {
            val n = ref.drop(1).toIntOrNull() ?: return null
            return when (ref.firstOrNull()) {
                'V' -> videos.getOrNull(n - 1)?.video?.url(at)
                'R' -> posts.getOrNull(n - 1)?.url
                'W' -> pages.getOrNull(n - 1)?.url
                else -> null
            }
        }
    }

    /** The stored JSON → [State]; null for anything that isn't one. Pure. */
    fun parseState(raw: String?): State? {
        if (raw.isNullOrBlank() || !raw.trimStart().startsWith("{")) return null
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val plan = Plan.fromJson(o.optJSONObject("plan")) ?: return null
        fun arr(k: String) = o.optJSONArray(k) ?: JSONArray()
        val steps = arr("steps").let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Step(it.optString("id"), it.optString("icon"), it.optString("label"), it.optString("state"), it.optString("detail")) } }
        val videos = arr("videos").let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
                VideoCard(
                    it.optString("id"), it.optString("title"), it.optString("channel"), it.optInt("seconds"), it.optString("views"), it.optBoolean("short"),
                    it.optBoolean("heard"), it.optInt("keySec", -1), it.optString("keyText"), it.optString("why")
                )
            }
        }
        val posts = arr("posts").let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { PostCard(it.optString("sub"), it.optString("title"), it.optString("url"), it.optInt("score"), it.optInt("comments"), it.optString("quote"), it.optInt("quoteScore")) } }
        val pages = arr("pages").let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { PageCard(it.optString("title"), it.optString("url"), it.optString("host")) } }
        return State(o.optString("stage"), plan, steps, videos, posts, pages, o.optLong("ms"))
    }

    // ------------------------------------------------------------------ gathering

    class Clip(val video: YouTube.Video, val lines: List<YouTube.Line>, val why: String, val description: String = "")
    class Page(val title: String, val url: String, val text: String)

    /** Everything found (with transcripts and page text, which stay on the phone and go to the AI only). */
    class Gathered {
        val clips: MutableList<Clip> = Collections.synchronizedList(ArrayList())
        val posts: MutableList<Reddit.Post> = Collections.synchronizedList(ArrayList())
        val pages: MutableList<Page> = Collections.synchronizedList(ArrayList())
    }

    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Runs [block] off the caller and gives up after [ms] (blocking network calls can't be cancelled, so they're left behind). */
    private suspend fun <T> within(ms: Long, block: suspend () -> T): T? {
        val d = bg.async { runCatching { block() }.getOrNull() }
        val r = withTimeoutOrNull(ms) { d.await() }
        if (r == null) d.cancel()
        return r
    }

    fun initialSteps(plan: Plan): List<Step> = buildList {
        add(Step("yt", "📺", "YouTube ${if (plan.shorts > 1) "Shorts" else "Short"}"))
        add(Step("tx", "🎧", "Listening (transcripts)"))
        if (plan.web.isNotEmpty()) add(Step("web", "🌐", "Web search"))
        if (plan.pages > 0) add(Step("read", "📄", "Reading pages"))
        if (plan.useReddit) add(Step("rd", "👥", "What real people say"))
        add(Step("check", "⚖️", "Cross-checking"))
        add(Step("write", "🧩", if (plan.layout == "deck") "Building the slides" else "Writing the briefing"))
    }

    private fun interleave(lists: List<List<YouTube.Video>>): List<YouTube.Video> {
        val out = LinkedHashMap<String, YouTube.Video>()
        val depth = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until depth) lists.forEach { l -> l.getOrNull(i)?.let { v -> if (v.id !in out) out[v.id] = v } }
        return out.values.toList()
    }

    private fun host(url: String): String = runCatching { java.net.URI(url).host }.getOrNull().orEmpty().removePrefix("www.").removePrefix("m.")

    /**
     * Gathers everything in [plan] in parallel inside its time limit. [onStep] gets every change of a step (call it from
     * any thread; the app hops to the main thread). Unfinished steps end as "skip · time limit".
     */
    suspend fun collect(plan: Plan, question: String, onStep: (List<Step>) -> Unit): Gathered = coroutineScope {
        val g = Gathered()
        val steps = LinkedHashMap<String, Step>()
        initialSteps(plan).forEach { steps[it.id] = it }
        fun set(id: String, state: String, detail: String = "") {
            val snap = synchronized(steps) {
                val s = steps[id] ?: return
                steps[id] = s.copy(state = state, detail = detail.take(90))
                steps.values.toList()
            }
            onStep(snap)
        }

        withTimeoutOrNull(plan.seconds * 1000L) {
            val yt = launch {
                set("yt", "run", "searching: ${plan.yt.joinToString(" · ").take(70)}")
                // Only videos that are about the question: a talent-show clip never answers a group-chat question.
                val terms = topicTerms(question, plan.yt)
                val shortLists = plan.yt.map { q -> async { within(12_000) { YouTube.search(q, shorts = true, max = 10) } } }.awaitAll()
                var picked = interleave(shortLists.mapNotNull { it?.first }).filter { (it.short || it.seconds in 1..240) && relevantVideo(it, terms) }.take(plan.shorts)
                var why = shortLists.firstOrNull { it != null && it.first.isEmpty() }?.second
                if (picked.isEmpty() && plan.yt.isNotEmpty()) {
                    // The Shorts filter found nothing on topic: a plain search with #shorts often does.
                    val again = within(10_000) { YouTube.search(plan.yt.first() + " #shorts", shorts = false, max = 12) }
                    picked = again?.first.orEmpty().filter { (it.short || it.seconds in 1..90) && relevantVideo(it, terms) }.take(plan.shorts)
                    if (picked.isEmpty() && again != null && again.first.isNotEmpty()) why = "no Shorts on this topic"
                }
                if (plan.full && plan.yt.isNotEmpty() && (picked.size < plan.shorts || plan.depth == "deep")) {
                    val full = within(12_000) { YouTube.search(plan.yt.first(), shorts = false, max = 8) }?.first.orEmpty()
                        .filter { !it.short && it.seconds in 120..3600 && picked.none { p -> p.id == it.id } && relevantVideo(it, terms) }
                    picked = picked + full.take(if (plan.depth == "deep") 2 else 1).take(maxOf(1, plan.shorts - picked.size))
                }
                if (picked.isEmpty()) {
                    set("yt", "fail", why ?: "no videos on this topic")
                    set("tx", "skip", "nothing to listen to")
                    return@launch
                }
                set("yt", "ok", "${picked.count { it.short }} Shorts" + (picked.count { !it.short }.takeIf { it > 0 }?.let { " + $it video" + if (it > 1) "s" else "" } ?: ""))
                val done = AtomicInteger(0)
                set("tx", "run", "0/${picked.size}")
                picked.map { v ->
                    async {
                        val f = within(16_000) { YouTube.fetch(v.id) }
                        val d = f?.details
                        val video = v.copy(
                            title = v.title.ifBlank { d?.title.orEmpty() }, channel = v.channel.ifBlank { d?.channel.orEmpty() },
                            seconds = if (v.seconds > 0) v.seconds else d?.seconds ?: 0
                        )
                        g.clips += Clip(video, f?.transcript?.lines.orEmpty(), f?.why ?: "timed out", d?.description.orEmpty().take(600))
                        set("tx", "run", "${done.incrementAndGet()}/${picked.size}")
                    }
                }.awaitAll()
                // Keep the search order (Shorts first) for V1, V2…
                val order = picked.map { it.id }
                synchronized(g.clips) { g.clips.sortBy { c -> order.indexOf(c.video.id) } }
                val heard = g.clips.count { it.lines.isNotEmpty() }
                set("tx", if (heard > 0) "ok" else "fail", if (heard > 0) "$heard of ${g.clips.size} had speech" else (g.clips.firstOrNull()?.why ?: "no speech found"))
            }
            val web = launch {
                if (plan.web.isEmpty()) return@launch
                set("web", "run", plan.web.joinToString(" · ").take(70))
                val results = plan.web.map { q -> async { within(14_000) { WebSearch.search(q) }.orEmpty() } }.awaitAll().flatten()
                    .distinctBy { it.url }
                    .filter { s -> host(s.url).let { h -> h.isNotBlank() && "youtube" !in h && "youtu.be" !in h && "reddit" !in h } }
                if (results.isEmpty()) { set("web", "fail", "no results"); set("read", "skip", "nothing to read"); return@launch }
                set("web", "ok", "${results.size} results")
                results.take(6).forEach { s -> g.pages += Page(s.title, s.url, s.snippet.take(500)) }
                if (plan.pages <= 0) return@launch
                set("read", "run", "0/${minOf(plan.pages, results.size)}")
                val toRead = results.filter { !it.url.contains("wikipedia.org/wiki/") || results.size <= plan.pages }.take(plan.pages)
                val n = AtomicInteger(0)
                val read = toRead.map { s ->
                    async {
                        val src = within(12_000) { LiveTools.readPage(s.url) }
                        set("read", "run", "${n.incrementAndGet()}/${toRead.size}")
                        src?.let { s.url to it.snippet.substringAfter("(read just now):\n") }
                    }
                }.awaitAll().filterNotNull()
                read.forEach { (url, text) ->
                    synchronized(g.pages) {
                        val i = g.pages.indexOfFirst { it.url == url }
                        if (i >= 0) g.pages[i] = Page(g.pages[i].title, url, text.take(3000))
                    }
                }
                set("read", if (read.isNotEmpty()) "ok" else "fail", if (read.isNotEmpty()) "${read.size} read in full" else "pages refused")
            }
            val rd = launch {
                if (!plan.useReddit) return@launch
                val q = plan.reddit.firstOrNull() ?: core(question)
                set("rd", "run", "Reddit: $q".take(80))
                val (found, why) = within(12_000) { Reddit.search(q, 12) } ?: (emptyList<Reddit.Post>() to "timed out")
                var threads = found.filter { it.comments >= 2 }.sortedByDescending { it.score + it.comments * 2 }.take(if (plan.depth == "deep") 4 else 3)
                if (threads.isEmpty()) {
                    // Reddit's JSON refused: find threads with web search, read them with the page reader.
                    set("rd", "run", "Reddit blocked, finding threads another way")
                    val links = within(14_000) { WebSearch.search("reddit $q") }.orEmpty().filter { "reddit.com/r/" in it.url && "/comments/" in it.url }.take(3)
                    threads = links.map { s ->
                        async {
                            within(12_000) { Reddit.thread(s.url) } ?: within(12_000) { LiveTools.readPage(s.url) }?.let { p ->
                                val sub = Regex("/r/([A-Za-z0-9_]+)").find(s.url)?.groupValues?.get(1).orEmpty()
                                // The reader gives the whole page: keep the post and the paragraphs that read like people talking.
                                val (body, said) = Reddit.fromReader(p.snippet.substringAfter("(read just now):\n"))
                                if (body.isBlank() && said.isEmpty()) null
                                else Reddit.Post(sub, Reddit.cleanTitle(s.title.removePrefix("Page · ")), s.url, 0, 0, body.take(1200), via = "reader", top = said)
                            }
                        }
                    }.awaitAll().filterNotNull()
                    if (threads.isEmpty()) { set("rd", "fail", why); return@launch }
                    g.posts += threads
                } else {
                    val withComments = threads.map { p -> async { p.copy(top = within(11_000) { Reddit.comments(p.url, 8) }.orEmpty()) } }.awaitAll()
                    g.posts += withComments
                }
                val c = g.posts.sumOf { it.top.size }
                set("rd", "ok", "${g.posts.size} threads" + if (c > 0) " · $c top comments" else "")
            }
            joinAll(yt, web, rd)
        }
        synchronized(steps) { steps.values.filter { it.state == "run" || it.state == "wait" }.map { it.id } }
            .filter { it != "check" && it != "write" }
            .forEach { id -> set(id, "skip", "time limit") }
        g
    }

    /** Words that say what the question is about (question + the planned YouTube searches). Pure. */
    fun topicTerms(question: String, yt: List<String>): Set<String> = Knowledge.terms(question + " " + yt.joinToString(" "))

    /** A video is on topic when its title or channel shares a real word with the question ("#groupchat" counts). Pure. */
    fun relevantVideo(v: YouTube.Video, terms: Set<String>): Boolean {
        if (terms.isEmpty()) return true
        val low = (v.title + " " + v.channel).lowercase()
        val squashed = low.replace(Regex("[^a-z0-9]"), "")
        return terms.any { t -> t.length >= 4 && (low.contains(t) || squashed.contains(t)) }
    }

    /** "2 proven · 1 mixed · 1 backfires" for the cross-check step (only the counts that aren't zero). Pure. */
    fun verdictLine(v: List<Verdict>): String {
        val parts = listOf("proven", "mixed", "backfires").mapNotNull { k -> v.count { it.verdict == k }.takeIf { it > 0 }?.let { "$it $k" } }
        return if (parts.isEmpty()) "${v.size} claim" + (if (v.size == 1) "" else "s") + " checked, none proven" else parts.joinToString(" · ")
    }

    // ------------------------------------------------------------------ for the AI

    private fun views(v: String): String = v.replace(" views", "").trim()

    /** Cards (what the chat shows) from what was gathered. Pure. */
    fun cards(g: Gathered, question: String): Triple<List<VideoCard>, List<PostCard>, List<PageCard>> {
        val videos = g.clips.toList().map { c ->
            val km = YouTube.keyMoment(c.lines, question)
            VideoCard(
                c.video.id, c.video.title, c.video.channel, c.video.seconds, views(c.video.views), c.video.short,
                c.lines.isNotEmpty(), km?.first ?: -1, km?.second.orEmpty(), if (c.lines.isEmpty()) c.why else "ok"
            )
        }
        val posts = g.posts.toList().map { p ->
            val best = p.top.maxByOrNull { it.score }
            PostCard(p.sub, Reddit.cleanTitle(p.title), p.url, p.score, p.comments, Reddit.quote(best?.text ?: p.body).take(280), best?.score ?: 0)
        }
        val pages = g.pages.toList().map { PageCard(it.title.removePrefix("Page · ").take(90), it.url, host(it.url)) }
        return Triple(videos, posts, pages)
    }

    /**
     * Everything found, numbered [V1] [R1] [W1] for citations, inside [budget] characters. Transcript lines keep their
     * time (m:ss) so the answer can point at the exact moment. Videos without speech are marked so the AI knows it only
     * has their title. Pure.
     */
    fun contextBlock(question: String, g: Gathered, budget: Int = 13_000): String {
        val sb = StringBuilder()
        sb.append("RESEARCH FINDINGS (fetched just now from YouTube, the web and Reddit for: \"").append(question.take(200)).append("\")\n")
        val clips = g.clips.toList()
        val posts = g.posts.toList()
        val pages = g.pages.toList()
        val share = budget / maxOf(1, clips.size + posts.size + minOf(pages.size, 4))
        if (clips.isNotEmpty()) {
            sb.append("\nVIDEOS (YouTube):\n")
            clips.forEachIndexed { i, c ->
                val v = c.video
                sb.append("[V").append(i + 1).append("] \"").append(v.title).append("\"")
                if (v.channel.isNotBlank()) sb.append(" · ").append(v.channel)
                sb.append(" · ").append(if (v.short) "Short" else "video")
                if (v.seconds > 0) sb.append(" ").append(YouTube.clock(v.seconds))
                if (v.views.isNotBlank()) sb.append(" · ").append(views(v.views)).append(" views")
                if (c.lines.isEmpty()) {
                    sb.append(" · NO TRANSCRIPT (").append(c.why).append("): you only know its title")
                    if (c.description.isNotBlank()) sb.append("; description: ").append(c.description.replace('\n', ' ').take(300))
                    sb.append("\n")
                } else {
                    sb.append(" · transcript:\n")
                    YouTube.pickLines(c.lines, question, (share * 1.4).toInt().coerceIn(500, 2600)).forEach { l ->
                        sb.append("  ").append(YouTube.clock((l.ms / 1000).toInt())).append(" ").append(l.text).append("\n")
                    }
                }
            }
        }
        if (posts.isNotEmpty()) {
            sb.append("\nREAL PEOPLE (Reddit):\n")
            posts.forEachIndexed { i, p ->
                sb.append("[R").append(i + 1).append("] r/").append(p.sub).append(" · \"").append(p.title).append("\"")
                if (p.via == "json") sb.append(" · ").append(p.score).append(" upvotes · ").append(p.comments).append(" comments")
                sb.append("\n")
                if (p.body.isNotBlank()) sb.append("  Post: ").append(p.body.take(if (p.via == "reader") share.coerceIn(400, 1800) else 450)).append("\n")
                var used = 0
                for (c in p.top) {
                    if (used > share) break
                    val line = "  ▲${c.score}: ${c.text.take(380)}\n"
                    sb.append(line); used += line.length
                }
            }
        }
        if (pages.isNotEmpty()) {
            sb.append("\nWEB:\n")
            pages.take(6).forEachIndexed { i, p ->
                sb.append("[W").append(i + 1).append("] ").append(p.title.removePrefix("Page · ").take(90)).append(" (").append(host(p.url)).append("): ")
                    .append(p.text.replace('\n', ' ').take(if (i < 4) share.coerceIn(300, 1500) else 220)).append("\n")
            }
        }
        if (clips.isEmpty() && posts.isEmpty() && pages.isEmpty()) sb.append("\nNothing could be fetched (offline or every source refused). Say so in one line, then answer from your own knowledge.\n")
        return sb.toString().take(budget + 600)
    }

    /** The cross-check call: claims from videos/web against what real people report. JSON only. */
    fun verifyPrompt(question: String, context: String): List<ChatEngine.Msg> = listOf(
        ChatEngine.Msg(
            "system",
            "You are a strict fact-checker. From the findings, list the distinct techniques/claims that answer the question and judge each by " +
                "EVIDENCE: real users (Reddit) confirming it worked beats a video saying so; several independent sources beat one; " +
                "users saying it backfired beats hype. Output ONLY JSON: {\"items\":[{\"name\":\"short name\",\"verdict\":\"proven|mixed|backfires|unverified\"," +
                "\"why\":\"one sentence with the evidence\",\"refs\":[\"V1\",\"R2\"]}],\"best\":\"the single best move and why (one sentence)\"," +
                "\"caution\":\"the main risk or myth (one sentence)\"}. Max 7 items, best first. Never invent sources or refs."
        ),
        ChatEngine.Msg("user", "Question: ${question.take(600)}\n\n${context.take(10_000)}")
    )

    data class Verdict(val name: String, val verdict: String, val why: String, val refs: List<String>)

    /** The cross-check JSON → verdicts (+ best, caution). Unknown verdicts become "unverified". Pure. */
    fun parseVerify(raw: String?): Triple<List<Verdict>, String, String>? {
        val o = firstJson(raw) ?: return null
        val items = o.optJSONArray("items") ?: return null
        val list = (0 until items.length()).mapNotNull { items.optJSONObject(it) }.mapNotNull { j ->
            val name = j.optString("name").trim().take(80)
            if (name.isBlank()) null
            else Verdict(
                name, j.optString("verdict").lowercase().takeIf { it in setOf("proven", "mixed", "backfires", "unverified") } ?: "unverified",
                j.optString("why").trim().take(240), strings(j.optJSONArray("refs")).filter { Regex("^[VRW]\\d{1,2}$").matches(it) }.take(4)
            )
        }.take(7)
        if (list.isEmpty()) return null
        return Triple(list, o.optString("best").trim().take(300), o.optString("caution").trim().take(300))
    }

    fun badge(verdict: String): String = when (verdict) {
        "proven" -> "✅"
        "mixed" -> "⚠️"
        "backfires" -> "❌"
        else -> "❔"
    }

    /** The cross-check result as a block for the answering AI. Pure. */
    fun verifyBlock(v: Triple<List<Verdict>, String, String>?): String {
        if (v == null) return "CROSS-CHECK: not done separately. Do it yourself while writing: trust what real users confirm over what videos claim."
        val sb = StringBuilder("CROSS-CHECK (done before writing; follow it):\n")
        v.first.forEach { sb.append(badge(it.verdict)).append(" ").append(it.name).append(" — ").append(it.why).append(if (it.refs.isNotEmpty()) " [${it.refs.joinToString("] [")}]" else "").append("\n") }
        if (v.second.isNotBlank()) sb.append("Best move: ").append(v.second).append("\n")
        if (v.third.isNotBlank()) sb.append("Caution: ").append(v.third).append("\n")
        return sb.toString()
    }

    /** How to present the answer (the layout the plan chose). Pure. */
    fun writerRules(plan: Plan): String {
        val sections = plan.sections.ifEmpty { defaultSections(plan.layout) }
        val common = "RESEARCH MODE: you just researched this for the user. Base the answer on the findings and the cross-check above, plus your own expertise. " +
            "Cite inline right after the claim: [V2 0:41] = video 2 at that moment (use the time of the transcript line you used), [R1] = Reddit thread 1, " +
            "[W3] = web page 3. Never invent a quote, a timestamp, a source or what a video says; a video marked NO TRANSCRIPT can only be cited by its title. " +
            "Mark techniques with ✅ (real users confirm it works), ⚠️ (works sometimes / depends) or ❌ (backfires), as the cross-check says. " +
            "Ready-to-send messages or scripts go on their own line starting with > (one per line). No preamble about researching, no list of sources at the end " +
            "(the app shows the videos, threads and pages as cards). Keep your persona's voice." +
            (if (plan.angle.isNotBlank()) " The answer must deliver: ${plan.angle}." else "")
        return if (plan.layout == "deck") {
            "$common\nLAYOUT = SWIPE DECK. First line: the verdict in bold, max 22 words. Then 4-7 slides; each slide starts with a line " +
                "\"## <emoji> <title, max 6 words>\", then 40-110 words (a short list is fine), then its citations. Slide order: ${sections.joinToString(" → ")}. " +
                "No text after the last slide."
        } else {
            "$common\nLAYOUT = BRIEFING. Start with \"**Verdict:**\" and 1-2 sentences. Then these sections as ## headings, in order: ${sections.joinToString(" → ")}. " +
                "Rank techniques best first, each with its badge, one line of why and its citations. Tight, skimmable, no filler."
        }
    }

    // ------------------------------------------------------------------ display helpers (pure)

    private val refRx = Regex("\\[([VRW])(\\d{1,2})(?:[ ,@]+(?:at\\s+)?(\\d{1,2}:\\d{2}(?::\\d{2})?))?\\]")
    private val oneRef = "[VRW]\\d{1,2}(?:[ ,@]+(?:at\\s+)?\\d{1,2}:\\d{2}(?::\\d{2})?)?"
    private val groupRx = Regex("\\[($oneRef(?:\\s*[;,]\\s*$oneRef)+)\\]")
    private val oneRefRx = Regex(oneRef)

    /** "[V1, R2]" → "[V1] [R2]" so every citation becomes its own chip. Pure. */
    fun splitRefs(text: String): String =
        groupRx.replace(text) { m -> oneRefRx.findAll(m.groupValues[1]).joinToString(" ") { "[${it.value.trim()}]" } }

    /**
     * Turns citations into tappable links for the chat: [V2 0:41] → [▶ 0:41](video at 41 s), [R1] → [👥 r/sub](thread),
     * [W3] → [🌐 site](page). Unknown refs stay as they are. Pure.
     */
    fun linkRefs(text: String, s: State?): String {
        if (s == null) return text
        return refRx.replace(splitRefs(text)) { m ->
            val kind = m.groupValues[1]
            val n = m.groupValues[2].toInt()
            val time = m.groupValues[3]
            when (kind) {
                "V" -> {
                    val v = s.videos.getOrNull(n - 1) ?: return@replace m.value
                    val at = if (time.isNotBlank()) YouTube.parseDuration(time) else -1
                    "[▶ ${if (time.isNotBlank()) time else "V$n"}](${v.video.url(at)})"
                }
                "R" -> s.posts.getOrNull(n - 1)?.let { "[👥 r/${it.sub}](${it.url})" } ?: m.value
                else -> s.pages.getOrNull(n - 1)?.let { "[🌐 ${it.host.ifBlank { "page" }}](${it.url})" } ?: m.value
            }
        }
    }

    /** Citations removed (for reading aloud and copying as plain text). Pure. */
    fun stripRefs(text: String): String = refRx.replace(splitRefs(text), "").replace(Regex("[ \\t]+([.,;:!?])"), "$1").replace(Regex("[ \\t]{2,}"), " ")

    /** Deck text → (verdict / intro, slides). Fewer than 2 slides = not a deck. Pure. */
    fun slides(text: String): Pair<String, List<String>> {
        val parts = Regex("(?m)^(?=## )").split(text)
        val intro = parts.firstOrNull()?.takeIf { !it.startsWith("## ") }.orEmpty().trim()
        val slides = parts.filter { it.startsWith("## ") }.map { it.trim() }.filter { it.length > 5 }
        return intro to slides
    }

    /** A short note kept with the reply in later turns, so follow-ups know what was researched. Pure. */
    fun historyNote(s: State?): String {
        if (s == null || s.stage != "done") return ""
        val v = s.videos.mapIndexed { i, c -> "V${i + 1} \"${c.title.take(60)}\"" }
        val r = s.posts.mapIndexed { i, p -> "R${i + 1} r/${p.sub} \"${p.title.take(60)}\"" }
        val w = s.pages.take(4).mapIndexed { i, p -> "W${i + 1} ${p.host}" }
        val all = (v + r + w)
        return if (all.isEmpty()) "" else "\n\n[Researched for this reply: ${all.joinToString("; ")}]"
    }
}
