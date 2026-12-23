package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals

// Expected values were rendered with the reference Ruby Liquid 5.14.
class NumberFilterTest {
    private fun render(source: String): String = LiquidTemplate.compile(source).render()

    @Test
    fun `round rounds half away from zero`() {
        assertEquals(
            "3|-3|3.14|1300|5|4|2.0",
            render(
                "{{ 2.5 | round }}|{{ -2.5 | round }}|{{ 3.14159 | round: 2 }}|{{ 1250 | round: -2 }}|" +
                    "{{ 5 | round: 2 }}|{{ \"3.7\" | round }}|{{ 2.0 | round: 1 }}"
            ),
        )
    }

    @Test
    fun `ceil and floor return integers`() {
        assertEquals(
            "2|-1|1|-2|4|4",
            render(
                "{{ 1.2 | ceil }}|{{ -1.2 | ceil }}|{{ 1.8 | floor }}|{{ -1.2 | floor }}|" +
                    "{{ \"3.5\" | ceil }}|{{ 4 | floor }}"
            ),
        )
    }

    @Test
    fun `at_least and at_most clamp numbers`() {
        assertEquals(
            "5|4|3|4|5",
            render(
                "{{ 4 | at_least: 5 }}|{{ 4 | at_least: 3 }}|{{ 4.5 | at_most: 3 }}|" +
                    "{{ 4 | at_most: 4.5 }}|{{ \"8\" | at_most: 5 }}"
            ),
        )
    }

    @Test
    fun `strings convert like Ruby to_number`() {
        assertEquals(
            "6|12|1001|1|2.5|1|-8",
            render(
                "{{ \"6-3\" | plus: 0 }}|{{ \" 12abc\" | plus: 0 }}|{{ \"1_000\" | plus: 1 }}|" +
                    "{{ \"1e3\" | plus: 0 }}|{{ \" 2.5 \" | plus: 0 }}|{{ \"abc\" | plus: 1 }}|" +
                    "{{ \"-7x\" | minus: 1 }}"
            ),
        )
    }
}
