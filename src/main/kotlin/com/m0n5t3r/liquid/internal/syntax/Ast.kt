package com.m0n5t3r.liquid.internal.syntax

import java.math.BigDecimal
import java.math.BigInteger

internal sealed interface Node

internal data class TextNode(val text: String) : Node

internal data class OutputNode(val expression: ExpressionNode, val line: Int) : Node

internal enum class InterruptNode : Node {
    BREAK,
    CONTINUE,
}

internal data class RootNode(val children: List<Node>)

internal sealed interface ExpressionNode

internal data class StringLiteral(val value: String) : ExpressionNode

internal data class IntegerLiteral(val value: BigInteger) : ExpressionNode

internal data class DecimalLiteral(val value: BigDecimal) : ExpressionNode

internal data class BooleanLiteral(val value: Boolean) : ExpressionNode

internal object NilLiteral : ExpressionNode

internal data class RangeExpression(
    val start: ExpressionNode,
    val end: ExpressionNode,
    val line: Int,
) : ExpressionNode

internal data class Variable(
    val name: String,
    val path: List<ExpressionNode>,
    val line: Int,
) : ExpressionNode

internal data class FilterExpression(
    val inner: ExpressionNode,
    val filter: String,
    val arguments: List<ExpressionNode>,
    val line: Int,
) : ExpressionNode

internal data class BinaryExpression(
    val left: ExpressionNode,
    val operator: String,
    val right: ExpressionNode,
) : ExpressionNode

internal object EmptyLiteral : ExpressionNode

internal object BlankLiteral : ExpressionNode

internal data class IfNode(
    val condition: ExpressionNode,
    val children: List<Node>,
    val elseChildren: List<Node>,
    val line: Int,
) : Node

internal data class CaseNode(
    val expression: ExpressionNode,
    val branches: List<CaseBranch>,
    val line: Int,
) : Node

// An empty candidate list denotes else; order matters even for else branches.
internal data class CaseBranch(
    val candidates: List<ExpressionNode>,
    val children: List<Node>,
    val line: Int,
)

internal data class ForNode(
    val variable: String,
    val collection: ExpressionNode,
    val continuationKey: String,
    val limit: ExpressionNode?,
    val offset: ExpressionNode?,
    val offsetContinue: Boolean,
    val reversed: Boolean,
    val children: List<Node>,
    val elseChildren: List<Node>,
    val line: Int,
) : Node

internal data class AssignNode(
    val name: String,
    val expression: ExpressionNode,
    val line: Int,
) : Node

internal data class CaptureNode(
    val name: String,
    val children: List<Node>,
    val line: Int,
) : Node

// Identity is significant for unnamed cycles containing dynamic expressions.
internal class CycleNode(
    val group: ExpressionNode?,
    val values: List<ExpressionNode>,
    val line: Int,
    val dynamicRanges: Map<Int, String> = emptyMap(),
) : Node

internal data class CounterNode(
    val name: String,
    val decrement: Boolean,
    val line: Int,
) : Node
