package com.m0n5t3r.boss.liquid

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LiquidDropTest {
    private class ComputedDrop(private val value: BigInteger) : LiquidDrop {
        override fun get(key: Any?): Any? =
            when (key) {
                "nested" -> this
                "square" -> ComputedDrop(value * value)
                "value" -> value
                else -> null
            }

        override fun toLiquidValue(): Any? = value
    }

    private fun boxed(value: Any?): LiquidDrop =
        object : LiquidDrop {
            override fun toLiquidValue(): Any? = value
        }

    @Test
    fun `nested Drop lookup keeps properties until value consumption`() {
        val template =
            LiquidTemplate.compile(
                "{{ item.nested.square.nested.square }}|{{ item.value }}|{{ item.secret }}"
            )
        assertEquals("81|3|", template.render(mapOf("item" to ComputedDrop(BigInteger.valueOf(3)))))
        assertEquals("16|2|", template.render(mapOf("item" to ComputedDrop(BigInteger.valueOf(2)))))
    }

    @Test
    fun `bracket keys retain integer string and dynamic key distinctions`() {
        val product =
            object : LiquidDrop {
                private val variants = listOf("small", "large")

                override fun get(key: Any?): Any? =
                    when (key) {
                        is BigInteger ->
                            if (key.bitLength() <= 31) variants.getOrNull(key.toInt()) else null
                        "0" -> "SKU-0"
                        else -> null
                    }
            }
        val template =
            LiquidTemplate.compile("{{ product[0] }}|{{ product['0'] }}|{{ product[key] }}")
        assertEquals(
            "small|SKU-0|large",
            template.render(mapOf("product" to product, "key" to BigInteger.ONE)),
        )
        assertEquals(
            "small|SKU-0|SKU-0",
            template.render(mapOf("product" to product, "key" to "0")),
        )
        assertEquals(
            "",
            LiquidTemplate.compile("{{ product[999999999999999999999] }}")
                .render(mapOf("product" to product)),
        )
    }

    @Test
    fun `decimal lookup keys reach host values as BigDecimal and keep literal output`() {
        val decimal = BigDecimal("0.00001")
        val drop =
            object : LiquidDrop {
                override fun get(key: Any?): Any? = key?.takeIf {
                    it.javaClass == BigDecimal::class.java && it == decimal
                }
            }
        val backingMap = mapOf<Any?, String>(decimal to "found")
        val map =
            object : Map<Any?, String> by backingMap {
                override fun containsKey(key: Any?): Boolean =
                    key?.javaClass == BigDecimal::class.java && backingMap.containsKey(key)

                override fun get(key: Any?): String? =
                    if (key?.javaClass == BigDecimal::class.java) backingMap[key] else null
            }
        val template =
            LiquidTemplate.compile(
                "{% assign key = 0.00001 %}{{ drop[0.00001] }}|{{ drop[key] }}|" +
                    "{{ map[0.00001] }}|{{ map[key] }}|{{ key }}"
            )

        assertEquals(
            "0.00001|0.00001|found|found|1.0e-05",
            template.render(mapOf("drop" to drop, "map" to map)),
        )
    }

    @Test
    fun `Drop false and nil are falsy but not empty while zero and empty string are truthy`() {
        val template =
            LiquidTemplate.compile(
                "{% if value %}T{% else %}F{% endif %}:{% if value == empty %}E{% else %}N{% endif %}"
            )
        for ((value, expected) in
            listOf(
                false to "F:N",
                null to "F:N",
                0 to "T:N",
                "" to "T:E",
                emptyList<Any?>() to "T:E",
            )) {
            assertEquals(expected, template.render(mapOf("value" to boxed(value))))
        }
    }

    @Test
    fun `opaque Drop uses explicit text and remains truthy`() {
        val opaque =
            object : LiquidDrop {
                override fun toLiquidString(): String = "visible"
            }
        val template =
            LiquidTemplate.compile(
                "{{ value | upcase }}:{% if value %}T{% else %}F{% endif %}:{% if value == empty %}E{% else %}N{% endif %}"
            )
        assertEquals("VISIBLE:T:N", template.render(mapOf("value" to opaque)))
    }

    @Test
    fun `Drop conversion is applied to lookup results and filter operands`() {
        val converted =
            object : LiquidDrop {
                override fun toLiquid(): Any? =
                    mapOf(
                        "count" to boxed(BigInteger("999999999999999999999")),
                        "name" to boxed("Ada"),
                    )
            }
        val template =
            LiquidTemplate.compile("{{ value.count | plus: 1 }}|{{ value.name | upcase }}")
        assertEquals("1000000000000000000000|ADA", template.render(mapOf("value" to converted)))
    }

    @Test
    fun `iterable Drop has scoped loop variables nested metadata and empty branch`() {
        class Items(private val items: List<Any?>) : LiquidDrop, Iterable<Any?> {
            override fun iterator(): Iterator<Any?> = items.iterator()
        }
        val template =
            LiquidTemplate.compile(
                "{% for item in items %}{{ forloop.index }}={{ item }}[{% for item in inner %}{{ forloop.parentloop.index }}.{{ forloop.index }}={{ item }}{% endfor %}]{{ item }};{% else %}empty{% endfor %}|{{ item }}|{{ forloop }}"
            )
        val environment =
            mapOf(
                "items" to Items(listOf("a", "b")),
                "inner" to Items(listOf("x")),
                "item" to "outside",
            )
        assertEquals("1=a[1.1=x]a;2=b[2.1=x]b;|outside|", template.render(environment))
        assertEquals(
            "empty|outside|",
            template.render(environment + ("items" to Items(emptyList()))),
        )
    }

    @Test
    fun `Drop access errors retain the expression line and original cause`() {
        val failure = IllegalStateException("Cannot load product")
        val drop =
            object : LiquidDrop {
                override fun get(key: Any?): Any? = throw failure
            }
        val error =
            assertFailsWith<LiquidRenderException> {
                LiquidTemplate.compile("first\n{{ product.title }}")
                    .render(mapOf("product" to drop))
            }
        assertEquals(2, error.line)
        assertEquals("Cannot load product", error.message)
        assertEquals(failure, error.cause)
    }

    @Test
    fun `cyclic Drop conversion fails at the consumer source line`() {
        lateinit var first: LiquidDrop
        lateinit var second: LiquidDrop
        first =
            object : LiquidDrop {
                override fun toLiquid(): Any? = second
            }
        second =
            object : LiquidDrop {
                override fun toLiquid(): Any? = first
            }
        val error =
            assertFailsWith<LiquidRenderException> {
                LiquidTemplate.compile("first\n{% if value == empty %}empty{% endif %}")
                    .render(mapOf("value" to first))
            }
        assertEquals(2, error.line)
    }

    @Test
    fun `malformed blocks and brackets fail rather than rendering incomplete templates`() {
        for (source in
            listOf(
                "first\n{% if value %}yes",
                "first\n{% for item in items %}item",
                "first\n{% else %}",
                "first\n{{ value[0 }}",
            )) {
            val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
            assertEquals(2, error.line)
        }
    }
}
