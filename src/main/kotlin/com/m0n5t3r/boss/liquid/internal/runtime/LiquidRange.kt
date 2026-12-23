package com.m0n5t3r.boss.liquid.internal.runtime

import com.m0n5t3r.boss.liquid.LiquidDrop
import com.m0n5t3r.boss.liquid.LiquidRenderException
import java.math.BigDecimal
import java.math.BigInteger

internal data class LiquidRange(val start: BigInteger, val end: BigInteger) : Iterable<BigInteger> {
    val length: BigInteger
        get() = if (end < start) BigInteger.ZERO else end - start + BigInteger.ONE

    override fun iterator(): Iterator<BigInteger> =
        object : Iterator<BigInteger> {
            private var next = start

            override fun hasNext(): Boolean = next <= end

            override fun next(): BigInteger {
                if (!hasNext()) throw NoSuchElementException()
                val current = next
                next += BigInteger.ONE
                return current
            }
        }
}

private const val RANGE_WHITESPACE = " \t\n\r\u000b\u000c"

internal fun rangeInteger(value: Any?, line: Int, allowDecimalTruncation: Boolean): BigInteger =
    when (value) {
        null,
        EmptyValue,
        BlankValue -> BigInteger.ZERO
        is BigInteger -> value
        is Byte,
        is Short,
        is Int,
        is Long -> BigInteger.valueOf((value as Number).toLong())
        is String -> value.coerceIntegerPrefix()
        is BigDecimal ->
            if (allowDecimalTruncation) value.toBigInteger()
            else throw LiquidRenderException("invalid integer", line)
        is LiquidDrop -> strictRubyInteger(atLine(line) { value.toLiquidString() }, line)
        else -> throw LiquidRenderException("invalid integer", line)
    }

private fun String.coerceIntegerPrefix(): BigInteger {
    var start = 0
    while (start < length && this[start] in RANGE_WHITESPACE) start++
    var end = start
    if (end < length && (this[end] == '+' || this[end] == '-')) end++
    val digits = end
    var underscores = false
    while (end < length && this[end] in '0'..'9') {
        end++
        if (end + 1 < length && this[end] == '_' && this[end + 1] in '0'..'9') {
            underscores = true
            end++
        }
    }
    if (end == digits) return BigInteger.ZERO
    val prefix = substring(start, end)
    return (if (underscores) prefix.replace("_", "") else prefix).toBigInteger()
}

internal fun strictRubyInteger(text: String, line: Int): BigInteger {
    var start = 0
    while (start < text.length && text[start] in RANGE_WHITESPACE) start++
    val nullIndex = text.indexOf('\u0000', start)
    var end = if (nullIndex < 0) text.lastIndex else nullIndex - 1
    while (end >= start && text[end] in RANGE_WHITESPACE) end--
    if (start > end) throw LiquidRenderException("invalid integer", line)

    var pos = start
    val negative =
        when (text[pos]) {
            '-' -> true
            '+' -> false
            else -> null
        }
    if (negative != null) {
        pos++
        if (pos > end) throw LiquidRenderException("invalid integer", line)
    }

    var base = 10
    var digitStart = pos
    if (text[pos] == '0') {
        base = 8
        if (pos + 1 <= end) {
            val prefixedBase =
                when (text[pos + 1]) {
                    'b',
                    'B' -> 2
                    'o',
                    'O' -> 8
                    'x',
                    'X' -> 16
                    'd',
                    'D' -> 10
                    else -> 0
                }
            if (prefixedBase != 0) {
                base = prefixedBase
                digitStart = pos + 2
            }
        }
    }
    if (digitStart > end) throw LiquidRenderException("invalid integer", line)

    var underscores = false
    var previousUnderscore = false
    var significantDigitSeen = false
    var underscoreAfterSignificantDigit = false
    for (index in digitStart..end) {
        val char = text[index]
        if (char == '_') {
            if (previousUnderscore || index == digitStart || index == end)
                throw LiquidRenderException("invalid integer", line)
            underscores = true
            previousUnderscore = true
            underscoreAfterSignificantDigit =
                underscoreAfterSignificantDigit || significantDigitSeen
            continue
        }
        previousUnderscore = false
        val digitValue =
            when {
                char in '0'..'9' -> char - '0'
                base == 16 && char in 'a'..'f' -> 10 + (char - 'a')
                base == 16 && char in 'A'..'F' -> 10 + (char - 'A')
                else -> throw LiquidRenderException("invalid integer", line)
            }
        if (digitValue >= base) throw LiquidRenderException("invalid integer", line)
        if (digitValue != 0) significantDigitSeen = true
    }
    val digits = text.substring(digitStart, end + 1)
    val result = (if (underscores) digits.replace("_", "") else digits).toBigInteger(base)
    // Ruby's unsigned machine-word parser rejects an embedded NUL. Its fallback for
    // overflow or an underscore in the significant digits reads a NUL-terminated string.
    if (
        nullIndex >= 0 && result.bitLength() <= ULong.SIZE_BITS && !underscoreAfterSignificantDigit
    ) {
        throw LiquidRenderException("invalid integer", line)
    }
    return if (negative == true) result.negate() else result
}
