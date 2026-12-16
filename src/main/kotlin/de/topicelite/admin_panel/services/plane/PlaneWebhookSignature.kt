package de.topicelite.admin_panel.services.plane

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** `X-Plane-Signature`: HMAC-SHA256 over the raw request body, as lower-case hex. */
object PlaneWebhookSignature {
    private const val ALGORITHM = "HmacSHA256"

    fun of(secret: String, body: ByteArray): String {
        val mac = Mac.getInstance(ALGORITHM)
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), ALGORITHM))
        return mac.doFinal(body).joinToString("") { "%02x".format(it) }
    }

    /** No secret means nothing is accepted; the comparison takes the same time for every wrong signature. */
    fun matches(secret: String, body: ByteArray, signature: String?): Boolean {
        if (secret.isBlank() || signature.isNullOrBlank()) return false
        return MessageDigest.isEqual(of(secret, body).toByteArray(), signature.trim().lowercase().toByteArray())
    }
}
