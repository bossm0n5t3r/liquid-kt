package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.internal.syntax.InterruptNode
import java.math.BigInteger

internal class RenderContext(private val environment: Map<String, Any?>) {
    private val scopes = mutableListOf<Map<String, Any?>>()
    private val loopOffsets = mutableMapOf<String, BigInteger>()
    private val assignments = mutableMapOf<String, Any?>()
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
        return environment[name]
    }

    fun push(scope: Map<String, Any?>) {
        scopes.add(scope)
    }

    fun pop() {
        scopes.removeAt(scopes.lastIndex)
    }
}
