package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

// Liquid scores for acyclic values were checked against Ruby Liquid 5.14.
class ResourceLimitsTest {
    private val environment =
        mapOf(
            "a" to listOf(1, 2, 3),
            "arr" to listOf(1, "ab", listOf(2)),
            "h" to mapOf("k" to "vv"),
        )
    private val files =
        LiquidFileSystem.of(mapOf("p" to "{% for i in (1..2) %}x{% endfor %}", "q" to "x"))

    private fun render(
        source: String,
        limits: LiquidResourceLimits = LiquidResourceLimits(),
        usage: LiquidResourceUsage = LiquidResourceUsage(),
    ): String =
        LiquidTemplate.compile(source)
            .render(environment, fileSystem = files, resourceLimits = limits, resourceUsage = usage)

    /** The render and assign scores of rendering [source] without limits. */
    private fun scores(source: String): Pair<Long, Long> {
        val usage = LiquidResourceUsage()
        render(source, usage = usage)
        return usage.renderScore to usage.assignScore
    }

    private fun exceeded(source: String, limits: LiquidResourceLimits): LiquidException =
        assertFailsWith<LiquidResourceLimitException> { render(source, limits) }

    @Test
    fun `each block body scores its nodes`() {
        assertEquals(2L to 0L, scores("{{1}}{{2}}"))
        assertEquals(3L to 0L, scores("{% case 1 %}{% when 1 %}x{% when 1 %}y{% endcase %}"))
        assertEquals(3L to 0L, scores("{% case 2 %} {% when 1 %}a{% else %}b {{ 1 }}{% endcase %}"))
        assertEquals(3L to 0L, scores("{% unless true %}a{% else %}bb{{1}}{% endunless %}"))
        assertEquals(4L to 0L, scores("{% for i in a %}{{ i }}{% endfor %}"))
    }

    @Test
    fun `comments, empty raw and emptied text are nodes too`() {
        assertEquals(3L to 0L, scores("a{% comment %}x{% endcomment %}b"))
        assertEquals(5L to 0L, scores("a{% # x %}b{% doc %}{% enddoc %}{% raw %}{% endraw %}"))
        assertEquals(3L to 1L, scores("a {%- assign x = 1 -%} b"))
        assertEquals(3L to 0L, scores("{{ 'a' -}}  {{ 'b' }}"))
        assertEquals(3L to 0L, scores("{% liquid\n# note\ncomment\nx\nendcomment\necho 1\n%}"))
    }

    @Test
    fun `a liquid tag and blank bodies score like Liquid`() {
        assertEquals(2L to 1L, scores("{% liquid\nassign x = 1\necho x\n%}"))
        assertEquals(2L to 1L, scores("{% if true %} {% assign x = 1 %} {% endif %}"))
    }

    @Test
    fun `an elsif is a branch, not a block`() {
        assertEquals(3L to 0L, scores("{% if false %}a{% elsif true %}b c{{ 1 }}{% endif %}"))
        assertEquals(
            2L to 0L,
            scores("{% if false %}a{% elsif false %}b{% elsif true %}c c{% else %}d{% endif %}"),
        )
        assertEquals(3L to 0L, scores("{% unless true %}a{% elsif true %}b{{ 1 }}{% endunless %}"))
    }

    @Test
    fun `a range loop scores each value it takes`() {
        assertEquals(4L to 0L, scores("{% for i in (1..3) %}{{ i }}{% break %}{% endfor %}"))
        assertEquals(7L to 0L, scores("{% for i in (1..3) reversed %}{{ i }}{% endfor %}"))
        assertEquals(
            11L to 0L,
            scores(
                "{% for i in (1..3) %}{% if i == 2 %}{% continue %}{% endif %}{{ i }}{% endfor %}"
            ),
        )
        assertEquals(
            "89",
            render(
                "{% for i in (1..10) offset:7 limit:2 %}{{ i }}{% endfor %}",
                LiquidResourceLimits(renderScoreLimit = 5),
            ),
        )
        assertEquals(
            7L to 0L,
            scores("{% tablerow i in (1..3) cols:2 %}{{ i }}{% endtablerow %}"),
        )
    }

    @Test
    fun `assigned values score their size`() {
        assertEquals(
            3L to 16L,
            scores("{% assign a = 'héllo' %}{% assign b = arr %}{% assign c = h %}"),
        )
        assertEquals(3L to 8L, scores("{% capture c %}héllo{{ 'xy' }}{% endcapture %}"))
        // Like Liquid, a capture measures whichever buffer is written, even an ifchanged's.
        assertEquals(
            3L to 2L,
            scores("{% capture c %}{% ifchanged %}ab{% endifchanged %}{% endcapture %}"),
        )
    }

    @Test
    fun `assignments are scored only when needed`() {
        val unread =
            object : AbstractList<Any?>() {
                override val size = 1

                override fun get(index: Int): Any = error("The list should not be read")
            }
        val template = LiquidTemplate.compile("{% assign result = value %}ok")
        assertEquals(
            "ok",
            template.render(
                mapOf("value" to unread),
                resourceLimits = LiquidResourceLimits(renderScoreLimit = 2),
            ),
        )
    }

    @Test
    fun `assignment scoring handles cycles and counts shared children per occurrence`() {
        val cycle = mutableListOf<Any?>()
        cycle.add(cycle)
        val env = mapOf("value" to listOf(cycle, cycle))
        val template = LiquidTemplate.compile("{% assign result = value %}")
        val usage = LiquidResourceUsage()
        assertEquals(
            "",
            template.render(env, resourceLimits = LiquidResourceLimits(), resourceUsage = usage),
        )
        assertEquals(5L, usage.assignScore)
        assertFailsWith<LiquidResourceLimitException> {
            template.render(env, resourceLimits = LiquidResourceLimits(assignScoreLimit = 4))
        }
    }

    @Test
    fun `assignment scoring handles deeply nested host lists`() {
        val value = (1..10_000).fold(0 as Any) { child, _ -> listOf(child) }
        val usage = LiquidResourceUsage()
        LiquidTemplate.compile("{% assign result = value %}")
            .render(
                mapOf("value" to value),
                resourceLimits = LiquidResourceLimits(),
                resourceUsage = usage,
            )
        assertEquals(10_001L, usage.assignScore)
    }

    @Test
    fun `assignment scoring stops visiting values once a limit is exceeded`() {
        val items =
            object : AbstractList<Int>() {
                override val size = 100

                override fun get(index: Int): Int {
                    check(index == 0) { "The score exceeds the limit after the first element" }
                    return 0
                }
            }
        val template = LiquidTemplate.compile("{% assign result = value %}")
        for (limits in
            listOf(
                LiquidResourceLimits(assignScoreLimit = 1),
                LiquidResourceLimits(cumulativeAssignScoreLimit = 1),
            )) {
            val usage = LiquidResourceUsage()
            assertFailsWith<LiquidResourceLimitException> {
                template.render(
                    mapOf("value" to items),
                    resourceLimits = limits,
                    resourceUsage = usage,
                )
            }
            assertEquals(2L, usage.assignScore)
            assertEquals(2L, usage.cumulativeAssignScore)
        }
    }

    @Test
    fun `an assigned string stops scoring at the UTF-8 sequence that exceeds the limit`() {
        val usage = LiquidResourceUsage()
        assertFailsWith<LiquidResourceLimitException> {
            render("{% assign a = 'aérest' %}", LiquidResourceLimits(assignScoreLimit = 2), usage)
        }
        assertEquals(3L, usage.assignScore)
    }

    @Test
    fun `each partial starts the scores over but not the cumulative score`() {
        val usage = LiquidResourceUsage()
        assertEquals("xxxx", render("{% render 'p' %}{% include 'p' %}", usage = usage))
        assertEquals(5L, usage.renderScore)
        assertEquals(12L, usage.cumulativeRenderScore)
    }

    @Test
    fun `the render length counts UTF-8 bytes`() {
        val error = exceeded("{{ 'héllo' }}", LiquidResourceLimits(renderLengthLimit = 5))
        assertEquals("Memory limits exceeded", error.message)
        assertIs<LiquidRenderException>(error)
        assertEquals("héllo", render("{{ 'héllo' }}", LiquidResourceLimits(renderLengthLimit = 6)))
        exceeded(
            "{% tablerow i in (1..3) %}{{ i }}{% endtablerow %}",
            LiquidResourceLimits(renderLengthLimit = 60),
        )
    }

    @Test
    fun `UTF-8 scoring handles unpaired and split surrogate pairs`() {
        val high = "\uD83D"
        val low = "\uDE00"
        val env = mapOf("high" to high, "low" to low)
        val lone = LiquidTemplate.compile("{{ high }}")
        assertEquals(
            high,
            lone.render(env, resourceLimits = LiquidResourceLimits(renderLengthLimit = 1)),
        )
        val pair = LiquidTemplate.compile("{{ high }}{{ low }}")
        assertEquals(
            high + low,
            pair.render(env, resourceLimits = LiquidResourceLimits(renderLengthLimit = 4)),
        )
        assertFailsWith<LiquidResourceLimitException> {
            pair.render(env, resourceLimits = LiquidResourceLimits(renderLengthLimit = 3))
        }
        val usage = LiquidResourceUsage()
        LiquidTemplate.compile(
                "{% assign x = high %}{% assign y = low %}{% capture z %}{{ high }}{{ low }}{% endcapture %}"
            )
            .render(
                env,
                resourceLimits = LiquidResourceLimits(assignScoreLimit = 6),
                resourceUsage = usage,
            )
        assertEquals(6L, usage.assignScore)
    }

    @Test
    fun `captured output counts as assigned, not as rendered`() {
        exceeded("{% assign a = 'héllo' %}", LiquidResourceLimits(assignScoreLimit = 5))
        assertEquals(
            "",
            render("{% assign a = 'héllo' %}", LiquidResourceLimits(assignScoreLimit = 6)),
        )
        assertEquals(
            "héllo",
            render(
                "{% capture c %}{{ 'héllo' }}{% endcapture %}{{ c }}",
                LiquidResourceLimits(renderLengthLimit = 6, assignScoreLimit = 6),
            ),
        )
    }

    @Test
    fun `the render score limit is exclusive`() {
        val source = "{% for i in (1..3) %}{{ i }}{% endfor %}"
        assertEquals("123", render(source, LiquidResourceLimits(renderScoreLimit = 7)))
        val error = exceeded(source, LiquidResourceLimits(renderScoreLimit = 6))
        assertEquals(1, error.line)
    }

    @Test
    fun `cumulative scores carry over renders that share a usage`() {
        val limits = LiquidResourceLimits(cumulativeRenderScoreLimit = 5)
        val usage = LiquidResourceUsage()
        val source = "{% for i in (1..2) %}{% endfor %}"
        assertEquals("", render(source, limits, usage))
        assertEquals(3L, usage.cumulativeRenderScore)
        assertFailsWith<LiquidResourceLimitException> { render(source, limits, usage) }
        assertEquals(6L, usage.cumulativeRenderScore)
        // A render that starts over a cumulative limit fails before it scores anything.
        assertFailsWith<LiquidResourceLimitException> { render(source, limits, usage) }
        assertEquals(0L, usage.renderScore)
        assertEquals(6L, usage.cumulativeRenderScore)
        // Without a shared usage, each render starts its cumulative scores from zero.
        assertEquals("", render(source, limits))
    }
}
