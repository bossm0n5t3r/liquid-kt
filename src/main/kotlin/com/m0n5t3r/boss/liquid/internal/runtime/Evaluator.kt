package com.m0n5t3r.boss.liquid.internal.runtime

import com.m0n5t3r.boss.liquid.internal.runtime.drop.convertDrop
import com.m0n5t3r.boss.liquid.internal.runtime.drop.liquidValue
import com.m0n5t3r.boss.liquid.internal.runtime.filter.BuiltinFilters
import com.m0n5t3r.boss.liquid.internal.syntax.BinaryExpression
import com.m0n5t3r.boss.liquid.internal.syntax.BlankLiteral
import com.m0n5t3r.boss.liquid.internal.syntax.BooleanLiteral
import com.m0n5t3r.boss.liquid.internal.syntax.ComparisonOperator
import com.m0n5t3r.boss.liquid.internal.syntax.DecimalLiteral
import com.m0n5t3r.boss.liquid.internal.syntax.EmptyLiteral
import com.m0n5t3r.boss.liquid.internal.syntax.ExpressionNode
import com.m0n5t3r.boss.liquid.internal.syntax.FilterExpression
import com.m0n5t3r.boss.liquid.internal.syntax.IntegerLiteral
import com.m0n5t3r.boss.liquid.internal.syntax.LogicalExpression
import com.m0n5t3r.boss.liquid.internal.syntax.LogicalOperator
import com.m0n5t3r.boss.liquid.internal.syntax.NilLiteral
import com.m0n5t3r.boss.liquid.internal.syntax.PropertyName
import com.m0n5t3r.boss.liquid.internal.syntax.RangeExpression
import com.m0n5t3r.boss.liquid.internal.syntax.StringLiteral
import com.m0n5t3r.boss.liquid.internal.syntax.Variable

internal fun evaluate(expression: ExpressionNode, context: RenderContext): Any? =
    when (expression) {
        is StringLiteral -> expression.value
        is PropertyName -> expression.name
        is IntegerLiteral -> expression.value
        is DecimalLiteral -> DecimalLiteralValue(expression.value, expression.negativeZero)
        is BooleanLiteral -> expression.value
        is NilLiteral -> null
        is EmptyLiteral -> EmptyValue
        is BlankLiteral -> BlankValue
        is Variable -> resolveVariable(expression, context)
        is BinaryExpression -> evaluateBinary(expression, context)
        is LogicalExpression -> evaluateLogical(expression, context)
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
    var current = context.variable(variable.name)
    for (index in variable.path.indices) {
        current = convertDrop(current, variable.line, materialize = false)
        val key = liquidValue(evaluate(variable.path[index], context), variable.line)
        current = lookup(current, key, variable.line, variable.path[index] is PropertyName)
    }
    return current
}

private fun evaluateBinary(expression: BinaryExpression, context: RenderContext): Boolean {
    val line = expression.line
    val left = liquidValue(evaluate(expression.left, context), line)
    val right = liquidValue(evaluate(expression.right, context), line)
    return when (expression.operator) {
        ComparisonOperator.EQUAL -> liquidEquals(left, right)
        ComparisonOperator.NOT_EQUAL -> !liquidEquals(left, right)
        ComparisonOperator.CONTAINS -> liquidContains(left, right, line)
        ComparisonOperator.LESS -> liquidOrder(left, right, line)?.let { it < 0 } ?: false
        ComparisonOperator.LESS_EQUAL -> liquidOrder(left, right, line)?.let { it <= 0 } ?: false
        ComparisonOperator.GREATER -> liquidOrder(left, right, line)?.let { it > 0 } ?: false
        ComparisonOperator.GREATER_EQUAL -> liquidOrder(left, right, line)?.let { it >= 0 } ?: false
    }
}

private fun evaluateLogical(expression: LogicalExpression, context: RenderContext): Boolean {
    fun truthy(operand: ExpressionNode) =
        isTruthy(liquidValue(evaluate(operand, context), expression.line))

    return when (expression.operator) {
        LogicalOperator.AND -> truthy(expression.left) && truthy(expression.right)
        LogicalOperator.OR -> truthy(expression.left) || truthy(expression.right)
    }
}

private fun evaluateFilter(expression: FilterExpression, context: RenderContext): Any? {
    // Unknown filters preserve the input without evaluating their arguments.
    if (!BuiltinFilters.isBuiltin(expression.filter)) return evaluate(expression.inner, context)
    val line = expression.line
    fun value(node: ExpressionNode) = liquidValue(evaluate(node, context), line)

    val input = value(expression.inner)
    val arguments = expression.arguments.map(::value).toMutableList()
    // Like Liquid, keyword arguments arrive as one trailing hash argument.
    if (expression.keywordArguments.isNotEmpty()) {
        arguments.add(expression.keywordArguments.mapValues { value(it.value) })
    }
    return BuiltinFilters.apply(expression.filter, input, arguments, line, context.clock)
}
