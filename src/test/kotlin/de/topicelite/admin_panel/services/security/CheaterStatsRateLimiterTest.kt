package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.exceptions.CheaterStatsRateLimitExceededException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Der Limiter schuetzt bares Geld: jede manuelle Pruefung verbraucht Tokens aus dem gekauften
 * Kontingent (`checkUser` 3, `acbans`/`ws` je 25). Vor v1.49.6 war der Button ungebremst.
 */
class CheaterStatsRateLimiterTest {

    private val endpoint = CheaterStatsEndpoint.CHECK_USER

    @Test
    fun `dieselbe Pruefung zweimal hintereinander wird abgelehnt`() {
        val limiter = CheaterStatsRateLimiter()
        limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = endpoint)

        val ex = assertFailsWith<CheaterStatsRateLimitExceededException> {
            limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = endpoint)
        }
        // Die Meldung landet als Fehlerbanner in der UI und muss die Kosten benennen.
        assertTrue(ex.userMessage.key == "user.cs.rate.target" && endpoint.tokenCost in ex.userMessage.args,
            "Meldung nennt die Token-Kosten nicht: ${ex.userMessage}")
    }

    @Test
    fun `ein anderer Spieler ist vom Ziel-Cooldown nicht betroffen`() {
        val limiter = CheaterStatsRateLimiter()
        limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = endpoint)
        // Muss durchgehen — sonst koennte man nach einer Pruefung 60 s lang niemanden mehr pruefen.
        limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(200L), endpoint = endpoint)
    }

    @Test
    fun `zwei Personen behindern sich nicht gegenseitig`() {
        val limiter = CheaterStatsRateLimiter()
        limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = endpoint)
        limiter.checkAndRecord(webUserId = 2L, targetDiscordId = DiscordId(100L), endpoint = endpoint)
    }

    @Test
    fun `die Personen-Grenze greift ueber verschiedene Spieler hinweg`() {
        val limiter = CheaterStatsRateLimiter()
        repeat(CheaterStatsRateLimiter.PER_USER_LIMIT) { i ->
            limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(1000L + i), endpoint = endpoint)
        }

        assertFailsWith<CheaterStatsRateLimitExceededException> {
            limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(9999L), endpoint = endpoint)
        }
    }

    @Test
    fun `der Ziel-Cooldown gilt je Endpunkt`() {
        val limiter = CheaterStatsRateLimiter()
        limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = CheaterStatsEndpoint.CHECK_USER)

        // Ein anderer Endpunkt liefert andere Daten und muss direkt danach laufen duerfen —
        // sonst koennte man einen Spieler nicht in einem Zug vollstaendig pruefen.
        limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = CheaterStatsEndpoint.ACBANS)

        assertFailsWith<CheaterStatsRateLimitExceededException> {
            limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = CheaterStatsEndpoint.ACBANS)
        }
    }
}
