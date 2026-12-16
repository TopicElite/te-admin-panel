package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Check, detection and dry run against the ESX and QBCore mini schemas in a real MariaDB. */
@Testcontainers(disabledWithoutDocker = true)
class GameSchemaCheckDbTest {
    private val profiles = SchemaProfiles()

    private fun detected(catalog: GameDatabaseCatalog): GameSchema {
        val framework = profiles.frameworks.filter { it.detect.all(catalog::has) }.maxBy { it.detect.size }
        // Core profiles plus the test copy of the garage profile; profiles of script modules may be there or not.
        val scripts = (profiles.scripts.filter { it.key in TestProfiles.coreKeys } + TestProfiles.garage).filter { it.detect.all(catalog::has) }
        return GameSchema(listOf(framework) + scripts)
    }

    @Test
    fun `ESX with a garage script, ox_inventory, lb-phone, esx_multicharacter and esx_vehicleshop is detected and passes the check`() {
        val catalog = GameDatabaseCatalogReader.fromDataSource(GameTestDatabases.dataSource("esx"))
        val schema = detected(catalog)
        assertEquals("esx", schema.framework?.key)
        assertEquals(setOf("test_garage", "esx_multicharacter", "lb-phone", "ox_inventory", "esx_vehicleshop"), schema.layers.drop(1).map { it.key }.toSet())
        val result = GameSchemaCheck.run(schema, catalog)
        assertEquals(0, result.problems, result.entities.flatMap { e -> e.fields.filter { !it.status.ok } }.toString())
        assertTrue(result.references.first { it.entry.label == "vehicle_parking.tuning" }.exists)
        assertTrue(result.references.none { it.entry.label == "phone_phone_contacts.phone_number" && it.exists })
    }

    @Test
    fun `QBCore is detected, has no job table, and passes the check`() {
        val catalog = GameDatabaseCatalogReader.fromDataSource(GameTestDatabases.dataSource("qbcore"))
        val schema = detected(catalog)
        assertEquals("qbcore", schema.framework?.key)
        assertNull(schema.table(JobEntity))
        assertEquals(0, GameSchemaCheck.run(schema, catalog).problems)
    }

    @Test
    fun `an unmapped field warns only when the table has a column of its own name`() {
        val catalog = GameDatabaseCatalogReader.fromDataSource(GameTestDatabases.dataSource("qbcore"))
        val override = SchemaLayer("srv", "Eigene", LayerKind.OVERRIDE,
            entities = mapOf("vehicle" to EntityMapping(fields = mapOf("fuel" to FieldMapping.Absent))))
        val result = GameSchemaCheck.run(GameSchema(listOf(profiles.framework("qbcore")!!, override)), catalog)
        val fuel = result.entities.first { it.entity == VehicleEntity }.fields.first { it.field == VehicleEntity.fuel }
        assertTrue(fuel.unmappedCandidate, "fuel is absent, but player_vehicles.fuel exists")
        val blackMoney = result.entities.first { it.entity == CharacterEntity }.fields.first { it.field == CharacterEntity.blackMoney }
        assertTrue("money" in blackMoney.suggestions)
        assertFalse(blackMoney.unmappedCandidate, "only a similar name: a quiet hint")
    }

    @Test
    fun `a wrong column is reported with a suggestion`() {
        val catalog = GameDatabaseCatalogReader.fromDataSource(GameTestDatabases.dataSource("esx"))
        val override = SchemaLayer(
            "srv", "Eigene", LayerKind.OVERRIDE,
            entities = mapOf("character" to EntityMapping(fields = mapOf("firstName" to FieldMapping.Column(SqlIdentifier.of("first_name")), "jobGrade" to FieldMapping.Column(SqlIdentifier.of("firstname"))))),
        )
        val result = GameSchemaCheck.run(GameSchema(listOf(profiles.framework("esx")!!, override)), catalog)
        val character = result.entities.first { it.entity == CharacterEntity }
        val firstName = character.fields.first { it.field == CharacterEntity.firstName }
        assertEquals(CheckStatus.COLUMN_MISSING, firstName.status)
        assertEquals("firstname", firstName.suggestions.first())
        assertEquals(CheckStatus.TYPE_MISMATCH, character.fields.first { it.field == CharacterEntity.jobGrade }.status)
    }

    @Test
    fun `the dry run reads names and JSON values through jOOQ in the MariaDB dialect`() {
        val esx = GameTestDatabases.dataSource("esx")
        val esxSchema = detected(GameDatabaseCatalogReader.fromDataSource(esx))
        val dialect = esx.connection.use { GameSql.dialectOf(it.metaData.databaseProductName, it.metaData.databaseProductVersion) }
        assertEquals(SQLDialect.MARIADB, dialect)
        val characters = GameSchemaProbe.run(esxSchema, GameSql.context(esx, dialect)).first { it.entity == CharacterEntity }
        assertNull(characters.error)
        val bank = characters.columns.indexOf(CharacterEntity.bank)
        assertTrue(characters.rows.any { it[bank] == "5000" }, characters.rows.toString())

        val qb = GameTestDatabases.dataSource("qbcore")
        val qbSchema = detected(GameDatabaseCatalogReader.fromDataSource(qb))
        val players = GameSchemaProbe.run(qbSchema, GameSql.context(qb, dialect)).first { it.entity == CharacterEntity }
        assertNull(players.error)
        val row = players.rows.single()
        assertEquals("Dora", row[players.columns.indexOf(CharacterEntity.firstName)])
        assertEquals("1", row[players.columns.indexOf(CharacterEntity.jobGrade)])
    }
}
