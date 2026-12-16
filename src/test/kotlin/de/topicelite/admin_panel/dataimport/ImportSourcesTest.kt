package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.time.SystemTime
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reading the sources: synthetic `playersDB.json`/`admins.json` and CSV/JSON files. */
class ImportSourcesTest {

    private fun resource(name: String): ByteArray = javaClass.getResourceAsStream("/dataimport/$name")!!.readBytes()

    @Test
    fun `playersDB yields players, notes, bans, temporary bans and warnings`() {
        val records = TxAdminFiles.readPlayersDb(resource("playersDB.json"))
        val byKind = records.groupBy { it.kind }

        assertEquals(3, byKind[ImportKind.PLAYER]?.size)
        assertEquals(1, byKind[ImportKind.NOTE]?.size)
        assertEquals(1, byKind[ImportKind.BAN]?.size)
        assertEquals(1, byKind[ImportKind.TEMP_BAN]?.size)
        assertEquals(2, byKind[ImportKind.WARN]?.size)
        assertTrue(records.none { it.externalId == "XXXX-0001" }, "unknown action types are skipped")

        val anna = records.first { it.kind == ImportKind.PLAYER && it.playerName == "Anna" }
        assertEquals("player:aaa111", anna.externalId)
        assertEquals(listOf("license:aaa111", "discord:100000000000000001", "steam:110000100000001"), anna.identifiers)
        assertEquals(100000000000000001L, anna.discordId)
        assertEquals(600L, anna.playTimeMinutes)
        assertEquals(listOf("2:hwid-anna"), anna.hardwareIds)

        val tempBan = byKind[ImportKind.TEMP_BAN]!!.single()
        assertEquals("BBBB-0002", tempBan.externalId)
        assertTrue(tempBan.revoked)
        assertEquals("Mod Max", tempBan.revokedBy)
        assertTrue(tempBan.expiresAt!!.isAfter(tempBan.createdAt))

        val ban = byKind[ImportKind.BAN]!!.single()
        assertFalse(ban.revoked)
        assertNull(ban.expiresAt)
        assertEquals("Mod Max", ban.author)
    }

    @Test
    fun `admins json maps names to Discord ids`() {
        val admins = TxAdminFiles.readAdmins(resource("admins.json"))
        assertEquals(listOf(TxAdminFiles.AdminAccount("Mod Max", 100000000000000099L), TxAdminFiles.AdminAccount("Ohne Discord", null)), admins)
    }

    @Test
    fun `broken txAdmin files are refused with a message`() {
        assertFailsWith<TxAdminFiles.InvalidFileException> { TxAdminFiles.readPlayersDb("kein json".toByteArray()) }
        assertFailsWith<TxAdminFiles.InvalidFileException> { TxAdminFiles.readPlayersDb("{}".toByteArray()) }
    }

    @Test
    fun `identifiers are cleaned`() {
        assertEquals(
            listOf("license:abc", "discord:1", "steam:2"),
            ImportRecord.cleanIdentifiers(listOf(" License:abc ", "discord:1", "ip:127.0.0.1", "steam:2", "license:abc", "steam:", "nothing")),
        )
    }

    @Test
    fun `CSV with semicolons, quotes and line breaks`() {
        val table = ImportTable.read(resource("bans.csv"))
        assertEquals(listOf("BanID", "License", "Discord", "Name", "Grund", "Admin", "Datum", "Ablauf", "Aufgehoben"), table.columns)
        assertEquals(4, table.rows.size)
        assertEquals("Cheating; Aimbot", table.rows[0]["Grund"])
        assertEquals("Mehrzeiliger\nGrund mit \"Zitat\"", table.rows[1]["Grund"])
    }

    @Test
    fun `CSV rows become records through the mapping`() {
        val table = ImportTable.read(resource("bans.csv"))
        val mapping = FieldMapping(sourceName = "altespanel", columns = FieldMapping.guess(table.columns) + mapOf(
            ImportField.EXTERNAL_ID to "BanID", ImportField.REVOKED to "Aufgehoben",
        ))
        assertEquals(emptyList(), mapping.problems(table))
        val records = mapping.toRecords(table)

        assertEquals("altespanel:1", records[0].externalId)
        assertEquals(ImportKind.BAN, records[0].kind)
        assertEquals(listOf("license:aaa111", "discord:100000000000000001"), records[0].identifiers)
        assertEquals(LocalDateTime.of(2026, 11, 12, 20, 15), records[0].createdAt)
        assertFalse(records[0].revoked)

        assertEquals(ImportKind.TEMP_BAN, records[1].kind, "a ban with expiry is a temporary ban")
        assertEquals(listOf("license:ccc333"), records[1].identifiers, "missing prefix is added")
        assertTrue(records[1].revoked)

        assertEquals(emptyList(), records[2].identifiers)
        assertEquals(records[0].externalId, records[3].externalId)
    }

    @Test
    fun `rows without id column are told apart by content`() {
        val table = ImportTable.read("license;reason\nlicense:a;eins\nlicense:a;zwei\nlicense:a;eins\n".toByteArray())
        val mapping = FieldMapping(kind = ImportKind.WARN, sourceName = "x", columns = mapOf(ImportField.LICENSE to "license", ImportField.REASON to "reason"))
        val ids = mapping.toRecords(table).map { it.externalId }
        assertNotEquals(ids[0], ids[1])
        assertEquals(ids[0], ids[2])
    }

    /** Older anti-cheat bans come in only this way since the follow-up import was removed. */
    @Test
    fun `exported anti-cheat bans keep their ban id`() {
        val table = ImportTable.read("ac_id;license;reason\n4711;license:w;Aimbot\n".toByteArray())
        val mapping = FieldMapping(sourceName = "waveshield", columns = FieldMapping.guess(table.columns))
        assertEquals("ac_id", mapping.columns[ImportField.ANTICHEAT_ID])
        val record = mapping.toRecords(table).single()
        assertEquals(ImportKind.BAN, record.kind)
        assertEquals("4711", record.antiCheatId)
        assertEquals(listOf("license:w"), record.identifiers)
    }

    @Test
    fun `JSON lists and nested fields`() {
        val table = ImportTable.read("""{"bans":[{"id":7,"player":{"license":"license:q","name":"Q"},"ids":["discord:5","steam:6"],"reason":null}]}""".toByteArray())
        assertEquals(listOf("id", "player.license", "player.name", "ids", "reason"), table.columns)
        assertEquals("discord:5,steam:6", table.rows.single()["ids"])
        assertEquals("", table.rows.single()["reason"])
    }

    @Test
    fun `mapping problems name what is missing`() {
        val table = ImportTable.read("a,b\n1,2\n".toByteArray())
        assertTrue(FieldMapping(columns = emptyMap()).problems(table).isNotEmpty(), "no identifier column")
        assertTrue(FieldMapping(sourceName = "mit leerzeichen", columns = mapOf(ImportField.LICENSE to "a")).problems(table).isNotEmpty())
        assertTrue(FieldMapping(columns = mapOf(ImportField.LICENSE to "fehlt")).problems(table).isNotEmpty())
        assertTrue(FieldMapping(kind = ImportKind.PLAYER, columns = mapOf(ImportField.LICENSE to "a")).problems(table).isNotEmpty())
    }

    @Test
    fun `mappings survive a JSON round trip`() {
        val mapping = FieldMapping(ImportKind.NOTE, "panel2", mapOf(ImportField.DISCORD to "uid", ImportField.REASON to "text"))
        assertEquals(mapping, FieldMapping.fromJson(mapping.toJson()))
        assertFailsWith<ImportProblem> { FieldMapping.fromJson("{kaputt") }
    }

    @Test
    fun `a downloaded mapping carries its name and loads back`() {
        val mapping = FieldMapping(ImportKind.BAN, "oldac", mapOf(ImportField.LICENSE to "license", ImportField.ANTICHEAT_ID to "ac_id"))
        val file = mapping.toExportJson("Old anti-cheat")
        assertEquals("Old anti-cheat", FieldMapping.nameIn(file))
        assertEquals(mapping, FieldMapping.fromJson(file))
        assertNull(FieldMapping.nameIn(mapping.toJson()), "older exports have no name")
        assertNull(FieldMapping.nameIn("{kaputt"))
    }

    @Test
    fun `times in the usual formats`() {
        // Times without offset are wall clock of the system time zone, the result is UTC
        SystemTime.use(ZoneId.of("Europe/Berlin"))
        try {
            val expected = LocalDateTime.of(2026, 11, 12, 19, 15)
            assertEquals(expected, FieldMapping.parseTime("12.11.2026 20:15"))
            assertEquals(expected, FieldMapping.parseTime("2026-11-12T20:15"))
            assertEquals(expected, FieldMapping.parseTime("2026-11-12 20:15:00"))
            assertEquals(expected, FieldMapping.parseTime("2026-11-12T19:15:00Z"), "an offset is kept as it is")
            assertEquals(LocalDateTime.of(2026, 11, 11, 23, 0), FieldMapping.parseTime("12.11.2026"), "a date starts at local midnight")
            assertEquals(FieldMapping.parseTime("1762000000"), FieldMapping.parseTime("1762000000000"), "seconds and milliseconds")
            assertNull(FieldMapping.parseTime("gestern"))
        } finally {
            SystemTime.use(SystemTime.UTC)
        }
    }

    @Test
    fun `empty or oversized tables are refused`() {
        assertFailsWith<ImportTable.InvalidTableException> { ImportTable.read(ByteArray(0)) }
        assertFailsWith<ImportTable.InvalidTableException> { ImportTable.read("[1,2]".toByteArray()) }
    }
}
