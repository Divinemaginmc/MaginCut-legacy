package com.example.engine.ops

import android.os.Build
import com.example.BuildConfig
import com.example.core.telemetry.SupabaseRpc
import com.example.core.telemetry.Telemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * ⚑ LANDMARK Ops engine · Reports (v-2:2). "Report a problem" (Settings → Help) and Lounge / chat
 * reports land in the Owner Console → Reports inbox (Supabase `app_reports`, write-only for phones).
 */
object Reports {
    enum class Kind(val wire: String) { PROBLEM("problem"), LOUNGE("lounge"), CHAT("chat"), PROFILE("profile") }

    /** @return null on success, otherwise a short error for the UI. */
    suspend fun submit(kind: Kind, target: String, body: String): String? = withContext(Dispatchers.IO) {
        val text = body.trim()
        if (kind == Kind.PROBLEM && text.length < 4) return@withContext "Tell us a little more."
        val uid = runCatching { Telemetry.identity().uid }.getOrDefault("")
        val raw = SupabaseRpc.rpc(
            "report_submit",
            JSONObject()
                .put("p_kind", kind.wire)
                .put("p_uid", uid)
                .put("p_target", target.take(256))
                .put("p_body", text.take(4000))
                .put("p_version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                .put("p_device", "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
        ) ?: return@withContext "Can't reach the server. Check your connection."
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext "Unexpected server reply."
        if (o.optBoolean("ok")) null else o.optString("error").ifBlank { "Couldn't send the report." }
    }
}
