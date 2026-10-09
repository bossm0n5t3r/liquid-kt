package com.m0n5t3r.liquid.internal.runtime.filter

import com.m0n5t3r.liquid.internal.runtime.appendValue
import com.m0n5t3r.liquid.internal.runtime.toBigDecimal
import java.math.BigInteger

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
}
