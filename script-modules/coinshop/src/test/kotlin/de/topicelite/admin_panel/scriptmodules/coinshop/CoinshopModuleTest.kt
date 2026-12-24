package de.topicelite.admin_panel.scriptmodules.coinshop

import de.topicelite.admin_panel.modules.ModuleRegistry
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoinshopModuleTest {
    @Test
    fun `the module and its rights are registered, coins only by admins`() {
        assertTrue(ModuleRegistry.find(CoinshopModule.KEY) != null)
        assertEquals(setOf(CoinshopModule.COINS), CoinshopModule.permissions.filter { it.adminOnly }.map { it.key }.toSet())
        assertTrue(CoinshopModule.permissions.none { it.column })
    }
}
