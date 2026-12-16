package de.topicelite.admin_panel.onboarding

import de.topicelite.admin_panel.discord.anyDiscordId
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.driver.handler.OAuth2LoginSuccessHandler
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.login.PanelOwners
import de.topicelite.admin_panel.setup.SetupService
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.ObjectProvider
import org.springframework.mock.env.MockEnvironment
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.user.DefaultOAuth2User
import org.springframework.security.web.savedrequest.RequestCache
import org.springframework.security.web.savedrequest.SavedRequest
import de.topicelite.admin_panel.sso.SsoLoginService
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where the login ends: a requested page first, then the guide for an owner with nothing set up, else the dashboard. */
class LoginLandingTest {

    private val userService: UserService = mock(UserService::class.java)
    private val webUserService: WebUserService = mock(WebUserService::class.java)
    private val requestCache: RequestCache = mock(RequestCache::class.java)
    private val setupService: SetupService = mock(SetupService::class.java)
    private val gateway: DiscordGateway = mock(DiscordGateway::class.java)
    private val guide: SetupGuide = mock(SetupGuide::class.java)

    private val handler = run {
        @Suppress("UNCHECKED_CAST")
        val provider = mock(ObjectProvider::class.java) as ObjectProvider<SetupGuide>
        `when`(provider.getObject()).thenReturn(guide)
        val env = MockEnvironment().withProperty(PanelOwners.PROPERTY, "$OWNER_ID")
        val owners = PanelOwners(env)
        PanelOwners.install(owners)
        OAuth2LoginSuccessHandler(
            userService, webUserService, MainConfig(), requestCache, mock(DiscordUserService::class.java),
            owners, setupService, gateway, provider, mock(SsoLoginService::class.java),
        )
    }

    @AfterTest
    fun tearDown() = PanelOwners.install(null)

    private fun login(discordId: Long, granted: Boolean = false): String {
        val user = User(username = "u", discordIdLong = discordId)
        val webUser = WebUser(user = user, administratorGranted = granted)
        `when`(setupService.onProbeLogin(any(), anyLong())).thenReturn(SetupService.ProbeResult.NOT_SETUP)
        `when`(userService.getOrCreateAndUpdateUser(anyDiscordId(), anyString(), anyString())).thenReturn(user)
        `when`(webUserService.checkAndGetWebUserByUser(user)).thenReturn(webUser)
        `when`(webUserService.save(webUser)).thenReturn(webUser)

        val principal = DefaultOAuth2User(listOf(SimpleGrantedAuthority("ROLE_USER")), mapOf("id" to "$discordId", "username" to "u"), "id")
        val response = MockHttpServletResponse()
        handler.onAuthenticationSuccess(MockHttpServletRequest(), response, OAuth2AuthenticationToken(principal, principal.authorities, "discord"))
        return response.redirectedUrl!!
    }

    @Test
    fun `an owner with nothing set up lands on the guide`() {
        `when`(guide.landingPageAfterLogin(anyWebUser())).thenReturn(SetupGuide.PATH)
        assertEquals(SetupGuide.PATH, login(OWNER_ID))
    }

    @Test
    fun `everyone else lands on the dashboard`() {
        `when`(guide.landingPageAfterLogin(anyWebUser())).thenReturn(null)
        assertEquals("/dashboard", login(OWNER_ID))
        assertEquals("/dashboard", login(ADMIN_ID, granted = true))
    }

    @Test
    fun `a page asked for before the login wins`() {
        val saved = mock(SavedRequest::class.java)
        `when`(saved.redirectUrl).thenReturn("/fivem/characters")
        `when`(requestCache.getRequest(any(), any())).thenReturn(saved)
        `when`(guide.landingPageAfterLogin(anyWebUser())).thenReturn(SetupGuide.PATH)

        assertEquals("/fivem/characters", login(OWNER_ID))
    }

    @Test
    fun `a remembered start page does not keep the owner from the guide`() {
        val saved = mock(SavedRequest::class.java)
        `when`(requestCache.getRequest(any(), any())).thenReturn(saved)
        `when`(guide.landingPageAfterLogin(anyWebUser())).thenReturn(SetupGuide.PATH)

        listOf("http://panel.test/?continue", "http://panel.test/", "http://panel.test/dashboard?continue").forEach {
            `when`(saved.redirectUrl).thenReturn(it)
            assertEquals(SetupGuide.PATH, login(OWNER_ID), it)
        }

        `when`(guide.landingPageAfterLogin(anyWebUser())).thenReturn(null)
        `when`(saved.redirectUrl).thenReturn("http://panel.test/?continue")
        assertEquals("/dashboard", login(OWNER_ID))
        `when`(saved.redirectUrl).thenReturn("http://panel.test/dashboard?tab=x")
        assertEquals("/dashboard?tab=x", login(OWNER_ID), "a start page with a query of its own is a page in mind")
    }

    private fun anyWebUser(): WebUser = any(WebUser::class.java) ?: PLACEHOLDER

    private companion object {
        val PLACEHOLDER = WebUser(user = User(username = "x", discordIdLong = 1L))
        const val OWNER_ID = 111111111111111111L
        const val ADMIN_ID = 222222222222222222L
    }
}
