package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CaptureSyntaxTest {
    private fun assertCaptureWorks() {
        // Unknown-tag rejection alone must not satisfy capture syntax tests.
        assertEquals(
            "ok",
            LiquidTemplate.compile("{% capture x %}ok{% endcapture %}{{ x }}").render(),
        )
    }

    @Test
    fun `capture accepts compact delimiters multiline markup and identifier targets`() {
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
            )) {
            assertEquals(
                "ok",
                LiquidTemplate.compile("{%capture\n $name\n%}ok{%endcapture%}{{ $name }}").render(),
            )
        }
    }

    @Test
    fun `capture requires an identifier target`() {
        assertCaptureWorks()
        for (target in
            listOf(
                "",
                "42",
                "'x'",
                "\"x\"",
                "&",
                "*",
                "@",
                "\\",
                "`",
                "^",
                "$",
                "#",
                ";",
                "~",
                "'unterminated",
                "\"unterminated",
            )) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile(
                        "first\nsecond\n{% capture $target %}body{% endcapture %}"
                    )
                }
            assertEquals(3, error.line, "target: $target")
        }
    }

    @Test
    fun `capture rejects paths assignments filters and all trailing parser tokens`() {
        assertCaptureWorks()
        for (target in
            listOf(
                "obj.key",
                "obj['key']",
                "x = 1",
                "x | upcase",
                "x )",
                "x ]",
                "x :",
                "x ,",
                "x ==",
                "x -",
                "x .",
                "x extra",
                "x 42",
                "x (",
                "x [",
                "x |",
                "x ?",
                "x 'hi'",
            )) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("first\n{% capture $target %}body{% endcapture %}")
                }
            assertEquals(2, error.line, "target: $target")
        }
    }

    @Test
    fun `capture requires its own matching closing tag even in unexecuted branches`() {
        assertCaptureWorks()
        for (source in
            listOf(
                "{% capture x %}body",
                "{% capture x %}{% endfor %}",
                "{% capture x %}{% endif %}",
                "{% capture outer %}{% capture inner %}body{% endcapture %}",
                "{% if false %}{% capture x %}body{% endif %}",
                "{% capture x %}{% if true %}body{% endcapture %}{% endif %}",
                "{% capture x %}{% for i in (1..2) %}body{% endcapture %}{% endfor %}",
            )) {
            assertFailsWith<LiquidParseException>(source) { LiquidTemplate.compile(source) }
        }
    }

    @Test
    fun `orphan and duplicate endcapture are parse errors`() {
        assertCaptureWorks()
        for (source in
            listOf(
                "first\n{% endcapture %}",
                "{% capture x %}body{% endcapture %}\n{% endcapture %}",
            )) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals(2, error.line)
        }
    }

    @Test
    fun `capture cannot contain a bare else or elsif branch`() {
        assertCaptureWorks()
        for (branch in listOf("else", "elsif true")) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("{% capture x %}\n{% $branch %}\n{% endcapture %}")
                }
            assertEquals(2, error.line)
        }
    }

    @Test
    fun `body parse errors are reported even when capture is never executed`() {
        assertCaptureWorks()
        for (body in
            listOf("{% unknown_capture_body_tag %}", "{{ 1 extra }}", "{% assign x == 1 %}")) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile(
                        "{% if false %}\n{% capture x %}\n$body\n{% endcapture %}\n{% endif %}"
                    )
                }
            assertEquals(3, error.line)
        }
    }

    @Test
    fun `multiline capture errors use the physical target and trailing token lines`() {
        for (markup in listOf("\n\n 42", "\n x\n extra")) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("{% capture$markup %}body{% endcapture %}")
                }
            assertEquals(3, error.line)
        }
        val error =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("text\n{% capture x %}\nbody")
            }
        assertEquals(2, error.line)
    }

    @Test
    fun `keyword target names do not change literal expression semantics`() {
        assertEquals(
            "true|false||literal|5",
            LiquidTemplate.compile(
                    "{% capture true %}overridden{% endcapture %}" +
                        "{% capture false %}overridden{% endcapture %}" +
                        "{% capture nil %}overridden{% endcapture %}" +
                        "{% capture empty %}{% assign count = 4 %}{% endcapture %}" +
                        "{% capture blank %}{% assign count = count | plus: 1 %}{% endcapture %}" +
                        "{{ true }}|{{ false }}|{{ nil }}|{% if '' == empty %}literal{% endif %}|{{ count }}"
                )
                .render(),
        )
    }
}
