package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals

// Expected values were rendered with the reference Ruby Liquid 5.14 (strict2).
class KeywordLookupTest {
    private val env =
        mapOf(
            "nil" to mapOf("foo" to "N"),
            "true" to mapOf("foo" to "T", "a" to listOf(1, 2)),
            "empty" to mapOf("x" to "E"),
            "blank" to mapOf("x" to "B"),
            "null" to mapOf("x" to "U"),
            "false" to "F",
        )

    private fun render(source: String, data: Map<String, Any?> = env): String =
        LiquidTemplate.compile(source).render(data)

    @Test
    fun `a keyword followed by a lookup names a variable`() {
        assertEquals("N|N|", render("{{ nil.foo }}|{{ nil['foo'] }}|{{ nil.foo.bar }}"))
        assertEquals(
            "T|1|2|2",
            render("{{ true.foo }}|{{ true.a.first }}|{{ true.a[1] }}|{{ true.a.size }}"),
        )
        assertEquals("E|B|U", render("{{ empty.x }}|{{ blank.x }}|{{ null.x }}"))
        assertEquals("1|", render("{{ false.size }}|{{ true[0] }}"))
        assertEquals("N|T", render("{{ nil . foo }}|{{ true. foo }}"))
        assertEquals(
            "y|N|12",
            render(
                "{% if true.foo == 'T' %}y{% endif %}|{% assign z = nil.foo %}{{ z }}|" +
                    "{% for i in true.a %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `missing keyword variables render nothing`() {
        assertEquals(
            "||",
            render("{{ nil.foo }}|{{ nil['key'] }}|{{ nil.foo.bar.baz }}", emptyMap()),
        )
    }

    @Test
    fun `bare keywords stay literals`() {
        assertEquals(
            "|true|false||",
            render("{{ nil }}|{{ true }}|{{ false }}|{{ empty }}|{{ null }}"),
        )
        assertEquals("y|", render("{% if empty == '' %}y{% endif %}|{{ x | default: nil }}"))
        assertEquals(
            "0..3|012",
            render("{{ (nil..3) }}|{% for i in (nil..2) %}{{ i }}{% endfor %}", emptyMap()),
        )
    }
}
