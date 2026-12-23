package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class TagBundleTest {
    private val environment = mapOf("a" to listOf(1, 1, 2, 2, 1), "s" to "hi", "e" to "", "v" to 1)
    private val files =
        LiquidFileSystem.of(
            mapOf("p" to "{% ifchanged %}{{ v }}{% endifchanged %}", "q" to "{{ forloop.name }}")
        )

    private fun render(source: String): String =
        LiquidTemplate.compile(source).render(environment, fileSystem = files)

    private fun parseError(source: String): String? =
        assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }.message

    @Test
    fun `ifchanged writes its block only when the output changes`() {
        assertEquals(
            "121",
            render("{% for x in a %}{% ifchanged %}{{ x }}{% endifchanged %}{% endfor %}"),
        )
        assertEquals(
            "<1><2><1>",
            render("{% for x in a %}{% ifchanged foo %}<{{ x }}>{% endifchanged %}{% endfor %}"),
        )
        assertEquals(
            "121",
            render("{% liquid\nfor x in a\nifchanged\necho x\nendifchanged\nendfor\n%}"),
        )
    }

    @Test
    fun `a rendered partial keeps its own last ifchanged output`() {
        assertEquals(
            "112|",
            render(
                "{% ifchanged %}{{ v }}{% endifchanged %}{% render 'p', v: 1 %}" +
                    "{% render 'p', v: 2 %}|{% ifchanged %}{{ v }}{% endifchanged %}"
            ),
        )
    }

    @Test
    fun `a string is iterated once whatever the offset and limit`() {
        assertEquals(
            "[hi-1-c-s]|empty",
            render(
                "{% for c in s offset: 1 limit: 0 %}[{{ c }}-{{ forloop.length }}-" +
                    "{{ forloop.name }}]{% endfor %}|{% for c in e %}x{% else %}empty{% endfor %}"
            ),
        )
    }

    @Test
    fun `forloop name is the loop variable and collection, or the partial`() {
        assertEquals(
            "x-ax-a|qqqqq",
            render(
                "{% for x in a limit: 2 %}{{ forloop.name }}{% endfor %}|{% render 'q' for a as x %}"
            ),
        )
    }

    @Test
    fun `doc skips its body`() {
        assertEquals("ab", render("a{% doc %}{% if %}{% raw %}{{ x {% enddoc %}b"))
        assertEquals("ab", render("a {%- doc -%} x {%- enddoc -%} b"))
    }

    @Test
    fun `doc errors`() {
        assertEquals(
            "Syntax Error in 'doc' - Valid syntax: {% doc %}{% enddoc %}",
            parseError("{% doc x %}{% enddoc %}"),
        )
        assertEquals(
            "Syntax Error in 'doc' - Nested doc tags are not allowed",
            parseError("{% doc %}{% doc %}{% enddoc %}"),
        )
        assertEquals("'doc' tag was never closed", parseError("{% doc %}"))
        assertEquals("'ifchanged' tag was never closed", parseError("{% ifchanged %}"))
    }

    @Test
    fun `a tag name ends where Liquid's word pattern ends`() {
        assertEquals("ab", render("{%cycle'a','b'%}{%cycle'a','b'%}"))
        assertEquals("", render("{%comment}{% assign a = 1 %}{%endcomment}{% endif %}"))
        assertEquals(
            "'comment' tag was never closed",
            parseError("{%comment}{% x %}{%endcomment}ok"),
        )
    }
}
