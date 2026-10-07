package com.m0n5t3r.liquid.internal.runtime.drop

import com.m0n5t3r.liquid.LiquidDrop
import java.math.BigInteger

internal class ForLoopDrop(private val length: Int, private val parent: Any?) : LiquidDrop {
    private var index = 0
    private var largeLength: BigInteger? = null
    private var largeIndex = BigInteger.ZERO

    constructor(
        length: BigInteger,
        parent: Any?,
    ) : this(if (length.bitLength() <= 31) length.toInt() else 0, parent) {
        if (length.bitLength() > 31) largeLength = length
    }

    fun advance() {
        if (largeLength == null) index++ else largeIndex += BigInteger.ONE
    }

    override fun get(key: Any?): Any? =
        if (largeLength != null) largeProperty(key)
        else
            when (key) {
                "index" -> index + 1
                "index0" -> index
                "rindex" -> length - index
                "rindex0" -> length - index - 1
                "first" -> index == 0
                "last" -> index == length - 1
                "length" -> length
                "parentloop" -> parent
                else -> null
            }

    private fun largeProperty(key: Any?): Any? {
        val length = largeLength ?: return null
        return when (key) {
            "index" -> largeIndex + BigInteger.ONE
            "index0" -> largeIndex
            "rindex" -> length - largeIndex
            "rindex0" -> length - largeIndex - BigInteger.ONE
            "first" -> largeIndex == BigInteger.ZERO
            "last" -> largeIndex == length - BigInteger.ONE
            "length" -> length
            "parentloop" -> parent
            else -> null
        }
    }
}
