package de.topicelite.admin_panel.driver.controllers.api

import kotlin.test.Test
import kotlin.test.assertEquals

class UserApiSearchTest {

    @Test
    fun `identifier prefixes are stripped, case-insensitively`() {
        assertEquals("abc123", UserApiController.stripIdentifierPrefix("license:abc123"))
        assertEquals("abc123", UserApiController.stripIdentifierPrefix("LICENSE2:abc123"))
        assertEquals("110000", UserApiController.stripIdentifierPrefix("steam:110000"))
        assertEquals("abc", UserApiController.stripIdentifierPrefix("3:abc"))
        assertEquals("Olaf", UserApiController.stripIdentifierPrefix("Olaf"))
    }

    @Test
    fun `only known sort columns reach the query`() {
        assertEquals("fiveMUser.activeIdNumeric", UserApiController.sortColumn(" Status "))
        assertEquals("discordIdLong", UserApiController.sortColumn("discordId"))
        assertEquals("username", UserApiController.sortColumn("password; drop table"))
    }
}
