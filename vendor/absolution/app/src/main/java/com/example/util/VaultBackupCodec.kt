package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.model.SharedList
import com.example.model.SpaceAccent
import com.example.model.SpaceCategory
import com.example.model.YouTubeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class VaultIdentityBackup(
    val absUid: String? = null,
    val shinobiHandle: String? = null,
    val displayName: String? = null,
    val avatarUri: String? = null,
    /** v-2:4: ownership secret of the @handle, so a restore keeps the name (see engine/identity/Handles). */
    val handleKey: String? = null
)

data class VaultImportBundle(
    val memories: List<MemoryItem>,
    val spaces: List<SharedList>,
    val savedVideos: List<String> = emptyList(),
    val identity: VaultIdentityBackup? = null
)

object VaultBackupCodec {

    fun exportVaultJson(
        memories: List<MemoryItem>,
        spaces: List<SharedList>,
        savedVideos: List<String> = emptyList(),
        identity: VaultIdentityBackup? = null
    ): String {
        val root = JSONObject()
        root.put("schema", "absolution_capsule_v2")
        root.put("exportedAtMillis", System.currentTimeMillis())

        if (identity != null) {
            root.put(
                "identity",
                JSONObject().apply {
                    put("absUid", identity.absUid ?: JSONObject.NULL)
                    put("shinobiHandle", identity.shinobiHandle ?: JSONObject.NULL)
                    put("displayName", identity.displayName ?: JSONObject.NULL)
                    put("avatarUri", identity.avatarUri ?: JSONObject.NULL)
                    put("handleKey", identity.handleKey ?: JSONObject.NULL)
                }
            )
        }

        val spacesArr = JSONArray()
        spaces.forEach { s ->
            spacesArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("ownerId", s.ownerId)
                    put("name", s.name)
                    put("description", s.description)
                    put("accentKey", s.accentKey)
                    put("category", s.category)
                }
            )
        }
        root.put("boards", spacesArr)

        val memArr = JSONArray()
        memories.forEach { m ->
            memArr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("title", m.title)
                    put("content", m.content)
                    put("category", m.category)
                    put("status", m.status)
                    put("actionableTask", m.actionableTask)
                    put("tags", JSONArray(m.tags))
                    put("subtasks", JSONArray(m.subtasks))
                    put("completedSubtasks", JSONArray(m.completedSubtasks))
                    put("sharedListId", m.sharedListId ?: JSONObject.NULL)
                    put("sharedListName", m.sharedListName)
                    put("reminderAtMillis", m.reminderAtMillis ?: JSONObject.NULL)
                    put("photoUri", m.photoUri ?: JSONObject.NULL)
                    put("videoUri", m.videoUri ?: JSONObject.NULL)
                    put("youtubeUrl", m.youtubeUrl ?: JSONObject.NULL)
                    put("aiOrganized", m.aiOrganized)
                    put("aiNote", m.aiNote ?: JSONObject.NULL)
                }
            )
        }
        root.put("memories", memArr)

        root.put("savedVideos", JSONArray(savedVideos.distinct()))
        return root.toString(2)
    }

    fun importVaultJson(
        rawJson: String,
        ownerId: String
    ): Result<VaultImportBundle> = runCatching {
        val root = JSONObject(rawJson.trim())
        val boardsOut = mutableListOf<SharedList>()
        val boardsArr = root.optJSONArray("boards") ?: JSONArray()
        for (i in 0 until boardsArr.length()) {
            val o = boardsArr.optJSONObject(i) ?: continue
            val name = o.optString("name").trim()
            if (name.isBlank()) continue
            boardsOut += SharedList(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                ownerId = ownerId,
                memberUids = listOf(ownerId),
                name = name,
                description = o.optString("description"),
                accentKey = SpaceAccent.fromRaw(o.optString("accentKey")).name,
                category = SpaceCategory.fromRaw(o.optString("category")).name
            )
        }

        val memOut = mutableListOf<MemoryItem>()
        val memArr = root.optJSONArray("memories") ?: JSONArray()
        for (i in 0 until memArr.length()) {
            val o = memArr.optJSONObject(i) ?: continue
            val title = o.optString("title").trim()
            val content = o.optString("content").trim()
            if (title.isBlank() && content.isBlank()) continue

            fun jsonStringList(key: String): List<String> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (j in 0 until arr.length()) {
                        arr.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            }

            memOut += MemoryItem(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                ownerId = ownerId,
                memberUids = listOf(ownerId),
                title = title.ifBlank { content.take(64) },
                content = content,
                category = MemoryCategory.fromRaw(o.optString("category")).name,
                status = MemoryStatus.fromRaw(o.optString("status")).name,
                actionableTask = o.optBoolean("actionableTask", false),
                tags = jsonStringList("tags"),
                subtasks = jsonStringList("subtasks"),
                completedSubtasks = jsonStringList("completedSubtasks"),
                sharedListId = o.optString("sharedListId").takeIf { it.isNotBlank() && it != "null" },
                sharedListName = o.optString("sharedListName").ifBlank { "Personal" },
                reminderAtMillis = if (o.isNull("reminderAtMillis")) null else o.optLong("reminderAtMillis").takeIf { it > 0L },
                photoUri = o.optString("photoUri").takeIf { it.isNotBlank() && it != "null" },
                videoUri = o.optString("videoUri").takeIf { it.isNotBlank() && it != "null" },
                youtubeUrl = o.optString("youtubeUrl").takeIf { it.isNotBlank() && it != "null" },
                aiOrganized = o.optBoolean("aiOrganized", false),
                aiNote = o.optString("aiNote").takeIf { it.isNotBlank() && it != "null" }
            )
        }

        val savedVideosOut = buildList {
            val arr = root.optJSONArray("savedVideos")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() && it != "null" }?.let(::add)
                }
            }
        }

        val identityObj = root.optJSONObject("identity")
        val identity = if (identityObj != null) {
            VaultIdentityBackup(
                absUid = identityObj.optString("absUid").takeIf { it.isNotBlank() && it != "null" },
                shinobiHandle = identityObj.optString("shinobiHandle").takeIf { it.isNotBlank() && it != "null" },
                displayName = identityObj.optString("displayName").takeIf { it.isNotBlank() && it != "null" },
                avatarUri = identityObj.optString("avatarUri").takeIf { it.isNotBlank() && it != "null" },
                handleKey = identityObj.optString("handleKey").takeIf { it.isNotBlank() && it != "null" }
            )
        } else null

        VaultImportBundle(
            memories = memOut,
            spaces = boardsOut,
            savedVideos = savedVideosOut,
            identity = identity
        )
    }

    suspend fun generateHtmlCapsule(
        context: Context,
        memories: List<MemoryItem>,
        ownerName: String
    ): File = withContext(Dispatchers.IO) {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val cardsHtml = buildString {
            memories.forEach { item ->
                val thumbSrc = BitmapStudioUtils.encodeThumbnailDataUri(context, item.photoUri)
                    ?: YouTubeUtils.getThumbnailUrl(item.youtubeUrl)
                val safeTitle = escapeHtml(item.title.ifBlank { "Untitled Pin" })
                val safeBody = escapeHtml(item.content)
                val safeBoard = escapeHtml(item.sharedListName.ifBlank { "Personal" })
                val safeTags = item.tags.filterNot { it.startsWith("vault:") }.joinToString(" · ") {
                    "#" + escapeHtml(it.removePrefix("element:"))
                }
                append("<article class=\"card\">")
                if (!thumbSrc.isNullOrBlank()) {
                    append("<img src=\"${escapeHtml(thumbSrc)}\" loading=\"lazy\" alt=\"$safeTitle\"/>")
                }
                append("<div class=\"meta\"><span class=\"board\">$safeBoard</span>")
                if (!item.youtubeUrl.isNullOrBlank()) {
                    append(" <a class=\"yt\" href=\"${escapeHtml(item.youtubeUrl)}\" target=\"_blank\" rel=\"noopener\">Watch YouTube</a>")
                }
                append("</div>")
                append("<h3>$safeTitle</h3>")
                if (safeBody.isNotBlank()) {
                    append("<p>$safeBody</p>")
                }
                if (safeTags.isNotBlank()) {
                    append("<div class=\"tags\">$safeTags</div>")
                }
                if (item.subtasks.isNotEmpty()) {
                    append("<ul class=\"kunai\">")
                    item.subtasks.forEach { st -> append("<li>${escapeHtml(st)}</li>") }
                    append("</ul>")
                }
                append("</article>\n")
            }
        }

        val html = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>Absolution Vault Capsule — ${escapeHtml(ownerName)}</title>
            <style>
            :root{color-scheme:dark;--bg:#07090E;--card:#111622;--border:#26324A;--cyan:#00E5FF;--red:#EF4444;--txt:#F4F4F5;--muted:#9CA3AF}
            *{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--txt);font-family:system-ui,-apple-system,sans-serif;padding:20px}
            header{display:flex;justify-content:space-between;align-items:center;border-bottom:1px solid var(--border);padding-bottom:14px;margin-bottom:20px;flex-wrap:wrap;gap:12px}
            .brand{font-size:20px;font-weight:800;letter-spacing:.08em;color:var(--cyan)}
            .sub{color:var(--muted);font-size:13px}
            .grid{columns:2 260px;column-gap:14px}
            .card{break-inside:avoid;background:var(--card);border:1px solid var(--border);border-radius:16px;padding:12px;margin:0 0 14px}
            .card img{width:100%;border-radius:12px;display:block;margin-bottom:10px}
            .meta{display:flex;justify-content:space-between;align-items:center;font-size:11px;margin-bottom:6px}
            .board{color:var(--cyan);font-weight:700;text-transform:uppercase}
            .yt{color:var(--red);font-weight:700;text-decoration:none}
            h3{margin:0 0 6px;font-size:15px}
            p{margin:0 0 8px;color:var(--muted);font-size:13px;line-height:1.45;white-space:pre-wrap}
            .tags{font-size:11px;color:var(--cyan);opacity:.85}
            .kunai{margin:8px 0 0;padding-left:18px;font-size:12px;color:#FBBF24}
            </style>
            </head>
            <body>
            <header>
              <div><div class="brand">ABSOLUTION // VAULT CAPSULE</div><div class="sub">${escapeHtml(ownerName)} · ${memories.size} pins · $dateStr</div></div>
              <div class="sub">100% Portable Offline Archive</div>
            </header>
            <main class="grid">
            $cardsHtml
            </main>
            </body>
            </html>
        """.trimIndent()

        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val outFile = File(context.cacheDir, "Absolution_Capsule_$stamp.html")
        outFile.writeText(html, Charsets.UTF_8)
        outFile
    }

    suspend fun writeJsonBackupFile(
        context: Context,
        jsonContent: String
    ): File = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val outFile = File(context.cacheDir, "Absolution-Vault-Backup-$stamp.json")
        outFile.writeText(jsonContent, Charsets.UTF_8)
        outFile
    }

    suspend fun writeJsonToUri(
        context: Context,
        uri: Uri,
        jsonContent: String
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(jsonContent.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Cannot open output stream")
            true
        }.getOrDefault(false)
    }

    suspend fun readTextFromUri(
        context: Context,
        uri: Uri
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: error("Cannot read backup file")
        }
    }

    fun shareFileViaIntent(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun escapeHtml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
