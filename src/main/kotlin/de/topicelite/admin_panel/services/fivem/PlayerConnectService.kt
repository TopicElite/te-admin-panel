package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameCard
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.entities.UserTempBan
import de.topicelite.admin_panel.models.DiscordMemberDto
import de.topicelite.admin_panel.models.PlayerConnectCheckResponse
import de.topicelite.admin_panel.models.PlayerConnectRequest
import de.topicelite.admin_panel.models.toDto
import de.topicelite.admin_panel.repositories.ConfigQueueRankingRepository
import net.dv8tion.jda.api.entities.Guild
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.security.SecurityCheckReason
import de.topicelite.admin_panel.services.security.SecurityCheckService
import de.topicelite.admin_panel.services.settings.MaintenanceService
import de.topicelite.admin_panel.settings.DiscordSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

@Service
@Transactional
class PlayerConnectService(
    private val userService: UserService,
    private val fiveMUserService: FiveMUserService,
    private val userBanService: UserBanService,
    private val userTempBanService: UserTempBanService,
    private val securityCheckService: SecurityCheckService,
    private val discordGateway: DiscordGateway,
    private val whitelistGate: WhitelistGate,
    private val configQueueRankingRepository: ConfigQueueRankingRepository,
    private val maintenanceService: MaintenanceService,
    private val templates: DiscordTemplateService,
    private val modules: ModuleService,
    private val settings: SettingsService,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = LoggerFactory.getLogger(PlayerConnectService::class.java)

    /**
     * Darf der Spieler verbinden? Prüft Discord-Mitgliedschaft (Schalter `discord.membership-required`), Whitelist, eigene Banns, Ban-Evasion
     * und zuletzt die Sicherheitsprüfung.
     *
     * ⚠️ Reihenfolge: erst die billigen DB-Prüfungen, dann die kostenpflichtige API. Sonst verbrennt
     * ein gesperrter Spieler, der im Sekundentakt reconnected, bei jedem Versuch CheaterStats-Tokens.
     */
    fun checkPlayerConnect(request: PlayerConnectRequest): PlayerConnectCheckResponse =
        decide(request).copy(accountAgeMinDays = accountAgeMinDays())

    /**
     * Minimum Discord account age the panel's own check demands right now, 0 = no check (module `security`
     * off or the check switched off). Sent with every answer: te_staff's fallback check (panel unreachable)
     * follows it instead of a fixed age.
     */
    private fun accountAgeMinDays(): Int =
        if (modules.isEnabled(PanelModules.SECURITY)) securityCheckService.connectAccountAgeMinDays() else 0

    private fun decide(request: PlayerConnectRequest): PlayerConnectCheckResponse {
        logger.info("Player Connect Check for: ${request.playerName} (ID: ${request.id} | Discord: ${request.discordId})")

        val user = getOrCreateUser(request)
        if (user == null) {
            logger.warn("Could not create user for Discord: ${request.discordId}")
            return refused(card(GameTextKind.CONNECT_ERROR))
        }
        val discordId = user.discordId

        val whitelistState = whitelistGate.stateForJoin()
        if (whitelistState.problem != null) return refused(card(GameTextKind.CONNECT_WHITELIST_UNAVAILABLE))

        // Einmal von Discord: Mitgliedschaft, Whitelist-Abgleich, Warteschlange und Wartung nutzen dasselbe.
        val member = try { guild.retrieveMemberById(discordId.value).complete()?.toDto() } catch (e: Exception) { null }

        // Membership is optional (Settings → Discord); the Discord identifier itself stays mandatory (te_staff).
        return (if (settings.get(DiscordSettings.MEMBERSHIP_REQUIRED)) checkDiscordMembership(member) else null)
            ?: (if (whitelistState == WhitelistState.ACTIVE) checkWhitelist(user, member) else null)
            ?: checkOwnBans(user)
            ?: checkBanEvasion(user, request)
            ?: (if (modules.isEnabled(PanelModules.SECURITY)) checkSecurity(user, discordId, request.id ?: 0) else null)
            ?: allowed(request, user, member)
    }

    private fun allowed(request: PlayerConnectRequest, user: User, member: DiscordMemberDto?): PlayerConnectCheckResponse {
        val queuePriority = resolveQueuePriority(member)
        val maintenanceActive = modules.isEnabled(PanelModules.MAINTENANCE) && maintenanceService.isActive()
        val maintenanceBypass = maintenanceActive && maintenanceService.isBypassed(member, user)
        logger.info(
            "Player ${request.playerName} allowed to connect (queuePriority=$queuePriority, " +
                "maintenance=$maintenanceActive, bypass=$maintenanceBypass)"
        )
        return PlayerConnectCheckResponse(
            allowed = true,
            message = templates.gameText(GameTextKind.CONNECT_WELCOME),
            queuePriority = queuePriority,
            maintenanceActive = maintenanceActive,
            maintenanceBypass = maintenanceBypass
        )
    }

    /** Panel-User zur Discord-ID holen oder anlegen und die Kennungen der Verbindung eintragen. */
    private fun getOrCreateUser(request: PlayerConnectRequest): User? {
        val discordId = DiscordId.orNull(request.discordId.removePrefix(DISCORD_PREFIX).toLong()) ?: return null
        val user = userService.getUserByDiscordIdLong(discordId)
            ?: userService.checkUserAndCreateByDiscordIdLong(discordId, request.playerName)
            ?: return null
        fiveMUserService.createOrUpdateFiveMUserWithIds(user, request.playerIds(), request.playerName, request.hardwareIds)
        return user
    }

    private fun PlayerConnectRequest.playerIds(): List<String> =
        listOfNotNull(license1Id, license2Id, steamId, fiveMId, xblId, liveId).filter { it.isNotBlank() }

    private fun checkDiscordMembership(member: DiscordMemberDto?): PlayerConnectCheckResponse? {
        if (member != null && member.onServer) return null
        logger.info("Player is not on Discord server (member=$member)")
        val card = card(GameTextKind.CONNECT_NOT_ON_DISCORD)
        return PlayerConnectCheckResponse(allowed = false, notOnDiscord = true, message = card.plainText(), card = card)
    }

    /** Erst die gespeicherten Rollen, sonst einmal mit den eben geladenen Discord-Rollen abgleichen. */
    private fun checkWhitelist(user: User, member: DiscordMemberDto?): PlayerConnectCheckResponse? {
        if (userService.isUserWhitelisted(user)) return null
        logger.debug("User ${user.username} not whitelisted locally, syncing Discord roles...")
        if (member != null) userService.checkUserRoles(user, member.roles)
        if (userService.isUserWhitelisted(user)) return null

        logger.info("User ${user.username} is not whitelisted")
        val card = card(GameTextKind.CONNECT_NOT_WHITELISTED)
        return PlayerConnectCheckResponse(allowed = false, notWhitelisted = true, message = card.plainText(), card = card)
    }

    /** Niedrigster `priority`-Wert der Rollen des Spielers; niedriger = früher dran. */
    private fun resolveQueuePriority(member: DiscordMemberDto?): Int {
        if (!modules.isEnabled(PanelModules.QUEUE)) return DEFAULT_QUEUE_PRIORITY
        val roleIds = member?.roles ?: return DEFAULT_QUEUE_PRIORITY
        return configQueueRankingRepository.findAll()
            .filter { ranking -> roleIds.contains(ranking.discordRoleId) }
            .minOfOrNull { it.priority }
            ?: DEFAULT_QUEUE_PRIORITY
    }

    /**
     * Card of the connect window from its template (Settings → Discord → Vorlagen). te_staff gets it as
     * `card`; `message` carries the same as plain text for `setKickReason`, where no card is drawn.
     */
    private fun card(kind: GameTextKind, values: Map<String, String> = emptyMap()): GameCard = templates.gameCard(kind, values)

    private fun refused(card: GameCard) = PlayerConnectCheckResponse(allowed = false, message = card.plainText(), card = card)

    /** Account-Alter und CheaterStats — kostet Tokens, deshalb als letzte Prüfung. */
    private fun checkSecurity(user: User, discordId: DiscordId, connectionId: Int): PlayerConnectCheckResponse? {
        val securityResult = securityCheckService.checkPlayer(user, discordId, connectionId)
        if (securityResult.passed) return null
        logger.info("User ${user.username} failed security check: ${securityResult.reason}")

        // Without the securityBan flag te_staff shows the generic card with this text.
        if (securityResult.reason == SecurityCheckReason.CC_API_UNAVAILABLE_NEW_PLAYER) {
            val card = card(GameTextKind.CONNECT_UNVERIFIED)
            return PlayerConnectCheckResponse(
                allowed = false, securityBan = false, reason = "Sicherheitsprüfung nicht möglich", message = card.plainText(), card = card,
            )
        }
        val reason = when (securityResult.reason) {
            SecurityCheckReason.ACCOUNT_TOO_YOUNG -> "Discord Account zu jung (${securityResult.accountAgeDays} Tage)"
            SecurityCheckReason.CHEATER_STATS, SecurityCheckReason.CHEATER_STATS_CACHED -> "CheaterStats Einträge gefunden"
            else -> "Sicherheitsprüfung fehlgeschlagen"
        }
        val card = card(GameTextKind.CONNECT_SECURITY)
        return PlayerConnectCheckResponse(allowed = false, securityBan = true, reason = reason, message = card.plainText(), card = card)
    }

    private fun checkOwnBans(user: User): PlayerConnectCheckResponse? {
        userBanService.getActiveBan(user)?.let { ban ->
            logger.info("User ${user.username} has active permanent ban")
            return createBanResponse(ban)
        }
        userTempBanService.getActiveTempBan(user)?.let { tempBan ->
            logger.info("User ${user.username} has active temp ban until ${tempBan.endTimeStamp}")
            return createTempBanResponse(tempBan)
        }
        return null
    }

    /** Ein anderer Panel-User mit einer gleichen Kennung ist gebannt ⇒ sein Bann gilt auch hier. */
    private fun checkBanEvasion(user: User, request: PlayerConnectRequest): PlayerConnectCheckResponse? {
        val otherUsers = fiveMUserService.findUsersByIds(request.playerIds(), request.hardwareIds)
            .filter { it.id != user.id }
        if (otherUsers.isEmpty()) return null
        logger.debug("Found ${otherUsers.size} other users with matching IDs for ${user.username}")

        for (otherUser in otherUsers) {
            userBanService.getActiveBan(otherUser)
                ?.let { handleBanEvasion(user, otherUser, it, null) }
                ?.let { return it }
            userTempBanService.getActiveTempBan(otherUser)
                ?.let { handleBanEvasion(user, otherUser, null, it) }
                ?.let { return it }
        }
        return null
    }

    /**
     * Kopiert den Bann des anderen Users — einmal je Original-Bann. Gibt es die Kopie schon, zählt nur
     * sie: aufgehoben (oder abgelaufen) heißt, der Spieler darf verbinden.
     */
    private fun handleBanEvasion(
        user: User,
        originalUser: User,
        originalBan: UserBan?,
        originalTempBan: UserTempBan?
    ): PlayerConnectCheckResponse? {
        val existingCopiedBan = originalBan?.let { userBanService.findCopiedBanForBan(user, it) }
        val existingCopiedTempBan = originalTempBan?.let { userTempBanService.findCopiedBanForBan(user, it) }
        if (existingCopiedBan != null || existingCopiedTempBan != null) {
            logger.info("User ${user.username} already has copied ban from ${originalUser.username}, skipping")
            if (existingCopiedBan != null && !existingCopiedBan.revoked) {
                return createBanResponse(existingCopiedBan, true, originalUser.username)
            }
            if (existingCopiedTempBan != null && !existingCopiedTempBan.revoked &&
                existingCopiedTempBan.endTimeStamp.isAfter(utcNow())) {
                return createTempBanResponse(existingCopiedTempBan, true, originalUser.username)
            }
            return null
        }

        logger.info("Ban-Evasion detected! Copying ban from ${originalUser.username} to ${user.username}")
        if (originalBan != null) {
            return createBanResponse(userBanService.copyBanForUser(originalBan, user), true, originalUser.username)
        }
        if (originalTempBan != null) {
            return createTempBanResponse(userTempBanService.copyBanForUser(originalTempBan, user), true, originalUser.username)
        }
        return null
    }

    private fun createBanResponse(
        ban: UserBan,
        isBanEvasion: Boolean = false,
        originalUsername: String? = null
    ): PlayerConnectCheckResponse {
        val values = mapOf("reason" to ban.reason.orEmpty(), "original.account" to (originalUsername ?: templates.value("unknown")))
        val card = when {
            isBanEvasion -> card(GameTextKind.CONNECT_BAN_EVASION, values)
            ban.securityBan -> card(GameTextKind.CONNECT_SECURITY)
            else -> card(GameTextKind.CONNECT_BANNED, values)
        }

        return PlayerConnectCheckResponse(
            allowed = false,
            banned = true,
            securityBan = ban.securityBan,
            permanent = true,
            banEvasion = isBanEvasion,
            originalUser = if (isBanEvasion) originalUsername else null,
            reason = ban.reason,
            message = card.plainText(),
            card = card,
        )
    }

    private fun createTempBanResponse(
        tempBan: UserTempBan,
        isBanEvasion: Boolean = false,
        originalUsername: String? = null
    ): PlayerConnectCheckResponse {
        val duration = calculateDurationString(tempBan.endTimeStamp)

        val values = mapOf("reason" to tempBan.reason.orEmpty(), "remaining" to duration, "original.account" to (originalUsername ?: templates.value("unknown")))
        val card = card(if (isBanEvasion) GameTextKind.CONNECT_BAN_EVASION else GameTextKind.CONNECT_TEMP_BANNED, values)

        return PlayerConnectCheckResponse(
            allowed = false,
            banned = true,
            permanent = false,
            banEvasion = isBanEvasion,
            originalUser = if (isBanEvasion) originalUsername else null,
            reason = tempBan.reason,
            expiry = tempBan.endTimeStamp,
            duration = duration,
            message = card.plainText(),
            card = card,
        )
    }

    /** Time left until [endTime] in words („2 Tage, 3 Stunden“ / „2 days, 3 hours“), in the system language like the card. */
    private fun calculateDurationString(endTime: LocalDateTime): String = templates.durationLong(Duration.between(utcNow(), endTime))

    private companion object {
        const val DISCORD_PREFIX = "discord:"

        /** Warteschlangen-Platz ohne passende Rolle (niedriger = früher dran). */
        const val DEFAULT_QUEUE_PRIORITY = 500000
    }
}
