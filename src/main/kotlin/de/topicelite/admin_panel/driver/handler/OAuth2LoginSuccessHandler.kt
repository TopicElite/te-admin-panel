package de.topicelite.admin_panel.driver.handler

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.onboarding.SetupGuide
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.setup.SettingsClientRegistrationRepository
import de.topicelite.admin_panel.setup.SetupService
import de.topicelite.admin_panel.setup.SetupService.ProbeResult
import de.topicelite.admin_panel.sso.LinkResult
import de.topicelite.admin_panel.sso.LoginError
import de.topicelite.admin_panel.sso.PendingLink
import de.topicelite.admin_panel.sso.ProviderLogin
import de.topicelite.admin_panel.sso.RegistrationId
import de.topicelite.admin_panel.sso.SsoContext
import de.topicelite.admin_panel.sso.SsoLoginService
import de.topicelite.admin_panel.sso.TeamSource
import de.topicelite.admin_panel.utils.LocalRedirect
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.security.core.Authentication
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.authentication.AuthenticationSuccessHandler
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.security.web.savedrequest.RequestCache
import org.springframework.stereotype.Component
import de.topicelite.admin_panel.settings.AuditActor

/**
 * After every login: Discord or a further provider ([SsoLoginService], `docs/login-providers.md`).
 *
 * - **Discord:** probe login of the setup ([SetupService.onProbeLogin]), a waiting [PendingLink] is linked,
 *   then the normal checks.
 * - **Further provider:** a linked identity logs in as its Discord ID (the authentication is replaced by
 *   one whose `id` is that Discord ID, so the rest of the panel sees a Discord login); an unlinked one
 *   waits in the session and goes to `/login/link`, where Discord confirms the account once.
 *
 * Owners (`panel.owners`) need neither guild membership nor team role and cannot be blocked
 * (`docs/owner-and-permissions.md`). While the Discord bot is not connected ([DiscordGateway]) the team
 * role cannot be checked: then only owners and admins get in, and members of a provider's team group
 * ([TeamSource.SSO_GROUP]). An owner without a page in mind lands on the setup guide while nothing is set
 * up ([SetupGuide.landingPageAfterLogin]); the start page (`/`, `/dashboard`) remembered before the login is no
 * page in mind — opening the panel's address is how everyone starts (DOK-005).
 */
@Component
class OAuth2LoginSuccessHandler(
    private val userService: UserService,
    private val webUserService: WebUserService,
    private val mainConfig: MainConfig,
    private val requestCache: RequestCache,
    private val discordUserService: DiscordUserService,
    private val panelOwners: PanelOwners,
    private val setupService: SetupService,
    private val discordGateway: DiscordGateway,
    /** Lazy: the security configuration builds this handler before the services the guide reads. */
    private val setupGuide: ObjectProvider<SetupGuide>,
    private val ssoLogin: SsoLoginService,
) : AuthenticationSuccessHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    /** Name and avatar from a Discord login; `null` for a login through another provider. */
    private data class DiscordProfile(val username: String, val discordTag: String, val avatar: String)

    override fun onAuthenticationSuccess(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authentication: Authentication
    ) {
        if (authentication !is OAuth2AuthenticationToken) {
            log.warn("Discord login rejected: unexpected authentication type {}", authentication.javaClass.simpleName)
            response.sendRedirect("/login?error=true")
            return
        }
        if (authentication.authorizedClientRegistrationId == SettingsClientRegistrationRepository.DISCORD) {
            discordLogin(request, response, authentication)
        } else {
            providerLogin(request, response, authentication)
        }
    }

    private fun discordLogin(request: HttpServletRequest, response: HttpServletResponse, authentication: OAuth2AuthenticationToken) {
        val attributes = authentication.principal.attributes
        val discordIdString = attributes["id"] as? String
        val username = attributes["global_name"] as? String
            ?: attributes["username"] as? String
            ?: "Unknown"
        val discriminator = attributes["discriminator"] as? String ?: "0"
        val discordTag = if (discriminator == "0") username else "$username#$discriminator"
        val avatar = attributes["avatar"] as? String?: ""

        if (discordIdString == null) {
            log.warn("Discord login rejected: no ID in the user info (attributes: {})", attributes.keys)
            response.sendRedirect("/login?error=true")
            return
        }

        val discordId = discordIdString.toLongOrNull()?.let(DiscordId::orNull)
        if (discordId == null) {
            log.warn("Discord login rejected: the ID in the user info is not a number or not an account id")
            response.sendRedirect("/login?error=true")
            return
        }

        admit(request, response, discordId, DiscordProfile(username, discordTag, avatar), null)
    }

    private fun providerLogin(request: HttpServletRequest, response: HttpServletResponse, authentication: OAuth2AuthenticationToken) {
        val attributes: Map<String, Any?> = authentication.principal.attributes
        val result = RegistrationId.orNull(authentication.authorizedClientRegistrationId)
            ?.let { ssoLogin.onProviderLogin(it, attributes) }
            ?: ProviderLogin.Rejected(LoginError.PROVIDER)
        when (result) {
            is ProviderLogin.Rejected -> rejectToLogin(request, response, result.error)
            is ProviderLogin.LinkRequired -> {
                // Not logged in until Discord confirmed the account
                forgetAuthentication(request)
                PendingLink.store(request.getSession(true), result.pending)
                response.sendRedirect(LINK_PAGE)
            }
            is ProviderLogin.Known -> admit(request, response, result.discordId, null, result.context)
        }
    }

    /** The checks every login passes, with the Discord ID known. */
    private fun admit(
        request: HttpServletRequest,
        response: HttpServletResponse,
        discordId: DiscordId,
        discord: DiscordProfile?,
        providerContext: SsoContext?,
    ) {
        if (backToSetup(request, response, discordId)) return
        val linked = completePendingLink(request, response, discordId, discord) ?: return
        val context = linked.context ?: providerContext

        val owner = panelOwners.isOwner(discordId)
        val botReady = discordGateway.isReady()
        val teamFromProvider = context?.teamSource == TeamSource.SSO_GROUP
        if (!owner && !teamFromProvider && botReady && discordUserService.getOrRetrieveDiscordUserByIdLong(discordId) == null) {
            logoutAndRedirectNoAccess(request, response)
            return
        }

        val user = linked.user ?: loadUser(discordId, discord)
        if (user == null) {
            logoutAndRedirectNoAccess(request, response)
            return
        }
        if (discord == null && context != null) replaceAuthentication(request, response, user, context.registrationId)

        val webUser = updateWebUser(user, discord, context)
        if (webUser.blocked && !owner) {
            logoutAndRedirectNoAccess(request, response)
            return
        }
        if (mayEnter(webUser, teamFromProvider, botReady, context)) redirectToRequestedPage(request, response, webUser)
        else logoutAndRedirectNoAccess(request, response)
    }

    /** Probe login of the setup: not logged in, back to the setup, which keeps its session. */
    private fun backToSetup(request: HttpServletRequest, response: HttpServletResponse, discordId: DiscordId): Boolean =
        when (setupService.onProbeLogin(request.getSession(false), discordId.value)) {
            ProbeResult.ADOPTION_OFFERED, ProbeResult.REJECTED -> {
                forgetAuthentication(request)
                response.sendRedirect("/setup")
                true
            }
            ProbeResult.COMPLETED, ProbeResult.NOT_SETUP -> false
        }

    /** Result of [completePendingLink]: the linked user and the provider's context, both empty without a link. */
    private class LinkOutcome(val user: User?, val context: SsoContext?)

    /** A Discord login confirms a waiting [PendingLink]; `null` = rejected, the response is already sent. */
    private fun completePendingLink(
        request: HttpServletRequest,
        response: HttpServletResponse,
        discordId: DiscordId,
        discord: DiscordProfile?,
    ): LinkOutcome? {
        val pending = if (discord != null) PendingLink.of(request.getSession(false)) else null
        if (discord == null || pending == null) return LinkOutcome(null, null)
        PendingLink.clear(request.getSession(false))
        val linkedUser = userService.getOrCreateAndUpdateUser(discordId, discord.username, discord.discordTag)
        return when (val linked = ssoLogin.completeLink(pending, linkedUser, actor(linkedUser))) {
            is LinkResult.Rejected -> {
                rejectToLogin(request, response, linked.error)
                null
            }
            is LinkResult.Linked -> LinkOutcome(linkedUser, linked.context)
        }
    }

    private fun loadUser(discordId: DiscordId, discord: DiscordProfile?): User? =
        if (discord != null) userService.getOrCreateAndUpdateUser(discordId, discord.username, discord.discordTag)
        else userService.findByDiscordIdLongOptional(discordId).orElse(null)

    /** Loads or creates the web user, takes the Discord avatar and the provider's groups, saves. */
    private fun updateWebUser(user: User, discord: DiscordProfile?, context: SsoContext?): WebUser {
        val webUser = webUserService.checkAndGetWebUserByUser(user)
        if (discord != null && discord.avatar != "") {
            webUser.discordAvatarUrl = "$DISCORD_AVATARS/${user.discordIdLong}/${discord.avatar}.png"
        }
        context?.let { ssoLogin.applyTo(it, webUser) }
        webUserService.save(webUser)
        return webUser
    }

    /**
     * Without the bot the stored `webUserActive` may be stale (role removed meanwhile): admins only.
     * A provider whose team is its group decides by the group of this very login.
     */
    private fun mayEnter(webUser: WebUser, teamFromProvider: Boolean, botReady: Boolean, context: SsoContext?): Boolean = when {
        teamFromProvider -> webUser.administrator || context!!.inTeamGroup
        botReady -> webUser.webUserActive || webUser.administrator
        else -> webUser.administrator
    }

    /**
     * The originally requested page from the [RequestCache] — only its path and query: the saved address
     * is absolute and its host comes from the request's Host header. Otherwise the setup guide or the dashboard;
     * a remembered start page counts as none ([isStartPage]).
     */
    private fun redirectToRequestedPage(request: HttpServletRequest, response: HttpServletResponse, webUser: WebUser) {
        val savedRequest = requestCache.getRequest(request, response)
        val targetUrl = LocalRedirect.pathOf(savedRequest?.redirectUrl)?.takeUnless { isStartPage(it) }
            ?: setupGuide.getObject().landingPageAfterLogin(webUser) ?: "/dashboard"
        requestCache.removeRequest(request, response)
        response.sendRedirect(targetUrl)
    }

    /**
     * From here on the session holds a Discord-shaped login: `id` is the Discord ID, as every page reads it
     * (`DiscordOAuth2Service.getWebUser`), and the principal name, by which sessions are ended.
     */
    private fun replaceAuthentication(request: HttpServletRequest, response: HttpServletResponse, user: User, provider: RegistrationId) {
        val registrationId = provider.value // plain text in the session: Spring Security reads it back as such
        val principal = DefaultOAuth2User(
            listOf(SimpleGrantedAuthority(AUTHORITY)),
            mapOf("id" to user.discordIdLong.toString(), "username" to user.username, LOGIN_PROVIDER_ATTRIBUTE to registrationId),
            "id",
        )
        val context = SecurityContextHolder.createEmptyContext()
        context.authentication = OAuth2AuthenticationToken(principal, principal.authorities, registrationId)
        SecurityContextHolder.setContext(context)
        HttpSessionSecurityContextRepository().saveContext(context, request, response)
    }

    private fun rejectToLogin(request: HttpServletRequest, response: HttpServletResponse, error: LoginError) {
        SecurityContextHolder.clearContext()
        request.getSession(false)?.invalidate()
        response.sendRedirect("/login?error=${error.code}")
    }

    private fun logoutAndRedirectNoAccess(request: HttpServletRequest, response: HttpServletResponse) {
        SecurityContextHolder.clearContext()
        request.session.invalidate()
        response.sendRedirect("/no-access")
    }

    private fun forgetAuthentication(request: HttpServletRequest) {
        SecurityContextHolder.clearContext()
        request.getSession(false)?.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)
    }

    private fun actor(user: User): String = AuditActor.of(user)

    companion object {
        /**
         * `/` or `/dashboard`, with no query or only the `continue` marker Spring Security adds to a saved request.
         * Whoever opens the panel's address lands there; it says nothing about a page the person wants.
         */
        fun isStartPage(path: String): Boolean {
            val (route, query) = path.split('?', limit = 2).let { it[0] to it.getOrNull(1) }
            return route in START_PAGES && (query == null || query == "continue")
        }

        private val START_PAGES = setOf("/", "/dashboard")

        /** Page that asks for the Discord login after the first login through a further provider. */
        const val LINK_PAGE = "/login/link"

        /** Attribute of a replaced login: which provider the person used. */
        const val LOGIN_PROVIDER_ATTRIBUTE = "login_provider"
        private const val AUTHORITY = "OAUTH2_USER"
        private const val DISCORD_AVATARS = "https://cdn.discordapp.com/avatars"
    }
}
