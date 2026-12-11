package com.example.chat

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * ⚑ LANDMARK Chat engine · privacy (v-2:2). Chat used to travel as plain JSON over public MQTT brokers.
 *
 *  - **DMs are end-to-end encrypted** when both phones run v-2:2+: every phone has an EC P-256 key pair
 *    (private key sealed in the Vault / Android Keystore, public key in its retained user card `pk`).
 *    Key = HKDF-SHA256(ECDH(me, peer), dmKey) → AES-256-GCM. The broker only sees an envelope.
 *  - **Signed:** every envelope carries an ECDSA signature; a message whose signature doesn't match the
 *    sender's known key is dropped (no impersonation).
 *  - **Rooms:** encrypted with a room key (derived from the room id + an app pepper) once the owner turns on
 *    `chat.room_e2e` (Owner Console) — off by default so phones on older versions still see room chat.
 *    Honest limit: anyone who knows a public room's name and the app can derive that key.
 *  - **Backward compatible:** a peer without `pk` (old version) gets plain JSON, exactly as before; old
 *    phones ignore envelopes they can't read (never an empty bubble).
 *
 * Envelope: {"v":2,"t":"dm"|"room","f":sender,"r":recipient?,"n":iv,"c":ciphertext,"s":signature,"k":senderPub?}
 */
object ChatCrypto {
    private const val VAULT_PRIV = "chat_ec_private_v2"
    private const val PREFS = "absolution_chat_keys"
    private const val ROOM_PEPPER = "absolution-room-key-v2:9f3c1e"
    private val rnd = SecureRandom()

    @Volatile private var pair: KeyPair? = null
    @Volatile var publicKeyB64: String? = null
        private set
    private val peers = ConcurrentHashMap<String, PublicKey>()
    private val dmKeys = ConcurrentHashMap<String, ByteArray>()
    @Volatile private var app: Context? = null

    // ------------------------------------------------------------------ keys

    fun init(context: Context) {
        if (pair != null) return
        val ctx = context.applicationContext
        app = ctx
        runCatching {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val pubB64 = p.getString("pub", null)
            val privB64 = com.example.engine.settings.Vault.get(ctx, VAULT_PRIV)
            pair = if (pubB64 != null && privB64 != null) {
                val kf = KeyFactory.getInstance("EC")
                KeyPair(kf.generatePublic(X509EncodedKeySpec(b64d(pubB64))), kf.generatePrivate(PKCS8EncodedKeySpec(b64d(privB64))))
            } else {
                newPair().also {
                    com.example.engine.settings.Vault.put(ctx, VAULT_PRIV, b64(it.private.encoded))
                    p.edit().putString("pub", b64(it.public.encoded)).apply()
                }
            }
            publicKeyB64 = b64(pair!!.public.encoded)
            // Known peers survive restarts (cards may arrive after the first send).
            p.getStringSet("peers", emptySet())!!.forEach { e ->
                val id = e.substringBefore('='); val k = e.substringAfter('=', "")
                parsePublic(k)?.let { peers[id] = it }
            }
        }
    }

    internal fun newPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), rnd) }.generateKeyPair()

    internal fun parsePublic(b64: String?): PublicKey? = runCatching {
        if (b64.isNullOrBlank() || b64.length > 400) return null
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(b64d(b64)))
    }.getOrNull()

    /** From a peer's user card. Trust on first use; a reinstall (new key) simply replaces the old one. */
    fun rememberPeer(userId: String, pkB64: String?) {
        val id = ChatProtocol.normalizeId(userId)
        val k = parsePublic(pkB64) ?: return
        val old = peers[id]
        if (old != null && old.encoded.contentEquals(k.encoded)) return
        peers[id] = k
        dmKeys.clear() // keys are cached per (me, peer) pair
        app?.let { ctx ->
            runCatching {
                val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val set = p.getStringSet("peers", emptySet())!!.filterNot { it.startsWith("$id=") }.toMutableSet()
                set += "$id=${b64(k.encoded)}"
                p.edit().putStringSet("peers", set.toList().takeLast(500).toSet()).apply()
            }
        }
    }

    fun canEncryptTo(userId: String): Boolean = pair != null && peers.containsKey(ChatProtocol.normalizeId(userId))

    // ------------------------------------------------------------------ seal / open

    /** @return the envelope, or null when the peer can't read it yet (send plain, like before). */
    fun sealDm(myId: String, peerId: String, plainJson: String): String? {
        val kp = pair ?: return null
        val peer = peers[ChatProtocol.normalizeId(peerId)] ?: return null
        val key = dmKeys.getOrPut(ChatProtocol.dmKey(myId, peerId)) { dmKey(kp.private, peer, myId, peerId) }
        return JSONObject(seal("dm", myId, peerId, key, kp.private, plainJson)).put("k", publicKeyB64).toString()
    }

    fun roomE2eOn(): Boolean = runCatching { com.example.engine.ops.RemoteConfig.bool("chat.room_e2e", false) }.getOrDefault(false)

    fun sealRoom(myId: String, roomId: String, plainJson: String): String? {
        val kp = pair ?: return null
        return seal("room", myId, null, roomKey(roomId), kp.private, plainJson, aadExtra = ChatProtocol.normalizeId(roomId))
    }

    /**
     * Incoming payload → plain wire JSON. Not an envelope → returned unchanged (old phones).
     * @return null = drop (can't decrypt, forged signature, not for me).
     */
    fun open(topic: String, raw: String, myId: String): String? {
        if (!raw.startsWith("{") || !raw.contains("\"v\":2")) return raw
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return raw
        if (o.optInt("v") != 2 || !o.has("c")) return raw
        val kp = pair ?: return null
        val t = o.optString("t"); val from = o.optString("f"); val to = o.optString("r")
        val key = when (t) {
            "dm" -> {
                val me = ChatProtocol.normalizeId(myId)
                val fromMe = ChatProtocol.normalizeId(from) == me
                if (!fromMe && ChatProtocol.normalizeId(to) != me) return null // not for me
                val other = if (fromMe) to else from
                // First contact before their card arrived: learn the key from the envelope (trust on first use).
                if (!fromMe && !peers.containsKey(ChatProtocol.normalizeId(from))) rememberPeer(from, o.optString("k").takeIf { it.isNotBlank() })
                val peer = peers[ChatProtocol.normalizeId(other)] ?: return null
                dmKeys.getOrPut(ChatProtocol.dmKey(myId, other)) { dmKey(kp.private, peer, myId, other) }
            }
            "room" -> roomKey(topic.substringAfter("${ChatProtocol.ROOT}/room/", "").substringBefore('/'))
            else -> return null
        }
        val aadExtra = if (t == "room") ChatProtocol.normalizeId(topic.substringAfter("${ChatProtocol.ROOT}/room/", "").substringBefore('/')) else ""
        val senderKey = if (ChatProtocol.normalizeId(from) == ChatProtocol.normalizeId(myId)) kp.public else peers[ChatProtocol.normalizeId(from)]
        return openWith(o, key, senderKey, aadExtra)
    }

    // ------------------------------------------------------------------ primitives (unit-tested)

    internal fun dmKey(mine: PrivateKey, peer: PublicKey, a: String, b: String): ByteArray {
        val ka = KeyAgreement.getInstance("ECDH").apply { init(mine); doPhase(peer, true) }
        return hkdf(ka.generateSecret(), "absolution-dm-v2".toByteArray(), ChatProtocol.dmKey(a, b).toByteArray())
    }

    internal fun roomKey(roomId: String): ByteArray =
        hkdf(ROOM_PEPPER.toByteArray(), "absolution-room-v2".toByteArray(), ChatProtocol.normalizeId(roomId).toByteArray())

    internal fun seal(t: String, from: String, to: String?, key: ByteArray, signer: PrivateKey, plain: String, aadExtra: String = ""): String {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad(t, from, to.orEmpty(), aadExtra))
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        val o = JSONObject().put("v", 2).put("t", t).put("f", from).put("n", b64(iv)).put("c", b64(ct))
        if (to != null) o.put("r", to)
        o.put("s", b64(sign(signer, sigInput(t, from, to.orEmpty(), iv, ct))))
        return o.toString()
    }

    internal fun openWith(o: JSONObject, key: ByteArray, senderKey: PublicKey?, aadExtra: String = ""): String? = runCatching {
        val t = o.getString("t"); val from = o.getString("f"); val to = o.optString("r")
        val iv = b64d(o.getString("n")); val ct = b64d(o.getString("c"))
        if (senderKey != null) {
            val sig = b64d(o.optString("s"))
            if (!verify(senderKey, sigInput(t, from, to, iv, ct), sig)) return null
        }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad(t, from, to, aadExtra))
        String(c.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    private fun aad(t: String, from: String, to: String, extra: String) =
        "abs2|$t|${ChatProtocol.normalizeId(from)}|${ChatProtocol.normalizeId(to)}|$extra".toByteArray()

    private fun sigInput(t: String, from: String, to: String, iv: ByteArray, ct: ByteArray): ByteArray =
        "abs2sig|$t|${ChatProtocol.normalizeId(from)}|${ChatProtocol.normalizeId(to)}|".toByteArray() + iv + ct

    private fun sign(k: PrivateKey, data: ByteArray): ByteArray = Signature.getInstance("SHA256withECDSA").run { initSign(k); update(data); sign() }

    private fun verify(k: PublicKey, data: ByteArray, sig: ByteArray): Boolean = runCatching {
        Signature.getInstance("SHA256withECDSA").run { initVerify(k); update(data); verify(sig) }
    }.getOrDefault(false)

    /** RFC 5869 HKDF-SHA256, 32-byte output. */
    internal fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info); mac.update(1.toByte())
        return mac.doFinal()
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun b64d(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
}
