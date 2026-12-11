package com.absolute.maginx.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * YouTube straight from the phone (no key, no server, so YouTube sees a normal phone, not a data centre):
 * search (Shorts first), video details and transcripts.
 *
 * Transcripts use the route of the maintained youtube-transcript-api (v1.2.6, Dec 2026): Innertube "player" with the
 * ANDROID client, then the caption track as timed-text XML. Backups: the watch page's API key with the same call, then
 * the watch page's transcript panel. Any step can fail (bot check, no captions, age limit, a token YouTube wants):
 * callers always get the reason, never an invented transcript.
 */
object YouTube {
    data class Video(
        val id: String,
        val title: String,
        val channel: String = "",
        /** Length in seconds, 0 = unknown. */
        val seconds: Int = 0,
        val views: String = "",
        val short: Boolean = false,
        val published: String = ""
    ) {
        val thumb: String get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

        /** In-app link; [at] seconds jumps to that moment (Shorts open as a normal video then, Shorts can't seek). */
        fun url(at: Int = -1): String = when {
            at > 0 -> "https://m.youtube.com/watch?v=$id&t=${at}s"
            short -> "https://m.youtube.com/shorts/$id"
            else -> "https://m.youtube.com/watch?v=$id"
        }
    }

    data class Line(val ms: Long, val text: String)

    data class Transcript(val lines: List<Line>, val lang: String, val auto: Boolean, val via: String)

    data class Details(val title: String, val channel: String, val seconds: Int, val description: String, val views: String)

    /** One transcript attempt: [why] says what happened ("ok", "no captions", "YouTube bot check"...). */
    data class Fetch(val transcript: Transcript?, val details: Details?, val why: String)

    data class Track(val baseUrl: String, val lang: String, val auto: Boolean, val translatable: Boolean)

    private const val WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val WEB_VERSION = "2.20251204.01.00"
    /** Search filters (YouTube's own \"sp\" values): type = Shorts, type = Video. */
    const val SP_SHORTS = "EgIQCQ%3D%3D"
    const val SP_VIDEOS = "EgIQAQ%3D%3D"

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(14, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json".toMediaType()

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** Skips the EU cookie wall (harmless elsewhere). */
    private const val COOKIES = "CONSENT=YES+cb; SOCS=CAI"

    private fun get(url: String, ua: String? = WEB_UA, cap: Long = 3_000_000): Pair<Int, String?> = runCatching {
        val b = Request.Builder().url(url).header("Accept-Language", "en-US,en;q=0.9")
        if (ua != null) b.header("User-Agent", ua)
        if (url.contains("youtube.com")) b.header("Cookie", COOKIES)
        http.newCall(b.build()).execute().use { r ->
            val src = r.body?.source()
            val body = if (src == null) null else {
                src.request(cap)
                src.buffer.readUtf8(minOf(src.buffer.size, cap))
            }
            r.code to body
        }
    }.getOrElse { -1 to null }

    private fun post(url: String, body: JSONObject, ua: String? = null): Pair<Int, String?> = runCatching {
        val b = Request.Builder().url(url).post(body.toString().toRequestBody(jsonType))
            .header("Content-Type", "application/json").header("Accept-Language", "en-US,en;q=0.9").header("Cookie", COOKIES)
        if (ua != null) b.header("User-Agent", ua)
        http.newCall(b.build()).execute().use { r -> r.code to r.body?.string() }
    }.getOrElse { -1 to null }

    private fun webContext(): JSONObject = JSONObject().put(
        "client", JSONObject().put("clientName", "WEB").put("clientVersion", WEB_VERSION).put("hl", "en").put("gl", "US")
    )

    // ------------------------------------------------------------------ ids and text helpers (pure)

    private val idRx = Regex("(?:[?&]v=|youtu\\.be/|/shorts/|/embed/|/live/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])")

    /** The 11-character video id of any YouTube link (watch, youtu.be, shorts, embed, live), else null. */
    fun videoId(url: String): String? =
        if (!url.contains("youtu")) null else idRx.find(url)?.groupValues?.get(1)

    /** "1:02:03" / "0:45" -> seconds; 0 when it isn't a duration. */
    fun parseDuration(s: String): Int {
        val parts = s.trim().split(':')
        if (parts.size !in 2..3 || parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return 0
        return parts.fold(0) { acc, p -> acc * 60 + p.toInt() }
    }

    /** "m:ss" (or "h:mm:ss") for a moment in a video. */
    fun clock(sec: Int): String {
        val s = sec.coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** YouTube's text objects: {simpleText}, {runs:[{text}]} or {content}. */
    private fun text(o: Any?): String = when (o) {
        is JSONObject -> when {
            o.has("simpleText") -> o.optString("simpleText")
            o.has("runs") -> o.optJSONArray("runs")?.let { r -> (0 until r.length()).joinToString("") { r.optJSONObject(it)?.optString("text").orEmpty() } }.orEmpty()
            o.has("content") -> o.optString("content")
            else -> ""
        }
        is String -> o
        else -> ""
    }.trim()

    private fun path(o: JSONObject?, vararg keys: String): Any? {
        var cur: Any? = o
        for (k in keys) cur = (cur as? JSONObject)?.opt(k) ?: return null
        return cur
    }

    /** Calls [f] on every JSON object in the tree, depth-first in document order. */
    private fun walk(node: Any?, depth: Int = 0, f: (JSONObject) -> Unit) {
        if (depth > 80) return
        when (node) {
            is JSONObject -> {
                f(node)
                val keys = node.keys()
                while (keys.hasNext()) walk(node.opt(keys.next()), depth + 1, f)
            }
            is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i), depth + 1, f)
        }
    }

    // ------------------------------------------------------------------ search

    /** Video entries of a search response (Innertube JSON or the page's ytInitialData), in order, no duplicates. Pure. */
    fun parseSearch(root: JSONObject): List<Video> {
        val out = LinkedHashMap<String, Video>()
        walk(root) { o ->
            o.optJSONObject("videoRenderer")?.let { v ->
                val id = v.optString("videoId")
                if (id.length == 11 && id !in out) {
                    val url = path(v, "navigationEndpoint", "commandMetadata", "webCommandMetadata", "url") as? String ?: ""
                    out[id] = Video(
                        id, text(v.opt("title")),
                        text(v.opt("ownerText")).ifBlank { text(v.opt("shortBylineText")) }.ifBlank { text(v.opt("longBylineText")) },
                        parseDuration(text(v.opt("lengthText"))),
                        text(v.opt("shortViewCountText")).ifBlank { text(v.opt("viewCountText")) },
                        url.startsWith("/shorts/"), text(v.opt("publishedTimeText"))
                    )
                }
            }
            o.optJSONObject("reelItemRenderer")?.let { v ->
                val id = v.optString("videoId")
                if (id.length == 11 && id !in out) out[id] = Video(id, text(v.opt("headline")), views = text(v.opt("viewCountText")), short = true)
            }
            o.optJSONObject("shortsLockupViewModel")?.let { v ->
                val id = (path(v, "onTap", "innertubeCommand", "reelWatchEndpoint", "videoId") as? String)
                    ?: v.optString("entityId").removePrefix("shorts-shelf-item-")
                val title = text(path(v, "overlayMetadata", "primaryText")).ifBlank { v.optString("accessibilityText").substringBefore(",").trim() }
                if (id.length == 11 && id !in out && title.isNotBlank()) {
                    out[id] = Video(id, title, views = text(path(v, "overlayMetadata", "secondaryText")), short = true)
                }
            }
            o.optJSONObject("lockupViewModel")?.let { v ->
                if (v.optString("contentType") == "LOCKUP_CONTENT_TYPE_VIDEO") {
                    val id = v.optString("contentId")
                    val meta = path(v, "metadata", "lockupMetadataViewModel") as? JSONObject
                    val title = text(meta?.opt("title"))
                    if (id.length == 11 && id !in out && title.isNotBlank()) {
                        var dur = 0
                        var channel = ""
                        walk(v.opt("contentImage")) { b -> if (dur == 0) dur = parseDuration(b.optString("text")) }
                        walk(meta?.opt("metadata")) { m ->
                            if (channel.isEmpty() && m.has("metadataParts")) channel = m.optJSONArray("metadataParts")?.optJSONObject(0)?.let { text(it.opt("text")) }.orEmpty()
                        }
                        out[id] = Video(id, title, channel, dur)
                    }
                }
            }
        }
        return out.values.filter { it.title.isNotBlank() }
    }

    /** The JSON object that starts at the first '{' at or after [from] (string-aware brace matching). Pure. */
    fun objectAt(s: String, from: Int): String? {
        val start = s.indexOf('{', from).takeIf { it >= 0 } ?: return null
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until s.length) {
            val c = s[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return s.substring(start, i + 1) }
            }
        }
        return null
    }

    /** ytInitialData of a YouTube HTML page, or null. Pure. */
    fun initialData(html: String?): JSONObject? {
        if (html == null) return null
        val at = listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData = ").map { html.indexOf(it) }.firstOrNull { it >= 0 } ?: return null
        return objectAt(html, at)?.let { runCatching { JSONObject(it) }.getOrNull() }
    }

    /**
     * Searches YouTube: [shorts] = the Shorts filter, else normal videos. Innertube JSON first, the results page as
     * backup. Returns the videos and how it went (for the progress line and the CI probe).
     */
    fun search(query: String, shorts: Boolean, max: Int = 8): Pair<List<Video>, String> {
        val body = JSONObject().put("context", webContext()).put("query", query).put("params", if (shorts) "EgIQCQ==" else "EgIQAQ==")
        val (c1, t1) = post("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", body, WEB_UA)
        if (c1 == 200 && t1 != null) {
            val v = runCatching { parseSearch(JSONObject(t1)) }.getOrDefault(emptyList())
            if (v.isNotEmpty()) return order(v, shorts).take(max) to "innertube"
        }
        val (c2, html) = get("https://www.youtube.com/results?search_query=${enc(query)}&sp=${if (shorts) SP_SHORTS else SP_VIDEOS}&hl=en&gl=US")
        val v2 = initialData(html)?.let { runCatching { parseSearch(it) }.getOrDefault(emptyList()) }.orEmpty()
        if (v2.isNotEmpty()) return order(v2, shorts).take(max) to "page"
        val why = if (html?.contains("g-recaptcha") == true) "YouTube bot check" else "search failed (api $c1, page $c2)"
        return emptyList<Video>() to why
    }

    /** Shorts search: real Shorts first. */
    private fun order(v: List<Video>, shorts: Boolean): List<Video> =
        if (!shorts) v.filter { !it.short } + v.filter { it.short } else v.filter { it.short } + v.filter { !it.short }

    // ------------------------------------------------------------------ transcripts

    /** Caption tracks of a player response. Pure. */
    fun tracksOf(player: JSONObject?): List<Track> {
        val arr = path(player, "captions", "playerCaptionsTracklistRenderer", "captionTracks") as? JSONArray ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val t = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = t.optString("baseUrl")
            if (!url.startsWith("http")) null
            else Track(url, t.optString("languageCode"), t.optString("kind") == "asr", t.optBoolean("isTranslatable", false))
        }
    }

    /** Best track for [lang]: written captions, then auto captions, then a translation, then anything. Pure. */
    fun pickTrack(tracks: List<Track>, lang: String = "en"): Pair<Track, Boolean>? {
        tracks.firstOrNull { !it.auto && it.lang.startsWith(lang) }?.let { return it to false }
        tracks.firstOrNull { it.auto && it.lang.startsWith(lang) }?.let { return it to false }
        tracks.firstOrNull { it.translatable }?.let { return it to true }
        return tracks.firstOrNull()?.let { it to false }
    }

    fun detailsOf(player: JSONObject?): Details? {
        val d = player?.optJSONObject("videoDetails") ?: return null
        val title = d.optString("title")
        if (title.isBlank()) return null
        return Details(title, d.optString("author"), d.optString("lengthSeconds").toIntOrNull() ?: 0, d.optString("shortDescription"), d.optString("viewCount"))
    }

    private val entityRx = Regex("&(#\\d{1,6}|#x[0-9a-fA-F]{1,6}|amp|lt|gt|quot|apos|nbsp);")

    private fun unescape(s: String): String = entityRx.replace(s) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> " "
            else -> runCatching {
                val cp = if (e.startsWith("#x")) e.drop(2).toInt(16) else e.drop(1).toInt()
                String(Character.toChars(cp))
            }.getOrDefault("")
        }
    }

    private fun clean(s: String): String =
        unescape(unescape(s)).replace(Regex("<[^>]*>"), "").replace('\n', ' ').replace(Regex("\\s+"), " ").trim()

    private val noise = Regex("(?i)^\\[(music|applause|laughter|silence|__)\\]$")

    /** Timed text in any format YouTube sends: legacy XML (text start dur), srv3 (p t d) or json3. Pure. */
    fun parseTimedText(raw: String?): List<Line> {
        if (raw.isNullOrBlank()) return emptyList()
        val t = raw.trim()
        val out = ArrayList<Line>()
        if (t.startsWith("{")) {
            val events = runCatching { JSONObject(t).optJSONArray("events") }.getOrNull() ?: return emptyList()
            for (i in 0 until events.length()) {
                val e = events.optJSONObject(i) ?: continue
                val segs = e.optJSONArray("segs") ?: continue
                val s = (0 until segs.length()).joinToString("") { segs.optJSONObject(it)?.optString("utf8").orEmpty() }
                val c = clean(s)
                if (c.isNotEmpty() && !noise.matches(c)) out += Line(e.optLong("tStartMs"), c)
            }
            return out
        }
        Regex("(?s)<text(?=[\\s>])([^>]*)>(.*?)</text>").findAll(t).forEach { m ->
            val start = Regex("start=\"([0-9.]+)\"").find(m.groupValues[1])?.groupValues?.get(1)?.toDoubleOrNull() ?: return@forEach
            val c = clean(m.groupValues[2])
            if (c.isNotEmpty() && !noise.matches(c)) out += Line((start * 1000).toLong(), c)
        }
        if (out.isNotEmpty()) return out
        Regex("(?s)<p(?=[\\s>])([^>]*)>(.*?)</p>").findAll(t).forEach { m ->
            val start = Regex("(?<![a-z])t=\"(\\d+)\"").find(m.groupValues[1])?.groupValues?.get(1)?.toLongOrNull() ?: return@forEach
            val c = clean(m.groupValues[2])
            if (c.isNotEmpty() && !noise.matches(c)) out += Line(start, c)
        }
        return out
    }

    /** Lines of the watch page's transcript panel (get_transcript). Pure. */
    fun parsePanel(root: JSONObject?): List<Line> {
        val out = ArrayList<Line>()
        walk(root) { o ->
            o.optJSONObject("transcriptSegmentRenderer")?.let { s ->
                val c = clean(text(s.opt("snippet")))
                if (c.isNotEmpty() && !noise.matches(c)) out += Line(s.optString("startMs").toLongOrNull() ?: 0L, c)
            }
        }
        return out
    }

    private fun player(id: String, key: String?): JSONObject? {
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject().put("clientName", "ANDROID").put("clientVersion", "20.10.38")))
            .put("videoId", id)
        val (c, t) = post("https://www.youtube.com/youtubei/v1/player?prettyPrint=false" + (key?.let { "&key=$it" } ?: ""), body)
        return if (c == 200 && t != null) runCatching { JSONObject(t) }.getOrNull() else null
    }

    private fun playability(p: JSONObject?): String {
        val s = p?.optJSONObject("playabilityStatus") ?: return ""
        val status = s.optString("status")
        val reason = s.optString("reason")
        return when {
            status == "OK" || status.isBlank() -> ""
            reason.contains("bot", true) || reason.contains("Sign in to confirm", true) -> "YouTube bot check"
            reason.contains("age", true) -> "age-restricted"
            else -> reason.ifBlank { status.lowercase() }.take(60)
        }
    }

    /**
     * Transcript + details of one video. Never throws; [Fetch.why] = "ok" or the reason there is no transcript
     * (the caller then shows the video as "no speech found" and uses only its title).
     */
    fun fetch(id: String, lang: String = "en"): Fetch {
        val p1 = player(id, null)
        var details = detailsOf(p1)
        var tracks = tracksOf(p1)
        var why = playability(p1)
        var html: String? = null
        if (tracks.isEmpty()) {
            val (_, page) = get("https://www.youtube.com/watch?v=$id&hl=en")
            html = page
            if (page?.contains("class=\"g-recaptcha\"") == true) why = "YouTube bot check"
            val key = page?.let { Regex("\"INNERTUBE_API_KEY\":\\s*\"([a-zA-Z0-9_-]+)\"").find(it)?.groupValues?.get(1) }
            if (key != null) {
                val p2 = player(id, key)
                tracks = tracksOf(p2)
                if (details == null) details = detailsOf(p2)
                if (tracks.isEmpty()) why = playability(p2).ifBlank { why }
            }
        }
        val pick = pickTrack(tracks, lang)
        if (pick != null) {
            val (track, translate) = pick
            var url = track.baseUrl.replace("&fmt=srv3", "")
            if (!url.contains("&exp=xpe")) {
                if (translate) url += "&tlang=$lang"
                val (_, xml) = get(url, ua = null, cap = 1_500_000)
                val lines = parseTimedText(xml)
                if (lines.isNotEmpty()) return Fetch(Transcript(lines, if (translate) lang else track.lang, track.auto, "captions"), details, "ok")
                why = "captions came back empty"
            } else why = "captions need a YouTube token"
        }
        // Last try: the transcript panel from the watch page.
        val page = html ?: get("https://www.youtube.com/watch?v=$id&hl=en").second
        val params = page?.let { Regex("\"getTranscriptEndpoint\":\\{\"params\":\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        if (params != null) {
            val (c, t) = post(
                "https://www.youtube.com/youtubei/v1/get_transcript?prettyPrint=false",
                JSONObject().put("context", webContext()).put("params", params), WEB_UA
            )
            if (c == 200 && t != null) {
                val lines = parsePanel(runCatching { JSONObject(t) }.getOrNull())
                if (lines.isNotEmpty()) return Fetch(Transcript(lines, lang, true, "panel"), details, "ok")
            }
        }
        if (details == null && page != null) {
            val t = Regex("<meta name=\"title\" content=\"([^\"]*)\"").find(page)?.groupValues?.get(1)
            if (!t.isNullOrBlank()) details = Details(unescape(t), "", 0, "", "")
        }
        return Fetch(null, details, why.ifBlank { if (tracks.isEmpty()) "no captions (no speech or turned off)" else "captions unavailable" })
    }

    // ------------------------------------------------------------------ picking what matters (pure)

    /** Joins caption lines into ~[windowMs] chunks so a moment reads like a sentence, keeping the first start time. */
    fun merge(lines: List<Line>, windowMs: Long = 10_000): List<Line> {
        val out = ArrayList<Line>()
        var startMs = -1L
        val sb = StringBuilder()
        for (l in lines) {
            if (startMs < 0) startMs = l.ms
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(l.text)
            if (l.ms - startMs >= windowMs || sb.length > 260) {
                out += Line(startMs, sb.toString())
                sb.clear(); startMs = -1
            }
        }
        if (sb.isNotEmpty() && startMs >= 0) out += Line(startMs, sb.toString())
        return out
    }

    private fun score(text: String, terms: Set<String>): Int {
        if (terms.isEmpty()) return 0
        val got = Knowledge.terms(text)
        return terms.count { it in got }
    }

    /**
     * The transcript parts worth sending to the AI: everything when it fits [budget] (Shorts), else the opening plus the
     * chunks that match [query] best, in time order. Each line keeps its start time.
     */
    fun pickLines(lines: List<Line>, query: String, budget: Int): List<Line> {
        val chunks = merge(lines)
        if (chunks.sumOf { it.text.length + 8 } <= budget) return chunks
        val terms = Knowledge.terms(query)
        val ranked = chunks.indices.sortedWith(compareByDescending<Int> { score(chunks[it].text, terms) }.thenBy { it })
        val keep = sortedSetOf(0)
        var used = chunks[0].text.length + 8
        for (i in ranked) {
            if (i in keep) continue
            val cost = chunks[i].text.length + 8
            if (used + cost > budget) continue
            keep += i; used += cost
        }
        return keep.map { chunks[it] }
    }

    /** The single most relevant moment (start second + text) for a video card's "key moment". */
    fun keyMoment(lines: List<Line>, query: String): Pair<Int, String>? {
        val chunks = merge(lines)
        if (chunks.isEmpty()) return null
        val terms = Knowledge.terms(query)
        val best = chunks.withIndex().maxWithOrNull(compareBy<IndexedValue<Line>> { score(it.value.text, terms) }.thenByDescending { it.index })?.value ?: return null
        return (best.ms / 1000).toInt() to best.text.take(160)
    }
}
