package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.services.database.UserService
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdateNicknameEvent
import net.dv8tion.jda.api.events.user.update.UserUpdateGlobalNameEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * Haelt `User.username` mit dem Discord-Anzeigenamen synchron.
 *
 * Massgeblich ist immer der **effektive** Name (Server-Nickname, sonst globaler Name) --
 * genau das, was auch `RoleUpdateListener`/`MembershipListener` schreiben. Sonst wuerde
 * z.B. eine Aenderung des globalen Namens ein gesetztes "TE | ..." wieder ueberschreiben.
 */
@BelongsToModule("users")
@Component
class NameUpdateListener(
    private val userService: UserService,
    private val discordUserService: DiscordUserService,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(NameUpdateListener::class.java)

    /** Server-Nickname geaendert (z.B. "TE | Name" gesetzt oder entfernt). */
    override fun onGuildMemberUpdateNickname(event: GuildMemberUpdateNicknameEvent) {
        val member = event.member
        logger.info(
            "Nickname update: userId={}, old='{}', new='{}'",
            member.idLong, event.oldNickname, member.effectiveName
        )
        applyName(member.discordId, member.effectiveName, member.user.name)
    }

    /** Globaler Discord-Name geaendert -- greift nur durch, wenn kein Nickname gesetzt ist. */
    override fun onUserUpdateGlobalName(event: UserUpdateGlobalNameEvent) {
        val user = event.user
        // Effektiven Namen aus der Guild holen: hat der User einen Nickname, bleibt dieser
        // massgeblich und der neue globale Name darf ihn nicht verdraengen.
        val effectiveName = discordUserService.getOrRetrieveDiscordUserByIdLong(user.discordId)?.effectiveName
            ?: event.newGlobalName
            ?: user.name
        logger.info("Name update: userId={}, effective='{}'", user.idLong, effectiveName)
        applyName(user.discordId, effectiveName, user.name)
    }

    private fun applyName(discordId: DiscordId, effectiveName: String, userName: String) {
        try {
            userService.updateUserName(discordId, effectiveName, userName)
        } catch (e: Exception) {
            logger.error("Error in updateUserName for userId={}: {}", discordId.value, e.message, e)
        }
    }
}
