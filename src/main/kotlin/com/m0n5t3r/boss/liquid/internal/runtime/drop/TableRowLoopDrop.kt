package com.m0n5t3r.boss.liquid.internal.runtime.drop

import com.m0n5t3r.boss.liquid.LiquidDrop
import java.math.BigInteger

/** Mirrors Liquid::TablerowloopDrop: position in the loop and in the current row. */
internal class TableRowLoopDrop(private val length: BigInteger, private val cols: BigInteger) :
    LiquidDrop {
    private var index = BigInteger.ZERO
    var col: BigInteger = BigInteger.ONE
        private set

    var row: BigInteger = BigInteger.ONE
        private set

    val colLast: Boolean
        get() = col == cols

    val last: Boolean
        get() = index == length - BigInteger.ONE

    fun advance() {
        index += BigInteger.ONE
        if (colLast) {
            col = BigInteger.ONE
            row += BigInteger.ONE
        } else {
            col += BigInteger.ONE
        }
    }

    override fun get(key: Any?): Any? =
        when (key) {
            "length" -> number(length)
            "col" -> number(col)
            "col0" -> number(col - BigInteger.ONE)
            "row" -> number(row)
            "index" -> number(index + BigInteger.ONE)
            "index0" -> number(index)
            "rindex" -> number(length - index)
            "rindex0" -> number(length - index - BigInteger.ONE)
            "first" -> index.signum() == 0
            "last" -> last
            "col_first" -> col == BigInteger.ONE
            "col_last" -> colLast
            else -> null
        }

    // Small values stay Int, like ForLoopDrop.
    private fun number(value: BigInteger): Any =
        if (value.bitLength() < Int.SIZE_BITS) value.toInt() else value
}
