package com.absolute.maginx.ai

import android.graphics.BitmapFactory
import android.util.Log
import com.absolute.maginx.plugins.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Real photos from the web for [[web: words]] codes (Owner Console skills → "Show real photos from the web").
 * Keyless engines raced together: DuckDuckGo Images (Bing's index, like the "pinterest" photos ChatGPT shows),
 * Openverse (openly licensed) and Wikimedia Commons. A photo is only used after it really downloads and decodes,
 * so a reply never shows a broken picture. Parsers are pure and unit-tested.
 */
object WebImages {
    data class Found(val url: String, val thumb: String = "", val page: String = "", val title: String = "", val source: String = "")

    private const val BROWSER = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    private val vqdRx = Regex("vqd=[\"']?([0-9]+-[0-9A-Za-z_-]+)")

    /** Best working photo for [query], with a short source name for the badge. Null when nothing loads. */
    suspend fun best(query: String): Found? = withContext(Dispatchers.IO) {
        val list = withTimeoutOrNull(20_000L) { find(query) }.orEmpty()
        for (f in list.take(6)) {
            if (loads(f.url)) return@withContext f
            if (f.thumb.isNotBlank() && loads(f.thumb)) return@withContext f.copy(url = f.thumb)
        }
        null
    }

    /** Candidates from all engines (DuckDuckGo first, then Openverse, then Commons). */
    suspend fun find(query: String): List<Found> = coroutineScope {
        val q = query.trim().take(120)
        if (q.length < 2) return@coroutineScope emptyList()
        val jobs = listOf(async { safe("ddg") { ddg(q) } }, async { safe("openverse") { openverse(q) } }, async { safe("commons") { commons(q) } })
        jobs.flatMap { it.await() }.filter { it.url.startsWith("https://") && !it.url.endsWith(".svg", true) }.distinctBy { it.url }
    }

    private fun safe(name: String, f: () -> List<Found>): List<Found> =
        runCatching(f).onFailure { Log.d("MaginX", "web images $name: ${it.message}") }.getOrDefault(emptyList())

    private fun loads(url: String): Boolean = runCatching {
        val r = Net.request(url, headers = mapOf("User-Agent" to BROWSER, "Accept" to "image/*"), timeoutMs = 12_000, maxBytes = 8_000_000, publicOnly = true)
        if (!r.ok || r.raw.size < 2_000) return false
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(r.raw, 0, r.raw.size, b)
        b.outWidth >= 160 && b.outHeight >= 120
    }.getOrDefault(false)

    private fun ddg(q: String): List<Found> {
        val home = Net.request("https://duckduckgo.com/?q=${Net.enc(q)}&iax=images&ia=images", headers = mapOf("User-Agent" to BROWSER), timeoutMs = 10_000)
        val vqd = vqd(home.body) ?: return emptyList()
        val r = Net.request(
            "https://duckduckgo.com/i.js?l=wt-wt&o=json&q=${Net.enc(q)}&vqd=${Net.enc(vqd)}&f=,,,,,&p=1",
            headers = mapOf("User-Agent" to BROWSER, "Referer" to "https://duckduckgo.com/", "Accept" to "application/json"), timeoutMs = 10_000
        )
        return if (r.ok) parseDdg(r.body) else emptyList()
    }

    private fun openverse(q: String): List<Found> {
        val r = Net.request("https://api.openverse.org/v1/images/?q=${Net.enc(q)}&page_size=6&mature=false", headers = mapOf("Accept" to "application/json"), timeoutMs = 10_000)
        return if (r.ok) parseOpenverse(r.body) else emptyList()
    }

    private fun commons(q: String): List<Found> {
        val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=6" +
            "&gsrsearch=${Net.enc("$q filetype:bitmap")}&prop=imageinfo&iiprop=url&iiurlwidth=1024"
        val r = Net.request(url, headers = mapOf("User-Agent" to "MAGIN-X/1.5 (Android; https://absolution-app.vercel.app)"), timeoutMs = 10_000)
        return if (r.ok) parseCommons(r.body) else emptyList()
    }

    // ------------------------------------------------------------------ pure parsers

    fun vqd(html: String): String? = vqdRx.find(html)?.groupValues?.get(1)

    /** "https://www.pinterest.com/pin/1" -> "pinterest"; "en.wikipedia.org" -> "wikipedia"; "bbc.co.uk" -> "bbc". */
    fun sourceOf(url: String): String {
        val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return ""
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size < 2) return host
        val second = parts[parts.size - 2]
        return if (second in setOf("co", "com", "org", "net", "ac", "gov") && parts.size >= 3) parts[parts.size - 3] else second
    }

    fun parseDdg(json: String): List<Found> {
        val a = runCatching { JSONObject(json).optJSONArray("results") }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Found>()
        for (i in 0 until minOf(a.length(), 10)) {
            val o = a.optJSONObject(i) ?: continue
            val img = o.optString("image")
            if (!img.startsWith("http")) continue
            val page = o.optString("url")
            out += Found(img.replaceFirst("http://", "https://"), o.optString("thumbnail"), page, o.optString("title").take(120), sourceOf(page))
        }
        return out
    }

    fun parseOpenverse(json: String): List<Found> {
        val a = runCatching { JSONObject(json).optJSONArray("results") }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Found>()
        for (i in 0 until minOf(a.length(), 10)) {
            val o = a.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (!url.startsWith("http")) continue
            out += Found(url, o.optString("thumbnail"), o.optString("foreign_landing_url"), o.optString("title").take(120),
                o.optString("source").ifBlank { o.optString("provider") }.ifBlank { "openverse" })
        }
        return out
    }

    fun parseCommons(json: String): List<Found> {
        val pages = runCatching { JSONObject(json).optJSONObject("query")?.optJSONObject("pages") }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Pair<Int, Found>>()
        pages.keys().forEach { k ->
            val p = pages.optJSONObject(k) ?: return@forEach
            val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@forEach
            val url = info.optString("thumburl").ifBlank { info.optString("url") }
            if (!url.startsWith("http")) return@forEach
            out += p.optInt("index", 99) to Found(url, "", info.optString("descriptionurl"), p.optString("title").removePrefix("File:").substringBeforeLast('.'), "wikimedia")
        }
        return out.sortedBy { it.first }.map { it.second }
    }
}
