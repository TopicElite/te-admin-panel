package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.UiMessage

/**
 * A value of the schema mapping that was rejected (a name, a path, a format). [problem] is the text for the page
 * (`GameSchemaController` resolves it in the user's language); the exception message is its key for logs.
 */
class SchemaInputException(val problem: UiMessage) : IllegalArgumentException(problem.toString())

/**
 * A table or column name that may go into game-database SQL. The only way to put a name that is not a constant
 * into a statement: it is checked here and quoted by jOOQ (or by [quoted] for the remaining string SQL). Values
 * never go into SQL text, they are always bind parameters.
 *
 * A plain class rather than a value class: Thymeleaf and Spring read it through getters, which Kotlin would
 * rename for a value class.
 *
 * Allowed are letters, digits, `_` and `$` (what MySQL and MariaDB accept unquoted) plus `-` and `#`, which real
 * scripts use (`zerio-bossmenu-transactions`, a column `#`), at most 64 characters. Every name is quoted wherever
 * it goes into SQL ([quoted], jOOQ with `RenderQuotedNames.ALWAYS`), so `-` and `#` are plain characters there.
 * Backticks, quotes, spaces, dots, semicolons and control characters stay out, so a name can never close its
 * quoting, start a comment outside it or reach into another schema.
 */
class SqlIdentifier private constructor(val name: String) {
    /** Backtick-quoted for MySQL/MariaDB string SQL. */
    val quoted: String get() = "`$name`"

    override fun toString(): String = name
    override fun equals(other: Any?): Boolean = other is SqlIdentifier && other.name == name
    override fun hashCode(): Int = name.hashCode()

    companion object {
        const val MAX_LENGTH = 64
        private val PATTERN = Regex("^[A-Za-z0-9_$#-]{1,$MAX_LENGTH}$")

        fun of(name: String): SqlIdentifier {
            if (!isValid(name)) throw SchemaInputException(UiMessage("game-schema.error.identifier", name.take(80)))
            return SqlIdentifier(name)
        }

        fun orNull(name: String?): SqlIdentifier? = name?.takeIf(::isValid)?.let(::SqlIdentifier)

        fun isValid(name: String?): Boolean = name != null && PATTERN.matches(name) && !name.all(Char::isDigit)
    }
}

/**
 * A path into a JSON column (`$.money`, `$.grade.level`, `$[0]`). Only object keys made of identifier
 * characters and array indexes; the path still goes into SQL as a bind parameter.
 */
class JsonPath private constructor(val path: String) {
    override fun toString(): String = path
    override fun equals(other: Any?): Boolean = other is JsonPath && other.path == path
    override fun hashCode(): Int = path.hashCode()

    companion object {
        private val PATTERN = Regex("^\\$((\\.[A-Za-z_][A-Za-z0-9_]{0,63})|(\\[[0-9]{1,4}]))+$")

        fun of(path: String): JsonPath {
            if (!isValid(path)) throw SchemaInputException(UiMessage("game-schema.error.json-path", path.take(80)))
            return JsonPath(path)
        }

        fun isValid(path: String?): Boolean = path != null && path.length <= 200 && PATTERN.matches(path)
    }
}
