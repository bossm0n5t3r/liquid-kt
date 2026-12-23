package com.m0n5t3r.boss.liquid

/**
 * An explicit boundary between application objects and Liquid templates.
 *
 * Only [get] exposes properties; the renderer never reflects over application methods. Lookup
 * applies [toLiquid], preserving drops that return themselves. Output, filters and conditions
 * additionally apply [toLiquidValue]. A drop that remains a drop is truthy and renders via
 * [toLiquidString].
 *
 * Integer bracket literals are [java.math.BigInteger]; dynamic keys retain their environment type.
 * Implement [Iterable] as well to expose a collection to `for`.
 */
interface LiquidDrop {
    /** Property or bracket access. Returns `null` when the key is unknown. */
    operator fun get(key: Any?): Any? = null

    /** Converts before lookup or use. Returning this preserves the Drop. */
    fun toLiquid(): Any? = this

    /** Conversion used for output, filters, and truthiness. */
    fun toLiquidValue(): Any? = this

    /** Fallback textual representation when the drop remains a drop. */
    fun toLiquidString(): String = ""
}
