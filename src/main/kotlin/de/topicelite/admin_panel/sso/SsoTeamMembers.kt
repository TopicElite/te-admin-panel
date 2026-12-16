package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.discord.DiscordId
import org.springframework.stereotype.Component

/**
 * Team members that come from a provider group ([TeamSource.SSO_GROUP]): their identity was in the team
 * group at the last login through an enabled provider. The Discord team sync adds them to the Discord
 * team, so it neither deactivates nor blocks them (`WebUserService`). Known only from logins: someone
 * removed from the group loses the team status at the next login through the provider.
 */
@Component
class SsoTeamMembers(
    private val providers: LoginProviderRepository,
    private val identities: UserLoginIdentityRepository,
) {
    fun discordIds(): Set<Long> {
        val teamProviders = providers.findAll().filter { it.enabled && it.teamSource == TeamSource.SSO_GROUP }.map { it.registrationId }
        if (teamProviders.isEmpty()) return emptySet()
        return identities.findAllByProviderInAndTeamMemberTrue(teamProviders).map { it.user.discordIdLong }.toSet()
    }

    fun contains(discordId: DiscordId): Boolean = discordId.value in discordIds()
}
