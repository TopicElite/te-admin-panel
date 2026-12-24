package de.topicelite.admin_panel.services.fivem

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import de.topicelite.admin_panel.i18n.InvalidInputException
import de.topicelite.admin_panel.i18n.UiMessage

/** A Lua block that is not plain data; the message names the problem and the line. */
class LuaDataException(problem: UiMessage) : InvalidInputException(problem)

/**
 * Lua data blocks (the fields of a table constructor) as JSON and back. The same subset of Lua that
 * [LuaGeneratorService.requireLuaData] allows: numbers, strings, `true`/`false`/`nil`, tables and
 * `vec2/3/4(…)`/`vector2/3/4(…)` with numbers. Nothing else, so a block that passes cannot run code.
 *
 * JSON form, shared with te_bridge (`te_bridge/server/items/luadata.lua`):
 * - a table with only the keys 1…n becomes an array, any other table an object (number keys as text);
 * - a vector becomes `{"__vec":[x,y,z]}`;
 * - `nil` values are left out, like in Lua;
 * - integers stay integers, `1.0` stays a decimal.
 */
object LuaData {
    private val nodes = JsonNodeFactory.instance

    /** The fields of [text] (without the surrounding braces) as an object. */
    fun parseFields(text: String): ObjectNode {
        val table = LuaDataParser(normalize(text)).fields()
        return table as? ObjectNode ?: nodes.objectNode().also { obj ->
            (table as ArrayNode).forEachIndexed { i, v -> obj.set<JsonNode>((i + 1).toString(), v) }
        }
    }

    /** `null` when [text] is plain data, otherwise the problem. */
    fun problem(text: String): UiMessage? = try {
        LuaDataParser(normalize(text)).fields()
        null
    } catch (e: LuaDataException) {
        e.problem
    }

    /** The fields of [obj] as Lua lines `key = value,` (sorted, one per line). */
    fun renderFields(obj: ObjectNode, indent: String = ""): String = buildString {
        obj.fieldNames().asSequence().sorted().forEach { key ->
            append(indent).append(luaKey(key)).append(" = ")
            writeValue(obj.get(key), indent, this)
            append(",\n")
        }
    }

    fun isVector(node: JsonNode?): Boolean =
        node is ObjectNode && node.size() == 1 && node.get(VEC)?.let { it.isArray && it.size() in 2..4 && it.all(JsonNode::isNumber) } == true

    private fun writeValue(node: JsonNode, indent: String, out: StringBuilder) {
        when {
            node.isTextual -> out.append(luaString(node.asText()))
            node.isIntegralNumber -> out.append(node.asText())
            node.isNumber -> out.append(luaDecimal(node.asDouble()))
            node.isBoolean -> out.append(node.asBoolean())
            isVector(node) -> {
                val values = node.get(VEC)
                out.append("vec").append(values.size()).append('(')
                values.forEachIndexed { i, v ->
                    if (i > 0) out.append(", ")
                    if (v.isIntegralNumber) out.append(v.asText()) else out.append(luaDecimal(v.asDouble()))
                }
                out.append(')')
            }
            node is ArrayNode -> {
                if (node.isEmpty) { out.append("{}"); return }
                val inner = "$indent\t"
                out.append("{\n")
                node.forEach { v -> out.append(inner); writeValue(v, inner, out); out.append(",\n") }
                out.append(indent).append('}')
            }
            node is ObjectNode -> {
                if (node.isEmpty) { out.append("{}"); return }
                out.append("{\n").append(renderFields(node, "$indent\t")).append(indent).append('}')
            }
            else -> out.append("nil")
        }
    }

    private fun luaKey(key: String): String = when {
        key.matches(NAME) && key !in LuaDataParser.KEYWORDS -> key
        key.matches(INTEGER) -> "[$key]"
        else -> "[${luaString(key)}]"
    }

    /** Double-quoted Lua string; control characters as `\ddd`. */
    fun luaString(value: String): String = buildString {
        append('"')
        for (c in value) {
            when {
                c == '\\' -> append("\\\\")
                c == '"' -> append("\\\"")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c.code < 32 -> append('\\').append(c.code)
                else -> append(c)
            }
        }
        append('"')
    }

    private fun luaDecimal(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        val text = value.toBigDecimal().stripTrailingZeros().toPlainString()
        return if ('.' in text) text else "$text.0"
    }

    private fun normalize(text: String) = text.replace("\r\n", "\n").replace("\r", "\n")

    const val VEC = "__vec"
    private val NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")
    private val INTEGER = Regex("-?\\d+")
}

/**
 * Recursive descent over exactly the Lua subset that describes data. Character classes as ASCII ranges, not
 * `Char.isLetter`/`isDigit` — those let through Unicode characters Lua does not know.
 *
 * Grammar (Lua table constructor without expressions):
 * ```
 * fieldlist := { field (',' | ';') } [field]        -- ends at '}' or at the end of the text
 * field     := '[' (number | string) ']' '=' value | Name '=' value | value
 * value     := nil | true | false | ['-'] number | string | '{' fieldlist '}'
 *            | (vec2|vec3|vec4|vector2|vector3|vector4) '(' ['-'] number {',' ['-'] number} ')'
 * ```
 * Whitespace: blank, tab, `\n`, `--` line comments (`--[` refused). Strings without line breaks and only known
 * escapes — a `\z` or `\` + line break would undo the line logic of the generator.
 */
private class LuaDataParser(private val src: String) {
    private val nodes = JsonNodeFactory.instance
    private var pos = 0
    private var depth = 0

    fun fields(): JsonNode = fieldList(closing = null)

    private fun fail(what: UiMessage): Nothing {
        val line = src.substring(0, minOf(pos, src.length)).count { it == '\n' } + 1
        throw LuaDataException(UiMessage("inventory.lua-data.at-line", what, line.toString()))
    }

    private fun at(i: Int): Char? = src.getOrNull(i)
    private fun isDigit(c: Char?) = c != null && c in '0'..'9'
    private fun isNameStart(c: Char?) = c != null && (c in 'a'..'z' || c in 'A'..'Z' || c == '_')
    private fun isNameChar(c: Char?) = isNameStart(c) || isDigit(c)

    /** Skips whitespace and line comments, returns the next character (or `null` at the end). */
    private fun peek(): Char? {
        while (pos < src.length) {
            val c = src[pos]
            when {
                c == ' ' || c == '\t' || c == '\n' -> pos++
                c == '-' && at(pos + 1) == '-' -> {
                    if (at(pos + 2) == '[') fail(UiMessage("inventory.lua-data.block-comment"))
                    val nl = src.indexOf('\n', pos)
                    pos = if (nl < 0) src.length else nl
                }
                else -> break
            }
        }
        return at(pos)
    }

    private fun expect(ch: Char) {
        if (peek() != ch) fail(UiMessage("inventory.lua-data.expected", ch.toString()))
        pos++
    }

    /** Positional values get the keys 1, 2, …; later keys overwrite earlier ones, like in Lua. */
    private fun fieldList(closing: Char?): JsonNode {
        val entries = LinkedHashMap<Any, JsonNode?>()
        var position = 0L
        while (true) {
            val c = peek()
            if (c == null) {
                if (closing == null) break
                fail(UiMessage("inventory.lua-data.open-table"))
            }
            if (closing != null && c == closing) break
            val (key, value) = field()
            entries[key ?: ++position] = value
            val s = peek()
            if (s == ',' || s == ';') { pos++; continue }
            if (s == null && closing == null) break
            if (closing != null && s == closing) break
            fail(UiMessage("inventory.lua-data.expected", ","))
        }
        return table(entries.filterValues { it != null }.mapValues { it.value!! })
    }

    private fun table(entries: Map<Any, JsonNode>): JsonNode {
        val keys = entries.keys
        if (keys.isNotEmpty() && keys.all { it is Long } && keys.map { it as Long }.sorted() == (1L..keys.size).toList()) {
            return nodes.arrayNode().also { arr -> (1L..keys.size).forEach { arr.add(entries[it]) } }
        }
        return nodes.objectNode().also { obj -> entries.forEach { (k, v) -> obj.set<JsonNode>(k.toString(), v) } }
    }

    /** Key (`null` = positional) and value (`null` = `nil`). */
    private fun field(): Pair<Any?, JsonNode?> {
        val c = peek()
        return when {
            c == '[' -> {
                pos++
                val k = peek()
                val key: Any = if (k == '\'' || k == '"') string() else signedNumber().let { n -> if (n.isIntegralNumber) n.asLong() else n.asText() }
                expect(']'); expect('=')
                key to value()
            }
            isNameStart(c) -> {
                val start = pos
                val name = readName()
                if (peek() == '=') {
                    if (name in KEYWORDS) fail(UiMessage("inventory.lua-data.keyword", name))
                    pos++
                    name to value()
                } else {
                    pos = start
                    null to value()
                }
            }
            else -> null to value()
        }
    }

    private fun value(): JsonNode? {
        val c = peek() ?: fail(UiMessage("inventory.lua-data.no-value"))
        return when {
            c == '{' -> {
                if (++depth > MAX_DEPTH) fail(UiMessage("inventory.lua-data.too-deep"))
                pos++
                val table = fieldList(closing = '}')
                expect('}')
                depth--
                table
            }
            c == '\'' || c == '"' -> nodes.textNode(string())
            c == '-' || c == '.' || isDigit(c) -> signedNumber()
            isNameStart(c) -> {
                when (val name = readName()) {
                    "nil" -> null
                    "true" -> nodes.booleanNode(true)
                    "false" -> nodes.booleanNode(false)
                    in VECTORS -> vectorCall()
                    else -> fail(UiMessage("inventory.lua-data.no-data", name))
                }
            }
            else -> fail(UiMessage("inventory.lua-data.unexpected", c.toString()))
        }
    }

    private fun vectorCall(): JsonNode {
        expect('(')
        val values = nodes.arrayNode()
        while (true) {
            values.add(signedNumber())
            if (values.size() > 4) fail(UiMessage("inventory.lua-data.vector-size"))
            if (peek() == ',') { pos++; continue }
            expect(')')
            return nodes.objectNode().set(LuaData.VEC, values)
        }
    }

    private fun signedNumber(): JsonNode {
        val negative = peek() == '-'
        if (negative) pos++
        val c = peek()
        if (!isDigit(c) && c != '.') fail(UiMessage("inventory.lua-data.number-expected"))
        val start = pos
        while (isDigit(at(pos))) pos++
        if (at(pos) == '.') { pos++; while (isDigit(at(pos))) pos++ }
        if (at(pos) == 'e' || at(pos) == 'E') {
            pos++
            if (at(pos) == '+' || at(pos) == '-') pos++
            while (isDigit(at(pos))) pos++
        }
        val t = src.substring(start, pos)
        // Lua reads adjacent letters and dots into the number (`3x`, `1..2` = malformed number).
        if (!t.matches(UNSIGNED_NUMBER) || isNameChar(at(pos)) || at(pos) == '.') fail(UiMessage("inventory.lua-data.number-invalid", t))
        val signed = if (negative) "-$t" else t
        return if (t.matches(DIGITS)) {
            signed.toLongOrNull()?.let { nodes.numberNode(it) } ?: nodes.numberNode(signed.toDouble())
        } else {
            nodes.numberNode(signed.toDouble())
        }
    }

    private fun string(): String {
        val quote = src[pos]
        pos++
        val out = StringBuilder()
        while (true) {
            val c = at(pos) ?: fail(UiMessage("inventory.lua-data.open-string"))
            when {
                c == quote -> { pos++; return out.toString() }
                c == '\n' -> fail(UiMessage("inventory.lua-data.string-break"))
                c == '\\' -> {
                    pos++
                    val e = at(pos) ?: fail(UiMessage("inventory.lua-data.backslash"))
                    when {
                        e == '\n' -> fail(UiMessage("inventory.lua-data.backslash"))
                        e in ESCAPES -> { out.append(ESCAPES.getValue(e)); pos++ }
                        isDigit(e) -> {
                            val s = pos
                            while (pos - s < 3 && isDigit(at(pos))) pos++
                            val code = src.substring(s, pos).toInt()
                            if (code > 255) fail(UiMessage("inventory.lua-data.escape", "\\${src.substring(s, pos)}"))
                            out.append(code.toChar())
                        }
                        else -> fail(UiMessage("inventory.lua-data.escape", "\\$e"))
                    }
                }
                else -> { out.append(c); pos++ }
            }
        }
    }

    private fun readName(): String {
        val start = pos
        while (isNameChar(at(pos))) pos++
        return src.substring(start, pos)
    }

    companion object {
        const val MAX_DEPTH = 50
        val UNSIGNED_NUMBER = Regex("(\\d+(\\.\\d*)?|\\.\\d+)([eE][-+]?\\d+)?")
        val DIGITS = Regex("\\d+")
        val VECTORS = setOf("vec2", "vec3", "vec4", "vector2", "vector3", "vector4")
        val KEYWORDS = setOf(
            "and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto", "if",
            "in", "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while",
        )
        val ESCAPES = mapOf(
            '\\' to '\\', '\'' to '\'', '"' to '"', 'n' to '\n', 't' to '\t', 'r' to '\r',
            'a' to '\u0007', 'b' to '\b', 'f' to '\u000C', 'v' to '\u000B',
        )
    }
}
