package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.utcNow
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.CheaterStatsConfig
import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel
import de.topicelite.admin_panel.repositories.CheaterStatsSnapshotRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Führt **einen** CheaterStats-Endpunkt für **einen** Spieler aus: Budget prüfen → aufrufen →
 * Verbrauch buchen → parsen → Snapshot speichern (oder Fehler protokollieren). Ein neuer Endpunkt
 * braucht nur einen Zweig in [extractMetrics].
 *
 * Der Verbrauch wird gebucht, sobald der Request raus ist, auch wenn das Parsen danach scheitert:
 * der Token ist beim Anbieter verbraucht, sonst erklärte die Statistik die Rechnung nicht.
 */
@Service
class CheaterStatsQueryService(
    private val apiClient: CheaterStatsApiClient,
    private val snapshotRepository: CheaterStatsSnapshotRepository,
    private val usageService: CheaterStatsUsageService,
    private val errorService: CheaterStatsErrorService,
    private val policyService: CheaterStatsPolicyService,
    private val connection: CheaterStatsConnection,
) {
    private val logger = LoggerFactory.getLogger(CheaterStatsQueryService::class.java)

    /** Kotlin-fähig, Pflicht (siehe [CheaterStatsApiResponse]). */
    private val mapper = jacksonObjectMapper()

    companion object {
        /**
         * Wie lange ein Aufruf **ohne** wartenden Spieler in der Drossel anstehen darf
         * (Panel-Knopf, Scheduler). Großzügiger als das Connect-Budget: hier ist die Auslassung
         * der teurere Ausgang, nicht die Wartezeit.
         */
        const val MANUAL_THROTTLE_WAIT_MS = 15_000L

        /** Quelle eines Abrufs beim Verbinden; dort wartet ein Spieler. */
        const val SOURCE_CONNECT = "connect"

        /** Längere Antworten werden gekappt, bevor sie in `raw_json` landen. */
        const val MAX_RAW_JSON = 60_000

        /** Am Connect gilt das Zeitbudget des Spielers, sonst darf länger gewartet werden. */
        fun maxThrottleWaitMs(config: CheaterStatsConfig, source: String): Long =
            if (source == SOURCE_CONNECT) config.connectCheckBudgetMs.toLong() else MANUAL_THROTTLE_WAIT_MS
    }

    /** @return der gespeicherte Snapshot, oder `null` (Endpunkt aus, Budget erschöpft, Fehler) — kein Urteil über den Spieler. */
    @Transactional
    fun run(
        user: User,
        endpoint: CheaterStatsEndpoint,
        config: CheaterStatsConfig,
        queryValue: String,
        source: String,
        triggeredBy: WebUser? = null,
        queryParamOverride: String? = null,
        keyword: String? = null,
    ): CheaterStatsSnapshot? {
        if (!connection.enabled()) {
            logger.warn("CheaterStats: API token empty — {} skipped", endpoint.name)
            return null
        }
        if (!policyService.hasDailyBudgetLeft(config, endpoint.tokenCost)) {
            logger.warn("CheaterStats: daily budget exhausted — {} skipped", endpoint.name)
            return null
        }

        val extraParams = buildExtraParams(endpoint, keyword)
        val result = apiClient.call(
            endpoint = endpoint,
            baseUrl = connection.baseUrl,
            apiToken = connection.apiToken,
            queryValue = queryValue,
            extraParams = extraParams,
            queryParamOverride = queryParamOverride,
            minIntervalMs = config.minRequestIntervalMs.toLong(),
            maxThrottleWaitMs = maxThrottleWaitMs(config, source),
        )
        val url = apiClient.buildUrl(endpoint, connection.baseUrl, queryValue, extraParams, queryParamOverride)

        return when (result) {
            is CheaterStatsCallResult.Success -> {
                usageService.record(endpoint, source, endpoint.tokenCost)
                errorService.markRecovered(endpoint)
                buildSnapshot(user, endpoint, queryValue, keyword, source, triggeredBy, result.rawBody, url, config)
            }

            is CheaterStatsCallResult.Rejected -> {
                // Als Fehlaufruf buchen, nicht als Verbrauch.
                usageService.record(endpoint, source, 0, failed = true)
                errorService.record(
                    endpoint = endpoint, type = result.type, httpStatus = result.httpStatus,
                    message = "CheaterStats hat die Anfrage abgelehnt (HTTP ${result.httpStatus})",
                    responseBody = result.body, requestUrl = url, queryValue = queryValue,
                    affectedDiscordId = DiscordId.orNull(user.discordIdLong), source = source, triggeredBy = triggeredBy,
                )
                null
            }

            is CheaterStatsCallResult.Unreachable -> {
                usageService.record(endpoint, source, 0, failed = true)
                errorService.record(
                    endpoint = endpoint, type = result.type, httpStatus = null,
                    message = result.cause, responseBody = null, requestUrl = url,
                    queryValue = queryValue, affectedDiscordId = DiscordId.orNull(user.discordIdLong),
                    source = source, triggeredBy = triggeredBy,
                )
                null
            }

            is CheaterStatsCallResult.Skipped -> {
                logger.debug("CheaterStats {} skipped: {}", endpoint.name, result.reason)
                null
            }
        }
    }

    /** `apikeystats`: kostenlos, ohne Spielerbezug und Snapshot; ausgewertet im `CheaterStatsUsageScheduler`. */
    fun fetchKeyStats(config: CheaterStatsConfig): CheaterStatsCallResult = apiClient.call(
        endpoint = CheaterStatsEndpoint.APIKEY_STATS,
        baseUrl = connection.baseUrl,
        apiToken = connection.apiToken,
        queryValue = null,
        minIntervalMs = config.minRequestIntervalMs.toLong(),
        // Auf den Scheduler wartet niemand; er stellt sich hinten an statt vor einen Connect.
        maxThrottleWaitMs = MANUAL_THROTTLE_WAIT_MS,
    )

    private fun buildExtraParams(endpoint: CheaterStatsEndpoint, keyword: String?): Map<String, String> =
        when (endpoint) {
            // `game` ist bei threadscore Pflicht; wir fahren ausschließlich GTA.
            CheaterStatsEndpoint.THREADSCORE -> mapOf("game" to "gta")
            CheaterStatsEndpoint.CHECK_MESSAGES -> keyword?.let { mapOf("keyword" to it) } ?: emptyMap()
            else -> emptyMap()
        }

    private fun buildSnapshot(
        user: User,
        endpoint: CheaterStatsEndpoint,
        queryValue: String,
        keyword: String?,
        source: String,
        triggeredBy: WebUser?,
        rawBody: String,
        url: String,
        config: CheaterStatsConfig,
    ): CheaterStatsSnapshot? {
        val snapshot = CheaterStatsSnapshot(
            user = user,
            endpoint = endpoint,
            queryValue = queryValue,
            queryKeyword = keyword,
            fetchedAt = utcNow(),
            tokenCost = endpoint.tokenCost,
            source = source,
            triggeredBy = triggeredBy,
            rawJson = rawBody.take(MAX_RAW_JSON),
        )

        try {
            extractMetrics(endpoint, rawBody, snapshot)
        } catch (e: Exception) {
            errorService.record(
                endpoint = endpoint, type = CheaterStatsErrorType.PARSE_ERROR, httpStatus = 200,
                message = "Antwort konnte nicht gelesen werden: ${e.message}",
                responseBody = rawBody, requestUrl = url, queryValue = queryValue,
                affectedDiscordId = DiscordId.orNull(user.discordIdLong), source = source, triggeredBy = triggeredBy,
            )
            return null
        }

        return snapshotRepository.save(snapshot)
    }

    /** Nur was Schwellen und Sortierung brauchen; der Rest bleibt im Roh-JSON, immun gegen Schemaänderungen. */
    private fun extractMetrics(endpoint: CheaterStatsEndpoint, raw: String, target: CheaterStatsSnapshot) {
        when (endpoint) {
            CheaterStatsEndpoint.CHECK_USER -> {
                val r = mapper.readValue(raw, CheaterStatsApiResponse::class.java)
                target.hitCount = r.data.size
                target.found = r.data.isNotEmpty()
                // Mit den derzeit gepflegten Stichwörtern, siehe `CheaterStatsSnapshot.flaggedServerCount`.
                val policy = policyService.getPolicy(CheaterStatsEndpoint.CHECK_USER)
                target.flaggedServerCount = CheaterStatsSignalEvaluator.countFlaggedServers(
                    rolesPerServer = r.data.map { entry -> entry.roles.map { it.roleName } },
                    flaggedKeywords = policy.flaggedRoleKeywords,
                    neutralKeywords = policy.neutralRoleKeywords,
                )
            }

            CheaterStatsEndpoint.THREADSCORE -> {
                val r = mapper.readValue(raw, ThreadScoreResponse::class.java)
                target.threatScore = r.threadScore
                target.trustScore = r.trustScore
                target.confidence = r.confidence
                target.riskLevel = CheaterStatsRiskLevel.fromApi(r.level)?.name
                target.found = r.threadScore != null
                target.hitCount = if (r.threadScore != null) 1 else 0
            }

            CheaterStatsEndpoint.CHECK_MESSAGES -> {
                val r = mapper.readValue(raw, CheckMessagesResponse::class.java)
                target.hitCount = r.data.size
                target.found = r.data.isNotEmpty()
            }

            CheaterStatsEndpoint.ACBANS -> {
                val r = mapper.readValue(raw, AcBansResponse::class.java)
                val summary = r.data?.summary
                target.found = r.found == true
                target.riskScore = summary?.riskScore
                target.riskLevel = CheaterStatsRiskLevel.fromApi(summary?.riskLevel)?.name
                target.banCountTotal = summary?.banCount ?: r.data?.bans?.size
                target.hitCount = r.data?.bans?.size ?: 0
                target.customerGuilds = summary?.customerGuilds
                target.serversVisited = summary?.serversVisited
                target.gameBans = summary?.gameBans ?: r.data?.steam?.banInfo?.numberOfGameBans
                target.hwidCount = summary?.hwidCount ?: r.data?.uniqueHwids?.size
                // Ohne verknüpften Steam-Account (meist) sagt `summary.vacBans` trotzdem etwas.
                target.vacBanned = r.data?.steam?.banInfo?.vacBanned
                    ?: summary?.vacBans?.let { it > 0 }
            }

            CheaterStatsEndpoint.WS -> {
                val r = mapper.readValue(raw, WsResponse::class.java)
                target.found = r.found == true
                target.banCountTotal = r.total ?: r.player?.totalBans
                target.banCountActive = r.active ?: r.player?.activeBans
                // Runden statt abschneiden, damit 74.5 nicht unter eine Schwelle von 75 rutscht.
                target.threatScore = r.player?.threatScore?.let { Math.round(it).toInt() }
                target.riskLevel = CheaterStatsRiskLevel.fromApi(r.player?.riskLevel)?.name
                target.hitCount = r.bans.size
                // Aussagekräftiger als die Ban-Zahl: fünf Bans auf fünf Servern sind ein Muster.
                target.distinctServers = r.player?.distinctServers
            }

            CheaterStatsEndpoint.OCEAN -> {
                val r = mapper.readValue(raw, OceanResponse::class.java)
                target.found = r.found == true
                target.relatedAccounts = r.relatedAccounts.size
                target.hitCount = r.relatedAccounts.size.takeIf { it > 0 }
                    ?: if (r.found == true) 1 else 0
            }

            CheaterStatsEndpoint.APIKEY_STATS -> Unit
        }
    }
}
