package com.example.ui

import com.example.chat.ChatEngine
import com.example.chat.ChatMessage
import com.example.chat.ChatProtocol
import com.example.chat.Conversation
import com.example.chat.MqttConnectionState
import com.example.chat.PeerPresence
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.RecallAiService
import com.example.data.LocalVaultStore
import com.example.data.RecallRepository
import com.example.data.SettingsRepository
import com.example.ai.magin.MaginAction
import com.example.ai.magin.MaginActions
import com.example.ai.magin.MaginChatAgent
import com.example.ai.magin.MaginX
import com.example.model.AccentPalette
import com.example.model.ActionPulseEvent
import com.example.model.AlarmSoundPreference
import com.example.model.AppSettings
import com.example.model.AppStartJingle
import com.example.model.AppThemeMode
import com.example.model.AssistantMessage
import com.example.model.BackdropMode
import com.example.model.ElementMood
import com.example.model.FontScalePreset
import com.example.model.FontStylePreset
import com.example.model.HudTone
import com.example.model.MemoriesLayoutMode
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.model.MusicTrack
import com.example.model.ReminderFilter
import com.example.model.SearchEngineOption
import com.example.model.SharedList
import com.example.model.SpaceAccent
import com.example.model.SpaceCategory
import com.example.model.TaskTimerState
import com.example.model.TrendingSuggestion
import com.example.model.UserProfile
import com.example.model.YouTubePlaybackMode
import com.example.model.YouTubeStarBehavior
import com.example.model.YouTubeUtils
import com.example.model.withElementMood
import com.example.model.withShadowVault
import com.example.ui.components.DailyTaskStats
import com.example.ui.components.computeDailyTaskStats
import com.example.util.AlarmSoundPlayer
import com.example.util.BitmapStudioUtils
import com.example.util.MediaPersistence
import com.example.util.MaginMusicEngine
import com.example.util.NotificationHelper
import com.example.util.ProceduralAmbientMixer
import com.example.util.ReminderPreset
import com.example.util.TimeUtils
import com.example.util.VaultBackupCodec
import com.example.util.VaultIdentityBackup
import com.example.util.triggerHapticPulse
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AssistantUiState {
    data object Idle : AssistantUiState
    data object Loading : AssistantUiState
    data class Streaming(val text: String) : AssistantUiState
    data class Error(val message: String) : AssistantUiState
}

data class WorkspaceFilters(
    val searchQuery: String = "",
    val selectedCategory: MemoryCategory? = null,
    val selectedStatus: MemoryStatus? = null,
    val selectedReminderFilter: ReminderFilter = ReminderFilter.ALL,
    val selectedSpaceName: String? = null,
    val selectedElementMood: ElementMood? = null,
    val includeShadowVault: Boolean = false
)

class RecallViewModel(
    private val repository: RecallRepository?,
    private val localVault: LocalVaultStore,
    private val aiService: RecallAiService,
    private val settingsRepository: SettingsRepository,
    val currentUserId: String,
    val currentDisplayName: String,
    val isGuestMode: Boolean,
    private val appContext: Context? = null
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = AppSettings()
        )

    private val _filters = MutableStateFlow(WorkspaceFilters())
    val filters: StateFlow<WorkspaceFilters> = _filters.asStateFlow()

    private val _captureText = MutableStateFlow("")
    val captureText: StateFlow<String> = _captureText.asStateFlow()

    private val _aiAutoOrganizeEnabled = MutableStateFlow(true)
    val aiAutoOrganizeEnabled: StateFlow<Boolean> = _aiAutoOrganizeEnabled.asStateFlow()

    private val _isCapturing = MutableStateFlow(false)
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    private val _pendingReminderMillis = MutableStateFlow<Long?>(null)
    val pendingReminderMillis: StateFlow<Long?> = _pendingReminderMillis.asStateFlow()

    private val _pendingSpace = MutableStateFlow<SharedList?>(null)
    val pendingSpace: StateFlow<SharedList?> = _pendingSpace.asStateFlow()

    private val _pendingPhotoUri = MutableStateFlow<String?>(null)
    val pendingPhotoUri: StateFlow<String?> = _pendingPhotoUri.asStateFlow()

    private val _pendingVideoUri = MutableStateFlow<String?>(null)
    val pendingVideoUri: StateFlow<String?> = _pendingVideoUri.asStateFlow()

    private val _pendingYouTubeUrl = MutableStateFlow<String?>(null)
    val pendingYouTubeUrl: StateFlow<String?> = _pendingYouTubeUrl.asStateFlow()

    private val _pendingElementMood = MutableStateFlow<ElementMood?>(null)
    val pendingElementMood: StateFlow<ElementMood?> = _pendingElementMood.asStateFlow()

    private val _pendingShadowVault = MutableStateFlow(false)
    val pendingShadowVault: StateFlow<Boolean> = _pendingShadowVault.asStateFlow()

    private val _shadowVaultUnlocked = MutableStateFlow(false)
    val shadowVaultUnlocked: StateFlow<Boolean> = _shadowVaultUnlocked.asStateFlow()

    private val _gachaMemory = MutableStateFlow<MemoryItem?>(null)
    val gachaMemory: StateFlow<MemoryItem?> = _gachaMemory.asStateFlow()

    private val _miniPlayerMemory = MutableStateFlow<MemoryItem?>(null)
    val miniPlayerMemory: StateFlow<MemoryItem?> = _miniPlayerMemory.asStateFlow()

    private val _boardPlayQueue = MutableStateFlow<List<MemoryItem>>(emptyList())
    val boardPlayQueue: StateFlow<List<MemoryItem>> = _boardPlayQueue.asStateFlow()

    private val _boardQueueIndex = MutableStateFlow(0)
    val boardQueueIndex: StateFlow<Int> = _boardQueueIndex.asStateFlow()

    private val _duplicateYouTubePin = MutableStateFlow<MemoryItem?>(null)
    val duplicateYouTubePin: StateFlow<MemoryItem?> = _duplicateYouTubePin.asStateFlow()

    private val _clipboardDetectedUrl = MutableStateFlow<String?>(null)
    val clipboardDetectedUrl: StateFlow<String?> = _clipboardDetectedUrl.asStateFlow()
    private var lastInspectedClipboardUrl: String? = null

    private val toastChannel = Channel<String>(Channel.UNLIMITED)

    private val _activeYouTubeUrl = MutableStateFlow<String?>(null)
    val activeYouTubeUrl: StateFlow<String?> = _activeYouTubeUrl.asStateFlow()

    private val _actionPulse = MutableStateFlow<ActionPulseEvent?>(null)
    val actionPulse: StateFlow<ActionPulseEvent?> = _actionPulse.asStateFlow()

    private val _isYouTubeLoadPending = MutableStateFlow(false)
    val isYouTubeLoadPending: StateFlow<Boolean> = _isYouTubeLoadPending.asStateFlow()

    private val _lastPoppedMemoryId = MutableStateFlow<String?>(null)
    val lastPoppedMemoryId: StateFlow<String?> = _lastPoppedMemoryId.asStateFlow()
    private var popResetJob: Job? = null

    val currentMusicTrack: StateFlow<MusicTrack> = MaginMusicEngine.currentTrackFlow
    val isMusicPlaying: StateFlow<Boolean> = MaginMusicEngine.isPlayingFlow

    private val _taskTimerState = MutableStateFlow(TaskTimerState())
    val taskTimerState: StateFlow<TaskTimerState> = _taskTimerState.asStateFlow()
    private var timerJob: Job? = null
    private val notifiedReminderIds = mutableSetOf<String>()


    private val _absUid = MutableStateFlow("")
    val absUid: StateFlow<String> = _absUid.asStateFlow()

    // ---------------------------------------------------------------- Messages (MQTT over WSS)
    // The engine is process-wide (one MQTT connection); it is null in JVM tests without a Context.
    private val chatEngine: ChatEngine? = appContext?.let { ctx -> runCatching { ChatEngine.get(ctx) }.getOrNull() }
    val chatConnectionState: StateFlow<MqttConnectionState> =
        chatEngine?.connectionState ?: MutableStateFlow(MqttConnectionState.OFFLINE)
    val chatConversations: StateFlow<List<Conversation>> =
        chatEngine?.conversations ?: MutableStateFlow(emptyList())
    val chatTotalUnread: StateFlow<Int> = chatEngine?.totalUnread ?: MutableStateFlow(0)
    val chatTyping: StateFlow<Map<String, String>> = chatEngine?.typing ?: MutableStateFlow(emptyMap())
    val chatPresence: StateFlow<Map<String, PeerPresence>> = chatEngine?.presence ?: MutableStateFlow(emptyMap())
    val chatIncoming: Flow<ChatEngine.IncomingEvent> = chatEngine?.incoming ?: emptyFlow()
    val chatPublicRooms: StateFlow<List<com.example.chat.PublicRoomInfo>> =
        chatEngine?.publicRooms ?: MutableStateFlow(ChatProtocol.BUILT_IN_ROOMS.map { com.example.chat.PublicRoomInfo(it, emptyList(), false) })
    val chatDirectory: StateFlow<List<com.example.chat.DirectoryUser>> = chatEngine?.directory ?: MutableStateFlow(emptyList())
    private val _chatBadge = MutableStateFlow<String?>(chatEngine?.badge() ?: ChatProtocol.BADGES.first())
    val chatBadge: StateFlow<String?> = _chatBadge.asStateFlow()

    fun setChatBadge(badge: String?) {
        _chatBadge.value = badge
        chatEngine?.setBadge(badge)
    }

    fun reactToChatMessage(conversationId: String, messageId: String, emoji: String) {
        chatEngine?.react(conversationId, messageId, emoji)
    }

    fun createPublicChatRoom(name: String, topic: String): String =
        chatEngine?.createPublicRoom(name, topic) ?: ChatProtocol.roomConversationId(name)

    /** Chat id (abs_…) of a Discover Users profile, matched through the hashed account id on their chat card. */
    fun chatIdForAccount(accountUid: String): String? {
        if (accountUid.isBlank()) return null
        if (accountUid == currentUserId) return chatId.takeIf { it.isNotBlank() }
        val hash = com.example.chat.AccountHash.of(accountUid)
        return chatDirectory.value.firstOrNull { it.accountHash == hash }?.id
    }

    /** The id other people type to reach this user (stable, unique, included in vault backups). */
    val chatId: String get() = ChatProtocol.normalizeId(_absUid.value)

    fun chatMessages(conversationId: String): Flow<List<ChatMessage>> =
        chatEngine?.messages(conversationId) ?: flowOf(emptyList())

    fun startChatDm(peerId: String): String =
        chatEngine?.startDm(peerId) ?: ChatProtocol.dmConversationId(peerId)

    fun joinChatRoom(roomId: String): String =
        chatEngine?.joinRoom(roomId) ?: ChatProtocol.roomConversationId(roomId)

    fun sendChatMessage(conversationId: String, text: String, replyTo: ChatMessage? = null) {
        chatEngine?.send(conversationId, text, replyTo)
    }

    fun notifyChatTyping(conversationId: String, typing: Boolean) {
        chatEngine?.notifyTyping(conversationId, typing)
    }

    fun openChatThread(conversationId: String) {
        chatEngine?.openThread(conversationId)
    }

    fun closeChatThread(conversationId: String) {
        chatEngine?.closeThread(conversationId)
    }

    fun deleteChatMessage(conversationId: String, messageId: String, forEveryone: Boolean) {
        val eng = chatEngine ?: return
        if (forEveryone) eng.unsendMessage(conversationId, messageId) else eng.deleteMessageForMe(conversationId, messageId)
    }

    fun deleteChat(conversationId: String) {
        chatEngine?.deleteConversation(conversationId)
    }

    fun retryChatConnection() {
        chatEngine?.retryNow()
    }

    fun setChatForeground(visible: Boolean) {
        chatEngine?.setForeground(visible)
    }

    private val _briefingText = MutableStateFlow<String?>(null)
    val briefingText: StateFlow<String?> = _briefingText.asStateFlow()

    val userProfile: StateFlow<UserProfile?> = if (isGuestMode || repository == null) {
        combine(
            settingsRepository.settingsFlow,
            localVault.savedVideosFlow
        ) { appSettings, saved ->
            UserProfile(
                id = currentUserId,
                userId = currentUserId,
                displayName = appSettings.guestDisplayName.ifBlank { currentDisplayName },
                avatarUri = appSettings.guestAvatarUri,
                savedVideos = saved,
                samplesSeeded = true,
                aiAutoOrganize = appSettings.aiAutoOrganize,
                alarmSound = appSettings.alarmSound.name
            )
        }
    } else {
        repository.observeUserProfile(currentUserId)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = if (isGuestMode) {
            UserProfile(id = currentUserId, userId = currentUserId, displayName = currentDisplayName)
        } else null
    )

    val allUsers: StateFlow<List<UserProfile>> = if (isGuestMode || repository == null) {
        userProfile.map { listOfNotNull(it) }
    } else {
        repository.observeAllUsers()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _reorganizingMemoryId = MutableStateFlow<String?>(null)
    val reorganizingMemoryId: StateFlow<String?> = _reorganizingMemoryId.asStateFlow()

    private val _assistantMessages = MutableStateFlow<List<AssistantMessage>>(emptyList())
    val assistantMessages: StateFlow<List<AssistantMessage>> = _assistantMessages.asStateFlow()

    private val _assistantState = MutableStateFlow<AssistantUiState>(AssistantUiState.Idle)
    val assistantState: StateFlow<AssistantUiState> = _assistantState.asStateFlow()

    // ───────────────────────────────────────── MAGIN-X threads (v-2:5, engine: ai/magin/MaginThreadSession)
    private val maginThreads = com.example.ai.magin.MaginThreadSession(
        scope = viewModelScope,
        store = appContext?.let { com.example.ai.magin.MaginThreadStore(java.io.File(it.filesDir, "magin_threads")) },
        messages = _assistantMessages,
        isBusy = { _assistantState.value is AssistantUiState.Loading || _assistantState.value is AssistantUiState.Streaming },
        titler = { q ->
            com.example.ai.magin.MaginOnlineCore.complete(
                messages = listOf(
                    com.example.ai.magin.MaginMsg(
                        "system",
                        "Write a 2 to 5 word title for a chat that starts with the user's message. " +
                            "Reply with the title only: no quotes, no emoji, no full stop."
                    ),
                    com.example.ai.magin.MaginMsg("user", q.take(400))
                ),
                temperature = 0.3,
                maxTokens = 16,
                timeoutMs = 6_000L
            )?.text
        }
    ).also { it.start() }
    val maginThreadList: StateFlow<List<com.example.ai.magin.MaginThread>> = maginThreads.threads
    val currentMaginThreadId: StateFlow<String?> = maginThreads.currentThreadId
    val pendingDeletedMaginThread: StateFlow<com.example.ai.magin.MaginThread?> = maginThreads.pendingDelete

    fun newMaginThread(): Boolean = maginThreads.newThread()
    fun openMaginThread(id: String): Boolean = maginThreads.open(id)
    fun renameMaginThread(id: String, title: String) = maginThreads.rename(id, title)
    fun toggleMaginThreadPin(id: String) = maginThreads.togglePin(id)
    fun deleteMaginThread(id: String): Boolean = maginThreads.delete(id)
    fun undoDeleteMaginThread() = maginThreads.undoDelete()
    suspend fun maginThreadTranscript(id: String): String = maginThreads.transcript(id)
    suspend fun searchMaginThreads(query: String): List<com.example.ai.magin.MaginThread> = maginThreads.search(query)

    /** 👍 / 👎 under a MAGIN-X answer (tapping the same one again clears it). */
    fun setAssistantFeedback(messageId: String, value: Int) {
        _assistantMessages.value = _assistantMessages.value.map {
            if (it.id == messageId) it.copy(feedback = if (it.feedback == value) 0 else value) else it
        }
    }

    /** Regenerate: drops the last answer and asks the last question again (text questions only). */
    fun regenerateLastAnswer(context: Context? = null) {
        if (_assistantState.value is AssistantUiState.Loading || _assistantState.value is AssistantUiState.Streaming) return
        val msgs = _assistantMessages.value
        val idx = com.example.ai.magin.MaginThreadLogic.lastUserIndex(msgs)
        if (idx < 0) return
        val q = msgs[idx].text
        if (q.startsWith("[Photo attached]")) return
        _assistantMessages.value = msgs.take(idx)
        askAssistant(q, null, context)
    }

    val activeAiModelLabel: StateFlow<String> = aiService.activeModelLabel

    val memoriesState: StateFlow<UiState<List<MemoryItem>>> = (if (isGuestMode || repository == null) {
        localVault.memoriesFlow.map<List<MemoryItem>, UiState<List<MemoryItem>>> { list ->
            UiState.Success(list.map { MediaPersistence.repair(it, appContext?.packageName) })
        }
    } else {
        repository.observeMemories(currentUserId)
            .map<List<MemoryItem>, UiState<List<MemoryItem>>> { list ->
                UiState.Success(list.map { MediaPersistence.repair(it, appContext?.packageName) })
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing memories", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load memories."))
            }
    }).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    val sharedListsState: StateFlow<UiState<List<SharedList>>> = (if (isGuestMode || repository == null) {
        localVault.spacesFlow.map<List<SharedList>, UiState<List<SharedList>>> { UiState.Success(it) }
    } else {
        repository.observeSharedLists(currentUserId)
            .map<List<SharedList>, UiState<List<SharedList>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing shared lists", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load albums."))
            }
    }).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    val trendingSuggestions: StateFlow<List<TrendingSuggestion>> = memoriesState
        .map { state ->
            val list = (state as? UiState.Success)?.data ?: emptyList()
            RecallAiService.generateTrendingSuggestions(list)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = RecallAiService.generateTrendingSuggestions(emptyList())
        )

    val dailyTaskStats: StateFlow<DailyTaskStats> = memoriesState
        .map { state ->
            val list = (state as? UiState.Success)?.data ?: emptyList()
            computeDailyTaskStats(list)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = DailyTaskStats()
        )

    val filteredMemories: StateFlow<List<MemoryItem>> = combine(
        memoriesState,
        _filters
    ) { state, activeFilters ->
        val all = (state as? UiState.Success)?.data ?: emptyList()
        val now = System.currentTimeMillis()
        val query = activeFilters.searchQuery.trim()
        all.filter { item ->
            val matchesQuery = query.isBlank() ||
                item.title.contains(query, ignoreCase = true) ||
                item.content.contains(query, ignoreCase = true) ||
                item.tags.any { it.contains(query, ignoreCase = true) }

            val matchesCategory = activeFilters.selectedCategory == null ||
                item.categoryEnum == activeFilters.selectedCategory

            val matchesStatus = activeFilters.selectedStatus == null ||
                item.statusEnum == activeFilters.selectedStatus

            val matchesSpace = activeFilters.selectedSpaceName == null ||
                item.sharedListName == activeFilters.selectedSpaceName

            val matchesReminder = when (activeFilters.selectedReminderFilter) {
                ReminderFilter.ALL -> true
                ReminderFilter.OVERDUE -> item.isOverdue(now)
                ReminderFilter.UPCOMING -> item.isUpcoming(now)
                ReminderFilter.HAS_REMINDER -> item.reminderAtMillis != null
            }

            val matchesElement = activeFilters.selectedElementMood == null ||
                item.elementMoods.contains(activeFilters.selectedElementMood)

            val matchesShadow = if (activeFilters.includeShadowVault) {
                item.isShadowVault
            } else {
                !item.isShadowVault
            }

            matchesQuery && matchesCategory && matchesStatus && matchesSpace &&
                matchesReminder && matchesElement && matchesShadow
        }.sortedWith(
            compareBy<MemoryItem>(
                { it.statusEnum == MemoryStatus.COMPLETED },
                { it.statusEnum == MemoryStatus.SNOOZED },
                { !it.isOverdue(now) },
                { it.reminderAtMillis ?: Long.MAX_VALUE }
            ).thenByDescending { it.createdAt?.seconds ?: 0L }
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    init {
        if (!isGuestMode && repository != null) {
            viewModelScope.launch {
                repository.ensureUserProfileAndSeedSamples(
                    userId = currentUserId,
                    displayName = currentDisplayName
                ).onSuccess {
                    syncLocalVaultToCloudIfAny(repository)
                }.onFailure { err ->
                    _snackbarMessage.value = "Could not initialize profile: ${err.localizedMessage ?: "Unknown error"}"
                }
            }
        }
        viewModelScope.launch {
            settings.collect { appSettings ->
                _aiAutoOrganizeEnabled.value = appSettings.aiAutoOrganize
                _taskTimerState.value = _taskTimerState.value.copy(soundPreference = appSettings.alarmSound)
            }
        }
        viewModelScope.launch {
            memoriesState.collect { state ->
                if (state is UiState.Success) {
                    val result = aiService.generateBriefingText(state.data)
                    result.onSuccess { text ->
                        _briefingText.value = text
                        appContext?.let { c -> runCatching { com.example.engine.planner.MorningBriefing.saveSnapshot(c, text) } }
                    }
                }
            }
        }
        viewModelScope.launch {
            runCatching {
                _absUid.value = settingsRepository.getOrCreateAbsUid()
            }
        }
        if (!isGuestMode) {
            // Signing in on a new phone: the Gun mesh account brings back the same abs_ id + handle.
            viewModelScope.launch {
                com.example.mesh.MeshSync.restoredAbsId.collect { restored ->
                    val id = restored?.trim().orEmpty()
                    if (id.isNotBlank() && id != _absUid.value) {
                        settingsRepository.setAbsUid(id)
                        _absUid.value = id
                    }
                }
            }
            viewModelScope.launch {
                com.example.mesh.MeshSync.restoredName.collect { name ->
                    val n = name?.trim().orEmpty()
                    if (n.isNotBlank()) {
                        val current = settingsRepository.settingsFlow.first().shinobiHandle
                        if (current.isBlank() || current == "Shadow_01") settingsRepository.setShinobiHandle(n)
                    }
                }
            }
        }
        chatEngine?.let { engine ->
            viewModelScope.launch {
                combine(_absUid, settings.map { it.shinobiHandle }) { uid, handle -> uid to handle }
                    .collect { (uid, handle) ->
                        if (uid.isNotBlank()) engine.configure(uid, handle)
                    }
            }
            // Publish a hashed account id on my chat card so other people's Discover Users can show my abs_ id.
            if (!isGuestMode && currentUserId.isNotBlank() && currentUserId != "local_guest") {
                engine.setAccountHash(com.example.chat.AccountHash.of(currentUserId))
            }
        }
        viewModelScope.launch {
            val persistedSettings = settingsRepository.settingsFlow.first()
            if ((isGuestMode || repository == null) && !persistedSettings.hasSeededDemoPins) {
                val existing = localVault.memoriesFlow.first()
                if (existing.isEmpty()) {
                    seedStarterDemoPins()
                }
                settingsRepository.markDemoPinsSeeded()
            }
        }
        viewModelScope.launch {
            for (msg in toastChannel) {
                _snackbarMessage.value = msg
                delay(2600L)
                _snackbarMessage.value = null
                delay(340L) // allow 320ms slide-down + fade-out exit animation before unmount/next toast
            }
        }
        startReminderMonitor()
    }

    private suspend fun seedStarterDemoPins() {
        val upcomingMillis = System.currentTimeMillis() + 45L * 60L * 1000L
        localVault.createMemory(
            ownerId = currentUserId,
            title = "Lofi Rain Study Session",
            content = "Pinned ambient synth + rain loop for late-night sketching and recall blocks.",
            category = MemoryCategory.YOUTUBE,
            status = MemoryStatus.ACTIVE,
            actionableTask = false,
            tags = listOf("youtube", "lofi", "focus"),
            subtasks = listOf("00:45 - Warm electric piano drop", "04:12 - Deep recall loop"),
            sharedListId = null,
            sharedListName = "Personal",
            reminderAtMillis = null,
            photoUri = null,
            videoUri = null,
            youtubeUrl = "https://www.youtube.com/watch?v=jfKfPfyJRdk",
            aiOrganized = true,
            aiNote = "Saved widescreen YouTube study reference with Kunai timestamp pins."
        )
        localVault.createMemory(
            ownerId = currentUserId,
            title = "Dynamic Sakuga Motion Clip #shorts",
            content = "Vertical camera whip-pan and impact frame breakdown to study speed lines.",
            category = MemoryCategory.YOUTUBE,
            status = MemoryStatus.ACTIVE,
            actionableTask = false,
            tags = listOf("youtube", "shorts", "animation"),
            subtasks = listOf("00:08 - Keyframe smear", "00:19 - Camera whip pan"),
            sharedListId = null,
            sharedListName = "Personal",
            reminderAtMillis = null,
            photoUri = null,
            videoUri = null,
            youtubeUrl = "https://www.youtube.com/shorts/aqz-KE-bpKQ",
            aiOrganized = true,
            aiNote = "Vertical Shorts clip saved for rapid motion reference."
        )
        localVault.createMemory(
            ownerId = currentUserId,
            title = "Soul Society Neon Crest",
            content = "High-contrast cyan and crimson palette reference for dark anime UI styling.",
            category = MemoryCategory.PHOTOS,
            status = MemoryStatus.ACTIVE,
            actionableTask = false,
            tags = listOf("anime", "art", "neon"),
            subtasks = emptyList(),
            sharedListId = null,
            sharedListName = "Personal",
            reminderAtMillis = null,
            photoUri = "android.resource://${appContext?.packageName ?: "com.example"}/drawable/bg_ichigo_neon",
            videoUri = null,
            youtubeUrl = null,
            aiOrganized = true,
            aiNote = "Visual moodboard pin stored in your vault."
        )
        localVault.createMemory(
            ownerId = currentUserId,
            title = "Twilight Shrine Reflection",
            content = "Atmospheric dusk composition study for calm backgrounds and lighting.",
            category = MemoryCategory.PHOTOS,
            status = MemoryStatus.ACTIVE,
            actionableTask = false,
            tags = listOf("aesthetic", "calm", "reference"),
            subtasks = emptyList(),
            sharedListId = null,
            sharedListName = "Personal",
            reminderAtMillis = null,
            photoUri = "android.resource://${appContext?.packageName ?: "com.example"}/drawable/img_calm_hero",
            videoUri = null,
            youtubeUrl = null,
            aiOrganized = true,
            aiNote = "Saved atmosphere artwork pin."
        )
        localVault.createMemory(
            ownerId = currentUserId,
            title = "Character Arc Beats — Act II",
            content = "Key turning point: the seal isn't a cage, it's a compass pointing back to the first promise. Keep dialogue sparse during the rooftop confrontation.",
            category = MemoryCategory.WRITINGS,
            status = MemoryStatus.ACTIVE,
            actionableTask = false,
            tags = listOf("writing", "story", "notes"),
            subtasks = emptyList(),
            sharedListId = null,
            sharedListName = "Personal",
            reminderAtMillis = null,
            photoUri = null,
            videoUri = null,
            youtubeUrl = null,
            aiOrganized = true,
            aiNote = "Captured story beat under Writings."
        )
        localVault.createMemory(
            ownerId = currentUserId,
            title = "Review Sketchbook Poses & Timestamps",
            content = "Revisit saved sakuga keyframes and log two gesture pose studies before evening.",
            category = MemoryCategory.REMINDERS,
            status = MemoryStatus.ACTIVE,
            actionableTask = true,
            tags = listOf("reminder", "sketch", "recall"),
            subtasks = listOf("Check 00:08 keyframe smear", "Sketch 2 silhouette thumbnails"),
            sharedListId = null,
            sharedListName = "Personal",
            reminderAtMillis = upcomingMillis,
            photoUri = "android.resource://${appContext?.packageName ?: "com.example"}/drawable/img_splash_logo",
            videoUri = null,
            youtubeUrl = null,
            aiOrganized = true,
            aiNote = "Upcoming recall alert active in 45 minutes."
        )
    }

    private fun startReminderMonitor() {
        // v-2:2 Planner: real Android alarms (ring with the app closed, survive reboots).
        viewModelScope.launch {
            memoriesState.collect { st ->
                val ctx = appContext ?: return@collect
                val list = (st as? UiState.Success)?.data ?: return@collect
                // ✓ Done taps from reminder notifications while the app was closed.
                val done = com.example.engine.planner.ReminderScheduler.takePendingDone(ctx)
                if (done.isNotEmpty()) list.filter { it.id in done && it.statusEnum != MemoryStatus.COMPLETED }.forEach { setStatus(it, MemoryStatus.COMPLETED) }
                val reminders = list.mapNotNull { item ->
                    val at = item.snoozedUntilMillis ?: item.reminderAtMillis
                    if (item.statusEnum == MemoryStatus.ACTIVE && at != null && item.id !in done)
                        com.example.engine.planner.ReminderScheduler.Reminder(item.id, item.title, item.content.take(120), at) else null
                }
                runCatching { com.example.engine.planner.ReminderScheduler.sync(ctx, reminders, settings.value.alarmSound.name) }
            }
        }
        viewModelScope.launch {
            delay(1_500L)
            while (true) {
                val list = (memoriesState.value as? UiState.Success)?.data.orEmpty()
                val now = System.currentTimeMillis()
                val ctx0 = appContext
                val due = list.filter { item ->
                    val effectiveDueAt = item.snoozedUntilMillis ?: item.reminderAtMillis
                    item.statusEnum == MemoryStatus.ACTIVE &&
                        effectiveDueAt != null &&
                        effectiveDueAt <= now &&
                        !notifiedReminderIds.contains(item.id) &&
                        // Saved "fired" keys: an old reminder never rings again after a restart.
                        (ctx0 == null || !com.example.engine.planner.ReminderScheduler.wasFired(ctx0, item.id, effectiveDueAt))
                }
                due.forEach { item ->
                    notifiedReminderIds.add(item.id)
                    ctx0?.let { com.example.engine.planner.ReminderScheduler.markFired(it, item.id, item.snoozedUntilMillis ?: item.reminderAtMillis ?: 0L) }
                    enqueueToast("Overdue reminder: ${item.title}")
                    appContext?.let { ctx ->
                        NotificationHelper.showTaskReminderNotification(
                            context = ctx,
                            memoryId = item.id,
                            title = "Absolution Recall: ${item.title}",
                            content = item.content.ifBlank { "Scheduled memory recall is due now." }.take(120)
                        )
                        AlarmSoundPlayer.playAlarm(
                            context = ctx,
                            preference = settings.value.alarmSound,
                            loop = false,
                            scope = viewModelScope
                        )
                    }
                }
                delay(10_000L)
            }
        }
    }

    private suspend fun syncLocalVaultToCloudIfAny(repo: RecallRepository) {
        val (localMemories, localSpaces, localVideos) = localVault.snapshotAllForSync()
        if (localMemories.isEmpty() && localSpaces.isEmpty() && localVideos.isEmpty()) return

        var syncedCount = 0
        localSpaces.forEach { space ->
            repo.createSharedList(
                name = space.name,
                description = space.description,
                accent = space.accentEnum,
                category = space.categoryEnum
            )
        }
        localMemories.forEach { mem ->
            repo.createMemory(
                title = mem.title,
                content = mem.content,
                category = mem.categoryEnum,
                status = mem.statusEnum,
                actionableTask = mem.actionableTask,
                tags = mem.tags,
                subtasks = mem.subtasks,
                sharedListName = mem.sharedListName,
                reminderAtMillis = mem.reminderAtMillis,
                photoUri = mem.photoUri,
                videoUri = mem.videoUri,
                youtubeUrl = mem.youtubeUrl,
                aiOrganized = mem.aiOrganized,
                aiNote = mem.aiNote
            ).onSuccess { syncedCount++ }
        }
        if (localVideos.isNotEmpty()) {
            val currentCloud = userProfile.value?.savedVideos ?: emptyList()
            repo.updateUserProfile(
                userId = currentUserId,
                savedVideos = (localVideos + currentCloud).distinct().take(60)
            )
        }
        val guestName = settings.value.guestDisplayName
        val guestAvatar = settings.value.guestAvatarUri
        if (!guestAvatar.isNullOrBlank() || guestName != "Creator") {
            repo.updateUserProfile(
                userId = currentUserId,
                displayName = if (guestName != "Creator") guestName else null,
                avatarUri = guestAvatar
            )
        }
        localVault.clearAfterCloudSync()
        if (syncedCount > 0 || localVideos.isNotEmpty()) {
            _snackbarMessage.value = "Synced local vault ($syncedCount memories) to your Google Account"
        }
    }

    fun triggerActionPulse(titleAbove: String, messageBelow: String) {
        // Minor actions do not display the full-screen HUD logo overlay.
    }

    fun triggerMajorHud(
        titleAbove: String,
        messageBelow: String,
        tone: HudTone = HudTone.DEFAULT,
        holdUntilReady: Boolean = false
    ) {
        val singleEntry = com.example.ui.components.AbsoluteMaginCodex.selectSingleCodexForAction(titleAbove)
        _actionPulse.value = ActionPulseEvent(
            id = System.nanoTime(),
            titleAbove = titleAbove,
            messageBelow = messageBelow,
            isMajorTransition = true,
            codexEntries = listOf(singleEntry),
            tone = tone,
            holdUntilReady = holdUntilReady
        )
    }

    fun triggerMinorHud(
        titleAbove: String,
        messageBelow: String,
        tone: HudTone = HudTone.DEFAULT
    ) {
        // Minor actions intentionally skip the full-screen HUD logo overlay.
    }

    private fun triggerMemoryPop(memoryId: String) {
        if (memoryId.isBlank()) return
        _lastPoppedMemoryId.value = memoryId
        popResetJob?.cancel()
        popResetJob = viewModelScope.launch {
            delay(800L)
            if (_lastPoppedMemoryId.value == memoryId) {
                _lastPoppedMemoryId.value = null
            }
        }
    }

    fun startYouTubeTabTransition(messageBelow: String = "Loading YouTube studio") {
        _isYouTubeLoadPending.value = true
        triggerMajorHud(
            titleAbove = "Opening YouTube",
            messageBelow = messageBelow,
            tone = HudTone.YOUTUBE_RED,
            holdUntilReady = true
        )
    }

    fun markYouTubeLoadFinished() {
        _isYouTubeLoadPending.value = false
    }

    fun setHudDurationSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepository.setHudDurationSeconds(seconds) }
    }

    fun setMinorHudDurationSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepository.setMinorHudDurationSeconds(seconds) }
    }

    fun setMinorHudDismissable(dismissable: Boolean) {
        viewModelScope.launch { settingsRepository.setMinorHudDismissable(dismissable) }
    }

    fun clearActionPulse(id: Long) {
        if (_actionPulse.value?.id == id) {
            _actionPulse.value = null
        }
    }

    fun openYouTubeVideoInApp(url: String) {
        _activeYouTubeUrl.value = url
        startYouTubeTabTransition("Streaming memory in player")
    }

    fun clearActiveYouTubeUrl() {
        _activeYouTubeUrl.value = null
    }

    // --- Generated Music Studio & Boot Jingles ---
    fun selectAndPlayMusicTrack(track: MusicTrack) {
        viewModelScope.launch { settingsRepository.setSelectedMusicTrack(track) }
        if (track == MusicTrack.OFF) {
            MaginMusicEngine.stopTrack()
        } else {
            MaginMusicEngine.playTrack(track, viewModelScope, settings.value.musicVolume)
        }
    }

    fun toggleMusicPlayPause() {
        if (MaginMusicEngine.isPlayingFlow.value) {
            MaginMusicEngine.pauseOnBackground()
            _snackbarMessage.value = "Music paused"
        } else {
            val selected = settings.value.selectedMusicTrack
            val trackToPlay = if (selected == MusicTrack.OFF) MusicTrack.NEON_RAIN_LOFI else selected
            if (selected == MusicTrack.OFF) {
                viewModelScope.launch { settingsRepository.setSelectedMusicTrack(trackToPlay) }
            }
            MaginMusicEngine.playTrack(trackToPlay, viewModelScope, settings.value.musicVolume)
            _snackbarMessage.value = "Playing ${trackToPlay.displayName}"
        }
    }

    fun setAppStartJingle(jingle: AppStartJingle) {
        viewModelScope.launch { settingsRepository.setAppStartJingle(jingle) }
        MaginMusicEngine.playAppStartJingle(jingle, viewModelScope, settings.value.musicVolume)
    }

    fun previewAppStartJingle(jingle: AppStartJingle) {
        MaginMusicEngine.playAppStartJingle(jingle, viewModelScope, settings.value.musicVolume)
    }

    fun setAutoPlayMusicOnStart(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoPlayMusicOnStart(enabled) }
    }

    fun setMusicVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        MaginMusicEngine.setVolume(clamped)
        viewModelScope.launch { settingsRepository.setMusicVolume(clamped) }
    }

    // --- Transformative Settings Actions ---
    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setAccentPalette(palette: AccentPalette) {
        viewModelScope.launch { settingsRepository.setAccentPalette(palette) }
    }

    fun setBackdropMode(mode: BackdropMode) {
        viewModelScope.launch { settingsRepository.setBackdropMode(mode) }
    }

    fun setCustomBackdropUri(uri: String?) {
        viewModelScope.launch { settingsRepository.setCustomBackdropUri(uri) }
    }

    fun setBackdropBlurDp(blurDp: Float) {
        viewModelScope.launch { settingsRepository.setBackdropBlurDp(blurDp) }
    }

    fun setBackdropDimAlpha(dimAlpha: Float) {
        viewModelScope.launch { settingsRepository.setBackdropDimAlpha(dimAlpha) }
    }

    fun setCardOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepository.setCardOpacity(opacity) }
    }

    fun setWatermarkEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setWatermarkEnabled(enabled) }
    }

    fun setWatermarkText(text: String) {
        viewModelScope.launch { settingsRepository.setWatermarkText(text) }
    }

    fun setWatermarkOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepository.setWatermarkOpacity(opacity) }
    }

    fun setFontScalePreset(preset: FontScalePreset) {
        viewModelScope.launch { settingsRepository.setFontScalePreset(preset) }
    }

    fun setFontStylePreset(preset: FontStylePreset) {
        viewModelScope.launch { settingsRepository.setFontStylePreset(preset) }
    }

    fun cycleFontStylePreset() {
        val next = settings.value.fontStylePreset.next()
        setFontStylePreset(next)
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setReducedMotion(enabled) }
    }

    fun setShowWelcomeOnLaunch(show: Boolean) {
        viewModelScope.launch { settingsRepository.setShowWelcomeOnLaunch(show) }
    }

    fun setShowWelcomeBanner(show: Boolean) {
        viewModelScope.launch { settingsRepository.setShowWelcomeBanner(show) }
    }

    fun replayManifesto() {
        viewModelScope.launch { settingsRepository.resetManifestoFor(currentUserId) }
    }

    fun markWalkthroughCompleted() {
        viewModelScope.launch { settingsRepository.markWalkthroughSeenFor(currentUserId) }
    }

    fun replayWalkthrough() {
        viewModelScope.launch { settingsRepository.resetWalkthroughFor(currentUserId) }
    }

    fun setMemoriesLayout(layout: MemoriesLayoutMode) {
        viewModelScope.launch { settingsRepository.setMemoriesLayout(layout) }
    }

    fun setAiAutoOrganizeSetting(enabled: Boolean) {
        _aiAutoOrganizeEnabled.value = enabled
        viewModelScope.launch { settingsRepository.setAiAutoOrganize(enabled) }
    }

    fun setAiTrendingSuggestions(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAiTrendingSuggestions(enabled) }
    }

    fun setAiProactiveReminders(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAiProactiveReminders(enabled) }
    }

    fun setSearchEngine(engine: SearchEngineOption) {
        viewModelScope.launch { settingsRepository.setSearchEngine(engine) }
    }

    fun setYouTubePlaybackMode(mode: YouTubePlaybackMode) {
        viewModelScope.launch { settingsRepository.setYouTubePlaybackMode(mode) }
    }

    fun setYouTubeStarBehavior(behavior: YouTubeStarBehavior) {
        viewModelScope.launch { settingsRepository.setYouTubeStarBehavior(behavior) }
    }

    fun setAlarmSoundPreference(preference: AlarmSoundPreference) {
        _taskTimerState.value = _taskTimerState.value.copy(soundPreference = preference)
        viewModelScope.launch { settingsRepository.setAlarmSound(preference) }
    }

    fun setBackButtonOffset(x: Float, y: Float) {
        viewModelScope.launch { settingsRepository.setBackButtonOffset(x, y) }
    }

    fun updateDisplayName(newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            settingsRepository.updateGuestProfile(displayName = clean)
            if (isGuestMode || repository == null) {
                _snackbarMessage.value = "Display name updated"
            } else {
                repository.updateUserProfile(
                    userId = currentUserId,
                    displayName = clean
                ).onSuccess {
                    _snackbarMessage.value = "Display name updated"
                }.onFailure { err ->
                    _snackbarMessage.value = "Failed to update name: ${err.localizedMessage ?: "Error"}"
                }
            }
        }
    }

    fun updateProfileAvatar(uri: String) {
        viewModelScope.launch {
            val persistedUri = if (appContext != null && uri.startsWith("content://", ignoreCase = true)) {
                BitmapStudioUtils.compressImageToVaultWebP(
                    context = appContext,
                    sourceUri = uri,
                    maxDimension = 512,
                    quality = 85
                ) ?: uri
            } else {
                uri
            }
            settingsRepository.updateGuestProfile(avatarUri = persistedUri)
            if (isGuestMode || repository == null) {
                enqueueToast("Profile picture synced")
            } else {
                repository.updateUserProfile(
                    userId = currentUserId,
                    avatarUri = persistedUri
                ).onSuccess {
                    enqueueToast("Profile picture synced")
                }.onFailure { err ->
                    _snackbarMessage.value = "Failed to update photo: ${err.localizedMessage ?: "Error"}"
                }
            }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            if (isGuestMode || repository == null) {
                val count = localVault.clearAllMemories()
                _snackbarMessage.value = if (count > 0) "Cleared $count memories" else "Vault is already empty"
            } else {
                repository.clearAllUserMemories(currentUserId)
                    .onSuccess { count ->
                        _snackbarMessage.value = if (count > 0) "Cleared $count memories" else "Vault is already empty"
                    }
                    .onFailure { err ->
                        _snackbarMessage.value = "Could not clear vault: ${err.localizedMessage ?: "Error"}"
                    }
            }
        }
    }

    // --- Capture & Add Tab Actions ---
    fun onCaptureTextChange(text: String) {
        _captureText.value = text
    }

    fun applyTrendingSuggestion(suggestion: TrendingSuggestion) {
        _captureText.value = "${suggestion.title}\n${suggestion.body}"
        _snackbarMessage.value = "Loaded AI suggestion — customize or save"
    }

    fun toggleAiAutoOrganize() {
        setAiAutoOrganizeSetting(!_aiAutoOrganizeEnabled.value)
    }

    fun setPendingPhotoUri(uri: String?) {
        if (uri.isNullOrBlank()) {
            _pendingPhotoUri.value = null
            return
        }
        val ctx = appContext
        if (ctx != null && uri.startsWith("content://", ignoreCase = true)) {
            viewModelScope.launch {
                // If compression fails, still copy/persist the picker URI so the preview survives restarts.
                val compressed = BitmapStudioUtils.compressImageToVaultWebP(ctx, uri)
                    ?: MediaPersistence.persist(ctx, uri, isVideo = false)
                _pendingPhotoUri.value = compressed
                enqueueToast("Image compressed & attached to Plus Studio")
            }
        } else {
            _pendingPhotoUri.value = uri
            enqueueToast("Photo attached to Plus Studio")
        }
    }

    fun setPendingVideoUri(uri: String?) {
        _pendingVideoUri.value = uri
        if (!uri.isNullOrBlank()) {
            enqueueToast("Video attached to Plus Studio")
            val ctx = appContext
            if (ctx != null && uri.startsWith("content://", ignoreCase = true)) {
                // Picker URIs expire when the app restarts; copy the clip into the private vault so the
                // video preview keeps working after edits, moves and restarts.
                viewModelScope.launch {
                    val persisted = MediaPersistence.persist(ctx, uri, isVideo = true)
                    if (_pendingVideoUri.value == uri) {
                        _pendingVideoUri.value = persisted
                    }
                }
            }
        }
    }

    fun setPendingYouTubeUrl(url: String?) {
        val normalized = YouTubeUtils.normalizeStarTarget(url) ?: url?.trim()?.takeIf { it.isNotBlank() }
        _pendingYouTubeUrl.value = normalized
        _duplicateYouTubePin.value = findDuplicateYouTubeMemory(normalized)
    }

    fun setPendingElementMood(mood: ElementMood?) {
        _pendingElementMood.value = mood
    }

    fun setPendingShadowVault(enabled: Boolean) {
        _pendingShadowVault.value = enabled
    }

    fun setPendingReminderPreset(preset: ReminderPreset?) {
        _pendingReminderMillis.value = preset?.let { TimeUtils.computePresetMillis(it) }
    }

    fun setPendingReminderMillis(millis: Long?) {
        _pendingReminderMillis.value = millis
    }

    fun setPendingSpace(space: SharedList?) {
        _pendingSpace.value = space
    }

    fun updateSearchQuery(query: String) {
        _filters.value = _filters.value.copy(searchQuery = query)
    }

    fun selectCategoryFilter(category: MemoryCategory?) {
        _filters.value = _filters.value.copy(
            includeShadowVault = false,
            selectedCategory = if (_filters.value.selectedCategory == category) null else category
        )
    }

    fun selectStatusFilter(status: MemoryStatus?) {
        _filters.value = _filters.value.copy(
            selectedStatus = if (_filters.value.selectedStatus == status) null else status
        )
    }

    fun selectReminderFilter(filter: ReminderFilter) {
        _filters.value = _filters.value.copy(
            selectedReminderFilter = if (_filters.value.selectedReminderFilter == filter && filter != ReminderFilter.ALL) {
                ReminderFilter.ALL
            } else {
                filter
            }
        )
    }

    fun selectSpaceFilter(spaceName: String?) {
        _filters.value = _filters.value.copy(selectedSpaceName = spaceName)
    }

    fun selectElementFilter(mood: ElementMood?) {
        _filters.value = _filters.value.copy(
            selectedElementMood = if (_filters.value.selectedElementMood == mood) null else mood
        )
    }

    fun setShadowVaultViewActive(active: Boolean) {
        if (active && !_shadowVaultUnlocked.value) return
        _filters.value = _filters.value.copy(
            includeShadowVault = active,
            selectedCategory = null,
            selectedSpaceName = null
        )
    }

    fun unlockShadowVault() {
        _shadowVaultUnlocked.value = true
        _filters.value = _filters.value.copy(includeShadowVault = true, selectedCategory = null)
        enqueueToast("Shadow Vault unlocked")
    }

    fun lockShadowVault() {
        _shadowVaultUnlocked.value = false
        _filters.value = _filters.value.copy(includeShadowVault = false)
        enqueueToast("Shadow Vault locked")
    }

    fun updateShadowVaultPin(pin: String) {
        viewModelScope.launch {
            settingsRepository.setShadowVaultPin(pin)
            enqueueToast("Shadow Vault PIN updated")
        }
    }

    fun clearAllFilters() {
        _filters.value = WorkspaceFilters()
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        enqueueToast(message)
    }

    private fun enqueueToast(message: String) {
        if (message.isBlank()) return
        toastChannel.trySend(message)
    }

    fun findDuplicateYouTubeMemory(url: String?): MemoryItem? {
        val vid = YouTubeUtils.extractVideoId(url) ?: return null
        val all = (memoriesState.value as? UiState.Success)?.data ?: return null
        return all.firstOrNull { YouTubeUtils.extractVideoId(it.youtubeUrl) == vid }
    }

    fun dismissDuplicateYouTubeGuard() {
        _duplicateYouTubePin.value = null
    }

    fun handleIncomingShare(
        sharedTitle: String?,
        sharedText: String?,
        sharedImageUri: String?,
        context: Context
    ) {
        val combinedText = listOfNotNull(sharedTitle?.trim(), sharedText?.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n")
        val extractedYt = YouTubeUtils.findFirstYouTubeUrl(combinedText)
        if (!extractedYt.isNullOrBlank()) {
            _pendingYouTubeUrl.value = extractedYt
            _duplicateYouTubePin.value = findDuplicateYouTubeMemory(extractedYt)
        }
        if (combinedText.isNotBlank()) {
            _captureText.value = combinedText
        }
        if (!sharedImageUri.isNullOrBlank()) {
            viewModelScope.launch {
                val compressed = BitmapStudioUtils.compressImageToVaultWebP(context, sharedImageUri) ?: sharedImageUri
                _pendingPhotoUri.value = compressed
            }
        }
        triggerHapticPulse(context, 15L)
        enqueueToast("Shared into Plus Studio — tap Shuriken to save!")
    }

    fun checkClipboardForYouTube(context: Context) {
        runCatching {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            val clipText = cb.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            val ytUrl = YouTubeUtils.findFirstYouTubeUrl(clipText) ?: return
            if (ytUrl == lastInspectedClipboardUrl) return
            lastInspectedClipboardUrl = ytUrl
            _clipboardDetectedUrl.value = ytUrl
            val dup = findDuplicateYouTubeMemory(ytUrl)
            if (dup != null) {
                enqueueToast("Clipboard link already saved: ${dup.title.take(28)}")
            }
        }
    }

    fun applyClipboardYouTubeUrl() {
        val url = _clipboardDetectedUrl.value ?: return
        setPendingYouTubeUrl(url)
        _clipboardDetectedUrl.value = null
        enqueueToast("Loaded YouTube link from clipboard")
    }

    fun dismissClipboardDetectedUrl() {
        _clipboardDetectedUrl.value = null
    }

    fun previewLocalAiOrganization(rawText: String, hasPhoto: Boolean, youtubeUrl: String?) =
        RecallAiService.inferLocally(
            rawText = rawText,
            hasPhoto = hasPhoto,
            youtubeUrl = youtubeUrl
        )

    fun captureMemory(onSaved: (() -> Unit)? = null) {
        val raw = _captureText.value.trim()
        val attachedPhoto = _pendingPhotoUri.value
        val attachedVideo = _pendingVideoUri.value
        val attachedYoutube = _pendingYouTubeUrl.value ?: YouTubeUtils.findFirstYouTubeUrl(raw)
        if (raw.isBlank() && attachedPhoto == null && attachedVideo == null && attachedYoutube == null) return
        if (_isCapturing.value) return

        val manualReminder = _pendingReminderMillis.value
        val targetSpace = _pendingSpace.value
        val useAi = _aiAutoOrganizeEnabled.value

        viewModelScope.launch {
            _isCapturing.value = true
            try {
                var title = raw.lineSequence().firstOrNull()?.take(72)
                    ?: when {
                        attachedVideo != null -> "Saved Video Clip"
                        attachedPhoto != null -> "Saved Photo"
                        attachedYoutube != null -> "Saved YouTube Highlight"
                        else -> raw.take(72)
                    }
                var category = when {
                    attachedYoutube != null -> MemoryCategory.YOUTUBE
                    attachedPhoto != null || attachedVideo != null -> MemoryCategory.PHOTOS
                    manualReminder != null -> MemoryCategory.REMINDERS
                    else -> MemoryCategory.PERSONAL
                }
                var actionable = manualReminder != null
                var tags = if (attachedVideo != null) listOf("video") else emptyList()
                val chosenMood = _pendingElementMood.value
                val shadowLocked = _pendingShadowVault.value
                var reminderMillis = manualReminder
                var aiOrganized = false
                var aiNote: String? = null

                if (useAi) {
                    val aiResult = aiService.organizeMemory(
                        rawText = raw,
                        hasPhoto = attachedPhoto != null || attachedVideo != null,
                        youtubeUrl = attachedYoutube
                    )
                    aiResult.onSuccess { organized ->
                        title = if (raw.isBlank() && attachedVideo != null) "Saved Video Clip" else organized.title
                        category = when {
                            (attachedPhoto != null || attachedVideo != null) && organized.category == MemoryCategory.PERSONAL -> MemoryCategory.PHOTOS
                            attachedYoutube != null -> MemoryCategory.YOUTUBE
                            else -> organized.category
                        }
                        actionable = organized.actionableTask || manualReminder != null
                        tags = if (attachedVideo != null) (listOf("video") + organized.tags).distinct().take(4) else organized.tags
                        if (reminderMillis == null && organized.suggestedReminderMillis != null) {
                            reminderMillis = organized.suggestedReminderMillis
                        }
                        aiOrganized = true
                        aiNote = if (attachedVideo != null && raw.isBlank()) {
                            "Saved video clip to your Pinterest Memories vault."
                        } else {
                            organized.aiNote
                        }
                    }
                }
                tags = tags.withElementMood(chosenMood).withShadowVault(shadowLocked)

                val finalContent = raw.ifBlank {
                    when {
                        attachedVideo != null -> "Saved video memory"
                        attachedPhoto != null -> "Saved picture memory"
                        attachedYoutube != null -> "Saved YouTube memory: $attachedYoutube"
                        else -> title
                    }
                }

                val result = if (isGuestMode || repository == null) {
                    val localId = localVault.createMemory(
                        ownerId = currentUserId,
                        title = title,
                        content = finalContent,
                        category = category,
                        status = MemoryStatus.ACTIVE,
                        actionableTask = actionable,
                        tags = tags,
                        subtasks = emptyList(),
                        sharedListId = targetSpace?.id,
                        sharedListName = targetSpace?.name ?: "Personal",
                        reminderAtMillis = reminderMillis,
                        photoUri = attachedPhoto,
                        videoUri = attachedVideo,
                        youtubeUrl = attachedYoutube,
                        aiOrganized = aiOrganized,
                        aiNote = aiNote
                    )
                    Result.success(localId)
                } else {
                    repository.createMemory(
                        title = title,
                        content = finalContent,
                        category = category,
                        status = MemoryStatus.ACTIVE,
                        actionableTask = actionable,
                        tags = tags,
                        subtasks = emptyList(),
                        sharedListId = targetSpace?.id,
                        sharedListName = targetSpace?.name ?: "Personal",
                        memberUids = targetSpace?.memberUids,
                        reminderAtMillis = reminderMillis,
                        photoUri = attachedPhoto,
                        videoUri = attachedVideo,
                        youtubeUrl = attachedYoutube,
                        aiOrganized = aiOrganized,
                        aiNote = aiNote
                    )
                }

                result.onSuccess { createdId ->
                    _captureText.value = ""
                    _pendingPhotoUri.value = null
                    _pendingVideoUri.value = null
                    _pendingYouTubeUrl.value = null
                    _pendingReminderMillis.value = null
                    _pendingElementMood.value = null
                    _pendingShadowVault.value = false
                    _duplicateYouTubePin.value = null
                    triggerHapticPulse(appContext, 15L)
                    triggerMemoryPop(createdId)
                    enqueueToast(
                        when {
                            shadowLocked -> "Saved privately to Shadow Vault"
                            aiOrganized -> "Saved under ${category.displayName}"
                            else -> "Saved to Memories"
                        }
                    )
                    onSaved?.invoke()
                }.onFailure { err ->
                    enqueueToast("Failed to save: ${err.localizedMessage ?: "Error"}")
                }
            } finally {
                _isCapturing.value = false
            }
        }
    }

    /**
     * Stars the currently viewed YouTube video OR channel URL, saving to Memories and/or Favorites
     * based on settings.youtubeStarBehavior (all 3 options supported & switchable).
     */
    fun starYouTubeItem(
        url: String,
        pageTitle: String? = null,
        note: String = "",
        saveToMemories: Boolean = true,
        saveToFavorites: Boolean = settings.value.youtubeStarBehavior == YouTubeStarBehavior.SAVE_MEMORY_AND_FAVORITES
    ) {
        val normalized = YouTubeUtils.normalizeStarTarget(url) ?: return
        val isChannel = YouTubeUtils.isYouTubeChannelUrl(normalized)
        val cleanPageTitle = pageTitle
            ?.replace(" - YouTube", "", ignoreCase = true)
            ?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("YouTube", ignoreCase = true) }
        val fallbackTitle = when {
            cleanPageTitle != null -> cleanPageTitle
            isChannel -> "YouTube Channel · ${YouTubeUtils.extractChannelDisplayLabel(normalized) ?: "Creator"}"
            else -> YouTubeUtils.extractVideoId(normalized)?.let { "YouTube Video · $it" } ?: "YouTube Memory"
        }

        viewModelScope.launch {
            if (saveToMemories) {
                val contentText = note.trim().ifBlank {
                    if (isChannel) {
                        "Starred YouTube channel ($normalized) from YouTube tab"
                    } else {
                        "Starred YouTube video ($normalized) from YouTube tab"
                    }
                }
                val tags = buildList {
                    add("youtube")
                    if (isChannel) add("channel") else add("video")
                }
                val memResult = if (isGuestMode || repository == null) {
                    val localId = localVault.createMemory(
                        ownerId = currentUserId,
                        title = fallbackTitle.take(140),
                        content = contentText,
                        category = MemoryCategory.YOUTUBE,
                        status = MemoryStatus.ACTIVE,
                        actionableTask = false,
                        tags = tags,
                        subtasks = emptyList(),
                        sharedListId = null,
                        sharedListName = "Personal",
                        reminderAtMillis = null,
                        photoUri = null,
                        youtubeUrl = normalized,
                        aiOrganized = true,
                        aiNote = if (isChannel) {
                            "Channel starred in YouTube browser — tap to revisit creator anytime."
                        } else {
                            "Video starred in YouTube browser — add a recall reminder anytime."
                        }
                    )
                    Result.success(localId)
                } else {
                    repository.createMemory(
                        title = fallbackTitle.take(140),
                        content = contentText,
                        category = MemoryCategory.YOUTUBE,
                        status = MemoryStatus.ACTIVE,
                        actionableTask = false,
                        tags = tags,
                        youtubeUrl = normalized,
                        aiOrganized = true,
                        aiNote = if (isChannel) {
                            "Channel starred in YouTube browser — tap to revisit creator anytime."
                        } else {
                            "Video starred in YouTube browser — add a recall reminder anytime."
                        }
                    )
                }
                memResult.onSuccess { createdId ->
                    triggerMemoryPop(createdId)
                }.onFailure { err ->
                    _snackbarMessage.value = "Could not star to Memories: ${err.localizedMessage ?: "Error"}"
                }
            }

            if (saveToFavorites) {
                val current = userProfile.value?.savedVideos ?: emptyList()
                val videoId = YouTubeUtils.extractVideoId(normalized)
                val alreadySaved = current.any { existing ->
                    existing.equals(normalized, ignoreCase = true) ||
                        (videoId != null && YouTubeUtils.extractVideoId(existing) == videoId)
                }
                if (!alreadySaved) {
                    val updated = (listOf(normalized) + current).distinct().take(60)
                    if (isGuestMode || repository == null) {
                        localVault.setSavedVideos(updated)
                    } else {
                        repository.updateUserProfile(
                            userId = currentUserId,
                            savedVideos = updated
                        )
                    }
                }
            }

            _snackbarMessage.value = when {
                isChannel && saveToFavorites -> "Channel starred & archived"
                isChannel -> "Channel starred to Memories"
                saveToFavorites -> "Video & Favorites saved"
                else -> "Saved to Memories"
            }
        }
    }

    fun removeSavedVideo(url: String) {
        val current = userProfile.value?.savedVideos ?: emptyList()
        viewModelScope.launch {
            val updated = current - url
            if (isGuestMode || repository == null) {
                localVault.setSavedVideos(updated)
                _snackbarMessage.value = "Removed from Starred YouTube"
            } else {
                repository.updateUserProfile(
                    userId = currentUserId,
                    savedVideos = updated
                ).onSuccess {
                    _snackbarMessage.value = "Removed from Starred YouTube"
                }.onFailure { err ->
                    _snackbarMessage.value = "Failed to remove item: ${err.localizedMessage ?: "Error"}"
                }
            }
        }
    }

    fun reorganizeWithAi(memory: MemoryItem) {
        if (_reorganizingMemoryId.value != null) return
        viewModelScope.launch {
            _reorganizingMemoryId.value = memory.id
            try {
                val aiResult = aiService.organizeMemory(
                    rawText = memory.content,
                    hasPhoto = !memory.photoUri.isNullOrBlank(),
                    youtubeUrl = memory.youtubeUrl
                )
                aiResult.onSuccess { organized ->
                    val nextReminder = memory.reminderAtMillis ?: organized.suggestedReminderMillis
                    val updated = memory.copy(
                        title = organized.title,
                        category = organized.category.name,
                        actionableTask = organized.actionableTask,
                        tags = if (organized.tags.isNotEmpty()) organized.tags else memory.tags,
                        reminderAtMillis = nextReminder,
                        aiOrganized = true,
                        aiNote = organized.aiNote
                    )
                    if (isGuestMode || repository == null) {
                        localVault.updateMemory(updated)
                        _snackbarMessage.value = "Local AI updated under ${organized.category.displayName}"
                    } else {
                        repository.updateMemory(
                            memory = memory,
                            title = organized.title,
                            category = organized.category,
                            actionableTask = organized.actionableTask,
                            tags = if (organized.tags.isNotEmpty()) organized.tags else memory.tags,
                            reminderAtMillis = nextReminder,
                            aiOrganized = true,
                            aiNote = organized.aiNote
                        ).onSuccess {
                            _snackbarMessage.value = "Gemini AI updated under ${organized.category.displayName}"
                        }.onFailure { err ->
                            _snackbarMessage.value = "Update failed: ${err.localizedMessage ?: "Error"}"
                        }
                    }
                }.onFailure { err ->
                    _snackbarMessage.value = "Gemini AI failed: ${err.localizedMessage ?: "Check connection"}"
                }
            } finally {
                _reorganizingMemoryId.value = null
            }
        }
    }

    fun setStatus(memory: MemoryItem, status: MemoryStatus, snoozeUntilMillis: Long? = null) {
        viewModelScope.launch {
            val resolvedSnooze = when (status) {
                MemoryStatus.SNOOZED -> snoozeUntilMillis ?: TimeUtils.computePresetMillis(ReminderPreset.TOMORROW_MORNING)
                else -> null
            }
            val resolvedReminder = if (status == MemoryStatus.SNOOZED && resolvedSnooze != null) {
                resolvedSnooze
            } else {
                memory.reminderAtMillis
            }
            if (isGuestMode || repository == null) {
                localVault.updateMemory(
                    memory.copy(
                        status = status.name,
                        reminderAtMillis = resolvedReminder,
                        snoozedUntilMillis = resolvedSnooze
                    )
                )
            } else {
                repository.updateMemory(
                    memory = memory,
                    status = status,
                    reminderAtMillis = resolvedReminder,
                    snoozedUntilMillis = resolvedSnooze
                ).onFailure { err ->
                    _snackbarMessage.value = "Failed to update status: ${err.localizedMessage ?: "Error"}"
                }
            }
        }
    }

    fun toggleCompleted(memory: MemoryItem) {
        val next = if (memory.statusEnum == MemoryStatus.COMPLETED) {
            MemoryStatus.ACTIVE
        } else {
            MemoryStatus.COMPLETED
        }
        triggerMemoryPop(memory.id)
        setStatus(memory, next)
    }

    fun updateReminder(memory: MemoryItem, reminderMillis: Long?) {
        notifiedReminderIds.remove(memory.id)
        viewModelScope.launch {
            val nextStatus = if (reminderMillis != null && memory.statusEnum == MemoryStatus.SNOOZED) {
                MemoryStatus.ACTIVE
            } else {
                memory.statusEnum
            }
            val nextSnooze = if (nextStatus == MemoryStatus.ACTIVE) null else memory.snoozedUntilMillis
            if (isGuestMode || repository == null) {
                localVault.updateMemory(
                    memory.copy(
                        status = nextStatus.name,
                        reminderAtMillis = reminderMillis,
                        snoozedUntilMillis = nextSnooze
                    )
                )
                _snackbarMessage.value = if (reminderMillis != null) {
                    "Self-reminder set for ${TimeUtils.formatReminderRelative(reminderMillis)}"
                } else {
                    "Reminder cleared"
                }
            } else {
                repository.updateMemory(
                    memory = memory,
                    status = nextStatus,
                    reminderAtMillis = reminderMillis,
                    snoozedUntilMillis = nextSnooze
                ).onSuccess {
                    _snackbarMessage.value = if (reminderMillis != null) {
                        "Self-reminder set for ${TimeUtils.formatReminderRelative(reminderMillis)}"
                    } else {
                        "Reminder cleared"
                    }
                }.onFailure { err ->
                    _snackbarMessage.value = "Failed to update reminder: ${err.localizedMessage ?: "Error"}"
                }
            }
        }
    }

    fun addTimestampPin(memory: MemoryItem, pinEntry: String) {
        val clean = pinEntry.trim().take(120)
        if (clean.isBlank()) return
        val updatedSubtasks = (memory.subtasks + clean).distinct().take(10)
        viewModelScope.launch {
            if (isGuestMode || repository == null) {
                localVault.updateMemory(memory.copy(subtasks = updatedSubtasks))
                _snackbarMessage.value = "Kunai pinned at $clean"
            } else {
                repository.updateMemory(
                    memory = memory,
                    subtasks = updatedSubtasks
                ).onSuccess {
                    _snackbarMessage.value = "Kunai pinned at $clean"
                }.onFailure { err ->
                    _snackbarMessage.value = "Could not pin timestamp: ${err.localizedMessage ?: "Error"}"
                }
            }
        }
    }

    fun updateMemoryFull(
        memory: MemoryItem,
        title: String,
        content: String,
        category: MemoryCategory,
        status: MemoryStatus,
        actionableTask: Boolean,
        tags: List<String>,
        subtasks: List<String>,
        space: SharedList?,
        reminderMillis: Long?
    ) {
        viewModelScope.launch {
            val resolvedSnooze = if (status == MemoryStatus.SNOOZED) {
                memory.snoozedUntilMillis ?: TimeUtils.computePresetMillis(ReminderPreset.TOMORROW_MORNING)
            } else null

            if (isGuestMode || repository == null) {
                localVault.updateMemory(
                    memory.copy(
                        title = title,
                        content = content,
                        category = category.name,
                        status = status.name,
                        actionableTask = actionableTask,
                        tags = tags,
                        subtasks = subtasks,
                        sharedListId = space?.id ?: memory.sharedListId,
                        sharedListName = space?.name ?: memory.sharedListName,
                        reminderAtMillis = reminderMillis,
                        snoozedUntilMillis = resolvedSnooze
                    )
                )
                _snackbarMessage.value = "Memory updated"
            } else {
                repository.updateMemory(
                    memory = memory,
                    title = title,
                    content = content,
                    category = category,
                    status = status,
                    actionableTask = actionableTask,
                    tags = tags,
                    subtasks = subtasks,
                    sharedListId = space?.id ?: memory.sharedListId,
                    sharedListName = space?.name ?: memory.sharedListName,
                    reminderAtMillis = reminderMillis,
                    snoozedUntilMillis = resolvedSnooze
                ).onSuccess {
                    _snackbarMessage.value = "Memory updated"
                }.onFailure { err ->
                    _snackbarMessage.value = "Could not save changes: ${err.localizedMessage ?: "Error"}"
                }
            }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            if (isGuestMode || repository == null) {
                localVault.deleteMemory(memoryId)
                enqueueToast("Memory slashed")
            } else {
                repository.deleteMemory(memoryId).onSuccess {
                    enqueueToast("Memory slashed")
                }.onFailure { err ->
                    enqueueToast("Delete failed: ${err.localizedMessage ?: "Error"}")
                }
            }
        }
    }

    // --- GODMODE Batch Multi-Select, Element Moods, Gacha, Board Queue, Mini-Player, Ambient & Backup ---

    fun updateMemoryElementAndShadow(memory: MemoryItem, mood: ElementMood?, shadowVault: Boolean) {
        val nextTags = memory.tags.withElementMood(mood).withShadowVault(shadowVault)
        updateMemoryFull(
            memory = memory,
            title = memory.title,
            content = memory.content,
            category = memory.categoryEnum,
            status = memory.statusEnum,
            actionableTask = memory.actionableTask,
            tags = nextTags,
            subtasks = memory.subtasks,
            space = null,
            reminderMillis = memory.reminderAtMillis
        )
    }

    fun assignMemoryToBoard(memory: MemoryItem, board: SharedList) {
        updateMemoryFull(
            memory = memory,
            title = memory.title,
            content = memory.content,
            category = memory.categoryEnum,
            status = memory.statusEnum,
            actionableTask = memory.actionableTask,
            tags = memory.tags,
            subtasks = memory.subtasks,
            space = board,
            reminderMillis = memory.reminderAtMillis
        )
        enqueueToast("Pinned to ${board.name}")
    }

    fun batchMoveToBoard(ids: Set<String>, board: SharedList) {
        val all = (memoriesState.value as? UiState.Success)?.data ?: return
        val targets = all.filter { ids.contains(it.id) }
        targets.forEach { m -> assignMemoryToBoard(m, board) }
        enqueueToast("Moved ${targets.size} pins to ${board.name}")
    }

    fun batchSetElementMood(ids: Set<String>, mood: ElementMood?) {
        val all = (memoriesState.value as? UiState.Success)?.data ?: return
        val targets = all.filter { ids.contains(it.id) }
        targets.forEach { m -> updateMemoryElementAndShadow(m, mood, m.isShadowVault) }
        enqueueToast("Tagged ${targets.size} pins as ${mood?.displayName ?: "Neutral"}")
    }

    fun batchDeleteMemories(ids: Set<String>) {
        viewModelScope.launch {
            ids.forEach { id ->
                if (isGuestMode || repository == null) {
                    localVault.deleteMemory(id)
                } else {
                    repository.deleteMemory(id)
                }
            }
            enqueueToast("Slashed ${ids.size} pins")
        }
    }

    fun pullRandomGachaMemory() {
        val all = (memoriesState.value as? UiState.Success)?.data.orEmpty()
        val pool = all.filter { !it.isShadowVault || _shadowVaultUnlocked.value }
        if (pool.isEmpty()) {
            enqueueToast("Save a pin first to pull a Gacha recall")
            return
        }
        val currentId = _gachaMemory.value?.id
        val next = pool.filter { it.id != currentId }.randomOrNull() ?: pool.random()
        _gachaMemory.value = next
    }

    fun dismissGachaMemory() {
        _gachaMemory.value = null
    }

    fun startBoardPlayAll(boardName: String): MemoryItem? {
        val all = (memoriesState.value as? UiState.Success)?.data.orEmpty()
        val queue = all.filter {
            it.sharedListName == boardName &&
                !it.youtubeUrl.isNullOrBlank() &&
                (!it.isShadowVault || _shadowVaultUnlocked.value)
        }
        if (queue.isEmpty()) {
            enqueueToast("No YouTube clips inside \"$boardName\" yet")
            return null
        }
        _boardPlayQueue.value = queue
        _boardQueueIndex.value = 0
        enqueueToast("Playing ${queue.size} clips from $boardName")
        return queue.first()
    }

    fun advanceBoardPlayQueue(delta: Int): MemoryItem? {
        val queue = _boardPlayQueue.value
        if (queue.isEmpty()) return null
        val nextIdx = (_boardQueueIndex.value + delta).mod(queue.size)
        _boardQueueIndex.value = nextIdx
        return queue[nextIdx]
    }

    fun stopBoardPlayQueue() {
        _boardPlayQueue.value = emptyList()
        _boardQueueIndex.value = 0
    }

    fun minimizeToMiniPlayer(memory: MemoryItem) {
        if (YouTubeUtils.extractVideoId(memory.youtubeUrl) == null) return
        _miniPlayerMemory.value = memory
    }

    fun closeMiniPlayer() {
        _miniPlayerMemory.value = null
    }

    fun setMiniPlayerOffset(x: Float, y: Float) {
        viewModelScope.launch { settingsRepository.setMiniPlayerOffset(x, y) }
    }

    fun stepMusicTrack(delta: Int) {
        val tracks = MusicTrack.entries.filter { it != MusicTrack.OFF }
        val current = settings.value.selectedMusicTrack
        val curIdx = tracks.indexOf(current).let { if (it < 0) 0 else it }
        val next = tracks[(curIdx + delta).mod(tracks.size)]
        selectAndPlayMusicTrack(next)
        enqueueToast("Playing ${next.displayName}")
    }

    fun setAmbientVolumes(rain: Float, vinyl: Float, cyber: Float) {
        ProceduralAmbientMixer.updateLevels(rain, vinyl, cyber, muted = false)
        viewModelScope.launch { settingsRepository.setAmbientVolumes(rain, vinyl, cyber) }
    }

    fun notifyOfflineMode() {
        enqueueToast("Offline Mode Active — Local Vault Ready")
    }

    fun buildVaultJsonString(): String {
        val mems = (memoriesState.value as? UiState.Success)?.data.orEmpty()
        val boards = (sharedListsState.value as? UiState.Success)?.data.orEmpty()
        val savedVids = userProfile.value?.savedVideos.orEmpty()
        val s = settings.value
        val identity = VaultIdentityBackup(
            absUid = _absUid.value.ifBlank { null },
            shinobiHandle = s.shinobiHandle,
            displayName = userProfile.value?.displayName ?: s.guestDisplayName,
            avatarUri = userProfile.value?.avatarUri ?: s.guestAvatarUri,
            handleKey = appContext?.let { runCatching { com.example.engine.identity.Handles.key(it) }.getOrNull() }
        )
        return VaultBackupCodec.exportVaultJson(
            memories = mems,
            spaces = boards,
            savedVideos = savedVids,
            identity = identity
        )
    }

    fun exportVaultJsonAndShare(context: Context) {
        viewModelScope.launch {
            val json = buildVaultJsonString()
            val file = VaultBackupCodec.writeJsonBackupFile(context, json)
            val ok = VaultBackupCodec.shareFileViaIntent(
                context = context,
                file = file,
                mimeType = "application/json",
                chooserTitle = "Export Absolution All-in-One Vault Capsule"
            )
            enqueueToast(if (ok) "Exported All-in-One Vault Backup" else "Could not open Android share sheet")
        }
    }

    fun exportVaultBackupToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val json = buildVaultJsonString()
            val ok = VaultBackupCodec.writeJsonToUri(context, uri, json)
            enqueueToast(if (ok) "Saved Absolution-Vault-Backup.json" else "Could not save backup file")
        }
    }

    fun importVaultBackupFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            VaultBackupCodec.readTextFromUri(context, uri)
                .onSuccess { raw -> importVaultJson(raw) }
                .onFailure { err ->
                    enqueueToast("Could not read backup file: ${err.localizedMessage ?: "Error"}")
                }
        }
    }

    fun importVaultJson(rawJson: String) {
        val parsed = VaultBackupCodec.importVaultJson(rawJson, currentUserId)
        parsed.onFailure { err ->
            enqueueToast("Invalid JSON backup: ${err.localizedMessage ?: "Parse error"}")
        }.onSuccess { bundle ->
            viewModelScope.launch {
                bundle.identity?.let { idBackup ->
                    idBackup.absUid?.let {
                        settingsRepository.setAbsUid(it)
                        _absUid.value = it
                    }
                    appContext?.let { com.example.engine.identity.Handles.restoreKey(it, idBackup.handleKey) }
                    idBackup.shinobiHandle?.let { settingsRepository.setShinobiHandle(it) }
                    if (!idBackup.displayName.isNullOrBlank() || !idBackup.avatarUri.isNullOrBlank()) {
                        settingsRepository.updateGuestProfile(
                            displayName = idBackup.displayName,
                            avatarUri = idBackup.avatarUri
                        )
                        if (!isGuestMode && repository != null) {
                            repository.updateUserProfile(
                                userId = currentUserId,
                                displayName = idBackup.displayName,
                                avatarUri = idBackup.avatarUri
                            )
                        }
                    }
                }

                val existingBoards = (sharedListsState.value as? UiState.Success)?.data.orEmpty()
                bundle.spaces.forEach { b ->
                    if (existingBoards.none { it.name.equals(b.name, ignoreCase = true) }) {
                        if (isGuestMode || repository == null) {
                            localVault.createSpace(currentUserId, b.name, b.description, b.accentEnum, b.categoryEnum)
                        } else {
                            repository.createSharedList(b.name, b.description, b.accentEnum, b.categoryEnum, null)
                        }
                    }
                }
                var imported = 0
                bundle.memories.forEach { m ->
                    val res = if (isGuestMode || repository == null) {
                        localVault.createMemory(
                            ownerId = currentUserId,
                            title = m.title,
                            content = m.content,
                            category = m.categoryEnum,
                            status = m.statusEnum,
                            actionableTask = m.actionableTask,
                            tags = m.tags,
                            subtasks = m.subtasks,
                            sharedListId = m.sharedListId,
                            sharedListName = m.sharedListName,
                            reminderAtMillis = m.reminderAtMillis,
                            photoUri = m.photoUri,
                            videoUri = m.videoUri,
                            youtubeUrl = m.youtubeUrl,
                            aiOrganized = m.aiOrganized,
                            aiNote = m.aiNote
                        )
                        Result.success(m.id)
                    } else {
                        repository.createMemory(
                            title = m.title,
                            content = m.content,
                            category = m.categoryEnum,
                            status = m.statusEnum,
                            actionableTask = m.actionableTask,
                            tags = m.tags,
                            subtasks = m.subtasks,
                            sharedListId = m.sharedListId,
                            sharedListName = m.sharedListName,
                            reminderAtMillis = m.reminderAtMillis,
                            photoUri = m.photoUri,
                            videoUri = m.videoUri,
                            youtubeUrl = m.youtubeUrl,
                            aiOrganized = m.aiOrganized,
                            aiNote = m.aiNote
                        )
                    }
                    if (res.isSuccess) imported++
                }

                if (bundle.savedVideos.isNotEmpty()) {
                    val existingVideos = userProfile.value?.savedVideos.orEmpty()
                    val mergedVideos = (bundle.savedVideos + existingVideos).distinct().take(60)
                    if (isGuestMode || repository == null) {
                        localVault.setSavedVideos(mergedVideos)
                    } else {
                        repository.updateUserProfile(userId = currentUserId, savedVideos = mergedVideos)
                    }
                }

                enqueueToast("Restored Vault Capsule ($imported pins)")
            }
        }
    }

    fun exportHtmlCapsuleAndShare(context: Context) {
        viewModelScope.launch {
            val mems = (memoriesState.value as? UiState.Success)?.data.orEmpty()
            val file = VaultBackupCodec.generateHtmlCapsule(context, mems, currentDisplayName)
            val ok = VaultBackupCodec.shareFileViaIntent(
                context = context,
                file = file,
                mimeType = "text/html",
                chooserTitle = "Export Single-File .html Vault Capsule"
            )
            enqueueToast(if (ok) "Exported portable .html Vault Capsule" else "Could not open Android share sheet")
        }
    }

    fun addCollaboratorToMemory(memory: MemoryItem, collaboratorUid: String) {
        if (isGuestMode || repository == null) {
            _snackbarMessage.value = "Sign in with Google in Account to share memories"
            return
        }
        val clean = collaboratorUid.trim()
        if (clean.isBlank()) {
            _snackbarMessage.value = "Enter a valid User ID"
            return
        }
        viewModelScope.launch {
            val updatedMembers = (memory.memberUids + clean).distinct().take(10)
            repository.updateMemory(memory = memory, memberUids = updatedMembers)
                .onSuccess {
                    _snackbarMessage.value = "Collaborator added"
                }.onFailure { err ->
                    _snackbarMessage.value = "Could not add collaborator: ${err.localizedMessage ?: "Error"}"
                }
        }
    }

    fun removeCollaboratorFromMemory(memory: MemoryItem, collaboratorUid: String) {
        if (isGuestMode || repository == null) return
        if (collaboratorUid == memory.ownerId) return
        viewModelScope.launch {
            val updatedMembers = memory.memberUids.filterNot { it == collaboratorUid }
            repository.updateMemory(memory = memory, memberUids = updatedMembers)
                .onSuccess {
                    _snackbarMessage.value = "Collaborator removed"
                }.onFailure { err ->
                    _snackbarMessage.value = "Could not remove collaborator: ${err.localizedMessage ?: "Error"}"
                }
        }
    }

    fun createSharedList(
        name: String,
        description: String,
        accent: SpaceAccent,
        category: SpaceCategory = SpaceCategory.PERSONAL,
        collaboratorUid: String?
    ) {
        viewModelScope.launch {
            if (isGuestMode || repository == null) {
                localVault.createSpace(currentUserId, name, description, accent, category)
                _snackbarMessage.value = "Created album \"$name\""
            } else {
                repository.createSharedList(name, description, accent, category, collaboratorUid)
                    .onSuccess {
                        _snackbarMessage.value = "Created album \"$name\""
                    }.onFailure { err ->
                        _snackbarMessage.value = "Failed to create album: ${err.localizedMessage ?: "Error"}"
                    }
            }
        }
    }

    // --- Reminder Alarm / Focus Timer Actions ---
    fun startTaskTimer(
        taskId: String?,
        taskTitle: String,
        durationSeconds: Int = 25 * 60,
        context: Context
    ) {
        timerJob?.cancel()
        AlarmSoundPlayer.stopAlarm(context)
        _taskTimerState.value = TaskTimerState(
            taskId = taskId,
            taskTitle = taskTitle.ifBlank { "Memory Recall" },
            totalDurationSeconds = durationSeconds,
            remainingSeconds = durationSeconds,
            isRunning = true,
            isRinging = false,
            soundPreference = settings.value.alarmSound
        )
        runTimerTicker(context)
    }

    fun pauseTaskTimer() {
        timerJob?.cancel()
        _taskTimerState.value = _taskTimerState.value.copy(isRunning = false)
    }

    fun resumeTaskTimer(context: Context) {
        if (_taskTimerState.value.remainingSeconds > 0) {
            _taskTimerState.value = _taskTimerState.value.copy(isRunning = true)
            runTimerTicker(context)
        }
    }

    fun resetTaskTimer(context: Context, newDurationSeconds: Int? = null) {
        timerJob?.cancel()
        AlarmSoundPlayer.stopAlarm(context)
        val duration = newDurationSeconds ?: _taskTimerState.value.totalDurationSeconds
        _taskTimerState.value = _taskTimerState.value.copy(
            totalDurationSeconds = duration,
            remainingSeconds = duration,
            isRunning = false,
            isRinging = false
        )
    }

    fun previewAlarmSound(context: Context, preference: AlarmSoundPreference) {
        AlarmSoundPlayer.previewSound(context, preference, viewModelScope)
    }

    fun dismissAlarm(context: Context) {
        AlarmSoundPlayer.stopAlarm(context)
        _taskTimerState.value = _taskTimerState.value.copy(isRinging = false, isRunning = false)
    }

    fun extendTimer5Minutes(context: Context) {
        AlarmSoundPlayer.stopAlarm(context)
        _taskTimerState.value = _taskTimerState.value.copy(
            totalDurationSeconds = 5 * 60,
            remainingSeconds = 5 * 60,
            isRunning = true,
            isRinging = false
        )
        runTimerTicker(context)
    }

    private fun runTimerTicker(context: Context) {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (_taskTimerState.value.remainingSeconds > 0 && _taskTimerState.value.isRunning) {
                delay(1000L)
                val next = _taskTimerState.value.remainingSeconds - 1
                if (next <= 0) {
                    _taskTimerState.value = _taskTimerState.value.copy(
                        remainingSeconds = 0,
                        isRunning = false,
                        isRinging = true
                    )
                    AlarmSoundPlayer.playAlarm(
                        context = context.applicationContext,
                        preference = _taskTimerState.value.soundPreference,
                        loop = true,
                        scope = viewModelScope
                    )
                    NotificationHelper.showTimerCompleteNotification(
                        context = context.applicationContext,
                        taskTitle = _taskTimerState.value.taskTitle
                    )
                    break
                } else {
                    _taskTimerState.value = _taskTimerState.value.copy(remainingSeconds = next)
                }
            }
        }
    }

    fun refreshBriefing() {
        val currentMemories = (memoriesState.value as? UiState.Success)?.data ?: emptyList()
        viewModelScope.launch {
            val result = aiService.generateBriefingText(currentMemories)
            result.onSuccess { text ->
                _briefingText.value = text
                appContext?.let { c -> runCatching { com.example.engine.planner.MorningBriefing.saveSnapshot(c, text) } }
            }
        }
    }

    fun saveImageDiscoveryMemory(
        imageUrl: String,
        query: String,
        onSaved: (() -> Unit)? = null
    ) {
        val cleanUrl = imageUrl.trim()
        if (cleanUrl.isBlank()) return
        val cleanQuery = query.trim().ifBlank { "Google Image Discovery" }
        val title = cleanQuery.replaceFirstChar { it.uppercase() }.take(76)
        val content = "Saved image from Google Search: $cleanQuery"
        val queryTags = cleanQuery.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .take(2)
        val tags = (listOf("google", "image") + queryTags).distinct()

        viewModelScope.launch {
            val result = if (isGuestMode || repository == null) {
                val localId = localVault.createMemory(
                    ownerId = currentUserId,
                    title = title,
                    content = content,
                    category = MemoryCategory.PHOTOS,
                    status = MemoryStatus.ACTIVE,
                    actionableTask = false,
                    tags = tags,
                    subtasks = emptyList(),
                    sharedListId = null,
                    sharedListName = "Personal",
                    reminderAtMillis = null,
                    photoUri = cleanUrl,
                    youtubeUrl = null,
                    aiOrganized = true,
                    aiNote = "Saved image discovery to Memories."
                )
                Result.success(localId)
            } else {
                repository.createMemory(
                    title = title,
                    content = content,
                    category = MemoryCategory.PHOTOS,
                    status = MemoryStatus.ACTIVE,
                    actionableTask = false,
                    tags = tags,
                    subtasks = emptyList(),
                    sharedListId = null,
                    sharedListName = "Personal",
                    reminderAtMillis = null,
                    photoUri = cleanUrl,
                    youtubeUrl = null,
                    aiOrganized = true,
                    aiNote = "Saved image discovery to Memories."
                )
            }

            result.onSuccess { createdId ->
                triggerMemoryPop(createdId)
                _snackbarMessage.value = "Image saved to Memories"
                onSaved?.invoke()
            }.onFailure { err ->
                _snackbarMessage.value = "Failed to save image: ${err.localizedMessage ?: "Error"}"
            }
        }
    }

    fun askAssistant(
        question: String,
        attachedImageUri: String? = null,
        context: Context? = null
    ) {
        val trimmed = question.trim()
        if (trimmed.isBlank() && attachedImageUri.isNullOrBlank()) return
        val effectiveQuestion = trimmed.ifBlank { "Analyze this attached image and describe what is important." }
        if (_assistantState.value is AssistantUiState.Loading || _assistantState.value is AssistantUiState.Streaming) {
            return
        }

        val currentMemories = (memoriesState.value as? UiState.Success)?.data ?: emptyList()
        val historySnapshot = _assistantMessages.value
        val userDisplay = if (!attachedImageUri.isNullOrBlank()) {
            "[Photo attached] $effectiveQuestion"
        } else {
            effectiveQuestion
        }
        val userMsg = AssistantMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = userDisplay
        )
        _assistantMessages.value = historySnapshot + userMsg

        val conversationalAuto = if (attachedImageUri.isNullOrBlank()) {
            RecallAiService.parseConversationalTimeReply(effectiveQuestion, historySnapshot)
        } else null

        viewModelScope.launch {
            _assistantState.value = AssistantUiState.Loading
            try {
                if (attachedImageUri.isNullOrBlank()) {
                    when (val c = com.example.ai.magin.MaginConfirm.consume("assistant", effectiveQuestion)) {
                        is com.example.ai.magin.MaginConfirm.Outcome.Confirmed -> {
                            val replyId = UUID.randomUUID().toString()
                            _assistantMessages.value = _assistantMessages.value + AssistantMessage(
                                id = replyId,
                                isUser = false,
                                text = "Confirmed. ${c.actions.joinToString(" + ") { it.describe().replaceFirstChar { ch -> ch.uppercase() } }} — done. ✅"
                            )
                            _assistantState.value = AssistantUiState.Idle
                            executeMaginActions(c.actions, replyId)
                            return@launch
                        }
                        else -> Unit
                    }
                    val settingsReply = parseAndApplySettingsCommand(effectiveQuestion)
                    if (settingsReply != null) {
                        _assistantMessages.value = _assistantMessages.value + AssistantMessage(
                            id = UUID.randomUUID().toString(),
                            isUser = false,
                            text = settingsReply
                        )
                        _assistantState.value = AssistantUiState.Idle
                        return@launch
                    }
                }

                if (conversationalAuto != null) {
                    val saveResult = if (isGuestMode || repository == null) {
                        val id = localVault.createMemory(
                            ownerId = currentUserId,
                            title = conversationalAuto.title,
                            content = conversationalAuto.content,
                            category = conversationalAuto.category,
                            status = MemoryStatus.ACTIVE,
                            actionableTask = true,
                            tags = conversationalAuto.tags,
                            subtasks = emptyList(),
                            sharedListId = null,
                            sharedListName = "Personal",
                            reminderAtMillis = conversationalAuto.reminderAtMillis,
                            photoUri = null,
                            videoUri = null,
                            youtubeUrl = null,
                            aiOrganized = true,
                            aiNote = "Automatically remembered & scheduled by Magin AI."
                        )
                        Result.success(id)
                    } else {
                        repository.createMemory(
                            title = conversationalAuto.title,
                            content = conversationalAuto.content,
                            category = conversationalAuto.category,
                            status = MemoryStatus.ACTIVE,
                            actionableTask = true,
                            tags = conversationalAuto.tags,
                            subtasks = emptyList(),
                            sharedListId = null,
                            sharedListName = "Personal",
                            reminderAtMillis = conversationalAuto.reminderAtMillis,
                            aiOrganized = true,
                            aiNote = "Automatically remembered & scheduled by Magin AI."
                        )
                    }

                    val createdId = saveResult.getOrNull()
                    if (createdId != null) {
                        triggerMemoryPop(createdId)
                        _assistantMessages.value = _assistantMessages.value + AssistantMessage(
                            id = UUID.randomUUID().toString(),
                            isUser = false,
                            text = "Done! I've automatically saved \"${conversationalAuto.title}\" to your Memories (${conversationalAuto.reminderLabel}) and labeled it AI · Automatic.",
                            suggestedQuery = null,
                            autoSavedMemoryId = createdId,
                            autoSavedTitle = conversationalAuto.title,
                            autoSavedReminderLabel = conversationalAuto.reminderLabel
                        )
                        _assistantState.value = AssistantUiState.Idle
                        return@launch
                    }
                }

                var finalAnswer = ""
                var finalImages: List<String> = emptyList()
                aiService.streamAssistantSmart(
                    question = effectiveQuestion,
                    memories = currentMemories,
                    recentHistory = historySnapshot,
                    attachedImageUri = attachedImageUri,
                    context = context?.applicationContext
                ).collect { chunk ->
                    if (chunk.isFinal) {
                        finalAnswer = chunk.partialText
                        finalImages = chunk.imageThumbnails
                    } else if (chunk.partialText.isNotBlank()) {
                        val visible = MaginActions.stripForStreaming(chunk.partialText)
                        if (visible.isNotBlank()) _assistantState.value = AssistantUiState.Streaming(visible)
                    }
                }

                if (finalAnswer.isNotBlank()) {
                    val parsed0 = MaginActions.parse(finalAnswer)
                    // Intent gate: only run app actions the user actually asked for.
                    val parsed = parsed0.copy(actions = com.example.ai.magin.MaginIntentGate.filter(parsed0.actions, question))
                    val imageQuery = parsed.actions.filterIsInstance<MaginAction.Image>().firstOrNull()?.query
                    val replyId = UUID.randomUUID().toString()
                    val chips = parsed.actions.mapNotNull { actionChip(it) }
                    _assistantMessages.value = _assistantMessages.value + AssistantMessage(
                        id = replyId,
                        isUser = false,
                        text = parsed.text.ifBlank { if (parsed.actions.isNotEmpty()) "Done. Flawlessly, obviously. 😎" else finalAnswer },
                        suggestedQuery = effectiveQuestion,
                        imageThumbnails = finalImages,
                        coreTag = MaginX.lastCore.value?.tag,
                        engineLabel = MaginX.lastEngine.value,
                        maginImageQuery = imageQuery,
                        maginImageLoading = imageQuery != null,
                        actionChips = chips
                    )
                    _assistantState.value = AssistantUiState.Idle
                    val (safeActions, riskyActions) = com.example.ai.magin.MaginConfirm.split("assistant", parsed.actions)
                    executeMaginActions(safeActions, replyId)
                    if (riskyActions.isNotEmpty()) {
                        _assistantMessages.value = _assistantMessages.value + AssistantMessage(
                            id = UUID.randomUUID().toString(),
                            isUser = false,
                            text = com.example.ai.magin.MaginConfirm.prompt(riskyActions)
                        )
                    }
                } else {
                    _assistantState.value = AssistantUiState.Error("Magin AI returned an empty response.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI assistant error", e)
                _assistantState.value = AssistantUiState.Error(
                    e.localizedMessage ?: "Unable to reach Magin AI right now."
                )
            }
        }
    }

    fun undoAutoSavedMemory(memoryId: String, messageId: String) {
        viewModelScope.launch {
            val result = if (isGuestMode || repository == null) {
                localVault.deleteMemory(memoryId)
                Result.success(Unit)
            } else {
                repository.deleteMemory(memoryId)
            }
            result.onSuccess {
                _assistantMessages.value = _assistantMessages.value.map { msg ->
                    if (msg.id == messageId) msg.copy(autoSaveUndone = true) else msg
                }
                _snackbarMessage.value = "Undid automatic AI memory"
            }.onFailure { err ->
                _snackbarMessage.value = "Could not undo: ${err.localizedMessage ?: "Error"}"
            }
        }
    }

    fun saveAssistantIdeaAsMemory(ideaText: String) {
        val clean = ideaText.trim()
        if (clean.isBlank()) return
        val organized = RecallAiService.inferLocally(clean)
        val tags = (listOf("ai", "automatic") + organized.tags).distinct().take(6)
        viewModelScope.launch {
            val result = if (isGuestMode || repository == null) {
                val localId = localVault.createMemory(
                    ownerId = currentUserId,
                    title = organized.title,
                    content = clean,
                    category = organized.category,
                    status = MemoryStatus.ACTIVE,
                    actionableTask = organized.actionableTask,
                    tags = tags,
                    subtasks = emptyList(),
                    sharedListId = null,
                    sharedListName = "Personal",
                    reminderAtMillis = organized.suggestedReminderMillis,
                    photoUri = null,
                    videoUri = null,
                    youtubeUrl = null,
                    aiOrganized = true,
                    aiNote = "Saved directly from Magin AI assistant."
                )
                Result.success(localId)
            } else {
                repository.createMemory(
                    title = organized.title,
                    content = clean,
                    category = organized.category,
                    status = MemoryStatus.ACTIVE,
                    actionableTask = organized.actionableTask,
                    tags = tags,
                    subtasks = emptyList(),
                    sharedListId = null,
                    sharedListName = "Personal",
                    reminderAtMillis = organized.suggestedReminderMillis,
                    aiOrganized = true,
                    aiNote = "Saved directly from Magin AI assistant."
                )
            }
            result.onSuccess { createdId ->
                triggerMemoryPop(createdId)
                _snackbarMessage.value = "Saved AI idea to Memories"
            }.onFailure { err ->
                _snackbarMessage.value = "Failed to save idea: ${err.localizedMessage ?: "Error"}"
            }
        }
    }

    fun clearAssistantError() {
        if (_assistantState.value is AssistantUiState.Error) {
            _assistantState.value = AssistantUiState.Idle
        }
    }

    /** v-2:5: "reset" now starts a new MAGIN-X thread; the old chat stays in the threads drawer. */
    fun resetAssistantChat() {
        maginThreads.newThread(force = true)
        _assistantState.value = AssistantUiState.Idle
    }

    // ───────────────────────────────────────── MAGIN-X action tags

    private fun actionChip(action: MaginAction): String? = when (action) {
        is MaginAction.Theme -> when (action.kind) {
            MaginAction.ThemeKind.SCULK -> "🟦 Echo-moss theme"
            MaginAction.ThemeKind.CYBER -> "💗 Cyber theme"
            MaginAction.ThemeKind.DARK -> "🌑 Dark theme"
            MaginAction.ThemeKind.DELUXE -> "💎 Deluxe Edition"
        }
        is MaginAction.Sound -> if (action.on) "🔊 Sounds on" else "🔇 Sounds off"
        MaginAction.ClearChat -> null
        is MaginAction.Image -> null
        is MaginAction.OpenTab -> "🧭 ${action.tab.name.lowercase().replaceFirstChar { it.uppercase() }} tab"
        is MaginAction.Music -> "🎵 Music"
        is MaginAction.Remember -> "🧠 Remembered"
        is MaginAction.Forget -> null
        is MaginAction.Reminder -> "⏰ Reminder saved"
        is MaginAction.Haptics -> if (action.on) "📳 Vibration minimal" else "📴 Vibration off"
        MaginAction.SignOut -> null
    }

    /** Executes `[ACTION:…]` tags from a MAGIN-X reply, live. */
    private fun executeMaginActions(actions: List<MaginAction>, replyId: String) {
        if (actions.isEmpty()) return
        viewModelScope.launch {
            for (action in actions) {
                runCatching {
                    when (action) {
                        is MaginAction.Theme -> when (action.kind) {
                            MaginAction.ThemeKind.DARK -> settingsRepository.setThemeMode(AppThemeMode.AMOLED_BLACK)
                            MaginAction.ThemeKind.DELUXE -> settingsRepository.setThemeMode(AppThemeMode.DELUXE)
                            MaginAction.ThemeKind.SCULK -> {
                                settingsRepository.setThemeMode(AppThemeMode.AMOLED_BLACK)
                                settingsRepository.setAccentPalette(AccentPalette.NEON_CYAN)
                            }
                            MaginAction.ThemeKind.CYBER -> {
                                settingsRepository.setThemeMode(AppThemeMode.ICHIGO_NEON)
                                settingsRepository.setAccentPalette(AccentPalette.NEXUS_PINK)
                            }
                        }
                        is MaginAction.Sound -> appContext?.let { com.example.ui.chat.ChatFxPrefs.setSound(it, action.on) }
                        MaginAction.ClearChat -> {
                            delay(1_400L) // let the user read the roast first
                            resetAssistantChat()
                        }
                        is MaginAction.Image -> {
                            val url = MaginChatAgent.findImage(action.query)
                            _assistantMessages.value = _assistantMessages.value.map { msg ->
                                if (msg.id == replyId) msg.copy(maginImageUrl = url, maginImageLoading = false) else msg
                            }
                        }
                        is MaginAction.Music -> when (action.cmd) {
                            MaginAction.MusicCmd.TOGGLE -> toggleMusicPlayPause()
                            MaginAction.MusicCmd.NEXT -> stepMusicTrack(1)
                            MaginAction.MusicCmd.PREV -> stepMusicTrack(-1)
                        }
                        is MaginAction.Remember -> com.example.ai.magin.MaginMemoryCore.add(action.fact)
                        is MaginAction.Forget -> {
                            val needle = action.fact.lowercase()
                            com.example.ai.magin.MaginMemoryCore.facts.value
                                .filter { it.text.lowercase().contains(needle) }
                                .forEach { com.example.ai.magin.MaginMemoryCore.delete(it.id) }
                        }
                        is MaginAction.Reminder -> saveAssistantIdeaAsMemory(action.text)
                        is MaginAction.Haptics -> appContext?.let { com.example.ui.chat.ChatFxPrefs.setHaptics(it, action.on) }
                        is MaginAction.OpenTab, MaginAction.SignOut -> MaginX.emitUi(action)
                    }
                }.onFailure { Log.w(TAG, "MAGIN-X action $action failed: ${it.message}") }
            }
        }
    }

    private suspend fun parseAndApplySettingsCommand(question: String): String? {
        val q = question.trim().lowercase()
        val hasIntent = q.contains("mode") || q.contains("theme") || q.contains("layout") ||
            q.contains("grid") || q.contains("feed") || q.contains("alarm") ||
            q.contains("sound") || q.contains("silent") || q.contains("mute") ||
            q.contains("font") || q.contains("text") || q.contains("motion") ||
            q.contains("animation") || q.contains("watermark") || q.contains("music") ||
            q.contains("lofi") || q.contains("lo-fi") || q.contains("auto organize") ||
            q.contains("auto-organize") || q.contains("amoled") || q.contains("ichigo") ||
            q.contains("deluxe") || q.contains("hot magenta") || q.contains("neon night") || q.contains("electric blue") ||
            q.contains("dark") || q.contains("light")
        if (!hasIntent) return null

        val changes = mutableListOf<String>()

        when {
            q.contains("deluxe") || q.contains("hot magenta") || q.contains("neon night") || q.contains("electric blue") -> {
                settingsRepository.setThemeMode(AppThemeMode.DELUXE)
                val pal = when {
                    q.contains("neon night") -> com.example.engine.theme.AbsPalettes.NEON_NIGHT
                    q.contains("electric blue") -> com.example.engine.theme.AbsPalettes.ELECTRIC_BLUE
                    q.contains("hot magenta") -> com.example.engine.theme.AbsPalettes.HOT_MAGENTA
                    else -> null
                }
                pal?.let { com.example.engine.theme.ThemeEngine.setPalette(it) }
                changes += "Theme set to Deluxe Edition" + (pal?.let { " · ${it.name}" } ?: "")
            }
            q.contains("amoled") || q.contains("oled") || q.contains("pure black") -> {
                settingsRepository.setThemeMode(AppThemeMode.AMOLED_BLACK)
                changes += "Theme set to AMOLED Black"
            }
            q.contains("ichigo") || q.contains("neon dark") -> {
                settingsRepository.setThemeMode(AppThemeMode.ICHIGO_NEON)
                changes += "Theme set to Neon Anime"
            }
            q.contains("youtube dark") -> {
                settingsRepository.setThemeMode(AppThemeMode.YOUTUBE_DARK)
                changes += "Theme set to YouTube Dark"
            }
            q.contains("dark mode") || q.contains("dark theme") || q.contains("switch to dark") || q.contains("enable dark") -> {
                settingsRepository.setThemeMode(AppThemeMode.ICHIGO_NEON)
                changes += "Dark mode enabled (Neon Anime)"
            }
            q.contains("light mode") || q.contains("light theme") || q.contains("clean light") || q.contains("switch to light") -> {
                settingsRepository.setThemeMode(AppThemeMode.CLEAN_LIGHT)
                changes += "Light mode enabled (Clean Light)"
            }
            q.contains("system theme") -> {
                settingsRepository.setThemeMode(AppThemeMode.SYSTEM)
                changes += "Theme set to Follow System"
            }
        }

        when {
            q.contains("feed layout") || q.contains("feed view") || q.contains("list layout") || q.contains("list view") -> {
                settingsRepository.setMemoriesLayout(MemoriesLayoutMode.FEED)
                changes += "Vault layout switched to Feed"
            }
            q.contains("grid layout") || q.contains("masonry") || q.contains("pinterest layout") -> {
                settingsRepository.setMemoriesLayout(MemoriesLayoutMode.GRID)
                changes += "Vault layout switched to Pinterest Masonry Grid"
            }
        }

        when {
            q.contains("silent alarm") || q.contains("no sound alarm") || q.contains("mute alarm") || q.contains("alarm silent") -> {
                setAlarmSoundPreference(AlarmSoundPreference.SILENT)
                changes += "Reminder alarm sound set to No Sound (Silent)"
            }
            q.contains("zen bell") -> {
                setAlarmSoundPreference(AlarmSoundPreference.ZEN_BELL)
                changes += "Reminder alarm sound set to Zen Bell"
            }
            q.contains("anime bell") || q.contains("shrine bell") -> {
                setAlarmSoundPreference(AlarmSoundPreference.ANIME_BELL)
                changes += "Reminder alarm sound set to Shrine Spirit Bell"
            }
            q.contains("cyber ring") -> {
                setAlarmSoundPreference(AlarmSoundPreference.CYBER_RING)
                changes += "Reminder alarm sound set to Cyber Phone Ring"
            }
            q.contains("marimba") -> {
                setAlarmSoundPreference(AlarmSoundPreference.MARIMBA_PHONE)
                changes += "Reminder alarm sound set to Phone Marimba"
            }
        }

        when {
            q.contains("mono font") || q.contains("monospace") -> {
                settingsRepository.setFontStylePreset(FontStylePreset.MONO)
                changes += "Font style changed to JetBrains Mono"
            }
            q.contains("serif font") || q.contains("editorial font") -> {
                settingsRepository.setFontStylePreset(FontStylePreset.EDITORIAL)
                changes += "Font style changed to Playfair Serif"
            }
            q.contains("handwritten") || q.contains("ink font") -> {
                settingsRepository.setFontStylePreset(FontStylePreset.HANDWRITTEN)
                changes += "Font style changed to Caveat Ink"
            }
            q.contains("modern font") || q.contains("sans font") -> {
                settingsRepository.setFontStylePreset(FontStylePreset.MODERN)
                changes += "Font style changed to Jakarta Sans"
            }
        }

        when {
            q.contains("large text") || q.contains("bigger font") || q.contains("large font") -> {
                settingsRepository.setFontScalePreset(FontScalePreset.LARGE)
                changes += "Text scale set to Large"
            }
            q.contains("compact text") || q.contains("small font") || q.contains("smaller text") -> {
                settingsRepository.setFontScalePreset(FontScalePreset.COMPACT)
                changes += "Text scale set to Compact"
            }
            q.contains("standard text") || q.contains("normal text") || q.contains("default font size") -> {
                settingsRepository.setFontScalePreset(FontScalePreset.STANDARD)
                changes += "Text scale set to Standard"
            }
        }

        when {
            q.contains("reduce motion") || q.contains("reduced motion") || q.contains("disable animation") -> {
                settingsRepository.setReducedMotion(true)
                changes += "Reduced motion enabled"
            }
            q.contains("full motion") || q.contains("enable animation") -> {
                settingsRepository.setReducedMotion(false)
                changes += "Full spring animations enabled"
            }
        }

        when {
            q.contains("hide watermark") || q.contains("disable watermark") || q.contains("watermark off") -> {
                settingsRepository.setWatermarkEnabled(false)
                changes += "Background watermark hidden"
            }
            q.contains("show watermark") || q.contains("enable watermark") || q.contains("watermark on") -> {
                settingsRepository.setWatermarkEnabled(true)
                changes += "Background watermark enabled"
            }
        }

        when {
            q.contains("stop music") || q.contains("pause music") || q.contains("mute music") || q.contains("music off") -> {
                MaginMusicEngine.stopTrack()
                changes += "Background music stopped"
            }
            q.contains("play music") || q.contains("start music") || q.contains("play lofi") || q.contains("play lo-fi") -> {
                val track = settings.value.selectedMusicTrack.takeIf { it != MusicTrack.OFF } ?: MusicTrack.NEON_RAIN_LOFI
                settingsRepository.setSelectedMusicTrack(track)
                MaginMusicEngine.playTrack(track, viewModelScope, settings.value.musicVolume)
                changes += "Playing ${track.displayName}"
            }
        }

        if (q.contains("auto organize off") || q.contains("disable auto organize")) {
            setAiAutoOrganizeSetting(false)
            changes += "AI auto-organize turned off"
        } else if (q.contains("auto organize on") || q.contains("enable auto organize")) {
            setAiAutoOrganizeSetting(true)
            changes += "AI auto-organize turned on"
        }

        if (changes.isEmpty()) return null
        val summary = changes.joinToString("; ")
        _snackbarMessage.value = summary
        return "Done — updated settings directly: $summary."
    }

    /**
     * Sets my @handle only after the server confirms nobody else has it (v-2:4, unique handles).
     * [onResult] gets null on success, or the reason to show (taken + suggestion, offline, rules).
     */
    fun updateShinobiHandle(handle: String, onResult: (String?) -> Unit = {}) {
        val H = com.example.engine.identity.Handles
        val clean = H.clean(handle)
        H.problem(clean)?.let { enqueueToast(it); onResult(it); return }
        val ctx = appContext ?: run { enqueueToast("Can't check names right now"); onResult("Can't check names right now"); return }
        viewModelScope.launch {
            val msg: String? = when (val r = H.claim(ctx, clean, chatId)) {
                com.example.engine.identity.Handles.Check.Yours -> {
                    settingsRepository.setShinobiHandle(clean)
                    null
                }
                is com.example.engine.identity.Handles.Check.Taken -> "@$clean is taken" + (r.suggest?.let { " — try @$it" } ?: "")
                is com.example.engine.identity.Handles.Check.Invalid -> r.reason
                com.example.engine.identity.Handles.Check.Busy -> "Lots of people are picking names right now. Try again in a minute."
                else -> "No connection — names are checked online so nobody gets the same one."
            }
            enqueueToast(msg ?: "Handle set to @$clean")
            onResult(msg)
        }
    }

    private companion object {
        const val TAG = "RecallVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
