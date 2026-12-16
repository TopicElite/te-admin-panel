package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.CheaterStatsConfig
import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import org.slf4j.Logger
import java.time.LocalDateTime

/**
 * Die Endpunkte außer `checkUser` beim Connect, nach Policy und Kosten-Budget
 * ([CheaterStatsPolicyService.resolveConnectEndpoints]).
 *
 * Zwei Bremsen: das **Zeitbudget** (sonst wüchse die Wartezeit im Verbindungsbildschirm mit jedem
 * Endpunkt) und der **Kurzschluss**, sobald ein Endpunkt blockiert (weitere Tokens für einen
 * ohnehin abgewiesenen Spieler wären verschwendet). Liefert die Abfrage `null`, ist das kein
 * Urteil über den Spieler; der Connect läuft ohne dieses Signal weiter.
 */
internal class ConnectEndpointChecks(
    private val policyService: CheaterStatsPolicyService,
    private val queryService: CheaterStatsQueryService,
    private val sanctions: SecuritySanctions,
    private val logger: Logger,
) {
    fun run(
        user: User,
        discordId: DiscordId,
        connectionId: Int,
        config: CheaterStatsConfig,
        policies: Map<CheaterStatsEndpoint, CheaterStatsEndpointPolicy>,
        firstConnect: Boolean,
        lastChecked: Map<CheaterStatsEndpoint, LocalDateTime>,
    ): SecurityCheckResult {
        val endpoints = policyService.resolveConnectEndpoints(config, policies, firstConnect, lastChecked)
            .filter { it != CheaterStatsEndpoint.CHECK_USER && it != CheaterStatsEndpoint.APIKEY_STATS }
        if (endpoints.isEmpty()) return SecurityCheckResult.PASSED

        val signals = collectSignals(user, discordId, config, policies, endpoints)
        return conclude(user, connectionId, config, signals)
    }

    private fun collectSignals(
        user: User,
        discordId: DiscordId,
        config: CheaterStatsConfig,
        policies: Map<CheaterStatsEndpoint, CheaterStatsEndpointPolicy>,
        endpoints: List<CheaterStatsEndpoint>,
    ): List<CheaterStatsSignal> {
        val startedAt = System.currentTimeMillis()
        val signals = mutableListOf<CheaterStatsSignal>()

        for (endpoint in endpoints) {
            if (System.currentTimeMillis() - startedAt > config.connectCheckBudgetMs) {
                logger.warn(
                    "CheaterStats: time budget ({} ms) exhausted on connect, {} and following skipped",
                    config.connectCheckBudgetMs, endpoint.name,
                )
                break
            }

            val policy = policies[endpoint] ?: continue
            val snapshot = queryService.run(
                user = user,
                endpoint = endpoint,
                config = config,
                queryValue = discordId.toString(),
                source = CheaterStatsQueryService.SOURCE_CONNECT,
                keyword = policy.messageKeywords.firstOrNull(),
            ) ?: continue

            val signal = CheaterStatsSignalEvaluator.evaluate(snapshot, policy)
            signals += signal
            if (signal.blocksConnect) {
                logger.info("CheaterStats {}: {} blocks connect of {}", endpoint.name, signal.label, user.username)
                break
            }
        }
        return signals
    }

    /** Auch „Nur melden“ meldet ans Team, sonst bliebe der Treffer ungesehen in der DB. */
    private fun conclude(
        user: User,
        connectionId: Int,
        config: CheaterStatsConfig,
        signals: List<CheaterStatsSignal>,
    ): SecurityCheckResult {
        val blocking = signals.filter { it.blocksConnect }
        val findings = signals.filter { it.matched }
            .map { "${it.endpoint.displayName}: ${it.label}" }

        if (blocking.isEmpty()) {
            if (findings.isNotEmpty()) sanctions.flag(user, findings, blocked = false)
            return SecurityCheckResult.PASSED
        }

        // Der Not-Aus muss hier eigens stehen: `shouldBan` fragt nur die Trigger-Logik.
        val shouldBan = config.autoBanEnabled &&
            CheaterStatsSignalEvaluator.shouldBan(signals, config.banTriggerMode, config.minSignalCount)

        if (shouldBan && !sanctions.hasActiveBan(user)) {
            sanctions.ban(
                user = user,
                reason = "Sicherheitsbann: " + blocking.joinToString("; ") { "${it.endpoint.displayName} — ${it.label}" },
                additionalInfo = mapOf("signale" to signals.map { "${it.endpoint.displayName}: ${it.label}" }),
                connectionId = connectionId,
            )
        } else {
            sanctions.flag(user, findings, blocked = true)
        }

        return SecurityCheckResult(
            passed = false,
            reason = SecurityCheckReason.CHEATER_STATS,
            signals = signals,
        )
    }
}
