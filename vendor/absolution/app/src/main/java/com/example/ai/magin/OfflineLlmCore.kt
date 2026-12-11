package com.example.ai.magin

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The real offline brain: MediaPipe LLM Inference running an ungated Qwen2.5-Instruct `.task`
 * model chosen for this phone's RAM (litert-community on Hugging Face — no login, no gating).
 *
 * Failure-proofing:
 *  • downloads resume (HTTP Range), verify the exact byte size, and only run on unmetered
 *    networks while the AI is idle — and only from the Memory-tab AI (never a surprise download);
 *  • a model that fails to load twice is quarantined (circuit breaker) and the next tier is used;
 *  • every generation runs on one dedicated thread under a watchdog timeout;
 *  • a low-memory phone simply never gets a model (Gemini Nano / Transformers.js / local engine
 *    still answer).
 */
object OfflineLlmCore {
    private const val TAG = "OfflineLlm"
    private const val PREFS = "magin_offline_llm"
    private const val BASE = "https://huggingface.co/litert-community"

    enum class Model(val label: String, val repo: String, val file: String, val bytes: Long, val minRamGb: Double) {
        QWEN_05B(
            "Qwen2.5 0.5B",
            "Qwen2.5-0.5B-Instruct",
            "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            546_660_344L,
            3.0
        ),
        QWEN_15B(
            "Qwen2.5 1.5B",
            "Qwen2.5-1.5B-Instruct",
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            1_597_913_616L,
            6.5
        );

        val url: String get() = "$BASE/$repo/resolve/main/$file"
        val approxMb: Long get() = bytes / (1024 * 1024)
    }

    enum class Phase { IDLE, DOWNLOADING, READY, LOADING, ERROR, UNSUPPORTED }

    data class State(
        val phase: Phase = Phase.IDLE,
        val model: Model? = null,
        val progress: Float = 0f,
        val detail: String = ""
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var app: Context? = null
    private val genThread: ExecutorCoroutineDispatcher by lazy {
        Executors.newSingleThreadExecutor { r -> Thread(r, "magin-offline-llm").apply { priority = Thread.NORM_PRIORITY - 1 } }
            .asCoroutineDispatcher()
    }
    private val loadMutex = Mutex()
    private val downloadMutex = Mutex()
    @Volatile private var engine: LlmInference? = null
    @Volatile private var engineModel: Model? = null
    @Volatile private var lastUsedAt = 0L

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun init(context: Context) {
        val a = context.applicationContext
        app = a
        val best = bestModelForDevice(a)
        _state.value = when {
            best == null -> State(Phase.UNSUPPORTED, null, 0f, "Needs ~3 GB RAM")
            installedModels(a).isNotEmpty() -> State(Phase.READY, installedModels(a).last(), 1f)
            else -> State(Phase.IDLE, best)
        }
    }

    // ------------------------------------------------------------------ device fit

    fun totalRamGb(context: Context): Double {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0.0
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.totalMem / (1024.0 * 1024 * 1024)
    }

    /** The biggest model this phone can run comfortably (null = too little RAM). */
    fun bestModelForDevice(context: Context): Model? {
        val ram = totalRamGb(context)
        return Model.entries.filter { ram >= it.minRamGb }.maxByOrNull { it.bytes }
    }

    private fun dir(context: Context) = File(context.filesDir, "offline_llm").apply { mkdirs() }
    private fun fileFor(context: Context, m: Model) = File(dir(context), m.file)

    private fun quarantined(context: Context, m: Model): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("fail_${m.name}", 0) >= 2

    private fun markFailure(context: Context, m: Model) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putInt("fail_${m.name}", p.getInt("fail_${m.name}", 0) + 1).apply()
    }

    private fun clearFailure(context: Context, m: Model) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("fail_${m.name}").apply()
    }

    /** Models fully on disk with the exact expected size and not quarantined. */
    fun installedModels(context: Context): List<Model> = Model.entries.filter { m ->
        val f = fileFor(context, m)
        f.isFile && f.length() == m.bytes && !quarantined(context, m) && totalRamGb(context) >= m.minRamGb
    }

    fun isReady(context: Context): Boolean = runCatching { installedModels(context).isNotEmpty() }.getOrDefault(false)

    fun diskBytes(context: Context): Long = dir(context).listFiles()?.sumOf { it.length() } ?: 0L

    fun clear(context: Context) {
        runCatching { engine?.close() }
        engine = null
        engineModel = null
        dir(context).listFiles()?.forEach { it.delete() }
        Model.entries.forEach { clearFailure(context, it) }
        init(context)
    }

    // ------------------------------------------------------------------ download

    /**
     * Downloads [model] (default: best for this phone). Resumable; verifies size; returns true on
     * success. [requireUnmetered] keeps it off mobile data.
     */
    suspend fun download(context: Context, model: Model? = null, requireUnmetered: Boolean = true): Boolean = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val m = model ?: bestModelForDevice(context) ?: return@withContext false
            val target = fileFor(context, m)
            if (target.isFile && target.length() == m.bytes) {
                _state.value = State(Phase.READY, m, 1f)
                return@withContext true
            }
            if (requireUnmetered) {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                if (cm == null || cm.isActiveNetworkMetered) return@withContext false
            }
            val free = context.filesDir.usableSpace
            if (free < m.bytes + 300L * 1024 * 1024) {
                _state.value = State(Phase.ERROR, m, 0f, "Not enough storage (${m.approxMb} MB needed)")
                return@withContext false
            }
            val part = File(target.path + ".part")
            var attempt = 0
            while (attempt < 4) {
                attempt++
                try {
                    currentCoroutineContext().ensureActive()
                    val have = if (part.exists()) part.length() else 0L
                    if (have > m.bytes) part.delete()
                    val req = Request.Builder().url(m.url)
                        .header("User-Agent", "AbsolutionMaginX/2.0")
                        .apply { if (have > 0) header("Range", "bytes=$have-") }
                        .build()
                    http.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful && resp.code != 206) throw IllegalStateException("HTTP ${resp.code}")
                        val append = resp.code == 206 && have > 0
                        val body = resp.body ?: throw IllegalStateException("empty body")
                        RandomAccessFile(part, "rw").use { raf ->
                            if (append) raf.seek(have) else raf.setLength(0)
                            var written = if (append) have else 0L
                            val buf = ByteArray(256 * 1024)
                            val input = body.byteStream()
                            var lastEmit = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                raf.write(buf, 0, n)
                                written += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 250) {
                                    lastEmit = now
                                    _state.value = State(Phase.DOWNLOADING, m, (written.toFloat() / m.bytes).coerceIn(0f, 1f), "${written / (1024 * 1024)} / ${m.approxMb} MB")
                                }
                            }
                        }
                    }
                    if (part.length() == m.bytes) {
                        if (target.exists()) target.delete()
                        if (!part.renameTo(target)) throw IllegalStateException("rename failed")
                        clearFailure(context, m)
                        _state.value = State(Phase.READY, m, 1f)
                        return@withContext true
                    }
                    if (part.length() > m.bytes) part.delete()
                } catch (e: CancellationException) {
                    _state.value = State(Phase.IDLE, m, 0f, "Paused")
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "download attempt $attempt failed: ${e.message}")
                    _state.value = State(Phase.ERROR, m, _state.value.progress, e.message ?: "Download failed")
                    kotlinx.coroutines.delay(2_000L * attempt)
                }
            }
            false
        }
    }

    // ------------------------------------------------------------------ generation

    /**
     * Picks a model for this request — "switching sometimes": the bigger model for longer / harder
     * prompts, the small one for quick banter (when both are installed).
     */
    private fun chooseModel(context: Context, promptChars: Int): Model? {
        val installed = installedModels(context)
        if (installed.isEmpty()) return null
        if (installed.size == 1) return installed.first()
        return if (promptChars > 260) installed.maxByOrNull { it.bytes } else engineModel?.takeIf { it in installed } ?: installed.minByOrNull { it.bytes }
    }

    private suspend fun engineFor(context: Context, m: Model): LlmInference? = loadMutex.withLock {
        engine?.let { if (engineModel == m) return@withLock it }
        runCatching { engine?.close() }
        engine = null
        engineModel = null
        _state.value = State(Phase.LOADING, m, 1f, "Warming up ${m.label}")
        val loaded = withContext(genThread) {
            runCatching {
                val opts = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(fileFor(context, m).absolutePath)
                    .setMaxTokens(1024)
                    .build()
                LlmInference.createFromOptions(context, opts)
            }.onFailure { Log.w(TAG, "load ${m.name} failed: ${it.message}") }.getOrNull()
        }
        if (loaded == null) {
            markFailure(context, m)
            _state.value = State(Phase.ERROR, m, 1f, "Couldn't load ${m.label}")
            return@withLock null
        }
        clearFailure(context, m)
        engine = loaded
        engineModel = m
        _state.value = State(Phase.READY, m, 1f)
        loaded
    }

    /** Qwen chat template. */
    private fun buildPrompt(system: String, turns: List<MaginMsg>): String = buildString {
        append("<|im_start|>system\n").append(system.take(1_400)).append("<|im_end|>\n")
        turns.takeLast(6).forEach { t ->
            val role = if (t.role == "assistant") "assistant" else "user"
            append("<|im_start|>").append(role).append('\n').append(t.content.take(700)).append("<|im_end|>\n")
        }
        append("<|im_start|>assistant\n")
    }

    /** Returns (text, engineLabel) or null. Never throws (except cancellation). */
    suspend fun generate(context: Context, system: String, turns: List<MaginMsg>, temperature: Double): Pair<String, String>? {
        val prompt = buildPrompt(system, turns)
        val m = chooseModel(context, turns.lastOrNull()?.content?.length ?: 0) ?: return null
        val llm = engineFor(context, m) ?: run {
            // Circuit breaker: try the other installed model once.
            val alt = installedModels(context).firstOrNull { it != m } ?: return null
            engineFor(context, alt) ?: return null
        }
        val used = engineModel ?: m
        lastUsedAt = System.currentTimeMillis()
        // Watchdog: native generation can't be interrupted, so it runs detached and we stop
        // waiting after 28 s (the caller falls through to the next offline core).
        val job = CoroutineScope(genThread).async {
            runCatching { llm.generateResponse(prompt) }
                .onFailure { Log.w(TAG, "generate failed: ${it.message}") }
                .getOrNull()
        }
        val text = withTimeoutOrNull(28_000L) { job.await() }
        val clean = text
            ?.substringBefore("<|im_end|>")
            ?.substringBefore("<|im_start|>")
            ?.trim()
            .orEmpty()
        if (clean.isBlank()) return null
        return clean to "Offline · ${used.label}"
    }

    /** Frees the model's RAM (called when the app goes to the background for a while). */
    fun release() {
        runCatching { engine?.close() }
        engine = null
        engineModel = null
    }
}
