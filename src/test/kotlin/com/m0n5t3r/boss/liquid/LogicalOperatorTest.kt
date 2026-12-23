package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LogicalOperatorTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun condition(expression: String, env: Map<String, Any?> = emptyMap()): String =
        render("{% if $expression %}T{% else %}F{% endif %}", env)

    @Test
    fun `and and or follow Liquid truthiness`() {
        assertEquals("T", condition("true and true"))
        assertEquals("F", condition("true and false"))
        assertEquals("F", condition("nil and true"))
        assertEquals("T", condition("false or true"))
        assertEquals("T", condition("nil or 0"))
        assertEquals("T", condition("'' and 0"))
        assertEquals("F", condition("missing or nil"))
    }

    @Test
    fun `chains group from the right without precedence`() {
        assertEquals("T", condition("true and false or true"))
        assertEquals("F", condition("false and true or true"))
        assertEquals("T", condition("true or false and false"))
        assertEquals("F", condition("false or true and false"))
    }

    @Test
    fun `a or b and c matches the reference truth table`() {
        for (a in listOf(true, false)) {
            for (b in listOf(true, false)) {
                for (c in listOf(true, false)) {
                    val expected = if (a || (b && c)) "T" else "F"
                    assertEquals(
                        expected,
                        condition("a or b and c", mapOf("a" to a, "b" to b, "c" to c)),
                        "a=$a b=$b c=$c",
                    )
                }
            }
        }
    }

    @Test
    fun `long chains mix comparisons and lookups`() {
        val env =
            mapOf(
                "a" to emptyList<Any?>(),
                "b" to mapOf("news" to false, "social" to true, "follow" to false),
                "d" to true,
            )
        assertEquals(
            "T",
            condition("a.size > 0 or b.news or b.social and d == true or b.follow", env),
        )
        assertEquals(
            "T",
            condition(
                "a == 'and' and b == 'or' and c == 'x and y' and d == 'y or z'",
                mapOf("a" to "and", "b" to "or", "c" to "x and y", "d" to "y or z"),
            ),
        )
    }

    @Test
    fun `chains may span lines inside a tag`() {
        assertEquals(
            "YES",
            render(
                "{% if a > 0\n  or b\n  or c\n  and d == true\n  or e\n%}YES{% endif %}",
                mapOf("a" to 0, "b" to false, "c" to true, "d" to true, "e" to false),
            ),
        )
    }

    @Test
    fun `right side is skipped once the result is decided`() {
        // A comparison error on the right proves whether it was evaluated.
        assertEquals("F", condition("false and 1 < 'x'"))
        assertEquals("T", condition("true or 1 < 'x'"))
        assertFailsWith<LiquidRenderException> { condition("true and 1 < 'x'") }
        assertFailsWith<LiquidRenderException> { condition("false or 1 < 'x'") }
    }

    @Test
    fun `operands use drop values for truthiness`() {
        val falseDrop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = false
            }
        val env = mapOf("flag" to falseDrop)
        assertEquals("F", condition("flag and true", env))
        assertEquals("T", condition("flag or true", env))
    }

    @Test
    fun `empty guards combine with and`() {
        assertEquals(
            "Anonymous",
            render(
                "{% if user != empty and user.name != empty %}{{ user.name }}{% else %}Anonymous{% endif %}",
                mapOf("user" to mapOf("name" to "")),
            ),
        )
    }

    @Test
    fun `logical operators work in unless and elsif`() {
        assertEquals("yes", render("{% unless a and b %}yes{% endunless %}", mapOf("a" to true)))
        assertEquals("2", render("{% if false %}1{% elsif nil or 1 > 0 %}2{% endif %}"))
    }

    @Test
    fun `forloop metadata combines with and`() {
        assertEquals(
            "START 1.1 1.2 2.1 2.2 END",
            render(
                "{% for i in (1..2) %}{% for j in (1..2) %}" +
                    "{% if i == 1 and forloop.first %}START {% endif %}{{ i }}.{{ j }} " +
                    "{% if i == 2 and forloop.last %}END{% endif %}{% endfor %}{% endfor %}"
            ),
        )
    }

    @Test
    fun `logical operators are limited to conditions`() {
        assertFailsWith<LiquidParseException> { render("{{ a and b }}") }
        assertFailsWith<LiquidParseException> { render("{% assign x = a or b %}") }
    }

    @Test
    fun `logical operators require operands on both sides`() {
        for (source in
            listOf(
                "{% if a and %}{% endif %}",
                "{% if a or %}{% endif %}",
                "{% if and a %}{% endif %}",
                "{% if a and or b %}{% endif %}",
            )) {
            assertFailsWith<LiquidParseException>(source) { render(source) }
        }
    }
}
