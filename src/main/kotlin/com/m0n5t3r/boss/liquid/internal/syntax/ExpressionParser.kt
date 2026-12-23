package com.m0n5t3r.boss.liquid.internal.syntax

import com.m0n5t3r.boss.liquid.LiquidParseException
import com.m0n5t3r.boss.liquid.internal.runtime.rubyInspect
import kotlin.reflect.KClass

internal fun parseExpression(expression: String, startLine: Int): ExpressionNode {
    val tokens = tokenizeExpression(expression, startLine)
    val parser = ExpressionParser(tokens)
    val node = parser.parseExpression()
    parser.expect(TEof(0))
    return node
}

internal fun parseCondition(expression: String, startLine: Int): ExpressionNode {
    val tokens = tokenizeExpression(expression, startLine)
    val parser = ExpressionParser(tokens)
    val node = parser.parseCondition()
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

    // Liquid's strict2 grammar: an output is one value and its filters, a condition is
    // comparisons joined by and/or with no filters, and tag operands are single values.
    internal fun parseExpression(): ExpressionNode =
        parseFilterChain(parsePrimary(), assignment = false)

    internal fun parseCondition(): ExpressionNode = parseLogical()

    /** A single value: a literal, range or variable lookup, as Liquid's `safe_parse_expression`. */
    internal fun parseOperand(): ExpressionNode = parsePrimary()

    private fun parseLogical(): ExpressionNode {
        val left = parseComparison()
        val line = tokenLine(current())
        val operator =
            when {
                matchIdentifier("and") -> LogicalOperator.AND
                matchIdentifier("or") -> LogicalOperator.OR
                else -> return left
            }
        // Liquid groups conditions from the right with equal precedence for `and` and `or`.
        // For example, `a or b and c` groups as `a or (b and c)`.
        return LogicalExpression(left, operator, parseLogical(), line)
    }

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
            val keywordArguments = linkedMapOf<String, ExpressionNode>()
            fun parseArgument() {
                val token = current()
                if (token is TIdentifier && tokens[position + 1] is TColon) {
                    advance()
                    advance()
                    keywordArguments[token.name] = parseFilterArgument(assignment)
                } else {
                    arguments.add(parseFilterArgument(assignment))
                }
            }
            // Like Liquid's strict2 parser, `filter:` may have no arguments and a trailing comma.
            if (match(TColon::class) && !endOfFilterArguments()) {
                parseArgument()
                while (match(TComma::class) && !endOfFilterArguments()) parseArgument()
            }
            node = FilterExpression(node, filterName, arguments, pipeLine, keywordArguments)
        }
        return node
    }

    private fun parseFilterArgument(assignment: Boolean): ExpressionNode = parsePrimary(assignment)

    private fun endOfFilterArguments(): Boolean = current() is TPipe || current() is TEof

    private fun parseComparison(): ExpressionNode {
        val left = parsePrimary()
        val line = tokenLine(current())
        val operator =
            when {
                match(TEqualEqual::class) -> ComparisonOperator.EQUAL
                match(TNotEqual::class) -> ComparisonOperator.NOT_EQUAL
                match(TLess::class) -> ComparisonOperator.LESS
                match(TLessEqual::class) -> ComparisonOperator.LESS_EQUAL
                match(TGreater::class) -> ComparisonOperator.GREATER
                match(TGreaterEqual::class) -> ComparisonOperator.GREATER_EQUAL
                matchIdentifier("contains") -> ComparisonOperator.CONTAINS
                else -> return left
            }
        return BinaryExpression(left, operator, parsePrimary(), line)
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
                DecimalLiteral(token.value, token.negativeZero)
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
            is TIdentifier ->
                if (token.name == "contains")
                    throw LiquidParseException(
                        "[:comparison, \"contains\"] is not a valid expression",
                        token.line,
                    )
                else parseVariable(assignment)
            // Liquid's strict2 rejects `['name']`; lax mode would read it as a variable.
            is TOpenBracket ->
                throw LiquidParseException(
                    "Bare bracket access is not allowed. Use self['...'] instead",
                    token.line,
                )
            else ->
                throw LiquidParseException(
                    "${rubyToken(token)} is not a valid expression",
                    tokenLine(token),
                )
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
                "${rubyToken(token)} is not a valid expression",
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
                    path.add(PropertyName(consumeIdentifier(afterDot = true)))
                }
                match(TOpenBracket::class) -> {
                    val key = parsePrimary(assignment)
                    expect(TCloseBracket(0))
                    path.add(key)
                }
                else -> break
            }
        }
        return Variable(firstToken.name, path, firstToken.line)
    }

    internal fun atIdentifier(): Boolean = current() is TIdentifier

    internal fun atComma(): Boolean = current() is TComma

    // Liquid lexes `contains` as a comparison except right after a dot.
    internal fun consumeIdentifier(afterDot: Boolean = false): String {
        val token = current()
        if (token !is TIdentifier || (!afterDot && token.name == "contains")) {
            val found = if (token is TIdentifier) "comparison" else tokenName(token)
            throw LiquidParseException("Expected id but found $found", tokenLine(token))
        }
        advance()
        return token.name
    }
}

// Token types as Liquid's lexer names them; Liquid has no keyword tokens, so keywords are ids.
private fun tokenName(token: Token): String {
    return when (token) {
        is TString -> "string"
        is TInteger,
        is TDecimal -> "number"
        is TBoolean,
        is TNil,
        is TEmpty,
        is TBlank -> "id"
        // Liquid lexes `contains` as a comparison; expect() never runs right after a dot.
        is TIdentifier -> if (token.name == "contains") "comparison" else "id"
        is TPipe -> "pipe"
        is TDot -> "dot"
        is TRange -> "dotdot"
        is TOpenParenthesis -> "open_round"
        is TCloseParenthesis -> "close_round"
        is TOpenBracket -> "open_square"
        is TCloseBracket -> "close_square"
        is TColon -> "colon"
        is TComma -> "comma"
        is TEqualEqual,
        is TNotEqual,
        is TLess,
        is TLessEqual,
        is TGreater,
        is TGreaterEqual -> "comparison"
        is TEof -> "end_of_string"
        is TDash -> "dash"
        is TQuestion -> "question"
    }
}

/** A token as Ruby inspects Liquid's `[type, text]` pair, e.g. `[:comma, ","]`. */
internal fun rubyToken(token: Token): String {
    val text =
        when (token) {
            is TString -> "${token.quote}${token.value}${token.quote}"
            is TInteger -> token.value.toString()
            is TDecimal -> token.value.toPlainString()
            is TBoolean -> token.value.toString()
            is TNil -> "nil"
            is TEmpty -> "empty"
            is TBlank -> "blank"
            is TIdentifier -> token.name
            is TPipe -> "|"
            is TDot -> "."
            is TRange -> ".."
            is TOpenParenthesis -> "("
            is TCloseParenthesis -> ")"
            is TOpenBracket -> "["
            is TCloseBracket -> "]"
            is TColon -> ":"
            is TComma -> ","
            is TEqualEqual -> "=="
            is TNotEqual -> "!="
            is TLess -> "<"
            is TLessEqual -> "<="
            is TGreater -> ">"
            is TGreaterEqual -> ">="
            is TDash -> "-"
            is TQuestion -> "?"
            is TEof -> return "[:end_of_string]"
        }
    return "[:${tokenName(token)}, ${rubyInspect(text)}]"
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
        is TLess -> token.line
        is TLessEqual -> token.line
        is TGreater -> token.line
        is TGreaterEqual -> token.line
        is TEof -> token.line
        is TDash -> token.line
        is TQuestion -> token.line
    }
}
