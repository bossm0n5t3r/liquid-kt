package com.m0n5t3r.boss.liquid.internal.runtime.drop

import com.m0n5t3r.boss.liquid.LiquidDrop
import com.m0n5t3r.boss.liquid.LiquidRenderException
import com.m0n5t3r.boss.liquid.internal.runtime.atLine
import java.util.IdentityHashMap

internal fun liquidValue(value: Any?, line: Int): Any? =
    convertDrop(value, line, materialize = true)

internal fun convertDrop(value: Any?, line: Int, materialize: Boolean): Any? {
    var current = value
    var seen: IdentityHashMap<LiquidDrop, Boolean>? = null
    while (current is LiquidDrop) {
        val drop = current
        val converted = atLine(line) { drop.toLiquid() }
        val next =
            if (converted === drop && materialize) atLine(line) { drop.toLiquidValue() }
            else converted
        if (next === drop) return drop
        if (next is LiquidDrop) {
            val visited = seen ?: IdentityHashMap<LiquidDrop, Boolean>().also { seen = it }
            visited[drop] = true
            if (visited.containsKey(next))
                throw LiquidRenderException("Cyclic Drop conversion", line)
        }
        current = next
    }
    return current
}
