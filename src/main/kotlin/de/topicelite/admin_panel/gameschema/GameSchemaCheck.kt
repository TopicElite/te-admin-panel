package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Result of one field. [badge] is the CSS modifier of its status badge: green only for a real match, a field that is
 * simply not mapped stays neutral (it is not a problem, but not a success either).
 */
enum class CheckStatus(val ok: Boolean, val badge: String) : Translatable {
    OK(true, "active"),
    NOT_MAPPED(true, "count"),
    MISSING_REQUIRED(false, "inactive"),
    TABLE_MISSING(false, "inactive"),
    COLUMN_MISSING(false, "inactive"),
    TYPE_MISMATCH(false, "inactive");

    override val labelKey: String get() = "game-schema.check.${name.lowercase().replace('_', '-')}"
}

data class FieldCheck(
    val field: GameField,
    val mapping: FieldMapping?,
    val source: String?,
    val status: CheckStatus,
    val actualType: String? = null,
    val suggestions: List<String> = emptyList(),
) {
    /**
     * Not mapped (or "not present" by a profile), but the table has a column of the field's own name (without case
     * and `_`): worth a warning, a profile may simply not know the column this server has (ESX
     * `owned_vehicles.body` from a garage script). Only similar names (`blackMoney` → `money`) stay a quiet hint.
     */
    val unmappedCandidate: Boolean
        get() = status == CheckStatus.NOT_MAPPED && suggestions.any { GameSchemaCheck.normalize(it) == GameSchemaCheck.normalize(this.field.key) }
}

data class EntityCheck(
    val entity: GameEntity,
    val table: SqlIdentifier?,
    val tableSource: String?,
    val tableExists: Boolean,
    val fields: List<FieldCheck>,
) {
    val problems: Int get() = fields.count { !it.status.ok }
}

data class ReferenceCheck(val entry: ReferenceEntry, val exists: Boolean)

data class SchemaCheckResult(val entities: List<EntityCheck>, val references: List<ReferenceCheck>) {
    val problems: Int get() = entities.sumOf { it.problems }
}

/**
 * Compares a server's mapping with its database (`information_schema`): per field ✓, table missing, column missing
 * or type mismatch, and for unmapped or missing fields the columns with a similar name. Reads nothing but the
 * catalog, so it runs against a live server without harm.
 */
object GameSchemaCheck {
    fun run(schema: GameSchema, catalog: GameDatabaseCatalog): SchemaCheckResult = SchemaCheckResult(
        entities = GameEntities.all.map { entity(schema, catalog, it) },
        references = schema.allReferences.map { ReferenceCheck(it, catalog.column(it.table.name, it.column.name) != null) },
    )

    private fun entity(schema: GameSchema, catalog: GameDatabaseCatalog, entity: GameEntity): EntityCheck {
        val table = schema.table(entity)
        val tableExists = table != null && catalog.hasTable(table.name)
        val fields = entity.fields.map { field ->
            val decision = schema.decision(field)
            val mapping = decision?.first
            val source = decision?.second
            val resolved = schema.resolve(field)
            when {
                resolved == null -> {
                    val status = if (field.required && table != null) CheckStatus.MISSING_REQUIRED else CheckStatus.NOT_MAPPED
                    FieldCheck(field, mapping, source, status, suggestions = if (tableExists) suggest(field.key, catalog, table.name) else emptyList())
                }
                !tableExists -> FieldCheck(field, mapping, source, CheckStatus.TABLE_MISSING)
                else -> {
                    val column = catalog.column(resolved.table.name, resolved.column.name)
                    when {
                        column == null -> FieldCheck(field, mapping, source, CheckStatus.COLUMN_MISSING, suggestions = suggest(resolved.column.name, catalog, resolved.table.name))
                        !typeFits(field, resolved, column) -> FieldCheck(field, mapping, source, CheckStatus.TYPE_MISMATCH, column.dataType)
                        else -> FieldCheck(field, mapping, source, CheckStatus.OK, column.dataType)
                    }
                }
            }
        }
        return EntityCheck(entity, table, schema.tableSource(entity), tableExists, fields)
    }

    /** A value inside JSON can only be checked by the dry run; the column has to hold text or JSON then. */
    private fun typeFits(field: GameField, resolved: ResolvedField, column: CatalogColumn): Boolean =
        if (resolved.json != null) column.dataType in FieldType.JSON.columnTypes else column.dataType in field.type.columnTypes

    /** Columns of [table] whose name resembles [name]: the same letters without `_`, contained, or a few edits apart. */
    fun suggest(name: String, catalog: GameDatabaseCatalog, table: String, limit: Int = 3): List<String> {
        val wanted = normalize(name)
        return catalog.columns(table)
            .map { it.column to distance(wanted, normalize(it.column)) }
            .filter { (column, d) -> d <= maxOf(2, wanted.length / 3) || normalize(column).contains(wanted) || wanted.contains(normalize(column)) && column.length >= 3 }
            .sortedBy { it.second }
            .take(limit)
            .map { it.first }
    }

    internal fun normalize(name: String) = name.lowercase().replace("_", "")

    private fun distance(a: String, b: String): Int {
        val previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            var diagonal = previous[0]
            previous[0] = i + 1
            for (j in b.indices) {
                val above = previous[j + 1]
                previous[j + 1] = minOf(above + 1, previous[j] + 1, diagonal + if (a[i] == b[j]) 0 else 1)
                diagonal = above
            }
        }
        return previous[b.length]
    }
}
