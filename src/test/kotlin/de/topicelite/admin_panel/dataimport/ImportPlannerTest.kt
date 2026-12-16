package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelLanguage
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Preview numbers: new, already there, not assignable, left out — on the synthetic `playersDB.json`. */
class ImportPlannerTest {

    private val now = LocalDateTime.of(2026, 12, 2, 12, 0)
    private val records = TxAdminFiles.readPlayersDb(javaClass.getResourceAsStream("/dataimport/playersDB.json")!!.readBytes())
    private val all = ImportOptions(kinds = ImportKind.entries.toSet())

    /** Anna (license aaa111) is already a panel user; nothing was imported before. */
    private fun planner(known: KnownEntries = KnownEntries()) =
        ImportPlanner(IdentityIndex(mapOf("license:aaa111" to setOf(10L), "discord:100000000000000001" to setOf(10L))), known, now)

    @Test
    fun `fresh panel with one known player`() {
        val preview = planner().preview(records, all)

        assertEquals(records.size, preview.total)
        // Anna exists, Clara has a Discord id (created), Bernd has none (not assignable).
        assertEquals(1, preview.count(ImportKind.PLAYER, RecordOutcome.EXISTING))
        assertEquals(1, preview.count(ImportKind.PLAYER, RecordOutcome.NEW))
        assertEquals(1, preview.count(ImportKind.PLAYER, RecordOutcome.UNMATCHED))
        // Anna's ban and note hang on her; Clara's temporary ban carries only her license and finds the
        // player that her own entry creates first.
        assertEquals(1, preview.count(ImportKind.BAN, RecordOutcome.NEW))
        assertEquals(1, preview.count(ImportKind.NOTE, RecordOutcome.NEW))
        assertEquals(1, preview.count(ImportKind.TEMP_BAN, RecordOutcome.NEW))
        assertEquals(2, preview.count(ImportKind.WARN, RecordOutcome.UNMATCHED), "Bernd has no Discord id, the other license is unknown")
        assertEquals(4, preview.newCount)
        assertEquals(3, preview.unmatchedCount)
        assertEquals(3, preview.samples[RecordOutcome.UNMATCHED]?.size)
        assertTrue(preview.hasWork)
    }

    @Test
    fun `without the player entry a ban with only an unknown license is not assignable`() {
        val claraBan = records.first { it.kind == ImportKind.TEMP_BAN }
        val preview = planner().preview(listOf(claraBan), all)
        assertEquals(1, preview.count(ImportKind.TEMP_BAN, RecordOutcome.UNMATCHED))
        assertEquals(false, preview.hasWork)
    }

    @Test
    fun `entries already imported are skipped, repeats inside the source too`() {
        val known = KnownEntries(listOf(KnownEntries.key(ImportKind.BAN, "BBBB-0001")))
        val preview = planner(known).preview(records, all)
        assertEquals(1, preview.count(ImportKind.BAN, RecordOutcome.EXISTING))

        val twice = planner().preview(listOf(records.first { it.kind == ImportKind.BAN }, records.first { it.kind == ImportKind.BAN }), all)
        assertEquals(1, twice.count(ImportKind.BAN, RecordOutcome.NEW))
        assertEquals(1, twice.count(ImportKind.BAN, RecordOutcome.EXISTING))
    }

    @Test
    fun `discord 0 or a negative id marks the whole entry invalid`() {
        val zero = ImportRecord(ImportKind.PLAYER, "p0", listOf("discord:0", "license:new000"), playerName = "Zero")
        val negative = ImportRecord(ImportKind.PLAYER, "p1", listOf("discord:-5"), playerName = "Negative")
        // Known license, but the invalid Discord id still decides: nothing is added to Anna
        val known = ImportRecord(ImportKind.BAN, "b1", listOf("license:aaa111", "discord:0"), reason = "x")
        val valid = ImportRecord(ImportKind.PLAYER, "p2", listOf("discord:100000000000000009"), playerName = "Valid")

        val preview = planner().preview(listOf(zero, negative, known, valid), all)

        assertEquals(2, preview.count(ImportKind.PLAYER, RecordOutcome.INVALID))
        assertEquals(1, preview.count(ImportKind.BAN, RecordOutcome.INVALID))
        assertEquals(1, preview.count(ImportKind.PLAYER, RecordOutcome.NEW))
        assertEquals(3, preview.invalidCount)
        assertEquals(3, preview.samplesOf(RecordOutcome.INVALID).size)
        assertEquals(null, zero.discordId, "0 is no Discord id")
        assertEquals(null, negative.discordId)
        assertEquals(100000000000000009L, valid.discordId)
    }

    @Test
    fun `a shared cfx account does not merge two players`() {
        // Real txAdmin data: two players with their own license and Discord id share one fivem: id.
        val first = ImportRecord(ImportKind.PLAYER, "player:p1", listOf("license:p1", "discord:200000000000000001", "fivem:42"))
        val second = ImportRecord(ImportKind.PLAYER, "player:p2", listOf("license:p2", "discord:200000000000000002", "fivem:42", "fivem:43"))
        val warnOnShared = ImportRecord(ImportKind.WARN, "w1", listOf("fivem:42"), reason = "x")
        val warnOnSecond = ImportRecord(ImportKind.WARN, "w2", listOf("license:p2", "fivem:42"), reason = "x")

        val preview = planner().preview(listOf(first, second, warnOnShared, warnOnSecond), all)

        assertEquals(2, preview.count(ImportKind.PLAYER, RecordOutcome.NEW), "the second player is created, not added to the first")
        assertEquals(1, preview.count(ImportKind.WARN, RecordOutcome.CONFLICT), "only the shared id: both players fit")
        assertEquals(1, preview.count(ImportKind.WARN, RecordOutcome.NEW), "the license decides")
        assertEquals(1, preview.conflictCount)
    }

    @Test
    fun `strong identifiers decide, shared ones only without them`() {
        val index = IdentityIndex(mapOf(
            "license:aaa111" to setOf(10L), "discord:100000000000000001" to setOf(10L), "steam:s1" to setOf(10L),
            "license:bbb222" to setOf(11L), "discord:100000000000000002" to setOf(11L), "steam:s2" to setOf(11L), "xbl:shared" to setOf(10L, 11L),
        ))
        fun match(vararg ids: String) = index.match(ImportRecord(ImportKind.BAN, "x", ids.toList()))

        assertEquals(Match.User(10L), match("license:aaa111", "steam:s2"), "license wins over a shared id of somebody else")
        assertEquals(Match.Conflict(setOf(10L, 11L)), match("license:aaa111", "discord:100000000000000002"), "license and Discord disagree")
        assertEquals(Match.User(11L), match("license:new", "discord:100000000000000002"), "new license of a known Discord user")
        assertEquals(Match.User(10L), match("steam:s1"), "only shared ids, one user")
        assertEquals(Match.Conflict(setOf(10L, 11L)), match("xbl:shared"))
        assertEquals(Match.None, match("discord:100000000000000009", "steam:s1"), "own unknown Discord id: another person")
        assertEquals(Match.Conflict(setOf(10L)), match("license:unknown", "steam:s1"), "unknown license next to somebody else's Steam")
        assertEquals(Match.None, match("license:unknown"))
    }

    @Test
    fun `players the preview creates keep apart`() {
        val first = ImportRecord(ImportKind.PLAYER, "p1", listOf("license:n1", "discord:300000000000000001"))
        val second = ImportRecord(ImportKind.PLAYER, "p2", listOf("license:n2", "discord:300000000000000002"))
        val both = ImportRecord(ImportKind.BAN, "b1", listOf("license:n1", "discord:300000000000000002"), reason = "x")

        val preview = planner().preview(listOf(first, second, both), all)
        assertEquals(1, preview.count(ImportKind.BAN, RecordOutcome.CONFLICT), "same result as the run, where both get their own id")
    }

    @Test
    fun `options leave entries out`() {
        val onlyActive = planner().preview(records, all.copy(onlyActive = true))
        assertEquals(1, onlyActive.count(ImportKind.TEMP_BAN, RecordOutcome.FILTERED), "revoked temporary ban")

        val onlyBans = planner().preview(records, ImportOptions(kinds = setOf(ImportKind.BAN)))
        assertEquals(onlyBans.total - 1, onlyBans.filteredCount)

        val range = planner().preview(records, all.copy(from = LocalDate.of(2025, 11, 1)))
        assertEquals(1, range.count(ImportKind.BAN, RecordOutcome.FILTERED), "ban from October 2025 is outside the range")
        assertEquals(0, range.count(ImportKind.PLAYER, RecordOutcome.FILTERED), "players have no date and are never filtered by it")
    }

    @Test
    fun `reasons get the prefix and the remark`() {
        val options = ImportOptions(kinds = setOf(ImportKind.BAN), reasonPrefix = "[Import txAdmin]")
        val record = ImportRecord(ImportKind.BAN, "1", emptyList(), reason = "Cheating", remark = "WaveShield Import")
        val english = PanelMessages(PanelMessageSource())
        val text: (UiMessage) -> String = { english.get(it, PanelLanguage.ENGLISH.locale) }
        assertEquals("[Import txAdmin] Cheating\n\nWaveShield Import", options.reasonOf(record, text))
        // The panel's own words come in the language it is given (the system language), a token remark too
        assertTrue(options.reasonOf(record.copy(reason = " "), text).contains("No reason given"))
        assertTrue(options.reasonOf(record.copy(remark = DiscordImportSource.UNKNOWN_AUTHOR), text).contains("audit log"))
    }

    @Test
    fun `an example shows the discord identifier first and counts the ones left out`() {
        val player = ImportRecord(
            ImportKind.PLAYER, "player:x",
            listOf("license:abc", "xbl:1", "live:2", "fivem:3", "discord:100000000000000009"),
        )
        val sample = planner().preview(listOf(player), ImportOptions(kinds = setOf(ImportKind.PLAYER)))
            .samplesOf(RecordOutcome.NEW).single()

        assertEquals("discord:100000000000000009, license:abc, xbl:1", sample.identifiers)
        assertEquals(2, sample.moreIdentifiers)
    }

    @Test
    fun `a source with only known players offers an update, not an import`() {
        val same = ImportRecord(ImportKind.PLAYER, "player:a", listOf("license:aaa111", "discord:100000000000000001"))
        val nothingNew = planner().preview(listOf(same), all)
        assertEquals(0, nothingNew.newCount)
        assertEquals(1, nothingNew.existingPlayers)
        assertEquals(0, nothingNew.playerUpdates, "every identifier is known for Anna")
        assertTrue(nothingNew.onlyUpdates)

        val more = ImportRecord(ImportKind.PLAYER, "player:a2", listOf("license:aaa111", "steam:11000010000000a"))
        val withSteam = planner().preview(listOf(more, more.copy(externalId = "player:a3")), all)
        assertEquals(1, withSteam.playerUpdates, "the second entry brings nothing the first did not")
        assertTrue(withSteam.onlyUpdates)

        assertFalse(planner().preview(records, all).onlyUpdates, "new entries: a normal import")
    }

    @Test
    fun `an empty source gives nothing to start`() {
        val preview = planner().preview(emptyList(), all)
        assertEquals(0, preview.total)
        assertFalse(preview.hasWork)
    }

    @Test
    fun `long external ids compare by their stored length`() {
        val long = "x".repeat(300)
        val known = KnownEntries(listOf(KnownEntries.key(ImportKind.WARN, long.take(ImportRecord.MAX_EXTERNAL_ID))))
        assertTrue(ImportRecord(ImportKind.WARN, long, emptyList()) in known)
    }
}
