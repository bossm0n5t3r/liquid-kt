package com.m0n5t3r.boss.liquid

import com.m0n5t3r.boss.liquid.internal.runtime.ResourceTracker
import com.m0n5t3r.boss.liquid.internal.runtime.render
import com.m0n5t3r.boss.liquid.internal.syntax.RootNode
import com.m0n5t3r.boss.liquid.internal.syntax.parseTemplate
import com.m0n5t3r.boss.liquid.internal.syntax.scanTemplate
import java.time.Clock

class LiquidTemplate
private constructor(
    private val root: RootNode,
    private val lineNumbers: Boolean,
) {
    /**
     * Renders the template. [clock] supplies the current time and the local time zone that the
     * `date` filter uses for `now`, `today` and dates written without a zone. [fileSystem] supplies
     * the partials that `include` and `render` name; without one, those tags fail when rendered.
     * Successfully loaded partials are cached for the call. [resourceLimits] bounds the render's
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
    ): String = render(environment, clock, fileSystem, resourceLimits, resourceUsage, errors = null)

    /**
     * When [errors] is supplied, appends errors to it in rendering order and writes their Liquid
     * messages inline. If a resource limit is exceeded, returns only the limit error message.
     * Passing null uses the exception-throwing behavior of the other overload.
     */
    fun render(
        environment: Map<String, Any?> = emptyMap(),
        clock: Clock = Clock.systemDefaultZone(),
        fileSystem: LiquidFileSystem? = null,
        resourceLimits: LiquidResourceLimits? = null,
        resourceUsage: LiquidResourceUsage? = null,
        errors: MutableList<LiquidException>?,
    ): String {
        val resources = resourceLimits?.let { ResourceTracker(it, resourceUsage) }
        return render(root, environment, clock, fileSystem, resources, errors, lineNumbers)
    }

    companion object {
        @JvmStatic fun compile(source: String): LiquidTemplate = compile(source, lineNumbers = true)

        /** [lineNumbers] controls whether inline errors display their source location. */
        @JvmStatic
        fun compile(source: String, lineNumbers: Boolean): LiquidTemplate =
            LiquidTemplate(parseTemplate(scanTemplate(source)), lineNumbers)
    }
}
