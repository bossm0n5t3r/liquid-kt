package com.m0n5t3r.liquid.internal

import com.m0n5t3r.liquid.LiquidRenderException
import java.math.BigDecimal
import java.math.BigInteger

internal fun render(root: RootNode, environment: Map<String, Any?>): String = buildString {
    for (node in root.children) {
        when (node) {
            is TextNode -> append(node.text)
            is OutputNode -> appendValue(evaluate(node.expression, environment), node.line)
        }
    }
}

private fun evaluate(expression: ExpressionNode, environment: Map<String, Any?>): Any? =
    when (expression) {
        is StringLiteral -> expression.value
        is IntegerLiteral -> expression.value
        is DecimalLiteral -> expression.value
        is BooleanLiteral -> expression.value
        is NilLiteral -> null
        is Variable -> resolveVariable(expression.path, environment)
        is FilterExpression -> {
            val value = evaluate(expression.inner, environment)
            when (expression.filter) {
                "upcase" -> {
                    val text =
                        value as? String ?: buildString { appendValue(value, expression.line) }
                    text.uppercase()
                }
                // Liquid ignores unknown filters unless strict_filters is explicitly enabled.
                else -> value
            }
        }
    }

private fun resolveVariable(path: List<String>, environment: Map<String, Any?>): Any? {
    var current: Any? = environment
    for (segment in path) {
        current = (current as? Map<*, *>)?.get(segment) ?: return null
    }
    return current
}

private fun StringBuilder.appendValue(value: Any?, line: Int) {
    when (value) {
        null -> Unit
        is String -> append(value)
        is Boolean,
        is Byte,
        is Short,
        is Int,
        is Long,
        is BigInteger -> append(value)
        is BigDecimal -> {
            val normalized = value.stripTrailingZeros()
            append(normalized.toPlainString())
            if (normalized.scale() <= 0) append(".0")
        }
        is Double -> {
            if (!value.isFinite()) throw LiquidRenderException("Non-finite number", line)
            append(value)
        }
        is Float -> {
            if (!value.isFinite()) throw LiquidRenderException("Non-finite number", line)
            append(value)
        }
        is List<*> -> for (element in value) appendValue(element, line)
        is Array<*> -> for (element in value) appendValue(element, line)
        else ->
            throw LiquidRenderException("Unsupported output type: ${value::class.java.name}", line)
    }
}
