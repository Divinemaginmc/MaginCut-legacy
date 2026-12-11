package com.example.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local SQLite persistence for conversations, contacts and message history.
 * Survives restarts and works fully offline; the outbox is simply every outgoing message that is
 * still in [MessageStatus.SENDING].
 */
class ChatStore(context: Context, dbName: String = DB_NAME) :
    SQLiteOpenHelper(context.applicationContext, dbName, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE conversations (
                id TEXT PRIMARY KEY,
                kind TEXT NOT NULL,
                target_id TEXT NOT NULL,
                title TEXT NOT NULL,
                unread INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id TEXT PRIMARY KEY,
                conversation_id TEXT NOT NULL,
                sender_id TEXT NOT NULL,
                sender_name TEXT NOT NULL,
                body TEXT NOT NULL,
                ts INTEGER NOT NULL,
                status TEXT NOT NULL,
                outgoing INTEGER NOT NULL,
                reply_to_id TEXT,
                reply_to_name TEXT,
                reply_to_text TEXT,
                sender_badge TEXT
            )
            """.trimIndent()
        )
        createReactionsTable(db)
        db.execSQL("CREATE INDEX idx_messages_conv_ts ON messages(conversation_id, ts)")
        db.execSQL("CREATE INDEX idx_messages_outbox ON messages(outgoing, status)")
        db.execSQL(
            """
            CREATE TABLE contacts (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                last_seen INTEGER
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // v2: swipe-to-reply quotes, role badges and emoji reactions.
            listOf("reply_to_id", "reply_to_name", "reply_to_text", "sender_badge").forEach { col ->
                runCatching { db.execSQL("ALTER TABLE messages ADD COLUMN $col TEXT") }
            }
            createReactionsTable(db)
        }
    }

    private fun createReactionsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS reactions (
                message_id TEXT NOT NULL,
                user_id TEXT NOT NULL,
                user_name TEXT NOT NULL,
                emoji TEXT NOT NULL,
                ts INTEGER NOT NULL,
                PRIMARY KEY (message_id, user_id)
            )
            """.trimIndent()
        )
    }

    // ---------------------------------------------------------------- reactions

    /** One reaction per user per message (Instagram-style); an empty emoji removes it. */
    @Synchronized
    fun setReaction(messageId: String, userId: String, userName: String, emoji: String): Boolean {
        val db = writableDatabase
        return if (emoji.isBlank()) {
            db.delete("reactions", "message_id = ? AND user_id = ?", arrayOf(messageId, userId)) > 0
        } else {
            val values = ContentValues().apply {
                put("message_id", messageId)
                put("user_id", userId)
                put("user_name", userName)
                put("emoji", emoji)
                put("ts", System.currentTimeMillis())
            }
            db.insertWithOnConflict("reactions", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L
        }
    }

    @Synchronized
    fun reactionOf(messageId: String, userId: String): String? =
        readableDatabase.rawQuery(
            "SELECT emoji FROM reactions WHERE message_id = ? AND user_id = ?",
            arrayOf(messageId, userId)
        ).use { if (it.moveToFirst()) it.getString(0) else null }

    @Synchronized
    fun messageConversation(messageId: String): String? =
        readableDatabase.rawQuery("SELECT conversation_id FROM messages WHERE id = ?", arrayOf(messageId))
            .use { if (it.moveToFirst()) it.getString(0) else null }

    private fun reactionsFor(conversationId: String): Map<String, List<MessageReaction>> {
        val map = HashMap<String, MutableList<MessageReaction>>()
        readableDatabase.rawQuery(
            """
            SELECT r.message_id, r.user_id, r.user_name, r.emoji FROM reactions r
            JOIN messages m ON m.id = r.message_id
            WHERE m.conversation_id = ? ORDER BY r.ts ASC
            """.trimIndent(),
            arrayOf(conversationId)
        ).use { c ->
            while (c.moveToNext()) {
                map.getOrPut(c.getString(0)) { mutableListOf() } += MessageReaction(c.getString(1), c.getString(2), c.getString(3))
            }
        }
        return map
    }

    // ---------------------------------------------------------------- conversations

    @Synchronized
    fun ensureConversation(id: String, kind: ChatKind, targetId: String, title: String, now: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("id", id)
            put("kind", kind.name)
            put("target_id", targetId)
            put("title", title)
            put("unread", 0)
            put("created_at", now)
            put("updated_at", now)
        }
        writableDatabase.insertWithOnConflict("conversations", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    @Synchronized
    fun updateConversationTitle(id: String, title: String) {
        val values = ContentValues().apply { put("title", title) }
        writableDatabase.update("conversations", values, "id = ?", arrayOf(id))
    }

    @Synchronized
    fun touchConversation(id: String, ts: Long) {
        writableDatabase.execSQL(
            "UPDATE conversations SET updated_at = MAX(updated_at, ?) WHERE id = ?",
            arrayOf<Any>(ts, id)
        )
    }

    @Synchronized
    fun incrementUnread(id: String) {
        writableDatabase.execSQL("UPDATE conversations SET unread = unread + 1 WHERE id = ?", arrayOf<Any>(id))
    }

    @Synchronized
    fun markRead(id: String) {
        val values = ContentValues().apply { put("unread", 0) }
        writableDatabase.update("conversations", values, "id = ?", arrayOf(id))
    }

    @Synchronized
    fun deleteConversation(id: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM reactions WHERE message_id IN (SELECT id FROM messages WHERE conversation_id = ?)", arrayOf(id))
            db.delete("messages", "conversation_id = ?", arrayOf(id))
            db.delete("conversations", "id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun conversation(id: String): Conversation? = conversations().firstOrNull { it.id == id }

    /** All conversations, newest activity first, with their last message. */
    @Synchronized
    fun conversations(): List<Conversation> {
        val sql = """
            SELECT c.id, c.kind, c.target_id, c.title, c.unread, c.updated_at,
                   m.body, m.sender_name, m.ts, m.outgoing, m.status
            FROM conversations c
            LEFT JOIN messages m ON m.id = (
                SELECT id FROM messages WHERE conversation_id = c.id ORDER BY ts DESC, rowid DESC LIMIT 1
            )
            ORDER BY COALESCE(m.ts, c.updated_at) DESC
        """.trimIndent()
        val result = mutableListOf<Conversation>()
        readableDatabase.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val hasMessage = !c.isNull(8)
                result += Conversation(
                    id = c.getString(0),
                    kind = runCatching { ChatKind.valueOf(c.getString(1)) }.getOrDefault(ChatKind.DM),
                    targetId = c.getString(2),
                    title = c.getString(3),
                    unread = c.getInt(4),
                    lastTimestampMillis = if (hasMessage) c.getLong(8) else c.getLong(5),
                    lastText = if (hasMessage) c.getString(6) else "",
                    lastSenderName = if (hasMessage) c.getString(7) else "",
                    lastOutgoing = hasMessage && c.getInt(9) == 1,
                    lastStatus = if (hasMessage) MessageStatus.fromWire(c.getString(10)) else null
                )
            }
        }
        return result
    }

    // ---------------------------------------------------------------- messages

    /** Inserts a message; returns false if a message with the same id already exists (dedup). */
    @Synchronized
    fun insertMessage(message: ChatMessage): Boolean {
        if (isTombstoned(message.id)) return false // deleted for me / unsent: never resurrect
        val values = ContentValues().apply {
            put("id", message.id)
            put("conversation_id", message.conversationId)
            put("sender_id", message.senderId)
            put("sender_name", message.senderName)
            put("body", message.text)
            put("ts", message.timestampMillis)
            put("status", message.status.wire)
            put("outgoing", if (message.outgoing) 1 else 0)
            message.replyToId?.let { put("reply_to_id", it) }
            message.replyToName?.let { put("reply_to_name", it) }
            message.replyToText?.let { put("reply_to_text", it) }
            message.senderBadge?.let { put("sender_badge", it) }
        }
        val row = writableDatabase.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        return row != -1L
    }

    /** Removes one message (and its reactions) when it belongs to [conversationId]. */
    @Synchronized
    fun deleteMessage(conversationId: String, id: String): Boolean {
        val db = writableDatabase
        val n = db.delete("messages", "id = ? AND conversation_id = ?", arrayOf(id, conversationId))
        if (n > 0) db.delete("reactions", "message_id = ?", arrayOf(id))
        return n > 0
    }

    // ---------------------------------------------------------------- deletions (tombstones)

    @Volatile private var tombstonesReady = false

    private fun ensureTombstones(db: SQLiteDatabase) {
        if (tombstonesReady) return
        db.execSQL("CREATE TABLE IF NOT EXISTS deleted_messages (id TEXT PRIMARY KEY, ts INTEGER NOT NULL)")
        tombstonesReady = true
    }

    @Synchronized
    fun isTombstoned(id: String): Boolean {
        val db = writableDatabase
        ensureTombstones(db)
        return db.rawQuery("SELECT 1 FROM deleted_messages WHERE id = ? LIMIT 1", arrayOf(id)).use { it.moveToFirst() }
    }

    /** Deletes a message and remembers it, so mesh restores / MQTT redelivery never bring it back. */
    @Synchronized
    fun tombstoneMessage(conversationId: String, id: String): Boolean {
        val db = writableDatabase
        ensureTombstones(db)
        db.insertWithOnConflict(
            "deleted_messages", null,
            ContentValues().apply { put("id", id); put("ts", System.currentTimeMillis()) },
            SQLiteDatabase.CONFLICT_REPLACE
        )
        return deleteMessage(conversationId, id)
    }

    /** Who sent [id] (null when unknown). Used to verify "delete for everyone" requests. */
    @Synchronized
    fun messageSender(id: String): String? =
        readableDatabase.rawQuery("SELECT sender_id FROM messages WHERE id = ? LIMIT 1", arrayOf(id)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    @Synchronized
    fun hasMessage(id: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM messages WHERE id = ? LIMIT 1", arrayOf(id)).use { it.moveToFirst() }

    /**
     * Moves a message forward in the sending → sent → delivered lifecycle (never backwards).
     * Returns true when the row changed.
     */
    @Synchronized
    fun advanceStatus(id: String, status: MessageStatus): Boolean {
        val allowedFrom = MessageStatus.entries.filter { it.ordinal < status.ordinal }.map { it.wire }
        if (allowedFrom.isEmpty()) return false
        val placeholders = allowedFrom.joinToString(",") { "?" }
        val values = ContentValues().apply { put("status", status.wire) }
        return writableDatabase.update(
            "messages",
            values,
            "id = ? AND outgoing = 1 AND status IN ($placeholders)",
            arrayOf(id, *allowedFrom.toTypedArray())
        ) > 0
    }

    @Synchronized
    fun messages(conversationId: String, limit: Int = 500): List<ChatMessage> {
        val result = ArrayList<ChatMessage>()
        readableDatabase.rawQuery(
            """
            SELECT * FROM (
                SELECT id, conversation_id, sender_id, sender_name, body, ts, status, outgoing,
                       reply_to_id, reply_to_name, reply_to_text, sender_badge, rowid AS r
                FROM messages WHERE conversation_id = ? ORDER BY ts DESC, rowid DESC LIMIT ?
            ) ORDER BY ts ASC, r ASC
            """.trimIndent(),
            arrayOf(conversationId, limit.toString())
        ).use { c ->
            while (c.moveToNext()) result += c.toMessage()
        }
        val reactions = reactionsFor(conversationId)
        if (reactions.isEmpty()) return result
        return result.mapTo(ArrayList(result.size)) { m -> reactions[m.id]?.let { m.copy(reactions = it) } ?: m }
    }

    /** Outgoing messages still waiting to reach the broker, oldest first. */
    @Synchronized
    fun outbox(): List<ChatMessage> {
        val result = ArrayList<ChatMessage>()
        readableDatabase.rawQuery(
            """
            SELECT id, conversation_id, sender_id, sender_name, body, ts, status, outgoing,
                   reply_to_id, reply_to_name, reply_to_text, sender_badge
            FROM messages WHERE outgoing = 1 AND status = ? ORDER BY ts ASC, rowid ASC
            """.trimIndent(),
            arrayOf(MessageStatus.SENDING.wire)
        ).use { c ->
            while (c.moveToNext()) result += c.toMessage()
        }
        return result
    }

    @Synchronized
    fun totalUnread(): Int =
        readableDatabase.rawQuery("SELECT COALESCE(SUM(unread), 0) FROM conversations", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }

    // ---------------------------------------------------------------- contacts

    @Synchronized
    fun upsertContact(id: String, name: String, lastSeen: Long? = null) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("id", id)
            put("name", name)
            if (lastSeen != null) put("last_seen", lastSeen)
        }
        if (db.update("contacts", values, "id = ?", arrayOf(id)) == 0) {
            db.insertWithOnConflict("contacts", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    @Synchronized
    fun contactName(id: String): String? =
        readableDatabase.rawQuery("SELECT name FROM contacts WHERE id = ?", arrayOf(id)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun android.database.Cursor.toMessage() = ChatMessage(
        id = getString(0),
        conversationId = getString(1),
        senderId = getString(2),
        senderName = getString(3),
        text = getString(4),
        timestampMillis = getLong(5),
        status = MessageStatus.fromWire(getString(6)),
        outgoing = getInt(7) == 1,
        replyToId = if (columnCount > 8 && !isNull(8)) getString(8) else null,
        replyToName = if (columnCount > 9 && !isNull(9)) getString(9) else null,
        replyToText = if (columnCount > 10 && !isNull(10)) getString(10) else null,
        senderBadge = if (columnCount > 11 && !isNull(11)) getString(11) else null
    )

    companion object {
        const val DB_NAME = "absolution_chat.db"
        private const val DB_VERSION = 2
    }
}
