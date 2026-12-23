package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.LiquidException
import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.internal.runtime.drop.SelfDrop
import com.m0n5t3r.liquid.internal.syntax.CycleNode
import com.m0n5t3r.liquid.internal.syntax.InterruptNode
import java.math.BigInteger
import java.time.Clock

/**
 * One variable scope of a render. `render` runs its partial in an [isolatedSubcontext], which
 * shares the environment, clock, partials, resource scores and inline errors. `include` reuses its
 * caller's context.
 */
internal class RenderContext(
    private val environment: Map<String, Any?>,
    val clock: Clock = Clock.systemDefaultZone(),
    val partials: PartialCache = PartialCache(null),
    private var depth: Int = 0,
    val includeDisabled: Boolean = false,
    /** Scores the render against its resource limits; null when it has none. */
    val resources: ResourceTracker? = null,
    val errors: MutableList<LiquidException>? = null,
    val lineNumbers: Boolean = true,
) {
    var templateName: String? = null

    // Liquid's `registers[:ifchanged]`. An isolated context reads only the registers given to
    // the render, which never hold it, so each one starts without a last output.
    private var ifChanged: String? = null

    /** The last output of an `ifchanged` block. */
    fun lastIfChanged(): String? = ifChanged

    fun saveIfChanged(output: String) {
        ifChanged = output
    }

    private val scopes = mutableListOf<Map<String, Any?>>()
    private val loopOffsets = mutableMapOf<String, BigInteger>()
    private val assignments = mutableMapOf<String, Any?>()
    private val counters = mutableMapOf<String, BigInteger>()
    private val cycles = mutableMapOf<Any?, Int>()
    private val cycleKeys = mutableMapOf<CycleNode, Any>()

    // Counters live in Liquid's first environment, which starts empty: the render environment is
    // its static environment, so a counter never starts from a variable of the same name.
    fun counter(name: String): BigInteger? = counters[name]

    /** Enters an included partial; Liquid limits partials to [MAX_DEPTH] levels. */
    fun enterPartial(line: Int) {
        if (depth >= MAX_DEPTH) throw LiquidRenderException("Nesting too deep", line)
        depth++
    }

    fun exitPartial() {
        depth--
    }

    fun isolatedSubcontext(line: Int): RenderContext {
        if (depth >= MAX_DEPTH) throw LiquidRenderException("Nesting too deep", line)
        return RenderContext(
            environment,
            clock,
            partials,
            depth + 1,
            includeDisabled = true,
            resources = resources,
            errors = errors,
            lineNumbers = lineNumbers,
        )
    }

    fun saveCounter(name: String, value: BigInteger) {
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

    /** Whether [name] is set anywhere, even to nil, like Liquid's `variable_defined?`. */
    fun isDefined(name: String): Boolean =
        scopes.any { it.containsKey(name) } ||
            assignments.containsKey(name) ||
            counters.containsKey(name) ||
            environment.containsKey(name)

    private var selfDrop: SelfDrop? = null

    /**
     * A variable as templates see it: like [get], except that `self` falls back to a [SelfDrop]
     * when no local variable is named `self` and nothing else gives it a value.
     */
    fun variable(name: String): Any? {
        val value = get(name)
        if (value != null || name != SELF) return value
        if (scopes.any { it.containsKey(name) } || assignments.containsKey(name)) return null
        return selfDrop ?: SelfDrop(this).also { selfDrop = it }
    }

    fun push(scope: Map<String, Any?>) {
        scopes.add(scope)
    }

    fun pop() {
        scopes.removeAt(scopes.lastIndex)
    }

    private companion object {
        // Liquid::Block::MAX_DEPTH
        const val MAX_DEPTH = 100
        const val SELF = "self"
    }
}
