package com.absolute.maginx.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * One-file chat backup. Export writes a .zip (chats, memories, projects, settings, images, photos, files) to
 * wherever the user picks in Android's Save dialog: Google Drive, Dropbox or the phone. Restore merges it back.
 * Android's own Auto Backup also copies chats + settings to the user's Google account (see backup_rules.xml).
 */
object Backup {
    private val folders = listOf("threads", "images", "photos", "library")
    private val prefKeys = listOf(
        "memories", "projects", "persona", "heat", "about_name", "about_work", "about_more", "style", "gateway", "mind"
    )

    data class Report(val chats: Int, val files: Int)

    fun export(ctx: Context, store: Store, uri: Uri): Report? = runCatching {
        var chats = 0
        var files = 0
        val out = ctx.contentResolver.openOutputStream(uri) ?: return null
        ZipOutputStream(out.buffered()).use { zip ->
            val meta = JSONObject().put("app", "MAGIN X").put("version", 1).put("filesDir", ctx.filesDir.absolutePath)
                .put("time", System.currentTimeMillis())
            val prefs = JSONObject()
            prefKeys.forEach { k -> prefs.put(k, store.str(k)) }
            meta.put("prefs", prefs)
            zip.putNextEntry(ZipEntry("meta.json"))
            zip.write(meta.toString().toByteArray())
            zip.closeEntry()
            for (folder in folders) {
                val dir = File(ctx.filesDir, folder)
                dir.listFiles()?.filter { it.isFile }?.forEach { f ->
                    zip.putNextEntry(ZipEntry("$folder/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    if (folder == "threads") chats++ else files++
                }
            }
        }
        Report(chats, files)
    }.getOrNull()

    /** Restores a backup made by [export]. Existing chats with the same id are replaced; nothing else is deleted. */
    fun restore(ctx: Context, store: Store, uri: Uri): Report? = runCatching {
        var chats = 0
        var files = 0
        var oldFilesDir: String? = null
        var prefs: JSONObject? = null
        val input = ctx.contentResolver.openInputStream(uri) ?: return null
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name.replace('\\', '/')
                if (e.isDirectory) continue
                if (name == "meta.json") {
                    val meta = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                    oldFilesDir = meta.optString("filesDir").takeIf { it.isNotBlank() }
                    prefs = meta.optJSONObject("prefs")
                    continue
                }
                val folder = name.substringBefore('/')
                val file = name.substringAfter('/')
                // Only known folders, plain file names: no zip-slip.
                if (folder !in folders || file.isBlank() || file.contains('/') || file.contains("..")) continue
                val dir = File(ctx.filesDir, folder).apply { mkdirs() }
                File(dir, file).outputStream().use { zip.copyTo(it) }
                if (folder == "threads") chats++ else files++
            }
        }
        // Image paths inside chats are absolute; re-point them if the app's folder changed.
        val newDir = ctx.filesDir.absolutePath
        val old = oldFilesDir
        if (old != null && old != newDir) {
            store.threadDir.listFiles()?.forEach { f ->
                runCatching { f.writeText(f.readText().replace(old.replace("/", "\\/"), newDir.replace("/", "\\/")).replace(old, newDir)) }
            }
        }
        prefs?.let { p ->
            mergeList(store, "memories", p.optString("memories"))
            mergeList(store, "projects", p.optString("projects"))
            listOf("persona", "heat", "about_name", "about_work", "about_more", "style", "mind").forEach { k ->
                val v = p.optString(k)
                if (v.isNotBlank() && store.str(k).isBlank()) store.putStr(k, v)
            }
        }
        Report(chats, files)
    }.getOrNull()

    private fun mergeList(store: Store, key: String, incoming: String) {
        if (incoming.isBlank()) return
        val current = runCatching { org.json.JSONArray(store.str(key, "[]")) }.getOrDefault(org.json.JSONArray())
        val add = runCatching { org.json.JSONArray(incoming) }.getOrNull() ?: return
        val ids = HashSet<String>()
        for (i in 0 until current.length()) current.optJSONObject(i)?.optString("id")?.let { ids += it }
        for (i in 0 until add.length()) {
            val o = add.optJSONObject(i) ?: continue
            if (o.optString("id") !in ids) current.put(o)
        }
        store.putStr(key, current.toString())
    }
}
