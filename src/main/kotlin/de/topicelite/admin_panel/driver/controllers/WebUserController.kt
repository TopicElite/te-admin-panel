package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.database.IcOnlyRejected
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.gateway.DiscordTeamRoles
import de.topicelite.admin_panel.models.IcPermissionCatalog
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelPermissions
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.exceptions.WebUserNotFoundException
import de.topicelite.admin_panel.models.ActivityItem
import de.topicelite.admin_panel.services.apitoken.ApiTokenService
import de.topicelite.admin_panel.services.grafana.GrafanaAccessService
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.database.UserWarnService
import de.topicelite.admin_panel.repositories.ImmigrationLogRepository
import de.topicelite.admin_panel.services.database.ImmigrationService
import de.topicelite.admin_panel.services.database.StaffDutyService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterService
import de.topicelite.admin_panel.services.login.AdminGrantService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.settings.AcePermissionTemplateService
import de.topicelite.admin_panel.services.settings.CharPermissionService
import de.topicelite.admin_panel.services.settings.FivemGroupConfigService
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import de.topicelite.admin_panel.services.settings.MemberAuditTrail
import de.topicelite.admin_panel.services.settings.ToolPermissionGroupService
import de.topicelite.admin_panel.services.settings.UserAcePermissionService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import de.topicelite.admin_panel.services.database.WebUserAbsenceService
import de.topicelite.admin_panel.services.support.SupportActivityService
import de.topicelite.admin_panel.services.support.SupportRatingFilter
import de.topicelite.admin_panel.services.support.SupportRatingService
import de.topicelite.admin_panel.discord.services.EmbedBuilderService
import de.topicelite.admin_panel.services.database.EmbedChannelPermissionService
import org.hibernate.Hibernate
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.annotation.Transactional
import org.springframework.ui.Model
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDate

/**
 * Teammitglieder (`/webusers`, `/webuser/{id}/view`): Liste, Profilseite, Sperre, Admin-Recht,
 * Teambeitritt und Support-Bemerkung. Rechte: [WebUserPermissionController], FiveM-Rechte:
 * [WebUserFivemRightsController].
 */
@Controller
class WebUserController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val webUserService: WebUserService,
    private val userWarnService: UserWarnService,
    private val userTempBanService: UserTempBanService,
    private val userBanService: UserBanService,
    private val userNoteService: UserNoteService,
    private val supportActivityService: SupportActivityService,
    private val userFivemGroupService: UserFivemGroupService,
    private val userAcePermissionService: UserAcePermissionService,
    private val fivemGroupConfigService: FivemGroupConfigService,
    private val acePermissionTemplateService: AcePermissionTemplateService,
    private val icPermissionGroupService: IcPermissionGroupService,
    private val toolPermissionGroupService: ToolPermissionGroupService,
    private val charPermissionService: CharPermissionService,
    private val fiveMUserService: FiveMUserService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val immigrationLogRepository: ImmigrationLogRepository,
    webUserAbsenceService: WebUserAbsenceService,
    immigrationService: ImmigrationService,
    staffDutyService: StaffDutyService,
    private val embedBuilderService: EmbedBuilderService,
    private val embedChannelPermissionService: EmbedChannelPermissionService,
    private val supportRatingService: SupportRatingService,
    private val apiTokenService: ApiTokenService,
    private val grafanaAccessService: GrafanaAccessService,
    private val moduleService: ModuleService,
    private val adminGrantService: AdminGrantService,
    private val discordTeamRoles: DiscordTeamRoles,
    private val messages: PanelMessages,
    private val memberAudit: MemberAuditTrail,
) {
    private val supportWeek = WebUserSupportWeek(
        supportActivityService, webUserAbsenceService, immigrationService, staffDutyService, supportRatingService,
    )

    companion object {
        /** Weiterleitung auf [RightGrantRules.isCharOfLicenses]; Tests rufen sie hier. */
        fun isCharOfLicenses(licenses: Set<String>, charIdentifier: String): Boolean =
            RightGrantRules.isCharOfLicenses(licenses, charIdentifier)

        /** So viele Bewertungen zeigt der Reiter „Bewertungen“; den Rest findet `/activity/ratings`. */
        private const val LATEST_RATINGS = 20
    }

    @PostMapping("/webusers/create-ic-only")
    fun createIcOnlyUser(
        @RequestParam discordId: String,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageIcRights || !webUser.permissions.canManageFivemRights) return "redirect:/webusers?noPermissionIcOnly"

        return try {
            val created = webUserService.createIcOnlyUser(discordId)
            Flash.success("team.user.flash.ic-only-created", "redirect:/webuser/${created.id}/view")
        } catch (e: IcOnlyRejected) {
            redirectAttributes.addFlashAttribute("errorMessage", messages.get(e.problem))
            "redirect:/webusers?errorIcOnlyCreate"
        }
    }

    @GetMapping("/webusers")
    fun webUserList(model: Model, authentication: Authentication): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewWebUser) { return "redirect:/dashboard?NoPermissionWebUser" }
        model.addAttribute("webUser", webUser)

        val activeUsers = webUserService.getAllActive()
        val inactiveCount = webUserService.getAllInactiveOrBlocked().size
        model.addAttribute("webUsers", activeUsers)
        model.addAttribute("inactiveCount", inactiveCount)

        return "webuser/list"
    }

    @GetMapping("/webusers/inactive-data")
    @ResponseBody
    fun inactiveWebUserData(authentication: Authentication): ResponseEntity<List<Map<String, Any?>>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewWebUser) return ResponseEntity.status(403).build()

        val users = webUserService.getAllInactiveOrBlocked()
        val result = users.map { wu ->
            mapOf(
                "id" to wu.id,
                "username" to wu.user.username,
                "discordIdLong" to wu.user.discordIdLong.toString(),
                "discordAvatarUrl" to wu.discordAvatarUrl,
                "administrator" to wu.administrator,
                "panelOwner" to wu.panelOwner,
                "icOnly" to wu.icOnly,
                "blocked" to wu.blocked,
                "webUserActive" to wu.webUserActive,
                "discordRoles" to discordTeamRoles.of(wu.discordRoles).map { r ->
                    mapOf("displayName" to r.displayName, "color" to r.color)
                }
            )
        }
        return ResponseEntity.ok(result)
    }

    @Transactional
    @GetMapping("/webuser/{id}/view")
    fun webUserView(
        @PathVariable id: Long,
        @RequestParam(required = false) week: Long?,
        model: Model,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewWebUser) { return "redirect:/dashboard?NoPermissionWebUser" }
        model.addAttribute("webUser", webUser)
        return try {
            var selectedWebUser = webUserService.getById(id)
            selectedWebUser = webUserService.checkPermissionsByWebUser(selectedWebUser)
            model.addAttribute("selectedWebUser", selectedWebUser)

            addSanctionsAndActivities(model, webUser, selectedWebUser)
            if (webUser.permissions.canEditSupportActivity) supportWeek.addTo(model, webUser, selectedWebUser, week)
            if (webUser.permissions.canViewSupportRatings && !selectedWebUser.icOnly) addRatings(model, selectedWebUser)
            addPermissionTabs(model, webUser, selectedWebUser)
            addGrafana(model, webUser, selectedWebUser)
            if (webUser.permissions.canChangePermission || webUser.administrator) addEmbedChannels(model, selectedWebUser)

            "webuser/view"
        } catch (_: WebUserNotFoundException) {
            "redirect:/webusers?errorWebUserNotFound"
        }
    }

    /** Was das Teammitglied vergeben hat (Sanktionen, Notizen, Einreisen), auch als gemeinsamer Verlauf. */
    private fun addSanctionsAndActivities(model: Model, webUser: WebUser, selectedWebUser: WebUser) {
        val user = selectedWebUser.user
        val userWarns = userWarnService.getAllByFromUser(user)
        model.addAttribute("userWarns", userWarns)
        val userTempBans = userTempBanService.getAllByFromUser(user)
        model.addAttribute("userTempBans", userTempBans)
        val userBans = userBanService.getAllByFromUser(user)
        model.addAttribute("userBans", userBans)

        val userNotes = userNoteService.getAllByFromUserAndAnalyzeNote(user, false)
        val userAnalyzeNotes = if (webUser.permissions.canViewAndCreateAnalyzeNotes) userNoteService.getAllByFromUserAndAnalyzeNote(user, true) else mutableListOf()
        model.addAttribute("userNotes", userNotes)
        model.addAttribute("userAnalyzeNotes", userAnalyzeNotes)

        val immigrationLogs = immigrationLogRepository.findByPerformedByOrderByTimestampDesc(selectedWebUser)

        // Avatare der Betroffenen rendert das Template nach dem Ende der Transaktion.
        (userWarns.mapNotNull { it.affectedUser } +
            userTempBans.mapNotNull { it.affectedUser } +
            userBans.mapNotNull { it.affectedUser } +
            userNotes.map { it.affectedUser } +
            userAnalyzeNotes.map { it.affectedUser } +
            immigrationLogs.mapNotNull { it.targetUser })
            .toSet()
            .forEach { Hibernate.initialize(it.webUser) }

        val activities = mutableListOf<ActivityItem>()
        userWarns.forEach { activities.add(ActivityItem.fromWarn(it)) }
        userTempBans.forEach { activities.add(ActivityItem.fromTempBan(it)) }
        userBans.forEach { activities.add(ActivityItem.fromBan(it)) }
        userNotes.forEach { activities.add(ActivityItem.fromUserNote(it)) }
        userAnalyzeNotes.forEach { activities.add(ActivityItem.fromUserNote(it)) }
        immigrationLogs.forEach { activities.add(ActivityItem.fromImmigrationLog(it)) }
        activities.sortByDescending { it.timeStamp }
        model.addAttribute("activities", activities)
    }

    /** Reiter „Bewertungen“: Gesamtbild über alle Zeit und die jüngsten Einträge. */
    private fun addRatings(model: Model, selectedWebUser: WebUser) {
        val supporterDiscordId = selectedWebUser.user.discordIdLong
        model.addAttribute("ratingSummary", supportRatingService.getSupporterSummary(DiscordId(supporterDiscordId)))
        model.addAttribute(
            "ratingRows",
            supportRatingService.toRows(
                supportRatingService.search(SupportRatingFilter(supporterDiscordIdLong = supporterDiscordId), 0, LATEST_RATINGS).content
            )
        )
    }

    /** IC- und Tool-Gruppe, FiveM-Rechte (global) und Rechte je Charakter (FiveM + IC-Menü). */
    private fun addPermissionTabs(model: Model, webUser: WebUser, selectedWebUser: WebUser) {
        val user = selectedWebUser.user
        model.addAttribute("allIcGroups", icPermissionGroupService.getAll())
        model.addAttribute("icGroup", selectedWebUser.icPermissionGroup)
        model.addAttribute("icPermCatalog", IcPermissionCatalog.sections)

        model.addAttribute("allToolGroups", toolPermissionGroupService.getAll())
        model.addAttribute("permissionSections", PanelPermissions.sections(moduleService.visiblePermissions()))

        model.addAttribute("fivemGroups", userFivemGroupService.getGroupsForUser(user))
        model.addAttribute("fivemAces", userAcePermissionService.getAcesForUser(user))
        model.addAttribute("allFivemGroups", fivemGroupConfigService.getAllGroups())
        model.addAttribute("allAceTemplates", acePermissionTemplateService.getAll())
        model.addAttribute("canEditFivemPerms", webUser.permissions.canManageFivemRights)

        val fiveMUser = user.fiveMUser
        if (fiveMUser != null) {
            try {
                val rawChars = fiveMUserService.getCharInformationByLicenses1(fiveMUser.licenses1Ids)
                model.addAttribute("fiveMChars", fiveMCharacterService.getCharacterOverviews(rawChars))
            } catch (_: Exception) {
                model.addAttribute("fiveMChars", emptyList<Any>())
            }
        }
        model.addAttribute("charFivemGroupsByIdentifier", charPermissionService.getFivemGroupsForUser(user).groupBy { it.charIdentifier })
        model.addAttribute("charAcePermissionsByIdentifier", charPermissionService.getAcePermissionsForUser(user).groupBy { it.charIdentifier })
        model.addAttribute("charIcPermissionsByIdentifier", charPermissionService.getIcPermissionsForUser(user).associateBy { it.charIdentifier })
    }

    /** Link aufs IC-Aktionen-Dashboard und — für Grafana-Verwalter — der Reiter „Grafana“. */
    private fun addGrafana(model: Model, webUser: WebUser, selectedWebUser: WebUser) {
        val grafanaIcDashboardUrl = grafanaAccessService.icActionsDashboardUrl()
        val grafanaIcUrl = if (grafanaIcDashboardUrl.isNotBlank())
            "$grafanaIcDashboardUrl?var-adminDiscordId=${selectedWebUser.user.discordIdLong}&from=now-7d&to=now"
        else ""
        model.addAttribute("grafanaIcUrl", grafanaIcUrl)
        if ((webUser.administrator || webUser.permissions.canManageGrafana) && grafanaAccessService.isConfigured()) {
            model.addAttribute("grafanaAccess", grafanaAccessService.load(selectedWebUser.user.discordId))
            model.addAttribute("grafanaRoles", GrafanaAccessService.ROLES)
            model.addAttribute("grafanaLoginSuggestion",
                GrafanaAccessService.suggestLogin(selectedWebUser.user.discordTag, selectedWebUser.user.username))
        }
    }

    private fun addEmbedChannels(model: Model, selectedWebUser: WebUser) {
        model.addAttribute("allGuildChannels", embedBuilderService.getGuildTextChannels())
        val embedChannelIds = embedChannelPermissionService.getPermissionsForUser(selectedWebUser)
            .map { it.channelId }.toHashSet()
        model.addAttribute("selectedEmbedChannelIds", embedChannelIds)
    }

    @PostMapping("/webuser/{id}/edit/block")
    fun webUserBlockEdit(@RequestParam block: Boolean, @PathVariable id: Long, authentication: Authentication): String {
        val redirectUrl = "redirect:/webuser/${id}/view"
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canBlockWebUser) { return "$redirectUrl?noPermissionForBlock" }

        try {
            val selectedWebUser = webUserService.getById(id)
            if (block && AdminGrantService.isProtected(selectedWebUser)) { return "$redirectUrl?ownerFromProperties" }
            // Niemand sperrt sich selbst aus, und Admins blockiert nur ein Admin. Entsperren bleibt offen
            // (Rettungsweg nach dem Auto-Block in WebUserService.updateUserRoles).
            if (block && (selectedWebUser.id == webUser.id || (selectedWebUser.administrator && !webUser.administrator))) {
                return "$redirectUrl?noPermissionForBlock"
            }
            val wasBlocked = selectedWebUser.blocked
            selectedWebUser.blocked = block
            webUserService.save(selectedWebUser)
            memberAudit.blocked(selectedWebUser, wasBlocked, block, webUser)
            if (!block) return Flash.success("team.user.flash.unblocked", redirectUrl)
            revokeAccessOfBlocked(selectedWebUser, webUser)
            return Flash.success("team.user.flash.blocked", redirectUrl)
        } catch (_: WebUserNotFoundException) {
            return "$redirectUrl?errorBlock"
        }
    }

    /** Eine Sperre widerruft persönliche API-Tokens endgültig — Entsperren holt sie nicht zurück. */
    private fun revokeAccessOfBlocked(selectedWebUser: WebUser, blockedBy: WebUser) {
        selectedWebUser.id?.let {
            apiTokenService.revokeAllForOwner(it, "Konto gesperrt von ${blockedBy.user.username}")
        }
        DiscordId.orNull(selectedWebUser.user.discordIdLong)?.let {
            grafanaAccessService.disableForBlockedPanelUser(it, "Panel-Konto gesperrt von ${blockedBy.user.username}")
        }
    }

    /** Admin-Recht setzen oder entziehen — nur Owner (`AdminGrantService`, docs/owner-and-permissions.md). */
    @PostMapping("/webuser/{id}/edit/administrator")
    fun webUserAdministratorEdit(
        @PathVariable id: Long,
        @RequestParam granted: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val redirectUrl = "redirect:/webuser/$id/view"
        val webUser = discordOAuth2Service.getWebUser(authentication)
        return try {
            val error = adminGrantService.setAdministrator(webUser, webUserService.getById(id), granted)
            if (error != null) redirectAttributes.addFlashAttribute("adminError", messages.get(error))
            else redirectAttributes.addFlashAttribute("adminSuccess",
                messages.get(if (granted) "team.user.admin.granted" else "team.user.admin.revoked"))
            redirectUrl
        } catch (_: WebUserNotFoundException) {
            "redirect:/webusers?errorWebUserNotFound"
        }
    }

    @PostMapping("/webuser/{id}/support/remark")
    fun supportRemarkSave(
        @PathVariable id: Long,
        @RequestParam recordId: Long,
        @RequestParam(defaultValue = "") remark: String,
        authentication: Authentication
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val redirectUrl = "redirect:/webuser/${id}/view?week=${recordId}"
        if (!webUser.permissions.canEditSupportActivity) { return "$redirectUrl&noPermissionForSupportRemark" }

        // Die Woche muss zum WebUser im Pfad gehören — sonst schreibt die Route in fremde Wochen.
        val record = runCatching { supportActivityService.getRecordById(recordId) }.getOrNull()
        if (record?.webUser?.id != id) return "redirect:/webuser/${id}/view"

        supportActivityService.saveRemark(recordId, remark)
        return Flash.success("team.user.flash.remark-saved", redirectUrl)
    }

    @PostMapping("/webuser/{id}/edit/teamJoinDate")
    fun teamJoinDateEdit(
        @PathVariable id: Long,
        @RequestParam(required = false) teamJoinDate: String?,
        authentication: Authentication
    ): String {
        val redirectUrl = "redirect:/webuser/${id}/view"
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canEditWebUserProfile) return "$redirectUrl?noPermissionForTeamJoinDate"

        return try {
            val selectedWebUser = webUserService.getById(id)
            val before = selectedWebUser.teamJoinDate
            selectedWebUser.teamJoinDate = if (!teamJoinDate.isNullOrBlank()) LocalDate.parse(teamJoinDate) else null
            webUserService.save(selectedWebUser)
            memberAudit.teamJoinDate(selectedWebUser, before, selectedWebUser.teamJoinDate, webUser)
            Flash.success("team.user.flash.join-date-saved", redirectUrl)
        } catch (_: WebUserNotFoundException) {
            "$redirectUrl?errorTeamJoinDate"
        }
    }
}
