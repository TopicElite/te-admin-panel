package de.topicelite.admin_panel.dataimport

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.i18n.UiMessage

/** A CSV or JSON file as columns and rows of text, before the field mapping. */
data class ImportTable(val columns: List<String>, val rows: List<Map<String, String>>) {

    class InvalidTableException(ui: UiMessage) : ImportProblem(ui)

    companion object {
        const val MAX_ROWS = 200_000
        private val DELIMITERS = listOf(';', ',', '\t')

        /** JSON when the content starts with `[` or `{`, CSV otherwise. */
        fun read(bytes: ByteArray): ImportTable {
            val text = String(bytes, Charsets.UTF_8).removePrefix("﻿")
            val start = text.trimStart().firstOrNull() ?: throw InvalidTableException(UiMessage("import.error.file-empty"))
            return if (start == '[' || start == '{') readJson(text) else readCsv(text)
        }

        fun readCsv(text: String): ImportTable {
            val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: throw InvalidTableException(UiMessage("import.error.file-empty"))
            val delimiter = DELIMITERS.maxBy { d -> firstLine.count { it == d } }
            val records = parseCsv(text, delimiter).filter { row -> row.any { it.isNotBlank() } }
            if (records.isEmpty()) throw InvalidTableException(UiMessage("import.error.file-empty"))
            val header = uniqueNames(records.first().map { it.trim() })
            if (records.size - 1 > MAX_ROWS) throw InvalidTableException(UiMessage("import.error.too-many-rows", MAX_ROWS))
            val rows = records.drop(1).map { values -> header.indices.associate { header[it] to values.getOrElse(it) { "" }.trim() } }
            return ImportTable(header, rows)
        }

        fun readJson(text: String): ImportTable {
            val root = try {
                jacksonObjectMapper().readTree(text)
            } catch (e: Exception) {
                throw InvalidTableException(UiMessage("import.error.invalid-json", e.message?.lineSequence()?.firstOrNull().orEmpty()))
            }
            val array = when {
                root.isArray -> root
                root.isObject -> root.properties().map { it.value }.firstOrNull { it.isArray }
                else -> null
            } ?: throw InvalidTableException(UiMessage("import.error.json-no-list"))
            if (array.size() > MAX_ROWS) throw InvalidTableException(UiMessage("import.error.too-many-entries", MAX_ROWS))
            val rows = array.filter { it.isObject }.map { node -> linkedMapOf<String, String>().also { flatten(node, "", it) } }
            if (rows.isEmpty()) throw InvalidTableException(UiMessage("import.error.json-no-objects"))
            val columns = rows.flatMap { it.keys }.distinct()
            return ImportTable(columns, rows.map { row -> columns.associateWith { row[it].orEmpty() } })
        }

        private fun flatten(node: JsonNode, prefix: String, into: MutableMap<String, String>) {
            when {
                node.isObject -> node.properties().forEach { (key, value) -> flatten(value, if (prefix.isEmpty()) key else "$prefix.$key", into) }
                node.isArray -> into[prefix] = node.joinToString(",") { if (it.isValueNode) it.asText() else it.toString() }
                node.isNull -> into[prefix] = ""
                else -> into[prefix] = node.asText().trim()
            }
        }

        private fun uniqueNames(names: List<String>): List<String> {
            val seen = mutableMapOf<String, Int>()
            return names.mapIndexed { index, raw ->
                val name = raw.ifEmpty { "Spalte ${index + 1}" }
                val count = seen.merge(name, 1, Int::plus)!!
                if (count == 1) name else "$name ($count)"
            }
        }

        /** RFC 4180: quoted fields may contain the delimiter, line breaks and doubled quotes. */
        private fun parseCsv(text: String, delimiter: Char): List<List<String>> {
            val records = mutableListOf<List<String>>()
            var record = mutableListOf<String>()
            val field = StringBuilder()
            var quoted = false
            var i = 0
            while (i < text.length) {
                val c = text[i]
                when {
                    quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                    c == '"' && (quoted || field.isEmpty()) -> quoted = !quoted
                    quoted -> field.append(c)
                    c == delimiter -> { record.add(field.toString()); field.clear() }
                    c == '\r' -> Unit
                    c == '\n' -> { record.add(field.toString()); field.clear(); records.add(record); record = mutableListOf() }
                    else -> field.append(c)
                }
                i++
            }
            if (field.isNotEmpty() || record.isNotEmpty()) { record.add(field.toString()); records.add(record) }
            return records
        }
    }
}
