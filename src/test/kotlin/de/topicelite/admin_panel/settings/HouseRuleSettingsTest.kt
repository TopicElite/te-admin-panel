package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.services.livemap.MapLocation
import de.topicelite.admin_panel.services.livemap.MapLocations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HouseRuleSettingsTest {

    @Test
    fun `the defaults are neutral`() {
        val settings = TestSettings.service()
        assertEquals("", settings.get(HouseRuleSettings.KEEP_PLATE_PATTERN))
        assertEquals(0, settings.get(HouseRuleSettings.FACTION_BASE_SLOTS))
        assertEquals(0, settings.get(HouseRuleSettings.FACTION_MAX_EXTRA_SLOTS))
        assertEquals(emptyList(), settings.get(HouseRuleSettings.MAP_LOCATIONS))
        assertEquals("", settings.get(HouseRuleSettings.ALL_RIGHTS_GROUP))
    }

    @Test
    fun `the all-rights group is an ACE group name`() {
        assertTrue(HouseRuleSettings.ALL_RIGHTS_GROUP.parse("superadmin").isSuccess)
        assertTrue(HouseRuleSettings.ALL_RIGHTS_GROUP.parse("group.admin_2").isSuccess)
        assertTrue(HouseRuleSettings.ALL_RIGHTS_GROUP.parse("").isSuccess)
        assertTrue(HouseRuleSettings.ALL_RIGHTS_GROUP.parse("super admin").isFailure)
        assertTrue(HouseRuleSettings.ALL_RIGHTS_GROUP.parse("a".repeat(65)).isFailure)
    }

    @Test
    fun `the plate pattern must be a regular expression`() {
        assertTrue(HouseRuleSettings.KEEP_PLATE_PATTERN.parse("[A-Z]{2}[0-9]{6}").isSuccess)
        assertTrue(HouseRuleSettings.KEEP_PLATE_PATTERN.parse("").isSuccess)
        assertTrue(HouseRuleSettings.KEEP_PLATE_PATTERN.parse("[A-Z").isFailure)
    }

    @Test
    fun `map locations are Name, X and Y`() {
        assertEquals(
            listOf(MapLocation("Police", 461.2, -1006.8), MapLocation("Hospital", -323.0, -593.0)),
            HouseRuleSettings.MAP_LOCATIONS.parse("Police|461.2|-1006.8, Hospital | -323 | -593").getOrThrow().let(MapLocations::parseAll),
        )
        assertTrue(HouseRuleSettings.MAP_LOCATIONS.parse("Police|461.2").isFailure)
        assertTrue(HouseRuleSettings.MAP_LOCATIONS.parse("Police|east|-1006.8").isFailure)
        assertNull(MapLocations.parse("|1|2"))
        assertNull(MapLocations.parse("Far|99999|0"))
    }

    @Test
    fun `slot settings stay in range`() {
        assertTrue(HouseRuleSettings.FACTION_BASE_SLOTS.parse("15").isSuccess)
        assertTrue(HouseRuleSettings.FACTION_BASE_SLOTS.parse("-1").isFailure)
    }
}
