package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class TableRowTest {
    private val env =
        mapOf(
            "items" to listOf("a", "b", "c", "d", "e"),
            "h" to linkedMapOf("x" to 1, "y" to 2),
            "s" to "abc",
            "n" to null,
            "bad" to "bad",
            "f" to false,
            "num" to 5,
            "cfg" to mapOf("cols" to "2"),
        )

    private fun render(source: String): String = LiquidTemplate.compile(source).render(env)

    private fun cell(col: Int, text: String) = "<td class=\"col$col\">$text</td>"

    private fun nextRow(row: Int) = "</tr>\n<tr class=\"row$row\">"

    private val open = "<tr class=\"row1\">\n"
    private val close = "</tr>\n"

    @Test
    fun `cols wraps cells into rows`() {
        assertEquals(
            open +
                cell(1, "a") +
                cell(2, "b") +
                nextRow(2) +
                cell(1, "c") +
                cell(2, "d") +
                nextRow(3) +
                cell(1, "e") +
                close,
            render("{% tablerow i in items cols:2 %}{{ i }}{% endtablerow %}"),
        )
    }

    @Test
    fun `attributes may be separated by commas`() {
        assertEquals(
            open + cell(1, "1.1") + cell(2, "1.2") + nextRow(2) + cell(1, "2.1") + close,
            render(
                "{% tablerow i in items cols:2, limit:3, offset:1 %}" +
                    "{{ tablerowloop.row }}.{{ tablerowloop.col }}{% endtablerow %}"
            ),
        )
    }

    @Test
    fun `tablerowloop describes the sliced collection`() {
        assertEquals(
            open + cell(1, "2:1:8") + cell(2, "2:2:9") + close,
            render(
                "{% tablerow i in (1..10) offset:7 limit:2 %}" +
                    "{{ tablerowloop.length }}:{{ tablerowloop.index }}:{{ i }}{% endtablerow %}"
            ),
        )
        assertEquals(
            open +
                cell(1, "032truefalse0truefalse") +
                cell(2, "121falsefalse1falsefalse") +
                cell(3, "210falsetrue2falsetrue") +
                close,
            render(
                "{% tablerow i in (1..3) %}{{ tablerowloop.index0 }}{{ tablerowloop.rindex }}" +
                    "{{ tablerowloop.rindex0 }}{{ tablerowloop.first }}{{ tablerowloop.last }}" +
                    "{{ tablerowloop.col0 }}{{ tablerowloop.col_first }}" +
                    "{{ tablerowloop.col_last }}{% endtablerow %}"
            ),
        )
    }

    @Test
    fun `break and continue close the current cell`() {
        assertEquals(
            open + cell(1, "a") + cell(2, "b") + nextRow(2) + cell(1, "") + close,
            render(
                "{% tablerow i in items cols:2 %}{% if i == 'c' %}{% break %}{% endif %}" +
                    "{{ i }}{% endtablerow %}"
            ),
        )
        assertEquals(
            open + cell(1, "1") + cell(2, "2") + nextRow(2) + cell(1, "3") + close,
            render("{% tablerow i in (1..3) cols:2 %}{{ i }}{% continue %}x{% endtablerow %}"),
        )
    }

    @Test
    fun `collections follow Liquid slicing`() {
        assertEquals(
            open + cell(1, "x=1") + cell(2, "y=2") + close,
            render("{% tablerow i in h %}{{ i[0] }}={{ i[1] }}{% endtablerow %}"),
        )
        // This non-empty string is one item even with offset:9 and limit:0.
        assertEquals(
            open + cell(1, "abc") + close,
            render("{% tablerow i in s offset:9 limit:0 %}{{ i }}{% endtablerow %}"),
        )
        assertEquals(open + close, render("{% tablerow i in '' %}{{ i }}{% endtablerow %}"))
        assertEquals(open + close, render("{% tablerow i in num %}{{ i }}{% endtablerow %}"))
        assertEquals(
            open + close,
            render("{% tablerow i in items limit:-1 offset:-2 %}{{ i }}{% endtablerow %}"),
        )
    }

    @Test
    fun `nil and false collections render nothing`() {
        assertEquals(
            "[][]",
            render(
                "[{% tablerow i in n %}{{ i }}{% endtablerow %}]" +
                    "[{% tablerow i in f %}{% endtablerow %}]"
            ),
        )
    }

    @Test
    fun `attributes convert like Ruby to_i`() {
        assertEquals(
            open + cell(1, "1") + cell(2, "2") + cell(3, "3") + cell(4, "4") + close,
            render("{% tablerow i in (1..4) cols: bad %}{{ i }}{% endtablerow %}"),
        )
        assertEquals(
            open + close,
            render("{% tablerow i in (1..4) limit: bad %}{{ i }}{% endtablerow %}"),
        )
        assertEquals(
            open + cell(1, "1") + cell(2, "2") + nextRow(2) + cell(1, "3") + cell(2, "4") + close,
            render("{% tablerow i in (1..4) cols: cfg.cols %}{{ i }}{% endtablerow %}"),
        )
        assertEquals(
            open + cell(1, "1") + nextRow(2) + cell(1, "2") + nextRow(3) + cell(1, "3") + close,
            render("{% tablerow i in (1..3) cols: 1.9 %}{{ i }}{% endtablerow %}"),
        )
        assertEquals(
            open + cell(1, "false") + cell(2, "false") + close,
            render(
                "{% tablerow i in (1..2) cols:nil %}{{ tablerowloop.col_last }}{% endtablerow %}"
            ),
        )
        assertEquals(
            open + cell(1, "1") + cell(2, "2") + cell(3, "3") + close,
            render("{% tablerow i in (1..3) range: (1..10) %}{{ i }}{% endtablerow %}"),
        )
    }

    @Test
    fun `invalid attribute values raise invalid integer`() {
        for (source in
            listOf(
                "{% tablerow i in (1..3) limit:true %}{{ i }}{% endtablerow %}",
                "{% tablerow i in (1..3) cols: items %}{{ i }}{% endtablerow %}",
            )) {
            assertEquals(
                "invalid integer",
                assertFailsWith<LiquidRenderException> { render(source) }.message,
            )
        }
    }

    @Test
    fun `loop variable is scoped but assign is not`() {
        assertEquals(
            open + cell(1, "") + cell(2, "") + close + "2|",
            render("{% tablerow i in (1..2) %}{% assign z = i %}{% endtablerow %}{{ z }}|{{ i }}"),
        )
        assertEquals(
            open +
                cell(1, "11") +
                cell(2, "12") +
                close +
                open +
                cell(1, "21") +
                cell(2, "22") +
                close,
            render(
                "{% for g in (1..2) %}{% tablerow i in (1..2) %}{{ forloop.index }}{{ i }}" +
                    "{% endtablerow %}{% endfor %}"
            ),
        )
    }

    @Test
    fun `syntax errors use Liquid messages`() {
        fun parseError(source: String) =
            assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }.message
        assertEquals(
            "For loops require an 'in' clause",
            parseError("{% tablerow i items %}{% endtablerow %}"),
        )
        assertEquals(
            "Invalid attribute 'step' in tablerow loop. " +
                "Valid attributes are cols, limit, offset, and range",
            parseError("{% tablerow i in items step: 2 %}{% endtablerow %}"),
        )
        parseError("{% tablerow i in items %}")
    }
}
