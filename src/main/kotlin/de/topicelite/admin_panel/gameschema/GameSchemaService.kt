package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.time.utcNow
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.RunningResources
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.event.TransactionalEventListener
import java.util.concurrent.ConcurrentHashMap

/** How the layers of a server were chosen, for the database page. */
data class SchemaChoice(
    val framework: SchemaLayer?,
    val frameworkReason: UiMessage,
    val scripts: List<SchemaLayer>,
    val scriptsDetected: Boolean,
    val reachable: Boolean,
    /** te_bridge reported the started resources ([GameServer.resources]); without, every profile is a guess. */
    val resourcesReported: Boolean = false,
    /** Per profile (frameworks, then scripts) what speaks for it, for the database page. */
    val detections: List<ProfileDetection> = emptyList(),
    /** Detected script profiles that exclude each other; none of them is used until the owner picks ([ProfileConflict]). */
    val conflicts: List<ProfileConflict> = emptyList(),
    /** Detected script profiles the owner left out while the choice stays automatic ([GameSchemaSelection.excludedScripts]). */
    val excluded: Set<String> = emptySet(),
) {
    fun detection(key: String): ProfileDetection? = detections.firstOrNull { it.layer.key == key }

    fun isExcluded(key: String): Boolean = key in excluded

    fun inConflict(key: String): Boolean = conflicts.any { c -> c.profiles.any { it.key == key } }
}

/**
 * Two or more detected script profiles map an entity only one script can own ([EXCLUSIVE_ENTITIES], e.g. the
 * character slots of `esx_multicharacter` and `zsx_multicharacter`). Without a choice none of them is taken: a guess
 * by file name would write the slots of one script into the table of the other.
 */
data class ProfileConflict(val entity: String, val profiles: List<SchemaLayer>) {
    companion object {
        /** Entities with exactly one source per server: two multicharacter scripts cannot both hold the slots. */
        val EXCLUSIVE_ENTITIES = setOf(CharacterSlotsEntity.key)

        fun among(detected: List<SchemaLayer>): List<ProfileConflict> = EXCLUSIVE_ENTITIES.mapNotNull { entity ->
            detected.filter { entity in it.entities }.takeIf { it.size > 1 }?.let { ProfileConflict(entity, it) }
        }
    }
}

/**
 * What speaks for one profile on a server: [running] = te_bridge reports one of its resources as started
 * (`null` when the profile names none or the bridge reported nothing), [tablesMatch] = the tables and columns of
 * `detect` exist (`null` without a `detect` list or without a readable database), [missing] = those that do not.
 */
data class ProfileDetection(
    val layer: SchemaLayer,
    val running: Boolean?,
    val runningResources: List<String>,
    val tablesMatch: Boolean?,
    val missing: List<String>,
) {
    /** Chosen when nothing is selected: by its resource where the bridge can tell, else by its tables. */
    val present: Boolean get() = running ?: (tablesMatch == true)

    /** Only the tables speak for it: the bridge reported nothing, or the profile names no resource. */
    val guessed: Boolean get() = running == null

    /** The resource runs, but tables or columns of the profile are missing. */
    val tablesMissing: Boolean get() = running == true && tablesMatch == false

    /** The tables exist, but te_bridge does not report the resource as started. */
    val notReported: Boolean get() = running == false && tablesMatch == true

    companion object {
        fun of(layer: SchemaLayer, running: Set<String>?, catalog: GameDatabaseCatalog?): ProfileDetection {
            val hits = layer.resources.filter { running?.contains(it) == true }
            val missing = if (catalog == null) emptyList() else layer.detect.filterNot(catalog::has)
            return ProfileDetection(
                layer = layer,
                running = if (running == null || layer.resources.isEmpty()) null else hits.isNotEmpty(),
                runningResources = hits,
                tablesMatch = if (catalog == null || layer.detect.isEmpty()) null else missing.isEmpty(),
                missing = missing,
            )
        }
    }
}

/**
 * The effective schema mapping of each server: framework profile, script profiles and the server's own overrides
 * (`docs/game-database.md`). Built on first use and kept until the server, its selection or its overrides
 * change. Every change is in `panel_audit_log` (kind `SERVER`, subject `<server>:schema…`).
 */
@Service
class GameSchemaService(
    private val profiles: SchemaProfiles,
    private val catalogReader: GameDatabaseCatalogReader,
    private val selections: GameSchemaSelectionRepository,
    private val overrides: GameSchemaOverrideRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val primary: PrimaryServer,
) {
    private val logger = LoggerFactory.getLogger(GameSchemaService::class.java)
    private val json = jacksonObjectMapper()
    private class Resolved(val schema: GameSchema, val choice: SchemaChoice, val catalog: GameDatabaseCatalog?)

    private val cache = ConcurrentHashMap<Long, Resolved>()

    /** The schema of the main server, what most player, character and vehicle pages read. Empty without one. */
    fun forPrimary(): GameSchema = primary.get()?.let(::schemaOf) ?: GameSchema.EMPTY

    fun schemaOf(server: GameServer): GameSchema = resolved(server).schema

    fun choice(server: GameServer): SchemaChoice = resolved(server).choice

    /** Tables and columns as read when the schema was built; `null` when the database was not reachable. */
    fun catalogOf(server: GameServer): GameDatabaseCatalog? = resolved(server).catalog

    /**
     * Whether the main server's database has [table], as read when its schema was built. For script tables the
     * panel reads outside the mapping (`ems_deaths`): asking first spares a failing statement on every page.
     */
    fun primaryHasTable(table: String): Boolean =
        primary.get()?.let { resolved(it).catalog?.hasTable(table) } ?: false

    fun forget(server: GameServer) {
        server.id?.let(cache::remove)
    }

    @TransactionalEventListener(fallbackExecution = true)
    fun onServerChanged(event: GameServerChangedEvent) {
        cache.remove(event.serverId)
    }

    fun selection(server: GameServer): GameSchemaSelection? = server.id?.let { selections.findById(it).orElse(null) }

    /**
     * [framework] `null` = automatic; [scripts] `null` = every detected script profile but the [excluded] ones
     * (ignored with a fixed list).
     */
    @Transactional
    fun saveSelection(server: GameServer, framework: String?, scripts: List<String>?, actor: String, excluded: Collection<String> = emptyList()) {
        val id = requireNotNull(server.id)
        if (framework != null && profiles.framework(framework) == null) throw SchemaInputException(UiMessage("game-schema.error.unknown-framework"))
        val known = scripts?.filter { profiles.script(it) != null }
        val left = if (scripts == null) excluded.filter { profiles.script(it) != null }.distinct().sorted() else emptyList()
        val row = selections.findById(id).orElse(GameSchemaSelection(serverId = id))
        val before = describe(row)
        row.framework = framework
        row.scriptProfiles = known?.joinToString(",")
        row.excludedScripts = left.takeIf { it.isNotEmpty() }?.joinToString(",")
        row.updatedAt = utcNow()
        row.updatedBy = actor
        selections.save(row)
        audit(server, "schema:profiles", before, describe(row), actor)
        cache.remove(id)
    }

    fun overrides(server: GameServer): List<GameSchemaOverride> =
        server.id?.let(overrides::findAllByServerIdOrderByEntityAscFieldAsc).orEmpty()

    /** [mapping] `null` removes the override, the profiles decide again. */
    @Transactional
    fun saveField(server: GameServer, field: GameField, mapping: FieldMapping?, actor: String) =
        saveOverride(server, field.entity, field.key, mapping?.let(::fieldJson), actor)

    @Transactional
    fun saveTable(server: GameServer, entity: GameEntity, table: SqlIdentifier?, actor: String) =
        saveOverride(server, entity.key, GameSchemaOverride.TABLE_FIELD, table?.let { json.writeValueAsString(mapOf("table" to it.name)) }, actor)

    /** Adds or changes an own reference entry; [entry] with [ReferenceRole] and match as chosen. */
    @Transactional
    fun saveReference(server: GameServer, entry: ReferenceEntry, actor: String) =
        saveOverride(server, GameSchemaOverride.REFERENCES, entry.id, referenceJson(entry), actor)

    /** Drops an entry a profile brings, for this server only. */
    @Transactional
    fun removeReference(server: GameServer, entryId: String, actor: String) =
        saveOverride(server, GameSchemaOverride.REFERENCES, entryId, json.writeValueAsString(mapOf("removed" to true)), actor)

    @Transactional
    fun resetReference(server: GameServer, entryId: String, actor: String) =
        saveOverride(server, GameSchemaOverride.REFERENCES, entryId, null, actor)

    /**
     * In automatic mode: which detected script profiles to leave out, from the boxes the owner left ticked
     * ([ticked]). A detected profile without a tick is left out. Profiles in a [ProfileConflict] are left out only
     * when another one of the same conflict is ticked: ticking one settles the conflict, ticking none keeps it open.
     */
    fun excludedFromTicks(server: GameServer, ticked: Collection<String>): List<String> {
        val choice = choice(server)
        val detected = choice.detections.filter { it.layer.kind == LayerKind.SCRIPT && it.present }.map { it.layer.key }
        val conflicting = choice.conflicts.flatMap { c -> c.profiles.map { it.key } }.toSet()
        val settled = choice.conflicts.filter { c -> c.profiles.any { it.key in ticked } }.flatMap { c -> c.profiles.map { it.key } }.toSet()
        return detected.filter { it !in ticked && (it !in conflicting || it in settled) }
    }

    /** [slots] `null` removes the own value, the profiles decide again. */
    @Transactional
    fun saveDefaultSlots(server: GameServer, slots: Int?, actor: String) {
        if (slots != null && slots !in 1..CharacterIdFormat.MAX_SLOT_SCAN) {
            throw SchemaInputException(UiMessage("game-schema.slots.error.range", CharacterIdFormat.MAX_SLOT_SCAN))
        }
        saveOverride(server, GameSchemaOverride.CHARACTER_SLOTS, GameSchemaOverride.DEFAULT_SLOTS,
            slots?.let { json.writeValueAsString(mapOf("default" to it)) }, actor)
    }

    /** [format] `null` removes the own format, the profiles (or the framework default) decide again. */
    @Transactional
    fun saveCharacterIdFormat(server: GameServer, format: CharacterIdFormat?, actor: String) = saveOverride(
        server, GameSchemaOverride.CHARACTER_ID, GameSchemaOverride.CHARACTER_ID_FORMAT,
        format?.let { json.writeValueAsString(mapOf("format" to it.template)) }, actor,
    )

    /**
     * The own overrides as a file in the profile format, to share or to move to another server. [label] names the
     * file's layer in the language of the request; the import ignores it.
     */
    fun exportYaml(server: GameServer, label: String): String =
        SchemaYaml.write(overrideLayer(server, overrides(server)).copy(key = server.key, label = label))

    /**
     * Replaces all own overrides of the server with the ones in [text]. Nothing is changed when the file has a
     * problem; the problems come back as they are.
     */
    @Transactional
    fun importYaml(server: GameServer, text: String, actor: String): Int {
        val id = requireNotNull(server.id)
        val layer = SchemaYaml.read(text, LayerKind.OVERRIDE)
        val rows = toRows(id, layer, actor)
        val before = overrides(server).size
        overrides.deleteAllByServerId(id)
        overrides.flush()
        overrides.saveAll(rows)
        audit(server, "schema:import", StoredText.of("stored.schema.overrides", before), StoredText.of("stored.schema.overrides", rows.size), actor)
        cache.remove(id)
        return rows.size
    }

    private fun saveOverride(server: GameServer, entity: String, field: String, mappingJson: String?, actor: String) {
        val id = requireNotNull(server.id)
        val existing = overrides.findByServerIdAndEntityAndField(id, entity, field)
        val before = existing?.mappingJson
        when {
            mappingJson == null -> existing?.let(overrides::delete)
            existing != null -> existing.apply { this.mappingJson = mappingJson; updatedAt = utcNow(); updatedBy = actor }.let(overrides::save)
            else -> overrides.save(GameSchemaOverride(id, entity, field, mappingJson, updatedBy = actor))
        }
        audit(server, "schema:$entity.$field", before, mappingJson, actor)
        cache.remove(id)
    }

    private fun resolved(server: GameServer): Resolved {
        server.id?.let { id -> cache[id]?.let { return it } }
        val built = build(server)
        // Unreachable database: detection saw nothing, so the next call tries again instead of keeping a guess.
        if (built.catalog != null) server.id?.let { cache[it] = built }
        return built
    }

    private fun build(server: GameServer): Resolved {
        val selection = selection(server)
        val catalog = catalogReader.read(server)
        val running = RunningResources.read(server.resources)?.map { it.name }?.toSet()
        val detections = (profiles.frameworks + profiles.scripts).map { ProfileDetection.of(it, running, catalog) }
        val (framework, reason) = chooseFramework(server, selection, detections)
        val explicitScripts = selection?.scriptKeys
        val excluded = if (explicitScripts == null) selection?.excludedKeys.orEmpty() else emptySet()
        val detected = detections.filter { it.layer.kind == LayerKind.SCRIPT && it.present && it.layer.key !in excluded }.map { it.layer }
        val conflicts = if (explicitScripts == null) ProfileConflict.among(detected) else emptyList()
        val conflicting = conflicts.flatMap { it.profiles }.toSet()
        val scripts = explicitScripts?.mapNotNull(profiles::script) ?: detected.filterNot { it in conflicting }
        val override = runCatching { overrideLayer(server, overrides(server)) }
            .onFailure { logger.warn("Schema adjustments of {} not readable: {}", server.key, it.message) }
            .getOrNull()
        val layers = listOfNotNull(framework) + scripts + listOfNotNull(override)
        conflicts.forEach { c -> logger.warn("Schema of {}: profiles {} exclude each other, none taken", server.key, c.profiles.joinToString { it.key }) }
        val choice = SchemaChoice(framework, reason, scripts, explicitScripts == null, catalog != null, running != null, detections, conflicts, excluded)
        return Resolved(GameSchema(layers, catalog?.collations().orEmpty()), choice, catalog)
    }

    /**
     * Chosen > reported by te_bridge as its framework > the profile whose resource runs > guess from the tables
     * (the longest matching `detect` list: Qbox has one entry more than QBCore).
     */
    private fun chooseFramework(server: GameServer, selection: GameSchemaSelection?, detections: List<ProfileDetection>): Pair<SchemaLayer?, UiMessage> {
        selection?.framework?.let(profiles::framework)?.let { return it to UiMessage("game-schema.reason.chosen") }
        server.framework?.let(profiles::framework)?.let { return it to UiMessage("game-schema.reason.bridge") }
        val frameworks = detections.filter { it.layer.kind == LayerKind.FRAMEWORK }
        frameworks.filter { it.running == true }.maxByOrNull { it.layer.detect.size }
            ?.let { return it.layer to UiMessage("game-schema.reason.running", it.runningResources.joinToString()) }
        val guessed = frameworks.filter { it.guessed && it.tablesMatch == true }.maxByOrNull { it.layer.detect.size }
        return guessed?.let { it.layer to UiMessage("game-schema.reason.guessed") } ?: (null to UiMessage("game-schema.reason.none"))
    }

    private fun overrideLayer(server: GameServer, rows: List<GameSchemaOverride>): SchemaLayer {
        val tables = mutableMapOf<String, SqlIdentifier>()
        val fields = mutableMapOf<String, MutableMap<String, FieldMapping>>()
        val references = mutableListOf<ReferenceEntry>()
        val removed = mutableSetOf<String>()
        var characterId: CharacterIdFormat? = null
        var defaultSlots: Int? = null
        for (row in rows) {
            val node = runCatching { json.readTree(row.mappingJson) }.getOrNull() ?: continue
            when {
                row.entity == GameSchemaOverride.CHARACTER_SLOTS ->
                    node["default"]?.asInt()?.takeIf { it in 1..CharacterIdFormat.MAX_SLOT_SCAN }?.let { defaultSlots = it }
                row.entity == GameSchemaOverride.CHARACTER_ID ->
                    CharacterIdFormat.orNull(node["format"]?.asText())?.let { characterId = it }
                row.entity == GameSchemaOverride.REFERENCES ->
                    if (node["removed"]?.asBoolean() == true) removed += row.field
                    else referenceFrom(row.field, node)?.let(references::add)
                row.field == GameSchemaOverride.TABLE_FIELD ->
                    SqlIdentifier.orNull(node["table"]?.asText())?.let { tables[row.entity] = it }
                else -> GameEntities.byKey(row.entity)?.field(row.field)?.let { field -> fieldFrom(field, node) }
                    ?.let { fields.getOrPut(row.entity) { mutableMapOf() }[row.field] = it }
            }
        }
        val entities = (tables.keys + fields.keys).filter { GameEntities.byKey(it) != null }
            .associateWith { EntityMapping(tables[it], fields[it].orEmpty()) }
        return SchemaLayer(server.key, OVERRIDE_LABEL, LayerKind.OVERRIDE, entities = entities, references = references,
            removedReferences = removed, characterId = characterId, defaultSlots = defaultSlots)
    }

    private fun toRows(serverId: Long, layer: SchemaLayer, actor: String): List<GameSchemaOverride> = buildList {
        fun row(entity: String, field: String, value: String) = add(GameSchemaOverride(serverId, entity, field, value, updatedBy = actor))
        for ((entity, mapping) in layer.entities) {
            mapping.table?.let { row(entity, GameSchemaOverride.TABLE_FIELD, json.writeValueAsString(mapOf("table" to it.name))) }
            mapping.fields.forEach { (field, m) -> row(entity, field, fieldJson(m)) }
        }
        layer.references.forEach { row(GameSchemaOverride.REFERENCES, it.id, referenceJson(it)) }
        layer.removedReferences.forEach { row(GameSchemaOverride.REFERENCES, it, json.writeValueAsString(mapOf("removed" to true))) }
        layer.characterId?.let {
            row(GameSchemaOverride.CHARACTER_ID, GameSchemaOverride.CHARACTER_ID_FORMAT, json.writeValueAsString(mapOf("format" to it.template)))
        }
        layer.defaultSlots?.let { row(GameSchemaOverride.CHARACTER_SLOTS, GameSchemaOverride.DEFAULT_SLOTS, json.writeValueAsString(mapOf("default" to it))) }
    }

    private fun fieldJson(mapping: FieldMapping): String = json.writeValueAsString(
        when (mapping) {
            FieldMapping.Absent -> mapOf("absent" to true)
            is FieldMapping.Column -> listOfNotNull(
                "column" to mapping.column.name, mapping.json?.let { "json" to it.path }, mapping.format?.let { "format" to it.pattern },
                mapping.values?.let { "values" to it.entries },
            ).toMap()
        }
    )

    private fun fieldFrom(field: GameField, node: com.fasterxml.jackson.databind.JsonNode): FieldMapping? {
        if (node["absent"]?.asBoolean() == true) return FieldMapping.Absent
        val column = SqlIdentifier.orNull(node["column"]?.asText()) ?: return null
        val path = node["json"]?.asText()
        val values = node["values"]?.takeIf { it.isObject }?.properties()
            ?.associate { (logical, stored) -> logical to stored.filter { it.isValueNode }.map { it.asText() } }
        return FieldMapping.Column(
            column, path?.takeIf(JsonPath::isValid)?.let(JsonPath::of), DateFormat.orNull(node["format"]?.asText()),
            ValueMap.orNull(field, values),
        )
    }

    private fun referenceJson(entry: ReferenceEntry): String = json.writeValueAsString(
        listOfNotNull("match" to entry.match.name.lowercase(), "role" to entry.role.name.lowercase(), entry.note?.let { "note" to it }).toMap()
    )

    private fun referenceFrom(id: String, node: com.fasterxml.jackson.databind.JsonNode): ReferenceEntry? {
        val kind = ReferenceKind.entries.firstOrNull { it.name == id.substringBefore(':') } ?: return null
        val label = id.substringAfter(':', "")
        val table = SqlIdentifier.orNull(label.substringBefore('.')) ?: return null
        val column = SqlIdentifier.orNull(label.substringAfter('.', "")) ?: return null
        val match = ReferenceMatch.entries.firstOrNull { it.name.equals(node["match"]?.asText(), true) } ?: ReferenceMatch.EXACT
        val role = ReferenceRole.entries.firstOrNull { it.name.equals(node["role"]?.asText(), true) } ?: ReferenceRole.OWN
        return ReferenceEntry(kind, table, column, match, role, node["note"]?.asText())
    }

    private fun describe(row: GameSchemaSelection): String =
        "framework=${row.framework ?: "automatisch"}, scripts=${row.scriptProfiles ?: "erkannt"}" +
            (row.excludedScripts?.let { ", ohne=$it" } ?: "")

    private fun audit(server: GameServer, subject: String, old: String?, new: String?, actor: String) {
        auditRepository.save(
            PanelAuditEntry(kind = AuditKind.SERVER, subject = "${server.key}:$subject".take(128), oldValue = old, newValue = new, changedBy = actor)
        )
    }

    private companion object {
        /** Name of the override layer inside the panel; never shown, the export names it in the user's language. */
        const val OVERRIDE_LABEL = "Own overrides"
    }
}
