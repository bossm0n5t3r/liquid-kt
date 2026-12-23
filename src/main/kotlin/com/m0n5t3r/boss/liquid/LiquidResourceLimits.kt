package com.m0n5t3r.boss.liquid

/**
 * Limits on the work and memory of a render, like Liquid's `ResourceLimits`. A null limit is not
 * checked. Going over a limit fails the render with a [LiquidResourceLimitException].
 *
 * - [renderLengthLimit]: bytes of output, in UTF-8. Output that a `capture` collects counts toward
 *   the assign score instead.
 * - [renderScoreLimit]: rendering work. Each time a block body renders, it scores the number of
 *   nodes in it, and a `for` or `tablerow` over a range scores 1 for each value it takes.
 * - [assignScoreLimit]: the size of assigned values. A string scores its UTF-8 bytes, an array or
 *   hash scores 1 plus its items, keys and values, and any other value scores 1. A reference back
 *   to a collection already on the current scoring path scores 1. A `capture` scores the bytes it
 *   collects. Assignments stop counting at the first value or UTF-8 sequence that exceeds either
 *   assign limit, and the usage includes that score.
 * - [cumulativeRenderScoreLimit] and [cumulativeAssignScoreLimit]: the same scores summed over
 *   every render that shares one [LiquidResourceUsage].
 *
 * Like Liquid, each `include` or `render` partial starts the render and assign scores over, since
 * it renders as a template of its own; only the cumulative scores cover a whole render.
 */
class LiquidResourceLimits
@JvmOverloads
constructor(
    val renderLengthLimit: Long? = null,
    val renderScoreLimit: Long? = null,
    val assignScoreLimit: Long? = null,
    val cumulativeRenderScoreLimit: Long? = null,
    val cumulativeAssignScoreLimit: Long? = null,
)

/**
 * The scores of [LiquidResourceLimits]. Each render starts its own scores at zero and adds to the
 * cumulative ones, so pass one usage to several renders to limit them together. A render that
 * starts with a cumulative score already over its limit fails at once.
 */
class LiquidResourceUsage {
    /** The render score since the latest template or partial started rendering. */
    var renderScore: Long = 0
        internal set

    /** The assign score since the latest template or partial started rendering. */
    var assignScore: Long = 0
        internal set

    /** The render score of every render so far. */
    var cumulativeRenderScore: Long = 0
        internal set

    /** The assign score of every render so far. */
    var cumulativeAssignScore: Long = 0
        internal set
}
