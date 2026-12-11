package com.absolute.maginx.linux

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Termux on this phone, driven through its RUN_COMMAND intent (needs the "Run commands in Termux environment"
 * permission and allow-external-apps=true in ~/.termux/termux.properties). Results come back through a PendingIntent
 * to [TermuxResultReceiver].
 */
object Termux {
    const val PKG = "com.termux"
    const val API_PKG = "com.termux.api"
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    const val BASH = "/data/data/com.termux/files/usr/bin/bash"
    const val HOME = "/data/data/com.termux/files/home"
    private const val SERVICE = "com.termux.app.RunCommandService"
    private const val ACTION = "com.termux.RUN_COMMAND"
    private const val X = "com.termux.RUN_COMMAND_"

    /** The one line the user pastes into Termux once, so other apps (MAGIN X) may send it commands. */
    const val ALLOW_LINE = "mkdir -p ~/.termux && echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings && echo MAGIN X can connect now"

    const val FDROID_URL = "https://f-droid.org/packages/com.termux/"

    /** Where the paste-mode setup script lives (served by apps-site/api/linux.js, same bridge as this app's copy). */
    const val PASTE_URL = "https://maginx-apps.vercel.app/api/linux?get=termux-paste.sh"

    /**
     * The line the user pastes into Termux when MAGIN X can't send it commands (Google Play Termux has no RUN_COMMAND):
     * installs Node.js + the bridge with this phone's key and makes Termux start the bridge whenever it opens.
     */
    fun pasteLine(secret: String): String =
        "(command -v curl >/dev/null || pkg install -y curl) && curl -fsSL '$PASTE_URL' | bash -s $secret"

    /**
     * True when this Termux can take commands from other apps: the GitHub / F-Droid builds define the RUN_COMMAND
     * permission; the Google Play build (versionName "googleplay.…") doesn't, so nothing can be allowed there.
     */
    fun canRunCommands(ctx: Context): Boolean = runCatching { ctx.packageManager.getPermissionInfo(PERMISSION, 0); true }.getOrDefault(false)

    /** Opens Termux's Android App Info screen where the user can tap Uninstall (needs zero manifest permissions). */
    fun uninstall(ctx: Context) {
        openSettings(ctx)
    }

    data class Result(val exitCode: Int, val stdout: String, val stderr: String, val err: Int, val errmsg: String) {
        val ok: Boolean get() = (err == -1 || errmsg.isBlank()) && exitCode == 0
        /** Termux refused the command because allow-external-apps is off. */
        val needsAllow: Boolean get() = errmsg.contains("allow-external-apps", true) || stderr.contains("allow-external-apps", true)
        fun summary(): String = when {
            needsAllow -> "Termux doesn't accept commands from apps yet (step 3)."
            err != -1 && errmsg.isNotBlank() -> errmsg.lines().firstOrNull { it.isNotBlank() }.orEmpty().take(200)
            else -> (stdout + "\n" + stderr).trim().lines().takeLast(6).joinToString("\n")
        }
    }

    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Result>>()
    private val seq = AtomicInteger(1)

    fun installed(ctx: Context): Boolean = version(ctx) != null

    @Suppress("DEPRECATION")
    fun version(ctx: Context): String? = runCatching {
        val v: String? = ctx.packageManager.getPackageInfo(PKG, 0).versionName
        v ?: "?"
    }.getOrNull()

    fun apiInstalled(ctx: Context): Boolean = runCatching { ctx.packageManager.getPackageInfo(API_PKG, 0); true }.getOrDefault(false)

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Where Termux came from: "Google Play", "F-Droid", "GitHub / other". */
    @Suppress("DEPRECATION")
    fun source(ctx: Context): String = runCatching {
        val inst: String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ctx.packageManager.getInstallSourceInfo(PKG).installingPackageName
        else ctx.packageManager.getInstallerPackageName(PKG)
        when (inst) {
            "com.android.vending" -> "Google Play"
            "org.fdroid.fdroid", "com.looker.droidify", "org.fdroid.basic", "com.machiav3lli.fdroid" -> "F-Droid"
            else -> "GitHub / other"
        }
    }.getOrDefault("unknown")

    /**
     * Sends [script] to Termux as `bash -c script mx args…`. Background commands run without opening Termux.
     * [resultId] asks Termux to report the result to [TermuxResultReceiver]. Returns an error message or null.
     */
    fun send(ctx: Context, script: String, args: List<String>, label: String, resultId: String? = null, background: Boolean = true): String? {
        if (!installed(ctx)) return "Termux isn't installed."
        if (!hasPermission(ctx)) return "MAGIN X isn't allowed to run commands in Termux yet."
        val intent = Intent(ACTION).apply {
            component = ComponentName(PKG, SERVICE)
            putExtra(X + "PATH", BASH)
            putExtra(X + "ARGUMENTS", (listOf("-c", script, "mx") + args).toTypedArray())
            putExtra(X + "WORKDIR", HOME)
            putExtra(X + "BACKGROUND", background)
            putExtra(X + "SESSION_ACTION", "0")
            putExtra(X + "COMMAND_LABEL", label)
            putExtra(X + "COMMAND_DESCRIPTION", "Sent by MAGIN X")
            if (resultId != null) {
                val back = Intent(ctx, TermuxResultReceiver::class.java).putExtra("mx_id", resultId)
                val flags = PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                putExtra(X + "PENDING_INTENT", PendingIntent.getBroadcast(ctx, seq.incrementAndGet(), back, flags))
            }
        }
        return try {
            ctx.startService(intent)
            null
        } catch (e: IllegalStateException) {
            // App in the background (Android 8+): Termux's service starts itself in the foreground.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) runCatching { ctx.startForegroundService(intent); null }.getOrElse { it.message ?: "Couldn't reach Termux." }
            else e.message ?: "Couldn't reach Termux."
        } catch (e: SecurityException) {
            "Termux refused: ${e.message?.take(160) ?: "permission missing"}. Allow MAGIN X to run commands in Termux (step 2)."
        }
    }

    /** Runs [script] and waits for Termux's result (null on timeout; Termux never answered). */
    suspend fun run(ctx: Context, script: String, args: List<String>, label: String, timeoutMs: Long): Result? {
        val id = "r" + seq.incrementAndGet() + "-" + System.nanoTime()
        val wait = CompletableDeferred<Result>()
        waiting[id] = wait
        try {
            send(ctx, script, args, label, id)?.let { return Result(-1, "", "", 1, it) }
            return withTimeoutOrNull(timeoutMs) { wait.await() }
        } finally {
            waiting.remove(id)
        }
    }

    internal fun deliver(id: String, r: Result) { waiting[id]?.complete(r) }

    fun openTermux(ctx: Context): Boolean = runCatching {
        val i = ctx.packageManager.getLaunchIntentForPackage(PKG) ?: return false
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)

    /**
     * Android 12+ kills processes other apps started (Termux's bridge) when they use much CPU in the background — the
     * "phantom process killer". Android 14+ has a switch to stop that: Developer options → "Disable child process
     * restrictions". Opens Developer options; false = they're off, so About phone is shown instead (tap Build number 7×).
     */
    fun openDeveloperOptions(ctx: Context): Boolean {
        val dev = Settings.Global.getInt(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        if (dev && runCatching {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
            }.getOrDefault(false)) return true
        runCatching { ctx.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return false
    }

    /** Termux's app page in Android settings (battery → Unrestricted, so Android doesn't stop the bridge). */
    fun openSettings(ctx: Context, pkg: String = PKG) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** Receives RUN_COMMAND results from Termux (through the PendingIntent MAGIN X created, so not exported). */
class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("mx_id") ?: return
        val b = intent.getBundleExtra("result")
        val r = if (b == null) Termux.Result(-1, "", "", 1, "Termux sent no result.")
        else Termux.Result(
            b.getInt("exitCode", -1), b.getString("stdout").orEmpty(), b.getString("stderr").orEmpty(),
            b.getInt("err", -1), b.getString("errmsg").orEmpty()
        )
        Termux.deliver(id, r)
    }
}
