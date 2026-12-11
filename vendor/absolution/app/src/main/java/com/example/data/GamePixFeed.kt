package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale

/** One game from the GamePix JSON feed. */
data class ArcadeGame(
    val id: String,
    val title: String,
    val namespace: String,
    val description: String,
    /** Raw GamePix category slug, e.g. "match-3" or "hyper-casual". */
    val category: String,
    /** `banner_image`: wide cover used for the card thumbnail. */
    val bannerImage: String,
    /** `image`: square icon, used when the banner is missing or fails to load. */
    val image: String,
    /** `url`: the GamePix embed URL that is played in the full-screen player. */
    val url: String,
    /** "portrait", "landscape" or "all". */
    val orientation: String = "all"
) {
    val categoryLabel: String get() = GamePixFeed.prettyCategory(category)

    /** Best available picture for cards / the loading cover. */
    val thumbnail: String get() = bannerImage.ifBlank { image }

    val host: String
        get() = runCatching { URI(url).host?.lowercase(Locale.US) }.getOrNull().orEmpty()
}

/** One page of the feed plus the info needed for "Load More Games". */
data class GamePixPage(
    val games: List<ArcadeGame>,
    /** `next_url` from the response, or null on the last page. */
    val nextUrl: String?,
    val page: Int?,
    val lastPage: Int?
)

object GamePixFeed {

    /** Our GamePix publisher id (property L2161 - absolution). Plays are credited to this sid. */
    const val SID = "L2161"

    /** First page of the GamePix feed, ordered by quality, 96 games per page. */
    const val FIRST_PAGE_URL = "https://feeds.gamepix.com/v2/json?order=quality&page=1&pagination=96&sid=$SID"

    private const val FEED_HOST = "feeds.gamepix.com"
    private const val PREFS = "arcade_gamepix"
    // Keyed by sid so a page cached under the old placeholder sid (=1) is never reused.
    private const val KEY_FIRST_PAGE = "first_page_json_$SID"

    /** The last successfully downloaded first page, so the Arcade opens instantly / offline. */
    fun cachedFirstPage(context: Context): GamePixPage? {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FIRST_PAGE, null) ?: return null
        return runCatching { parseFeed(raw) }.getOrNull()?.takeIf { it.games.isNotEmpty() }
    }

    /** Downloads and parses one feed page ([FIRST_PAGE_URL] or a `next_url`). */
    suspend fun fetchPage(context: Context, url: String, userAgent: String): Result<GamePixPage> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pageUrl = normalizeUrl(url)?.takeIf { isAllowedFeedUrl(it) }
                    ?: throw IOException("Not a GamePix feed URL: $url")
                val connection = (URI(pageUrl).toURL().openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", userAgent)
                }
                val body = try {
                    val code = connection.responseCode
                    if (code !in 200..299) throw IOException("GamePix returned HTTP $code")
                    connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally {
                    connection.disconnect()
                }
                val page = parseFeed(body)
                if (page.games.isEmpty()) throw IOException("GamePix returned no games")
                if ((pageNumber(pageUrl) ?: 1) == 1) {
                    context.applicationContext
                        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putString(KEY_FIRST_PAGE, body).apply()
                }
                page
            }
        }

    /**
     * Parses a GamePix feed response. The games array is read from `data.items` (falling back to a
     * top-level `items`, which is how the v2 JSON Feed currently ships it), and `next_url` likewise.
     */
    fun parseFeed(rawJson: String): GamePixPage {
        val root = JSONObject(rawJson)
        val data = root.optJSONObject("data")
        val items: JSONArray = data?.optJSONArray("items") ?: root.optJSONArray("items") ?: JSONArray()

        val games = ArrayList<ArcadeGame>(items.length())
        val seen = HashSet<String>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val url = normalizeUrl(item.clean("url")) ?: continue
            val namespace = item.clean("namespace")
            val id = item.clean("id").ifBlank { namespace.ifBlank { url } }
            if (!seen.add(id)) continue
            games += ArcadeGame(
                id = id,
                title = item.clean("title").ifBlank { "Untitled Game" },
                namespace = namespace,
                description = item.clean("description"),
                category = item.clean("category"),
                bannerImage = normalizeUrl(item.clean("banner_image")).orEmpty(),
                image = normalizeUrl(item.clean("image")).orEmpty(),
                url = url,
                orientation = item.clean("orientation").lowercase(Locale.US).ifBlank { "all" }
            )
        }

        fun field(key: String): String = data?.clean(key)?.takeIf { it.isNotEmpty() } ?: root.clean(key)

        val nextUrl = normalizeUrl(field("next_url"))?.takeIf { isAllowedFeedUrl(it) }
        val page = pageNumber(field("feed_url"))
        val lastPage = pageNumber(field("last_page_url"))
        // On the last page some feeds still echo a next_url pointing past the end; ignore it.
        val safeNext = if (page != null && lastPage != null && page >= lastPage) null else nextUrl
        return GamePixPage(games = games, nextUrl = safeNext, page = page, lastPage = lastPage)
    }

    /** Only https URLs on feeds.gamepix.com are ever requested. */
    fun isAllowedFeedUrl(url: String): Boolean = runCatching {
        val uri = URI(url)
        uri.scheme.equals("https", ignoreCase = true) && uri.host.equals(FEED_HOST, ignoreCase = true)
    }.getOrDefault(false)

    /** The `page` query parameter of a feed URL. */
    fun pageNumber(url: String?): Int? {
        if (url.isNullOrBlank()) return null
        val query = runCatching { URI(url.replace("&amp;", "&")).rawQuery }.getOrNull() ?: return null
        return query.split('&')
            .firstOrNull { it.startsWith("page=") }
            ?.substringAfter('=')
            ?.toIntOrNull()
    }

    /** "match-3" -> "Match 3", "hyper-casual" -> "Hyper Casual", "io" -> "IO". */
    fun prettyCategory(slug: String): String {
        val clean = slug.trim()
        if (clean.isEmpty()) return "Arcade"
        if (clean.length <= 2) return clean.uppercase(Locale.US)
        return clean.split('-', '_', ' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.US) } }
    }

    /** https-only URL normalisation (upgrades http:// and protocol-relative URLs, un-escapes &amp;). */
    fun normalizeUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.replace("&amp;", "&").orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
        return when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> null
        }
    }

    private fun JSONObject.clean(key: String): String =
        if (!has(key) || isNull(key)) "" else optString(key, "").trim()

    /**
     * Turns the WebView's default UA into the equivalent Chrome UA by removing the WebView-only
     * markers ("; wv", "Build/…", "Version/4.0"). Keeps the real Chrome version, so games see the
     * same browser they get in Chrome.
     */
    fun chromeLikeUserAgent(defaultUserAgent: String): String {
        if (!defaultUserAgent.contains("Chrome/")) return defaultUserAgent
        return defaultUserAgent
            .replace("; wv)", ")")
            .replace(Regex(" Build/[^;)]+"), "")
            .replace(Regex("\\s*Version/\\d+(\\.\\d+)*"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }
}
