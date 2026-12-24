package de.topicelite.admin_panel.dataimport

import java.time.LocalDateTime

/**
 * Identifier → panel users, held in memory for one preview or run: a file with tens of thousands of
 * entries would otherwise cost several queries each. A run [register]s every player it creates, so a
 * second entry of the same new player finds it.
 */
class IdentityIndex(entries: Map<String, Set<Long>> = emptyMap()) {
    private val users: MutableMap<String, MutableSet<Long>> = entries.mapValuesTo(HashMap()) { it.value.toMutableSet() }

    fun usersOf(identifiers: Collection<String>): Set<Long> = identifiers.flatMapTo(LinkedHashSet()) { users[it].orEmpty() }

    fun userOfDiscord(discordId: Long): Long? = users["discord:$discordId"]?.firstOrNull()

    /**
     * The panel user [record] belongs to. `license:` and `discord:` decide: pointing to two users is a
     * [Match.Conflict]. The shareable identifiers (Steam, Cfx.re, Xbox, Microsoft, `license2`) count only
     * when the record carries no strong one: real data has two players on one Cfx.re account. A record
     * whose own Discord id is unknown is somebody else than the users its shared identifiers point to
     * (every panel user has a Discord id) — [Match.None], so it creates its own player; an unknown license
     * without Discord id next to shared matches is a [Match.Conflict].
     */
    fun match(record: ImportRecord): Match {
        val strong = record.strongIdentifiers
        val byStrong = usersOf(strong)
        if (byStrong.size > 1) return Match.Conflict(byStrong)
        byStrong.singleOrNull()?.let { return Match.User(it) }
        val byShared = usersOf(record.identifiers - strong.toSet())
        return when {
            byShared.isEmpty() || record.discordId != null -> Match.None
            strong.isEmpty() && byShared.size == 1 -> Match.User(byShared.single())
            else -> Match.Conflict(byShared)
        }
    }

    /** Whether [identifiers] hold one the panel does not have for [userId] yet (only the kinds a player stores). */
    fun addsIdentifiers(userId: Long, identifiers: Collection<String>): Boolean =
        identifiers.any { it.substringBefore(':') + ":" in STORED_PREFIXES && userId !in users[it].orEmpty() }

    fun register(userId: Long, identifiers: Collection<String>) {
        identifiers.forEach { users.getOrPut(it) { HashSet() }.add(userId) }
    }
}

/** Identifier kinds a panel player keeps (`ImportWriter.collectionOf`); the Discord id belongs to the user itself. */
private val STORED_PREFIXES = setOf("license:", "license2:", "steam:", "fivem:", "xbl:", "live:")

/** Result of [IdentityIndex.match]. */
sealed interface Match {
    data object None : Match
    data class User(val id: Long) : Match
    data class Conflict(val users: Set<Long>) : Match
}

/** Entries the panel already has, as `KIND|externalId` ([key]). */
class KnownEntries(keys: Collection<String> = emptyList()) {
    private val keys = keys.toHashSet()

    operator fun contains(record: ImportRecord): Boolean = key(record) in keys

    fun add(record: ImportRecord) { keys.add(key(record)) }

    companion object {
        fun key(record: ImportRecord): String = key(record.kind, record.externalId)
        fun key(kind: ImportKind, externalId: String): String = "${kind.name}|${externalId.take(ImportRecord.MAX_EXTERNAL_ID)}"
    }
}

/**
 * One example row of the preview. Empty [identifiers] and missing [text] are worded by the page; [moreIdentifiers]
 * counts the identifiers left out of [identifiers], so a shortened list never looks complete.
 */
data class SampleRow(
    val kind: ImportKind,
    val name: String,
    val identifiers: String,
    val text: String?,
    val at: LocalDateTime?,
    /** Players only: play time in whole hours, shown when there is no [text]. */
    val playTimeHours: Long? = null,
    val moreIdentifiers: Int = 0,
)

/** Result of a dry run: counts per kind and outcome, plus a few examples per outcome. Writes nothing. */
data class ImportPreview(
    val total: Int,
    val counts: Map<ImportKind, Map<RecordOutcome, Int>>,
    val samples: Map<RecordOutcome, List<SampleRow>>,
    /** New sanctions without a known author (Discord: older than the audit log). */
    val withoutAuthor: Int,
    /** Known players ("already there") whose entry carries identifiers the panel does not have for them yet. */
    val playerUpdates: Int = 0,
) {
    fun count(outcome: RecordOutcome): Int = counts.values.sumOf { it[outcome] ?: 0 }
    fun count(kind: ImportKind, outcome: RecordOutcome): Int = counts[kind]?.get(outcome) ?: 0

    /**
     * Examples of [outcome] for the template. Not `samples[o]` there: SpEL reads a bare word in the
     * index as a string key ("o"), so the lookup would fail and the preview page break.
     */
    fun samplesOf(outcome: RecordOutcome): List<SampleRow> = samples[outcome].orEmpty()
    val kinds: List<ImportKind> get() = counts.keys.sortedBy { it.ordinal }
    val newCount: Int get() = count(RecordOutcome.NEW)
    val existingCount: Int get() = count(RecordOutcome.EXISTING)
    val unmatchedCount: Int get() = count(RecordOutcome.UNMATCHED)
    val conflictCount: Int get() = count(RecordOutcome.CONFLICT)
    val invalidCount: Int get() = count(RecordOutcome.INVALID)
    val filteredCount: Int get() = count(RecordOutcome.FILTERED)

    /** Something to write: new entries, or known players that get missing identifiers. */
    val hasWork: Boolean get() = newCount > 0 || existingPlayers > 0
    val existingPlayers: Int get() = count(ImportKind.PLAYER, RecordOutcome.EXISTING)

    /**
     * Nothing new, only known players to bring up to date (missing identifiers, names, play time). The page says so
     * and words the start as such, so a repeated upload is not taken for an import.
     */
    val onlyUpdates: Boolean get() = newCount == 0 && hasWork
}

/**
 * Decides per record what an import would do. Pure logic, shared by the preview and the run, so both
 * count the same way. Players are found only through their identifiers; a record without a match can
 * still create a player when it carries a Discord id (every panel user is a Discord user). A record with
 * `discord:0` or a negative id is invalid and skipped as a whole, whatever else it carries.
 *
 * One planner per preview: it adds what it counts to [index] and [known], so give it fresh ones.
 */
class ImportPlanner(
    private val index: IdentityIndex,
    private val known: KnownEntries,
    private val now: LocalDateTime,
) {
    fun classify(record: ImportRecord, options: ImportOptions): RecordOutcome = when {
        !options.accepts(record, now) -> RecordOutcome.FILTERED
        record.hasInvalidDiscordId -> RecordOutcome.INVALID
        record.kind.sanction && record in known -> RecordOutcome.EXISTING
        else -> when (index.match(record)) {
            is Match.Conflict -> RecordOutcome.CONFLICT
            is Match.User -> if (record.kind.sanction) RecordOutcome.NEW else RecordOutcome.EXISTING
            Match.None -> if (record.discordId != null) RecordOutcome.NEW else RecordOutcome.UNMATCHED
        }
    }

    /** Stand-in ids for players the preview would create (nothing is written), one each so that conflicts show. */
    private var nextNewPlayer = -1L

    /**
     * Dry run over all records. Repeats inside the same source count as "already present" from the second
     * one on, just like the run skips them.
     */
    fun preview(records: List<ImportRecord>, options: ImportOptions, samplesPerOutcome: Int = 5): ImportPreview {
        val counts = linkedMapOf<ImportKind, MutableMap<RecordOutcome, Int>>()
        val samples = linkedMapOf<RecordOutcome, MutableList<SampleRow>>()
        var withoutAuthor = 0
        var playerUpdates = 0
        records.forEach { record ->
            val outcome = classify(record, options)
            counts.getOrPut(record.kind) { linkedMapOf() }.merge(outcome, 1, Int::plus)
            if (outcome == RecordOutcome.EXISTING && record.kind == ImportKind.PLAYER) {
                (index.match(record) as? Match.User)?.let { match ->
                    if (index.addsIdentifiers(match.id, record.identifiers)) playerUpdates++
                    index.register(match.id, record.identifiers)
                }
            }
            if (outcome == RecordOutcome.NEW) {
                if (record.kind.sanction) known.add(record)
                if (record.kind.sanction && record.author == null && record.authorDiscordId == null) withoutAuthor++
                if (record.discordId != null && index.match(record) == Match.None) index.register(nextNewPlayer--, record.identifiers)
            }
            val list = samples.getOrPut(outcome) { mutableListOf() }
            if (outcome != RecordOutcome.FILTERED && list.size < samplesPerOutcome) list += sample(record)
        }
        return ImportPreview(records.size, counts, samples, withoutAuthor, playerUpdates)
    }

    private fun sample(record: ImportRecord): SampleRow {
        // Discord first: whether a player can be created depends on it
        val ids = record.identifiers.sortedBy { if (it.startsWith("discord:")) 0 else 1 }
        return SampleRow(
            kind = record.kind,
            name = record.playerName ?: "—",
            identifiers = ids.take(SAMPLE_IDENTIFIERS).joinToString(", "),
            moreIdentifiers = (ids.size - SAMPLE_IDENTIFIERS).coerceAtLeast(0),
            text = record.reason?.take(140),
            at = record.createdAt ?: record.firstJoin,
            playTimeHours = if (record.kind == ImportKind.PLAYER) (record.playTimeMinutes ?: 0) / 60 else null,
        )
    }

    private companion object {
        const val SAMPLE_IDENTIFIERS = 3
    }
}
