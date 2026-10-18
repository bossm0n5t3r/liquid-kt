package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.internal.syntax.CycleNode
import com.m0n5t3r.liquid.internal.syntax.InterruptNode
import java.math.BigInteger

internal class RenderContext(private val environment: Map<String, Any?>) {
    private val scopes = mutableListOf<Map<String, Any?>>()
    private val loopOffsets = mutableMapOf<String, BigInteger>()
    private val assignments = mutableMapOf<String, Any?>()
    private val counters = mutableMapOf<String, Any?>()
    private val cycles = mutableMapOf<Any?, Int>()
    private val cycleKeys = mutableMapOf<CycleNode, Any>()

    fun counter(name: String): Any? =
        if (counters.containsKey(name)) counters[name] else environment[name]

    fun saveCounter(name: String, value: Number) {
        counters[name] = value
    }

    fun cycleKey(node: CycleNode): Any? = cycleKeys[node]

    fun saveCycleKey(node: CycleNode, key: Any) {
        cycleKeys[node] = key
    }

    fun cycleIndex(key: Any?): Int = cycles[key] ?: 0

    fun saveCycleIndex(key: Any?, index: Int) {
        cycles[key] = index
    }

    // Case can execute several matching bodies with interrupts still pending.
    // Allocate the stack only when a template actually interrupts.
    private var interrupts: ArrayDeque<InterruptNode>? = null

    fun pushInterrupt(interrupt: InterruptNode) {
        val stack = interrupts ?: ArrayDeque<InterruptNode>().also { interrupts = it }
        stack.addLast(interrupt)
    }

    fun hasInterrupt(): Boolean = interrupts?.isNotEmpty() == true

    fun popInterrupt(): InterruptNode? = interrupts?.removeLastOrNull()

    fun loopOffset(key: String): BigInteger = loopOffsets[key] ?: BigInteger.ZERO

    fun saveLoopOffset(key: String, offset: BigInteger) {
        loopOffsets[key] = offset
    }

    fun assign(name: String, value: Any?) {
        assignments[name] = value
    }

    fun get(name: String): Any? {
        for (index in scopes.indices.reversed()) {
            val scope = scopes[index]
            if (scope.containsKey(name)) return scope[name]
        }
        if (assignments.containsKey(name)) return assignments[name]
        if (counters.containsKey(name)) return counters[name]
        return environment[name]
    }

    fun push(scope: Map<String, Any?>) {
        scopes.add(scope)
    }

    fun pop() {
        scopes.removeAt(scopes.lastIndex)
    }
}
