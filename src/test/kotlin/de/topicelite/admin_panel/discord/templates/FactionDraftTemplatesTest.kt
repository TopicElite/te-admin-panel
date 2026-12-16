package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.i18n.PanelLanguage
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * The faction announcement drafts moved from the code into the templates `FACTION_*`: the German default renders the
 * text the code wrote before, and optional parts drop with their line.
 */
class FactionDraftTemplatesTest {

    private fun render(kind: TemplateKind, values: Map<String, String>) =
        TemplateRenderer.render(kind.defaults(PanelLanguage.GERMAN), values)

    @Test
    fun `the German warn draft is the text from before`() {
        val label = TemplateTexts.value(PanelLanguage.GERMAN, "faction.warn-label", mapOf("n" to "3"))
        val message = render(
            DiscordMessageKind.FACTION_WARN,
            mapOf("faction.name" to "Ballas", "warn.label" to label, "reason" to "RDM", "warn.days" to "14", "warn.until" to "16.12.2026"),
        )
        assertEquals("Ballas – 3. Fraktionswarn", message.title)
        assertEquals(
            "**Ballas** erhält hiermit **3. Fraktionswarn**.\n\n**Grund:** RDM\n**Warndauer:** **14 Tage** (bis **16.12.2026**)\n\nMit freundlichen Grüßen,",
            message.description,
        )
    }

    @Test
    fun `the founding draft drops the protection line without protection`() {
        val message = render(DiscordMessageKind.FACTION_FOUNDING, mapOf("faction.name" to "Vagos", "trial.days" to "14", "protection.until" to ""))
        assertEquals("Vagos – offiziell", message.title)
        assertEquals(
            "**Vagos** sind hiermit **offiziell** und erhalten eine Testphase von **14 Tagen**!\n\n\nMit freundlichen Grüßen,",
            message.description,
        )
    }

    @Test
    fun `the alliance draft keeps only what is set`() {
        val state = TemplateTexts.value(PanelLanguage.GERMAN, "faction.alliance.ended", mapOf("ended" to "05.12.2026"))
        val message = render(
            DiscordMessageKind.FACTION_ALLIANCE,
            mapOf("faction.a" to "Ballas", "faction.b" to "Vagos", "alliance.state" to state, "conditions" to "", "reason" to "Streit"),
        )
        assertEquals("Ballas x Vagos", message.title)
        assertEquals("**Ballas** x **Vagos**\n\nBündnis ist **beendet** (**05.12.2026**)\n\n\n**Grund:** Streit", message.description)
    }

    @Test
    fun `the in-game warn titles keep the old German words`() {
        assertEquals("Du wurdest verwarnt", GameTextKind.INGAME_WARNED.defaults(PanelLanguage.GERMAN).description)
        assertEquals("Du wurdest verbal verwarnt", GameTextKind.INGAME_WARNED_VERBAL.defaults(PanelLanguage.GERMAN).description)
        assertEquals("Du wurdest gebannt", GameTextKind.INGAME_BANNED.defaults(PanelLanguage.GERMAN).description)
    }
}
