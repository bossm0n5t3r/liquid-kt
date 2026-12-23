package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals

// Expected values were rendered with the reference Ruby Liquid 5.14.
class PropertyCommandTest {
    private val env =
        mapOf(
            "h" to linkedMapOf("a" to 1, "b" to 2),
            "e" to emptyMap<String, Any?>(),
            "k" to mapOf("first" to "F", "size" to "S"),
            "a" to listOf(1, 2, 3),
            "s" to "hello",
            "t" to "",
            "u" to "é",
            "supplementary" to "😀é",
            "n" to 42,
        )

    private fun render(source: String): String = LiquidTemplate.compile(source).render(env)

    @Test
    fun `hash commands need dot notation`() {
        assertEquals(
            "a1||2||||0",
            render(
                "{{ h.first }}|{{ h.last }}|{{ h.size }}|{{ h['first'] }}|{{ h['size'] }}|" +
                    "{{ e.first }}|{{ e.size }}"
            ),
        )
        assertEquals(
            "a-1-2|a",
            render(
                "{% assign x = h.first %}{{ x[0] }}-{{ x[1] }}-{{ x.size }}|{{ h.first.first }}"
            ),
        )
    }

    @Test
    fun `keys win over commands`() {
        assertEquals("F|S|S", render("{{ k.first }}|{{ k.size }}|{{ k['size'] }}"))
    }

    @Test
    fun `array commands need dot notation`() {
        assertEquals(
            "1|3|3|||",
            render(
                "{{ a.first }}|{{ a.last }}|{{ a.size }}|{{ a['first'] }}|{{ a['size'] }}|" +
                    "{% assign key = 'size' %}{{ a[key] }}"
            ),
        )
    }

    @Test
    fun `string commands return characters`() {
        assertEquals(
            "5|h|o||[]|[]|éé",
            render(
                "{{ s.size }}|{{ s.first }}|{{ s.last }}|{{ s['size'] }}|[{{ t.first }}]|" +
                    "[{{ t.last }}]|{{ u.first }}{{ u.last }}"
            ),
        )
    }

    @Test
    fun `string size command and filter count the same characters`() {
        assertEquals("2|2", render("{{ supplementary.size }}|{{ supplementary | size }}"))
    }

    @Test
    fun `range commands use the bounds`() {
        assertEquals(
            "3|5|3|5|1|0|",
            render(
                "{% assign r = (3..5) %}{% assign q = (5..1) %}{{ r.first }}|{{ r.last }}|" +
                    "{{ r.size }}|{{ q.first }}|{{ q.last }}|{{ q.size }}|{{ r['first'] }}"
            ),
        )
    }

    @Test
    fun `integer size is its byte size`() {
        assertEquals("|8", render("{{ n.first }}|{{ n.size }}"))
    }
}
