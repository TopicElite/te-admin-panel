package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.entities.GrafanaLogGroup

/**
 * Allowed labels of a Grafana group. `jobs` is required; an empty rest means "not restricted".
 * Values are limited to [VALUE], so the generated matcher needs no escaping beyond the dot.
 */
data class LokiRule(
    val jobs: List<String>,
    val categories: List<String> = emptyList(),
    val resources: List<String> = emptyList(),
    val levels: List<String> = emptyList(),
) {
    /** The matchers put in front of every stream selector, or `null`: without a job the filter lets nothing through. */
    fun matchers(): String? {
        if (jobs.isEmpty()) return null
        val all = listOf("job" to jobs, "category" to categories, "resource" to resources, "level" to levels)
        if (all.any { (_, values) -> values.any { !VALUE.matches(it) } }) return null
        return all.filter { it.second.isNotEmpty() }.joinToString(", ") { (label, values) -> matcher(label, values) }
    }

    companion object {
        val VALUE = Regex("^[A-Za-z0-9_.:-]{1,64}$")

        fun of(group: GrafanaLogGroup) = LokiRule(group.jobList, group.categoryList, group.resourceList, group.levelList)

        private fun matcher(label: String, values: List<String>): String =
            if (values.size == 1) "$label=\"${values[0]}\""
            // Regex matchers are fully anchored in Loki. In the LogQL string `\\.` stands for the regex dot `\.`.
            else "$label=~\"(?:${values.joinToString("|") { it.replace(".", "\\\\.") }})\""
    }
}

class LokiQueryRejected(message: String) : RuntimeException(message)

/**
 * Puts a group's matchers into **every** stream selector of a LogQL query. Outside strings every `{` starts a
 * selector (templates like `{{.x}}` are always quoted), and Loki ANDs the matchers, so a query can only narrow
 * them; a brace that is no selector breaks the query, which fails towards "nothing visible". Refused is whatever
 * this tokenizer and Loki's lexer (Go `text/scanner`) could split differently: comments, single quotes (Go
 * character literals) and unclosed strings, or a selector could hide in what one side reads as text.
 */
object LokiQueryGuard {

    const val MAX_LENGTH = 20_000

    fun restrict(query: String, matchers: String): String {
        if (query.length > MAX_LENGTH) throw LokiQueryRejected("Abfrage zu lang")
        val out = StringBuilder(query.length + 64)
        var i = 0
        while (i < query.length) {
            i = when (val c = query[i]) {
                '"' -> copyThrough(query, i, endOfQuoted(query, i), out)
                '`' -> copyThrough(query, i, endOfRaw(query, i), out)
                '\'' -> throw LokiQueryRejected("Einfache Anführungszeichen sind nicht erlaubt")
                '#' -> throw LokiQueryRejected("Kommentare sind nicht erlaubt")
                '{' -> insertMatchers(query, i, matchers, out)
                else -> {
                    if (opensComment(query, i)) throw LokiQueryRejected("Kommentare sind nicht erlaubt")
                    out.append(c)
                    i + 1
                }
            }
        }
        return out.toString()
    }

    /** Selector for endpoints without a query (label lists, series). */
    fun selector(matchers: String): String = "{$matchers}"

    private fun copyThrough(query: String, start: Int, end: Int, out: StringBuilder): Int {
        out.append(query, start, end + 1)
        return end + 1
    }

    /** Matchers right behind the brace, separated from the query's own matchers unless the selector is empty. */
    private fun insertMatchers(query: String, brace: Int, matchers: String, out: StringBuilder): Int {
        out.append('{').append(matchers)
        var j = brace + 1
        while (j < query.length && query[j].isWhitespace()) j++
        if (j < query.length && query[j] != '}') out.append(", ")
        return brace + 1
    }

    private fun opensComment(query: String, i: Int): Boolean =
        query[i] == '/' && i + 1 < query.length && (query[i + 1] == '/' || query[i + 1] == '*')

    private fun endOfRaw(query: String, start: Int): Int {
        val end = query.indexOf('`', start + 1)
        if (end < 0) throw LokiQueryRejected("Zeichenkette nicht geschlossen")
        return end
    }

    private fun endOfQuoted(query: String, start: Int): Int {
        var i = start + 1
        while (i < query.length) {
            when (query[i]) {
                '\\' -> i += 2
                '"' -> return i
                '\n' -> throw LokiQueryRejected("Zeilenumbruch in einer Zeichenkette")
                else -> i++
            }
        }
        throw LokiQueryRejected("Zeichenkette nicht geschlossen")
    }
}
