package com.absolute.maginx.voice

/**
 * Client-side port of the `Sec-MS-GEC` token used by Microsoft Edge's "Read aloud" neural voices
 * (reference: rany2/edge-tts `drm.py`, v2 token = "<CS64 16 hex>-<SHA-256 64 hex>").
 *
 * Everything runs on the phone — there is NO proxy server. All maths is 32-bit wrapping Int
 * arithmetic (Kotlin Int overflow == mod 2^32), which is exactly what the Python reference does
 * with its `& 0xFFFFFFFF` masks. A line-for-line JS twin of this file was verified against the
 * Python reference on several timestamps before it was transliterated here.
 */
object EdgeTtsDrm {
    const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    const val CHROMIUM_FULL_VERSION = "143.0.3650.75"
    const val SEC_MS_GEC_VERSION = "2-$CHROMIUM_FULL_VERSION"
    private const val WIN_EPOCH = 11_644_473_600L

    /** Seconds to add to the phone clock (fixed from the server `Date` header after a 403). */
    @Volatile var clockSkewSeconds: Double = 0.0

    private fun ints(vararg v: Long): IntArray = IntArray(v.size) { v[it].toInt() }

    private val INIT = ints(0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19)
    private val STATE = ints(0xfd9fbea2, 0x91243ce7, 0xbe499094, 0xcd2e1e0a, 0x6c006f49, 0x04bd35ab, 0xfeb0a7e4, 0x03effbd2)
    private val SCHED = ints(
        0xeb24bf9e, 0x1558691f, 0xa0c09ee2, 0x0cfa32ba, 0xa622ee8c, 0xd1dd9491, 0xc0dd25a0,
        0xf9e70ab6, 0xf0c31573, 0x7058ce4e, 0x7188e606, 0x00e5ab33, 0xd258b060, 0x72766564
    )
    private val K = ints(
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
    )
    /** Same table with round 14 patched — used only when resuming the pre-absorbed first block. */
    private val KB = K.copyOf().also { it[14] = 0xc9dc06a7L.toInt() }
    private val SHA_ADJ = 3386640039L.toInt()
    private const val SIG0_ADJ = 94112640
    private const val SIG1_ADJ = 758464
    private val CS64_COEF = ints(
        0xe82e91b1, 0x44de24c6, 0x3beb65bc, 0xc89c5933, 0x8d1ec211, 0x314ef5d5, 0xe92491b1,
        0xf0a5b9d5, 0x06064cf3, 0xda79fa60, 0xbed20560, 0x89f9c9f8, 0x35fa38c6, 0xcb49e3c6
    )
    private val CS64_OFF = ints(
        0xb32700d0, 0x88dff51d, 0x29514038, 0xb328cbdf, 0xd405b4d5, 0x26e55f3c, 0x607801c6,
        0x82b2c1fb, 0xfa51a3da, 0x207cc464, 0x3c3c74f3, 0xd2d14b61, 0xbb04a2c1, 0xc5626167
    )
    private val CS64_FACTOR = 2190031155L.toInt()
    private val CS64_ADJ0 = 4076407578L.toInt()
    private const val CS64_ADJ1 = 186253312
    private val M_EVEN = 0xEF0569FBL.toInt()
    private val M_ODD = 0xC31713DBL.toInt()

    private fun rol16(x: Int): Int = x.rotateLeft(16)
    private fun sig0(x: Int): Int = x.rotateRight(7) xor x.rotateRight(18) xor (x ushr 3)
    private fun sig1(x: Int): Int = x.rotateRight(17) xor x.rotateRight(19) xor (x ushr 10)

    private fun rounds(st: IntArray, w: IntArray, first: Int): IntArray {
        var a = st[0]; var b = st[1]; var c = st[2]; var d = st[3]
        var e = st[4]; var f = st[5]; var g = st[6]; var h = st[7]
        val k = if (first == 14) KB else K
        for (i in first until 64) {
            val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
            val ch = g xor (e and (f xor g))
            val t1 = h + s1 + ch + k[i] + w[i]
            val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
            val maj = (a and b) or (c and (a or b))
            val t2 = s0 + maj
            h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
        }
        return intArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun expand(w: IntArray, first: Int) {
        for (i in first until 64) w[i] = sig1(w[i - 2]) + w[i - 7] + sig0(w[i - 15]) + w[i - 16]
    }

    private fun u8(b: Byte): Int = b.toInt() and 0xFF

    /** State after the secret 57-byte prefix + the first 7 bytes of [d]. */
    private fun init7(d: ByteArray): IntArray {
        val w = IntArray(64)
        w[14] = (u8(d[0]) shl 16) or (u8(d[1]) shl 8) or u8(d[2])
        w[15] = (u8(d[3]) shl 24) or (u8(d[4]) shl 16) or (u8(d[5]) shl 8) or u8(d[6])
        for (i in 16 until 30) {
            var v = SCHED[i - 16]
            if (i - 2 >= 14) v += if (i == 16) (sig1(w[i - 2]) xor SIG1_ADJ) else sig1(w[i - 2])
            if (i - 7 >= 14) v += w[i - 7]
            if (i - 15 >= 14) v += if (i == 29) (sig0(w[i - 15]) xor SIG0_ADJ) else sig0(w[i - 15])
            w[i] = v
        }
        w[30] = sig1(w[28]) + w[23] + sig0(w[15]) + w[14] + SHA_ADJ - K[14]
        expand(w, 31)
        val wk = rounds(STATE, w, 14)
        return IntArray(8) { INIT[it] + wk[it] }
    }

    private fun sha(data: ByteArray): IntArray {
        val len = 57 + data.size
        val tail = ArrayList<Int>(128)
        for (i in 7 until data.size) tail.add(u8(data[i]))
        tail.add(0x80)
        val z = ((55 - len) % 64 + 64) % 64
        repeat(z) { tail.add(0) }
        val bits = len.toLong() * 8L
        for (s in 56 downTo 0 step 8) tail.add(((bits ushr s) and 0xFF).toInt())
        var st = init7(data.copyOfRange(0, 7))
        var o = 0
        while (o < tail.size) {
            val w = IntArray(64)
            for (j in 0 until 16) {
                w[j] = (tail[o + 4 * j] shl 24) or (tail[o + 4 * j + 1] shl 16) or (tail[o + 4 * j + 2] shl 8) or tail[o + 4 * j + 3]
            }
            expand(w, 16)
            val wk = rounds(st, w, 0)
            val prev = st
            st = IntArray(8) { prev[it] + wk[it] }
            o += 64
        }
        return st
    }

    private fun cs64(data: ByteArray, st: IntArray): IntArray {
        val dg = IntArray(32)
        for (i in 0 until 8) {
            dg[4 * i] = (st[i] ushr 24) and 0xFF
            dg[4 * i + 1] = (st[i] ushr 16) and 0xFF
            dg[4 * i + 2] = (st[i] ushr 8) and 0xFF
            dg[4 * i + 3] = st[i] and 0xFF
        }
        val ka = (dg[0] or (dg[1] shl 8) or (dg[2] shl 16) or (dg[3] shl 24)) or 1
        val kb = (dg[4] or (dg[5] shl 8) or (dg[6] shl 16) or (dg[7] shl 24)) or 1
        val f0 = ka * CS64_FACTOR
        val f1 = kb * CS64_FACTOR
        val terms = ArrayList<Int>(64)
        val offs = ArrayList<Int>(64)
        for (i in CS64_COEF.indices) {
            terms.add(CS64_COEF[i] * (if (i % 2 == 1) f1 else f0))
            offs.add(CS64_OFF[i])
        }
        val b = ArrayList<Int>(data.size + 4)
        b.add(0)
        data.forEach { b.add(u8(it)) }
        while (b.size % 4 != 0) b.add(0)
        val words = ArrayList<Int>()
        var i = 0
        while (i < b.size) {
            words.add(b[i] or (b[i + 1] shl 8) or (b[i + 2] shl 16) or (b[i + 3] shl 24))
            i += 4
        }
        if (words.size % 2 == 1) words.add(0)
        words.forEachIndexed { idx, w ->
            var t = w * (if (idx % 2 == 0) ka else kb)
            var off = rol16(w) * (if (idx % 2 == 0) M_EVEN else M_ODD)
            if (idx == 0) {
                t += CS64_ADJ0 * f0
                off += CS64_ADJ1
            }
            terms.add(t)
            offs.add(off)
        }
        var sa = 0; var sl = 0; var s = 0; var acc = 0
        var j = 0
        while (j < terms.size) {
            val x = terms[j]; val y = terms[j + 1]
            var t = rol16(offs[j] + x)
            var q = t * 0x76F50F34
            sa += rol16(q) * 0xC3EFEA97L.toInt() + q
            t = rol16(offs[j + 1] + y)
            q = t * 0x1881CE3C
            sl = rol16(q) * 0x35BD1EC9 + q
            sa += sl
            s = s * ka + x
            s = rol16(s) * 0xCF98B111L.toInt()
            s = rol16(s) * 0x87085B9FL.toInt()
            s = rol16(s) * 0x12CEB96D
            s = rol16(s) * 0x257E1D83
            acc += s
            t = s * kb + y
            t = rol16(t) * 0xA27416F5L.toInt()
            t = rol16(t) * 0xD38396FFL.toInt()
            s = rol16(rol16(t) * 0x7C932B89) * 0xBFA49F69L.toInt()
            acc += s
            j += 2
        }
        return intArrayOf(sl xor s, sa xor acc)
    }

    private fun hexLe(v: Int): String = buildString {
        for (sh in intArrayOf(0, 8, 16, 24)) append("%02X".format((v ushr sh) and 0xFF))
    }

    private fun hexBe(v: Int): String = "%08X".format(v.toLong() and 0xFFFFFFFFL)

    /** Token for [unixSeconds] (defaults to now + skew). Valid for the current 5-minute window. */
    fun token(unixSeconds: Double = System.currentTimeMillis() / 1000.0 + clockSkewSeconds): String {
        var ticks = kotlin.math.floor(unixSeconds).toLong() + WIN_EPOCH
        ticks -= ticks % 300L
        val s = (ticks.toBigInteger() * 10_000_000L.toBigInteger()).toString() + TRUSTED_CLIENT_TOKEN
        val data = s.toByteArray(Charsets.US_ASCII)
        val st = sha(data)
        val c = cs64(data, st)
        return hexLe(c[0]) + hexLe(c[1]) + "-" + st.joinToString("") { hexBe(it) }
    }

    /** Fixes the phone clock from an RFC-2616 `Date` header (what edge-tts does after a 403). */
    fun adjustFromServerDate(date: String?) {
        if (date.isNullOrBlank()) return
        runCatching {
            val fmt = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
            val server = fmt.parse(date)?.time ?: return
            clockSkewSeconds += (server - (System.currentTimeMillis() + (clockSkewSeconds * 1000).toLong())) / 1000.0
        }
    }

    fun muid(): String {
        val r = java.security.SecureRandom()
        val b = ByteArray(16).also { r.nextBytes(it) }
        return b.joinToString("") { "%02X".format(it) }
    }
}
