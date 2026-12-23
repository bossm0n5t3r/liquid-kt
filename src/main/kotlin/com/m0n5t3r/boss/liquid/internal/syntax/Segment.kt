package com.m0n5t3r.boss.liquid.internal.syntax

import com.m0n5t3r.boss.liquid.internal.runtime.RUBY_ASCII_WHITESPACE

internal sealed interface Segment {
    val line: Int
}

/** Template text; [verbatim] text comes from a raw or doc tag and is never a blank string. */
internal data class TextSegment(
    override val line: Int,
    val text: String,
    val verbatim: Boolean = false,
) : Segment

/** A tag that writes nothing and is blank, such as a comment: it is a node of its block. */
internal data class SilentSegment(override val line: Int) : Segment

internal data class OutputSegment(override val line: Int, val expression: String) : Segment

/** The tags of one `{% liquid %}` tag; blocks opened inside it must also close inside it. */
internal data class LiquidTagSegment(override val line: Int, val segments: List<Segment>) : Segment

internal data class TagSegment(
    override val line: Int,
    val name: String,
    val content: String,
) : Segment {
    val rawMarkup: String
        get() = content.substring(name.length)

    val markup: String
        get() = rawMarkup.trimEnd { it in RUBY_ASCII_WHITESPACE }
}
