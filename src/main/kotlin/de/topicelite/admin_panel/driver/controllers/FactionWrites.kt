package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.faction.FactionException
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Rights and the common write path of the faction controllers: every write route checks `canManageFactions`,
 * runs one service call and returns to the detail page with a flash message (`?tab=` opens the tab).
 * Built by each faction controller, no bean.
 */
class FactionWrites(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val messages: PanelMessages,
) {
    fun webUser(authentication: Authentication): WebUser = discordOAuth2Service.getWebUser(authentication)

    fun canView(w: WebUser) = w.permissions.canViewFactions || w.permissions.canManageFactions || w.administrator
    fun canManage(w: WebUser) = w.permissions.canManageFactions || w.administrator

    /** Dismissing removes multijob employments, so it also needs the job right of the character page. */
    fun canDismissAll(w: WebUser) = canManage(w) && (w.permissions.canChangeJobForFiveMCharacter || w.administrator)

    /**
     * Runs [action] for a faction manager and flashes its result text as `success`; a rejected action
     * ([IllegalArgumentException]) becomes the `error` flash. Always back to the detail page of [id].
     */
    fun manage(
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
        id: Long,
        tab: String? = null,
        action: (WebUser) -> String,
    ): String {
        val webUser = webUser(authentication)
        if (!canManage(webUser)) return NO_PERMISSION
        try {
            redirectAttributes.addFlashAttribute("success", action(webUser))
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", problem(e))
        }
        return detail(id, tab)
    }

    /** Text of a rejected action in the user's language; foreign exceptions keep their message. */
    fun problem(e: IllegalArgumentException): String? =
        (e as? FactionException)?.let { messages.get(it.problem) } ?: e.message

    companion object {

        fun detail(id: Long, tab: String? = null) =
            "redirect:/factions/$id/view" + (tab?.let { "?tab=$it" } ?: "")
    }
}
