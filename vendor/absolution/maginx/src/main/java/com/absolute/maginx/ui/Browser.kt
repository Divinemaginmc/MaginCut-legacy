package com.absolute.maginx.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Opens a link in MAGIN X's own full-screen browser (provided by the app shell; null = the phone's browser). */
val LocalOpenLink = androidx.compose.runtime.compositionLocalOf<((String) -> Unit)?> { null }

/**
 * Everything inside routes link taps (markdown links, linked images, chips) to the in-app browser, except links that
 * must leave the app ([Links.external]: Google sign-in, app stores, WhatsApp…).
 */
@Composable
fun InAppLinks(content: @Composable () -> Unit) {
    val open = LocalOpenLink.current
    val base = androidx.compose.ui.platform.LocalUriHandler.current
    val handler = remember(open, base) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                if (open != null && !Links.external(uri)) open(uri) else runCatching { base.openUri(uri) }
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides handler, content = content)
}

private const val CHROME_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/** The phone's real Chrome engine without the WebView markers, so sites serve the normal mobile page. */
private fun browserUa(ctx: android.content.Context): String =
    runCatching { WebSettings.getDefaultUserAgent(ctx) }.getOrNull()
        ?.replace("; wv)", ")")?.replace(Regex("\\s?Version/\\d+(\\.\\d+)*"), "")
        ?.takeIf { it.contains("Chrome/") } ?: CHROME_UA

private fun openOutside(ctx: android.content.Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** intent:// and vnd.youtube:// links inside pages → a web address the browser can load (or null = leave the app). */
private fun webFallback(url: String): String? {
    val u = url.trim()
    if (u.startsWith("vnd.youtube:")) {
        val id = u.removePrefix("vnd.youtube:").removePrefix("//").substringBefore('?').substringBefore('/')
        return if (id.isNotBlank()) "https://m.youtube.com/watch?v=$id" else null
    }
    if (u.startsWith("intent:")) {
        val enc = u.substringAfter("S.browser_fallback_url=", "").substringBefore(';')
        val dec = runCatching { java.net.URLDecoder.decode(enc, "UTF-8") }.getOrNull().orEmpty()
        return dec.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }
    return null
}

/**
 * MAGIN X's in-app browser: full screen over the chat, with back / reload / copy / share / open outside. Google
 * sign-in pages and app links leave the app (Google blocks signing in inside apps). Videos can go full screen.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowser(start: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf(start) }
    var progress by remember { mutableIntStateOf(0) }
    var canBack by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var fullView by remember { mutableStateOf<View?>(null) }
    var fullCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    val container = remember { mutableStateOf<FrameLayout?>(null) }

    fun leaveFull() {
        fullView?.let { v -> runCatching { container.value?.removeView(v) } }
        runCatching { fullCallback?.onCustomViewHidden() }
        fullView = null
        fullCallback = null
        web?.visibility = View.VISIBLE
    }

    fun back() {
        when {
            fullView != null -> leaveFull()
            web?.canGoBack() == true -> web?.goBack()
            else -> onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            web?.let { w ->
                runCatching { w.stopLoading() }
                runCatching { w.onPause() }
                runCatching { w.webChromeClient = null }
                runCatching { (w.parent as? ViewGroup)?.removeView(w) }
                runCatching { w.destroy() }
            }
            web = null
        }
    }

    Dialog(onDismissRequest = { back() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler { back() }
        Column(Modifier.fillMaxSize().background(Mx.Bg)) {
            if (fullView == null) {
                Row(
                    Modifier.fillMaxWidth().background(Mx.Surface).statusBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RoundIcon(Icons.Outlined.Close, "Close", onClose, size = 38.dp, bg = Color.Transparent)
                    if (canBack) RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", { web?.goBack() }, size = 38.dp, bg = Color.Transparent)
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(title.ifBlank { Links.host(url).ifBlank { "Loading…" } }, color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (if (url.startsWith("https://")) "🔒 " else "") + Links.host(url), color = Mx.Sub, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    RoundIcon(Icons.Outlined.Refresh, "Reload", { failed = null; web?.reload() }, size = 38.dp, bg = Color.Transparent)
                    Box {
                        RoundIcon(Icons.Outlined.MoreVert, "More", { menu = true }, size = 38.dp, bg = Color.Transparent)
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Copy link") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = {
                                clip.setText(AnnotatedString(url)); menu = false
                            })
                            DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = {
                                menu = false
                                runCatching {
                                    ctx.startActivity(
                                        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), "Share link")
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            })
                            val yt = Links.youtubeId(url) != null
                            DropdownMenuItem(
                                text = { Text(if (yt) "Open in YouTube" else "Open in Chrome") },
                                leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null) },
                                onClick = { menu = false; openOutside(ctx, url) }
                            )
                        }
                    }
                }
                if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp), color = Mx.Blue, trackColor = Mx.Surface)
                else Spacer(Modifier.fillMaxWidth().height(2.dp).background(Mx.Surface))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { c ->
                        FrameLayout(c).also { frame ->
                            container.value = frame
                            val w = WebView(c)
                            w.settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                mediaPlaybackRequiresUserGesture = false
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                builtInZoomControls = true
                                displayZoomControls = false
                                setSupportMultipleWindows(false)
                                userAgentString = browserUa(c)
                            }
                            w.setBackgroundColor(android.graphics.Color.parseColor("#0F0F0F"))
                            w.webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val req = request ?: return false
                                    if (!req.isForMainFrame) return false
                                    val target = req.url?.toString() ?: return false
                                    if (target.startsWith("http://") || target.startsWith("https://")) {
                                        if (Links.external(target)) { openOutside(c, target); return true }
                                        return false
                                    }
                                    val fb = webFallback(target)
                                    if (fb != null) view?.loadUrl(fb) else if (target.startsWith("mailto:") || target.startsWith("tel:") || target.startsWith("intent:")) openOutside(c, target)
                                    return true
                                }

                                override fun onPageStarted(view: WebView?, u: String?, favicon: Bitmap?) {
                                    failed = null
                                    u?.let { url = it }
                                }

                                override fun onPageFinished(view: WebView?, u: String?) {
                                    u?.let { url = it }
                                    title = view?.title.orEmpty().takeIf { t -> !t.startsWith("http") }.orEmpty()
                                    canBack = view?.canGoBack() == true
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, u: String?, isReload: Boolean) {
                                    u?.let { url = it }
                                    canBack = view?.canGoBack() == true
                                }

                                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                                    // -1 = cancelled / replaced by another load: not an error worth a screen.
                                    if (request?.isForMainFrame == true && error != null && error.errorCode != -1) {
                                        failed = error.description?.toString()?.takeIf { it.isNotBlank() } ?: "This page couldn't load."
                                    }
                                }

                                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                    // The page's renderer died (low memory): close this browser, never the app.
                                    runCatching { (view?.parent as? ViewGroup)?.removeView(view) }
                                    runCatching { view?.destroy() }
                                    if (web === view) web = null
                                    onClose()
                                    return true
                                }
                            }
                            w.webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                                override fun onReceivedTitle(view: WebView?, t: String?) { if (!t.isNullOrBlank() && !t.startsWith("http")) title = t }
                                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                    if (view == null) return
                                    if (fullView != null) { callback?.onCustomViewHidden(); return }
                                    fullView = view
                                    fullCallback = callback
                                    w.visibility = View.GONE
                                    view.setBackgroundColor(android.graphics.Color.BLACK)
                                    frame.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                }
                                override fun onHideCustomView() { leaveFull() }
                            }
                            frame.addView(w, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                            web = w
                            w.loadUrl(Links.resolve(start))
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                failed?.let { msg ->
                    Column(
                        Modifier.fillMaxSize().background(Mx.Bg).padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        Text("This page didn't load", color = Mx.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(msg, color = Mx.Sub, fontSize = 14.sp)
                        Spacer(Modifier.height(18.dp))
                        Row {
                            Text(
                                "Retry", color = Color.Black, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable { failed = null; web?.reload() }.padding(horizontal = 20.dp, vertical = 10.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (Links.youtubeId(url) != null) "Open in YouTube" else "Open in Chrome", color = Mx.Text,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Pill).clickable { openOutside(ctx, url) }.padding(horizontal = 20.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
            if (fullView == null) Spacer(Modifier.navigationBarsPadding())
        }
    }
}
