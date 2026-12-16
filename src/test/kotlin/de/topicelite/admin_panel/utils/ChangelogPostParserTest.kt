package de.topicelite.admin_panel.utils

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChangelogPostParserTest {

    private val post = """
        # Changelog 02.07.2026 / 04 Uhr
        ## Folgende Änderungen wurden gemacht:
        🆕 Hinzugefügt | ✏️ Angepasst | 🔧 Fix | ❌ Entfernt
        ### 🖥️ Skripts
        - 🆕 über 300 neue Tattoos
        - ✏️ Blip FIB / Aufzug FIB
        - ✏️ Blip FIB / Aufzug FIB
        ### 🗺️ Maps
        ❌ Galaxy Club Gebäude wurde entfernt
        ### 🚗 Fahrzeuge
        - 🔧 serrstr: **Kickstartweelie** behoben <script>
        -# Example RP | Dev-Team | ||<@&1373034550799761529>||
    """.trimIndent()

    @Test
    fun `Post wird in Bereiche und Zeilen zerlegt`() {
        val p = ChangelogPostParser.parse(post)
        assertEquals(LocalDate.of(2026, 7, 2), p.date)
        assertEquals("04 Uhr", p.time)
        assertEquals(listOf("SCRIPT", "MAPS", "VEHICLE"), p.groups.map { it.key })
        assertEquals(listOf("Skripts", "Maps", "Fahrzeuge"), p.groups.map { it.name })
        assertEquals(2, p.groups[0].items.size, "doppelte Zeile fällt weg")
        assertEquals("NEW", p.groups[0].items[0].type)
        assertEquals("über 300 neue Tattoos", p.groups[0].items[0].html)
        assertEquals("Angepasst", p.groups[0].items[1].label)
        assertEquals("REMOVED", p.groups[1].items[0].type)
        assertEquals("serrstr: <strong>Kickstartweelie</strong> behoben &lt;script&gt;", p.groups[2].items[0].html)
        assertTrue(p.notes.isEmpty(), "Legende und Fußzeile fallen weg: ${p.notes}")
    }
}
