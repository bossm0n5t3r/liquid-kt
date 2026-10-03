package com.m0n5t3r.liquid.internal

import java.math.BigDecimal
import java.math.BigInteger

internal sealed interface Node

internal data class TextNode(val text: String) : Node

internal data class OutputNode(val expression: ExpressionNode, val line: Int) : Node

internal data class RootNode(val children: List<Node>)

internal sealed interface ExpressionNode

internal data class StringLiteral(val value: String) : ExpressionNode

internal data class IntegerLiteral(val value: BigInteger) : ExpressionNode

internal data class DecimalLiteral(val value: BigDecimal) : ExpressionNode

internal data class BooleanLiteral(val value: Boolean) : ExpressionNode

internal object NilLiteral : ExpressionNode

internal data class Variable(val path: List<String>, val line: Int) : ExpressionNode

internal data class FilterExpression(val inner: ExpressionNode, val filter: String, val line: Int) :
    ExpressionNode
