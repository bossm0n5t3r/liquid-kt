package com.m0n5t3r.liquid.internal.syntax

import com.m0n5t3r.liquid.LiquidParseException

internal fun scanTemplate(source: String): List<Segment> {
    val segments = mutableListOf<Segment>()
    var position = 0
    var line = 1
    var textStart = 0
    var textLine = 1
    while (position < source.length) {
        if (source.startsWith("{%", position)) {
            if (textStart < position) {
                segments.add(TextSegment(textLine, source.substring(textStart, position)))
            }
            val end = source.indexOf("%}", position + 2)
            if (end < 0) throw LiquidParseException("Unclosed tag", line)
            val rawContent = source.substring(position + 2, end)
            val leadingNewlines = rawContent.takeWhile { it.isWhitespace() }.count { it == '\n' }
            val content = rawContent.trim()
            val name = content.takeWhile { !it.isWhitespace() }
            segments.add(TagSegment(line + leadingNewlines, name, content))
            line += rawContent.count { it == '\n' }
            position = end + 2
            textStart = position
            textLine = line
            continue
        }
        if (source.startsWith("{{", position)) {
            if (textStart < position) {
                segments.add(TextSegment(textLine, source.substring(textStart, position)))
            }
            val end = source.indexOf("}}", position + 2)
            if (end < 0) throw LiquidParseException("Unclosed output expression", line)
            // Liquid terminates output at the first delimiter, even inside a quoted literal.
            val expression = source.substring(position + 2, end)
            segments.add(OutputSegment(line, expression))
            line += expression.count { it == '\n' }
            position = end + 2
            textStart = position
            textLine = line
        } else {
            if (source[position] == '\n') line++
            position++
        }
    }
    if (textStart < source.length) {
        segments.add(TextSegment(textLine, source.substring(textStart)))
    }
    return segments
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
            c.isWhitespace() -> {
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
                    tokens.add(TAssign(line))
                    i++
                }
            }
            c == '!' -> {
                if (i + 1 < n && expression[i + 1] == '=') {
                    tokens.add(TNotEqual(line))
                    i += 2
                } else {
                    throw LiquidParseException("Unexpected character '!'", line)
                }
            }
            c == '"' || c == '\'' -> {
                val end = parseString(expression, i, tokens, line)
                for (index in i until end) {
                    if (expression[index] == '\n') line++
                }
                i = end
            }
            c == '-' || c.isDigit() -> i = parseNumber(expression, i, tokens, line)
            c.isLetter() || c == '_' ->
                i = parseIdentifier(expression, i, tokens, line, keywordsAsIdentifiers)
            else -> throw LiquidParseException("Unexpected character '$c'", line)
        }
        if (lexemes != null && !c.isWhitespace()) lexemes.add(expression.substring(start, i))
    }
    tokens.add(TEof(line))
    return tokens
}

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
            tokens.add(TString(sb.toString(), startLine))
            return i + 1
        }
        sb.append(c)
        i++
    }
    throw LiquidParseException("Unterminated string literal", line)
}

private fun parseNumber(
    expression: String,
    start: Int,
    tokens: MutableList<Token>,
    line: Int,
): Int {
    var i = start
    val n = expression.length
    if (expression[i] == '-') {
        i++
        if (i >= n || !expression[i].isDigit()) {
            throw LiquidParseException("Invalid number", line)
        }
    }
    while (i < n && expression[i].isDigit()) {
        i++
    }
    if (i < n && expression[i] == '.' && (i + 1 >= n || expression[i + 1] != '.')) {
        i++
        if (i >= n || !expression[i].isDigit()) {
            throw LiquidParseException("Invalid decimal number", line)
        }
        while (i < n && expression[i].isDigit()) {
            i++
        }
        val value = expression.substring(start, i).toBigDecimal()
        tokens.add(TDecimal(value, line))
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
        i < n && (expression[i].isLetterOrDigit() || expression[i] == '_' || expression[i] == '-')
    ) {
        i++
    }
    if (i < n && expression[i] == '?') i++
    if (keywordsAsIdentifiers) {
        tokens.add(TIdentifier(expression.substring(start, i), line))
        return i
    }
    when (val name = expression.substring(start, i)) {
        "true" -> tokens.add(TBoolean(true, line))
        "false" -> tokens.add(TBoolean(false, line))
        "nil" -> tokens.add(TNil(line))
        "empty" -> tokens.add(TEmpty(line))
        "blank" -> tokens.add(TBlank(line))
        else -> tokens.add(TIdentifier(name, line))
    }
    return i
}
