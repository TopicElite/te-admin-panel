package de.topicelite.admin_panel.inventory.extensions

import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.Mockito
import org.mockito.Mockito.mock
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Register, settings per server and the suggestion from what te_bridge reports (docs/items.md → "Extensions"). */
class ItemExtensionsTest {
    private val extensions = ItemExtensions(listOf(DevcoreSmokeExtension(), OxConsumeExtension(), DevcoreNeedsExtension(), BasicneedsExtension()))
    private val server = GameServer(key = "test", name = "Test", kind = GameServerKind.TEST, id = 1)
    private val repository = mock(ItemExtensionSettingRepository::class.java)
    private val codeRepository = mock(ItemCodeSettingRepository::class.java)
    private val settings = ItemExtensionSettings(extensions, repository, codeRepository, mock(PanelAuditEntryRepository::class.java))
    private val detection = ItemExtensionDetection(mock(GameDatabases::class.java), extensions)

    @Test
    fun `the register is sorted, its keys are unique and every extension names a resource`() {
        assertEquals(listOf("ox-consume", "esx_basicneeds", "devcore_needs", "devcore_smoke"), extensions.all.map { it.key })
        assertFailsWith<IllegalArgumentException> { ItemExtensions(listOf(OxConsumeExtension(), OxConsumeExtension())) }
        assertTrue(extensions.all.all { it.resource.isNotBlank() })
        assertTrue(extensions.files.all { it.defaultPath!!.endsWith(".lua") })
        assertTrue("ox_inventory" in extensions.watchedResources)
    }

    @Test
    fun `a new install has only the consumption through ox_inventory, no code`() {
        assertEquals(setOf(OxConsumeExtension.KEY), settings.enabled(server))
        assertEquals(setOf(ItemEditorSection.CONSUME), settings.editorSections(listOf(server)))
        assertTrue(settings.filePaths(server).isEmpty())
        val options = settings.outputOptions(server)
        assertTrue(options.consumeViaOx)
        assertFalse(options.allowCode)
    }

    @Test
    fun `saved rows decide, the editor shows the sections of the working and the target server`() {
        Mockito.`when`(repository.findAllByServerId(1L)).thenReturn(
            listOf(
                ItemExtensionSetting(serverId = 1, extension = OxConsumeExtension.KEY, enabled = false),
                ItemExtensionSetting(serverId = 1, extension = BasicneedsExtension.KEY, enabled = true, path = "[x]/esx_basicneeds/config_items.lua"),
            )
        )
        val live = GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, id = 2)
        Mockito.`when`(repository.findAllByServerId(2L)).thenReturn(
            listOf(ItemExtensionSetting(serverId = 2, extension = "devcore_smoke", enabled = true))
        )
        assertEquals(setOf(BasicneedsExtension.KEY), settings.enabled(server))
        assertEquals(listOf("[x]/esx_basicneeds/config_items.lua"), settings.filePaths(server))
        assertEquals(
            setOf(ItemEditorSection.CONSUME, ItemEditorSection.CONSUME_ANIM, ItemEditorSection.SMOKE),
            settings.editorSections(listOf(server, live)),
        )
        assertFalse(settings.outputOptions(server).consumeViaOx)
    }

    @Test
    fun `two consumption extensions cannot both be on`() {
        val e = assertFailsWith<ItemExtensionSettingsException> {
            settings.save(
                server,
                mapOf(OxConsumeExtension.KEY to ItemExtensionChoice(true, null), BasicneedsExtension.KEY to ItemExtensionChoice(true, null)),
                "Admin",
            )
        }
        assertEquals("item-extension.error.conflict", e.messageKey)
    }

    @Test
    fun `paths stay relative lua files inside the resources folder`() {
        assertEquals("[esx]/esx_basicneeds/config_items.lua", ItemExtensionSettings.normalizePath(" /[esx]/esx_basicneeds/config_items.lua "))
        assertNull(ItemExtensionSettings.normalizePath("  "))
        listOf("../secret.lua", "a/../b.lua", "a\\b.lua", "a/b.txt", "a//b.lua").forEach { bad ->
            assertFailsWith<ItemExtensionSettingsException>(bad) { ItemExtensionSettings.normalizePath(bad) }
        }
    }

    @Test
    fun `the code setting is off until an admin switches it on`() {
        assertFalse(settings.codeAllowed(server))
        Mockito.`when`(codeRepository.findById(1L)).thenReturn(Optional.of(ItemCodeSetting(1L, true)))
        assertTrue(settings.codeAllowed(server))
        assertTrue(settings.outputOptions(server).allowCode)
        assertFalse(settings.codeAllowed(null))
    }

    @Test
    fun `the suggestion follows what runs, a script beats the consumption through ox`() {
        assertEquals(setOf(OxConsumeExtension.KEY), detection.suggestion(null), "without a report: the defaults")
        val esx = ResourceDetection(mapOf("ox_inventory" to "started", "esx_basicneeds" to "started", "devcore_needs" to "stopped", "devcore_smoke" to "missing"), null)
        assertEquals(setOf(BasicneedsExtension.KEY), detection.suggestion(esx))
        val qbox = ResourceDetection(mapOf("ox_inventory" to "started", "esx_basicneeds" to "missing", "devcore_smoke" to "started"), null)
        assertEquals(setOf(OxConsumeExtension.KEY, "devcore_smoke"), detection.suggestion(qbox))
        assertFalse(esx.running("devcore_needs"))
    }
}
