package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Messages come from the reference Ruby Liquid 5.14 in strict2 mode.
class ParseErrorMessageTest {
    private val cases =
        listOf(
            "{{ a b }}" to "Expected end_of_string but found id",
            "{{ x | upcase: , }}" to "[:comma, \",\"] is not a valid expression",
            "{{ 'oops }}" to "Unexpected character '",
            "{{ a & b }}" to "Unexpected character &",
            "{{ - 'x' - }}" to "[:dash, \"-\"] is not a valid expression",
            "{{ (1..) }}" to "[:close_round, \")\"] is not a valid expression",
            "{{ contains }}" to "[:comparison, \"contains\"] is not a valid expression",
            "{{ a = b }}" to "Unexpected character =",
            "{{ x[ }}" to "[:end_of_string] is not a valid expression",
            "{{ a | }}" to "Expected id but found end_of_string",
            "{% for %}{% endfor %}" to "Expected id but found end_of_string",
            "{% for x y %}{% endfor %}" to "For loops require an 'in' clause",
            "{% for x in y step: 2 %}{% endfor %}" to
                "Invalid attribute in for loop. Valid attributes are limit and offset",
            "{% for x in y 'hi' %}{% endfor %}" to "Expected end_of_string but found string",
            "{% if %}{% endif %}" to "[:end_of_string] is not a valid expression",
            "{% if x %}" to "'if' tag was never closed",
            "{% for x in y %}" to "'for' tag was never closed",
            "{% case x %}" to "'case' tag was never closed",
            "{% capture %}{% endcapture %}" to "Expected id but found end_of_string",
            "{% assign = x %}" to
                "Syntax Error in 'assign' - Valid syntax: assign [var] = [source]",
            "{% assign x ) = 1 %}" to
                "Syntax Error in 'assign' - Valid syntax: assign [var] = [source]",
            "{% assign 1 = 2 %}" to "Expected id but found number",
            "{% cycle %}" to
                "Syntax Error in 'cycle' - Valid syntax: cycle [name :] var [, var2, var3 ...]",
            "{% tablerow x in y %}" to "'tablerow' tag was never closed",
            // Outputs take no comparisons; conditions and tag operands take no filters.
            "{{ a == b }}" to "Expected end_of_string but found comparison",
            "{{ a contains b }}" to "Expected end_of_string but found comparison",
            "{{ a and b }}" to "Expected end_of_string but found id",
            "{{ x | f: a == b }}" to "Expected end_of_string but found comparison",
            "{% echo x == y %}" to "Expected end_of_string but found comparison",
            "{% if x | upcase %}{% endif %}" to "Expected end_of_string but found pipe",
            "{% unless x || y %}{% endunless %}" to "Expected end_of_string but found pipe",
            "{% if a and b | f %}{% endif %}" to "Expected end_of_string but found pipe",
            "{% for x in y | sort %}{% endfor %}" to "Expected end_of_string but found pipe",
            "{% for x in y limit: n | plus: 1 %}{% endfor %}" to
                "Expected end_of_string but found pipe",
            "{% tablerow x in y == 1 %}{% endtablerow %}" to
                "Expected end_of_string but found comparison",
            "{% render 'p', a: b | f %}" to "Expected end_of_string but found pipe",
        )

    @Test
    fun `parse errors use Liquid's wording`() {
        for ((source, message) in cases) {
            assertEquals(
                message,
                assertFailsWith<LiquidParseException>(source) { LiquidTemplate.compile(source) }
                    .message,
                source,
            )
        }
    }

    @Test
    fun `an empty colon and a trailing comma end filter arguments`() {
        assertEquals(
            "ABC|ab",
            LiquidTemplate.compile("{{ 'abc' | upcase: }}|{{ 'a' | append: 'b', }}").render(),
        )
    }

    @Test
    fun `expressions reject non-Ruby whitespace before an operand`() {
        for (source in listOf("{{ \u00a0x }}", "{% for \u00a0x in items %}{% endfor %}")) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals("Unexpected character \u00a0", error.message)
        }
    }

    @Test
    fun `bracket keys reject comparisons in outputs and conditions`() {
        for (source in listOf("{{ map[1 == 1] }}", "{% if map[1 == 1] %}yes{% endif %}")) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals("Expected close_square but found comparison", error.message)
        }
    }
}
