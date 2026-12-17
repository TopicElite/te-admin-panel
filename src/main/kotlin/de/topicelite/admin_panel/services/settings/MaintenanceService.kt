package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.discord.templates.GameTextKind
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.entities.ConfigMaintenance
import de.topicelite.admin_panel.entities.ConfigMaintenanceBypassRole
import de.topicelite.admin_panel.entities.ConfigMaintenanceBypassUser
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.models.DiscordMemberDto
import de.topicelite.admin_panel.repositories.ConfigMaintenanceBypassRoleRepository
import de.topicelite.admin_panel.repositories.ConfigMaintenanceBypassUserRepository
import de.topicelite.admin_panel.repositories.ConfigMaintenanceRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import net.dv8tion.jda.api.entities.Guild
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Maintenance mode: state, exemptions (Discord roles and single users), sync with the FiveM server. */
@Service
@Transactional
class MaintenanceService(
    private val repository: ConfigMaintenanceRepository,
    private val bypassRoleRepository: ConfigMaintenanceBypassRoleRepository,
    private val bypassUserRepository: ConfigMaintenanceBypassUserRepository,
    private val fiveMApiService: FiveMApiService,
    private val notificationService: NotificationService,
    private val userRepository: UserRepository,
    private val discordGateway: DiscordGateway,
    private val templates: DiscordTemplateService,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = LoggerFactory.getLogger(MaintenanceService::class.java)

    fun findOrCreate(): ConfigMaintenance = repository.findFirst() ?: repository.save(ConfigMaintenance())

    @Transactional(readOnly = true)
    fun isActive(): Boolean = repository.findFirst()?.active ?: false

    fun getBypassRoles(): List<ConfigMaintenanceBypassRole> = bypassRoleRepository.findAllByOrderByLabelAsc()

    fun getBypassUsers(): List<ConfigMaintenanceBypassUser> = bypassUserRepository.findAllWithUser()

    fun saveTexts(title: String, message: String): ConfigMaintenance {
        val config = findOrCreate()
        config.title = title.trim().ifBlank { DEFAULT_TITLE }
        config.message = message.trim()
        val saved = repository.save(config)
        if (saved.active) pushToFiveM(saved)
        return saved
    }

    fun setActive(active: Boolean, webUser: WebUser?): ConfigMaintenance {
        val config = findOrCreate()
        config.active = active
        config.activatedAt = if (active) utcNow() else null
        config.activatedBy = if (active) webUser else null
        val saved = repository.save(config)

        logger.info("Maintenance mode {} by {}", if (active) "ENABLED" else "disabled", webUser?.user?.username ?: "System")
        pushToFiveM(saved)
        notificationService.sendMaintenanceNotification(active, webUser, saved.message)
        return saved
    }

    /** The FiveM server fetches the list of players to kick itself via [resolveKickCandidates]. */
    fun kickNonBypassedPlayers(): Boolean {
        val config = findOrCreate()
        val reason = templates.gameText(GameTextKind.KICK_MAINTENANCE, mapOf("maintenance.title" to config.title, "maintenance.message" to config.message))
        return fiveMApiService.postMaintenanceKick(reason)
    }

    private fun pushToFiveM(config: ConfigMaintenance) {
        val ok = fiveMApiService.postMaintenanceState(config.active, config.title, config.message)
        if (!ok) logger.warn("Could not push maintenance state to the FiveM server (server offline?)")
    }

    /** May the player connect despite maintenance? [member] is already loaded, so no further JDA call. */
    @Transactional(readOnly = true)
    fun isBypassed(member: DiscordMemberDto?, user: User?): Boolean {
        val userId = user?.id
        if (userId != null && bypassUserRepository.existsByUserId(userId)) return true

        val roleIds = member?.roles ?: return false
        if (roleIds.isEmpty()) return false
        return bypassRoleRepository.findAll().any { roleIds.contains(it.discordRoleId) }
    }

    /** Online players without an exemption, i.e. those the kick removes. JDA resolves roles in one batch. */
    @Transactional(readOnly = true)
    fun resolveKickCandidates(discordIds: List<Long>): List<Long> {
        if (discordIds.isEmpty()) return emptyList()

        val bypassRoleIds = bypassRoleRepository.findAll().map { it.discordRoleId }.toSet()
        val bypassDiscordIds = bypassUserRepository.findAllWithUser()
            .mapNotNull { it.user?.discordIdLong }
            .toSet()
        val rolesByMember = if (bypassRoleIds.isEmpty()) emptyMap() else rolesOf(discordIds)

        return discordIds.filter { id ->
            if (bypassDiscordIds.contains(id)) return@filter false
            val roles = rolesByMember[id] ?: return@filter true
            roles.none { bypassRoleIds.contains(it) }
        }
    }

    private fun rolesOf(discordIds: List<Long>): Map<Long, List<Long>> =
        try {
            guild.retrieveMembersByIds(discordIds).get()
                .associate { it.idLong to it.roles.map { role -> role.idLong } }
        } catch (e: Exception) {
            logger.warn("Could not load Discord members for kick filter: ${e.message}")
            emptyMap()
        }

    fun addBypassRole(discordRoleId: Long, label: String): Boolean {
        if (bypassRoleRepository.existsByDiscordRoleId(discordRoleId)) return false
        bypassRoleRepository.save(ConfigMaintenanceBypassRole(discordRoleId = discordRoleId, label = label.trim()))
        return true
    }

    fun removeBypassRole(id: Long) = bypassRoleRepository.deleteById(id)

    fun addBypassUser(userId: Long, note: String): Boolean {
        if (bypassUserRepository.existsByUserId(userId)) return false
        val user = userRepository.findById(userId).orElse(null) ?: return false
        bypassUserRepository.save(ConfigMaintenanceBypassUser(user = user, note = note.trim()))
        return true
    }

    @Transactional(readOnly = true)
    fun searchUsers(search: String): List<User> {
        val term = search.trim()
        if (term.length < MIN_SEARCH_LENGTH) return emptyList()
        return userRepository.searchUsersByNameOrDiscord(term, PageRequest.of(0, MAX_SEARCH_RESULTS))
    }

    fun removeBypassUser(id: Long) = bypassUserRepository.deleteById(id)

    private companion object {
        const val DEFAULT_TITLE = "Server-Wartung"
        const val MIN_SEARCH_LENGTH = 2
        const val MAX_SEARCH_RESULTS = 20
    }
}
