package com.absolute.maginx.data

import android.content.Context
import com.absolute.maginx.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Pure encoding, sanitization, and validation helpers for MAGIN X Firestore chat documents
 * (`/users/{userId}/maginx_chats/{chatId}`). Kept independent of Android Context for JVM unit testing.
 */
object MaginXChatCodec {
    private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")
    const val MAX_MESSAGES_PER_CHAT = 200
    const val MAX_TEXT_CHARS = 12_000
    const val MAX_REASONING_CHARS = 4_000
    const val MAX_FILE_TEXT_CHARS = 2_000

    fun isValidId(id: String): Boolean = id.length in 1..128 && VALID_ID_REGEX.matches(id)

    fun sanitizeMessages(messages: List<ChatMsg>): List<Map<String, Any>> {
        return messages.takeLast(MAX_MESSAGES_PER_CHAT).map { msg ->
            val cleanRole = if (msg.role == "assistant") "assistant" else "user"
            val cleanId = msg.id.trim().take(128).ifBlank { "msg_${msg.time.coerceAtLeast(0L)}" }
            val cleanImages = msg.images
                .map { it.trim().take(500) }
                .filter { it.isNotBlank() && !it.startsWith("data:") }
                .take(8)
            val cleanSources = msg.sources.take(10).map { src ->
                mapOf(
                    "title" to src.title.trim().take(160),
                    "url" to src.url.trim().take(500),
                    "snippet" to src.snippet.trim().take(400)
                )
            }
            val raw = mutableMapOf<String, Any?>(
                "id" to cleanId,
                "role" to cleanRole,
                "text" to msg.text.take(MAX_TEXT_CHARS),
                "time" to msg.time.coerceAtLeast(0L),
                "images" to cleanImages.takeIf { it.isNotEmpty() },
                "fileName" to msg.fileName?.trim()?.take(200)?.ifBlank { null },
                "fileText" to msg.fileText?.trim()?.take(MAX_FILE_TEXT_CHARS)?.ifBlank { null },
                "reasoning" to msg.reasoning.take(MAX_REASONING_CHARS).ifBlank { null },
                "via" to msg.via.trim().take(120).ifBlank { null },
                "ms" to msg.ms.takeIf { it > 0L },
                "sources" to cleanSources.takeIf { it.isNotEmpty() },
                "rating" to msg.rating.takeIf { it == 1 || it == -1 },
                "error" to msg.error.takeIf { it },
                "memoryNote" to msg.memoryNote?.trim()?.take(200)?.ifBlank { null },
                "crisis" to msg.crisis.takeIf { it },
                "bookmarked" to msg.bookmarked.takeIf { it }
            )
            @Suppress("UNCHECKED_CAST")
            raw.filterValues { it != null } as Map<String, Any>
        }
    }

    fun buildCreatePayload(
        userId: String,
        thread: ChatThread,
        createdTimestampValue: Any = FieldValue.serverTimestamp(),
        updatedTimestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to userId,
            "title" to thread.title.trim().ifBlank { "New chat" }.take(160),
            "persona" to thread.persona.trim().ifBlank { "auto" }.take(64),
            "vibe" to thread.vibe.trim().take(120),
            "projectId" to thread.projectId?.trim()?.take(128)?.ifBlank { null },
            "pinned" to thread.pinned,
            "archived" to thread.archived,
            "locked" to thread.locked,
            "createdMillis" to thread.created.coerceAtLeast(0L),
            "updatedMillis" to thread.updated.coerceAtLeast(0L),
            "messages" to sanitizeMessages(thread.messages),
            "createdAt" to createdTimestampValue,
            "updatedAt" to updatedTimestampValue
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    fun buildUpdatePayload(
        thread: ChatThread,
        hadProjectId: Boolean,
        updatedTimestampValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> {
        val updates = mutableMapOf<String, Any>(
            "title" to thread.title.trim().ifBlank { "New chat" }.take(160),
            "persona" to thread.persona.trim().ifBlank { "auto" }.take(64),
            "vibe" to thread.vibe.trim().take(120),
            "pinned" to thread.pinned,
            "archived" to thread.archived,
            "locked" to thread.locked,
            "updatedMillis" to thread.updated.coerceAtLeast(0L),
            "messages" to sanitizeMessages(thread.messages),
            "updatedAt" to updatedTimestampValue
        )
        val cleanProjectId = thread.projectId?.trim()?.take(128)?.ifBlank { null }
        if (cleanProjectId != null) {
            updates["projectId"] = cleanProjectId
        } else if (hadProjectId) {
            updates["projectId"] = FieldValue.delete()
        }
        return updates
    }

    fun fromDocument(doc: DocumentSnapshot): ChatThread? {
        if (!doc.exists()) return null
        val createdFallback = doc.getTimestamp(
            "createdAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time ?: 0L
        val updatedFallback = doc.getTimestamp(
            "updatedAt",
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )?.toDate()?.time ?: createdFallback

        val created = (doc.get("createdMillis") as? Number)?.toLong() ?: createdFallback
        val updated = (doc.get("updatedMillis") as? Number)?.toLong() ?: updatedFallback
        val rawMessages = (doc.get("messages") as? List<*>) ?: emptyList<Any?>()
        val messages = rawMessages.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val msgId = (m["id"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val role = (m["role"] as? String)?.takeIf { it == "user" || it == "assistant" } ?: "user"
            val rawImages = (m["images"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            val rawSources = (m["sources"] as? List<*>)?.mapNotNull { srcAny ->
                val s = srcAny as? Map<*, *> ?: return@mapNotNull null
                val url = s["url"] as? String ?: return@mapNotNull null
                Source(
                    title = s["title"] as? String ?: "",
                    url = url,
                    snippet = s["snippet"] as? String ?: ""
                )
            } ?: emptyList()
            ChatMsg(
                id = msgId,
                role = role,
                text = m["text"] as? String ?: "",
                time = (m["time"] as? Number)?.toLong() ?: 0L,
                images = rawImages,
                fileName = (m["fileName"] as? String)?.takeIf { it.isNotBlank() },
                fileText = (m["fileText"] as? String)?.takeIf { it.isNotBlank() },
                reasoning = m["reasoning"] as? String ?: "",
                via = m["via"] as? String ?: "",
                ms = (m["ms"] as? Number)?.toLong() ?: 0L,
                sources = rawSources,
                rating = (m["rating"] as? Number)?.toInt() ?: 0,
                error = m["error"] as? Boolean ?: false,
                memoryNote = (m["memoryNote"] as? String)?.takeIf { it.isNotBlank() },
                crisis = m["crisis"] as? Boolean ?: false,
                bookmarked = m["bookmarked"] as? Boolean ?: false
            )
        }
        return ChatThread(
            id = doc.id,
            title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: "New chat",
            created = created,
            updated = updated,
            persona = doc.getString("persona")?.takeIf { it.isNotBlank() } ?: "auto",
            projectId = doc.getString("projectId")?.takeIf { it.isNotBlank() },
            pinned = doc.getBoolean("pinned") ?: false,
            messages = messages,
            vibe = doc.getString("vibe") ?: "",
            archived = doc.getBoolean("archived") ?: false,
            locked = doc.getBoolean("locked") ?: false
        )
    }
}

class FirestoreChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String = auth.currentUser?.uid
        ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun chatsCollection(userId: String) =
        db.collection("users").document(userId).collection("maginx_chats")

    fun observeChats(userId: String): Flow<List<ChatThread>> = flow {
        require(MaginXChatCodec.isValidId(userId)) { "Invalid userId for Firestore query" }
        val path = "users/$userId/maginx_chats"
        emitAll(
            chatsCollection(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { MaginXChatCodec.fromDocument(it) }
                        .sortedByDescending { it.updated }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertChat(userId: String, thread: ChatThread): Result<Unit> {
        val path = "users/$userId/maginx_chats/${thread.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(MaginXChatCodec.isValidId(userId) && MaginXChatCodec.isValidId(thread.id)) {
                "Invalid chat document ID"
            }
            val docRef = chatsCollection(uid).document(thread.id)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(MaginXChatCodec.buildCreatePayload(uid, thread)).await()
            } else {
                docRef.update(
                    MaginXChatCodec.buildUpdatePayload(
                        thread = thread,
                        hadProjectId = snap.contains("projectId")
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChat(userId: String, chatId: String): Result<Unit> {
        val path = "users/$userId/maginx_chats/$chatId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(MaginXChatCodec.isValidId(uid) && MaginXChatCodec.isValidId(chatId)) {
                "Invalid chat document ID"
            }
            chatsCollection(uid).document(chatId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAllChats(userId: String): Result<Int> {
        val path = "users/$userId/maginx_chats"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(MaginXChatCodec.isValidId(uid)) { "Invalid userId" }
            val snapshot = chatsCollection(uid).get().await()
            var deleted = 0
            for (chunk in snapshot.documents.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
                deleted += chunk.size
            }
            Result.success(deleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
