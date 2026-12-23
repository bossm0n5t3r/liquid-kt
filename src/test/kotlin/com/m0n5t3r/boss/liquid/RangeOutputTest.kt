package com.m0n5t3r.boss.liquid

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class RangeOutputTest {
    @Test
    fun `descending ranges preserve output but execute loop else`() {
        val template =
            LiquidTemplate.compile(
                "{{ (3..1) }}|{% for i in (3..1) %}wrong{% else %}empty{% endfor %}"
            )
        assertEquals("3..1|empty", template.render())
    }

    @Test
    fun `large bounds render without expansion and narrow ranges iterate without overflow`() {
        val start = "999999999999999999999999"
        val end = "1000000000000000000000000"
        val template =
            LiquidTemplate.compile(
                "{{ (0..$end) }}|{% for i in ($start..$end) %}{{ i }};{% endfor %}"
            )
        assertEquals("0..$end|$start;$end;", template.render())
    }

    @Test
    fun `large range iteration stays lazy and preserves exact loop length`() {
        var remaining: Any? = null
        val probe =
            object : LiquidDrop {
                override fun get(key: Any?): Any? {
                    remaining = key
                    throw IllegalStateException("stop after first item")
                }
            }
        val template =
            LiquidTemplate.compile(
                "{% for i in (0..2147483648) %}{{ probe[forloop.rindex] }}{% endfor %}"
            )
        assertFailsWith<LiquidRenderException> { template.render(mapOf("probe" to probe)) }
        assertEquals(BigInteger("2147483649"), remaining)
    }

    @Test
    fun `huge range advances lazily with exact reverse indices`() {
        val remaining = mutableListOf<Any?>()
        val stop = IllegalStateException("stop after second item")
        val probe =
            object : LiquidDrop {
                override fun get(key: Any?): Any? {
                    remaining.add(key)
                    if (remaining.size == 2) throw stop
                    return null
                }
            }
        val template =
            LiquidTemplate.compile(
                "{% for i in (0..999999999999999999999999) %}{{ probe[forloop.rindex] }}{% endfor %}"
            )
        val error =
            assertFailsWith<LiquidRenderException> { template.render(mapOf("probe" to probe)) }
        assertSame(stop, error.cause)
        assertEquals(
            listOf<Any?>(
                BigInteger("1000000000000000000000000"),
                BigInteger("999999999999999999999999"),
            ),
            remaining,
        )
    }

    @Test
    fun `dynamic bounds use lookup and integer prefix coercion including nil`() {
        val template =
            LiquidTemplate.compile(
                "{{ (bounds[start]..bounds.finish) }}|{{ (missing..2) }}|{{ (1.9..3.8) }}"
            )
        assertEquals(
            "-2..1|0..2|1..3",
            template.render(
                mapOf(
                    "start" to "begin",
                    "bounds" to mapOf("begin" to " -2tail", "finish" to "1e2"),
                )
            ),
        )
    }

    @Test
    fun `negative and singleton range loops keep metadata and restore outer scope`() {
        val template =
            LiquidTemplate.compile(
                "{% for i in (-1..0) %}{{ i }}:{{ forloop.index0 }}/{{ forloop.rindex }}/{{ forloop.first }}/{{ forloop.last }}:{% for j in (2..2) %}{{ forloop.length }}/{{ forloop.parentloop.index }}{% endfor %};{% endfor %}{{ i }}"
            )
        assertEquals(
            "-1:0/2/true/false:1/1;0:1/1/false/true:1/2;outer",
            template.render(mapOf("i" to "outer")),
        )
    }

    @Test
    fun `range key does not match its output string`() {
        assertEquals(
            "",
            LiquidTemplate.compile("{{ values[(1..3)] }}")
                .render(mapOf("values" to mapOf("1..3" to "wrong"))),
        )
    }

    @Test
    fun `invalid dynamic bounds preserve render error line`() {
        val template = LiquidTemplate.compile("first\n{{ (start..2) }}")
        for (start in listOf(true, emptyMap<String, Any?>(), BigDecimal("1.5"))) {
            val error =
                assertFailsWith<LiquidRenderException> { template.render(mapOf("start" to start)) }
            assertEquals(2, error.line)
        }
    }

    @Test
    fun `malformed ranges and grouped expressions remain parse errors`() {
        for (expression in listOf("(1...3)", "(1..3", "(1)", "(true..3)", "(1..)", "((1..2)..3)")) {
            val error =
                assertFailsWith<LiquidParseException> {
                    LiquidTemplate.compile("first\n{{ $expression }}")
                }
            assertEquals(2, error.line)
        }
    }

    @Test
    fun `all static decimal bounds truncate toward zero`() {
        assertEquals("1..3", LiquidTemplate.compile("{{ (1.0..3.0) }}").render())
        assertEquals("0..2", LiquidTemplate.compile("{{ (-0.9..2.9) }}").render())
    }

    @Test
    fun `mixed dynamic decimal bounds reject truncation in both directions`() {
        val sources =
            listOf(
                "{{ (1.9..finish) }}" to "finish",
                "{{ (start..3.8) }}" to "start",
                "{% for i in (1.9..finish) %}{{ i }}{% endfor %}" to "finish",
                "{% for i in (start..3.8) %}{{ i }}{% endfor %}" to "start",
            )
        for ((source, key) in sources) {
            val error =
                assertFailsWith<LiquidRenderException> {
                    LiquidTemplate.compile(source).render(mapOf(key to 3))
                }
            assertEquals("invalid integer", error.message)
        }
    }

    @Test
    fun `empty and blank literals shadow bindings and map to zero in ranges`() {
        val template =
            LiquidTemplate.compile(
                "{{ (empty..2) }}|{{ (2..blank) }}|{{ (blank..empty) }}|" +
                    "{% for i in (empty..-1) %}{{ i }}{% else %}empty{% endfor %}|" +
                    "{% if \"\" == empty %}yes{% endif %}"
            )
        assertEquals(
            "0..2|2..0|0..0|empty|yes",
            template.render(mapOf("empty" to 5, "blank" to 7)),
        )
    }

    @Test
    fun `dotted and bracket dynamic boundaries use convertDrop without materializing`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquid(): Any? = "4tail"

                override fun toLiquidValue(): Any = error("materialized")

                override fun toLiquidString(): String = "ignored"
            }
        val template = LiquidTemplate.compile("{{ (values[0]..values.first) }}")
        assertEquals(
            "4..4",
            template.render(mapOf("values" to listOf(drop, drop))),
        )
    }

    @Test
    fun `raw strings coerce by prefix while retained Drops use strict Ruby integer parsing`() {
        val drop5tail =
            object : LiquidDrop {
                override fun toLiquidString(): String = "5tail"
            }
        val drop010 =
            object : LiquidDrop {
                override fun toLiquidString(): String = "010"
            }
        val dropx10 =
            object : LiquidDrop {
                override fun toLiquidString(): String = "0x10"
            }

        assertEquals(
            "5..10|0..0",
            LiquidTemplate.compile("{{ (a..b) }}|{{ (c..d) }}")
                .render(
                    mapOf(
                        "a" to "5tail",
                        "b" to "010",
                        "c" to "0x10",
                        "d" to "0x10",
                    )
                ),
        )
        assertEquals(
            "8..16",
            LiquidTemplate.compile("{{ (drop010..dropx10) }}")
                .render(mapOf("drop010" to drop010, "dropx10" to dropx10)),
        )
        val error =
            assertFailsWith<LiquidRenderException> {
                LiquidTemplate.compile("{{ (drop5tail..2) }}")
                    .render(mapOf("drop5tail" to drop5tail))
            }
        assertEquals("invalid integer", error.message)
    }

    @Test
    fun `strict Ruby integer conversion rejects malformed radix underscore and space forms`() {
        val invalidForms =
            listOf(
                "",
                "09",
                "0b_1",
                "0o_1",
                "0d_1",
                "1__2",
                "1_",
                "_1",
                "1 2",
                "- 5",
                "0x",
                "0x1g",
                "0_8",
                "5tail",
                "0x_1",
                "0_x1",
                "0b2",
            )
        for (form in invalidForms) {
            val drop =
                object : LiquidDrop {
                    override fun toLiquidString(): String = form
                }
            val error =
                assertFailsWith<LiquidRenderException> {
                    LiquidTemplate.compile("{{ (drop..2) }}").render(mapOf("drop" to drop))
                }
            assertEquals("invalid integer", error.message)
        }
    }

    @Test
    fun `strict Drop integer parsing accepts signed radix prefixes and surrounding whitespace`() {
        val cases =
            listOf(
                "+0xF" to "15",
                "-0O17" to "-15",
                "0D0010" to "10",
                "0B10_10" to "10",
                "0_7" to "7",
                "  +1_234\t" to "1234",
            )
        val template = LiquidTemplate.compile("{{ (bound..2) }}")
        for ((text, expected) in cases) {
            val drop =
                object : LiquidDrop {
                    override fun toLiquidString(): String = text

                    override fun toLiquidValue(): Any? =
                        error("Range must not materialize a retained Drop")
                }
            assertEquals("$expected..2", template.render(mapOf("bound" to drop)))
        }
    }

    @Test
    fun `retained Drop integer strings preserve sign and arbitrary precision`() {
        val big = "-123456789012345678901234567890"
        val dropBig =
            object : LiquidDrop {
                override fun toLiquidString(): String = big
            }
        val dropPos =
            object : LiquidDrop {
                override fun toLiquidString(): String = "+42"
            }
        assertEquals(
            "$big..42",
            LiquidTemplate.compile("{{ (dropBig..dropPos) }}")
                .render(mapOf("dropBig" to dropBig, "dropPos" to dropPos)),
        )
    }

    @Test
    fun `Range bounds use retained Drop text rather than its materialized output value`() {
        var valueCalls = 0
        val drop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? {
                    valueCalls++
                    return "9tail"
                }

                override fun toLiquidString(): String = "0x10"
            }
        assertEquals(
            "9tail|16..2",
            LiquidTemplate.compile("{{ drop }}|{{ (drop..2) }}").render(mapOf("drop" to drop)),
        )
        assertEquals(1, valueCalls)
    }

    @Test
    fun `Drop callback errors in range bounds preserve render line and original cause`() {
        val failure = IllegalStateException("Drop failed")
        val failing =
            object : LiquidDrop {
                override fun toLiquidString(): String = throw failure
            }
        val error =
            assertFailsWith<LiquidRenderException> {
                LiquidTemplate.compile("first\n{{ (failing..2) }}")
                    .render(mapOf("failing" to failing))
            }
        assertEquals(2, error.line)
        assertSame(failure, error.cause)
    }
}
