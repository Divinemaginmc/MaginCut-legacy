package com.example.chat

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ChatProtocol {
    const val ROOT = "app_chat_v1"
    const val PRIMARY_BROKER = "wss://broker.emqx.io:8084/mqtt"
    const val FALLBACK_BROKER = "wss://test.mosquitto.org:8081"
    val BROKERS = listOf(PRIMARY_BROKER, FALLBACK_BROKER)

    /** Lowercase, topic-safe id (no MQTT wildcards or separators). */
    fun normalizeId(raw: String): String =
        raw.trim().removePrefix("@").lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), "_")
            .replace(Regex("[^a-z0-9_.-]"), "")
            .take(40)

    /** Deterministic DM key: both ids sorted alphabetically and joined, e.g. "alice_bob". */
    fun dmKey(a: String, b: String): String = listOf(normalizeId(a), normalizeId(b)).sorted().joinToString("_")

    fun dmTopic(a: String, b: String): String = "$ROOT/dm/${dmKey(a, b)}"
    fun roomTopic(roomId: String): String = "$ROOT/room/${normalizeId(roomId)}"
    fun inboxTopic(userId: String): String = "$ROOT/inbox/${normalizeId(userId)}"
    fun presenceTopic(userId: String): String = "$ROOT/presence/${normalizeId(userId)}"
    fun typingTopic(conversationTopic: String): String = "$conversationTopic/typing"
    /** MAGIN-X live-referee signals (referee heartbeats + verdict FX), QoS 0, only while a thread is open. */
    fun maginTopic(conversationTopic: String): String = "$conversationTopic/magin"

    /** Public room directory: retained room cards (name, topic, creator). */
    fun roomMetaTopic(roomId: String): String = "$ROOT/rooms/meta/${normalizeId(roomId)}"
    const val ROOM_META_WILDCARD = "$ROOT/rooms/meta/+"
    /** Retained per-member heartbeat while someone is in a room (active user counts). */
    fun roomLiveTopic(roomId: String, userId: String): String = "$ROOT/rooms/live/${normalizeId(roomId)}/${normalizeId(userId)}"
    const val ROOM_LIVE_WILDCARD = "$ROOT/rooms/live/+/+"
    /** Retained user card (chat id, name, badge, hashed account id) for New Chat + Discover Users. */
    fun userCardTopic(userId: String): String = "$ROOT/users/${normalizeId(userId)}"
    const val USER_CARD_WILDCARD = "$ROOT/users/+"

    /** A room member counts as active if their heartbeat is newer than this. */
    const val LIVE_WINDOW_MS = 3 * 60_000L
    const val HEARTBEAT_MS = 60_000L

    /** Rooms everyone sees in the Public Rooms directory, even before anyone creates one. */
    val BUILT_IN_ROOMS = listOf(
        PublicRoom("general", "general", "Hang out with everyone in Absolution 👋", "system", 0L, builtIn = true),
        PublicRoom("anime", "anime", "Anime talk, recs & hot takes 🌸", "system", 0L, builtIn = true),
        PublicRoom("gaming", "gaming", "Squad up · Fortnite, FIFA & more 🎮", "system", 0L, builtIn = true),
        PublicRoom("memes", "memes", "Post your best memes 😂", "system", 0L, builtIn = true)
    )

    /** Role badges users can wear next to their name. */
    val BADGES = listOf("Shinobi", "Gamer", "Otaku", "Creator", "Builder", "Legend", "Sculk")

    fun dmConversationId(peerId: String): String = "dm:${normalizeId(peerId)}"
    fun roomConversationId(roomId: String): String = "room:${normalizeId(roomId)}"

    private val isoFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }
    private val isoFormatNoMillis = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    fun toIso(millis: Long): String = isoFormat.get()!!.format(Date(millis))

    fun parseIso(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        return runCatching { isoFormat.get()!!.parse(value)?.time }.getOrNull()
            ?: runCatching { isoFormatNoMillis.get()!!.parse(value)?.time }.getOrNull()
    }
}

enum class ChatKind { DM, ROOM }

enum class MessageStatus(val wire: String) {
    SENDING("sending"), SENT("sent"), DELIVERED("delivered");

    companion object {
        fun fromWire(value: String?): MessageStatus = entries.firstOrNull { it.wire == value } ?: SENT
    }
}

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val timestampMillis: Long,
    val status: MessageStatus,
    val outgoing: Boolean,
    val replyToId: String? = null,
    val replyToName: String? = null,
    val replyToText: String? = null,
    val senderBadge: String? = null,
    val reactions: List<MessageReaction> = emptyList()
) {
    val timestampIso: String get() = ChatProtocol.toIso(timestampMillis)
}

data class Conversation(
    val id: String,
    val kind: ChatKind,
    /** Peer user id for DMs, room id for rooms. */
    val targetId: String,
    val title: String,
    val lastText: String,
    val lastSenderName: String,
    val lastTimestampMillis: Long,
    val lastOutgoing: Boolean,
    val lastStatus: MessageStatus?,
    val unread: Int
)

data class MessageReaction(val userId: String, val userName: String, val emoji: String)

/** A room in the Public Rooms directory. */
data class PublicRoom(
    val id: String,
    val name: String,
    val topic: String,
    val createdBy: String,
    val createdAt: Long,
    val builtIn: Boolean = false
)

data class RoomMember(val userId: String, val name: String, val badge: String?, val lastBeatMillis: Long)

/** Directory entry: the room plus who's active in it right now. */
data class PublicRoomInfo(
    val room: PublicRoom,
    val activeMembers: List<RoomMember>,
    val joined: Boolean
) {
    val activeCount: Int get() = activeMembers.size
}

/** Someone who has used chat (from their retained user card). */
data class DirectoryUser(
    val id: String,
    val name: String,
    val badge: String?,
    /** Short hash of their Google account uid, used to match Discover Users profiles to chat ids. */
    val accountHash: String?,
    val lastSeenMillis: Long
)

/** The JSON message payload exchanged over MQTT. */
data class WireMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val timestamp: String,
    val status: String,
    /** "msg" for chat messages, "receipt" for delivery receipts. */
    val type: String = "msg",
    val kind: String = "dm",
    val recipientId: String? = null,
    val roomId: String? = null,
    val receiptIds: List<String> = emptyList(),
    val replyToId: String? = null,
    val replyToName: String? = null,
    val replyToText: String? = null,
    val badge: String? = null,
    /** For type="reaction": the message being reacted to, and the emoji ("" removes). */
    val reactTo: String? = null,
    val emoji: String? = null,
    /** Set when a phone publishes on behalf of MAGIN-X (senderId = magin_x): the real publisher's id. */
    val via: String? = null
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id)
        put("senderId", senderId)
        put("senderName", senderName)
        put("text", text)
        put("timestamp", timestamp)
        put("status", status)
        put("type", type)
        put("kind", kind)
        recipientId?.let { put("recipientId", it) }
        roomId?.let { put("roomId", it) }
        if (receiptIds.isNotEmpty()) put("receiptIds", JSONArray(receiptIds))
        replyToId?.let { put("replyToId", it) }
        replyToName?.let { put("replyToName", it) }
        replyToText?.let { put("replyToText", it) }
        badge?.let { put("badge", it) }
        reactTo?.let { put("reactTo", it) }
        emoji?.let { put("emoji", it) }
        via?.let { put("via", it) }
    }.toString()

    companion object {
        fun parse(raw: String): WireMessage? = runCatching {
            val o = JSONObject(raw)
            val id = o.optString("id")
            val senderId = ChatProtocol.normalizeId(o.optString("senderId"))
            if (id.isBlank() || senderId.isBlank()) return null
            val ids = o.optJSONArray("receiptIds")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }
                ?: emptyList()
            WireMessage(
                id = id.take(64),
                senderId = senderId,
                senderName = o.optString("senderName").ifBlank { senderId }.take(40),
                text = o.optString("text").take(4000),
                timestamp = o.optString("timestamp"),
                status = o.optString("status", "sent"),
                type = o.optString("type", "msg"),
                kind = o.optString("kind", "dm"),
                recipientId = o.optString("recipientId").takeIf { it.isNotBlank() }?.let(ChatProtocol::normalizeId),
                roomId = o.optString("roomId").takeIf { it.isNotBlank() }?.let(ChatProtocol::normalizeId),
                receiptIds = ids.filter { it.isNotBlank() },
                replyToId = o.optString("replyToId").takeIf { it.isNotBlank() }?.take(64),
                replyToName = o.optString("replyToName").takeIf { it.isNotBlank() }?.take(40),
                replyToText = o.optString("replyToText").takeIf { it.isNotBlank() }?.take(300),
                badge = o.optString("badge").takeIf { it.isNotBlank() }?.take(16),
                reactTo = o.optString("reactTo").takeIf { it.isNotBlank() }?.take(64),
                emoji = if (o.has("emoji")) o.optString("emoji").take(16) else null,
                via = o.optString("via").takeIf { it.isNotBlank() }?.let(ChatProtocol::normalizeId)
            )
        }.getOrNull()
    }
}

data class TypingSignal(val senderId: String, val senderName: String, val typing: Boolean) {
    fun toJson(): String = JSONObject().apply {
        put("senderId", senderId)
        put("senderName", senderName)
        put("typing", typing)
        put("timestamp", ChatProtocol.toIso(System.currentTimeMillis()))
    }.toString()

    companion object {
        fun parse(raw: String): TypingSignal? = runCatching {
            val o = JSONObject(raw)
            val id = ChatProtocol.normalizeId(o.optString("senderId"))
            if (id.isBlank()) null else TypingSignal(id, o.optString("senderName").ifBlank { id }, o.optBoolean("typing"))
        }.getOrNull()
    }
}

data class PeerPresence(val online: Boolean, val lastSeenMillis: Long?)
