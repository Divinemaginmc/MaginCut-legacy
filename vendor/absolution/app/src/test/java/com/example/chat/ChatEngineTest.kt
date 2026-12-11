package com.example.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Exercises the real ChatEngine + MqttSession + MqttCodec + ChatStore stack end-to-end against a
 * tiny in-memory MQTT 3.1.1 broker (exact-match topics, QoS 0/1, PUBACK, SUBACK, UNSUBACK).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatEngineTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engines = mutableListOf<ChatEngine>()

    @After
    fun tearDown() {
        engines.forEach { it.shutdown() }
        Thread.sleep(150)
    }

    // ------------------------------------------------------------------ protocol

    @Test
    fun `dm topic is deterministic and alphabetical`() {
        assertEquals("app_chat_v1/dm/alice_bob", ChatProtocol.dmTopic("bob", "alice"))
        assertEquals("app_chat_v1/dm/alice_bob", ChatProtocol.dmTopic("Alice", "@bob"))
        assertEquals("app_chat_v1/room/general", ChatProtocol.roomTopic("General"))
        assertEquals("app_chat_v1/dm/alice_bob/typing", ChatProtocol.typingTopic(ChatProtocol.dmTopic("alice", "bob")))
        assertEquals("abs_1a2b", ChatProtocol.normalizeId("  ABS_1a2b/#+ "))
    }

    @Test
    fun `wire message json round trip keeps required fields`() {
        val now = 1_764_000_000_123L
        val wire = WireMessage(
            id = "6f1c2b0e-1111-2222-3333-444455556666",
            senderId = "alice",
            senderName = "Alice",
            text = "hello \"world\" ✓",
            timestamp = ChatProtocol.toIso(now),
            status = "sent",
            recipientId = "bob"
        )
        val parsed = WireMessage.parse(wire.toJson())
        assertNotNull(parsed)
        parsed!!
        assertEquals(wire.id, parsed.id)
        assertEquals("alice", parsed.senderId)
        assertEquals("Alice", parsed.senderName)
        assertEquals(wire.text, parsed.text)
        assertEquals("sent", parsed.status)
        assertEquals("bob", parsed.recipientId)
        assertEquals(now, ChatProtocol.parseIso(parsed.timestamp))
        assertTrue(wire.timestamp.matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z""")))
        assertEquals(null, WireMessage.parse("not json"))
    }

    @Test
    fun `codec decodes split and merged frames`() {
        val decoder = MqttCodec.Decoder()
        val bytes = MqttCodec.publish("a/b", "hi".toByteArray(), 1, false, 7) +
            MqttCodec.publish("c", ByteArray(300) { 65 }, 0, true, 0)
        val packets = decoder.feed(bytes.copyOfRange(0, 3)) +
            decoder.feed(bytes.copyOfRange(3, 150)) +
            decoder.feed(bytes.copyOfRange(150, bytes.size))
        assertEquals(2, packets.size)
        val first = packets[0] as MqttCodec.Packet.Publish
        assertEquals("a/b", first.topic)
        assertEquals(7, first.packetId)
        assertEquals("hi", String(first.payload))
        val second = packets[1] as MqttCodec.Packet.Publish
        assertEquals(300, second.payload.size)
        assertTrue(second.retain)
    }

    // ------------------------------------------------------------------ store

    @Test
    fun `store dedups by id and only moves status forward`() {
        val store = ChatStore(context, "store_test_${System.nanoTime()}.db")
        store.ensureConversation("dm:bob", ChatKind.DM, "bob", "Bob")
        val msg = ChatMessage("m1", "dm:bob", "alice", "Alice", "hi", 1000L, MessageStatus.SENDING, outgoing = true)
        assertTrue(store.insertMessage(msg))
        assertFalse(store.insertMessage(msg.copy(text = "dup")))
        assertEquals(1, store.messages("dm:bob").size)
        assertEquals(listOf("m1"), store.outbox().map { it.id })

        assertTrue(store.advanceStatus("m1", MessageStatus.DELIVERED))
        assertFalse(store.advanceStatus("m1", MessageStatus.SENT)) // never backwards
        assertEquals(MessageStatus.DELIVERED, store.messages("dm:bob").single().status)
        assertTrue(store.outbox().isEmpty())

        store.incrementUnread("dm:bob")
        store.incrementUnread("dm:bob")
        assertEquals(2, store.totalUnread())
        assertEquals("hi", store.conversations().single().lastText)
        store.markRead("dm:bob")
        assertEquals(0, store.totalUnread())
        store.close()
    }

    // ------------------------------------------------------------------ engine end-to-end

    @Test
    fun `direct messages flow both ways with receipts dedup typing and outbox`() {
        val broker = FakeBroker()
        val (alice, aliceStore) = newEngine(broker, "alice", "Alice")
        val (bob, bobStore) = newEngine(broker, "bob", "Bob")
        alice.setForeground(true)
        bob.setForeground(true)
        awaitTrue("both connected") {
            alice.connectionState.value == MqttConnectionState.CONNECTED &&
                bob.connectionState.value == MqttConnectionState.CONNECTED
        }

        // Alice starts a DM with Bob, who has never talked to her (arrives via Bob's inbox topic).
        val aliceConv = alice.startDm("bob")
        assertEquals("dm:bob", aliceConv)
        awaitTrue("alice conversation created") { aliceStore.conversation("dm:bob") != null }
        alice.send(aliceConv, "hi bob")

        awaitTrue("bob receives message") { bobStore.messages("dm:alice").any { it.text == "hi bob" } }
        // Unread is bumped right after the insert — wait for it instead of racing it.
        awaitTrue("bob unread bumped") { bobStore.conversation("dm:alice")?.unread == 1 }
        val bobConv = bobStore.conversation("dm:alice")!!
        assertEquals("Alice", bobConv.title)
        assertEquals(1, bobConv.unread)
        assertTrue(broker.subscribersOf(ChatProtocol.dmTopic("alice", "bob")) >= 1)

        // Delivery receipt flows back: sending -> sent -> delivered.
        awaitTrue("alice sees delivered") {
            aliceStore.messages("dm:bob").singleOrNull()?.status == MessageStatus.DELIVERED
        }

        // Reply on the DM topic; Bob receives no duplicate of the first message.
        bob.openThread("dm:alice")
        awaitTrue("bob marked read") { bobStore.conversation("dm:alice")?.unread == 0 }
        bob.send("dm:alice", "hey alice")
        awaitTrue("alice receives reply") { aliceStore.messages("dm:bob").any { it.text == "hey alice" } }
        Thread.sleep(300)
        assertEquals(2, bobStore.messages("dm:alice").size)
        assertEquals(2, aliceStore.messages("dm:bob").size)
        val ordered = aliceStore.messages("dm:bob")
        assertTrue(ordered[0].outgoing && !ordered[1].outgoing)

        // Typing indicator on <dm topic>/typing while Bob has the thread open.
        alice.notifyTyping("dm:bob", true)
        awaitTrue("bob sees alice typing") { bob.typing.value["dm:alice"] == "Alice" }
        alice.notifyTyping("dm:bob", false)
        awaitTrue("typing cleared") { bob.typing.value["dm:alice"] == null }

        // Unmount unsubscribes the typing topic.
        bob.closeThread("dm:alice")
        awaitTrue("typing topic unsubscribed") {
            broker.subscribersOf(ChatProtocol.typingTopic(ChatProtocol.dmTopic("alice", "bob"))) == 0
        }

        // Offline outbox: Carol writes while offline, it is published on connect.
        val (carol, carolStore) = newEngine(broker, "carol", "Carol")
        Thread.sleep(200)
        val carolConv = carol.startDm("alice")
        Thread.sleep(200)
        carol.send(carolConv, "queued while offline")
        awaitTrue("carol message queued") {
            carolStore.outbox().any { it.text == "queued while offline" }
        }
        Thread.sleep(300)
        assertTrue(aliceStore.conversation("dm:carol") == null)
        carol.setForeground(true)
        awaitTrue("alice receives queued message") {
            aliceStore.messages("dm:carol").any { it.text == "queued while offline" }
        }
        awaitTrue("carol outbox drained") { carolStore.outbox().isEmpty() }
    }

    @Test
    fun `rooms deliver to every member`() {
        val broker = FakeBroker()
        val (alice, aliceStore) = newEngine(broker, "alice", "Alice")
        val (bob, bobStore) = newEngine(broker, "bob", "Bob")
        alice.setForeground(true)
        bob.setForeground(true)
        awaitTrue("both connected") {
            alice.connectionState.value == MqttConnectionState.CONNECTED &&
                bob.connectionState.value == MqttConnectionState.CONNECTED
        }
        assertEquals("room:general", alice.joinRoom("general"))
        bob.joinRoom("General")
        awaitTrue("both subscribed") { broker.subscribersOf("app_chat_v1/room/general") == 2 }
        bob.send("room:general", "hello room")
        awaitTrue("alice receives room message") {
            aliceStore.messages("room:general").any { it.text == "hello room" && it.senderName == "Bob" }
        }
        awaitTrue("bob message sent") {
            bobStore.messages("room:general").singleOrNull()?.status == MessageStatus.SENT
        }
        assertEquals(1, aliceStore.conversation("room:general")?.unread)
    }

    @Test
    fun `replies and reactions travel with the message`() {
        val broker = FakeBroker()
        val (alice, aliceStore) = newEngine(broker, "alice", "Alice")
        val (bob, bobStore) = newEngine(broker, "bob", "Bob")
        alice.setForeground(true)
        bob.setForeground(true)
        awaitTrue("both connected") {
            alice.connectionState.value == MqttConnectionState.CONNECTED &&
                bob.connectionState.value == MqttConnectionState.CONNECTED
        }
        val aliceConv = alice.startDm("bob")
        awaitTrue("alice subscribed") { broker.subscribersOf(ChatProtocol.dmTopic("alice", "bob")) >= 1 }
        alice.send(aliceConv, "original")
        awaitTrue("bob receives") { bobStore.messages("dm:alice").any { it.text == "original" } }
        val original = bobStore.messages("dm:alice").first { it.text == "original" }

        bob.send("dm:alice", "quoted reply", replyTo = original)
        awaitTrue("alice receives reply with quote") {
            aliceStore.messages(aliceConv).any { it.text == "quoted reply" && it.replyToId == original.id && it.replyToText == "original" }
        }

        bob.react("dm:alice", original.id, "❤️")
        awaitTrue("alice sees bob's heart") {
            aliceStore.messages(aliceConv).first { it.id == original.id }.reactions.any { it.userId == "bob" && it.emoji == "❤️" }
        }
        // Same emoji again toggles it off.
        bob.react("dm:alice", original.id, "❤️")
        awaitTrue("heart removed") {
            aliceStore.messages(aliceConv).first { it.id == original.id }.reactions.isEmpty()
        }
    }

    @Test
    fun `public rooms directory and user cards are shared`() {
        val broker = FakeBroker()
        val (alice, _) = newEngine(broker, "abs_alice01", "Alice")
        val (bob, _) = newEngine(broker, "abs_bob0002", "Bob")
        alice.setForeground(true)
        bob.setForeground(true)
        awaitTrue("both connected") {
            alice.connectionState.value == MqttConnectionState.CONNECTED &&
                bob.connectionState.value == MqttConnectionState.CONNECTED
        }
        alice.setAccountHash(AccountHash.of("google-uid-alice"))
        assertEquals("room:night_owls", alice.createPublicRoom("Night Owls", "late chats"))
        awaitTrue("bob sees the new room with alice active") {
            bob.publicRooms.value.any { it.room.id == "night_owls" && it.room.topic == "late chats" && it.activeMembers.any { m -> m.userId == "abs_alice01" } }
        }
        awaitTrue("bob's directory maps alice's account hash to her chat id") {
            bob.directory.value.any { it.id == "abs_alice01" && it.accountHash == AccountHash.of("google-uid-alice") }
        }
        assertTrue(bob.publicRooms.value.any { it.room.id == "general" })
    }

    // ------------------------------------------------------------------ helpers

    private fun newEngine(broker: FakeBroker, id: String, name: String): Pair<ChatEngine, ChatStore> {
        val store = ChatStore(context, "chat_${id}_${System.nanoTime()}.db")
        val engine = ChatEngine.createForTest(context, store, broker)
        engine.configure(id, name)
        engines += engine
        return engine to store
    }

    private fun awaitTrue(what: String, timeoutMs: Long = 8_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(25)
        }
        assertTrue("Timed out waiting for: $what", condition())
    }
}

/** Minimal in-memory MQTT 3.1.1 broker for tests. */
private class FakeBroker : MqttTransportFactory {
    private val connections = CopyOnWriteArrayList<Conn>()
    private val retained = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    fun subscribersOf(topic: String): Int = connections.count { topic in it.subscriptions }

    /** MQTT topic filter matching with + and # wildcards. */
    fun matches(filter: String, topic: String): Boolean {
        val f = filter.split('/')
        val t = topic.split('/')
        for (i in f.indices) {
            if (f[i] == "#") return true
            if (i >= t.size) return false
            if (f[i] != "+" && f[i] != t[i]) return false
        }
        return f.size == t.size
    }

    override fun open(url: String, listener: MqttTransportListener): MqttTransport {
        val conn = Conn(listener)
        connections += conn
        thread(isDaemon = true) { listener.onOpen() }
        return conn
    }

    private inner class Conn(val listener: MqttTransportListener) : MqttTransport {
        val subscriptions: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
        private var buffer = ByteArray(0)
        @Volatile var open = true

        override fun send(bytes: ByteArray): Boolean {
            if (!open) return false
            synchronized(this@FakeBroker) {
                buffer += bytes
                while (true) {
                    if (buffer.size < 2) break
                    var multiplier = 1
                    var remaining = 0
                    var index = 1
                    var done = false
                    while (index < buffer.size) {
                        val digit = buffer[index].toInt() and 0xFF
                        remaining += (digit and 0x7F) * multiplier
                        multiplier *= 128
                        index++
                        if (digit and 0x80 == 0) { done = true; break }
                    }
                    if (!done || buffer.size < index + remaining) break
                    val header = buffer[0].toInt() and 0xFF
                    val body = buffer.copyOfRange(index, index + remaining)
                    buffer = buffer.copyOfRange(index + remaining, buffer.size)
                    handle(header, body)
                }
            }
            return true
        }

        override fun close() {
            open = false
            connections.remove(this)
        }

        private fun reply(vararg bytes: Int) {
            val out = ByteArray(bytes.size) { bytes[it].toByte() }
            listener.onBytes(out)
        }

        private fun handle(header: Int, body: ByteArray) {
            when (header shr 4) {
                MqttCodec.CONNECT -> reply(0x20, 2, 0, 0)
                MqttCodec.SUBSCRIBE -> {
                    val id = u16(body, 0)
                    var pos = 2
                    val codes = ByteArrayOutputStream()
                    val newFilters = mutableListOf<String>()
                    while (pos < body.size) {
                        val len = u16(body, pos)
                        val topic = String(body, pos + 2, len, Charsets.UTF_8)
                        pos += 2 + len
                        val qos = body[pos].toInt() and 0x03
                        pos += 1
                        subscriptions += topic
                        newFilters += topic
                        codes.write(minOf(qos, 1))
                    }
                    val c = codes.toByteArray()
                    reply(0x90, 2 + c.size, (id shr 8) and 0xFF, id and 0xFF, *c.map { it.toInt() }.toIntArray())
                    // Deliver retained messages that match the new subscriptions.
                    retained.forEach { (topic, payload) ->
                        if (newFilters.any { matches(it, topic) }) listener.onBytes(MqttCodec.publish(topic, payload, 0, true, 0))
                    }
                }
                MqttCodec.UNSUBSCRIBE -> {
                    val id = u16(body, 0)
                    var pos = 2
                    while (pos < body.size) {
                        val len = u16(body, pos)
                        subscriptions -= String(body, pos + 2, len, Charsets.UTF_8)
                        pos += 2 + len
                    }
                    reply(0xB0, 2, (id shr 8) and 0xFF, id and 0xFF)
                }
                MqttCodec.PUBLISH -> {
                    val qos = (header shr 1) and 0x03
                    val len = u16(body, 0)
                    val topic = String(body, 2, len, Charsets.UTF_8)
                    var pos = 2 + len
                    if (qos > 0) {
                        val id = u16(body, pos)
                        pos += 2
                        reply(0x40, 2, (id shr 8) and 0xFF, id and 0xFF)
                    }
                    val payload = body.copyOfRange(pos, body.size)
                    if (header and 0x01 == 1) {
                        if (payload.isEmpty()) retained.remove(topic) else retained[topic] = payload
                    }
                    connections.filter { conn -> conn.open && conn.subscriptions.toList().any { matches(it, topic) } }.forEach { target ->
                        target.listener.onBytes(MqttCodec.publish(topic, payload, minOf(qos, 1), false, 1))
                    }
                }
                MqttCodec.PINGREQ -> reply(0xD0, 0)
                else -> Unit
            }
        }

        private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    }
}
