package okhttp3
import java.io.Closeable
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.TimeUnit
class MediaType(val s: String) { companion object { fun String.toMediaType() = MediaType(this) } }
class RequestBody(val text: String, val type: MediaType?) { companion object { fun String.toRequestBody(t: MediaType? = null) = RequestBody(this, t) } }
class Request(val url: String, val headers: Map<String, String>, val body: RequestBody?) {
    class Builder { private var u = ""; private val h = LinkedHashMap<String, String>(); private var b: RequestBody? = null
        fun url(x: String) = apply { u = x }; fun header(k: String, v: String) = apply { h[k] = v }; fun addHeader(k: String, v: String) = header(k, v)
        fun post(x: RequestBody) = apply { b = x }; fun get() = this; fun build() = Request(u, h, b) }
}
class ResponseBody(private val c: HttpURLConnection, private val err: Boolean) {
    fun source(): okio.BufferedSource = okio.BufferedSource((if (err) c.errorStream else c.inputStream).bufferedReader())
    fun string() = source().readUtf8()
}
class Response(private val c: HttpURLConnection, val code: Int) : Closeable {
    val isSuccessful = code in 200..299
    val body: ResponseBody? = ResponseBody(c, !isSuccessful)
    fun header(n: String): String? = c.getHeaderField(n)
    override fun close() { c.disconnect() }
}
interface Call { fun execute(): Response; fun cancel() }
class OkHttpClient {
    fun newCall(r: Request): Call = object : Call {
        @Volatile var conn: HttpURLConnection? = null
        override fun execute(): Response {
            val c = URI(r.url).toURL().openConnection() as HttpURLConnection
            conn = c
            c.requestMethod = if (r.body != null) "POST" else "GET"
            r.headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (r.body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", r.body.type?.s ?: "application/json"); c.outputStream.use { it.write(r.body.text.toByteArray()) } }
            return Response(c, c.responseCode)
        }
        override fun cancel() { runCatching { conn?.disconnect() } }
    }
    class Builder { fun connectTimeout(a: Long, u: TimeUnit) = this; fun readTimeout(a: Long, u: TimeUnit) = this; fun writeTimeout(a: Long, u: TimeUnit) = this
        fun callTimeout(a: Long, u: TimeUnit) = this; fun retryOnConnectionFailure(b: Boolean) = this; fun build() = OkHttpClient() }
}
