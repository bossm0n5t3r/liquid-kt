package com.m0n5t3r.boss.liquid.internal.runtime

import com.m0n5t3r.boss.liquid.LiquidDrop
import com.m0n5t3r.boss.liquid.LiquidException
import com.m0n5t3r.boss.liquid.LiquidFileSystem
import com.m0n5t3r.boss.liquid.LiquidParseException
import com.m0n5t3r.boss.liquid.LiquidRenderException
import com.m0n5t3r.boss.liquid.LiquidResourceLimitException
import com.m0n5t3r.boss.liquid.internal.runtime.drop.ForLoopDrop
import com.m0n5t3r.boss.liquid.internal.runtime.drop.TableRowLoopDrop
import com.m0n5t3r.boss.liquid.internal.runtime.drop.convertDrop
import com.m0n5t3r.boss.liquid.internal.runtime.drop.liquidValue
import com.m0n5t3r.boss.liquid.internal.syntax.AssignNode
import com.m0n5t3r.boss.liquid.internal.syntax.CaptureNode
import com.m0n5t3r.boss.liquid.internal.syntax.CaseNode
import com.m0n5t3r.boss.liquid.internal.syntax.CounterNode
import com.m0n5t3r.boss.liquid.internal.syntax.CycleNode
import com.m0n5t3r.boss.liquid.internal.syntax.ExpressionNode
import com.m0n5t3r.boss.liquid.internal.syntax.ForNode
import com.m0n5t3r.boss.liquid.internal.syntax.IfChangedNode
import com.m0n5t3r.boss.liquid.internal.syntax.IfNode
import com.m0n5t3r.boss.liquid.internal.syntax.IncludeNode
import com.m0n5t3r.boss.liquid.internal.syntax.InterruptNode
import com.m0n5t3r.boss.liquid.internal.syntax.LocatedNode
import com.m0n5t3r.boss.liquid.internal.syntax.Node
import com.m0n5t3r.boss.liquid.internal.syntax.OutputNode
import com.m0n5t3r.boss.liquid.internal.syntax.RenderNode
import com.m0n5t3r.boss.liquid.internal.syntax.RootNode
import com.m0n5t3r.boss.liquid.internal.syntax.SilentNode
import com.m0n5t3r.boss.liquid.internal.syntax.TableRowNode
import com.m0n5t3r.boss.liquid.internal.syntax.TextNode
import com.m0n5t3r.boss.liquid.internal.syntax.Variable
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Clock
import java.util.IdentityHashMap

internal fun render(
    root: RootNode,
    environment: Map<String, Any?>,
    clock: Clock,
    fileSystem: LiquidFileSystem?,
    resources: ResourceTracker? = null,
    errors: MutableList<LiquidException>? = null,
    lineNumbers: Boolean = true,
): String {
    val context =
        RenderContext(
            environment,
            clock,
            PartialCache(fileSystem),
            resources = resources,
            errors = errors,
            lineNumbers = lineNumbers,
        )
    return try {
        resources?.start(1)
        buildString { renderNodes(root.children, context, 1) }
    } catch (error: LiquidResourceLimitException) {
        if (errors == null) throw error
        errors.add(error)
        "Liquid error: ${error.message}"
    }
}

/**
 * Mirrors Liquid::BlockBody#render_to_output_buffer. [line] is the line of the tag that owns the
 * block, which a resource limit error reports.
 */
private fun StringBuilder.renderNodes(nodes: List<Node>, context: RenderContext, line: Int) {
    val resources = context.resources
    resources?.addRenderScore(nodes.size.toLong(), line)
    for (node in nodes) {
        try {
            renderNode(node, context)
        } catch (error: LiquidException) {
            if (error is LiquidResourceLimitException) throw error
            // Ruby assigns the node's line to runtime errors. The exception itself can point
            // more precisely at an expression within that node.
            val errorLine =
                if (error is LiquidParseException) error.line
                else (node as? LocatedNode)?.line ?: error.line
            appendInlineError(error, context, context.templateName, errorLine)
        }
        // Like Liquid, an interrupt stops the block before the write is scored.
        if (node !is TextNode && context.hasInterrupt()) return
        resources?.addWrite(this, line)
    }
}

private fun StringBuilder.renderNode(node: Node, context: RenderContext) {
    val resources = context.resources
    when (node) {
        is InterruptNode -> context.pushInterrupt(node)
        is TextNode -> append(node.text)
        is SilentNode -> {}
        is OutputNode ->
            appendValue(atLine(node.line) { evaluate(node.expression, context) }, node.line)
        is IfNode -> renderIf(node, context)
        is CaseNode -> renderCase(node, context)
        is ForNode -> renderLoop(node, context)
        is TableRowNode -> renderTableRow(node, context)
        is CycleNode -> renderCycle(node, context)
        is CounterNode -> renderCounter(node, context)
        is IncludeNode -> renderInclude(node, context)
        is RenderNode -> renderPartial(node, context)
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
            resources?.scoreAssignment(value, node.line)
        }
        is IfChangedNode -> {
            val buffer = StringBuilder()
            buffer.renderNodes(node.children, context, node.line)
            resources?.release(buffer)
            val output = buffer.toString()
            if (output != context.lastIfChanged()) {
                context.saveIfChanged(output)
                append(output)
            }
        }
        is CaptureNode -> {
            val buffer = StringBuilder()
            if (resources == null) buffer.renderNodes(node.children, context, node.line)
            else {
                resources.capture { buffer.renderNodes(node.children, context, node.line) }
                resources.release(buffer)
            }
            context.assign(node.name, buffer.toString())
        }
    }
}

private fun StringBuilder.appendInlineError(
    error: LiquidException,
    context: RenderContext,
    templateName: String?,
    line: Int = error.line,
) {
    val errors = context.errors ?: throw error
    errors.add(error)
    append(if (error is LiquidParseException) "Liquid syntax error" else "Liquid error")
    val markup = (error as? LiquidParseException)?.markupContext
    val displayLine = markup?.line ?: line
    if (context.lineNumbers && displayLine > 0) {
        append(" (")
        if (templateName != null) append(templateName).append(' ')
        append("line ").append(displayLine).append(')')
    }
    append(": ").append(error.message)
    if (markup != null) append(" in \"").append(markup.markup).append('"')
}

private fun StringBuilder.renderIf(node: IfNode, context: RenderContext) {
    for ((index, branch) in node.branches.withIndex()) {
        val condition = branch.condition
        val matches =
            if (condition == null) true
            else
                atLine(branch.line) {
                    isTruthy(liquidValue(evaluate(condition, context), branch.line))
                }
        if (matches != (node.negateFirst && index == 0)) {
            renderNodes(branch.children, context, branch.line)
            return
        }
    }
}

// A partial renders as a template of its own, so Liquid's Template#render starts its scores over.
private fun StringBuilder.renderPartialRoot(
    partial: RootNode,
    name: String,
    context: RenderContext,
    line: Int,
) {
    val previousName = context.templateName
    context.templateName = name
    try {
        context.resources?.start(line)
        renderNodes(partial.children, context, 1)
    } finally {
        context.templateName = previousName
    }
}

private fun StringBuilder.loadPartial(name: String, line: Int, context: RenderContext): RootNode? =
    try {
        context.partials.load(name, line)
    } catch (error: LiquidParseException) {
        appendInlineError(error, context, name)
        null
    }

// Mirrors Liquid::Include#render_to_output_buffer: the partial shares the caller's context in a
// new scope, so it sees outer variables, its assignments leak out, and interrupts propagate.
private fun StringBuilder.renderInclude(node: IncludeNode, context: RenderContext) {
    if (context.includeDisabled) {
        throw LiquidRenderException("include usage is not allowed in this context", node.line)
    }
    val name =
        atLine(node.line) { evaluate(node.name, context) } as? String
            ?: throw LiquidRenderException(
                "Argument error in tag 'include' - Illegal template name",
                node.line,
            )
    val partial = loadPartial(name, node.line, context) ?: return
    val variableName = node.alias ?: name.substringAfterLast('/')
    val variable =
        if (node.variable != null) partialValue(node.variable, context, node.line)
        else context.variable(name)
    context.enterPartial(node.line)
    val scope = mutableMapOf<String, Any?>()
    context.push(scope)
    try {
        // Each attribute is visible to the ones after it.
        for ((key, expression) in node.attributes) {
            scope[key] = partialValue(expression, context, node.line)
        }
        val items =
            when (variable) {
                is List<*> -> variable
                is Array<*> -> variable.asList()
                else -> null
            }
        if (items == null) {
            scope[variableName] = variable
            renderPartialRoot(partial, name, context, node.line)
        } else {
            for (item in items) {
                scope[variableName] = item
                renderPartialRoot(partial, name, context, node.line)
                if (context.hasInterrupt()) break
            }
        }
    } finally {
        context.pop()
        context.exitPartial()
    }
}

// Mirrors Liquid::Render#render_tag: each render runs in a fresh isolated context that sees only
// the environment and the attributes, which are evaluated in the caller's context.
private fun StringBuilder.renderPartial(node: RenderNode, context: RenderContext) {
    val partial = loadPartial(node.name, node.line, context) ?: return
    val variableName = node.alias ?: node.name.substringAfterLast('/')
    val variable = node.variable?.let { partialValue(it, context, node.line) }

    fun renderOnce(value: Any?, forloop: ForLoopDrop?) {
        val inner = context.isolatedSubcontext(node.line)
        if (forloop != null) inner.assign("forloop", forloop)
        for ((key, expression) in node.attributes) {
            inner.assign(key, partialValue(expression, context, node.line))
        }
        if (value != null) inner.assign(variableName, value)
        renderPartialRoot(partial, node.name, inner, node.line)
        forloop?.advance()
    }

    val items = if (node.isFor) renderItems(variable) else null
    if (items == null) {
        renderOnce(variable, null)
        return
    }
    val forloop = ForLoopDrop(node.name, items.second, null)
    for (item in items.first) renderOnce(item, forloop)
}

private fun partialValue(expression: ExpressionNode, context: RenderContext, line: Int): Any? =
    atLine(line) { convertDrop(evaluate(expression, context), line, materialize = false) }

// `render ... for` iterates what Ruby can both `each` and `count`; anything else renders once.
private fun renderItems(value: Any?): Pair<Sequence<Any?>, BigInteger>? =
    when (value) {
        is List<*> -> value.asSequence() to BigInteger.valueOf(value.size.toLong())
        is Array<*> -> value.asSequence() to BigInteger.valueOf(value.size.toLong())
        is Map<*, *> ->
            value.entries.asSequence().map { listOf(it.key, it.value) } to
                BigInteger.valueOf(value.size.toLong())
        is LiquidRange -> value.asSequence() to value.length
        is Iterable<*> ->
            value.toList().let { it.asSequence() to BigInteger.valueOf(it.size.toLong()) }
        else -> null
    }

// Counters start from zero and only ever hold integers, since no variable seeds them.
private fun StringBuilder.renderCounter(node: CounterNode, context: RenderContext) {
    val value = context.counter(node.name) ?: BigInteger.ZERO
    val next = if (node.decrement) value - BigInteger.ONE else value + BigInteger.ONE
    context.saveCounter(node.name, next)
    append(if (node.decrement) next else value)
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
    for ((candidates, children, line) in node.branches) {
        if (candidates.isEmpty()) {
            if (!matched) renderNodes(children, context, line)
            continue
        }
        for (candidate in candidates) {
            // Each candidate is an independent condition, not a switch membership test.
            // Re-evaluate the subject after prior bodies may have changed assignments.
            val left =
                atLine(node.line) { liquidValue(evaluate(node.expression, context), node.line) }
            val right = atLine(line) { liquidValue(evaluate(candidate, context), line) }
            if (atLine(line) { liquidEquals(left, right) }) {
                matched = true
                renderNodes(children, context, line)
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
            // An empty string yields no items. Any other string yields one, ignoring offset and
            // limit.
            is String -> if (value.isEmpty()) emptyList() else listOf(value)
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
        value is Map<*, *> ||
            value is String ||
            (value is Iterable<*> && value !is List<*> && range == null)
    val sourceLength = range?.length ?: BigInteger.valueOf(items.size.toLong())
    val finish = if (buffered) sourceLength else (to ?: sourceLength).min(sourceLength)
    val segmentStart = if (buffered) BigInteger.ZERO else start
    val length = (finish - segmentStart).max(BigInteger.ZERO)
    context.saveLoopOffset(node.continuationKey, from + length)
    val isEmpty = length.signum() == 0
    if (isEmpty) {
        renderNodes(node.elseChildren, context, node.line)
        return
    }
    val parent = context.get("forloop")
    val loop = ForLoopDrop(node.continuationKey, length, parent)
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
                    // Liquid::RangeSlice#each scores each value it takes.
                    context.resources?.addRenderScore(1, node.line)
                    scope[node.variable] = item
                    renderNodes(node.children, context, node.line)
                    loop.advance()
                    if (context.popInterrupt() == InterruptNode.BREAK) break
                    item += step
                }
            } else {
                var remaining = length
                while (remaining.signum() > 0) {
                    context.resources?.addRenderScore(1, node.line)
                    scope[node.variable] = item
                    renderNodes(node.children, context, node.line)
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
                renderNodes(node.children, context, node.line)
                loop.advance()
                if (context.popInterrupt() == InterruptNode.BREAK) break
            }
        }
    } finally {
        context.pop()
    }
}

// Mirrors Liquid::TableRow#render_to_output_buffer.
private fun StringBuilder.renderTableRow(node: TableRowNode, context: RenderContext) {
    val value =
        atLine(node.line) {
            convertDrop(evaluate(node.collection, context), node.line, materialize = false)
        }
    if (value == null || value == false) return
    val from = node.offset?.let { tableRowInteger(it, context, node.line) } ?: BigInteger.ZERO
    val to = node.limit?.let { from + tableRowInteger(it, context, node.line) }
    // Ranges are sliced arithmetically; everything else is sliced while iterating.
    val range = value as? LiquidRange
    val items: List<Any?>
    val length: BigInteger
    if (range != null) {
        val start = from.max(BigInteger.ZERO)
        val finish = (to ?: range.length).min(range.length)
        items = emptyList()
        length = (finish - start).max(BigInteger.ZERO)
    } else {
        items =
            atLine(node.line) {
                when (value) {
                    // An empty string yields no items. Any other string yields one, ignoring offset
                    // and limit.
                    is String -> if (value.isEmpty()) emptyList() else listOf(value)
                    is Array<*> -> selectItems(value.asList(), from, to)
                    is Map<*, *> ->
                        selectItems(value.entries.map { listOf(it.key, it.value) }, from, to)
                    is Iterable<*> -> selectItems(value, from, to)
                    else -> emptyList()
                }
            }
        length = BigInteger.valueOf(items.size.toLong())
    }
    val cols = node.cols?.let { tableRowInteger(it, context, node.line) } ?: length
    val resources = context.resources
    append("<tr class=\"row1\">\n")
    resources?.addWrite(this, node.line)
    val loop = TableRowLoopDrop(length, cols)
    val scope = mutableMapOf<String, Any?>(node.variable to null, "tablerowloop" to loop)
    context.push(scope)
    try {
        val first = range?.let { it.start + from.max(BigInteger.ZERO) }
        var index = BigInteger.ZERO
        while (index < length) {
            if (first != null) resources?.addRenderScore(1, node.line)
            scope[node.variable] = if (first != null) first + index else items[index.toInt()]
            append("<td class=\"col${loop.col}\">")
            renderNodes(node.children, context, node.line)
            append("</td>")
            resources?.addWrite(this, node.line)
            if (context.popInterrupt() == InterruptNode.BREAK) break
            if (loop.colLast && !loop.last) {
                append("</tr>\n<tr class=\"row${loop.row + BigInteger.ONE}\">")
                resources?.addWrite(this, node.line)
            }
            loop.advance()
            index += BigInteger.ONE
        }
    } finally {
        context.pop()
    }
    append("</tr>\n")
    resources?.addWrite(this, node.line)
}

// Liquid converts tablerow attributes with Ruby's `to_i`, so most strings become 0.
private fun tableRowInteger(
    expression: ExpressionNode,
    context: RenderContext,
    line: Int,
): BigInteger =
    atLine(line) {
        when (val value = liquidValue(evaluate(expression, context), line)) {
            null -> BigInteger.ZERO
            is Byte,
            is Short,
            is Int,
            is Long -> BigInteger.valueOf((value as Number).toLong())
            is BigInteger -> value
            is BigDecimal -> value.toBigInteger()
            is Float,
            is Double ->
                (value as Number).toDouble().let {
                    if (it.isFinite()) BigDecimal(it).toBigInteger()
                    else throw LiquidRenderException("invalid integer", line)
                }
            is String -> leadingInteger(value)
            else -> throw LiquidRenderException("invalid integer", line)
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
