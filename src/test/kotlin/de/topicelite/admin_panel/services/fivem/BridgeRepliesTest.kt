package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import org.apache.hc.client5.http.ConnectTimeoutException
import org.springframework.web.client.ResourceAccessException
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BridgeRepliesTest {

    @Test
    fun `error reason comes from the json body, else from the raw text`() {
        assertEquals("job_in_use", BridgeReplies.errorReason("""{"error":"job_in_use"}"""))
        assertEquals("kaputt", BridgeReplies.errorReason("kaputt"))
        assertEquals(BridgeReplies.DEFAULT_REJECTION, BridgeReplies.errorReason(""))
        assertEquals(BridgeReplies.DEFAULT_REJECTION, BridgeReplies.errorReason(null))
        assertEquals("x".repeat(BridgeReplies.PREVIEW_LENGTH), BridgeReplies.errorReason("x".repeat(500)))
    }

    @Test
    fun `anticheat unban is read from the body, not from the status`() {
        assertEquals(AntiCheatUnbanStatus.OK, BridgeReplies.antiCheatUnban("""{"success":true}""").status)
        val unknown = BridgeReplies.antiCheatUnban("""{"success":false,"error":"${BridgeReplies.UNBAN_RETURNED_FALSE}"}""")
        assertEquals(AntiCheatUnbanStatus.NOT_FOUND, unknown.status)
        val failed = BridgeReplies.antiCheatUnban("""{"success":false,"error":"No such export unbanPlayer"}""")
        assertEquals(AntiCheatUnbanStatus.FAILED, failed.status)
        assertEquals("No such export unbanPlayer", failed.error)
        assertEquals("success=false", BridgeReplies.antiCheatUnban("""{"success":false}""").error)
        assertEquals("Unlesbare Antwort: <html>", BridgeReplies.antiCheatUnban("<html>").error)
    }

    @Test
    fun `bundle grant needs success true`() {
        assertEquals(BundleGrantCallResult.Ok(online = true, slot = 4),
            BridgeReplies.bundleGrant("""{"success":true,"online":true,"slot":4}"""))
        assertEquals(BundleGrantCallResult.Ok(online = false, slot = null),
            BridgeReplies.bundleGrant("""{"success":true,"online":false,"slot":"4"}"""))
        assertNull(BridgeReplies.bundleGrant("""{"success":false}"""))
        assertNull(BridgeReplies.bundleGrant("nicht json"))
    }

    @Test
    fun `stash removal distinguishes loaded from not loaded`() {
        assertEquals(StashRemoveCallResult.Removed(2), BridgeReplies.stashRemove("""{"success":true,"loaded":true,"removed":2}""", 5))
        assertEquals(StashRemoveCallResult.Removed(5), BridgeReplies.stashRemove("""{"success":true,"loaded":true}""", 5))
        assertEquals(StashRemoveCallResult.NotLoaded, BridgeReplies.stashRemove("""{"success":true,"loaded":false}""", 5))
        assertNull(BridgeReplies.stashRemove("""{"loaded":true}""", 5))
    }

    @Test
    fun `only a failed connection counts as nothing happened`() {
        assertTrue(BridgeReplies.isConnectFailure(ResourceAccessException("x", ConnectException("refused"))))
        assertTrue(BridgeReplies.isConnectFailure(ResourceAccessException("x", ConnectTimeoutException("slow"))))
        assertFalse(BridgeReplies.isConnectFailure(ResourceAccessException("x", SocketTimeoutException("read"))))
    }

    @Test
    fun `query string skips null values and encodes the rest`() {
        assertEquals("a=1&c=x+y%26z", BridgeClient.queryString(mapOf("a" to 1, "b" to null, "c" to "x y&z")))
        assertEquals("", BridgeClient.queryString(emptyMap()))
    }
}
