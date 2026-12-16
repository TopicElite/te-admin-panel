package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.enums.BanMassRevokeStatus
import de.topicelite.admin_panel.enums.BanSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.database.BanMassRevokeService
import de.topicelite.admin_panel.services.database.BanMassRevokeService.Filter
import de.topicelite.admin_panel.services.database.BanMassRevokeService.MassRevokeException
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import org.springframework.web.util.UriComponentsBuilder
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/**
 * Massen-Entbannung (`/bans/mass-unban`): Filter → Vorschau → Ausführen, dazu die
 * Detailseite je Aktion mit Ergebnis, „Fehlgeschlagene erneut senden“, Nachzüglern und
 * „Rückgängig“. Recht `canMassRevokeBan` **und** `canRevokeBan`. Ausführen, Nachzügler und
 * Rückgängig verlangen die eingetippte Anzahl der Panel-Banns — geprüft im Service, nicht nur im
 * Browser. Tiefe: `docs/handbook/sanctions.md#mass-unban`.
 */
@Controller
@RequestMapping("/bans/mass-unban")
class BanMassRevokeController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val service: BanMassRevokeService,
    private val messages: PanelMessages,
) {
    companion object {
        private const val BASE = "/bans/mass-unban"
        private const val INPUT_PATTERN = "yyyy-MM-dd'T'HH:mm"

        /** Ohne Eingabe sucht der Filter so weit zurück. */
        private const val DEFAULT_WINDOW_HOURS = 6L

        /** Kam die letzte passende Meldung vor weniger Minuten, läuft die Welle vermutlich noch. */
        private const val WAVE_QUIET_MINUTES = 15
    }

    private fun requireAccess(authentication: Authentication): WebUser {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val p = webUser.permissions
        if (!(p.canMassRevokeBan && p.canRevokeBan)) throw ResponseStatusException(HttpStatus.FORBIDDEN)
        return webUser
    }

    /** Eingabe = Wanduhr der Systemzeitzone → UTC; [fallback] ist schon UTC (docs/development.md#times). */
    private fun parse(value: String?, fallback: LocalDateTime): LocalDateTime =
        try { if (value.isNullOrBlank()) fallback else SystemTime.toUtc(LocalDateTime.parse(value)) } catch (e: DateTimeParseException) { fallback }

    private fun buildFilter(from: String?, to: String?, sources: List<String>?, detections: List<String>?): Filter {
        val now = utcNow().truncatedTo(ChronoUnit.MINUTES)
        return Filter(
            from = parse(from, now.minusHours(DEFAULT_WINDOW_HOURS)),
            to = parse(to, now.plusMinutes(1)),
            // LinkedHashSet statt toSet(): Kotlins leeres Set hat `contains(Nothing)` — SpEL findet
            // die Methode dann nicht, und das Template bricht mitten im Rendern ab.
            sources = (sources ?: listOf(BanSource.ANTICHEAT.name))
                .mapNotNull { s -> BanSource.entries.find { it.name == s } }.toCollection(LinkedHashSet()),
            detections = detections.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.toCollection(LinkedHashSet()),
        )
    }

    private fun filterQuery(f: Filter): String = UriComponentsBuilder.fromPath(BASE)
        .queryParam("from", SystemTime.format(f.from, INPUT_PATTERN))
        .queryParam("to", SystemTime.format(f.to, INPUT_PATTERN))
        .apply { f.sources.forEach { queryParam("source", it.name) } }
        .apply { f.detections.forEach { queryParam("detection", it) } }
        .encode().build().toUriString()

    @GetMapping
    fun index(
        authentication: Authentication, model: Model,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(name = "source", required = false) sources: List<String>?,
        @RequestParam(name = "detection", required = false) detections: List<String>?,
    ): String {
        val webUser = requireAccess(authentication)
        val filter = buildFilter(from, to, sources, detections)
        val error = filter.validate()
        model.addAttribute("webUser", webUser)
        model.addAttribute("filter", filter)
        model.addAttribute("filterFrom", SystemTime.format(filter.from, INPUT_PATTERN))
        model.addAttribute("filterTo", SystemTime.format(filter.to, INPUT_PATTERN))
        model.addAttribute("sources", BanSource.entries.filter { it.massRevocable })
        model.addAttribute("filterError", error?.let { messages.get(it) })
        val preview = if (error == null) service.preview(filter) else null
        model.addAttribute("preview", preview)
        model.addAttribute("waveActive", preview?.latestAt?.let { Duration.between(it, utcNow()).toMinutes() < WAVE_QUIET_MINUTES } ?: false)
        model.addAttribute("recent", service.recent())
        model.addAttribute("minReason", BanMassRevokeService.MIN_REASON_LENGTH)
        return "bans/mass-revoke"
    }

    @PostMapping("/start")
    fun start(
        authentication: Authentication, redirect: RedirectAttributes,
        @RequestParam from: String, @RequestParam to: String,
        @RequestParam(name = "source", required = false) sources: List<String>?,
        @RequestParam(name = "detection", required = false) detections: List<String>?,
        @RequestParam(name = "banId", required = false) banIds: List<Long>?,
        @RequestParam reason: String,
        @RequestParam(defaultValue = "false") notifyPlayers: Boolean,
        @RequestParam(required = false) confirmCount: String?,
    ): String {
        val webUser = requireAccess(authentication)
        val filter = buildFilter(from, to, sources ?: emptyList(), detections)
        return try {
            val id = service.start(filter, banIds.orEmpty().toSet(), reason, notifyPlayers, confirmCount, webUser.user)
            redirect.addFlashAttribute("success", messages.get("mass-unban.msg.started", id.toString()))
            "redirect:$BASE/$id"
        } catch (e: MassRevokeException) {
            redirect.addFlashAttribute("error", messages.get(e.ui))
            redirect.addFlashAttribute("reasonDraft", reason)
            "redirect:${filterQuery(filter)}"
        }
    }

    @GetMapping("/{id}")
    fun detail(authentication: Authentication, model: Model, @PathVariable id: Long): String {
        val webUser = requireAccess(authentication)
        val action = service.getAction(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val items = service.items(id)
        model.addAttribute("webUser", webUser)
        model.addAttribute("action", action)
        model.addAttribute("items", items)
        model.addAttribute("filter", service.filterOf(action))
        model.addAttribute("running", action.status == BanMassRevokeStatus.RUNNING || action.status == BanMassRevokeStatus.RETRY_WAIT)
        val done = items.filter { !it.skipped }
        model.addAttribute("counts", AntiCheatUnbanStatus.entries.associate { s -> s.name to done.count { !it.undone && it.wsStatus == s } })
        model.addAttribute("players", done.mapNotNull { it.ban?.affectedUser?.id }.toSet().size)
        model.addAttribute("bans", done.size)
        model.addAttribute("skipped", items.count { it.skipped })
        model.addAttribute("activeItems", items.count { it.panelDone && !it.undone })
        model.addAttribute("canUndo", action.status != BanMassRevokeStatus.UNDONE
            && action.status != BanMassRevokeStatus.RUNNING && action.status != BanMassRevokeStatus.RETRY_WAIT
            && Duration.between(action.createdAt, utcNow()) <= BanMassRevokeService.UNDO_WINDOW)
        val stragglers = if (action.status == BanMassRevokeStatus.DONE || action.status == BanMassRevokeStatus.DONE_WITH_ERRORS)
            service.stragglers(action) else null
        model.addAttribute("stragglers", stragglers)
        return "bans/mass-revoke-detail"
    }

    @PostMapping("/{id}/retry")
    fun retry(authentication: Authentication, redirect: RedirectAttributes, @PathVariable id: Long): String {
        requireAccess(authentication)
        try {
            service.retryFailed(id)
            redirect.addFlashAttribute("success", messages.get("mass-unban.msg.retrying"))
        } catch (e: MassRevokeException) {
            redirect.addFlashAttribute("error", messages.get(e.ui))
        }
        return "redirect:$BASE/$id"
    }

    @PostMapping("/{id}/stragglers")
    fun stragglers(
        authentication: Authentication, redirect: RedirectAttributes, @PathVariable id: Long,
        @RequestParam(name = "banId", required = false) banIds: List<Long>?,
        @RequestParam(required = false) confirmCount: String?,
    ): String {
        requireAccess(authentication)
        try {
            val n = service.addStragglers(id, banIds.orEmpty().toSet(), confirmCount)
            redirect.addFlashAttribute("success", messages.get("mass-unban.msg.stragglers", n))
        } catch (e: MassRevokeException) {
            redirect.addFlashAttribute("error", messages.get(e.ui))
        }
        return "redirect:$BASE/$id"
    }

    @PostMapping("/{id}/undo")
    fun undo(
        authentication: Authentication, redirect: RedirectAttributes, @PathVariable id: Long,
        @RequestParam(required = false) confirmCount: String?,
    ): String {
        val webUser = requireAccess(authentication)
        try {
            val n = service.undo(id, webUser.user, confirmCount)
            redirect.addFlashAttribute("success", messages.get("mass-unban.msg.undone", n))
        } catch (e: MassRevokeException) {
            redirect.addFlashAttribute("error", messages.get(e.ui))
        }
        return "redirect:$BASE/$id"
    }
}
