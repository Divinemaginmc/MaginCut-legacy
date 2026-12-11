package com.example.chat

import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** A byte pipe to the broker (WebSocket in the app, TCP in tests). */
interface MqttTransport {
    fun send(bytes: ByteArray): Boolean
    fun close()
}

interface MqttTransportListener {
    fun onOpen()
    fun onBytes(bytes: ByteArray)
    fun onClosed(reason: String)
}

fun interface MqttTransportFactory {
    fun open(url: String, listener: MqttTransportListener): MqttTransport
}

enum class MqttConnectionState { OFFLINE, CONNECTING, CONNECTED }

interface MqttSessionListener {
    fun onStateChanged(state: MqttConnectionState, brokerUrl: String?)
    fun onConnected(sessionPresent: Boolean) {}
    fun onMessage(topic: String, payload: ByteArray, retained: Boolean)
    fun onPublishAcked(packetId: Int) {}
}

/**
 * MQTT 3.1.1 client session over any [MqttTransport].
 *
 * - Tries each broker URL in turn (primary first, then fallback) with exponential back-off.
 * - Re-subscribes the desired topic set after every (re)connect.
 * - Keep-alive pings and a dead-connection watchdog.
 * - All state is confined to one single-threaded executor, so callers can use it from any thread.
 *   Listener callbacks are invoked on that executor thread.
 */
class MqttSession(
    private val brokerUrls: List<String>,
    private val clientId: String,
    private val transportFactory: MqttTransportFactory,
    private val listener: MqttSessionListener,
    private val cleanSession: Boolean = false,
    private val keepAliveSeconds: Int = 30,
    private val will: MqttCodec.Will? = null,
    private val connectTimeoutMillis: Long = 10_000L
) {
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "mqtt-session").apply { isDaemon = true }
    }

    /** Runs [block] on the session thread; silently drops it once the session is shut down. */
    private fun post(block: () -> Unit) {
        try {
            executor.execute(block)
        } catch (_: RejectedExecutionException) {
            // Late transport callbacks after shutdown() are expected and harmless.
        }
    }

    private var running = false
    private var state = MqttConnectionState.OFFLINE
    private var transport: MqttTransport? = null
    private val decoder = MqttCodec.Decoder()
    private var brokerIndex = 0
    private var failures = 0
    private var nextPacketId = 1
    private var lastInboundAt = 0L
    private var pingTask: ScheduledFuture<*>? = null
    private var reconnectTask: ScheduledFuture<*>? = null
    private var connectTimeoutTask: ScheduledFuture<*>? = null
    private val desiredSubscriptions = LinkedHashMap<String, Int>()

    val currentBroker: String? get() = brokerUrls.getOrNull(brokerIndex)

    fun start() = post {
        if (running) return@post
        running = true
        failures = 0
        connectNow()
    }

    /** Publishes [finalPublish] (e.g. an "offline" presence) and disconnects cleanly. */
    fun stop(finalPublish: Triple<String, ByteArray, Boolean>? = null) = post {
        running = false
        reconnectTask?.cancel(false)
        val t = transport
        if (t != null && state == MqttConnectionState.CONNECTED) {
            finalPublish?.let { (topic, payload, retain) ->
                t.send(MqttCodec.publish(topic, payload, qos = 0, retain = retain, packetId = 0))
            }
            t.send(MqttCodec.disconnect())
        }
        dropConnection(scheduleReconnect = false)
    }

    /** Shut down the executor for good (the session can't be restarted afterwards). */
    fun shutdown() {
        stop()
        post { executor.shutdown() }
    }

    fun forceReconnect() = post {
        if (!running) return@post
        failures = 0
        if (state != MqttConnectionState.CONNECTED) {
            reconnectTask?.cancel(false)
            dropConnection(scheduleReconnect = false)
            connectNow()
        }
    }

    /**
     * Publishes a message. Returns the packet id via [onQueued] for QoS 1 (acknowledged later through
     * [MqttSessionListener.onPublishAcked]) or 0 for QoS 0; returns -1 if not connected.
     */
    fun publish(
        topic: String,
        payload: ByteArray,
        qos: Int = 1,
        retain: Boolean = false,
        onQueued: (Int) -> Unit = {}
    ) = post {
        val t = transport
        if (state != MqttConnectionState.CONNECTED || t == null) {
            onQueued(-1)
            return@post
        }
        val id = if (qos > 0) allocatePacketId() else 0
        val ok = t.send(MqttCodec.publish(topic, payload, qos, retain, id))
        onQueued(if (ok) id else -1)
    }

    fun subscribe(topics: Map<String, Int>) = post {
        val fresh = topics.filter { (topic, qos) -> desiredSubscriptions[topic] != qos }
        desiredSubscriptions.putAll(topics)
        if (fresh.isNotEmpty() && state == MqttConnectionState.CONNECTED) {
            sendSubscribe(fresh)
        }
    }

    fun unsubscribe(topics: Collection<String>) = post {
        val removed = topics.filter { desiredSubscriptions.remove(it) != null }
        val t = transport
        if (removed.isNotEmpty() && state == MqttConnectionState.CONNECTED && t != null) {
            t.send(MqttCodec.unsubscribe(allocatePacketId(), removed))
        }
    }

    // ---------------------------------------------------------------------------------------

    private fun connectNow() {
        if (!running) return
        val url = brokerUrls[brokerIndex % brokerUrls.size]
        setState(MqttConnectionState.CONNECTING, url)
        decoder.reset()
        lateinit var opened: MqttTransport
        val transportListener = object : MqttTransportListener {
            override fun onOpen() = post {
                if (transport !== opened) return@post
                opened.send(MqttCodec.connect(clientId, keepAliveSeconds, cleanSession, will))
            }

            override fun onBytes(bytes: ByteArray) = post {
                if (transport !== opened) return@post
                lastInboundAt = System.currentTimeMillis()
                decoder.feed(bytes).forEach { handlePacket(it) }
            }

            override fun onClosed(reason: String) = post {
                if (transport !== opened) return@post
                dropConnection(scheduleReconnect = true)
            }
        }
        opened = try {
            transportFactory.open(url, transportListener)
        } catch (t: Throwable) {
            transport = null
            scheduleReconnect()
            return
        }
        transport = opened
        connectTimeoutTask?.cancel(false)
        connectTimeoutTask = executor.schedule({
            if (transport === opened && state != MqttConnectionState.CONNECTED) {
                dropConnection(scheduleReconnect = true)
            }
        }, connectTimeoutMillis, TimeUnit.MILLISECONDS)
    }

    private fun handlePacket(packet: MqttCodec.Packet) {
        when (packet) {
            is MqttCodec.Packet.ConnAck -> {
                connectTimeoutTask?.cancel(false)
                if (packet.returnCode != 0) {
                    dropConnection(scheduleReconnect = true)
                    return
                }
                failures = 0
                setState(MqttConnectionState.CONNECTED, currentBroker)
                startPinging()
                if (desiredSubscriptions.isNotEmpty()) sendSubscribe(desiredSubscriptions.toMap())
                listener.onConnected(packet.sessionPresent)
            }
            is MqttCodec.Packet.Publish -> {
                if (packet.qos == 1) transport?.send(MqttCodec.pubAck(packet.packetId))
                runCatching { listener.onMessage(packet.topic, packet.payload, packet.retain) }
            }
            is MqttCodec.Packet.PubAck -> runCatching { listener.onPublishAcked(packet.packetId) }
            else -> Unit
        }
    }

    private fun sendSubscribe(topics: Map<String, Int>) {
        val t = transport ?: return
        // Keep packets small: brokers may cap SUBSCRIBE size.
        topics.entries.chunked(16).forEach { chunk ->
            t.send(MqttCodec.subscribe(allocatePacketId(), chunk.map { it.key to it.value }))
        }
    }

    private fun startPinging() {
        pingTask?.cancel(false)
        val periodMs = (keepAliveSeconds * 1000L * 3) / 4
        pingTask = executor.scheduleWithFixedDelay({
            val t = transport ?: return@scheduleWithFixedDelay
            if (state != MqttConnectionState.CONNECTED) return@scheduleWithFixedDelay
            val silentFor = System.currentTimeMillis() - lastInboundAt
            if (silentFor > keepAliveSeconds * 1500L) {
                dropConnection(scheduleReconnect = true) // dead connection
            } else {
                t.send(MqttCodec.pingReq())
            }
        }, periodMs, periodMs, TimeUnit.MILLISECONDS)
    }

    private fun dropConnection(scheduleReconnect: Boolean) {
        pingTask?.cancel(false)
        connectTimeoutTask?.cancel(false)
        val t = transport
        transport = null
        runCatching { t?.close() }
        decoder.reset()
        setState(MqttConnectionState.OFFLINE, null)
        if (scheduleReconnect) scheduleReconnect()
    }

    private fun scheduleReconnect() {
        if (!running) return
        failures++
        // Everyone should meet on the primary broker, so it gets two tries for every one on the
        // fallback: primary, fallback, primary, primary, fallback, ...
        brokerIndex = if (brokerUrls.size > 1 && failures % 3 == 2) 1 else 0
        val delaySeconds = when {
            failures <= 1 -> 1L
            failures == 2 -> 2L
            failures == 3 -> 4L
            failures == 4 -> 8L
            failures == 5 -> 15L
            else -> 30L
        }
        reconnectTask?.cancel(false)
        reconnectTask = executor.schedule({ connectNow() }, delaySeconds, TimeUnit.SECONDS)
    }

    private fun allocatePacketId(): Int {
        val id = nextPacketId
        nextPacketId = if (nextPacketId >= 65535) 1 else nextPacketId + 1
        return id
    }

    private fun setState(newState: MqttConnectionState, broker: String?) {
        if (state == newState && newState != MqttConnectionState.CONNECTING) return
        state = newState
        runCatching { listener.onStateChanged(newState, broker) }
    }
}
