package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CaptureScopeTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `capture shadows environment without mutating the caller map`() {
        val env = mutableMapOf<String, Any?>("x" to "old")
        assertEquals("new", render("{% capture x %}new{% endcapture %}{{ x }}", env))
        assertEquals("old", env["x"])
    }

    @Test
    fun `capture reads the previous target until the body finishes`() {
        assertEquals(
            "old-new",
            render("{% capture x %}{{ x }}-new{% endcapture %}{{ x }}", mapOf("x" to "old")),
        )
    }

    @Test
    fun `assign and capture overwrite the same render storage`() {
        assertEquals(
            "assigned|assigned-captured|final",
            render(
                "{% assign x = 'assigned' %}{{ x }}|{% capture x %}{{ x }}-captured{% endcapture %}{{ x }}|{% assign x = 'final' %}{{ x }}"
            ),
        )
    }

    @Test
    fun `assignments inside capture persist and affect later body output`() {
        assertEquals(
            "beforeafter|after",
            render(
                "{% assign y = 'before' %}{% capture x %}{{ y }}{% assign y = 'after' %}{{ y }}{% endcapture %}{{ x }}|{{ y }}"
            ),
        )
    }

    @Test
    fun `assignment to capture target inside body is replaced by the final captured string`() {
        assertEquals(
            "AB|AB",
            render("{% capture x %}A{% assign x = 'B' %}{{ x }}{% endcapture %}{{ x }}|{{ x }}"),
        )
    }

    @Test
    fun `executed if elsif and else captures persist outside their branches`() {
        for ((condition, expected) in listOf(1 to "if", 2 to "elsif", 3 to "else")) {
            assertEquals(
                expected,
                render(
                    "{% if choice == 1 %}{% capture x %}if{% endcapture %}{% elsif choice == 2 %}{% capture x %}elsif{% endcapture %}{% else %}{% capture x %}else{% endcapture %}{% endif %}{{ x }}",
                    mapOf("choice" to condition),
                ),
            )
        }
    }

    @Test
    fun `unexecuted capture neither overwrites target nor evaluates body`() {
        assertEquals(
            "old",
            render(
                "{% if false %}{% capture x %}{{ 1 | divided_by: 0 }}{% assign y = 'bad' %}{% endcapture %}{% endif %}{{ x }}{{ y }}",
                mapOf("x" to "old"),
            ),
        )
    }

    @Test
    fun `capture in loop accumulates using previous result and persists after loop`() {
        assertEquals(
            "1|12|123|123",
            render(
                "{% for i in (1..3) %}{% capture x %}{{ x }}{{ i }}{% endcapture %}{{ x }}|{% endfor %}{{ x }}"
            ),
        )
    }

    @Test
    fun `capture to loop variable writes render storage without replacing scoped variable`() {
        assertEquals(
            "12|saved2",
            render(
                "{% for i in (1..2) %}{% capture i %}saved{{ i }}{% endcapture %}{{ i }}{% endfor %}|{{ i }}",
                mapOf("i" to "environment"),
            ),
        )
    }

    @Test
    fun `nested loops retain outer lookup priority over captured assignments`() {
        assertEquals(
            "1122|saved2",
            render(
                "{% for i in (1..2) %}{% for j in (1..2) %}{% capture i %}saved{{ i }}{% endcapture %}{{ i }}{% endfor %}{% endfor %}|{{ i }}"
            ),
        )
    }

    @Test
    fun `capture does not hide parentloop metadata`() {
        assertEquals(
            "1.1;1.2;|2.1;2.2;|2.1;2.2;",
            render(
                "{% for i in (1..2) %}{% capture x %}{% for j in (1..2) %}{{ forloop.parentloop.index }}.{{ forloop.index }};{% endfor %}{% endcapture %}{{ x }}|{% endfor %}{{ x }}"
            ),
        )
    }

    @Test
    fun `zero iteration skips capture while for else capture persists`() {
        assertEquals(
            "old|else",
            render(
                "{% for i in (1..0) %}{% capture x %}bad{% endcapture %}{% endfor %}{{ x }}|{% for i in (1..0) %}{% else %}{% capture x %}else{% endcapture %}{% endfor %}{{ x }}",
                mapOf("x" to "old"),
            ),
        )
    }

    @Test
    fun `loop continuation state is shared across capture boundaries`() {
        assertEquals(
            "12|34",
            render(
                "{% capture x %}{% for i in (1..4) limit:2 %}{{ i }}{% endfor %}{% endcapture %}{{ x }}|{% for i in (1..4) offset:continue %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `repeated renders reset captured values and assignments from the body`() {
        // Kotlin render calls have independent contexts, unlike reused Ruby Template assigns.
        val template =
            LiquidTemplate.compile(
                "{{ x }}|{% if update %}{% capture x %}{{ value }}{% assign y = value %}{% endcapture %}{% endif %}{{ x }}|{{ y }}"
            )
        assertEquals("|one|one", template.render(mapOf("update" to true, "value" to "one")))
        assertEquals("|two|two", template.render(mapOf("update" to true, "value" to "two")))
        assertEquals("||", template.render())
        assertEquals("env|env|", template.render(mapOf("x" to "env")))
    }

    @Test
    fun `failed capture leaves no assignments or buffer state in the next render`() {
        val template =
            LiquidTemplate.compile(
                "[{% if run %}{% capture x %}partial{% assign y = 'set' %}{{ 1 | divided_by: divisor }}{% endcapture %}{% endif %}{{ x }}|{{ y }}]"
            )
        assertFailsWith<LiquidRenderException> {
            template.render(mapOf("run" to true, "divisor" to 0))
        }
        assertEquals("[|]", template.render())
        assertEquals("[partial1|set]", template.render(mapOf("run" to true, "divisor" to 1)))
    }

    @Test
    fun `loops inside capture restore outer loop variable and metadata`() {
        assertEquals(
            "ab:1/1|ab:2/2|",
            render(
                "{% for i in (1..2) %}{% capture x %}{% for i in items %}{{ i }}{% endfor %}{% endcapture %}{{ x }}:{{ i }}/{{ forloop.index }}|{% endfor %}",
                mapOf("items" to listOf("a", "b")),
            ),
        )
    }

    @Test
    fun `capture snapshots mutable loop metadata rather than storing the loop object`() {
        assertEquals(
            "1|2|3|3",
            render(
                "{% for i in (1..3) %}{% capture x %}{{ forloop.index }}{% endcapture %}{{ x }}|{% endfor %}{{ x }}"
            ),
        )
    }
}
