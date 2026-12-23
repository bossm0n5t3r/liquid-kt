package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ComparisonOperatorTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun condition(expression: String, env: Map<String, Any?> = emptyMap()): String =
        render("{% if $expression %}T{% else %}F{% endif %}", env)

    @Test
    fun `ordering operators compare numbers across representations`() {
        assertEquals("T", condition("count > 5", mapOf("count" to 10)))
        assertEquals("T", condition("count < 5", mapOf("count" to 3)))
        assertEquals("T", condition("count >= 5", mapOf("count" to 5)))
        assertEquals("T", condition("count <= 5", mapOf("count" to 5)))
        assertEquals("F", condition("0 > 0"))
        assertEquals("T", condition("1.5 > 1"))
        assertEquals("T", condition("-2 < -1.5"))
        assertEquals("T", condition("value >= 2.0", mapOf("value" to 2L)))
        assertEquals("T", condition("value < 1", mapOf("value" to 0.5)))
    }

    @Test
    fun `strings compare by code point`() {
        assertEquals("T", condition("'apple' < 'banana'"))
        assertEquals("T", condition("'apple' <= 'apple'"))
        assertEquals("F", condition("'apple' > 'apple'"))
        assertEquals("T", condition("'B' < 'a'"))
        assertEquals("T", condition("'ab' > 'a'"))
        // A supplementary code point sorts after U+FFFD, unlike UTF-16 code unit order.
        assertEquals("T", condition("a > b", mapOf("a" to "😀", "b" to "�")))
    }

    @Test
    fun `ordering with nil or unordered values is false without error`() {
        for (expression in
            listOf(
                "null <= 10",
                "10 > null",
                "nil < 1",
                "missing >= 0",
                "5 > true",
                "true < 5",
                "list > 0",
                "map < 1",
                "(1..3) > 0",
                "5 > empty",
            )) {
            assertEquals(
                "F",
                condition(expression, mapOf("list" to listOf(1), "map" to mapOf("a" to 1))),
                expression,
            )
        }
    }

    @Test
    fun `ordering a number against a string fails like Ruby`() {
        val integer = assertFailsWith<LiquidRenderException> { condition("5 > 'x'") }
        assertEquals("comparison of Integer with String failed", integer.message)
        assertEquals(1, integer.line)

        val float = assertFailsWith<LiquidRenderException> { condition("1.5 < '2'") }
        assertEquals("comparison of Float with String failed", float.message)

        val string =
            assertFailsWith<LiquidRenderException> { render("\n{% if 'x' < 5 %}{% endif %}") }
        assertEquals("comparison of String with 5 failed", string.message)
        assertEquals(2, string.line)
    }

    @Test
    fun `comparison errors report the operator line`() {
        val chained =
            assertFailsWith<LiquidRenderException> {
                render("{% if a\n  or b\n  or c > 'x' %}{% endif %}", mapOf("c" to 1))
            }
        assertEquals(3, chained.line)

        val operatorOnNextLine =
            assertFailsWith<LiquidRenderException> { render("{% if 1\n< 'x' %}{% endif %}") }
        assertEquals(2, operatorOnNextLine.line)

        val output =
            assertFailsWith<LiquidRenderException> { render("a\n{% if 1\n\n>= 'x' %}{% endif %}") }
        assertEquals(4, output.line)

        val elsif =
            assertFailsWith<LiquidRenderException> {
                render("{% if false %}\n{% elsif\n'x' <= 2 %}{% endif %}")
            }
        assertEquals(3, elsif.line)
    }

    @Test
    fun `drop errors in logical operands report the operator line`() {
        val failing =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = throw IllegalStateException("boom")
            }
        val error =
            assertFailsWith<LiquidRenderException> {
                render("{% if false\n  or drop %}{% endif %}", mapOf("drop" to failing))
            }
        assertEquals("boom", error.message)
        assertEquals(2, error.line)
    }

    @Test
    fun `diamond is an alias of not equal`() {
        assertEquals("T", condition("1 <> 2"))
        assertEquals("F", condition("'a' <> 'a'"))
        assertEquals("T", condition("value <> nil", mapOf("value" to 1)))
    }

    @Test
    fun `contains checks substrings of strings`() {
        assertEquals("T", condition("title contains 'hello'", mapOf("title" to "say hello")))
        assertEquals("T", condition("'bob' contains 'o'"))
        assertEquals("F", condition("'bob' contains 'f'"))
        assertEquals("T", condition("'v12' contains 12"))
        assertEquals("T", condition("'x1.5' contains 1.5"))
        assertEquals("T", condition("'a-and-or-b' contains 'a-and-or-b'"))
    }

    @Test
    fun `contains checks collection elements without type coercion`() {
        val env =
            mapOf(
                "tags" to listOf("new", "sale"),
                "numbers" to listOf(1, 2, 3),
                "strings" to listOf("1", "2"),
                "array" to arrayOf("a", "b"),
                "set" to setOf("x"),
                "with_nil" to listOf(1, null),
            )
        assertEquals("T", condition("tags contains 'sale'", env))
        assertEquals("F", condition("tags contains 'old'", env))
        assertEquals("T", condition("numbers contains 2", env))
        assertEquals("T", condition("numbers contains 2.0", env))
        assertEquals("F", condition("strings contains 2", env))
        assertEquals("T", condition("array contains 'b'", env))
        assertEquals("T", condition("set contains 'x'", env))
        assertEquals("F", condition("with_nil contains nil", env))
    }

    @Test
    fun `contains checks map keys and range bounds`() {
        val env = mapOf("map" to mapOf("a" to 1))
        assertEquals("T", condition("map contains 'a'", env))
        assertEquals("F", condition("map contains 1", env))
        assertEquals("T", condition("(1..5) contains 3"))
        assertEquals("T", condition("(1..5) contains 2.5"))
        assertEquals("F", condition("(1..5) contains 6"))
        assertEquals("F", condition("(1..5) contains '3'"))
    }

    @Test
    fun `contains is false for nil false and unsupported operands`() {
        assertEquals("F", condition("nil contains 'x'"))
        assertEquals("F", condition("missing contains 'x'"))
        assertEquals("F", condition("'false' contains false"))
        assertEquals("F", condition("5 contains 5"))
        assertEquals("F", condition("true contains true"))
    }

    @Test
    fun `operators use drop values`() {
        val one =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = 1
            }
        val zero =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = 0
            }
        val env = mapOf("one" to one, "zero" to zero, "list" to listOf(1))
        assertEquals("T", condition("one > 0", env))
        assertEquals("T", condition("0 < one", env))
        assertEquals("T", condition("one > zero", env))
        assertEquals("T", condition("list contains one", env))
    }

    @Test
    fun `operators work with dotted and bracket paths`() {
        val env =
            mapOf(
                "cart" to mapOf("item_count" to 5),
                "settings" to mapOf("threshold" to 3),
                "keys" to listOf("item_count"),
            )
        assertEquals("T", condition("cart.item_count > settings.threshold", env))
        assertEquals("T", condition("cart[keys[0]] >= 5", env))
    }

    @Test
    fun `comparisons drive elsif and unless`() {
        assertEquals(
            "1",
            render("{% if 0 != 0 %}0{% elsif 1 == 1%}1{% else %}2{% endif %}"),
        )
        assertEquals(
            "12",
            render(
                "{% for i in (1..5) %}{% unless i < 3 %}{% break %}{% endunless %}{{ i }}{% endfor %}"
            ),
        )
        assertEquals(
            "12",
            render(
                "{% for i in (1..5) %}{% if i > 1 %}{% if i == 3 %}{% break %}{% endif %}{% endif %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `identifiers that start with an operator name remain variables`() {
        assertEquals("T", condition("containsall == true", mapOf("containsall" to true)))
        assertEquals(
            "T",
            condition("android.name == 'Roy'", mapOf("android" to mapOf("name" to "Roy"))),
        )
        assertEquals("T", condition("order.count == 0", mapOf("order" to mapOf("count" to 0))))
    }

    @Test
    fun `operators require a right operand`() {
        for (source in
            listOf(
                "{% if a > %}{% endif %}",
                "{% if a contains %}{% endif %}",
                "{% if a < = b %}{% endif %}",
                "{% if a >> b %}{% endif %}",
            )) {
            assertFailsWith<LiquidParseException>(source) { render(source) }
        }
    }
}
