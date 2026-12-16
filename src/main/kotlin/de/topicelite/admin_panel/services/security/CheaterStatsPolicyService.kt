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
 * Konfiguration der CheaterStats-Prüfung: die Singleton-Zeile, die Policy je Endpunkt **und**
 * deren Stufen-Schwellen. [getConfig] speichert die Default-Zeile, damit jeder Leser dieselbe
 * Zeile sieht und keiner `null` bekommt.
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

    /** Fehlende Policies entstehen beim Lesen (auf `DISABLED`): ein neuer Endpunkt braucht keine Migration. */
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
     * Jede Policy bekommt für **jede** Stufe eine Schwellenzeile, beim allerersten Mal aus den
     * `legacy…`-Feldern. Das geschieht beim Lesen statt per SQL-Skript, weil leere Stufen „löst nie
     * aus“ hießen. Was einmal angelegt ist, wird nie überschrieben.
     */
    private fun ensureStages(policy: CheaterStatsEndpointPolicy): CheaterStatsEndpointPolicy {
        val missing = CheaterStatsActionStage.entries.filter { policy.threshold(it) == null }
        if (missing.isEmpty()) return policy

        // Eine später hinzugekommene Stufe entsteht leer und damit folgenlos.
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
     * Die Alt-Felder kannten **einen** Schwellensatz für Abweisen und Bann. Beide Stufen bekommen
     * dieselben Zahlen und ihr Alt-Häkchen als `enabled`, damit sich nichts still entschärft.
     */
    private fun legacyThresholdFor(
        policy: CheaterStatsEndpointPolicy,
        stage: CheaterStatsActionStage,
    ): CheaterStatsThreshold = when (stage) {
        // Für die Meldestufe gibt es kein Alt-Feld.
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
     * `CHECK_USER` startet scharf (automatisch beim Connect, blockiert, ab 1 Server), alles andere
     * auf `DISABLED`. Gesetzt werden die Alt-Felder; die Stufen baut daraus allein [ensureStages].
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
     * Welche Endpunkte bei **diesem** Connect laufen dürfen, aufsteigend nach Kosten, damit das
     * Zeitbudget zuerst den günstigen zugutekommt. Der Kostenfilter hält die 25-Token-Endpunkte
     * draußen, auch wenn jemand sie auf automatisch stellt.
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
     * [CheaterStatsCheckMode.AUTO_ON_FIRST_CONNECT] verlangt beides: der Spieler war noch nie auf
     * dem Server ([firstConnect]) **und** es liegt noch kein Ergebnis vor ([alreadyChecked]).
     * Ohne das Erste prüfte eine Umstellung alle Bestandsspieler durch; ohne das Zweite verbrennte
     * ein abgewiesener Spieler (`firstJoin` bleibt leer) mit jedem Reconnect Tokens.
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
     * Wiederhol-Fenster für `AUTO_ON_CONNECT`: Reconnects kurz hintereinander kosteten sonst je
     * einen vollen Abruf und drückten in der Neustart-Welle gegen das Ratelimit. Lässt niemanden
     * ungeprüft herein — ein Sicherheitsbann steht weiter, der Knopf in der Nutzerakte ist nicht
     * betroffen.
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

    /** Fail-open: ein zu klein geratenes Budget darf den Server nicht dichtmachen (Kosten-, nicht Zugangskontrolle). */
    @Transactional(readOnly = true)
    fun hasDailyBudgetLeft(config: CheaterStatsConfig, cost: Int): Boolean {
        if (config.dailyTokenBudget <= 0) return true
        // Long: a corrupted usage sum or cost must not wrap around and make the budget look free.
        return Math.addExact(usageService.tokensUsedToday().toLong(), cost.toLong()) <= config.dailyTokenBudget
    }
}
