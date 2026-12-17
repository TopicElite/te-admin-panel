package de.topicelite.admin_panel.settings

import org.springframework.mock.env.MockEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A setting with `explicitChoice` (the system time zone) tells "chosen" apart from "left at the default". */
class ExplicitChoiceSettingTest {
    private val zone = TimeZoneSettings.TIME_ZONE

    @Test
    fun `the default alone is not chosen and the form shows the field empty`() {
        val settings = TestSettings.service()
        assertFalse(settings.isSet(zone))
        assertEquals("UTC", settings.get(zone))
        assertEquals("", settings.view(zone).displayValue)
        assertNull(settings.update(zone, "", "Test"))
        assertFalse(settings.isSet(zone), "an empty field leaves the zone unchosen")
    }

    @Test
    fun `saving the default on purpose counts as chosen`() {
        val settings = TestSettings.service(zone to "UTC")
        assertTrue(settings.isSet(zone))
        assertEquals("UTC", settings.get(zone))
        assertEquals("UTC", settings.view(zone).displayValue)
    }

    @Test
    fun `the environment pre-fill counts as chosen, UTC included`() {
        val env = MockEnvironment().withProperty(zone.envName, "UTC")
        assertEquals("PANEL_SETTING_GENERAL_TIME_ZONE", zone.envName)
        assertTrue(TestSettings.service(environment = env).isSet(zone))
    }

    @Test
    fun `other settings still store nothing when the default is saved`() {
        val settings = TestSettings.service(LanguageSettings.DEFAULT_LANGUAGE to "en")
        assertFalse(settings.isSet(LanguageSettings.DEFAULT_LANGUAGE))
    }
}
