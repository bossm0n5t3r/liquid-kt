package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CaseSyntaxTest {
    @Test
    fun `case accepts compact delimiters multiline markup and scalar subjects`() {
        assertEquals(
            "one",
            LiquidTemplate.compile("{%case x%}{%when 1%}one{%else%}other{%endcase%}")
                .render(mapOf("x" to 1)),
        )
        assertEquals(
            "two",
            LiquidTemplate.compile("{%case\n x\n%}{%when\n 2\n%}two{%else%}other{%endcase%}")
                .render(mapOf("x" to 2)),
        )
        assertEquals(
            "\nother\n",
            LiquidTemplate.compile(
                    "{% case x %}\n{% when 3 %}\nthree\n{% else %}\nother\n{% endcase %}"
                )
                .render(mapOf("x" to 4)),
        )
    }

    @Test
    fun `when supports mixed comma and or separators and newlines`() {
        val template =
            LiquidTemplate.compile(
                "{% case x %}{% when 1, 2 or 3 %}match{% else %}none{% endcase %}"
            )
        assertEquals("match", template.render(mapOf("x" to 1)))
        assertEquals("match", template.render(mapOf("x" to 2)))
        assertEquals("match", template.render(mapOf("x" to 3)))
        assertEquals("none", template.render(mapOf("x" to 4)))

        val multiline =
            LiquidTemplate.compile(
                "{% case x %}{% when\n 1\n or\n 2,\n 3\n %}m{% else %}n{% endcase %}"
            )
        assertEquals("m", multiline.render(mapOf("x" to 3)))
    }

    @Test
    fun `endcase trailing markup is ignored`() {
        assertEquals(
            "one",
            LiquidTemplate.compile("{% case x %}{% when 1 %}one{% endcase ignored %}")
                .render(mapOf("x" to 1)),
        )
        assertEquals(
            "one",
            LiquidTemplate.compile("{% case x %}{% when 1 %}one{% endcase\n ignored %}")
                .render(mapOf("x" to 1)),
        )
    }

    @Test
    fun `invalid bodies are parsed even in unselected branches`() {
        val sources =
            listOf(
                "{% case x %}{% when 2 %}\n{% unknown_tag %}\n{% when 1 %}ok{% endcase %}",
                "{% case x %}{% when 2 %}\n{{ 1 extra }}\n{% when 1 %}ok{% endcase %}",
                "{% case x %}{% else %}\n{% assign x == 1 %}\n{% endcase %}",
            )
        for (source in sources) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals(2, error.line)
        }
    }

    @Test
    fun `case requires a single value subject with no filters comparisons or trailing tokens`() {
        val invalid =
            listOf(
                "",
                "x | upcase",
                "x == 1",
                "x != 1",
                "x > 1",
                "x extra",
                "x[1 == 1]",
                "x, y",
                "x y",
                "x[",
                "'unterminated",
                "\"unterminated",
                "true extra",
            )
        for (subject in invalid) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("first\n{% case $subject %}{% when 1 %}{% endcase %}")
                }
            assertEquals(2, error.line, "subject: $subject")
        }
    }

    @Test
    fun `when requires at least one candidate and rejects filters comparisons trailing tokens and bad separators`() {
        val invalid =
            listOf(
                "",
                "1 | upcase",
                "1 == 1",
                "1 != 2",
                "x[1 == 1]",
                "1 extra",
                "1 2",
                "1,",
                "1 or",
                "1,,2",
                "1 or or 2",
                ",1",
                "or 1",
                "1;2",
                "1,,",
                "1 or, 2",
            )
        for (candidate in invalid) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile(
                        "first\n{% case x %}{% when $candidate %}body{% endcase %}"
                    )
                }
            assertEquals(2, error.line, "candidate: $candidate")
        }
    }

    @Test
    fun `when rejects invalid bracket range or string expressions in candidates`() {
        val invalid =
            listOf(
                "x[",
                "'unterminated",
                "\"unterminated",
                "(1..",
                "(1..2",
            )
        for (candidate in invalid) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile(
                        "first\n{% case x %}{% when $candidate %}body{% endcase %}"
                    )
                }
            assertEquals(2, error.line, "candidate: $candidate")
        }
    }

    @Test
    fun `missing or mismatched endcase is reported at the case line or terminator`() {
        val unclosedError =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("text\n{% case x %}{% when 1 %}body")
            }
        assertEquals(2, unclosedError.line)

        val mismatchedSources =
            listOf(
                "{% case x %}{% when 1 %}body{% endunless %}",
                "{% case x %}{% when 1 %}body{% endif %}",
                "{% case x %}{% when 1 %}body{% endfor %}",
                "{% case x %}{% when 1 %}body{% endcapture %}",
                "{% if true %}{% case x %}{% when 1 %}body{% endif %}",
            )
        for (source in mismatchedSources) {
            assertFailsWith<LiquidParseException>(source) { LiquidTemplate.compile(source) }
        }
    }

    @Test
    fun `orphan when else and endcase and else with arguments are parse errors`() {
        val orphanSources =
            listOf(
                "first\n{% when 1 %}",
                "first\n{% else %}",
                "first\n{% endcase %}",
                "{% case x %}{% when 1 %}{% endcase %}\n{% endcase %}",
            )
        for (source in orphanSources) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals(2, error.line, source)
        }

        val elseArgError =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("{% case x %}{% when 1 %}body{% else extra %}{% endcase %}")
            }
        assertEquals(1, elseArgError.line)
    }

    @Test
    fun `multiline case and when errors preserve physical token lines`() {
        val subjectError =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("{% case\n x\n extra %}{% when 1 %}{% endcase %}")
            }
        assertEquals(3, subjectError.line)

        val candidateError =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("{% case x %}{% when\n 1\n extra %}{% endcase %}")
            }
        assertEquals(3, candidateError.line)

        val unclosed =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("text\n{% case x %}\n{% when 1 %}\nbody")
            }
        assertEquals(2, unclosed.line)
    }
}
