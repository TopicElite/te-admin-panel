package de.topicelite.admin_panel.gameschema

import org.jooq.DSLContext
import org.jooq.exception.DataAccessException
import org.jooq.impl.DSL

/**
 * A column that might hold a value of [kind]: its name looks like it, and [hits] of the sampled values
 * ([GameReferenceSuggest.SAMPLES] real plates, numbers or character keys) stand in it as a whole value.
 * [hits] is `null` when the column could not be read.
 */
data class ReferenceSuggestion(val kind: ReferenceKind, val table: String, val column: String, val hits: Int?) {
    val label: String get() = "$table.$column"
}

/**
 * „Passende Spalten vorschlagen" on the database page: text columns whose name looks like a plate, phone number or
 * character key and that are not in the reference list yet, each checked against a few real values. Read only.
 *
 * Every candidate is counted first (one query per table, `COUNT(*) FILTER` per column), then the list is sorted by
 * hits and cut to [MAX_SUGGESTIONS] — cutting before counting hid every table late in the alphabet on large
 * databases. Left out: snapshot tables ([SnapshotTables], the same rule as the plate scan) and foreign-key columns
 * with `ON UPDATE CASCADE`, which follow the referenced value on their own.
 */
object GameReferenceSuggest {
    const val SAMPLES = 5
    const val MAX_SUGGESTIONS = 60

    private val TEXT_TYPES = setOf("varchar", "char", "tinytext", "text", "mediumtext", "longtext")

    private val NAME_HINTS = mapOf(
        ReferenceKind.PLATE to listOf("plate", "kennzeichen"),
        ReferenceKind.PHONE_NUMBER to listOf("phone", "number", "nummer", "tel"),
        ReferenceKind.CHARACTER_ID to listOf("identifier", "owner", "citizenid", "charid", "char_id"),
    )

    /** The mapped field whose values are sampled. */
    private val SOURCE = mapOf(
        ReferenceKind.PLATE to VehicleEntity.plate,
        ReferenceKind.PHONE_NUMBER to PhoneEntity.number,
        ReferenceKind.CHARACTER_ID to CharacterEntity.id,
    )

    fun run(kind: ReferenceKind, schema: GameSchema, catalog: GameDatabaseCatalog, sql: DSLContext): List<ReferenceSuggestion> {
        val source = schema.resolve(SOURCE.getValue(kind))
        val known = schema.references(kind).map { it.label.lowercase() }.toSet() + listOfNotNull(source?.label?.lowercase())
        val samples = source?.let { samples(it, sql) }.orEmpty()
        val candidates = candidates(kind, catalog, known + cascadedColumns(sql))
        return ranked(kind, candidates, hits(candidates, samples, sql))
    }

    /** Text columns with a telling name that are not listed yet, outside snapshot tables; not capped. */
    fun candidates(kind: ReferenceKind, catalog: GameDatabaseCatalog, known: Set<String>): List<CatalogColumn> {
        val hints = NAME_HINTS.getValue(kind)
        return catalog.allColumns
            .filter { it.dataType in TEXT_TYPES && SqlIdentifier.isValid(it.table) && SqlIdentifier.isValid(it.column) }
            .filter { !SnapshotTables.isSnapshot(it.table) }
            .filter { c -> hints.any { c.column.lowercase().contains(it) } }
            .filter { "${it.table}.${it.column}".lowercase() !in known }
    }

    /** Most hits first (unreadable ones last), then by name; at most [MAX_SUGGESTIONS]. */
    fun ranked(kind: ReferenceKind, candidates: List<CatalogColumn>, hits: Map<CatalogColumn, Int?>): List<ReferenceSuggestion> =
        candidates.map { ReferenceSuggestion(kind, it.table, it.column, hits[it]) }
            .sortedWith(compareByDescending<ReferenceSuggestion> { it.hits ?: -1 }.thenBy { it.label.lowercase() })
            .take(MAX_SUGGESTIONS)

    private fun samples(source: ResolvedField, sql: DSLContext): List<String> = try {
        val value = GameSql.text(source)
        sql.selectDistinct(value).from(GameSql.table(source.table)).where(value.isNotNull, value.ne("")).limit(SAMPLES)
            .fetch(0, String::class.java).filterNotNull()
    } catch (e: DataAccessException) {
        emptyList()
    }

    /**
     * `table.column` (lower case) of every foreign-key column with `ON UPDATE CASCADE`: the database rewrites it when
     * the referenced value changes, so it needs no reference entry. Empty when `information_schema` is not readable.
     */
    private fun cascadedColumns(sql: DSLContext): Set<String> = try {
        sql.resultQuery(
            """
            SELECT k.TABLE_NAME, k.COLUMN_NAME
            FROM information_schema.KEY_COLUMN_USAGE k
            JOIN information_schema.REFERENTIAL_CONSTRAINTS r
              ON r.CONSTRAINT_SCHEMA = k.CONSTRAINT_SCHEMA AND r.CONSTRAINT_NAME = k.CONSTRAINT_NAME
            WHERE k.TABLE_SCHEMA = DATABASE() AND k.REFERENCED_TABLE_NAME IS NOT NULL AND r.UPDATE_RULE = 'CASCADE'
            """.trimIndent()
        ).fetch().map { "${it.get(0, String::class.java)}.${it.get(1, String::class.java)}".lowercase() }.toSet()
    } catch (e: DataAccessException) {
        emptySet()
    }

    /** Hits per candidate, one query per table; `null` for the columns of a table that could not be read. */
    private fun hits(candidates: List<CatalogColumn>, samples: List<String>, sql: DSLContext): Map<CatalogColumn, Int?> {
        if (samples.isEmpty()) return candidates.associateWith { 0 }
        return candidates.groupBy { it.table }.flatMap { (table, columns) ->
            val counts: List<Int?> = try {
                val name = SqlIdentifier.of(table)
                val counters = columns.map { c ->
                    DSL.count().filterWhere(DSL.field(DSL.name(name.name, SqlIdentifier.of(c.column).name), String::class.java).`in`(samples))
                }
                val row = sql.select(counters).from(GameSql.table(name)).fetchOne()
                columns.indices.map { row?.get(it, Int::class.javaObjectType) }
            } catch (e: DataAccessException) {
                columns.map { null }
            }
            columns.zip(counts)
        }.toMap()
    }
}
