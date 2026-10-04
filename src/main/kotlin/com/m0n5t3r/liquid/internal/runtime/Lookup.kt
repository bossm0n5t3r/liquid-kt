package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.LiquidDrop
import java.math.BigInteger

internal fun lookup(target: Any?, key: Any?, line: Int): Any? =
    when (target) {
        is LiquidDrop -> atLine(line) { target[key] }
        is Map<*, *> ->
            if (target.containsKey(key)) target[key] else if (key == "size") target.size else null
        is List<*> -> listProperty(target, key)
        is Array<*> -> listProperty(target.asList(), key)
        is String -> if (key == "size") target.length else null
        else -> null
    }

private fun listProperty(value: List<*>, key: Any?): Any? =
    when (key) {
        "size" -> value.size
        "first" -> value.firstOrNull()
        "last" -> value.lastOrNull()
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
