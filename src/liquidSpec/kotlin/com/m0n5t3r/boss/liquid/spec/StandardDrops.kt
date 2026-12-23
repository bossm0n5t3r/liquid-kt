package com.m0n5t3r.boss.liquid.spec

import com.m0n5t3r.boss.liquid.LiquidDrop
import com.m0n5t3r.boss.liquid.LiquidRenderException
import java.math.BigInteger

internal object StandardDrops {
    fun create(name: String, params: Map<String, Any?>): LiquidDrop =
        when (name) {
            "BooleanDrop" -> BooleanDrop(params)
            "NumberDrop" -> NumberDrop(params)
            "StringDrop" -> StringDrop(params)
            "MethodDrop" -> MethodDrop()
            "IndexDrop" -> IndexDrop()
            "SequenceDrop" -> SequenceDrop()
            "NilDrop" -> NilDrop()
            "OpaqueDrop" -> OpaqueDrop()
            "ErrorDrop" -> ErrorDrop()
            "NestedDrop" -> NestedDrop(params["value"].toBigIntegerOrDefault(BigInteger.valueOf(3)))
            else -> throw IllegalArgumentException("unknown drop type '$name'")
        }
}

private class BooleanDrop(params: Map<String, Any?>) : LiquidDrop {
    private val value = params["value"] as? Boolean ?: false

    override fun toLiquidValue(): Any = value

    override fun toLiquidString(): String = value.toString()
}

private class NumberDrop(params: Map<String, Any?>) : LiquidDrop {
    private val value = params["value"].toBigIntegerOrZero()

    override fun toLiquidValue(): Any = value

    override fun toLiquidString(): String = value.toString()
}

private class StringDrop(params: Map<String, Any?>) : LiquidDrop {
    private val value = params["value"] as? String

    override fun toLiquidValue(): Any? = value

    override fun toLiquidString(): String = value.orEmpty()
}

private val METHOD_PATTERN = Regex("^(echo|square|double)_(\\d+)$")

private class MethodDrop : LiquidDrop {

    override fun get(key: Any?): Any? {
        val name = key?.toString() ?: return null
        val match = METHOD_PATTERN.matchEntire(name) ?: return null
        val op = match.groupValues[1]
        val n = match.groupValues[2].toBigInteger()
        val result =
            when (op) {
                "echo" -> n
                "square" -> n * n
                "double" -> n + n
                else -> return null
            }
        return result.toString()
    }
}

private val INDEX_WORDS = listOf("zero", "one", "two", "three", "four", "five")

private class IndexDrop : LiquidDrop {
    override fun get(key: Any?): Any {
        if (key is String) return key
        val index =
            when (key) {
                is BigInteger -> if (key.bitLength() <= 31) key.toInt() else return "unknown"
                is Byte,
                is Short,
                is Int -> (key as Number).toInt()
                is Long ->
                    if (key in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) key.toInt()
                    else return "unknown"
                else -> return "unknown"
            }
        val adjusted = if (index < 0) INDEX_WORDS.size + index else index
        return INDEX_WORDS.getOrNull(adjusted) ?: "unknown"
    }
}

private val SEQUENCE = listOf("first", "second", "third")

private class SequenceDrop : LiquidDrop, Iterable<Any?> {

    override fun get(key: Any?): Any? =
        when (key) {
            "size" -> SEQUENCE.size
            "first" -> SEQUENCE.first()
            "last" -> SEQUENCE.last()

            else -> null
        }

    override fun iterator(): Iterator<Any?> = SEQUENCE.iterator()
}

private class NilDrop : LiquidDrop {
    override fun toLiquid(): Any? = null
}

private class OpaqueDrop : LiquidDrop {
    override fun toLiquidString(): String = "opaque"
}

private class ErrorDrop : LiquidDrop {
    override fun get(key: Any?): Any? {
        throw LiquidRenderException("ErrorDrop: access triggered an error", 0)
    }
}

private class NestedDrop(private val value: BigInteger) : LiquidDrop {

    override fun toLiquidValue(): Any = value

    override fun toLiquidString(): String = value.toString()

    override fun get(key: Any?): Any? =
        when (key) {
            "nested" -> this
            "square" -> NestedDrop(value * value)
            else -> null
        }
}

private fun Any?.toBigIntegerOrZero(): BigInteger = toBigIntegerOrDefault(BigInteger.ZERO)

private fun Any?.toBigIntegerOrDefault(default: BigInteger): BigInteger =
    when (this) {
        null,
        false -> default
        is BigInteger -> this
        is Long -> BigInteger.valueOf(this)
        is Int -> BigInteger.valueOf(this.toLong())
        else -> throw IllegalArgumentException("drop value must be an integer")
    }
