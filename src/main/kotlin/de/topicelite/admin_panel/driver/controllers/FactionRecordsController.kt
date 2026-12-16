package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.enums.AllianceStatus
import de.topicelite.admin_panel.enums.AnnouncementKind
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.faction.AnnouncementDraft
import de.topicelite.admin_panel.services.faction.FactionAllianceService
import de.topicelite.admin_panel.services.faction.FactionAnnouncementService
import de.topicelite.admin_panel.services.faction.FactionDocService
import de.topicelite.admin_panel.services.faction.FactionException
import de.topicelite.admin_panel.services.faction.FactionService
import de.topicelite.admin_panel.services.faction.FactionWarnService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.time.SystemTime
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * The record tabs of a faction's detail page: warns, alliances, documentation and public announcements. Every
 * route needs `canManageFactions` and returns to the detail page with its tab ([FactionWrites]).
 */
@Controller
class FactionRecordsController(
    discordOAuth2Service: DiscordOAuth2Service,
    private val factionService: FactionService,
    private val factionWarnService: FactionWarnService,
    private val factionAllianceService: FactionAllianceService,
    private val factionDocService: FactionDocService,
    private val factionAnnouncementService: FactionAnnouncementService,
    private val messages: PanelMessages,
) {
    private val writes = FactionWrites(discordOAuth2Service, messages)

    @PostMapping("/factions/{id}/warns")
    fun issueWarn(
        @PathVariable id: Long,
        @RequestParam reason: String,
        @RequestParam(defaultValue = "14") durationDays: Long,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) issuedAt: LocalDateTime?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, WARNS) { webUser ->
        // issuedAt is the wall clock of the system time zone (datetime-local).
        factionWarnService.issueWarn(factionService.getEntity(id), reason, durationDays, issuedAt?.let(SystemTime::toUtc), webUser)
        messages.get("faction.flash.warn-issued", durationDays)
    }

    @PostMapping("/factions/{id}/warns/{warnId}/revoke")
    fun revokeWarn(
        @PathVariable id: Long,
        @PathVariable warnId: Long,
        @RequestParam reason: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, WARNS) { webUser ->
        factionWarnService.revokeWarn(warnId, reason, webUser)
        messages.get("faction.flash.warn-revoked")
    }

    @PostMapping("/factions/{id}/alliances")
    fun createAlliance(
        @PathVariable id: Long,
        @RequestParam partnerId: Long,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) submittedAt: LocalDate?,
        @RequestParam(required = false) conditions: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, ALLIANCES) { webUser ->
        factionAllianceService.create(id, partnerId, submittedAt, conditions, webUser)
        messages.get("faction.flash.alliance-submitted")
    }

    @PostMapping("/factions/{id}/alliances/{allianceId}/approve")
    fun approveAlliance(
        @PathVariable id: Long,
        @PathVariable allianceId: Long,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) approvedAt: LocalDate?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, ALLIANCES) { webUser ->
        factionAllianceService.approve(allianceId, approvedAt, webUser)
        messages.get("faction.flash.alliance-approved")
    }

    @PostMapping("/factions/{id}/alliances/{allianceId}/end")
    fun endAlliance(
        @PathVariable id: Long,
        @PathVariable allianceId: Long,
        @RequestParam status: String,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) endedAt: LocalDate?,
        @RequestParam(required = false) reason: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, ALLIANCES) { webUser ->
        val parsed = AllianceStatus.entries.find { it.name == status }
            ?: throw FactionException(UiMessage("faction.error.unknown-status"))
        factionAllianceService.end(allianceId, parsed, endedAt, reason, webUser)
        messages.get("faction.flash.alliance-ended")
    }

    @PostMapping("/factions/{id}/documentation")
    fun createDoc(
        @PathVariable id: Long,
        @RequestParam title: String,
        @RequestParam(required = false, defaultValue = "") body: String,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) entryDate: LocalDate?,
        @RequestParam(required = false) factionIds: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, DOCUMENTATION) { webUser ->
        // The calling faction is always included, otherwise the entry would vanish from the page it was created on.
        val targets = (factionIds?.toSet() ?: emptySet()) + id
        factionDocService.create(title, body, entryDate, targets, webUser)
        messages.get("faction.flash.doc-created")
    }

    @PostMapping("/factions/{id}/documentation/{docId}/edit")
    fun editDoc(
        @PathVariable id: Long,
        @PathVariable docId: Long,
        @RequestParam title: String,
        @RequestParam(required = false, defaultValue = "") body: String,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) entryDate: LocalDate?,
        @RequestParam(required = false) factionIds: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, DOCUMENTATION) { webUser ->
        factionDocService.update(docId, title, body, entryDate, factionIds?.toSet() ?: emptySet(), webUser)
        messages.get("faction.flash.doc-saved")
    }

    @PostMapping("/factions/{id}/documentation/{docId}/delete")
    fun deleteDoc(
        @PathVariable id: Long,
        @PathVariable docId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, DOCUMENTATION) { webUser ->
        factionDocService.softDelete(docId, webUser)
        messages.get("faction.flash.doc-deleted")
    }

    /** Prefill of the announcement dialog (warn, dissolution, test phase, alliance). */
    @GetMapping("/factions/api/draft")
    @ResponseBody
    fun draft(
        @RequestParam source: String,
        @RequestParam id: Long,
        authentication: Authentication,
    ): AnnouncementDraft? {
        val webUser = writes.webUser(authentication)
        if (!writes.canManage(webUser)) return null
        return runCatching {
            when (source) {
                "warn" -> factionAnnouncementService.draftFromWarn(id)
                "dissolution" -> factionAnnouncementService.draftFromDissolve(id)
                "test-phase" -> factionAnnouncementService.draftFromTrial(id)
                "alliance" -> factionAnnouncementService.draftFromAlliance(id)
                else -> null
            }
        }.getOrNull()
    }

    @PostMapping("/factions/{id}/announcements")
    fun createAnnouncement(
        @PathVariable id: Long,
        @RequestParam kind: String,
        @RequestParam title: String,
        @RequestParam body: String,
        @RequestParam(required = false) sourceWarnId: Long?,
        @RequestParam(required = false) sourceAllianceId: Long?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, ANNOUNCEMENTS) { webUser ->
        val parsed = AnnouncementKind.entries.find { it.name == kind } ?: AnnouncementKind.OTHER
        factionAnnouncementService.create(parsed, id, title, body, sourceWarnId, sourceAllianceId, webUser)
        messages.get("faction.flash.announcement-created")
    }

    /**
     * Posts an announcement to the public Discord channel. Only works on the sending instance; elsewhere the
     * service reports an error instead of faking a post.
     */
    @PostMapping("/factions/{id}/announcements/{announcementId}/publish")
    fun publishAnnouncement(
        @PathVariable id: Long,
        @PathVariable announcementId: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, ANNOUNCEMENTS) { webUser ->
        factionAnnouncementService.publishToDiscord(announcementId, webUser)
        messages.get("faction.flash.announcement-published")
    }

    @PostMapping("/factions/{id}/announcements/{announcementId}/withdraw")
    fun withdrawAnnouncement(
        @PathVariable id: Long,
        @PathVariable announcementId: Long,
        @RequestParam reason: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String = writes.manage(authentication, redirectAttributes, id, ANNOUNCEMENTS) { webUser ->
        val discordDeleted = factionAnnouncementService.withdraw(announcementId, reason, webUser)
        // Not a plain success if the Discord post may still be in the channel.
        messages.get(if (discordDeleted) "faction.flash.withdrawn" else "faction.flash.withdrawn-discord-kept")
    }

    private companion object {
        const val WARNS = "warns"
        const val ALLIANCES = "alliances"
        const val DOCUMENTATION = "documentation"
        const val ANNOUNCEMENTS = "announcements"
    }
}
