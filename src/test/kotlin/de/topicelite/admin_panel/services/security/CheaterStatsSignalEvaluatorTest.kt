package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.CheaterStatsThreshold
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsBanTriggerMode
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Hier haengen Ban-Entscheidungen dran. Beide Fehlrichtungen sind teuer: faelschlich `matched`
 * sperrt einen unbeteiligten Spieler aus, faelschlich nicht `matched` laesst einen Cheater durch.
 *
 * Zwei Faelle sind die wichtigsten:
 * - Eine Stufe ohne gesetzte Schwellen darf niemanden treffen, selbst wenn sie scharf ist. Sonst
 *   wuerde ein frisch freigeschalteter Endpunkt reihenweise bannen, sobald die API irgendetwas
 *   zurueckgibt.
 * - Bei mehreren zutreffenden Stufen muss die **haerteste** gewinnen. Wer „ab 1 abweisen, ab 3
 *   bannen" einstellt, erwartet bei 5 Eintraegen den Bann.
 */
class CheaterStatsSignalEvaluatorTest {

    private val user = mock(User::class.java)

    private fun snapshot(
        endpoint: CheaterStatsEndpoint,
        hitCount: Int = 0,
        flagged: Int? = null,
        threatScore: Int? = null,
        trustScore: Int? = null,
        riskScore: Double? = null,
        riskLevel: String? = null,
        banTotal: Int? = null,
        banActive: Int? = null,
        vac: Boolean? = null,
        customerGuilds: Int? = null,
        distinctServers: Int? = null,
        relatedAccounts: Int? = null,
    ) = CheaterStatsSnapshot(
        user = user,
        endpoint = endpoint,
        queryValue = "1",
        hitCount = hitCount,
        flaggedServerCount = flagged,
        threatScore = threatScore,
        trustScore = trustScore,
        riskScore = riskScore,
        riskLevel = riskLevel,
        banCountTotal = banTotal,
        banCountActive = banActive,
        vacBanned = vac,
        customerGuilds = customerGuilds,
        distinctServers = distinctServers,
        relatedAccounts = relatedAccounts,
    )

    /** Policy mit **einer** scharfen Stufe — der Normalfall in den Tests unten. */
    private fun policy(
        endpoint: CheaterStatsEndpoint,
        stage: CheaterStatsActionStage = CheaterStatsActionStage.BAN,
        enabled: Boolean = true,
        block: CheaterStatsThreshold.() -> Unit = {},
    ) = CheaterStatsEndpointPolicy(endpoint = endpoint).apply {
        thresholds += CheaterStatsThreshold(stage = stage, enabled = enabled).apply(block)
    }

    private fun CheaterStatsEndpointPolicy.withStage(
        stage: CheaterStatsActionStage,
        block: CheaterStatsThreshold.() -> Unit,
    ) = apply { thresholds += CheaterStatsThreshold(stage = stage, enabled = true).apply(block) }

    // ── Schwellen je Endpunkt ────────────────────────────────────────────────

    @Test
    fun `CHECK_USER schlaegt ab der eingestellten Serverzahl an`() {
        val p = policy(CheaterStatsEndpoint.CHECK_USER) { minServerCount = 2 }
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 1), p).matched)
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 2), p).matched)
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 9), p).matched)
    }

    @Test
    fun `CHECK_USER kann allein auf belastende Rollen schauen`() {
        val p = policy(CheaterStatsEndpoint.CHECK_USER) { minFlaggedServerCount = 1 }
        // Zehn Eintraege ohne belastende Rolle loesen nichts aus …
        assertFalse(
            CheaterStatsSignalEvaluator
                .evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 10, flagged = 0), p).matched
        )
        // … ein einziger mit dagegen schon.
        assertTrue(
            CheaterStatsSignalEvaluator
                .evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 1, flagged = 1), p).matched
        )
    }

    @Test
    fun `THREADSCORE beachtet Threat, Trust und Risikostufe`() {
        val p = policy(CheaterStatsEndpoint.THREADSCORE) {
            minThreatScore = 60
            minRiskLevel = CheaterStatsRiskLevel.HIGH
        }
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.THREADSCORE, threatScore = 67), p).matched)
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.THREADSCORE, riskLevel = "CRITICAL"), p).matched)
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.THREADSCORE, threatScore = 10, riskLevel = "LOW"), p).matched)
    }

    @Test
    fun `Trust-Score ist umgekehrt gepolt`() {
        val p = policy(CheaterStatsEndpoint.THREADSCORE) { maxTrustScore = 50 }
        // Niedriger Trust ist der schlechte Wert — er muss UNTER die Schwelle fallen, um zu treffen.
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.THREADSCORE, trustScore = 20), p).matched)
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.THREADSCORE, trustScore = 50), p).matched)
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.THREADSCORE, trustScore = 95), p).matched)
    }

    @Test
    fun `ACBANS bannt auf VAC nur wenn ausdruecklich gewuenscht`() {
        val without = policy(CheaterStatsEndpoint.ACBANS) { minRiskScore = 80.0 }
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.ACBANS, vac = true), without).matched)

        val with = policy(CheaterStatsEndpoint.ACBANS) { onVacBan = true }
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.ACBANS, vac = true), with).matched)
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.ACBANS, vac = false), with).matched)
    }

    @Test
    fun `ACBANS kann auf Kundenrollen in Cheat-Shops schauen`() {
        val p = policy(CheaterStatsEndpoint.ACBANS) { minCustomerGuilds = 1 }
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.ACBANS, customerGuilds = 2), p).matched)
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.ACBANS, customerGuilds = 0), p).matched)
    }

    @Test
    fun `WS unterscheidet aktive Bans und betroffene Server`() {
        val p = policy(CheaterStatsEndpoint.WS) { minActiveBanCount = 1 }
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.WS, banActive = 1), p).matched)
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.WS, banActive = 0), p).matched)

        val server = policy(CheaterStatsEndpoint.WS) { minDistinctServers = 2 }
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.WS, distinctServers = 3), server).matched)
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.WS, distinctServers = 1), server).matched)
    }

    @Test
    fun `OCEAN wertet verknuepfte Zweitkonten aus`() {
        // Bis v1.55.0 galt OCEAN als „Schema unbekannt" und schlug nie an; die Prod-Antworten
        // belegen `relatedAccounts`.
        val p = policy(CheaterStatsEndpoint.OCEAN) { minRelatedAccounts = 1 }
        assertTrue(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.OCEAN, relatedAccounts = 2), p).matched)
        assertFalse(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.OCEAN, relatedAccounts = 0), p).matched)
    }

    // ── Stufen ───────────────────────────────────────────────────────────────

    @Test
    fun `die haerteste zutreffende Stufe gewinnt`() {
        val p = policy(CheaterStatsEndpoint.CHECK_USER, CheaterStatsActionStage.BLOCK_CONNECT) { minServerCount = 1 }
            .withStage(CheaterStatsActionStage.BAN) { minServerCount = 3 }

        val one = CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 1), p)
        assertEquals(CheaterStatsActionStage.BLOCK_CONNECT, one.stage)
        assertTrue(one.blocksConnect)
        assertFalse(one.autoBan)

        val five = CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 5), p)
        assertEquals(CheaterStatsActionStage.BAN, five.stage)
        assertTrue(five.autoBan)
        // Ein Bann weist immer auch ab — sonst muesste man beide Stufen scharf schalten.
        assertTrue(five.blocksConnect)
    }

    @Test
    fun `Nur-melden laesst den Spieler durch`() {
        val p = policy(CheaterStatsEndpoint.CHECK_USER, CheaterStatsActionStage.WARN) { minServerCount = 1 }
        val signal = CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 4), p)

        assertTrue(signal.matched)
        assertTrue(signal.warnOnly)
        assertFalse(signal.blocksConnect)
        assertFalse(signal.autoBan)
    }

    @Test
    fun `eine abgeschaltete Stufe loest nicht aus`() {
        val p = policy(CheaterStatsEndpoint.CHECK_USER, enabled = false) { minServerCount = 1 }
        assertNull(CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 9), p).stage)
    }

    @Test
    fun `ohne gesetzte Schwelle passiert nichts - auch scharf nicht`() {
        val p = policy(CheaterStatsEndpoint.ACBANS)
        val signal = CheaterStatsSignalEvaluator.evaluate(
            snapshot(CheaterStatsEndpoint.ACBANS, hitCount = 5, riskScore = 99.0, riskLevel = "CRITICAL", vac = true),
            p,
        )
        assertFalse(signal.matched)
        assertNull(signal.stage)
    }

    @Test
    fun `Begruendung nennt Wert und Schwelle`() {
        val p = policy(CheaterStatsEndpoint.CHECK_USER) { minServerCount = 2 }
        val signal = CheaterStatsSignalEvaluator.evaluate(snapshot(CheaterStatsEndpoint.CHECK_USER, hitCount = 3), p)
        assertTrue(signal.label.contains("3"))
        assertTrue(signal.label.contains("2"))
    }

    // ── Rollen-Bewertung ─────────────────────────────────────────────────────

    @Test
    fun `belastende Rollen wirken als Positivliste`() {
        val roles = listOf(
            listOf("Member"),
            listOf("customer", "Verified"),
            listOf("No Roles"),
        )
        val hits = CheaterStatsSignalEvaluator.countFlaggedServers(
            roles, flaggedKeywords = setOf("customer"), neutralKeywords = emptySet(),
        )
        assertEquals(1, hits)
    }

    @Test
    fun `Teiltreffer und Schreibweise sind egal`() {
        // Die Rollennamen der Shop-Server stecken voller Praefixe und Sonderzeichen.
        val roles = listOf(listOf("» Customers"), listOf("・ RESELLER"), listOf("Member"))
        val hits = CheaterStatsSignalEvaluator.countFlaggedServers(
            roles, flaggedKeywords = setOf("customer", "reseller"), neutralKeywords = emptySet(),
        )
        assertEquals(2, hits)
    }

    @Test
    fun `neutrale Rollen wirken als Negativliste`() {
        val roles = listOf(
            listOf("No Roles"),
            listOf("Member", "Verified"),
            listOf("Member", "Triggerbot Acces"),
        )
        val hits = CheaterStatsSignalEvaluator.countFlaggedServers(
            roles, flaggedKeywords = emptySet(), neutralKeywords = setOf("no roles", "member", "verified"),
        )
        // Nur der dritte Eintrag traegt eine Rolle, die nicht auf der Liste steht.
        assertEquals(1, hits)
    }

    @Test
    fun `ohne gepflegte Listen zaehlt jeder Eintrag`() {
        // Das Verhalten von vor v1.56.0 — die Voreinstellung darf niemanden ueberraschen.
        val roles = listOf(listOf("No Roles"), listOf("Member"))
        assertEquals(
            2,
            CheaterStatsSignalEvaluator.countFlaggedServers(roles, emptySet(), emptySet()),
        )
    }

    // ── Zusammenfuehrung mehrerer Endpunkte ──────────────────────────────────

    private fun signal(
        endpoint: CheaterStatsEndpoint,
        matched: Boolean,
        autoBan: Boolean,
    ) = CheaterStatsSignal(
        endpoint = endpoint,
        stage = if (!matched) null else if (autoBan) CheaterStatsActionStage.BAN else CheaterStatsActionStage.BLOCK_CONNECT,
        label = if (matched) "Treffer" else "kein Treffer",
    )

    @Test
    fun `ANY_SIGNAL bannt beim ersten Treffer`() {
        val signals = listOf(
            signal(CheaterStatsEndpoint.CHECK_USER, matched = true, autoBan = true),
            signal(CheaterStatsEndpoint.WS, matched = false, autoBan = false),
        )
        assertTrue(CheaterStatsSignalEvaluator.shouldBan(signals, CheaterStatsBanTriggerMode.ANY_SIGNAL, 1))
    }

    @Test
    fun `MIN_SIGNAL_COUNT verlangt die eingestellte Zahl`() {
        val one = listOf(signal(CheaterStatsEndpoint.CHECK_USER, matched = true, autoBan = true))
        assertFalse(CheaterStatsSignalEvaluator.shouldBan(one, CheaterStatsBanTriggerMode.MIN_SIGNAL_COUNT, 2))

        val two = one + signal(CheaterStatsEndpoint.WS, matched = true, autoBan = true)
        assertTrue(CheaterStatsSignalEvaluator.shouldBan(two, CheaterStatsBanTriggerMode.MIN_SIGNAL_COUNT, 2))
    }

    @Test
    fun `ALL_SIGNALS verlangt jeden gelaufenen Endpunkt`() {
        val mixed = listOf(
            signal(CheaterStatsEndpoint.CHECK_USER, matched = true, autoBan = true),
            signal(CheaterStatsEndpoint.WS, matched = false, autoBan = false),
        )
        assertFalse(CheaterStatsSignalEvaluator.shouldBan(mixed, CheaterStatsBanTriggerMode.ALL_SIGNALS, 1))

        val alle = listOf(
            signal(CheaterStatsEndpoint.CHECK_USER, matched = true, autoBan = true),
            signal(CheaterStatsEndpoint.WS, matched = true, autoBan = true),
        )
        assertTrue(CheaterStatsSignalEvaluator.shouldBan(alle, CheaterStatsBanTriggerMode.ALL_SIGNALS, 1))
    }

    @Test
    fun `ohne Auto-Ban-Signal wird nie gebannt`() {
        val signals = listOf(signal(CheaterStatsEndpoint.CHECK_USER, matched = true, autoBan = false))
        assertFalse(CheaterStatsSignalEvaluator.shouldBan(signals, CheaterStatsBanTriggerMode.ANY_SIGNAL, 1))
    }
}
