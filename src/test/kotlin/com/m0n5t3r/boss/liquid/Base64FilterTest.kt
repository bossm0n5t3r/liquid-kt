package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class Base64FilterTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `encode uses the output form of the input`() {
        assertEquals(
            "4pyFIMOp|Pz8+|Pz8-|YWI=|",
            render(
                "{{ '✅ é' | base64_encode }}|{{ '??>' | base64_encode }}|" +
                    "{{ '??>' | base64_url_safe_encode }}|{{ 'ab' | base64_url_safe_encode }}|" +
                    "{{ nil | base64_encode }}"
            ),
        )
        assertEquals("MS4uMw==", render("{{ (1..3) | base64_encode }}"))
        assertEquals(
            "WyJmb28iLCAiYmFyIl0=|eyJmb28iPT4iYmFyIn0=",
            render(
                "{{ a | base64_encode }}|{{ h | base64_encode }}",
                mapOf("a" to listOf("foo", "bar"), "h" to mapOf("foo" to "bar")),
            ),
        )
    }

    @Test
    fun `url-safe decode accepts both alphabets and missing padding`() {
        assertEquals(
            "foo|foob|??>|??>|✅ é",
            render(
                "{{ 'Zm9v' | base64_url_safe_decode }}|{{ 'Zm9vYg' | base64_url_safe_decode }}|" +
                    "{{ 'Pz8-' | base64_url_safe_decode }}|{{ 'Pz8+' | base64_url_safe_decode }}|" +
                    "{{ '4pyFIMOp' | base64_decode }}"
            ),
        )
    }

    @Test
    fun `bytes that are not UTF-8 keep their count`() {
        assertEquals("2", render("{{ '-_8' | base64_url_safe_decode | size }}"))
    }

    @Test
    fun `decode rejects nonzero padding bits`() {
        assertEquals(
            "f|fo|f|fo",
            render(
                "{{ 'Zg==' | base64_decode }}|{{ 'Zm8=' | base64_decode }}|" +
                    "{{ 'Zg' | base64_url_safe_decode }}|{{ 'Zm8' | base64_url_safe_decode }}"
            ),
        )
        for ((value, filter) in
            listOf(
                "Zh==" to "base64_decode",
                "Zm9=" to "base64_decode",
                "Zh" to "base64_url_safe_decode",
                "Zm9" to "base64_url_safe_decode",
            )) {
            assertEquals(
                "invalid base64 provided to $filter",
                assertFailsWith<LiquidRenderException> { render("{{ '$value' | $filter }}") }
                    .message,
            )
        }
    }

    @Test
    fun `strict decode rejects missing padding and whitespace`() {
        for (source in
            listOf("{{ 'Zm9vYg' | base64_decode }}", "{{ 'Zm9v YQ==' | base64_decode }}")) {
            assertEquals(
                "invalid base64 provided to base64_decode",
                assertFailsWith<LiquidRenderException> { render(source) }.message,
            )
        }
        assertEquals(
            "invalid base64 provided to base64_url_safe_decode",
            assertFailsWith<LiquidRenderException> {
                    render("{{ 'Zm9vYg=' | base64_url_safe_decode }}")
                }
                .message,
        )
    }
}
