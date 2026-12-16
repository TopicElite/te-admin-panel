package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.enums.DesignAccent
import de.topicelite.admin_panel.enums.DesignCorners
import de.topicelite.admin_panel.enums.DesignDensity
import de.topicelite.admin_panel.enums.DesignTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Die Design-Defaults SIND das bisherige Aussehen des Panels (Pure Black, harte Kanten,
 * Akzent des Panels, komfortable Dichte). Ein geaenderter Default wuerde das Erscheinungsbild aller
 * Bestandsnutzer ohne deren Zutun umstellen — und muesste zusaetzlich die SQL-Defaults in den
 * `columnDefinition`s von WebUser sowie die `:root`-Werte in main.css nachziehen.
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
        // Das Inline-Skript der Head-Fragmente setzt name().lowercase() als data-Attribut;
        // main.css selektiert exakt diese Strings. Umbenennen bricht die Kopplung still.
        assertEquals("pure_black", DesignTheme.PURE_BLACK.name.lowercase())
        assertEquals("rounded", DesignCorners.ROUNDED.name.lowercase())
        assertEquals("panel", DesignAccent.PANEL.name.lowercase())
        assertEquals("crimson", DesignAccent.CRIMSON.name.lowercase())
        assertEquals("compact", DesignDensity.COMPACT.name.lowercase())
    }
}
