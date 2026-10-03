package com.m0n5t3r.liquid.internal

import com.m0n5t3r.liquid.LiquidParseException
import kotlin.reflect.KClass

internal fun parseTemplate(segments: List<Segment>): RootNode {
    val children = segments.map { segment ->
        when (segment) {
            is TextSegment -> TextNode(segment.text)
            is OutputSegment ->
                OutputNode(parseExpression(segment.expression, segment.line), segment.line)
        }
    }
    return RootNode(children)
}

internal fun parseExpression(expression: String, startLine: Int): ExpressionNode {
    val tokens = tokenizeExpression(expression, startLine)
    val parser = Parser(tokens)
    val node = parser.parseExpression()
    parser.expect(TEof(0))
    return node
}

private class Parser(private val tokens: List<Token>) {
    private var position = 0

    private fun current(): Token = tokens[position]

    private fun advance(): Token = tokens[position++]

    private fun match(expected: KClass<out Token>): Boolean {
        if (current()::class == expected) {
            advance()
            return true
        }
        return false
    }

    fun expect(expected: Token): Token {
        val token = current()
        if (token::class != expected::class) {
            throw LiquidParseException(
                "Expected ${tokenName(expected)} but found ${tokenName(token)}",
                tokenLine(token),
            )
        }
        return advance()
    }

    fun parseExpression(): ExpressionNode {
        var node = parsePrimary()
        while (match(TPipe::class)) {
            val pipeLine = tokenLine(tokens[position - 1])
            val filterName = consumeIdentifier()
            node = FilterExpression(node, filterName, pipeLine)
        }
        return node
    }

    private fun parsePrimary(): ExpressionNode {
        return when (val token = current()) {
            is TString -> {
                advance()
                StringLiteral(token.value)
            }
            is TInteger -> {
                advance()
                IntegerLiteral(token.value)
            }
            is TDecimal -> {
                advance()
                DecimalLiteral(token.value)
            }
            is TBoolean -> {
                advance()
                BooleanLiteral(token.value)
            }
            is TNil -> {
                advance()
                NilLiteral
            }
            is TIdentifier -> parseVariable()
            else ->
                throw LiquidParseException("Unexpected token ${tokenName(token)}", tokenLine(token))
        }
    }

    private fun parseVariable(): Variable {
        val path = mutableListOf<String>()
        val firstToken = current() as TIdentifier
        path.add(consumeIdentifier())
        while (match(TDot::class)) {
            path.add(consumeIdentifier())
        }
        return Variable(path, firstToken.line)
    }

    private fun consumeIdentifier(): String {
        val token = current()
        if (token !is TIdentifier) {
            throw LiquidParseException(
                "Expected identifier but found ${tokenName(token)}",
                tokenLine(token),
            )
        }
        advance()
        return token.name
    }
}

private fun tokenName(token: Token): String {
    return when (token) {
        is TString -> "string"
        is TInteger -> "integer"
        is TDecimal -> "decimal"
        is TBoolean -> "boolean"
        is TNil -> "nil"
        is TIdentifier -> "identifier"
        is TPipe -> "'|'"
        is TDot -> "'.'"
        is TEof -> "end of expression"
    }
}

private fun tokenLine(token: Token): Int {
    return when (token) {
        is TString -> token.line
        is TInteger -> token.line
        is TDecimal -> token.line
        is TBoolean -> token.line
        is TNil -> token.line
        is TIdentifier -> token.line
        is TPipe -> token.line
        is TDot -> token.line
        is TEof -> token.line
    }
}
