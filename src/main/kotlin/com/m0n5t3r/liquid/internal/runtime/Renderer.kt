package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.LiquidDrop
import com.m0n5t3r.liquid.LiquidRenderException
import com.m0n5t3r.liquid.internal.runtime.drop.ForLoopDrop
import com.m0n5t3r.liquid.internal.runtime.drop.convertDrop
import com.m0n5t3r.liquid.internal.runtime.drop.liquidValue
import com.m0n5t3r.liquid.internal.syntax.AssignNode
import com.m0n5t3r.liquid.internal.syntax.CaptureNode
import com.m0n5t3r.liquid.internal.syntax.CaseNode
import com.m0n5t3r.liquid.internal.syntax.CounterNode
import com.m0n5t3r.liquid.internal.syntax.CycleNode
import com.m0n5t3r.liquid.internal.syntax.ExpressionNode
import com.m0n5t3r.liquid.internal.syntax.ForNode
import com.m0n5t3r.liquid.internal.syntax.IfNode
import com.m0n5t3r.liquid.internal.syntax.InterruptNode
import com.m0n5t3r.liquid.internal.syntax.Node
import com.m0n5t3r.liquid.internal.syntax.OutputNode
import com.m0n5t3r.liquid.internal.syntax.RootNode
import com.m0n5t3r.liquid.internal.syntax.TextNode
import com.m0n5t3r.liquid.internal.syntax.Variable
import java.math.BigDecimal
import java.math.BigInteger
import java.util.IdentityHashMap

internal fun render(root: RootNode, environment: Map<String, Any?>): String = buildString {
    renderNodes(root.children, RenderContext(environment))
}

private fun StringBuilder.renderNodes(nodes: List<Node>, context: RenderContext) {
    for (node in nodes) {
        when (node) {
            is InterruptNode -> context.pushInterrupt(node)
            is TextNode -> {
                append(node.text)
                continue
            }
            is OutputNode ->
                appendValue(atLine(node.line) { evaluate(node.expression, context) }, node.line)
            is IfNode -> {
                val value =
                    atLine(node.line) { liquidValue(evaluate(node.condition, context), node.line) }
                renderNodes(
                    if (isTruthy(value)) node.children else node.elseChildren,
                    context,
                )
            }
            is CaseNode -> renderCase(node, context)
            is ForNode -> renderLoop(node, context)
            is CycleNode -> renderCycle(node, context)
            is CounterNode -> renderCounter(node, context)
            is AssignNode -> {
                val value =
                    atLine(node.line) {
                        convertDrop(
                            evaluate(node.expression, context),
                            node.line,
                            materialize = false,
                        )
                    }
                context.assign(node.name, value)
            }
            is CaptureNode -> {
                val captured = buildString { renderNodes(node.children, context) }
                context.assign(node.name, captured)
            }
        }
        if (context.hasInterrupt()) return
    }
}

private fun StringBuilder.renderCounter(node: CounterNode, context: RenderContext) {
    atLine(node.line) {
        val raw = context.counter(node.name)
        val value =
            when (raw) {
                null,
                false -> BigInteger.ZERO
                is Byte,
                is Short,
                is Int,
                is Long,
                is BigInteger,
                is Float,
                is Double,
                is BigDecimal -> number(raw as Number, node.line)
                else ->
                    throw LiquidRenderException("Counter '${node.name}' must be numeric", node.line)
            }
        val next =
            when (value) {
                is BigInteger ->
                    if (node.decrement) value - BigInteger.ONE else value + BigInteger.ONE
                is BigDecimal ->
                    if (node.decrement) value - BigDecimal.ONE else value + BigDecimal.ONE
                else -> error("Numeric conversion must return BigInteger or BigDecimal")
            }
        context.saveCounter(node.name, next)
        appendValue(if (node.decrement) next else value, node.line)
    }
}

private fun StringBuilder.renderCycle(node: CycleNode, context: RenderContext) {
    atLine(node.line) {
        val key =
            if (node.group != null) {
                cycleGroupKey(
                    convertDrop(evaluate(node.group, context), node.line, materialize = false),
                    node.line,
                )
            } else
                context.cycleKey(node)
                    ?: run {
                        val implicitKey =
                            if (node.values.any { it is Variable }) node
                            else if (node.dynamicRanges.isNotEmpty()) {
                                CycleRangeGroup(
                                    node.values.mapIndexed { index, value ->
                                        node.dynamicRanges[index]?.let { CycleRangeExpression(it) }
                                            ?: inspectList(
                                                listOf(evaluate(value, context)),
                                                node.line,
                                            )
                                    }
                                )
                            } else inspectList(node.values.map { evaluate(it, context) }, node.line)
                        context.saveCycleKey(node, implicitKey)
                        implicitKey
                    }
        val index = context.cycleIndex(key)
        val value = node.values.getOrNull(index)?.let { evaluate(it, context) }
        appendValue(value, node.line)
        context.saveCycleIndex(key, if (index >= node.values.lastIndex) 0 else index + 1)
    }
}

// Dynamic ranges share by parsed expression identity, not by evaluated boundaries.
private data class CycleRangeExpression(val source: String)

private data class CycleRangeGroup(val parts: List<Any>)

private fun cycleGroupKey(
    group: Any?,
    line: Int,
    path: IdentityHashMap<Any, Unit>? = null,
): Any? =
    when (group) {
        is Byte,
        is Short,
        is Int,
        is Long,
        is BigInteger -> number(group as Number, line)
        is Float,
        is Double,
        is BigDecimal -> number(group as Number, line).toBigDecimal().stripTrailingZeros()
        is List<*>,
        is Array<*>,
        is Map<*, *> -> {
            val ancestors = path ?: IdentityHashMap()
            if (ancestors.put(group, Unit) != null) {
                throw LiquidRenderException("Circular cycle group", line)
            }
            try {
                when (group) {
                    is List<*> ->
                        buildList(group.size) {
                            for (item in group) add(cycleGroupKey(item, line, ancestors))
                        }
                    is Array<*> ->
                        buildList(group.size) {
                            for (item in group) add(cycleGroupKey(item, line, ancestors))
                        }
                    is Map<*, *> ->
                        buildMap(group.size) {
                            for ((key, value) in group) {
                                put(
                                    cycleGroupKey(key, line, ancestors),
                                    cycleGroupKey(value, line, ancestors),
                                )
                            }
                        }
                    else -> error("Expected a cycle group collection")
                }
            } finally {
                ancestors.remove(group)
            }
        }
        else -> group
    }

private fun StringBuilder.renderCase(node: CaseNode, context: RenderContext) {
    var matched = false
    for (branch in node.branches) {
        if (branch.candidates.isEmpty()) {
            if (!matched) renderNodes(branch.children, context)
            continue
        }
        for (candidate in branch.candidates) {
            // Each candidate is an independent condition, not a switch membership test.
            // Re-evaluate the subject after prior bodies may have changed assignments.
            val left =
                atLine(node.line) { liquidValue(evaluate(node.expression, context), node.line) }
            val right =
                atLine(branch.line) { liquidValue(evaluate(candidate, context), branch.line) }
            if (atLine(branch.line) { liquidEquals(left, right) }) {
                matched = true
                renderNodes(branch.children, context)
            }
        }
    }
}

private fun StringBuilder.renderLoop(node: ForNode, context: RenderContext) {
    val from =
        if (node.offsetContinue) context.loopOffset(node.continuationKey)
        else loopInteger(node.offset, context, node.line) ?: BigInteger.ZERO
    val value =
        atLine(node.line) {
            convertDrop(evaluate(node.collection, context), node.line, materialize = false)
        }
    val limit = loopInteger(node.limit, context, node.line)
    val to = limit?.plus(from)
    val start = from.max(BigInteger.ZERO)
    val range = value as? LiquidRange
    val items =
        when (value) {
            is LiquidRange -> emptyList()
            is List<*> -> value
            is Array<*> -> value.asList()
            is Map<*, *> ->
                atLine(node.line) {
                    selectItems(
                        value.entries.asSequence().map { listOf(it.key, it.value) }.asIterable(),
                        start,
                        to,
                    )
                }
            is Iterable<*> -> atLine(node.line) { selectItems(value, start, to) }
            else -> emptyList()
        }
    val buffered =
        value is Map<*, *> || (value is Iterable<*> && value !is List<*> && range == null)
    val sourceLength = range?.length ?: BigInteger.valueOf(items.size.toLong())
    val finish = if (buffered) sourceLength else (to ?: sourceLength).min(sourceLength)
    val segmentStart = if (buffered) BigInteger.ZERO else start
    val length = (finish - segmentStart).max(BigInteger.ZERO)
    context.saveLoopOffset(node.continuationKey, from + length)
    val isEmpty = length.signum() == 0
    if (isEmpty) {
        renderNodes(node.elseChildren, context)
        return
    }
    val parent = context.get("forloop")
    val loop = ForLoopDrop(length, parent)
    val scope = mutableMapOf<String, Any?>(node.variable to null, "forloop" to loop)
    context.push(scope)
    try {
        if (range != null) {
            var item =
                range.start +
                    start +
                    if (node.reversed) length - BigInteger.ONE else BigInteger.ZERO
            val step = if (node.reversed) BigInteger.ONE.negate() else BigInteger.ONE
            if (length.bitLength() < Int.SIZE_BITS) {
                for (index in 0 until length.toInt()) {
                    scope[node.variable] = item
                    renderNodes(node.children, context)
                    loop.advance()
                    if (context.popInterrupt() == InterruptNode.BREAK) break
                    item += step
                }
            } else {
                var remaining = length
                while (remaining.signum() > 0) {
                    scope[node.variable] = item
                    renderNodes(node.children, context)
                    loop.advance()
                    if (context.popInterrupt() == InterruptNode.BREAK) break
                    remaining -= BigInteger.ONE
                    item += step
                }
            }
        } else {
            val count = length.toInt()
            val first = segmentStart.toInt()
            for (index in 0 until count) {
                scope[node.variable] =
                    items[if (node.reversed) first + count - index - 1 else first + index]
                renderNodes(node.children, context)
                loop.advance()
                if (context.popInterrupt() == InterruptNode.BREAK) break
            }
        }
    } finally {
        context.pop()
    }
}

private fun loopInteger(
    expression: ExpressionNode?,
    context: RenderContext,
    line: Int,
): BigInteger? =
    atLine(line) {
        val value =
            expression?.let { convertDrop(evaluate(it, context), line, materialize = false) }
                ?: return@atLine null
        when (value) {
            is BigInteger -> value
            is Byte,
            is Short,
            is Int,
            is Long -> BigInteger.valueOf((value as Number).toLong())
            is LiquidDrop -> strictRubyInteger(value.toLiquidString(), line)
            else -> strictRubyInteger(value.toString(), line)
        }
    }

private fun selectItems(value: Iterable<*>, from: BigInteger, to: BigInteger?): List<Any?> {
    if (to != null && to <= from) return emptyList()
    val maxIndex = BigInteger.valueOf(Long.MAX_VALUE)
    val start = from.min(maxIndex).toLong()
    val finish = to?.min(maxIndex)?.toLong() ?: Long.MAX_VALUE
    val selected = mutableListOf<Any?>()
    val iterator = value.iterator()
    var index = 0L
    while (index < finish && iterator.hasNext()) {
        val item = iterator.next()
        if (index >= start) selected.add(item)
        index++
    }
    return selected
}
