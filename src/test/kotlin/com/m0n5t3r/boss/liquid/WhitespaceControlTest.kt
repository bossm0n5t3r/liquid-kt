package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WhitespaceControlTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `output markers strip adjacent text`() {
        assertEquals("hi", render("  {{- 'hi' }}"))
        assertEquals("hi", render("{{ 'hi' -}}  "))
        assertEquals("hi", render("  {{- 'hi' -}}  "))
        assertEquals("hi", render("\n{{- 'hi' -}}\n"))
        assertEquals("<p>John</p>", render("<p>{{- 'John' -}}</p>"))
    }

    @Test
    fun `tag markers strip adjacent text`() {
        assertEquals("hi", render("  {%- assign x = 'hi' %}{{ x }}"))
        assertEquals("hi", render("{% assign x = 'hi' -%}  {{ x }}"))
        assertEquals("<p>yes</p>", render("<p>{%- if true -%}yes{%- endif -%}</p>"))
        assertEquals("<p></p>", render("<p>{%- if false -%}no{%- endif -%}</p>"))
    }

    @Test
    fun `stripping covers all Ruby whitespace across lines`() {
        assertEquals("ab", render("a \t\r\n\u000b\u000c\u0000\n{{- 'b' }}"))
        assertEquals("ab", render("{{ 'a' -}}\n\n \t\u0000b"))
    }

    @Test
    fun `stripping stops at the first non-whitespace character`() {
        assertEquals("x yz", render("x y \n{{- 'z' }}"))
        assertEquals("ab c", render("{{ 'a' -}} \nb c"))
    }

    @Test
    fun `markers affect only the directly adjacent text`() {
        assertEquals("ab c", render("{{ \"a\" -}}{{ \"b\" }} c"))
        assertEquals(" a b", render(" {{ 'a' }} {{- '' }}{{ ' b' }}"))
        assertEquals("<p> yes </p>", render("<p> {% if true -%} yes {% endif -%} </p>"))
    }

    @Test
    fun `markers strip text inside and around blocks`() {
        assertEquals("<p> yes </p>", render("<p> {% if true -%} yes {%- endif %} </p>"))
        assertEquals("<p>  </p>", render("<p> {% if false -%} no {%- endif %} </p>"))
        assertEquals("<p> yes </p>", render("<p> {%- if true %} yes {% endif -%} </p>"))
        assertEquals("<p></p>", render("<p> {%- if false %} no {% endif -%} </p>"))
    }

    @Test
    fun `nested blocks collapse indentation`() {
        val source =
            "      <div>\n        {%- if true -%}\n          {%- if true -%}\n            <p>\n" +
                "              {{- 'John' -}}\n            </p>\n          {%- endif -%}\n" +
                "        {%- endif -%}\n      </div>\n"
        assertEquals("      <div><p>John</p></div>\n", render(source))
    }

    @Test
    fun `loops trim each iteration's text`() {
        assertEquals(
            "135",
            render(
                "{%- for i in (1..5) -%}\n  {%- assign mod = i | modulo: 2 -%}\n" +
                    "  {%- if mod != 0 -%}{{ i }}{%- endif -%}\n{%- endfor -%}"
            ),
        )
    }

    @Test
    fun `leading text can be removed entirely`() {
        assertEquals("", render("\n{%- if true %}{% endif %}"))
        assertEquals("BC", render("{{ 'B' }} \n{%- if true %}C{% endif %}"))
    }

    @Test
    fun `markers are not part of the tag or expression`() {
        assertEquals("1", render("{%-assign x = 1-%}{{-x-}}"))
        assertEquals("5", render("{{-5}}"))
        assertEquals("-5", render("{{ -5 }}"))
        assertEquals("T", render("{%- if 1 > 0 -%}T{%- endif -%}"))
    }

    @Test
    fun `markers must touch the delimiter`() {
        assertEquals(" x ", render(" {{ 'x' }} "))
        assertFailsWith<LiquidParseException> { render("{{ 'x' - }}") }
        assertFailsWith<LiquidParseException> { render("{% - if true %}{% endif %}") }
    }

    @Test
    fun `line numbers ignore markers and stripped text`() {
        val tag = assertFailsWith<LiquidParseException> { render("a\n\n{%-\n  unknown -%}\n  b") }
        assertEquals(4, tag.line)

        val output =
            assertFailsWith<LiquidRenderException> {
                render("{{ 'a' -}}\n\n{%- if\n 1 < 'x' %}{% endif %}")
            }
        assertEquals(4, output.line)
    }
}
