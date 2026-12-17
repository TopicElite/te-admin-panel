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
 * Keeps `User.username` in sync with the Discord display name.
 *
 * The **effective** name (guild nickname, else global name) always wins, the same that
 * `RoleUpdateListener`/`MembershipListener` write. Otherwise a change of the global name would
 * overwrite a set nickname such as "TE | ...".
 */
@BelongsToModule("users")
@Component
class NameUpdateListener(
    private val userService: UserService,
    private val discordUserService: DiscordUserService,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(NameUpdateListener::class.java)

    /** Guild nickname changed (e.g. "TE | Name" set or removed). */
    override fun onGuildMemberUpdateNickname(event: GuildMemberUpdateNicknameEvent) {
        val member = event.member
        logger.info(
            "Nickname update: userId={}, old='{}', new='{}'",
            member.idLong, event.oldNickname, member.effectiveName
        )
        applyName(member.discordId, member.effectiveName, member.user.name)
    }

    /** Global Discord name changed; only applies when no nickname is set. */
    override fun onUserUpdateGlobalName(event: UserUpdateGlobalNameEvent) {
        val user = event.user
        // Read the effective name from the guild: a nickname stays authoritative and the new global
        // name must not replace it.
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
