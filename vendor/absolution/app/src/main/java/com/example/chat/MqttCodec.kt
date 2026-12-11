package com.example.chat

import java.io.ByteArrayOutputStream

/**
 * Minimal, dependency-free MQTT 3.1.1 packet encoder/decoder.
 * Supports CONNECT (with will + clean flag), PUBLISH (QoS 0/1, retain, dup), PUBACK, SUBSCRIBE,
 * UNSUBSCRIBE, PINGREQ, DISCONNECT and decodes CONNACK, PUBLISH, PUBACK, SUBACK, UNSUBACK, PINGRESP.
 */
object MqttCodec {
    const val CONNECT = 1
    const val CONNACK = 2
    const val PUBLISH = 3
    const val PUBACK = 4
    const val SUBSCRIBE = 8
    const val SUBACK = 9
    const val UNSUBSCRIBE = 10
    const val UNSUBACK = 11
    const val PINGREQ = 12
    const val PINGRESP = 13
    const val DISCONNECT = 14

    data class Will(val topic: String, val payload: ByteArray, val qos: Int = 1, val retain: Boolean = true)

    sealed class Packet {
        data class ConnAck(val sessionPresent: Boolean, val returnCode: Int) : Packet()
        class Publish(
            val topic: String,
            val payload: ByteArray,
            val qos: Int,
            val packetId: Int,
            val retain: Boolean,
            val dup: Boolean
        ) : Packet()
        data class PubAck(val packetId: Int) : Packet()
        data class SubAck(val packetId: Int, val returnCodes: List<Int>) : Packet()
        data class UnsubAck(val packetId: Int) : Packet()
        object PingResp : Packet()
        data class Other(val type: Int) : Packet()
    }

    fun connect(
        clientId: String,
        keepAliveSeconds: Int,
        cleanSession: Boolean,
        will: Will? = null,
        username: String? = null,
        password: String? = null
    ): ByteArray {
        val body = ByteArrayOutputStream()
        writeString(body, "MQTT")
        body.write(4) // protocol level 3.1.1
        var flags = 0
        if (cleanSession) flags = flags or 0x02
        if (will != null) {
            flags = flags or 0x04 or ((will.qos and 0x03) shl 3)
            if (will.retain) flags = flags or 0x20
        }
        if (password != null) flags = flags or 0x40
        if (username != null) flags = flags or 0x80
        body.write(flags)
        body.write((keepAliveSeconds shr 8) and 0xFF)
        body.write(keepAliveSeconds and 0xFF)
        writeString(body, clientId)
        if (will != null) {
            writeString(body, will.topic)
            writeBinary(body, will.payload)
        }
        if (username != null) writeString(body, username)
        if (password != null) writeString(body, password)
        return frame(CONNECT shl 4, body.toByteArray())
    }

    fun publish(
        topic: String,
        payload: ByteArray,
        qos: Int,
        retain: Boolean,
        packetId: Int,
        dup: Boolean = false
    ): ByteArray {
        val body = ByteArrayOutputStream()
        writeString(body, topic)
        if (qos > 0) {
            body.write((packetId shr 8) and 0xFF)
            body.write(packetId and 0xFF)
        }
        body.write(payload)
        var header = PUBLISH shl 4
        if (dup) header = header or 0x08
        header = header or ((qos and 0x03) shl 1)
        if (retain) header = header or 0x01
        return frame(header, body.toByteArray())
    }

    fun pubAck(packetId: Int): ByteArray =
        frame(PUBACK shl 4, byteArrayOf(((packetId shr 8) and 0xFF).toByte(), (packetId and 0xFF).toByte()))

    fun subscribe(packetId: Int, topics: List<Pair<String, Int>>): ByteArray {
        val body = ByteArrayOutputStream()
        body.write((packetId shr 8) and 0xFF)
        body.write(packetId and 0xFF)
        topics.forEach { (topic, qos) ->
            writeString(body, topic)
            body.write(qos and 0x03)
        }
        return frame((SUBSCRIBE shl 4) or 0x02, body.toByteArray())
    }

    fun unsubscribe(packetId: Int, topics: List<String>): ByteArray {
        val body = ByteArrayOutputStream()
        body.write((packetId shr 8) and 0xFF)
        body.write(packetId and 0xFF)
        topics.forEach { writeString(body, it) }
        return frame((UNSUBSCRIBE shl 4) or 0x02, body.toByteArray())
    }

    fun pingReq(): ByteArray = byteArrayOf((PINGREQ shl 4).toByte(), 0)

    fun disconnect(): ByteArray = byteArrayOf((DISCONNECT shl 4).toByte(), 0)

    private fun frame(header: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(body.size + 5)
        out.write(header)
        var len = body.size
        do {
            var digit = len % 128
            len /= 128
            if (len > 0) digit = digit or 0x80
            out.write(digit)
        } while (len > 0)
        out.write(body)
        return out.toByteArray()
    }

    private fun writeString(out: ByteArrayOutputStream, value: String) {
        writeBinary(out, value.toByteArray(Charsets.UTF_8))
    }

    private fun writeBinary(out: ByteArrayOutputStream, value: ByteArray) {
        out.write((value.size shr 8) and 0xFF)
        out.write(value.size and 0xFF)
        out.write(value)
    }

    /**
     * Stream decoder: WebSocket frames can carry partial packets or several packets at once,
     * so bytes are buffered until a full packet is available.
     */
    class Decoder {
        private var buffer = ByteArray(0)

        fun feed(bytes: ByteArray): List<Packet> {
            buffer += bytes
            val packets = mutableListOf<Packet>()
            while (true) {
                if (buffer.size < 2) break
                var multiplier = 1
                var remaining = 0
                var index = 1
                var complete = false
                while (index < buffer.size && index <= 4) {
                    val digit = buffer[index].toInt() and 0xFF
                    remaining += (digit and 0x7F) * multiplier
                    multiplier *= 128
                    index++
                    if (digit and 0x80 == 0) {
                        complete = true
                        break
                    }
                }
                if (!complete) {
                    if (index > 4) {
                        buffer = ByteArray(0) // malformed length; drop the buffer
                    }
                    break
                }
                val total = index + remaining
                if (buffer.size < total) break
                val header = buffer[0].toInt() and 0xFF
                val body = buffer.copyOfRange(index, total)
                buffer = buffer.copyOfRange(total, buffer.size)
                packets += parse(header, body)
            }
            return packets
        }

        fun reset() {
            buffer = ByteArray(0)
        }

        private fun parse(header: Int, body: ByteArray): Packet {
            val type = header shr 4
            return when (type) {
                CONNACK -> Packet.ConnAck(
                    sessionPresent = body.isNotEmpty() && (body[0].toInt() and 0x01) == 1,
                    returnCode = if (body.size > 1) body[1].toInt() and 0xFF else 0
                )
                PUBLISH -> {
                    val qos = (header shr 1) and 0x03
                    val topicLen = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                    val topic = String(body, 2, topicLen, Charsets.UTF_8)
                    var pos = 2 + topicLen
                    var packetId = 0
                    if (qos > 0) {
                        packetId = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                        pos += 2
                    }
                    Packet.Publish(
                        topic = topic,
                        payload = body.copyOfRange(pos, body.size),
                        qos = qos,
                        packetId = packetId,
                        retain = (header and 0x01) == 1,
                        dup = (header and 0x08) != 0
                    )
                }
                PUBACK -> Packet.PubAck(readId(body))
                SUBACK -> Packet.SubAck(readId(body), body.drop(2).map { it.toInt() and 0xFF })
                UNSUBACK -> Packet.UnsubAck(readId(body))
                PINGRESP -> Packet.PingResp
                else -> Packet.Other(type)
            }
        }

        private fun readId(body: ByteArray): Int =
            if (body.size >= 2) ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF) else 0
    }
}
