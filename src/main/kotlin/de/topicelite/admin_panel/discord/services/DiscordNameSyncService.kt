package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.services.database.UserService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Naechtlicher Abgleich der gespeicherten Anzeigenamen mit Discord.
 *
 * Der `NameUpdateListener` deckt nur Aenderungen ab, die der Bot live mitbekommt --
 * Umbenennungen waehrend eines Neustarts oder Ausfalls zieht dieser Job nach.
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

        // User einmal laden und mappen, statt pro Member eine Query abzusetzen.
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
