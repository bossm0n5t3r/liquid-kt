package com.m0n5t3r.boss.liquid.internal.runtime.filter

import com.m0n5t3r.boss.liquid.LiquidRenderException
import com.m0n5t3r.boss.liquid.internal.runtime.LiquidRange
import com.m0n5t3r.boss.liquid.internal.runtime.compareCodePoints
import com.m0n5t3r.boss.liquid.internal.runtime.drop.liquidValue
import com.m0n5t3r.boss.liquid.internal.runtime.isTruthy
import com.m0n5t3r.boss.liquid.internal.runtime.liquidEquals
import com.m0n5t3r.boss.liquid.internal.runtime.number
import com.m0n5t3r.boss.liquid.internal.runtime.toBigDecimal
import java.math.BigDecimal
import java.math.BigInteger

internal object CollectionFilters {
    /** Ruby's `size`: integers report their byte width, values without `size` report 0. */
    fun size(value: Any?): Any =
        when (value) {
            is String -> value.codePointCount(0, value.length)
            is Collection<*> -> value.size
            is Map<*, *> -> value.size
            is Array<*> -> value.size
            is LiquidRange -> value.length
            is Byte,
            is Short,
            is Int,
            is Long -> 8
            is BigInteger -> integerByteSize(value)
            else -> 0
        }

    // Fixnums occupy one 8-byte word; larger integers report their magnitude's byte length.
    private fun integerByteSize(value: BigInteger): Int =
        if (value.bitLength() < 63) 8 else (value.abs().bitLength() + 7) / 8

    fun join(value: Any?, glue: Any?, line: Int): String {
        val separator = liquidString(glue, line)
        return inputList(value, line).joinToString(separator) { liquidString(it, line) }
    }

    fun first(value: Any?): Any? =
        when (value) {
            is String -> value.codePoints().findFirst().orElse(-1).let(::characterOrEmpty)
            is List<*> -> value.firstOrNull()
            is Array<*> -> value.firstOrNull()
            is Map<*, *> -> value.entries.firstOrNull()?.let { listOf(it.key, it.value) }
            is LiquidRange -> value.start
            else -> null
        }

    fun last(value: Any?): Any? =
        when (value) {
            is String ->
                if (value.isEmpty()) "" else characterOrEmpty(value.codePointBefore(value.length))
            is List<*> -> value.lastOrNull()
            is Array<*> -> value.lastOrNull()
            is LiquidRange -> value.end
            else -> null
        }

    private fun characterOrEmpty(codePoint: Int): String =
        if (codePoint < 0) "" else String(Character.toChars(codePoint))

    fun reverse(value: Any?, line: Int): List<Any?> = inputList(value, line).reversed()

    fun concat(value: Any?, other: Any?, line: Int): List<Any?> {
        val addition =
            when (other) {
                is List<*> -> other
                is Array<*> -> other.asList()
                else ->
                    throw LiquidRenderException("concat filter requires an array argument", line)
            }
        return inputList(value, line) + addition
    }

    fun compact(value: Any?, property: Any?, hasProperty: Boolean, line: Int): List<Any?>? {
        val items = inputList(value, line)
        if (!hasProperty) return items.filterNotNull()
        val result = mutableListOf<Any?>()
        for (item in items) {
            val selected = indexProperty(item, property, line)
            if (selected === NotIndexable) return null
            if (selected != null) result.add(item)
        }
        return result
    }

    fun uniq(value: Any?, property: Any?, hasProperty: Boolean, line: Int): List<Any?>? {
        val items = inputList(value, line)
        if (!hasProperty) return items.distinctBy { uniqueKey(liquidValue(it, line)) }
        if (items.isEmpty()) return emptyList()
        val keys = mutableSetOf<Any?>()
        val result = mutableListOf<Any?>()
        for (item in items) {
            val key = indexProperty(liquidValue(item, line), property, line)
            if (key === NotIndexable) return null
            if (keys.add(uniqueKey(key))) result.add(item)
        }
        return result
    }

    // Ruby's `eql?`: integers of any width are equal, but an integer never equals a float.
    private fun uniqueKey(value: Any?): Any? =
        when (value) {
            is Byte,
            is Short,
            is Int,
            is Long -> BigInteger.valueOf((value as Number).toLong())
            is Double,
            is Float -> DecimalKey(BigDecimal(value.toString()).stripTrailingZeros())
            is BigDecimal -> DecimalKey(value.stripTrailingZeros())
            is List<*> -> value.map(::uniqueKey)
            is Array<*> -> value.map(::uniqueKey)
            is Map<*, *> -> value.entries.associate { uniqueKey(it.key) to uniqueKey(it.value) }
            else -> value
        }

    private data class DecimalKey(val value: BigDecimal)

    fun map(value: Any?, property: Any?, line: Int): List<Any?> =
        inputList(value, line).map { item ->
            if (property == "to_liquid") item
            else indexProperty(item, property, line).takeUnless { it === NotIndexable }
        }

    // where, reject, has, find, and find_index mirror Liquid's filter_array: an item without `[]`
    // reached while scanning makes the result nil.
    fun where(
        value: Any?,
        property: Any?,
        target: Any?,
        hasTarget: Boolean,
        line: Int,
    ): List<Any?>? = selectByProperty(value, property, target, hasTarget, line, keep = true)

    fun reject(
        value: Any?,
        property: Any?,
        target: Any?,
        hasTarget: Boolean,
        line: Int,
    ): List<Any?>? = selectByProperty(value, property, target, hasTarget, line, keep = false)

    fun has(value: Any?, property: Any?, target: Any?, hasTarget: Boolean, line: Int): Boolean? {
        for (item in inputList(value, line)) {
            if (matches(item, property, target, hasTarget, line) ?: return null) return true
        }
        return false
    }

    fun find(value: Any?, property: Any?, target: Any?, hasTarget: Boolean, line: Int): Any? {
        for (item in inputList(value, line)) {
            if (matches(item, property, target, hasTarget, line) ?: return null) return item
        }
        return null
    }

    fun findIndex(
        value: Any?,
        property: Any?,
        target: Any?,
        hasTarget: Boolean,
        line: Int,
    ): Int? {
        for ((index, item) in inputList(value, line).withIndex()) {
            if (matches(item, property, target, hasTarget, line) ?: return null) return index
        }
        return null
    }

    private fun selectByProperty(
        value: Any?,
        property: Any?,
        target: Any?,
        hasTarget: Boolean,
        line: Int,
        keep: Boolean,
    ): List<Any?>? {
        val result = mutableListOf<Any?>()
        for (item in inputList(value, line)) {
            val matched = matches(item, property, target, hasTarget, line) ?: return null
            if (matched == keep) result.add(item)
        }
        return result
    }

    // Without a target (or with a nil one) the property must be truthy. Null means no `[]`.
    private fun matches(
        item: Any?,
        property: Any?,
        target: Any?,
        hasTarget: Boolean,
        line: Int,
    ): Boolean? {
        val selected = indexProperty(item, property, line)
        if (selected === NotIndexable) return null
        return if (hasTarget && target != null) liquidEquals(selected, target)
        else isTruthy(selected)
    }

    fun sort(value: Any?, property: Any?, hasProperty: Boolean, line: Int): List<Any?>? =
        sortBy(value, property, hasProperty, line) { a, b -> compareForSort(a, b, line) }

    fun sortNatural(value: Any?, property: Any?, hasProperty: Boolean, line: Int): List<Any?>? =
        sortBy(value, property, hasProperty, line) { a, b -> compareNatural(a, b, line) }

    private fun sortBy(
        value: Any?,
        property: Any?,
        hasProperty: Boolean,
        line: Int,
        comparator: (Any?, Any?) -> Int,
    ): List<Any?>? {
        val items = inputList(value, line)
        if (items.isEmpty()) return emptyList()
        if (!hasProperty || property == null) return items.sortedWith(comparator)
        if (!items.all(::isIndexable)) return null
        return items
            .map { it to indexProperty(it, property, line) }
            .sortedWith { a, b -> comparator(a.second, b.second) }
            .map { it.first }
    }

    // Ruby's `<=>` with nil sorted last; values that cannot be ordered are an error.
    private fun compareForSort(left: Any?, right: Any?, line: Int): Int =
        compareValues(liquidValue(left, line), liquidValue(right, line), line)
            ?: when {
                left == null -> 1
                right == null -> -1
                else ->
                    throw LiquidRenderException("cannot sort values of incompatible types", line)
            }

    private fun compareValues(left: Any?, right: Any?, line: Int): Int? =
        when (left) {
            null if right == null -> 0
            is Number if right is Number ->
                number(left, line).toBigDecimal().compareTo(number(right, line).toBigDecimal())
            is String if right is String -> compareCodePoints(left, right)
            is List<*> if right is List<*> -> compareLists(left, right, line)
            is Boolean if right is Boolean -> if (left == right) 0 else null
            else -> null
        }

    private fun compareLists(left: List<*>, right: List<*>, line: Int): Int? {
        for (index in 0 until minOf(left.size, right.size)) {
            val result = compareValues(left[index], right[index], line) ?: return null
            if (result != 0) return result
        }
        return left.size.compareTo(right.size)
    }

    // Ruby's `casecmp` folds only ASCII letters; nil sorts last.
    private fun compareNatural(left: Any?, right: Any?, line: Int): Int =
        when {
            left == null && right == null -> 0
            left == null -> 1
            right == null -> -1
            else ->
                compareCodePoints(
                    asciiLowercase(liquidString(left, line)),
                    asciiLowercase(liquidString(right, line)),
                )
        }

    private fun asciiLowercase(text: String): String =
        buildString(text.length) { for (c in text) append(if (c in 'A'..'Z') c + 32 else c) }

    /** Liquid's `sum`: properties are read like `map`, then summed with Ruby's `to_number`. */
    fun sum(value: Any?, property: Any?, line: Int): Any {
        val items = inputList(value, line)
        if (items.isEmpty()) return 0
        val values =
            if (property == null) items
            else
                items.map { item ->
                    indexProperty(item, property, line).let { if (it === NotIndexable) 0 else it }
                }
        var decimal = false
        var total = BigDecimal.ZERO
        for (item in inputList(values, line)) {
            val number = number(item, line)
            if (number is BigDecimal) decimal = true
            total += number.toBigDecimal()
        }
        // Liquid returns a Float when any addend was a decimal.
        return if (decimal) total.toDouble() else total.toBigIntegerExact()
    }

    /** Ruby's `default`: falsy or empty input yields the fallback unless `allow_false` is set. */
    fun default(value: Any?, fallback: Any?, options: Any?): Any? {
        val allowFalse = options is Map<*, *> && isTruthy(options["allow_false"])
        val missing = if (allowFalse) value == null else !isTruthy(value)
        val empty =
            when (value) {
                is String -> value.isEmpty()
                is Collection<*> -> value.isEmpty()
                is Map<*, *> -> value.isEmpty()
                is Array<*> -> value.isEmpty()
                else -> false
            }
        return if (missing || empty) fallback else value
    }
}
