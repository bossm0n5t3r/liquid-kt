package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class StringFilterTest {
    @Test
    fun `substitution expands Ruby escapes and empty patterns match between code points`() {
        val template =
            LiquidTemplate.compile(
                "{{ 'aba' | replace_first: 'a', replacement }}|" +
                    "{{ 'aba' | replace_last: 'a', replacement }}|" +
                    "{{ 'a😀b' | replace: '', '-' }}"
            )
        assertEquals("aba|ab\\&|-a-😀-b-", template.render(mapOf("replacement" to "\\&")))
    }

    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `append and prepend stringify both sides`() {
        assertEquals(
            "abc|1|1.52",
            render(
                "{{ \"b\" | append: \"c\" | prepend: \"a\" }}|{{ nil | append: 1 }}|{{ 1.5 | append: 2 }}"
            ),
        )
        assertEquals(
            "[1, \"a\", nil]!",
            render("{{ list | append: \"!\" }}", mapOf("list" to listOf(1, "a", null))),
        )
    }

    @Test
    fun `case filters use the inspect form for arrays`() {
        assertEquals(
            "àbc|ÀBC|Hello world|[\"A\", \"B\"]",
            render(
                "{{ \"ÀbC\" | downcase }}|{{ \"àbc\" | upcase }}|{{ \"hELLO wORLD\" | capitalize }}|" +
                    "{{ list | upcase }}",
                mapOf("list" to listOf("a", "b")),
            ),
        )
    }

    @Test
    fun `capitalize titlecases a supplementary first character`() {
        assertEquals("𐐀test", render("{{ '𐐨TEST' | capitalize }}"))
    }

    @Test
    fun `integer arguments reject non-ASCII digits`() {
        val failure = assertFailsWith<LiquidRenderException> { render("{{ 'abc' | slice: '١' }}") }
        assertEquals("invalid integer", failure.message)
    }

    @Test
    fun `strip filters remove Ruby whitespace`() {
        assertEquals(
            "x y|x y \r\n\u0000 | \t\n x y",
            render(
                "{{ s | strip }}|{{ s | lstrip }}|{{ s | rstrip }}",
                mapOf("s" to " \t\n x y \r\n\u0000 "),
            ),
        )
    }

    @Test
    fun `newline filters handle only LF and CRLF`() {
        assertEquals(
            "abc\rd|a<br />\nb<br />\nc\rd",
            render(
                "{{ s | strip_newlines }}|{{ s | newline_to_br }}",
                mapOf("s" to "a\nb\r\nc\rd"),
            ),
        )
    }

    @Test
    fun `replace and remove variants match literal text`() {
        assertEquals(
            $$"a-b-c|a-bXc|aXb-c|abc|abXc|aXbc|ac|a$b",
            render(
                "{{ \"aXbXc\" | replace: \"X\", \"-\" }}|{{ \"aXbXc\" | replace_first: \"X\", \"-\" }}|" +
                    "{{ \"aXbXc\" | replace_last: \"X\", \"-\" }}|{{ \"aXbXc\" | remove: \"X\" }}|" +
                    "{{ \"aXbXc\" | remove_first: \"X\" }}|{{ \"aXbXc\" | remove_last: \"X\" }}|" +
                    "{{ \"abc\" | replace: \"b\" }}|{{ \"a.b\" | replace: \".\", \"$\" }}"
            ),
        )
    }

    @Test
    fun `split follows Ruby String split`() {
        assertEquals(
            "a+b++c|2|a-b-c",
            render(
                "{{ \"a,b,,c,,\" | split: \",\" | join: \"+\" }}|{{ \",a\" | split: \",\" | size }}|" +
                    "{{ \"abc\" | split: \"\" | join: \"-\" }}"
            ),
        )
        assertEquals(
            "a+b+c|0|a-b-c",
            render(
                "{{ s | split: \" \" | join: \"+\" }}|{{ \"\" | split: \",\" | size }}|" +
                    "{{ \"a1b1c\" | split: 1 | join: \"-\" }}",
                mapOf("s" to "  a  b \t c  "),
            ),
        )
    }

    @Test
    fun `slice counts characters and supports negative offsets`() {
        assertEquals(
            "él|ll|h||||el",
            render(
                "{{ \"héllo\" | slice: 1, 2 }}|{{ \"hello\" | slice: -3, 2 }}|{{ \"hello\" | slice: 0 }}|" +
                    "{{ \"hello\" | slice: 5 }}|{{ \"hello\" | slice: 9 }}|{{ \"hello\" | slice: 1, -1 }}|" +
                    "{{ \"hello\" | slice: \"1\", \"2\" }}"
            ),
        )
        assertEquals(
            "2,3|4|0",
            render(
                "{{ list | slice: 1, 2 | join: \",\" }}|{{ list | slice: -1 | join: \",\" }}|" +
                    "{{ list | slice: 9 | size }}",
                mapOf("list" to listOf(1, 2, 3, 4)),
            ),
        )
    }

    @Test
    fun `truncate keeps the ellipsis within the length`() {
        assertEquals(
            "Ground control to...|Ground control|Ground|...|short|",
            render(
                "{{ \"Ground control to Major Tom.\" | truncate: 20 }}|" +
                    "{{ \"Ground control\" | truncate: 25, \", and so on\" }}|" +
                    "{{ \"Ground control\" | truncate: 6, \"\" }}|{{ \"abc\" | truncate: 1 }}|" +
                    "{{ \"short\" | truncate }}|{{ nil | truncate: 2 }}"
            ),
        )
    }

    @Test
    fun `truncatewords splits on whitespace runs`() {
        assertEquals(
            "Ground control to...|a b--|a...|a b...|one two",
            render(
                "{{ \"Ground control to Major Tom.\" | truncatewords: 3 }}|" +
                    "{{ \"a  b   c d\" | truncatewords: 2, \"--\" }}|{{ \"a b\" | truncatewords: 0 }}|" +
                    "{{ \"a b \" | truncatewords: 2 }}|{{ \"one two\" | truncatewords: 5 }}"
            ),
        )
    }

    @Test
    fun `squish collapses whitespace runs of the stringified input`() {
        assertEquals(
            "[\"foo\", \"bar\"]|a b\u00a0c||{\"a\"=>1}|0",
            render(
                "{{ a | squish }}|{{ b | squish }}|{{ n | squish }}|{{ h | squish }}|" +
                    "{{ x | squish | size }}",
                mapOf(
                    "a" to listOf("foo", "bar"),
                    "b" to "  a \n\t b\u00a0c ",
                    "n" to null,
                    "h" to mapOf("a" to 1),
                ),
            ),
        )
    }
}
