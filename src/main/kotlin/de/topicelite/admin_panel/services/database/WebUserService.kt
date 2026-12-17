package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.RoleBindingPurpose
import de.topicelite.admin_panel.enums.DesignAccent
import de.topicelite.admin_panel.enums.DesignCorners
import de.topicelite.admin_panel.enums.DesignDensity
import de.topicelite.admin_panel.enums.DesignTheme
import de.topicelite.admin_panel.exceptions.WebUserNotFoundException
import de.topicelite.admin_panel.repositories.ChangelogRepository
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiTokenService
import de.topicelite.admin_panel.services.grafana.GrafanaAccessService
import de.topicelite.admin_panel.services.login.SessionKillService
import de.topicelite.admin_panel.services.settings.MemberAuditTrail
import de.topicelite.admin_panel.services.support.SupportActivityService
import de.topicelite.admin_panel.discord.enums.DiscordEventType
import de.topicelite.admin_panel.sso.SsoTeamMembers
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Ein IC-Only-Konto ließ sich nicht anlegen; [problem] ist der Text für die Seite. */
class IcOnlyRejected(val problem: UiMessage) : IllegalArgumentException(problem.key)

private const val TOKEN_REVOKE_REASON = "Team-Rolle entfernt, Konto gesperrt"
private const val GRAFANA_DISABLE_REASON = "Team-Rolle entfernt, Panel-Konto gesperrt"

@Service
@Transactional
class WebUserService(
    private val webUserRepository: WebUserRepository,
    private val discordUserService: DiscordUserService,
    private val userService: UserService,
    private val supportActivityService: SupportActivityService,
    private val securityWhitelistRepository: SecurityWhitelistRepository,
    private val sessionKillService: SessionKillService,
    private val apiTokenService: ApiTokenService,
    private val grafanaAccessService: GrafanaAccessService,
    private val discordBindingService: DiscordBindingService,
    private val ssoTeamMembers: SsoTeamMembers,
    private val memberAudit: MemberAuditTrail,
    private val changelogRepository: ChangelogRepository,
) {
    private val logger = LoggerFactory.getLogger(WebUserService::class.java)

    fun save(webUser: WebUser): WebUser {
        return webUserRepository.save(webUser)
    }

    fun getAll(): Iterable<WebUser> {
        return webUserRepository.findAll()
    }

    /** Teamliste (`/webusers`): [WebUser.inTeamList], Owner und Admins auch ohne Team-Rolle. */
    fun getAllActive(): List<WebUser> {
        return webUserRepository.findAll().filter { it.inTeamList }
    }

    /**
     * Wie [getAllActive] ohne Owner und Admins ohne Team-Rolle, für **einen** Discord-User als
     * COUNT-Query — für heiße Pfade (Voice-Join/-Leave), die nicht die ganze Tabelle laden dürfen.
     */
    fun isActiveSupporter(discordId: DiscordId): Boolean =
        webUserRepository.existsActiveByDiscordIdLong(discordId.value)

    /**
     * Speichert die Design-Auswahl per isoliertem UPDATE — bewusst kein `save(webUser)`,
     * siehe Warnung am Repository-Query (Cascade auf aufgeblasene Permissions).
     */
    fun updateDesign(
        webUserId: Long,
        theme: DesignTheme,
        corners: DesignCorners,
        accent: DesignAccent,
        density: DesignDensity,
    ) {
        webUserRepository.updateDesign(webUserId, theme, corners, accent, density)
    }

    /** Sprache aus dem Profil (`/profile/design`), `null` = Systemsprache; isoliertes UPDATE wie [updateDesign]. */
    fun updateLanguage(webUserId: Long, language: PanelLanguage?) {
        webUserRepository.updateLanguage(webUserId, language?.tag)
    }

    /** Isoliertes UPDATE wie [updateDesign] (gleiche Cascade-Falle). */
    fun markChangelogsSeen(webUserId: Long, changelogId: Long) {
        webUserRepository.updateLastSeenChangelog(webUserId, changelogId)
    }

    fun getAllInactiveOrBlocked(): List<WebUser> {
        return webUserRepository.findAll().filter { !it.inTeamList }
    }

    fun getById(id: Long): WebUser {
        return webUserRepository.findById(id).orElseThrow { WebUserNotFoundException() }
    }

    fun getByUser(user: User): WebUser {
        return webUserRepository.findByUser(user).orElseThrow{ WebUserNotFoundException() }
    }

    fun findByUserOrNull(user: User): WebUser? {
        return webUserRepository.findByUser(user).orElse(null)
    }


    fun checkAndGetWebUserByUser(user: User): WebUser {
        return try {
            val webuser = getByUser(user)
            return checkPermissionsByWebUser(webuser)
        } catch (e: WebUserNotFoundException){
            // Owner kommen aus panel.owners und werden nie als administrator gespeichert (docs/owner-and-permissions.md)
            val webUser = save(WebUser(user, lastSeenChangelogId = latestChangelogId()))

            supportActivityService.getOrCreateCurrentWeekRecord(webUser)
            checkPermissionsByWebUser(webUser)
        }
    }

    /**
     * Gleicht [WebUser.webUserActive] mit den Teammitgliedern in Discord und denen aus einer
     * Anbieter-Gruppe ([SsoTeamMembers]) ab; sperrt niemanden.
     */
    fun syncWebUserActiveFlags(activeTeamDiscordIds: Set<Long>) {
        val team = activeTeamDiscordIds + ssoTeamMembers.discordIds()
        webUserRepository.findAll()
            .filter { !it.icOnly }
            .forEach { webUser ->
                val discordId = webUser.user.discordIdLong
                val shouldBeActive = discordId in team
                if (webUser.webUserActive == shouldBeActive) return@forEach
                // Auch Admins: ihre API-Tokens ruhen ohne Team-Rolle (`ApiTokenService.ownerUsable`), der Login bleibt
                logger.info("Team sync: webUserActive {} → {} for discordId={}", webUser.webUserActive, shouldBeActive, discordId)
                webUserRepository.updateWebUserActiveByDiscordId(discordId, shouldBeActive)
            }
    }

    /**
     * Sperrt Panel-Konten, die ihre Team-Rolle verloren, während das Panel nicht zuhörte; Admins und
     * Teammitglieder aus einer Anbieter-Gruppe ([SsoTeamMembers]) nie.
     */
    fun blockFormerTeamMembers(activeTeamDiscordIds: Set<Long>) {
        val team = activeTeamDiscordIds + ssoTeamMembers.discordIds()
        webUserRepository.findAll()
            .filter { !it.administrator && !it.icOnly && !it.blocked && it.user.discordIdLong !in team }
            .forEach { webUser ->
                val discordId = webUser.user.discordIdLong
                blockAccount(discordId, webUser.id, wasBlocked = false)
                logger.info("Team sync: blocked=true, sessions ended for discordId={}", discordId)
            }
    }

    fun checkPermissionsByWebUser(webUser: WebUser): WebUser {
        val member = DiscordId.orNull(webUser.user.discordIdLong)?.let(discordUserService::getOrRetrieveDiscordUserByIdLong)?: return webUser
        val roleIds = member.roles

        // IC-Only-Konten haben die Team-Rolle nie; ohne die Ausnahme lehnte /rank sie im Spiel ab.
        if (!webUser.icOnly) {
            webUser.webUserActive = discordBindingService.isTeam(roleIds) || DiscordId.orNull(webUser.user.discordIdLong)?.let(ssoTeamMembers::contains) == true
        }

        webUser.discordRoles = discordBindingService.teamRolesOf(roleIds).toMutableSet()

        return save(webUser)
    }

    fun createIcOnlyUser(discordId: String): WebUser {
        val discordIdLong = discordId.trim().toLongOrNull()
            ?: throw IcOnlyRejected(UiMessage("team.list.ic-only.invalid-id", discordId))
        // A number that is no account id (0, negative) finds no member, as the Discord lookup did before.
        val id = DiscordId.orNull(discordIdLong)
            ?: throw IcOnlyRejected(UiMessage("team.list.ic-only.no-member", discordIdLong.toString()))

        val existingUser = userService.findByDiscordIdLongOptional(id).orElse(null)
        val user: User = if (existingUser != null) {
            webUserRepository.findByUser(existingUser).orElse(null)?.let { return makeIcOnly(it) }
            existingUser
        } else {
            createWhitelistedUser(id)
        }

        val webUser = WebUser(
            user = user,
            icOnly = true,
            webUserActive = true,
            blocked = false,
            lastSeenChangelogId = latestChangelogId(),
        )
        return save(webUser)
    }

    /**
     * A new account has missed nothing: the "new changes" popup starts after the newest entry that exists when the
     * account is created. Otherwise the first login of a fresh installation (or of a new team member) would show
     * release notes of versions this person never ran as new.
     */
    private fun latestChangelogId(): Long = changelogRepository.findTopByOrderByIdDesc()?.id ?: 0

    /** Ein ehemaliges Teammitglied steht hier oft auf inaktiv — `/rank` verlangt aktiv. */
    private fun makeIcOnly(webUser: WebUser): WebUser {
        webUser.icOnly = true
        webUser.webUserActive = true
        return save(webUser)
    }

    /**
     * Ohne Panel-Nutzer: Ob ein Whitelist-Eintrag besteht, lässt sich nur über einen [User] prüfen.
     * Er wird deshalb angelegt und ohne Eintrag wieder gelöscht.
     */
    private fun createWhitelistedUser(discordId: DiscordId): User {
        val discordMember = discordUserService.getOrRetrieveDiscordUserByIdLong(discordId)
            ?: throw IcOnlyRejected(UiMessage("team.list.ic-only.no-member", discordId.toString()))
        val newUser = userService.checkUserAndCreateByDiscordIdLong(discordId, discordMember.effectiveName)
            ?: throw IcOnlyRejected(UiMessage("team.list.ic-only.not-created", discordId.toString()))
        if (!securityWhitelistRepository.existsByUser(newUser)) {
            userService.delete(newUser)
            throw IcOnlyRejected(UiMessage("team.list.ic-only.no-whitelist", discordId.toString()))
        }
        return newUser
    }

    /**
     * Eine Rolle eines Mitglieds kam in Discord hinzu oder fiel weg. Nur Team-Rollen
     * ([RoleBindingPurpose.TEAM]) zählen: die erste aktiviert das Panel-Konto, ohne die letzte wird
     * es inaktiv und gesperrt (Owner werden nur inaktiv, sie sind nicht sperrbar).
     *
     * `webUserActive` setzt ein eigenes UPDATE sofort; schlägt das Speichern der `discordRoles`
     * danach fehl, bleibt der Zugriffsentzug trotzdem bestehen.
     */
    fun updateUserRoles(discordUserId: DiscordId, discordUserName: String, discordUserTag: String, discordRoleIdLong: Long, eventType: DiscordEventType) {
        if (discordRoleIdLong !in discordBindingService.roles(RoleBindingPurpose.TEAM)) return
        val webUser = userService.checkUserAndCreateByDiscordIdLong(discordUserId, discordUserName)?.webUser?: return

        when (eventType) {
            DiscordEventType.ADDED -> {
                webUserRepository.updateWebUserActiveByDiscordId(discordUserId.value, true)
                logger.info("webUserActive=true set for discordId={}", discordUserId.value)
                webUser.discordRoles.add(discordRoleIdLong)
            }
            DiscordEventType.REMOVED -> onTeamRoleRemoved(webUser, discordUserId, discordRoleIdLong)
            else -> {}
        }

        webUser.user.username = discordUserName
        webUser.user.discordTag = discordUserTag

        try {
            save(webUser)
        } catch (e: Exception) {
            logger.error("discordRoles update failed for userId={} (webUserActive already set): {}", discordUserId.value, e.message)
        }
    }

    private fun onTeamRoleRemoved(webUser: WebUser, discordId: DiscordId, roleId: Long) {
        webUser.discordRoles.remove(roleId)
        // Die gespeicherten Rollen können veraltet sein; Discord gilt, wenn es antwortet.
        val stillTeam = discordUserService.getOrRetrieveDiscordUserByIdLong(discordId)
            ?.let { discordBindingService.isTeam(it.roles) }
            ?: webUser.discordRoles.isNotEmpty()
        if (stillTeam) return
        webUserRepository.updateWebUserActiveByDiscordId(discordId.value, false)
        if (webUser.panelOwner) return
        blockAccount(discordId.value, webUser.id, webUser.blocked)
        logger.info("webUserActive=false, blocked=true, sessions ended for discordId={}", discordId.value)
    }

    private fun blockAccount(discordId: Long, webUserId: Long?, wasBlocked: Boolean) {
        webUserRepository.updateBlockedByDiscordId(discordId, true)
        if (!wasBlocked) memberAudit.blockedForLostTeamRole(discordId)
        DiscordId.orNull(discordId)?.let { sessionKillService.killSessions(it) }
        webUserId?.let { apiTokenService.revokeAllForOwner(it, TOKEN_REVOKE_REASON) }
        DiscordId.orNull(discordId)?.let { grafanaAccessService.disableForBlockedPanelUser(it, GRAFANA_DISABLE_REASON) }
    }
}