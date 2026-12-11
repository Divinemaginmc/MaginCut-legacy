package com.absolute.maginx

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.absolute.maginx.ui.MxApp
import com.absolute.maginx.ui.MxTheme
import java.io.File
import java.util.Date

class MainActivity : ComponentActivity() {
    private val vm: MxViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashLog.install(filesDir)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent { MxTheme { MxApp(vm) } }
        if (savedInstanceState == null) handleLink(intent)
        askNotificationsOnce()
    }

    /** Android 13+: one polite ask so "Your reply is ready" can appear when MAGIN X finishes in the background. */
    private fun askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33 || !vm.welcomeDone) return
        val prefs = getSharedPreferences("mx_perms", MODE_PRIVATE)
        if (prefs.getBoolean("asked_notifications", false)) return
        prefs.edit().putBoolean("asked_notifications", true).apply()
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 71)
        }
    }

    /** singleTask: the browser's sign-in redirect arrives here while the app is already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** com.absolute.maginx:/oauth?code=…&state=… after signing in to an MCP server (plugins/McpAuth.kt). */
    private fun handleLink(i: Intent?) {
        val uri = i?.data ?: return
        if (i.action != Intent.ACTION_VIEW || uri.scheme != "com.absolute.maginx") return
        if (uri.path?.trimEnd('/') == "/oauth") vm.onOAuthRedirect(uri)
        setIntent(Intent(i).setData(null))
    }

    override fun onStart() {
        super.onStart()
        vm.onForeground(true)
    }

    override fun onStop() {
        super.onStop()
        vm.speaker.stop()
        vm.onForeground(false)
    }
}

/** Writes the last crash to files/crash.txt; Settings shows it once so it can be copied and sent to the developer. */
class CrashLog private constructor(
    private val dir: File,
    private val next: Thread.UncaughtExceptionHandler?
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(t: Thread, e: Throwable) {
        runCatching {
            File(dir, "crash.txt").writeText(
                "${BuildConfig.MX_LABEL}\n${Date()}\nAndroid ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                    "Thread: ${t.name}\n\n" + e.stackTraceToString().take(8000)
            )
        }
        next?.uncaughtException(t, e)
    }

    companion object {
        fun install(dir: File) {
            val current = Thread.getDefaultUncaughtExceptionHandler()
            if (current is CrashLog) return
            Thread.setDefaultUncaughtExceptionHandler(CrashLog(dir, current))
        }
    }
}
