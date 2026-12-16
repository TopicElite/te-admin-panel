package de.topicelite.admin_panel.gameschema

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLParser
import de.topicelite.admin_panel.i18n.UiMessage

/** A profile or override file that could not be read; [problems] are shown in the user's language. */
class SchemaYamlException(val problems: List<UiMessage>) : IllegalArgumentException(problems.joinToString("; "))

/**
 * The one file format of the schema mapping: the shipped profiles (`src/main/resources/game-schema/`) and the
 * export/import of a server's own overrides use it alike (`docs/game-database.md`).
 *
 * ```yaml
 * key: esx
 * label: ESX Legacy
 * kind: framework            # framework | script | override
 * resources: [es_extended]   # FiveM resources; present when te_bridge reports one as started
 * detect: [users.identifier, job_grades]
 * characterId: char{slot}:{license}   # format of the character key (CharacterIdFormat)
 * defaultSlots: 4            # slots of a player without an own row (multicharacter script)
 * vehicleStashes: { trunk: "trunk-{plate}", glovebox: "glovebox-{plate}" }   # trunk/glovebox as stash rows
 * entities:
 *   character:
 *     table: users
 *     fields:
 *       firstName: firstname
 *       cash: { column: accounts, json: $.money }
 *       dateOfBirth: { column: dateofbirth, format: dd/MM/yyyy }
 *   immigration:
 *     table: users
 *     fields:
 *       status: { column: immigrated, values: { admitted: [1], waiting: [0] } }
 *       license: ~           # does not exist
 * references:
 *   - { kind: PLATE, table: owned_vehicles, column: vehicle, match: embedded, role: record }
 * removedReferences: [PLATE:old_table.plate]
 * ```
 */
object SchemaYaml {
    /**
     * YAML 1.1 reads unquoted `yes`, `no`, `on`, `off`, `y`, `n` as booleans, so `values: { admitted: yes }` became
     * "true" and no longer matched the column. Stored values are text: those words stay as written (`true`/`false`
     * keep their meaning).
     */
    private val mapper = YAMLMapper(
        YAMLFactory().disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER).enable(YAMLGenerator.Feature.MINIMIZE_QUOTES)
            .enable(YAMLParser.Feature.PARSE_BOOLEAN_LIKE_WORDS_AS_STRINGS),
    )
    const val MAX_LENGTH = 200_000

    fun read(text: String, expectedKind: LayerKind? = null): SchemaLayer {
        if (text.length > MAX_LENGTH) throw SchemaYamlException(listOf(UiMessage("game-schema.yaml.too-large")))
        val root = try {
            mapper.readTree(text)
        } catch (e: Exception) {
            throw SchemaYamlException(listOf(UiMessage("game-schema.yaml.invalid", e.message?.lineSequence()?.firstOrNull().orEmpty())))
        }
        if (root == null || !root.isObject) throw SchemaYamlException(listOf(UiMessage("game-schema.yaml.no-mapping")))
        return Reader(root, expectedKind).layer()
    }

    fun write(layer: SchemaLayer): String {
        val f = JsonNodeFactory.instance
        val root = f.objectNode()
        root.put("key", layer.key)
        root.put("label", layer.label)
        root.put("kind", layer.kind.name.lowercase())
        layer.description?.let { root.put("description", it) }
        if (layer.resources.isNotEmpty()) root.set<JsonNode>("resources", f.arrayNode().also { a -> layer.resources.forEach(a::add) })
        if (layer.detect.isNotEmpty()) root.set<JsonNode>("detect", f.arrayNode().also { a -> layer.detect.forEach(a::add) })
        layer.characterId?.let { root.put("characterId", it.template) }
        layer.defaultSlots?.let { root.put("defaultSlots", it) }
        layer.vehicleStashes?.let { names ->
            val node = root.putObject("vehicleStashes")
            names.trunk?.let { node.put("trunk", it) }
            names.glovebox?.let { node.put("glovebox", it) }
        }
        if (layer.entities.isNotEmpty()) {
            val entities = root.putObject("entities")
            for ((entity, mapping) in layer.entities) {
                val node = entities.putObject(entity)
                mapping.table?.let { node.put("table", it.name) }
                if (mapping.fields.isEmpty()) continue
                val fields = node.putObject("fields")
                for ((field, fieldMapping) in mapping.fields) writeField(fields, field, fieldMapping)
            }
        }
        if (layer.references.isNotEmpty()) {
            val refs = root.putArray("references")
            for (r in layer.references) {
                val node = refs.addObject()
                node.put("kind", r.kind.name)
                node.put("table", r.table.name)
                node.put("column", r.column.name)
                node.put("match", r.match.name.lowercase())
                node.put("role", r.role.name.lowercase())
                r.note?.let { node.put("note", it) }
            }
        }
        if (layer.removedReferences.isNotEmpty()) {
            root.set<JsonNode>("removedReferences", f.arrayNode().also { a -> layer.removedReferences.sorted().forEach(a::add) })
        }
        return mapper.writeValueAsString(root)
    }

    private fun writeField(fields: ObjectNode, key: String, mapping: FieldMapping) {
        when (mapping) {
            FieldMapping.Absent -> fields.putNull(key)
            is FieldMapping.Column -> if (mapping.json == null && mapping.format == null && mapping.values == null) {
                fields.put(key, mapping.column.name)
            } else {
                val node = fields.putObject(key).put("column", mapping.column.name)
                mapping.json?.let { node.put("json", it.path) }
                mapping.format?.let { node.put("format", it.pattern) }
                mapping.values?.let { values ->
                    val valuesNode = node.putObject("values")
                    for ((logical, stored) in values.entries) valuesNode.putArray(logical).also { a -> stored.forEach(a::add) }
                }
            }
        }
    }

    private class Reader(private val root: JsonNode, private val expectedKind: LayerKind?) {
        private val problems = mutableListOf<UiMessage>()

        fun layer(): SchemaLayer {
            val key = text(root, "key")?.takeIf { KEY.matches(it) }
            if (key == null) problems += UiMessage("game-schema.yaml.key")
            val kind = text(root, "kind")?.let { k -> LayerKind.entries.firstOrNull { it.name.equals(k, true) } }
            when {
                kind == null -> problems += UiMessage("game-schema.yaml.kind")
                expectedKind != null && kind != expectedKind ->
                    problems += UiMessage("game-schema.yaml.kind-expected", expectedKind.name.lowercase(), kind.name.lowercase())
            }
            val layer = SchemaLayer(
                key = key.orEmpty(),
                label = text(root, "label")?.take(100) ?: key.orEmpty(),
                kind = kind ?: LayerKind.OVERRIDE,
                description = text(root, "description")?.take(500),
                resources = list(root["resources"]).filter { name ->
                    RESOURCE.matches(name).also { if (!it) problems += UiMessage("game-schema.yaml.resource", name.take(80)) }
                }.distinct(),
                detect = list(root["detect"]).filter { entry ->
                    entry.split('.').let { parts -> parts.size <= 2 && parts.all(SqlIdentifier::isValid) }
                        .also { if (!it) problems += UiMessage("game-schema.yaml.identifier", "detect", entry) }
                },
                entities = entities(),
                references = references(),
                removedReferences = list(root["removedReferences"]).toSet(),
                characterId = text(root, "characterId")?.let { template ->
                    val problem = CharacterIdFormat.problem(template)
                    if (problem != null) {
                        problems += UiMessage("game-schema.problem.at", "characterId", problem)
                        null
                    } else {
                        CharacterIdFormat.of(template)
                    }
                },
            )
            val vehicleStashes = vehicleStashes()
            if (problems.isNotEmpty()) throw SchemaYamlException(problems)
            return layer.copy(defaultSlots = defaultSlots(), vehicleStashes = vehicleStashes)
        }

        /** `vehicleStashes: { trunk: "trunk-{plate}", glovebox: "glovebox-{plate}" }`, each name with `{plate}`. */
        private fun vehicleStashes(): VehicleStashNames? {
            val node = root["vehicleStashes"]?.takeUnless { it.isNull } ?: return null
            if (!node.isObject) return null.also { problems += UiMessage("game-schema.yaml.vehicle-stash", node.asText().take(80)) }
            fun template(name: String): String? {
                val t = text(node, name) ?: return null
                val problem = VehicleStashNames.problem(t) ?: return t
                problems += problem
                return null
            }
            val names = VehicleStashNames(trunk = template("trunk"), glovebox = template("glovebox"))
            return names.takeIf { it.trunk != null || it.glovebox != null }
        }

        /** `defaultSlots: 4`, a whole number from 1 to [CharacterIdFormat.MAX_SLOT_SCAN]. */
        private fun defaultSlots(): Int? {
            val node = root["defaultSlots"]?.takeUnless { it.isNull } ?: return null
            val value = node.asText().trim().toIntOrNull()?.takeIf { it in 1..CharacterIdFormat.MAX_SLOT_SCAN }
            if (value == null) throw SchemaYamlException(listOf(UiMessage("game-schema.yaml.default-slots", node.asText().take(20), CharacterIdFormat.MAX_SLOT_SCAN)))
            return value
        }

        private fun entities(): Map<String, EntityMapping> {
            val node = root["entities"] ?: return emptyMap()
            if (!node.isObject) return emptyMap<String, EntityMapping>().also { problems += UiMessage("game-schema.yaml.entities") }
            return buildMap {
                for ((entityKey, entityNode) in node.properties()) {
                    val entity = GameEntities.byKey(entityKey)
                    if (entity == null) {
                        problems += UiMessage("game-schema.yaml.unknown-entity", entityKey)
                        continue
                    }
                    val table = text(entityNode, "table")?.let { identifier(it, "$entityKey.table") }
                    val fields = buildMap {
                        for ((fieldKey, value) in entityNode["fields"]?.properties().orEmpty()) {
                            if (entity.field(fieldKey) == null) {
                                problems += UiMessage("game-schema.yaml.unknown-field", "$entityKey.$fieldKey")
                                continue
                            }
                            field(value, "$entityKey.$fieldKey", entity.field(fieldKey)!!)?.let { put(fieldKey, it) }
                        }
                    }
                    put(entityKey, EntityMapping(table, fields))
                }
            }
        }

        private fun field(value: JsonNode, path: String, field: GameField): FieldMapping? = when {
            value.isNull -> FieldMapping.Absent
            value.isTextual -> identifier(value.asText(), path)?.let { FieldMapping.Column(it) }
            value.isObject -> {
                val column = text(value, "column")?.let { identifier(it, path) }
                val json = text(value, "json")
                val format = text(value, "format")
                val values = valueMap(value["values"], path, field)
                when {
                    column == null -> null.also { problems += UiMessage("game-schema.yaml.column-missing", path) }
                    json != null && !JsonPath.isValid(json) -> null.also { problems += UiMessage("game-schema.yaml.json-path", path, json) }
                    format != null && field.type != FieldType.DATE -> null.also { problems += UiMessage("game-schema.yaml.format-date-only", path) }
                    format != null && !DateFormat.isValid(format) -> null.also { problems += UiMessage("game-schema.yaml.date-format", path, format) }
                    value.has("values") && values == null -> null
                    else -> FieldMapping.Column(column, json?.let(JsonPath::of), format?.let(DateFormat::of), values)
                }
            }
            else -> null.also { problems += UiMessage("game-schema.yaml.field-form", path, "{ column, json, format, values }") }
        }

        /** `values: { admitted: [1, true], waiting: 0 }` — a single value may stand without brackets. */
        private fun valueMap(node: JsonNode?, path: String, field: GameField): ValueMap? {
            if (node == null || node.isNull) return null
            if (!node.isObject) return null.also { problems += UiMessage("game-schema.yaml.values-form", path) }
            val entries = node.properties().associate { (logical, stored) ->
                logical to if (stored.isArray) stored.filter { it.isValueNode }.map { it.asText() } else listOf(stored.asText())
            }
            val problem = ValueMap.problem(field, entries.mapValues { (_, v) -> v.map(String::trim).filter(String::isNotEmpty) })
            if (problem != null) return null.also { problems += UiMessage("game-schema.problem.at", path, problem) }
            return ValueMap.of(field, entries)
        }

        private fun references(): List<ReferenceEntry> = root["references"]?.mapIndexedNotNull { i, node ->
            val where = "references[$i]"
            val kind = text(node, "kind")?.let { k -> ReferenceKind.entries.firstOrNull { it.name.equals(k, true) } }
            val table = text(node, "table")?.let { identifier(it, "$where.table") }
            val column = text(node, "column")?.let { identifier(it, "$where.column") }
            val match = enumOr(node, "match", ReferenceMatch.EXACT, where)
            val role = enumOr(node, "role", ReferenceRole.OWN, where)
            if (kind == null) problems += UiMessage("game-schema.yaml.reference-kind", where, ReferenceKind.entries.joinToString { it.name })
            if (table == null || column == null) problems += UiMessage("game-schema.yaml.reference-required", where)
            if (kind == null || table == null || column == null || match == null || role == null) null
            else ReferenceEntry(kind, table, column, match, role, text(node, "note")?.take(300))
        }.orEmpty()

        private inline fun <reified E : Enum<E>> enumOr(node: JsonNode, name: String, default: E, where: String): E? {
            val raw = text(node, name) ?: return default
            return enumValues<E>().firstOrNull { it.name.equals(raw, true) }
                ?: null.also { problems += UiMessage("game-schema.yaml.enum-value", where, raw, name) }
        }

        private fun identifier(name: String, path: String): SqlIdentifier? =
            SqlIdentifier.orNull(name) ?: null.also { problems += UiMessage("game-schema.yaml.identifier", path, name.take(80)) }

        private fun text(node: JsonNode?, name: String): String? = node?.get(name)?.takeIf { it.isValueNode && !it.isNull }?.asText()?.trim()

        private fun list(node: JsonNode?): List<String> = node?.filter { it.isValueNode && !it.isNull }?.map { it.asText().trim() }.orEmpty()
    }

    private val KEY = Regex("^[a-z0-9_-]{1,40}$")

    /** A FiveM resource name as `GetResourceByFindIndex` returns it (case kept). */
    private val RESOURCE = Regex("^[A-Za-z0-9_.-]{1,100}$")
}
