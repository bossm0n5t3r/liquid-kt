package com.m0n5t3r.boss.liquid.internal.runtime.filter

import com.m0n5t3r.boss.liquid.LiquidRenderException
import com.m0n5t3r.boss.liquid.internal.runtime.DecimalLiteralValue
import com.m0n5t3r.boss.liquid.internal.runtime.RUBY_STRIP_WHITESPACE
import com.m0n5t3r.boss.liquid.internal.runtime.number
import com.m0n5t3r.boss.liquid.internal.runtime.toBigDecimal
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

private const val DIVISION_BY_ZERO = "divided by 0"

internal object NumericFilters {
    fun plus(left: Number, right: Number): Number =
        if (left is BigInteger && right is BigInteger) left + right
        else left.toBigDecimal() + right.toBigDecimal()

    fun minus(left: Number, right: Number): Number =
        if (left is BigInteger && right is BigInteger) left - right
        else left.toBigDecimal() - right.toBigDecimal()

    fun times(left: Number, right: Number): Number =
        if (left is BigInteger && right is BigInteger) left.times(right)
        else left.toBigDecimal().times(right.toBigDecimal())

    fun dividedBy(input: Any?, operand: Any?, line: Int): Number {
        val left = number(input, line)
        val right = number(operand, line)
        if (left is BigInteger && right is BigInteger) {
            if (right.signum() == 0) {
                throw LiquidRenderException(DIVISION_BY_ZERO, line)
            }
            val (quotient, remainder) = left.divideAndRemainder(right)
            return if (remainder.signum() != 0 && left.signum() != right.signum()) {
                quotient - BigInteger.ONE
            } else {
                quotient
            }
        }

        val dividend = left.toBigDecimal()
        val divisor = right.toBigDecimal()
        if (divisor.signum() == 0) {
            val signedDivisor = if (isNegativeZero(operand, right)) -0.0 else 0.0
            return dividend.signum().toDouble() / signedDivisor
        }
        if (dividend.signum() == 0) {
            val negativeQuotient = isNegativeZero(input, left) != (divisor.signum() < 0)
            return if (negativeQuotient) -0.0 else 0.0
        }
        // Liquid exposes decimal division results as floating-point values.
        return dividend.divide(divisor, MathContext.DECIMAL128).toDouble()
    }

    private fun isNegativeZero(value: Any?, number: Number): Boolean =
        number is BigDecimal &&
            number.signum() == 0 &&
            when (value) {
                is DecimalLiteralValue -> value.negativeZero
                is Double -> value.toRawBits() == Long.MIN_VALUE
                is Float -> value.toRawBits() == Int.MIN_VALUE
                is String -> value.trimStart { it in RUBY_STRIP_WHITESPACE }.startsWith('-')
                else -> false
            }

    fun modulo(left: Number, right: Number, line: Int): Number {
        if (left is BigInteger && right is BigInteger) {
            if (right.signum() == 0) {
                throw LiquidRenderException(DIVISION_BY_ZERO, line)
            }

            val remainder = left.remainder(right)
            return if (remainder.signum() != 0 && remainder.signum() != right.signum()) {
                remainder + right
            } else {
                remainder
            }
        }

        val dividend = left.toBigDecimal()
        val divisor = right.toBigDecimal()

        if (divisor.signum() == 0) {
            throw LiquidRenderException(DIVISION_BY_ZERO, line)
        }

        val remainder = dividend.remainder(divisor)
        return if (remainder.signum() != 0 && remainder.signum() != divisor.signum()) {
            remainder + divisor
        } else {
            remainder
        }
    }

    fun abs(value: Number): Number =
        if (value is BigInteger) value.abs() else value.toBigDecimal().abs()

    /** Ruby rounds half away from zero; an integer result is kept when `places` is zero. */
    fun round(value: Any?, places: Any?, line: Int): Number {
        val input = number(value, line)
        val digits = number(places, line).toBigDecimal().toInt()
        val placesIsZero = places is Number && number(places, line).toBigDecimal().signum() == 0
        if (input is BigInteger) {
            if (digits >= 0) return input
            return BigDecimal(input).setScale(digits, RoundingMode.HALF_UP).toBigIntegerExact()
        }
        val rounded = input.toBigDecimal().setScale(digits, RoundingMode.HALF_UP)
        return if (placesIsZero) rounded.toBigInteger() else rounded
    }

    fun ceil(value: Any?, line: Int): BigInteger =
        number(value, line).toBigDecimal().setScale(0, RoundingMode.CEILING).toBigInteger()

    fun floor(value: Any?, line: Int): BigInteger =
        number(value, line).toBigDecimal().setScale(0, RoundingMode.FLOOR).toBigInteger()

    fun atLeast(value: Any?, minimum: Any?, line: Int): Number {
        val bound = number(minimum, line)
        val input = number(value, line)
        return if (bound.toBigDecimal() > input.toBigDecimal()) bound else input
    }

    fun atMost(value: Any?, maximum: Any?, line: Int): Number {
        val bound = number(maximum, line)
        val input = number(value, line)
        return if (bound.toBigDecimal() < input.toBigDecimal()) bound else input
    }
}
