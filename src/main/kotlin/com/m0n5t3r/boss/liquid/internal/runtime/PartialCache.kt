package com.m0n5t3r.boss.liquid.internal.runtime

import com.m0n5t3r.boss.liquid.LiquidFileSystem
import com.m0n5t3r.boss.liquid.LiquidRenderException
import com.m0n5t3r.boss.liquid.internal.syntax.RootNode
import com.m0n5t3r.boss.liquid.internal.syntax.parseTemplate
import com.m0n5t3r.boss.liquid.internal.syntax.scanTemplate

/**
 * Reads and parses partials for one render call, like Liquid's `cached_partials` register. Every
 * context of the call, isolated ones included, shares it.
 */
internal class PartialCache(private val fileSystem: LiquidFileSystem?) {
    private val partials = HashMap<String, RootNode>()

    fun load(name: String, line: Int): RootNode =
        partials.getOrPut(name) {
            val files =
                fileSystem
                    ?: throw LiquidRenderException(
                        "This liquid context does not allow includes.",
                        line,
                    )
            val source =
                files.read(name) ?: throw LiquidRenderException("Could not find asset $name", line)
            parseTemplate(scanTemplate(source))
        }
}
