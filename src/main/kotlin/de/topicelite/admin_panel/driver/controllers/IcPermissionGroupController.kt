package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.ServerScope
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.models.IcPermissionCatalog
import de.topicelite.admin_panel.entities.IcPermissionGroup
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import de.topicelite.admin_panel.services.settings.PermissionGroupRejected
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.utils.ConfirmName
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

@Controller
class IcPermissionGroupController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val icPermissionGroupService: IcPermissionGroupService,
    private val messages: PanelMessages,
    private val gameServers: GameServerService,
    private val rightsAudit: RightsAuditTrail,
) {

    @GetMapping("/admin/ic-groups")
    fun list(
        model: Model,
        authentication: Authentication,
        @RequestParam(required = false) selectedId: Long?
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageICMenuRights) return NO_PERMISSION

        val groups = icPermissionGroupService.getAll()
        val selected = if (selectedId != null) icPermissionGroupService.getById(selectedId)
                       else groups.firstOrNull()

        model.addAttribute("webUser", webUser)
        model.addAttribute("canEdit", webUser.permissions.canManageICMenuRights)
        model.addAttribute("groups", groups)
        model.addAttribute("selectedGroup", selected)
        model.addAttribute("icPermCatalog", IcPermissionCatalog.groupSections)
        model.addAttribute("scopeServers", gameServers.all())
        model.addAttribute("serverScopes", ServerScope.entries)

        return "admin/ic-groups"
    }

    @PostMapping("/admin/ic-groups")
    fun create(
        @RequestParam name: String,
        @RequestParam(defaultValue = "#818cf8") color: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageICMenuRights) return NO_PERMISSION

        return try {
            val group = icPermissionGroupService.create(name, color)
            rightsAudit.icGroupCreated(group, webUser)
            redirectAttributes.addFlashAttribute("success", messages.get("team.group.created", group.name))
            "redirect:/admin/ic-groups?selectedId=${group.id}"
        } catch (e: PermissionGroupRejected) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.problem))
            "redirect:/admin/ic-groups"
        }
    }

    @PostMapping("/admin/ic-groups/{id}/save")
    fun saveGroup(
        @PathVariable id: Long,
        @RequestParam name: String,
        @RequestParam(defaultValue = "#818cf8") color: String,
        @RequestParam(defaultValue = "false") dutyRequired: Boolean,
        // Spieler-Aktionen
        @RequestParam(defaultValue = "false") canRevive: Boolean,
        @RequestParam(defaultValue = "false") canHeal: Boolean,
        @RequestParam(defaultValue = "false") canFreeze: Boolean,
        @RequestParam(defaultValue = "false") canGoto: Boolean,
        @RequestParam(defaultValue = "false") canBring: Boolean,
        @RequestParam(defaultValue = "false") canSpectate: Boolean,
        @RequestParam(defaultValue = "false") canKill: Boolean,
        @RequestParam(defaultValue = "false") canTeleport: Boolean,
        @RequestParam(defaultValue = "false") canPlayerids: Boolean,
        // Sanktionen
        @RequestParam(defaultValue = "false") canKick: Boolean,
        @RequestParam(defaultValue = "false") canWarn: Boolean,
        @RequestParam(defaultValue = "false") canBan: Boolean,
        @RequestParam(defaultValue = "false") canAnnouncement: Boolean,
        // DevTools
        @RequestParam(defaultValue = "false") canNoclip: Boolean,
        @RequestParam(defaultValue = "false") canGodmode: Boolean,
        @RequestParam(defaultValue = "false") canInvisible: Boolean,
        @RequestParam(defaultValue = "false") canSuperjump: Boolean,
        // Erweiterte Spieler-Aktionen
        @RequestParam(defaultValue = "false") canSendpm: Boolean,
        @RequestParam(defaultValue = "false") canMarkplayer: Boolean,
        @RequestParam(defaultValue = "false") canClothing: Boolean,
        @RequestParam(defaultValue = "false") canOpeninventory: Boolean,
        @RequestParam(defaultValue = "false") canClearinventory: Boolean,
        @RequestParam(defaultValue = "false") canGiveitem: Boolean,
        @RequestParam(defaultValue = "false") canDeleteitem: Boolean,
        @RequestParam(defaultValue = "false") canChangemoney: Boolean,
        @RequestParam(defaultValue = "false") canChangejob: Boolean,
        @RequestParam(defaultValue = "false") canGiveped: Boolean,
        @RequestParam(defaultValue = "false") canGivevehicle: Boolean,
        @RequestParam(defaultValue = "false") canGivevehicledb: Boolean,
        @RequestParam(defaultValue = "false") canDeletevehicle: Boolean,
        @RequestParam(defaultValue = "false") canRepairvehicle: Boolean,
        @RequestParam(defaultValue = "false") canStorevehicle: Boolean,
        @RequestParam(defaultValue = "false") canDeletevehicledb: Boolean,
        @RequestParam(defaultValue = "false") canVehicleteleport: Boolean,
        @RequestParam(defaultValue = "false") canSetdimension: Boolean,
        @RequestParam(defaultValue = "false") canTrollvisual: Boolean,
        @RequestParam(defaultValue = "false") canTrollphysical: Boolean,
        @RequestParam(defaultValue = "false") canTrollcontrol: Boolean,
        @RequestParam(defaultValue = "false") canEditjobs: Boolean,
        @RequestParam(defaultValue = "false") canEditworld: Boolean,
        // Server-Tools
        @RequestParam(defaultValue = "false") canArmor: Boolean,
        @RequestParam(defaultValue = "false") canGastank: Boolean,
        // Massen-Tools
        @RequestParam(defaultValue = "false") canReviveall: Boolean,
        @RequestParam(defaultValue = "false") canHealall: Boolean,
        @RequestParam(defaultValue = "false") canArmorall: Boolean,
        @RequestParam(defaultValue = "false") canGastankall: Boolean,
        @RequestParam(defaultValue = "false") canCleararea: Boolean,
        @RequestParam(defaultValue = "false") canClearvehicles: Boolean,
        @RequestParam(defaultValue = "false") canKickall: Boolean,
        // Developer-Tools
        @RequestParam(defaultValue = "false") canShowcoords: Boolean,
        @RequestParam(defaultValue = "false") canDevlaser: Boolean,
        @RequestParam(defaultValue = "false") canCopyvector: Boolean,
        @RequestParam(defaultValue = "false") canCopyheading: Boolean,
        // Team Chat
        @RequestParam(defaultValue = "false") canHighTeamChat: Boolean,
        @RequestParam(defaultValue = "false") canTeamChat: Boolean,
        @RequestParam(defaultValue = "false") canGuideChat: Boolean,
        // Staff
        @RequestParam(defaultValue = "false") canDuty: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageICMenuRights) return NO_PERMISSION

        val group = icPermissionGroupService.getById(id)
            ?: return "redirect:/admin/ic-groups"

        val nameBefore = group.name
        val rightsBefore = RightsAuditTrail.icGroupRights(group)
        group.name           = name.trim()
        group.color          = color
        group.dutyRequired   = dutyRequired
        group.canRevive      = canRevive
        group.canHeal        = canHeal
        group.canFreeze      = canFreeze
        group.canGoto        = canGoto
        group.canBring       = canBring
        group.canSpectate    = canSpectate
        group.canKill        = canKill
        group.canTeleport    = canTeleport
        group.canPlayerids   = canPlayerids
        group.canKick        = canKick
        group.canWarn        = canWarn
        group.canBan         = canBan
        group.canAnnouncement= canAnnouncement
        group.canNoclip      = canNoclip
        group.canGodmode     = canGodmode
        group.canInvisible   = canInvisible
        group.canSuperjump   = canSuperjump
        group.canSendpm      = canSendpm
        group.canMarkplayer  = canMarkplayer
        group.canClothing    = canClothing
        group.canOpeninventory  = canOpeninventory
        group.canClearinventory = canClearinventory
        group.canGiveitem    = canGiveitem
        group.canDeleteitem  = canDeleteitem
        group.canChangemoney = canChangemoney
        group.canChangejob   = canChangejob
        group.canGiveped     = canGiveped
        group.canGivevehicle = canGivevehicle
        group.canGivevehicledb = canGivevehicledb
        group.canDeletevehicle = canDeletevehicle
        group.canRepairvehicle = canRepairvehicle
        group.canStorevehicle = canStorevehicle
        group.canDeletevehicledb = canDeletevehicledb
        group.canVehicleteleport = canVehicleteleport
        group.canSetdimension = canSetdimension
        group.canTrollvisual   = canTrollvisual
        group.canTrollphysical = canTrollphysical
        group.canTrollcontrol  = canTrollcontrol
        group.canEditjobs     = canEditjobs
        group.canEditworld    = canEditworld
        group.canArmor       = canArmor
        group.canGastank     = canGastank
        group.canReviveall   = canReviveall
        group.canHealall     = canHealall
        group.canArmorall    = canArmorall
        group.canGastankall  = canGastankall
        group.canCleararea   = canCleararea
        group.canClearvehicles = canClearvehicles
        group.canKickall     = canKickall
        group.canShowcoords    = canShowcoords
        group.canDevlaser      = canDevlaser
        group.canCopyvector    = canCopyvector
        group.canCopyheading   = canCopyheading
        group.canHighTeamChat  = canHighTeamChat
        group.canTeamChat      = canTeamChat
        group.canGuideChat     = canGuideChat
        group.canDuty          = canDuty

        icPermissionGroupService.save(group)
        rightsAudit.icGroupSaved(group, nameBefore, rightsBefore, webUser)
        redirectAttributes.addFlashAttribute("success", messages.get("team.group.saved", group.name))
        return "redirect:/admin/ic-groups?selectedId=$id"
    }

    @PostMapping("/admin/ic-groups/{id}/delete")
    fun delete(
        @PathVariable id: Long,
        @RequestParam(required = false) confirmName: String?,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageICMenuRights) return NO_PERMISSION

        val group = icPermissionGroupService.getById(id)
            ?: run {
                redirectAttributes.addFlashAttribute("error", messages.get("team.group.not-found"))
                return "redirect:/admin/ic-groups"
            }
        if (!ConfirmName.matches(confirmName, group.name)) {
            redirectAttributes.addFlashAttribute("error", messages.get("team.confirm-mismatch", group.name))
            return "redirect:/admin/ic-groups?selectedId=$id"
        }

        val members = icPermissionGroupService.delete(id)
        rightsAudit.icGroupDeleted(group, members, webUser)
        redirectAttributes.addFlashAttribute("success", messages.get("team.group.deleted", group.name))
        return "redirect:/admin/ic-groups"
    }
}
