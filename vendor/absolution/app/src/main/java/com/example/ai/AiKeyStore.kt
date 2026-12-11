package com.example.ai

import android.content.Context

/**
 * Optional on-device override for the Pro AI (NVIDIA NIM) key, so a key can be pasted in
 * Settings without rebuilding. The build-time key (`NVIDIA_API_KEY` in `.env` / the CI secret)
 * is used when no override is set. Stored encrypted in the Vault (Android Keystore AES-GCM).
 */
object AiKeyStore {
    private const val PREFS = "magin_ai_keys"
    private const val KEY_NVIDIA = "nvidia_api_key"

    @Volatile
    var runtimeNvidiaKey: String = ""
        private set

    fun init(context: Context) {
        // v-2:2: the pasted key lives encrypted in the Vault (moved out of plain prefs once).
        runtimeNvidiaKey = com.example.engine.settings.Vault
            .migratePlain(context, PREFS, KEY_NVIDIA, "nvidia_api_key").orEmpty().trim()
    }

    fun setNvidiaKey(context: Context, key: String) {
        val clean = key.trim()
        com.example.engine.settings.Vault.put(context, "nvidia_api_key", clean)
        runtimeNvidiaKey = clean
    }

    /** Key actually used by [NvidiaNimClient]: runtime override first, then the build-time key. */
    fun effectiveNvidiaKey(buildTimeKey: String): String =
        runtimeNvidiaKey.ifBlank { buildTimeKey }

    /** "nvapi-…a1B2" style masked preview for the UI. */
    fun maskedPreview(key: String): String {
        val k = key.trim()
        if (k.length <= 8) return if (k.isEmpty()) "" else "••••"
        return k.take(6) + "…" + k.takeLast(4)
    }
}
