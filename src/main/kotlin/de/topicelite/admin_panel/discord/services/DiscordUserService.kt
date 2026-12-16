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
     * Alle Guild-Member (fuer den naechtlichen Namens-Abgleich).
     *
     * `loadMembers()` liefert den Cache, sobald dieser vollstaendig ist -- mit
     * `MemberCachePolicy.ALL` + `GUILD_MEMBERS`-Intent ist das der Normalfall.
     */
    fun getAllMembers(): List<DiscordMemberDto> {
        return try {
            (guild ?: return emptyList()).loadMembers().get().map { it.toDto() }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
