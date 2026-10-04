package com.m0n5t3r.liquid.internal.syntax

internal sealed interface Segment {
    val line: Int
}

internal data class TextSegment(override val line: Int, val text: String) : Segment

internal data class OutputSegment(override val line: Int, val expression: String) : Segment

internal data class TagSegment(
    override val line: Int,
    val name: String,
    val content: String,
) : Segment
