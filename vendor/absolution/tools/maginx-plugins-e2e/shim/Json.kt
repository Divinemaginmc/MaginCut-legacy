package org.json
import com.absolute.maginx.plugins.PJson
// Runtime shim with ANDROID org.json semantics (optString of a JSON null = "null", missing = "").
class JSONObject(internal val m: LinkedHashMap<String, Any?> = LinkedHashMap()) {
    constructor(s: String) : this(LinkedHashMap((PJson.parse(s) as? Map<String, Any?> ?: throw JSONException("not an object")).mapValues { wrap(it.value) }))
    fun put(k: String, v: Any?): JSONObject { if (v == null) m.remove(k) else m[k] = v; return this }
    fun opt(k: String): Any? = m[k]
    fun has(k: String) = m.containsKey(k)
    fun optJSONArray(k: String) = m[k] as? JSONArray
    fun optJSONObject(k: String) = m[k] as? JSONObject
    fun optString(k: String) = optString(k, "")
    fun optString(k: String, d: String): String = m[k]?.let { if (it === NULL) "null" else it.toString() } ?: d
    fun optInt(k: String, d: Int = 0): Int = (m[k] as? Number)?.toInt() ?: (m[k] as? String)?.toIntOrNull() ?: d
    fun optLong(k: String, d: Long = 0): Long = (m[k] as? Number)?.toLong() ?: d
    fun optBoolean(k: String, d: Boolean = false): Boolean = m[k] as? Boolean ?: d
    fun length() = m.size
    override fun toString(): String = PJson.str(unwrap(this))
    companion object { @JvmField val NULL = Any() }
}
class JSONArray(internal val l: ArrayList<Any?> = ArrayList()) {
    constructor(s: String) : this(ArrayList((PJson.parse(s) as List<Any?>).map { wrap(it) }))
    fun put(v: Any?): JSONArray { l += v; return this }
    fun length() = l.size
    fun optJSONObject(i: Int) = l.getOrNull(i) as? JSONObject
    fun optString(i: Int) = l.getOrNull(i)?.toString() ?: ""
    override fun toString(): String = PJson.str(unwrap(this))
}
class JSONException(m: String) : RuntimeException(m)
internal fun wrap(v: Any?): Any? = when (v) {
    null -> JSONObject.NULL
    is Map<*, *> -> JSONObject(LinkedHashMap(v.entries.associate { it.key.toString() to wrap(it.value) }))
    is List<*> -> JSONArray(ArrayList(v.map { wrap(it) }))
    else -> v
}
internal fun unwrap(v: Any?): Any? = when (v) {
    is JSONObject -> v.m.mapValues { unwrap(it.value) }
    is JSONArray -> v.l.map { unwrap(it) }
    JSONObject.NULL -> null
    else -> v
}
