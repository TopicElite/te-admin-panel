package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.RunningResource
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Two multicharacter profiles found by their tables only: the page shows the conflict, none is taken until the owner picks. */
class ProfileConflictTest {
    private val profiles = SchemaProfiles()

    /** ESX with the tables of both multicharacter scripts, as on a server that switched from one to the other. */
    private val catalog = GameDatabaseCatalog(
        listOf(
            CatalogColumn("users", "identifier", "varchar", 60),
            CatalogColumn("users", "accounts", "longtext", null),
            CatalogColumn("job_grades", "job_name", "varchar", 50),
            CatalogColumn("multicharacter_slots", "identifier", "varchar", 60),
            CatalogColumn("multicharacter_slots", "slots", "int", null),
            CatalogColumn("zsx_multicharacter_slots", "identifier", "varchar", 60),
            CatalogColumn("zsx_multicharacter_slots", "amount", "int", null),
        )
    )

    private fun service(server: GameServer): GameSchemaService {
        val reader = mock(GameDatabaseCatalogReader::class.java)
        `when`(reader.read(server)).thenReturn(catalog)
        return GameSchemaService(
            profiles, reader, mock(GameSchemaSelectionRepository::class.java), mock(GameSchemaOverrideRepository::class.java),
            mock(PanelAuditEntryRepository::class.java), mock(PrimaryServer::class.java),
        )
    }

    @Test
    fun `without a bridge report neither multicharacter profile is taken`() {
        val server = GameServer(key = "test", name = "Test")
        val service = service(server)
        val choice = service.choice(server)

        assertEquals(1, choice.conflicts.size)
        assertEquals(setOf("esx_multicharacter", "zsx_multicharacter"), choice.conflicts.single().profiles.map { it.key }.toSet())
        assertFalse(choice.scripts.any { it.key in setOf("esx_multicharacter", "zsx_multicharacter") }, "none is guessed")
        assertTrue(choice.inConflict("zsx_multicharacter"))
        assertEquals(null, service.schemaOf(server).table(CharacterSlotsEntity), "no slot table until the owner picks")
    }

    @Test
    fun `with the started resources reported the bridge decides`() {
        val server = GameServer(key = "test", name = "Test").apply {
            resources = RunningResources.write(listOf(RunningResource("es_extended"), RunningResource("ZSX_Multicharacter")))
        }
        val choice = service(server).choice(server)

        assertTrue(choice.conflicts.isEmpty())
        assertEquals(listOf("zsx_multicharacter"), choice.scripts.map { it.key }.filter { it.endsWith("multicharacter") })
    }

    @Test
    fun `only exclusive entities conflict`() {
        val layers = listOf("esx_multicharacter", "zsx_multicharacter", "ox_inventory", "lb-phone").map { profiles.script(it)!! }
        val conflicts = ProfileConflict.among(layers)
        assertEquals(listOf(CharacterSlotsEntity.key), conflicts.map { it.entity })
        assertTrue(ProfileConflict.among(layers.drop(1)).isEmpty())
    }
}
