package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.exceptions.WebUserNotFoundException
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.CharPermissionService
import de.topicelite.admin_panel.services.settings.FivemGroupMirrorService
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.services.settings.UserAcePermissionService
import de.topicelite.admin_panel.services.settings.UserFivemGroupService
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.Authentication
import kotlin.test.assertEquals

/** Banners of the tab FiveM rights: the query has to stand before `#fivem-perms`, or the server never sees it. */
class FivemRightsRedirectTest {

    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val webUsers: WebUserService = mock(WebUserService::class.java)
    private val authentication: Authentication = TestingAuthenticationToken("someone", null)

    private val playerRights = UserFivemRightsController(
        mock(UserService::class.java), login, mock(UserFivemGroupService::class.java), mock(UserAcePermissionService::class.java),
        mock(CharPermissionService::class.java), mock(FivemGroupMirrorService::class.java), mock(FiveMApiService::class.java),
        mock(FiveMUserService::class.java), mock(RightsAuditTrail::class.java),
    )
    private val teamRights = WebUserFivemRightsController(
        webUsers, login, mock(UserFivemGroupService::class.java), mock(UserAcePermissionService::class.java),
        mock(CharPermissionService::class.java), mock(FivemGroupMirrorService::class.java), mock(FiveMApiService::class.java),
        mock(FiveMUserService::class.java), mock(RightsAuditTrail::class.java),
    )

    private fun signedIn(canManage: Boolean) {
        val webUser = WebUser(
            user = User(username = "Team", discordIdLong = 99L),
            permissions = WebUserPermissions(canManageFivemRights = canManage),
        )
        `when`(login.getWebUser(authentication)).thenReturn(webUser)
    }

    @Test
    fun `without the right the banner parameter comes before the fragment`() {
        signedIn(canManage = false)
        assertEquals(
            "redirect:/user/123/view?NoPermission#fivem-perms",
            playerRights.addFivemGroup(123L, groupId = 1L, authentication = authentication),
        )
        assertEquals(
            "redirect:/webuser/7/view?NoPermission#fivem-perms",
            teamRights.addFivemGroup(7L, groupId = 1L, authentication = authentication),
        )
    }

    @Test
    fun `a failed change keeps its error parameter before the fragment`() {
        signedIn(canManage = true)
        // 0 is no Discord account: the lookup fails like for an unknown player (message-less exception → the generic error text)
        assertEquals(
            "redirect:/user/0/view?errorFivemGroup=Fehler#fivem-perms",
            playerRights.addFivemGroup(0L, groupId = 1L, authentication = authentication),
        )
        // checked exception: Mockito only accepts it from an answer
        `when`(webUsers.getById(7L)).thenAnswer { throw WebUserNotFoundException() }
        assertEquals(
            "redirect:/webuser/7/view?errorFivemGroup=Fehler#fivem-perms",
            teamRights.addFivemGroup(7L, groupId = 1L, authentication = authentication),
        )
    }
}
