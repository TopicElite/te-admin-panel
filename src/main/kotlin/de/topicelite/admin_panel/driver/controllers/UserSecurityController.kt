package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.exceptions.CheaterStatsRateLimitExceededException
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.CheaterStatsEntryRepository
import de.topicelite.admin_panel.repositories.CheaterStatsSnapshotRepository
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.security.CheaterStatsPolicyService
import de.topicelite.admin_panel.services.security.CheaterStatsPresentationService
import de.topicelite.admin_panel.services.security.CheaterStatsQueryService
import de.topicelite.admin_panel.services.security.CheaterStatsRateLimiter
import de.topicelite.admin_panel.services.security.SecurityCheckService
import org.slf4j.LoggerFactory
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.annotation.Transactional
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Security-Reiter der Akte: Security-Whitelist (`/user/{discordIdLong}/security-whitelist/…`) und
 * manuelle CheaterStats-Prüfungen (`/user/{discordIdLong}/cs/check…`).
 */
@Controller
class UserSecurityController(
    private val userService: UserService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val securityWhitelistRepository: SecurityWhitelistRepository,
    private val fiveMApiService: FiveMApiService,
    private val securityCheckService: SecurityCheckService,
    private val cheaterStatsRateLimiter: CheaterStatsRateLimiter,
    private val cheaterStatsPolicyService: CheaterStatsPolicyService,
    private val cheaterStatsQueryService: CheaterStatsQueryService,
    private val messages: PanelMessages,
    cheaterStatsEntryRepository: CheaterStatsEntryRepository,
    cheaterStatsSnapshotRepository: CheaterStatsSnapshotRepository,
    cheaterStatsPresentationService: CheaterStatsPresentationService,
) {
    // Logger-Kategorie der früheren Klasse, damit Log-Filter weiter greifen.
    private val logger = LoggerFactory.getLogger(UserController::class.java)

    private val whitelistEntries = SecurityWhitelistEntries(securityWhitelistRepository, fiveMApiService)

    private val cheaterStatsRecord = CheaterStatsRecordModel(
        cheaterStatsEntryRepository, cheaterStatsSnapshotRepository, cheaterStatsPolicyService, cheaterStatsPresentationService,
    )

    @PostMapping("/user/{discordIdLong}/security-whitelist/add")
    fun postAddSecurityWhitelist(
        @RequestParam reason: String,
        @RequestParam(required = false) bypassAccountAge: Boolean?,
        @RequestParam(required = false) bypassCheaterStats: Boolean?,
        authentication: Authentication,
        @PathVariable discordIdLong: Long
    ): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityWhitelist) {
            return "$redirectUrl?noPermissionForSecurityWhitelist"
        }

        try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong)
                ?: return "$redirectUrl?errorSecurityWhitelist"
            if (!whitelistEntries.add(affectedUser, webUser, reason, bypassAccountAge ?: false, bypassCheaterStats ?: false)) {
                return "$redirectUrl?errorSecurityWhitelist"
            }
            return "$redirectUrl?securityWhitelistAdded"
        } catch (e: Exception) {
            e.printStackTrace()
            return "$redirectUrl?errorSecurityWhitelist"
        }
    }

    @PostMapping("/user/{discordIdLong}/security-whitelist/edit")
    fun postEditSecurityWhitelist(
        @RequestParam reason: String,
        @RequestParam(required = false) bypassAccountAge: Boolean?,
        @RequestParam(required = false) bypassCheaterStats: Boolean?,
        authentication: Authentication,
        @PathVariable discordIdLong: Long
    ): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityWhitelist) {
            return "$redirectUrl?noPermissionForSecurityWhitelist"
        }

        try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong)
                ?: return "$redirectUrl?errorSecurityWhitelist"
            val whitelist = securityWhitelistRepository.findByUser(affectedUser)
                ?: return "$redirectUrl?errorSecurityWhitelist"

            whitelist.reason = reason
            whitelist.bypassAccountAge = bypassAccountAge ?: false
            whitelist.bypassCheaterStats = bypassCheaterStats ?: false
            securityWhitelistRepository.save(whitelist)

            return "$redirectUrl?securityWhitelistUpdated"
        } catch (e: Exception) {
            e.printStackTrace()
            return "$redirectUrl?errorSecurityWhitelist"
        }
    }

    @Transactional
    @PostMapping("/user/{discordIdLong}/security-whitelist/remove")
    fun postRemoveSecurityWhitelist(
        authentication: Authentication,
        @PathVariable discordIdLong: Long
    ): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityWhitelist) {
            return "$redirectUrl?noPermissionForSecurityWhitelist"
        }

        try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong)
                ?: return "$redirectUrl?errorSecurityWhitelist"
            securityWhitelistRepository.deleteByUser(affectedUser)
            fiveMApiService.updateWhitelist(affectedUser.discordId, false, webUser.user.username)
            return "$redirectUrl?securityWhitelistDeleted"
        } catch (e: Exception) {
            e.printStackTrace()
            return "$redirectUrl?errorSecurityWhitelist"
        }
    }

    /** Bestandsroute — bleibt als Alias auf `CHECK_USER` erhalten (alte Links, Lesezeichen). */
    @PostMapping("/user/{discordIdLong}/cs/check")
    fun checkCheaterStats(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        redirectAttributes: RedirectAttributes,
    ): String = checkCheaterStatsEndpoint(
        authentication, discordIdLong, CheaterStatsEndpoint.CHECK_USER, null, null, redirectAttributes,
    )

    /** AJAX-Zwilling der Bestandsroute — das Formular „Erneut prüfen" postet weiterhin hierher. */
    @PostMapping("/user/{discordIdLong}/cs/check", headers = ["X-Cs-Ajax"])
    fun checkCheaterStatsAjax(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        model: Model,
    ): String = checkCheaterStatsEndpointAjax(
        authentication, discordIdLong, CheaterStatsEndpoint.CHECK_USER, null, null, model,
    )

    /**
     * Manuelle CheaterStats-Prüfung **eines** Endpunkts aus der Akte; die Meldung kommt als
     * Flash-Attribut zurück. ⚠️ Jeder Aufruf kostet Tokens — die Bremsen stehen in [runCheaterStatsCheck].
     *
     * @param queryMode nur für `ws`: `discordId` (Standard), `license` oder `name`.
     * @param queryValue der zu suchende Wert bei `license`/`name`; sonst wird die Discord-ID genommen.
     */
    @PostMapping("/user/{discordIdLong}/cs/check/{endpoint}")
    fun checkCheaterStatsEndpoint(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        @PathVariable endpoint: CheaterStatsEndpoint,
        @RequestParam(required = false) queryMode: String?,
        @RequestParam(required = false) queryValue: String?,
        redirectAttributes: RedirectAttributes,
    ): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) { return "$redirectUrl?noPermissionForViewUser" }

        val outcome = runCheaterStatsCheck(webUser, discordIdLong, endpoint, queryMode, queryValue)
        redirectAttributes.addFlashAttribute("csCheckMessage", messages.get(outcome.message))
        redirectAttributes.addFlashAttribute("csCheckMessageOk", outcome.ok)
        return redirectUrl
    }

    /**
     * Dieselbe Prüfung als AJAX: gleicher Pfad und gleiche Parameter, erkannt am Header `X-Cs-Ajax`.
     * Zurück kommt nur der neu gerenderte Baustein aus `fragments/cheaterstats`; ohne JavaScript
     * greift die Redirect-Route.
     */
    @PostMapping("/user/{discordIdLong}/cs/check/{endpoint}", headers = ["X-Cs-Ajax"])
    fun checkCheaterStatsEndpointAjax(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        @PathVariable endpoint: CheaterStatsEndpoint,
        @RequestParam(required = false) queryMode: String?,
        @RequestParam(required = false) queryValue: String?,
        model: Model,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) {
            throw AccessDeniedException("Not allowed to view users.")
        }

        val outcome = runCheaterStatsCheck(webUser, discordIdLong, endpoint, queryMode, queryValue)
        model.addAttribute("csAjaxMessage", messages.get(outcome.message))
        model.addAttribute("csAjaxMessageOk", outcome.ok)
        model.addAttribute("csDiscordId", discordIdLong)
        model.addAttribute("csConnectBudget", cheaterStatsPolicyService.getConfig().connectTokenBudget)
        model.addAttribute("canRunCsChecks", CheaterStatsRecordModel.canRunChecks(webUser))

        return if (endpoint == CheaterStatsEndpoint.CHECK_USER) {
            cheaterStatsRecord.addServerPane(model, outcome.user)
            "fragments/cheaterstats :: serverPane"
        } else {
            cheaterStatsRecord.addEndpointCard(model, outcome.user, endpoint)
            "fragments/cheaterstats :: endpointCard"
        }
    }

    /**
     * Ergebnis einer manuellen Prüfung: Meldung für die UI und der geprüfte User. Der User ist auch
     * bei einem gescheiterten Abruf gesetzt, damit die AJAX-Route den bisherigen Stand zeigt; nur bei
     * den Vorab-Abbrüchen (Recht, Policy, Rate-Limit) ist er `null`.
     */
    private data class CsCheckOutcome(val ok: Boolean, val message: UiMessage, val user: User?)

    /**
     * Die eigentliche Prüfung — eine Stelle für Redirect- und AJAX-Route, damit die Bremsen nicht
     * auseinanderlaufen. ⚠️ Jeder Aufruf kostet Tokens (3 bis 25); davor stehen das Recht
     * `canRunCheaterStatsChecks`, der Rate-Limiter und die Policy des Endpunkts — ein auf `DISABLED`
     * gestellter Endpunkt lässt sich auch per direktem POST nicht auslösen.
     */
    private fun runCheaterStatsCheck(
        webUser: WebUser,
        discordIdLong: Long,
        endpoint: CheaterStatsEndpoint,
        queryMode: String?,
        queryValue: String?,
    ): CsCheckOutcome {
        refuseCheck(webUser, discordIdLong, endpoint)?.let { return CsCheckOutcome(false, it, null) }

        return try {
            val affectedUser = userService.findOrCreateForPath(discordIdLong)
                ?: return CsCheckOutcome(false, UiMessage("user.cs.check.user-not-loaded"), null)
            if (endpoint == CheaterStatsEndpoint.CHECK_USER) checkUser(webUser, affectedUser)
            else queryEndpoint(webUser, affectedUser, discordIdLong, endpoint, queryMode, queryValue)
        } catch (e: Exception) {
            logger.error("Manual CheaterStats check ($endpoint) for $discordIdLong failed: ${e.message}", e)
            CsCheckOutcome(false, UiMessage("user.cs.check.error"), null)
        }
    }

    /** Recht, Endpunkt, Policy und Rate-Limit; `null` = die Prüfung darf laufen (und ist gezählt). */
    private fun refuseCheck(webUser: WebUser, discordIdLong: Long, endpoint: CheaterStatsEndpoint): UiMessage? {
        if (!webUser.permissions.canRunCheaterStatsChecks && !webUser.administrator) {
            return UiMessage("user.cs.check.no-permission")
        }
        if (endpoint == CheaterStatsEndpoint.APIKEY_STATS) {
            return UiMessage("user.cs.check.quota-not-per-player")
        }
        if (!cheaterStatsPolicyService.canRunManually(endpoint)) {
            return UiMessage("user.cs.check.not-available", UiMessage(endpoint.labelKey))
        }
        return try {
            val target = DiscordId.orNull(discordIdLong) ?: return UiMessage("user.cs.check.user-not-loaded")
            cheaterStatsRateLimiter.checkAndRecord(webUser.id ?: 0L, target, endpoint)
            null
        } catch (e: CheaterStatsRateLimitExceededException) {
            e.userMessage
        }
    }

    /** Bestandsweg für `CHECK_USER`: pflegt zusätzlich `cheater_stats_entries` und den Cache-Fallback. */
    private fun checkUser(webUser: WebUser, affectedUser: User): CsCheckOutcome {
        securityCheckService.checkCheaterStats(
            user = affectedUser, discordId = affectedUser.discordId, connectionId = 0,
            executeBan = false, source = "panel", triggeredBy = webUser,
        )
        return CsCheckOutcome(true, UiMessage("user.msg.success-check-cheater-stats"), affectedUser)
    }

    private fun queryEndpoint(
        webUser: WebUser,
        affectedUser: User,
        discordIdLong: Long,
        endpoint: CheaterStatsEndpoint,
        queryMode: String?,
        queryValue: String?,
    ): CsCheckOutcome {
        val config = cheaterStatsPolicyService.getConfig()
        val policy = cheaterStatsPolicyService.getPolicy(endpoint)
        // `ws` sucht wahlweise nach Lizenz oder Name; alles andere immer über die Discord-ID.
        val useAlternate = endpoint == CheaterStatsEndpoint.WS &&
            !queryMode.isNullOrBlank() && queryMode != "discordId" && !queryValue.isNullOrBlank()
        val snapshot = cheaterStatsQueryService.run(
            user = affectedUser,
            endpoint = endpoint,
            config = config,
            queryValue = if (useAlternate) queryValue.trim() else discordIdLong.toString(),
            source = "panel",
            triggeredBy = webUser,
            queryParamOverride = if (useAlternate) queryMode else null,
            keyword = policy.messageKeywords.firstOrNull(),
        ) ?: return CsCheckOutcome(false, UiMessage("user.cs.check.fetch-failed", UiMessage(endpoint.labelKey)), affectedUser)

        val label = UiMessage(endpoint.labelKey)
        val message = if (snapshot.found) UiMessage("user.cs.check.fetched-hits", label, endpoint.tokenCost, snapshot.hitCount)
        else UiMessage("user.cs.check.fetched-none", label, endpoint.tokenCost)
        return CsCheckOutcome(true, message, affectedUser)
    }

    private fun userView(discordIdLong: Long) = "redirect:/user/$discordIdLong/view"
}
