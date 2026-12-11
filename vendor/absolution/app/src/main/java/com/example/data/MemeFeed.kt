package com.example.data

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * One meme image / GIF / sticker that can be sent to a chat.
 * [thumb] = small preview for the grid; [url] = the exact file that gets SENT (what you saw, at a
 * bubble-friendly size, on the provider's own stable media host). [aspect] = width / height.
 * [slug]/[kind] identify KLIPY items for the share trigger (KLIPY integration requirement).
 */
data class MemeItem(
    val url: String,
    val title: String,
    val source: String,
    val thumb: String? = null,
    val aspect: Float? = null,
    val slug: String? = null,
    val kind: String? = null
) {
    val isGif: Boolean get() = url.substringBefore('?').lowercase().endsWith(".gif")
    val gridUrl: String get() = thumb ?: url
}

/**
 * Picker tabs. Each tab shows ONE provider (KLIPY rule: its content stays in a dedicated grid, not
 * blended with other sources). If the main provider is down / rate-limited on the first page, the
 * tab switches to its backup provider for the whole session of that tab.
 */
enum class MemeCategory(val label: String) {
    TRENDING("GIFs"),
    MEMES("Memes"),
    REACTIONS("Reactions"),
    ANIME("Anime"),
    GAMING("Gaming"),
    STICKERS("Stickers"),
    CLASSICS("Classics"),
    GIPHY("GIPHY")
}

/**
 * ⚑ LANDMARK Media engine · meme/GIF feed (v-2:2, Reddit removed).
 * Sources: KLIPY (main, free key) → GIPHY (backup, free beta key) → Imgflip templates + Openverse
 * (no key). Requests come from the phone, media loads straight from the provider's media hosts
 * (no re-hosting), results keep the provider's order, and the picker shows "Search KLIPY" /
 * "Powered by GIPHY". Paging is per tab and per provider: "the end" only shows when the provider
 * itself says there is nothing more (never after a few empty or failed calls). Responses are cached
 * 30 min (memory + disk) because the free keys allow ~100 calls an hour.
 */
object MemeFeed {
    private const val TAG = "MemeFeed"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private const val CACHE_MS = 30 * 60_000L
    private const val PER_PAGE = 30
    /** Biggest GIF we send into a bubble; larger ones fall back to the next smaller rendition. */
    private const val MAX_SEND_BYTES = 2_500_000L

    /** Hosts whose media we load / send. Anything else is rejected (Core Net allowlist rule). */
    val MEDIA_HOSTS = setOf(
        "static.klipy.com", "static1.klipy.com", "static2.klipy.com",
        "media.giphy.com", "media0.giphy.com", "media1.giphy.com", "media2.giphy.com", "media3.giphy.com", "media4.giphy.com", "i.giphy.com",
        "i.imgflip.com", "api.openverse.org", "upload.wikimedia.org"
    )

    /** Shared turbo client: many parallel connections per media host. */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 20 })
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(com.example.core.net.NetGuard.interceptor(strict = false)) // KLIPY/GIPHY budgets
            .build()
    }

    private val klipyKey: String get() = runCatching { BuildConfig.KLIPY_API_KEY }.getOrDefault("").trim().takeUnless { it.endsWith("_DEFAULT_VALUE") }.orEmpty()
    private val giphyKey: String get() = runCatching { BuildConfig.GIPHY_API_KEY }.getOrDefault("").trim().takeUnless { it.endsWith("_DEFAULT_VALUE") }.orEmpty()

    @Volatile private var cacheDir: File? = null
    @Volatile private var customerId: String = ""
    private val memory = ConcurrentHashMap<MemeCategory, List<MemeItem>>()
    private val responseCache = ConcurrentHashMap<String, Pair<Long, String>>()

    /** Per-tab paging: which provider the tab uses now, its next page token, and whether it's done. */
    private data class Paging(var provider: String? = null, var next: Int = 0, var done: Boolean = false)
    private val paging = ConcurrentHashMap<MemeCategory, Paging>()

    fun attach(context: Context) {
        if (cacheDir == null) cacheDir = File(context.applicationContext.cacheDir, "meme_feed").apply { mkdirs() }
        if (customerId.isBlank()) {
            val prefs = context.applicationContext.getSharedPreferences("meme_feed", Context.MODE_PRIVATE)
            customerId = prefs.getString("cid", null) ?: UUID.randomUUID().toString().replace("-", "").also {
                prefs.edit().putString("cid", it).apply()
            }
        }
    }

    fun isDirectImage(url: String?): Boolean {
        if (url.isNullOrBlank() || !url.startsWith("https://")) return false
        val path = url.substringBefore('?').lowercase()
        return path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
            path.endsWith(".webp") || path.endsWith(".gif")
    }

    /** Which attribution the picker must show for a tab / search. */
    fun attributionFor(category: MemeCategory): String? = when (paging[category]?.provider ?: primaryOf(category)) {
        "klipy" -> "Search KLIPY"
        "giphy" -> "Powered by GIPHY"
        "imgflip" -> "Templates: Imgflip"
        "openverse" -> "Openverse (CC)"
        else -> null
    }

    /** True once the provider of [category] said there's nothing more (the only way "end" shows). */
    fun exhausted(category: MemeCategory): Boolean = paging[category]?.done == true

    // ------------------------------------------------------------------ HTTP + 30-min cache

    private fun cacheKey(url: String): String = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
        .joinToString("") { "%02x".format(it) }

    /** GET with a 30-minute memory+disk cache. Null = network/HTTP failure (NOT "no results"). */
    private fun get(url: String, cache: Boolean = true): String? {
        val now = System.currentTimeMillis()
        if (cache) {
            responseCache[url]?.let { (t, body) -> if (now - t < CACHE_MS) return body }
            val f = cacheDir?.let { File(it, "r_" + cacheKey(url)) }
            if (f != null && f.exists() && now - f.lastModified() < CACHE_MS) {
                runCatching { f.readText() }.getOrNull()?.let { responseCache[url] = f.lastModified() to it; return it }
            }
        }
        return runCatching {
            val request = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "application/json").build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.d(TAG, "HTTP ${response.code} for ${url.substringBefore('?').replace(klipyKey.ifBlank { "\u0000" }, "KEY")}")
                    return@use null
                }
                response.body?.string()
            }
        }.getOrNull()?.also { body ->
            if (cache) {
                responseCache[url] = now to body
                cacheDir?.let { runCatching { File(it, "r_" + cacheKey(url)).writeText(body) } }
            }
        }
    }

    // ------------------------------------------------------------------ instant on-screen cache

    /** Items already known for a tab (memory → disk). Shown the instant the picker opens. */
    fun cached(category: MemeCategory): List<MemeItem> {
        memory[category]?.let { if (it.isNotEmpty()) return it }
        val file = cacheDir?.let { File(it, "${category.name.lowercase()}_v2.json") } ?: return emptyList()
        if (!file.exists()) return emptyList()
        return runCatching { fromJson(JSONArray(file.readText())) }.getOrDefault(emptyList())
            .also { if (it.isNotEmpty()) memory[category] = it }
    }

    private fun remember(category: MemeCategory, items: List<MemeItem>) {
        if (items.isEmpty()) return
        memory[category] = items
        val file = cacheDir?.let { File(it, "${category.name.lowercase()}_v2.json") } ?: return
        runCatching { file.writeText(toJson(items.take(60)).toString()) }
    }

    private fun toJson(items: List<MemeItem>): JSONArray = JSONArray().apply {
        items.forEach { m ->
            put(JSONObject().apply {
                put("u", m.url); put("t", m.title); put("s", m.source)
                m.thumb?.let { put("th", it) }
                m.aspect?.let { put("a", it.toDouble()) }
                m.slug?.let { put("sl", it) }
                m.kind?.let { put("k", it) }
            })
        }
    }

    private fun fromJson(arr: JSONArray): List<MemeItem> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        MemeItem(
            url = o.optString("u"), title = o.optString("t"), source = o.optString("s"),
            thumb = o.optString("th").takeIf { it.isNotBlank() },
            aspect = o.optDouble("a", Double.NaN).takeIf { !it.isNaN() }?.toFloat(),
            slug = o.optString("sl").takeIf { it.isNotBlank() },
            kind = o.optString("k").takeIf { it.isNotBlank() }
        ).takeIf { isDirectImage(it.url) && hostAllowed(it.url) }
    }

    fun hostAllowed(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull() ?: return false
        return host in MEDIA_HOSTS
    }

    // ------------------------------------------------------------------ providers

    /** Result of one provider page: null items = provider failed (try backup), hasNext = more pages. */
    internal data class ProviderPage(val items: List<MemeItem>?, val hasNext: Boolean)

    private val locale: String get() = Locale.getDefault().country.lowercase().ifBlank { "ke" }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** KLIPY: kind = gifs | memes | stickers; query null = trending. Page numbers start at 1. */
    private fun klipy(kind: String, query: String?, page: Int): ProviderPage {
        val key = klipyKey
        // Remote kill switch (Owner Console → Control): a broken provider fails over to its backup.
        if (key.isBlank() || !com.example.engine.ops.RemoteConfig.bool("gif.klipy", true)) return ProviderPage(null, false)
        val base = "https://api.klipy.com/api/v1/$key/$kind"
        val common = "page=$page&per_page=$PER_PAGE&customer_id=$customerId&locale=$locale&content_filter=high"
        val url = if (query.isNullOrBlank()) "$base/trending?$common" else "$base/search?$common&q=${enc(query.take(60))}"
        val body = get(url) ?: return ProviderPage(null, false)
        return parseKlipy(body, kind)
    }

    internal fun parseKlipy(body: String, kind: String): ProviderPage = runCatching {
        val root = JSONObject(body)
        if (!root.optBoolean("result", true)) return ProviderPage(null, false)
        val data = root.optJSONObject("data") ?: return ProviderPage(null, false)
        val arr = data.optJSONArray("data") ?: JSONArray()
        val items = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { klipyItem(it, kind) } }
        ProviderPage(items, data.optBoolean("has_next", false))
    }.getOrElse { ProviderPage(null, false) }

    private fun klipyItem(o: JSONObject, kind: String): MemeItem? {
        if (o.optString("type") == "ad") return null
        val file = o.optJSONObject("file") ?: return null
        fun rendition(size: String, fmt: String): Triple<String, Float?, Long>? {
            val r = file.optJSONObject(size)?.optJSONObject(fmt) ?: return null
            val u = r.optString("url").takeIf { isDirectImage(it) && hostAllowed(it) } ?: return null
            val w = r.optInt("width"); val h = r.optInt("height")
            return Triple(u, if (w > 0 && h > 0) w.toFloat() / h else null, r.optLong("size", 0L))
        }
        val animated = kind != "memes"
        val send = if (animated) {
            // Data Saver (Settings → Media & Data): HD off → the small rendition first.
            (if (com.example.engine.settings.MediaPrefs.dataSaver) listOf("sm", "md") else listOf("md", "hd", "sm"))
                .firstNotNullOfOrNull { s -> rendition(s, "gif")?.takeIf { it.third in 1..MAX_SEND_BYTES } }
                ?: rendition("sm", "gif") ?: rendition("md", "webp") ?: rendition("sm", "webp")
        } else {
            listOf("md", "hd", "sm").firstNotNullOfOrNull { s -> rendition(s, "jpg") ?: rendition(s, "webp") ?: rendition(s, "png") ?: rendition(s, "gif") }
        } ?: return null
        val thumb = rendition("sm", "webp") ?: rendition("sm", "gif") ?: rendition("sm", "jpg") ?: rendition("xs", "gif")
        return MemeItem(
            url = send.first,
            title = o.optString("title"),
            source = "KLIPY",
            thumb = thumb?.first,
            aspect = send.second ?: thumb?.second,
            slug = o.optString("slug").takeIf { it.isNotBlank() },
            kind = kind
        )
    }

    /** GIPHY: kind = gifs | stickers; query null = trending. [offset] in items (max 499 / 4999). */
    private fun giphy(kind: String, query: String?, offset: Int): ProviderPage {
        val key = giphyKey
        if (!com.example.engine.ops.RemoteConfig.bool("gif.giphy", true)) return ProviderPage(null, false)
        if (key.isBlank()) return ProviderPage(null, false)
        val base = "https://api.giphy.com/v1/$kind"
        val common = "api_key=$key&limit=$PER_PAGE&offset=$offset&rating=pg&customer_id=$customerId&bundle=messaging_non_clips"
        val url = if (query.isNullOrBlank()) "$base/trending?$common" else "$base/search?$common&q=${enc(query.take(50))}&lang=en"
        val body = get(url) ?: return ProviderPage(null, false)
        return parseGiphy(body, kind, offset, isSearch = !query.isNullOrBlank())
    }

    internal fun parseGiphy(body: String, kind: String, offset: Int, isSearch: Boolean = false): ProviderPage = runCatching {
        val root = JSONObject(body)
        val arr = root.optJSONArray("data") ?: return ProviderPage(null, false)
        val items = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val images = o.optJSONObject("images") ?: return@mapNotNull null
            fun img(name: String, field: String = "url"): String? =
                images.optJSONObject(name)?.optString(field)?.takeIf { isDirectImage(it) && hostAllowed(it) }
            val send = (if (com.example.engine.settings.MediaPrefs.dataSaver) img("fixed_width") else null)
                ?: img("downsized") ?: img("fixed_width") ?: img("original") ?: return@mapNotNull null
            val fw = images.optJSONObject("fixed_width")
            val w = fw?.optString("width")?.toIntOrNull() ?: 0
            val h = fw?.optString("height")?.toIntOrNull() ?: 0
            MemeItem(
                url = send,
                title = o.optString("title"),
                source = "GIPHY",
                thumb = img("fixed_width", "webp") ?: img("fixed_width"),
                aspect = if (w > 0 && h > 0) w.toFloat() / h else null,
                kind = kind
            )
        }
        val pg = root.optJSONObject("pagination")
        val total = pg?.optInt("total_count", 0) ?: 0
        val count = pg?.optInt("count", arr.length()) ?: arr.length()
        val maxOffset = if (isSearch) 4999 else 499
        ProviderPage(items, count > 0 && offset + count < total && offset + count <= maxOffset)
    }.getOrElse { ProviderPage(null, false) }

    /** Imgflip's ~100 classic templates (no key, one page). */
    private fun imgflip(query: String?): ProviderPage = runCatching {
        if (!com.example.engine.ops.RemoteConfig.bool("gif.imgflip", true)) return ProviderPage(null, false)
        val body = get("https://api.imgflip.com/get_memes") ?: return ProviderPage(null, false)
        val memes = JSONObject(body).optJSONObject("data")?.optJSONArray("memes") ?: return ProviderPage(null, false)
        val words = query.orEmpty().lowercase().split(' ').filter { it.length > 1 }
        val items = (0 until memes.length()).mapNotNull { i ->
            val m = memes.optJSONObject(i) ?: return@mapNotNull null
            val name = m.optString("name")
            val url = m.optString("url")
            if (!isDirectImage(url) || !hostAllowed(url)) return@mapNotNull null
            if (words.isNotEmpty() && words.none { name.lowercase().contains(it) }) return@mapNotNull null
            val w = m.optInt("width"); val h = m.optInt("height")
            MemeItem(url, name, "Imgflip", aspect = if (w > 0 && h > 0) w.toFloat() / h else null)
        }
        ProviderPage(items, false)
    }.getOrElse { ProviderPage(null, false) }

    /** Openverse (CC-licensed, keyless, mature content filtered). Thumbs come from api.openverse.org. */
    private fun openverse(query: String, page: Int): ProviderPage = runCatching {
        val body = get("https://api.openverse.org/v1/images/?q=${enc(query.trim().take(80))}&page_size=20&page=$page&mature=false")
            ?: return ProviderPage(null, false)
        val root = JSONObject(body)
        val results = root.optJSONArray("results") ?: return ProviderPage(null, false)
        val items = (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            if (o.optBoolean("mature", false)) return@mapNotNull null
            // Send Openverse's own thumbnail proxy (stable host) — the original can live anywhere.
            val thumb = o.optString("thumbnail").takeIf { it.startsWith("https://api.openverse.org/") } ?: return@mapNotNull null
            val w = o.optInt("width"); val h = o.optInt("height")
            MemeItem(if (isDirectImage(thumb)) thumb else "$thumb#.jpg", o.optString("title"), "Openverse", thumb, if (w > 0 && h > 0) w.toFloat() / h else null)
        }.filter { isDirectImage(it.url) }
        ProviderPage(items, page < root.optInt("page_count", 1).coerceAtMost(5))
    }.getOrElse { ProviderPage(null, false) }

    // ------------------------------------------------------------------ tab feeds

    private fun primaryOf(c: MemeCategory): String = when (c) {
        MemeCategory.CLASSICS -> "imgflip"
        MemeCategory.GIPHY -> "giphy"
        else -> "klipy"
    }

    private fun backupOf(c: MemeCategory): String? = when (c) {
        MemeCategory.MEMES -> "imgflip"
        MemeCategory.CLASSICS, MemeCategory.GIPHY -> null
        else -> "giphy"
    }

    private fun tabQuery(c: MemeCategory): String? = when (c) {
        MemeCategory.REACTIONS -> "reaction"
        MemeCategory.ANIME -> "anime"
        MemeCategory.GAMING -> "gaming"
        else -> null
    }

    private fun klipyKind(c: MemeCategory) = when (c) { MemeCategory.MEMES -> "memes"; MemeCategory.STICKERS -> "stickers"; else -> "gifs" }
    private fun giphyKind(c: MemeCategory) = if (c == MemeCategory.STICKERS) "stickers" else "gifs"

    private fun fetch(provider: String, c: MemeCategory, query: String?, next: Int): ProviderPage = when (provider) {
        "klipy" -> klipy(klipyKind(c), query, next.coerceAtLeast(1))
        "giphy" -> giphy(giphyKind(c), query, next)
        "imgflip" -> imgflip(query)
        "openverse" -> openverse(query ?: c.label, next.coerceAtLeast(1))
        else -> ProviderPage(null, false)
    }

    private fun firstToken(provider: String) = if (provider == "giphy") 0 else 1
    private fun advance(provider: String, next: Int, got: Int) = if (provider == "giphy") next + got else next + 1

    /**
     * Next page of a tab. Empty list + [exhausted] false = network trouble (the picker offers
     * Retry); [exhausted] true = the provider has no more pages.
     */
    suspend fun category(category: MemeCategory, @Suppress("UNUSED_PARAMETER") count: Int = PER_PAGE): List<MemeItem> = withContext(Dispatchers.IO) {
        val p = paging.getOrPut(category) { Paging() }
        if (p.done) return@withContext emptyList()
        val provider = p.provider ?: primaryOf(category)
        val next = if (p.provider == null) firstToken(provider) else p.next
        var page = fetch(provider, category, tabQuery(category), next)
        var used = provider
        var usedNext = next
        if (page.items == null && p.provider == null) {
            // First page failed → switch the whole tab to its backup provider (never blended).
            backupOf(category)?.let { b ->
                used = b; usedNext = firstToken(b)
                page = fetch(b, category, tabQuery(category), usedNext)
            }
        }
        val items = page.items ?: return@withContext emptyList()
        p.provider = used
        p.next = advance(used, usedNext, items.size)
        p.done = !page.hasNext
        if (usedNext == firstToken(used)) remember(category, items)
        items
    }

    fun resetPaging(category: MemeCategory) {
        paging.remove(category)
    }

    @Volatile private var prefetchedAt = 0L

    /** Warms the first page of [category] and its thumbnails (called when a chat opens). */
    suspend fun prefetch(category: MemeCategory = MemeCategory.TRENDING, warm: (List<MemeItem>) -> Unit) {
        if (com.example.engine.settings.MediaPrefs.dataSaver) return // Data Saver: no pre-loading
        val have = cached(category)
        if (have.isNotEmpty()) warm(have.take(18))
        if (System.currentTimeMillis() - prefetchedAt < 180_000L && have.isNotEmpty()) return
        prefetchedAt = System.currentTimeMillis()
        resetPaging(category)
        val fresh = category(category)
        resetPaging(category)
        if (fresh.isNotEmpty()) warm(fresh.take(18))
    }

    // ------------------------------------------------------------------ search

    /** [after] = "provider:next" token; null = first page. [fromFallback] = a backup provider answered. */
    data class SearchPage(val items: List<MemeItem>, val after: String?, val fromFallback: Boolean = false, val attribution: String? = null)

    private fun attributionOf(provider: String) = when (provider) {
        "klipy" -> "Search KLIPY"; "giphy" -> "Powered by GIPHY"; "imgflip" -> "Templates: Imgflip"; else -> "Openverse (CC)"
    }

    /** Live search in the current tab's provider, then its backups. Paginated with [after]. */
    suspend fun search(query: String, after: String?, category: MemeCategory = MemeCategory.TRENDING): SearchPage = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext SearchPage(emptyList(), null)
        if (after != null) {
            val provider = after.substringBefore(':')
            val next = after.substringAfter(':').toIntOrNull() ?: return@withContext SearchPage(emptyList(), null)
            val page = fetch(provider, category, q, next)
            val items = page.items ?: return@withContext SearchPage(emptyList(), after) // keep token → Retry works
            return@withContext SearchPage(items, if (page.hasNext) "$provider:${advance(provider, next, items.size)}" else null,
                provider != primaryOf(category), attributionOf(provider))
        }
        val chain = buildList {
            add(primaryOf(category))
            backupOf(category)?.let { add(it) }
            if ("giphy" !in this && category != MemeCategory.CLASSICS) add("giphy")
            add("openverse")
            add("imgflip")
        }.distinct()
        for ((i, provider) in chain.withIndex()) {
            val start = firstToken(provider)
            val page = fetch(provider, category, q, start)
            val items = page.items ?: continue
            if (items.isEmpty() && i < chain.lastIndex) continue
            return@withContext SearchPage(items, if (page.hasNext) "$provider:${advance(provider, start, items.size)}" else null,
                i > 0, attributionOf(provider))
        }
        SearchPage(emptyList(), null, true)
    }

    /** Picture search for MAGIN-X's `[ACTION:IMAGE:<q>]`: KLIPY memes → GIPHY → Openverse → Imgflip. */
    suspend fun imageSearch(query: String): List<MemeItem> = withContext(Dispatchers.IO) {
        val q = query.trim().take(80)
        if (q.isBlank()) return@withContext emptyList()
        klipy("memes", q, 1).items?.takeIf { it.isNotEmpty() }
            ?: klipy("gifs", q, 1).items?.takeIf { it.isNotEmpty() }
            ?: giphy("gifs", q, 0).items?.takeIf { it.isNotEmpty() }
            ?: openverse(q, 1).items?.takeIf { it.isNotEmpty() }
            ?: imgflip(q).items.orEmpty()
    }

    /** KLIPY share trigger (integration requirement): fire-and-forget when a KLIPY item is sent. */
    fun registerShare(item: MemeItem) {
        val slug = item.slug ?: return
        val kind = item.kind ?: return
        if (item.source != "KLIPY" || klipyKey.isBlank()) return
        Thread {
            runCatching {
                val body = JSONObject().put("customer_id", customerId).toString().toRequestBody("application/json".toMediaType())
                val req = Request.Builder().url("https://api.klipy.com/api/v1/$klipyKey/$kind/share/${enc(slug)}")
                    .post(body).header("User-Agent", UA).build()
                client.newCall(req).execute().close()
            }
        }.apply { isDaemon = true }.start()
    }

    fun googleSearchUrl(query: String): String =
        "https://www.google.com/search?tbm=isch&q=" + URLEncoder.encode("$query meme", "UTF-8")
}
