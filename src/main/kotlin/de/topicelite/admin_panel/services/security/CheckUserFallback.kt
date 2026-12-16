package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.entities.CheaterStatsConfig
import de.topicelite.admin_panel.entities.CheaterStatsEntry
import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.repositories.CheaterStatsEntryRepository
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import org.slf4j.Logger

/**
 * `checkUser` bei **echtem** API-Ausfall: gespeicherte Einträge mit denselben Schwellen wie im
 * Normalfall, sonst Bestandsspieler durchlassen und neue Spieler abweisen. Darf nur greifen, wenn
 * [de.topicelite.admin_panel.enums.CheaterStatsErrorType.allowsFallback] gilt — ein abgelaufener
 * Token sperrte sonst jeden neuen Spieler aus (`cheaterstats-integration.md`).
 */
internal class CheckUserFallback(
    private val entryRepository: CheaterStatsEntryRepository,
    private val whitelistRepository: SecurityWhitelistRepository,
    private val policyService: CheaterStatsPolicyService,
    private val verdict: CheckUserVerdict,
    private val logger: Logger,
) {
    fun check(user: User, config: CheaterStatsConfig, connectionId: Int, executeBan: Boolean): SecurityCheckResult {
        val whitelist = whitelistRepository.findByUser(user)
        val internalEntries = entryRepository.findByUser(user)
            .filter { it.serverId !in config.ignoredServerIds }

        if (internalEntries.isNotEmpty()) {
            if (whitelist?.bypassCheaterStats == true) {
                logger.info("CC API unavailable, user ${user.username} has internal entries but Security-Whitelist bypass — allowing")
                return SecurityCheckResult.PASSED
            }
            return judgeCachedEntries(user, internalEntries, config, connectionId, executeBan)
        }

        if (user.fiveMUser?.firstJoin != null) {
            logger.info("CC API unavailable, no cached entries, ${user.username} is a known player — allowing")
            return SecurityCheckResult.PASSED
        }

        logger.warn("CC API unavailable, blocking new player ${user.username} (no cached entries, never joined before)")
        return SecurityCheckResult(
            passed = false,
            reason = SecurityCheckReason.CC_API_UNAVAILABLE_NEW_PLAYER
        )
    }

    private fun judgeCachedEntries(
        user: User,
        internalEntries: List<CheaterStatsEntry>,
        config: CheaterStatsConfig,
        connectionId: Int,
        executeBan: Boolean,
    ): SecurityCheckResult {
        val policy = policyService.getPolicy(CheaterStatsEndpoint.CHECK_USER)
        val cached = CheaterStatsSnapshot(
            user = user,
            endpoint = CheaterStatsEndpoint.CHECK_USER,
            queryValue = user.discordIdLong.toString(),
            found = true,
            hitCount = internalEntries.size,
            flaggedServerCount = verdict.countFlagged(
                internalEntries.map { entry -> entry.roles.map { it.roleName } }, policy,
            ),
            tokenCost = 0,
            source = FALLBACK_SOURCE,
        )

        val result = verdict.evaluate(
            user = user,
            snapshot = cached,
            policy = policy,
            config = config,
            evidence = CheckUserVerdict.Evidence(
                entryCount = internalEntries.size,
                serverNames = internalEntries.map { it.serverName },
                banSuffix = " (API nicht erreichbar, gespeicherte Einträge)",
            ),
            connectionId = connectionId,
            executeBan = executeBan,
            reason = SecurityCheckReason.CHEATER_STATS_CACHED,
        )

        if (result.passed) {
            logger.info(
                "CC API unavailable, {} cached entries for {} below thresholds — allowing",
                internalEntries.size, user.username,
            )
        } else {
            logger.warn("CC API unavailable, blocking ${user.username} based on ${internalEntries.size} cached entries")
        }
        return result
    }

    private companion object {
        const val FALLBACK_SOURCE = "fallback"
    }
}
