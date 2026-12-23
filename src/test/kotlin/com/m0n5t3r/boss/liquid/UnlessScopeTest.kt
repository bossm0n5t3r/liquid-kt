package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UnlessScopeTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `assignments in unless elsif and else persist without mutating environment`() {
        val source =
            "{% unless first %}{% assign x = 'unless' %}{% elsif second %}{% assign x = 'elsif' %}{% else %}{% assign x = 'else' %}{% endunless %}{{ x }}"
        for ((first, second, expected) in
            listOf(
                Triple(false, true, "unless"),
                Triple(true, true, "elsif"),
                Triple(true, false, "else"),
            )) {
            val env = mutableMapOf<String, Any?>("x" to "old", "first" to first, "second" to second)
            assertEquals(expected, render(source, env))
            assertEquals("old", env["x"])
        }
    }

    @Test
    fun `skipped unless branches have no assignment or capture side effects`() {
        assertEquals(
            "old|",
            render(
                "{% unless true %}{% assign x = 'bad' %}{% capture y %}bad{% endcapture %}{% elsif false %}{% assign x = 'bad' %}{% endunless %}{{ x }}|{{ y }}",
                mapOf("x" to "old"),
            ),
        )
    }

    @Test
    fun `capture inside unless persists and unless inside capture contributes only selected output`() {
        assertEquals(
            "open|closed",
            render(
                "{% unless false %}{% capture x %}open{% endcapture %}{% endunless %}{{ x }}|{% capture y %}{% unless true %}wrong{% else %}closed{% endunless %}{% endcapture %}{{ y }}"
            ),
        )
    }

    @Test
    fun `unless shares loop scope and preserves scoped variable precedence`() {
        assertEquals(
            "1,2,3|saved",
            render(
                "{% for i in (1..3) %}{% unless false %}{% assign i = 'saved' %}{{ i }}{% unless forloop.last %},{% endunless %}{% endunless %}{% endfor %}|{{ i }}"
            ),
        )
    }

    @Test
    fun `loop inside unless restores its outer environment bindings`() {
        assertEquals(
            "12|outer|",
            render(
                "{% unless false %}{% for i in (1..2) %}{{ i }}{% endfor %}{% endunless %}|{{ i }}|{{ forloop }}",
                mapOf("i" to "outer"),
            ),
        )
    }

    @Test
    fun `unless branch loop continuation survives the branch boundary`() {
        assertEquals(
            "12|34",
            render(
                "{% unless false %}{% for i in (1..4) limit:2 %}{{ i }}{% endfor %}{% endunless %}|{% for i in (1..4) offset:continue %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `repeated renders select fresh branches and reset assigned values`() {
        val template =
            LiquidTemplate.compile(
                "{{ x }}|{% unless blocked %}{% assign x = value %}{% endunless %}{{ x }}"
            )
        assertEquals("|open", template.render(mapOf("blocked" to false, "value" to "open")))
        assertEquals("|", template.render(mapOf("blocked" to true)))
        assertEquals("old|old", template.render(mapOf("blocked" to true, "x" to "old")))
    }

    @Test
    fun `failed selected branch leaves no loop or assignment state in the next render`() {
        val template =
            LiquidTemplate.compile(
                "{% unless skip %}{% for i in (1..2) %}{% assign x = i %}{{ 1 | divided_by: divisor }}{% endfor %}{% endunless %}[{{ x }}|{{ i }}]"
            )
        assertFailsWith<LiquidRenderException> { template.render(mapOf("divisor" to 0)) }
        assertEquals("[|]", template.render(mapOf("skip" to true)))
        assertEquals("11[2|]", template.render(mapOf("divisor" to 1)))
    }
}
