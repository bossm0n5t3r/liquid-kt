package com.m0n5t3r.liquid.internal.syntax

import java.math.BigDecimal
import java.math.BigInteger

internal sealed interface Node

internal sealed interface LocatedNode : Node {
    val line: Int
}

/**
 * Template text. [verbatim] text (a raw body, or an empty stand-in for a tag Liquid counts as
 * output) is not a blank string, so blank blocks keep it.
 */
internal data class TextNode(val text: String, val verbatim: Boolean = false) : Node

/**
 * A tag that renders nothing and is blank (a comment, an inline comment, an empty raw or doc). It
 * still counts as a node of its block, which Liquid's render score counts.
 */
internal data object SilentNode : Node

internal data class OutputNode(val expression: ExpressionNode, override val line: Int) : LocatedNode

internal enum class InterruptNode : Node {
    BREAK,
    CONTINUE,
}

internal data class RootNode(val children: List<Node>)

internal sealed interface ExpressionNode

internal data class StringLiteral(val value: String) : ExpressionNode

/**
 * A `.name` step of a variable path. Unlike `["name"]`, it can also call `size`, `first`, or `last`
 * on a value that has no such key.
 */
internal data class PropertyName(val name: String) : ExpressionNode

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

// Keyword arguments (`name: value`) keep their source order, as Liquid passes them as one hash.
internal data class FilterExpression(
    val inner: ExpressionNode,
    val filter: String,
    val arguments: List<ExpressionNode>,
    val line: Int,
    val keywordArguments: Map<String, ExpressionNode> = emptyMap(),
) : ExpressionNode

internal enum class ComparisonOperator {
    EQUAL,
    NOT_EQUAL,
    LESS,
    LESS_EQUAL,
    GREATER,
    GREATER_EQUAL,
    CONTAINS,
}

internal enum class LogicalOperator {
    AND,
    OR,
}

// The line is the operator's, so errors in multi-line conditions point at the comparison.
internal data class BinaryExpression(
    val left: ExpressionNode,
    val operator: ComparisonOperator,
    val right: ExpressionNode,
    val line: Int,
) : ExpressionNode

// Chains group from the right without precedence: `a or b and c` is `a or (b and c)`.
internal data class LogicalExpression(
    val left: ExpressionNode,
    val operator: LogicalOperator,
    val right: ExpressionNode,
    val line: Int,
) : ExpressionNode

internal object EmptyLiteral : ExpressionNode

internal object BlankLiteral : ExpressionNode

/**
 * `if` and `unless`. An `elsif` is an [IfNode] marked [elsif] that is the whole else body of the
 * branch before it; Liquid renders it as a branch of the same tag, not as a block of its own.
 */
internal data class IfNode(
    val condition: ExpressionNode,
    val children: List<Node>,
    val elseChildren: List<Node>,
    override val line: Int,
    val elsif: Boolean = false,
) : LocatedNode

internal data class CaseNode(
    val expression: ExpressionNode,
    val branches: List<CaseBranch>,
    override val line: Int,
    // Liquid never renders the text before the first `when`, but it counts toward blankness.
    val blankPrelude: Boolean = true,
) : LocatedNode

// An empty candidate list denotes else; order matters even for else branches.
internal data class CaseBranch(
    val candidates: List<ExpressionNode>,
    val children: List<Node>,
    val line: Int,
)

/** `cols`, `limit`, and `offset` are null when the attribute is absent, not when it is `nil`. */
internal data class TableRowNode(
    val variable: String,
    val collection: ExpressionNode,
    val cols: ExpressionNode?,
    val limit: ExpressionNode?,
    val offset: ExpressionNode?,
    val children: List<Node>,
    override val line: Int,
) : LocatedNode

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
    override val line: Int,
) : LocatedNode

/**
 * `{% include %}`: [name] is evaluated when rendering. [variable] is the `with`/`for` value; when
 * it is absent the partial is bound to the variable of its own name.
 */
internal data class IncludeNode(
    val name: ExpressionNode,
    val variable: ExpressionNode?,
    val alias: String?,
    val attributes: List<Pair<String, ExpressionNode>>,
    override val line: Int,
) : LocatedNode

/** `{% render %}`: [name] is a string literal; [isFor] marks `for` rather than `with`. */
internal data class RenderNode(
    val name: String,
    val variable: ExpressionNode?,
    val isFor: Boolean,
    val alias: String?,
    val attributes: List<Pair<String, ExpressionNode>>,
    override val line: Int,
) : LocatedNode

internal data class AssignNode(
    val name: String,
    val expression: ExpressionNode,
    override val line: Int,
) : LocatedNode

internal data class CaptureNode(
    val name: String,
    val children: List<Node>,
    override val line: Int,
) : LocatedNode

internal data class IfChangedNode(
    val children: List<Node>,
    override val line: Int,
) : LocatedNode

// Identity is significant for unnamed cycles containing dynamic expressions.
internal class CycleNode(
    val group: ExpressionNode?,
    val values: List<ExpressionNode>,
    override val line: Int,
    val dynamicRanges: Map<Int, String> = emptyMap(),
) : LocatedNode

internal data class CounterNode(
    val name: String,
    val decrement: Boolean,
    override val line: Int,
) : LocatedNode
