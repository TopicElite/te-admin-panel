package de.topicelite.admin_panel.services.login

import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.exceptions.IcOnlyAccessException
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient

@Service
class DiscordOAuth2Service(
    private val authorizedClientService: OAuth2AuthorizedClientService,
    private val webUserService: WebUserService,
    private val userService: UserService,
) {
    private val discordApiBase = "https://discord.com/api/v10"

    fun getUserGuilds(authentication: OAuth2AuthenticationToken): List<DiscordGuild> {
        val client = authorizedClientService.loadAuthorizedClient<OAuth2AuthorizedClient>(
            authentication.authorizedClientRegistrationId,
            authentication.name
        )

        val accessToken = client?.accessToken?.tokenValue ?: return emptyList()

        val restClient = RestClient.create()

        return try {
            val response = restClient.get()
                .uri("$discordApiBase/users/@me/guilds")
                .header("Authorization", "Bearer $accessToken")
                .retrieve()
                .body(Array<DiscordGuild>::class.java)

            response?.toList() ?: emptyList()
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun getDiscordUser(authentication: OAuth2AuthenticationToken): DiscordUser {
        val attributes = authentication.principal.attributes
        return DiscordUser(
            id = attributes["id"] as? String ?: "",
            username = attributes["username"] as? String ?: "Unknown",
            discriminator = attributes["discriminator"] as? String ?: "0",
            avatar = attributes["avatar"] as? String,
            globalName = attributes["global_name"] as? String,
        )
    }

    fun getWebUser(authentication: OAuth2AuthenticationToken): WebUser {
        val attributes = authentication.principal.attributes
        val id = attributes["id"] as? String ?: return WebUser()
        val user = userService.getByDiscordIdLong(DiscordId.orNull(id.toLong()) ?: throw UserNotFoundException())
        // Nur laden, kein Discord-API-Call und kein DB-Write pro Request.
        // checkPermissionsByWebUser läuft einmalig beim Login im OAuth2LoginSuccessHandler.
        val webUser = webUserService.getByUser(user)
        if (webUser.icOnly) throw IcOnlyAccessException()
        return applyGroupPermissions(webUser)
    }

    fun getWebUser(authentication: Authentication): WebUser {
        return when (authentication) {
            is OAuth2AuthenticationToken -> getWebUser(authentication)
            else -> throw IllegalStateException("Unsupported authentication type: ${authentication::class.simpleName}")
        }
    }

    /**
     * Kopie des WebUsers mit effektiven Rechten (`WebUser.effectivePermissions()`). Das geladene Entity
     * bleibt unangetastet: in @Transactional-Controllern ist es managed, aufgeblasene Rechte daran schrieb
     * Hibernate beim Commit dauerhaft nach web_user_permissions. Kopie NIE speichern (save() merged per Cascade).
     * Eigenes Set für discordRoles, damit die Kopie nicht das PersistentSet des Entities teilt.
     */
    private fun applyGroupPermissions(webUser: WebUser): WebUser =
        webUser.copy(discordRoles = webUser.discordRoles.toMutableSet(), permissions = webUser.effectivePermissions())
}

data class DiscordGuild(
    val id: String = "",
    val name: String = "",
    val icon: String? = null,
    val owner: Boolean = false,
    val permissions: String? = null
) {
    fun getIconUrl(): String? {
        return icon?.let { "https://cdn.discordapp.com/icons/$id/$it.png" }
    }
}

data class DiscordUser(
    val id: String,
    val username: String,
    val discriminator: String,
    val avatar: String?,
    val globalName: String?,
) {
    fun getAvatarUrl(): String {
        return avatar?.let {
            "https://cdn.discordapp.com/avatars/$id/$it.png"
        } ?: "https://cdn.discordapp.com/embed/avatars/${(id.toLongOrNull() ?: 0) % 5}.png"
    }

    fun getDisplayName(): String {
        return globalName ?: username
    }
}
