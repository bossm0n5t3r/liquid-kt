package com.m0n5t3r.liquid.internal.runtime.filter

import com.m0n5t3r.liquid.LiquidDrop
import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.internal.runtime.LiquidRange
import com.m0n5t3r.liquid.internal.runtime.RUBY_ASCII_WHITESPACE
import com.m0n5t3r.liquid.internal.runtime.appendValue
import com.m0n5t3r.liquid.internal.runtime.atLine
import com.m0n5t3r.liquid.internal.runtime.drop.convertDrop
import com.m0n5t3r.liquid.internal.runtime.drop.liquidValue
import com.m0n5t3r.liquid.internal.runtime.inspectList
import java.math.BigDecimal
import java.math.BigInteger
import java.util.IdentityHashMap

/** Ruby's `Utils.to_s`: arrays and hashes use their inspect form, other values their output. */
internal fun liquidString(value: Any?, line: Int): String =
    when (val resolved = liquidValue(value, line)) {
        is String -> resolved
        // A drop renders through toLiquidString even when it also implements a collection.
        is LiquidDrop -> buildString { appendValue(resolved, line) }
        is List<*> -> inspectList(resolved, line)
        is Array<*> -> inspectList(resolved.asList(), line)
        else -> buildString { appendValue(resolved, line) }
    }

/** Ruby's `Utils.to_integer`: integers pass through, anything else must parse like `Integer()`. */
internal fun liquidInteger(value: Any?, line: Int): BigInteger =
    when (value) {
        is BigInteger -> value
        is Byte,
        is Short,
        is Int,
        is Long -> BigInteger.valueOf((value as Number).toLong())
        else ->
            parseRubyInteger(liquidString(value, line))
                ?: throw LiquidRenderException("invalid integer", line)
    }

// Accepts a sign, radix prefixes (0x, 0b, 0o, 0d, leading 0 for octal) and single underscores.
private fun parseRubyInteger(text: String): BigInteger? {
    var body = text.trim { it in RUBY_ASCII_WHITESPACE }
    val negative = body.startsWith('-')
    if (negative || body.startsWith('+')) body = body.substring(1)
    val (radix, digits) =
        when {
            body.length > 1 && body[0] == '0' && body[1] in "xX" -> 16 to body.substring(2)
            body.length > 1 && body[0] == '0' && body[1] in "bB" -> 2 to body.substring(2)
            body.length > 1 && body[0] == '0' && body[1] in "oO" -> 8 to body.substring(2)
            body.length > 1 && body[0] == '0' && body[1] in "dD" -> 10 to body.substring(2)
            body.length > 1 && body[0] == '0' -> 8 to body.substring(1)
            else -> 10 to body
        }
    if (digits.isEmpty() || digits.first() == '_' || digits.last() == '_' || "__" in digits) {
        return null
    }
    if (!digits.all { it == '_' || (it.code < 0x80 && Character.digit(it, radix) >= 0) }) {
        return null
    }
    val value = BigInteger(digits.replace("_", ""), radix)
    return if (negative) value.negate() else value
}

/**
 * Liquid's `InputIterator`: arrays are flattened, a hash is a single element, other enumerables are
 * iterated, and any other value is wrapped like Ruby's `Array()`.
 */
internal fun inputList(value: Any?, line: Int): List<Any?> {
    val elements =
        when (value) {
            null -> emptyList()
            is LiquidDrop -> if (value is Iterable<*>) value.toList() else listOf(value)
            is List<*>,
            is Array<*> -> flatten(value, line)
            is Map<*, *> -> listOf(value)
            is LiquidRange -> value.toList()
            is Iterable<*> -> value.toList()
            else -> listOf(value)
        }
    return elements.map { convertDrop(it, line, materialize = false) }
}

private fun flatten(array: Any, line: Int): List<Any?> {
    val result = mutableListOf<Any?>()
    val path = IdentityHashMap<Any?, Unit>()
    val visit =
        DeepRecursiveFunction<Any?, Unit> { value ->
            val children =
                when (value) {
                    is List<*> -> value.iterator()
                    is Array<*> -> value.iterator()
                    else -> {
                        result.add(value)
                        return@DeepRecursiveFunction
                    }
                }
            if (path.put(value, Unit) != null) {
                throw LiquidRenderException("tried to flatten recursive array", line)
            }
            for (child in children) callRecursive(child)
            path.remove(value)
        }
    visit(array)
    return result
}

/** Marks an item without Ruby's `[]`; filters that index such an item return nil. */
internal object NotIndexable

/** Whether Ruby's `item.respond_to?(:[])` holds for the item. */
internal fun isIndexable(item: Any?): Boolean =
    when (item) {
        is Map<*, *>,
        is LiquidDrop,
        is List<*>,
        is Array<*>,
        is String,
        is Byte,
        is Short,
        is Int,
        is Long,
        is BigInteger -> true
        else -> false
    }

/**
 * Ruby's `item[property]` as used by property-based filters. Indexing a string returns the property
 * when it occurs, and invalid index types raise Liquid's property error.
 */
internal fun indexProperty(item: Any?, property: Any?, line: Int): Any? {
    if (!isIndexable(item)) return NotIndexable
    return when (item) {
        is Map<*, *> -> item[property]
        is LiquidDrop -> atLine(line) { item[property] }
        is List<*> -> listIndex(item, property, line)
        is Array<*> -> listIndex(item.asList(), property, line)
        is String ->
            when (property) {
                is String -> if (item.contains(property)) property else null
                else -> {
                    val index = integerIndex(property) ?: throw propertyError(property, line)
                    val codePoints = item.codePoints().toArray()
                    val position = if (index < 0) codePoints.size + index else index
                    codePoints.getOrNull(position)?.let { String(Character.toChars(it)) }
                }
            }
        else -> {
            val index = integerIndex(property) ?: throw propertyError(property, line)
            val integer = liquidInteger(item, line)
            if (index < 0) 0 else if (integer.testBit(index)) 1 else 0
        }
    }
}

private fun listIndex(list: List<*>, property: Any?, line: Int): Any? {
    val index = integerIndex(property) ?: throw propertyError(property, line)
    return list.getOrNull(if (index < 0) list.size + index else index)
}

private fun integerIndex(value: Any?): Int? =
    when (value) {
        is BigInteger -> if (value.bitLength() < 32) value.toInt() else null
        is Byte,
        is Short,
        is Int -> (value as Number).toInt()
        is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
        is BigDecimal,
        is Double,
        is Float -> (value as Number).toInt()
        else -> null
    }

internal fun propertyError(property: Any?, line: Int): LiquidRenderException =
    LiquidRenderException("cannot select the property '${liquidString(property, line)}'", line)
