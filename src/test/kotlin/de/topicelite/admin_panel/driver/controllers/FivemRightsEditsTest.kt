package de.topicelite.admin_panel.driver.controllers

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FivemRightsEditsTest {

    @Test
    fun `error text is url encoded for the query`() {
        assertEquals(
            "Charakter+geh%C3%B6rt+nicht+zu+diesem+Benutzer",
            FivemRightsEdits.errorQueryValue(IllegalArgumentException("Charakter gehört nicht zu diesem Benutzer")),
        )
    }

    @Test
    fun `missing message falls back to a generic word`() {
        assertEquals("Fehler", FivemRightsEdits.errorQueryValue(IllegalStateException()))
    }

    @Test
    fun `a character belongs to the user only through one of his licenses`() {
        val licenses = setOf("license:abc123", "license:")
        assertTrue(WebUserController.isCharOfLicenses(licenses, "char2:abc123"))
        assertFalse(WebUserController.isCharOfLicenses(licenses, "char2:def456"))
        assertFalse(WebUserController.isCharOfLicenses(licenses, "char2:"))
    }
}
