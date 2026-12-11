package com.absolute.maginx.plugins

import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Everything MAGIN X needs to use GitHub reliably:
 *
 * - The user's GitHub sign-in ([token], set from Settings → GitHub). Without it GitHub allows only 60 API requests an
 *   hour per network, shared with everyone on the same IP; with it, 5,000 an hour plus private repos. [Net.request]
 *   adds the token to plain GET calls to api.github.com by itself, so every built-in GitHub feature uses it.
 * - Sign in with GitHub through the OAuth device flow ([startDevice] / [pollDevice]): the user types a short code on
 *   github.com, no password or token is ever pasted into the app. Needs the app's OAuth client id (MX_GITHUB_CLIENT_ID).
 * - Keyless fallbacks that don't touch the rate-limited API at all, so reading a public repo keeps working even when
 *   the limit is used up: file list from jsDelivr, file contents from raw.githubusercontent.com, and as a last resort
 *   the repository zip (streamed, never stored), which also allows searching the code.
 */
object GitHubAccess {

    @Volatile var token: String = ""
    @Volatile var login: String = ""

    val signedIn: Boolean get() = token.isNotBlank()

    fun authHeader(): Map<String, String> = token.trim().takeIf { it.isNotEmpty() }?.let { mapOf("Authorization" to "Bearer $it") } ?: emptyMap()

    /** GitHub's "you've used up your requests" answers: 403 with remaining 0 (or a rate-limit message) and 429. */
    fun limited(r: Net.Resp): Boolean = r.code == 429 ||
        (r.code == 403 && (r.headers["x-ratelimit-remaining"] == "0" || r.body.contains("rate limit", ignoreCase = true)))

    fun limitMessage(): String = if (signedIn)
        "GitHub's hourly limit for this account is used up. It resets within the hour."
    else
        "GitHub's free limit (60 requests an hour without signing in) is used up. Sign in with GitHub in Settings → GitHub for 5,000 an hour."

    // ------------------------------------------------------------------ sign-in

    data class Device(val deviceCode: String, val userCode: String, val verifyUrl: String, val intervalSec: Int, val expiresInSec: Int)

    sealed class Poll {
        data class Token(val token: String) : Poll()
        object Pending : Poll()
        object SlowDown : Poll()
        data class Failed(val message: String) : Poll()
    }

    private fun form(vararg kv: Pair<String, String>) = kv.joinToString("&") { (k, v) -> "$k=${Net.enc(v)}" }

    /** Step 1 of the device flow: a short code the user enters at github.com/login/device. */
    fun startDevice(clientId: String, scope: String = "repo read:user"): Device {
        val r = Net.request(
            "https://github.com/login/device/code", "POST",
            mapOf("Accept" to "application/json", "Content-Type" to "application/x-www-form-urlencoded"),
            form("client_id" to clientId, "scope" to scope), timeoutMs = 20_000
        )
        val o = PJson.obj(r.body)
        val code = o.str("device_code")
        if (!r.ok || code.isNullOrBlank()) throw IllegalStateException(o.str("error_description") ?: o.str("error") ?: "GitHub answered HTTP ${r.code}")
        return Device(code, o.str("user_code").orEmpty(), o.str("verification_uri") ?: "https://github.com/login/device",
            o.int("interval") ?: 5, o.int("expires_in") ?: 900)
    }

    /** Step 2: asks once whether the user has approved yet. Call every [Device.intervalSec] seconds. */
    fun pollDevice(clientId: String, deviceCode: String): Poll = runCatching {
        val r = Net.request(
            "https://github.com/login/oauth/access_token", "POST",
            mapOf("Accept" to "application/json", "Content-Type" to "application/x-www-form-urlencoded"),
            form("client_id" to clientId, "device_code" to deviceCode, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"),
            timeoutMs = 20_000
        )
        val o = PJson.obj(r.body)
        val t = o.str("access_token")
        when {
            !t.isNullOrBlank() -> Poll.Token(t)
            o.str("error") == "authorization_pending" -> Poll.Pending
            o.str("error") == "slow_down" -> Poll.SlowDown
            o.str("error") == "expired_token" -> Poll.Failed("The code expired. Start again.")
            o.str("error") == "access_denied" -> Poll.Failed("Sign-in was cancelled on GitHub.")
            else -> Poll.Failed(o.str("error_description") ?: o.str("error") ?: "GitHub answered HTTP ${r.code}")
        }
    }.getOrElse { Poll.Pending }

    /** Checks a token: (login, null) when GitHub accepts it, else (null, reason). */
    fun whoAmI(t: String): Pair<String?, String?> = runCatching {
        val r = Net.request("https://api.github.com/user", headers = mapOf("Accept" to "application/vnd.github+json", "Authorization" to "Bearer ${t.trim()}"), timeoutMs = 15_000)
        when {
            r.ok -> PJson.obj(r.body).str("login") to null
            r.code == 401 -> null to "GitHub didn't accept that token. Check it was copied completely and hasn't expired."
            else -> null to "GitHub answered HTTP ${r.code}"
        }
    }.getOrElse { null to (it.message ?: "No connection") }

    /** Requests left this hour for the current sign-in (or for this network when signed out); null if unknown. */
    fun remaining(): Pair<Int, Int>? = runCatching {
        val r = Net.request("https://api.github.com/rate_limit", headers = mapOf("Accept" to "application/vnd.github+json") + authHeader(), timeoutMs = 10_000)
        val core = PJson.obj(r.body).obj("resources").obj("core")
        (core.int("remaining") ?: return null) to (core.int("limit") ?: return null)
    }.getOrNull()

    // ------------------------------------------------------------------ keyless reading

    /** A repository's files. [text] holds contents when it came from the zip (then searching works too). */
    class Snapshot(val files: List<Pair<String, Long>>, val text: Map<String, String>, val source: String, val truncated: Boolean = false) {
        val at = System.currentTimeMillis()
        val dirs: Set<String> by lazy {
            files.flatMap { (p, _) -> p.split('/').dropLast(1).runningReduce { a, b -> "$a/$b" } }.toSet()
        }
    }

    private val cache = object : LinkedHashMap<String, Snapshot>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Snapshot>?) = size > 3
    }

    private fun refOrHead(ref: String) = ref.trim().ifBlank { "HEAD" }

    /** File list (and with [needText] the contents), without the rate-limited API. Cached for 20 minutes. */
    fun snapshot(owner: String, repo: String, ref: String, needText: Boolean = false): Snapshot {
        val key = "$owner/$repo@${refOrHead(ref)}".lowercase()
        synchronized(cache) {
            cache[key]?.takeIf { System.currentTimeMillis() - it.at < 20 * 60_000 && (!needText || it.text.isNotEmpty()) }?.let { return it }
        }
        val snap = (if (needText) null else runCatching { jsDelivr(owner, repo, ref) }.getOrNull()) ?: zip(owner, repo, ref)
        synchronized(cache) { cache[key] = snap }
        return snap
    }

    /** jsDelivr's flat file list of a GitHub repo (fast, small; works for repos up to ~50 MB). */
    private fun jsDelivr(owner: String, repo: String, ref: String): Snapshot? {
        val r = Net.request("https://data.jsdelivr.com/v1/packages/gh/$owner/$repo@${Net.enc(refOrHead(ref))}?structure=flat", timeoutMs = 20_000, maxBytes = 8_000_000)
        if (!r.ok) return null
        val files = PJson.obj(r.body).list("files").mapNotNull { it.asObj() }
            .map { (it.str("name") ?: "").trimStart('/') to (it.str("size")?.toDoubleOrNull()?.toLong() ?: 0L) }
            .filter { it.first.isNotBlank() }
        return if (files.isEmpty()) null else Snapshot(files, emptyMap(), "jsDelivr")
    }

    private class Counting(input: InputStream) : FilterInputStream(input) {
        var count = 0L
        override fun read(): Int = super.read().also { if (it >= 0) count++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
    }

    /**
     * Streams the repository zip and keeps the file list plus the text of small text files (never the zip itself).
     * Signed in: the API's zipball (1 request, also private repos). Signed out: github.com/…/archive (not rate-limited).
     */
    private fun zip(owner: String, repo: String, ref: String): Snapshot {
        var url = if (signedIn) "https://api.github.com/repos/$owner/$repo/zipball/${Net.enc(ref.trim())}".removeSuffix("/")
        else "https://github.com/$owner/$repo/archive/${refOrHead(ref)}.zip"
        var conn: HttpURLConnection? = null
        var hops = 0
        while (conn == null && hops++ < 6) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", Net.UA)
            if (url.startsWith("https://api.github.com/")) authHeader().forEach { (k, v) -> c.setRequestProperty(k, v) }
            val code = c.responseCode
            val loc = c.getHeaderField("Location")
            if (code in 300..399 && loc != null) { url = URL(URL(url), loc).toString(); c.disconnect(); continue }
            if (code != 200) { c.disconnect(); throw IllegalStateException(if (code == 404) "Repository or branch not found: $owner/$repo" else "Couldn't download $owner/$repo (HTTP $code)") }
            conn = c
        }
        val c = conn ?: throw IllegalStateException("Too many redirects downloading $owner/$repo")
        val files = ArrayList<Pair<String, Long>>()
        val text = HashMap<String, String>()
        var textBytes = 0L
        var truncated = false
        try {
            val counting = Counting(c.inputStream.buffered(64 * 1024))
            ZipInputStream(counting).use { z ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val e = z.nextEntry ?: break
                    if (counting.count > MAX_ZIP_BYTES) { truncated = true; break }
                    if (e.isDirectory) continue
                    val path = e.name.substringAfter('/')
                    if (path.isBlank()) continue
                    val keep = textBytes < MAX_TEXT_BYTES && looksText(path)
                    val out = if (keep) java.io.ByteArrayOutputStream() else null
                    var size = 0L
                    while (true) {
                        val n = z.read(buf)
                        if (n < 0) break
                        size += n
                        if (out != null && size <= MAX_FILE_BYTES) out.write(buf, 0, n)
                    }
                    files += path to size
                    if (out != null && size in 1..MAX_FILE_BYTES) {
                        val bytes = out.toByteArray()
                        if (bytes.take(1024).none { it.toInt() == 0 }) { text[path] = String(bytes, Charsets.UTF_8); textBytes += bytes.size }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        if (files.isEmpty()) throw IllegalStateException("The download of $owner/$repo was empty.")
        return Snapshot(files, text, "zip", truncated)
    }

    private val textNames = setOf("dockerfile", "makefile", "gemfile", "procfile", "license", "readme", ".gitignore", ".env.example")
    private val binaryExt = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "ico", "bmp", "mp3", "mp4", "wav", "ogg", "m4a", "mov", "zip", "jar", "apk", "aab", "so", "dex",
        "ttf", "otf", "woff", "woff2", "pdf", "gz", "tar", "7z", "keystore", "jks", "class", "bin", "exe", "dll", "psd", "mkv", "webm", "lottie"
    )

    fun looksText(path: String): Boolean {
        val name = path.substringAfterLast('/').lowercase()
        if (name in textNames) return true
        val ext = name.substringAfterLast('.', "")
        return ext.isNotEmpty() && ext !in binaryExt && !name.endsWith(".min.js")
    }

    /** One file's text without the API: the zip snapshot if we have it, else raw.githubusercontent.com, else jsDelivr. */
    fun readFile(owner: String, repo: String, ref: String, path: String): String? {
        val p = path.trim('/')
        synchronized(cache) { cache.values.firstNotNullOfOrNull { it.text[p] } }?.let { return it }
        val enc = p.split('/').joinToString("/") { Net.enc(it) }
        val r = runCatching { Net.request("https://raw.githubusercontent.com/$owner/$repo/${refOrHead(ref)}/$enc", timeoutMs = 20_000) }.getOrNull()
        if (r != null && r.ok) return r.body
        if (signedIn) {
            // Private repos: raw links need the API (signed in) instead.
            val q = ref.trim().takeIf { it.isNotEmpty() && it != "HEAD" }?.let { "?ref=${Net.enc(it)}" }.orEmpty()
            val a = runCatching { Net.request("https://api.github.com/repos/$owner/$repo/contents/$enc$q", headers = mapOf("Accept" to "application/vnd.github.raw"), timeoutMs = 20_000) }.getOrNull()
            if (a != null && a.ok) return a.body
        }
        val j = runCatching { Net.request("https://cdn.jsdelivr.net/gh/$owner/$repo@${refOrHead(ref)}/$enc", timeoutMs = 20_000) }.getOrNull()
        return if (j != null && j.ok) j.body else null
    }

    /** Lists one folder ("" = root) from a snapshot, folders first, like the API's contents listing. */
    fun listDir(s: Snapshot, folder: String): String {
        val f = folder.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val dirs = s.dirs.filter { it.startsWith(f) && !it.removePrefix(f).contains('/') && it != f.trimEnd('/') }.sorted()
        val files = s.files.filter { (p, _) -> p.startsWith(f) && !p.removePrefix(f).contains('/') }.sortedBy { it.first }
        if (dirs.isEmpty() && files.isEmpty()) return ""
        return (dirs.map { "[DIR] $it" } + files.map { (p, size) -> "[FILE] $p ($size B)" }).joinToString("\n")
    }

    /** Case-insensitive search through a zip snapshot's text files: "path:line: text" lines. */
    fun grep(s: Snapshot, query: String, max: Int = 40): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for ((path, body) in s.text.entries.sortedBy { it.key }) {
            if (out.size >= max) break
            body.lineSequence().forEachIndexed { i, line ->
                if (out.size < max && line.contains(q, ignoreCase = true)) out += "$path:${i + 1}: ${line.trim().take(200)}"
            }
        }
        return out
    }

    /** "repo:owner/name" inside a code-search query -> (owner, name, the rest of the query). */
    fun repoInQuery(query: String): Triple<String, String, String>? {
        val m = Regex("""(?:^|\s)repo:([\w.-]+)/([\w.-]+)""").find(query) ?: return null
        val rest = query.removeRange(m.range).replace(Regex("""\b(?:language|path|filename|extension|in):\S+"""), "").trim().trim('"')
        return Triple(m.groupValues[1], m.groupValues[2], rest)
    }

    private const val MAX_ZIP_BYTES = 120L * 1024 * 1024
    private const val MAX_TEXT_BYTES = 12L * 1024 * 1024
    private const val MAX_FILE_BYTES = 300L * 1024
}
