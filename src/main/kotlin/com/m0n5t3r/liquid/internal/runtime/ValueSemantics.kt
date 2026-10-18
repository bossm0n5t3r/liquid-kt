package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.LiquidDrop
import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.internal.runtime.drop.liquidValue
import java.math.BigDecimal
import java.math.BigInteger
import java.util.IdentityHashMap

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
        is LiquidDrop -> appendScalarBody(resolved, line)
        is List<*> -> for (element in resolved) appendValue(element, line)
        is Array<*> -> for (element in resolved) appendValue(element, line)
        is Map<*, *> -> appendMapInspect(resolved, line, IdentityHashMap())
        else -> appendScalarBody(resolved, line)
    }
}

private fun StringBuilder.appendScalarBody(value: Any, line: Int) {
    when (value) {
        is LiquidDrop -> append(atLine(line) { value.toLiquidString() })
        is String -> append(value)
        is LiquidRange -> {
            append(value.start)
            append("..")
            append(value.end)
        }
        is Boolean -> append(value)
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
        else ->
            throw LiquidRenderException(
                "Unsupported output type: ${value::class.java.name}",
                line,
            )
    }
}

internal fun inspectList(values: List<Any?>, line: Int): String = buildString {
    appendListInspect(values, line, IdentityHashMap())
}

private fun StringBuilder.appendInspectValue(
    value: Any?,
    line: Int,
    path: IdentityHashMap<Any, Unit>,
) {
    when (val resolved = liquidValue(value, line)) {
        null,
        EmptyValue,
        BlankValue -> append("nil")
        is LiquidDrop -> appendRubyString(atLine(line) { resolved.toLiquidString() })
        is String -> appendRubyString(resolved)
        is List<*> -> appendListInspect(resolved, line, path)
        is Array<*> -> appendArrayInspect(resolved, line, path)
        is Map<*, *> -> appendMapInspect(resolved, line, path)
        else -> appendScalarBody(resolved, line)
    }
}

private fun StringBuilder.appendMapInspect(
    map: Map<*, *>,
    line: Int,
    path: IdentityHashMap<Any, Unit>,
) {
    if (path.containsKey(map)) {
        append("{...}")
        return
    }
    append('{')
    path[map] = Unit
    try {
        var first = true
        for ((key, value) in map) {
            if (!first) append(", ")
            first = false
            appendInspectValue(key, line, path)
            append("=>")
            appendInspectValue(value, line, path)
        }
    } finally {
        path.remove(map)
    }
    append('}')
}

private fun StringBuilder.appendListInspect(
    list: List<*>,
    line: Int,
    path: IdentityHashMap<Any, Unit>,
) {
    if (path.containsKey(list)) {
        append("[...]")
        return
    }
    append('[')
    path[list] = Unit
    try {
        var first = true
        for (element in list) {
            if (!first) append(", ")
            first = false
            appendInspectValue(element, line, path)
        }
    } finally {
        path.remove(list)
    }
    append(']')
}

private fun StringBuilder.appendArrayInspect(
    array: Array<*>,
    line: Int,
    path: IdentityHashMap<Any, Unit>,
) {
    if (path.containsKey(array)) {
        append("[...]")
        return
    }
    append('[')
    path[array] = Unit
    try {
        var first = true
        for (element in array) {
            if (!first) append(", ")
            first = false
            appendInspectValue(element, line, path)
        }
    } finally {
        path.remove(array)
    }
    append(']')
}

private fun StringBuilder.appendRubyString(value: String) {
    append('"')
    var index = 0
    while (index < value.length) {
        val codePoint = value.codePointAt(index)
        when {
            codePoint == '\\'.code -> append("\\\\")
            codePoint == '"'.code -> append("\\\"")
            codePoint == '\n'.code -> append("\\n")
            codePoint == '\r'.code -> append("\\r")
            codePoint == '\t'.code -> append("\\t")
            codePoint == '\b'.code -> append("\\b")
            codePoint == '\u000C'.code -> append("\\f")
            codePoint == '\u000B'.code -> append("\\v")
            codePoint == '\u0007'.code -> append("\\a")
            codePoint == '\u001B'.code -> append("\\e")
            codePoint == '#'.code && index + 1 < value.length && value[index + 1] in "{@$" ->
                append("\\#")
            codePoint in 0x20..0x7E -> append(codePoint.toChar())
            Character.isISOControl(codePoint) -> appendUnicodeEscape(codePoint)
            codePoint == 0x2028 || codePoint == 0x2029 -> appendUnicodeEscape(codePoint)
            codePoint in 0xD800..0xDFFF -> appendUnicodeEscape(codePoint)
            isNoncharacter(codePoint) -> appendUnicodeEscape(codePoint)
            !isAssignedInUnicode17(codePoint) -> appendUnicodeEscape(codePoint)
            else -> appendCodePoint(codePoint)
        }
        index += Character.charCount(codePoint)
    }
    append('"')
}

private fun StringBuilder.appendUnicodeEscape(codePoint: Int) {
    if (codePoint <= 0xFFFF) {
        append("\\u")
        append(HEX_DIGITS[codePoint ushr 12])
        append(HEX_DIGITS[codePoint ushr 8 and 0xF])
        append(HEX_DIGITS[codePoint ushr 4 and 0xF])
        append(HEX_DIGITS[codePoint and 0xF])
    } else {
        append("\\u{")
        var shift = if (codePoint > 0xFFFFF) 20 else 16
        while (shift >= 0) {
            append(HEX_DIGITS[codePoint ushr shift and 0xF])
            shift -= 4
        }
        append('}')
    }
}

private val HEX_DIGITS = "0123456789ABCDEF"
