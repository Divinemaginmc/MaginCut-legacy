package com.example.util

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

sealed interface WebNavigationDecision {
    data object AllowInWebView : WebNavigationDecision
    data class LoadRedirect(val safeUrl: String) : WebNavigationDecision
    data object Block : WebNavigationDecision
}

/**
 * Hardens embedded WebViews against Chromium renderer terminations (onRenderProcessGone),
 * virtual GPU DRM rendernode failures (/dev/dri/renderD* missing on emulators),
 * unsafe URL schemes, SSL errors, and main-frame load failures.
 */
object WebViewSafety {

    const val CHROME_MOBILE_USER_AGENT: String =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private const val ERROR_CANCELLED_COMPAT = -1

    /**
     * Detects virtualized/emulator environments where hardware GPU DRM rendernodes
     * (/dev/dri/renderD*) may be absent and trigger `Failed to open rendernode`.
     */
    fun isVirtualOrSoftwareGpuEnvironment(): Boolean {
        val fingerprint = Build.FINGERPRINT.orEmpty().lowercase()
        val model = Build.MODEL.orEmpty().lowercase()
        val product = Build.PRODUCT.orEmpty().lowercase()
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        val device = Build.DEVICE.orEmpty().lowercase()
        val hardware = Build.HARDWARE.orEmpty().lowercase()

        return fingerprint.startsWith("generic") ||
            fingerprint.startsWith("unknown") ||
            fingerprint.contains("emulator") ||
            model.contains("google_sdk") ||
            model.contains("emulator") ||
            model.contains("android sdk built for") ||
            manufacturer.contains("genymotion") ||
            hardware.contains("goldfish") ||
            hardware.contains("ranchu") ||
            hardware.contains("cuttlefish") ||
            hardware.contains("vsoc") ||
            (brand.startsWith("generic") && device.startsWith("generic")) ||
            product.contains("sdk_gphone") ||
            product.contains("sdk") ||
            product.contains("emulator") ||
            product.contains("vbox")
    }

    fun defaultUseSoftwareLayer(): Boolean = isVirtualOrSoftwareGpuEnvironment()

    fun configureLayerAndRenderer(
        webView: WebView,
        useSoftwareLayer: Boolean
    ) {
        val targetLayer = if (useSoftwareLayer) {
            View.LAYER_TYPE_SOFTWARE
        } else {
            View.LAYER_TYPE_NONE
        }
        webView.setLayerType(targetLayer, null)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applyStandardSettings(
        webView: WebView,
        enableCookies: Boolean = true
    ) {
        if (enableCookies) {
            runCatching {
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(webView, true)
                }
            }
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = browserUserAgent(webView.context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { safeBrowsingEnabled = true }
            }
        }
        applyBrowserIdentity(webView)
    }

    @Volatile private var cachedBrowserUa: String? = null

    /**
     * The device's real Chrome engine UA without the WebView markers ("; wv", "Version/4.0"), so
     * Google sign-in (YouTube account) treats the in-app browser like Chrome instead of blocking
     * it as an embedded WebView. Falls back to [CHROME_MOBILE_USER_AGENT].
     */
    fun browserUserAgent(context: android.content.Context): String {
        cachedBrowserUa?.let { return it }
        val ua = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()
            ?.replace("; wv)", ")")
            ?.replace(Regex("""\s?Version/\d+(\.\d+)*"""), "")
            ?.takeIf { it.contains("Chrome/") }
            ?: CHROME_MOBILE_USER_AGENT
        cachedBrowserUa = ua
        return ua
    }

    /** Chrome major/full version from a UA string, e.g. "131" / "131.0.6778.135". */
    private fun chromeVersion(ua: String): Pair<String, String> {
        val full = Regex("""Chrome/([\d.]+)""").find(ua)?.groupValues?.get(1) ?: "131.0.0.0"
        return full.substringBefore('.') to full
    }

    /**
     * Removes the remaining "this is an embedded WebView" signals Google sign-in checks:
     * the X-Requested-With header and the "Android WebView" client-hint brand.
     */
    private fun applyBrowserIdentity(webView: WebView) {
        val settings = webView.settings
        runCatching {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
            }
        }
        runCatching {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.USER_AGENT_METADATA)) {
                val (major, full) = chromeVersion(settings.userAgentString.orEmpty())
                fun brand(name: String, maj: String, fullV: String) =
                    androidx.webkit.UserAgentMetadata.BrandVersion.Builder()
                        .setBrand(name).setMajorVersion(maj).setFullVersion(fullV).build()
                val current = androidx.webkit.WebSettingsCompat.getUserAgentMetadata(settings)
                val metadata = androidx.webkit.UserAgentMetadata.Builder(current)
                    .setBrandVersionList(
                        listOf(
                            brand("Google Chrome", major, full),
                            brand("Chromium", major, full),
                            brand("Not_A Brand", "24", "24.0.0.0")
                        )
                    )
                    .setFullVersion(full)
                    .build()
                androidx.webkit.WebSettingsCompat.setUserAgentMetadata(settings, metadata)
            }
        }
    }

    /**
     * Resolves WebView navigation safely: allows http/https/about:blank, extracts safe
     * https fallbacks from Android intent:// or vnd.youtube:// URIs, and blocks
     * unsupported/unsafe schemes so WebView never surfaces ERR_UNKNOWN_URL_SCHEME.
     */
    fun resolveNavigationUrl(rawUrl: String?): WebNavigationDecision {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return WebNavigationDecision.Block
        if (trimmed.equals("about:blank", ignoreCase = true)) {
            return WebNavigationDecision.AllowInWebView
        }

        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return WebNavigationDecision.Block
        val scheme = uri.scheme?.lowercase().orEmpty()

        return when (scheme) {
            "http", "https" -> WebNavigationDecision.AllowInWebView
            "vnd.youtube" -> {
                val id = uri.schemeSpecificPart
                    ?.removePrefix("//")
                    ?.substringBefore('?')
                    ?.substringBefore('/')
                    ?.trim()
                    .orEmpty()
                if (id.isNotBlank()) {
                    WebNavigationDecision.LoadRedirect("https://m.youtube.com/watch?v=$id")
                } else {
                    WebNavigationDecision.Block
                }
            }
            "intent" -> {
                val fallback = extractIntentFallbackUrl(trimmed)
                if (fallback != null) {
                    WebNavigationDecision.LoadRedirect(fallback)
                } else {
                    WebNavigationDecision.Block
                }
            }
            else -> WebNavigationDecision.Block
        }
    }

    private fun extractIntentFallbackUrl(intentUri: String): String? {
        val marker = "S.browser_fallback_url="
        val idx = intentUri.indexOf(marker)
        if (idx < 0) return null
        val encoded = intentUri.substring(idx + marker.length).substringBefore(';')
        val decoded = runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrNull()?.trim()
            ?: return null
        return decoded.takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        }
    }

    fun shouldSurfaceMainFrameError(errorCode: Int, isForMainFrame: Boolean): Boolean {
        if (!isForMainFrame) return false
        return errorCode != ERROR_CANCELLED_COMPAT
    }

    fun formatWebErrorMessage(error: WebResourceError?): String {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.errorCode else null
        return when (code) {
            WebViewClient.ERROR_HOST_LOOKUP,
            WebViewClient.ERROR_CONNECT -> "Unable to reach the server. Check your internet connection and retry."
            WebViewClient.ERROR_TIMEOUT -> "Page timed out while loading. Tap Retry or switch to Safe mode."
            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> "Secure connection could not be verified."
            else -> "This page encountered a loading error. Tap Retry to reload."
        }
    }

    fun didRenderProcessCrash(detail: RenderProcessGoneDetail?): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            detail?.didCrash() == true
        } else {
            true
        }
    }

    fun destroyWebViewSafely(
        webView: WebView?,
        jsInterfaceName: String? = null
    ) {
        if (webView == null) return
        runCatching { webView.setOnTouchListener(null) }
        runCatching { webView.stopLoading() }
        if (!jsInterfaceName.isNullOrBlank()) {
            runCatching { webView.removeJavascriptInterface(jsInterfaceName) }
        }
        runCatching { webView.onPause() }
        runCatching { webView.webChromeClient = null }
        runCatching { webView.webViewClient = CrashSafeClient() }
        runCatching { webView.clearHistory() }
        runCatching { webView.removeAllViews() }
        runCatching { (webView.parent as? ViewGroup)?.removeView(webView) }
        runCatching { webView.destroy() }
    }

    /**
     * A WebViewClient that survives Chromium renderer deaths. When the shared renderer is killed
     * (OOM on low-RAM phones, GPU hiccup), EVERY WebView gets onRenderProcessGone — and if any one
     * of them returns false, Android kills the whole app. That silently restarted Absolution on the
     * Plus tab ("the Messages tab removes itself") with nothing in the crash log.
     * Use this (or subclass it) for every WebView; [onGone] lets the owner rebuild if it wants.
     */
    open class CrashSafeClient(private val onGone: ((WebView?) -> Unit)? = null) : WebViewClient() {
        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            android.util.Log.w("WebViewSafety", "renderer gone (crash=${didRenderProcessCrash(detail)}) — contained")
            runCatching { onGone?.invoke(view) }
            destroyWebViewSafely(view)
            return true
        }
    }
}
