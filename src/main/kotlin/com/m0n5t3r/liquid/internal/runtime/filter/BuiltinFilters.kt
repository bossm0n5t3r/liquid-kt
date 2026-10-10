package com.m0n5t3r.liquid.internal.runtime.filter

import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.internal.runtime.appendValue
import com.m0n5t3r.liquid.internal.runtime.toBigDecimal
import java.math.BigInteger
import java.math.MathContext

internal object BuiltinFilters {
    fun upcase(value: Any?, line: Int): String {
        val text = value as? String ?: buildString { appendValue(value, line) }
        return text.uppercase()
    }

    fun downcase(value: Any?, line: Int): String {
        val text = value as? String ?: buildString { appendValue(value, line) }
        return text.lowercase()
    }

    fun capitalize(value: Any?, line: Int): String {
        val text = value as? String ?: buildString { appendValue(value, line) }
        return text.lowercase().replaceFirstChar { it.titlecase() }
    }

    fun plus(left: Number, right: Number): Number =
        if (left is BigInteger && right is BigInteger) left + right
        else left.toBigDecimal() + right.toBigDecimal()

    fun minus(left: Number, right: Number): Number =
        if (left is BigInteger && right is BigInteger) left - right
        else left.toBigDecimal() - right.toBigDecimal()

    fun times(left: Number, right: Number): Number =
        if (left is BigInteger && right is BigInteger) left.times(right)
        else left.toBigDecimal().times(right.toBigDecimal())

    fun dividedBy(left: Number, right: Number, line: Int): Number {
        if (left is BigInteger && right is BigInteger) {
            if (right.signum() == 0) {
                throw LiquidRenderException("divided by 0", line)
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
            throw LiquidRenderException("divided by 0", line)
        }
        // Liquid exposes decimal division results as floating-point values.
        return dividend.divide(divisor, MathContext.DECIMAL128).toDouble()
    }

    fun modulo(left: Number, right: Number, line: Int): Number {
        if (left is BigInteger && right is BigInteger) {
            if (right.signum() == 0) {
                throw LiquidRenderException("divided by 0", line)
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
            throw LiquidRenderException("divided by 0", line)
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
}
