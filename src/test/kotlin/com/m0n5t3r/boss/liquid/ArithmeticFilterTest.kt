package com.m0n5t3r.boss.liquid

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ArithmeticFilterTest {
    @Test
    fun `decimal literals use Ruby exponent thresholds and keep every significant digit`() {
        assertEquals(
            "1.0e-27|-9.999e-05|0.0001|999999999999999.0|1.0e+15|1.234567890123456789012345e+15",
            LiquidTemplate.compile(
                    "{% assign tiny = 0.000000000000000000000000001 %}{{ tiny }}|" +
                        "{{ -0.00009999 }}|{{ 0.0001 }}|{{ 999999999999999.0 }}|" +
                        "{{ 1000000000000000.0 }}|{{ 1234567890123456.789012345 }}"
                )
                .render(),
        )
    }

    @Test
    fun `host decimals and arithmetic results still use plain decimal output`() {
        assertEquals(
            "0.00001|0.00001|0.00002|1.0e-05|equal",
            LiquidTemplate.compile(
                    "{{ host }}|{{ 0.00001 | abs }}|{{ 0.00001 | times: 2 }}|" +
                        "{{ '' | append: 0.00001 }}|{% if host == 0.00001 %}equal{% endif %}"
                )
                .render(mapOf("host" to BigDecimal("0.00001"))),
        )
    }

    @Test
    fun `binary floats use shortest decimal digits and keep large fractions plain`() {
        val template = LiquidTemplate.compile("{{ value }}")
        val cases =
            listOf(
                0.0001 to "0.0001",
                0.00001 to "1.0e-05",
                0.00001f to "1.0e-05",
                3.0e15 to "3.0e+15",
                3000000000000000.5 to "3000000000000000.5",
                1.2345678901234568e165 to "1.2345678901234568e+165",
                1.0e23 to "1.0e+23",
                Double.MIN_VALUE to "5.0e-324",
                Float.MIN_VALUE to "1.0e-45",
            )
        for ((value, expected) in cases) {
            assertEquals(expected, template.render(mapOf("value" to value)))
        }
    }

    @Test
    fun `binary float output keeps negative zero and writes nonfinite values`() {
        val template = LiquidTemplate.compile("{{ value }}")
        val cases =
            listOf(
                -0.0 to "-0.0",
                -0.0f to "-0.0",
                Double.NaN to "NaN",
                Float.POSITIVE_INFINITY to "Infinity",
                Double.NEGATIVE_INFINITY to "-Infinity",
            )
        for ((value, expected) in cases) {
            assertEquals(expected, template.render(mapOf("value" to value)))
        }
    }

    @Test
    fun `arithmetic chains apply operations in order`() {
        assertEquals(
            "3",
            LiquidTemplate.compile(
                    "{{ 10 | plus: 5 | times: 2 | minus: 3 | divided_by: 2 | modulo: 10 | abs }}"
                )
                .render(),
        )
    }

    @Test
    fun `multiplication preserves large integers and exact decimals`() {
        assertEquals(
            "1999999999999999999999998|1499999999999999999999998.5|0.02|0.0",
            LiquidTemplate.compile(
                    "{{ 999999999999999999999999 | times: 2 }}|" +
                        "{{ 999999999999999999999999 | times: 1.5 }}|" +
                        "{{ 0.1 | times: 0.2 }}|{{ 0 | times: 1.5 }}"
                )
                .render(),
        )
    }

    @Test
    fun `integer division floors all sign combinations but not exact quotients`() {
        assertEquals(
            "2|-3|-3|2|-2|0",
            LiquidTemplate.compile(
                    "{{ 7 | divided_by: 3 }}|{{ -7 | divided_by: 3 }}|" +
                        "{{ 7 | divided_by: -3 }}|{{ -7 | divided_by: -3 }}|" +
                        "{{ -6 | divided_by: 3 }}|{{ 0 | divided_by: -3 }}"
                )
                .render(),
        )
    }

    @Test
    fun `integer division remains exact beyond floating point precision`() {
        assertEquals(
            "333333333333333333333333|-333333333333333333333334",
            LiquidTemplate.compile(
                    "{{ 1000000000000000000000000 | divided_by: 3 }}|" +
                        "{{ -1000000000000000000000000 | divided_by: 3 }}"
                )
                .render(),
        )
    }

    @Test
    fun `decimal division supports either decimal operand and reference rounding`() {
        assertEquals(
            "3.5|3.5|2.857142857142857|0.3333333333333333|-3.5|2.0",
            LiquidTemplate.compile(
                    "{{ 7.0 | divided_by: 2 }}|{{ 7 | divided_by: 2.0 }}|" +
                        "{{ 20 | divided_by: 7.0 }}|{{ 1 | divided_by: 3.0 }}|" +
                        "{{ -7.0 | divided_by: 2 }}|{{ 6.0 | divided_by: 3 }}"
                )
                .render(),
        )
    }

    @Test
    fun `integer modulo follows divisor sign and preserves exact multiples`() {
        assertEquals(
            "1|2|-2|-1|0|0",
            LiquidTemplate.compile(
                    "{{ 7 | modulo: 3 }}|{{ -7 | modulo: 3 }}|" +
                        "{{ 7 | modulo: -3 }}|{{ -7 | modulo: -3 }}|" +
                        "{{ -6 | modulo: 3 }}|{{ 0 | modulo: -3 }}"
                )
                .render(),
        )
    }

    @Test
    fun `decimal modulo is exact and follows divisor sign`() {
        assertEquals(
            "1.5|1.5|-1.5|-1.5|0.0|0.0",
            LiquidTemplate.compile(
                    "{{ 7.5 | modulo: 3 }}|{{ -7.5 | modulo: 3.0 }}|" +
                        "{{ 7.5 | modulo: -3.0 }}|{{ -7.5 | modulo: -3 }}|" +
                        "{{ -6.0 | modulo: 3 }}|{{ 0 | modulo: -3.0 }}"
                )
                .render(),
        )
    }

    @Test
    fun `modulo preserves large integer and mixed decimal precision`() {
        assertEquals(
            "1|0.5",
            LiquidTemplate.compile(
                    "{{ 1000000000000000000000000 | modulo: 3 }}|" +
                        "{{ 1000000000000000000000000.5 | modulo: 2 }}"
                )
                .render(),
        )
    }

    @Test
    fun `absolute value handles negative positive and zero values without overflow`() {
        assertEquals(
            "9223372036854775808|999999999999999999999999|0|1.25|1.25|0.0",
            LiquidTemplate.compile(
                    "{{ minimum | abs }}|{{ -999999999999999999999999 | abs }}|" +
                        "{{ 0 | abs }}|{{ -1.25 | abs }}|{{ 1.25 | abs }}|{{ 0.0 | abs }}"
                )
                .render(mapOf("minimum" to Long.MIN_VALUE)),
        )
    }

    @Test
    fun `numeric strings are coerced on both sides of arithmetic operations`() {
        assertEquals(
            "20|3.5|2|1.25",
            LiquidTemplate.compile(
                    "{{ '4' | times: '5' }}|{{ '7.0' | divided_by: '2' }}|" +
                        "{{ '17' | modulo: '5' }}|{{ '-1.25' | abs }}"
                )
                .render(),
        )
    }

    @Test
    fun `nil and nonnumeric values coerce to zero`() {
        assertEquals(
            "0|0|0|0|0|0|0",
            LiquidTemplate.compile(
                    "{{ missing | times: 4 }}|{{ nil | divided_by: 2 }}|" +
                        "{{ nil | modulo: 2 }}|{{ nil | abs }}|" +
                        "{{ 'invalid' | times: 4 }}|{{ false | abs }}|{{ 4 | times: nil }}"
                )
                .render(),
        )
    }

    @Test
    fun `subtraction preserves operand order sign and decimal result type`() {
        assertEquals(
            "-3|7|-3.5|0.0",
            LiquidTemplate.compile(
                    "{{ 2 | minus: 5 }}|{{ 2 | minus: -5 }}|" +
                        "{{ 2 | minus: 5.5 }}|{{ 2.0 | minus: 2 }}"
                )
                .render(),
        )
    }

    @Test
    fun `host numbers preserve arithmetic precision`() {
        assertEquals(
            "1000000000000000000000000.25|0.15",
            LiquidTemplate.compile("{{ large | minus: fraction }}|{{ fraction | times: factor }}")
                .render(
                    mapOf(
                        "large" to BigInteger("1000000000000000000000001"),
                        "fraction" to BigDecimal("0.75"),
                        "factor" to BigDecimal("0.2"),
                    )
                ),
        )
    }

    @Test
    fun `arithmetic converts both drop operands before calculating`() {
        val left =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = BigDecimal("7.5")
            }
        val right =
            object : LiquidDrop {
                override fun toLiquid(): Any = BigInteger("3")
            }
        assertEquals(
            "22.5|2.5|1.5|7.5",
            LiquidTemplate.compile(
                    "{{ left | times: right }}|{{ left | divided_by: right }}|" +
                        "{{ left | modulo: right }}|{{ left | abs }}"
                )
                .render(mapOf("left" to left, "right" to right)),
        )
    }

    @Test
    fun `integer division and modulo reject zero after operand conversion`() {
        for (filter in listOf("divided_by", "modulo")) {
            val zeros = listOf("0", "nil", "'0'", "'invalid'")
            for (zero in if (filter == "modulo") zeros + "0.0" else zeros) {
                val error =
                    assertFailsWith<LiquidRenderException> {
                        LiquidTemplate.compile("first\n{{ 10 | $filter: $zero }}").render()
                    }
                assertEquals(2, error.line)
            }
        }
    }

    @Test
    fun `decimal division by zero produces signed infinity or unordered NaN`() {
        val template =
            LiquidTemplate.compile(
                "{{ 10 | divided_by: 0.0 }}|{{ 10 | divided_by: -0.0 }}|" +
                    "{% assign nan = 0.0 | divided_by: 0 %}{{ nan }}|" +
                    "{% if nan < 100 or nan == nan %}ordered{% else %}unordered{% endif %}|" +
                    "{% assign infinity = 1.0 | divided_by: 0 %}" +
                    "{% if infinity > 100 and infinity == infinity %}greater{% endif %}"
            )
        assertEquals("Infinity|-Infinity|NaN|unordered|greater", template.render())
    }

    @Test
    fun `decimal division preserves the sign of a zero quotient`() {
        val template =
            LiquidTemplate.compile(
                "{{ -0.0 | divided_by: 2 }}|{{ 0.0 | divided_by: -2 }}|" +
                    "{{ -0.0 | divided_by: -2 }}|{{ 0 | divided_by: -2.0 }}|" +
                    "{{ 0 | divided_by: -2 }}|{{ 0.0 | divided_by: 2 }}|" +
                    "{{ host_double | divided_by: 2 }}|{{ host_float | divided_by: 2 }}|" +
                    "{{ ' -0.0 ' | divided_by: 2 }}|{{ '-0' | divided_by: 2.0 }}"
            )

        assertEquals(
            "-0.0|-0.0|0.0|-0.0|0|0.0|-0.0|-0.0|-0.0|0.0",
            template.render(mapOf("host_double" to -0.0, "host_float" to -0.0f)),
        )
    }

    @Test
    fun `binary arithmetic rejects missing and surplus arguments`() {
        for (filter in listOf("plus", "minus", "times", "divided_by", "modulo")) {
            for (arguments in listOf("", ": 2, 3")) {
                val error =
                    assertFailsWith<LiquidRenderException> {
                        LiquidTemplate.compile("first\n{{ 10 | $filter$arguments }}").render()
                    }
                assertEquals(2, error.line)
            }
        }
    }

    @Test
    fun `abs rejects arguments`() {
        val error =
            assertFailsWith<LiquidRenderException> {
                LiquidTemplate.compile("first\n{{ -10 | abs: 2 }}").render()
            }
        assertEquals(2, error.line)
    }

    @Test
    fun `arithmetic rejects nonfinite host operands`() {
        for (filter in listOf("times", "divided_by", "modulo", "abs")) {
            val arguments = if (filter == "abs") "" else ": 2"
            for (value in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
                val error =
                    assertFailsWith<LiquidRenderException> {
                        LiquidTemplate.compile("first\n{{ value | $filter$arguments }}")
                            .render(mapOf("value" to value))
                    }
                assertEquals(2, error.line)
            }
        }
    }
}
