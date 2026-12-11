// Minimal org.json stand-in for the local compile check (tools/kt/check.sh). Android/CI use the real library.
package org.json

import com.absolute.maginx.plugins.PJson

private fun wrap(v: Any?): Any? = when (v) {
    is Map<*, *> -> JSONObject(v.entries.associate { it.key.toString() to it.value })
    is List<*> -> JSONArray(v)
    else -> v
}

class JSONObject() {
    internal val m = LinkedHashMap<String, Any?>()
    constructor(src: String) : this() { (PJson.parse(src) as? Map<*, *>)?.forEach { (k, v) -> m[k.toString()] = wrap(v) } }
    constructor(src: Map<String, Any?>) : this() { src.forEach { (k, v) -> m[k] = wrap(v) } }
    fun put(k: String, v: Any?): JSONObject { m[k] = when (v) { is Collection<*> -> JSONArray(v); else -> v }; return this }
    fun has(k: String) = m.containsKey(k)
    fun opt(k: String): Any? = m[k]
    fun optString(k: String): String = optString(k, "")
    fun optString(k: String, d: String): String = m[k]?.let { if (it == JSONObject.NULL) d else it.toString() } ?: d
    fun optBoolean(k: String, d: Boolean = false): Boolean = when (val v = m[k]) { is Boolean -> v; is String -> v.toBooleanStrictOrNull() ?: d; else -> d }
    fun optInt(k: String, d: Int = 0): Int = when (val v = m[k]) { is Number -> v.toInt(); is String -> v.toIntOrNull() ?: d; else -> d }
    fun optLong(k: String, d: Long = 0): Long = when (val v = m[k]) { is Number -> v.toLong(); is String -> v.toLongOrNull() ?: d; else -> d }
    fun optJSONObject(k: String): JSONObject? = m[k] as? JSONObject
    fun optJSONArray(k: String): JSONArray? = m[k] as? JSONArray
    fun getString(k: String): String = m[k]?.toString() ?: throw JSONException("No $k")
    fun keys(): Iterator<String> = m.keys.iterator()
    fun length() = m.size
    override fun toString(): String = PJson.str(plain(this))
    companion object { @JvmField val NULL = Any() }
}

class JSONArray() {
    internal val l = ArrayList<Any?>()
    constructor(src: Collection<*>) : this() { src.forEach { l += wrap(it) } }
    constructor(src: String) : this() { (PJson.parse(src) as? List<*>)?.forEach { l += wrap(it) } }
    fun length() = l.size
    fun opt(i: Int): Any? = l.getOrNull(i)
    fun optString(i: Int): String = l.getOrNull(i)?.toString() ?: ""
    fun optJSONObject(i: Int): JSONObject? = l.getOrNull(i) as? JSONObject
    fun put(v: Any?): JSONArray { l += v; return this }
    override fun toString(): String = PJson.str(plain(this))
}

class JSONException(msg: String) : RuntimeException(msg)

internal fun plain(v: Any?): Any? = when (v) {
    is JSONObject -> v.m.mapValues { plain(it.value) }
    is JSONArray -> v.l.map { plain(it) }
    else -> v
}
