package com.example.engine.cinema

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import com.example.engine.ops.RemoteConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * ⚑ LANDMARK Cinema engine · FilmStore (v-2:2). The 76 MB ABSOLUTION film is no longer inside the APK.
 * It is downloaded once, on Wi-Fi / unmetered networks only, from public Storage (manifest + parts,
 * each checked with SHA-256), into `files/film/` (excluded from backups). Until it is ready the
 * real-time trailer plays. The base URL can be moved by the owner with the `film.url` remote switch.
 */
object FilmStore {
    private const val TAG = "FilmStore"
    private const val FILE = "absolution_film.mp4"

    enum class State { MISSING, DOWNLOADING, READY, FAILED }

    private val _state = MutableStateFlow(State.MISSING)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var running = false

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).retryOnConnectionFailure(true).build()
    }

    private fun dir(context: Context) = File(context.filesDir, "film").apply { mkdirs() }
    private fun file(context: Context) = File(dir(context), FILE)

    fun baseUrl(): String {
        val supa = runCatching { BuildConfig.SUPABASE_URL }.getOrDefault("").trim().trimEnd('/')
        val def = if (supa.startsWith("https://")) "$supa/storage/v1/object/public/absolution-media/film/v2/" else ""
        return RemoteConfig.string("film.url", def).let { if (it.isBlank() || it.endsWith("/")) it else "$it/" }
    }

    /** The film to play, or null (then the real-time trailer plays). Bundled builds still work. */
    fun filmUri(context: Context): Uri? {
        val f = file(context)
        if (f.exists() && f.length() > 1_000_000) { _state.value = State.READY; return Uri.fromFile(f) }
        val res = context.resources.getIdentifier("absolution_film", "raw", context.packageName)
        return if (res != 0) Uri.parse("android.resource://${context.packageName}/$res") else null
    }

    private fun unmetered(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.activeNetwork != null && !cm.isActiveNetworkMetered
    }.getOrDefault(false)

    /** Starts the background download when needed (Wi-Fi only unless [anyNetwork]). */
    fun ensure(context: Context, anyNetwork: Boolean = false) {
        val ctx = context.applicationContext
        if (filmUri(ctx) != null || running) return
        scope.launch {
            delay(if (anyNetwork) 0 else 15_000) // let the app settle first
            if (!anyNetwork && !unmetered(ctx)) return@launch
            download(ctx)
        }
    }

    @Synchronized
    private fun claim(): Boolean { if (running) return false; running = true; return true }

    private fun download(context: Context) {
        if (!claim()) return
        try {
            val base = baseUrl()
            if (base.isBlank()) return
            _state.value = State.DOWNLOADING
            val manifest = get("${base}manifest.json")?.let { runCatching { JSONObject(String(it)) }.getOrNull() }
                ?: run { _state.value = State.FAILED; return }
            val parts = manifest.optJSONArray("parts") ?: run { _state.value = State.FAILED; return }
            val total = manifest.optLong("total").coerceAtLeast(1)
            val tmp = File(dir(context), "$FILE.part")
            tmp.delete()
            var done = 0L
            val all = MessageDigest.getInstance("SHA-256")
            tmp.outputStream().use { out ->
                for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    val bytes = get(base + p.getString("name")) ?: run { _state.value = State.FAILED; return }
                    if (sha256(bytes) != p.optString("sha256")) { Log.w(TAG, "part $i hash mismatch"); _state.value = State.FAILED; return }
                    out.write(bytes); all.update(bytes)
                    done += bytes.size
                    _progress.value = (done.toFloat() / total).coerceIn(0f, 1f)
                }
            }
            val whole = all.digest().joinToString("") { "%02x".format(it) }
            if (whole != manifest.optString("sha256")) { tmp.delete(); _state.value = State.FAILED; return }
            if (tmp.renameTo(file(context))) _state.value = State.READY else _state.value = State.FAILED
        } catch (t: Throwable) {
            Log.w(TAG, "film download failed", t)
            _state.value = State.FAILED
        } finally {
            running = false
        }
    }

    private fun get(url: String): ByteArray? = runCatching {
        client.newCall(Request.Builder().url(url).build()).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
    }.getOrNull()

    internal fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
