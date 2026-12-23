package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class InlineErrorsTest {
    @Test
    fun `render collects an error for each loop iteration inside capture`() {
        val template =
            LiquidTemplate.compile(
                "{% capture result %}{% for i in (1..2) %}{{ i }}{{ i | divided_by: 0 }}!" +
                    "{% endfor %}{% endcapture %}[{{ result }}]"
            )
        val errors = mutableListOf<LiquidException>()

        assertEquals(
            "[1Liquid error (line 1): divided by 0!2Liquid error (line 1): divided by 0!]",
            template.render(errors = errors),
        )
        assertEquals(listOf("divided by 0", "divided by 0"), errors.map { it.message })
        assertFailsWith<LiquidRenderException> { template.render() }
    }

    @Test
    fun `blank conditions report the tag line while the exception identifies the operator`() {
        val template = LiquidTemplate.compile("before\n{% if 5\n > 'x' %}{% endif %}after")
        val errors = mutableListOf<LiquidException>()

        assertEquals(
            "before\nLiquid error (line 2): comparison of Integer with String failedafter",
            template.render(errors = errors),
        )
        assertEquals(3, errors.single().line)
    }

    @Test
    fun `failed assign reports the filter error and preserves the previous value`() {
        val template =
            LiquidTemplate.compile(
                "{% assign value = 'old' %}before" +
                    "{% assign value = 'x' | truncate: nil %}after[{{ value }}]"
            )
        val errors = mutableListOf<LiquidException>()

        assertEquals(
            "beforeLiquid error (line 1): invalid integerafter[old]",
            template.render(errors = errors),
        )
        assertEquals("invalid integer", errors.single().message)
    }

    @Test
    fun `nested partials share errors and report the partial where they happened`() {
        val files =
            LiquidFileSystem.of(
                mapOf(
                    "outer" to "{% render 'bad' %}\n{% render 'absent' %}",
                    "bad" to "A\n{{ 1 | divided_by: 0 }}",
                    "invalid" to "discarded\n{{",
                )
            )
        val template =
            LiquidTemplate.compile(
                "{% include 'outer' %}\n{% render 'invalid' %}\n{{ 1 | divided_by: 0 }}E"
            )
        val errors = mutableListOf<LiquidException>()

        assertEquals(
            "A\nLiquid error (bad line 2): divided by 0\n" +
                "Liquid error (outer line 2): Could not find asset absent\n" +
                """Liquid syntax error (invalid line 2): Variable '{{' was not properly terminated with regexp: /\}\}/""" +
                "\nLiquid error (line 3): divided by 0E",
            template.render(fileSystem = files, errors = errors),
        )
        assertEquals(listOf(2, 2, 2, 3), errors.map { it.line })
        assertIs<LiquidParseException>(errors[2])
        assertFailsWith<LiquidParseException> { LiquidTemplate.compile("{{") }
    }

    @Test
    fun `inline resource limit replaces the full output and retains earlier errors`() {
        val template = LiquidTemplate.compile("before{{ 1 | divided_by: 0 }}{{ text }}after")
        val environment = mapOf("text" to "x".repeat(100))
        val limits = LiquidResourceLimits(renderLengthLimit = 80)
        val errors = mutableListOf<LiquidException>()

        assertEquals(
            "Liquid error: Memory limits exceeded",
            template.render(environment, resourceLimits = limits, errors = errors),
        )
        assertEquals(listOf("divided by 0", "Memory limits exceeded"), errors.map { it.message })
        assertIs<LiquidResourceLimitException>(errors.last())
    }

    @Test
    fun `without line numbers inline errors omit locations in the main template and partials`() {
        val template =
            LiquidTemplate.compile(
                "before\n{{ 1 | divided_by: 0 }}\n{% render 'invalid' %}after",
                lineNumbers = false,
            )
        val files = LiquidFileSystem.of(mapOf("invalid" to "\n{% if %}{% endif %}"))
        val errors = mutableListOf<LiquidException>()

        assertEquals(
            "before\nLiquid error: divided by 0\n" +
                "Liquid syntax error: [:end_of_string] is not a valid expression in \"\"after",
            template.render(fileSystem = files, errors = errors),
        )
        assertEquals(listOf(2, 2), errors.map { it.line })
    }

    @Test
    fun `partial syntax errors include markup from the failing tag or output`() {
        val template =
            LiquidTemplate.compile(
                "{% render 'invalid_tag' %}\n{% include 'invalid_output' %}\n{% render 'unclosed' %}"
            )
        val files =
            LiquidFileSystem.of(
                mapOf(
                    "invalid_tag" to "\n{% if %}{% endif %}",
                    "invalid_output" to "{% capture value %}\n{{ foo | & }}{% endcapture %}",
                    "unclosed" to "{% capture value %}",
                )
            )

        assertEquals(
            "Liquid syntax error (invalid_tag line 2): [:end_of_string] is not a valid expression in \"\"\n" +
                "Liquid syntax error (invalid_output line 2): Unexpected character & in \"{{ foo | & }}\"\n" +
                "Liquid syntax error (unclosed line 1): 'capture' tag was never closed",
            template.render(fileSystem = files, errors = mutableListOf()),
        )
        val error = assertFailsWith<LiquidParseException> { template.render(fileSystem = files) }
        assertEquals("[:end_of_string] is not a valid expression", error.message)
    }
}
