package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.DesignAccent
import de.topicelite.admin_panel.enums.DesignCorners
import de.topicelite.admin_panel.enums.DesignDensity
import de.topicelite.admin_panel.enums.DesignTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The design defaults ARE the panel's standard look (pure black, hard edges, panel accent,
 * comfortable density). A changed default would switch the look of all existing users without
 * their doing, and would also need the SQL defaults in the `columnDefinition`s of WebUser and the
 * `:root` values in main.css to follow.
 */
class DesignPreferenceTest {

    @Test
    fun `neue WebUser sehen das bisherige Design`() {
        val webUser = WebUser()
        assertEquals(DesignTheme.PURE_BLACK, webUser.designTheme)
        assertEquals(DesignCorners.SHARP, webUser.designCorners)
        assertEquals(DesignAccent.PANEL, webUser.designAccent)
        assertEquals(DesignDensity.COMFORTABLE, webUser.designDensity)
    }

    @Test
    fun `Enum-Namen passen zu den data-Attribut-Selektoren im CSS`() {
        // The inline script of the head fragments sets name().lowercase() as a data attribute;
        // main.css selects exactly these strings. Renaming silently breaks the coupling.
        assertEquals("pure_black", DesignTheme.PURE_BLACK.name.lowercase())
        assertEquals("rounded", DesignCorners.ROUNDED.name.lowercase())
        assertEquals("panel", DesignAccent.PANEL.name.lowercase())
        assertEquals("crimson", DesignAccent.CRIMSON.name.lowercase())
        assertEquals("compact", DesignDensity.COMPACT.name.lowercase())
    }
}
