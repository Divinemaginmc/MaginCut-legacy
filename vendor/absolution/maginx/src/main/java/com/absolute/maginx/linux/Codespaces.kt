package com.absolute.maginx.linux

import com.absolute.maginx.plugins.Base64Lite
import com.absolute.maginx.plugins.Net
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.asObj
import com.absolute.maginx.plugins.int
import com.absolute.maginx.plugins.list
import com.absolute.maginx.plugins.obj
import com.absolute.maginx.plugins.str
import java.security.MessageDigest

/**
 * The user's own GitHub Codespace as MAGIN X's cloud Linux (GitHub REST API, the user's sign-in with the "codespace"
 * scope). MAGIN X keeps a private repo "maginx-linux" with a dev container whose postStart script runs the bridge and
 * reports its tunnel address to the "maginx-state" branch. Blocking calls: run them off the main thread.
 */
class Codespaces(private val token: String) {

    data class Space(val name: String, val state: String, val webUrl: String, val machine: String, val repo: String) {
        val available: Boolean get() = state == "Available"
        val stopped: Boolean get() = state == "Shutdown" || state == "ShuttingDown" || state == "Archived"
        val starting: Boolean get() = state in setOf("Queued", "Provisioning", "Awaiting", "Starting", "Rebuilding", "Created", "Unknown", "Exporting", "Updating")
    }

    class GhError(message: String, val code: Int = 0) : Exception(message)

    companion object {
        const val REPO = "maginx-linux"
        const val STATE_BRANCH = "maginx-state"
        const val MACHINE = "basicLinux32gb"

        /** Git's blob id for [content]: lets us compare files without downloading them. */
        fun blobSha(content: ByteArray): String {
            val md = MessageDigest.getInstance("SHA-1")
            md.update("blob ${content.size}\u0000".toByteArray(Charsets.UTF_8))
            md.update(content)
            return md.digest().joinToString("") { "%02x".format(it) }
        }

        /** A readable reason for a failed GitHub answer. Pure. */
        fun reason(code: Int, body: String): String {
            val msg = PJson.obj(body).str("message").orEmpty()
            val m = msg.lowercase()
            return when {
                code == 401 -> "GitHub signed you out. Sign in again in Settings → GitHub."
                code == 402 || "spending limit" in m || "billing" in m || "quota" in m || "included usage" in m ->
                    "This month's free Codespaces hours are used up (GitHub gives 120 core hours a month). They come back next month, or use Termux on the phone."
                code == 403 && ("codespace" in m || "resource not accessible" in m || "scope" in m) ->
                    "Your GitHub sign-in doesn't allow Codespaces yet. Tap \"Allow Codespaces\" to sign in again with that permission."
                code == 403 && "rate limit" in m -> "GitHub's hourly limit is used up. Try again in a few minutes."
                code == 404 -> "GitHub couldn't find it${if (msg.isNotBlank()) " ($msg)" else ""}. If it keeps happening, sign in again with Codespaces allowed."
                code == 422 && "name already exists" in m -> "A repository called $REPO already exists in your account but MAGIN X can't use it."
                msg.isNotBlank() -> "GitHub: $msg (HTTP $code)"
                else -> "GitHub answered HTTP $code."
            }
        }
    }

    private fun headers() = mapOf(
        "Accept" to "application/vnd.github+json", "X-GitHub-Api-Version" to "2022-11-28", "Authorization" to "Bearer ${token.trim()}"
    )

    private fun api(path: String, method: String = "GET", body: Map<String, Any?>? = null, timeoutMs: Int = 25_000): Net.Resp {
        // GETs get a cache-buster: Net keeps GitHub GETs for a few minutes, and we poll states that change.
        val url = "https://api.github.com$path" + if (method == "GET") (if (path.contains('?')) "&" else "?") + "mx=" + System.currentTimeMillis() else ""
        return Net.request(url, method, headers() + if (body != null) mapOf("Content-Type" to "application/json") else emptyMap(), body?.let { PJson.str(it) }, timeoutMs = timeoutMs)
    }

    private fun ok(r: Net.Resp): Net.Resp = if (r.ok) r else throw GhError(reason(r.code, r.body), r.code)

    /** Scopes of this sign-in (classic tokens / OAuth); null when GitHub doesn't say (fine-grained tokens). */
    fun scopes(): Set<String>? {
        val r = ok(api("/user"))
        val h = r.headers["x-oauth-scopes"] ?: return null
        return h.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun login(): String = PJson.obj(ok(api("/user")).body).str("login") ?: throw GhError("GitHub didn't say who you are.")

    /** Makes sure the private repo exists and holds [files] (path → content). Returns the repo id. */
    fun ensureRepo(owner: String, files: Map<String, String>): Long {
        var r = api("/repos/$owner/$REPO")
        if (r.code == 404) {
            r = ok(api("/user/repos", "POST", mapOf(
                "name" to REPO, "private" to true, "auto_init" to true,
                "description" to "MAGIN X Linux: your own Codespace for the AI (made by the MAGIN X app). Keep it private."
            )))
            Thread.sleep(1500) // the first commit takes a moment
        } else ok(r)
        val repo = PJson.obj(r.body)
        val id = (repo?.get("id") as? Number)?.toLong() ?: throw GhError("GitHub didn't return the repository id.")
        if (repo.obj("permissions")?.get("push") == false) throw GhError("MAGIN X can't write to $owner/$REPO.")
        for ((path, content) in files) putFile(owner, path, content)
        return id
    }

    /** Creates or updates one file on the default branch, only when it changed. */
    fun putFile(owner: String, path: String, content: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        val cur = api("/repos/$owner/$REPO/contents/$path")
        val sha = if (cur.ok) PJson.obj(cur.body).str("sha") else null
        if (sha != null && sha == blobSha(bytes)) return
        val body = linkedMapOf<String, Any?>("message" to "MAGIN X: update $path", "content" to B64.encode(bytes))
        if (sha != null) body["sha"] = sha
        ok(api("/repos/$owner/$REPO/contents/$path", "PUT", body))
    }

    private fun space(o: Map<String, Any?>?): Space? {
        o ?: return null
        val name = o.str("name") ?: return null
        return Space(name, o.str("state").orEmpty(), o.str("web_url").orEmpty(), o.obj("machine").str("name").orEmpty(), o.obj("repository").str("full_name").orEmpty())
    }

    /** The user's MAGIN X codespace, if there is one. */
    fun find(owner: String): Space? {
        val r = ok(api("/user/codespaces?per_page=100"))
        return PJson.obj(r.body).list("codespaces").mapNotNull { space(it.asObj()) }
            .firstOrNull { it.repo.equals("$owner/$REPO", ignoreCase = true) }
    }

    fun create(repoId: Long): Space {
        val base = linkedMapOf<String, Any?>(
            "repository_id" to repoId, "ref" to "main", "idle_timeout_minutes" to 30,
            "retention_period_minutes" to 43_200, "display_name" to "MAGIN X Linux"
        )
        var r = api("/user/codespaces", "POST", base + ("machine" to MACHINE), timeoutMs = 60_000)
        if (r.code == 400 || r.code == 422) r = api("/user/codespaces", "POST", base, timeoutMs = 60_000) // machine name not offered: let GitHub pick
        return space(PJson.obj(ok(r).body)) ?: throw GhError("GitHub didn't return the codespace.")
    }

    fun get(name: String): Space = space(PJson.obj(ok(api("/user/codespaces/$name")).body)) ?: throw GhError("Codespace not found.")

    fun start(name: String): Space? = space(PJson.obj(ok(api("/user/codespaces/$name/start", "POST", emptyMap(), 60_000)).body))

    fun stop(name: String) { ok(api("/user/codespaces/$name/stop", "POST", emptyMap())) }

    fun delete(name: String) { ok(api("/user/codespaces/$name", "DELETE")) }

    /** The bridge's address the codespace last reported: (url, started at ms, pair code). */
    fun address(owner: String): Triple<String, Long, String>? {
        val r = api("/repos/$owner/$REPO/contents/url.json?ref=$STATE_BRANCH")
        if (!r.ok) return null
        val raw = PJson.obj(r.body).str("content") ?: return null
        val o = PJson.obj(String(Base64Lite.decode(raw.replace("\n", "")), Charsets.UTF_8)) ?: return null
        val url = o.str("url")?.takeIf { it.startsWith("https://") } ?: return null
        return Triple(url, (o["started"] as? Number)?.toLong() ?: 0L, o.str("pair").orEmpty())
    }

    /** Free hours left is not in the API for personal accounts; this is the closest: the codespace's machine cores. */
    fun cores(s: Space): Int = PJson.obj(ok(api("/user/codespaces/${s.name}")).body).obj("machine").int("cpus") ?: 2
}

/**
 * The owner's Vercel Sandbox (Owner Console → Linux → cloud), through maginx-apps.vercel.app/api/linux, which checks
 * the per-person monthly minutes and the owner's kill switch before it creates a sandbox.
 */
object CloudLinux {
    const val ENDPOINT = "https://maginx-apps.vercel.app/api/linux"

    data class Session(val url: String, val secret: String, val minutesLeft: Int, val expiresAt: Long, val ports: List<Int>)

    class CloudError(message: String) : Exception(message)

    private fun post(body: Map<String, Any?>, timeoutMs: Int): Map<String, Any?> {
        val r = try {
            Net.request(ENDPOINT, "POST", mapOf("Content-Type" to "application/json"), PJson.str(body), timeoutMs = timeoutMs)
        } catch (e: Exception) {
            throw CloudError("Couldn't reach the MAGIN X cloud (${e.message ?: "no connection"}).")
        }
        val o = PJson.obj(r.body) ?: throw CloudError("The MAGIN X cloud answered HTTP ${r.code}.")
        if (!r.ok || o["ok"] != true) throw CloudError(o.str("error") ?: "The MAGIN X cloud answered HTTP ${r.code}.")
        return o
    }

    fun start(install: String): Session {
        val o = post(mapOf("action" to "start", "install" to install), 90_000)
        return Session(
            o.str("url") ?: throw CloudError("No address came back."), o.str("secret") ?: throw CloudError("No key came back."),
            o.int("minutes_left") ?: 0, (o["expires"] as? Number)?.toLong() ?: 0L,
            o.list("ports").mapNotNull { (it as? Number)?.toInt() }
        )
    }

    fun stop(install: String) { runCatching { post(mapOf("action" to "stop", "install" to install), 30_000) } }

    /** (minutes left this month, cloud on) without starting anything. */
    fun quota(install: String): Pair<Int, Boolean> {
        val o = post(mapOf("action" to "status", "install" to install), 20_000)
        return (o.int("minutes_left") ?: 0) to (o["cloud"] == true)
    }
}
