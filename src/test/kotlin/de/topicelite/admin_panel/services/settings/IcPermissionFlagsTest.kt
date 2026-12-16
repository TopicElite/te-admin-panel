package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.CharIcPermission
import de.topicelite.admin_panel.entities.IcPermissionGroup
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.CharAcePermissionRepository
import de.topicelite.admin_panel.repositories.CharFivemGroupRepository
import de.topicelite.admin_panel.repositories.CharIcPermissionRepository
import de.topicelite.admin_panel.repositories.FivemAceGroupRepository
import de.topicelite.admin_panel.repositories.IcPermissionGroupRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IcPermissionFlagsTest {

    @Test
    fun `every right has a name for te_staff and is listed once`() {
        assertEquals(IcPermissionFlags.RIGHTS.size, IcPermissionFlags.RIGHTS.toSet().size)
        assertEquals(IcPermissionFlags.ALL.size, IcPermissionFlags.apiMap(IcPermissions()).size)
    }

    @Test
    fun `orInto only adds and only the listed flags`() {
        val target = IcPermissions(canKick = true)
        IcPermissionFlags.orInto(target, IcPermissions(canBan = true, canArmor = true), listOf(IcPermissions::canBan))
        assertTrue(target.canKick)
        assertTrue(target.canBan)
        assertFalse(target.canArmor)
    }

    @Test
    fun `individual rights of a team member add every flag, armor and gas tank too`() {
        val service = groupService()
        val webUser = WebUser(
            icPermissionGroup = IcPermissionGroup(name = "Support", canKick = true),
            icPermissions = IcPermissions(canArmor = true, canGastank = true, canGuideChat = true),
        )

        val effective = service.computeEffectivePermissions(webUser)

        assertTrue(effective.canKick, "from the group")
        assertTrue(effective.canArmor)
        assertTrue(effective.canGastank)
        assertTrue(effective.canGuideChat)
    }

    @Test
    fun `individual rights of a character add every flag, team chats too`() {
        val service = CharPermissionService(
            mock(CharIcPermissionRepository::class.java), mock(CharFivemGroupRepository::class.java),
            mock(CharAcePermissionRepository::class.java), mock(FivemAceGroupRepository::class.java),
            mock(IcPermissionGroupRepository::class.java), mock(WebUserRepository::class.java),
            mock(UserFivemGroupService::class.java), mock(UserAcePermissionService::class.java), groupService(),
        )
        val character = CharIcPermission(
            icPermissionGroup = IcPermissionGroup(name = "Guide", canHeal = true),
            icPermissions = IcPermissions(
                canArmor = true, canGastank = true, canHighTeamChat = true, canTeamChat = true, canGuideChat = true,
            ),
        )

        val effective = service.computeEffectiveCharIcPermissions(character)

        assertTrue(effective.canHeal, "from the group")
        assertTrue(effective.canArmor)
        assertTrue(effective.canGastank)
        assertTrue(effective.canHighTeamChat)
        assertTrue(effective.canTeamChat)
        assertTrue(effective.canGuideChat)
    }

    @Test
    fun `duty exemption alone is no right`() {
        assertFalse(IcPermissionFlags.hasAnyRight(IcPermissions(dutyExempt = true)))
        assertTrue(IcPermissionFlags.hasAnyRight(IcPermissions(canGuideChat = true)))
    }

    private fun groupService() = IcPermissionGroupService(
        mock(IcPermissionGroupRepository::class.java), mock(WebUserRepository::class.java),
        mock(CharIcPermissionRepository::class.java), mock(FiveMApiService::class.java),
    )
}
