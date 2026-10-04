package com.m0n5t3r.liquid.internal.runtime.drop

import com.m0n5t3r.liquid.LiquidDrop

internal class ForLoopDrop(private val length: Int, private val parent: Any?) : LiquidDrop {
    var index = 0

    override fun get(key: Any?): Any? =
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
}
