package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.CheaterStatsConfig
import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.CheaterStatsConfigRepository
import de.topicelite.admin_panel.repositories.CheaterStatsEntryRepository
import de.topicelite.admin_panel.repositories.CheaterStatsSnapshotRepository
import de.topicelite.admin_panel.repositories.SecurityConfigRepository
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.services.NotificationService
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Die Sicherheitsprüfung beim Connect: Kontoalter, dann CheaterStats. `checkUser` läuft über
 * diesen Weg, weil er `cheater_stats_entries` pflegt und den Fallback bei API-Ausfall trägt; die
 * übrigen Endpunkte laufen über [ConnectEndpointChecks]. Ablauf und Fehlerfälle:
 * `docs/integrations.md`.
 */
@Service
class SecurityCheckService(
    private val userService: UserService,
    userBanService: UserBanService,
    cheaterStatsEntryRepository: CheaterStatsEntryRepository,
    private val securityWhitelistRepository: SecurityWhitelistRepository,
    private val cheaterStatsConfigRepository: CheaterStatsConfigRepository,
    private val securityConfigRepository: SecurityConfigRepository,
    private val notificationService: NotificationService,
    private val errorService: CheaterStatsErrorService,
    private val policyService: CheaterStatsPolicyService,
    queryService: CheaterStatsQueryService,
    private val usageService: CheaterStatsUsageService,
    private val snapshotRepository: CheaterStatsSnapshotRepository,
    private val apiClient: CheaterStatsApiClient,
    private val connection: CheaterStatsConnection,
) {
    private val logger = LoggerFactory.getLogger(SecurityCheckService::class.java)

    /**
     * ⚠️ Muss `jacksonObjectMapper()` sein: ohne Kotlin-Modul scheitern die DTOs mit
     * Pflichtfeldern nur bei Antworten **mit** Treffern, und `PARSE_ERROR` ist fail-open — der
     * auffällige Spieler käme durch. `CheaterStatsApiResponseParsingTest` hält das fest.
     */
    private val objectMapper = jacksonObjectMapper()

    private val sanctions = SecuritySanctions(userBanService, notificationService)
    private val verdict = CheckUserVerdict(sanctions)
    private val entryStore = CheaterStatsEntryStore(cheaterStatsEntryRepository)
    private val fallback = CheckUserFallback(
        cheaterStatsEntryRepository, securityWhitelistRepository, policyService, verdict, logger,
    )
    private val endpointChecks = ConnectEndpointChecks(policyService, queryService, sanctions, logger)

    /** Wird von `PlayerConnectService` aufgerufen. */
    fun checkPlayer(user: User, discordId: DiscordId, connectionId: Int): SecurityCheckResult {
        val whitelist = securityWhitelistRepository.findByUser(user)

        if (whitelist?.bypassAccountAge != true) {
            val ageResult = checkAccountAge(user, discordId, connectionId)
            if (!ageResult.passed) return ageResult
        }
        if (whitelist?.bypassCheaterStats != true) {
            return checkCheaterStatsOnConnect(user, discordId, connectionId)
        }
        return SecurityCheckResult.PASSED
    }

    /** Ist CheaterStats aus, wird auch nichts nachgeschlagen — sonst kostete es weiter Abfragen je Connect. */
    private fun checkCheaterStatsOnConnect(user: User, discordId: DiscordId, connectionId: Int): SecurityCheckResult {
        val config = policyService.getConfig()
        if (!connection.enabled()) return SecurityCheckResult.PASSED

        val firstConnect = user.fiveMUser?.firstJoin == null
        val lastChecked = lastCheckedPerEndpoint(user)
        val policies = policyService.getPolicies()

        val checkUserResult = runCheckUserOnConnect(user, discordId, connectionId, config, policies, firstConnect, lastChecked)
        if (!checkUserResult.passed) return checkUserResult

        val extraResult = endpointChecks.run(
            user = user,
            discordId = discordId,
            connectionId = connectionId,
            config = config,
            policies = policies,
            firstConnect = firstConnect,
            lastChecked = lastChecked,
        )
        return if (extraResult.passed) SecurityCheckResult.PASSED else extraResult
    }

    private fun runCheckUserOnConnect(
        user: User,
        discordId: DiscordId,
        connectionId: Int,
        config: CheaterStatsConfig,
        policies: Map<CheaterStatsEndpoint, CheaterStatsEndpointPolicy>,
        firstConnect: Boolean,
        lastChecked: Map<CheaterStatsEndpoint, LocalDateTime>,
    ): SecurityCheckResult {
        val policy = policies[CheaterStatsEndpoint.CHECK_USER]
        val inCooldown = policy != null &&
            policyService.isWithinRecheckCooldown(config, policy, lastChecked[CheaterStatsEndpoint.CHECK_USER])

        if (policy != null && policyService.runsOnThisConnect(policy, firstConnect, lastChecked.keys) && !inCooldown) {
            return checkCheaterStats(user, discordId, connectionId)
        }
        if (inCooldown) {
            logger.debug(
                "CheaterStats: {} for {} skipped — last checked {}, cooldown {} min",
                CheaterStatsEndpoint.CHECK_USER.name, user.username,
                lastChecked[CheaterStatsEndpoint.CHECK_USER], config.recheckCooldownMinutes,
            )
        } else {
            logger.debug(
                "CheaterStats: {} does not run on this connect of {} (mode {}, firstConnect={})",
                CheaterStatsEndpoint.CHECK_USER.name, user.username,
                policy?.mode?.name ?: "—", firstConnect,
            )
        }
        return SecurityCheckResult.PASSED
    }

    /**
     * Wann dieser Spieler je Endpunkt zuletzt geprüft wurde. Ist das nicht lesbar, gilt „noch
     * nichts geprüft“: lieber einmal zu oft prüfen als den Connect aufhalten.
     */
    private fun lastCheckedPerEndpoint(user: User): Map<CheaterStatsEndpoint, LocalDateTime> = try {
        snapshotRepository.findLastCheckedPerEndpoint(user)
            .mapNotNull { row ->
                val endpoint = row.getOrNull(0) as? CheaterStatsEndpoint ?: return@mapNotNull null
                val fetchedAt = row.getOrNull(1) as? LocalDateTime ?: return@mapNotNull null
                endpoint to fetchedAt
            }
            .toMap()
    } catch (e: Exception) {
        logger.warn("CheaterStats: previous checks of ${user.username} not readable: ${e.message}")
        emptyMap()
    }

    /** Minimum account age the connect check demands, 0 = account age check off (or not configured). */
    fun connectAccountAgeMinDays(): Int {
        val config = securityConfigRepository.findFirst() ?: return 0
        return if (config.accountAgeCheckEnabled) config.minAccountAgeDays.coerceAtLeast(0) else 0
    }

    /** Switch "Discord ban for too young accounts" (`/admin/config/security`); on without a saved configuration. */
    fun discordBanForYoungAccounts(): Boolean = securityConfigRepository.findFirst()?.accountAgeDiscordBan ?: true

    fun checkAccountAge(user: User, discordId: DiscordId, connectionId: Int): SecurityCheckResult {
        val config = securityConfigRepository.findFirst() ?: return SecurityCheckResult.PASSED
        if (!config.accountAgeCheckEnabled) return SecurityCheckResult.PASSED

        val createdAt = discordId.createdAt
        user.discordCreatedAt = createdAt
        userService.save(user)

        val accountAgeDays = ChronoUnit.DAYS.between(createdAt, utcNow())
        val securityWhitelist = securityWhitelistRepository.findByUser(user)
        if (accountAgeDays >= config.minAccountAgeDays || securityWhitelist?.bypassAccountAge == true) {
            return SecurityCheckResult.PASSED
        }

        if (config.accountAgeAutoBan && !sanctions.hasActiveBan(user)) {
            sanctions.ban(
                user = user,
                reason = "Sicherheitsbann: Discord Account zu jung (${accountAgeDays} Tage, Minimum: ${config.minAccountAgeDays} Tage)",
                additionalInfo = mapOf(
                    "accountAgeDays" to accountAgeDays,
                    "minAgeDays" to config.minAccountAgeDays,
                    "discordCreatedAt" to createdAt.toString()
                ),
                connectionId = connectionId
            )
        }
        return SecurityCheckResult(
            passed = false,
            reason = SecurityCheckReason.ACCOUNT_TOO_YOUNG,
            accountAgeDays = accountAgeDays.toInt(),
            minAgeDays = config.minAccountAgeDays,
            discordCreatedAt = createdAt
        )
    }

    /** `checkUser` für einen Spieler; [executeBan] = false wertet nur aus (Knopf in der Nutzerakte). */
    fun checkCheaterStats(
        user: User,
        discordId: DiscordId,
        connectionId: Int,
        executeBan: Boolean = true,
        source: String = CheaterStatsQueryService.SOURCE_CONNECT,
        triggeredBy: WebUser? = null,
    ): SecurityCheckResult {
        val config = cheaterStatsConfigRepository.findFirst()
        if (config == null) {
            logger.debug("CheaterStats: no config entry found — check skipped")
            return SecurityCheckResult.PASSED
        }
        if (!connection.enabled()) {
            logger.debug("CheaterStats: module off or no API token — check skipped")
            return SecurityCheckResult.PASSED
        }
        if (config.tokenExpiresAt != null && config.tokenExpiresAt!!.isBefore(utcNow())) {
            notificationService.sendTokenExpiredWarning()
            return SecurityCheckResult.PASSED
        }

        val call = CheckUserCall(user, discordId, connectionId, executeBan, source, triggeredBy)
        return when (val apiResult = callCheckUser(discordId, config, source)) {
            is CheaterStatsCallResult.Success -> onSuccess(call, config, apiResult.rawBody)
            is CheaterStatsCallResult.Rejected -> onRejected(call, apiResult)
            is CheaterStatsCallResult.Unreachable -> onUnreachable(call, config, apiResult)
            is CheaterStatsCallResult.Skipped -> {
                logger.debug("CheaterStats skipped: ${apiResult.reason}")
                SecurityCheckResult.PASSED
            }
        }
    }

    private fun onSuccess(call: CheckUserCall, config: CheaterStatsConfig, rawBody: String): SecurityCheckResult {
        errorService.markRecovered(CheaterStatsEndpoint.CHECK_USER)
        usageService.record(CheaterStatsEndpoint.CHECK_USER, call.source, CheaterStatsEndpoint.CHECK_USER.tokenCost)

        val response = parseResponse(rawBody, call) ?: return SecurityCheckResult.PASSED

        val policy = policyService.getPolicy(CheaterStatsEndpoint.CHECK_USER)
        val relevantEntries = response.data.filter { it.serverId !in config.ignoredServerIds }
        if (relevantEntries.isNotEmpty()) entryStore.save(call.user, relevantEntries)

        // Auch ein sauberes Ergebnis bekommt einen Snapshot, sonst zeigt die Akte „Noch nie geprüft“.
        val snapshot = verdict.snapshot(
            user = call.user,
            discordId = call.discordId,
            rawBody = rawBody,
            relevantEntries = relevantEntries,
            policy = policy,
            source = call.source,
            triggeredBy = call.triggeredBy,
        )
        persistSnapshot(snapshot)

        return verdict.evaluate(
            user = call.user,
            snapshot = snapshot,
            policy = policy,
            config = config,
            evidence = CheckUserVerdict.Evidence(
                entryCount = relevantEntries.size,
                serverNames = relevantEntries.map { it.serverName },
                apiEntries = relevantEntries,
            ),
            connectionId = call.connectionId,
            executeBan = call.executeBan,
            reason = SecurityCheckReason.CHEATER_STATS,
        )
    }

    /** 4xx ist unser Problem (Token, Kontingent, Ratelimit), nicht das des Spielers: fail-open. */
    private fun onRejected(call: CheckUserCall, apiResult: CheaterStatsCallResult.Rejected): SecurityCheckResult {
        usageService.record(CheaterStatsEndpoint.CHECK_USER, call.source, 0, failed = true)
        recordError(
            call, apiResult.type, apiResult.httpStatus,
            "CheaterStats hat die Anfrage abgelehnt (HTTP ${apiResult.httpStatus})", apiResult.body,
        )
        return SecurityCheckResult.PASSED
    }

    /** Nur ein echter Ausfall darf in den Fallback; `PARSE_ERROR` sagt nichts über den Spieler. */
    private fun onUnreachable(
        call: CheckUserCall,
        config: CheaterStatsConfig,
        apiResult: CheaterStatsCallResult.Unreachable,
    ): SecurityCheckResult {
        usageService.record(CheaterStatsEndpoint.CHECK_USER, call.source, 0, failed = true)
        recordError(call, apiResult.type, null, apiResult.cause, null)
        if (!apiResult.type.allowsFallback) return SecurityCheckResult.PASSED

        notificationService.sendCheaterStatsApiUnavailable()
        return fallback.check(call.user, config, call.connectionId, call.executeBan)
    }

    /** Ein Schemafehler wird als `PARSE_ERROR` sichtbar, statt jeden Spieler still durchzulassen. */
    private fun parseResponse(rawBody: String, call: CheckUserCall): CheaterStatsApiResponse? = try {
        objectMapper.readValue(rawBody, CheaterStatsApiResponse::class.java)
    } catch (e: Exception) {
        recordError(call, CheaterStatsErrorType.PARSE_ERROR, HTTP_OK, "Antwort konnte nicht gelesen werden: ${e.message}", rawBody)
        null
    }

    private fun recordError(
        call: CheckUserCall,
        type: CheaterStatsErrorType,
        httpStatus: Int?,
        message: String,
        responseBody: String?,
    ) {
        errorService.record(
            endpoint = CheaterStatsEndpoint.CHECK_USER,
            type = type,
            httpStatus = httpStatus,
            message = message,
            responseBody = responseBody,
            requestUrl = checkUserUrl(call.discordId),
            queryValue = call.discordId.toString(),
            affectedDiscordId = call.discordId,
            source = call.source,
            triggeredBy = call.triggeredBy,
        )
    }

    private fun checkUserUrl(discordId: DiscordId): String =
        apiClient.buildUrl(CheaterStatsEndpoint.CHECK_USER, connection.baseUrl, discordId.toString())

    /** Über den gemeinsamen Client, damit auch `checkUser` Drossel und Wiederholung bekommt. */
    private fun callCheckUser(discordId: DiscordId, config: CheaterStatsConfig, source: String): CheaterStatsCallResult =
        apiClient.callUrl(
            endpoint = CheaterStatsEndpoint.CHECK_USER,
            url = checkUserUrl(discordId),
            apiToken = connection.apiToken,
            minIntervalMs = config.minRequestIntervalMs.toLong(),
            maxThrottleWaitMs = CheaterStatsQueryService.maxThrottleWaitMs(config, source),
        )

    /** Der Snapshot ist Anzeige und Historie: ein Fehler beim Speichern darf die Prüfung nicht kippen. */
    private fun persistSnapshot(snapshot: CheaterStatsSnapshot) {
        try {
            snapshotRepository.save(snapshot)
        } catch (e: Exception) {
            logger.warn("Could not save CheaterStats snapshot: ${e.message}")
        }
    }

    /** Die Eingaben eines `checkUser`-Aufrufs, die alle Ausgänge brauchen. */
    private data class CheckUserCall(
        val user: User,
        val discordId: DiscordId,
        val connectionId: Int,
        val executeBan: Boolean,
        val source: String,
        val triggeredBy: WebUser?,
    )

    private companion object {
        const val HTTP_OK = 200
    }
}
