package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AssignSyntaxTest {
    @Test
    fun `assignment accepts compact equals and multiline filter expression`() {
        assertEquals("3", LiquidTemplate.compile("{% assign x=1\n| plus: 2 %}{{ x }}").render())
    }

    @Test
    fun `single equals remains invalid outside assign`() {
        val invalid =
            listOf(
                "{{ x = 1 }}",
                "{% if x = 1 %}yes{% endif %}",
                "{% for i in items limit=2 %}{{ i }}{% endfor %}",
            )

        for (source in invalid) {
            assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
        }
    }

    @Test
    fun `empty right hand side assigns nil rather than preserving previous value`() {
        assertEquals(
            "before||nil",
            LiquidTemplate.compile(
                    "{{ x }}|{% assign x = %}{{ x }}|{% if x == nil %}nil{% else %}value{% endif %}"
                )
                .render(mapOf("x" to "before")),
        )
    }

    @Test
    fun `trailing filter argument comma is accepted`() {
        assertEquals("3", LiquidTemplate.compile("{% assign x = 1 | plus: 2, %}{{ x }}").render())
    }

    @Test
    fun `filter colon without arguments is parsed and fails at render for missing arity`() {
        val template = LiquidTemplate.compile("first\n{% assign x = 1 | plus: %}")
        val error = assertFailsWith<LiquidRenderException> { template.render() }
        assertEquals(2, error.line)
    }

    @Test
    fun `assignment requires an identifier target and single equals`() {
        // A valid control prevents an unimplemented assign tag from satisfying rejection checks.
        assertEquals("1", LiquidTemplate.compile("{% assign x = 1 %}{{ x }}").render())
        val invalid = listOf("x", "= 1", "1 = 2", "obj.key = 1", "obj['key'] = 1", "x == 1")
        for (markup in invalid) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("first\nsecond\n{% assign $markup %}")
                }
            assertEquals(3, error.line)
        }
    }

    @Test
    fun `assignment rejects trailing expressions delimiters and incomplete filters`() {
        assertEquals("2", LiquidTemplate.compile("{% assign x = 1 | plus: 1 %}{{ x }}").render())
        val invalid =
            listOf(
                "1 2",
                "1 extra",
                "1 'extra'",
                "1 == 1",
                "1 != 2",
                "1 )",
                "1 ]",
                "1 (",
                "1 [",
                "1 .",
                "1 ,",
                "1 :",
                "1 |",
                "(1..)",
                "'unterminated",
            )
        for (rhs in invalid) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("first\nsecond\n{% assign x = $rhs %}")
                }
            assertEquals(3, error.line)
        }
    }

    @Test
    fun `assignment rejects comparisons inside bracket lookups at every nesting depth`() {
        val sources =
            listOf(
                "{% assign x = data[1 == 1] %}",
                "{% assign x = data[keys[1 != 2]] %}",
                "{% assign x = 1 | plus: data[1 == 1] %}",
                "{% assign x = (data[1 == 1]..3) %}",
            )
        for (source in sources) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals(1, error.line)
        }
    }

    @Test
    fun `assignment still accepts nested dynamic bracket keys`() {
        assertEquals(
            "7|8",
            LiquidTemplate.compile(
                    "{% assign x = data[keys[which]] %}{{ x }}|" +
                        "{% assign y = 1 | plus: data[keys[which]] %}{{ y }}"
                )
                .render(
                    mapOf("data" to mapOf("answer" to 7), "keys" to listOf("answer"), "which" to 0)
                ),
        )
    }

    @Test
    fun `trailing filter comma can precede another filter`() {
        assertEquals(
            "9",
            LiquidTemplate.compile("{% assign x = 1 | plus: 2, | times: 3 %}{{ x }}").render(),
        )
    }

    @Test
    fun `empty filter colon can precede another filter`() {
        assertEquals(
            "3",
            LiquidTemplate.compile("{% assign x = -1 | abs: | plus: 2 %}{{ x }}").render(),
        )
    }

    @Test
    fun `leading and repeated filter commas are rejected`() {
        for (source in
            listOf(
                "{% assign x = 1 | plus: ,2 %}",
                "{% assign x = 1 | plus: 2,, %}",
                "{% assign x = 1 | plus: 2,,3 %}",
            )) {
            assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
        }
    }

    @Test
    fun `equals inside quoted RHS is preserved as text`() {
        assertEquals(
            "a=b==c|X=Y",
            LiquidTemplate.compile(
                    "{% assign x='a=b==c' %}{{ x }}|{% assign y=\"x=y\" | upcase %}{{ y }}"
                )
                .render(),
        )
    }

    @Test
    fun `multiline assignment preserves physical token error lines`() {
        val error =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("{% assign\n\n x = 1 extra %}")
            }
        assertEquals(3, error.line)
        val targetError =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("{% assign\n\n 1 = 2 %}")
            }
        assertEquals(3, targetError.line)
    }

    @Test
    fun `multiline assignment preserves filter runtime error lines`() {
        val template = LiquidTemplate.compile("{% assign\n x = 1\n | divided_by: 0 %}")
        val error = assertFailsWith<LiquidRenderException> { template.render() }
        assertEquals(3, error.line)
    }

    @Test
    fun `empty and blank RHS literals are empty string values rather than comparison sentinels`() {
        for (literal in listOf("empty", "blank")) {
            assertEquals(
                "0|truthy|value|empty",
                LiquidTemplate.compile(
                        "{% assign x = $literal %}{{ x.size }}|" +
                            "{% if x %}truthy{% else %}falsy{% endif %}|" +
                            "{% if x == nil %}nil{% else %}value{% endif %}|" +
                            "{% if x == empty %}empty{% else %}not-empty{% endif %}"
                    )
                    .render(),
            )
        }
    }

    @Test
    fun `empty and blank bracket keys also work inside filter arguments`() {
        for (literal in listOf("empty", "blank")) {
            assertEquals(
                "8|7",
                LiquidTemplate.compile(
                        "{% assign x = 1 | plus: data[$literal] %}" +
                            "{% assign y = data[$literal] %}{{ x }}|{{ y }}"
                    )
                    .render(mapOf("data" to mapOf("" to 7))),
            )
        }
    }
}
