package de.topicelite.admin_panel.gameserver

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BridgeForbiddenAnswerTest {

    @Test
    fun `takes the address te_bridge saw`() {
        assertEquals("172.21.0.2", BridgeForbiddenAnswer.address("""{"error":"Forbidden","address":"172.21.0.2"}"""))
        assertEquals("fd00::1", BridgeForbiddenAnswer.address("""{"address": "fd00::1", "error": "Forbidden"}"""))
    }

    @Test
    fun `ignores an answer without one`() {
        assertNull(BridgeForbiddenAnswer.address("""{"error":"Forbidden"}"""))
        assertNull(BridgeForbiddenAnswer.address(""))
        assertNull(BridgeForbiddenAnswer.address(null))
    }

    @Test
    fun `takes nothing that is not an address`() {
        assertNull(BridgeForbiddenAnswer.address("""{"address":"<b>click here</b>"}"""))
        assertNull(BridgeForbiddenAnswer.address("""{"address":"panel.example.com"}"""))
    }
}
