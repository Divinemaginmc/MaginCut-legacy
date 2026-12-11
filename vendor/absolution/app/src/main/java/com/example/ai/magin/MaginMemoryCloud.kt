package com.example.ai.magin

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.core.telemetry.SupabaseRpc
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * ☁️ MAGIN-X memory of you, saved in the cloud (Supabase), END-TO-END ENCRYPTED.
 *
 *  - The facts are encrypted on the phone with AES-256-GCM. The key is derived from the signed-in
 *    Google account (uid + email) and never leaves the device. Supabase only ever stores ciphertext.
 *  - The row is addressed by a one-way hash of the uid ("slot"), so the database holds no account ids.
 *  - Newest revision wins ([MaginMemoryCore.rev]), so edits AND deletes sync across phones.
 *  - Sign in on a new phone → MAGIN-X remembers you. Works alongside the Gun mesh copy.
 *
 * Server side: `supabase/migrations/20261202_magin_memory_vault.sql` (RLS on, SECURITY DEFINER RPCs).
 */
object MaginMemoryCloud {
    private const val TAG = "MaginMemoryCloud"
    private const val MAX_BLOB = 60_000

    enum class Status { OFF, SYNCING, SYNCED, ERROR }

    private val _status = MutableStateFlow(Status.OFF)
    val status: StateFlow<Status> = _status.asStateFlow()
    private val _lastSync = MutableStateFlow(0L)
    val lastSync: StateFlow<Long> = _lastSync.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    @Volatile private var started = false
    @Volatile private var account: Pair<String, String>? = null // uid to email
    @Volatile private var cloudRev = -1L
    private var pushJob: Job? = null

    fun start(context: Context) {
        if (started) return
        started = true
        MaginMemoryCore.init(context.applicationContext)
        if (!SupabaseRpc.configured()) return
        runCatching {
            FirebaseAuth.getInstance().addAuthStateListener { auth ->
                val u = auth.currentUser
                val next = if (u == null || u.isAnonymous) null else u.uid to u.email.orEmpty()
                if (next != account) {
                    account = next
                    cloudRev = -1L
                    if (next == null) _status.value = Status.OFF else scope.launch { syncNow() }
                }
            }
        }.onFailure { Log.w(TAG, "auth listener: ${it.message}") }
        scope.launch {
            MaginMemoryCore.facts.drop(1).collect {
                if (account == null) return@collect
                pushJob?.cancel()
                pushJob = scope.launch { delay(3_000); push() }
            }
        }
    }

    /** Pull → newest wins → push if ours is newer. Safe to call any time. */
    suspend fun syncNow() = lock.withLock {
        val (uid, email) = account ?: return@withLock
        _status.value = Status.SYNCING
        val res = SupabaseRpc.rpc("memory_vault_get", JSONObject().put("p_slot", slot(uid)))
        if (res == null) { _status.value = Status.ERROR; return@withLock }
        val o = runCatching { JSONObject(res) }.getOrNull()
        val remoteRev = o?.optLong("rev", 0L) ?: 0L
        val blob = o?.optString("blob").orEmpty()
        val local = MaginMemoryCore.rev
        if (blob.isNotBlank() && remoteRev > local) {
            val plain = decrypt(blob, key(uid, email))
            val facts = plain?.let { runCatching { JSONObject(it).optJSONArray("facts") }.getOrNull() }
            if (facts != null) {
                MaginMemoryCore.replaceFromCloud(facts, remoteRev)
                cloudRev = remoteRev
                Log.i(TAG, "restored ${facts.length()} facts from cloud (rev $remoteRev)")
            } else {
                // Undecryptable (other account / corrupted): never overwrite it blindly, just report.
                _status.value = Status.ERROR
                return@withLock
            }
        } else {
            cloudRev = remoteRev
            // Ours is newer — or the cloud is empty and we have something to back up.
            if (local > remoteRev || (blob.isBlank() && MaginMemoryCore.facts.value.isNotEmpty())) pushLocked(uid, email)
        }
        _status.value = Status.SYNCED
        _lastSync.value = System.currentTimeMillis()
    }

    private suspend fun push() = lock.withLock {
        val (uid, email) = account ?: return@withLock
        if (MaginMemoryCore.rev <= cloudRev) return@withLock
        pushLocked(uid, email)
    }

    private fun pushLocked(uid: String, email: String) {
        val rev = MaginMemoryCore.rev
        val plain = JSONObject().put("v", 1).put("rev", rev).put("facts", MaginMemoryCore.exportJson()).toString()
        val blob = encrypt(plain, key(uid, email)) ?: return
        if (blob.length > MAX_BLOB) { Log.w(TAG, "memory blob too large (${blob.length})"); return }
        val res = SupabaseRpc.rpc(
            "memory_vault_put",
            JSONObject().put("p_slot", slot(uid)).put("p_blob", blob).put("p_rev", rev)
        )
        val ok = res != null && runCatching { JSONObject(res).optBoolean("ok") }.getOrDefault(false)
        if (ok) {
            cloudRev = rev
            _status.value = Status.SYNCED
            _lastSync.value = System.currentTimeMillis()
        } else {
            _status.value = Status.ERROR
        }
    }

    /** Wipes the cloud copy too (used by "Wipe memory"). */
    fun wipeCloud() = scope.launch {
        lock.withLock {
            val (uid, _) = account ?: return@withLock
            SupabaseRpc.rpc("memory_vault_delete", JSONObject().put("p_slot", slot(uid)))
            cloudRev = -1L
        }
    }

    // ------------------------------------------------------------------ crypto (pure JVM, testable)

    internal fun slot(uid: String): String = sha256Hex("absolution-memory-slot-v1:$uid")

    internal fun key(uid: String, email: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest("absolution-memory-key-v1:$uid:${email.trim().lowercase()}".toByteArray(Charsets.UTF_8))

    internal fun encrypt(plain: String, key: ByteArray): String? = runCatching {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        "v1:" + b64(iv + ct)
    }.getOrNull()

    internal fun decrypt(blob: String, key: ByteArray): String? = runCatching {
        require(blob.startsWith("v1:"))
        val raw = unb64(blob.removePrefix("v1:"))
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        String(c.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
    }.getOrNull()

    private fun sha256Hex(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    // java.util.Base64 is API 26+, minSdk is 24 → android.util.Base64 (swappable in JVM tests).
    internal var b64: (ByteArray) -> String = { Base64.encodeToString(it, Base64.NO_WRAP) }
    internal var unb64: (String) -> ByteArray = { Base64.decode(it, Base64.NO_WRAP) }
}
