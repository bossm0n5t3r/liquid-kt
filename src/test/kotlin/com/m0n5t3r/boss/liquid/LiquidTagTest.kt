package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14 or taken from liquid-spec.
class LiquidTagTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun parseError(source: String): LiquidParseException =
        assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }

    @Test
    fun `each line is one tag`() {
        assertEquals("hello", render("{% liquid\nassign x = 'hello'\necho x\n%}"))
        assertEquals("12", render("{% liquid\n\n   \necho 1\r\necho 2\n%}"))
        assertEquals("x", render("{% liquid %}x"))
        assertEquals("ab", render("{% liquid\n  cycle 'a', 'b'\n  cycle 'a', 'b'\n%}"))
    }

    @Test
    fun `blocks span lines inside the tag`() {
        assertEquals(
            "1,2,3!",
            render(
                "{%- liquid\n  for i in (1..3)\n    echo i\n    unless forloop.last\n" +
                    "      echo ','\n    endunless\n  endfor\n-%}!"
            ),
        )
        assertEquals(
            "AB",
            render(
                "{% liquid\ncase x\nwhen 'a', 'b'\n  echo 'AB'\nelse\n  echo 'other'\nendcase\n%}",
                mapOf("x" to "b"),
            ),
        )
        assertEquals("[in]", render("{% liquid\ncapture c\n  echo 'in'\nendcapture\n%}[{{ c }}]"))
    }

    @Test
    fun `comments are skipped`() {
        assertEquals(
            "AB",
            render(
                "{% liquid\necho 'A'\n# note\ncomment\n  comment\n    x\n  endcomment\n  y\n" +
                    "endcomment\necho 'B'\n%}"
            ),
        )
    }

    @Test
    fun `nested liquid tags read the rest of their line`() {
        assertEquals("good", render("{%- liquid liquid liquid echo 'good' -%}"))
        assertEquals(
            "good",
            render("{%- liquid\n  liquid\n    if true\n      echo 'good'\n    endif\n-%}"),
        )
    }

    @Test
    fun `whitespace control applies to the whole tag`() {
        assertEquals("abc", render("a\n{%- liquid echo 'b' -%}\nc"))
    }

    @Test
    fun `stray tags use Liquid messages`() {
        assertEquals("Unknown tag 'hello'", parseError("{% liquid\nhello world\n%}").message)
        assertEquals(
            "'endfor' is not a valid delimiter for liquid tags. use %}",
            parseError("{% liquid\nendfor\n%}").message,
        )
        assertEquals(
            "liquid tag does not expect 'else' tag",
            parseError("{% liquid\nelse\n%}").message,
        )
        assertEquals("Unknown tag 'elsif'", parseError("{% liquid\nelsif x\n%}").message)
    }

    @Test
    fun `blocks cannot close outside the tag`() {
        parseError("{% liquid\nfor i in (1..3)\necho i\n%}")
        parseError("{% liquid if true %}x{% endif %}")
        assertEquals(
            "'comment' tag was never closed",
            parseError("{% liquid\ncomment\nx\n%}").message,
        )
        assertEquals(
            "Syntax Error in 'raw' - Valid syntax: raw",
            parseError("{% liquid\nraw x\n%}").message,
        )
    }

    @Test
    fun `errors report the line inside the tag`() {
        assertEquals(4, parseError("line1\n{% liquid\n  assign x = 1\n  assign\n%}").line)
        val error =
            assertFailsWith<LiquidRenderException> {
                render("a\n{% liquid\n  echo 1\n  echo 'x' | append\n%}")
            }
        assertEquals(4, error.line)
    }
}
