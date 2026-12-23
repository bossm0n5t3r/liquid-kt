package com.m0n5t3r.boss.liquid.internal.runtime.drop

import com.m0n5t3r.boss.liquid.LiquidDrop
import com.m0n5t3r.boss.liquid.internal.runtime.RenderContext

/**
 * Liquid::SelfDrop: `self` when no variable of that name exists. It reads the variables of the
 * context that created it as they are when read, so a captured `self` keeps seeing its own scope
 * after it is passed into a `render`. Only defined names resolve; anything else is nil.
 */
internal class SelfDrop(private val context: RenderContext) : LiquidDrop {
    override fun get(key: Any?): Any? =
        if (key is String && context.isDefined(key)) context.variable(key) else null

    override fun toLiquidString(): String = "Liquid::SelfDrop"

    override fun equals(other: Any?): Boolean = other is SelfDrop && other.context === context

    override fun hashCode(): Int = System.identityHashCode(context)
}
