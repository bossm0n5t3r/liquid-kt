package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.internal.runtime.drop.convertDrop
import com.m0n5t3r.liquid.internal.runtime.drop.liquidValue
import com.m0n5t3r.liquid.internal.runtime.filter.BuiltinFilters
import com.m0n5t3r.liquid.internal.syntax.BinaryExpression
import com.m0n5t3r.liquid.internal.syntax.BlankLiteral
import com.m0n5t3r.liquid.internal.syntax.BooleanLiteral
import com.m0n5t3r.liquid.internal.syntax.DecimalLiteral
import com.m0n5t3r.liquid.internal.syntax.EmptyLiteral
import com.m0n5t3r.liquid.internal.syntax.ExpressionNode
import com.m0n5t3r.liquid.internal.syntax.FilterExpression
import com.m0n5t3r.liquid.internal.syntax.IntegerLiteral
import com.m0n5t3r.liquid.internal.syntax.NilLiteral
import com.m0n5t3r.liquid.internal.syntax.RangeExpression
import com.m0n5t3r.liquid.internal.syntax.StringLiteral
import com.m0n5t3r.liquid.internal.syntax.Variable

internal fun evaluate(expression: ExpressionNode, context: RenderContext): Any? =
    when (expression) {
        is StringLiteral -> expression.value
        is IntegerLiteral -> expression.value
        is DecimalLiteral -> expression.value
        is BooleanLiteral -> expression.value
        is NilLiteral -> null
        is EmptyLiteral -> EmptyValue
        is BlankLiteral -> BlankValue
        is Variable -> resolveVariable(expression, context)
        is BinaryExpression -> evaluateBinary(expression, context)
        is FilterExpression -> evaluateFilter(expression, context)
        is RangeExpression -> {
            val allowDecimalTruncation =
                isStaticLiteral(expression.start) && isStaticLiteral(expression.end)
            LiquidRange(
                rangeBound(expression.start, context, expression.line, allowDecimalTruncation),
                rangeBound(expression.end, context, expression.line, allowDecimalTruncation),
            )
        }
    }

private fun isStaticLiteral(expression: ExpressionNode): Boolean =
    expression is StringLiteral ||
        expression is IntegerLiteral ||
        expression is DecimalLiteral ||
        expression is NilLiteral ||
        expression is EmptyLiteral ||
        expression is BlankLiteral

private fun rangeBound(
    expression: ExpressionNode,
    context: RenderContext,
    line: Int,
    allowDecimalTruncation: Boolean,
) =
    rangeInteger(
        convertDrop(evaluate(expression, context), line, materialize = false),
        line,
        allowDecimalTruncation,
    )

private fun resolveVariable(variable: Variable, context: RenderContext): Any? {
    var current = context.get(variable.name)
    for (index in variable.path.indices) {
        current = convertDrop(current, variable.line, materialize = false)
        val key = liquidValue(evaluate(variable.path[index], context), variable.line)
        current = lookup(current, key, variable.line)
    }
    return current
}

private fun evaluateBinary(expression: BinaryExpression, context: RenderContext): Boolean {
    val left = liquidValue(evaluate(expression.left, context), 0)
    val right = liquidValue(evaluate(expression.right, context), 0)
    val equal = liquidEquals(left, right)
    return if (expression.operator == "==") equal else !equal
}

private fun evaluateFilter(expression: FilterExpression, context: RenderContext): Any? =
    when (expression.filter) {
        "upcase" -> {
            val value = evaluate(expression.inner, context)
            BuiltinFilters.upcase(value, expression.line)
        }
        "downcase" -> {
            val value = evaluate(expression.inner, context)
            BuiltinFilters.downcase(value, expression.line)
        }
        "capitalize" -> {
            val value = evaluate(expression.inner, context)
            BuiltinFilters.capitalize(value, expression.line)
        }
        "plus" -> {
            val argument =
                expression.arguments.firstOrNull()
                    ?: throw LiquidRenderException(
                        "plus requires an argument",
                        expression.line,
                    )
            val left =
                number(
                    liquidValue(evaluate(expression.inner, context), expression.line),
                    expression.line,
                )
            val right =
                number(
                    liquidValue(evaluate(argument, context), expression.line),
                    expression.line,
                )
            BuiltinFilters.plus(left, right)
        }
        "minus" -> {
            val argument =
                expression.arguments.firstOrNull()
                    ?: throw LiquidRenderException(
                        "minus requires an argument",
                        expression.line,
                    )
            val left =
                number(
                    liquidValue(evaluate(expression.inner, context), expression.line),
                    expression.line,
                )
            val right =
                number(
                    liquidValue(evaluate(argument, context), expression.line),
                    expression.line,
                )
            BuiltinFilters.minus(left, right)
        }
        // Unknown filters preserve the input without evaluating their arguments.
        else -> evaluate(expression.inner, context)
    }
