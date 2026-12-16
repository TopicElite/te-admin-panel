package de.topicelite.admin_panel.i18n

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

/** Counters read "1 template" / "1 Vorlage", not "1 templates" (blackbox run 15.12.2026, NAM-003, NAM-006). */
class CountPluralsTest {
    private val messages = PanelMessages(PanelMessageSource())

    private fun text(locale: Locale, key: String, vararg args: Any) = messages.get(UiMessage(key, *args), locale)

    @Test
    fun `counters use the singular for one in both languages`() {
        val cases = mapOf(
            "sanction-templates.count" to listOf("1 Vorlage", "3 Vorlagen", "1 template", "3 templates"),
            "sanction-templates.ace.count" to listOf("1 Vorlage", "3 Vorlagen", "1 template", "3 templates"),
            "cheaterstats.overview.count" to listOf("1 Eintrag", "3 Einträge", "1 entry", "3 entries"),
            "team.whitelist.count" to listOf("1 Eintrag", "3 Einträge", "1 entry", "3 entries"),
            "import.entity.count.temp-ban" to listOf("1 Zeitbann", "3 Zeitbanns", "1 temporary ban", "3 temporary bans"),
            "import.entity.count.user" to listOf("1 neuer Spieler", "3 neue Spieler", "1 new player", "3 new players"),
            "fivem.common.items" to listOf("1 Item", "3 Items", "1 item", "3 items"),
            "inventory.db.import.result" to listOf("1 Item als Entwurf übernommen.", "3 Items als Entwurf übernommen.", "1 item taken over as drafts.", "3 items taken over as drafts."),
        )
        cases.forEach { (key, expected) ->
            assertEquals(expected[0], text(Locale.GERMAN, key, 1), key)
            assertEquals(expected[1], text(Locale.GERMAN, key, 3), key)
            assertEquals(expected[2], text(Locale.ENGLISH, key, 1), key)
            assertEquals(expected[3], text(Locale.ENGLISH, key, 3), key)
        }
    }

    @Test
    fun `the folder check of the connection test counts its entries`() {
        assertEquals("/srv gelesen, 1 Eintrag.", text(Locale.GERMAN, "server.check.folder.ok", "/srv", 1))
        assertEquals("/srv gelesen, keine Einträge.", text(Locale.GERMAN, "server.check.folder.ok", "/srv", 0))
        assertEquals("/srv read, 12 entries.", text(Locale.ENGLISH, "server.check.folder.ok", "/srv", 12))
    }
}
