package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * How one server compares plates: with or without case, with or without the spaces at the edges. The default is
 * what the panel always did: without case (`LOWER(...)` for embedded plates, the `_ci` collation of the column for
 * whole values) and the edges as the database compares them.
 *
 * One rule for every place that looks for a plate: the scan, the rewrite, the backup and the verification of a plate
 * change, the vehicle delete and the live check of a new plate.
 */
data class PlateComparison(val ignoreCase: Boolean = true, val trimEdges: Boolean = false) {

    /** Whether [a] and [b] name the same plate. The edges never count here: both come trimmed from an input field. */
    fun same(a: String, b: String): Boolean = a.trim().equals(b.trim(), ignoreCase = ignoreCase)

    /** SQL condition for a column whose whole value is the plate; the parameters come from [exactParams]. */
    fun exactCondition(column: String): String {
        val value = if (trimEdges) "TRIM(`$column`)" else "`$column`"
        // `= ?` first so an index on the column still narrows the rows; the binary comparison then adds the case.
        return if (ignoreCase) "$value = ?" else "$value = ? AND CAST($value AS BINARY) = CAST(? AS BINARY)"
    }

    fun exactParams(plate: String): List<Any> {
        val value = if (trimEdges) plate.trim() else plate
        return if (ignoreCase) listOf(value) else listOf(value, value)
    }

    /**
     * SQL condition for a plate **inside** a longer value, three parameters from [embedParams]: `LIKE` pattern,
     * plate length, context regex. `CHAR_LENGTH(...) > ?` instead of `<> ?`, because the inequality on a JSON column
     * parses the right operand as JSON and fails. Without case the value is lowered (independent of the collation);
     * with case the regex switches case sensitivity on itself (`(?-i)`, PCRE on MariaDB, ICU on MySQL 8).
     */
    fun embedCondition(column: String): String =
        if (ignoreCase) "`$column` LIKE ? AND CHAR_LENGTH(`$column`) > ? AND LOWER(`$column`) REGEXP ?"
        else "`$column` LIKE ? AND CHAR_LENGTH(`$column`) > ? AND `$column` REGEXP ?"

    /**
     * The three parameters of [embedCondition]. The regex reads `((plate|kennzeichen)[^a-z0-9]{0,6}|^\[ *)["']<plate>["']`:
     * behind a plate key or as the first list value, quoted on both sides; with [trimEdges] spaces inside the quotes
     * are allowed.
     */
    fun embedParams(plate: String): List<Any> {
        val value = if (trimEdges) plate.trim() else plate
        val regex = if (ignoreCase) "$CONTEXT_LOWER$QUOTE$edge${quote(value.lowercase())}$edge$QUOTE"
        else "(?-i)$CONTEXT_CASED$QUOTE$edge${quote(value)}$edge$QUOTE"
        return listOf("%$value%", value.length, regex)
    }

    /** The spellings of [plate] that stand in [value] in the context of [embedCondition], following this rule. */
    fun embeddedSpellings(value: String, plate: String): Set<String> {
        val wanted = if (trimEdges) plate.trim() else plate
        val context = Regex(
            "$CONTEXT_CASED$QUOTE$edge(${Regex.escape(wanted)})$edge$QUOTE",
            if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet(),
        )
        return context.findAll(value).mapNotNull { it.groups[2]?.value }.toSet()
    }

    private val edge: String get() = if (trimEdges) " *" else ""

    companion object {
        /** What the panel did before the setting existed, and what a server without a row gets. */
        val DEFAULT = PlateComparison()

        /** Key names in front of an embedded plate; the part also hits `numberplate`, `vehicle_plate`. */
        private const val KEY = "(plate|kennzeichen)"

        /** Characters between key and opening quote (`":`, ` = `, …), on a lowered value. */
        private const val GAP_LOWER = "[^a-z0-9]{0,6}"

        /**
         * The plate as the **first** value of a list (`["AB 123", …]`). ⚠️ Anchored: without `^` every `,"1"` in the
         * middle of a props JSON would hit.
         */
        private const val LIST = "^\\[ *"

        /** Quote around the value, JSON `"` as Lua `'`, **required on both sides** (`"plateIndex":1`, `"KING2"`). */
        private const val QUOTE = "[\"']"

        private const val CONTEXT_LOWER = "($KEY$GAP_LOWER|$LIST)"

        /** The same context on a value as it is: the key without case, the gap without letters of either case. */
        private const val CONTEXT_CASED = "((?i:plate|kennzeichen)[^a-zA-Z0-9]{0,6}|$LIST)"

        private val REGEX_SPECIAL = Regex("""[\\^$.|?*+()\[\]{}]""")

        /** A plate from the database may hold more than `[A-Za-z0-9 ]`; inside the regex it stays a literal. */
        private fun quote(text: String): String = text.replace(REGEX_SPECIAL) { "\\" + it.value }
    }
}

/**
 * The plate te_staff gives a vehicle with "Add to database" (German "In DB geben") when the staff member types none, and the longest plate one
 * may type there or set in the panel. [pattern]: `@` a letter, `#` a digit, `*` a letter or a digit, anything else
 * (`A`–`Z`, `0`–`9`, space) stays as it is. The default `@@@ ###` is what te_staff always generated (`ABC 123`).
 */
data class PlateFormat(val pattern: String = DEFAULT_PATTERN, val maxLength: Int = MAX_LENGTH) {
    init {
        problem(pattern, maxLength)?.let { throw SchemaInputException(it) }
    }

    companion object {
        const val DEFAULT_PATTERN = "@@@ ###"

        /**
         * GTA V shows at most 8 characters, and the shortest plate column of a game database is `varchar(8)`.
         * Anything longer would be cut when written and drift apart afterwards.
         */
        const val MAX_LENGTH = 8

        // Before DEFAULT: building it runs the check, which needs the pattern.
        private val PATTERN = Regex("^[A-Z0-9 @#*]+$")
        private const val PLACEHOLDERS = "@#*"

        val DEFAULT = PlateFormat()

        /** The format from the form, upper-cased; throws [SchemaInputException] with the reason. */
        fun of(pattern: String, maxLength: Int): PlateFormat = PlateFormat(pattern.uppercase(), maxLength)

        /** `null` for a missing or broken stored value: the default applies. */
        fun orNull(pattern: String?, maxLength: Int?): PlateFormat? =
            if (pattern == null || maxLength == null || problem(pattern, maxLength) != null) null else PlateFormat(pattern, maxLength)

        private fun problem(pattern: String, maxLength: Int): UiMessage? = when {
            maxLength !in 1..MAX_LENGTH -> UiMessage("game-schema.plates.format.error.length", MAX_LENGTH)
            pattern.isEmpty() || pattern.length > maxLength -> UiMessage("game-schema.plates.format.error.pattern-length", maxLength)
            !PATTERN.matches(pattern) -> UiMessage("game-schema.plates.format.error.chars")
            pattern.none { it in PLACEHOLDERS } -> UiMessage("game-schema.plates.format.error.placeholder")
            pattern.startsWith(' ') || pattern.endsWith(' ') -> UiMessage("game-schema.plates.format.error.edges")
            else -> null
        }
    }
}
