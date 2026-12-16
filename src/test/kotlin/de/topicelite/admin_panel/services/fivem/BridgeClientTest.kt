package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.BridgeConnection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BridgeClientTest {

    @Test
    fun `a bridge with address and key is set up`() {
        assertNull(BridgeClient.notSetUp(BridgeConnection("http://fivem:30120/te_bridge", "secret")))
    }

    @Test
    fun `a server without bridge counts as a connection that never went out`() {
        val missingKey = assertNotNull(BridgeClient.notSetUp(BridgeConnection("http://fivem:30120/te_bridge", "")))
        assertTrue(BridgeReplies.isConnectFailure(missingKey))
        assertTrue(missingKey.message.orEmpty().endsWith("(missing: key)"))

        val nothing = assertNotNull(BridgeClient.notSetUp(BridgeConnection("", " ")))
        assertEquals("te_bridge of the main server is not set up (missing: address, key)", nothing.message)
    }
}
