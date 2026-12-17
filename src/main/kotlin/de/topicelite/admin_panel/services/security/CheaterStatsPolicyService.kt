package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.CheaterStatsConfig
import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.CheaterStatsThreshold
import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsCheckMode
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.repositories.CheaterStatsConfigRepository
import de.topicelite.admin_panel.repositories.CheaterStatsEndpointPolicyRepository
import de.topicelite.admin_panel.repositories.CheaterStatsThresholdRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * CheaterStats check configuration: the singleton row, the policy per endpoint and its stage
 * thresholds. [getConfig] saves the default row so every reader sees the same row and none gets
 * `null`.
 */
@Service
class CheaterStatsPolicyService(
    private val configRepository: CheaterStatsConfigRepository,
    private val policyRepository: CheaterStatsEndpointPolicyRepository,
    private val thresholdRepository: CheaterStatsThresholdRepository,
    private val usageService: CheaterStatsUsageService,
) {
    private val logger = LoggerFactory.getLogger(CheaterStatsPolicyService::class.java)

    @Transactional
    fun getConfig(): CheaterStatsConfig =
        configRepository.findFirst() ?: configRepository.save(CheaterStatsConfig())

    @Transactional
    fun saveConfig(config: CheaterStatsConfig): CheaterStatsConfig = configRepository.save(config)

    /** Missing policies are created on read (as `DISABLED`), so a new endpoint needs no migration. */
    @Transactional
    fun getPolicies(): Map<CheaterStatsEndpoint, CheaterStatsEndpointPolicy> {
        val existing = policyRepository.findAll().associateBy { it.endpoint }
        val missing = CheaterStatsEndpoint.entries.filter { it !in existing }

        val created = missing.map { endpoint ->
            logger.info("CheaterStats: creating policy for new endpoint {} (DISABLED)", endpoint.name)
            policyRepository.save(defaultPolicyFor(endpoint))
        }

        return (existing.values + created).map { ensureStages(it) }.associateBy { it.endpoint }
    }

    @Transactional
    fun getPolicy(endpoint: CheaterStatsEndpoint): CheaterStatsEndpointPolicy =
        ensureStages(policyRepository.findByEndpoint(endpoint) ?: policyRepository.save(defaultPolicyFor(endpoint)))

    @Transactional
    fun savePolicy(policy: CheaterStatsEndpointPolicy): CheaterStatsEndpointPolicy =
        policyRepository.save(policy)

    @Transactional
    fun saveThreshold(threshold: CheaterStatsThreshold): CheaterStatsThreshold =
        thresholdRepository.save(threshold)

    /**
     * Gives every policy a threshold row for **every** stage, the very first time from the
     * `legacy…` fields. Done on read rather than via SQL because empty stages mean "never
     * triggers". Existing rows are never overwritten.
     */
    private fun ensureStages(policy: CheaterStatsEndpointPolicy): CheaterStatsEndpointPolicy {
        val missing = CheaterStatsActionStage.entries.filter { policy.threshold(it) == null }
        if (missing.isEmpty()) return policy

        // A stage added later starts empty and therefore has no effect.
        val takeOverLegacy = policy.thresholds.isEmpty()

        missing.forEach { stage ->
            val threshold = if (takeOverLegacy) legacyThresholdFor(policy, stage) else CheaterStatsThreshold(stage = stage)
            threshold.policy = policy
            policy.thresholds += threshold
            logger.info(
                "CheaterStats: stage {} for {} created (armed: {})",
                stage.name, policy.endpoint.name, threshold.enabled,
            )
        }

        return policyRepository.save(policy)
    }

    /**
     * The legacy fields held **one** threshold set for blocking and banning. Both stages get the
     * same numbers and their legacy flag as `enabled`, so nothing is silently disarmed.
     */
    private fun legacyThresholdFor(
        policy: CheaterStatsEndpointPolicy,
        stage: CheaterStatsActionStage,
    ): CheaterStatsThreshold = when (stage) {
        // No legacy field exists for the warn stage.
        CheaterStatsActionStage.WARN -> CheaterStatsThreshold(stage = stage)

        CheaterStatsActionStage.BLOCK_CONNECT -> legacyValues(policy, stage, policy.legacyBlocksConnect)
        CheaterStatsActionStage.BAN -> legacyValues(policy, stage, policy.legacyAutoBanEnabled)
    }

    private fun legacyValues(
        policy: CheaterStatsEndpointPolicy,
        stage: CheaterStatsActionStage,
        enabled: Boolean,
    ) = CheaterStatsThreshold(
        stage = stage,
        enabled = enabled,
        minServerCount = policy.legacyMinServerCount,
        minThreatScore = policy.legacyMinThreatScore,
        minRiskScore = policy.legacyMinRiskScore,
        minRiskLevel = policy.legacyMinRiskLevel,
        minBanCount = policy.legacyMinBanCount,
        minActiveBanCount = policy.legacyMinActiveBanCount,
        onVacBan = policy.legacyBanOnVacBan,
        minMessageHits = policy.legacyMinMessageHits,
    )

    /**
     * `CHECK_USER` starts armed (automatic on connect, blocks, from 1 server), everything else
     * `DISABLED`. Only the legacy fields are set; [ensureStages] builds the stages from them.
     */
    private fun defaultPolicyFor(endpoint: CheaterStatsEndpoint): CheaterStatsEndpointPolicy =
        if (endpoint == CheaterStatsEndpoint.CHECK_USER) {
            CheaterStatsEndpointPolicy(
                endpoint = endpoint,
                mode = CheaterStatsCheckMode.AUTO_ON_CONNECT,
                legacyBlocksConnect = true,
                legacyAutoBanEnabled = true,
                legacyMinServerCount = 1,
                notes = "Bestandsverhalten aus der Zeit vor dem Policy-Modell.",
            )
        } else {
            CheaterStatsEndpointPolicy(endpoint = endpoint)
        }

    /**
     * Endpoints allowed to run on **this** connect, sorted by cost ascending so the time budget
     * goes to the cheap ones first. The cost filter keeps the 25-token endpoints out even if
     * someone sets them to automatic.
     */
    @Transactional(readOnly = true)
    fun resolveConnectEndpoints(
        config: CheaterStatsConfig,
        policies: Map<CheaterStatsEndpoint, CheaterStatsEndpointPolicy>,
        firstConnect: Boolean,
        lastChecked: Map<CheaterStatsEndpoint, LocalDateTime>,
    ): List<CheaterStatsEndpoint> = policies.values
        .filter {
            runsOnThisConnect(it, firstConnect, lastChecked.keys) &&
                it.endpoint.tokenCost <= config.connectTokenBudget &&
                !isWithinRecheckCooldown(config, it, lastChecked[it.endpoint])
        }
        .map { it.endpoint }
        .sortedBy { it.tokenCost }

    /**
     * [CheaterStatsCheckMode.AUTO_ON_FIRST_CONNECT] requires both: the player has never been on
     * the server ([firstConnect]) **and** there is no result yet ([alreadyChecked]). Without the
     * first, switching modes would check all existing players; without the second, a rejected
     * player (`firstJoin` stays empty) would burn tokens on every reconnect.
     */
    fun runsOnThisConnect(
        policy: CheaterStatsEndpointPolicy,
        firstConnect: Boolean,
        alreadyChecked: Set<CheaterStatsEndpoint>,
    ): Boolean {
        if (!policy.mode.runsOnConnect) return false
        if (!policy.mode.firstConnectOnly) return true
        return firstConnect && policy.endpoint !in alreadyChecked
    }

    /**
     * Recheck window for `AUTO_ON_CONNECT`: otherwise quick reconnects each cost a full call and
     * push against the rate limit during a restart wave. Lets nobody in unchecked: a security ban
     * still stands, and the manual button in the user record is unaffected.
     */
    fun isWithinRecheckCooldown(
        config: CheaterStatsConfig,
        policy: CheaterStatsEndpointPolicy,
        lastCheckedAt: LocalDateTime?,
        now: LocalDateTime = utcNow(),
    ): Boolean {
        if (config.recheckCooldownMinutes <= 0) return false
        if (policy.mode != CheaterStatsCheckMode.AUTO_ON_CONNECT) return false
        val last = lastCheckedAt ?: return false
        return last.isAfter(now.minusMinutes(config.recheckCooldownMinutes.toLong()))
    }

    @Transactional(readOnly = true)
    fun canRunManually(endpoint: CheaterStatsEndpoint): Boolean =
        getPolicy(endpoint).mode.runsManually

    /** Fail-open: a budget set too low must not lock the server (cost control, not access control). */
    @Transactional(readOnly = true)
    fun hasDailyBudgetLeft(config: CheaterStatsConfig, cost: Int): Boolean {
        if (config.dailyTokenBudget <= 0) return true
        // Long: a corrupted usage sum or cost must not wrap around and make the budget look free.
        return Math.addExact(usageService.tokensUsedToday().toLong(), cost.toLong()) <= config.dailyTokenBudget
    }
}
