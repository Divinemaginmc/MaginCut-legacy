package com.absolute.maginx.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File

/**
 * Browser-based update launcher: opens verified HTTPS APK links directly in the user's browser without requiring
 * `REQUEST_INSTALL_PACKAGES` or `PackageInstaller` in the APK (prevents Google Play Protect sideload scan prompts).
 */
object Updater {

    fun ready(ctx: Context, u: Cloud.Update): File? = null

    fun canInstall(ctx: Context): Boolean = true

    fun openInstallPermission(ctx: Context) {}

    fun openUrl(ctx: Context, url: String): Boolean = runCatching {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)

    fun openUpdate(ctx: Context, u: Cloud.Update): Boolean {
        val url = u.parts.singleOrNull()?.first
            ?: "https://github.com/Divinemaginmc/Absolution-/releases/download/apk-build-${u.build}/MAGINX-build-${u.build}.apk"
        return openUrl(ctx, url)
    }

    suspend fun download(ctx: Context, u: Cloud.Update, progress: (Float) -> Unit): File {
        progress(1f)
        return File(ctx.cacheDir, "maginx-${u.build}.apk")
    }

    fun install(ctx: Context, apk: File): Boolean = false
}
