package com.example.ai.magin

import com.example.model.AssistantMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * ⚑ LANDMARK — MAGIN-X thread session (v-2:5).
 *
 * Owns "which thread is open" and keeps the ViewModel's single `assistantMessages` flow in sync with
 * [MaginThreadStore]. The ViewModel's chat code (askAssistant, action tags, undo auto-save…) keeps writing
 * to that one flow; this class watches it and saves the open thread ~0.4 s after each change.
 *
 *  - First message in a fresh chat → a new thread row appears instantly (title "New chat" → first 6 words).
 *  - First MAGIN-X reply → one tiny [titler] call (Groq race) writes a short title; offline keeps the fallback.
 *  - Opening an old thread does NOT bump it to "Today" (only real changes are saved).
 *  - Delete is soft for [UNDO_WINDOW_MS] so the drawer's Undo can restore it.
 */
class MaginThreadSession(
    private val scope: CoroutineScope,
    private val store: MaginThreadStore?,
    private val messages: MutableStateFlow<List<AssistantMessage>>,
    private val isBusy: () -> Boolean,
    private val titler: suspend (firstQuestion: String) -> String?
) {
    companion object {
        const val SAVE_DELAY_MS = 400L
        const val UNDO_WINDOW_MS = 6_000L
    }

    private val _threads = MutableStateFlow<List<MaginThread>>(emptyList())
    val threads: StateFlow<List<MaginThread>> = _threads.asStateFlow()

    private val _currentId = MutableStateFlow<String?>(null)
    val currentThreadId: StateFlow<String?> = _currentId.asStateFlow()

    /** The thread waiting in the Undo window (drawer shows "Deleted · Undo" while non-null). */
    private val _pendingDelete = MutableStateFlow<MaginThread?>(null)
    val pendingDelete: StateFlow<MaginThread?> = _pendingDelete.asStateFlow()

    private val io = Mutex()
    private var lastSaved: List<AssistantMessage> = emptyList()
    private var pendingSave: Pair<String, List<AssistantMessage>>? = null
    private var saveJob: Job? = null
    private var deleteJob: Job? = null
    private val titleRequested = HashSet<String>()
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { io.withLock { store?.loadIndex().orEmpty() } }
            _threads.update { current -> (current + loaded).distinctBy { it.id } }
            withContext(Dispatchers.IO) { io.withLock { store?.sweepOrphans(_threads.value.map { it.id }.toSet()) } }
            // Legacy: the pre-v-2:5 single chat lived only in memory; if it has content, move it into a thread.
            val legacy = messages.value
            if (_currentId.value == null && legacy.isNotEmpty()) {
                MaginThreadLogic.migrateLegacy(legacy)?.let { (row, msgs) ->
                    _threads.update { listOf(row) + it }
                    _currentId.value = row.id
                    lastSaved = msgs
                    withContext(Dispatchers.IO) { io.withLock { store?.saveMessages(row.id, msgs); store?.saveIndex(_threads.value) } }
                }
            }
            messages.collect { onMessagesChanged(it) }
        }
    }

    private fun onMessagesChanged(list: List<AssistantMessage>) {
        if (list == lastSaved) return
        if (list.isEmpty()) return
        var id = _currentId.value
        if (id == null) {
            val now = System.currentTimeMillis()
            val row = MaginThread(
                id = MaginThreadLogic.newId(),
                title = MaginThreadLogic.NEW_CHAT_TITLE,
                createdAt = now,
                updatedAt = now
            )
            id = row.id
            _currentId.value = id
            _threads.update { listOf(MaginThreadLogic.touch(row, list, now)) + it }
        }
        pendingSave = id to list
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            flushNow()
        }
    }

    /** Saves the pending change right away (called before switching threads and from the timer). */
    fun flushNow() {
        val (id, list) = pendingSave ?: return
        pendingSave = null
        saveJob?.cancel()
        lastSaved = list
        val row = _threads.value.firstOrNull { it.id == id } ?: return // deleted meanwhile
        val touched = MaginThreadLogic.touch(row, list).copy(archived = false)
        _threads.update { all -> MaginThreadLogic.enforceCap(all.map { if (it.id == id) touched else it }) }
        val snapshot = _threads.value
        scope.launch(Dispatchers.IO) { io.withLock { store?.saveMessages(id, list); store?.saveIndex(snapshot) } }
        maybeTitle(touched, list)
    }

    private fun maybeTitle(row: MaginThread, list: List<AssistantMessage>) {
        if (!row.autoTitle || row.id in titleRequested) return
        val firstQ = list.firstOrNull { it.isUser && it.text.isNotBlank() }?.text ?: return
        if (list.none { !it.isUser && it.text.isNotBlank() }) return
        titleRequested += row.id
        scope.launch {
            val title = MaginThreadLogic.sanitizeTitle(runCatching { titler(firstQ.removePrefix("[Photo attached] ")) }.getOrNull())
                ?: return@launch
            var changed = false
            _threads.update { all ->
                all.map {
                    if (it.id == row.id && it.autoTitle) { changed = true; it.copy(title = title, autoTitle = false) } else it
                }
            }
            if (changed) saveIndexAsync()
        }
    }

    private fun saveIndexAsync() {
        val snapshot = _threads.value
        scope.launch(Dispatchers.IO) { io.withLock { store?.saveIndex(snapshot) } }
    }

    /** Starts a fresh empty chat. Returns false while MAGIN-X is replying (unless [force]). */
    fun newThread(force: Boolean = false): Boolean {
        if (!force && isBusy()) return false
        flushNow()
        _currentId.value = null
        lastSaved = emptyList()
        messages.value = emptyList()
        return true
    }

    /** Opens a saved thread. Returns false while MAGIN-X is replying. */
    fun open(id: String): Boolean {
        if (isBusy()) return false
        if (id == _currentId.value) return true
        flushNow()
        scope.launch {
            val msgs = withContext(Dispatchers.IO) { io.withLock { store?.loadMessages(id).orEmpty() } }
            lastSaved = msgs
            _currentId.value = id
            messages.value = msgs
        }
        return true
    }

    fun rename(id: String, title: String) {
        val clean = title.replace(Regex("\\s+"), " ").trim().take(60)
        if (clean.isEmpty()) return
        _threads.update { all -> all.map { if (it.id == id) it.copy(title = clean, autoTitle = false) else it } }
        saveIndexAsync()
    }

    fun togglePin(id: String) {
        _threads.update { all -> all.map { if (it.id == id) it.copy(pinned = !it.pinned, archived = false) else it } }
        saveIndexAsync()
    }

    /** Soft delete with an Undo window. Returns false if it's the open thread while MAGIN-X is replying. */
    fun delete(id: String): Boolean {
        if (id == _currentId.value && !newThread()) return false
        finalizeDelete()
        val row = _threads.value.firstOrNull { it.id == id } ?: return false
        _threads.update { all -> all.filterNot { it.id == id } }
        _pendingDelete.value = row
        saveIndexAsync()
        deleteJob = scope.launch {
            delay(UNDO_WINDOW_MS)
            finalizeDelete()
        }
        return true
    }

    fun undoDelete() {
        val row = _pendingDelete.value ?: return
        deleteJob?.cancel()
        _pendingDelete.value = null
        _threads.update { all -> (all + row).distinctBy { it.id } }
        saveIndexAsync()
    }

    private fun finalizeDelete() {
        val row = _pendingDelete.value ?: return
        deleteJob?.cancel()
        _pendingDelete.value = null
        titleRequested -= row.id
        scope.launch(Dispatchers.IO) { io.withLock { store?.delete(row.id) } }
    }

    /** Text transcript for Share (reads the file unless it's the open thread). */
    suspend fun transcript(id: String): String {
        val row = _threads.value.firstOrNull { it.id == id }
        val msgs = if (id == _currentId.value) messages.value
        else withContext(Dispatchers.IO) { io.withLock { store?.loadMessages(id).orEmpty() } }
        return MaginThreadLogic.transcript(row?.title ?: MaginThreadLogic.NEW_CHAT_TITLE, msgs)
    }

    /** Title/preview matches plus full-text body matches (3+ letters). */
    suspend fun search(query: String): List<MaginThread> {
        val all = _threads.value
        val quick = MaginThreadLogic.search(all, query)
        if (query.trim().length < 3 || store == null) return quick
        val quickIds = quick.map { it.id }.toSet()
        val body = withContext(Dispatchers.IO) {
            io.withLock { store.bodyMatches(all.map { it.id }.filterNot { it in quickIds }, query) }
        }
        return quick + all.filter { it.id in body }.sortedByDescending { it.updatedAt }
    }
}
