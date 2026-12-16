package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.driver.controllers.FactionWrites.Companion.detail
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.AllianceStatus
import de.topicelite.admin_panel.enums.AnnouncementKind
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.enums.FactionType
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.faction.CharSuggestDto
import de.topicelite.admin_panel.services.faction.FactionAllianceService
import de.topicelite.admin_panel.services.faction.FactionAnnouncementService
import de.topicelite.admin_panel.services.faction.FactionAuditService
import de.topicelite.admin_panel.services.faction.FactionDocService
import de.topicelite.admin_panel.services.faction.FactionException
import de.topicelite.admin_panel.services.faction.FactionForm
import de.topicelite.admin_panel.services.faction.FactionMemberService
import de.topicelite.admin_panel.services.faction.FactionRules
import de.topicelite.admin_panel.services.faction.FactionService
import de.topicelite.admin_panel.services.faction.FactionWarnService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.utils.ConfirmName
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDate

/**
 * Faction management: the list `/factions` and the one detail page `/factions/{id}/view` with everything about
 * a faction (`docs/handbook/factions.md`). Here: list, creating, master data, phases and members. Warns,
 * alliances, documentation and announcements are in [FactionRecordsController]; both return to the detail
 * page with `?tab=`.
 */
@Controller
class FactionController(
    discordOAuth2Service: DiscordOAuth2Service,
    private val factionService: FactionService,
    private val factionMemberService: FactionMemberService,
    private val factionWarnService: FactionWarnService,
    private val factionAllianceService: FactionAllianceService,
    private val factionDocService: FactionDocService,
    private val factionAnnouncementService: FactionAnnouncementService,
    private val factionAuditService: FactionAuditService,
    private val discordGateway: DiscordGateway,
    private val messages: PanelMessages,
    private val rules: FactionRules,
) {
    private val writes = FactionWrites(discordOAuth2Service, messages)

    @GetMapping("/factions")
    fun list(model: Model, authentication: Authentication): String {
        val webUser = writes.webUser(authentication)
        if (!writes.canView(webUser)) return NO_PERMISSION

        model.addAttribute("webUser", webUser)
        model.addAttribute("canManage", writes.canManage(webUser))
        model.addAttribute("factions", factionService.getOverview())
        model.addAttribute("types", FactionType.entries)
        model.addAttribute("jobs", jobsFor(webUser))
        addRules(model)
        return "faction/list"
    }

    /** Owner switches of the faction management: which parts the pages show ([FactionRules]). */
    private fun addRules(model: Model) {
        model.addAttribute("warnsEnabled", rules.warns())
        model.addAttribute("alliancesEnabled", rules.alliances())
        model.addAttribute("trialEnabled", rules.trial())
    }

    /** The job list goes to the FiveM DB, so only for those who can pick a job. */
    private fun jobsFor(webUser: WebUser): List<Any> =
        if (writes.canManage(webUser)) factionService.getAllJobsForSelect() else emptyList()

    @PostMapping("/factions")
    fun create(
        @RequestParam name: String,
        @RequestParam(required = false) shortName: String?,
        @RequestParam(defaultValue = "LEGAL") type: String,
        @RequestParam(required = false) jobName: String?,
        @RequestParam(defaultValue = DEFAULT_COLOR) color: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = writes.webUser(authentication)
        if (!writes.canManage(webUser)) return NO_PERMISSION

        return try {
            val form = FactionForm(name = name, shortName = shortName, type = parseType(type), jobName = jobName, color = color)
            val faction = factionService.create(form, webUser)
            redirectAttributes.addFlashAttribute("success", messages.get("faction.flash.created", faction.name))
            detail(faction.id ?: 0L)
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", writes.problem(e))
            "redirect:/factions"
        }
    }

    @GetMapping("/factions/{id}/view")
    fun view(@PathVariable id: Long, model: Model, authentication: Authentication): String {
        val webUser = writes.webUser(authentication)
        if (!writes.canView(webUser)) return NO_PERMISSION

        val detail = factionService.getDetail(id) ?: return "redirect:/factions?errorFactionNotFound"
        val entity = factionService.getEntity(id)
        val warns = factionWarnService.getWarns(entity)
        // Loaded once for the members tab and the slot usage, otherwise the warning could contradict the table.
        val members = factionMemberService.getMembers(entity)

        model.addAttribute("webUser", webUser)
        model.addAttribute("canManage", writes.canManage(webUser))
        model.addAttribute("canDismissAll", writes.canDismissAll(webUser))
        model.addAttribute("canOpenChars", webUser.permissions.canViewFiveMCharacterDetails || webUser.administrator)
        model.addAttribute("faction", detail)
        model.addAttribute("members", members)
        model.addAttribute("slots", factionService.slotUsage(entity, members))
        model.addAttribute("warns", warns)
        model.addAttribute("activeWarnCount", warns.count { it.active })
        model.addAttribute("totalWarnCount", warns.count { !it.revoked })
        model.addAttribute("alliances", factionAllianceService.getForFaction(entity))
        model.addAttribute("docs", factionDocService.getForFaction(entity))
        model.addAttribute("announcements", factionAnnouncementService.getForFaction(entity))
        model.addAttribute("history", factionAuditService.getForFaction(entity))
        model.addAttribute("allFactions", factionService.getOverview())
        model.addAttribute("statuses", FactionStatus.entries)
        model.addAttribute("types", FactionType.entries)
        model.addAttribute("kinds", AnnouncementKind.entries)
        model.addAttribute("endStatuses", listOf(AllianceStatus.ENDED, AllianceStatus.REVOKED))
        model.addAttribute("jobs", jobsFor(webUser))
        // Only whether the publish button is offered; the real lock sits in NotificationService.
        model.addAttribute("sendsToDiscord", discordGateway.sendsToDiscord())
        addRules(model)
        return "faction/view"
    }

    /** Inline edit of one field; which fields may be written decides the whitelist in [FactionService.updateField]. */
    @PostMapping("/factions/{id}/field")
    fun updateField(
        @PathVariable id: Long,
        @RequestParam field: String,
        @RequestParam(required = false) value: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id) { webUser ->
        factionService.updateField(id, field, value, webUser)
        messages.get("faction.flash.saved")
    }

    /** Phase change; `FactionStatus.allows` decides the allowed targets, the service checks again. */
    @PostMapping("/factions/{id}/phase")
    fun transitionPhase(
        @PathVariable id: Long,
        @RequestParam target: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id) { webUser ->
        val parsed = parseStatus(target)
        factionService.transitionTo(id, parsed, webUser)
        messages.get("faction.flash.phase", UiMessage(parsed.labelKey))
    }

    @PostMapping("/factions/{id}/test-phase")
    fun startTrial(
        @PathVariable id: Long,
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) startAt: LocalDate,
        @RequestParam(defaultValue = "14") trialDays: Long,
        @RequestParam(defaultValue = "7") buildProtectionDays: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id) { webUser ->
        factionService.startTrial(id, startAt, trialDays, buildProtectionDays, webUser)
        messages.get("faction.flash.trial", trialDays)
    }

    @PostMapping("/factions/{id}/dissolve")
    fun dissolve(
        @PathVariable id: Long,
        @RequestParam reason: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id) { webUser ->
        factionService.dissolve(id, reason, webUser)
        messages.get("faction.flash.dissolved")
    }

    @PostMapping("/factions/{id}/members")
    fun addMember(
        @PathVariable id: Long,
        @RequestParam identifier: String,
        @RequestParam(required = false) roleLabel: String?,
        @RequestParam(required = false) note: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, MEMBERS) { webUser ->
        factionMemberService.addManualMember(factionService.getEntity(id), identifier, roleLabel, note, webUser)
        messages.get("faction.flash.linked")
    }

    @PostMapping("/factions/{id}/members/{memberId}/remove")
    fun removeMember(
        @PathVariable id: Long,
        @PathVariable memberId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, MEMBERS) {
        factionMemberService.removeManualMember(memberId)
        messages.get("faction.flash.unlinked")
    }

    /**
     * Dismisses all members of a **dissolved** faction (multijob employments and manual links). Level 3: the
     * faction name has to be typed, checked here.
     */
    @PostMapping("/factions/{id}/members/dismiss-all")
    fun dismissAllMembers(
        @PathVariable id: Long,
        @RequestParam(required = false) confirmName: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = writes.webUser(authentication)
        if (!writes.canDismissAll(webUser)) return NO_PERMISSION

        val faction = factionService.getEntity(id)
        if (!ConfirmName.matches(confirmName, faction.name)) {
            redirectAttributes.addFlashAttribute("error", messages.get("faction.error.confirm-name", faction.name))
            return detail(id, MEMBERS)
        }
        try {
            val r = factionMemberService.dismissAll(faction, webUser)
            val msg = buildString {
                append(messages.get("faction.flash.dismissed", r.jobsRemoved, r.linksRemoved))
                if (r.viaFallback) append(" ").append(messages.get("faction.flash.dismissed-fallback"))
                if (r.failed.isNotEmpty()) append(" ").append(messages.get("faction.flash.dismissed-failed", r.failed.joinToString("; ")))
            }
            redirectAttributes.addFlashAttribute(if (r.failed.isEmpty()) "success" else "error", msg)
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", writes.problem(e))
        }
        return detail(id, MEMBERS)
    }

    /** Autocomplete of the dialog "link member"; searches the FiveM DB, so `canManage`. */
    @GetMapping("/factions/api/characters")
    @ResponseBody
    fun searchCharacters(@RequestParam q: String, authentication: Authentication): List<CharSuggestDto> {
        val webUser = writes.webUser(authentication)
        if (!writes.canManage(webUser)) return emptyList()
        return factionMemberService.searchCharacters(q)
    }

    private fun parseType(value: String) =
        FactionType.entries.find { it.name == value } ?: FactionType.LEGAL

    private fun parseStatus(value: String) =
        FactionStatus.entries.find { it.name == value }
            ?: throw FactionException(UiMessage("faction.error.unknown-status-value", value))

    private companion object {
        const val MEMBERS = "members"
        const val DEFAULT_COLOR = "#818cf8"
    }
}
