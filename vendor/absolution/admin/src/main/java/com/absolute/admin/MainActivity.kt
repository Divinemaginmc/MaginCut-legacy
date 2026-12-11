package com.absolute.admin

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

/**
 * Absolution Admin: a connector app for the owner console at absolution-app.vercel.app/admin.html.
 *
 * The console itself stays on the web (one source of truth, updates without a new APK). This shell adds what a
 * browser tab can't do well: a home-screen icon, a session that survives (cookies + localStorage), pull-to-refresh,
 * file pickers for packs and posters, CSV exports saved to the phone, a working clipboard and an offline screen.
 * Only the admin host loads inside the app; every other link opens in the browser.
 */
class MainActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var errorPane: LinearLayout
    private lateinit var errorText: TextView

    /** True while the finger is on an inner scrolled panel or a modal, so pull-to-refresh can't wipe it. */
    @Volatile private var innerScrolled = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingSave: SaveJob? = null
    private var mainFrameFailed = false

    private class SaveJob(val name: String, val mime: String, val bytes: ByteArray)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        web = WebView(this)
        swipe = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(PINK)
            setProgressBackgroundColorSchemeColor(SURFACE)
            addView(web, ViewGroup.LayoutParams(MATCH, MATCH))
            setOnChildScrollUpCallback { _, _ -> web.scrollY > 0 || innerScrolled }
            setOnRefreshListener { reload() }
        }
        root.addView(swipe, FrameLayout.LayoutParams(MATCH, MATCH))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = false
            progressTintList = ColorStateList.valueOf(PINK)
            visibility = View.GONE
        }
        root.addView(progress, FrameLayout.LayoutParams(MATCH, dp(3), Gravity.TOP))

        errorPane = buildErrorPane()
        errorPane.visibility = View.GONE
        root.addView(errorPane, FrameLayout.LayoutParams(MATCH, MATCH))

        setContentView(root)
        applyInsets()
        setupWebView()
        setupBack()

        val restored = savedInstanceState != null && web.restoreState(savedInstanceState) != null
        if (!restored) web.loadUrl(adminUrlFrom(intent) ?: BuildConfig.ADMIN_URL)
    }

    // Edge-to-edge (forced from Android 15): keep the console clear of the status bar, nav bar and keyboard.
    private fun applyInsets() {
        if (Build.VERSION.SDK_INT < 30) return // Older phones: the window already fits; adjustResize handles the keyboard.
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, false)
        }
        web.setBackgroundColor(Color.BLACK)
        web.isVerticalScrollBarEnabled = true
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = false
            userAgentString = "$userAgentString AbsolutionAdmin/${BuildConfig.VERSION_NAME}"
        }
        web.addJavascriptInterface(Bridge(), "AbsAdmin")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url ?: return false
                if (isAdminHost(uri) || uri.scheme == "about") return false
                openExternal(uri)
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                mainFrameFailed = false
            }

            override fun onPageFinished(view: WebView, url: String?) {
                swipe.isRefreshing = false
                progress.visibility = View.GONE
                view.evaluateJavascript(BRIDGE_JS, null)
                if (!mainFrameFailed) errorPane.visibility = View.GONE
                CookieManager.getInstance().flush()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showError(error.description?.toString())
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (request.isForMainFrame && errorResponse.statusCode >= 500) showError("Server error ${errorResponse.statusCode}")
            }

            // The page renderer died (low memory): start a fresh window instead of crashing the app.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                startActivity(Intent(this@MainActivity, MainActivity::class.java))
                finish()
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback
                val picker = pickerIntent(fileChooserParams)
                return try {
                    startActivityForResult(Intent.createChooser(picker, "Choose a file"), REQ_FILE)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    showToast("No file picker on this phone")
                    false
                }
            }
        }

        web.setDownloadListener { url, _, _, _, _ ->
            val uri = Uri.parse(url)
            if (uri.scheme == "https" || uri.scheme == "http") openExternal(uri)
        }
    }

    /** Page "accept" lists mix MIME types and extensions (".txt,.json,image/png"): turn them all into MIME types. */
    private fun pickerIntent(params: WebChromeClient.FileChooserParams): Intent {
        val mimes = params.acceptTypes.orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .mapNotNull { t -> toMime(t) }
            .distinct()
        val intent = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
        when {
            mimes.isEmpty() -> intent.type = "*/*"
            mimes.size == 1 -> intent.type = mimes[0]
            else -> {
                intent.type = "*/*"
                intent.putExtra(Intent.EXTRA_MIME_TYPES, mimes.toTypedArray())
            }
        }
        if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        return intent
    }

    private fun toMime(accept: String): String? {
        if (!accept.startsWith(".")) return accept.takeIf { it.contains('/') }
        val ext = accept.drop(1)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    @Deprecated("Activity result API of the framework Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_FILE -> {
                val cb = fileCallback
                fileCallback = null
                if (cb != null) {
                    var picked: Array<Uri>? = null
                    if (resultCode == RESULT_OK && data != null) {
                        val clip = data.clipData
                        picked = if (clip != null && clip.itemCount > 0) {
                            Array(clip.itemCount) { clip.getItemAt(it).uri }
                        } else {
                            data.data?.let { arrayOf(it) }
                        }
                    }
                    cb.onReceiveValue(picked)
                }
            }
            REQ_SAVE -> {
                val job = pendingSave
                pendingSave = null
                val uri = data?.data
                if (resultCode == RESULT_OK && job != null && uri != null) {
                    try {
                        val out = contentResolver.openOutputStream(uri)
                        if (out == null) {
                            showToast("Couldn't save ${job.name}")
                        } else {
                            out.use { it.write(job.bytes) }
                            showToast("Saved ${job.name}")
                        }
                    } catch (e: Exception) {
                        showToast("Couldn't save: ${e.message ?: "unknown error"}")
                    }
                }
            }
        }
    }

    /** What the page can ask of the phone. Exposed only to the admin host (other links never load in here). */
    private inner class Bridge {
        @JavascriptInterface
        fun save(name: String?, mime: String?, base64: String?) {
            val bytes = try {
                Base64.decode(base64 ?: "", Base64.DEFAULT)
            } catch (e: IllegalArgumentException) {
                null
            }
            runOnUiThread {
                if (bytes == null) {
                    showToast("Export failed")
                } else {
                    val job = SaveJob(safeName(name), mime?.takeIf { it.contains('/') } ?: "application/octet-stream", bytes)
                    pendingSave = job
                    val create = Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(job.mime)
                        .putExtra(Intent.EXTRA_TITLE, job.name)
                    try {
                        startActivityForResult(create, REQ_SAVE)
                    } catch (e: ActivityNotFoundException) {
                        pendingSave = null
                        showToast("No file manager to save into")
                    }
                }
            }
        }

        @JavascriptInterface
        fun copy(text: String?) {
            runOnUiThread {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Absolution Admin", text ?: ""))
            }
        }

        @JavascriptInterface
        fun innerScrolled(scrolled: Boolean) {
            innerScrolled = scrolled
        }

        @JavascriptInterface
        fun toast(message: String?) {
            runOnUiThread { showToast(message ?: "") }
        }

        @JavascriptInterface
        fun label(): String = BuildConfig.ADMIN_LABEL
    }

    private fun buildErrorPane(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Color.BLACK)
        setPadding(dp(28), dp(28), dp(28), dp(28))
        isClickable = true

        addView(TextView(context).apply {
            text = "📡"
            textSize = 46f
            gravity = Gravity.CENTER
        })
        addView(TextView(context).apply {
            text = "Can't reach the admin console"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(6))
        })
        errorText = TextView(context).apply {
            textSize = 14f
            setTextColor(DIM)
            gravity = Gravity.CENTER
        }
        addView(errorText)
        addView(pillButton("Try again", PINK) { retry() }, buttonParams(dp(22)))
        addView(pillButton("Open in browser", SURFACE) { openExternal(Uri.parse(currentAdminUrl())) }, buttonParams(dp(10)))
        addView(TextView(context).apply {
            text = BuildConfig.ADMIN_LABEL
            textSize = 11f
            setTextColor(DIM)
            gravity = Gravity.CENTER
            setPadding(0, dp(26), 0, 0)
        })
    }

    private fun pillButton(label: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        text = label
        setAllCaps(false)
        setTextColor(Color.WHITE)
        backgroundTintList = ColorStateList.valueOf(color)
        setOnClickListener { onClick() }
    }

    private fun buttonParams(top: Int) = LinearLayout.LayoutParams(dp(220), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = top
    }

    private fun showError(detail: String?) {
        mainFrameFailed = true
        swipe.isRefreshing = false
        progress.visibility = View.GONE
        val head = if (isOnline()) "The server didn't answer. Pull down or tap Try again." else "You're offline. Connect to Wi-Fi or mobile data, then try again."
        errorText.text = if (detail.isNullOrBlank()) head else "$head\n\n($detail)"
        errorPane.visibility = View.VISIBLE
    }

    private fun retry() {
        errorPane.visibility = View.GONE
        reload()
    }

    private fun reload() {
        val url = web.url
        if (url.isNullOrBlank() || url.startsWith("about:")) web.loadUrl(BuildConfig.ADMIN_URL) else web.reload()
    }

    private fun currentAdminUrl(): String = web.url?.takeIf { it.startsWith("https://$ADMIN_HOST") } ?: BuildConfig.ADMIN_URL

    private fun isOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isAdminHost(uri: Uri): Boolean = uri.scheme == "https" && uri.host.equals(ADMIN_HOST, ignoreCase = true)

    private fun adminUrlFrom(intent: Intent?): String? = intent?.data?.takeIf { isAdminHost(it) }?.toString()

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (e: ActivityNotFoundException) {
            showToast("No app can open this link")
        } catch (e: SecurityException) {
            showToast("This link can't be opened")
        }
    }

    private fun setupBack() {
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { handleBack() }
        }
    }

    @Deprecated("Back on Android 12L and older; Android 13+ uses the OnBackInvokedCallback above")
    override fun onBackPressed() {
        handleBack()
    }

    private fun handleBack() {
        when {
            errorPane.visibility == View.VISIBLE && web.canGoBack() -> {
                errorPane.visibility = View.GONE
                web.goBack()
            }
            web.canGoBack() -> web.goBack()
            // Keep the process (and a session-only sign-in) alive: just leave the console like Home would.
            else -> moveTaskToBack(true)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        adminUrlFrom(intent)?.let { web.loadUrl(it) }
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onPause() {
        web.onPause()
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    private fun showToast(message: String) {
        if (message.isNotBlank()) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun safeName(name: String?): String {
        val clean = (name ?: "").replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return clean.ifEmpty { "absolution-export" }.take(120)
    }

    companion object {
        private const val ADMIN_HOST = "absolution-app.vercel.app"
        private const val REQ_FILE = 41
        private const val REQ_SAVE = 42
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private val PINK = Color.parseColor("#FF3D8B")
        private val SURFACE = Color.parseColor("#2A2A36")
        private val DIM = Color.parseColor("#9A9AB0")

        /**
         * Injected after every page load (native injection is not bound by the page CSP, which blocks fetch of blob URLs).
         * 1. Downloads: the console exports CSV through a Blob URL + a[download].click(). WebView can't download Blob
         *    URLs, so remember each Blob as it's created and hand the bytes to AbsAdmin.save (system "Save as" sheet).
         * 2. navigator.clipboard is missing or blocked in WebView: route writeText to the phone clipboard.
         * 3. Pull-to-refresh guard: report when the finger is on an inner scrolled panel or a fixed modal.
         */
        private val BRIDGE_JS = """
(function () {
  if (window.__absAdmin) return;
  var B = window.AbsAdmin;
  if (!B) return;
  window.__absAdmin = true;
  try { window.ABS_ADMIN_APP = B.label(); } catch (e) {}

  var blobs = {};
  var makeUrl = URL.createObjectURL.bind(URL);
  URL.createObjectURL = function (o) {
    var u = makeUrl(o);
    try { if (o instanceof Blob) blobs[u] = o; } catch (e) {}
    return u;
  };
  var revokeUrl = URL.revokeObjectURL.bind(URL);
  URL.revokeObjectURL = function (u) {
    setTimeout(function () { delete blobs[u]; }, 120000);
    return revokeUrl(u);
  };

  function send(name, blob) {
    var fr = new FileReader();
    fr.onload = function () {
      var s = String(fr.result || '');
      var i = s.indexOf(',');
      B.save(name, blob.type || 'application/octet-stream', i >= 0 ? s.slice(i + 1) : '');
    };
    fr.onerror = function () { B.toast('Export failed'); };
    fr.readAsDataURL(blob);
  }

  function grab(a) {
    var name = a.getAttribute('download');
    if (name === null) return false;
    var href = a.href || a.getAttribute('href') || '';
    if (!name) name = 'absolution-export';
    if (href.indexOf('blob:') === 0) {
      var b = blobs[href];
      if (!b) { B.toast('Export expired - tap export again'); return true; }
      send(name, b);
      return true;
    }
    if (href.indexOf('data:') === 0) {
      var c = href.indexOf(',');
      var meta = href.slice(5, c);
      var body = href.slice(c + 1);
      var mime = meta.split(';')[0] || 'application/octet-stream';
      var b64 = meta.indexOf(';base64') >= 0 ? body : btoa(unescape(encodeURIComponent(decodeURIComponent(body))));
      B.save(name, mime, b64);
      return true;
    }
    return false;
  }

  var nativeClick = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    if (!grab(this)) nativeClick.call(this);
  };
  document.addEventListener('click', function (e) {
    var t = e.target;
    var a = t && t.closest ? t.closest('a[download]') : null;
    if (a && grab(a)) { e.preventDefault(); e.stopPropagation(); }
  }, true);

  try {
    var clip = {
      writeText: function (t) { B.copy(String(t)); return Promise.resolve(); },
      readText: function () { return Promise.resolve(''); }
    };
    Object.defineProperty(navigator, 'clipboard', { configurable: true, get: function () { return clip; } });
  } catch (e) {}

  document.addEventListener('touchstart', function (e) {
    var el = e.target, hold = false;
    while (el && el.nodeType === 1 && el !== document.documentElement) {
      if (el !== document.body) {
        if (el.scrollTop > 0) { hold = true; break; }
        var pos = window.getComputedStyle(el).position;
        if (pos === 'fixed' || pos === 'sticky' && el.scrollHeight > el.clientHeight) { hold = true; break; }
      }
      el = el.parentElement;
    }
    var se = document.scrollingElement;
    B.innerScrolled(hold || (se ? se.scrollTop > 0 : false));
  }, { passive: true, capture: true });
})();
"""
    }
}
