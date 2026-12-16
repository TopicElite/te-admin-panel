package de.topicelite.admin_panel.inventory

import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.gameserver.GameDatabase
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.gameserver.update
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.services.fivem.ItemDefinitionService
import de.topicelite.admin_panel.services.fivem.ItemForm
import de.topicelite.admin_panel.inventory.extensions.BasicneedsExtension
import de.topicelite.admin_panel.inventory.extensions.DevcoreNeedsExtension
import de.topicelite.admin_panel.inventory.extensions.DevcoreSmokeExtension
import de.topicelite.admin_panel.inventory.extensions.ItemCodeSetting
import de.topicelite.admin_panel.inventory.extensions.ItemCodeSettingRepository
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettingRepository
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import de.topicelite.admin_panel.inventory.extensions.ItemExtensions
import de.topicelite.admin_panel.inventory.extensions.OxConsumeExtension
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.junit.jupiter.api.BeforeEach
import org.mockito.Mockito
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.testcontainers.junit.jupiter.Testcontainers
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Database route against a real MariaDB with the tables from `te_bridge/sql/items.sql`: what a publication writes
 * into `te_items`, `te_bridge_state` and the mailbox, revisions and rollback, the status per item from the report
 * of the bridge, and the import of hand-made items.
 */
@Testcontainers(disabledWithoutDocker = true)
class ItemDatabaseDbTest {
    private val test = GameServer(key = "test", name = "Test", kind = GameServerKind.TEST, id = 1)
    private val live = GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, id = 2)

    private val items = mutableListOf<ItemDefinition>()
    private val publications = mutableListOf<ItemPublication>()

    private val itemRepository = mock(ItemDefinitionRepository::class.java).also { repo ->
        doAnswer { items.toList() }.`when`(repo).findAll()
        doAnswer { inv -> inv.getArgument<ItemDefinition>(0) }.`when`(repo).save(Mockito.any(ItemDefinition::class.java))
        doAnswer { inv -> items.any { it.name == inv.getArgument<String>(0) } }.`when`(repo).existsByName(Mockito.anyString())
    }
    private val publicationRepository = mock(ItemPublicationRepository::class.java).also { repo ->
        doAnswer { inv ->
            inv.getArgument<ItemPublication>(0).also { p ->
                if (p.id == null) { p.id = publications.size + 1L; publications += p }
            }
        }.`when`(repo).save(Mockito.any(ItemPublication::class.java))
        doAnswer { inv -> publications.filter { it.serverId == inv.getArgument<Long>(0) }.maxByOrNull { it.revision } }
            .`when`(repo).findFirstByServerIdOrderByRevisionDesc(Mockito.anyLong())
        doAnswer { inv -> publications.firstOrNull { it.serverId == inv.getArgument<Long>(0) && it.revision == inv.getArgument<Int>(1) } }
            .`when`(repo).findByServerIdAndRevision(Mockito.anyLong(), Mockito.anyInt())
    }
    private val databases = mock(GameDatabases::class.java)
    private val roles = mock(GameServerRoles::class.java)
    // Real settings over empty repositories: the defaults of the register (only consumption through ox, no code).
    private val codeRepository = mock(ItemCodeSettingRepository::class.java)
    private val extensions = ItemExtensions(listOf(OxConsumeExtension(), BasicneedsExtension(), DevcoreNeedsExtension(), DevcoreSmokeExtension()))
    private val extensionSettings = ItemExtensionSettings(
        extensions, mock(ItemExtensionSettingRepository::class.java), codeRepository, mock(PanelAuditEntryRepository::class.java),
    )
    private val service = ItemPublicationService(itemRepository, publicationRepository, databases, roles, extensionSettings, extensions)

    @BeforeEach
    fun setUp() {
        BridgeTestDatabase.clear()
        Mockito.`when`(databases.of(test)).thenReturn(GameDatabase(test, BridgeTestDatabase.dataSource))
        Mockito.`when`(databases.of(live)).thenReturn(GameDatabase(live, BridgeTestDatabase.dataSource))
        Mockito.`when`(roles.server(ServerRole.WORKSHOP)).thenReturn(test)
        items += ItemDefinition(name = "water", label = "Wasser", weight = 500, publishState = PublishState.DRAFT)
        items += ItemDefinition(name = "burger", label = "Burger", weight = 220, rawLua = "consume = 1", publishState = PublishState.TESTING)
        items += ItemDefinition(name = "phone", label = "Handy", rawLua = "buttons = { { action = function() end } }")
    }

    private fun <T> onDb(block: (java.sql.Connection) -> T): T = BridgeTestDatabase.dataSource.connection.use(block)

    @Test
    fun `a test server gets all items, a revision, a mailbox action and drafts become testing`() {
        val result = service.publish(test, null, "erster Stand", "Tester")
        assertTrue(result.ok, result.message.toString())
        val stored = onDb { c -> BridgeItemStore.items(c, java.time.ZoneOffset.UTC) }
        assertEquals(listOf("burger", "phone", "water"), stored.map { it.item.name }, "phone goes with its data part")
        assertNull(stored.first { it.item.name == "phone" }.item.code, "code only where the server allows it")
        assertEquals(1, stored.first().revision)
        assertEquals(1, stored.first().item.data.get("consume").asInt())
        assertEquals("1", onDb(BridgeItemStore::state)[BridgeItemStore.STATE_PUBLISHED_REVISION])
        val action = onDb { BridgeItemStore.actions(it, BridgeItemStore.AREA_ITEMS, 10, java.time.ZoneOffset.UTC) }.single()
        assertEquals(BridgeItemStore.ACTION_RELOAD, action.action)
        assertTrue(action.pending)
        assertEquals("Tester", action.actor)
        assertTrue(publications.single().skippedLines.single().startsWith("phone: "))
        assertEquals(PublishState.TESTING, items.first { it.name == "water" }.publishState)
    }

    @Test
    fun `unchanged rows keep their revision, changes and removals count`() {
        service.publish(test, null, null, "Tester")
        val second = service.publish(test, null, null, "Tester")
        assertEquals(0, second.publication!!.changedCount)
        assertEquals(1, onDb { BridgeItemStore.actions(it, BridgeItemStore.AREA_ITEMS, 10, java.time.ZoneOffset.UTC) }.size, "a pending reload is reused")

        items.first { it.name == "burger" }.weight = 250
        items.removeIf { it.name == "water" }
        val third = service.publish(test, null, null, "Tester")
        assertEquals(1, third.publication!!.changedCount)
        assertEquals(1, third.publication.removedCount)
        val burger = onDb { c -> BridgeItemStore.items(c, java.time.ZoneOffset.UTC) }.single { it.item.name == "burger" }
        assertEquals(3, burger.revision)
        assertEquals(250, burger.item.weight)
    }

    @Test
    fun `a live server gets the list last published to the test server, and a rollback brings an old one back`() {
        service.publish(test, null, null, "Tester")
        items.first { it.name == "burger" }.label = "Neuer Burger (nur im Panel)"
        val result = service.publish(live, null, null, "Chef")
        assertTrue(result.ok, result.message.toString())
        assertEquals("Burger", onDb { c -> BridgeItemStore.items(c, java.time.ZoneOffset.UTC) }.first { it.item.name == "burger" }.item.label)
        assertEquals(PublishState.PUBLISHED, items.first { it.name == "burger" }.publishState)
        assertEquals(1, publications.last().skippedLines.size, "skipped items travel with the list")

        BridgeTestDatabase.clear()
        service.publish(test, null, null, "Tester")
        assertEquals("Neuer Burger (nur im Panel)", onDb { c -> BridgeItemStore.items(c, java.time.ZoneOffset.UTC) }.first { it.item.name == "burger" }.item.label)
        val rollback = service.rollback(test, publications.first { it.serverId == 1L }.revision, "Tester")
        assertTrue(rollback.ok, rollback.message.toString())
        assertEquals("Burger", onDb { c -> BridgeItemStore.items(c, java.time.ZoneOffset.UTC) }.first { it.item.name == "burger" }.item.label)
        assertNotNull(publications.last().rollbackOf)
    }

    @Test
    fun `with raw Lua with code allowed the code goes into te_items, a live server without it gets the data part`() {
        Mockito.`when`(codeRepository.findById(1L)).thenReturn(Optional.of(ItemCodeSetting(1L, true)))
        assertTrue(service.publish(test, null, null, "Tester").ok)
        val phone = onDb { c -> BridgeItemStore.items(c, java.time.ZoneOffset.UTC) }.single { it.item.name == "phone" }.item
        assertTrue(phone.code!!.contains("function() end"), phone.code)
        assertTrue(publications.single().skippedLines.isEmpty(), "nothing withheld")

        val result = service.publish(live, null, null, "Chef")
        assertTrue(result.ok, result.message.toString())
        assertNull(onDb { c -> BridgeItemStore.items(c, java.time.ZoneOffset.UTC) }.single { it.item.name == "phone" }.item.code, "live does not allow code")
        assertTrue(publications.last().skippedLines.single().startsWith("phone: "))
    }

    @Test
    fun `a live server without a publication on the test server is refused`() {
        val result = service.publish(live, null, null, "Chef")
        assertFalse(result.ok)
        assertTrue(onDb { c -> BridgeItemStore.items(c, java.time.ZoneOffset.UTC) }.isEmpty())
    }

    @Test
    fun `status per item follows the report of the bridge`() {
        service.publish(test, null, null, "Tester")
        onDb { c ->
            c.update(
                "INSERT INTO te_item_report (name, registered, in_bridge, label, weight, stackable, close_on_use) VALUES ('water', 1, 1, 'Wasser', 500, 1, 1)"
            )
            c.update(
                "INSERT INTO te_item_report (name, registered, in_hand_file, in_bridge, label, weight) VALUES ('burger', 1, 1, 1, 'Burger', 220)"
            )
            c.update(
                "INSERT INTO te_item_report (name, registered, in_hand_file, label, weight, definition) VALUES " +
                    "('bandage', 1, 1, 'Verband', 115, '{\"label\":\"Verband\",\"weight\":115,\"client\":{\"usetime\":2500,\"image\":\"bandage2.png\"}}')"
            )
            c.update("INSERT INTO te_item_report (name, registered, in_hand_file, has_code, label) VALUES ('radio', 1, 1, 1, 'Funk')")
            BridgeItemStore.setState(c, BridgeItemStore.STATE_REGISTRY, "qb-core")
        }
        val status = ItemStatusService(databases, itemRepository, mock(ItemDefinitionService::class.java), service)
        val rows = status.view(test).rows.associateBy { it.name }
        assertEquals(ItemServerStatus.ACTIVE, rows.getValue("water").status)
        assertEquals(ItemServerStatus.CONFLICT, rows.getValue("burger").status)
        assertEquals(ItemServerStatus.HAND, rows.getValue("bandage").status)
        assertTrue(rows.getValue("bandage").importable)
        assertFalse(rows.getValue("radio").importable)
        assertEquals(ItemServerStatus.WAITING, rows.getValue("phone").status, "published with its data part, not reported yet")

        // ox_inventory: active only once it loaded the revision of the row.
        onDb { c -> BridgeItemStore.setState(c, BridgeItemStore.STATE_REGISTRY, "ox_inventory") }
        assertEquals(ItemServerStatus.WAITING, status.view(test).rows.first { it.name == "water" }.status)
        onDb { c -> BridgeItemStore.setState(c, BridgeItemStore.STATE_LOADED_REVISION, "1") }
        assertEquals(ItemServerStatus.ACTIVE, status.view(test).rows.first { it.name == "water" }.status)

        // The clients got an older file with te_bridge's package: waiting, and the page warns.
        onDb { c -> BridgeItemStore.setState(c, BridgeItemStore.STATE_PACKED_REVISION, "0") }
        val behind = status.view(test)
        assertEquals(ItemServerStatus.WAITING, behind.rows.first { it.name == "water" }.status)
        assertTrue(behind.clientsDiffer)
        onDb { c -> BridgeItemStore.setState(c, BridgeItemStore.STATE_PACKED_REVISION, "1") }
        val same = status.view(test)
        assertEquals(ItemServerStatus.ACTIVE, same.rows.first { it.name == "water" }.status)
        assertFalse(same.clientsDiffer)
    }

    @Test
    fun `import takes hand-made items without code as drafts with their extra fields as raw Lua`() {
        onDb { c ->
            c.update(
                "INSERT INTO te_item_report (name, registered, in_hand_file, label, weight, definition) VALUES " +
                    "('bandage', 1, 1, 'Verband', 115, '{\"label\":\"Verband\",\"weight\":115,\"stack\":true,\"close\":true,\"client\":{\"usetime\":2500,\"image\":\"bandage2.png\"}}')"
            )
            c.update("INSERT INTO te_item_report (name, registered, in_hand_file, has_code, label) VALUES ('radio', 1, 1, 1, 'Funk')")
        }
        val forms = mutableListOf<ItemForm>()
        val definitions = mock(ItemDefinitionService::class.java)
        doAnswer { inv -> forms += inv.getArgument<ItemForm>(0); ItemDefinition(name = inv.getArgument<ItemForm>(0).name) }
            .`when`(definitions).create(Mockito.any(ItemForm::class.java) ?: dummyForm, Mockito.any(WebUser::class.java) ?: WebUser(), Mockito.anyBoolean())
        val status = ItemStatusService(databases, itemRepository, definitions, service)

        val refused = status.import(test, listOf("bandage"), WebUser(), canEditRawLua = false)
        assertTrue(forms.isEmpty(), refused.message.toString())

        val result = status.import(test, listOf("bandage", "radio", "water"), WebUser(), canEditRawLua = true)
        val form = forms.single()
        assertEquals("bandage", form.name)
        assertEquals(115, form.weight)
        assertTrue("usetime = 2500" in form.rawLua!!, form.rawLua)
        assertTrue("image = \"bandage2.png\"" in form.rawLua, form.rawLua)
        assertTrue("radio" in result.message.toString() && "inventory.db.import.reason.has-code" in result.message.toString(), result.message.toString())
        assertTrue("water" in result.message.toString(), result.message.toString())
        assertNull(forms.firstOrNull { it.name == "radio" })
    }

    private val dummyForm = ItemForm(
        name = "", label = "", weight = 0, stackable = true, closeOnUse = true, description = null, degradeMinutes = null,
        rawLua = null, consumable = false, consumeType = null, consumeStatus = null, consumeProp = null,
        consumeRemove = true, consumeAnimOverride = null,
    )
}
