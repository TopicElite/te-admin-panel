package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.FiveMUserEvent
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.ActivityType
import de.topicelite.admin_panel.discord.enums.DiscordUserRoles
import de.topicelite.admin_panel.enums.FiveMUserEventType
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.models.ActivityFiveMItem
import de.topicelite.admin_panel.models.DiscordMemberDto
import de.topicelite.admin_panel.models.PlayerIds
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.dataimport.TxAdminAdminRepository
import de.topicelite.admin_panel.discord.enums.DiscordEventType
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.util.*

@Service
@Transactional
class UserService(
    private val userRepository: UserRepository,
    private val txAdminAdminRepository: TxAdminAdminRepository,
    private val discordUserService: DiscordUserService,
    private val eventPublisher: ApplicationEventPublisher,
    private val notificationService: NotificationService,
    private val discordBindingService: DiscordBindingService,
) {
    private val logger = LoggerFactory.getLogger(DiscordUserService::class.java)

    fun save(user: User): User {
        return userRepository.save(user)
    }

    fun delete(user: User) {
        userRepository.delete(user)
    }

    fun deleteById(id: Long) {
        userRepository.deleteById(id)
    }

    fun getAll(): Iterable<User> {
        return userRepository.findAll()
    }

    fun getAllWithRoles(): List<User> {
        return userRepository.findAllWithRoles()
    }

    fun getById(id: Long): User {
        return userRepository.findById(id).orElseThrow { UserNotFoundException() }
    }

    fun getByDiscordIdLong(discordId: DiscordId): User {
        return userRepository.findByDiscordIdLong(discordId.value)
            .orElseThrow { UserNotFoundException() }
    }

    fun getByDiscordIdLongWithRoles(discordId: DiscordId): User {
        return userRepository.findByDiscordIdLongWithRoles(discordId.value)
            .orElseThrow { UserNotFoundException() }
    }

    fun findByDiscordIdLongOptional(discordId: DiscordId): Optional<User> {
        return userRepository.findByDiscordIdLong(discordId.value)
    }

    fun findByDiscordIdLongWithRolesOptional(discordId: DiscordId): Optional<User> {
        return userRepository.findByDiscordIdLongWithRoles(discordId.value)
    }

    fun countByObservation(observation: Boolean): Long {
        return userRepository.countByObservation(observation)
    }

    fun countByObservationAnalyse(observationAnalyse: Boolean): Long {
        return userRepository.countByObservationAnalyse(observationAnalyse)
    }

    /**
     * Der Panel-Nutzer des Bots selbst (Ersteller automatischer Sanktionen und Importe); legt ihn beim ersten Mal an,
     * gekennzeichnet als Bot. Der einzige Bot, den das Panel selbst anlegt.
     */
    fun checkAndGetSelfUser(): User? {
        return try {
            val selfMember = discordUserService.getSelfMember() ?: return null
            getByDiscordIdLong(DiscordId(selfMember.idLong)).let { if (it.bot) it else save(it.apply { bot = true }) }
        } catch (e: UserNotFoundException) {
            val selfMember = discordUserService.getSelfMember() ?: return null
            save(newUserOf(selfMember, DiscordId(selfMember.idLong)))
        }
    }

    fun checkUserAndCreateByDiscordIdLong(discordId: DiscordId, userName: String? = null): User? {
        return try {
            val user = userRepository.findByDiscordIdLong(discordId.value)
                .orElseThrow { UserNotFoundException() }
            checkUserRoles(user)
        } catch (e: UserNotFoundException) {
            val member = discordUserService.getOrRetrieveDiscordUserByIdLong(discordId)
            return when {
                member == null && (userName == null || userName == "") -> null
                member == null -> save(User(userName!!, discordId.value, userName))
                else -> checkUserRoles(newUserOf(member, discordId), member.roles)
            }
        }
    }

    /**
     * Member sync: creates unknown members. Bots and Discord's system account are never created; a row from an
     * earlier run (or the panel's own bot) stays — it may author sanctions — and only gets the mark [User.bot].
     */
    fun initCheckUserByMemberDto(member: DiscordMemberDto) {
        if (member.bot) {
            userRepository.findByDiscordIdLong(member.idLong).orElse(null)
                ?.takeUnless { it.bot }?.let { save(it.apply { bot = true }) }
            return
        }
        if (!userRepository.existsByDiscordIdLong(member.idLong)) {
            checkUserRoles(newUserOf(member, DiscordId(member.idLong)), member.roles)
        }
    }

    private fun newUserOf(member: DiscordMemberDto, discordId: DiscordId) = User(
        member.effectiveName,
        discordId.value,
        member.userName,
        discordJoinDate = utcJoinDates(member.joinDate),
        bot = member.bot,
    )

    private fun utcJoinDates(joinDate: OffsetDateTime?): MutableSet<LocalDateTime> =
        joinDate?.let { mutableSetOf(it.atZoneSameInstant(SystemTime.UTC).toLocalDateTime()) } ?: mutableSetOf()

    fun getOrCreateUser(discordId: DiscordId, username: String): User {
        return userRepository.findByDiscordIdLong(discordId.value).orElseGet {
            val newUser = User(
                username = username,
                discordIdLong = discordId.value,
                discordTag = username
            )
            userRepository.save(newUser)
        }
    }

    fun getOrCreateAndUpdateUser(discordId: DiscordId, username: String, discordTag: String): User {
        val existingUser = userRepository.findByDiscordIdLong(discordId.value)

        return if (existingUser.isPresent) {
            existingUser.get()
        } else {
            val member = discordUserService.getOrRetrieveDiscordUserByIdLong(discordId)
            val newUser = User(
                username = username,
                discordIdLong = discordId.value,
                discordTag = discordTag,
                discordJoinDate = utcJoinDates(member?.joinDate),
            )
            userRepository.save(newUser)
        }
    }

    fun getDiscordAvatar(discordId: DiscordId): String {
        val member = discordUserService.getOrRetrieveDiscordUserByIdLong(discordId) ?: return ""
        return member.avatarUrl
    }

    /**
     * @param timestamp echter Zeitpunkt des Joins (bei nachgelieferten Ereignissen aus der
     *   Warteschlange von te_bridge in der Vergangenheit)
     * @param live `false` = nachgeliefert: kein SSE-Push, keine Beobachtungs-Meldung, und online
     *   gesetzt wird nur, wenn danach kein Leave mehr verbucht ist
     */
    fun saveAPIPlayerJoinInformations(ids: PlayerIds, timestamp: LocalDateTime = utcNow(), live: Boolean = true): Boolean {
        if (ids.discordId == "") return false
        val discordIdLong = ids.discordId?.removePrefix("discord:")?.toLong() ?: return false
        val discordId = DiscordId.orNull(discordIdLong) ?: return false
        val user = checkUserAndCreateByDiscordIdLong(discordId) ?: return false

        val fiveMUser = user.fiveMUser ?: FiveMUser(user).also { user.fiveMUser = it }
        recordJoin(fiveMUser, ids, timestamp)
        if (live || !leftAfter(fiveMUser, timestamp)) {
            fiveMUser.activeId = ids.id
            fiveMUser.activeName = ids.playerName
        }
        save(user)

        if (live) announceJoin(user, ids, timestamp)
        return true
    }

    private fun recordJoin(fiveMUser: FiveMUser, ids: PlayerIds, timestamp: LocalDateTime) {
        fiveMUser.apply {
            licenses1Ids.addIfPresent(ids.license1Id)
            licenses2Ids.addIfPresent(ids.license2Id)
            steamIds.addIfPresent(ids.steamId)
            liveIds.addIfPresent(ids.liveId)
            xblIds.addIfPresent(ids.xblId)
            fiveMIds.addIfPresent(ids.fiveMId)
            fivemUserNames.addIfPresent(ids.playerName)
            hardwareIds.addAll(ids.hardwareIds)
            events.add(
                FiveMUserEvent(
                    fiveMUser = fiveMUser,
                    eventType = FiveMUserEventType.JOIN,
                    timestamp = timestamp,
                    playerId = ids.id,
                    playerName = ids.playerName,
                )
            )
            firstJoin = firstJoin?.takeIf { !it.isAfter(timestamp) } ?: timestamp
            lastJoin = lastJoin?.takeIf { it.isAfter(timestamp) } ?: timestamp
        }
    }

    private fun MutableCollection<String>.addIfPresent(value: String?) {
        if (!value.isNullOrBlank()) add(value)
    }

    /**
     * Ein nachgeliefertes Join darf niemanden auf online setzen, für den danach schon ein Leave
     * verbucht ist (etwa vom Spielerlisten-Abgleich).
     */
    private fun leftAfter(fiveMUser: FiveMUser, timestamp: LocalDateTime): Boolean =
        fiveMUser.events.any { it.eventType == FiveMUserEventType.LEAVE && it.timestamp.isAfter(timestamp) }

    private fun announceJoin(user: User, ids: PlayerIds, timestamp: LocalDateTime) {
        eventPublisher.publishEvent(ActivityFiveMItem(
            type = ActivityType.FIVEM_EVENT_JOIN,
            timeStamp = timestamp,
            playerId = ids.id,
            playerName = ids.playerName,
            affectedUserDiscordId = user.discordIdLong,
            affectedUserName = user.username
        ))

        try {
            if (user.observation)
                notificationService.sendObservationPlayerJoin(user)
            if (user.observationAnalyse)
                notificationService.sendObservationPlayerJoin(user, true)
        }catch (_: Exception) {}
    }

    fun addJoinDate(discordId: DiscordId, joinDate: LocalDateTime) {
        val user = userRepository.findByDiscordIdLong(discordId.value).orElse(null) ?: return
        user.discordJoinDate.add(joinDate)
        userRepository.save(user)
    }

    fun addLeaveDate(discordId: DiscordId, leaveDate: LocalDateTime) {
        val user = userRepository.findByDiscordIdLong(discordId.value).orElse(null) ?: return
        user.discordLeaveDate.add(leaveDate)
        userRepository.save(user)
    }

    /**
     * Autor eines txAdmin-Banns oder einer Verwarnung: txAdmin nennt nur den Admin-Namen. Die Zuordnung
     * Name → Discord-ID stammt aus `admins.json` ([TxAdminAdminRepository]); unbekannte Namen geben `null`.
     */
    fun getUserByTxAdminUserName(username: String?): User? {
        val discordId = username?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { txAdminAdminRepository.findByNameIgnoreCase(it)?.discordId } ?: return null
        return DiscordId.orNull(discordId)?.let { checkUserAndCreateByDiscordIdLong(it) }
    }

    fun checkUserRoles(user: User): User {
        val member =
            DiscordId.orNull(user.discordIdLong)?.let(discordUserService::getOrRetrieveDiscordUserByIdLong) ?: return user
        return checkUserRoles(user, member.roles)
    }

    fun checkUserRoles(user: User, roleIds: List<Long>): User {
        user.userRoles = discordBindingService.userRolesOf(roleIds)
        return save(user)
    }

    /** Reads the mirrored player roles again, e.g. after a role binding changed; unknown members are ignored. */
    fun refreshUserRoles(member: DiscordMemberDto) {
        if (member.bot) return
        val user = userRepository.findByDiscordIdLong(member.idLong).orElse(null) ?: return
        if (user.userRoles != discordBindingService.userRolesOf(member.roles)) checkUserRoles(user, member.roles)
    }

    fun updateUserRoles(
        discordUserId: DiscordId,
        discordUserName: String,
        discordUserTag: String,
        discordRoleIdLong: Long,
        eventType: DiscordEventType
    ) {
        val user = checkUserAndCreateByDiscordIdLong(discordUserId, discordUserName) ?: return
        val discordUserRole = discordBindingService.userRoleFor(discordRoleIdLong) ?: return

        when (eventType) {
            DiscordEventType.ADDED -> user.userRoles.add(discordUserRole)
            DiscordEventType.REMOVED -> user.userRoles.remove(discordUserRole)
            else -> {}
        }

        user.username = discordUserName
        user.discordTag = discordUserTag

        save(user)
    }

    fun updateUserMemberShip(
        discordUserId: DiscordId,
        discordUserName: String,
        discordUserTag: String,
        eventType: DiscordEventType
    ): User? {
        val user = checkUserAndCreateByDiscordIdLong(discordUserId, discordUserName)
        if (user == null) {
            logger.warn(
                "updateUserMemberShip: user could not be found or created — discordId={}, name='{}', eventType={}",
                discordUserId.value, discordUserName, eventType
            )
            return null
        }
        when (eventType) {
            DiscordEventType.JOINED -> user.discordJoinDate.add(utcNow())
            DiscordEventType.LEFT -> user.discordLeaveDate.add(utcNow())
            else -> {}
        }

        user.username = discordUserName
        user.discordTag = discordUserTag

        return save(user)
    }

    fun updateUserName(discordUserId: DiscordId, discordUserName: String, discordUserTag: String) {
        val user = checkUserAndCreateByDiscordIdLong(discordUserId, discordUserName) ?: return

        user.username = discordUserName
        user.discordTag = discordUserTag

        save(user)
    }

    fun getUserByDiscordIdLong(discordId: DiscordId): User? {
        return userRepository.findByDiscordIdLong(discordId.value).orElse(null)
    }

    fun isUserOnDiscord(user: User): Boolean {
        return DiscordId.orNull(user.discordIdLong)?.let(discordUserService::getOrRetrieveDiscordUserByIdLong) != null
    }

    fun isUserWhitelisted(user: User): Boolean {
        return user.userRoles.contains(DiscordUserRoles.WHITELISTED)
    }
}
