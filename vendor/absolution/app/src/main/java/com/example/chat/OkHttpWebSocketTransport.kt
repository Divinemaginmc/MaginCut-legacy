package com.example.chat

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.concurrent.TimeUnit

/** MQTT-over-WebSocket (WSS) transport using OkHttp. Sends binary frames with the "mqtt" subprotocol. */
class OkHttpWebSocketTransportFactory(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // MQTT keep-alive handles liveness
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) : MqttTransportFactory {

    override fun open(url: String, listener: MqttTransportListener): MqttTransport {
        val request = Request.Builder()
            .url(url)
            .header("Sec-WebSocket-Protocol", "mqtt")
            .build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = listener.onOpen()

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = listener.onBytes(bytes.toByteArray())

            override fun onMessage(webSocket: WebSocket, text: String) = listener.onBytes(text.toByteArray())

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                listener.onClosed("closing $code $reason")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) =
                listener.onClosed("closed $code $reason")

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                listener.onClosed("failure ${t.message}")
        })
        return object : MqttTransport {
            override fun send(bytes: ByteArray): Boolean = socket.send(bytes.toByteString())
            override fun close() {
                if (!socket.close(1000, null)) socket.cancel()
            }
        }
    }
}
