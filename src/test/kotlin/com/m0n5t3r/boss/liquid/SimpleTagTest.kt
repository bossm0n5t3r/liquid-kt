package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class SimpleTagTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun parseError(source: String): LiquidParseException =
        assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }

    @Test
    fun `raw outputs its body without parsing it`() {
        assertEquals("{{ x }}{% if %}", render("{% raw %}{{ x }}{% if %}{% endraw %}"))
        assertEquals(" a {{ b c", render("{% raw %} a {{ b {% endraw %}c"))
        assertEquals("{x}", render("{% raw %}{{% endraw %}x{% raw %}}{% endraw %}"))
        assertEquals(
            " {% raw %} {% endraw %}",
            render("{% raw %} {% raw %} {% {% endraw %}endraw %}"),
        )
    }

    @Test
    fun `raw body is not trimmed by its own delimiters`() {
        assertEquals("> inner <", render("> {%- raw -%} inner {%- endraw -%} <"))
        assertEquals("> inner  <", render("> {%- raw -%} inner {%- endraw %} <"))
        assertEquals("a ", render("{% raw %}a {% endraw %}{%- assign v = 1 -%}"))
    }

    @Test
    fun `raw rejects arguments and must be closed`() {
        assertEquals(
            "Syntax Error in 'raw' - Valid syntax: raw",
            parseError("{% raw x %}{% endraw %}").message,
        )
        val error = parseError("line1\n{% raw %}abc")
        assertEquals("'raw' tag was never closed", error.message)
        assertEquals(2, error.line)
    }

    @Test
    fun `lines after a raw body stay accurate`() {
        val error =
            assertFailsWith<LiquidRenderException> {
                render("{% raw %}a\nb{% endraw %}{{ 'x' | append }}")
            }
        assertEquals(2, error.line)
    }

    @Test
    fun `comment hides its body including invalid Liquid`() {
        assertEquals("ab", render("a{% comment %} {{ x {% if %} {% endcomment %}b"))
        assertEquals("y", render("{% comment %}x{% endcomment extra %}y"))
        assertEquals("ab", render("a {%- comment -%} x {%- endcomment -%} b"))
    }

    @Test
    fun `comment tracks nested comment and raw tags`() {
        assertEquals(
            "z",
            render("{% comment %}{% comment %}x{% endcomment %}y{% endcomment %}z"),
        )
        assertEquals(
            "ok",
            render("{% comment %}{% raw %}{% endcomment %}{% endraw %}{% endcomment %}ok"),
        )
        // An end tag inside an unclosed output belongs to that output's token.
        assertEquals("z", render("{% comment %}{{ x {% endcomment %}{% endcomment %}z"))
    }

    @Test
    fun `comment must be closed`() {
        assertEquals("'comment' tag was never closed", parseError("{% comment %}abc").message)
        assertEquals(
            "'raw' tag was never closed",
            parseError("{% comment %}{% raw %}{% endcomment %}").message,
        )
        assertEquals(
            "'comment' tag was never closed",
            parseError("{% comment %}{{ x {% endcomment %}").message,
        )
    }

    @Test
    fun `inline comment renders nothing`() {
        assertEquals("abc", render("a{% # note %}b{%#tight%}c"))
        assertEquals("ab", render("a{%- # trimmed -%} b"))
        assertEquals("x", render("{%\n  # one\n  # two\n%}x"))
        assertEquals("real", render("{% # assign x = 'ignored' %}{{ x }}", mapOf("x" to "real")))
    }

    @Test
    fun `inline comment requires a pound sign on every line`() {
        assertEquals(
            "Syntax error in tag '#' - Each line of comments must be prefixed by the '#' character",
            parseError("{% # ok\nnot ok %}").message,
        )
    }

    @Test
    fun `echo outputs an expression`() {
        assertEquals("HI", render("{% echo 'hi' | upcase %}"))
        assertEquals("x", render("{% echo %}x"))
        assertEquals("V!", render("{%- echo v -%} !", mapOf("v" to "V")))
    }

    @Test
    fun `echo rejects trailing markup like output`() {
        parseError("{% echo x y %}")
    }
}
