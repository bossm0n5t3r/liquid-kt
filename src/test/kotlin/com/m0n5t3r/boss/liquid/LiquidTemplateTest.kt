package com.m0n5t3r.boss.liquid

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LiquidTemplateTest {
    @Test
    fun `literal text is preserved including unicode and newlines`() {
        val source = "Hello, 세계!\n\nLine two."
        assertEquals(source, LiquidTemplate.compile(source).render())
    }

    @Test
    fun `string literals are rendered`() {
        assertEquals("hello", LiquidTemplate.compile("{{ \"hello\" }}").render())
        assertEquals("hello", LiquidTemplate.compile("{{ 'hello' }}").render())
    }

    @Test
    fun `integer literal is rendered`() {
        assertEquals("42", LiquidTemplate.compile("{{ 42 }}").render())
        assertEquals("-7", LiquidTemplate.compile("{{ -7 }}").render())
    }

    @Test
    fun `decimal literal is rendered`() {
        assertEquals("3.14", LiquidTemplate.compile("{{ 3.14 }}").render())
        assertEquals("-0.5", LiquidTemplate.compile("{{ -0.5 }}").render())
    }

    @Test
    fun `boolean and nil literals are distinguished`() {
        assertEquals("true", LiquidTemplate.compile("{{ true }}").render())
        assertEquals("false", LiquidTemplate.compile("{{ false }}").render())
        assertEquals("", LiquidTemplate.compile("{{ nil }}").render())
    }

    @Test
    fun `variable is looked up from environment`() {
        val template = LiquidTemplate.compile("{{ name }}")
        assertEquals("Ada", template.render(mapOf("name" to "Ada")))
    }

    @Test
    fun `missing variable renders as empty string`() {
        assertEquals("", LiquidTemplate.compile("{{ missing }}").render())
    }

    @Test
    fun `explicit null renders as empty string like missing`() {
        assertEquals("", LiquidTemplate.compile("{{ value }}").render(mapOf("value" to null)))
    }

    @Test
    fun `false renders as false not empty`() {
        assertEquals("false", LiquidTemplate.compile("{{ value }}").render(mapOf("value" to false)))
    }

    @Test
    fun `dotted map path is resolved`() {
        val template = LiquidTemplate.compile("{{ user.name.first }}")
        val env = mapOf("user" to mapOf("name" to mapOf("first" to "Ada")))
        assertEquals("Ada", template.render(env))
    }

    @Test
    fun `mixed access evaluates bracket variables from the render environment`() {
        val template = LiquidTemplate.compile("{{ catalog[selection.name][position].title }}")
        val environment =
            mapOf(
                "catalog" to
                    mapOf("books" to listOf(mapOf("title" to "Ada"), mapOf("title" to "Grace"))),
                "selection" to mapOf("name" to "books"),
                "position" to 1,
            )
        assertEquals("Grace", template.render(environment))
    }

    @Test
    fun `path through non-map returns nil`() {
        val template = LiquidTemplate.compile("{{ user.age.foo }}")
        val env = mapOf("user" to mapOf("age" to 30))
        assertEquals("", template.render(env))
    }

    @Test
    fun `list is flattened and joined without separators`() {
        val template = LiquidTemplate.compile("{{ items }}")
        assertEquals("abc", template.render(mapOf("items" to listOf("a", "b", "c"))))
    }

    @Test
    fun `nested list is flattened recursively`() {
        val template = LiquidTemplate.compile("{{ items }}")
        assertEquals("1234", template.render(mapOf("items" to listOf(listOf(1, 2), listOf(3, 4)))))
    }

    @Test
    fun `upcase filter uppercases strings`() {
        assertEquals("HELLO", LiquidTemplate.compile("{{ \"hello\" | upcase }}").render())
    }

    @Test
    fun `upcase filter can be chained`() {
        assertEquals("HELLO", LiquidTemplate.compile("{{ \"hello\" | upcase | upcase }}").render())
    }

    @Test
    fun `unknown simple filter passes input through unchanged`() {
        val source = "line one\n{{ \"X\" | nonexistent_filter }}\nline three"
        assertEquals("line one\nX\nline three", LiquidTemplate.compile(source).render())
    }

    @Test
    fun `unknown simple filter on integer passes value through`() {
        assertEquals("42", LiquidTemplate.compile("{{ 42 | nonexistent_filter }}").render())
    }

    @Test
    fun `unsupported host object type throws render exception`() {
        class Unknown
        val error =
            assertFailsWith<LiquidRenderException> {
                LiquidTemplate.compile("{{ value }}").render(mapOf("value" to Unknown()))
            }
        assertEquals(1, error.line)
    }

    @Test
    fun `malformed expression throws parse exception with line`() {
        val source = "first\n{{ . }}\nthird"
        val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
        assertEquals(2, error.line)
    }

    @Test
    fun `invalid number throws parse exception`() {
        val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile("{{ 1. }}") }
        assertEquals(1, error.line)
    }

    @Test
    fun `blank output renders nothing`() {
        assertEquals(
            "a  b|x|y",
            LiquidTemplate.compile("a {{}} b|{{ }}x|{% if true %}{{\n\t}}y{% endif %}").render(),
        )
    }

    @Test
    fun `blank output with whitespace control trims both sides`() {
        assertEquals("ab", LiquidTemplate.compile("a {{-}} b").render())
        assertEquals("ab", LiquidTemplate.compile("a {{- -}} b").render())
    }

    @Test
    fun `output with only non-Ruby whitespace still throws parse exception`() {
        val error =
            assertFailsWith<LiquidParseException> { LiquidTemplate.compile("x\n{{\u00a0}}") }
        assertEquals(2, error.line)
    }

    @Test
    fun `output with filter but no value throws parse exception`() {
        assertFailsWith<LiquidParseException> { LiquidTemplate.compile("{{ | upcase }}") }
    }

    @Test
    fun `unclosed output throws parse exception`() {
        val source = "start\n{{ \"never closed\" "
        val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
        assertEquals(2, error.line)
    }

    @Test
    fun `multiple renders use independent inputs`() {
        val template = LiquidTemplate.compile("{{ name }}")
        assertEquals("Ada", template.render(mapOf("name" to "Ada")))
        assertEquals("Grace", template.render(mapOf("name" to "Grace")))
        assertEquals("", template.render())
    }

    @Test
    fun `decimal from big decimal environment value is rendered`() {
        val template = LiquidTemplate.compile("{{ price }}")
        assertEquals("19.99", template.render(mapOf("price" to BigDecimal("19.99"))))
    }

    @Test
    fun `Liquid string literals preserve backslashes`() {
        assertEquals("a\\nb", LiquidTemplate.compile("{{ 'a\\nb' }}").render())
    }

    @Test
    fun `output delimiter terminates even inside quotes`() {
        val error =
            assertFailsWith<LiquidParseException> { LiquidTemplate.compile("first\n{{ '}}' }}") }
        assertEquals(2, error.line)
    }

    @Test
    fun `unsupported tags do not pass through as literal text`() {
        val error =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("first\n{% nonexistent_tag %}")
            }
        assertEquals(2, error.line)
    }

    @Test
    fun `upcase stringifies numbers and nil`() {
        assertEquals(
            "42||FALSE",
            LiquidTemplate.compile("{{ 42 | upcase }}|{{ nil | upcase }}|{{ false | upcase }}")
                .render(),
        )
    }

    @Test
    fun `large integer literals do not overflow`() {
        val integer = "999999999999999999999999"
        assertEquals(integer, LiquidTemplate.compile("{{ $integer }}").render())
    }

    @Test
    fun `decimal literals retain decimal type without insignificant zeros`() {
        assertEquals("2.0", LiquidTemplate.compile("{{ 2.00 }}").render())
    }

    @Test
    fun `mixed integer and decimal values preserve precision in addition and equality`() {
        val integer = "999999999999999999999999"
        val template =
            LiquidTemplate.compile(
                "{{ $integer | plus: 0.5 }}|{% if $integer == $integer.0 %}true{% endif %}"
            )
        assertEquals("$integer.5|true", template.render())
    }

    @Test
    fun `multiline string keeps subsequent error line accurate`() {
        val error =
            assertFailsWith<LiquidParseException> {
                LiquidTemplate.compile("{{ 'first\nsecond'\n. }}")
            }
        assertEquals(3, error.line)
    }

    // Expected values were rendered with the reference Ruby Liquid 5.14.
    @Test
    fun `host floats render with Ruby's Float#to_s layout`() {
        assertEquals(
            "10000000.0|1.0e-05|1.0e+15|123456789012345.6|-2.5e-07|0.0001|1.0e+200.5",
            LiquidTemplate.compile("{{ a }}|{{ b }}|{{ c }}|{{ d }}|{{ e }}|{{ f }}|{{ g }}")
                .render(
                    mapOf(
                        "a" to 1.0e7,
                        "b" to 1.0e-5,
                        "c" to 1.0e15,
                        "d" to 123456789012345.6,
                        "e" to -2.5e-7,
                        "f" to 0.0001,
                        "g" to listOf(1.0e20, 0.5),
                    )
                ),
        )
    }

    @Test
    fun `host floating point zero retains its sign`() {
        assertEquals(
            "-0.0|-0.0|0.0",
            LiquidTemplate.compile("{{ double }}|{{ float }}|{{ positive }}")
                .render(mapOf("double" to -0.0, "float" to -0.0f, "positive" to 0.0)),
        )
    }
}
