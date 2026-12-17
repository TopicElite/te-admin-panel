package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.CheaterStatsConfig
import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.time.utcNow

/**
 * Evaluates a `checkUser` result against the endpoint policy, fresh from the API or from stored
 * entries. The global [CheaterStatsConfig.autoBanEnabled] is a kill switch on top: it can only
 * prevent a ban, never trigger one.
 */
internal class CheckUserVerdict(private val sanctions: SecuritySanctions) {

    /**
     * Built but not saved: the decision depends on the snapshot, and a save failure must not take
     * it down. [relevantEntries] exclude ignored servers, otherwise they would still count toward
     * the thresholds.
     */
    fun snapshot(
        user: User,
        discordId: DiscordId,
        rawBody: String,
        relevantEntries: List<CheaterStatsServerEntry>,
        policy: CheaterStatsEndpointPolicy,
        source: String,
        triggeredBy: WebUser?,
    ): CheaterStatsSnapshot = CheaterStatsSnapshot(
        user = user,
        endpoint = CheaterStatsEndpoint.CHECK_USER,
        queryValue = discordId.toString(),
        fetchedAt = utcNow(),
        found = relevantEntries.isNotEmpty(),
        hitCount = relevantEntries.size,
        flaggedServerCount = countFlagged(relevantEntries.map { entry -> entry.roles.map { it.roleName } }, policy),
        tokenCost = CheaterStatsEndpoint.CHECK_USER.tokenCost,
        source = source,
        triggeredBy = triggeredBy,
        rawJson = rawBody.take(CheaterStatsQueryService.MAX_RAW_JSON),
    )

    fun countFlagged(rolesPerServer: List<List<String>>, policy: CheaterStatsEndpointPolicy): Int =
        CheaterStatsSignalEvaluator.countFlaggedServers(
            rolesPerServer = rolesPerServer,
            flaggedKeywords = policy.flaggedRoleKeywords,
            neutralKeywords = policy.neutralRoleKeywords,
        )

    fun evaluate(
        user: User,
        snapshot: CheaterStatsSnapshot,
        policy: CheaterStatsEndpointPolicy,
        config: CheaterStatsConfig,
        evidence: Evidence,
        connectionId: Int,
        executeBan: Boolean,
        reason: SecurityCheckReason,
    ): SecurityCheckResult {
        val signal = CheaterStatsSignalEvaluator.evaluate(snapshot, policy)
        if (!signal.matched) return SecurityCheckResult.PASSED

        val bans = config.autoBanEnabled && signal.autoBan && executeBan && !sanctions.hasActiveBan(user)
        if (bans) {
            ban(user, signal, evidence, connectionId)
        } else if (executeBan) {
            sanctions.flag(
                user = user,
                findings = listOf("${CheaterStatsEndpoint.CHECK_USER.displayName}: ${signal.label}"),
                blocked = signal.blocksConnect,
            )
        }

        if (!signal.blocksConnect) return SecurityCheckResult.PASSED
        return SecurityCheckResult(
            passed = false,
            reason = reason,
            cheaterStatsEntries = evidence.entryCount,
            signals = listOf(signal),
        )
    }

    private fun ban(user: User, signal: CheaterStatsSignal, evidence: Evidence, connectionId: Int) {
        sanctions.ban(
            user = user,
            reason = "Sicherheitsbann: ${CheaterStatsEndpoint.CHECK_USER.displayName} — ${signal.label}${evidence.banSuffix}",
            additionalInfo = mapOf(
                "cheaterStatsCount" to evidence.entryCount,
                "servers" to evidence.serverNames,
                "signal" to signal.label,
            ),
            cheaterStatsData = evidence.apiEntries,
            connectionId = connectionId,
        )
    }

    /** What the result is based on; goes into the ban reason and ban notification. */
    data class Evidence(
        val entryCount: Int,
        val serverNames: List<String>,
        val apiEntries: List<CheaterStatsServerEntry>? = null,
        val banSuffix: String = "",
    )
}
