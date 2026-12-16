package de.topicelite.admin_panel.gameschema

/** A field as it ends up on one server, with the layer that decided it. */
data class ResolvedField(
    val field: GameField,
    val table: SqlIdentifier,
    val column: SqlIdentifier,
    val json: JsonPath?,
    val source: String,
    /** Text form of a date field; `null` = none named (the panel writes [DateFormat.ISO]). */
    val format: DateFormat? = null,
    /** Value translation named by the mapping; `null` = the field's defaults ([valueMap]). */
    val values: ValueMap? = null,
) {
    /** How stored values read as logical ones: the mapping's translation, else the defaults of the field. */
    val valueMap: ValueMap get() = values ?: ValueMap.defaultsOf(this.field)

    /** `table.column`, the form scans and messages use. */
    val label: String get() = "${table.name}.${column.name}"
}

/** How a field ended up unmapped: nobody mapped it, or a layer said it does not exist. */
data class UnmappedField(val field: GameField, val source: String?)

/**
 * The effective mapping of one server: the [layers] (framework profile, script profiles, own overrides) applied
 * bottom to top. Repositories read only from here; a name that is not in it never reaches SQL.
 */
class GameSchema(
    val layers: List<SchemaLayer>,
    /** Collation of the text columns (`table.column` lower case), as read with the catalog; empty in tests without one. */
    private val collations: Map<String, ColumnCollation> = emptyMap(),
) {
    val framework: SchemaLayer? get() = layers.firstOrNull { it.kind == LayerKind.FRAMEWORK }

    private val tables: Map<String, Pair<SqlIdentifier, String>> = buildMap {
        for (layer in layers) for ((entity, mapping) in layer.entities) {
            mapping.table?.let { put(entity, it to layer.key) }
        }
    }

    private val decisions: Map<String, Pair<FieldMapping, String>> = buildMap {
        for (layer in layers) for ((entity, mapping) in layer.entities) for ((field, fieldMapping) in mapping.fields) {
            put("$entity.$field", fieldMapping to layer.key)
        }
    }

    private val referenceEntries: List<ReferenceEntry> = run {
        val byId = linkedMapOf<String, ReferenceEntry>()
        for (layer in layers) {
            layer.removedReferences.forEach(byId::remove)
            layer.references.forEach { byId[it.id] = it.copy(source = layer.key) }
        }
        byId.values.toList()
    }

    /**
     * How the character key is built on this server: the topmost layer that names a format, else the default of the
     * framework profile ([CharacterIdFormat.defaultFor]).
     */
    val characterIdFormat: CharacterIdFormat
        get() = layers.lastOrNull { it.characterId != null }?.characterId ?: CharacterIdFormat.defaultFor(framework?.key)

    /** The layer that decided [characterIdFormat]; `null` = the framework default. */
    val characterIdSource: String? get() = layers.lastOrNull { it.characterId != null }?.key

    /**
     * Slots of a player without an own row in the slot table: the topmost layer that names them (a multicharacter
     * profile, or the server's own value). `null` = unknown, the page then says "default of the resource".
     */
    val defaultSlots: Int? get() = layers.lastOrNull { it.defaultSlots != null }?.defaultSlots

    /** The layer that decided [defaultSlots]; `null` without one. */
    val defaultSlotsSource: String? get() = layers.lastOrNull { it.defaultSlots != null }?.key

    /**
     * Trunk and glovebox as stash rows named after the plate (qb-inventory): the topmost layer that names them, and
     * only while the stash table holds name and content. `null` = the vehicle row carries them (or nothing does).
     */
    val vehicleStashes: VehicleStashNames?
        get() = layers.lastOrNull { it.vehicleStashes != null }?.vehicleStashes
            ?.takeIf { hasAll(StashEntity.name, StashEntity.data) }

    /** Name of the stash row behind [part] of [plate] where the vehicle row has no column for it; `null` otherwise. */
    fun vehicleStashName(part: VehiclePart, plate: String): String? {
        val column = if (part == VehiclePart.TRUNK) VehicleEntity.trunk else VehicleEntity.glovebox
        if (has(column)) return null
        return vehicleStashes?.nameOf(part, plate)
    }

    fun table(entity: GameEntity): SqlIdentifier? = tables[entity.key]?.first

    fun tableSource(entity: GameEntity): String? = tables[entity.key]?.second

    /** `null` when the field is not mapped on this server (or its entity has no table). */
    fun resolve(field: GameField): ResolvedField? {
        val table = tables[field.entity]?.first ?: return null
        val (mapping, source) = decisions[field.path] ?: return null
        return when (mapping) {
            is FieldMapping.Column -> ResolvedField(field, table, mapping.column, mapping.json, source, mapping.format, mapping.values)
            FieldMapping.Absent -> null
        }
    }

    fun has(field: GameField): Boolean = resolve(field) != null

    /** Collation of the column behind [field]; `null` when unknown (no catalog, not a text column). */
    fun collationOf(field: ResolvedField): ColumnCollation? = collations["${field.table.name.lowercase()}.${field.column.name.lowercase()}"]

    fun hasAll(vararg fields: GameField): Boolean = fields.all(::has)

    /** The raw decision for the page: what was chosen and by which layer. */
    fun decision(field: GameField): Pair<FieldMapping, String>? = decisions[field.path]

    fun unmapped(entity: GameEntity): List<UnmappedField> = entity.fields
        .filter { resolve(it) == null }
        .map { UnmappedField(it, decisions[it.path]?.second) }

    fun references(kind: ReferenceKind): List<ReferenceEntry> = referenceEntries.filter { it.kind == kind }

    val allReferences: List<ReferenceEntry> get() = referenceEntries

    companion object {
        val EMPTY = GameSchema(emptyList())
    }
}
