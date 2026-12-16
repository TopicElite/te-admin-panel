package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import java.time.LocalDate
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Character queries through the mapping, against the ESX and QBCore mini schemas. */
@Testcontainers(disabledWithoutDocker = true)
class GameCharacterRepositoryDbTest {
    private val profiles = SchemaProfiles()

    private fun session(database: String, vararg layers: String): GameSession {
        val ds = GameTestDatabases.dataSource(database)
        val framework = profiles.framework(layers.first())!!
        return GameSession(GameSql.context(ds, SQLDialect.MARIADB), GameSchema(listOf(framework) + layers.drop(1).map { if (it == "test_garage") TestProfiles.garage else profiles.script(it)!! }))
    }

    private val esx get() = session("esx", "esx", "test_garage", "lb-phone", "ox_inventory")

    @Test
    fun `ESX list search filters case-insensitively, sorts by last and first name and labels the job`() {
        val all = CharacterQueries.search(esx, CharacterFilter(), 10, 0, CharacterDetail.LIST)!!
        assertEquals(listOf("Anna", "Bert", "Clara"), all.map { it.firstName })
        val adler = CharacterQueries.search(esx, CharacterFilter(lastName = "adl"), 10, 0, CharacterDetail.LIST)!!
        assertEquals(2, adler.size)
        assertEquals("Polizei", adler.first().jobLabel)
        assertEquals("2026-11-30 20:15:00", adler.first().lastSeen)
        assertEquals(2L, CharacterQueries.count(esx, CharacterFilter(lastName = "ADLER")))
        assertEquals(1L, CharacterQueries.count(esx, CharacterFilter(licenseHash = "bbbb2222")))
        assertEquals(listOf("Bert"), CharacterQueries.search(esx, CharacterFilter(), 1, 1, CharacterDetail.LIST)!!.map { it.firstName })
    }

    @Test
    fun `ESX detail reads money from the accounts JSON, the rank label and the phone`() {
        val anna = CharacterQueries.find(esx, CharacterId("char1:aaaa1111"))!!
        assertEquals(5000L, anna.bank)
        assertEquals(250L, anna.cash)
        assertEquals(0L, anna.blackMoney)
        assertEquals(2, anna.jobGrade)
        assertEquals("Sergeant", anna.jobGradeLabel)
        assertEquals("5551234", anna.phoneNumber)
        assertEquals("01/02/1990", anna.dateOfBirth)
        assertEquals(LocalDate.of(1990, 2, 1), anna.birthDate)
        assertEquals("05/06/1991", CharacterQueries.dateOfBirthText(esx.schema, LocalDate.of(1991, 6, 5)))
        assertNull(CharacterQueries.find(esx, CharacterId("char9:aaaa1111")))
        assertEquals(listOf("char1:aaaa1111", "char2:aaaa1111"), CharacterQueries.findByLicenseHash(esx, "aaaa1111")!!.map { it.id.value })
    }

    @Test
    fun `QBCore reads name, job and money out of the JSON columns`() {
        val qb = session("qbcore", "qbcore")
        val dora = CharacterQueries.find(qb, CharacterId("ABC12345"))!!
        assertEquals("Dora", dora.firstName)
        assertEquals("Decker", dora.lastName)
        assertEquals("police", dora.job)
        assertEquals(1, dora.jobGrade)
        assertEquals(4200L, dora.bank)
        assertEquals(LocalDate.of(1995, 4, 4), dora.birthDate)
        assertEquals("1991-06-05", CharacterQueries.dateOfBirthText(qb.schema, LocalDate.of(1991, 6, 5)))
        assertEquals("cccc3333", dora.licenseHash)
        assertNull(dora.blackMoney)
        assertEquals("Police", dora.jobLabel, "copy of the label in players.job, QBCore has no job table")
        assertEquals("Officer", dora.jobGradeLabel)
        assertEquals("5559876", dora.phoneNumber, "number out of charinfo")
        assertEquals(1, CharacterQueries.findByLicenseHash(qb, "cccc3333")!!.size)
        assertEquals(1, CharacterQueries.search(qb, CharacterFilter(firstName = "dor"), 10, 0, CharacterDetail.LIST)!!.size)
    }

    @Test
    fun `jobs and ranks come from the job tables on ESX, QBCore has none`() {
        assertEquals(listOf("Arbeitslos", "Polizei", "Werkstatt"), JobQueries.all(esx)!!.map { it.label })
        assertEquals(listOf(GameJobGrade(2, "Sergeant")), JobQueries.grades(esx, "police"))
        assertEquals(emptyList(), JobQueries.grades(esx, "nope"))
        assertNull(JobQueries.all(session("qbcore", "qbcore")))
    }

    @Test
    fun `several keys in one query, search by full name or key`() {
        val found = CharacterQueries.findAll(esx, listOf(CharacterId("char1:aaaa1111"), CharacterId("char1:bbbb2222"), CharacterId("char7:ffff")))!!
        assertEquals(setOf("Anna", "Clara"), found.map { it.firstName }.toSet())
        assertEquals("Sergeant", found.single { it.firstName == "Anna" }.jobGradeLabel)
        assertEquals(listOf("Anna", "Bert"), CharacterQueries.searchByNameOrKey(esx, "ADLER", 20)!!.map { it.firstName })
        assertEquals(listOf("Anna"), CharacterQueries.searchByNameOrKey(esx, "anna adl", 20)!!.map { it.firstName })
        assertEquals(listOf("Clara"), CharacterQueries.searchByNameOrKey(esx, "bbbb22", 20)!!.map { it.firstName })

        val qb = session("qbcore", "qbcore")
        assertEquals(listOf("ABC12345"), CharacterQueries.searchByNameOrKey(qb, "dora deck", 20)!!.map { it.id.value })
        assertEquals(listOf("Dora"), CharacterQueries.findAll(qb, listOf(CharacterId("ABC12345")))!!.map { it.firstName })
    }

    @Test
    fun `updates write plain columns on ESX and JSON_SET on QBCore`() {
        val id = CharacterId("char1:bbbb2222")
        assertEquals(1, CharacterQueries.update(esx, id, mapOf(CharacterEntity.firstName to "Carla", CharacterEntity.lastName to "Zahn")))
        assertEquals("Carla Zahn", CharacterQueries.find(esx, id)!!.let { "${it.firstName} ${it.lastName}" })
        CharacterQueries.update(esx, id, mapOf(CharacterEntity.firstName to "Clara", CharacterEntity.lastName to "Zander"))

        val qb = session("qbcore", "qbcore")
        val dora = CharacterId("ABC12345")
        assertEquals(1, CharacterQueries.update(qb, dora, mapOf(CharacterEntity.firstName to "Dorothea", CharacterEntity.dateOfBirth to "1995-05-05")))
        val after = assertNotNull(CharacterQueries.find(qb, dora))
        assertEquals("Dorothea", after.firstName)
        assertEquals("1995-05-05", after.dateOfBirth)
        assertEquals("Decker", after.lastName, "the rest of charinfo stays")
        CharacterQueries.update(qb, dora, mapOf(CharacterEntity.firstName to "Dora", CharacterEntity.dateOfBirth to "1995-04-04"))
    }
}
