package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.testcontainers.junit.jupiter.Testcontainers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** „Passende Spalten vorschlagen" against a real MariaDB: counted first, sorted by hits, without snapshots and cascades. */
@Testcontainers(disabledWithoutDocker = true)
class GameReferenceSuggestDbTest {
    private val profiles = SchemaProfiles()

    @Test
    fun `phone number columns are ranked by hits, snapshot tables and cascaded foreign keys left out`() {
        val dataSource = GameTestDatabases.dataSource("suggest")
        val catalog = GameDatabaseCatalogReader.fromDataSource(dataSource)
        val schema = GameSchema(listOf(profiles.framework("esx")!!, profiles.script("lb-phone")!!))

        val suggestions = GameReferenceSuggest.run(ReferenceKind.PHONE_NUMBER, schema, catalog, GameSql.context(dataSource, SQLDialect.MARIADB))

        assertEquals(
            listOf(
                "zzz_calls.caller_number" to 2,
                "zerio-bossmenu-transactions.target_number" to 1,
                "zzz_calls.callee_number" to 1,
                "aaa_contacts.contact_number" to 0,
            ),
            suggestions.map { it.label to it.hits },
            "late tables are counted too and come first when they hit; a table name with `-` is read like any other",
        )
        assertFalse(suggestions.any { it.table == "zzz_calls_backup" }, "snapshot tables like in the plate scan")
        assertFalse(suggestions.any { it.table == "mmm_messages" }, "the foreign key with ON UPDATE CASCADE follows on its own")
        assertFalse(suggestions.any { it.label == "phone_phones.phone_number" }, "the source column itself")
    }

    @Test
    fun `names with a hyphen and a hash run quoted on MariaDB`() {
        val sql = GameSql.context(GameTestDatabases.dataSource("suggest"), SQLDialect.MARIADB)
        val table = SqlIdentifier.of("zerio-bossmenu-transactions")
        val column = DSL.field(DSL.name(table.name, SqlIdentifier.of("#").name), Int::class.javaObjectType)
        assertEquals(1, sql.selectCount().from(GameSql.table(table)).where(column.eq(2)).fetchOne(0, Int::class.javaObjectType))
    }
}
