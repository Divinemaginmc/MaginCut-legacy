package com.absolute.maginx.plugins

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * MCP authorization (spec 2025-06-18): OAuth 2.1 sign-in for remote MCP servers that answer HTTP 401.
 *
 *  1. 401 + `WWW-Authenticate: Bearer resource_metadata="…"` -> Protected Resource Metadata (RFC 9728)
 *  2. `authorization_servers[0]` -> Authorization Server Metadata (RFC 8414, or OpenID discovery)
 *  3. Dynamic Client Registration (RFC 7591) as a public client (no secret) with the app's redirect URI
 *  4. Browser sign-in: authorization code + PKCE S256 + `resource` (RFC 8707); the browser comes back to
 *     [REDIRECT], which MainActivity catches
 *  5. Code -> access/refresh tokens; the refresh token renews the access token when it expires
 *
 * Pure JVM (uses [Net]) so it runs in unit tests and the CI probe. Blocking: call from a background thread.
 * The app never sees the user's password: sign-in happens on the server's own page in the browser.
 */
object McpAuth {
    /** RFC 8252 private-use scheme (reverse domain of the app id). Registered in AndroidManifest.xml. */
    const val REDIRECT = "com.absolute.maginx:/oauth"
    const val CLIENT_NAME = "MAGIN X"

    class AuthError(msg: String) : java.io.IOException(msg)

    /** Where to sign in for one MCP server. */
    data class Server(
        val resource: String,
        val authorize: String,
        val token: String,
        val register: String?,
        val revoke: String?,
        val scope: String
    )

    /** A sign-in that is waiting for the browser to come back. Saved to disk: Android may kill the app meanwhile. */
    data class Pending(
        val pluginId: String,
        val state: String,
        val verifier: String,
        val clientId: String,
        val server: Server,
        val url: String,
        val created: Long = System.currentTimeMillis()
    ) {
        fun stale(now: Long = System.currentTimeMillis()) = now - created > 20 * 60_000L
    }

    data class Tokens(
        val access: String,
        val refresh: String,
        /** Epoch ms; 0 = the server didn't say. */
        val expiresAt: Long,
        val clientId: String,
        val tokenUrl: String,
        val revokeUrl: String,
        val resource: String,
        val scope: String
    ) {
        fun expired(now: Long = System.currentTimeMillis()) = expiresAt > 0 && now > expiresAt - 60_000L
    }

    // ------------------------------------------------------------------ discovery

    /** `Bearer realm="x", resource_metadata="https://…", scope="read install"` -> map of the parameters. */
    fun parseChallenge(header: String?): Map<String, String> {
        if (header.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        Regex("([A-Za-z_][\\w-]*)\\s*=\\s*(?:\"([^\"]*)\"|([^\\s,]+))").findAll(header).forEach { m ->
            out.putIfAbsent(m.groupValues[1].lowercase(), m.groupValues[2].ifEmpty { m.groupValues[3] })
        }
        return out
    }

    private fun originOf(u: URI) = "${u.scheme}://${u.rawAuthority}"

    private fun getJson(url: String): Map<String, Any?>? = runCatching {
        val r = Net.request(url, headers = mapOf("Accept" to "application/json", "MCP-Protocol-Version" to McpClient.PROTOCOL), timeoutMs = 15_000, maxBytes = 500_000)
        if (r.ok) PJson.obj(r.body) else null
    }.getOrNull()

    private fun requireHttps(url: String, what: String): String {
        val u = runCatching { URI(url) }.getOrNull()
        val local = u?.host == "localhost" || u?.host == "127.0.0.1"
        if (u == null || (u.scheme != "https" && !(u.scheme == "http" && local))) throw AuthError("The server's $what isn't a secure https address, so MAGIN X won't use it.")
        return url
    }

    /** Finds the sign-in endpoints for [mcpUrl]. [challenge] = the 401's WWW-Authenticate header, if any. */
    fun discover(mcpUrl: String, challenge: String?): Server {
        val ch = parseChallenge(challenge)
        val mu = URI(mcpUrl)
        val origin = originOf(mu)
        val path = mu.rawPath.orEmpty().trimEnd('/')
        val prmUrls = listOfNotNull(
            ch["resource_metadata"],
            if (path.isNotEmpty()) "$origin/.well-known/oauth-protected-resource$path" else null,
            "$origin/.well-known/oauth-protected-resource"
        ).distinct()
        var prm: Map<String, Any?>? = null
        for (u in prmUrls) { prm = getJson(u); if (prm != null) break }

        val asUrl = (prm.list("authorization_servers").firstOrNull() as? String)?.trimEnd('/') ?: origin
        val au = runCatching { URI(asUrl) }.getOrElse { throw AuthError("The server named an invalid sign-in server: $asUrl") }
        val aOrigin = originOf(au)
        val aPath = au.rawPath.orEmpty().trimEnd('/')
        val metaUrls = listOf(
            "$aOrigin/.well-known/oauth-authorization-server$aPath",
            "$aOrigin/.well-known/openid-configuration$aPath",
            "$aOrigin$aPath/.well-known/openid-configuration"
        ).distinct()
        var meta: Map<String, Any?>? = null
        for (u in metaUrls) { val m = getJson(u); if (m.str("authorization_endpoint") != null) { meta = m; break } }

        val scope = ch["scope"] ?: prm.list("scopes_supported").mapNotNull { it as? String }.joinToString(" ")
        val resource = prm.str("resource")?.takeIf { it.startsWith("http") } ?: mcpUrl
        if (meta == null) {
            if (prm == null && ch.isEmpty()) throw AuthError("This server asked for a key but doesn't offer a sign-in page. Add its key in the plugin's settings instead.")
            // Spec 2025-03-26 servers without metadata: default endpoints on the sign-in server's origin.
            return Server(resource, "$aOrigin/authorize", "$aOrigin/token", "$aOrigin/register", null, scope)
        }
        val methods = meta.list("code_challenge_methods_supported").mapNotNull { it as? String }
        if (methods.isNotEmpty() && "S256" !in methods) throw AuthError("This server's sign-in doesn't support PKCE (S256), which MAGIN X requires.")
        return Server(
            resource = resource,
            authorize = requireHttps(meta.str("authorization_endpoint")!!, "sign-in page"),
            token = requireHttps(meta.str("token_endpoint") ?: throw AuthError("The server's sign-in setup has no token endpoint."), "token endpoint"),
            register = meta.str("registration_endpoint")?.let { requireHttps(it, "registration endpoint") },
            revoke = meta.str("revocation_endpoint"),
            scope = scope
        )
    }

    /** Dynamic Client Registration as a public app. Returns the client_id. */
    fun register(server: Server, redirect: String = REDIRECT): String {
        val reg = server.register ?: throw AuthError(
            "This server doesn't let apps register themselves, so MAGIN X can't sign in to it. If it offers an API key, add the key in the plugin's settings."
        )
        val body = linkedMapOf<String, Any?>(
            "client_name" to CLIENT_NAME,
            "client_uri" to "https://absolution-app.vercel.app",
            "redirect_uris" to listOf(redirect),
            "grant_types" to listOf("authorization_code", "refresh_token"),
            "response_types" to listOf("code"),
            "token_endpoint_auth_method" to "none"
        )
        if (server.scope.isNotBlank()) body["scope"] = server.scope
        val r = Net.request(reg, "POST", mapOf("Content-Type" to "application/json", "Accept" to "application/json"), PJson.str(body), timeoutMs = 20_000)
        val j = PJson.obj(r.body)
        if (!r.ok) throw AuthError("The server refused to register MAGIN X (HTTP ${r.code}${errorText(j)?.let { ": $it" } ?: ""}).")
        return j.str("client_id")?.takeIf { it.isNotBlank() } ?: throw AuthError("The server registered MAGIN X but sent no client id.")
    }

    // ------------------------------------------------------------------ sign-in

    private val rng = SecureRandom()

    /** base64url without padding (RFC 4648 §5). Hand-rolled: java.util.Base64 needs API 26 and minSdk is 24. */
    fun b64url(b: ByteArray): String {
        val abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val sb = StringBuilder((b.size * 4 + 2) / 3)
        var i = 0
        while (i < b.size) {
            val n = (b[i].toInt() and 0xff shl 16) or ((if (i + 1 < b.size) b[i + 1].toInt() and 0xff else 0) shl 8) or (if (i + 2 < b.size) b[i + 2].toInt() and 0xff else 0)
            sb.append(abc[n shr 18 and 63]).append(abc[n shr 12 and 63])
            if (i + 1 < b.size) sb.append(abc[n shr 6 and 63])
            if (i + 2 < b.size) sb.append(abc[n and 63])
            i += 3
        }
        return sb.toString()
    }

    fun randomUrlSafe(bytes: Int): String = b64url(ByteArray(bytes).also { rng.nextBytes(it) })

    fun s256(verifier: String): String = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    /** The browser link for signing in, with fresh PKCE and state. */
    fun authorizeUrl(server: Server, clientId: String, state: String, verifier: String, redirect: String = REDIRECT): String {
        val q = linkedMapOf(
            "response_type" to "code",
            "client_id" to clientId,
            "redirect_uri" to redirect,
            "code_challenge" to s256(verifier),
            "code_challenge_method" to "S256",
            "state" to state,
            "resource" to server.resource
        )
        if (server.scope.isNotBlank()) q["scope"] = server.scope
        val sep = if (server.authorize.contains('?')) "&" else "?"
        return server.authorize + sep + q.entries.joinToString("&") { "${it.key}=${Net.enc(it.value)}" }
    }

    fun begin(pluginId: String, server: Server, clientId: String): Pending {
        val verifier = randomUrlSafe(48)
        val state = randomUrlSafe(24)
        return Pending(pluginId, state, verifier, clientId, server, authorizeUrl(server, clientId, state, verifier))
    }

    /** Exchanges the code the browser brought back for tokens. */
    fun finish(p: Pending, code: String): Tokens =
        tokenCall(p.server.token, linkedMapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to REDIRECT,
            "client_id" to p.clientId,
            "code_verifier" to p.verifier,
            "resource" to p.server.resource
        ), p.clientId, p.server.revoke.orEmpty(), p.server.resource, p.server.scope, previousRefresh = "")

    /** Renews the access token. Throws [AuthError] when the server says the sign-in is no longer valid. */
    fun refresh(t: Tokens): Tokens {
        if (t.refresh.isBlank()) throw AuthError("Signed out: the sign-in has expired.")
        val form = linkedMapOf("grant_type" to "refresh_token", "refresh_token" to t.refresh, "client_id" to t.clientId, "resource" to t.resource)
        return tokenCall(t.tokenUrl, form, t.clientId, t.revokeUrl, t.resource, t.scope, previousRefresh = t.refresh)
    }

    /** Best effort: tells the server to forget the token (when it offers revocation). */
    fun revoke(t: Tokens) {
        if (t.revokeUrl.isBlank()) return
        runCatching {
            val token = t.refresh.ifBlank { t.access }
            Net.request(t.revokeUrl, "POST", mapOf("Content-Type" to "application/x-www-form-urlencoded"), form(mapOf("token" to token, "client_id" to t.clientId)), timeoutMs = 10_000)
        }
    }

    private fun form(m: Map<String, String>) = m.entries.joinToString("&") { "${Net.enc(it.key)}=${Net.enc(it.value)}" }

    private fun errorText(j: Map<String, Any?>?): String? = j.str("error_description") ?: j.str("error") ?: j.str("message")

    private fun tokenCall(
        url: String, params: Map<String, String>, clientId: String, revoke: String, resource: String, scope: String, previousRefresh: String
    ): Tokens {
        val r = Net.request(url, "POST", mapOf("Content-Type" to "application/x-www-form-urlencoded", "Accept" to "application/json"), form(params), timeoutMs = 20_000)
        val j = PJson.obj(r.body)
        if (!r.ok || j.str("access_token").isNullOrBlank()) {
            val why = errorText(j) ?: "HTTP ${r.code}"
            throw AuthError(if (j.str("error") == "invalid_grant") "The sign-in expired or was cancelled. Sign in again." else "Sign-in failed: $why")
        }
        val type = j.str("token_type").orEmpty()
        if (type.isNotEmpty() && !type.equals("bearer", ignoreCase = true)) throw AuthError("The server sent a $type token; MAGIN X only supports bearer tokens.")
        val expiresIn = j.str("expires_in")?.toDoubleOrNull()?.toLong() ?: 0L
        return Tokens(
            access = j.str("access_token")!!,
            refresh = j.str("refresh_token")?.takeIf { it.isNotBlank() } ?: previousRefresh,
            expiresAt = if (expiresIn > 0) System.currentTimeMillis() + expiresIn * 1000 else 0L,
            clientId = clientId,
            tokenUrl = url,
            revokeUrl = revoke,
            resource = resource,
            scope = j.str("scope") ?: scope
        )
    }

    // ------------------------------------------------------------------ storage (maps for PJson)

    fun toMap(s: Server): Map<String, Any?> = mapOf(
        "resource" to s.resource, "authorize" to s.authorize, "token" to s.token, "register" to s.register, "revoke" to s.revoke, "scope" to s.scope
    )

    fun serverFrom(m: Map<String, Any?>?): Server? {
        val authorize = m.str("authorize") ?: return null
        val token = m.str("token") ?: return null
        return Server(m.str("resource").orEmpty(), authorize, token, m.str("register"), m.str("revoke"), m.str("scope").orEmpty())
    }

    fun toMap(p: Pending): Map<String, Any?> = mapOf(
        "plugin" to p.pluginId, "state" to p.state, "verifier" to p.verifier, "client_id" to p.clientId,
        "server" to toMap(p.server), "url" to p.url, "created" to p.created
    )

    fun pendingFrom(m: Map<String, Any?>?): Pending? {
        val server = serverFrom(m.obj("server")) ?: return null
        return Pending(
            m.str("plugin") ?: return null, m.str("state") ?: return null, m.str("verifier") ?: return null,
            m.str("client_id") ?: return null, server, m.str("url").orEmpty(), m.str("created")?.toDoubleOrNull()?.toLong() ?: 0L
        )
    }

    fun toMap(t: Tokens): Map<String, Any?> = mapOf(
        "access" to t.access, "refresh" to t.refresh, "expires_at" to t.expiresAt, "client_id" to t.clientId,
        "token_url" to t.tokenUrl, "revoke_url" to t.revokeUrl, "resource" to t.resource, "scope" to t.scope
    )

    fun tokensFrom(m: Map<String, Any?>?): Tokens? {
        val access = m.str("access")?.takeIf { it.isNotBlank() } ?: return null
        return Tokens(
            access, m.str("refresh").orEmpty(), m.str("expires_at")?.toDoubleOrNull()?.toLong() ?: 0L, m.str("client_id").orEmpty(),
            m.str("token_url").orEmpty(), m.str("revoke_url").orEmpty(), m.str("resource").orEmpty(), m.str("scope").orEmpty()
        )
    }
}
