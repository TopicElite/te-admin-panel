package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.CharFivemGroup
import de.topicelite.admin_panel.entities.CharIcPermission
import de.topicelite.admin_panel.entities.FivemAceGroup
import de.topicelite.admin_panel.entities.IcPermissionGroup
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.ServerScope
import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserFivemGroup
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.repositories.CharAcePermissionRepository
import de.topicelite.admin_panel.repositories.CharFivemGroupRepository
import de.topicelite.admin_panel.repositories.CharIcPermissionRepository
import de.topicelite.admin_panel.repositories.FivemAceGroupRepository
import de.topicelite.admin_panel.repositories.IcPermissionGroupRepository
import de.topicelite.admin_panel.repositories.UserFivemGroupRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Rights of a group count only on the servers it applies on; groups without a scope apply everywhere. */
class ServerScopeResolutionTest {

    private val live = GameServer().apply { key = "live"; id = 1; kind = GameServerKind.LIVE; primaryServer = true }
    private val test = GameServer().apply { key = "test"; id = 2; kind = GameServerKind.TEST }
    private val secondTest = GameServer().apply { key = "test2"; id = 3; kind = GameServerKind.TEST }

    @Test
    fun `a scope covers the servers of its kind or the picked ones`() {
        val group = IcPermissionGroup(name = "G")
        assertTrue(group.appliesOn(live) && group.appliesOn(test), "ALL is the default")

        group.changeScope(ServerScope.TEST, listOf(1))
        assertFalse(group.appliesOn(live))
        assertTrue(group.appliesOn(test))
        assertTrue(group.scopeServerIds.isEmpty(), "servers only count for SERVERS")

        group.changeScope(ServerScope.LIVE, emptyList())
        assertTrue(group.appliesOn(live))
        assertFalse(group.appliesOn(test))

        group.changeScope(ServerScope.SERVERS, listOf(3))
        assertFalse(group.appliesOn(test))
        assertTrue(group.appliesOn(secondTest))
        assertTrue(group.appliesOn(null), "the panel itself is never restricted")
    }

    @Test
    fun `an IC group limited to test servers gives no rights on the live server`() {
        val webUser = WebUser(
            icPermissionGroup = IcPermissionGroup(name = "Dev", canNoclip = true, dutyRequired = true).apply { changeScope(ServerScope.TEST, emptyList()) },
            icPermissions = IcPermissions(canHeal = true),
        )
        val service = icGroups()

        assertTrue(service.computeEffectivePermissions(webUser, test).canNoclip)
        assertTrue(service.isDutyRequired(webUser, test))
        val onLive = service.computeEffectivePermissions(webUser, live)
        assertFalse(onLive.canNoclip)
        assertTrue(onLive.canHeal, "individual rights apply everywhere")
        assertFalse(service.isDutyRequired(webUser, live))
    }

    @Test
    fun `a FiveM group limited to some servers is left out elsewhere, the default group never`() {
        val user = User(username = "dev", discordIdLong = 5, id = 5)
        val admin = FivemAceGroup(name = "admin", displayName = "Admin", id = 1).apply { changeScope(ServerScope.SERVERS, listOf(2)) }
        val fallback = FivemAceGroup(name = "user", displayName = "User", isDefault = true, id = 2).apply { changeScope(ServerScope.LIVE, emptyList()) }
        val repository = mock(UserFivemGroupRepository::class.java)
        `when`(repository.findByUserOrderByAssignedAtDesc(user)).thenReturn(listOf(UserFivemGroup(user, admin), UserFivemGroup(user, fallback)))
        val service = UserFivemGroupService(repository, mock(FivemAceGroupRepository::class.java))

        assertEquals(listOf("admin", "user"), service.getGroupNamesForUser(user, test))
        assertEquals(listOf("user"), service.getGroupNamesForUser(user, live))
        assertEquals(listOf("admin", "user"), service.getGroupNamesForUser(user), "no server: all groups")
    }

    @Test
    fun `character rights follow the scope of their groups`() {
        val user = User(username = "dev", discordIdLong = 5, id = 5)
        val charIc = CharIcPermission(user = user, charId = 1, charIdentifier = "char1:abc",
            icPermissionGroup = IcPermissionGroup(name = "Live team", color = "#ff0000", canKick = true).apply { changeScope(ServerScope.LIVE, emptyList()) })
        val testGroup = FivemAceGroup(name = "tester", displayName = "Tester", id = 4).apply { changeScope(ServerScope.TEST, emptyList()) }
        val charIcRepository = mock(CharIcPermissionRepository::class.java)
        val charGroupRepository = mock(CharFivemGroupRepository::class.java)
        val webUsers = mock(WebUserRepository::class.java)
        `when`(charIcRepository.findByCharIdentifier("char1:abc")).thenReturn(charIc)
        `when`(charGroupRepository.findByCharIdentifier("char1:abc")).thenReturn(listOf(CharFivemGroup(user = user, charId = 1, charIdentifier = "char1:abc", fivemGroup = testGroup)))
        `when`(webUsers.findByUser(user)).thenReturn(Optional.empty())
        val service = CharPermissionService(
            charIcRepository, charGroupRepository, mock(CharAcePermissionRepository::class.java), mock(FivemAceGroupRepository::class.java),
            mock(IcPermissionGroupRepository::class.java), webUsers,
            UserFivemGroupService(mock(UserFivemGroupRepository::class.java), mock(FivemAceGroupRepository::class.java)),
            mock(UserAcePermissionService::class.java), icGroups(),
        )

        val onLive = service.getCharConfig("char1:abc", live)!!
        assertEquals(true, onLive.icPermissions["kick"])
        assertEquals("Live team", onLive.icGroupName)
        assertTrue(onLive.groups.isEmpty())

        val onTest = service.getCharConfig("char1:abc", test)!!
        assertEquals(false, onTest.icPermissions["kick"])
        assertNull(onTest.icGroupName)
        assertEquals(listOf("tester"), onTest.groups)
    }

    @Test
    fun `a tool group limited to test servers makes its members ordinary players on the live server`() {
        val member = WebUser(webUserActive = true, toolPermissionGroup = ToolPermissionGroup(name = "Developers").apply { changeScope(ServerScope.TEST, emptyList()) })
        assertTrue(member.activeStaffOn(test))
        assertFalse(member.activeStaffOn(live))
        assertTrue(member.activeStaffOn(null))
        assertTrue(WebUser(webUserActive = true).activeStaffOn(live), "without a tool group: everywhere")
    }

    private fun icGroups() = IcPermissionGroupService(
        mock(IcPermissionGroupRepository::class.java), mock(WebUserRepository::class.java),
        mock(CharIcPermissionRepository::class.java), mock(FiveMApiService::class.java),
    )
}
