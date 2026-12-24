package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.entities.ToolPermissionGroup
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.enums.ApiTokenScope
import de.topicelite.admin_panel.settings.SettingsRegistry
import org.junit.jupiter.api.Test
import org.springframework.util.AntPathMatcher
import kotlin.reflect.KMutableProperty1
import kotlin.reflect.full.memberProperties
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Consistency of the registers: every right, module, route and scope points at something that exists. */
class PanelRegistryTest {

    private fun booleanColumns(type: kotlin.reflect.KClass<*>): Set<String> = type.memberProperties
        .filter { it is KMutableProperty1<*, *> && it.returnType.classifier == Boolean::class && it.name != "allRights" }
        .map { it.name }.toSet()

    @Test
    fun `every permission column is registered exactly once`() {
        val columns = ModuleRegistry.permissions.filter { it.column }.map { it.key }.toSet()
        assertEquals(booleanColumns(WebUserPermissions::class), columns)
        assertEquals(booleanColumns(ToolPermissionGroup::class), columns)
    }

    @Test
    fun `core rights are columns, rights of script modules are not`() {
        assertTrue(PanelPermissions.core.all { it.column })
        ModuleRegistry.scriptModules.flatMap { it.permissions }.forEach { assertFalse(it.column, it.key) }
    }

    @Test
    fun `script modules live in their own package and register only their own modules`() {
        ModuleRegistry.scriptModules.forEach { module ->
            assertTrue(module.javaClass.name.startsWith(ModuleRegistry.PACKAGE + "."), module.javaClass.name)
            assertTrue(module.modules.isNotEmpty(), module.javaClass.name)
            module.modules.forEach { assertTrue(PanelModules.core.none { core -> core.key == it.key }, it.key) }
            module.slots.forEach { slot -> assertTrue(module.modules.any { it.key == slot.module }, "${slot.slot}: ${slot.module}") }
        }
        assertEquals(PanelModules.core.size + ModuleRegistry.scriptModules.sumOf { it.modules.size }, ModuleRegistry.modules.size)
    }

    @Test
    fun `every permission belongs to existing modules`() {
        ModuleRegistry.permissions.forEach { permission ->
            assertTrue(permission.modules.isNotEmpty(), "${permission.key} has no module")
            permission.modules.forEach { assertTrue(ModuleRegistry.find(it) != null, "${permission.key}: unknown module $it") }
        }
    }

    @Test
    fun `admin-only core rights are the known ones`() {
        assertEquals(
            setOf(
                "canChangePermission", "canManageFivemRights", "canManageIcRights", "canEditWebUserProfile", "canManageICMenuRights",
                "canManageTxAdminConfigsTest", "canManageTxAdminConfigsLive", "canUseApiTokens",
                "canManageGrafana", "canImportData", "canUpdateResourcesTest", "canUpdateResourcesLive",
            ),
            PanelPermissions.core.filter { it.adminOnly }.map { it.key }.toSet(),
        )
    }

    @Test
    fun `permission accessors read and write both entities`() {
        val permission = ModuleRegistry.findPermission("canViewLiveMap")!!
        val user = WebUserPermissions()
        permission.set(user, true)
        assertTrue(user.canViewLiveMap)
        val group = ToolPermissionGroup()
        permission.setIn(group, true)
        assertTrue(permission.getIn(group))
    }

    @Test
    fun `sections keep the register order`() {
        val sections = PanelPermissions.sections(ModuleRegistry.permissions)
        assertEquals("Benutzer", sections.first().title)
        assertEquals(ModuleRegistry.permissions.size, sections.sumOf { s -> s.groups.sumOf { it.permissions.size } })
    }

    @Test
    fun `every scope belongs to an existing module`() {
        ApiTokenScope.entries.forEach { assertTrue(ModuleRegistry.find(it.moduleKey) != null, "${it.name}: ${it.moduleKey}") }
    }

    @Test
    fun `routes are valid patterns and core modules cannot depend on others`() {
        val matcher = AntPathMatcher()
        ModuleRegistry.modules.flatMap { it.routes }.forEach { assertTrue(matcher.isPattern(it) || it.startsWith("/"), it) }
        ModuleRegistry.modules.filter { it.core }.forEach { assertTrue(it.requires.isEmpty(), it.key) }
        assertTrue(matcher.match("/fivem/economy/**", "/fivem/economy"))
        assertTrue(matcher.match("/user/*/discord/**", "/user/123/discord/timeout"))
        assertFalse(matcher.match("/fivem/items/**", "/fivem/itemsx"))
    }

    @Test
    fun `settings with a module point at an existing module`() {
        SettingsRegistry.all.mapNotNull { it.module }.forEach { assertTrue(ModuleRegistry.find(it) != null, it) }
    }

    @Test
    fun `all settings of an integration belong to one module`() {
        de.topicelite.admin_panel.settings.SettingCategory.entries.filter { it.integration }.forEach { category ->
            val modules = SettingsRegistry.inCategory(category).map { it.module }.toSet()
            assertTrue(modules.size <= 1 && null !in modules, "${category.name}: $modules")
        }
    }
}
