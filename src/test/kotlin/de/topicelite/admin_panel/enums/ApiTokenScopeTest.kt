package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every scope mirrors exactly one browser right; without the right it can be neither chosen nor used. */
class ApiTokenScopeTest {

    @Test
    fun `ohne Rechte ist kein Scope erlaubt`() {
        val none = WebUserPermissions()
        assertTrue(ApiTokenScope.entries.none { it.allowedFor(none, administrator = false) })
    }

    @Test
    fun `Administrator darf alle`() {
        val all = WebUserPermissions().apply { grantAll() }
        assertTrue(ApiTokenScope.entries.all { it.allowedFor(all, administrator = true) })
    }

    @Test
    fun `alle Rechte ohne Admin-Flag decken den Panel-Changelog nicht`() {
        val all = WebUserPermissions().apply { grantAll() }
        assertFalse(ApiTokenScope.PANEL_CHANGELOG.allowedFor(all, administrator = false))
    }

    @Test
    fun `Konsolen-Recht oeffnet nur Lesen und Konsole`() {
        val p = WebUserPermissions(canUseTxAdminConsoleTest = true)
        assertEquals(
            setOf(ApiTokenScope.TXADMIN_TEST_READ, ApiTokenScope.TXADMIN_TEST_CONSOLE),
            ApiTokenScope.entries.filter { it.allowedFor(p, false) }.toSet(),
        )
    }

    @Test
    fun `Befehle nur fuer txAdmin-Schreib-Scopes`() {
        assertEquals(
            setOf(
                ApiTokenScope.TXADMIN_TEST_RESOURCES, ApiTokenScope.TXADMIN_TEST_CONSOLE, ApiTokenScope.TXADMIN_TEST_CONTROL,
                ApiTokenScope.INVENTORY_GENERATE_DEV,
            ),
            ApiTokenScope.entries.filter { it.serverAction }.toSet(),
        )
    }

    @Test
    fun `Items-Recht oeffnet Items, Generieren und Veroeffentlichen, aber keine Shops`() {
        val p = WebUserPermissions(canManageItems = true)
        assertEquals(
            setOf(
                ApiTokenScope.ITEMS_READ, ApiTokenScope.ITEMS_WRITE,
                ApiTokenScope.INVENTORY_GENERATE_DEV, ApiTokenScope.INVENTORY_PUBLISH,
            ),
            ApiTokenScope.entries.filter { it.allowedFor(p, false) }.toSet(),
        )
    }

    @Test
    fun `Shop- und Crafting-Recht oeffnen je ihren Bereich`() {
        val shops = ApiTokenScope.entries.filter { it.allowedFor(WebUserPermissions(canManageShops = true), false) }.toSet()
        assertTrue(shops.containsAll(setOf(ApiTokenScope.SHOPS_READ, ApiTokenScope.SHOPS_WRITE)))
        assertTrue(shops.none { it in setOf(ApiTokenScope.ITEMS_READ, ApiTokenScope.ITEMS_WRITE, ApiTokenScope.CRAFTING_WRITE) })
        val crafting = ApiTokenScope.entries.filter { it.allowedFor(WebUserPermissions(canManageCrafting = true), false) }.toSet()
        assertTrue(crafting.containsAll(setOf(ApiTokenScope.CRAFTING_READ, ApiTokenScope.CRAFTING_WRITE)))
        assertFalse(ApiTokenScope.SHOPS_WRITE in crafting)
    }

    @Test
    fun `Raw-Lua-Recht allein oeffnet keinen Inventar-Scope`() {
        val p = WebUserPermissions(canEditItemRawLua = true)
        assertTrue(ApiTokenScope.entries.none { it.allowedFor(p, false) })
    }

    @Test
    fun `kein Inventar-Scope wirkt auf Live`() {
        assertTrue(ApiTokenScope.entries.filter { it.group == ApiTokenScope.Group.INVENTORY }.none { it.live })
    }

    @Test
    fun `kein Scope wirkt auf Live`() {
        assertTrue(ApiTokenScope.entries.none { it.live })
    }

    @Test
    fun `jeder Scope hat Name, Beschreibung und Recht als Text`() {
        // MessageBundleTest checks labelKey via Translatable; description and right are keys of their own.
        // English is enough: MessageBundleTest checks that German has the same keys.
        val source = PanelMessageSource()
        val keys = ApiTokenScope.entries.flatMap { listOf(it.labelKey, it.descriptionKey, it.requiredRightKey) } +
            ApiTokenScope.Group.entries.map { it.labelKey }
        val missing = keys.filter { source.getMessage(it, null, null, PanelLanguage.ENGLISH.locale) == null }
        assertEquals(emptyList(), missing)
    }

    @Test
    fun `Enum-Namen passen in die Spalte`() {
        assertTrue(ApiTokenScope.entries.all { it.name.length <= 32 })
        assertEquals(ApiTokenScope.entries.size, ApiTokenScope.entries.map { it.key }.toSet().size)
    }
}
