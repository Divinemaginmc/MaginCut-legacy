package com.example.auth

import android.accounts.Account
import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/**
 * Links the in-app YouTube (WebView) session to the Google account used to sign in to the app.
 *
 * A Google ID token from Credential Manager can't be turned into YouTube web cookies directly, so:
 *  1. Silent: ask Google Play services for a one-time web-login URL for that account
 *     (`weblogin:` token → accounts.google.com/MergeSession…). When Google allows it the WebView is
 *     signed in to YouTube with no typing at all.
 *  2. Otherwise: open Google's own YouTube sign-in page in the WebView with the app account already
 *     filled in. After that one confirmation the cookies persist, so YouTube stays signed in.
 *
 * Signing out of the app also signs the WebView out of Google/YouTube.
 */
object YouTubeAccountLink {
    private const val TAG = "YouTubeAccountLink"
    private const val PREFS = "youtube_account_link_v1"
    private const val KEY_EMAIL = "email"
    private const val KEY_PENDING = "pending"
    private const val KEY_AUTO_TRIED = "auto_tried_email"
    private const val KEY_FAKE_PURGED = "fake_cookies_purged_v1"

    private const val YT_HOME = "https://m.youtube.com/"
    private val SIGNIN_CONTINUE =
        "https://www.youtube.com/signin?action_handle_signin=true&app=m&hl=en&next=" + enc(YT_HOME)

    private val YT_URLS = listOf("https://www.youtube.com", "https://m.youtube.com", "https://youtube.com")
    private val GOOGLE_URLS = listOf("https://accounts.google.com", "https://www.google.com", "https://myaccount.google.com")

    /** Cookies only a real signed-in YouTube session has. */
    private val SESSION_COOKIES = setOf("SAPISID", "__Secure-1PAPISID", "__Secure-3PAPISID", "__Secure-1PSID", "__Secure-3PSID")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The Google account email the app is signed in with (Firebase), if any. */
    fun appAccountEmail(context: Context): String? =
        runCatching { Firebase.auth.currentUser?.email }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: prefs(context).getString(KEY_EMAIL, null)

    /** Call right after a successful Google sign-in to the app. */
    fun onAppSignedIn(context: Context, email: String?) {
        val mail = email?.takeIf { it.isNotBlank() }
            ?: runCatching { Firebase.auth.currentUser?.email }.getOrNull()
        prefs(context).edit()
            .putString(KEY_EMAIL, mail)
            .putBoolean(KEY_PENDING, !hasYouTubeSession())
            .apply()
    }

    /** Call on app sign-out: forget the link and sign the WebView out of Google/YouTube. */
    fun onAppSignedOut(context: Context) {
        prefs(context).edit().remove(KEY_EMAIL).remove(KEY_PENDING).remove(KEY_AUTO_TRIED).apply()
        clearGoogleSessionCookies()
    }

    /** True when the app is signed in with Google but YouTube in the WebView isn't yet. */
    fun shouldLink(context: Context): Boolean =
        appAccountEmail(context) != null && !hasYouTubeSession()

    /** One-shot: true the first time YouTube opens after an app sign-in that still needs linking. */
    fun consumePendingAutoLink(context: Context): Boolean {
        val p = prefs(context)
        val email = appAccountEmail(context) ?: return false
        // Pending after a fresh app sign-in, or once for an account that was already signed in
        // before this feature existed (never auto-linked yet).
        val pending = p.getBoolean(KEY_PENDING, false) || p.getString(KEY_AUTO_TRIED, null) != email
        p.edit().putBoolean(KEY_PENDING, false).putString(KEY_AUTO_TRIED, email).apply()
        return pending && !hasYouTubeSession()
    }

    /** Google's YouTube sign-in page, pre-filled with the app account. */
    fun signInPageUrl(email: String?): String {
        val sb = StringBuilder("https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=false&hl=en")
        sb.append("&continue=").append(enc(SIGNIN_CONTINUE))
        if (!email.isNullOrBlank()) {
            sb.append("&Email=").append(enc(email)).append("&login_hint=").append(enc(email))
        }
        return sb.toString()
    }

    /**
     * Best URL to link YouTube to the app account: a silent one-time web-login URL when Google Play
     * services grants it, otherwise the pre-filled sign-in page. Null when the app isn't signed in.
     */
    suspend fun resolveLinkUrl(context: Context): String? {
        val email = appAccountEmail(context) ?: return null
        return silentWebLoginUrl(context, email) ?: signInPageUrl(email)
    }

    /**
     * Asks Google Play services for a `weblogin:` token for the device account — the same mechanism
     * Android's browser used for automatic Google sign-in. Called reflectively; returns null whenever
     * Google declines (consent needed, account not on device, unsupported), never throws.
     */
    private suspend fun silentWebLoginUrl(context: Context, email: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val cls = Class.forName("com.google.android.gms.auth.GoogleAuthUtil")
            val getToken = cls.getMethod("getToken", Context::class.java, Account::class.java, String::class.java)
            val scope = "weblogin:service=youtube&continue=" + enc(SIGNIN_CONTINUE)
            val token = getToken.invoke(null, context.applicationContext, Account(email, "com.google"), scope) as? String
            token?.takeIf { it.startsWith("https://accounts.google.com/") || it.startsWith("https://www.google.com/accounts/") }
        }.onFailure { t ->
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            Log.d(TAG, "Silent YouTube web-login unavailable: ${cause.javaClass.simpleName}: ${cause.message}")
        }.getOrNull()
    }

    // ───────────────────────────── Cookies ─────────────────────────────

    private fun cookieNames(url: String): List<String> = runCatching {
        CookieManager.getInstance().getCookie(url).orEmpty()
            .split(';')
            .mapNotNull { it.substringBefore('=').trim().takeIf { n -> n.isNotEmpty() } }
    }.getOrDefault(emptyList())

    private fun cookieValue(url: String, name: String): String? = runCatching {
        CookieManager.getInstance().getCookie(url).orEmpty()
            .split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
    }.getOrNull()

    /** True only for a real YouTube login (Google-issued session cookies), never for placeholders. */
    fun hasYouTubeSession(): Boolean = YT_URLS.any { url -> cookieNames(url).any { it in SESSION_COOKIES } }

    /**
     * Older builds planted made-up LOGIN_INFO/SID/YSC/VISITOR cookies that only pretended to sign in
     * (and confused YouTube). Remove them once.
     */
    fun purgeFakeCookies(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(KEY_FAKE_PURGED, false)) return
        runCatching {
            val markers = listOf("absolution", "active_sync", "AbsolutionUserSession")
            YT_URLS.forEach { url ->
                listOf("LOGIN_INFO", "SID", "YSC", "VISITOR_INFO1_LIVE").forEach { name ->
                    val v = cookieValue(url, name)
                    if (v != null && markers.any { v.contains(it, ignoreCase = true) }) expire(url, name, ".youtube.com")
                }
            }
            CookieManager.getInstance().flush()
        }
        p.edit().putBoolean(KEY_FAKE_PURGED, true).apply()
    }

    private fun clearGoogleSessionCookies() {
        runCatching {
            YT_URLS.forEach { url -> cookieNames(url).forEach { expire(url, it, ".youtube.com") } }
            GOOGLE_URLS.forEach { url -> cookieNames(url).forEach { expire(url, it, ".google.com") } }
            CookieManager.getInstance().flush()
        }
    }

    private fun expire(url: String, name: String, domain: String) {
        val cm = CookieManager.getInstance()
        val gone = "$name=; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Secure"
        if (name.startsWith("__Host-")) {
            cm.setCookie(url, gone) // __Host- cookies are host-only by definition
        } else {
            cm.setCookie(url, "$gone; Domain=$domain")
            cm.setCookie(url, gone) // host-only variant
        }
    }
}
