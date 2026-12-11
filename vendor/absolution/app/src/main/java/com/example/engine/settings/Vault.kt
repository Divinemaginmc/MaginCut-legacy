package com.example.engine.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * ⚑ LANDMARK Settings engine · Vault (v-2:2). API keys, the owner session and other secrets are
 * encrypted with an AES-256-GCM key that lives in the Android Keystore (never leaves the phone,
 * never in backups: `absolution_vault_secrets.xml` is excluded in backup_rules / data_extraction_rules).
 * Values are never synced or exported; the UI only shows "•••• set ✓".
 *
 * [migratePlain] moves a value out of an old plain SharedPreferences file exactly once.
 * If the Keystore is unavailable (rare emulators), values stay in memory for this session only.
 */
object Vault {
    private const val PREFS = "absolution_vault_secrets"
    private const val ALIAS = "absolution_vault_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val IV_LEN = 12
    private const val TAG_BITS = 128

    private val sessionOnly = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun key(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }.getOrNull()

    /** Pure AES-GCM helpers (unit-testable with any key): iv(12) ‖ ciphertext+tag, Base64. */
    internal fun seal(k: SecretKey, plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, k)
        val out = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    internal fun open(k: SecretKey, sealed: String): String? = runCatching {
        val all = Base64.decode(sealed, Base64.NO_WRAP)
        if (all.size <= IV_LEN) return null
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(TAG_BITS, all.copyOfRange(0, IV_LEN)))
        String(c.doFinal(all, IV_LEN, all.size - IV_LEN), Charsets.UTF_8)
    }.getOrNull()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun put(context: Context, name: String, value: String?) {
        val v = value?.trim().orEmpty()
        if (v.isEmpty()) { remove(context, name); return }
        val k = key()
        if (k == null) { sessionOnly[name] = v; return }
        runCatching { prefs(context).edit().putString(name, seal(k, v)).apply() }
            .onFailure { sessionOnly[name] = v }
    }

    fun get(context: Context, name: String): String? {
        sessionOnly[name]?.let { return it }
        val sealed = prefs(context).getString(name, null) ?: return null
        val k = key() ?: return null
        return open(k, sealed)
    }

    fun has(context: Context, name: String): Boolean = sessionOnly.containsKey(name) || prefs(context).contains(name)

    fun remove(context: Context, name: String) {
        sessionOnly.remove(name)
        prefs(context).edit().remove(name).apply()
    }

    /**
     * One-time move of [oldKey] from the plain prefs file [oldPrefs] into the Vault as [name].
     * The plain copy is deleted afterwards. Returns the (possibly migrated) secret.
     */
    fun migratePlain(context: Context, oldPrefs: String, oldKey: String, name: String): String? {
        val plain = context.applicationContext.getSharedPreferences(oldPrefs, Context.MODE_PRIVATE)
        val old = plain.getString(oldKey, null)?.trim()
        if (!old.isNullOrEmpty()) {
            if (!has(context, name)) put(context, name, old)
            plain.edit().remove(oldKey).apply()
        }
        return get(context, name)
    }
}
