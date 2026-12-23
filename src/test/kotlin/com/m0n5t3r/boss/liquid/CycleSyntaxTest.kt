package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CycleSyntaxTest {
    private fun assertParseError(source: String, line: Int) {
        val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
        assertEquals(line, error.line)
    }

    @Test
    fun `empty cycle list is rejected`() {
        assertParseError("{% cycle %}", line = 1)
    }

    @Test
    fun `missing named value after colon is rejected`() {
        assertParseError("{% cycle g: %}", line = 1)
    }

    @Test
    fun `double comma is rejected`() {
        assertParseError("{% cycle \"a\",, \"b\" %}", line = 1)
    }

    @Test
    fun `filter in cycle value is rejected`() {
        assertParseError("{% cycle \"a\" | upcase, \"b\" %}", line = 1)
    }

    @Test
    fun `comparison in cycle value is rejected`() {
        assertParseError("{% cycle 1 == 1, \"b\" %}", line = 1)
    }

    @Test
    fun `remainder else after cycle is rejected`() {
        assertParseError("{% cycle \"a\" %}{% else %}", line = 1)
    }

    @Test
    fun `closing endcycle tag is rejected`() {
        assertParseError("{% cycle \"a\" %}{% endcycle %}", line = 1)
    }

    @Test
    fun `trailing comma is accepted`() {
        assertEquals(
            "a",
            LiquidTemplate.compile("{% cycle \"a\", \"b\", %}").render(),
        )
    }

    @Test
    fun `trailing comma still shares counter across tags`() {
        assertEquals(
            "ab",
            LiquidTemplate.compile("{% cycle \"a\", \"b\", %}{% cycle \"a\", \"b\", %}").render(),
        )
    }

    @Test
    fun `multiline cycle preserves physical token error lines`() {
        assertParseError(
            "first\nsecond\n{% cycle \"a\",\n1 == 1 %}",
            line = 4,
        )
    }

    @Test
    fun `multiline cycle renders correctly`() {
        assertEquals(
            "first\na\nb",
            LiquidTemplate.compile("first\n{% cycle \"a\",\n\"b\" %}\n{% cycle \"a\", \"b\" %}")
                .render(),
        )
    }

    @Test
    fun `unnamed identifier values are variables not string literals`() {
        // Unquoted identifiers in cycle values are parsed as variables, so they render empty
        // when undefined and do not share the counter with a string-literal cycle.
        assertEquals(
            "a",
            LiquidTemplate.compile("{% cycle \"a\", \"b\" %}{% cycle a, b %}").render(),
        )
    }

    @Test
    fun `range expression is allowed as a cycle value`() {
        assertEquals(
            "1..3",
            LiquidTemplate.compile("{% cycle (1..3), \"x\" %}").render(),
        )
    }

    @Test
    fun `variable-bound range shares by expression rather than evaluated value`() {
        assertEquals(
            "1..3x",
            LiquidTemplate.compile("{% cycle (s..e), \"x\" %}{% cycle (s..e), \"x\" %}")
                .render(mapOf("s" to 1, "e" to 3)),
        )
        assertEquals(
            "1..3x",
            LiquidTemplate.compile("{% cycle (s..e), 'x' %}{% cycle ( s .. e ), 'x' %}")
                .render(mapOf("s" to 1, "e" to 3)),
        )
        assertEquals(
            "1..31..3",
            LiquidTemplate.compile("{% cycle (s..e), 'x' %}{% cycle (s..t), 'x' %}")
                .render(mapOf("s" to 1, "e" to 3, "t" to 3)),
        )
        assertEquals(
            "1..31..3",
            LiquidTemplate.compile("{% cycle (s..3), 'x' %}{% cycle (s..03), 'x' %}")
                .render(mapOf("s" to 1)),
        )
    }
}
