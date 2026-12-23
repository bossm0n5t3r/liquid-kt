package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CounterSyntaxTest {

    @Test
    fun `counter accepts compact delimiters multiline markup and identifier targets`() {
        for (name in
            listOf(
                "x",
                "_value",
                "value2",
                "Value",
                "value-name",
                "value?",
                "value-",
                "true-value",
                "true",
                "false",
                "nil",
                "empty",
                "blank",
            )) {
            assertEquals(
                "0ok",
                LiquidTemplate.compile("{%increment\n $name\n%}ok").render(),
                "name: $name",
            )
            assertEquals(
                "-1ok",
                LiquidTemplate.compile("{%decrement\n $name\n%}ok").render(),
                "name: $name",
            )
        }
    }

    @Test
    fun `counter requires an identifier target`() {
        for (tag in listOf("increment", "decrement")) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("first\nsecond\n{% $tag %}")
                }
            assertEquals(3, error.line, "tag: $tag")
        }
    }

    @Test
    fun `counter rejects quoted numeric and path targets`() {
        for (tag in listOf("increment", "decrement")) {
            for (target in
                listOf(
                    "'x'",
                    "\"x\"",
                    "42",
                    "obj.key",
                    "obj['key']",
                )) {
                val error =
                    assertFailsWith<LiquidParseException> {
                        LiquidTemplate.compile("first\nsecond\n{% $tag $target %}")
                    }
                assertEquals(3, error.line, "tag: $tag target: $target")
            }
        }
    }

    @Test
    fun `counter rejects operators and trailing tokens`() {
        for (tag in listOf("increment", "decrement")) {
            for (target in
                listOf(
                    "x extra",
                    "x 42",
                    "x )",
                    "x ]",
                    "x :",
                    "x ,",
                    "x = 1",
                    "x == 1",
                    "x != 1",
                    "x + 1",
                    "x - 1",
                    "x .",
                    "x | upcase",
                    "x (",
                    "x [",
                    "x |",
                    "x ?",
                    "x 'hi'",
                )) {
                val error =
                    assertFailsWith<LiquidParseException> {
                        LiquidTemplate.compile("first\n{% $tag $target %}")
                    }
                assertEquals(2, error.line, "tag: $tag target: $target")
            }
        }
    }

    @Test
    fun `counter has no closing tag and rejects orphan end tags`() {
        for (source in
            listOf(
                "{% endincrement %}",
                "{% enddecrement %}",
                "{% increment x %}text{% endincrement %}",
                "{% decrement x %}text{% enddecrement %}",
            )) {
            assertFailsWith<LiquidParseException>(source) { LiquidTemplate.compile(source) }
        }

        val incrementOrphan =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("first\n{% endincrement %}")
            }
        assertEquals(2, incrementOrphan.line)

        val decrementOrphan =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("first\n{% enddecrement %}")
            }
        assertEquals(2, decrementOrphan.line)
    }

    @Test
    fun `counter preserves physical line numbers in multiline parse errors`() {
        for (tag in listOf("increment", "decrement")) {

            val numericError =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("{% $tag\n\n 42 %}")
                }
            assertEquals(3, numericError.line, "tag: $tag numeric target")

            val trailingError =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("{% $tag\n x\n extra %}")
                }
            assertEquals(3, trailingError.line, "tag: $tag trailing token")
        }
    }
}
