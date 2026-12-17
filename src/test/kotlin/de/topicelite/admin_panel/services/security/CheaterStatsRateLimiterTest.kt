package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.exceptions.CheaterStatsRateLimitExceededException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The limiter protects real money: every manual check uses tokens of the bought quota
 * (`checkUser` 3, `acbans`/`ws` 25 each).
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
        // The message shows as an error banner in the UI and must name the cost.
        assertTrue(ex.userMessage.key == "user.cs.rate.target" && endpoint.tokenCost in ex.userMessage.args,
            "Meldung nennt die Token-Kosten nicht: ${ex.userMessage}")
    }

    @Test
    fun `ein anderer Spieler ist vom Ziel-Cooldown nicht betroffen`() {
        val limiter = CheaterStatsRateLimiter()
        limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = endpoint)
        // Must pass; otherwise nobody could be checked for 60 s after one check.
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

        // Another endpoint delivers other data and may run right after; otherwise a player could
        // not be checked fully in one go.
        limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = CheaterStatsEndpoint.ACBANS)

        assertFailsWith<CheaterStatsRateLimitExceededException> {
            limiter.checkAndRecord(webUserId = 1L, targetDiscordId = DiscordId(100L), endpoint = CheaterStatsEndpoint.ACBANS)
        }
    }
}
