package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsBanTriggerMode
import de.topicelite.admin_panel.enums.CheaterStatsCheckMode
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsRiskLevel
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.CheaterStatsConfigRepository
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.security.CheaterStatsErrorService
import de.topicelite.admin_panel.services.security.CheaterStatsKeyStatusService
import de.topicelite.admin_panel.services.security.CheaterStatsPolicyService
import de.topicelite.admin_panel.services.security.CheaterStatsUsageService
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * CheaterStats-Konfiguration (`/admin/config/cheaterstats` und darunter): Token, Ignorierliste, Policies je
 * Endpunkt und Stufe, Budgets, Verbrauch, API-Fehler. Lesen mit [SecurityConfigAccess.canView], jeder
 * POST nur mit `canEditSecurityConfig`.
 */
@Controller
class CheaterStatsConfigController(
    private val cheaterStatsConfigRepository: CheaterStatsConfigRepository,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val cheaterStatsErrorService: CheaterStatsErrorService,
    private val policyService: CheaterStatsPolicyService,
    private val usageService: CheaterStatsUsageService,
    private val keyStatusService: CheaterStatsKeyStatusService,
    private val messages: PanelMessages,
) {

    @GetMapping("/admin/config/cheaterstats")
    fun getCheaterStatsConfig(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!SecurityConfigAccess.canView(webUser.permissions)) {
            return NO_PERMISSION
        }
        model.addAttribute("user", webUser)

        // getConfig() legt die Standardzeile an, damit die Policies an einer gespeicherten Config hängen.
        val config = policyService.getConfig()
        model.addAttribute("config", config)
        model.addAttribute("canEdit", webUser.permissions.canEditSecurityConfig)

        // Ablaufdatum aus `apikeystats`; das Handfeld `tokenExpiresAt` gilt nur, wenn die API keines liefert.
        val keyStatus = keyStatusService.get()
        val effectiveExpiry = keyStatus?.effectiveExpiry ?: config.tokenExpiresAt
        model.addAttribute("tokenStatus", tokenStatus(effectiveExpiry))
        model.addAttribute("effectiveExpiry", effectiveExpiry)
        model.addAttribute("expiryFromApi", keyStatus?.effectiveExpiry != null)
        model.addAttribute("openErrorCount", cheaterStatsErrorService.countOpen())

        // getPolicies() legt fehlende Zeilen an: ein neuer Endpunkt erscheint ohne Migration, auf DISABLED.
        val policies = policyService.getPolicies()
        model.addAttribute("policies", CheaterStatsEndpoint.entries.mapNotNull { policies[it] })
        model.addAttribute("checkModes", CheaterStatsCheckMode.entries)
        model.addAttribute("riskLevels", CheaterStatsRiskLevel.entries)
        model.addAttribute("banTriggerModes", CheaterStatsBanTriggerMode.entries)
        model.addAttribute("actionStages", CheaterStatsActionStage.entries)
        model.addAttribute("keyStatus", keyStatusService.get())
        model.addAttribute("tokensUsedToday", usageService.tokensUsedToday())

        return "admin/cheaterstats-config"
    }

    /** Fehlerhistorie der API — von hier aus meldet, wer den Token pflegt, einen Vorfall beim Anbieter. */
    @GetMapping("/admin/config/cheaterstats/errors")
    fun getCheaterStatsErrors(
        @RequestParam(defaultValue = "0") page: Int,
        model: Model,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!SecurityConfigAccess.canView(webUser.permissions)) {
            return NO_PERMISSION
        }
        model.addAttribute("user", webUser)

        val errors = cheaterStatsErrorService.findAllPaged(
            PageRequest.of(page, ERRORS_PER_PAGE, Sort.by(Sort.Direction.DESC, "lastOccurredAt"))
        )
        model.addAttribute("errors", errors.content)
        model.addAttribute("currentPage", page)
        model.addAttribute("totalPages", errors.totalPages)
        model.addAttribute("canEdit", webUser.permissions.canEditSecurityConfig)

        return "admin/cheaterstats-errors"
    }

    /**
     * Speichert die Policy **eines** Endpunkts (ein Formular je Zeile). Automatische Stufen über dem
     * Connect-Budget lehnt die Route ab — auch gegen einen direkten POST.
     */
    @PostMapping("/admin/config/cheaterstats/endpoint/{endpoint}")
    fun saveEndpointPolicy(
        @PathVariable endpoint: CheaterStatsEndpoint,
        @RequestParam mode: CheaterStatsCheckMode,
        @RequestParam(required = false) messageKeywords: String?,
        @RequestParam(required = false) flaggedRoleKeywords: String?,
        @RequestParam(required = false) neutralRoleKeywords: String?,
        @RequestParam(required = false) notes: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }

        val config = policyService.getConfig()
        val policy = policyService.getPolicy(endpoint)

        if (mode.runsOnConnect && endpoint.tokenCost > config.connectTokenBudget) {
            return configPageWith(
                redirectAttributes,
                messages.get("cheaterstats.msg.over-budget", UiMessage(endpoint.labelKey), endpoint.tokenCost, config.connectTokenBudget),
                ok = false,
            )
        }

        policy.mode = mode
        policy.notes = notes?.takeIf { it.isNotBlank() }
        policy.messageKeywords = splitKeywords(messageKeywords)
        policy.flaggedRoleKeywords = splitKeywords(flaggedRoleKeywords)
        policy.neutralRoleKeywords = splitKeywords(neutralRoleKeywords)

        policyService.savePolicy(policy)
        return configPageWith(redirectAttributes, messages.get("cheaterstats.msg.endpoint-saved", UiMessage(endpoint.labelKey)), ok = true)
    }

    /**
     * Speichert die Schwellen **einer** Folge eines Endpunkts. Gelesen wird, was der Endpunkt an
     * Kennzahlen kennt ([CheaterStatsEndpoint.metrics]), nicht, was in [params] steht: ein fremdes
     * Feld wird ignoriert, ein fehlendes leert seine Schwelle.
     */
    @PostMapping("/admin/config/cheaterstats/endpoint/{endpoint}/stage/{stage}")
    fun saveEndpointStage(
        @PathVariable endpoint: CheaterStatsEndpoint,
        @PathVariable stage: CheaterStatsActionStage,
        @RequestParam(required = false) enabled: Boolean?,
        @RequestParam params: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }

        val threshold = policyService.getPolicy(endpoint).threshold(stage)
            ?: return configPageWith(redirectAttributes, messages.get("cheaterstats.msg.stage-not-found", UiMessage(stage.labelKey)), ok = false)

        endpoint.metrics.forEach { metric -> threshold.apply(metric, params[metric.fieldName]) }
        threshold.enabled = enabled ?: false
        policyService.saveThreshold(threshold)

        // Scharf ohne Schwelle löst nie aus — das sagt die Seite sofort.
        val armedWithoutThreshold = threshold.enabled && !threshold.hasAnyThreshold
        val key = if (armedWithoutThreshold) "cheaterstats.msg.stage-saved-no-threshold" else "cheaterstats.msg.stage-saved"
        return configPageWith(
            redirectAttributes,
            messages.get(key, UiMessage(endpoint.labelKey), UiMessage(stage.labelKey)),
            ok = !armedWithoutThreshold,
        )
    }

    /** Budgets und Ban-Logik — betrifft alle Endpunkte gemeinsam. Jeder Wert wird geklemmt. */
    @PostMapping("/admin/config/cheaterstats/budgets")
    fun saveBudgets(
        @RequestParam connectTokenBudget: Int,
        @RequestParam connectCheckBudgetMs: Int,
        @RequestParam dailyTokenBudget: Int,
        @RequestParam reserveTokens: Int,
        @RequestParam minRequestIntervalMs: Int,
        @RequestParam recheckCooldownMinutes: Int,
        @RequestParam banTriggerMode: CheaterStatsBanTriggerMode,
        @RequestParam minSignalCount: Int,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }
        val config = policyService.getConfig()
        config.connectTokenBudget = connectTokenBudget.coerceAtLeast(0)
        config.connectCheckBudgetMs = connectCheckBudgetMs.coerceIn(MIN_CONNECT_CHECK_MS, MAX_CONNECT_CHECK_MS)
        config.dailyTokenBudget = dailyTokenBudget.coerceAtLeast(0)
        config.reserveTokens = reserveTokens.coerceAtLeast(0)
        config.minRequestIntervalMs = minRequestIntervalMs.coerceIn(0, MAX_REQUEST_INTERVAL_MS)
        config.recheckCooldownMinutes = recheckCooldownMinutes.coerceIn(0, MAX_RECHECK_COOLDOWN_MINUTES)
        config.banTriggerMode = banTriggerMode
        config.minSignalCount = minSignalCount.coerceAtLeast(1)
        policyService.saveConfig(config)

        return configPageWith(redirectAttributes, messages.get("cheaterstats.msg.budgets-saved"), ok = true)
    }

    @GetMapping("/admin/config/cheaterstats/usage")
    fun getCheaterStatsUsage(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!SecurityConfigAccess.canView(webUser.permissions)) {
            return NO_PERMISSION
        }
        model.addAttribute("user", webUser)

        val today = SystemTime.today()
        val from = today.minusDays(USAGE_DAYS - 1)
        val rows = usageService.rowsBetween(from, today)

        // Je Tag eine Zeile, neueste zuerst — gruppiert hier, damit das Template es nicht nachbaut.
        model.addAttribute("usageByDate", rows.groupBy { it.usageDate }.toSortedMap(compareByDescending { it }))
        model.addAttribute("ownSum30d", usageService.tokensUsedBetween(from, today))
        model.addAttribute("ownSumToday", usageService.tokensUsedToday())
        model.addAttribute("keyStatus", keyStatusService.get())
        model.addAttribute("config", policyService.getConfig())
        model.addAttribute("canEdit", webUser.permissions.canEditSecurityConfig)

        return "admin/cheaterstats-usage"
    }

    /** Kontingent sofort neu abrufen — kostet 0 Tokens, darf deshalb ein einfacher Knopf sein. */
    @PostMapping("/admin/config/cheaterstats/usage/refresh")
    fun refreshKeyStatus(authentication: Authentication, redirectAttributes: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }
        val ok = keyStatusService.refresh(source = "panel")
        redirectAttributes.addFlashAttribute(
            "csConfigMessage",
            messages.get(if (ok) "cheaterstats.msg.quota-refreshed" else "cheaterstats.msg.quota-failed"),
        )
        redirectAttributes.addFlashAttribute("csConfigMessageOk", ok)
        return "redirect:/admin/config/cheaterstats/usage"
    }

    @PostMapping("/admin/config/cheaterstats/errors/{id}/acknowledge")
    fun acknowledgeCheaterStatsError(
        @PathVariable id: Long,
        @RequestParam(defaultValue = "0") page: Int,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }
        val ok = cheaterStatsErrorService.acknowledge(id, webUser)
        val suffix = if (ok) "acknowledged" else "notFound"
        return "redirect:/admin/config/cheaterstats/errors?page=$page&$suffix"
    }

    /**
     * Token-Ablauf und Auto-Ban. ⚠️ `ignoredServerIds` fasst diese Route nicht an: die Liste steht
     * außerhalb des Formulars und hat eigene Routen — ein fehlender Parameter leerte sie sonst.
     */
    @PostMapping("/admin/config/cheaterstats")
    fun postCheaterStatsConfig(
        @RequestParam(required = false) tokenExpiresAt: String?,
        @RequestParam(required = false) autoBanEnabled: Boolean?,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }

        val config = policyService.getConfig()
        if (!tokenExpiresAt.isNullOrBlank()) {
            config.tokenExpiresAt = SystemTime.toUtc(LocalDateTime.parse(tokenExpiresAt, DateTimeFormatter.ISO_LOCAL_DATE_TIME))
        }
        config.autoBanEnabled = autoBanEnabled ?: false
        cheaterStatsConfigRepository.save(config)

        return "redirect:/admin/config/cheaterstats?saved"
    }

    @PostMapping("/admin/config/cheaterstats/add-ignored-server")
    fun addIgnoredServer(
        @RequestParam serverId: String,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }

        val config = policyService.getConfig()
        config.ignoredServerIds.add(serverId.trim())
        cheaterStatsConfigRepository.save(config)

        return "redirect:/admin/config/cheaterstats?serverAdded"
    }

    @PostMapping("/admin/config/cheaterstats/remove-ignored-server")
    fun removeIgnoredServer(
        @RequestParam serverId: String,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditSecurityConfig) {
            return NO_PERMISSION
        }

        val config = policyService.getConfig()
        config.ignoredServerIds.remove(serverId.trim())
        cheaterStatsConfigRepository.save(config)

        return "redirect:/admin/config/cheaterstats?serverRemoved"
    }

    private fun configPageWith(redirectAttributes: RedirectAttributes, message: String, ok: Boolean): String {
        redirectAttributes.addFlashAttribute("csConfigMessage", message)
        redirectAttributes.addFlashAttribute("csConfigMessageOk", ok)
        return "redirect:/admin/config/cheaterstats"
    }

    /** Kommagetrennte Eingabe zu einer Stichwortliste — leere Einträge fallen raus. */
    private fun splitKeywords(raw: String?): MutableSet<String> =
        raw?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.toMutableSet() ?: mutableSetOf()

    companion object {
        private const val ERRORS_PER_PAGE = 25
        private const val USAGE_DAYS = 30L
        private const val MIN_CONNECT_CHECK_MS = 500
        private const val MAX_CONNECT_CHECK_MS = 30_000

        /** Der Abstand wird im Connect-Pfad abgewartet; mehr ließe Prüfungen am Zeitbudget auslaufen. */
        private const val MAX_REQUEST_INTERVAL_MS = 5_000

        /** Darüber wäre „automatisch beim Verbinden" faktisch abgeschaltet, ohne dass es der Modus zeigt. */
        private const val MAX_RECHECK_COOLDOWN_MINUTES = 1_440

        private const val CRITICAL_DAYS = 3L
        private const val WARNING_DAYS = 7L

        /** Ampel des Token-Ablaufs: `EXPIRED`, `CRITICAL` (≤ 3 Tage), `WARNING` (≤ 7 Tage), `OK`, `NOT_SET`. */
        fun tokenStatus(expiry: LocalDateTime?, now: LocalDateTime = utcNow()): String {
            if (expiry == null) return "NOT_SET"
            val daysUntilExpiry = ChronoUnit.DAYS.between(now, expiry)
            return when {
                daysUntilExpiry < 0 -> "EXPIRED"
                daysUntilExpiry <= CRITICAL_DAYS -> "CRITICAL"
                daysUntilExpiry <= WARNING_DAYS -> "WARNING"
                else -> "OK"
            }
        }
    }
}
