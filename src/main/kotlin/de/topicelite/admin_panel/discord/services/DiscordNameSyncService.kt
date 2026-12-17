package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.services.database.UserService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Nightly sync of the stored display names with Discord.
 *
 * `NameUpdateListener` only covers changes the bot sees live; this job catches renames that
 * happened during a restart or outage.
 */
@BelongsToModule("users")
@Service
class DiscordNameSyncService(
    private val discordUserService: DiscordUserService,
    private val userService: UserService,
) {
    private val logger = LoggerFactory.getLogger(DiscordNameSyncService::class.java)

    @Scheduled(cron = "0 30 4 * * *")
    @Transactional
    fun syncAllNames() {
        val members = discordUserService.getAllMembers()
        if (members.isEmpty()) {
            logger.warn("[NameSync] No guild members loaded - sync skipped")
            return
        }

        // Load and map users once instead of one query per member.
        val usersByDiscordId = userService.getAll().associateBy { it.discordIdLong }

        var updated = 0
        members.forEach { member ->
            val user = usersByDiscordId[member.idLong] ?: return@forEach
            if (user.username == member.effectiveName && user.discordTag == member.userName) return@forEach

            logger.info(
                "[NameSync] userId={}: '{}' -> '{}'",
                member.idLong, user.username, member.effectiveName
            )
            user.username = member.effectiveName
            user.discordTag = member.userName
            userService.save(user)
            updated++
        }

        logger.info("[NameSync] {} of {} guild members updated", updated, members.size)
    }
}
