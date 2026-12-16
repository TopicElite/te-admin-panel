package de.topicelite.admin_panel.services.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AllRightsGroupServiceTest {

    @Test
    fun `a member of the configured group has all rights`() {
        assertTrue(AllRightsGroupService.matches("superadmin", listOf("superadmin")))
        assertTrue(AllRightsGroupService.matches("superadmin", listOf("admin", "superadmin")))
        assertTrue(AllRightsGroupService.matches(" owner ", listOf("owner")))
    }

    @Test
    fun `an empty setting gives nobody all rights`() {
        assertFalse(AllRightsGroupService.matches("", listOf("superadmin")))
        assertFalse(AllRightsGroupService.matches("  ", listOf("")))
    }

    @Test
    fun `other groups and other spellings do not count`() {
        assertFalse(AllRightsGroupService.matches("superadmin", listOf("admin")))
        assertFalse(AllRightsGroupService.matches("superadmin", listOf("SuperAdmin")))
        assertFalse(AllRightsGroupService.matches("superadmin", emptyList()))
    }
}
