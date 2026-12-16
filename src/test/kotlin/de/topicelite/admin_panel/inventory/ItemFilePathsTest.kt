package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.configs.ItemManagementConfig
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionDetection
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Default paths of the generated files follow the folder of ox_inventory that te_bridge reports. */
class ItemFilePathsTest {
    private val config = ItemManagementConfig()
    private val repository = mock(ItemFileSettingRepository::class.java)
    private val audit = mock(PanelAuditEntryRepository::class.java)
    private val esx = GameServer(key = "dev", name = "Dev", id = 1)
    private val qb = GameServer(key = "live", name = "Live", id = 2)

    private val folders = object : ResourceFolders {
        override fun folderOf(server: GameServer, resource: String): String? =
            if (server.id == 1L && resource == "ox_inventory") "[standalone]/ox_inventory" else null

        override fun allFoldersOf(resource: String): Set<String> =
            if (resource == "ox_inventory") setOf("[standalone]/ox_inventory") else emptySet()
    }
    private val paths = ItemFilePaths(config, repository, audit, folders)

    @Test
    fun `the default follows the reported folder of ox_inventory`() {
        assertEquals("[standalone]/ox_inventory/data/te_panel_items.lua", paths.path(esx, InventoryFile.ITEMS))
        assertEquals("[standalone]/ox_inventory/data/shops.lua", paths.path(esx, InventoryFile.SHOPS))
        val items = paths.states(esx).first { it.file == InventoryFile.ITEMS }
        assertTrue(items.detected)
        assertFalse(items.saved)
    }

    @Test
    fun `without a report the configured default applies`() {
        assertEquals("[ox]/ox_inventory/data/te_panel_items.lua", paths.path(qb, InventoryFile.ITEMS))
        assertFalse(paths.states(qb).first { it.file == InventoryFile.ITEMS }.detected)
    }

    @Test
    fun `buyback shops and crafting keep having no default`() {
        assertNull(paths.path(esx, InventoryFile.SELLSHOPS))
        assertNull(paths.path(esx, InventoryFile.CRAFTING))
    }

    @Test
    fun `a saved path wins over the detected one`() {
        `when`(repository.findAllByServerId(1)).thenReturn(
            listOf(ItemFileSetting(serverId = 1, file = InventoryFile.ITEMS, path = "[inv]/ox_inventory/data/mine.lua")),
        )
        assertEquals("[inv]/ox_inventory/data/mine.lua", paths.path(esx, InventoryFile.ITEMS))
    }

    @Test
    fun `a path switched off with a dash is told apart from a missing one`() {
        `when`(repository.findAllByServerId(1)).thenReturn(
            listOf(ItemFileSetting(serverId = 1, file = InventoryFile.SHOPS, path = "")),
        )
        assertNull(paths.path(esx, InventoryFile.SHOPS))
        assertTrue(paths.isOff(esx, InventoryFile.SHOPS), "stored as \"-\"")
        assertEquals("inventory.generate.off", paths.missingNote(InventoryFile.SHOPS, esx).key)
        assertFalse(paths.isOff(esx, InventoryFile.CRAFTING), "no default, nothing stored: missing, not off")
        assertEquals("inventory.generate.no-path", paths.missingNote(InventoryFile.CRAFTING, esx).key)
    }

    @Test
    fun `typing the detected default stores no row`() {
        paths.save(esx, mapOf(InventoryFile.ITEMS to "[standalone]/ox_inventory/data/te_panel_items.lua"), "Tester (1)")
        verify(repository, never()).save(any(ItemFileSetting::class.java) ?: ItemFileSetting())
    }

    @Test
    fun `every reported folder counts for recognising inventory deploys`() {
        `when`(repository.findAll()).thenReturn(emptyList())
        val all = paths.allPaths()
        assertTrue("[ox]/ox_inventory/data/te_panel_items.lua" in all)
        assertTrue("[standalone]/ox_inventory/data/te_panel_items.lua" in all)
        assertTrue("[standalone]/ox_inventory/data/shops.lua" in all)
    }

    @Test
    fun `a configured default outside ox_inventory stays as it is`() {
        val custom = ItemManagementConfig().apply { oxItemsRelativePath = "[inv]/my_inventory/items.lua" }
        assertEquals("[inv]/my_inventory/items.lua", InventoryFile.ITEMS.default(custom, "[standalone]/ox_inventory"))
    }

    @Test
    fun `only relative folders inside the resources folder are accepted`() {
        assertEquals("[standalone]/ox_inventory", ResourceFolders.safeFolder("/[standalone]/ox_inventory/"))
        assertNull(ResourceFolders.safeFolder("../ox_inventory"))
        assertNull(ResourceFolders.safeFolder("[x]/a\"b"))
        assertNull(ResourceFolders.safeFolder("  "))
    }

    @Test
    fun `the report time comes as epoch seconds, older bridges sent text`() {
        assertEquals(LocalDateTime.of(2026, 12, 15, 12, 36, 25), ItemExtensionDetection.scannedAt("1797338185"))
        assertEquals(LocalDateTime.of(2026, 12, 15, 12, 36, 25), ItemExtensionDetection.scannedAt("2026-12-15 12:36:25 UTC"))
        assertNull(ItemExtensionDetection.scannedAt("yesterday"))
        assertNull(ItemExtensionDetection.scannedAt(null))
    }
}
