package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.repositories.TicketModalResponseRepository
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.repositories.PlaneTicketLinkRepository
import de.topicelite.admin_panel.repositories.PlaneTicketReplyRepository
import de.topicelite.admin_panel.services.plane.PlaneApiService
import net.dv8tion.jda.api.entities.Guild
import org.springframework.web.bind.annotation.PathVariable
import de.topicelite.admin_panel.discord.services.TicketCategoryService
import de.topicelite.admin_panel.discord.services.TicketPermissionService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam

@Controller
class TicketActivityController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val ticketRepository: TicketRepository,
    private val ticketCategoryService: TicketCategoryService,
    private val ticketPermissionService: TicketPermissionService,
    private val ticketModalResponseRepository: TicketModalResponseRepository,
    private val planeTicketLinkRepository: PlaneTicketLinkRepository,
    private val planeTicketReplyRepository: PlaneTicketReplyRepository,
    private val planeApiService: PlaneApiService,
    private val planeConfig: PlaneConfig,
    private val discordGateway: DiscordGateway,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    /** Plane-Stand fürs Template: Status live aus Plane, wenn erreichbar. */
    data class PlaneView(val issueKey: String, val url: String, val state: String?, val createdIssue: Boolean,
                         val linkedAt: java.time.LocalDateTime, val resolved: Boolean, val otherTickets: List<Long>)

    /**
     * Ticket über die Nummer (Kanal `ticket-2872`, Link aus Plane). Recht `canViewTickets` + Rolle der
     * Kategorie. Zeigt Formular, Bearbeiter, Plane-Verknüpfung und Antwortvorschläge; das Transcript
     * kommt weiter über die bestehende Route (eigene CSP-Sandbox).
     */
    @GetMapping("/tickets/{number}")
    fun view(model: Model, authentication: Authentication, @PathVariable number: Long): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator && !webUser.permissions.canViewTickets) return "redirect:/dashboard?noPermission"
        val ticket = ticketRepository.findFirstByNumber(number)
        model.addAttribute("webUser", webUser)
        model.addAttribute("number", number)
        if (ticket == null || !ticketPermissionService.canViewTicketPage(webUser, ticket)) {
            model.addAttribute("ticket", null)
            return "tickets/view"
        }
        val link = ticket.id?.let { planeTicketLinkRepository.findByTicketId(it) }
        val plane = link?.let { l ->
            val state = if (planeConfig.apiReady() && l.resolvedAt == null) runCatching {
                val issue = planeApiService.getIssue(l.planeProjectId, l.planeIssueId)
                planeApiService.projectStates(l.planeProjectId).firstOrNull { it.id == issue?.state }?.name
            }.getOrNull() else null
            val others = if (l.resolvedAt == null)
                planeTicketLinkRepository.findAllByPlaneIssueIdAndResolvedAtIsNull(l.planeIssueId)
                    .filter { it.ticketId != ticket.id }.map { it.ticketNumber }.sorted()
            else emptyList()
            PlaneView(l.issueKey, planeApiService.issueUrl(l.issueKey), state ?: l.lastNotifiedState, l.createdIssue,
                l.linkedAt, l.resolvedAt != null, others)
        }
        val channelUrl = if (ticket.status != TicketStatus.DELETED && guild.getTextChannelById(ticket.textChannelId) != null)
            "https://discord.com/channels/${guild.idLong}/${ticket.textChannelId}" else null

        model.addAttribute("ticket", ticket)
        model.addAttribute("responses", ticketModalResponseRepository.findByTicketOrderBySortOrderAsc(ticket))
        model.addAttribute("plane", plane)
        model.addAttribute("planeReplies", link?.id?.let { planeTicketReplyRepository.findAllByLinkIdOrderByCreatedAtAsc(it) } ?: emptyList<Any>())
        model.addAttribute("channelUrl", channelUrl)
        model.addAttribute("canTranscript", ticket.transcriptPath != null && webUser.permissions.canViewUser && ticketPermissionService.canViewTranscript(webUser, ticket))
        return "tickets/view"
    }

    @GetMapping("/activity/tickets")
    fun index(
        model: Model,
        authentication: Authentication,
        @RequestParam(defaultValue = "") search: String,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) categoryId: Long?,
        @RequestParam(defaultValue = "0") page: Int,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.administrator && !webUser.permissions.canViewTicketTranscripts)
            return "redirect:/dashboard?noPermission"

        val pageSize = 30
        val selectedStatus = status?.takeIf { it.isNotBlank() }
            ?.let { runCatching { TicketStatus.valueOf(it) }.getOrNull() }

        val filtered = ticketRepository.findAllByOrderByOpenedAtDesc()
            .filter { ticketPermissionService.canViewTranscript(webUser, it) }
            .filter {
                search.isBlank() ||
                it.openedBy.username.contains(search, ignoreCase = true) ||
                it.openedBy.discordTag.contains(search, ignoreCase = true) ||
                it.number.toString() == search.trimStart('#', ' ')
            }
            .filter { selectedStatus == null || it.status == selectedStatus }
            .filter { categoryId == null || it.category.id == categoryId }

        val totalElements = filtered.size
        val totalPages = maxOf(1, (totalElements + pageSize - 1) / pageSize)
        val safePage = page.coerceIn(0, totalPages - 1)
        val pageContent = filtered.drop(safePage * pageSize).take(pageSize)

        model.addAttribute("webUser", webUser)
        model.addAttribute("tickets", pageContent)
        model.addAttribute("totalElements", totalElements)
        model.addAttribute("totalPages", totalPages)
        model.addAttribute("currentPage", safePage)
        model.addAttribute("search", search)
        model.addAttribute("selectedStatus", status ?: "")
        model.addAttribute("selectedCategoryId", categoryId)
        model.addAttribute("categories", ticketCategoryService.getAllSorted())
        model.addAttribute("statuses", TicketStatus.entries)

        return "activity/tickets"
    }
}
