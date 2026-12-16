package de.topicelite.admin_panel.sso

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.driver.handler.OAuth2LoginSuccessHandler
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.onboarding.SetupGuide
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.setup.SetupService
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.ObjectProvider
import org.springframework.mock.env.MockEnvironment
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.security.web.savedrequest.RequestCache
import java.util.Optional
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** The login handler with a further provider: link first, then log in as the Discord ID. */
class SsoLoginHandlerTest {

    private val userService: UserService = mock(UserService::class.java)
    private val webUserService: WebUserService = mock(WebUserService::class.java)
    private val setupService: SetupService = mock(SetupService::class.java)
    private val gateway: DiscordGateway = mock(DiscordGateway::class.java)
    private val discordUsers: DiscordUserService = mock(DiscordUserService::class.java)
    private val ssoLogin: SsoLoginService = mock(SsoLoginService::class.java)
    private val guide: SetupGuide = mock(SetupGuide::class.java)

    private val alice = User(username = "Alice", discordIdLong = ALICE, id = 1)
    private val webUser = WebUser(user = alice)

    private val handler = run {
        @Suppress("UNCHECKED_CAST")
        val guideProvider = mock(ObjectProvider::class.java) as ObjectProvider<SetupGuide>
        `when`(guideProvider.getObject()).thenReturn(guide)
        val owners = PanelOwners(MockEnvironment().withProperty(PanelOwners.PROPERTY, "$OWNER"))
        PanelOwners.install(owners)
        `when`(setupService.onProbeLogin(null, ALICE)).thenReturn(SetupService.ProbeResult.NOT_SETUP)
        `when`(userService.findByDiscordIdLongOptional(DiscordId(ALICE))).thenReturn(Optional.of(alice))
        `when`(userService.getOrCreateAndUpdateUser(DiscordId(ALICE), "Alice", "Alice")).thenReturn(alice)
        `when`(webUserService.checkAndGetWebUserByUser(alice)).thenReturn(webUser)
        `when`(webUserService.save(webUser)).thenReturn(webUser)
        OAuth2LoginSuccessHandler(
            userService, webUserService, MainConfig(), mock(RequestCache::class.java), discordUsers,
            owners, setupService, gateway, guideProvider, ssoLogin,
        )
    }

    @AfterTest
    fun tearDown() {
        PanelOwners.install(null)
        SecurityContextHolder.clearContext()
    }

    private val keycloakClaims = mapOf<String, Any?>("sub" to "kc-alice")

    private fun keycloakLogin() = OAuth2AuthenticationToken(
        DefaultOAuth2User(listOf(SimpleGrantedAuthority("OIDC_USER")), mapOf("sub" to "kc-alice"), "sub"), emptyList(), "keycloak",
    )

    private fun discordLogin() = OAuth2AuthenticationToken(
        DefaultOAuth2User(emptyList(), mapOf("id" to "$ALICE", "username" to "Alice"), "id"), emptyList(), "discord",
    )

    private fun context(teamSource: TeamSource = TeamSource.DISCORD_ROLE, inGroup: Boolean = false) =
        SsoContext(RegistrationId("keycloak"), "Keycloak", teamSource, inGroup, emptyList())

    private fun login(request: MockHttpServletRequest, authentication: OAuth2AuthenticationToken): String {
        val response = MockHttpServletResponse()
        handler.onAuthenticationSuccess(request, response, authentication)
        return response.redirectedUrl!!
    }

    @Test
    fun `first login through a provider waits for Discord and is not logged in`() {
        val pending = PendingLink(RegistrationId("keycloak"), "Keycloak", "kc-alice", "alice", arrayListOf())
        `when`(ssoLogin.onProviderLogin(RegistrationId("keycloak"), keycloakClaims)).thenReturn(ProviderLogin.LinkRequired(pending))
        val request = MockHttpServletRequest()

        assertEquals(OAuth2LoginSuccessHandler.LINK_PAGE, login(request, keycloakLogin()))
        assertEquals(pending, PendingLink.of(request.getSession(false)))
        assertNull(request.getSession(false)!!.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY))
        verify(webUserService, never()).checkAndGetWebUserByUser(alice)
    }

    @Test
    fun `a linked identity logs in as the Discord ID`() {
        `when`(gateway.isReady()).thenReturn(false)
        webUser.administratorGranted = true
        `when`(ssoLogin.onProviderLogin(RegistrationId("keycloak"), keycloakClaims)).thenReturn(ProviderLogin.Known(DiscordId(ALICE), context()))
        val request = MockHttpServletRequest()

        assertEquals("/dashboard", login(request, keycloakLogin()))

        val stored = request.getSession(false)!!.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)
        val token = assertIs<OAuth2AuthenticationToken>(assertIs<SecurityContext>(stored).authentication)
        assertEquals("$ALICE", token.name, "sessions are found and ended by the Discord ID")
        assertEquals("$ALICE", token.principal.attributes["id"])
        assertEquals("keycloak", token.authorizedClientRegistrationId)
        verify(ssoLogin).applyTo(context(), webUser)
    }

    @Test
    fun `a provider with an unknown subject goes back to the login page`() {
        `when`(ssoLogin.onProviderLogin(RegistrationId("keycloak"), keycloakClaims)).thenReturn(ProviderLogin.Rejected(LoginError.NO_SUBJECT))
        assertEquals("/login?error=sso-subject", login(MockHttpServletRequest(), keycloakLogin()))
    }

    @Test
    fun `the team group of the provider decides, also without the bot`() {
        `when`(gateway.isReady()).thenReturn(false)
        `when`(ssoLogin.onProviderLogin(RegistrationId("keycloak"), keycloakClaims))
            .thenReturn(ProviderLogin.Known(DiscordId(ALICE), context(TeamSource.SSO_GROUP, inGroup = true)))
        assertEquals("/dashboard", login(MockHttpServletRequest(), keycloakLogin()))

        `when`(ssoLogin.onProviderLogin(RegistrationId("keycloak"), keycloakClaims))
            .thenReturn(ProviderLogin.Known(DiscordId(ALICE), context(TeamSource.SSO_GROUP, inGroup = false)))
        webUser.webUserActive = true
        assertEquals("/no-access", login(MockHttpServletRequest(), keycloakLogin()), "outside the group a Discord role does not help")
    }

    @Test
    fun `the Discord login after a provider login links the identity`() {
        `when`(gateway.isReady()).thenReturn(false)
        webUser.administratorGranted = true
        val pending = PendingLink(RegistrationId("keycloak"), "Keycloak", "kc-alice", "alice", arrayListOf())
        `when`(ssoLogin.completeLink(pending, alice, "Alice ($ALICE)")).thenReturn(LinkResult.Linked(context()))
        val request = MockHttpServletRequest()
        PendingLink.store(request.getSession(true)!!, pending)
        `when`(setupService.onProbeLogin(request.getSession(false), ALICE)).thenReturn(SetupService.ProbeResult.NOT_SETUP)

        assertEquals("/dashboard", login(request, discordLogin()))
        assertNull(PendingLink.of(request.getSession(false)), "the link is used up")
        verify(ssoLogin).applyTo(context(), webUser)
    }

    @Test
    fun `a refused link ends on the login page with the reason`() {
        val pending = PendingLink(RegistrationId("keycloak"), "Keycloak", "kc-alice", "alice", arrayListOf())
        `when`(ssoLogin.completeLink(pending, alice, "Alice ($ALICE)")).thenReturn(LinkResult.Rejected(LoginError.DISCORD_TAKEN))
        val request = MockHttpServletRequest()
        PendingLink.store(request.getSession(true)!!, pending)
        `when`(setupService.onProbeLogin(request.getSession(false), ALICE)).thenReturn(SetupService.ProbeResult.NOT_SETUP)

        assertEquals("/login?error=discord-taken", login(request, discordLogin()))
        verify(webUserService, never()).checkAndGetWebUserByUser(alice)
        assertNull(request.getSession(false), "the half-done login is thrown away")
    }

    companion object {
        const val ALICE = 111000000000000001L
        const val OWNER = 999000000000000001L
    }
}
