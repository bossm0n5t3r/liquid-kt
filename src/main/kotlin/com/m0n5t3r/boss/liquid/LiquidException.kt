package com.m0n5t3r.boss.liquid

sealed class LiquidException(message: String, val line: Int) : RuntimeException(message)

class LiquidParseException(message: String, line: Int) : LiquidException(message, line) {
    internal data class MarkupContext(val markup: String, val line: Int)

    internal var markupContext: MarkupContext? = null
}

open class LiquidRenderException(message: String, line: Int) : LiquidException(message, line)

/**
 * A render went over one of its [LiquidResourceLimits], like Liquid's `MemoryError`. [line] is the
 * line of the tag whose rendering went over, or 1 at the top of the template.
 */
class LiquidResourceLimitException(line: Int) :
    LiquidRenderException("Memory limits exceeded", line)
