package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.model.SharedList
import com.example.model.SpaceAccent
import com.example.model.SpaceCategory
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

private val Context.maginLocalVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "magin_local_vault"
)

/**
 * Private on-device storage powering "Sign in later" guest mode without anonymous Firebase auth.
 * Preserves full memory, album/space, and starred YouTube functionality locally until the user
 * optionally connects their Google Account for cloud sync.
 */
class LocalVaultStore(private val context: Context) {

    private object Keys {
        val MEMORIES_JSON = stringPreferencesKey("local_memories_json")
        val SPACES_JSON = stringPreferencesKey("local_spaces_json")
        val SAVED_VIDEOS_JSON = stringPreferencesKey("local_saved_videos_json")
    }

    val memoriesFlow: Flow<List<MemoryItem>> = context.maginLocalVaultDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> parseMemories(prefs[Keys.MEMORIES_JSON]) }

    val spacesFlow: Flow<List<SharedList>> = context.maginLocalVaultDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> parseSpaces(prefs[Keys.SPACES_JSON]) }

    val savedVideosFlow: Flow<List<String>> = context.maginLocalVaultDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> parseStringArray(prefs[Keys.SAVED_VIDEOS_JSON]) }

    suspend fun createMemory(
        ownerId: String,
        title: String,
        content: String,
        category: MemoryCategory,
        status: MemoryStatus,
        actionableTask: Boolean,
        tags: List<String>,
        subtasks: List<String>,
        sharedListId: String?,
        sharedListName: String,
        reminderAtMillis: Long?,
        photoUri: String?,
        videoUri: String? = null,
        youtubeUrl: String?,
        aiOrganized: Boolean,
        aiNote: String?
    ): String {
        val id = "local_${UUID.randomUUID()}"
        val now = Timestamp.now()
        val item = MemoryItem(
            id = id,
            ownerId = ownerId,
            memberUids = listOf(ownerId),
            title = title.trim().ifBlank { content.trim().take(64) }.take(160),
            content = content.trim().ifBlank { title.trim() }.take(2500),
            category = category.name,
            status = status.name,
            actionableTask = actionableTask,
            tags = tags.take(8),
            subtasks = subtasks.take(10),
            completedSubtasks = emptyList(),
            sharedListId = sharedListId,
            sharedListName = sharedListName.ifBlank { "Personal" },
            reminderAtMillis = reminderAtMillis,
            snoozedUntilMillis = null,
            photoUri = photoUri,
            videoUri = videoUri,
            youtubeUrl = youtubeUrl,
            aiOrganized = aiOrganized,
            aiNote = aiNote,
            createdAt = now,
            updatedAt = now
        )
        context.maginLocalVaultDataStore.edit { prefs ->
            val current = parseMemories(prefs[Keys.MEMORIES_JSON])
            prefs[Keys.MEMORIES_JSON] = encodeMemories(listOf(item) + current)
        }
        return id
    }

    suspend fun updateMemory(updated: MemoryItem) {
        val next = updated.copy(updatedAt = Timestamp.now())
        context.maginLocalVaultDataStore.edit { prefs ->
            val current = parseMemories(prefs[Keys.MEMORIES_JSON])
            val replaced = current.map { if (it.id == next.id) next else it }
            prefs[Keys.MEMORIES_JSON] = encodeMemories(replaced)
        }
    }

    suspend fun deleteMemory(memoryId: String) {
        context.maginLocalVaultDataStore.edit { prefs ->
            val current = parseMemories(prefs[Keys.MEMORIES_JSON])
            prefs[Keys.MEMORIES_JSON] = encodeMemories(current.filterNot { it.id == memoryId })
        }
    }

    suspend fun clearAllMemories(): Int {
        var count = 0
        context.maginLocalVaultDataStore.edit { prefs ->
            val current = parseMemories(prefs[Keys.MEMORIES_JSON])
            count = current.size
            prefs.remove(Keys.MEMORIES_JSON)
        }
        return count
    }

    suspend fun createSpace(
        ownerId: String,
        name: String,
        description: String,
        accent: SpaceAccent,
        category: SpaceCategory
    ): String {
        val id = "local_space_${UUID.randomUUID()}"
        val now = Timestamp.now()
        val space = SharedList(
            id = id,
            ownerId = ownerId,
            memberUids = listOf(ownerId),
            name = name.trim().take(60),
            description = description.trim().take(200),
            accentKey = accent.name,
            category = category.name,
            createdAt = now,
            updatedAt = now
        )
        context.maginLocalVaultDataStore.edit { prefs ->
            val current = parseSpaces(prefs[Keys.SPACES_JSON])
            prefs[Keys.SPACES_JSON] = encodeSpaces(current + space)
        }
        return id
    }

    suspend fun setSavedVideos(urls: List<String>) {
        context.maginLocalVaultDataStore.edit { prefs ->
            val arr = JSONArray()
            urls.distinct().take(60).forEach { arr.put(it) }
            prefs[Keys.SAVED_VIDEOS_JSON] = arr.toString()
        }
    }

    suspend fun snapshotAllForSync(): Triple<List<MemoryItem>, List<SharedList>, List<String>> {
        val prefs = context.maginLocalVaultDataStore.data.first()
        return Triple(
            parseMemories(prefs[Keys.MEMORIES_JSON]),
            parseSpaces(prefs[Keys.SPACES_JSON]),
            parseStringArray(prefs[Keys.SAVED_VIDEOS_JSON])
        )
    }

    suspend fun clearAfterCloudSync() {
        context.maginLocalVaultDataStore.edit { prefs ->
            prefs.remove(Keys.MEMORIES_JSON)
            prefs.remove(Keys.SPACES_JSON)
            prefs.remove(Keys.SAVED_VIDEOS_JSON)
        }
    }

    private fun parseMemories(raw: String?): List<MemoryItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val createdMs = obj.optLong("createdAtMillis", System.currentTimeMillis())
                    val updatedMs = obj.optLong("updatedAtMillis", createdMs)
                    add(
                        MemoryItem(
                            id = obj.optString("id"),
                            ownerId = obj.optString("ownerId"),
                            memberUids = jsonToList(obj.optJSONArray("memberUids")),
                            title = obj.optString("title"),
                            content = obj.optString("content"),
                            category = obj.optString("category", MemoryCategory.PERSONAL.name),
                            status = obj.optString("status", MemoryStatus.ACTIVE.name),
                            actionableTask = obj.optBoolean("actionableTask", false),
                            tags = jsonToList(obj.optJSONArray("tags")),
                            subtasks = jsonToList(obj.optJSONArray("subtasks")),
                            completedSubtasks = jsonToList(obj.optJSONArray("completedSubtasks")),
                            sharedListId = obj.optString("sharedListId").ifBlank { null },
                            sharedListName = obj.optString("sharedListName", "Personal"),
                            reminderAtMillis = if (obj.has("reminderAtMillis") && !obj.isNull("reminderAtMillis")) {
                                obj.optLong("reminderAtMillis")
                            } else null,
                            snoozedUntilMillis = if (obj.has("snoozedUntilMillis") && !obj.isNull("snoozedUntilMillis")) {
                                obj.optLong("snoozedUntilMillis")
                            } else null,
                            photoUri = obj.optString("photoUri").ifBlank { null },
                            videoUri = obj.optString("videoUri").ifBlank { null },
                            youtubeUrl = obj.optString("youtubeUrl").ifBlank { null },
                            aiOrganized = obj.optBoolean("aiOrganized", false),
                            aiNote = obj.optString("aiNote").ifBlank { null },
                            createdAt = millisToTimestamp(createdMs),
                            updatedAt = millisToTimestamp(updatedMs)
                        )
                    )
                }
            }.sortedByDescending { it.createdAt?.seconds ?: 0L }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeMemories(list: List<MemoryItem>): String {
        val arr = JSONArray()
        list.forEach { m ->
            val obj = JSONObject().apply {
                put("id", m.id)
                put("ownerId", m.ownerId)
                put("memberUids", listToJson(m.memberUids))
                put("title", m.title)
                put("content", m.content)
                put("category", m.category)
                put("status", m.status)
                put("actionableTask", m.actionableTask)
                put("tags", listToJson(m.tags))
                put("subtasks", listToJson(m.subtasks))
                put("completedSubtasks", listToJson(m.completedSubtasks))
                m.sharedListId?.let { put("sharedListId", it) }
                put("sharedListName", m.sharedListName)
                m.reminderAtMillis?.let { put("reminderAtMillis", it) }
                m.snoozedUntilMillis?.let { put("snoozedUntilMillis", it) }
                m.photoUri?.let { put("photoUri", it) }
                m.videoUri?.let { put("videoUri", it) }
                m.youtubeUrl?.let { put("youtubeUrl", it) }
                put("aiOrganized", m.aiOrganized)
                m.aiNote?.let { put("aiNote", it) }
                put("createdAtMillis", timestampToMillis(m.createdAt))
                put("updatedAtMillis", timestampToMillis(m.updatedAt))
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun parseSpaces(raw: String?): List<SharedList> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val createdMs = obj.optLong("createdAtMillis", System.currentTimeMillis())
                    add(
                        SharedList(
                            id = obj.optString("id"),
                            ownerId = obj.optString("ownerId"),
                            memberUids = jsonToList(obj.optJSONArray("memberUids")),
                            name = obj.optString("name"),
                            description = obj.optString("description"),
                            accentKey = obj.optString("accentKey", SpaceAccent.FOREST.name),
                            category = obj.optString("category", SpaceCategory.PERSONAL.name),
                            createdAt = millisToTimestamp(createdMs),
                            updatedAt = millisToTimestamp(createdMs)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeSpaces(list: List<SharedList>): String {
        val arr = JSONArray()
        list.forEach { s ->
            val obj = JSONObject().apply {
                put("id", s.id)
                put("ownerId", s.ownerId)
                put("memberUids", listToJson(s.memberUids))
                put("name", s.name)
                put("description", s.description)
                put("accentKey", s.accentKey)
                put("category", s.category)
                put("createdAtMillis", timestampToMillis(s.createdAt))
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun parseStringArray(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            jsonToList(JSONArray(raw))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun jsonToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                if (v.isNotBlank()) add(v)
            }
        }
    }

    private fun listToJson(items: List<String>): JSONArray {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr
    }

    private fun millisToTimestamp(ms: Long): Timestamp {
        return Timestamp(ms / 1000L, ((ms % 1000L) * 1_000_000L).toInt())
    }

    private fun timestampToMillis(ts: Timestamp?): Long {
        if (ts == null) return System.currentTimeMillis()
        return ts.seconds * 1000L + ts.nanoseconds / 1_000_000L
    }
}
