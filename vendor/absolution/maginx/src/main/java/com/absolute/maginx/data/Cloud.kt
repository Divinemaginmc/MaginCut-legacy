package com.absolute.maginx.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** The Google account a MAGIN X user signed in with (chat sync). */
data class MxAccount(val email: String, val name: String, val picture: String)

/** One chat as stored in the cloud: [blob] is the same JSON the phone keeps in files/threads, null when deleted. */
data class CloudChat(val id: String, val updated: Long, val deleted: Boolean, val blob: String?)

/**
 * MAGIN X cloud (Supabase, the same project as Absolution's owner dashboard).
 *
 * Every call is a validated SECURITY DEFINER RPC (supabase/migrations/20261204_maginx_cloud.sql):
 * tables have RLS on with no policies, so the publishable key can't read anything directly.
 *  - Google sign-in: the maginx-auth edge function verifies the Google ID token and returns an mxs_ session.
 *  - Chat sync: mx_chats_pull / mx_chat_put / mx_chat_delete, keyed by that session.
 *  - Telemetry + announcements: mx_heartbeat (no chat content, just counts + device + version).
 *  - Owner console: admin_login (owner passphrase -> ost_ session) and admin_mx_* RPCs.
 * Never throws; every function returns null / false when offline or not configured.
 */
class Cloud(baseUrl: String, private val apiKey: String) {
    private val base = baseUrl.trim().trimEnd('/')
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(40, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val slow: OkHttpClient = http.newBuilder()
        .readTimeout(120, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()

    val configured: Boolean get() = base.startsWith("https://") && apiKey.isNotBlank()

    private fun post(path: String, body: JSONObject, client: OkHttpClient = http): Pair<Int, String>? {
        if (!configured) return null
        return runCatching {
            val req = Request.Builder()
                .url("$base$path")
                .header("apikey", apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(body.toString().toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { r -> r.code to (r.body?.string().orEmpty()) }
        }.getOrNull()
    }

    private fun rpc(fn: String, body: JSONObject): JSONObject? {
        val (code, text) = post("/rest/v1/rpc/$fn", body) ?: return null
        if (code !in 200..299) return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    // ------------------------------------------------------------------ account

    sealed class SignIn {
        data class Ok(val token: String, val account: MxAccount) : SignIn()
        data class Fail(val message: String) : SignIn()
    }

    fun signInWithGoogle(idToken: String): SignIn {
        val res = post("/functions/v1/maginx-auth", JSONObject().put("id_token", idToken))
            ?: return SignIn.Fail("No connection to the MAGIN X account server.")
        val o = runCatching { JSONObject(res.second) }.getOrNull()
            ?: return SignIn.Fail("Account server error (${res.first}).")
        if (!o.optBoolean("ok")) return SignIn.Fail(o.optString("error").ifBlank { "Sign-in failed (${res.first})." })
        val tok = o.optString("token")
        if (!tok.startsWith("mxs_")) return SignIn.Fail("Sign-in failed: no session.")
        return SignIn.Ok(tok, MxAccount(o.optString("email"), o.optString("name"), o.optString("picture")))
    }

    /** MAGIN X's own accounts (email + password), checked by mx_login / mx_register in the database. */
    fun signInWithPassword(email: String, password: String, register: Boolean, name: String = ""): SignIn {
        val o = if (register) rpc("mx_register", JSONObject().put("p_email", email.trim()).put("p_password", password).put("p_name", name.trim()))
        else rpc("mx_login", JSONObject().put("p_email", email.trim()).put("p_password", password))
        if (o == null) return SignIn.Fail("No connection to the MAGIN X account server.")
        if (!o.optBoolean("ok")) return SignIn.Fail(o.optString("error").ifBlank { "Sign-in failed." })
        val tok = o.optString("token")
        if (!tok.startsWith("mxs_")) return SignIn.Fail("Sign-in failed: no session.")
        return SignIn.Ok(tok, MxAccount(o.optString("email"), o.optString("name"), o.optString("picture")))
    }

    /** Null = changed; otherwise the error to show. */
    fun changePassword(token: String, old: String, new: String): String? {
        val o = rpc("mx_password_change", JSONObject().put("p_tok", token).put("p_old", old).put("p_new", new)) ?: return "No connection"
        return if (o.optBoolean("ok")) null else o.optString("error").ifBlank { "Failed" }
    }

    /** Null = offline; Fail("signed_out") = the session expired or the account was deleted. */
    fun me(token: String): Pair<MxAccount, Int>? {
        val o = rpc("mx_me", JSONObject().put("p_tok", token)) ?: return null
        if (!o.optBoolean("ok")) return MxAccount("", "", "") to -1
        return MxAccount(o.optString("email"), o.optString("name"), o.optString("picture")) to o.optInt("chats")
    }

    fun logout(token: String) { rpc("mx_logout", JSONObject().put("p_tok", token)) }

    fun deleteAccount(token: String): Boolean =
        rpc("mx_delete_account", JSONObject().put("p_tok", token))?.optBoolean("ok") == true

    // ------------------------------------------------------------------ chat sync

    /** Changes newer than [since], oldest first (max 150 per page). Null = offline/expired. */
    fun pull(token: String, since: Long): List<CloudChat>? {
        val o = rpc("mx_chats_pull", JSONObject().put("p_tok", token).put("p_since", since)) ?: return null
        if (!o.optBoolean("ok")) return null
        val arr = o.optJSONArray("chats") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val c = arr.getJSONObject(i)
            CloudChat(c.optString("id"), c.optLong("updated"), c.optBoolean("deleted"), if (c.isNull("blob")) null else Pack.unpack(c.optString("blob")))
        }
    }

    fun put(token: String, id: String, updated: Long, blob: String): Boolean {
        val o = rpc("mx_chat_put", JSONObject().put("p_tok", token).put("p_id", id).put("p_updated", updated).put("p_blob", Pack.pack(blob)))
            ?: return false
        // A chat the server will never take (too big / limit) must not block the rest of the queue.
        return o.optBoolean("ok") || o.optString("error") in setOf("too big", "bad id", "chat limit")
    }

    fun delete(token: String, id: String, at: Long): Boolean =
        rpc("mx_chat_delete", JSONObject().put("p_tok", token).put("p_id", id).put("p_at", at))?.optBoolean("ok") == true

    // ------------------------------------------------------------------ telemetry, announcements, reports

    /** A new MAGIN X build attached to an announcement (Owner Console → "This is an update"). */
    data class Update(
        val version: String, val build: Int, val size: Long, val sha256: String, val fileName: String,
        val parts: List<Pair<String, Long>>
    )

    data class Announcement(val id: Long, val title: String, val body: String, val update: Update? = null)

    private fun parseAnnouncement(o: JSONObject?): Announcement? {
        val a = o?.optJSONObject("announcement") ?: return null
        val u = a.optJSONObject("update")?.let { j ->
            val arr = j.optJSONArray("parts")
            val parts = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                arr?.optJSONObject(i)?.let { p -> p.optString("url").takeIf { it.startsWith("https://") }?.let { it to p.optLong("size") } }
            }
            val sha = j.optString("sha256").lowercase()
            if (parts.isEmpty() || j.optInt("build") <= 0 || !Regex("^[0-9a-f]{64}$").matches(sha)) null
            else Update(j.optString("version"), j.optInt("build"), j.optLong("size"), sha, j.optString("file_name").ifBlank { "MAGIN-X.apk" }, parts)
        }
        return Announcement(a.optLong("id"), a.optString("title"), a.optString("body"), u)
    }

    /** The live announcement without recording anything (for phones with usage stats off). */
    fun announcement(): Announcement? = parseAnnouncement(rpc("mx_announcement", JSONObject()))

    /** Returns the live owner announcement (if any), or null. */
    fun heartbeat(
        install: String, token: String?, version: String, device: String, android: String,
        locale: String, newSession: Boolean, msgs: Int, persona: String
    ): Announcement? {
        val o = rpc("mx_heartbeat", JSONObject()
            .put("p_install", install).put("p_tok", token ?: JSONObject.NULL).put("p_version", version)
            .put("p_device", device).put("p_android", android).put("p_locale", locale)
            .put("p_new_session", newSession).put("p_msgs", msgs).put("p_persona", persona)) ?: return null
        return parseAnnouncement(o)
    }

    /**
     * Owner-managed extras (Owner Console → MAGIN X cloud): plugins, skills, image templates and whether the
     * MAGIN X cloud engine is on. [ver] = the version this phone already has; the answer is {"same": true} when
     * nothing changed. Never contains engine names. Null = offline.
     */
    /** Vibe Studio: publishes (or updates, with its token) one app page; the answer has slug, token and the live url. */
    fun appPublish(install: String, slug: String?, token: String?, name: String, html: String): JSONObject? {
        val (code, text) = post(
            "/rest/v1/rpc/mx_app_publish",
            JSONObject().put("p_install", install).put("p_slug", slug ?: JSONObject.NULL).put("p_token", token ?: JSONObject.NULL)
                .put("p_name", name).put("p_html", html),
            slow
        ) ?: return null
        if (code !in 200..299) return JSONObject().put("ok", false).put("error", "Publishing failed ($code)")
        return runCatching { JSONObject(text) }.getOrNull()
    }

    fun appDelete(slug: String, token: String): Boolean =
        rpc("mx_app_delete", JSONObject().put("p_slug", slug).put("p_token", token))?.optBoolean("ok") == true

    fun remote(install: String, ver: Long): JSONObject? =
        rpc("mx_remote", JSONObject().put("p_install", install).put("p_ver", if (ver > 0) ver else JSONObject.NULL))?.takeIf { it.optBoolean("ok") }

    /**
     * The AI Brain (people, groups, lore, rules) from the Owner Console. {same: true} when [ver] is current.
     * Can be large: the slow client is used and OkHttp un-gzips it. Null = offline.
     */
    fun brain(install: String, ver: Long): JSONObject? {
        val (code, text) = post("/rest/v1/rpc/mx_brain", JSONObject().put("p_install", install).put("p_ver", if (ver > 0) ver else JSONObject.NULL), slow) ?: return null
        if (code !in 200..299) return null
        return runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.optBoolean("ok") }
    }

    /** A report with the whole chat ([thread]) and debug info, shown in the Owner Console → Reported chats. */
    fun report2(install: String, token: String?, kind: String, body: String, version: String, thread: JSONObject?, debug: JSONObject?): Boolean =
        rpc("mx_report2", JSONObject().put("p_install", install).put("p_tok", token ?: JSONObject.NULL).put("p_kind", kind)
            .put("p_body", body).put("p_version", version).put("p_thread", thread ?: JSONObject.NULL).put("p_debug", debug ?: JSONObject.NULL))
            ?.optBoolean("ok") == true

    fun report(install: String, token: String?, kind: String, body: String, version: String): Boolean =
        rpc("mx_report", JSONObject().put("p_install", install).put("p_tok", token ?: JSONObject.NULL)
            .put("p_kind", kind).put("p_body", body).put("p_version", version))?.optBoolean("ok") == true

    // ------------------------------------------------------------------ Cloud FLUX proxy (Cloudflare #1 -> NVIDIA #2)

    sealed class Hd {
        data class Ok(val bytes: ByteArray, val model: String, val left: Int) : Hd()
        data class Fail(val message: String) : Hd()
    }

    /**
     * Calls the Supabase Edge `maginx-image` proxy (Cloudflare Workers AI FLUX #1 -> NVIDIA NIM FLUX #2).
     * Works with or without Google sign-in via [install], keeping provider API keys server-side out of the APK.
     */
    fun proxyImage(install: String, token: String?, prompt: String, aspect: String, fast: Boolean = false): Hd {
        val payload = JSONObject()
            .put("install", install)
            .put("prompt", prompt)
            .put("aspect", aspect)
            .put("fast", fast)
        if (!token.isNullOrBlank()) payload.put("token", token)
        val res = post("/functions/v1/maginx-image", payload, slow)
            ?: return Hd.Fail("No connection")
        val o = runCatching { JSONObject(res.second) }.getOrNull() ?: return Hd.Fail("Image proxy ${res.first}")
        if (!o.optBoolean("ok")) return Hd.Fail(o.optString("error").ifBlank { "Image proxy ${res.first}" })
        val bytes = runCatching { android.util.Base64.decode(o.optString("b64"), android.util.Base64.DEFAULT) }.getOrNull()
        if (bytes == null || bytes.size < 1000) return Hd.Fail("Image proxy returned empty image")
        return Hd.Ok(bytes, o.optString("model", "Cloudflare FLUX"), o.optInt("left", -1))
    }

    fun hdImage(token: String, prompt: String, aspect: String, fast: Boolean = false): Hd =
        proxyImage("", token, prompt, aspect, fast)

    // ------------------------------------------------------------------ owner console

    /** Owner passphrase -> ost_ session token (12 h). Left = error message. */
    fun ownerLogin(passphrase: String): Pair<String?, String?> {
        val o = rpc("admin_login", JSONObject().put("p_key", passphrase)) ?: return null to "No connection"
        return if (o.optBoolean("ok")) o.optString("token") to null else null to o.optString("error").ifBlank { "Wrong passphrase." }
    }

    fun ownerLogout(token: String) { rpc("admin_logout", JSONObject().put("p_key", token)) }

    /** The whole console payload, or an object with "error". Null = offline. */
    fun ownerOverview(token: String): JSONObject? = rpc("admin_mx_overview", JSONObject().put("p_key", token))

    fun ownerAnnounce(token: String, title: String, body: String, hours: Int, isUpdate: Boolean = false): String? {
        val o = rpc("admin_mx_announce2", JSONObject().put("p_key", token).put("p_title", title).put("p_body", body).put("p_hours", hours).put("p_update", isUpdate))
            ?: return "No connection"
        return if (o.optBoolean("ok")) null else o.optString("error").ifBlank { "Failed" }
    }

    fun ownerEndAnnouncement(token: String, id: Long?): Boolean =
        rpc("admin_mx_end_announcement", JSONObject().put("p_key", token).put("p_id", id ?: JSONObject.NULL))?.optBoolean("ok") == true

    fun ownerReportDone(token: String, id: Long): Boolean =
        rpc("admin_mx_report_done", JSONObject().put("p_key", token).put("p_id", id))?.optBoolean("ok") == true
}

/** Pure merge rule for chat sync (unit-tested): which cloud changes to apply on this phone. */
object SyncMerge {
    sealed class Action {
        data class Upsert(val id: String, val blob: String) : Action()
        data class Remove(val id: String) : Action()
    }

    /**
     * [dirty] = chats changed on this phone that haven't been uploaded yet: the phone wins for those
     * (they're pushed next with a newer stamp). Everything else from the cloud is applied.
     */
    fun plan(remote: List<CloudChat>, localIds: Set<String>, dirty: Set<String>): List<Action> =
        remote.mapNotNull { c ->
            when {
                c.id in dirty -> null
                c.deleted || c.blob == null -> if (c.id in localIds) Action.Remove(c.id) else null
                else -> Action.Upsert(c.id, c.blob)
            }
        }
}

/**
 * Chats travel to the account gzip-compressed and base64-encoded with a "gz1:" prefix. Chat JSON is mostly text
 * and shrinks 3-6x, so syncing is faster on mobile data and big chats stay far under the server's size limit.
 * Plain blobs uploaded by older versions still read fine.
 */
object Pack {
    private const val PREFIX = "gz1:"

    fun pack(s: String): String = runCatching {
        val bos = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(bos).use { it.write(s.toByteArray(Charsets.UTF_8)) }
        PREFIX + android.util.Base64.encodeToString(bos.toByteArray(), android.util.Base64.NO_WRAP)
    }.getOrDefault(s)

    fun unpack(s: String): String = if (!s.startsWith(PREFIX)) s else runCatching {
        val raw = android.util.Base64.decode(s.substring(PREFIX.length), android.util.Base64.NO_WRAP)
        java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(raw)).use { it.readBytes().toString(Charsets.UTF_8) }
    }.getOrDefault(s)
}
