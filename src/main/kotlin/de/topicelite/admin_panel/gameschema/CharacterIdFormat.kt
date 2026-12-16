package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.UiMessage

/** What a character key holds besides its own text: the slot and the license hash, where the format has them. */
data class CharacterKeyParts(val slot: Int?, val licenseHash: String?)

/**
 * How the framework builds the character key (`character.id`) on one server, as a template:
 *
 * | Template | Server |
 * |---|---|
 * | `char{slot}:{license}` | ESX with esx_multicharacter (the default for ESX) |
 * | `Char{slot}-{license}` | a multicharacter script with an own prefix: the text before `{slot}` is free |
 * | `{license}` | ESX without multicharacter: one character per player, the key is the license hash |
 * | `{citizenid}` | QBCore/Qbox: an opaque key, slot and license live in own columns (`players.cid`, `players.license`) |
 *
 * Placeholders: `{slot}` (1–2 digits), `{license}` (license hash, hex), `{citizenid}` (letters and digits). Exactly one
 * of `{license}` and `{citizenid}`, `{slot}` only together with `{license}`, two placeholders never side by side.
 * Text between them: letters, digits and `_ : . -`. This class is the **only** place that takes a key apart or builds
 * one (`NoHandMadeCharacterKeysTest`); everything else asks [CharacterIds] or a format.
 */
class CharacterIdFormat private constructor(val template: String) {
    private val parts: List<Part> = split(template)
    private val placeholders: List<String> = parts.filterIsInstance<Part.Placeholder>().map { it.name }
    private val regex: Regex = Regex("^" + parts.joinToString("") { it.regex } + "$")

    val hasSlot: Boolean get() = SLOT in placeholders
    val hasLicense: Boolean get() = LICENSE in placeholders
    val hasCitizenId: Boolean get() = CITIZEN_ID in placeholders

    /** The free text in front of `{slot}` (`char`), `null` without a slot. */
    val prefix: String? get() = if (!hasSlot) null else (parts.takeWhile { it !is Part.Placeholder || it.name != SLOT }
        .filterIsInstance<Part.Literal>().joinToString("") { it.text })

    /** A player can have more than one character: the key has a slot, or it is an opaque key like the citizenid. */
    val multiCharacter: Boolean get() = hasSlot || hasCitizenId

    fun matches(raw: String?): Boolean = raw != null && regex.matches(raw)

    /** Slot and license of [id]; `null` when the key does not have this form. */
    fun parse(id: CharacterId?): CharacterKeyParts? = parse(id?.value)

    fun parse(raw: String?): CharacterKeyParts? {
        val match = raw?.let { regex.matchEntire(it) } ?: return null
        fun group(name: String) = placeholders.indexOf(name).takeIf { it >= 0 }?.let { match.groupValues[it + 1] }
        return CharacterKeyParts(group(SLOT)?.toIntOrNull(), group(LICENSE)?.lowercase())
    }

    /** Slot of [raw], `null` when the format has none or the key does not fit. */
    fun slot(raw: String?): Int? = parse(raw)?.slot

    /** License hash (lower case) of [raw], `null` when the format has none or the key does not fit. */
    fun licenseHash(raw: String?): String? = parse(raw)?.licenseHash

    /**
     * The key of [slot] for the license [licenseHash]; `null` when the format cannot build one (an opaque
     * `{citizenid}`), [slot] is missing although the format needs one, or the values do not fit.
     */
    fun build(slot: Int?, licenseHash: String): CharacterId? {
        if (!hasLicense || (hasSlot && slot == null)) return null
        val hash = licenseHash.trim().lowercase()
        val text = parts.joinToString("") {
            when (it) {
                is Part.Literal -> it.text
                is Part.Placeholder -> if (it.name == SLOT) slot.toString() else hash
            }
        }
        return text.takeIf(regex::matches)?.let(::CharacterId)
    }

    /**
     * Every key of [licenseHash] this format can produce, slots `1..maxSlots` (just one without a slot); empty for
     * `{citizenid}`. For the scans of a license change, which have to find each character of the player.
     */
    fun allFor(licenseHash: String, maxSlots: Int = MAX_SLOT_SCAN): List<CharacterId> =
        if (hasSlot) (1..maxSlots).mapNotNull { build(it, licenseHash) } else listOfNotNull(build(null, licenseHash))

    /**
     * [raw] for a log line (`LogRedaction`): the form of the key stays, the license hash is cut to its first four
     * characters (`char1:3f9a…`), a citizenid to its first two (`AB…`). A key that does not fit this format shows only
     * its length (`?(12)`), `null` shows `—`. The full key belongs in the panel's own records, never in a log.
     */
    fun masked(raw: String?): String {
        if (raw == null) return "—"
        val match = regex.matchEntire(raw) ?: return "?(${raw.length})"
        var group = 0
        return parts.joinToString("") { part ->
            when (part) {
                is Part.Literal -> part.text
                is Part.Placeholder -> {
                    val value = match.groupValues[++group]
                    when (part.name) {
                        SLOT -> value.toIntOrNull()?.toString() ?: "?"
                        LICENSE -> value.lowercase().take(4) + "…"
                        else -> value.take(2) + "…"
                    }
                }
            }
        }
    }

    override fun toString(): String = template
    override fun equals(other: Any?): Boolean = other is CharacterIdFormat && other.template == template
    override fun hashCode(): Int = template.hashCode()

    private sealed interface Part {
        val regex: String

        data class Literal(val text: String) : Part {
            override val regex: String get() = Regex.escape(text)
        }

        data class Placeholder(val name: String) : Part {
            override val regex: String get() = PLACEHOLDER_REGEX.getValue(name)
        }
    }

    /** One proposal from real rows: the format and how many of the rows fit it. */
    data class Suggestion(val format: CharacterIdFormat, val matching: Int, val total: Int)

    companion object {
        const val SLOT = "slot"
        const val LICENSE = "license"
        const val CITIZEN_ID = "citizenid"
        const val MAX_LENGTH = 60

        /** Slots tried when every key of a player is needed (license change). */
        const val MAX_SLOT_SCAN = 20

        private val PLACEHOLDER_REGEX = mapOf(
            SLOT to "(\\d{1,2})",
            LICENSE to "([0-9a-fA-F]{8,64})",
            CITIZEN_ID to "([A-Za-z0-9]{1,${CharacterId.MAX_LENGTH}})",
        )
        private val TOKEN = Regex("\\{([a-z]+)}|([A-Za-z0-9_:.-]+)")

        val ESX_MULTICHARACTER = CharacterIdFormat("char{slot}:{license}")
        val LICENSE_ONLY = CharacterIdFormat("{license}")
        val CITIZEN_ID_ONLY = CharacterIdFormat("{citizenid}")

        /** Used when no layer of the mapping names a format. */
        val DEFAULT = ESX_MULTICHARACTER

        /** Why [template] is no valid format, `null` when it is one. */
        fun problem(template: String?): UiMessage? {
            val text = template?.trim().orEmpty()
            if (text.isEmpty()) return UiMessage("game-schema.character-id.empty")
            if (text.length > MAX_LENGTH) return UiMessage("game-schema.character-id.too-long", MAX_LENGTH)
            val parts = runCatching { split(text) }.getOrElse { return (it as? SchemaInputException)?.problem ?: throw it }
            val names = parts.filterIsInstance<Part.Placeholder>().map { it.name }
            return when {
                names.groupingBy { it }.eachCount().any { it.value > 1 } -> UiMessage("game-schema.character-id.duplicate")
                (LICENSE in names) == (CITIZEN_ID in names) -> UiMessage("game-schema.character-id.license-or-citizenid")
                SLOT in names && LICENSE !in names -> UiMessage("game-schema.character-id.slot-needs-license")
                parts.zipWithNext().any { (a, b) -> a is Part.Placeholder && b is Part.Placeholder } ->
                    UiMessage("game-schema.character-id.text-between")
                else -> null
            }
        }

        fun isValid(template: String?): Boolean = problem(template) == null

        fun of(template: String): CharacterIdFormat {
            problem(template)?.let { throw SchemaInputException(UiMessage("game-schema.error.character-id", template.take(MAX_LENGTH), it)) }
            return CharacterIdFormat(template.trim())
        }

        fun orNull(template: String?): CharacterIdFormat? = template?.takeIf(::isValid)?.let { CharacterIdFormat(it.trim()) }

        /** The format a framework profile starts with, by its key; [DEFAULT] for unknown ones. */
        fun defaultFor(frameworkKey: String?): CharacterIdFormat = when (frameworkKey?.lowercase()) {
            "qbcore", "qbox", "qb" -> CITIZEN_ID_ONLY
            else -> ESX_MULTICHARACTER
        }

        private val SLOTTED = Regex("^([A-Za-z_]{1,20})(\\d{1,2})([:._-])([0-9a-fA-F]{8,64})$")
        private val LICENSE_KEY = Regex("^(license:)?[0-9a-fA-F]{16,64}$")
        private val OPAQUE = Regex("^[A-Za-z0-9]{1,${CharacterId.MAX_LENGTH}}$")

        /**
         * The format that fits most of [samples] (real `character.id` values), or `null` when none fits even one.
         * Slotted keys give their prefix and separator (`Char{slot}-{license}`), plain license hashes `{license}`,
         * other letter-and-digit keys `{citizenid}`.
         */
        fun suggest(samples: Collection<String>): Suggestion? {
            val values = samples.map(String::trim).filter(String::isNotEmpty)
            if (values.isEmpty()) return null
            val candidates = values.mapNotNull { value ->
                SLOTTED.matchEntire(value)?.let { m -> "${m.groupValues[1]}{slot}${m.groupValues[3]}{license}" }
                    ?: LICENSE_KEY.matchEntire(value)?.let { m -> "${m.groupValues[1]}{license}" }
                    ?: value.takeIf(OPAQUE::matches)?.let { "{citizenid}" }
            }
            val best = candidates.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return null
            val format = orNull(best.key) ?: return null
            return Suggestion(format, values.count(format::matches), values.size)
        }

        private fun split(template: String): List<Part> {
            val result = mutableListOf<Part>()
            var index = 0
            while (index < template.length) {
                val match = TOKEN.matchAt(template, index)
                    ?: throw SchemaInputException(UiMessage("game-schema.character-id.character", template[index].toString()))
                val name = match.groupValues[1]
                result += when {
                    name.isEmpty() -> Part.Literal(match.value)
                    name in PLACEHOLDER_REGEX -> Part.Placeholder(name)
                    else -> throw SchemaInputException(
                        UiMessage("game-schema.character-id.unknown-placeholder", "{$name}", PLACEHOLDER_REGEX.keys.joinToString(", ") { "{$it}" }),
                    )
                }
                index = match.range.last + 1
            }
            return result
        }
    }
}
