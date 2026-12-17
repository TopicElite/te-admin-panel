package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.CheaterStatsConfig
import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import org.slf4j.Logger
import java.time.LocalDateTime

/**
 * The endpoints other than `checkUser` on connect, by policy and cost budget
 * ([CheaterStatsPolicyService.resolveConnectEndpoints]).
 *
 * Two brakes: the **time budget** (otherwise the connect screen wait grows with every endpoint)
 * and the **short circuit** as soon as an endpoint blocks (more tokens for an already rejected
 * player would be wasted). A `null` query result is no verdict about the player; the connect
 * continues without that signal.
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

    /** "Warn only" also notifies the team, otherwise the hit would sit unseen in the DB. */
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

        // The kill switch must be checked here explicitly: `shouldBan` only covers trigger logic.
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
