package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.services.security.CheaterStatsRoleEntry
import de.topicelite.admin_panel.services.security.CheaterStatsServerEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NotificationTextsTest {

    private val bot = BotTexts.fixed(PanelLanguage.GERMAN)

    @Test
    fun `security ban details name the servers or the account age`() {
        assertEquals("**Erkannte Server:** 2", NotificationTexts.securityBanDetails(bot, emptyMap(), listOf(server(), server())))
        assertEquals(
            "**Benötigtes Account-Alter:** 30 Tage\n**Aktuelles Account-Alter:** 3 Tage",
            NotificationTexts.securityBanDetails(bot, mapOf("minAgeDays" to 30, "accountAgeDays" to 3), null),
        )
    }

    @Test
    fun `server block lists roles with relative time or unknown`() {
        val entry = server(
            CheaterStatsRoleEntry("7", "Cheater", "2026-01-01T00:00:00Z"),
            CheaterStatsRoleEntry("8", "Seller", "kein Datum"),
        )
        assertEquals(
            "**Server 1: Testserver**\n**Server ID:** 42\n- Cheater — <t:1767225600:R> (7)\n- Seller — Unbekannt (8)",
            NotificationTexts.cheaterStatsServer(bot, 0, entry),
        )
        assertTrue(NotificationTexts.cheaterStatsServer(bot, 1, server()).endsWith("Keine Rollen"))
    }

    @Test
    fun `api error details only list what is known`() {
        assertEquals(
            "**Endpunkt:** Suche (`/search`)\n**Fehler:** Ratelimit — HTTP 429\n**Meldung:** zu viele",
            NotificationTexts.apiErrorDetails(bot, "Suche", "/search", "Ratelimit", 429, "zu viele", null, 1),
        )
        assertTrue(NotificationTexts.apiErrorDetails(bot, "a", "b", "c", null, "d", DiscordId(5), 3).endsWith("**Häufigkeit:** 3× in der letzten Stunde"))
    }

    @Test
    fun `response body is cut`() {
        val text = NotificationTexts.responseBody(bot, "x".repeat(5000))
        assertEquals(NotificationTexts.RESPONSE_BODY_MAX, text.count { it == 'x' })
    }

    private fun server(vararg roles: CheaterStatsRoleEntry) =
        CheaterStatsServerEntry(serverId = "42", serverName = "Testserver", roles = roles.toList())
}
