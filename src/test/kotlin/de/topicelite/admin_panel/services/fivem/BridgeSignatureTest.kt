package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.ServerKey
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The vectors were computed with te_bridge/server/core/crypto.lua and cross-checked with Python's hmac;
 * they also stand in docs/bridge-api.md. A change here breaks every running bridge.
 */
class BridgeSignatureTest {

    private val key = "test-bridge-key"
    private val timestamp = 1764633600L
    private val nonce = "0123456789abcdef"

    @Test
    fun `signs a GET without body like the Lua bridge`() {
        val signature = BridgeSignature.sign(key, "GET", "/v1/player/kick?source=1&reason=Test+kick", timestamp, nonce,
            BridgeSignature.bodyHash(ByteArray(0)))

        assertEquals("e8a25f24207e277c2e4633404a7540d761bb2b6983f0ae99069dadab6eb26fcb", signature)
    }

    @Test
    fun `signs a POST with body like the Lua bridge`() {
        val body = """{"playerName":"Max"}""".toByteArray()

        assertEquals("abb43c9ba026caf0aca2e6b10f26aa9947404147b86414aef302cc44fd33d65e", BridgeSignature.bodyHash(body))
        assertEquals("f768c0a2c14ec69df9c500e70ed7cc712f74a74a842f415657dc56341c2ed0b4",
            BridgeSignature.sign(key, "POST", "/api/fivem/player/join", timestamp, nonce, BridgeSignature.bodyHash(body)))
    }

    @Test
    fun `a changed path, body or key gives another signature`() {
        val hash = BridgeSignature.bodyHash(ByteArray(0))
        val original = BridgeSignature.sign(key, "GET", "/v1/player/kick?source=1", timestamp, nonce, hash)

        assertFalse(BridgeSignature.matches(original, BridgeSignature.sign(key, "GET", "/v1/player/kick?source=2", timestamp, nonce, hash)))
        assertFalse(BridgeSignature.matches(original, BridgeSignature.sign("other-key", "GET", "/v1/player/kick?source=1", timestamp, nonce, hash)))
        assertFalse(BridgeSignature.matches(original, BridgeSignature.sign(key, "GET", "/v1/player/kick?source=1", timestamp + 1, nonce, hash)))
        assertTrue(BridgeSignature.matches(original, original.uppercase()))
        assertFalse(BridgeSignature.matches(original, null))
    }

    @Test
    fun `headers carry timestamp, nonce and a matching signature, never the key`() {
        val headers = BridgeSignature.headers(key, "GET", "/v1/server/health", ByteArray(0), timestamp)
        val nonce = headers.getValue(BridgeSignature.NONCE_HEADER)

        assertTrue(BridgeSignature.isValidNonce(nonce))
        assertEquals(timestamp.toString(), headers[BridgeSignature.TIMESTAMP_HEADER])
        assertEquals(BridgeSignature.sign(key, "GET", "/v1/server/health", timestamp, nonce, BridgeSignature.bodyHash(ByteArray(0))),
            headers[BridgeSignature.SIGNATURE_HEADER])
        assertFalse(headers.values.any { it.contains(key) })
    }

    @Test
    fun `replay guard refuses an old timestamp and a nonce seen twice`() {
        val guard = BridgeReplayGuard()

        assertEquals(BridgeReplayGuard.Verdict.FRESH, guard.check(ServerKey("main"), timestamp, nonce, timestamp + 10))
        assertEquals(BridgeReplayGuard.Verdict.REPLAY, guard.check(ServerKey("main"), timestamp, nonce, timestamp + 20))
        assertEquals(BridgeReplayGuard.Verdict.FRESH, guard.check(ServerKey("test"), timestamp, nonce, timestamp + 20))
        assertEquals(BridgeReplayGuard.Verdict.CLOCK_SKEW, guard.check(ServerKey("main"), timestamp, "fedcba9876543210", timestamp + 121))
    }
}
