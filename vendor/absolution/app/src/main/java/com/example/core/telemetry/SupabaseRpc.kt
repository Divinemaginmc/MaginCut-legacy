package com.example.core.telemetry

import com.example.BuildConfig
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Tiny Supabase PostgREST client for the owner monitoring backend.
 *
 * Only the publishable (client-safe) key is used. The monitoring tables have Row Level Security
 * with NO read policies, so the app can only *write* through the validated SECURITY DEFINER RPCs
 * (`track_heartbeat`, `track_events`, `report_crash`) and read live announcements. Every admin
 * read goes through `admin_*` RPCs that check the owner passphrase server-side (bcrypt + lockout).
 */
internal object SupabaseRpc {
    private val JSON = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(16, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val baseUrl: String by lazy { runCatching { BuildConfig.SUPABASE_URL }.getOrDefault("").trim().trimEnd('/') }
    private val apiKey: String by lazy { runCatching { BuildConfig.SUPABASE_ANON_KEY }.getOrDefault("").trim() }

    fun configured(): Boolean = baseUrl.startsWith("https://") && apiKey.isNotBlank()

    /** POST /rest/v1/rpc/[fn]. Returns the response body on 2xx, null otherwise (never throws). */
    fun rpc(fn: String, body: JSONObject): String? {
        if (!configured()) return null
        return runCatching {
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/$fn")
                .header("apikey", apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(body.toString().toRequestBody(JSON))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string()
                if (resp.isSuccessful) text.orEmpty() else null
            }
        }.getOrNull()
    }

    /** GET /rest/v1/[pathAndQuery]. Returns the body on 2xx, null otherwise (never throws). */
    fun get(pathAndQuery: String): String? {
        if (!configured()) return null
        return runCatching {
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/$pathAndQuery")
                .header("apikey", apiKey)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string()
                if (resp.isSuccessful) text.orEmpty() else null
            }
        }.getOrNull()
    }
}
