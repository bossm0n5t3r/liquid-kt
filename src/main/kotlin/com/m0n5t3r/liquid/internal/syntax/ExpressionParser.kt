package com.m0n5t3r.liquid.internal.syntax

import com.m0n5t3r.liquid.LiquidParseException
import kotlin.reflect.KClass

internal fun parseExpression(expression: String, startLine: Int): ExpressionNode {
    val tokens = tokenizeExpression(expression, startLine)
    val parser = ExpressionParser(tokens)
    val node = parser.parseExpression()
    parser.expect(TEof(0))
    return node
}

internal class ExpressionParser(private val tokens: List<Token>) {
    internal var position = 0
        private set

    private fun current(): Token = tokens[position]

    private fun advance(): Token = tokens[position++]

    internal fun match(expected: KClass<out Token>): Boolean {
        if (current()::class == expected) {
            advance()
            return true
        }
        return false
    }

    internal fun matchIdentifier(name: String): Boolean {
        val token = current()
        if (token is TIdentifier && token.name == name) {
            advance()
            return true
        }
        return false
    }

    internal fun expect(expected: Token): Token {
        val token = current()
        if (token::class != expected::class) {
            throw LiquidParseException(
                "Expected ${tokenName(expected)} but found ${tokenName(token)}",
                tokenLine(token),
            )
        }
        return advance()
    }

    internal fun parseExpression(): ExpressionNode =
        parseFilterChain(parseComparison(), assignment = false)

    internal fun parseValueExpression(comparisonLiterals: Boolean = false): ExpressionNode =
        when {
            comparisonLiterals && match(TEmpty::class) -> EmptyLiteral
            comparisonLiterals && match(TBlank::class) -> BlankLiteral
            else -> parsePrimary(assignment = true)
        }

    internal fun parseAssignExpression(): ExpressionNode {
        return if (current() is TEof) NilLiteral
        else parseFilterChain(parsePrimary(assignment = true), assignment = true)
    }

    private fun parseFilterChain(
        initial: ExpressionNode,
        assignment: Boolean,
    ): ExpressionNode {
        var node = initial

        while (match(TPipe::class)) {
            val pipeLine = tokenLine(tokens[position - 1])
            val filterName = consumeIdentifier()
            val arguments = mutableListOf<ExpressionNode>()
            if (match(TColon::class)) {
                if (!assignment || !endOfFilterArguments()) {
                    arguments.add(parseFilterArgument(assignment))
                    while (match(TComma::class)) {
                        if (assignment && endOfFilterArguments()) break
                        arguments.add(parseFilterArgument(assignment))
                    }
                }
            }
            node = FilterExpression(node, filterName, arguments, pipeLine)
        }
        return node
    }

    private fun parseFilterArgument(assignment: Boolean): ExpressionNode =
        if (assignment) parsePrimary(assignment = true) else parseComparison()

    private fun endOfFilterArguments(): Boolean = current() is TPipe || current() is TEof

    private fun parseComparison(): ExpressionNode {
        var node = parsePrimary()
        when {
            match(TEqualEqual::class) -> node = BinaryExpression(node, "==", parsePrimary())
            match(TNotEqual::class) -> node = BinaryExpression(node, "!=", parsePrimary())
        }
        return node
    }

    private fun parsePrimary(assignment: Boolean = false): ExpressionNode {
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
            is TEmpty -> {
                advance()
                if (assignment) StringLiteral("") else EmptyLiteral
            }
            is TBlank -> {
                advance()
                if (assignment) StringLiteral("") else BlankLiteral
            }
            is TOpenParenthesis -> {
                advance()
                val start = parseRangeBound(assignment)
                expect(TRange(0))
                val end = parseRangeBound(assignment)
                expect(TCloseParenthesis(0))
                RangeExpression(start, end, token.line)
            }
            is TIdentifier -> parseVariable(assignment)
            else ->
                throw LiquidParseException("Unexpected token ${tokenName(token)}", tokenLine(token))
        }
    }

    private fun parseRangeBound(assignment: Boolean): ExpressionNode {
        val token = current()
        if (
            token !is TString &&
                token !is TInteger &&
                token !is TDecimal &&
                token !is TNil &&
                token !is TEmpty &&
                token !is TBlank &&
                token !is TIdentifier
        ) {
            throw LiquidParseException(
                "Invalid expression type in range expression",
                tokenLine(token),
            )
        }
        return parsePrimary(assignment)
    }

    private fun parseVariable(assignment: Boolean): Variable {
        val firstToken = current() as TIdentifier
        advance()
        if (current() !is TDot && current() !is TOpenBracket) {
            return Variable(firstToken.name, emptyList(), firstToken.line)
        }
        val path = mutableListOf<ExpressionNode>()
        while (true) {
            when {
                match(TDot::class) -> {
                    path.add(StringLiteral(consumeIdentifier()))
                }
                match(TOpenBracket::class) -> {
                    val key = if (assignment) parsePrimary(assignment = true) else parseComparison()
                    expect(TCloseBracket(0))
                    path.add(key)
                }
                else -> break
            }
        }
        return Variable(firstToken.name, path, firstToken.line)
    }

    internal fun consumeIdentifier(): String {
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
        is TEmpty -> "empty"
        is TBlank -> "blank"
        is TIdentifier -> "identifier"
        is TPipe -> "'|'"
        is TDot -> "'.'"
        is TRange -> "'..'"
        is TOpenParenthesis -> "'('"
        is TCloseParenthesis -> "')'"
        is TOpenBracket -> "'['"
        is TCloseBracket -> "']'"
        is TColon -> "':'"
        is TComma -> "','"
        is TEqualEqual -> "'=='"
        is TNotEqual -> "'!='"
        is TEof -> "end of expression"
        is TAssign -> "'='"
    }
}

private fun tokenLine(token: Token): Int {
    return when (token) {
        is TString -> token.line
        is TInteger -> token.line
        is TDecimal -> token.line
        is TBoolean -> token.line
        is TNil -> token.line
        is TEmpty -> token.line
        is TBlank -> token.line
        is TIdentifier -> token.line
        is TPipe -> token.line
        is TDot -> token.line
        is TRange -> token.line
        is TOpenParenthesis -> token.line
        is TCloseParenthesis -> token.line
        is TOpenBracket -> token.line
        is TCloseBracket -> token.line
        is TColon -> token.line
        is TComma -> token.line
        is TEqualEqual -> token.line
        is TNotEqual -> token.line
        is TEof -> token.line
        is TAssign -> token.line
    }
}
