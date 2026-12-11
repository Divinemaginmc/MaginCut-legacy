package com.absolute.maginx.plugins

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** Plain-JDK HTTP for plugins (works on Android and in unit tests / the CI probe). */
object Net {

    const val UA = "MAGIN-X/1.4 (Android; +https://absolution-app.vercel.app)"

    class Resp(
        val code: Int, val body: String, val type: String, val headers: Map<String, String>, val url: String,
        /** The undecoded bytes (PDFs and other binary files). */
        val raw: ByteArray = ByteArray(0)
    ) {
        val ok: Boolean get() = code in 200..299
    }

    class Blocked(msg: String) : Exception(msg)

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /**
     * Refuses URLs that point into the phone or the local network (127.x, 10.x, 192.168.x, ...). A web page read by the
     * fetch plugin must never be able to make MAGIN X call the user's own router or local services.
     */
    fun checkPublic(url: String) {
        val u = runCatching { URI(url) }.getOrElse { throw Blocked("Not a valid URL: $url") }
        val scheme = u.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") throw Blocked("Only http and https URLs can be fetched.")
        val host = u.host ?: throw Blocked("The URL has no host.")
        if (host.equals("localhost", true) || host.endsWith(".local", true) || host.endsWith(".internal", true)) throw Blocked("Local addresses can't be fetched.")
        val addrs = runCatching { InetAddress.getAllByName(host).toList() }.getOrElse { throw Blocked("Unknown host $host") }
        if (addrs.any { isPrivate(it) }) throw Blocked("$host is a private or local address, so it can't be fetched.")
    }

    fun isPrivate(a: InetAddress): Boolean {
        if (a.isLoopbackAddress || a.isAnyLocalAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress) return true
        val b = a.address
        if (b.size == 4) {
            val x = b[0].toInt() and 0xff
            val y = b[1].toInt() and 0xff
            if (x == 100 && y in 64..127) return true // carrier-grade NAT / Tailscale
            if (x == 0 || x >= 240) return true
        } else if (b.size == 16) {
            if ((b[0].toInt() and 0xfe) == 0xfc) return true // fc00::/7 unique local
        }
        return false
    }

    /**
     * One request. Follows up to 5 redirects (also http -> https, which HttpURLConnection won't do by itself).
     * [publicOnly] re-checks every hop. Body is capped at [maxBytes].
     */
    fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        timeoutMs: Int = 20_000,
        maxBytes: Int = 3_000_000,
        publicOnly: Boolean = false
    ): Resp {
        if (!url.startsWith("https://api.github.com/") || method != "GET" || body != null) {
            return send(url, method, headers, body, timeoutMs, maxBytes, publicOnly)
        }
        // GitHub API reads: add the user's GitHub sign-in (5,000 requests an hour instead of 60), answer repeats from a
        // short cache, revalidate with ETags, and when the limit is hit, fall back to the last good answer.
        val hs = if (headers.keys.any { it.equals("Authorization", true) }) headers else headers + GitHubAccess.authHeader()
        val key = url + "|" + (hs.entries.firstOrNull { it.key.equals("Authorization", true) }?.value?.hashCode() ?: 0) + "|" + hs["Accept"].orEmpty()
        val hit = synchronized(ghCache) { ghCache[key] }
        if (hit != null && System.currentTimeMillis() - hit.second < GH_FRESH_MS) return hit.third
        val etag = hit?.first
        val r = send(url, method, if (etag != null) hs + ("If-None-Match" to etag) else hs, null, timeoutMs, maxBytes, publicOnly)
        if (hit != null && (r.code == 304 || GitHubAccess.limited(r) || r.code >= 500)) {
            synchronized(ghCache) { ghCache[key] = Triple(hit.first, System.currentTimeMillis(), hit.third) }
            return hit.third
        }
        if (r.ok && r.raw.size < 1_500_000) {
            r.headers["etag"]?.let { e -> synchronized(ghCache) { ghCache[key] = Triple(e, System.currentTimeMillis(), r) } }
        }
        return r
    }

    private const val GH_FRESH_MS = 3 * 60_000L

    /** GitHub API GET cache: key -> (ETag, saved at, response). Small LRU, in memory only. */
    private val ghCache = object : LinkedHashMap<String, Triple<String, Long, Resp>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Triple<String, Long, Resp>>?) = size > 120
    }

    private fun send(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMs: Int,
        maxBytes: Int,
        publicOnly: Boolean
    ): Resp {
        var current = url
        var verb = method
        var payload = body
        repeat(6) {
            if (publicOnly) checkPublic(current)
            val c = open(current, verb, headers, payload, timeoutMs)
            try {
                val code = c.responseCode
                if (code in 300..399 && c.getHeaderField("Location") != null) {
                    current = URL(URL(current), c.getHeaderField("Location")).toString()
                    if (code == 303 || ((code == 301 || code == 302) && verb == "POST")) { verb = "GET"; payload = null }
                    return@repeat
                }
                val stream = (if (code >= 400) c.errorStream else c.inputStream)
                // Some APIs (StackExchange) always gzip; plain JDK connections don't unpack it by themselves.
                val gz = c.contentEncoding?.contains("gzip", true) == true
                val bytes = stream?.use { s -> if (gz) java.util.zip.GZIPInputStream(s).use { readCapped(it, maxBytes) } else readCapped(s, maxBytes) } ?: ByteArray(0)
                val type = c.contentType.orEmpty()
                val charset = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE).find(type)?.groupValues?.get(1) ?: "UTF-8"
                val text = runCatching { String(bytes, charset(charset)) }.getOrElse { String(bytes, Charsets.UTF_8) }
                val hs = c.headerFields.orEmpty().entries.filter { it.key != null }.associate { it.key.lowercase() to it.value.joinToString(", ") }
                return Resp(code, text, type, hs, current, bytes)
            } finally {
                c.disconnect()
            }
        }
        throw java.io.IOException("Too many redirects")
    }

    fun open(url: String, method: String, headers: Map<String, String>, body: String?, timeoutMs: Int): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = minOf(timeoutMs, 15_000)
        c.readTimeout = timeoutMs
        c.requestMethod = method
        c.setRequestProperty("User-Agent", UA)
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.doOutput = true
            if (headers.keys.none { it.equals("Content-Type", true) }) c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        return c
    }

    fun readCapped(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
