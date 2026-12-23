package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CaseScopeTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `assignments in case when and else persist without mutating environment`() {
        val source =
            "{% case x %}{% when 1 %}{% assign y = 'one' %}{% else %}{% assign y = 'other' %}{% endcase %}{{ y }}"
        for ((value, expected) in listOf(1 to "one", 2 to "other")) {
            val env = mutableMapOf<String, Any?>("y" to "old", "x" to value)
            assertEquals(expected, render(source, env))
            assertEquals("old", env["y"])
        }
    }

    @Test
    fun `skipped case branches have no assignment or capture side effects`() {
        assertEquals(
            "good|",
            render(
                "{% case x %}{% when 2 %}{% assign y = 'bad' %}{% capture z %}bad{% endcapture %}" +
                    "{% when 1 %}{% assign y = 'good' %}{% endcase %}{{ y }}|{{ z }}",
                mapOf("x" to 1, "y" to "old"),
            ),
        )
    }

    @Test
    fun `capture inside case persists and case inside capture contributes only selected output`() {
        assertEquals(
            "one|case-inside",
            render(
                "{% case x %}{% when 1 %}{% capture a %}one{% endcapture %}{% endcase %}{{ a }}|" +
                    "{% capture b %}{% case x %}{% when 1 %}case-inside{% when 2 %}ignored{% endcase %}{% endcapture %}{{ b }}",
                mapOf("x" to 1),
            ),
        )
    }

    @Test
    fun `case shares loop scope and preserves scoped variable precedence`() {
        assertEquals(
            "1,2,3|saved",
            render(
                "{% for i in (1..3) %}{% case i %}{% when 1 %}{% assign i = 'saved' %}{% endcase %}" +
                    "{{ i }}{% unless forloop.last %},{% endunless %}{% endfor %}|{{ i }}"
            ),
        )
    }

    @Test
    fun `loop inside case restores its outer environment bindings`() {
        assertEquals(
            "12|outer|",
            render(
                "{% case x %}{% when 1 %}{% for i in (1..2) %}{{ i }}{% endfor %}{% endcase %}" +
                    "|{{ i }}|{{ forloop }}",
                mapOf("x" to 1, "i" to "outer"),
            ),
        )
    }

    @Test
    fun `case branch loop continuation survives the branch boundary`() {
        assertEquals(
            "12|34",
            render(
                "{% case x %}{% when 1 %}{% for i in (1..4) limit:2 %}{{ i }}{% endfor %}" +
                    "{% endcase %}|{% for i in (1..4) offset:continue %}{{ i }}{% endfor %}",
                mapOf("x" to 1),
            ),
        )
    }

    @Test
    fun `repeated renders select fresh branches and reset assigned values`() {
        val template =
            LiquidTemplate.compile(
                "{{ y }}|{% case x %}{% when 1 %}{% assign y = value %}{% endcase %}{{ y }}"
            )
        assertEquals("|open", template.render(mapOf("x" to 1, "value" to "open")))
        assertEquals("|", template.render(mapOf("x" to 2)))
        assertEquals("old|old", template.render(mapOf("x" to 2, "y" to "old")))
    }

    @Test
    fun `failed selected branch leaves no loop or assignment state in the next render`() {
        val template =
            LiquidTemplate.compile(
                "{% case skip %}{% when false %}{% for i in (1..2) %}{% assign y = i %}" +
                    "{{ 1 | divided_by: divisor }}{% endfor %}{% endcase %}[{{ y }}|{{ i }}]"
            )
        assertFailsWith<LiquidRenderException> {
            template.render(mapOf("divisor" to 0, "skip" to false))
        }
        assertEquals("[|]", template.render(mapOf("skip" to true)))
        assertEquals("11[2|]", template.render(mapOf("divisor" to 1, "skip" to false)))
    }

    @Test
    fun `subject re-evaluation observes assignment changes inside the case`() {
        assertEquals(
            "one-two",
            render(
                "{% assign x = 1 %}{% case x %}{% when 1 %}one-{% assign x = 2 %}" +
                    "{% when 2 %}two{% endcase %}"
            ),
        )
    }

    @Test
    fun `caller map is unchanged by case assignments captures and loops`() {
        val source =
            "{% case x %}{% when 1 %}{% assign a = 1 %}{% capture b %}2{% endcapture %}" +
                "{% for i in (1..2) %}{% assign c = i %}{% endfor %}{% endcase %}"
        val env = mutableMapOf<String, Any?>("x" to 1, "a" to "old", "b" to "old", "c" to "old")
        render(source, env)
        assertEquals("old", env["a"])
        assertEquals("old", env["b"])
        assertEquals("old", env["c"])
    }
}
