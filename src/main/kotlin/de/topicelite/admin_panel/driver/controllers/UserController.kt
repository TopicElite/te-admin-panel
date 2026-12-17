package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.services.DiscordSanctionService
import de.topicelite.admin_panel.discord.services.TicketPermissionService
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.IngameReportStatus
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserDiscordSanction
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.models.ActivityItem
import de.topicelite.admin_panel.models.UserBanModel
import de.topicelite.admin_panel.models.UserNoteModel
import de.topicelite.admin_panel.models.UserObservationModel
import de.topicelite.admin_panel.models.UserTempBanModel
import de.topicelite.admin_panel.models.UserWarnModel
import de.topicelite.admin_panel.models.fiveMDatabase.CharacterNameModel
import de.topicelite.admin_panel.repositories.CheaterStatsEntryRepository
import de.topicelite.admin_panel.repositories.CheaterStatsSnapshotRepository
import de.topicelite.admin_panel.repositories.ImmigrationLogRepository
import de.topicelite.admin_panel.repositories.IngameReportBlockRepository
import de.topicelite.admin_panel.repositories.IngameReportRepository
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import de.topicelite.admin_panel.services.database.TemplateService
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserObservationHistoryService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.database.UserWarnService
import de.topicelite.admin_panel.services.database.UserWhitelistService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.fivem.FiveMCharSlotService
import de.topicelite.admin_panel.services.fivem.FiveMCharacterService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.security.CheaterStatsPolicyService
import de.topicelite.admin_panel.services.security.CheaterStatsPresentationService
import de.topicelite.admin_panel.services.settings.AcePermissionTemplateService
import de.topicelite.admin_panel.services.settings.CharPermissionService
import de.topicelite.admin_panel.services.settings.FivemGroupConfigService
import de.topicelite.admin_panel.services.settings.UserAcePermissionService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import de.topicelite.admin_panel.twitch.services.TwitchStreamerService
import org.hibernate.Hibernate
import org.springframework.data.domain.PageRequest
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.annotation.Transactional
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.ResponseBody

/**
 * Player record: list (`/users`), record (`/user/{discordIdLong}/view`), character pages and
 * ticket transcripts. The record's actions are split by tab: [UserSanctionController],
 * [UserNoteController], [UserCharacterController], [UserSecurityController], [UserFivemRightsController].
 */
@Controller
class UserController(
    private val userService: UserService,
    private val userWarnService: UserWarnService,
    private val userTempBanService: UserTempBanService,
    private val userBanService: UserBanService,
    private val userWhitelistService: UserWhitelistService,
    private val discordBindingService: DiscordBindingService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMUserService: FiveMUserService,
    private val templateService: TemplateService,
    private val userNoteService: UserNoteService,
    private val securityWhitelistRepository: SecurityWhitelistRepository,
    private val discordGateway: DiscordGateway,
    private val userObservationHistoryService: UserObservationHistoryService,
    private val userFivemGroupService: UserFivemGroupService,
    private val userAcePermissionService: UserAcePermissionService,
    private val fivemGroupConfigService: FivemGroupConfigService,
    private val acePermissionTemplateService: AcePermissionTemplateService,
    private val fiveMCharacterService: FiveMCharacterService,
    private val charPermissionService: CharPermissionService,
    private val webUserService: WebUserService,
    private val immigrationLogRepository: ImmigrationLogRepository,
    private val ticketRepository: TicketRepository,
    private val ticketPermissionService: TicketPermissionService,
    private val twitchStreamerService: TwitchStreamerService,
    private val fiveMCharSlotService: FiveMCharSlotService,
    private val discordSanctionService: DiscordSanctionService,
    private val ingameReportRepository: IngameReportRepository,
    private val ingameReportBlockRepository: IngameReportBlockRepository,
    cheaterStatsEntryRepository: CheaterStatsEntryRepository,
    cheaterStatsSnapshotRepository: CheaterStatsSnapshotRepository,
    cheaterStatsPolicyService: CheaterStatsPolicyService,
    cheaterStatsPresentationService: CheaterStatsPresentationService,
) {
    private val cheaterStatsRecord = CheaterStatsRecordModel(
        cheaterStatsEntryRepository, cheaterStatsSnapshotRepository, cheaterStatsPolicyService, cheaterStatsPresentationService,
    )

    @GetMapping("/users")
    fun getUserListPage(authentication: Authentication, model: Model): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) { return "redirect:/dashboard?NoPermissionUser" }

        model.addAttribute("webUser", webUser)

        return "user/list"
    }

    @Transactional
    @GetMapping("/user/{discordIdLong}/view")
    fun getUserViewPage(model: Model, authentication: Authentication, @PathVariable discordIdLong: Long): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) { return "redirect:/dashboard?NoPermissionUser" }

        model.addAttribute("webUser", webUser)

        val discordId = DiscordId.orNull(discordIdLong) ?: return "redirect:/users?errorUserNotFound"
        userService.checkUserAndCreateByDiscordIdLong(discordId)?: return "redirect:/users?errorUserNotFound"
        val user = userService.getByDiscordIdLongWithRoles(discordId)
        model.addAttribute("user", user)
        model.addAttribute("linkedWebUser", webUserService.findByUserOrNull(user))
        model.addAttribute("userAvatarUrl", userService.getDiscordAvatar(discordId))
        user.fiveMUser?.let { initializeForTemplate(it) }
        model.addAttribute("lastJoinDate", user.discordJoinDate.maxOrNull())
        model.addAttribute("lastLeaveDate", user.discordLeaveDate.maxOrNull())
        model.addAttribute("currentUser", webUser.user)

        val history = addHistory(model, webUser, user, discordId)
        history.initializeAvatars()
        model.addAttribute("activities", history.activities(user))

        user.fiveMUser?.let { addCharacters(model, it) }
        if (webUser.permissions.canViewIngameReports || webUser.permissions.canBlockReports) addReports(model, webUser, discordIdLong)
        if (webUser.permissions.canWhitelist || webUser.permissions.canRevokeWhitelist) addWhitelist(model, user)
        if (webUser.permissions.canViewSecurityWhitelist) addSecurity(model, webUser, user)
        addFivemRights(model, webUser, user)

        model.addAttribute("userTickets", ticketRepository.findAllByOpenedBy(user).sortedByDescending { it.openedAt })
        // Twitch: read-only card when a streamer is set up for this Discord user
        model.addAttribute("twitchStreamers", twitchStreamerService.findByUser(user))

        return "user/view"
    }

    /** The record renders after the transaction ends (`open-in-view=false`): load LAZY collections now. */
    private fun initializeForTemplate(fm: FiveMUser) {
        Hibernate.initialize(fm.fivemUserNames)
        Hibernate.initialize(fm.licenses1Ids)
        Hibernate.initialize(fm.licenses2Ids)
        Hibernate.initialize(fm.steamIds)
        Hibernate.initialize(fm.liveIds)
        Hibernate.initialize(fm.xblIds)
        Hibernate.initialize(fm.fiveMIds)
        Hibernate.initialize(fm.hardwareIds)
        Hibernate.initialize(fm.anticheatScreenshots)
        Hibernate.initialize(fm.anticheatVideos)
        Hibernate.initialize(fm.characterEvents)
        Hibernate.initialize(fm.events)
    }

    /** Sanctions, Discord sanctions, notes, watch and immigration — each with form object and templates. */
    private fun addHistory(model: Model, webUser: WebUser, user: User, discordId: DiscordId): UserRecordHistory {
        val canViewSanctions = webUser.permissions.canViewUserSanctionsActivity || webUser.administrator
        val userWarns = if (canViewSanctions) userWarnService.getAllByAffectedUser(user) else mutableListOf()
        model.addAttribute("userWarns", userWarns)
        model.addAttribute("userWarn", UserWarnModel())
        model.addAttribute("userWarnTemplates", templateService.getWarnTemplates())

        val userTempBans = if (canViewSanctions) userTempBanService.getAllByAffectedUser(user) else mutableListOf()
        model.addAttribute("userTempBans", userTempBans)
        model.addAttribute("userTempBan", UserTempBanModel())
        model.addAttribute("userTempBanTemplates", templateService.getTempBanTemplates())

        val userBans = if (canViewSanctions) userBanService.getAllByAffectedUser(user) else mutableListOf()
        model.addAttribute("userBans", userBans)
        // Ids of (temp) bans with ban-evasion copies or that are one: only they offer "revoke linked bans".
        model.addAttribute("linkedTempBanIds", userTempBans.filter { userTempBanService.hasLinkedBans(it) }.mapNotNull { it.id }.toSet())
        model.addAttribute("linkedBanIds", userBans.filter { userBanService.hasLinkedBans(it) }.mapNotNull { it.id }.toSet())
        model.addAttribute("userBan", UserBanModel())
        model.addAttribute("userBanTemplates", templateService.getBanTemplates())

        val discordSanctions = addDiscordSanctions(model, webUser, user, discordId, canViewSanctions)

        val userNotes = userNoteService.getAllByAffectedUserAndAnalyzeNote(user, false)
        val userAnalyzeNotes = if (webUser.permissions.canViewAndCreateAnalyzeNotes) userNoteService.getAllByAffectedUserAndAnalyzeNote(user, true) else mutableListOf()
        model.addAttribute("userNotes", userNotes)
        model.addAttribute("userAnalyzeNotes", userAnalyzeNotes)
        model.addAttribute("userNote", UserNoteModel())
        model.addAttribute("userNoteTemplates", templateService.getNoteTemplates())

        val observationHistory = if (webUser.permissions.canChangeObservationAnalyse)
            userObservationHistoryService.getAllByAffectedUser(user)
        else
            userObservationHistoryService.getAllByAffectedUserAndAnalyzeObservation(user, false)
        model.addAttribute("userObservations", observationHistory)
        model.addAttribute("userObservation", UserObservationModel())
        model.addAttribute("revokeReason", String)

        return UserRecordHistory(
            userWarns, userTempBans, userBans, discordSanctions, userNotes, userAnalyzeNotes, observationHistory,
            immigrationLogRepository.findByTargetUserOrderByTimestampDesc(user),
        )
    }

    /**
     * History from the DB, status live from Discord (the DB knows nothing issued before logging
     * started). The live lookup costs a REST call for non-members and therefore only runs when
     * needed; it adds what is missing and lifts what is stale before the history is loaded.
     */
    private fun addDiscordSanctions(
        model: Model, webUser: WebUser, user: User, discordId: DiscordId, canViewSanctions: Boolean,
    ): List<UserDiscordSanction> {
        val p = webUser.permissions
        val needsLiveStatus = canViewSanctions || p.canDiscordTimeout || p.canRevokeDiscordTimeout || p.canDiscordBan || p.canRevokeDiscordBan
        if (needsLiveStatus && discordGateway.isReady()) {
            val discordLive = discordSanctionService.getLiveStatus(discordId)
            model.addAttribute("discordLive", discordLive)
            discordSanctionService.syncUser(user, discordLive)
        }
        val discordSanctions = if (canViewSanctions) discordSanctionService.getAllByAffectedUser(user) else mutableListOf()
        model.addAttribute("discordSanctions", discordSanctions.map { ActivityItem.fromDiscordSanction(it) })
        model.addAttribute("discordActionsEnabled", discordGateway.canSend())
        return discordSanctions
    }

    private fun addCharacters(model: Model, fiveMUser: FiveMUser) {
        try {
            val rawChars = fiveMUserService.getCharInformationByLicenses1(fiveMUser.licenses1Ids)
            model.addAttribute("fiveMChars", fiveMCharacterService.getCharacterOverviews(rawChars))
            model.addAttribute("multipleIds", fiveMUserService.checkMultipleIdsByFiveMUser(fiveMUser))
            model.addAttribute("sharedIds", fiveMUserService.findSharedIdsForUser(fiveMUser))
            model.addAttribute("characterNameModel", CharacterNameModel())

            // No slot functions without multichar or a mapped slot table. null = no own entry,
            // the resource then uses its default.
            if (fiveMCharSlotService.available()) {
                // Without an own row the multichar profile's (or server's) default applies; unknown = null,
                // then the page shows only the character count (a fixed 1 would read "3 of 1").
                val charSlots = fiveMCharSlotService.getSlots(fiveMUser.licenses1Ids)
                model.addAttribute("charSlotsShown", true)
                model.addAttribute("charSlots", charSlots ?: fiveMCharSlotService.defaultSlots())
                model.addAttribute("charSlotsIsDefault", charSlots == null)
                model.addAttribute("charSlotsMax", FiveMCharSlotService.MAX_SLOTS)
            }
            model.addAttribute("newBirthDate", SystemTime.today())
            model.addAttribute("newLicense", String)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** Tab "Reports": counters, report ban and the latest reports (`docs/handbook/discord.md#reports`). */
    private fun addReports(model: Model, webUser: WebUser, discordIdLong: Long) {
        val canView = webUser.permissions.canViewIngameReports
        model.addAttribute("reportInfo", ReportRecordInfo(
            block = ingameReportBlockRepository.findByDiscordId(discordIdLong),
            asReporter = ingameReportRepository.countByReporterDiscordIdAndStatusIn(discordIdLong, REPORTED_STATUSES),
            involved = ingameReportRepository.countInvolving(discordIdLong),
            canBlock = webUser.permissions.canBlockReports,
            canView = canView,
            rows = if (canView) reportRows(discordIdLong) else emptyList(),
        ))
    }

    /** Panel whitelist: granting needs `canWhitelist`, revoking `canRevokeWhitelist`. */
    private fun addWhitelist(model: Model, user: User) {
        model.addAttribute("activeWhitelist", userWhitelistService.findActive(user))
        model.addAttribute("whitelistRoleBound", discordBindingService.isBound(RoleBindingPurpose.IC_WHITELIST))
    }

    private fun addSecurity(model: Model, webUser: WebUser, user: User) {
        model.addAttribute("securityWhitelist", securityWhitelistRepository.findByUser(user))
        model.addAttribute("canEditSecurityWhitelist", webUser.permissions.canEditSecurityWhitelist)
        cheaterStatsRecord.addSecurityTab(model, user, webUser)
    }

    /** FiveM rights globally and per character; only an admin changes their own record ([UserFivemRightsController]). */
    private fun addFivemRights(model: Model, webUser: WebUser, user: User) {
        model.addAttribute("fivemGroups", userFivemGroupService.getGroupsForUser(user))
        model.addAttribute("fivemAces", userAcePermissionService.getAcesForUser(user))
        model.addAttribute("allFivemGroups", fivemGroupConfigService.getAllGroups())
        model.addAttribute("allAceTemplates", acePermissionTemplateService.getAll())
        model.addAttribute(
            "canEditFivemPerms",
            webUser.permissions.canManageFivemRights &&
                (webUser.administrator || user.discordIdLong != webUser.user.discordIdLong),
        )
        model.addAttribute("charFivemGroupsByIdentifier", charPermissionService.getFivemGroupsForUser(user).groupBy { it.charIdentifier })
        model.addAttribute("charAcePermissionsByIdentifier", charPermissionService.getAcePermissionsForUser(user).groupBy { it.charIdentifier })
    }

    @Transactional
    @GetMapping("/user/{discordIdLong}/fivem-chars")
    fun getFiveMCharsPage(model: Model, authentication: Authentication, @PathVariable discordIdLong: Long): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        characterPagesRefusal(webUser, discordIdLong)?.let { return it }

        val user = userService.getByDiscordIdLongWithRoles(accountOrNotFound(discordIdLong))
        val fiveMUser = user.fiveMUser ?: return "redirect:/user/${discordIdLong}/view?noFiveMData"

        Hibernate.initialize(fiveMUser.licenses1Ids)

        val baseChars = try {
            fiveMUserService.getCharInformationByLicenses1(fiveMUser.licenses1Ids)
        } catch (e: Exception) {
            emptyList()
        }
        val chars = try {
            fiveMCharacterService.getCharacterOverviews(baseChars)
        } catch (e: Exception) {
            emptyList()
        }

        model.addAttribute("webUser", webUser)
        model.addAttribute("user", user)
        model.addAttribute("chars", chars)

        return "user/fivem-chars"
    }

    @Transactional
    @GetMapping("/user/{discordIdLong}/fivem-chars/{charNum}")
    fun getFiveMCharDetailPage(model: Model, authentication: Authentication, @PathVariable discordIdLong: Long, @PathVariable charNum: Int): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        characterPagesRefusal(webUser, discordIdLong)?.let { return it }

        val user = userService.getByDiscordIdLongWithRoles(accountOrNotFound(discordIdLong))
        val fiveMUser = user.fiveMUser ?: return "redirect:/user/${discordIdLong}/view?noFiveMData"

        Hibernate.initialize(fiveMUser.licenses1Ids)

        val charNotFound = "redirect:/user/${discordIdLong}/fivem-chars?charNotFound"
        val baseChars = try {
            fiveMUserService.getCharInformationByLicenses1(fiveMUser.licenses1Ids)
        } catch (e: Exception) {
            return charNotFound
        }
        // Character slot (from the identifier, the slot column or 1 without multichar), never parsed from the identifier text
        val targetUser = baseChars.find { (it.slot ?: 1) == charNum } ?: return charNotFound

        val charDetail = try {
            fiveMCharacterService.getSingleCharacterDetail(targetUser)
        } catch (e: Exception) {
            return charNotFound
        }

        model.addAttribute("webUser", webUser)
        model.addAttribute("user", user)
        model.addAttribute("char", charDetail)

        return "user/fivem-char-detail"
    }

    private fun characterPagesRefusal(webUser: WebUser, discordIdLong: Long): String? = when {
        !webUser.permissions.canViewUser -> "redirect:/dashboard?NoPermissionUser"
        !webUser.permissions.canViewFiveMCharacterDetails -> "redirect:/user/${discordIdLong}/view?NoPermission"
        else -> null
    }

    @GetMapping("/user/{discordIdLong}/ticket/{ticketId}/transcript")
    @ResponseBody
    fun getTicketTranscript(
        authentication: Authentication,
        @PathVariable discordIdLong: Long,
        @PathVariable ticketId: Long
    ): ResponseEntity<String> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewUser) return ResponseEntity.status(403).build()
        userService.getByDiscordIdLong(accountOrNotFound(discordIdLong)) // unknown player: 404 (GlobalExceptionHandler)
        val ticket = ticketRepository.findById(ticketId).orElse(null) ?: return ResponseEntity.notFound().build()
        if (ticket.openedBy.discordIdLong != discordIdLong) return ResponseEntity.status(403).build()
        if (!ticketPermissionService.canViewTranscript(webUser, ticket)) return ResponseEntity.status(403).build()
        val file = ticket.transcriptPath?.let { java.io.File(it) } ?: return ResponseEntity.notFound().build()
        if (!file.exists()) return ResponseEntity.notFound().build()
        return ResponseEntity.ok()
            .header("Content-Type", "text/html;charset=UTF-8")
            .header("Content-Security-Policy", TRANSCRIPT_CSP)
            .body(file.readText())
    }

    /** Latest reports the player filed or was captured in, newest first. */
    private fun reportRows(discordIdLong: Long): List<ReportRecordRow> {
        val latest = PageRequest.of(0, REPORT_ROWS)
        val reported = ingameReportRepository.findAllByReporterDiscordIdOrderByCreatedAtDesc(discordIdLong, latest).content
            .map { ReportRecordRow(it, reporter = true) }
        val involved = ingameReportRepository.findInvolving(discordIdLong, latest)
            .map { ReportRecordRow(it, reporter = false) }
        return (reported + involved).sortedByDescending { it.report.createdAt }.take(REPORT_ROWS)
    }

    private companion object {
        /** The record shows no more; `/activity/reports` has the rest. */
        const val REPORT_ROWS = 50

        /** Reports that count as "filed by the player". */
        val REPORTED_STATUSES = listOf(IngameReportStatus.TICKET, IngameReportStatus.SAVED, IngameReportStatus.TICKET_FAILED)

        /**
         * Transcripts contain foreign content (Discord names, messages) and are served on the panel
         * origin: sandbox without scripts and with an opaque origin, so no access to session or
         * CSRF token — also for older files with unescaped names. Popups and downloads stay allowed
         * for attachment links, images only `https:`/`data:`.
         */
        const val TRANSCRIPT_CSP =
            "sandbox allow-popups allow-popups-to-escape-sandbox allow-downloads; " +
                "default-src 'none'; img-src https: data:; style-src 'unsafe-inline'; " +
                "base-uri 'none'; form-action 'none'"
    }
}
