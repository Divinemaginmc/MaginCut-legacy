package com.absolute.maginx.ui

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** True when a code block is a runnable web page (the MAGIN X answer to ChatGPT's website-builder apps). */
fun isRunnableHtml(lang: String, code: String): Boolean {
    val l = lang.trim().lowercase()
    val c = code.trimStart()
    return l == "html" || l == "htm" || c.startsWith("<!doctype html", ignoreCase = true) || c.startsWith("<html", ignoreCase = true)
}

/**
 * Full-screen live preview of AI-written HTML/CSS/JS. Sandboxed: no file access and no JavaScript bridge.
 * With [onFix] (Vibe Studio), JavaScript errors from the page are caught from the console and a "Fix it" bar sends them
 * to the AI.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlPreviewDialog(html: String, title: String = "Preview", onFix: ((String) -> Unit)? = null, onClose: () -> Unit) {
    val errors = remember(html) { mutableStateListOf<String>() }
    var web by remember { mutableStateOf<WebView?>(null) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.White)) {
            Row(
                Modifier.fillMaxWidth().background(Mx.Surface2).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 8.dp))
                if (onFix != null) {
                    Text(
                        "Reload", color = Mx.Sub, fontSize = 15.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                            errors.clear()
                            web?.loadDataWithBaseURL("https://preview.maginx.app/", html, "text/html", "utf-8", null)
                        }.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                Text(
                    "Close", color = Mx.Blue, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onClose() }.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
            if (onFix != null && errors.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF3A1414)).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "⚠ " + (if (errors.size == 1) "1 error" else "${errors.size} errors") + ": " + errors.first(),
                        color = Color(0xFFFFB4B4), fontSize = 13.sp, maxLines = 2, modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Fix it", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 10.dp).clip(RoundedCornerShape(50)).background(Color.White)
                            .clickable { onFix(errors.joinToString("\n")); onClose() }.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webViewClient = WebViewClient()
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
                                if (msg != null && msg.messageLevel() == ConsoleMessage.MessageLevel.ERROR && errors.size < 8) {
                                    val line = msg.message().take(300) + (if (msg.lineNumber() > 0) " (line ${msg.lineNumber()})" else "")
                                    if (line !in errors) post { errors.add(line) }
                                }
                                return super.onConsoleMessage(msg)
                            }
                        }
                        loadDataWithBaseURL("https://preview.maginx.app/", html, "text/html", "utf-8", null)
                        web = this
                    }
                },
                modifier = Modifier.fillMaxSize().navigationBarsPadding()
            )
        }
    }
}
