package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Rights of script modules are rows in `module_permission`, not columns: the same accessors ([PanelPermission],
 * [WebUserPermissions.has]) read and write them, the effective rights merge them like columns.
 */
class ModulePermissionTest {

    private val moduleRight = PanelPermission.forModule("canTestModuleThing", "Test", "Test", null, "dashboard")
    private val coreRight = PanelModulesTestRights.CORE

    @Test
    fun `a module right is read and written through the set`() {
        val permissions = WebUserPermissions()
        assertFalse(moduleRight.get(permissions))
        moduleRight.set(permissions, true)
        assertEquals(setOf("canTestModuleThing"), permissions.moduleRights)
        assertTrue(permissions.has("canTestModuleThing"))
        moduleRight.set(permissions, false)
        assertFalse(permissions.has("canTestModuleThing"))

        val group = ToolPermissionGroup()
        moduleRight.setIn(group, true)
        assertTrue(moduleRight.getIn(group))
        assertEquals(setOf("canTestModuleThing"), group.moduleRights)
    }

    @Test
    fun `has reads core columns too, unknown keys are false`() {
        val permissions = WebUserPermissions(canViewUser = true)
        assertTrue(permissions.has("canViewUser"))
        assertFalse(permissions.has("canWarn"))
        assertFalse(permissions.has("noSuchRight"))
        assertTrue(coreRight.column)
    }

    @Test
    fun `effective rights merge own and group module rights, administrators have all`() {
        val group = ToolPermissionGroup(name = "G").apply { moduleRights.add("fromGroup") }
        val own = WebUserPermissions().apply { moduleRights.add("own") }
        val user = WebUser(user = User(username = "u", discordIdLong = 1L), permissions = own, toolPermissionGroup = group)

        val effective = user.effectivePermissions()
        assertTrue(effective.has("own") && effective.has("fromGroup"))
        assertFalse(effective.has("other"))
        // the stored rights stay untouched
        assertEquals(setOf("own"), own.moduleRights)

        val admin = WebUser(user = User(username = "a", discordIdLong = 2L), permissions = WebUserPermissions(), administratorGranted = true)
        assertTrue(admin.effectivePermissions().has("anything"))
        assertFalse(admin.permissions.has("anything"))
    }

    @Test
    fun `copyFrom copies module rights but never the all-rights flag`() {
        val source = WebUserPermissions(canWarn = true).apply { moduleRights.add("x"); allRights = true }
        val target = WebUserPermissions().apply { moduleRights.add("y") }
        target.copyFrom(source)
        assertTrue(target.canWarn)
        assertEquals(setOf("x"), target.moduleRights)
        assertFalse(target.allRights)
    }

    private object PanelModulesTestRights {
        val CORE: PanelPermission = ModuleRegistry.findPermission("canViewUser")!!
    }
}
