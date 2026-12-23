package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class InterruptSyntaxTest {
    private fun assertParseError(source: String, line: Int) {
        val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
        assertEquals(line, error.line)
    }

    @Test
    fun `break accepts compact delimiter and ignored trailing markup`() {
        assertEquals("", LiquidTemplate.compile("{% break %}").render())
        assertEquals("", LiquidTemplate.compile("{% break foo %}").render())
        assertEquals("", LiquidTemplate.compile("{%break x y z%}").render())
    }

    @Test
    fun `continue accepts compact delimiter and ignored trailing markup`() {
        assertEquals("", LiquidTemplate.compile("{% continue %}").render())
        assertEquals("", LiquidTemplate.compile("{% continue foo %}").render())
        assertEquals("", LiquidTemplate.compile("{%continue x y z%}").render())
    }

    @Test
    fun `orphan endbreak is a parse error`() {
        assertParseError("{% endbreak %}", line = 1)
    }

    @Test
    fun `orphan endcontinue is a parse error`() {
        assertParseError("{% endcontinue %}", line = 1)
    }

    @Test
    fun `body syntax after break is still checked`() {
        assertParseError("{% for i in (1..3) %}{% break %}{% endif %}{% endfor %}", line = 1)
    }

    @Test
    fun `body syntax after continue is still checked`() {
        assertParseError("{% for i in (1..3) %}{% continue %}{% endif %}{% endfor %}", line = 1)
    }

    @Test
    fun `multiline body syntax error after interrupt reports physical line`() {
        assertParseError(
            "first\n{% for i in (1..3) %}\n{% break %}\n{% endif %}\n{% endfor %}",
            line = 4,
        )
    }

    @Test
    fun `break inside unexecuted branch still parses`() {
        assertEquals("", LiquidTemplate.compile("{% if false %}{% break %}{% endif %}").render())
    }

    @Test
    fun `continue inside unexecuted branch still parses`() {
        assertEquals("", LiquidTemplate.compile("{% if false %}{% continue %}{% endif %}").render())
    }
}
