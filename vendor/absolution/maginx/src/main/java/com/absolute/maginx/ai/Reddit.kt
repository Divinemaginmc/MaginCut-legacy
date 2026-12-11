package com.absolute.maginx.ai

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * What real people say: Reddit threads and their top comments, read from the phone (Reddit's public JSON, no key).
 * Reddit blocks some networks: www, old and api hosts are tried in turn, and the caller falls back to finding the
 * threads with web search and reading them with the page reader. Nothing is ever made up when all of that fails.
 */
object Reddit {
    data class Comment(val score: Int, val text: String)

    data class Post(
        val sub: String,
        val title: String,
        val url: String,
        val score: Int,
        val comments: Int,
        val body: String,
        val top: List<Comment> = emptyList(),
        /** "json" (Reddit itself) or "reader" (text of the page, no scores). */
        val via: String = "json"
    )

    private const val UA = "android:com.absolute.maginx:v1.17 (by /u/maginx_app)"
    private val hosts = listOf("https://www.reddit.com", "https://old.reddit.com", "https://api.reddit.com")

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): Pair<Int, String?> = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "application/json").build()
        http.newCall(req).execute().use { r -> r.code to r.body?.string() }
    }.getOrElse { -1 to null }

    private fun clean(s: String): String = s
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&#x200B;", "").replace("&quot;", "\"")
        .replace(Regex("\\[([^\\]]+)\\]\\((https?://[^)\\s]+)\\)"), "$1")
        .replace(Regex("\\s+"), " ").trim()

    /** Threads of a search listing (Reddit's JSON), NSFW and removed ones skipped. Pure. */
    fun parseListing(json: String?): List<Post> {
        val kids = runCatching { JSONObject(json ?: return emptyList()).optJSONObject("data")?.optJSONArray("children") }.getOrNull() ?: return emptyList()
        return (0 until kids.length()).mapNotNull { i ->
            val d = kids.optJSONObject(i)?.optJSONObject("data") ?: return@mapNotNull null
            if (d.optBoolean("over_18") || d.optString("removed_by_category").isNotBlank()) return@mapNotNull null
            val link = d.optString("permalink")
            val title = clean(d.optString("title"))
            if (!link.startsWith("/r/") || title.isBlank()) return@mapNotNull null
            Post(
                d.optString("subreddit"), title, "https://www.reddit.com$link", d.optInt("score"), d.optInt("num_comments"),
                clean(d.optString("selftext")).take(900)
            )
        }
    }

    /** Top-level comments of a thread page (Reddit's JSON: [post listing, comment listing]), best first. Pure. */
    fun parseComments(json: String?, max: Int = 8): List<Comment> {
        val arr = runCatching { JSONArray(json ?: return emptyList()) }.getOrNull() ?: return emptyList()
        val kids = arr.optJSONObject(1)?.optJSONObject("data")?.optJSONArray("children") ?: return emptyList()
        val out = ArrayList<Comment>()
        for (i in 0 until kids.length()) {
            val k = kids.optJSONObject(i) ?: continue
            if (k.optString("kind") != "t1") continue
            val d = k.optJSONObject("data") ?: continue
            val body = clean(d.optString("body"))
            val author = d.optString("author")
            if (body.length < 12 || body == "[deleted]" || body == "[removed]" || d.optBoolean("stickied") || author == "AutoModerator") continue
            out += Comment(d.optInt("score"), body.take(600))
        }
        return out.sortedByDescending { it.score }.take(max)
    }

    /** Searches Reddit; returns threads and how it went ("ok", or the status codes when every host refused). */
    fun search(query: String, max: Int = 10): Pair<List<Post>, String> {
        val codes = ArrayList<String>()
        for (h in hosts) {
            val url = if (h.contains("api.")) "$h/search?q=${enc(query)}&sort=relevance&t=all&limit=15&raw_json=1"
            else "$h/search.json?q=${enc(query)}&sort=relevance&t=all&limit=15&raw_json=1"
            val (c, body) = get(url)
            codes += "${h.substringAfter("//").substringBefore('.')} $c"
            if (c == 200 && body != null && body.trimStart().startsWith("{")) {
                val posts = parseListing(body)
                if (posts.isNotEmpty()) return posts.take(max) to "ok"
                return emptyList<Post>() to "no threads"
            }
        }
        return emptyList<Post>() to "Reddit refused (${codes.joinToString(", ")})"
    }

    /** The JSON address of a thread link, or null if it isn't a Reddit thread. Pure. */
    fun threadJsonUrl(url: String, host: String = "https://www.reddit.com"): String? {
        val m = Regex("reddit\\.com(/r/[A-Za-z0-9_]+/comments/[a-z0-9]+(?:/[^?#\\s]*)?)").find(url) ?: return null
        return host + m.groupValues[1].trimEnd('/') + ".json?limit=20&depth=1&sort=top&raw_json=1"
    }

    /** Top comments of one thread (tries each host). */
    fun comments(url: String, max: Int = 8): List<Comment> {
        for (h in hosts) {
            val u = threadJsonUrl(url, h) ?: return emptyList()
            val (c, body) = get(u)
            if (c == 200 && body != null && body.trimStart().startsWith("[")) return parseComments(body, max)
        }
        return emptyList()
    }

    /** One thread (post + top comments) from a link, for threads found by web search. */
    fun thread(url: String, max: Int = 8): Post? {
        for (h in hosts) {
            val u = threadJsonUrl(url, h) ?: return null
            val (c, body) = get(u)
            if (c != 200 || body == null || !body.trimStart().startsWith("[")) continue
            val first = runCatching { JSONArray(body).optJSONObject(0)?.toString() }.getOrNull()
            val post = parseListing(first).firstOrNull() ?: return null
            return post.copy(top = parseComments(body, max))
        }
        return null
    }

    // ------------------------------------------------------------------ threads read with the page reader (Reddit's JSON refused)

    /** "I found out… - Reddit" / "… : r/Advice" / "r/Advice on Reddit: …" → the real title. Pure. */
    fun cleanTitle(t: String): String = t.trim()
        .replace(Regex("^r/[A-Za-z0-9_]+ on Reddit:\\s*", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*[:|-]\\s*r/[A-Za-z0-9_]+\\s*$", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*[-|:]\\s*Reddit\\s*$", RegexOption.IGNORE_CASE), "")
        .trim()

    private val navWords = Regex(
        "(?i)(skip to (main )?content|log ?in|sign ?up|open menu|get the app|reddit, inc|user agreement|privacy policy|content policy|" +
            "sort by|comments? sorted|view all comments|more replies|continue this thread|promoted|advertis|members online|" +
            "go to [a-z]|back to top|community info|moderators|cookies|join the conversation|archived post|new comments cannot)"
    )
    private val mdLink = Regex("!?\\[([^\\]\\n]*)\\]\\([^)\\s]*\\)")

    /** One reader paragraph as plain words, or null when it is navigation / buttons / link lists. Pure. */
    private fun paragraph(raw: String): String? {
        val t = raw.lines().joinToString(" ") { it.trim().trimStart('>', '*', '-', '#', ' ') }
            .replace(mdLink) { m -> m.groupValues[1] }
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("\\s+"), " ").trim()
        if (t.length < 50 || navWords.containsMatchIn(t)) return null
        if (Regex("^(Title|URL Source|Published Time|Markdown Content|Warning):", RegexOption.IGNORE_CASE).containsMatchIn(t)) return null
        val letters = t.count { it.isLetter() }
        if (letters < t.length * 0.6) return null
        // Mostly "points · 3 hours ago · Reply"-style metadata.
        if (Regex("(?i)(?<![a-z])(points?|upvotes?|ago|reply|share|award)(?![a-z])").findAll(t).count() >= 4 && t.length < 160) return null
        return t
    }

    /** A thread page read by the reader → (post text, comments without scores), best effort. Pure. */
    fun fromReader(text: String, max: Int = 6): Pair<String, List<Comment>> {
        val paras = text.split(Regex("\\n\\s*\\n")).mapNotNull { paragraph(it) }.distinct()
        if (paras.isEmpty()) return "" to emptyList()
        return paras.first().take(1200) to paras.drop(1).take(max).map { Comment(0, it.take(600)) }
    }

    /** A quote for the card: never a leftover reader header, trimmed at a word. Pure. */
    fun quote(t: String): String {
        val clean = t.lines().filterNot { Regex("^\\s*(Title|URL Source|Published Time|Markdown Content|Warning):", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            .joinToString(" ").replace(mdLink) { m -> m.groupValues[1] }.replace(Regex("https?://\\S+"), "").replace(Regex("\\s+"), " ").trim()
        return if (clean.length <= 280) clean else clean.take(280).substringBeforeLast(' ') + "…"
    }
}
