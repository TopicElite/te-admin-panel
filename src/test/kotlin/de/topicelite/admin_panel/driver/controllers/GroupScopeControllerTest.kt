package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.entities.IcPermissionGroup
import de.topicelite.admin_panel.entities.ServerScope
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.settings.FivemGroupConfigService
import de.topicelite.admin_panel.services.settings.IcPermissionGroupService
import de.topicelite.admin_panel.services.settings.RightsAuditTrail
import de.topicelite.admin_panel.services.settings.ToolPermissionGroupService
import org.junit.jupiter.api.BeforeEach
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Applies on": an unknown scope or group gets a message, picked servers without one are refused at the form. */
class GroupScopeControllerTest {
    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val icGroups: IcPermissionGroupService = mock(IcPermissionGroupService::class.java)
    private val servers: GameServerService = mock(GameServerService::class.java)
    private val authentication: Authentication = TestingAuthenticationToken("someone", null)
    private val controller = GroupScopeController(
        login, mock(ToolPermissionGroupService::class.java), icGroups, mock(FivemGroupConfigService::class.java), servers,
        PanelMessages(PanelMessageSource()), mock(RightsAuditTrail::class.java),
    )
    private val group = IcPermissionGroup(name = "Support").also { it.id = 5 }

    @BeforeEach
    fun setUp() {
        `when`(login.getWebUser(authentication)).thenReturn(
            WebUser(user = User(username = "Team", discordIdLong = 9L), permissions = WebUserPermissions(canManageICMenuRights = true)),
        )
        `when`(icGroups.getById(5)).thenReturn(group)
        `when`(servers.all()).thenReturn(listOf(GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, id = 1)))
    }

    @Test
    fun `only the names of the options parse`() {
        assertEquals(ServerScope.SERVERS, GroupScopeController.parse("SERVERS"))
        assertNull(GroupScopeController.parse("BOGUS"))
        assertNull(GroupScopeController.parse(null))
    }

    @Test
    fun `an unknown scope is refused with a message, nothing saved`() {
        val flash = RedirectAttributesModelMap()
        assertEquals("redirect:/admin/ic-groups?selectedId=5", controller.icGroup(5, "BOGUS", null, authentication, flash))
        assertTrue(flash.flashAttributes.containsKey("error"))
        verify(icGroups, never()).save(group)
        assertEquals(ServerScope.ALL, group.serverScope)
    }

    @Test
    fun `an unknown group gets a message`() {
        val flash = RedirectAttributesModelMap()
        assertEquals("redirect:/admin/ic-groups", controller.icGroup(999, "ALL", null, authentication, flash))
        assertTrue(flash.flashAttributes.containsKey("error"))
    }

    @Test
    fun `selected servers without a known server are refused at the form, nothing saved`() {
        for (picked in listOf(null, listOf(42L))) {
            val flash = RedirectAttributesModelMap()
            assertEquals("redirect:/admin/ic-groups?selectedId=5#server-scope", controller.icGroup(5, "SERVERS", picked, authentication, flash))
            assertTrue(flash.flashAttributes.containsKey("scopeError"))
            assertTrue("success" !in flash.flashAttributes)
        }
        verify(icGroups, never()).save(group)
        assertEquals(ServerScope.ALL, group.serverScope)
    }

    @Test
    fun `selected servers keep the known ones`() {
        val flash = RedirectAttributesModelMap()
        controller.icGroup(5, "SERVERS", listOf(1L, 42L), authentication, flash)
        assertEquals(ServerScope.SERVERS, group.serverScope)
        assertEquals(setOf(1L), group.scopeServerIds)
        assertTrue(flash.flashAttributes.containsKey("success"))
    }
}
