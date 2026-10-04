package com.m0n5t3r.liquid

import com.m0n5t3r.liquid.internal.runtime.render
import com.m0n5t3r.liquid.internal.syntax.RootNode
import com.m0n5t3r.liquid.internal.syntax.parseTemplate
import com.m0n5t3r.liquid.internal.syntax.scanTemplate

class LiquidTemplate private constructor(private val root: RootNode) {
    fun render(environment: Map<String, Any?> = emptyMap()): String = render(root, environment)

    companion object {
        @JvmStatic
        fun compile(source: String): LiquidTemplate =
            LiquidTemplate(parseTemplate(scanTemplate(source)))
    }
}
