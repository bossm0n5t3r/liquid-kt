package com.m0n5t3r.boss.liquid.internal.runtime

import com.m0n5t3r.boss.liquid.LiquidResourceLimitException
import com.m0n5t3r.boss.liquid.LiquidResourceLimits
import com.m0n5t3r.boss.liquid.LiquidResourceUsage
import java.util.IdentityHashMap

private const val ASSIGN_UNIT_SCORE = 1L
private const val UNPAIRED_SURROGATE_BYTES = 1L

/**
 * Mirrors Liquid::ResourceLimits for one render. Every partial of the render shares it, isolated or
 * not, and starts its scores over as Liquid's Template#render does.
 */
internal class ResourceTracker(
    private val limits: LiquidResourceLimits,
    sharedUsage: LiquidResourceUsage?,
) {
    private val usage = sharedUsage ?: LiquidResourceUsage()
    private val trackAssignments =
        sharedUsage != null ||
            limits.assignScoreLimit != null ||
            limits.cumulativeAssignScoreLimit != null

    // Liquid's @last_capture_length: the bytes of output already scored inside a capture.
    private var lastCaptureLength: Long? = null

    // The UTF-8 length of each output buffer so far, so that a write scores only what is new.
    private val counted = IdentityHashMap<StringBuilder, ByteCount>()

    private class ByteCount(var chars: Int = 0, var bytes: Long = 0)

    /**
     * Liquid's `reset`, which each template render calls, partials included: the scores start over,
     * and so does the capture, but the cumulative scores must still be within their limits.
     */
    fun start(line: Int) {
        usage.renderScore = 0
        usage.assignScore = 0
        lastCaptureLength = null
        checkCumulative(line)
    }

    fun addRenderScore(amount: Long, line: Int) {
        usage.renderScore += amount
        usage.cumulativeRenderScore += amount
        if (over(usage.renderScore, limits.renderScoreLimit)) throw exceeded(line)
        if (over(usage.cumulativeRenderScore, limits.cumulativeRenderScoreLimit)) {
            throw exceeded(line)
        }
    }

    fun scoreAssignment(value: Any?, line: Int) {
        if (!trackAssignments) return
        var score = 0L
        scoreAssignedValue(value) { amount ->
            score += amount
            if (exceedsAssignLimit(score)) addAssignScore(score, line)
        }
        addAssignScore(score, line)
    }

    private fun exceedsAssignLimit(amount: Long): Boolean =
        over(usage.assignScore + amount, limits.assignScoreLimit) ||
            over(usage.cumulativeAssignScore + amount, limits.cumulativeAssignScoreLimit)

    private fun addAssignScore(amount: Long, line: Int) {
        val exceedsLimit = exceedsAssignLimit(amount)
        usage.assignScore += amount
        usage.cumulativeAssignScore += amount
        if (exceedsLimit) throw exceeded(line)
    }

    /**
     * Liquid's `increment_write_score`: inside a capture, the bytes written since the last write
     * score as assigned; elsewhere, [output] must fit the render length limit.
     */
    fun addWrite(output: StringBuilder, line: Int) {
        val last = lastCaptureLength
        if (last != null) {
            if (!trackAssignments) return
            // Like Liquid, this measures whichever buffer is written, even inside an ifchanged.
            val captured = byteLength(output)
            lastCaptureLength = captured
            addAssignScore(captured - last, line)
        } else {
            val limit = limits.renderLengthLimit ?: return
            if (byteLength(output) > limit) throw exceeded(line)
        }
    }

    /** Liquid's `with_capture`: [action] writes to a fresh buffer whose bytes are assigned. */
    fun <T> capture(action: () -> T): T {
        val previous = lastCaptureLength
        lastCaptureLength = 0
        try {
            return action()
        } finally {
            lastCaptureLength = previous
        }
    }

    /** Forgets a buffer that is no longer written to. */
    fun release(output: StringBuilder) {
        counted.remove(output)
    }

    private fun checkCumulative(line: Int) {
        if (over(usage.cumulativeRenderScore, limits.cumulativeRenderScoreLimit)) {
            throw exceeded(line)
        }
        if (over(usage.cumulativeAssignScore, limits.cumulativeAssignScoreLimit)) {
            throw exceeded(line)
        }
    }

    // Output is only appended to, so each count goes on from where the last one stopped.
    private fun byteLength(output: StringBuilder): Long {
        val count = counted.getOrPut(output) { ByteCount() }
        if (output.length < count.chars) {
            count.chars = 0
            count.bytes = 0
        }
        var start = count.chars
        var bytes = count.bytes
        // A newly appended low surrogate can pair with the previous write's last character.
        if (
            start > 0 &&
                start < output.length &&
                output[start - 1].isHighSurrogate() &&
                output[start].isLowSurrogate()
        ) {
            start--
            bytes -= UNPAIRED_SURROGATE_BYTES
        }
        forEachUtf8Length(output, start) { bytes += it }
        count.chars = output.length
        count.bytes = bytes
        return bytes
    }

    private fun over(score: Long, limit: Long?): Boolean = limit != null && score > limit

    private fun exceeded(line: Int) = LiquidResourceLimitException(line)
}

private inline fun forEachUtf8Length(text: CharSequence, start: Int, score: (Long) -> Unit) {
    var index = start
    while (index < text.length) {
        val char = text[index++]
        val bytes =
            when {
                char.code < 0x80 -> 1L
                char.code < 0x800 -> 2L
                char.isHighSurrogate() && index < text.length && text[index].isLowSurrogate() -> {
                    index++
                    4L
                }
                // The JVM's UTF-8 encoder replaces an unpaired surrogate with '?'.
                char.isSurrogate() -> UNPAIRED_SURROGATE_BYTES
                else -> 3L
            }
        score(bytes)
    }
}

/** Liquid's `assign_score_of`, with a finite score for cyclic host collections. */
private fun scoreAssignedValue(value: Any?, addScore: (Long) -> Unit) {
    val active = IdentityHashMap<Any, Unit>()
    val score =
        DeepRecursiveFunction<Any?, Unit> { item ->
            if (item is String) {
                forEachUtf8Length(item, 0, addScore)
                return@DeepRecursiveFunction
            }
            addScore(ASSIGN_UNIT_SCORE)
            // A reference to an ancestor costs one point. Shared children in separate branches
            // still contribute their full score each time they occur.
            if (item == null || active.containsKey(item)) return@DeepRecursiveFunction
            val children =
                when (item) {
                    is List<*> -> item.iterator()
                    is Array<*> -> item.iterator()
                    is Map<*, *> ->
                        item.entries
                            .asSequence()
                            .flatMap { sequenceOf(it.key, it.value) }
                            .iterator()
                    else -> return@DeepRecursiveFunction
                }
            active[item] = Unit
            for (child in children) callRecursive(child)
            active.remove(item)
        }
    score(value)
}
