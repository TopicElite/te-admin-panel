package de.topicelite.admin_panel.settings

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts secret settings with AES-256-GCM and the master key from `panel.secret-key`.
 *
 * Stored form: `v1:` + Base64(12-byte IV ‖ ciphertext ‖ 16-byte tag). A fresh random IV per value,
 * so the same secret never produces the same text twice. A wrong key or a tampered value fails the
 * GCM tag check ([decrypt] throws [SecretDecryptionException]) instead of returning garbage.
 */
class SecretCipher private constructor(private val key: SecretKeySpec) {

    fun encrypt(plain: String): String {
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.getEncoder().encodeToString(iv + sealed)
    }

    fun decrypt(stored: String): String {
        if (!stored.startsWith(PREFIX)) throw SecretDecryptionException("unknown format")
        val bytes = runCatching { Base64.getDecoder().decode(stored.removePrefix(PREFIX)) }
            .getOrElse { throw SecretDecryptionException("not Base64") }
        if (bytes.size <= IV_BYTES) throw SecretDecryptionException("too short")
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            throw SecretDecryptionException("wrong panel.secret-key or tampered value")
        }
    }

    /** Never prints the key. */
    override fun toString(): String = "SecretCipher(AES-256-GCM)"

    companion object {
        private const val PREFIX = "v1:"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val KEY_BYTES = 32
        private val random = SecureRandom()

        /** Builds the cipher from the Base64 property value or throws [InvalidSecretKeyException]. */
        fun fromBase64(value: String?): SecretCipher {
            if (value.isNullOrBlank()) throw InvalidSecretKeyException("panel.secret-key is not set")
            val bytes = runCatching { Base64.getDecoder().decode(value.trim()) }
                .getOrElse { throw InvalidSecretKeyException("panel.secret-key is not valid Base64") }
            if (bytes.size != KEY_BYTES) {
                throw InvalidSecretKeyException("panel.secret-key must decode to $KEY_BYTES bytes, but has ${bytes.size}")
            }
            return SecretCipher(SecretKeySpec(bytes, "AES"))
        }
    }
}

class InvalidSecretKeyException(message: String) : IllegalStateException(message)

class SecretDecryptionException(message: String) : IllegalStateException(message)

@Configuration
class SecretCipherConfig {
    @Bean
    fun secretCipher(@Value("\${panel.secret-key:}") secretKey: String): SecretCipher = SecretCipher.fromBase64(secretKey)
}

/** Turns a missing or broken `panel.secret-key` into a readable start-up error with the fix. */
class InvalidSecretKeyFailureAnalyzer : AbstractFailureAnalyzer<InvalidSecretKeyException>() {
    override fun analyze(rootFailure: Throwable, cause: InvalidSecretKeyException): FailureAnalysis =
        FailureAnalysis(
            "${cause.message}. The panel encrypts secret settings with this key and does not start without it.",
            "Generate a key once and keep it (losing it makes stored secrets unreadable):\n\n" +
                "    openssl rand -base64 32\n\n" +
                "Set it as the environment variable PANEL_SECRET_KEY (or the property panel.secret-key).",
            cause,
        )
}
