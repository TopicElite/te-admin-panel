package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.ServerScope
import de.topicelite.admin_panel.entities.ServerScoped
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.FivemGroupConfigService
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.services.settings.ToolPermissionGroupService
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * "Applies on" of tool groups, IC menu groups and FiveM groups: all servers, live servers, test servers or
 * picked servers. Own forms beside the group forms, so a scope change never resubmits the rights.
 * Each route asks for the same right as saving its group.
 */
@Controller
class GroupScopeController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val toolGroups: ToolPermissionGroupService,
    private val icGroups: IcPermissionGroupService,
    private val fivemGroups: FivemGroupConfigService,
    private val servers: GameServerService,
    private val messages: PanelMessages,
    private val rightsAudit: RightsAuditTrail,
) {

    @PostMapping("/admin/tool-groups/{id}/scope")
    fun toolGroup(
        @PathVariable id: Long,
        @RequestParam(required = false) scope: String?,
        @RequestParam(required = false) servers: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangePermission) return NO_PERMISSION
        val back = "redirect:/admin/tool-groups?selectedId=$id"
        val group = toolGroups.getById(id) ?: return noGroup(redirectAttributes, "redirect:/admin/tool-groups")
        val chosen = parse(scope) ?: return invalid(redirectAttributes, back)
        if (picksNoServer(chosen, servers)) return noServer(redirectAttributes, back)
        // Same rule as saving the rights: only an administrator narrows or widens their own group
        if (!webUser.administrator && webUser.toolPermissionGroup?.id == id) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.tool-group.own-group"))
            return back
        }
        val before = RightsAuditTrail.scope(group)
        apply(group, chosen, servers)
        toolGroups.save(group)
        rightsAudit.toolGroupScope(group, before, webUser)
        saved(redirectAttributes, group.name)
        return back
    }

    @PostMapping("/admin/ic-groups/{id}/scope")
    fun icGroup(
        @PathVariable id: Long,
        @RequestParam(required = false) scope: String?,
        @RequestParam(required = false) servers: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageICMenuRights) return NO_PERMISSION
        val back = "redirect:/admin/ic-groups?selectedId=$id"
        val group = icGroups.getById(id) ?: return noGroup(redirectAttributes, "redirect:/admin/ic-groups")
        val chosen = parse(scope) ?: return invalid(redirectAttributes, back)
        if (picksNoServer(chosen, servers)) return noServer(redirectAttributes, back)
        val before = RightsAuditTrail.scope(group)
        apply(group, chosen, servers)
        icGroups.save(group)
        rightsAudit.icGroupScope(group, before, webUser)
        saved(redirectAttributes, group.name)
        return back
    }

    @PostMapping("/admin/fivem-groups/{id}/scope")
    fun fivemGroup(
        @PathVariable id: Long,
        @RequestParam(required = false) scope: String?,
        @RequestParam(required = false) servers: List<Long>?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageFivemRights) return NO_PERMISSION
        val back = "redirect:/admin/fivem-groups?selectedGroupId=$id"
        val group = fivemGroups.getGroupById(id) ?: return noGroup(redirectAttributes, "redirect:/admin/fivem-groups")
        val chosen = parse(scope) ?: return invalid(redirectAttributes, back)
        if (picksNoServer(chosen, servers)) return noServer(redirectAttributes, back)
        // The default group is every player's fallback; narrowing it would leave players without any group
        if (group.isDefault && chosen != ServerScope.ALL) {
            redirectAttributes.addFlashAttribute("error", messages.get("server-scope.default-group"))
            return back
        }
        val before = RightsAuditTrail.scope(group)
        apply(group, chosen, servers)
        fivemGroups.saveScope(group)
        rightsAudit.fivemGroupScope(group, before, webUser)
        saved(redirectAttributes, group.displayName)
        return back
    }

    private fun known(serverIds: List<Long>?): List<Long> {
        val known = servers.all().mapNotNull { it.id }.toSet()
        return serverIds.orEmpty().filter { it in known }
    }

    /** Such a group would apply nowhere and turn its members into ordinary players on every server, so it is refused. */
    private fun picksNoServer(scope: ServerScope, serverIds: List<Long>?) =
        scope == ServerScope.SERVERS && known(serverIds).isEmpty()

    private fun apply(group: ServerScoped, scope: ServerScope, serverIds: List<Long>?) =
        group.changeScope(scope, known(serverIds))

    private fun saved(redirect: RedirectAttributes, name: String) {
        redirect.addFlashAttribute("success", messages.get("server-scope.saved", name))
    }

    /** Shown inside the form (fragments/server-scope.html), hence the anchor. */
    private fun noServer(redirect: RedirectAttributes, back: String): String {
        redirect.addFlashAttribute("scopeError", messages.get("server-scope.none-ticked"))
        return "$back#server-scope"
    }

    private fun invalid(redirect: RedirectAttributes, back: String): String {
        redirect.addFlashAttribute("error", messages.get("server-scope.invalid"))
        return back
    }

    private fun noGroup(redirect: RedirectAttributes, back: String): String {
        redirect.addFlashAttribute("error", messages.get("server-scope.no-group"))
        return back
    }

    companion object {
        /** A posted form value; anything else (an old form, a hand-made request) is `null`, not a raw 400 page. */
        fun parse(scope: String?): ServerScope? = ServerScope.entries.firstOrNull { it.name == scope?.trim() }
    }
}
