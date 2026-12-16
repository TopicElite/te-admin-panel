package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.entities.CheaterStatsConfig
import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.enums.CheaterStatsCheckMode
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.repositories.CheaterStatsConfigRepository
import de.topicelite.admin_panel.repositories.CheaterStatsEndpointPolicyRepository
import de.topicelite.admin_panel.repositories.CheaterStatsThresholdRepository
import de.topicelite.admin_panel.time.utcNow
import org.mockito.Mockito.mock
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wann ein Endpunkt bei **diesem** Connect laeuft.
 *
 * Beide Fehlrichtungen kosten etwas: laeuft ein Endpunkt zu oft, verbrennt jeder Reconnect
 * Tokens aus einem gekauften Kontingent; laeuft er zu selten, kommt ein Spieler ungeprueft
 * herein. Die Stufe `AUTO_ON_FIRST_CONNECT` haengt bewusst an **zwei** Bedingungen — der
 * Snapshot-Guard ist kein Beiwerk, sondern das, was einen abgewiesenen Spieler daran hindert,
 * durch blosses Reconnecten beliebig viele Abrufe auszuloesen (`firstJoin` bleibt dabei `null`).
 */
class CheaterStatsConnectEligibilityTest {

    private val service = CheaterStatsPolicyService(
        mock(CheaterStatsConfigRepository::class.java),
        mock(CheaterStatsEndpointPolicyRepository::class.java),
        mock(CheaterStatsThresholdRepository::class.java),
        mock(CheaterStatsUsageService::class.java),
    )

    private fun policy(endpoint: CheaterStatsEndpoint, mode: CheaterStatsCheckMode) =
        CheaterStatsEndpointPolicy(endpoint = endpoint, mode = mode)

    @Test
    fun `automatisch beim Verbinden laeuft bei jedem Connect`() {
        val p = policy(CheaterStatsEndpoint.CHECK_USER, CheaterStatsCheckMode.AUTO_ON_CONNECT)

        assertTrue(service.runsOnThisConnect(p, firstConnect = true, alreadyChecked = emptySet()))
        assertTrue(service.runsOnThisConnect(p, firstConnect = false, alreadyChecked = emptySet()))
        assertTrue(
            service.runsOnThisConnect(p, firstConnect = false, alreadyChecked = setOf(CheaterStatsEndpoint.CHECK_USER)),
            "ein frueheres Ergebnis darf die Stufe AUTO_ON_CONNECT nicht abschalten",
        )
    }

    @Test
    fun `nur erster Connect laeuft genau einmal`() {
        val p = policy(CheaterStatsEndpoint.OCEAN, CheaterStatsCheckMode.AUTO_ON_FIRST_CONNECT)

        assertTrue(
            service.runsOnThisConnect(p, firstConnect = true, alreadyChecked = emptySet()),
            "neuer Spieler, noch kein Ergebnis -> laeuft",
        )
        assertFalse(
            service.runsOnThisConnect(p, firstConnect = false, alreadyChecked = emptySet()),
            "Bestandsspieler wird nie nachtraeglich automatisch geprueft",
        )
        assertFalse(
            service.runsOnThisConnect(p, firstConnect = true, alreadyChecked = setOf(CheaterStatsEndpoint.OCEAN)),
            "abgewiesener Spieler bleibt 'neu' — der zweite Versuch darf keine Tokens mehr kosten",
        )
        assertTrue(
            service.runsOnThisConnect(p, firstConnect = true, alreadyChecked = setOf(CheaterStatsEndpoint.ACBANS)),
            "ein Ergebnis eines ANDEREN Endpunkts sperrt diesen hier nicht",
        )
    }

    @Test
    fun `abgeschaltete Stufen laufen nie automatisch`() {
        listOf(CheaterStatsCheckMode.DISABLED, CheaterStatsCheckMode.MANUAL_ONLY).forEach { mode ->
            val p = policy(CheaterStatsEndpoint.THREADSCORE, mode)
            assertFalse(service.runsOnThisConnect(p, firstConnect = true, alreadyChecked = emptySet()), mode.name)
            assertFalse(service.runsOnThisConnect(p, firstConnect = false, alreadyChecked = emptySet()), mode.name)
        }
    }

    @Test
    fun `Kostenbudget schlaegt auch die Stufe nur erster Connect`() {
        val config = CheaterStatsConfig().apply {
            connectTokenBudget = 5
            recheckCooldownMinutes = 0
        }
        val policies = mapOf(
            // 25 Tokens — liegt ueber dem Budget und darf auch einmalig nicht laufen.
            CheaterStatsEndpoint.ACBANS to policy(CheaterStatsEndpoint.ACBANS, CheaterStatsCheckMode.AUTO_ON_FIRST_CONNECT),
            // 2 Tokens
            CheaterStatsEndpoint.OCEAN to policy(CheaterStatsEndpoint.OCEAN, CheaterStatsCheckMode.AUTO_ON_FIRST_CONNECT),
            // 4 Tokens, laeuft immer
            CheaterStatsEndpoint.THREADSCORE to policy(CheaterStatsEndpoint.THREADSCORE, CheaterStatsCheckMode.AUTO_ON_CONNECT),
        )

        assertEquals(
            listOf(CheaterStatsEndpoint.OCEAN, CheaterStatsEndpoint.THREADSCORE),
            service.resolveConnectEndpoints(config, policies, firstConnect = true, lastChecked = emptyMap()),
            "aufsteigend nach Kosten, ACBANS faellt am Budget heraus",
        )
        assertEquals(
            listOf(CheaterStatsEndpoint.THREADSCORE),
            service.resolveConnectEndpoints(config, policies, firstConnect = false, lastChecked = emptyMap()),
            "beim zweiten Connect bleibt nur der dauerhaft automatische Endpunkt",
        )
    }

    // ==================== Wiederhol-Cooldown ====================

    @Test
    fun `Cooldown greift nur bei automatisch beim Verbinden`() {
        val config = CheaterStatsConfig().apply { recheckCooldownMinutes = 10 }
        val justNow = utcNow().minusMinutes(3)

        assertTrue(
            service.isWithinRecheckCooldown(
                config,
                policy(CheaterStatsEndpoint.CHECK_USER, CheaterStatsCheckMode.AUTO_ON_CONNECT),
                justNow,
            ),
            "vor 3 Minuten geprueft, Fenster 10 Minuten -> kein erneuter Abruf",
        )

        // Die Stufe laeuft ohnehin nur einmal je Spieler; ein Cooldown darueber waere wirkungslos
        // und wuerde die Bedingung nur verdoppeln.
        assertFalse(
            service.isWithinRecheckCooldown(
                config,
                policy(CheaterStatsEndpoint.OCEAN, CheaterStatsCheckMode.AUTO_ON_FIRST_CONNECT),
                justNow,
            ),
            "AUTO_ON_FIRST_CONNECT bleibt aussen vor",
        )
        assertFalse(
            service.isWithinRecheckCooldown(
                config,
                policy(CheaterStatsEndpoint.THREADSCORE, CheaterStatsCheckMode.MANUAL_ONLY),
                justNow,
            ),
            "der Knopf in der Nutzerakte ist nie betroffen",
        )
    }

    @Test
    fun `Cooldown laesst abgelaufene Ergebnisse und Erstpruefungen durch`() {
        val config = CheaterStatsConfig().apply { recheckCooldownMinutes = 10 }
        val p = policy(CheaterStatsEndpoint.CHECK_USER, CheaterStatsCheckMode.AUTO_ON_CONNECT)

        assertFalse(
            service.isWithinRecheckCooldown(config, p, utcNow().minusMinutes(11)),
            "aelter als das Fenster -> wird neu geprueft",
        )
        assertFalse(
            service.isWithinRecheckCooldown(config, p, null),
            "noch nie geprueft -> laeuft auf jeden Fall",
        )
    }

    @Test
    fun `Cooldown null schaltet die Bremse ab`() {
        val config = CheaterStatsConfig().apply { recheckCooldownMinutes = 0 }
        assertFalse(
            service.isWithinRecheckCooldown(
                config,
                policy(CheaterStatsEndpoint.CHECK_USER, CheaterStatsCheckMode.AUTO_ON_CONNECT),
                utcNow(),
            ),
            "0 heisst aus — jeder Connect prueft wie vor v1.57.1",
        )
    }

    @Test
    fun `Cooldown filtert den Endpunkt aus der Connect-Auswahl`() {
        val config = CheaterStatsConfig().apply {
            connectTokenBudget = 5
            recheckCooldownMinutes = 10
        }
        val policies = mapOf(
            CheaterStatsEndpoint.OCEAN to policy(CheaterStatsEndpoint.OCEAN, CheaterStatsCheckMode.AUTO_ON_CONNECT),
            CheaterStatsEndpoint.THREADSCORE to policy(CheaterStatsEndpoint.THREADSCORE, CheaterStatsCheckMode.AUTO_ON_CONNECT),
        )

        assertEquals(
            listOf(CheaterStatsEndpoint.THREADSCORE),
            service.resolveConnectEndpoints(
                config, policies, firstConnect = false,
                lastChecked = mapOf(CheaterStatsEndpoint.OCEAN to utcNow().minusMinutes(2)),
            ),
            "OCEAN lief vor 2 Minuten und faellt heraus, THREADSCORE hat noch kein Ergebnis",
        )
    }
}
