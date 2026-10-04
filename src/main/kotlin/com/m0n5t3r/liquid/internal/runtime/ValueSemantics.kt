package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.LiquidDrop
import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.internal.runtime.drop.liquidValue
import java.math.BigDecimal
import java.math.BigInteger

internal object EmptyValue

internal object BlankValue

internal fun isTruthy(value: Any?): Boolean = value != null && value != false

internal fun liquidEquals(left: Any?, right: Any?): Boolean =
    when {
        right === EmptyValue -> isEmpty(left)
        left === EmptyValue -> isEmpty(right)
        right === BlankValue -> isBlank(left)
        left === BlankValue -> isBlank(right)
        left is Number && right is Number ->
            number(left, 0).toBigDecimal().compareTo(number(right, 0).toBigDecimal()) == 0
        else -> left == right
    }

internal fun isEmpty(value: Any?): Boolean =
    when (value) {
        is String -> value.isEmpty()
        is Collection<*> -> value.isEmpty()
        is Map<*, *> -> value.isEmpty()
        is Array<*> -> value.isEmpty()
        else -> false
    }

internal fun isBlank(value: Any?): Boolean =
    value == null || value == false || (value is String && value.isBlank()) || isEmpty(value)

internal inline fun <T> atLine(line: Int, action: () -> T): T =
    try {
        action()
    } catch (error: RuntimeException) {
        if (error is LiquidRenderException && error.line > 0) throw error
        throw LiquidRenderException(error.message ?: "Drop access failed", line).also {
            it.initCause(error)
        }
    }

internal fun number(value: Any?, line: Int): Number =
    when (value) {
        is BigInteger -> value
        is BigDecimal -> value
        is Byte,
        is Short,
        is Int,
        is Long -> BigInteger.valueOf((value as Number).toLong())
        is Float,
        is Double -> {
            val double = (value as Number).toDouble()
            if (!double.isFinite()) throw LiquidRenderException("Non-finite number", line)
            BigDecimal(value.toString())
        }
        is String -> value.toBigIntegerOrNull() ?: value.toBigDecimalOrNull() ?: BigInteger.ZERO
        else -> BigInteger.ZERO
    }

internal fun Number.toBigDecimal(): BigDecimal =
    when (this) {
        is BigDecimal -> this
        is BigInteger -> BigDecimal(this)
        else -> error("Numeric conversion must return BigInteger or BigDecimal")
    }

internal fun StringBuilder.appendValue(value: Any?, line: Int) {
    when (val resolved = liquidValue(value, line)) {
        null,
        EmptyValue,
        BlankValue -> Unit
        is LiquidDrop -> append(atLine(line) { resolved.toLiquidString() })
        is String -> append(resolved)
        is Boolean,
        is Byte,
        is Short,
        is Int,
        is Long,
        is BigInteger -> append(resolved)
        is BigDecimal -> {
            val normalized = resolved.stripTrailingZeros()
            append(normalized.toPlainString())
            if (normalized.scale() <= 0) append(".0")
        }
        is Double -> {
            if (!resolved.isFinite()) throw LiquidRenderException("Non-finite number", line)
            append(resolved)
        }
        is Float -> {
            if (!resolved.isFinite()) throw LiquidRenderException("Non-finite number", line)
            append(resolved)
        }
        is List<*> -> for (element in resolved) appendValue(element, line)
        is Array<*> -> for (element in resolved) appendValue(element, line)
        else ->
            throw LiquidRenderException(
                "Unsupported output type: ${resolved::class.java.name}",
                line,
            )
    }
}
