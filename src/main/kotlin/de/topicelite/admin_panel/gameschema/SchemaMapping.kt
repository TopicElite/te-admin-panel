package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Where a logical field lives: a column of the entity's table, a path in a JSON column, or nowhere. [Column.format]
 * says how a date field is written as text (ESX `dd/MM/yyyy`, QBCore `yyyy-MM-dd`); only for [FieldType.DATE].
 */
sealed interface FieldMapping {
    /** [values]: how the stored values read as the field's logical values ([GameField.values]); `null` = the defaults. */
    data class Column(
        val column: SqlIdentifier,
        val json: JsonPath? = null,
        val format: DateFormat? = null,
        val values: ValueMap? = null,
    ) : FieldMapping {
        override fun toString(): String =
            (if (json == null) column.name else "${column.name} → ${json.path}") + (format?.let { " ($it)" } ?: "") +
                (values?.let { " [$it]" } ?: "")
    }

    data object Absent : FieldMapping {
        /** Technical form for logs; the database page shows `game-schema.mapping.absent` instead. */
        override fun toString(): String = "absent"
    }
}

/**
 * The text form of a date field, a `DateTimeFormatter` pattern of day, month and year with `/`, `.`, `-` or a space
 * between them (`dd/MM/yyyy`). Nothing else, so a pattern cannot add text, times or zones.
 */
class DateFormat private constructor(val pattern: String) {
    private val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern(pattern)

    /** `null` for blank or unreadable text. */
    fun parse(text: String?): LocalDate? =
        text?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it, formatter) }.getOrNull() }

    fun format(date: LocalDate): String = date.format(formatter)

    override fun toString(): String = pattern
    override fun equals(other: Any?): Boolean = other is DateFormat && other.pattern == pattern
    override fun hashCode(): Int = pattern.hashCode()

    companion object {
        private val PATTERN = Regex("^(d{1,2}|M{1,2}|y{2}|y{4})([/. -](d{1,2}|M{1,2}|y{2}|y{4})){2}$")

        /** What the panel writes when the mapping names no format; a SQL `DATE` column reads it as well. */
        val ISO = DateFormat("yyyy-MM-dd")

        /** Formats the panel tries when the mapping names none (older rows, hand-edited data). */
        private val FALLBACKS = listOf(DateFormat("dd/MM/yyyy"), DateFormat("dd.MM.yyyy"), ISO)

        fun isValid(pattern: String?): Boolean =
            pattern != null && PATTERN.matches(pattern) && setOf('d', 'M', 'y').all { c -> pattern.count { it == c } > 0 } &&
                pattern.split('/', '.', '-', ' ').map { it.first() }.toSet().size == 3

        fun of(pattern: String): DateFormat {
            if (!isValid(pattern)) throw SchemaInputException(UiMessage("game-schema.error.date-format", pattern.take(40)))
            return DateFormat(pattern)
        }

        fun orNull(pattern: String?): DateFormat? = pattern?.takeIf(::isValid)?.let(::DateFormat)

        /** [text] read with [format], else with the usual formats; `null` when none fits. */
        fun read(text: String?, format: DateFormat?): LocalDate? =
            format?.parse(text) ?: FALLBACKS.firstNotNullOfOrNull { it.parse(text) }
    }
}

/**
 * Value translation of a field with logical values ([GameField.values], e.g. the immigration status): which stored
 * values mean which logical value, `admitted → [1]`, `waiting → [0]`. A stored value no entry names reads as
 * unknown. Values are compared as text after trimming, case-insensitive (`TRUE`, `true`, `1`).
 */
class ValueMap private constructor(val entries: Map<String, List<String>>) {
    /** The logical value of a stored one, `null` when no entry names it. */
    fun logicalOf(stored: String?): String? {
        val value = stored?.trim() ?: return null
        return entries.entries.firstOrNull { (_, raws) -> raws.any { it.equals(value, ignoreCase = true) } }?.key
    }

    /** The stored values meaning [logical]; empty when it has none on this server. */
    fun storedOf(logical: String): List<String> = entries[logical].orEmpty()

    /** `admitted=1; waiting=0,false` — the form the database page shows and takes. */
    override fun toString(): String = entries.entries.joinToString("; ") { (k, v) -> "$k=${v.joinToString(",")}" }
    override fun equals(other: Any?): Boolean = other is ValueMap && other.entries == entries
    override fun hashCode(): Int = entries.hashCode()

    companion object {
        private val KEY = Regex("^[a-z][a-z_]{0,30}$")
        private val RAW = Regex("^[A-Za-z0-9 _.:-]{1,64}$")
        const val MAX_PER_VALUE = 10

        /** Why [entries] cannot be the translation of [field], `null` when they can. */
        fun problem(field: GameField, entries: Map<String, List<String>>): UiMessage? = when {
            field.values.isEmpty() -> UiMessage("game-schema.values.fixed-only")
            entries.isEmpty() -> UiMessage("game-schema.values.none")
            entries.keys.any { it !in field.values.keys } -> UiMessage(
                "game-schema.values.allowed",
                field.values.keys.joinToString(", "), (entries.keys - field.values.keys).joinToString(", "),
            )
            entries.values.any { it.isEmpty() || it.size > MAX_PER_VALUE } -> UiMessage("game-schema.values.count", MAX_PER_VALUE)
            entries.values.flatten().any { !RAW.matches(it) } -> UiMessage("game-schema.values.characters")
            entries.values.flatten().groupBy { it.lowercase() }.any { it.value.size > 1 } -> UiMessage("game-schema.values.duplicate")
            else -> null
        }

        fun of(field: GameField, entries: Map<String, List<String>>): ValueMap {
            val cleaned = entries.mapValues { (_, v) -> v.map(String::trim).filter(String::isNotEmpty) }
            problem(field, cleaned)?.let { throw SchemaInputException(UiMessage("game-schema.problem.at", field.path, it)) }
            return ValueMap(cleaned)
        }

        fun orNull(field: GameField, entries: Map<String, List<String>>?): ValueMap? =
            entries?.mapValues { (_, v) -> v.map(String::trim).filter(String::isNotEmpty) }
                ?.takeIf { problem(field, it) == null }?.let(::ValueMap)

        /** The defaults of [field], used when the mapping names no translation. */
        fun defaultsOf(field: GameField): ValueMap = ValueMap(field.values)

        /** Reads `admitted=1; waiting=0,false` (the page's text field). */
        fun parse(field: GameField, text: String): ValueMap {
            val entries = linkedMapOf<String, List<String>>()
            for (part in text.split(';').map(String::trim).filter(String::isNotEmpty)) {
                val key = part.substringBefore('=', "").trim()
                if (!KEY.matches(key) || !part.contains('=')) throw SchemaInputException(UiMessage("game-schema.values.form", part))
                entries[key] = part.substringAfter('=').split(',')
            }
            return of(field, entries)
        }
    }
}

/** One entity in one layer: [table] `null` = the layer keeps the table of the layer below. */
data class EntityMapping(val table: SqlIdentifier? = null, val fields: Map<String, FieldMapping> = emptyMap())

/** Values the panel follows through the whole game database (plate change, phone number change, character delete). */
enum class ReferenceKind : Translatable {
    PLATE,
    PHONE_NUMBER,
    CHARACTER_ID;

    override val labelKey: String get() = "game-schema.reference.kind.${name.lowercase().replace('_', '-')}"
}

/** How the value sits in the column: the whole value, or inside a longer text such as JSON. */
enum class ReferenceMatch : Translatable {
    EXACT,
    EMBEDDED;

    override val labelKey: String get() = "game-schema.reference.match.${name.lowercase()}"
}

/** What a change of the value does with the column. */
enum class ReferenceRole : Translatable {
    /** Part of the record itself: deleted with it, never optional (vehicle row, parking row). */
    RECORD,
    /** The character's own data: moves along with a change. */
    OWN,
    /** Another player's data that mentions the value (their contact list): keeps the old value on a change. */
    FOREIGN,
    /** Deliberately left alone, also by the verification scan (backup copies, NPC numbers). */
    IGNORED;

    override val labelKey: String get() = "game-schema.reference.role.${name.lowercase()}"
}

data class ReferenceEntry(
    val kind: ReferenceKind,
    val table: SqlIdentifier,
    val column: SqlIdentifier,
    val match: ReferenceMatch = ReferenceMatch.EXACT,
    val role: ReferenceRole = ReferenceRole.OWN,
    val note: String? = null,
    /** Layer the entry comes from, filled when the schema is resolved. */
    val source: String = "",
    /** Message key of [note]; only shipped profiles have one ([SchemaProfiles]), a note typed on the page stays as it is. */
    val noteKey: String? = null,
) {
    /** `table.column`, the form the scans and their messages use. */
    val label: String get() = "${table.name}.${column.name}"
    val id: String get() = "${kind.name}:$label"

    /** [note] in the language of the request, the YAML text as fallback; `null` = no note or no key. */
    val noteText: UiMessage? get() = noteKey?.let { UiMessage(it, fallback = note) }
}

enum class LayerKind : Translatable {
    FRAMEWORK,
    SCRIPT,
    OVERRIDE;

    override val labelKey: String get() = "game-schema.layer.${name.lowercase()}"
}

/**
 * One layer of the mapping: a shipped framework or script profile, or the server's own overrides. Layers are
 * applied bottom to top; for every field the topmost layer that names it wins.
 *
 * [resources] names the FiveM resources of the profile (variants included): it counts as present when te_bridge
 * reports one of them as started. [detect] lists `table` or `table.column` entries the profile needs; with
 * [resources] they only check the tables, without (or before te_bridge reported) they are the guess from the
 * database that chooses the profile. [removedReferences] lets the override layer drop an entry a profile brings ([ReferenceEntry.id]).
 * [characterId] is the format of the character key ([CharacterIdFormat]); `null` = the layer below decides.
 */
data class SchemaLayer(
    val key: String,
    val label: String,
    val kind: LayerKind,
    val description: String? = null,
    val resources: List<String> = emptyList(),
    val detect: List<String> = emptyList(),
    val entities: Map<String, EntityMapping> = emptyMap(),
    val references: List<ReferenceEntry> = emptyList(),
    val removedReferences: Set<String> = emptySet(),
    val characterId: CharacterIdFormat? = null,
    /**
     * How many characters a player may have without a row of their own in the slot table (`Config.Slots` of
     * esx_multicharacter). `null` = this layer does not say; the topmost layer that does decides ([GameSchema.defaultSlots]).
     */
    val defaultSlots: Int? = null,
    /**
     * Trunk and glovebox of a vehicle as stash rows named after the plate ([VehicleStashNames], qb-inventory).
     * `null` = this layer does not say; the topmost layer that does decides ([GameSchema.vehicleStashes]).
     */
    val vehicleStashes: VehicleStashNames? = null,
) {
    /** The profile name in the language of the request: `game-schema.profile.<key>`, else [label] from the YAML. */
    val labelText: UiMessage get() = UiMessage(labelKey(key), fallback = label)

    companion object {
        fun labelKey(profile: String): String = "game-schema.profile.$profile"

        /** `game-schema.profile.<key>.note.<kind>.<table>.<column>`, e.g. `….lb-phone.note.phone-number.phone_backups.id`. */
        fun noteKey(profile: String, entry: ReferenceEntry): String =
            "${labelKey(profile)}.note.${entry.kind.name.lowercase().replace('_', '-')}.${entry.label}"
    }
}
