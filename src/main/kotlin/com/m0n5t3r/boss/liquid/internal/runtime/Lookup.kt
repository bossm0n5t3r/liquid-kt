package com.m0n5t3r.boss.liquid.internal.runtime

import com.m0n5t3r.boss.liquid.LiquidDrop
import java.math.BigInteger

/**
 * Mirrors Liquid::VariableLookup: a key the value has wins; otherwise a [command] (a `.name` step,
 * not `["name"]`) may call `size`, `first`, or `last` where Ruby's value responds to it.
 */
internal fun lookup(target: Any?, rawKey: Any?, line: Int, command: Boolean = false): Any? {
    val key = (rawKey as? DecimalLiteralValue)?.decimal ?: rawKey
    return when (target) {
        is LiquidDrop -> atLine(line) { target[key] }
        is Map<*, *> ->
            when {
                target.containsKey(key) -> target[key]
                !command -> null
                key == "size" -> target.size
                // Hash#first is the first [key, value] pair; a hash has no `last`.
                key == "first" -> target.entries.firstOrNull()?.let { listOf(it.key, it.value) }
                else -> null
            }
        is List<*> -> listProperty(target, key, command)
        is Array<*> -> listProperty(target.asList(), key, command)
        is String -> if (command) stringProperty(target, key) else null
        is LiquidRange ->
            if (!command) null
            else
                when (key) {
                    "first" -> target.start
                    "last" -> target.end
                    "size" -> target.length
                    else -> null
                }
        is Byte,
        is Short,
        is Int,
        is Long,
        is BigInteger -> if (command && key == "size") integerSize(number(target, line)) else null
        else -> null
    }
}

// Liquid returns the first or last character like ActiveSupport, "" for an empty string.
private fun stringProperty(value: String, key: Any?): Any? =
    when (key) {
        "size" -> value.codePointCount(0, value.length)
        "first" -> if (value.isEmpty()) "" else value.substring(0, value.offsetByCodePoints(0, 1))
        "last" ->
            if (value.isEmpty()) "" else value.substring(value.offsetByCodePoints(value.length, -1))
        else -> null
    }

// Integer#size: 8 bytes for a fixnum, otherwise the bytes of the magnitude.
private fun integerSize(value: Number): Int {
    val integer = value as BigInteger
    if (integer.bitLength() <= 62) return 8
    return (integer.abs().bitLength() + 7) / 8
}

private fun listProperty(value: List<*>, key: Any?, command: Boolean): Any? =
    when (key) {
        "size" -> if (command) value.size else null
        "first" -> if (command) value.firstOrNull() else null
        "last" -> if (command) value.lastOrNull() else null
        is Number -> {
            val integer = number(key, 0)
            if (integer !is BigInteger || integer.bitLength() > 31) null
            else {
                val index = integer.toInt()
                value.getOrNull(if (index < 0) value.size + index else index)
            }
        }
        else -> null
    }
