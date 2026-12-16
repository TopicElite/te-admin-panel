package de.topicelite.admin_panel.services.fivem

/** A syntax error in Lua code; [line] counts from 1 within the checked text. */
class LuaSyntaxException(val reason: String, val line: Int) : IllegalArgumentException("$reason (line $line)")

/** One top-level field of a raw Lua block: its source text (without the separator) and its key, if it has one. */
data class LuaField(val key: String?, val source: String)

/**
 * Syntax check for the raw Lua of an item (the fields of a table constructor that may contain code), without
 * running anything. A recursive descent over the grammar of Lua 5.4 plus what CfxLua adds and item files use:
 * backtick hashes (`` `prop_x` ``), compound assignment (`+=`, `-=` …) and safe navigation (`a?.b`).
 *
 * Why in the panel and not only in te_bridge: the panel answers when the item is saved, the bridge only when it
 * runs and picks up its mailbox. te_bridge checks again with the real `load` of the server before it writes the
 * file (te_bridge/server/items/oxfiles.lua), so CfxLua stays the authority; this check catches typos early.
 *
 * Not checked (like `luac -p` would not either): unknown globals, wrong types, `goto` targets.
 */
object LuaSyntax {
    /** Checks [text] as the fields of a table constructor (what the raw Lua of an item is). */
    fun checkFields(text: String) {
        fields(text)
    }

    /** `null` when [text] parses as fields, otherwise the error. */
    fun problem(text: String): LuaSyntaxException? = try {
        fields(text)
        null
    } catch (e: LuaSyntaxException) {
        e
    }

    /** The top-level fields of [text], each with its source; throws [LuaSyntaxException]. */
    fun fields(text: String): List<LuaField> = normalize(text).let { LuaSyntaxParser(it, Lexer(it).tokens()).fieldsAtTop() }

    /** Checks [text] as a chunk (statements). */
    fun checkChunk(text: String) {
        normalize(text).let { LuaSyntaxParser(it, Lexer(it).tokens()).chunk() }
    }

    private fun normalize(text: String) = text.replace("\r\n", "\n").replace("\r", "\n")

    internal enum class T { NAME, KEYWORD, NUMBER, STRING, OP, EOF }

    internal data class Token(val type: T, val text: String, val line: Int, val start: Int, val end: Int, val value: String? = null)

    private val KEYWORDS = setOf(
        "and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto", "if", "in",
        "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while",
    )

    /** Longest first, so that `...` wins over `..` and `<<=` over `<<`. */
    private val OPERATORS = listOf(
        "...", "<<=", ">>=", "//=",
        "..", "==", "~=", "<=", ">=", "<<", ">>", "//", "::", "+=", "-=", "*=", "/=", "%=", "^=", "&=", "|=", "?.",
        "+", "-", "*", "/", "%", "^", "#", "&", "~", "|", "<", ">", "=", "(", ")", "{", "}", "[", "]", ";", ":", ",", ".",
    )

    private class Lexer(private val src: String) {
        private var pos = 0
        private var line = 1

        fun tokens(): List<Token> {
            val list = mutableListOf<Token>()
            while (true) {
                skipSpace()
                if (pos >= src.length) {
                    list += Token(T.EOF, "<eof>", line, pos, pos)
                    return list
                }
                list += next()
            }
        }

        private fun fail(reason: String): Nothing = throw LuaSyntaxException(reason, line)

        private fun at(i: Int): Char? = src.getOrNull(i)

        private fun skipSpace() {
            while (pos < src.length) {
                val c = src[pos]
                when {
                    c == '\n' -> { line++; pos++ }
                    c == ' ' || c == '\t' || c == '\u000B' || c == '\u000C' -> pos++
                    c == '-' && at(pos + 1) == '-' -> {
                        pos += 2
                        val level = longBracketLevel()
                        if (level >= 0) longBracket(level, "comment")
                        else while (pos < src.length && src[pos] != '\n') pos++
                    }
                    else -> return
                }
            }
        }

        /** At `[` followed by `=`* and `[`: the number of `=`, otherwise -1 (position unchanged). */
        private fun longBracketLevel(): Int {
            if (at(pos) != '[') return -1
            var i = pos + 1
            while (at(i) == '=') i++
            return if (at(i) == '[') i - pos - 1 else -1
        }

        private fun longBracket(level: Int, what: String): String {
            val close = "]" + "=".repeat(level) + "]"
            val startLine = line
            pos += level + 2
            val end = src.indexOf(close, pos)
            if (end < 0) throw LuaSyntaxException("unfinished long $what", startLine)
            val body = src.substring(pos, end)
            line += body.count { it == '\n' }
            pos = end + close.length
            return body
        }

        private fun next(): Token {
            val start = pos
            val startLine = line
            val c = src[pos]
            fun token(type: T, value: String? = null) = Token(type, src.substring(start, pos), startLine, start, pos, value)
            return when {
                c.isAsciiLetter() || c == '_' -> {
                    while (pos < src.length && (src[pos].isAsciiLetter() || src[pos].isAsciiDigit() || src[pos] == '_')) pos++
                    val word = src.substring(start, pos)
                    token(if (word in KEYWORDS) T.KEYWORD else T.NAME)
                }
                c.isAsciiDigit() || (c == '.' && at(pos + 1)?.isAsciiDigit() == true) -> { number(); token(T.NUMBER) }
                c == '"' || c == '\'' -> { val v = quoted(c); token(T.STRING, v) }
                c == '`' -> {
                    pos++
                    while (pos < src.length && src[pos] != '`' && src[pos] != '\n') pos++
                    if (at(pos) != '`') fail("unfinished backtick string")
                    pos++
                    token(T.STRING, src.substring(start + 1, pos - 1))
                }
                c == '[' && longBracketLevel() >= 0 -> { val v = longBracket(longBracketLevel(), "string"); token(T.STRING, v) }
                else -> {
                    val op = OPERATORS.firstOrNull { src.startsWith(it, pos) } ?: fail("unexpected symbol near '$c'")
                    pos += op.length
                    token(T.OP)
                }
            }
        }

        private fun number() {
            if (src[pos] == '0' && (at(pos + 1) == 'x' || at(pos + 1) == 'X')) {
                pos += 2
                val digits = pos
                while (pos < src.length && (src[pos].isHexDigit() || src[pos] == '.')) pos++
                if (pos == digits) fail("malformed number")
                if (at(pos) == 'p' || at(pos) == 'P') exponent()
            } else {
                while (pos < src.length && (src[pos].isAsciiDigit() || src[pos] == '.')) pos++
                if (at(pos) == 'e' || at(pos) == 'E') exponent()
            }
            val text = src.substring(0, pos).takeLastWhile { it.isLetterOrDigit() || it == '.' }
            if (text.count { it == '.' } > 1) fail("malformed number near '$text'")
            if (at(pos)?.let { it.isAsciiLetter() || it == '_' } == true) fail("malformed number near '$text${src[pos]}'")
        }

        private fun exponent() {
            pos++
            if (at(pos) == '+' || at(pos) == '-') pos++
            if (at(pos)?.isAsciiDigit() != true) fail("malformed number")
            while (pos < src.length && src[pos].isAsciiDigit()) pos++
        }

        private fun quoted(quote: Char): String {
            pos++
            val out = StringBuilder()
            while (true) {
                val c = at(pos) ?: fail("unfinished string")
                when (c) {
                    quote -> { pos++; return out.toString() }
                    '\n' -> fail("unfinished string")
                    '\\' -> {
                        val e = at(pos + 1) ?: fail("unfinished string")
                        when {
                            e in "abfnrtv\\\"'" -> pos += 2
                            e == '\n' -> { line++; pos += 2 }
                            e == 'z' -> {
                                pos += 2
                                while (pos < src.length && src[pos].isWhitespace()) { if (src[pos] == '\n') line++; pos++ }
                            }
                            e == 'x' -> {
                                if (at(pos + 2)?.isHexDigit() != true || at(pos + 3)?.isHexDigit() != true) fail("hexadecimal digit expected")
                                pos += 4
                            }
                            e.isAsciiDigit() -> {
                                pos++
                                var n = 0
                                var digits = 0
                                while (digits < 3 && at(pos)?.isAsciiDigit() == true) { n = n * 10 + (src[pos] - '0'); pos++; digits++ }
                                if (n > 255) fail("decimal escape too large")
                            }
                            e == 'u' -> {
                                if (at(pos + 2) != '{') fail("missing '{' in \\u{xxxx}")
                                val close = src.indexOf('}', pos + 3)
                                if (close < 0 || close == pos + 3 || !src.substring(pos + 3, close).all { it.isHexDigit() }) fail("malformed \\u{xxxx}")
                                pos = close + 1
                            }
                            else -> fail("invalid escape sequence '\\$e'")
                        }
                    }
                    else -> { out.append(c); pos++ }
                }
            }
        }

        private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'
        private fun Char.isAsciiDigit() = this in '0'..'9'
        private fun Char.isHexDigit() = isAsciiDigit() || this in 'a'..'f' || this in 'A'..'F'
    }

    private class LuaSyntaxParser(private val src: String, private val tokens: List<Token>) {
        private var i = 0
        private var loops = 0
        private var depth = 0

        private val tok: Token get() = tokens[i]

        private fun fail(reason: String, at: Token = tok): Nothing = throw LuaSyntaxException(reason, at.line)

        private fun isOp(text: String) = tok.type == T.OP && tok.text == text
        private fun isKw(text: String) = tok.type == T.KEYWORD && tok.text == text

        private fun accept(text: String): Boolean {
            if ((tok.type == T.OP || tok.type == T.KEYWORD) && tok.text == text) { i++; return true }
            return false
        }

        private fun expect(text: String, what: String = "'$text'") {
            if (!accept(text)) fail("$what expected near '${tok.text}'")
        }

        private fun name(): String {
            if (tok.type != T.NAME) fail("<name> expected near '${tok.text}'")
            return tokens[i++].text
        }

        private fun nested(block: () -> Unit) {
            if (++depth > MAX_DEPTH) fail("too deeply nested")
            block()
            depth--
        }

        fun chunk() {
            block()
            if (tok.type != T.EOF) fail("'<eof>' expected near '${tok.text}'")
        }

        /** Fields up to the end of the text, with the source of each top-level field. */
        fun fieldsAtTop(): List<LuaField> {
            val list = mutableListOf<LuaField>()
            while (tok.type != T.EOF) {
                val first = tok
                val key = field()
                val last = tokens[i - 1]
                list += LuaField(key, src.substring(first.start, last.end))
                if (!accept(",") && !accept(";")) {
                    if (tok.type != T.EOF) fail("'}' expected near '${tok.text}'")
                }
            }
            return list
        }

        /** Key of a field, `null` for a positional one; a computed key `[expr]` gives its text. */
        private fun field(): String? {
            if (isOp("[")) {
                i++
                val keyToken = tok
                val before = i
                expression()
                val simple = i == before + 1
                expect("]")
                expect("=")
                expression()
                return if (simple && keyToken.type == T.STRING) keyToken.value else keyToken.text
            }
            if (tok.type == T.NAME && tokens[i + 1].type == T.OP && tokens[i + 1].text == "=") {
                val key = tok.text
                i += 2
                expression()
                return key
            }
            expression()
            return null
        }

        private fun blockEnds(): Boolean =
            tok.type == T.EOF || (tok.type == T.KEYWORD && tok.text in setOf("end", "else", "elseif", "until"))

        private fun block() = nested {
            while (!blockEnds()) {
                if (isKw("return")) {
                    i++
                    if (!blockEnds() && !isOp(";")) expressionList()
                    accept(";")
                    if (!blockEnds()) fail("'end' expected near '${tok.text}'")
                    return@nested
                }
                statement()
            }
        }

        private fun statement() {
            val start = tok
            when {
                accept(";") -> Unit
                isOp("::") -> { i++; name(); expect("::") }
                isKw("break") -> { i++; if (loops == 0) fail("break outside a loop", start) }
                isKw("goto") -> { i++; name() }
                isKw("do") -> { i++; block(); expect("end", "'end' (to close 'do' at line ${start.line})") }
                isKw("while") -> {
                    i++; expression(); expect("do")
                    loop { block() }
                    expect("end", "'end' (to close 'while' at line ${start.line})")
                }
                isKw("repeat") -> {
                    i++
                    loop { block() }
                    expect("until", "'until' (to close 'repeat' at line ${start.line})")
                    expression()
                }
                isKw("if") -> {
                    i++; expression(); expect("then"); block()
                    while (isKw("elseif")) { i++; expression(); expect("then"); block() }
                    if (accept("else")) block()
                    expect("end", "'end' (to close 'if' at line ${start.line})")
                }
                isKw("for") -> {
                    i++
                    name()
                    if (accept("=")) {
                        expression(); expect(","); expression()
                        if (accept(",")) expression()
                    } else {
                        while (accept(",")) name()
                        expect("in", "'=' or 'in'")
                        expressionList()
                    }
                    expect("do")
                    loop { block() }
                    expect("end", "'end' (to close 'for' at line ${start.line})")
                }
                isKw("function") -> {
                    i++
                    name()
                    while (accept(".")) name()
                    if (accept(":")) name()
                    functionBody(start)
                }
                isKw("local") -> {
                    i++
                    if (accept("function")) {
                        name(); functionBody(start)
                    } else {
                        attributedName()
                        while (accept(",")) attributedName()
                        if (accept("=")) expressionList()
                        else if (accept("in")) expression() // CfxLua: local a, b in t
                    }
                }
                else -> expressionStatement()
            }
        }

        private fun loop(block: () -> Unit) {
            loops++
            block()
            loops--
        }

        private fun attributedName() {
            name()
            if (accept("<")) { name(); expect(">") }
        }

        private fun expressionStatement() {
            val assignable = suffixedExpression()
            if (isOp("=") || isOp(",")) {
                if (!assignable) fail("syntax error near '${tok.text}'")
                while (accept(",")) {
                    if (!suffixedExpression()) fail("syntax error near '${tok.text}'")
                }
                expect("=")
                expressionList()
                return
            }
            if (tok.type == T.OP && tok.text in COMPOUND) {
                if (!assignable) fail("syntax error near '${tok.text}'")
                i++
                expression()
                return
            }
            if (!lastWasCall) fail("syntax error near '${tok.text}'")
        }

        private var lastWasCall = false

        /** Returns whether the expression can be assigned to (a name or an index); sets [lastWasCall]. */
        private fun suffixedExpression(): Boolean {
            var assignable: Boolean
            lastWasCall = false
            when {
                tok.type == T.NAME -> { i++; assignable = true }
                isOp("(") -> { i++; expression(); expect(")"); assignable = false }
                else -> fail("unexpected symbol near '${tok.text}'")
            }
            while (true) {
                when {
                    isOp(".") || isOp("?.") -> { i++; name(); assignable = true; lastWasCall = false }
                    isOp("[") -> { i++; expression(); expect("]"); assignable = true; lastWasCall = false }
                    isOp(":") -> { i++; name(); arguments(); assignable = false; lastWasCall = true }
                    isOp("(") || isOp("{") || tok.type == T.STRING -> { arguments(); assignable = false; lastWasCall = true }
                    else -> return assignable
                }
            }
        }

        private fun arguments() {
            when {
                tok.type == T.STRING -> i++
                isOp("{") -> table()
                isOp("(") -> {
                    i++
                    if (!isOp(")")) expressionList()
                    expect(")")
                }
                else -> fail("function arguments expected near '${tok.text}'")
            }
        }

        private fun functionBody(start: Token) {
            expect("(")
            if (!isOp(")")) {
                do {
                    if (accept("...")) break
                    name()
                } while (accept(","))
            }
            expect(")")
            val outer = loops
            loops = 0
            block()
            loops = outer
            expect("end", "'end' (to close 'function' at line ${start.line})")
        }

        private fun expressionList() {
            expression()
            while (accept(",")) expression()
        }

        private fun expression() = nested {
            while ((tok.type == T.KEYWORD && tok.text == "not") || (tok.type == T.OP && tok.text in UNARY)) i++
            simpleExpression()
            while ((tok.type == T.OP && tok.text in BINARY) || (tok.type == T.KEYWORD && (tok.text == "and" || tok.text == "or"))) {
                i++
                while ((tok.type == T.KEYWORD && tok.text == "not") || (tok.type == T.OP && tok.text in UNARY)) i++
                simpleExpression()
            }
        }

        private fun simpleExpression() {
            val start = tok
            when {
                tok.type == T.NUMBER || tok.type == T.STRING -> i++
                tok.type == T.KEYWORD && tok.text in setOf("nil", "true", "false") -> i++
                isOp("...") -> i++
                isKw("function") -> { i++; functionBody(start) }
                isOp("{") -> table()
                else -> suffixedExpression()
            }
        }

        private fun table() = nested {
            expect("{")
            while (!isOp("}")) {
                field()
                if (!accept(",") && !accept(";")) break
            }
            expect("}")
        }

        companion object {
            const val MAX_DEPTH = 200
            val UNARY = setOf("-", "#", "~")
            val BINARY = setOf("+", "-", "*", "/", "//", "%", "^", "..", "==", "~=", "<", "<=", ">", ">=", "&", "|", "~", "<<", ">>")
            val COMPOUND = setOf("+=", "-=", "*=", "/=", "//=", "%=", "^=", "&=", "|=", "<<=", ">>=")
        }
    }
}
