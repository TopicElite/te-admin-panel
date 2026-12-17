package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.models.DiscordMemberDto
import de.topicelite.admin_panel.models.toDto
import net.dv8tion.jda.api.entities.Guild
import org.springframework.stereotype.Service

@Service
class DiscordUserService(
    private val discordGateway: DiscordGateway
) {
    /** `null` while the bot is not connected: lookups then find nobody. */
    private val guild: Guild? get() = discordGateway.guild()

    fun getOrRetrieveDiscordUserByIdLong(discordId: DiscordId): DiscordMemberDto? {
        return try {
            (guild ?: return null).retrieveMemberById(discordId.value).complete()?.toDto()
        } catch (e: Exception) {
            null
        }
    }

    fun getSelfMember(): DiscordMemberDto? {
        return guild?.selfMember?.toDto()
    }

    /**
     * All guild members (for the nightly name sync).
     *
     * `loadMembers()` returns the cache once it is complete; with
     * `MemberCachePolicy.ALL` + `GUILD_MEMBERS` intent that is the normal case.
     */
    fun getAllMembers(): List<DiscordMemberDto> {
        return try {
            (guild ?: return emptyList()).loadMembers().get().map { it.toDto() }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
