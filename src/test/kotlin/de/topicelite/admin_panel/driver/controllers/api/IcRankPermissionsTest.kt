package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.entities.IcPermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IcRankPermissionsTest {

    @Test
    fun `keys are the field names without can in lower case`() {
        val map = IcRankPermissions.of(IcPermissions(canHighTeamChat = true, canDeletevehicle = true))
        assertEquals(true, map["highteamchat"])
        assertEquals(true, map["deletevehicle"])
        assertEquals(false, map["ban"])
    }

    @Test
    fun `duty exemption travels in the same map`() {
        assertEquals(true, IcRankPermissions.of(IcPermissions(dutyExempt = true))["dutyexempt"])
    }

    @Test
    fun `every key stands for a right that is off by default`() {
        val map = IcRankPermissions.of(IcPermissions())
        assertEquals(58, map.size)
        assertTrue(map.values.none { it })
    }
}
