package de.topicelite.admin_panel.driver.controllers

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every spelling of the "no permission" marker pages redirect with makes the dashboard say why. */
class DashboardNoPermissionTest {

    @Test
    fun `the markers of all pages count, other parameters not`() {
        listOf("NoPermission", "noPermission", "NoPermissionWebUser", "noPermissionUserSanctionsActivity", "NoPermissionTemplates")
            .forEach { assertTrue(DashboardController.isNoPermissionRedirect(listOf(it)), it) }
        assertFalse(DashboardController.isNoPermissionRedirect(emptyList()))
        assertFalse(DashboardController.isNoPermissionRedirect(listOf("rateLimitExceeded", "permission")))
    }
}
