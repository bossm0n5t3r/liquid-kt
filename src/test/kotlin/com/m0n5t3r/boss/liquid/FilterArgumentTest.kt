package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Error messages match the reference Ruby Liquid 5.14 without its "Liquid error: " prefix.
class FilterArgumentTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun renderError(source: String): LiquidRenderException =
        assertFailsWith<LiquidRenderException> {
            render(
                source,
                mapOf(
                    "list" to listOf(1, 2),
                    "mixed" to listOf(1, "a"),
                    "nested" to listOf(listOf(1)),
                ),
            )
        }

    @Test
    fun `arity counts the input like Ruby`() {
        assertEquals(
            "wrong number of arguments (given 1, expected 2)",
            renderError("{{ \"a\" | append }}").message,
        )
        assertEquals(
            "wrong number of arguments (given 4, expected 1..3)",
            renderError("{{ \"a\" | truncate: 1, \"x\", 3 }}").message,
        )
        assertEquals(
            "wrong number of arguments (given 2, expected 1)",
            renderError("{{ 1 | abs: 2 }}").message,
        )
    }

    @Test
    fun `invalid arguments raise Liquid argument errors`() {
        assertEquals("invalid integer", renderError("{{ \"abc\" | slice: 1.5 }}").message)
        assertEquals(
            "concat filter requires an array argument",
            renderError("{{ list | concat: \"x\" }}").message,
        )
        assertEquals(
            "cannot select the property 'x'",
            renderError("{{ list | where: \"x\" }}").message,
        )
        assertEquals(
            "cannot select the property 'x'",
            renderError("{{ nested | map: \"x\" }}").message,
        )
        assertEquals(
            "cannot sort values of incompatible types",
            renderError("{{ mixed | sort }}").message,
        )
    }

    @Test
    fun `filter errors report the filter line`() {
        val error = assertFailsWith<LiquidRenderException> { render("a\n{{ 'x'\n | append }}") }
        assertEquals(3, error.line)
    }

    @Test
    fun `keyword arguments arrive as a trailing hash`() {
        assertEquals("false", render("{{ false | default: 'd', allow_false: true }}"))
        assertEquals("d", render("{{ false | default: 'd', allow_false: false }}"))
        // Without a positional value the hash itself becomes the fallback, as in Ruby.
        assertEquals("{\"allow_false\"=>true}", render("{{ nil | default: allow_false: true }}"))
        assertEquals(
            "wrong number of arguments (given 3, expected 2)",
            renderError("{{ 'a' | append: 'b', x: 1 }}").message,
        )
    }

    @Test
    fun `unknown filters keep the input and ignore keyword arguments`() {
        assertEquals("a", render("{{ 'a' | missing: 1, key: undefined.value }}"))
    }

    @Test
    fun `assign accepts the new filters`() {
        assertEquals(
            "3|c,b,a",
            render(
                "{% assign parts = 'a,b,c' | split: ',' %}{{ parts | size }}|" +
                    "{% assign reversed = parts | reverse %}{{ reversed | join: ',' }}"
            ),
        )
    }
}
