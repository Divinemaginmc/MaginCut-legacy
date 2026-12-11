package com.example.engine.storage

import android.content.ComponentCallbacks2
import android.content.Context
import com.example.engine.Engine
import com.example.engine.EngineStat
import com.example.engine.MaginVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** Space used by one category of app data. */
data class StorageBucket(val label: String, val bytes: Long)

data class StorageReport(
    val buckets: List<StorageBucket> = emptyList(),
    val totalBytes: Long = 0L,
    /** Cache the app can safely clear (voice and line caches excluded: they save Groq quota). */
    val clearableBytes: Long = 0L,
    val scannedAt: Long = 0L,
)

/**
 * **Storage engine**: uploads, files, caches, cleanup and saving.
 * Phase 1: a real scan of what the app stores, by category, plus a safe cache clean.
 * The upload queue, auto-cleanup cap and full "Optimise" (dedupe, recompress) arrive in phase 5.
 */
object StorageEngine : Engine {
    override val id = "storage"
    override val name = "Storage"
    override val role = "Uploads, files, caches, cleanup and saving"
    override val version = MaginVersion(1, 0)
    override val critical = true // Theme reads prefs through it; start is a no-op, the scan is deferred.

    /** Cache folders we never clear: re-making them costs Groq requests or long renders. */
    private val KEEP = setOf("groq_voice", "mob_lines", "cinema_lines", "film")

    private val _report = MutableStateFlow(StorageReport())
    val report: StateFlow<StorageReport> = _report.asStateFlow()
    @Volatile private var app: Context? = null

    override suspend fun start(ctx: Context) { app = ctx.applicationContext }

    /** Walk the app's folders (background thread). A few hundred ms on a big install, so run it on demand. */
    suspend fun scan(): StorageReport = withContext(Dispatchers.IO) {
        val c = app ?: return@withContext StorageReport()
        val data = c.filesDir.parentFile
        val cacheKept = KEEP.sumOf { size(File(c.cacheDir, it)) }
        val cacheAll = size(c.cacheDir) + (c.externalCacheDir?.let { size(it) } ?: 0L)
        val buckets = listOf(
            StorageBucket("Voice & line cache", cacheKept),
            StorageBucket("Temporary cache", (cacheAll - cacheKept).coerceAtLeast(0L)),
            StorageBucket("Saved files & media", size(c.filesDir)),
            StorageBucket("Databases", data?.let { size(File(it, "databases")) } ?: 0L),
            StorageBucket("Web & 3D engine data", data?.let { size(File(it, "app_webview")) + size(File(it, "app_textures")) } ?: 0L),
            StorageBucket("Settings", data?.let { size(File(it, "shared_prefs")) } ?: 0L),
        ).filter { it.bytes > 0 }
        StorageReport(buckets, buckets.sumOf { it.bytes }, (cacheAll - cacheKept).coerceAtLeast(0L), System.currentTimeMillis())
            .also { _report.value = it }
    }

    /** Delete temporary cache (never the KEEP folders). Returns bytes freed. */
    suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        val c = app ?: return@withContext 0L
        var freed = 0L
        listOfNotNull(c.cacheDir, c.externalCacheDir).forEach { root ->
            root.listFiles()?.forEach { f ->
                if (f.name !in KEEP) { val s = size(f); if (f.deleteRecursively()) freed += s }
            }
        }
        scan()
        freed
    }

    override fun onTrim(level: Int) {
        // Nothing held in RAM yet; image and model caches register here from phase 5.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) _report.value = _report.value
    }

    override fun stats(): List<EngineStat> {
        val r = _report.value
        return if (r.scannedAt == 0L) listOf(EngineStat("Used", "tap to scan"))
        else listOf(EngineStat("Used", human(r.totalBytes)), EngineStat("Clearable", human(r.clearableBytes)))
    }

    fun human(b: Long): String = when {
        b >= 1L shl 30 -> String.format("%.1f GB", b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> String.format("%.0f MB", b / (1L shl 20).toDouble())
        b >= 1L shl 10 -> String.format("%.0f KB", b / (1L shl 10).toDouble())
        else -> "$b B"
    }

    private fun size(f: File): Long {
        if (!f.exists()) return 0L
        if (f.isFile) return f.length()
        var total = 0L
        val stack = ArrayDeque<File>().apply { add(f) }
        var guard = 0
        while (stack.isNotEmpty() && guard++ < 200_000) {
            val d = stack.removeLast()
            d.listFiles()?.forEach { if (it.isDirectory) stack.add(it) else total += it.length() }
        }
        return total
    }
}
