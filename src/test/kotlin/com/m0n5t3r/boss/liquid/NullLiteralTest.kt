package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals

class NullLiteralTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `null renders like nil`() {
        assertEquals("", render("{{ null }}"))
        assertEquals("a|b", render("a|{{ null }}b"))
        assertEquals("5", render("{{ 5 | plus: null }}"))
        assertEquals("0..2", render("{{ (null..2) }}"))
    }

    @Test
    fun `null equals nil and missing values`() {
        assertEquals("T", render("{% if null == nil %}T{% endif %}"))
        assertEquals("T", render("{% if var == null %}T{% endif %}", mapOf("var" to null)))
        assertEquals("T", render("{% if missing == null %}T{% endif %}"))
        assertEquals("T", render("{% if var != null %}T{% endif %}", mapOf("var" to 1)))
        assertEquals("", render("{% if true == null %}?{% endif %}"))
        assertEquals("", render("{% if null == true %}?{% endif %}"))
        assertEquals("F", render("{% if null %}T{% else %}F{% endif %}"))
    }

    @Test
    fun `null cannot be ordered`() {
        for (expression in listOf("null <= 10", "null > 10", "10 < null", "0 <= null")) {
            assertEquals(
                "F",
                render("{% if $expression %}T{% else %}F{% endif %}"),
                expression,
            )
        }
    }

    @Test
    fun `null works as a case candidate`() {
        for (separator in listOf(", ", " or ")) {
            val source =
                "{% case condition %}{% when 1${separator}\"string\"${separator}null %}hit" +
                    "{% when 4 %}four{% endcase %}"
            assertEquals("hit", render(source, mapOf("condition" to null)), separator)
            assertEquals("hit", render(source, mapOf("condition" to "string")), separator)
            assertEquals("", render(source, mapOf("condition" to "other")), separator)
        }
    }

    @Test
    fun `null is a literal rather than a variable`() {
        assertEquals("", render("{{ null }}", mapOf("null" to "shadowed")))
        assertEquals("", render("{% assign value = null %}{{ value }}", mapOf("value" to 1)))
        assertEquals("empty", render("{% for item in null %}x{% else %}empty{% endfor %}"))
    }

    @Test
    fun `identifiers starting with null remain variables`() {
        assertEquals(
            "1|2",
            render("{{ nullable }}|{{ null_value }}", mapOf("nullable" to 1, "null_value" to 2)),
        )
    }
}
