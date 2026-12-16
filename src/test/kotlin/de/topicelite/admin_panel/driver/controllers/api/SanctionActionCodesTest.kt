package de.topicelite.admin_panel.driver.controllers.api

import kotlin.test.Test
import kotlin.test.assertEquals

class SanctionActionCodesTest {

    @Test
    fun `german actions from the SQL become codes, unknown ones pass`() {
        assertEquals("revoked", SanctionsApiController.actionCode("Widerrufen"))
        assertEquals("imported", SanctionsApiController.actionCode("Nachgetragen"))
        assertEquals("Irgendwas", SanctionsApiController.actionCode("Irgendwas"))
    }

    @Test
    fun `note actions come from the audit`() {
        assertEquals("deleted", SanctionsApiController.noteActionCode(deleted = true, lastRevType = 1))
        assertEquals("edited", SanctionsApiController.noteActionCode(deleted = false, lastRevType = 1))
        assertEquals("created", SanctionsApiController.noteActionCode(deleted = false, lastRevType = 0))
    }
}
