package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.discord.services.SupportRatingDiscordService
import de.topicelite.admin_panel.enums.SupportRatingSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.support.SupportRatingFilter
import de.topicelite.admin_panel.services.support.SupportRatingService
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDate

/** Support ratings: list with filters and deletion. Tab on the web user: `WebUserController`. */
@Controller
class SupportRatingController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val webUserService: WebUserService,
    private val supportRatingService: SupportRatingService,
    private val supportRatingDiscordService: SupportRatingDiscordService,
    private val messages: PanelMessages,
) {

    @GetMapping("/activity/ratings")
    fun index(
        model: Model,
        authentication: Authentication,
        /** Web user ID of the team member. */
        @RequestParam(required = false) supporter: Long?,
        @RequestParam(required = false) stars: Int?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(defaultValue = "false") withComment: Boolean,
        /** `VOICE` or `TICKET`; empty = both. */
        @RequestParam(required = false) source: String?,
        @RequestParam(defaultValue = "0") page: Int,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewSupportRatings) return "redirect:/dashboard?noPermission"

        val teamMembers = webUserService.getAll()
            .filter { it.webUserActive }
            .sortedBy { it.user.username.lowercase() }
        // A team member who has since become inactive stays filterable (link from their profile).
        val selectedSupporter = supporter?.let { id ->
            teamMembers.firstOrNull { it.id == id } ?: runCatching { webUserService.getById(id) }.getOrNull()
        }
        val fromDate = from?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val toDate = to?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val selectedStars = stars?.takeIf { it in 1..5 }
        val selectedSource = source?.takeIf { it.isNotBlank() }
            ?.let { runCatching { SupportRatingSource.valueOf(it) }.getOrNull() }

        val filter = SupportRatingFilter(
            supporterDiscordIdLong = selectedSupporter?.user?.discordIdLong,
            stars = selectedStars,
            // Days of the system time zone as UTC bounds (docs/development.md#times)
            from = fromDate?.let(SystemTime::startOfDayUtc),
            // "to" is meant inclusively, the query uses an exclusive end.
            to = toDate?.plusDays(1)?.let(SystemTime::startOfDayUtc),
            withComment = withComment,
            source = selectedSource,
        )
        val result = supportRatingService.search(filter, page, PAGE_SIZE)

        model.addAttribute("webUser", webUser)
        model.addAttribute("rows", supportRatingService.toRows(result.content))
        model.addAttribute("overview", supportRatingService.overview(filter))
        model.addAttribute("totalElements", result.totalElements)
        model.addAttribute("totalPages", maxOf(1, result.totalPages))
        model.addAttribute("currentPage", result.number)
        model.addAttribute("teamMembers", teamMembers)
        model.addAttribute("selectedSupporter", selectedSupporter)
        model.addAttribute("selectedSupporterId", selectedSupporter?.id)
        model.addAttribute("selectedStars", selectedStars)
        model.addAttribute("from", fromDate?.toString() ?: "")
        model.addAttribute("to", toDate?.toString() ?: "")
        model.addAttribute("withComment", withComment)
        model.addAttribute("selectedSource", selectedSource?.name ?: "")
        model.addAttribute("canDelete", webUser.permissions.canDeleteSupportRatings)
        return "activity/ratings"
    }

    @PostMapping("/activity/ratings/{id}/delete")
    fun delete(
        @PathVariable id: Long,
        /** Set when deleting from the web user's tab — then the redirect goes back there. */
        @RequestParam(required = false) webUserId: Long?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewSupportRatings || !webUser.permissions.canDeleteSupportRatings)
            return "redirect:/dashboard?noPermission"

        val deleted = supportRatingService.softDelete(id, webUser.user)
        if (deleted == null) {
            redirectAttributes.addFlashAttribute("error", messages.get("activity.ratings.gone"))
        } else {
            // If the thread is still open, the player would otherwise keep buttons for a deleted rating.
            if (deleted.threadClosedAt == null) {
                supportRatingService.markThreadClosed(id)
                supportRatingDiscordService.deleteThread(deleted)
            }
            redirectAttributes.addFlashAttribute("success", messages.get("activity.ratings.deleted"))
        }
        return if (webUserId != null) "redirect:/webuser/$webUserId/view?tab=ratings" else "redirect:/activity/ratings"
    }

    companion object {
        private const val PAGE_SIZE = 30
    }
}
