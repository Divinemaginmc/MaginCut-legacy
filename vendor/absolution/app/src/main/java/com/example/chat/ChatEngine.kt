package com.example.chat

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Real-time user-to-user chat over MQTT-over-WSS (no API keys, no sign-up).
 *
 * Topics (QoS 1 for messages):
 *  - DM:        app_chat_v1/dm/<idA>_<idB>   (ids sorted alphabetically)
 *  - Room:      app_chat_v1/room/<roomId>
 *  - Inbox:     app_chat_v1/inbox/<myId>      (first-contact copies of DMs + delivery receipts)
 *  - Typing:    <conversation topic>/typing    (QoS 0, subscribed only while a thread is open)
 *  - Presence:  app_chat_v1/presence/<id>      (retained; last-will flips it to offline)
 *  - Rooms dir: app_chat_v1/rooms/meta/<roomId> (retained room cards: name, topic, creator)
 *  - Room live: app_chat_v1/rooms/live/<roomId>/<id> (retained heartbeat → active user counts)
 *  - Users:     app_chat_v1/users/<id>         (retained user card: name, badge, account hash)
 *  - Reactions: type="reaction" messages on the conversation topic
 */
class ChatEngine private constructor(
    context: Context,
    private val store: ChatStore,
    private val transportFactory: MqttTransportFactory
) {
    data class IncomingEvent(val conversationId: String, val title: String, val senderName: String, val text: String)

    private val appContext = context.applicationContext
    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "chat-engine").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private val _connectionState = MutableStateFlow(MqttConnectionState.OFFLINE)
    val connectionState: StateFlow<MqttConnectionState> = _connectionState.asStateFlow()

    private val _brokerUrl = MutableStateFlow<String?>(null)
    val brokerUrl: StateFlow<String?> = _brokerUrl.asStateFlow()

    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()

    private val _totalUnread = MutableStateFlow(0)
    val totalUnread: StateFlow<Int> = _totalUnread.asStateFlow()

    /** conversationId → display name of whoever is typing there. */
    private val _typing = MutableStateFlow<Map<String, String>>(emptyMap())
    val typing: StateFlow<Map<String, String>> = _typing.asStateFlow()

    private val _presence = MutableStateFlow<Map<String, PeerPresence>>(emptyMap())
    val presence: StateFlow<Map<String, PeerPresence>> = _presence.asStateFlow()

    private val _incoming = MutableSharedFlow<IncomingEvent>(extraBufferCapacity = 16)
    val incoming: SharedFlow<IncomingEvent> = _incoming.asSharedFlow()

    private val revision = MutableStateFlow(0L)

    /** Raw MAGIN-X referee payloads received on `<conversation>/magin` (conversationId, json). */
    data class MaginSignal(val conversationId: String, val json: String)

    /** Arcade / Hangout Lounge side channels (`<topic>/arcade`, `<topic>/lounge`). */
    data class SideSignal(val conversationId: String, val channel: String, val json: String, val retained: Boolean)
    private val _sideSignals = MutableSharedFlow<SideSignal>(extraBufferCapacity = 256)
    val sideSignals: SharedFlow<SideSignal> = _sideSignals.asSharedFlow()

    /**
     * Publishes on a thread side channel. QoS 0 for fast game traffic; [retain] keeps the last lounge
     * state on the broker so late joiners sync instantly.
     */
    fun publishSide(conversationId: String, channel: String, json: String, retain: Boolean = false, qos: Int = 0) = scope.launch {
        if (channel !in SIDE_CHANNELS) return@launch
        val s = session ?: return@launch
        val topic = topicFor(conversationId) ?: return@launch
        s.publish("$topic/$channel", json.toByteArray(Charsets.UTF_8), qos = qos, retain = retain)
    }

    /** Stable key for a conversation's shared topic (same on every phone) — used for Supabase Realtime channels. */
    fun sharedTopic(conversationId: String): String? = topicFor(conversationId)
    private val _maginSignals = MutableSharedFlow<MaginSignal>(extraBufferCapacity = 32)
    val maginSignals: SharedFlow<MaginSignal> = _maginSignals.asSharedFlow()

    private val roomMeta = mutableMapOf<String, PublicRoom>()
    private val roomLive = mutableMapOf<String, MutableMap<String, RoomMember>>()
    private val _publicRooms = MutableStateFlow(ChatProtocol.BUILT_IN_ROOMS.map { PublicRoomInfo(it, emptyList(), false) })
    /** Public Rooms directory: built-in + user-created rooms with live active members. */
    val publicRooms: StateFlow<List<PublicRoomInfo>> = _publicRooms.asStateFlow()

    private val directoryMap = mutableMapOf<String, DirectoryUser>()
    private val _directory = MutableStateFlow<List<DirectoryUser>>(emptyList())
    /** Everyone who has used chat (retained user cards), newest first. */
    val directory: StateFlow<List<DirectoryUser>> = _directory.asStateFlow()

    private var myBadge: String? = null
    private var myAccountHash: String? = null
    private var heartbeatJob: Job? = null

    private var myId: String = ""
    private var myName: String = ""
    private var session: MqttSession? = null
    private var sessionUserId: String = ""
    private var foreground = false
    private var stopJob: Job? = null
    private var activeThread: String? = null
    private val threadTopics = mutableMapOf<String, List<String>>()
    /** Side-channel subscriptions that live outside an open thread (🎧 Hangout Lounge bar). */
    private val sideWatches = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /**
     * Account-bound cloud mirror (Gun.js mesh, see `mesh/MeshSync`). MQTT stays the instant
     * transport; the sink stores every message / reaction in the user's mesh graph so a new phone
     * restores the whole history.
     */
    interface CloudSink {
        fun onSent(message: ChatMessage, conversation: Conversation)
        fun onReact(conversation: Conversation, messageId: String, actorId: String, actorName: String, emoji: String)
        fun onMaginCleared() {}
        /** "Delete for everyone": remove the message from the account mesh too. */
        fun onUnsend(conversation: Conversation, messageId: String) {}
    }

    @Volatile var cloudSink: CloudSink? = null

    private fun sinkSent(message: ChatMessage, conversation: Conversation) {
        val sink = cloudSink ?: return
        runCatching { sink.onSent(message, conversation) }
    }

    private fun sinkReact(conversation: Conversation, messageId: String, actorId: String, actorName: String, emoji: String) {
        val sink = cloudSink ?: return
        runCatching { sink.onReact(conversation, messageId, actorId, actorName, emoji) }
    }

    /** A message that arrived from the mesh (history restore or live). */
    data class MeshMessage(
        val id: String,
        val senderId: String,
        val senderName: String,
        val text: String,
        val timestampMillis: Long,
        val badge: String? = null,
        val replyToId: String? = null,
        val replyToName: String? = null,
        val replyToText: String? = null,
        val via: String? = null,
        val outgoingHint: Boolean? = null
    )

    @Volatile private var refreshQueued = false

    /** Coalesces many mesh imports into one UI refresh. */
    private fun refreshSoon() {
        if (refreshQueued) return
        refreshQueued = true
        scope.launch {
            delay(120)
            refreshQueued = false
            refresh()
        }
    }

    fun importMesh(conversationId: String, kind: ChatKind, target: String, m: MeshMessage, live: Boolean) = scope.launch {
        if (m.id.isBlank() || m.text.isBlank() || store.hasMessage(m.id)) return@launch
        val isMaginDm = conversationId == MAGIN_CONVERSATION_ID
        val actor = m.via ?: m.senderId
        val fromMe = m.outgoingHint ?: (actor == myId)
        val isMaginProxy = m.via != null || (isMaginDm && m.senderId == MAGIN_ID)
        val now = System.currentTimeMillis()
        val ts = m.timestampMillis.takeIf { it > 0 }?.coerceAtMost(now + 60_000L) ?: now
        val isNew = store.conversation(conversationId) == null
        if (kind == ChatKind.DM && !isMaginDm && !fromMe && !isMaginProxy) store.upsertContact(m.senderId, m.senderName, null)
        store.ensureConversation(
            id = conversationId,
            kind = kind,
            targetId = target,
            title = when {
                isMaginDm -> MAGIN_NAME
                kind == ChatKind.ROOM -> "#$target"
                !fromMe && !isMaginProxy -> m.senderName
                else -> store.contactName(target) ?: target
            },
            now = ts
        )
        if (isNew && !isMaginDm) subscribeConversation(conversationId)
        val inserted = store.insertMessage(
            ChatMessage(
                id = m.id,
                conversationId = conversationId,
                senderId = m.senderId,
                senderName = m.senderName,
                text = m.text.take(4000),
                timestampMillis = ts,
                status = if (fromMe) MessageStatus.SENT else MessageStatus.DELIVERED,
                outgoing = fromMe && !(m.via != null) && !(isMaginDm && m.senderId == MAGIN_ID),
                replyToId = m.replyToId,
                replyToName = m.replyToName,
                replyToText = m.replyToText,
                senderBadge = m.badge
            )
        )
        if (!inserted) return@launch
        store.touchConversation(conversationId, ts)
        if (live && !fromMe && !isMaginDm) {
            if (activeThread != conversationId) {
                store.incrementUnread(conversationId)
                val title = store.conversation(conversationId)?.title ?: m.senderName
                _incoming.tryEmit(IncomingEvent(conversationId, title, m.senderName, m.text))
            }
            typingExpiry.remove(conversationId)?.cancel()
            _typing.value = _typing.value - conversationId
        }
        refreshSoon()
    }

    fun applyMeshReaction(conversationId: String, messageId: String, userId: String, userName: String, emoji: String) = scope.launch {
        if (userId.isBlank() || store.messageConversation(messageId) != conversationId) return@launch
        if ((store.reactionOf(messageId, userId) ?: "") == emoji) return@launch
        if (store.setReaction(messageId, userId, userName.ifBlank { store.contactName(userId) ?: userId }, emoji)) refreshSoon()
    }

    fun deleteMeshMessage(conversationId: String, messageId: String) = scope.launch {
        if (store.tombstoneMessage(conversationId, messageId)) refreshSoon()
    }

    /** 🗑️ Delete for me: removes one message from this phone only (it never comes back). */
    fun deleteMessageForMe(conversationId: String, messageId: String) = scope.launch {
        if (store.tombstoneMessage(conversationId, messageId)) refresh()
    }

    /** True when I may "delete for everyone" (my own message, or a MAGIN-X message in my AI DM). */
    fun canUnsend(message: ChatMessage): Boolean =
        message.outgoing || message.senderId == myId ||
            (message.conversationId == MAGIN_CONVERSATION_ID)

    /**
     * 🗑️ Delete for everyone: removes my message here, tells every phone in the chat (type="delete",
     * accepted only from the original sender) and removes it from the account mesh history.
     */
    fun unsendMessage(conversationId: String, messageId: String) = scope.launch {
        if (myId.isBlank()) return@launch
        val conversation = store.conversation(conversationId) ?: return@launch
        val sender = store.messageSender(messageId)
        if (sender != null && sender != myId && conversationId != MAGIN_CONVERSATION_ID) return@launch
        store.tombstoneMessage(conversationId, messageId)
        refresh()
        runCatching { cloudSink?.onUnsend(conversation, messageId) }
        if (conversationId == MAGIN_CONVERSATION_ID) return@launch
        val s = session ?: return@launch
        val topic = topicFor(conversationId) ?: return@launch
        val wire = WireMessage(
            id = UUID.randomUUID().toString(),
            senderId = myId,
            senderName = myName,
            text = "",
            timestamp = ChatProtocol.toIso(System.currentTimeMillis()),
            status = MessageStatus.SENT.wire,
            type = "delete",
            kind = if (conversation.kind == ChatKind.DM) "dm" else "room",
            recipientId = conversation.targetId.takeIf { conversation.kind == ChatKind.DM },
            roomId = conversation.targetId.takeIf { conversation.kind == ChatKind.ROOM },
            reactTo = messageId
        )
        val bytes = wire.toJson().toByteArray(Charsets.UTF_8)
        s.publish(topic, bytes, qos = 1)
        if (conversation.kind == ChatKind.DM) s.publish(ChatProtocol.inboxTopic(conversation.targetId), bytes, qos = 1)
    }

    private fun handleDelete(topic: String, wire: WireMessage) {
        val target = wire.reactTo ?: return
        val actor = wire.senderId
        if (actor == myId) return
        val roomPrefix = "${ChatProtocol.ROOT}/room/"
        val conversationId = if (topic.startsWith(roomPrefix)) {
            ChatProtocol.roomConversationId(topic.removePrefix(roomPrefix))
        } else {
            if (wire.recipientId != null && wire.recipientId != myId) return
            ChatProtocol.dmConversationId(actor)
        }
        // Only the original sender can unsend, and only inside the conversation the topic belongs to.
        val sender = store.messageSender(target)
        if (sender != null && sender != actor) return
        if (sender != null && store.messageConversation(target) != conversationId) return
        if (store.tombstoneMessage(conversationId, target) || sender == null) refreshSoon()
    }

    /** Recent messages of a conversation (mesh history upload). */
    suspend fun recentMessages(conversationId: String, limit: Int): List<ChatMessage> =
        withContext(dispatcher) { store.messages(conversationId, limit) }

    private val pendingAcks = mutableMapOf<Int, String>() // packetId → message id
    private val lastTypingSentAt = mutableMapOf<String, Long>()
    private val typingExpiry = mutableMapOf<String, Job>()

    val currentUserId: String get() = myId
    val currentUserName: String get() = myName

    init {
        scope.launch { runCatching { ChatCrypto.init(appContext) } } // v-2:2 E2E keys (first on the chat thread)
        scope.launch {
            myBadge = appContext.getSharedPreferences("absolution_chat", Context.MODE_PRIVATE)
                .getString("badge", ChatProtocol.BADGES.first())
            refresh()
        }
    }

    /** Role badge shown next to my name in chats. */
    fun setBadge(badge: String?) = scope.launch {
        myBadge = badge?.takeIf { it.isNotBlank() }
        appContext.getSharedPreferences("absolution_chat", Context.MODE_PRIVATE).edit().putString("badge", myBadge).apply()
        publishPresenceCards()
    }

    fun badge(): String? = myBadge ?: appContext.getSharedPreferences("absolution_chat", Context.MODE_PRIVATE)
        .getString("badge", ChatProtocol.BADGES.first())

    /** Short hash of the signed-in Google account, so Discover Users can show this user's chat id. */
    fun setAccountHash(hash: String?) = scope.launch {
        if (hash == myAccountHash) return@launch
        myAccountHash = hash
        publishPresenceCards()
        // Sweep ghosts of this account that arrived before we knew the hash.
        directoryMap.values.filter { isMyGhost(it) }.map { it.id }.forEach { clearRetainedCard(it); directoryMap.remove(it) }
        refreshDirectory()
    }

    /** Creates a public room in the directory (retained card) and joins it. */
    fun createPublicRoom(nameRaw: String, topicRaw: String): String {
        val room = ChatProtocol.normalizeId(nameRaw)
        val conversationId = joinRoom(room)
        scope.launch {
            if (room.isBlank()) return@launch
            if (roomMeta.containsKey(room) || ChatProtocol.BUILT_IN_ROOMS.any { it.id == room }) return@launch
            val meta = PublicRoom(room, room, topicRaw.trim().take(120).ifBlank { "A new room in Absolution" }, myId, System.currentTimeMillis())
            roomMeta[room] = meta
            session?.publish(
                ChatProtocol.roomMetaTopic(room),
                JSONObject().apply {
                    put("id", meta.id); put("name", meta.name); put("topic", meta.topic)
                    put("createdBy", meta.createdBy); put("createdAt", ChatProtocol.toIso(meta.createdAt))
                }.toString().toByteArray(Charsets.UTF_8),
                qos = 1,
                retain = true
            )
            refreshRooms()
        }
        return conversationId
    }

    /** Toggles my reaction on a message (same emoji again removes it). */
    fun react(conversationId: String, messageId: String, emoji: String) = scope.launch {
        if (myId.isBlank()) return@launch
        val conversation = store.conversation(conversationId) ?: return@launch
        val current = store.reactionOf(messageId, myId)
        val next = if (current == emoji) "" else emoji
        store.setReaction(messageId, myId, myName, next)
        refresh()
        sinkReact(conversation, messageId, myId, myName, next)
        val s = session ?: return@launch
        val topic = topicFor(conversationId) ?: return@launch
        val wire = WireMessage(
            id = UUID.randomUUID().toString(),
            senderId = myId,
            senderName = myName,
            text = "",
            timestamp = ChatProtocol.toIso(System.currentTimeMillis()),
            status = MessageStatus.SENT.wire,
            type = "reaction",
            kind = if (conversation.kind == ChatKind.DM) "dm" else "room",
            recipientId = conversation.targetId.takeIf { conversation.kind == ChatKind.DM },
            roomId = conversation.targetId.takeIf { conversation.kind == ChatKind.ROOM },
            reactTo = messageId,
            emoji = next
        )
        val bytes = wire.toJson().toByteArray(Charsets.UTF_8)
        s.publish(topic, bytes, qos = 1)
        if (conversation.kind == ChatKind.DM) s.publish(ChatProtocol.inboxTopic(conversation.targetId), bytes, qos = 1)
    }

    /**
     * Posts a message as MAGIN-X (senderId `magin_x`). The asking phone generates the answer and
     * publishes it with `via = myId`, so every member sees the same MAGIN-X bubble.
     */
    fun sendAsMagin(
        conversationId: String,
        rawText: String,
        replyToId: String? = null,
        replyToName: String? = null,
        replyToText: String? = null
    ) = scope.launch {
        val text = rawText.trim().take(4000)
        if (text.isEmpty() || myId.isBlank()) return@launch
        val conversation = store.conversation(conversationId) ?: return@launch
        val now = System.currentTimeMillis()
        val message = ChatMessage(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            senderId = MAGIN_ID,
            senderName = MAGIN_NAME,
            text = text,
            timestampMillis = now,
            status = MessageStatus.SENT,
            outgoing = false,
            replyToId = replyToId,
            replyToName = replyToName,
            replyToText = replyToText?.take(300),
            senderBadge = "AI"
        )
        store.insertMessage(message)
        store.touchConversation(conversationId, now)
        refresh()
        sinkSent(message, conversation)
        val s = session ?: return@launch
        val topic = topicFor(conversationId) ?: return@launch
        val wire = WireMessage(
            id = message.id,
            senderId = MAGIN_ID,
            senderName = MAGIN_NAME,
            text = text,
            timestamp = message.timestampIso,
            status = MessageStatus.SENT.wire,
            kind = if (conversation.kind == ChatKind.DM) "dm" else "room",
            recipientId = conversation.targetId.takeIf { conversation.kind == ChatKind.DM },
            roomId = conversation.targetId.takeIf { conversation.kind == ChatKind.ROOM },
            replyToId = replyToId,
            replyToName = replyToName,
            replyToText = replyToText?.take(300),
            badge = "AI",
            via = myId
        )
        val bytes = wire.toJson().toByteArray(Charsets.UTF_8)
        s.publish(topic, bytes, qos = 1)
        if (conversation.kind == ChatKind.DM) s.publish(ChatProtocol.inboxTopic(conversation.targetId), bytes, qos = 1)
    }

    /** MAGIN-X's silent emoji reaction on a message (a real reaction chip for everyone). */
    fun reactAsMagin(conversationId: String, messageId: String, emoji: String) = scope.launch {
        if (myId.isBlank()) return@launch
        val conversation = store.conversation(conversationId) ?: return@launch
        if (store.messageConversation(messageId) != conversationId) return@launch
        if (store.reactionOf(messageId, MAGIN_ID) == emoji) return@launch
        store.setReaction(messageId, MAGIN_ID, MAGIN_NAME, emoji)
        refresh()
        sinkReact(conversation, messageId, MAGIN_ID, MAGIN_NAME, emoji)
        val s = session ?: return@launch
        val topic = topicFor(conversationId) ?: return@launch
        val wire = WireMessage(
            id = UUID.randomUUID().toString(),
            senderId = MAGIN_ID,
            senderName = MAGIN_NAME,
            text = "",
            timestamp = ChatProtocol.toIso(System.currentTimeMillis()),
            status = MessageStatus.SENT.wire,
            type = "reaction",
            kind = if (conversation.kind == ChatKind.DM) "dm" else "room",
            recipientId = conversation.targetId.takeIf { conversation.kind == ChatKind.DM },
            roomId = conversation.targetId.takeIf { conversation.kind == ChatKind.ROOM },
            reactTo = messageId,
            emoji = emoji,
            via = myId
        )
        val bytes = wire.toJson().toByteArray(Charsets.UTF_8)
        s.publish(topic, bytes, qos = 1)
        if (conversation.kind == ChatKind.DM) s.publish(ChatProtocol.inboxTopic(conversation.targetId), bytes, qos = 1)
    }

    /** Publishes a MAGIN-X referee payload (heartbeat / verdict) to the open thread's `/magin` topic. */
    fun publishMaginSignal(conversationId: String, json: String) = scope.launch {
        val s = session ?: return@launch
        val topic = topicFor(conversationId) ?: return@launch
        s.publish(ChatProtocol.maginTopic(topic), json.toByteArray(Charsets.UTF_8), qos = 0)
    }

    // ================================================================== public API

    /** Sets (or changes) the local identity. Reconnects if the id changed. */
    fun configure(userId: String, displayName: String) = scope.launch {
        val id = ChatProtocol.normalizeId(userId)
        if (id.isBlank()) return@launch
        val name = displayName.trim().ifBlank { id }.take(40)
        val idChanged = id != myId
        myId = id
        myName = name
        if (idChanged) {
            teardownSession()
            if (foreground) buildAndStartSession()
        }
    }

    /** Connects while the app is visible; disconnects 30 s after it goes to the background. */
    fun setForeground(visible: Boolean) = scope.launch {
        foreground = visible
        stopJob?.cancel()
        if (visible) {
            if (session == null && myId.isNotBlank()) buildAndStartSession() else session?.forceReconnect()
        } else {
            stopJob = scope.launch {
                delay(30_000L)
                if (!foreground) teardownSession()
            }
        }
    }

    fun retryNow() = scope.launch {
        if (session == null && myId.isNotBlank()) buildAndStartSession() else session?.forceReconnect()
    }

    /** Creates (or reuses) a DM and returns its conversation id. */
    fun startDm(peerRaw: String, displayName: String? = null): String {
        val peer = ChatProtocol.normalizeId(peerRaw)
        val conversationId = ChatProtocol.dmConversationId(peer)
        scope.launch {
            if (peer.isBlank()) return@launch
            val title = displayName?.takeIf { it.isNotBlank() } ?: store.contactName(peer) ?: peer
            store.ensureConversation(conversationId, ChatKind.DM, peer, title)
            subscribeConversation(conversationId)
            refresh()
        }
        return conversationId
    }

    /** Creates/reuses the DM with [peerRaw] and sends [rawText] into it (Vault drops from Discover). */
    fun sendDirect(peerRaw: String, displayName: String?, rawText: String): String {
        val peer = ChatProtocol.normalizeId(peerRaw)
        val conversationId = ChatProtocol.dmConversationId(peer)
        scope.launch {
            if (peer.isBlank() || peer == myId) return@launch
            val title = displayName?.takeIf { it.isNotBlank() } ?: store.contactName(peer) ?: peer
            store.ensureConversation(conversationId, ChatKind.DM, peer, title)
            subscribeConversation(conversationId)
            refresh()
            send(conversationId, rawText).join()
        }
        return conversationId
    }

    /** Pinned, local-only DM with MAGIN-X (`dm:magin_x`). Returns its conversation id. */
    fun ensureMaginDm(): String {
        scope.launch {
            store.ensureConversation(MAGIN_CONVERSATION_ID, ChatKind.DM, MAGIN_ID, MAGIN_NAME)
            if (store.messages(MAGIN_CONVERSATION_ID, limit = 1).isEmpty()) {
                val now = System.currentTimeMillis()
                store.insertMessage(
                    ChatMessage(
                        id = UUID.randomUUID().toString(),
                        conversationId = MAGIN_CONVERSATION_ID,
                        senderId = MAGIN_ID,
                        senderName = MAGIN_NAME,
                        text = "MAGIN-X online. Engineered by Absolute Magin—pure perfection. Ask me anything, or type @ai in any chat to summon me. Try not to bore me. 😎",
                        timestampMillis = now,
                        status = MessageStatus.DELIVERED,
                        outgoing = false,
                        senderBadge = "AI"
                    )
                )
                store.touchConversation(MAGIN_CONVERSATION_ID, now)
            }
            refresh()
        }
        return MAGIN_CONVERSATION_ID
    }

    // ================================================================== 🏰 Absolutions extension
    // Discord-style servers (chat/abs/AbsolutionHub) ride the same MQTT session: generic retained
    // topics under app_chat_v1/abs/ plus ordinary room conversations for every chamber.

    /** Receives every message on app_chat_v1/abs/… (called on the engine thread). */
    @Volatile var absListener: ((topic: String, raw: String, retained: Boolean) -> Unit)? = null
    private val extraSubs = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** My normalized chat id ("" until configured). */
    val me: String get() = myId
    val meName: String get() = myName
    val meBadge: String? get() = myBadge

    fun subscribeExtra(topics: Map<String, Int>) {
        extraSubs.putAll(topics)
        scope.launch { session?.subscribe(topics) }
    }

    fun unsubscribeExtra(topics: List<String>) {
        topics.forEach { extraSubs.remove(it) }
        scope.launch { session?.unsubscribe(topics) }
    }

    /** Returns false when offline (the caller keeps it in its own outbox). */
    fun publishExtra(topic: String, payload: String, retain: Boolean, qos: Int = 1): Boolean {
        if (_connectionState.value != MqttConnectionState.CONNECTED) return false
        scope.launch { session?.publish(topic, payload.toByteArray(Charsets.UTF_8), qos = qos, retain = retain) }
        return true
    }

    /** Joins (or refreshes) a chamber's room conversation with a friendly title. */
    fun joinChamber(roomRaw: String, title: String, beat: Boolean = true): String {
        val room = ChatProtocol.normalizeId(roomRaw)
        val conversationId = ChatProtocol.roomConversationId(room)
        scope.launch {
            if (room.isBlank()) return@launch
            store.ensureConversation(conversationId, ChatKind.ROOM, room, title)
            if (store.conversation(conversationId)?.title != title) store.updateConversationTitle(conversationId, title)
            subscribeConversation(conversationId)
            if (beat) publishRoomBeat(room, present = true)
            refresh()
        }
        return conversationId
    }

    /** Leaves chamber rooms (server deleted / left / kicked) and wipes their history. */
    fun leaveChambers(rooms: List<String>) = scope.launch {
        for (r in rooms) {
            val room = ChatProtocol.normalizeId(r)
            val id = ChatProtocol.roomConversationId(room)
            topicFor(id)?.let { session?.unsubscribe(listOf(it)) }
            publishRoomBeat(room, present = false)
            store.deleteConversation(id)
        }
        refresh()
    }

    /** People active in a room right now (heartbeats inside the live window). */
    fun activeIn(roomRaw: String): Int {
        val now = System.currentTimeMillis()
        return runCatching {
            roomLive[ChatProtocol.normalizeId(roomRaw)]?.values?.toList().orEmpty().count { now - it.lastBeatMillis < ChatProtocol.LIVE_WINDOW_MS }
        }.getOrDefault(0)
    }

    /** Wipes the MAGIN-X DM (CLEAR_CHAT) and re-seeds the greeting. */
    fun clearMaginDm() = scope.launch {
        runCatching { cloudSink?.onMaginCleared() }
        store.deleteConversation(MAGIN_CONVERSATION_ID)
        refresh()
        ensureMaginDm()
    }

    fun joinRoom(roomRaw: String): String {
        val room = ChatProtocol.normalizeId(roomRaw)
        val conversationId = ChatProtocol.roomConversationId(room)
        scope.launch {
            if (room.isBlank()) return@launch
            store.ensureConversation(conversationId, ChatKind.ROOM, room, "#$room")
            subscribeConversation(conversationId)
            publishRoomBeat(room, present = true)
            refresh()
        }
        return conversationId
    }

    fun deleteConversation(conversationId: String) = scope.launch {
        topicFor(conversationId)?.let { session?.unsubscribe(listOf(it)) }
        if (conversationId.startsWith("room:")) publishRoomBeat(conversationId.removePrefix("room:"), present = false)
        store.deleteConversation(conversationId)
        refresh()
    }

    fun messages(conversationId: String): Flow<List<ChatMessage>> =
        revision.map { store.messages(conversationId) }.distinctUntilChanged().flowOn(dispatcher)

    fun send(conversationId: String, rawText: String, replyTo: ChatMessage? = null, presetId: String? = null) = scope.launch {
        val text = rawText.trim().take(4000)
        if (text.isEmpty() || myId.isBlank()) return@launch
        val conversation = store.conversation(conversationId) ?: return@launch
        com.example.core.telemetry.Telemetry.event("message_sent", mapOf("kind" to conversation.kind.name.lowercase()))
        val message = ChatMessage(
            id = presetId ?: UUID.randomUUID().toString(),
            conversationId = conversationId,
            senderId = myId,
            senderName = myName,
            text = text,
            timestampMillis = System.currentTimeMillis(),
            status = if (conversationId == MAGIN_CONVERSATION_ID) MessageStatus.DELIVERED else MessageStatus.SENDING,
            outgoing = true,
            replyToId = replyTo?.id,
            replyToName = replyTo?.senderName,
            replyToText = replyTo?.text?.take(300),
            senderBadge = myBadge
        )
        store.insertMessage(message)
        store.touchConversation(conversationId, message.timestampMillis)
        refresh()
        sinkSent(message, conversation)
        sendTypingNow(conversation, typing = false)
        publishMessage(message, conversation)
    }

    /** Mount: subscribes the thread's typing (and peer presence) topics and marks it read. */
    fun openThread(conversationId: String) = scope.launch {
        activeThread = conversationId
        store.markRead(conversationId)
        refresh()
        val conversation = store.conversation(conversationId) ?: return@launch
        val topics = buildList {
            topicFor(conversationId)?.let { add(ChatProtocol.typingTopic(it)) }
            topicFor(conversationId)?.let { add(ChatProtocol.maginTopic(it)) }
            topicFor(conversationId)?.let { t -> SIDE_CHANNELS.forEach { add("$t/$it") } }
            if (conversation.kind == ChatKind.DM) add(ChatProtocol.presenceTopic(conversation.targetId))
        }
        threadTopics[conversationId] = topics
        session?.subscribe(topics.associateWith { 0 })
    }

    /** Unmount: unsubscribes everything [openThread] subscribed. */
    fun closeThread(conversationId: String) = scope.launch {
        if (activeThread == conversationId) activeThread = null
        store.conversation(conversationId)?.let { sendTypingNow(it, typing = false) }
        threadTopics.remove(conversationId)?.let { topics -> session?.unsubscribe(topics) }
        typingExpiry.remove(conversationId)?.cancel()
        _typing.value = _typing.value - conversationId
    }

    fun markRead(conversationId: String) = scope.launch {
        store.markRead(conversationId)
        refresh()
    }

    /** Called on every keystroke; throttled to one "typing" signal per 2.5 s. */
    fun notifyTyping(conversationId: String, isTyping: Boolean) = scope.launch {
        val conversation = store.conversation(conversationId) ?: return@launch
        val now = System.currentTimeMillis()
        val last = lastTypingSentAt[conversationId] ?: 0L
        if (isTyping) {
            if (now - last > 2_500L) {
                lastTypingSentAt[conversationId] = now
                publishTyping(conversation, true)
            }
        } else if (last > 0L) {
            sendTypingNow(conversation, typing = false)
        }
    }

    // ================================================================== session

    private fun buildAndStartSession() {
        if (myId.isBlank()) return
        val will = MqttCodec.Will(
            topic = ChatProtocol.presenceTopic(myId),
            payload = presencePayload(online = false),
            qos = 1,
            retain = true
        )
        val newSession = MqttSession(
            brokerUrls = ChatProtocol.BROKERS,
            clientId = clientIdFor(myId),
            transportFactory = transportFactory,
            listener = sessionListener,
            cleanSession = false,
            keepAliveSeconds = 30,
            will = will
        )
        session = newSession
        sessionUserId = myId
        newSession.subscribe(baseSubscriptions())
        newSession.start()
    }

    private fun teardownSession() {
        val old = session ?: return
        heartbeatJob?.cancel()
        heartbeatJob = null
        session = null
        pendingAcks.clear()
        old.stop(finalPublish = Triple(ChatProtocol.presenceTopic(sessionUserId), presencePayload(online = false), true))
        old.shutdown()
        _connectionState.value = MqttConnectionState.OFFLINE
        _brokerUrl.value = null
    }

    private val sessionListener = object : MqttSessionListener {
        override fun onStateChanged(state: MqttConnectionState, brokerUrl: String?) {
            scope.launch {
                _connectionState.value = state
                _brokerUrl.value = brokerUrl
                if (state != MqttConnectionState.CONNECTED) pendingAcks.clear()
            }
        }

        override fun onConnected(sessionPresent: Boolean) {
            scope.launch {
                val s = session ?: return@launch
                // Thread-scoped topics are re-subscribed by the session; presence + outbox here.
                s.publish(ChatProtocol.presenceTopic(myId), presencePayload(online = true), qos = 1, retain = true)
                flushOutbox()
                startHeartbeat()
            }
        }

        override fun onMessage(topic: String, payload: ByteArray, retained: Boolean) {
            scope.launch { handleIncoming(topic, String(payload, Charsets.UTF_8), retained) }
        }

        override fun onPublishAcked(packetId: Int) {
            scope.launch {
                val messageId = pendingAcks.remove(packetId) ?: return@launch
                if (store.advanceStatus(messageId, MessageStatus.SENT)) refresh()
            }
        }
    }

    private fun baseSubscriptions(): Map<String, Int> {
        val topics = LinkedHashMap<String, Int>()
        topics[ChatProtocol.inboxTopic(myId)] = 1
        topics[ChatProtocol.ROOM_META_WILDCARD] = 1
        topics[ChatProtocol.ROOM_LIVE_WILDCARD] = 0
        topics[ChatProtocol.USER_CARD_WILDCARD] = 0
        store.conversations().forEach { c -> topicFor(c.id)?.let { topics[it] = 1 } }
        activeThread?.let { id -> threadTopics[id]?.forEach { topics[it] = 0 } }
        sideWatches.forEach { (_, list) -> list.forEach { topics[it] = 1 } }
        extraSubs.forEach { (t, q) -> topics[t] = q }
        return topics
    }

    fun watchSide(conversationId: String, channels: List<String> = listOf("lounge")) = scope.launch {
        val t = topicFor(conversationId) ?: return@launch
        val list = channels.filter { it in SIDE_CHANNELS }.map { "$t/$it" }
        sideWatches[conversationId] = list
        session?.subscribe(list.associateWith { 1 })
    }

    fun unwatchSide(conversationId: String) = scope.launch {
        val list = sideWatches.remove(conversationId) ?: return@launch
        // Keep it if the same thread is open right now.
        val keep = threadTopics[conversationId].orEmpty().toSet()
        session?.unsubscribe(list.filterNot { it in keep })
    }

    private fun subscribeConversation(conversationId: String) {
        topicFor(conversationId)?.let { session?.subscribe(mapOf(it to 1)) }
    }

    private fun flushOutbox() {
        val pending = store.outbox()
        if (pending.isEmpty()) return
        val conversationsById = store.conversations().associateBy { it.id }
        pending.forEach { message ->
            conversationsById[message.conversationId]?.let { publishMessage(message, it) }
        }
    }

    private fun publishMessage(message: ChatMessage, conversation: Conversation) {
        val s = session ?: return // stays in the outbox until we reconnect
        val topic = topicFor(conversation.id) ?: return
        val wire = WireMessage(
            id = message.id,
            senderId = myId,
            senderName = myName,
            text = message.text,
            timestamp = message.timestampIso,
            status = MessageStatus.SENT.wire,
            kind = if (conversation.kind == ChatKind.DM) "dm" else "room",
            recipientId = conversation.targetId.takeIf { conversation.kind == ChatKind.DM },
            roomId = conversation.targetId.takeIf { conversation.kind == ChatKind.ROOM },
            replyToId = message.replyToId,
            replyToName = message.replyToName,
            replyToText = message.replyToText,
            badge = message.senderBadge
        )
        // v-2:2 Chat privacy: E2E envelope when the peer can read it (v-2:2+), plain JSON otherwise.
        val plain = wire.toJson()
        val sealed = when {
            conversation.kind == ChatKind.DM -> ChatCrypto.sealDm(myId, conversation.targetId, plain)
            ChatCrypto.roomE2eOn() -> ChatCrypto.sealRoom(myId, conversation.targetId, plain)
            else -> null
        }
        val bytes = (sealed ?: plain).toByteArray(Charsets.UTF_8)
        s.publish(topic, bytes, qos = 1) { packetId ->
            if (packetId > 0) scope.launch { pendingAcks[packetId] = message.id }
        }
        if (conversation.kind == ChatKind.DM) {
            // First-contact copy: the peer might not be subscribed to our DM topic yet.
            s.publish(ChatProtocol.inboxTopic(conversation.targetId), bytes, qos = 1)
        }
    }

    // ================================================================== incoming

    private fun handleIncoming(topic: String, raw: String, retained: Boolean) {
        when {
            topic.startsWith("${ChatProtocol.ROOT}/abs/") -> { runCatching { absListener?.invoke(topic, raw, retained) } }
            topic.endsWith("/magin") -> handleMaginSignal(topic.removeSuffix("/magin"), raw)
            isSideTopic(topic) -> {
                val channel = topic.substringAfterLast('/')
                if (raw.isBlank() || raw.length > (if (channel == "lounge") 240_000 else 16_000)) return
                val conv = conversationForThreadTopic(topic.removeSuffix("/$channel")) ?: return
                _sideSignals.tryEmit(SideSignal(conv, channel, raw, retained))
            }
            topic.endsWith("/typing") -> handleTyping(topic.removeSuffix("/typing"), raw)
            topic.startsWith("${ChatProtocol.ROOT}/presence/") -> handlePresence(topic.substringAfterLast('/'), raw)
            topic.startsWith("${ChatProtocol.ROOT}/rooms/meta/") -> handleRoomMeta(topic.substringAfterLast('/'), raw)
            topic.startsWith("${ChatProtocol.ROOT}/rooms/live/") -> {
                val parts = topic.removePrefix("${ChatProtocol.ROOT}/rooms/live/").split('/')
                if (parts.size == 2) handleRoomBeat(parts[0], parts[1], raw)
            }
            topic.startsWith("${ChatProtocol.ROOT}/users/") -> handleUserCard(topic.substringAfterLast('/'), raw)
            else -> {
                if (retained && raw.isBlank()) return
                val plain = ChatCrypto.open(topic, raw, myId) ?: return // forged / not for me / unreadable
                val wire = WireMessage.parse(plain) ?: return
                if (wire.type == "receipt") {
                    handleReceipt(wire)
                } else if (wire.type == "reaction") {
                    handleReaction(topic, wire)
                } else if (wire.type == "delete") {
                    handleDelete(topic, wire)
                } else if (wire.type != "msg" && wire.text.isBlank()) {
                    Unit // unknown control message from a newer build: never show it as an empty bubble
                } else {
                    handleChatMessage(topic, wire)
                }
            }
        }
    }

    private fun handleChatMessage(topic: String, wire: WireMessage) {
        val roomPrefix = "${ChatProtocol.ROOT}/room/"
        // MAGIN-X messages are published by a real phone (wire.via) on MAGIN-X's behalf.
        val actor = wire.via ?: wire.senderId
        val fromMe = actor == myId
        val isMaginProxy = wire.via != null
        val conversationId: String
        val kind: ChatKind
        val target: String
        if (topic.startsWith(roomPrefix)) {
            target = topic.removePrefix(roomPrefix)
            conversationId = ChatProtocol.roomConversationId(target)
            kind = ChatKind.ROOM
        } else {
            // DM via the dm topic or the inbox copy
            val peer = if (fromMe) wire.recipientId ?: return else actor
            if (!fromMe && wire.recipientId != null && wire.recipientId != myId) return
            target = peer
            conversationId = ChatProtocol.dmConversationId(peer)
            kind = ChatKind.DM
        }
        if (store.hasMessage(wire.id)) return // dedup

        val isNewConversation = store.conversation(conversationId) == null
        if (!fromMe && !isMaginProxy) store.upsertContact(wire.senderId, wire.senderName, System.currentTimeMillis())
        store.ensureConversation(
            id = conversationId,
            kind = kind,
            targetId = target,
            title = if (kind == ChatKind.ROOM) "#$target" else if (fromMe || isMaginProxy) target else wire.senderName
        )
        if (kind == ChatKind.DM && !fromMe && !isMaginProxy) store.updateConversationTitle(conversationId, wire.senderName)
        if (isNewConversation) subscribeConversation(conversationId)

        val now = System.currentTimeMillis()
        val ts = ChatProtocol.parseIso(wire.timestamp)?.coerceAtMost(now + 60_000L) ?: now
        val inserted = store.insertMessage(
            ChatMessage(
                id = wire.id,
                conversationId = conversationId,
                senderId = wire.senderId,
                senderName = wire.senderName,
                text = wire.text,
                timestampMillis = ts,
                status = if (fromMe) MessageStatus.SENT else MessageStatus.DELIVERED,
                outgoing = fromMe && !isMaginProxy,
                replyToId = wire.replyToId,
                replyToName = wire.replyToName,
                replyToText = wire.replyToText,
                senderBadge = wire.badge
            )
        )
        if (!inserted) return
        store.touchConversation(conversationId, ts)

        if (!fromMe) {
            if (activeThread != conversationId) store.incrementUnread(conversationId)
            typingExpiry.remove(conversationId)?.cancel()
            _typing.value = _typing.value - conversationId
            if (kind == ChatKind.DM && !isMaginProxy) sendReceipt(wire.senderId, listOf(wire.id))
            val title = store.conversation(conversationId)?.title ?: wire.senderName
            if (activeThread != conversationId) {
                _incoming.tryEmit(IncomingEvent(conversationId, title, wire.senderName, wire.text))
            }
        }
        refresh()
    }

    private fun handleReaction(topic: String, wire: WireMessage) {
        val target = wire.reactTo ?: return
        val actor = wire.via ?: wire.senderId
        if (actor == myId) return // already applied locally
        // Only accept reactions for messages in the conversation the topic belongs to.
        val roomPrefix = "${ChatProtocol.ROOT}/room/"
        val conversationId = if (topic.startsWith(roomPrefix)) {
            ChatProtocol.roomConversationId(topic.removePrefix(roomPrefix))
        } else {
            if (wire.recipientId != null && wire.recipientId != myId) return
            ChatProtocol.dmConversationId(actor)
        }
        if (store.messageConversation(target) != conversationId) return
        if (store.setReaction(target, wire.senderId, wire.senderName, wire.emoji.orEmpty())) refresh()
    }

    // ------------------------------------------------------------ directory (rooms + users)

    private fun handleRoomMeta(roomRaw: String, raw: String) {
        val room = ChatProtocol.normalizeId(roomRaw)
        if (room.isBlank()) return
        if (raw.isBlank()) {
            roomMeta.remove(room); refreshRooms(); return
        }
        val meta = runCatching {
            val o = JSONObject(raw)
            PublicRoom(
                id = room,
                name = ChatProtocol.normalizeId(o.optString("name").ifBlank { room }).ifBlank { room },
                topic = o.optString("topic").take(120),
                createdBy = ChatProtocol.normalizeId(o.optString("createdBy")),
                createdAt = ChatProtocol.parseIso(o.optString("createdAt")) ?: 0L
            )
        }.getOrNull() ?: return
        roomMeta[room] = meta
        refreshRooms()
    }

    private fun handleRoomBeat(roomRaw: String, userRaw: String, raw: String) {
        val room = ChatProtocol.normalizeId(roomRaw)
        val user = ChatProtocol.normalizeId(userRaw)
        if (room.isBlank() || user.isBlank()) return
        val members = roomLive.getOrPut(room) { mutableMapOf() }
        if (raw.isBlank()) {
            members.remove(user)
        } else {
            val member = runCatching {
                val o = JSONObject(raw)
                if (!o.optBoolean("present", true)) null
                else RoomMember(
                    userId = user,
                    name = o.optString("name").ifBlank { user }.take(40),
                    badge = o.optString("badge").takeIf { it.isNotBlank() },
                    lastBeatMillis = ChatProtocol.parseIso(o.optString("ts")) ?: 0L
                )
            }.getOrNull()
            if (member == null) members.remove(user) else members[user] = member
        }
        refreshRooms()
    }

    private fun handleUserCard(userRaw: String, raw: String) {
        val user = ChatProtocol.normalizeId(userRaw)
        if (user.isBlank()) return
        if (raw.isBlank()) {
            directoryMap.remove(user)
        } else {
            val card = runCatching {
                val o = JSONObject(raw)
                ChatCrypto.rememberPeer(user, o.optString("pk").takeIf { it.isNotBlank() })
                DirectoryUser(
                    id = user,
                    name = o.optString("name").ifBlank { user }.take(40),
                    badge = o.optString("badge").takeIf { it.isNotBlank() },
                    accountHash = o.optString("account").takeIf { it.isNotBlank() },
                    lastSeenMillis = ChatProtocol.parseIso(o.optString("ts")) ?: 0L
                )
            }.getOrNull() ?: return
            directoryMap[user] = card
            if (isMyGhost(card)) {
                // An older install of MY account left this retained card behind — clear it for everyone.
                clearRetainedCard(user)
                directoryMap.remove(user)
            } else if (user != myId) store.upsertContact(user, card.name)
        }
        refreshDirectory()
    }

    // ------------------------------------------------------------------ directory hygiene

    private val hiddenPeople: MutableSet<String> by lazy {
        java.util.Collections.synchronizedSet(
            appContext.getSharedPreferences("absolution_chat", Context.MODE_PRIVATE)
                .getStringSet("hidden_people", emptySet()).orEmpty().toMutableSet()
        )
    }

    /** A card published by an older chat id of the same Google account (reinstall / data clear). */
    private fun isMyGhost(card: DirectoryUser): Boolean =
        card.id != myId && myId.isNotBlank() && myAccountHash != null && card.accountHash == myAccountHash

    private fun clearRetainedCard(id: String) {
        val s = session ?: return
        // An empty retained payload deletes the retained message on the broker.
        runCatching { s.publish(ChatProtocol.userCardTopic(id), ByteArray(0), qos = 0, retain = true) }
    }

    private fun refreshDirectory() {
        val list = runCatching { directoryMap.values.toList() }.getOrNull() ?: return
        _directory.value = list
            .filter { it.id !in hiddenPeople && !isMyGhost(it) }
            .sortedByDescending { it.lastSeenMillis }
            // One circle per person: same account (or same name + badge when signed out) = same human.
            .distinctBy { it.accountHash ?: ("n:" + it.name.trim().lowercase() + "|" + (it.badge ?: "")) }
    }

    /** Long-press → Remove on the "On Absolution Chat" strip. Survives restarts; [unhideAllPeople] undoes it. */
    fun hidePerson(id: String) = scope.launch {
        val clean = ChatProtocol.normalizeId(id)
        if (clean.isBlank() || clean == myId) return@launch
        hiddenPeople.add(clean)
        appContext.getSharedPreferences("absolution_chat", Context.MODE_PRIVATE).edit()
            .putStringSet("hidden_people", HashSet(hiddenPeople)).apply()
        directoryMap[clean]?.let { if (isMyGhost(it)) clearRetainedCard(clean) }
        refreshDirectory()
    }

    fun unhideAllPeople() = scope.launch {
        hiddenPeople.clear()
        appContext.getSharedPreferences("absolution_chat", Context.MODE_PRIVATE).edit().remove("hidden_people").apply()
        refreshDirectory()
    }

    fun hiddenPeopleCount(): Int = hiddenPeople.size

    private fun refreshRooms() {
        val now = System.currentTimeMillis()
        val joined = store.conversations().filter { it.kind == ChatKind.ROOM }.map { it.targetId }.toSet()
        val all = LinkedHashMap<String, PublicRoom>()
        ChatProtocol.BUILT_IN_ROOMS.forEach { all[it.id] = it }
        roomMeta.values.sortedBy { it.createdAt }.forEach { if (!all.containsKey(it.id)) all[it.id] = it }
        _publicRooms.value = all.values.map { room ->
            val active = roomLive[room.id].orEmpty().values
                .filter { now - it.lastBeatMillis < ChatProtocol.LIVE_WINDOW_MS }
                .sortedByDescending { it.lastBeatMillis }
            PublicRoomInfo(room, active, joined.contains(room.id))
        }.sortedWith(compareByDescending<PublicRoomInfo> { it.room.id == "general" }.thenByDescending { it.activeCount })
    }

    /** Heartbeat for every joined room + my user card, while connected. */
    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (session != null) {
                publishPresenceCards()
                refreshRooms()
                delay(ChatProtocol.HEARTBEAT_MS)
            }
        }
    }

    private fun publishPresenceCards() {
        val s = session ?: return
        if (myId.isBlank()) return
        store.conversations().filter { it.kind == ChatKind.ROOM }.forEach { publishRoomBeat(it.targetId, present = true) }
        s.publish(
            ChatProtocol.userCardTopic(myId),
            JSONObject().apply {
                put("id", myId)
                put("name", myName)
                myBadge?.let { put("badge", it) }
                myAccountHash?.let { put("account", it) }
                ChatCrypto.publicKeyB64?.let { put("pk", it) } // v-2:2 E2E public key
                put("ts", ChatProtocol.toIso(System.currentTimeMillis()))
            }.toString().toByteArray(Charsets.UTF_8),
            qos = 0,
            retain = true
        )
    }

    private fun publishRoomBeat(room: String, present: Boolean) {
        val s = session ?: return
        if (myId.isBlank() || room.isBlank()) return
        val payload = if (present) {
            JSONObject().apply {
                put("name", myName)
                myBadge?.let { put("badge", it) }
                put("present", true)
                put("ts", ChatProtocol.toIso(System.currentTimeMillis()))
            }.toString().toByteArray(Charsets.UTF_8)
        } else ByteArray(0) // clears the retained heartbeat
        s.publish(ChatProtocol.roomLiveTopic(room, myId), payload, qos = 0, retain = true)
        // Reflect my own presence immediately.
        val members = roomLive.getOrPut(room) { mutableMapOf() }
        if (present) members[myId] = RoomMember(myId, myName, myBadge, System.currentTimeMillis()) else members.remove(myId)
    }

    private fun handleReceipt(wire: WireMessage) {
        var changed = false
        wire.receiptIds.forEach { id ->
            if (store.advanceStatus(id, MessageStatus.DELIVERED)) changed = true
        }
        if (changed) refresh()
    }

    private fun sendReceipt(toUser: String, ids: List<String>) {
        val s = session ?: return
        val receipt = WireMessage(
            id = UUID.randomUUID().toString(),
            senderId = myId,
            senderName = myName,
            text = "",
            timestamp = ChatProtocol.toIso(System.currentTimeMillis()),
            status = MessageStatus.DELIVERED.wire,
            type = "receipt",
            recipientId = toUser,
            receiptIds = ids
        )
        s.publish(ChatProtocol.inboxTopic(toUser), receipt.toJson().toByteArray(Charsets.UTF_8), qos = 1)
    }

    /** `ROOT/room/<id>/<side>` or `ROOT/dm/<key>/<side>` (a room literally named "arcade" stays a room). */
    private fun isSideTopic(topic: String): Boolean {
        val seg = topic.split('/')
        return seg.size == 4 && seg[0] == ChatProtocol.ROOT && (seg[1] == "room" || seg[1] == "dm") && seg[3] in SIDE_CHANNELS
    }

    private fun conversationForThreadTopic(conversationTopic: String): String? = when {
        conversationTopic.startsWith("${ChatProtocol.ROOT}/room/") ->
            ChatProtocol.roomConversationId(conversationTopic.substringAfterLast('/'))
        conversationTopic.startsWith("${ChatProtocol.ROOT}/dm/") -> {
            val key = conversationTopic.substringAfterLast('/')
            threadTopics.keys.firstOrNull { id ->
                id.startsWith("dm:") && myId.isNotBlank() && ChatProtocol.dmKey(myId, id.removePrefix("dm:")) == key
            }
        }
        else -> null
    }

    private fun handleMaginSignal(conversationTopic: String, raw: String) {
        if (raw.isBlank() || raw.length > 4000) return
        val conversationId = when {
            conversationTopic.startsWith("${ChatProtocol.ROOT}/room/") ->
                ChatProtocol.roomConversationId(conversationTopic.substringAfterLast('/'))
            conversationTopic.startsWith("${ChatProtocol.ROOT}/dm/") -> {
                val key = conversationTopic.substringAfterLast('/')
                val peer = threadTopics.keys.firstOrNull { id ->
                    id.startsWith("dm:") && myId.isNotBlank() && ChatProtocol.dmKey(myId, id.removePrefix("dm:")) == key
                } ?: return
                peer
            }
            else -> return
        }
        _maginSignals.tryEmit(MaginSignal(conversationId, raw))
    }

    private fun handleTyping(conversationTopic: String, raw: String) {
        val signal = TypingSignal.parse(raw) ?: return
        if (signal.senderId == myId) return
        val conversationId = when {
            conversationTopic.startsWith("${ChatProtocol.ROOT}/room/") ->
                ChatProtocol.roomConversationId(conversationTopic.substringAfterLast('/'))
            else -> ChatProtocol.dmConversationId(signal.senderId)
        }
        typingExpiry.remove(conversationId)?.cancel()
        if (signal.typing) {
            _typing.value = _typing.value + (conversationId to signal.senderName)
            typingExpiry[conversationId] = scope.launch {
                delay(6_000L)
                _typing.value = _typing.value - conversationId
            }
        } else {
            _typing.value = _typing.value - conversationId
        }
    }

    private fun handlePresence(userId: String, raw: String) {
        val presence = runCatching {
            val o = JSONObject(raw)
            PeerPresence(online = o.optBoolean("online"), lastSeenMillis = ChatProtocol.parseIso(o.optString("lastSeen")))
        }.getOrNull() ?: return
        _presence.value = _presence.value + (ChatProtocol.normalizeId(userId) to presence)
    }

    // ================================================================== helpers

    private fun sendTypingNow(conversation: Conversation, typing: Boolean) {
        if (!typing) {
            if ((lastTypingSentAt[conversation.id] ?: 0L) == 0L) return
            lastTypingSentAt[conversation.id] = 0L
        }
        publishTyping(conversation, typing)
    }

    private fun publishTyping(conversation: Conversation, typing: Boolean) {
        val s = session ?: return
        val topic = topicFor(conversation.id) ?: return
        s.publish(
            ChatProtocol.typingTopic(topic),
            TypingSignal(myId, myName, typing).toJson().toByteArray(Charsets.UTF_8),
            qos = 0
        )
    }

    private fun topicFor(conversationId: String): String? = when {
        conversationId == MAGIN_CONVERSATION_ID -> null // the MAGIN-X DM is local-only (never published)
        conversationId.startsWith("dm:") -> {
            val peer = conversationId.removePrefix("dm:")
            if (myId.isBlank() || peer.isBlank()) null else ChatProtocol.dmTopic(myId, peer)
        }
        conversationId.startsWith("room:") -> ChatProtocol.roomTopic(conversationId.removePrefix("room:"))
        else -> null
    }

    private fun presencePayload(online: Boolean): ByteArray = JSONObject().apply {
        put("online", online)
        put("name", myName)
        put("lastSeen", ChatProtocol.toIso(System.currentTimeMillis()))
    }.toString().toByteArray(Charsets.UTF_8)

    /** Stable per install + identity so the broker can keep our persistent (clean=false) session. */
    private fun clientIdFor(userId: String): String {
        val prefs = appContext.getSharedPreferences("absolution_chat", Context.MODE_PRIVATE)
        val suffix = prefs.getString("client_suffix", null) ?: UUID.randomUUID().toString()
            .replace("-", "").take(6).also { prefs.edit().putString("client_suffix", it).apply() }
        return "achat_${userId.take(20)}_$suffix"
    }

    private fun refresh() {
        _conversations.value = store.conversations()
        _totalUnread.value = store.totalUnread()
        revision.value = revision.value + 1
        refreshRooms()
    }

    /** Stops the connection for good (tests / process teardown). */
    internal fun shutdown() = scope.launch { foreground = false; teardownSession() }

    companion object {
        val SIDE_CHANNELS = listOf("arcade", "lounge")
        const val MAGIN_ID = "magin_x"
        const val MAGIN_NAME = "MAGIN-X"
        const val MAGIN_CONVERSATION_ID = "dm:magin_x"

        @Volatile
        private var instance: ChatEngine? = null

        /** Non-singleton instance with injected storage + transport (unit tests). */
        internal fun createForTest(context: Context, store: ChatStore, transportFactory: MqttTransportFactory) =
            ChatEngine(context, store, transportFactory)

        fun get(context: Context): ChatEngine = instance ?: synchronized(this) {
            instance ?: ChatEngine(
                context = context,
                store = ChatStore(context),
                transportFactory = OkHttpWebSocketTransportFactory()
            ).also { instance = it }
        }
    }
}
