package de.topicelite.admin_panel.settings

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SecretCipherTest {

    private fun key(fill: Int) = Base64.getEncoder().encodeToString(ByteArray(32) { fill.toByte() })

    @Test
    fun `encrypts and decrypts round trip`() {
        val cipher = SecretCipher.fromBase64(key(1))
        val stored = cipher.encrypt("geheim äöü 🔑")
        assertTrue(stored.startsWith("v1:"))
        assertFalse(stored.contains("geheim"))
        assertEquals("geheim äöü 🔑", cipher.decrypt(stored))
    }

    @Test
    fun `same value never encrypts to the same text`() {
        val cipher = SecretCipher.fromBase64(key(1))
        assertNotEquals(cipher.encrypt("x"), cipher.encrypt("x"))
    }

    @Test
    fun `wrong key fails instead of returning garbage`() {
        val stored = SecretCipher.fromBase64(key(1)).encrypt("geheim")
        assertThrows<SecretDecryptionException> { SecretCipher.fromBase64(key(2)).decrypt(stored) }
    }

    @Test
    fun `tampered value fails the tag check`() {
        val cipher = SecretCipher.fromBase64(key(1))
        val bytes = Base64.getDecoder().decode(cipher.encrypt("geheim").removePrefix("v1:"))
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        assertThrows<SecretDecryptionException> { cipher.decrypt("v1:" + Base64.getEncoder().encodeToString(bytes)) }
    }

    @Test
    fun `missing or invalid key is rejected with a clear message`() {
        assertTrue(assertThrows<InvalidSecretKeyException> { SecretCipher.fromBase64("") }.message!!.contains("not set"))
        assertTrue(assertThrows<InvalidSecretKeyException> { SecretCipher.fromBase64("%%%") }.message!!.contains("Base64"))
        val short = Base64.getEncoder().encodeToString(ByteArray(16))
        assertTrue(assertThrows<InvalidSecretKeyException> { SecretCipher.fromBase64(short) }.message!!.contains("32 bytes"))
    }

    @Test
    fun `failure analyzer names the command to generate a key`() {
        val analysis = InvalidSecretKeyFailureAnalyzer().analyze(RuntimeException(InvalidSecretKeyException("panel.secret-key is not set")))
        assertTrue(analysis!!.action.orEmpty().contains("openssl rand -base64 32"))
    }

    @Test
    fun `setting keys map to their environment variable`() {
        assertEquals("PANEL_SETTING_DISCORD_GUILD_ID", DiscordSettings.GUILD_ID.envName)
        assertEquals("PANEL_SETTING_DISCORD_SENDS_TO_DISCORD", DiscordSettings.SENDS_TO_DISCORD.envName)
        assertEquals("PANEL_SETTING_GENERAL_PANEL_NAME", BrandingSettings.PANEL_NAME.envName)
    }

    @Test
    fun `setting values are validated`() {
        assertTrue(DiscordSettings.GUILD_ID.parse("abc").isFailure)
        assertEquals("123456789012345678", DiscordSettings.GUILD_ID.parse(" 123456789012345678 ").getOrThrow())
        assertTrue(DiscordSettings.SENDS_TO_DISCORD.parse("vielleicht").isFailure)
        assertEquals(false, DiscordSettings.SENDS_TO_DISCORD.parse("off").getOrThrow())
        assertTrue(BrandingSettings.PANEL_NAME.parse("x".repeat(61)).isFailure)
    }
}
