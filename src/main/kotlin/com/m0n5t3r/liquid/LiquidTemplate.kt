package com.m0n5t3r.liquid

import com.m0n5t3r.liquid.internal.runtime.ResourceTracker
import com.m0n5t3r.liquid.internal.runtime.render
import com.m0n5t3r.liquid.internal.syntax.RootNode
import com.m0n5t3r.liquid.internal.syntax.parseTemplate
import com.m0n5t3r.liquid.internal.syntax.scanTemplate
import java.time.Clock

class LiquidTemplate private constructor(private val root: RootNode) {
    /**
     * Renders the template. [clock] supplies the current time and the local time zone that the
     * `date` filter uses for `now`, `today` and dates written without a zone. [fileSystem] supplies
     * the partials that `include` and `render` name; without one, those tags fail when rendered.
     * Each partial is read and parsed at most once per call. [resourceLimits] bounds the render's
     * work and output; [resourceUsage] collects its scores, and keeps cumulative scores across the
     * renders it is passed to. Without it, each call starts a new usage.
     */
    @JvmOverloads
    fun render(
        environment: Map<String, Any?> = emptyMap(),
        clock: Clock = Clock.systemDefaultZone(),
        fileSystem: LiquidFileSystem? = null,
        resourceLimits: LiquidResourceLimits? = null,
        resourceUsage: LiquidResourceUsage? = null,
    ): String {
        val resources = resourceLimits?.let { ResourceTracker(it, resourceUsage) }
        return render(root, environment, clock, fileSystem, resources)
    }

    companion object {
        @JvmStatic
        fun compile(source: String): LiquidTemplate =
            LiquidTemplate(parseTemplate(scanTemplate(source)))
    }
}
