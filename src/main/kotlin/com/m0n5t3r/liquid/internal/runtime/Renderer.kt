package com.m0n5t3r.liquid.internal.runtime

import com.m0n5t3r.liquid.internal.runtime.drop.ForLoopDrop
import com.m0n5t3r.liquid.internal.runtime.drop.convertDrop
import com.m0n5t3r.liquid.internal.runtime.drop.liquidValue
import com.m0n5t3r.liquid.internal.syntax.ForNode
import com.m0n5t3r.liquid.internal.syntax.IfNode
import com.m0n5t3r.liquid.internal.syntax.Node
import com.m0n5t3r.liquid.internal.syntax.OutputNode
import com.m0n5t3r.liquid.internal.syntax.RootNode
import com.m0n5t3r.liquid.internal.syntax.TextNode

internal fun render(root: RootNode, environment: Map<String, Any?>): String = buildString {
    renderNodes(root.children, RenderContext(environment))
}

private fun StringBuilder.renderNodes(nodes: List<Node>, context: RenderContext) {
    for (node in nodes) {
        when (node) {
            is TextNode -> append(node.text)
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
            is ForNode -> renderLoop(node, context)
        }
    }
}

private fun StringBuilder.renderLoop(node: ForNode, context: RenderContext) {
    val value =
        atLine(node.line) {
            convertDrop(evaluate(node.collection, context), node.line, materialize = false)
        }
    val items =
        when (value) {
            is List<*> -> value
            is Array<*> -> value.asList()
            is Map<*, *> -> value.entries.map { listOf(it.key, it.value) }
            is Iterable<*> -> atLine(node.line) { value.toList() }
            else -> emptyList<Any?>()
        }
    if (items.isEmpty()) {
        renderNodes(node.elseChildren, context)
        return
    }
    val loop = ForLoopDrop(items.size, context.get("forloop"))
    val scope = mutableMapOf<String, Any?>(node.variable to null, "forloop" to loop)
    context.push(scope)
    try {
        for (index in items.indices) {
            loop.index = index
            scope[node.variable] = items[index]
            renderNodes(node.children, context)
        }
    } finally {
        context.pop()
    }
}
