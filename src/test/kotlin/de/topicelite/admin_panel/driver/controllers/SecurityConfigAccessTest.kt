package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUserPermissions
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecurityConfigAccessTest {

    @Test
    fun `viewing alone opens the security configuration`() {
        assertTrue(SecurityConfigAccess.canView(WebUserPermissions(canViewSecurityConfig = true)))
    }

    @Test
    fun `editing includes viewing`() {
        assertTrue(SecurityConfigAccess.canView(WebUserPermissions(canEditSecurityConfig = true)))
    }

    @Test
    fun `without either right the pages stay closed`() {
        assertFalse(SecurityConfigAccess.canView(WebUserPermissions()))
    }
}
