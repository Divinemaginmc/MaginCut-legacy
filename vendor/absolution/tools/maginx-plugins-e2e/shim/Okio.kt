package okio
class BufferedSource(private val r: java.io.BufferedReader) { fun readUtf8(): String = r.readText(); fun readUtf8Line(): String? = r.readLine(); fun exhausted() = false }
