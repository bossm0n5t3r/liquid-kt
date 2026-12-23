package com.m0n5t3r.boss.liquid.internal.runtime

import com.m0n5t3r.boss.liquid.LiquidDrop
import com.m0n5t3r.boss.liquid.LiquidRenderException
import com.m0n5t3r.boss.liquid.internal.runtime.drop.liquidValue
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import java.util.IdentityHashMap
import kotlin.math.abs

internal object EmptyValue

internal object BlankValue

// Keeps the literal's output format when the value passes through an assignment or filter.
internal class DecimalLiteralValue(val decimal: BigDecimal, val negativeZero: Boolean) :
    BigDecimal(decimal.unscaledValue(), decimal.scale()) {
    override fun toByte(): Byte = decimal.toByte()

    override fun toShort(): Short = decimal.toShort()
}

internal const val RUBY_ASCII_WHITESPACE = " \t\n\r\u000b\u000c"
internal const val RUBY_STRIP_WHITESPACE = RUBY_ASCII_WHITESPACE + "\u0000"

internal fun isTruthy(value: Any?): Boolean = value != null && value != false

internal fun liquidEquals(left: Any?, right: Any?): Boolean =
    when {
        right === EmptyValue -> isEmpty(left)
        left === EmptyValue -> isEmpty(right)
        right === BlankValue -> isBlank(left)
        left === BlankValue -> isBlank(right)
        left is Number && right is Number -> compareNumbers(left, right, 0) == 0
        else -> left == right
    }

/**
 * Ordering follows Ruby: numbers compare with numbers and strings with strings (by code point,
 * matching UTF-8 byte order). Mixing a number and a string is an error; any other operand type
 * cannot be ordered and yields `null`.
 */
internal fun liquidOrder(left: Any?, right: Any?, line: Int): Int? =
    when (left) {
        is Number if right is Number -> compareNumbers(left, right, line)

        is String if right is String -> compareCodePoints(left, right)
        is Number if right is String ->
            throw LiquidRenderException(
                "comparison of ${rubyNumberClass(left)} with String failed",
                line,
            )

        is String if right is Number ->
            throw LiquidRenderException(
                "comparison of String with ${buildString { appendValue(right, line) }} failed",
                line,
            )

        else -> null
    }

private fun compareNumbers(left: Number, right: Number, line: Int): Int? {
    val leftSpecial = nonFiniteDouble(left)
    val rightSpecial = nonFiniteDouble(right)
    return when {
        leftSpecial?.isNaN() == true || rightSpecial?.isNaN() == true -> null
        leftSpecial != null && rightSpecial != null -> leftSpecial.compareTo(rightSpecial)
        leftSpecial != null -> leftSpecial.compareTo(0.0)
        rightSpecial != null -> 0.0.compareTo(rightSpecial)
        else -> number(left, line).toBigDecimal().compareTo(number(right, line).toBigDecimal())
    }
}

private fun nonFiniteDouble(value: Number): Double? =
    when (value) {
        is Double -> value.takeUnless { it.isFinite() }
        is Float -> value.toDouble().takeUnless { it.isFinite() }
        else -> null
    }

private fun rubyNumberClass(value: Number): String =
    when (value) {
        is BigDecimal,
        is Double,
        is Float -> "Float"
        else -> "Integer"
    }

internal fun compareCodePoints(left: String, right: String): Int {
    var i = 0
    var j = 0
    while (i < left.length && j < right.length) {
        val a = left.codePointAt(i)
        val b = right.codePointAt(j)
        if (a != b) return a.compareTo(b)
        i += Character.charCount(a)
        j += Character.charCount(b)
    }
    return (i < left.length).compareTo(j < right.length)
}

/**
 * Strings test for a substring of the right side's output, collections for an equal element, and
 * maps for an equal key. A falsy operand or any other left side yields false.
 */
internal fun liquidContains(left: Any?, right: Any?, line: Int): Boolean {
    if (!isTruthy(left) || !isTruthy(right)) return false
    return when (left) {
        is String -> left.contains(buildString { appendValue(right, line) })
        is LiquidRange ->
            right is Number &&
                (compareNumbers(right, left.start, line)?.let { it >= 0 } == true) &&
                (compareNumbers(right, left.end, line)?.let { it <= 0 } == true)
        is LiquidDrop -> false
        is Iterable<*> -> left.any { liquidEquals(it, right) }
        is Array<*> -> left.any { liquidEquals(it, right) }
        is Map<*, *> -> left.keys.any { liquidEquals(it, right) }
        else -> false
    }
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
        is DecimalLiteralValue -> value.decimal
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
        is String -> stringNumber(value)
        else -> BigInteger.ZERO
    }

private val DECIMAL_NUMBER = Regex("-?[0-9]+\\.[0-9]+")

// Ruby's Utils.to_number: a plain decimal becomes a decimal, anything else uses String#to_i.
private fun stringNumber(text: String): Number {
    val stripped = text.trim { it in RUBY_STRIP_WHITESPACE }
    return if (DECIMAL_NUMBER.matches(stripped)) BigDecimal(stripped) else leadingInteger(text)
}

// Ruby's String#to_i: optional whitespace and sign, then digits joined by single underscores.
internal fun leadingInteger(text: String): BigInteger {
    var index = 0
    while (index < text.length && text[index] in RUBY_ASCII_WHITESPACE) index++
    val negative = index < text.length && text[index] == '-'
    if (index < text.length && text[index] in "+-") index++
    val digits = StringBuilder()
    while (index < text.length) {
        val c = text[index]
        if (c in '0'..'9') digits.append(c)
        else if (
            c != '_' || digits.isEmpty() || index + 1 >= text.length || text[index + 1] !in '0'..'9'
        )
            break
        index++
    }
    if (digits.isEmpty()) return BigInteger.ZERO
    val value = BigInteger(digits.toString())
    return if (negative) value.negate() else value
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
        is DecimalLiteralValue -> appendRubyFloat(value.decimal, negativeZero = value.negativeZero)
        is BigDecimal -> appendPlainDecimal(value.stripTrailingZeros())
        is Double -> appendRubyFloat(value)
        is Float -> appendRubyFloat(value)
        else ->
            throw LiquidRenderException(
                "Unsupported output type: ${value::class.java.name}",
                line,
            )
    }
}

private fun StringBuilder.appendPlainDecimal(normalized: BigDecimal) {
    append(normalized.toPlainString())
    if (normalized.scale() <= 0) append(".0")
}

private const val RUBY_FLOAT_PLAIN_INTEGER_DIGITS = 15
private const val DOUBLE_ROUND_TRIP_DIGITS = 17
private const val FLOAT_ROUND_TRIP_DIGITS = 9

private fun StringBuilder.appendRubyFloat(value: Double) {
    if (!value.isFinite()) {
        append(value)
        return
    }
    val decimal =
        shortestDecimal(BigDecimal(value), DOUBLE_ROUND_TRIP_DIGITS) { it.toDouble() == value }
    appendRubyFloat(
        decimal,
        negativeZero = value.toRawBits() == Long.MIN_VALUE,
        keepLargeFractionsPlain = true,
    )
}

private fun StringBuilder.appendRubyFloat(value: Float) {
    if (!value.isFinite()) {
        append(value)
        return
    }
    val decimal =
        shortestDecimal(BigDecimal(value.toDouble()), FLOAT_ROUND_TRIP_DIGITS) {
            it.toFloat() == value
        }
    appendRubyFloat(
        decimal,
        negativeZero = value.toRawBits() == Int.MIN_VALUE,
        keepLargeFractionsPlain = true,
    )
}

private inline fun shortestDecimal(
    exact: BigDecimal,
    maxDigits: Int,
    roundTrips: (BigDecimal) -> Boolean,
): BigDecimal {
    var shortest = exact.stripTrailingZeros()
    var minPrecision = 1
    var maxPrecision = minOf(shortest.precision() - 1, maxDigits)
    while (minPrecision <= maxPrecision) {
        val precision = (minPrecision + maxPrecision) / 2
        val nearest = exact.round(MathContext(precision, RoundingMode.HALF_EVEN))
        val candidate =
            if (roundTrips(nearest)) nearest
            else {
                // The rounding interval can be uneven on either side of a power of two.
                val direction = if (nearest < exact) RoundingMode.CEILING else RoundingMode.FLOOR
                exact.round(MathContext(precision, direction)).takeIf(roundTrips)
            }
        if (candidate == null) minPrecision = precision + 1
        else {
            shortest = candidate
            maxPrecision = precision - 1
        }
    }
    return shortest
}

private fun StringBuilder.appendRubyFloat(
    decimal: BigDecimal,
    negativeZero: Boolean = false,
    keepLargeFractionsPlain: Boolean = false,
) {
    val normalized = decimal.stripTrailingZeros()
    if (normalized.signum() == 0) {
        if (negativeZero) append('-')
        append("0.0")
        return
    }
    val digits = normalized.unscaledValue().abs().toString()
    // The value is 0.digits × 10^pointPosition.
    val pointPosition = digits.length - normalized.scale()
    val hasIntegerAndFraction = pointPosition > 0 && pointPosition < digits.length
    if (
        pointPosition in -3..RUBY_FLOAT_PLAIN_INTEGER_DIGITS ||
            (keepLargeFractionsPlain && hasIntegerAndFraction)
    ) {
        appendPlainDecimal(normalized)
        return
    }
    if (normalized.signum() < 0) append('-')
    append(digits[0]).append('.').append(digits.substring(1).ifEmpty { "0" })
    val exponent = pointPosition - 1
    append(if (exponent < 0) "e-" else "e+")
    append(abs(exponent).toString().padStart(2, '0'))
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

/** Ruby's `String#inspect`. */
internal fun rubyInspect(value: String): String = buildString { appendRubyString(value) }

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

private const val HEX_DIGITS = "0123456789ABCDEF"
