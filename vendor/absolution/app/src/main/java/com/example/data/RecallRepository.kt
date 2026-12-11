package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.model.SharedList
import com.example.model.SpaceAccent
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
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
import java.util.concurrent.TimeUnit

class RecallRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeMemories(userId: String): Flow<List<MemoryItem>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "memories"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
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

    fun observeSharedLists(userId: String): Flow<List<SharedList>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "shared_lists"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SharedList::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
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

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllUsers(): Flow<List<UserProfile>> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "public_users"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<UserProfile> { it.updatedAt?.seconds ?: 0L }
                            .thenBy { it.displayName.lowercase() }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    emit(emptyList())
                }
        )
    }

    suspend fun updateUserProfile(
        userId: String,
        displayName: String? = null,
        avatarUri: String? = null,
        youtubeChannel: String? = null,
        savedVideos: List<String>? = null
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val docRef = db.collection("users").document(userId)
            val snapshot = docRef.get().await()
            val safeSaved = savedVideos?.map { it.trim().take(500) }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.take(60)

            val resolvedName: String
            val resolvedAvatar: String?
            val resolvedChannel: String?
            val resolvedCount: Int

            if (!snapshot.exists()) {
                resolvedName = (displayName?.trim()?.ifBlank { null } ?: "Creator").take(80)
                resolvedAvatar = avatarUri?.trim()?.takeIf { it.isNotBlank() }?.take(2000)
                resolvedChannel = youtubeChannel?.trim()?.takeIf { it.isNotBlank() }?.take(200)
                resolvedCount = safeSaved?.size ?: 0
                val createPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to resolvedName,
                    "samplesSeeded" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).apply {
                    resolvedAvatar?.let { put("avatarUri", it) }
                    resolvedChannel?.let { put("youtubeChannel", it) }
                    safeSaved?.let { put("savedVideos", it) }
                }
                docRef.set(createPayload).await()
            } else {
                val existingName = snapshot.getString("displayName")?.takeIf { it.isNotBlank() } ?: "Creator"
                resolvedName = displayName?.trim()?.takeIf { it.isNotBlank() }?.take(80) ?: existingName
                resolvedAvatar = avatarUri?.trim()?.takeIf { it.isNotBlank() }?.take(2000)
                    ?: snapshot.getString("avatarUri")?.takeIf { it.isNotBlank() }
                resolvedChannel = youtubeChannel?.trim()?.take(200)
                    ?: snapshot.getString("youtubeChannel")?.takeIf { it.isNotBlank() }
                resolvedCount = safeSaved?.size
                    ?: (snapshot.get("savedVideos") as? List<*>)?.size
                    ?: 0
                val updates = mutableMapOf<String, Any>(
                    "updatedAt" to FieldValue.serverTimestamp()
                ).apply {
                    displayName?.trim()?.takeIf { it.isNotBlank() }?.let { put("displayName", it.take(80)) }
                    avatarUri?.trim()?.takeIf { it.isNotBlank() }?.let { put("avatarUri", it.take(2000)) }
                    youtubeChannel?.trim()?.let { put("youtubeChannel", it.take(200)) }
                    safeSaved?.let { put("savedVideos", it) }
                }
                docRef.update(updates).await()
            }
            syncPublicUserProfile(
                uid = uid,
                displayName = resolvedName,
                avatarUri = resolvedAvatar,
                youtubeChannel = resolvedChannel,
                savedVideosCount = resolvedCount
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureUserProfileAndSeedSamples(
        userId: String,
        displayName: String
    ): Result<Unit> {
        val userPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val userRef = db.collection("users").document(uid)
            val snapshot = userRef.get().await()
            val safeName = displayName.trim().ifBlank { "Magin User" }.take(80)
            val resolvedName: String
            val resolvedAvatar: String?
            val resolvedChannel: String?
            val resolvedCount: Int

            if (!snapshot.exists()) {
                resolvedName = safeName
                resolvedAvatar = auth.currentUser?.photoUrl?.toString()?.take(2000)
                resolvedChannel = null
                resolvedCount = 0
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "samplesSeeded" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).apply {
                    resolvedAvatar?.takeIf { it.isNotBlank() }?.let { put("avatarUri", it) }
                }
                userRef.set(payload).await()
            } else {
                val existingName = snapshot.getString("displayName")
                resolvedName = if (existingName.isNullOrBlank()) {
                    userRef.update(
                        mapOf(
                            "displayName" to safeName,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    safeName
                } else {
                    existingName
                }
                resolvedAvatar = snapshot.getString("avatarUri")?.takeIf { it.isNotBlank() }
                    ?: auth.currentUser?.photoUrl?.toString()?.take(2000)
                resolvedChannel = snapshot.getString("youtubeChannel")?.takeIf { it.isNotBlank() }
                resolvedCount = (snapshot.get("savedVideos") as? List<*>)?.size ?: 0
            }
            syncPublicUserProfile(
                uid = uid,
                displayName = resolvedName,
                avatarUri = resolvedAvatar,
                youtubeChannel = resolvedChannel,
                savedVideosCount = resolvedCount
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    private suspend fun syncPublicUserProfile(
        uid: String,
        displayName: String,
        avatarUri: String?,
        youtubeChannel: String?,
        savedVideosCount: Int
    ) {
        try {
            val publicRef = db.collection("public_users").document(uid)
            val existingPublic = publicRef.get().await()
            if (!existingPublic.exists()) {
                val createMap = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to displayName.trim().ifBlank { "Creator" }.take(80),
                    "savedVideosCount" to savedVideosCount.coerceIn(0, 500),
                    "statusText" to "Signed into Absolution",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).apply {
                    avatarUri?.trim()?.takeIf { it.isNotBlank() }?.let { put("avatarUri", it.take(2000)) }
                    youtubeChannel?.trim()?.takeIf { it.isNotBlank() }?.let { put("youtubeChannel", it.take(200)) }
                }
                publicRef.set(createMap).await()
            } else {
                val updateMap = mutableMapOf<String, Any>(
                    "displayName" to displayName.trim().ifBlank { "Creator" }.take(80),
                    "savedVideosCount" to savedVideosCount.coerceIn(0, 500),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).apply {
                    avatarUri?.trim()?.takeIf { it.isNotBlank() }?.let { put("avatarUri", it.take(2000)) }
                    youtubeChannel?.trim()?.takeIf { it.isNotBlank() }?.let { put("youtubeChannel", it.take(200)) }
                }
                publicRef.update(updateMap).await()
            }
        } catch (_: Exception) {
            // Non-blocking directory mirror; private user profile remains intact
        }
    }

    suspend fun clearAllUserMemories(userId: String): Result<Int> {
        val path = "memories"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val snapshot = db.collection(path)
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            var deleted = 0
            val chunks = snapshot.documents.chunked(400)
            for (chunk in chunks) {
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

    suspend fun createMemory(
        title: String,
        content: String,
        category: MemoryCategory,
        status: MemoryStatus = MemoryStatus.ACTIVE,
        actionableTask: Boolean = false,
        tags: List<String> = emptyList(),
        subtasks: List<String> = emptyList(),
        sharedListId: String? = null,
        sharedListName: String = "Personal",
        memberUids: List<String>? = null,
        reminderAtMillis: Long? = null,
        photoUri: String? = null,
        videoUri: String? = null,
        youtubeUrl: String? = null,
        aiOrganized: Boolean = false,
        aiNote: String? = null
    ): Result<String> {
        var docPath = "memories"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("memories").document()
            docPath = docRef.path
            val finalMembers = ((memberUids ?: emptyList()) + uid).distinct().take(10)
            val payload = buildMemoryCreateMap(
                ownerId = uid,
                memberUids = finalMembers,
                title = title,
                content = content,
                category = category,
                status = status,
                actionableTask = actionableTask,
                tags = tags,
                subtasks = subtasks,
                completedSubtasks = emptyList(),
                sharedListId = sharedListId,
                sharedListName = sharedListName,
                reminderAtMillis = reminderAtMillis,
                snoozedUntilMillis = null,
                photoUri = photoUri,
                videoUri = videoUri,
                youtubeUrl = youtubeUrl,
                aiOrganized = aiOrganized,
                aiNote = aiNote
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMemory(
        memory: MemoryItem,
        title: String = memory.title,
        content: String = memory.content,
        category: MemoryCategory = memory.categoryEnum,
        status: MemoryStatus = memory.statusEnum,
        actionableTask: Boolean = memory.actionableTask,
        tags: List<String> = memory.tags,
        subtasks: List<String> = memory.subtasks,
        completedSubtasks: List<String> = memory.completedSubtasks,
        sharedListId: String? = memory.sharedListId,
        sharedListName: String = memory.sharedListName,
        memberUids: List<String> = memory.memberUids,
        reminderAtMillis: Long? = memory.reminderAtMillis,
        snoozedUntilMillis: Long? = memory.snoozedUntilMillis,
        photoUri: String? = memory.photoUri,
        videoUri: String? = memory.videoUri,
        youtubeUrl: String? = memory.youtubeUrl,
        aiOrganized: Boolean = memory.aiOrganized,
        aiNote: String? = memory.aiNote
    ): Result<Unit> {
        val docPath = "memories/${memory.id}"
        return try {
            val uid = requireUserId()
            require(memory.id.isNotBlank()) { "Memory ID must not be blank" }
            val docRef = db.collection("memories").document(memory.id)
            val isOwner = memory.ownerId == uid

            val updates = if (isOwner) {
                val safeTitle = title.trim().ifBlank { content.trim().take(60) }.take(160)
                val safeContent = content.trim().ifBlank { safeTitle }.take(2500)
                val safeTags = tags.map { it.trim().take(24) }.filter { it.isNotBlank() }.distinct().take(8)
                val safeSubtasks = subtasks.map { it.trim().take(120) }.filter { it.isNotBlank() }.distinct().take(10)
                val safeCompleted = completedSubtasks.filter { it in safeSubtasks }.distinct().take(10)
                val safeMembers = (listOf(memory.ownerId) + memberUids).distinct().take(10)

                mutableMapOf<String, Any>(
                    "title" to safeTitle,
                    "content" to safeContent,
                    "category" to category.name,
                    "status" to status.name,
                    "actionableTask" to actionableTask,
                    "tags" to safeTags,
                    "subtasks" to safeSubtasks,
                    "completedSubtasks" to safeCompleted,
                    "sharedListName" to sharedListName.trim().ifBlank { "Personal" }.take(60),
                    "memberUids" to safeMembers,
                    "aiOrganized" to aiOrganized,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).apply {
                    if (!sharedListId.isNullOrBlank()) {
                        put("sharedListId", sharedListId.trim().take(128))
                    } else if (memory.sharedListId != null) {
                        put("sharedListId", FieldValue.delete())
                    }
                    if (reminderAtMillis != null && reminderAtMillis >= 0L) {
                        put("reminderAtMillis", reminderAtMillis)
                    } else if (memory.reminderAtMillis != null) {
                        put("reminderAtMillis", FieldValue.delete())
                    }
                    if (snoozedUntilMillis != null && snoozedUntilMillis >= 0L) {
                        put("snoozedUntilMillis", snoozedUntilMillis)
                    } else if (memory.snoozedUntilMillis != null) {
                        put("snoozedUntilMillis", FieldValue.delete())
                    }
                    // NOTE: MutableMap.put() returns the *previous* value (null for a new key), so the old
                    // `put(...) ?: put(FieldValue.delete())` chain always fell through to the delete and wiped
                    // the photo / video / YouTube link on every edit. Use explicit branches instead.
                    putMediaField(this, "photoUri", photoUri, memory.photoUri, maxLength = 2000)
                    putMediaField(this, "videoUri", videoUri, memory.videoUri, maxLength = 2000)
                    putMediaField(this, "youtubeUrl", youtubeUrl, memory.youtubeUrl, maxLength = 500)
                    val trimmedNote = aiNote?.trim()?.take(400)
                    if (!trimmedNote.isNullOrBlank()) {
                        put("aiNote", trimmedNote)
                    } else if (memory.aiNote != null) {
                        put("aiNote", FieldValue.delete())
                    }
                }
            } else {
                // Tier 2 collaborator update: only status, subtasks, completedSubtasks, reminder, snooze
                val safeSubtasks = subtasks.map { it.trim().take(120) }.filter { it.isNotBlank() }.distinct().take(10)
                val safeCompleted = completedSubtasks.filter { it in safeSubtasks }.distinct().take(10)
                mutableMapOf<String, Any>(
                    "status" to status.name,
                    "subtasks" to safeSubtasks,
                    "completedSubtasks" to safeCompleted,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).apply {
                    if (reminderAtMillis != null && reminderAtMillis >= 0L) {
                        put("reminderAtMillis", reminderAtMillis)
                    } else if (memory.reminderAtMillis != null) {
                        put("reminderAtMillis", FieldValue.delete())
                    }
                    if (snoozedUntilMillis != null && snoozedUntilMillis >= 0L) {
                        put("snoozedUntilMillis", snoozedUntilMillis)
                    } else if (memory.snoozedUntilMillis != null) {
                        put("snoozedUntilMillis", FieldValue.delete())
                    }
                }
            }

            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /** Sets [key] to the new value, deletes it only when it was cleared, and leaves it untouched otherwise. */
    private fun putMediaField(
        updates: MutableMap<String, Any>,
        key: String,
        newValue: String?,
        oldValue: String?,
        maxLength: Int
    ) {
        val clean = newValue?.trim()?.takeIf { it.isNotBlank() }
        if (clean != null) {
            updates[key] = clean.take(maxLength)
        } else if (!oldValue.isNullOrBlank()) {
            updates[key] = FieldValue.delete()
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> {
        val docPath = "memories/$memoryId"
        return try {
            requireUserId()
            require(memoryId.isNotBlank()) { "Memory ID must not be blank" }
            db.collection("memories").document(memoryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createSharedList(
        name: String,
        description: String,
        accent: SpaceAccent,
        category: com.example.model.SpaceCategory = com.example.model.SpaceCategory.PROJECTS,
        initialCollaboratorUid: String? = null
    ): Result<String> {
        var docPath = "shared_lists"
        return try {
            val uid = requireUserId()
            val safeName = name.trim().take(60)
            require(safeName.isNotBlank()) { "Space name cannot be empty" }
            val docRef = db.collection("shared_lists").document()
            docPath = docRef.path
            val members = buildList {
                add(uid)
                val extra = initialCollaboratorUid?.trim()
                if (!extra.isNullOrBlank() && extra != uid) add(extra.take(128))
            }
            docRef.set(
                mapOf(
                    "ownerId" to uid,
                    "memberUids" to members,
                    "name" to safeName,
                    "description" to description.trim().take(200),
                    "accentKey" to accent.name,
                    "category" to category.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addCollaboratorToSharedList(
        list: SharedList,
        collaboratorUid: String
    ): Result<Unit> {
        val docPath = "shared_lists/${list.id}"
        return try {
            requireUserId()
            val cleanUid = collaboratorUid.trim().take(128)
            require(cleanUid.isNotBlank()) { "Collaborator ID cannot be empty" }
            val updatedMembers = (listOf(list.ownerId) + list.memberUids + cleanUid).distinct().take(10)
            db.collection("shared_lists").document(list.id)
                .update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    private fun buildMemoryCreateMap(
        ownerId: String,
        memberUids: List<String>,
        title: String,
        content: String,
        category: MemoryCategory,
        status: MemoryStatus,
        actionableTask: Boolean,
        tags: List<String>,
        subtasks: List<String>,
        completedSubtasks: List<String>,
        sharedListId: String?,
        sharedListName: String,
        reminderAtMillis: Long?,
        snoozedUntilMillis: Long?,
        photoUri: String? = null,
        videoUri: String? = null,
        youtubeUrl: String? = null,
        aiOrganized: Boolean,
        aiNote: String?
    ): Map<String, Any> {
        val safeContent = content.trim().ifBlank { title.trim() }.take(2500)
        val safeTitle = title.trim().ifBlank { safeContent.take(64) }.take(160)
        val safeMembers = (listOf(ownerId) + memberUids).distinct().take(10)
        val safeTags = tags.map { it.trim().take(24) }.filter { it.isNotBlank() }.distinct().take(8)
        val safeSubtasks = subtasks.map { it.trim().take(120) }.filter { it.isNotBlank() }.distinct().take(10)
        val safeCompleted = completedSubtasks.filter { it in safeSubtasks }.distinct().take(10)
        val safeListName = sharedListName.trim().ifBlank { "Personal" }.take(60)

        val rawMap = mutableMapOf<String, Any?>(
            "ownerId" to ownerId,
            "memberUids" to safeMembers,
            "title" to safeTitle,
            "content" to safeContent,
            "category" to category.name,
            "status" to status.name,
            "actionableTask" to actionableTask,
            "tags" to safeTags,
            "subtasks" to safeSubtasks,
            "completedSubtasks" to safeCompleted,
            "sharedListId" to sharedListId?.trim()?.take(128)?.ifBlank { null },
            "sharedListName" to safeListName,
            "reminderAtMillis" to reminderAtMillis?.takeIf { it >= 0L },
            "snoozedUntilMillis" to snoozedUntilMillis?.takeIf { it >= 0L },
            "photoUri" to photoUri?.trim()?.take(2000)?.ifBlank { null },
            "videoUri" to videoUri?.trim()?.take(2000)?.ifBlank { null },
            "youtubeUrl" to youtubeUrl?.trim()?.take(500)?.ifBlank { null },
            "aiOrganized" to aiOrganized,
            "aiNote" to aiNote?.trim()?.take(400)?.ifBlank { null },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return rawMap.filterValues { it != null } as Map<String, Any>
    }
}
