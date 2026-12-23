package com.m0n5t3r.boss.liquid.internal.syntax

import com.m0n5t3r.boss.liquid.LiquidParseException
import com.m0n5t3r.boss.liquid.internal.runtime.RUBY_ASCII_WHITESPACE
import com.m0n5t3r.boss.liquid.internal.runtime.RUBY_STRIP_WHITESPACE

internal fun scanTemplate(source: String): List<Segment> {
    val segments = mutableListOf<Segment>()
    var position = 0
    var line = 1
    var textStart = 0
    var textLine = 1
    var trimNextText = false

    // Whitespace control only touches the text directly adjacent to a marked delimiter.
    fun flushText(end: Int, trimEnd: Boolean) {
        var text = source.substring(textStart, end)
        var startLine = textLine
        if (trimNextText) {
            val trimmed = text.trimStart { it in RUBY_STRIP_WHITESPACE }
            startLine += text.substring(0, text.length - trimmed.length).count { it == '\n' }
            text = trimmed
        }
        if (trimEnd) text = text.trimEnd { it in RUBY_STRIP_WHITESPACE }
        // Like a Liquid text token, text that whitespace control empties is still a node.
        if (end > textStart) segments.add(TextSegment(startLine, text))
    }

    while (position < source.length) {
        val isTag = source.startsWith("{%", position)
        if (!isTag && !source.startsWith("{{", position)) {
            if (source[position] == '\n') line++
            position++
            continue
        }
        val end = source.indexOf(if (isTag) "%}" else "}}", position + 2)
        if (end < 0) {
            val token = nextRubyToken(source, position).text
            val delimiter = if (isTag) "Tag '$token'" else "Variable '$token'"
            val terminator = if (isTag) """/\%\}/""" else """/\}\}/"""
            throw LiquidParseException(
                "$delimiter was not properly terminated with regexp: $terminator",
                line,
            )
        }
        // Liquid terminates output at the first delimiter, even inside a quoted literal.
        val raw = source.substring(position + 2, end)
        val trimBefore = raw.startsWith('-')
        val innerStart = if (trimBefore) 1 else 0
        // A lone `-` marks both sides, as in Liquid's `{{-?(.*?)-?}}` pattern.
        val trimAfter = raw.endsWith('-')
        val innerEnd = if (trimAfter && raw.length > innerStart) raw.length - 1 else raw.length
        val inner = raw.substring(innerStart, innerEnd)

        flushText(position, trimBefore)
        val startLine = line
        val tagLine = line + inner.takeWhile { it in RUBY_ASCII_WHITESPACE }.count { it == '\n' }
        line += raw.count { it == '\n' }
        position = end + 2
        trimNextText = trimAfter
        if (isTag) {
            val content = inner.trim { it in RUBY_ASCII_WHITESPACE }
            // Liquid's tag name pattern is `#|\w+`, so `{%#note%}` is the inline comment tag.
            val name = tagName(content)
            // raw and comment bodies are not Liquid, so they are read with Liquid's own tokenizer.
            val body =
                when (name) {
                    "raw" -> {
                        if (!content.substring(name.length).all { it in RUBY_ASCII_WHITESPACE }) {
                            throw LiquidParseException(
                                "Syntax Error in 'raw' - Valid syntax: raw",
                                tagLine,
                            )
                        }
                        scanRawBody(source, position, tagLine)
                    }
                    "comment" -> scanCommentBody(source, position, tagLine)
                    "doc" -> {
                        if (!content.substring(name.length).all { it in RUBY_ASCII_WHITESPACE }) {
                            throw LiquidParseException(
                                "Syntax Error in 'doc' - Valid syntax: {% doc %}{% enddoc %}",
                                tagLine,
                            )
                        }
                        scanDocBody(source, position, tagLine)
                    }
                    else -> null
                }
            if (name == "liquid") {
                segments.add(scanLiquidTag(content.substring(name.length), tagLine))
            } else if (body == null) {
                segments.add(
                    TagSegment(tagLine, name, inner.trimStart { it in RUBY_ASCII_WHITESPACE })
                )
            } else {
                // The raw body is kept as is: neither its own delimiters nor neighbors trim it.
                segments.add(
                    if (body.blank) SilentSegment(tagLine)
                    else TextSegment(line, body.text, verbatim = true)
                )
                line += source.substring(position, body.end).count { it == '\n' }
                position = body.end
                trimNextText = body.trimAfter
            }
        } else {
            segments.add(OutputSegment(startLine, inner))
        }
        textStart = position
        textLine = line
    }
    flushText(source.length, trimEnd = false)
    return segments
}

// Liquid's TagName is `#|\w+`; content that does not start with one keeps its first word.
private val TAG_NAME = Regex("""\A(#|[A-Za-z0-9_]+)""")

private fun tagName(content: String): String =
    TAG_NAME.find(content)?.value ?: content.takeWhile { it !in RUBY_ASCII_WHITESPACE }

// Liquid's BlockBody::FullToken: a well-formed tag token and its name.
private val FULL_TOKEN = Regex("""\A\{%-?\s*(#|\w+)\s*.*?-?%}\z""", RegexOption.DOT_MATCHES_ALL)

// Liquid's BlockBody::FullTokenPossiblyInvalid: any text, then the last tag in the token.
private val POSSIBLY_INVALID_TOKEN =
    Regex("""\A(.*)\{%-?\s*(\w+)\s*(.*)?-?%}\z""", RegexOption.DOT_MATCHES_ALL)

// Liquid's BlockBody::LiquidTagToken: the tag name of one liquid tag line.
private val LIQUID_TAG_LINE = Regex("""\A\s*(#|\w+)""")

/**
 * The text of a raw, comment or doc body, the position after its end tag, and that tag's `-%}`.
 * [blank] is Liquid's `blank?` for the tag: a comment always is, raw and doc are when empty.
 */
private class BlockBody(
    val text: String,
    val end: Int,
    val trimAfter: Boolean,
    val blank: Boolean = text.isEmpty(),
)

private class RubyToken(val text: String, val end: Int) {
    // Liquid reads whitespace control of an end tag from the character before `%}`.
    val trimAfter: Boolean
        get() = text.length >= 3 && text[text.length - 3] == '-'
}

// Mirrors BlockBody#parse_for_liquid_tag: every non-blank line of the markup is one tag.
private fun scanLiquidTag(markup: String, line: Int): LiquidTagSegment {
    val lines = markup.split('\n')
    val segments = mutableListOf<Segment>()
    var index = 0
    while (index < lines.size) {
        val lineNumber = line + index
        val content = lines[index++].trimStart { it in RUBY_ASCII_WHITESPACE }
        if (content.isEmpty()) continue
        when (val name = tagName(content)) {
            // A nested liquid tag reads only the rest of its own line.
            "liquid" -> segments.add(scanLiquidTag(content.substring(name.length), lineNumber))
            "comment" -> {
                index = skipLiquidComment(lines, index, lineNumber)
                segments.add(SilentSegment(lineNumber))
            }
            "raw" -> {
                if (!content.substring(name.length).all { it in RUBY_ASCII_WHITESPACE }) {
                    throw LiquidParseException(
                        "Syntax Error in 'raw' - Valid syntax: raw",
                        lineNumber,
                    )
                }
                val body = StringBuilder()
                while (true) {
                    if (index >= lines.size) {
                        throw LiquidParseException("'raw' tag was never closed", lineNumber)
                    }
                    val token = lines[index++]
                    val match = POSSIBLY_INVALID_TOKEN.matchEntire(token)
                    if (match != null && match.groupValues[2] == "endraw") {
                        body.append(match.groupValues[1])
                        break
                    }
                    // Liquid joins the raw lines of a liquid tag without their line breaks.
                    body.append(token)
                }
                segments.add(
                    if (body.isEmpty()) SilentSegment(lineNumber)
                    else TextSegment(lineNumber, body.toString(), verbatim = true)
                )
            }
            else -> segments.add(TagSegment(lineNumber, name, content))
        }
    }
    return LiquidTagSegment(line, segments)
}

// Mirrors Liquid::Comment#parse_body for liquid tag lines; returns the line after `endcomment`.
private fun skipLiquidComment(lines: List<String>, start: Int, line: Int): Int {
    var depth = 1
    var index = start
    while (index < lines.size) {
        val name = LIQUID_TAG_LINE.find(lines[index++])?.groupValues?.get(1)
        when (name) {
            "raw" -> {
                while (true) {
                    if (index >= lines.size) {
                        throw LiquidParseException("'raw' tag was never closed", line)
                    }
                    val match = POSSIBLY_INVALID_TOKEN.matchEntire(lines[index++])
                    if (match != null && match.groupValues[2] == "endraw") break
                }
            }
            "comment" -> depth++
            "endcomment" -> depth--
        }
        if (depth == 0) return index
    }
    throw LiquidParseException("'comment' tag was never closed", line)
}

// Mirrors Liquid::Raw#parse: tokens are copied until one ends in an `endraw` tag.
private fun scanRawBody(source: String, start: Int, line: Int): BlockBody {
    val body = StringBuilder()
    var position = start
    while (position < source.length) {
        val token = nextRubyToken(source, position)
        position = token.end
        val match = POSSIBLY_INVALID_TOKEN.matchEntire(token.text)
        if (match != null && match.groupValues[2] == "endraw") {
            body.append(match.groupValues[1])
            return BlockBody(body.toString(), position, token.trimAfter)
        }
        body.append(token.text)
    }
    throw LiquidParseException("'raw' tag was never closed", line)
}

// Mirrors Liquid::Comment#parse_body: only nested comment and raw tags are recognized.
private fun scanCommentBody(source: String, start: Int, line: Int): BlockBody {
    var depth = 1
    var position = start
    while (position < source.length) {
        val token = nextRubyToken(source, position)
        position = token.end
        when (FULL_TOKEN.matchEntire(token.text)?.groupValues?.get(1)) {
            "raw" -> position = scanRawBody(source, position, line).end
            "comment" -> depth++
            "endcomment" -> depth--
        }
        if (depth == 0) return BlockBody("", position, token.trimAfter)
    }
    throw LiquidParseException("'comment' tag was never closed", line)
}

// Mirrors Liquid::Doc#parse: the body is skipped up to `enddoc`, and a nested `doc` is an error.
private fun scanDocBody(source: String, start: Int, line: Int): BlockBody {
    var position = start
    while (position < source.length) {
        val token = nextRubyToken(source, position)
        position = token.end
        val match = POSSIBLY_INVALID_TOKEN.matchEntire(token.text)
        when (match?.groupValues?.get(2)) {
            "doc" ->
                throw LiquidParseException(
                    "Syntax Error in 'doc' - Nested doc tags are not allowed",
                    line,
                )
            "enddoc" -> {
                val empty = position - token.text.length == start && match.groupValues[1].isEmpty()
                return BlockBody("", position, token.trimAfter, blank = empty)
            }
        }
    }
    throw LiquidParseException("'doc' tag was never closed", line)
}

// Mirrors Liquid::Tokenizer#next_token for the token that starts at [start].
private fun nextRubyToken(source: String, start: Int): RubyToken {
    if (source.startsWith("{%", start)) {
        val end = source.indexOf("%}", start + 2)
        return if (end < 0) RubyToken("{%", start + 2)
        else RubyToken(source.substring(start, end + 2), end + 2)
    }
    if (source.startsWith("{{", start)) return nextRubyVariableToken(source, start)
    var end = start + 1
    while (
        end < source.length && !source.startsWith("{{", end) && !source.startsWith("{%", end)
    ) end++
    return RubyToken(source.substring(start, end), end)
}

// Mirrors Liquid::Tokenizer#next_variable_token, including its handling of stray braces.
private fun nextRubyVariableToken(source: String, start: Int): RubyToken {
    var position = start + 2
    fun scan(): Char? = if (position < source.length) source[position++] else null
    fun token() = RubyToken(source.substring(start, position), position)

    var a = scan()
    var b = a
    while (b != null) {
        while (a != null && a != '}' && a != '{') a = scan()
        if (a == null) break
        if (position >= source.length) return if (a == '}') token() else RubyToken("{{", position)
        b = scan()
        if (a == '}') {
            if (b != '}') position--
            return token()
        }
        if (b == '%') {
            val end = source.indexOf("%}", position)
            if (end >= 0) position = end + 2
            return token()
        }
        a = b
    }
    // An unclosed output consumes the rest of the source.
    return RubyToken("{{", source.length)
}

internal fun tokenizeExpression(
    expression: String,
    startLine: Int,
    lexemes: MutableList<String>? = null,
    keywordsAsIdentifiers: Boolean = false,
): List<Token> {
    val tokens = mutableListOf<Token>()
    var i = 0
    var line = startLine
    val n = expression.length

    while (i < n) {
        val start = i
        val c = expression[i]
        when {
            c in RUBY_ASCII_WHITESPACE -> {
                if (c == '\n') line++
                i++
            }
            c == '|' -> {
                tokens.add(TPipe(line))
                i++
            }
            c == '.' -> {
                if (i + 1 < n && expression[i + 1] == '.') {
                    tokens.add(TRange(line))
                    i += 2
                } else {
                    tokens.add(TDot(line))
                    i++
                }
            }
            c == '(' -> {
                tokens.add(TOpenParenthesis(line))
                i++
            }
            c == ')' -> {
                tokens.add(TCloseParenthesis(line))
                i++
            }
            c == '[' -> {
                tokens.add(TOpenBracket(line))
                i++
            }
            c == ']' -> {
                tokens.add(TCloseBracket(line))
                i++
            }
            c == ':' -> {
                tokens.add(TColon(line))
                i++
            }
            c == ',' -> {
                tokens.add(TComma(line))
                i++
            }
            c == '=' -> {
                if (i + 1 < n && expression[i + 1] == '=') {
                    tokens.add(TEqualEqual(line))
                    i += 2
                } else {
                    throw LiquidParseException("Unexpected character =", line)
                }
            }
            c == '!' -> {
                if (i + 1 < n && expression[i + 1] == '=') {
                    tokens.add(TNotEqual(line))
                    i += 2
                } else {
                    throw LiquidParseException("Unexpected character !", line)
                }
            }
            c == '<' -> {
                when {
                    i + 1 < n && expression[i + 1] == '=' -> {
                        tokens.add(TLessEqual(line))
                        i += 2
                    }
                    // Liquid accepts `<>` as an alias of `!=`.
                    i + 1 < n && expression[i + 1] == '>' -> {
                        tokens.add(TNotEqual(line))
                        i += 2
                    }
                    else -> {
                        tokens.add(TLess(line))
                        i++
                    }
                }
            }
            c == '>' -> {
                if (i + 1 < n && expression[i + 1] == '=') {
                    tokens.add(TGreaterEqual(line))
                    i += 2
                } else {
                    tokens.add(TGreater(line))
                    i++
                }
            }
            c == '"' || c == '\'' -> {
                val end = parseString(expression, i, tokens, line)
                for (index in i until end) {
                    if (expression[index] == '\n') line++
                }
                i = end
            }
            // Like Liquid's lexer, `-` starts a number only when a digit follows.
            c == '-' && (i + 1 >= n || !expression[i + 1].isAsciiDigit()) -> {
                tokens.add(TDash(line))
                i++
            }
            c == '-' || c.isAsciiDigit() -> i = parseNumber(expression, i, tokens, line)
            c == '?' -> {
                tokens.add(TQuestion(line))
                i++
            }
            isIdentifierStart(c) ->
                i = parseIdentifier(expression, i, tokens, line, keywordsAsIdentifiers)
            else ->
                throw LiquidParseException(
                    "Unexpected character ${String(Character.toChars(expression.codePointAt(i)))}",
                    line,
                )
        }
        if (lexemes != null && c !in RUBY_ASCII_WHITESPACE) {
            lexemes.add(expression.substring(start, i))
        }
    }
    tokens.add(TEof(line))
    return tokens
}

private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

// Liquid identifiers are ASCII: `[a-zA-Z_][\w-]*\??`.
private fun isIdentifierStart(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c == '_'

private fun parseString(
    expression: String,
    start: Int,
    tokens: MutableList<Token>,
    startLine: Int,
): Int {
    val quote = expression[start]
    var i = start + 1
    var line = startLine
    val sb = StringBuilder()
    val n = expression.length
    while (i < n) {
        val c = expression[i]
        if (c == '\n') line++
        if (c == quote) {
            tokens.add(TString(sb.toString(), startLine, quote))
            return i + 1
        }
        sb.append(c)
        i++
    }
    // Liquid's lexer cannot match the string, so it rejects the opening quote.
    throw LiquidParseException("Unexpected character $quote", startLine)
}

private fun parseNumber(
    expression: String,
    start: Int,
    tokens: MutableList<Token>,
    line: Int,
): Int {
    var i = start
    val n = expression.length
    if (expression[i] == '-') i++
    while (i < n && expression[i].isAsciiDigit()) {
        i++
    }
    // Liquid's number pattern is `-?\d+(\.\d+)?`: a `.` without digits after it is a dot.
    if (i + 1 < n && expression[i] == '.' && expression[i + 1].isAsciiDigit()) {
        i++
        while (i < n && expression[i].isAsciiDigit()) {
            i++
        }
        val value = expression.substring(start, i).toBigDecimal()
        tokens.add(
            TDecimal(value, line, negativeZero = expression[start] == '-' && value.signum() == 0)
        )
    } else {
        val value = expression.substring(start, i).toBigInteger()
        tokens.add(TInteger(value, line))
    }
    return i
}

private fun parseIdentifier(
    expression: String,
    start: Int,
    tokens: MutableList<Token>,
    line: Int,
    keywordsAsIdentifiers: Boolean,
): Int {
    var i = start
    val n = expression.length
    while (
        i < n &&
            (isIdentifierStart(expression[i]) ||
                expression[i].isAsciiDigit() ||
                expression[i] == '-')
    ) {
        i++
    }
    if (i < n && expression[i] == '?') i++
    // Like Ruby Liquid, a keyword followed by `.` or `[` names a variable: `nil.foo` looks up
    // the variable `nil`.
    if (keywordsAsIdentifiers || startsLookup(expression, i)) {
        tokens.add(TIdentifier(expression.substring(start, i), line))
        return i
    }
    when (val name = expression.substring(start, i)) {
        "true" -> tokens.add(TBoolean(true, line))
        "false" -> tokens.add(TBoolean(false, line))
        // Liquid accepts `null` as an alias of `nil`.
        "nil",
        "null" -> tokens.add(TNil(line))
        "empty" -> tokens.add(TEmpty(line))
        "blank" -> tokens.add(TBlank(line))
        else -> tokens.add(TIdentifier(name, line))
    }
    return i
}

private fun startsLookup(expression: String, start: Int): Boolean {
    var i = start
    while (i < expression.length && expression[i] in RUBY_ASCII_WHITESPACE) i++
    if (i >= expression.length) return false
    val c = expression[i]
    // `..` is a range operator, not a property access.
    return c == '[' || (c == '.' && expression.getOrNull(i + 1) != '.')
}
