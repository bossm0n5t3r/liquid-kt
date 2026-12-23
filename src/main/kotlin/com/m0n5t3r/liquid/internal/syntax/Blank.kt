package com.m0n5t3r.liquid.internal.syntax

import com.m0n5t3r.liquid.internal.runtime.RUBY_ASCII_WHITESPACE

/**
 * Liquid's `blank?`: a body is blank when it writes only whitespace. `if`, `unless`, `for` and
 * `case` drop the whitespace-only text of blank bodies, so a block of assigns and comments renders
 * nothing.
 */
internal fun isBlank(nodes: List<Node>): Boolean = nodes.all(::isBlank)

internal fun isBlank(node: Node): Boolean =
    when (node) {
        is TextNode -> !node.verbatim && node.text.all { it in RUBY_ASCII_WHITESPACE }
        is AssignNode,
        is CaptureNode,
        is SilentNode -> true
        is IfNode -> isBlank(node.children) && isBlank(node.elseChildren)
        is ForNode -> isBlank(node.children) && isBlank(node.elseChildren)
        is CaseNode -> node.blankPrelude && node.branches.all { isBlank(it.children) }
        is TableRowNode -> isBlank(node.children)
        is IfChangedNode -> isBlank(node.children)
        else -> false
    }

/** Drops the whitespace-only text of a blank body, as Liquid's `remove_blank_strings`. */
internal fun stripBlank(nodes: List<Node>): List<Node> = nodes.filterNot {
    it is TextNode && !it.verbatim
}
