package de.topicelite.admin_panel.services.plane

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaneWebhookSignatureTest {

    private val body = """{"event":"issue","data":{"name":"Umlaute äöü"}}""".toByteArray(Charsets.UTF_8)

    @Test
    fun `known HMAC-SHA256 value`() {
        // RFC 4231, test case 2
        assertEquals(
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            PlaneWebhookSignature.of("Jefe", "what do ya want for nothing?".toByteArray()),
        )
    }

    @Test
    fun `accepts the signature of the raw bytes, also in upper case`() {
        val signature = PlaneWebhookSignature.of("secret", body)
        assertTrue(PlaneWebhookSignature.matches("secret", body, signature))
        assertTrue(PlaneWebhookSignature.matches("secret", body, signature.uppercase()))
    }

    @Test
    fun `rejects without secret, without signature or with a changed body`() {
        val signature = PlaneWebhookSignature.of("secret", body)
        assertFalse(PlaneWebhookSignature.matches("", body, signature))
        assertFalse(PlaneWebhookSignature.matches("secret", body, null))
        assertFalse(PlaneWebhookSignature.matches("secret", body + 1, signature))
        assertFalse(PlaneWebhookSignature.matches("other", body, signature))
    }
}
