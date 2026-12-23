package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UnlessSyntaxTest {
    private fun assertUnlessWorks() {
        assertEquals("yes", LiquidTemplate.compile("{% unless false %}yes{% endunless %}").render())
    }

    @Test
    fun `unless accepts compact delimiters and multiline conditions`() {
        assertEquals("yes", LiquidTemplate.compile("{%unless\n false\n%}yes{%endunless%}").render())
        assertEquals(
            "elsif",
            LiquidTemplate.compile(
                    "{%unless\n true%}no{%elsif\n false%}no{%elsif\n true%}elsif{%else%}no{%endunless%}"
                )
                .render(),
        )
    }

    @Test
    fun `unless and its elsif require complete conditions`() {
        assertUnlessWorks()
        for (condition in
            listOf(
                "",
                "x ==",
                "x !=",
                "x = 1",
                "true extra",
                "x[",
                "x.",
                "(true)",
                "'unterminated",
                "true == false == true",
            )) {
            for (source in
                listOf(
                    "text\n{% unless $condition %}body{% endunless %}",
                    "{% unless true %}body\n{% elsif $condition %}other{% endunless %}",
                )) {
                val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
                assertEquals(2, error.line, condition)
            }
        }
    }

    @Test
    fun `unless and nested blocks must close with their own terminators`() {
        assertUnlessWorks()
        for (source in
            listOf(
                "{% unless false %}body",
                "{% unless true %}{% else %}body",
                "{% unless true %}{% elsif false %}body",
                "{% unless false %}body{% endif %}",
                "{% if false %}body{% endunless %}",
                "{% unless false %}{% for i in (1..2) %}body{% endunless %}{% endfor %}",
                "{% unless false %}{% capture x %}body{% endunless %}{% endcapture %}",
                "{% unless false %}{% if true %}body{% endunless %}{% endif %}",
                "{% unless false %}{% unless false %}body{% endunless %}",
            )) {
            assertFailsWith<LiquidParseException>(source) { LiquidTemplate.compile(source) }
        }
    }

    @Test
    fun `orphan and extra endunless fail at the terminator line`() {
        assertUnlessWorks()
        for (source in
            listOf(
                "text\n{% endunless %}",
                "{% unless false %}body{% endunless %}\n{% endunless %}",
            )) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals(2, error.line)
        }
    }

    @Test
    fun `invalid bodies are parsed even in unselected branches`() {
        assertUnlessWorks()
        for (source in
            listOf(
                "{% unless true %}\n{% unknown_tag %}\n{% endunless %}",
                "{% unless false %}ok{% else %}\n{{ value extra }}\n{% endunless %}",
                "{% unless false %}ok{% elsif true %}\n{% assign x == 1 %}\n{% endunless %}",
            )) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals(2, error.line)
        }
    }

    @Test
    fun `multiline if unless and elsif errors preserve physical token lines`() {
        assertUnlessWorks()
        for ((tag, end) in listOf("if" to "endif", "unless" to "endunless")) {
            val initial =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("{% $tag\n value\n extra %}body{% $end %}")
                }
            assertEquals(3, initial.line)
            val elsif =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile(
                        "{% $tag true %}{% elsif\n value\n extra %}body{% $end %}"
                    )
                }
            assertEquals(3, elsif.line)
        }
    }

    @Test
    fun `unclosed unless reports its opening line`() {
        assertUnlessWorks()
        val error =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("text\n{% unless false %}\nbody")
            }
        assertEquals(2, error.line)
    }
}
