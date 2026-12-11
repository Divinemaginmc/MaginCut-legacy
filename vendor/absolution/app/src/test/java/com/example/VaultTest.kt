package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.engine.settings.Vault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

/** v-2:2 Vault: AES-GCM round trip, tamper detection, one-time migration out of plain prefs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VaultTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun sealOpenRoundTripAndTamper() {
        val k = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val sealed = Vault.seal(k, "gsk_secret_value")
        assertFalse(sealed.contains("gsk_"))
        assertEquals("gsk_secret_value", Vault.open(k, sealed))
        assertNotEquals(sealed, Vault.seal(k, "gsk_secret_value")) // fresh IV every time
        val bytes = android.util.Base64.decode(sealed, android.util.Base64.NO_WRAP)
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        assertNull(Vault.open(k, android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)))
    }

    @Test
    fun migrationRemovesPlainCopy() {
        val plain = ctx.getSharedPreferences("old_plain", android.content.Context.MODE_PRIVATE)
        plain.edit().putString("k", "nvapi-xyz").commit()
        assertEquals("nvapi-xyz", Vault.migratePlain(ctx, "old_plain", "k", "test_secret"))
        assertFalse(plain.contains("k"))
        assertTrue(Vault.has(ctx, "test_secret"))
        assertEquals("nvapi-xyz", Vault.get(ctx, "test_secret"))
        Vault.remove(ctx, "test_secret")
        assertNull(Vault.get(ctx, "test_secret"))
    }
}
