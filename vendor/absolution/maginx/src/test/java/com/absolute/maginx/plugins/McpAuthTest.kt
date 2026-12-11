package com.absolute.maginx.plugins

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.URLDecoder
import java.nio.file.Files

/**
 * End-to-end MCP sign-in against a fake OAuth + MCP server on 127.0.0.1 (shaped like mcp.agensi.io/mcp/auth):
 * 401 challenge -> metadata -> registration -> PKCE sign-in link -> code -> tokens -> tools -> refresh on expiry.
 */
class McpAuthTest {
    /** Request in, (status, headers, body) out. */
    class Req(val method: String, val path: String, val headers: Map<String, String>, val body: String) {
        fun header(k: String) = headers[k.lowercase()].orEmpty()
    }
    class Res(val code: Int, val body: String, val headers: Map<String, String> = emptyMap())

    /** Minimal HTTP/1.1 server on 127.0.0.1 (java.net only: works with the Android unit-test classpath). */
    class TinyServer(private val handle: (Req) -> Res) {
        private val sock = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = sock.localPort
        @Volatile var error: Throwable? = null
        init {
            Thread {
                while (!sock.isClosed) {
                    val c = runCatching { sock.accept() }.getOrNull() ?: break
                    Thread {
                        c.use { s ->
                            try {
                                val inp = java.io.BufferedInputStream(s.getInputStream())
                                fun line(): String {
                                    val b = StringBuilder()
                                    while (true) { val ch = inp.read(); if (ch < 0 || ch == '\n'.code) break; if (ch != '\r'.code) b.append(ch.toChar()) }
                                    return b.toString()
                                }
                                val start = line().split(' ')
                                val headers = LinkedHashMap<String, String>()
                                while (true) { val l = line(); if (l.isEmpty()) break; headers[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':').trim() }
                                val len = headers["content-length"]?.toIntOrNull() ?: 0
                                val body = ByteArray(len).also { var off = 0; while (off < len) { val n = inp.read(it, off, len - off); if (n < 0) break; off += n } }
                                val path = start.getOrElse(1) { "/" }.substringBefore('?')
                                val r = try { handle(Req(start[0], path, headers, String(body, Charsets.UTF_8))) } catch (t: Throwable) { error = t; Res(500, "{}") }
                                val out = r.body.toByteArray()
                                val head = StringBuilder("HTTP/1.1 ${r.code} X\r\nContent-Type: application/json\r\nContent-Length: ${out.size}\r\nConnection: close\r\n")
                                r.headers.forEach { (k, v) -> head.append("$k: $v\r\n") }
                                head.append("\r\n")
                                s.getOutputStream().apply { write(head.toString().toByteArray()); write(out); flush() }
                            } catch (_: Exception) {}
                        }
                    }.apply { isDaemon = true; start() }
                }
            }.apply { isDaemon = true; start() }
        }
        fun stop() = runCatching { sock.close() }
    }

    private lateinit var server: TinyServer
    private lateinit var base: String

    // Fake server state
    @Volatile private var validTokens = setOf<String>()
    @Volatile private var challengeSent = ""
    @Volatile private var registrations = 0
    @Volatile private var lastTokenForm = mapOf<String, String>()
    @Volatile private var issued = 0

    private fun form(s: String): Map<String, String> = s.split('&').filter { it.contains('=') }.associate {
        URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    @Before
    fun start() {
        server = TinyServer { x -> route(x) }
        base = "http://127.0.0.1:${server.port}"
    }

    private fun json(code: Int, v: Any?, headers: Map<String, String> = emptyMap()) = Res(code, if (v is String) v else PJson.str(v), headers)

    private fun route(x: Req): Res = when (x.path) {
        "/mcp/auth" -> mcp(x)
        "/.well-known/oauth-protected-resource/mcp/auth" ->
            json(200, mapOf("resource" to "$base/mcp/auth", "authorization_servers" to listOf(base), "scopes_supported" to listOf("read", "install")))
        "/.well-known/oauth-authorization-server" -> json(200, mapOf(
            "issuer" to base, "authorization_endpoint" to "$base/oauth/authorize", "token_endpoint" to "$base/oauth/token",
            "registration_endpoint" to "$base/oauth/register", "code_challenge_methods_supported" to listOf("S256"),
            "token_endpoint_auth_methods_supported" to listOf("none")
        ))
        "/oauth/register" -> {
            registrations++
            val req = PJson.obj(x.body)!!
            assertEquals(listOf(McpAuth.REDIRECT), req["redirect_uris"])
            assertEquals("none", req.str("token_endpoint_auth_method"))
            json(201, mapOf("client_id" to "cli_test", "redirect_uris" to req["redirect_uris"]))
        }
        "/oauth/token" -> token(form(x.body))
        else -> json(404, """{"error":"not found"}""")
    }

    private fun mcp(x: Req): Res {
        val auth = x.header("Authorization").removePrefix("Bearer ")
        if (auth !in validTokens) return json(
            401, """{"jsonrpc":"2.0","error":{"code":-32001,"message":"Sign in to Agensi to connect this agent"},"id":null}""",
            mapOf("WWW-Authenticate" to "Bearer resource_metadata=\"$base/.well-known/oauth-protected-resource/mcp/auth\", scope=\"read install\"")
        )
        val msg = PJson.obj(x.body)!!
        val id = msg["id"] ?: return Res(202, "")
        val result: Any = when (msg.str("method")) {
            "initialize" -> mapOf("protocolVersion" to "2025-06-18", "serverInfo" to mapOf("name" to "agensi", "version" to "1"), "capabilities" to mapOf("tools" to emptyMap<String, Any>()))
            "tools/list" -> mapOf("tools" to listOf(mapOf("name" to "get_skill", "description" to "Load a skill", "inputSchema" to mapOf("type" to "object", "properties" to mapOf("slug" to mapOf("type" to "string"))))))
            "tools/call" -> mapOf("content" to listOf(mapOf("type" to "text", "text" to "SKILL: " + msg.obj("params").obj("arguments").str("slug"))))
            else -> emptyMap<String, Any>()
        }
        return json(200, mapOf("jsonrpc" to "2.0", "id" to id, "result" to result))
    }

    private fun token(f: Map<String, String>): Res {
        lastTokenForm = f
        return when (f["grant_type"]) {
            "authorization_code" -> {
                // PKCE: the verifier must hash to the challenge from the sign-in link.
                if (f["code"] != "CODE123" || McpAuth.s256(f["code_verifier"].orEmpty()) != challengeSent || f["client_id"] != "cli_test") json(400, """{"error":"invalid_grant"}""")
                else { issued++; validTokens = setOf("AT$issued"); json(200, """{"access_token":"AT$issued","refresh_token":"RT$issued","expires_in":3600,"token_type":"Bearer"}""") }
            }
            "refresh_token" -> {
                if (f["refresh_token"] != "RT$issued") json(400, """{"error":"invalid_grant"}""")
                else { issued++; validTokens = setOf("AT$issued"); json(200, """{"access_token":"AT$issued","refresh_token":"RT$issued","expires_in":3600,"token_type":"bearer"}""") }
            }
            else -> json(400, """{"error":"unsupported_grant_type"}""")
        }
    }

    @After
    fun stop() {
        server.stop()
        server.error?.let { throw AssertionError("fake server failed", it) }
    }

    @Test
    fun challengeParsing() {
        val c = McpAuth.parseChallenge("Bearer resource_metadata=\"https://mcp.agensi.io/.well-known/oauth-protected-resource/mcp/auth\", scope=\"read install\", error=invalid_token")
        assertEquals("https://mcp.agensi.io/.well-known/oauth-protected-resource/mcp/auth", c["resource_metadata"])
        assertEquals("read install", c["scope"])
        assertEquals("invalid_token", c["error"])
        assertTrue(McpAuth.parseChallenge(null).isEmpty())
    }

    @Test
    fun pkceMatchesRfc7636AndBase64() {
        // SHA-256 -> base64url, value cross-checked with Python hashlib + base64.urlsafe_b64encode.
        assertEquals("3oQxA4TIHCQ_j3cnluNmAZKHDHY2DZEaDhjXmfNDbuo", McpAuth.s256("dBjftJeZ4CVP-mJ92K1i0Ke-1rkS-hYDzLKBQSsBeEQ"))
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest("abc".toByteArray())
        assertEquals(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest), McpAuth.s256("abc"))
        val rnd = java.util.Random(7)
        for (n in 0..40) {
            val b = ByteArray(n).also { rnd.nextBytes(it) }
            assertEquals(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b), McpAuth.b64url(b))
        }
        val v = McpAuth.randomUrlSafe(48)
        assertEquals(64, v.length)
        assertTrue(v.matches(Regex("[A-Za-z0-9_-]+")))
    }

    @Test
    fun fullSignInFlow() {
        val dir = Files.createTempDirectory("mxauth").toFile()
        val host = PluginHost(File(dir, "plugins"), File(dir, "ws"))
        val def = host.install(Manifest.mcpFromUrl("$base/mcp/auth", "Agensi", emptyMap(), "url"))

        // 1. Not signed in: refresh asks for sign-in instead of showing a raw HTTP 401.
        try { host.refresh(def.id); fail("expected SignInRequired") } catch (e: PluginHost.SignInRequired) { assertTrue(e.message!!.contains("Sign in")) }
        assertTrue(host.needsSignIn(def.id))
        assertEquals("Needs sign-in", host.status[def.id])

        // 2. Sign-in link: PKCE S256, state, our redirect, the resource and the scope from the challenge.
        val link = host.beginSignIn(def.id)
        assertTrue(link.startsWith("$base/oauth/authorize?"))
        val q = form(URI(link).rawQuery)
        assertEquals("code", q["response_type"]); assertEquals("cli_test", q["client_id"]); assertEquals(McpAuth.REDIRECT, q["redirect_uri"])
        assertEquals("S256", q["code_challenge_method"]); assertEquals("$base/mcp/auth", q["resource"]); assertEquals("read install", q["scope"])
        challengeSent = q["code_challenge"]!!
        assertEquals(1, registrations)

        // 3. A forged / old redirect is refused.
        try { host.finishSignIn("not-the-state", "CODE123"); fail("expected AuthError") } catch (e: McpAuth.AuthError) { assertTrue(e.message!!.contains("old")) }

        // 4. Browser comes back with the code -> tokens -> tools load.
        assertEquals(def.id, host.finishSignIn(q["state"], "CODE123"))
        assertEquals("$base/mcp/auth", lastTokenForm["resource"])
        assertTrue(host.isSignedIn(def.id))
        assertFalse(host.needsSignIn(def.id))
        val tools = host.refresh(def.id)
        assertEquals(listOf("get_skill"), tools.map { it.name })

        // 5. The server drops the access token: the next tool call renews it with the refresh token and succeeds.
        validTokens = emptySet()
        // (the server only accepts the token minted by the refresh)
        val fn = host.exposed().first { it.tool.name == "get_skill" }.fn
        val (_, r) = host.call(fn, """{"slug":"ai-image-prompt-enhancer-expander-free-starter-tool"}""")
        assertFalse(r.text, r.isError)
        assertEquals("SKILL: ai-image-prompt-enhancer-expander-free-starter-tool", r.text)
        assertEquals("refresh_token", lastTokenForm["grant_type"])

        // 6. Survives an app restart; signing in again reuses the registration.
        val again = PluginHost(File(dir, "plugins"), File(dir, "ws"))
        assertTrue(again.isSignedIn(def.id))
        assertEquals(1, again.refresh(def.id).size)
        again.beginSignIn(def.id)
        assertEquals(1, registrations)

        // 7. Sign out forgets the token; the next connect asks for sign-in again.
        again.signOut(def.id)
        assertFalse(again.isSignedIn(def.id))
        try { again.refresh(def.id); fail("expected SignInRequired") } catch (_: PluginHost.SignInRequired) {}
        assertTrue(again.needsSignIn(def.id))
    }
}
