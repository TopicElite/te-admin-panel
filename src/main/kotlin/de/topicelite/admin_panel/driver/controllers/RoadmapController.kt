package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.configs.RoadmapConfig
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import de.topicelite.admin_panel.services.roadmap.RoadmapService
import de.topicelite.admin_panel.services.roadmap.RoadmapSyncService
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Roadmap-Spiegel der Plane-Tickets (Konzept Stufe 2). Sehen darf jeder mit Zugang zur
 * Deploy-Liste, ändern und freischalten nur `canManageDeployRequests`.
 */
@Controller
@RequestMapping("/roadmap")
class RoadmapController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val roadmapService: RoadmapService,
    private val roadmapSyncService: RoadmapSyncService,
    private val roadmapConfig: RoadmapConfig,
    private val planeConfig: PlaneConfig,
    private val publishService: de.topicelite.admin_panel.services.roadmap.RoadmapPublishService,
    private val websiteExportService: de.topicelite.admin_panel.services.roadmap.WebsiteExportService,
    private val archiveService: de.topicelite.admin_panel.services.roadmap.ChangelogArchiveService,
    private val websiteConfig: de.topicelite.admin_panel.configs.WebsiteConfig,
    private val messages: PanelMessages,
) {
    private fun canView(u: WebUser) = u.permissions.canCreateDeployRequest || u.permissions.canManageDeployRequests
    private fun canManage(u: WebUser) = u.permissions.canManageDeployRequests
    private fun name(u: WebUser) = u.user.username

    @GetMapping
    fun list(authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canView(webUser)) return NO_PERMISSION
        val rows = roadmapService.rows()
        val inRoadmap = rows.filter { it.item.inRoadmap }
        val order = RoadmapSection.entries
        model.addAttribute("webUser", webUser)
        model.addAttribute("canManage", canManage(webUser))
        model.addAttribute("sections", order.map { s -> s to inRoadmap.filter { it.section == s }.sortedBy { (it.item.playerTitle ?: it.item.planeTitle ?: "").lowercase() } }
            .filter { it.second.isNotEmpty() || it.first.public })
        model.addAttribute("missingArea", inRoadmap.filter { it.section.public && it.item.area.isNullOrBlank() })
        model.addAttribute("droppedCandidates", rows.filter { !it.item.inRoadmap })
        model.addAttribute("areas", roadmapConfig.areas)
        model.addAttribute("publicSections", order.filter { it.public })
        model.addAttribute("planeEnabled", roadmapSyncService.enabled())
        model.addAttribute("syncRunning", roadmapSyncService.running)
        model.addAttribute("lastSync", roadmapSyncService.lastResult)
        model.addAttribute("planeBrowseBase", planeConfig.browseBase())
        model.addAttribute("lastPublication", publishService.lastPublication())
        model.addAttribute("websiteEnabled", websiteConfig.enabled())
        model.addAttribute("autoPublishError", roadmapSyncService.lastAutoPublishError)
        return "roadmap/list"
    }

    /** Für das Selbst-Aktualisieren der offenen Seite (`roadmap.js`, alle 5 s). */
    @GetMapping("/snapshot")
    @org.springframework.web.bind.annotation.ResponseBody
    fun snapshot(authentication: Authentication): org.springframework.http.ResponseEntity<Map<String, Any?>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canView(webUser)) return org.springframework.http.ResponseEntity.status(403).build()
        val stamp = listOf(
            roadmapService.stamp(),
            roadmapSyncService.running,
            roadmapSyncService.lastResult?.at,
            roadmapSyncService.lastAutoPublishError,
            publishService.lastPublication()?.id,
        ).joinToString("/")
        return org.springframework.http.ResponseEntity.ok(mapOf("stamp" to stamp))
    }

    @GetMapping("/publish-preview")
    @org.springframework.web.bind.annotation.ResponseBody
    fun publishPreview(authentication: Authentication): org.springframework.http.ResponseEntity<Any> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return org.springframework.http.ResponseEntity.status(403).build()
        val p = publishService.preview()
        fun section(s: RoadmapSection) = messages.get(UiMessage(s.labelKey))
        val baseline = p.baselineDate?.let { date ->
            messages.get(
                "deploy.roadmap.baseline",
                date.format(java.time.format.DateTimeFormatter.ofPattern(messages.get("format.date"))),
                p.baselineBy ?: messages.get("deploy.roadmap.unknown"),
            )
        } ?: messages.get("deploy.roadmap.baseline.none")
        return org.springframework.http.ResponseEntity.ok(mapOf(
            "text" to p.text,
            "added" to p.added.map { mapOf("title" to it.title, "section" to section(it.section)) },
            "moved" to p.moved.map { mapOf("title" to it.title, "from" to section(it.from), "to" to section(it.to)) },
            "removed" to p.removed.map { mapOf("title" to it.title, "section" to section(it.section)) },
            "unchanged" to p.unchanged,
            "baseline" to baseline,
            "postAvailable" to p.postAvailable,
            "changed" to p.changed,
        ))
    }

    @PostMapping("/publish")
    fun publishPost(authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        when (val r = publishService.publish(webUser)) {
            is de.topicelite.admin_panel.services.roadmap.RoadmapPublishService.Result.Ok -> ra.addFlashAttribute(
                "success",
                messages.get(
                    when {
                        r.websiteWritten -> "deploy.roadmap.published.website"
                        websiteConfig.enabled() -> "deploy.roadmap.published.website-failed"
                        else -> "deploy.roadmap.published.plain"
                    },
                ),
            )
            is de.topicelite.admin_panel.services.roadmap.RoadmapPublishService.Result.Fail -> ra.addFlashAttribute("error", messages.get(r.error))
        }
        return "redirect:/roadmap"
    }

    @PostMapping("/website-rewrite")
    fun websiteRewrite(authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        ra.addFlashAttribute("success", messages.get(websiteExportService.rewriteAll()))
        return "redirect:/roadmap"
    }

    @PostMapping("/changelog-archive")
    fun changelogArchive(authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        val r = archiveService.importAndGroup(webUser)
        val text = messages.get("deploy.roadmap.archive.result", r.imported, r.posts)
        if (r.error != null) ra.addFlashAttribute("error", messages.get("deploy.roadmap.archive.result-error", text, r.error)) else ra.addFlashAttribute("success", text)
        return "redirect:/roadmap"
    }

    @PostMapping("/sync")
    fun sync(authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        if (roadmapSyncService.requestFullSync()) {
            ra.addFlashAttribute("success", messages.get("deploy.roadmap.sync.started"))
        } else {
            ra.addFlashAttribute("error", messages.get("deploy.roadmap.sync.refused"))
        }
        return "redirect:/roadmap"
    }

    @PostMapping("/{id}/publish")
    fun publish(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam published: Boolean,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        val item = roadmapService.get(id) ?: return "redirect:/roadmap"
        roadmapService.setPublished(item, published, name(webUser))?.let { ra.addFlashAttribute("error", messages.get(it)) }
        return "redirect:/roadmap#item-$id"
    }

    @PostMapping("/{id}/edit")
    fun edit(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam(required = false) playerTitle: String?,
        @RequestParam(required = false) websiteText: String?,
        @RequestParam(required = false) area: String?,
        @RequestParam(required = false) manualSection: RoadmapSection?,
        @RequestParam(required = false) ticketKey: String?,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        val item = roadmapService.get(id) ?: return "redirect:/roadmap"
        roadmapService.update(item, playerTitle, websiteText, area, manualSection)?.let {
            ra.addFlashAttribute("error", messages.get(it))
            return "redirect:/roadmap#item-$id"
        }
        val key = PlaneDeploySyncService.parseKeys(ticketKey).firstOrNull()
        if (item.ticketKey == null && key != null) {
            if (!roadmapSyncService.enabled() || !roadmapSyncService.linkTicket(item, key)) {
                ra.addFlashAttribute("error", messages.get("deploy.roadmap.ticket-not-found", key))
            }
        }
        return "redirect:/roadmap#item-$id"
    }

    @PostMapping("/{id}/released")
    fun released(
        authentication: Authentication,
        @PathVariable id: Long,
        @RequestParam released: Boolean,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        val item = roadmapService.get(id) ?: return "redirect:/roadmap"
        roadmapService.markReleased(item, released, name(webUser))
        return "redirect:/roadmap#item-$id"
    }

    @PostMapping("/{id}/delete")
    fun delete(authentication: Authentication, @PathVariable id: Long, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        val item = roadmapService.get(id) ?: return "redirect:/roadmap"
        if (item.labelCandidate && !item.missingInPlane) {
            ra.addFlashAttribute("error", messages.get("deploy.roadmap.delete.labelled"))
            return "redirect:/roadmap#item-$id"
        }
        roadmapService.delete(item)
        return "redirect:/roadmap"
    }

    @PostMapping("/create")
    fun create(
        authentication: Authentication,
        @RequestParam playerTitle: String,
        @RequestParam(required = false) area: String?,
        @RequestParam(required = false, defaultValue = "PLANNING") section: RoadmapSection,
        @RequestParam(required = false) ticketKey: String?,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return "redirect:/roadmap?NoPermission"
        if (playerTitle.isBlank()) return "redirect:/roadmap"
        val item = roadmapService.createManual(playerTitle, area, section)
        val key = PlaneDeploySyncService.parseKeys(ticketKey).firstOrNull()
        if (key != null && (!roadmapSyncService.enabled() || !roadmapSyncService.linkTicket(item, key))) {
            ra.addFlashAttribute("error", messages.get("deploy.roadmap.created.ticket-not-found", key))
        }
        return "redirect:/roadmap#item-${item.id}"
    }
}
