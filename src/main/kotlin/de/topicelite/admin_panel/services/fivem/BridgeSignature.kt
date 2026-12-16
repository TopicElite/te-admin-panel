package de.topicelite.admin_panel.services.fivem

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signature of the traffic between panel and te_bridge (scheme `TE1`, both directions).
 *
 * Signed text: `TE1\n<METHOD>\n<path with query>\n<unix seconds>\n<nonce>\n<hex sha256 of the body>`,
 * signature = lowercase hex HMAC-SHA256 with the bridge key of the server. The key never travels; the
 * same code runs in Lua (`te_bridge/server/core/http.lua`), test vectors in `docs/bridge-api.md`.
 */
object BridgeSignature {
    const val TIMESTAMP_HEADER = "X-TE-Timestamp"
    const val NONCE_HEADER = "X-TE-Nonce"
    const val SIGNATURE_HEADER = "X-TE-Signature"

    /** Allowed difference between the clocks of panel and game server, in seconds. */
    const val WINDOW_SECONDS = 120L

    private const val SCHEME = "TE1"
    private const val ALGORITHM = "HmacSHA256"
    private val NONCE_PATTERN = Regex("[A-Za-z0-9-]{8,64}")
    private val random = SecureRandom()

    fun bodyHash(body: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(body))

    fun sign(key: String, method: String, pathWithQuery: String, timestamp: Long, nonce: String, bodyHash: String): String {
        val text = listOf(SCHEME, method.uppercase(), pathWithQuery, timestamp.toString(), nonce, bodyHash).joinToString("\n")
        val mac = Mac.getInstance(ALGORITHM)
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), ALGORITHM))
        return hex(mac.doFinal(text.toByteArray(Charsets.UTF_8)))
    }

    /** Constant-time comparison of a received signature with the expected one. */
    fun matches(expected: String, received: String?): Boolean =
        received != null && MessageDigest.isEqual(expected.toByteArray(Charsets.US_ASCII), received.lowercase().toByteArray(Charsets.US_ASCII))

    fun isValidNonce(nonce: String?): Boolean = nonce != null && NONCE_PATTERN.matches(nonce)

    fun newNonce(): String = ByteArray(12).also(random::nextBytes).let(::hex)

    /** The three headers for an outgoing request. */
    fun headers(key: String, method: String, pathWithQuery: String, body: ByteArray, nowSeconds: Long): Map<String, String> {
        val nonce = newNonce()
        return mapOf(
            TIMESTAMP_HEADER to nowSeconds.toString(),
            NONCE_HEADER to nonce,
            SIGNATURE_HEADER to sign(key, method, pathWithQuery, nowSeconds, nonce, bodyHash(body)),
        )
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
