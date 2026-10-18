package com.m0n5t3r.liquid

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CounterTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun assertRenderError(
        source: String,
        env: Map<String, Any?> = emptyMap(),
        line: Int,
    ) {
        val error = assertFailsWith<LiquidRenderException> { render(source, env) }
        assertEquals(line, error.line)
    }

    // ------------------------------------------------------------------------
    // Basic increment/decrement sequence
    // ------------------------------------------------------------------------

    @Test
    fun `increment starts at zero and increases by one`() {
        assertEquals(
            "0123",
            render("{% increment a %}{% increment a %}{% increment a %}{% increment a %}"),
        )
    }

    @Test
    fun `decrement starts at zero and decreases by one`() {
        assertEquals(
            "-1-2-3-4",
            render("{% decrement d %}{% decrement d %}{% decrement d %}{% decrement d %}"),
        )
    }

    @Test
    fun `increment and decrement share the same counter`() {
        assertEquals(
            "0000",
            render("{% increment x %}{% decrement x %}{% increment x %}{% decrement x %}"),
        )
        assertEquals("000", render("{% increment x %}{% decrement x %}{% increment x %}"))
    }

    @Test
    fun `different counter names are independent`() {
        assertEquals(
            "0011",
            render("{% increment a %}{% increment b %}{% increment a %}{% increment b %}"),
        )
    }

    @Test
    fun `counter emits output and preserves surrounding whitespace`() {
        assertEquals("a0b", render("a{% increment x %}b"))
        assertEquals("start\n0\nend", render("start\n{% increment x %}\nend"))
    }

    // ------------------------------------------------------------------------
    // Ordinary lookup after updates
    // ------------------------------------------------------------------------

    @Test
    fun `lookup returns the updated counter value`() {
        assertEquals("01", render("{% increment x %}{{ x }}"))
        assertEquals("012", render("{% increment x %}{% increment x %}{{ x }}"))
        assertEquals("-1-2-2", render("{% decrement x %}{% decrement x %}{{ x }}"))
    }

    @Test
    fun `counter lookup takes precedence over the original environment`() {
        assertEquals("100101", render("{% increment x %}{{ x }}", mapOf("x" to 100)))
    }

    @Test
    fun `counter update is visible after mixed increments and decrements`() {
        assertEquals("0001", render("{% increment x %}{% decrement x %}{% increment x %}{{ x }}"))
    }

    // ------------------------------------------------------------------------
    // Assign and capture separation
    // ------------------------------------------------------------------------

    @Test
    fun `assign is independent from the counter`() {
        assertEquals("010", render("{% assign x = 10 %}{% increment x %}{{ x }}"))
        assertEquals("010", render("{% increment x %}{% assign x = 10 %}{{ x }}"))
    }

    @Test
    fun `capture is independent from the counter`() {
        assertEquals(
            "0captured",
            render("{% capture x %}captured{% endcapture %}{% increment x %}{{ x }}"),
        )
        assertEquals(
            "0captured",
            render("{% increment x %}{% capture x %}captured{% endcapture %}{{ x }}"),
        )
    }

    @Test
    fun `assign shadows the counter for lookup`() {
        assertEquals(
            "5100",
            render(
                "{% assign x = 100 %}{% increment x %}{{ x }}",
                mapOf("x" to 5),
            ),
        )
    }

    @Test
    fun `capture body can use the same name as the counter`() {
        assertEquals(
            "01|01",
            render(
                "{% capture x %}{% increment x %}{% increment x %}{% endcapture %}{{ x }}|{{ x }}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Environment seeds
    // ------------------------------------------------------------------------

    @Test
    fun `nil and false environment seeds start the counter at zero`() {
        assertEquals("01", render("{% increment v %}{% increment v %}", mapOf("v" to null)))
        assertEquals("01", render("{% increment v %}{% increment v %}", mapOf("v" to false)))
        assertEquals("-1-2", render("{% decrement v %}{% decrement v %}", mapOf("v" to null)))
        assertEquals("-1-2", render("{% decrement v %}{% decrement v %}", mapOf("v" to false)))
    }

    @Test
    fun `integer environment seeds are used as the starting value`() {
        assertEquals("56", render("{% increment v %}{% increment v %}", mapOf("v" to 5)))
        assertEquals("54", render("{% decrement v %}{% decrement v %}", mapOf("v" to 6)))
    }

    @Test
    fun `decimal environment seeds preserve precision`() {
        assertEquals(
            "2.53.5",
            render("{% increment v %}{% increment v %}", mapOf("v" to BigDecimal("2.5"))),
        )
        assertEquals(
            "1.50.5",
            render("{% decrement v %}{% decrement v %}", mapOf("v" to BigDecimal("2.5"))),
        )
    }

    @Test
    fun `big integer environment seeds keep arbitrary precision`() {
        val seed = BigInteger("999999999999999999999999999999")
        assertEquals(
            "${seed}${seed + BigInteger.ONE}${seed + BigInteger.valueOf(2)}",
            render(
                "{% increment v %}{% increment v %}{{ v }}",
                mapOf("v" to seed),
            ),
        )
    }

    @Test
    fun `string environment seeds are rejected as render errors`() {
        assertRenderError("{% increment v %}", mapOf("v" to "abc"), 1)
        assertRenderError("{% decrement v %}", mapOf("v" to "5"), 1)
    }

    @Test
    fun `boolean true environment seed is rejected as a render error`() {
        assertRenderError("{% increment v %}", mapOf("v" to true), 1)
        assertRenderError("{% decrement v %}", mapOf("v" to true), 1)
    }

    @Test
    fun `drop environment seed is rejected as a render error`() {
        val drop = object : LiquidDrop {}
        assertRenderError("{% increment v %}", mapOf("v" to drop), 1)
        assertRenderError("{% decrement v %}", mapOf("v" to drop), 1)
    }

    // ------------------------------------------------------------------------
    // Host numeric output conventions
    // ------------------------------------------------------------------------

    @Test
    fun `big decimal integral values are rendered with a trailing decimal point`() {
        // Host BigDecimal policy differs from Ruby; integral decimals keep scale.
        assertEquals(
            "5.06.0",
            render("{% increment v %}{% increment v %}", mapOf("v" to BigDecimal("5.0"))),
        )
        assertEquals(
            "5.04.0",
            render("{% decrement v %}{% decrement v %}", mapOf("v" to BigDecimal("6.0"))),
        )
    }

    // ------------------------------------------------------------------------
    // Caller environment immutability
    // ------------------------------------------------------------------------

    @Test
    fun `rendering does not modify the caller environment map`() {
        val env = mutableMapOf<String, Any?>("x" to 10)
        assertEquals("101010", render("{% increment x %}{% decrement x %}{% increment x %}", env))
        assertEquals(mapOf<String, Any?>("x" to 10), env)
    }

    // ------------------------------------------------------------------------
    // Loop shadowing and restore
    // ------------------------------------------------------------------------

    @Test
    fun `loop variable shadows counter lookup inside the loop`() {
        assertEquals(
            "0[1:1][2:2]34",
            render(
                "{% increment x %}" +
                    "{% for x in (1..2) %}[{% increment x %}:{{ x }}]{% endfor %}" +
                    "{% increment x %}{{ x }}"
            ),
        )
    }

    @Test
    fun `loop variable shadows decrement counter lookup inside the loop`() {
        assertEquals(
            "-1[-2:1][-3:2]-4-4",
            render(
                "{% decrement x %}" +
                    "{% for x in (1..2) %}[{% decrement x %}:{{ x }}]{% endfor %}" +
                    "{% decrement x %}{{ x }}"
            ),
        )
    }

    @Test
    fun `counter is restored after the loop scope ends`() {
        assertEquals("012", render("{% for x in (1..2) %}{% increment x %}{% endfor %}{{ x }}"))
    }

    // ------------------------------------------------------------------------
    // Branches, capture, break and continue
    // ------------------------------------------------------------------------

    @Test
    fun `counter updates only in executed branches`() {
        assertEquals(
            "01",
            render(
                "{% if true %}{% increment x %}{% endif %}{% if false %}{% increment x %}{% endif %}{% increment x %}"
            ),
        )
        assertEquals(
            "-1-2",
            render(
                "{% if true %}{% decrement x %}{% endif %}{% unless true %}{% decrement x %}{% endunless %}{% decrement x %}"
            ),
        )
    }

    @Test
    fun `nested branches update the same counter`() {
        assertEquals(
            "01",
            render(
                "{% if true %}{% if true %}{% increment x %}{% endif %}{% endif %}" +
                    "{% increment x %}"
            ),
        )
    }

    @Test
    fun `counter updates inside capture are reflected after capture ends`() {
        assertEquals(
            "01|2",
            render(
                "{% capture out %}{% increment x %}{% increment x %}{% endcapture %}{{ out }}|{{ x }}"
            ),
        )
    }

    @Test
    fun `break stops further counter updates`() {
        assertEquals(
            "01-2",
            render(
                "{% for i in (1..3) %}{% increment x %}{% if i == 2 %}{% break %}{% endif %}{% endfor %}-{{ x }}"
            ),
        )
    }

    @Test
    fun `continue skips counter updates`() {
        assertEquals(
            "01-2",
            render(
                "{% for i in (1..3) %}{% if i == 2 %}{% continue %}{% endif %}{% increment x %}{% endfor %}-{{ x }}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Fresh state per render
    // ------------------------------------------------------------------------

    @Test
    fun `counter state is fresh for each render of the same template`() {
        val template = LiquidTemplate.compile("{% increment x %}{% increment x %}")
        assertEquals("01", template.render())
        assertEquals("01", template.render())
        assertEquals("23", template.render(mapOf("x" to 2)))
    }

    @Test
    fun `counter state is fresh after a render error`() {
        val template =
            LiquidTemplate.compile(
                "{% increment x %}{% assign y = 1 | divided_by: divisor %}{% increment x %}"
            )
        assertFailsWith<LiquidRenderException> { template.render(mapOf("divisor" to 0)) }
        assertEquals("01", template.render(mapOf("divisor" to 1)))
    }

    // ------------------------------------------------------------------------
    // Identifier names
    // ------------------------------------------------------------------------

    @Test
    fun `counter accepts identifiers with hyphens and trailing question marks`() {
        for (name in listOf("x", "_value", "value2", "Value", "value-name", "value?", "value-")) {
            assertEquals("01", render("{% increment $name %}{{ $name }}"), "name: $name")
            assertEquals("-1-1", render("{% decrement $name %}{{ $name }}"), "name: $name")
        }
    }

    @Test
    fun `machine integer seeds cross both long boundaries without overflow`() {
        assertEquals(
            "9223372036854775807|9223372036854775808",
            render("{% increment x %}|{{ x }}", mapOf("x" to Long.MAX_VALUE)),
        )
        assertEquals(
            "-9223372036854775809|-9223372036854775809",
            render("{% decrement x %}|{{ x }}", mapOf("x" to Long.MIN_VALUE)),
        )
    }

    @Test
    fun `nonfinite counter seeds are rejected on the tag line`() {
        for (seed in listOf(Double.NaN, Double.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertRenderError("first\n{% increment x %}", mapOf("x" to seed), 2)
            assertRenderError("first\n{% decrement x %}", mapOf("x" to seed), 2)
        }
    }
}
