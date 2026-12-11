package com.example.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Google + automatic YouTube sign-in, ready for the APK. One Absolution sign-in also gets a
 * `youtube.readonly` token, signs the in-app YouTube WebView into the same account and loads your
 * personal playlists into the Hangout Lounge.
 *
 * Three paths, tried in order:
 *  1. **Native** (`play-services-auth` AuthorizationClient): right after the Google sign-in it asks
 *     for the YouTube scope. Silent once granted, otherwise one consent sheet.
 *  2. **Supabase OAuth deep link**: `/auth/v1/authorize?provider=google` in the browser, redirecting
 *     back to `com.absolution.app://login-callback` (manifest intent-filter) with
 *     `provider_token` = a Google access token carrying the YouTube scope.
 *  3. **Standard WebView fallback** when no browser can take the deep link: the same Supabase URL
 *     in an in-app WebView that catches the callback itself.
 */
object YouTubeAuth {
    private const val TAG = "YouTubeAuth"
    const val REDIRECT = "com.absolution.app://login-callback"
    const val YT_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    private const val PREFS = "youtube_auth_v1"

    data class Playlist(val id: String, val title: String, val count: Int, val thumb: String?)

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()
    private val _webFallbackUrl = MutableStateFlow<String?>(null)
    val webFallbackUrl: StateFlow<String?> = _webFallbackUrl.asStateFlow()

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** MainActivity registers its IntentSender launcher here (native consent sheet). */
    @Volatile var consentLauncher: ((IntentSender) -> Unit)? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val supabaseUrl: String get() = runCatching { BuildConfig.SUPABASE_URL }.getOrDefault("").trim().trimEnd('/')
    private val supabaseKey: String get() = runCatching { BuildConfig.SUPABASE_ANON_KEY }.getOrDefault("").trim()

    fun isConnected(c: Context): Boolean = token(c) != null

    private fun token(c: Context): String? {
        val p = prefs(c)
        val t = p.getString("access", null) ?: return null
        return if (System.currentTimeMillis() < p.getLong("exp", 0L) - 60_000L) t else null
    }

    private fun saveToken(c: Context, token: String, expiresInSec: Long, via: String) {
        prefs(c).edit().putString("access", token).putLong("exp", System.currentTimeMillis() + expiresInSec * 1000L).putString("via", via).apply()
    }

    /** Restores cached playlists at startup, and refreshes them when the token is still valid. */
    fun init(context: Context) {
        val cached = prefs(context).getString("playlists", null)
        if (cached != null && _playlists.value.isEmpty()) _playlists.value = parsePlaylists(cached)
        if (token(context) != null) refreshPlaylists(context)
    }

    // ------------------------------------------------------------------ 1) native

    /** Call right after a successful Google sign-in (and from the Lounge "Connect" button). */
    fun connectAfterSignIn(activity: Activity, allowUi: Boolean = true) {
        runCatching {
            val scope = com.google.android.gms.common.api.Scope(YT_SCOPE)
            val req = com.google.android.gms.auth.api.identity.AuthorizationRequest.builder()
                .setRequestedScopes(listOf(scope))
                .build()
            com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(activity)
                .authorize(req)
                .addOnSuccessListener { r ->
                    val pi = r.pendingIntent
                    if (r.hasResolution() && pi != null) {
                        val launch = consentLauncher
                        if (allowUi && launch != null) runCatching { launch(pi.intentSender) }.onFailure { startSupabaseOAuth(activity) }
                    } else {
                        r.accessToken?.let { onAccessToken(activity, it, 3_500L, "native") }
                    }
                }
                .addOnFailureListener { e ->
                    Log.d(TAG, "native YouTube auth unavailable: ${e.message}")
                    if (allowUi) startSupabaseOAuth(activity)
                }
        }.onFailure {
            Log.d(TAG, "AuthorizationClient missing: ${it.message}")
            if (allowUi) startSupabaseOAuth(activity)
        }
    }

    /** Result of the native consent sheet (MainActivity forwards it). */
    fun onConsentResult(activity: Activity, data: Intent?) {
        runCatching {
            val r = com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            val t = r.accessToken
            if (t != null) onAccessToken(activity, t, 3_500L, "native") else _status.value = "YouTube permission not granted"
        }.onFailure { _status.value = "YouTube permission not granted" }
    }

    // ------------------------------------------------------------------ 2) Supabase OAuth deep link

    fun authorizeUrl(): String? {
        val base = supabaseUrl.ifBlank { return null }
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        return "$base/auth/v1/authorize?provider=google" +
            "&redirect_to=" + enc(REDIRECT) +
            "&scopes=" + enc("openid email profile $YT_SCOPE") +
            "&access_type=offline&prompt=consent"
    }

    fun startSupabaseOAuth(context: Context) {
        val url = authorizeUrl() ?: run { _status.value = "Supabase URL missing in this build"; return }
        _status.value = "Opening Google sign-in…"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        if (!ok) _webFallbackUrl.value = url // 3) no browser → in-app WebView fallback
    }

    /** True when [uri] is our OAuth callback; MainActivity routes ACTION_VIEW intents here. */
    fun isCallback(uri: Uri?): Boolean = uri != null && uri.scheme == "com.absolution.app" && uri.host == "login-callback"

    fun handleCallback(context: Context, uri: Uri) {
        _webFallbackUrl.value = null
        val params = HashMap<String, String>()
        listOfNotNull(uri.encodedQuery, uri.encodedFragment).forEach { part ->
            part.split('&').forEach { kv ->
                val i = kv.indexOf('=')
                if (i > 0) params[Uri.decode(kv.substring(0, i))] = Uri.decode(kv.substring(i + 1))
            }
        }
        params["error_description"]?.let { _status.value = "Sign-in failed: $it"; return }
        val provider = params["provider_token"]
        val access = params["access_token"]
        val expires = params["expires_in"]?.toLongOrNull() ?: 3_600L
        if (access != null) prefs(context).edit().putString("sb_access", access).putString("sb_refresh", params["refresh_token"]).apply()
        if (provider.isNullOrBlank()) {
            _status.value = if (params.containsKey("code")) "Sign-in returned a code: enable the implicit flow" else "Google didn't return a YouTube token"
            return
        }
        io.launch {
            // Same account for the in-app YouTube WebView: mark the app as signed in with that email.
            val email = access?.let { fetchSupabaseEmail(it) }
            withContext(Dispatchers.Main) { runCatching { YouTubeAccountLink.onAppSignedIn(context, email) } }
            onAccessToken(context, provider, expires, "supabase")
        }
    }

    private fun fetchSupabaseEmail(access: String): String? = runCatching {
        val c = URL("$supabaseUrl/auth/v1/user").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        c.setRequestProperty("apikey", supabaseKey)
        c.setRequestProperty("Authorization", "Bearer $access")
        c.inputStream.bufferedReader().use { JSONObject(it.readText()).optString("email").takeIf { e -> e.isNotBlank() } }
    }.getOrNull()

    // ------------------------------------------------------------------ token → playlists

    private fun onAccessToken(context: Context, token: String, expiresInSec: Long, via: String) {
        saveToken(context, token, expiresInSec, via)
        _status.value = "YouTube connected ✓"
        refreshPlaylists(context)
    }

    fun refreshPlaylists(context: Context) {
        val t = token(context) ?: return
        io.launch {
            val out = ArrayList<Playlist>()
            // ❤️ Liked videos + uploads first, then the user's own playlists.
            runCatching {
                val ch = getJson("https://www.googleapis.com/youtube/v3/channels?part=contentDetails&mine=true", t)
                val rel = ch?.optJSONArray("items")?.optJSONObject(0)?.optJSONObject("contentDetails")?.optJSONObject("relatedPlaylists")
                rel?.optString("likes")?.takeIf { it.isNotBlank() }?.let { out.add(Playlist(it, "❤️ Liked videos", -1, null)) }
            }
            var page: String? = null
            var guard = 0
            do {
                val url = "https://www.googleapis.com/youtube/v3/playlists?part=snippet,contentDetails&mine=true&maxResults=50" + (page?.let { "&pageToken=$it" } ?: "")
                val o = getJson(url, t) ?: break
                val items = o.optJSONArray("items")
                for (i in 0 until (items?.length() ?: 0)) {
                    val it = items!!.optJSONObject(i) ?: continue
                    val sn = it.optJSONObject("snippet")
                    out.add(
                        Playlist(
                            id = it.optString("id"),
                            title = sn?.optString("title").orEmpty().ifBlank { "Playlist" },
                            count = it.optJSONObject("contentDetails")?.optInt("itemCount", 0) ?: 0,
                            thumb = sn?.optJSONObject("thumbnails")?.let { th -> (th.optJSONObject("medium") ?: th.optJSONObject("default"))?.optString("url") }
                        )
                    )
                }
                page = o.optString("nextPageToken").takeIf { p -> p.isNotBlank() }
                guard++
            } while (page != null && guard < 4)
            if (out.isNotEmpty()) {
                _playlists.value = out
                prefs(context).edit().putString("playlists", encodePlaylists(out)).apply()
                _status.value = "${out.size} playlists loaded"
            } else if (_status.value.startsWith("YouTube connected")) {
                _status.value = "YouTube connected · no playlists yet"
            }
        }
    }

    private fun getJson(url: String, token: String): JSONObject? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 12_000
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept", "application/json")
        if (c.responseCode == 401) {
            _status.value = "YouTube session expired, tap Connect again"
            return null
        }
        c.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    }.onFailure { Log.d(TAG, "GET failed: ${it.message}") }.getOrNull()

    private fun encodePlaylists(l: List<Playlist>): String = org.json.JSONArray().apply {
        l.forEach { put(JSONObject().put("id", it.id).put("t", it.title).put("n", it.count).put("th", it.thumb ?: "")) }
    }.toString()

    private fun parsePlaylists(s: String): List<Playlist> = runCatching {
        val a = org.json.JSONArray(s)
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { Playlist(it.optString("id"), it.optString("t"), it.optInt("n"), it.optString("th").ifBlank { null }) } }
    }.getOrDefault(emptyList())

    fun signOut(context: Context) {
        prefs(context).edit().clear().apply()
        _playlists.value = emptyList()
        _status.value = ""
    }

    fun dismissWebFallback() { _webFallbackUrl.value = null }
}

/** 3) Standard WebView fallback for the Supabase OAuth flow. Hosted once in MainActivity. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeAuthFallbackHost() {
    val url by YouTubeAuth.webFallbackUrl.collectAsState()
    val u = url ?: return
    Dialog(onDismissRequest = { YouTubeAuth.dismissWebFallback() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF0B0716)).testTag("youtube_auth_webview")) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sign in with Google", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("✕", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable { YouTubeAuth.dismissWebFallback() }.padding(8.dp))
            }
            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // Google refuses OAuth in user agents marked as an embedded WebView ("; wv").
                            settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/[0-9.]+ "), "")
                            val web: WebView = this
                            runCatching { CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(web, true) } }
                            webViewClient = object : com.example.util.WebViewSafety.CrashSafeClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val target = request.url
                                    if (YouTubeAuth.isCallback(target)) {
                                        YouTubeAuth.handleCallback(view.context, target)
                                        return true
                                    }
                                    return false
                                }
                            }
                            loadUrl(u)
                        }
                    },
                    onRelease = { w -> runCatching { w.stopLoading(); w.destroy() } }
                )
            }
        }
    }
}
