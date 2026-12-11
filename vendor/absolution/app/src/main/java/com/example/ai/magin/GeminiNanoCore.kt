package com.example.ai.magin

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.StreamingCallback
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Offline core #1 — Gemini Nano through ML Kit's GenAI Prompt API (Android AICore). This is the
 * Android counterpart of Chrome's built-in `window.ai`. Only used on Android 8+ devices whose
 * AICore ships Gemini Nano; everywhere else [status] reports UNAVAILABLE and MAGIN-X moves on.
 */
object GeminiNanoCore {
    private const val TAG = "GeminiNanoCore"

    enum class Status { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

    private val _status = MutableStateFlow(Status.UNAVAILABLE)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Float?>(null)
    val downloadProgress: StateFlow<Float?> = _downloadProgress.asStateFlow()

    @Volatile private var checkedAt = 0L

    suspend fun refreshStatus(force: Boolean = false): Status {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return Status.UNAVAILABLE
        val now = System.currentTimeMillis()
        if (!force && now - checkedAt < 60_000L) return _status.value
        checkedAt = now
        val s = runCatching { NanoBackend.status() }
            .onFailure { if (it is CancellationException) throw it; Log.d(TAG, "status failed: ${it.message}") }
            .getOrDefault(Status.UNAVAILABLE)
        _status.value = s
        return s
    }

    /** Starts the AICore download when Gemini Nano is downloadable (needs a connection). */
    suspend fun download(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (refreshStatus(force = true) != Status.DOWNLOADABLE) return _status.value == Status.AVAILABLE
        _status.value = Status.DOWNLOADING
        return runCatching {
            NanoBackend.download { done, total -> _downloadProgress.value = if (total > 0) done.toFloat() / total else null }
            _downloadProgress.value = null
            refreshStatus(force = true) == Status.AVAILABLE
        }.onFailure {
            if (it is CancellationException) throw it
            _downloadProgress.value = null
            Log.w(TAG, "Gemini Nano download failed: ${it.message}")
        }.getOrDefault(false)
    }

    /** Generates a reply on-device, or null when Gemini Nano isn't usable here. */
    suspend fun generate(prompt: String, onText: (String) -> Unit = {}): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        if (refreshStatus() != Status.AVAILABLE) return null
        return runCatching {
            withTimeoutOrNull(45_000L) {
                val sb = StringBuilder()
                NanoBackend.generate(prompt) { piece ->
                    sb.append(piece)
                    onText(sb.toString())
                }
            }?.trim()?.takeIf { it.isNotBlank() }
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "Gemini Nano generation failed: ${it.message}")
        }.getOrNull()
    }
}

@RequiresApi(Build.VERSION_CODES.O)
private object NanoBackend {
    private var client: GenerativeModel? = null

    @Synchronized
    private fun model(): GenerativeModel = client ?: Generation.getClient().also { client = it }

    suspend fun status(): GeminiNanoCore.Status = when (model().checkStatus()) {
        FeatureStatus.AVAILABLE -> GeminiNanoCore.Status.AVAILABLE
        FeatureStatus.DOWNLOADING -> GeminiNanoCore.Status.DOWNLOADING
        FeatureStatus.DOWNLOADABLE -> GeminiNanoCore.Status.DOWNLOADABLE
        else -> GeminiNanoCore.Status.UNAVAILABLE
    }

    suspend fun download(onProgress: (done: Long, total: Long) -> Unit) {
        var total = 0L
        val end = model().download()
            .onEach { s ->
                when (s) {
                    is DownloadStatus.DownloadStarted -> {
                        total = s.bytesToDownload
                        onProgress(0L, total)
                    }
                    is DownloadStatus.DownloadProgress -> onProgress(s.totalBytesDownloaded, total)
                    else -> Unit
                }
            }
            .firstOrNull { it is DownloadStatus.DownloadCompleted || it is DownloadStatus.DownloadFailed }
        if (end is DownloadStatus.DownloadFailed) throw end.e
    }

    suspend fun generate(prompt: String, onText: (String) -> Unit): String {
        val streamed = StringBuilder()
        val response = model().generateContent(
            generateContentRequest(TextPart(prompt)) {},
            object : StreamingCallback {
                override fun onNewText(text: String) {
                    streamed.append(text)
                    onText(text)
                }
            }
        )
        return response.candidates.firstOrNull()?.text?.takeIf { it.isNotBlank() } ?: streamed.toString()
    }
}
