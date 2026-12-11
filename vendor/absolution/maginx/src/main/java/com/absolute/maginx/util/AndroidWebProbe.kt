package com.absolute.maginx.util

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.WebProbe
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The DevTools plugin's real browser: an off-screen WebView (412 x 915, a typical phone) that loads the page,
 * records console messages and failed requests, then measures layout and accessibility with a small script.
 * Called from a background thread; all WebView work happens on the main thread.
 */
class AndroidWebProbe(private val ctx: Context) : WebProbe {

    private val measureJs = """
        (function(){
          var d=document, w=window, de=d.documentElement;
          var imgs=[].slice.call(d.images||[]);
          var clickable=[].slice.call(d.querySelectorAll('button,a,[role=button]'));
          var noLabel=clickable.filter(function(e){return !(e.innerText||'').trim() && !e.getAttribute('aria-label') && !e.getAttribute('title');}).length;
          var small=clickable.filter(function(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0&&(r.width<40||r.height<40);}).length;
          return JSON.stringify({title:d.title, width:w.innerWidth, scrollWidth:Math.max(de.scrollWidth,d.body?d.body.scrollWidth:0),
            height:de.scrollHeight, images:imgs.length, imagesNoAlt:imgs.filter(function(i){return !i.hasAttribute('alt');}).length,
            buttonsNoLabel:noLabel, smallTargets:small, links:d.links.length});
        })()
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun inspect(target: String, isHtml: Boolean, timeoutMs: Long): Map<String, Any?>? {
        if (Looper.myLooper() == Looper.getMainLooper()) return null // must not block the UI thread
        val main = Handler(Looper.getMainLooper())
        val console = Collections.synchronizedList(ArrayList<String>())
        val errors = Collections.synchronizedList(ArrayList<String>())
        val done = CountDownLatch(1)
        var metrics: Map<String, Any?>? = null
        var view: WebView? = null
        val started = System.currentTimeMillis()
        var loadMs = 0L
        main.post {
            runCatching {
                val wv = WebView(ctx)
                view = wv
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                wv.settings.allowFileAccess = false
                wv.settings.allowContentAccess = false
                wv.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, 1080, 2400)
                wv.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        val line = "${m.messageLevel().name.lowercase()}: ${m.message()} (${m.sourceId().substringAfterLast('/').ifBlank { "inline" }}:${m.lineNumber()})"
                        if (console.size < 60) console.add(line)
                        if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR && errors.size < 30) errors.add(line)
                        return true
                    }
                }
                wv.webViewClient = object : WebViewClient() {
                    override fun onReceivedError(v: WebView, req: WebResourceRequest, err: WebResourceError) {
                        if (errors.size < 30) errors.add("failed to load ${req.url} (${err.description})")
                    }

                    override fun onPageFinished(v: WebView, url: String?) {
                        loadMs = System.currentTimeMillis() - started
                        // Give scripts a moment to run (and throw), then measure.
                        main.postDelayed({
                            v.evaluateJavascript(measureJs) { raw ->
                                metrics = runCatching { PJson.obj(PJson.parse(raw) as? String ?: raw) }.getOrNull()
                                done.countDown()
                            }
                        }, 1200)
                    }
                }
                if (isHtml) wv.loadDataWithBaseURL("https://preview.maginx.local/", target, "text/html", "utf-8", null)
                else wv.loadUrl(target)
            }.onFailure { done.countDown() }
        }
        val finished = done.await(timeoutMs, TimeUnit.MILLISECONDS)
        main.post { runCatching { view?.stopLoading(); view?.destroy() } }
        if (!finished && console.isEmpty() && errors.isEmpty()) return null
        return (metrics ?: emptyMap()) + mapOf(
            "console" to console.toList(), "errors" to errors.toList(),
            "loadMs" to (if (loadMs > 0) loadMs else null)
        ) + (if (!finished) mapOf("note" to "Page was still loading after ${timeoutMs / 1000}s") else emptyMap())
    }
}
