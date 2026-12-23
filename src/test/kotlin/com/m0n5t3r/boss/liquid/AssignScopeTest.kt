package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AssignScopeTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `assign overwrites the rendered environment without mutating the caller map`() {
        val env = mutableMapOf<String, Any?>("y" to 2)
        assertEquals("9", render("{% assign y = 9 %}{{ y }}", env))
        assertEquals(2, env["y"])
    }

    @Test
    fun `repeated renders of the same compiled template reset assign state`() {
        // Kotlin render calls create independent contexts rather than reusing Ruby Template
        // assigns.
        val template =
            LiquidTemplate.compile("{{ x }}|{% if update %}{% assign x = n %}{% endif %}{{ x }}")
        assertEquals("|1", template.render(mapOf("update" to true, "n" to 1)))
        assertEquals("|2", template.render(mapOf("update" to true, "n" to 2)))
        assertEquals("|", template.render(emptyMap()))
    }

    @Test
    fun `assign inside an executed else branch is visible after the block`() {
        assertEquals(
            "else",
            render(
                "{% if false %}{% assign x = 'if' %}{% else %}{% assign x = 'else' %}{% endif %}{{ x }}"
            ),
        )
    }

    @Test
    fun `assign inside an executed if branch is visible after the block`() {
        assertEquals("5", render("{% if true %}{% assign x = 5 %}{% endif %}{{ x }}"))
    }

    @Test
    fun `assign inside an executed elsif branch is visible after the block`() {
        assertEquals(
            "2",
            render(
                "{% if false %}{% assign x = 1 %}{% elsif true %}{% assign x = 2 %}{% else %}{% assign x = 3 %}{% endif %}{{ x }}"
            ),
        )
    }

    @Test
    fun `unexecuted else branch has no side effect`() {
        assertEquals(
            "1",
            render("{% if true %}{% assign x = 1 %}{% else %}{% assign x = 2 %}{% endif %}{{ x }}"),
        )
    }

    @Test
    fun `unexecuted elsif branch has no side effect`() {
        assertEquals(
            "1",
            render(
                "{% if true %}{% assign x = 1 %}{% elsif true %}{% assign x = 2 %}{% endif %}{{ x }}"
            ),
        )
    }

    @Test
    fun `assign inside a loop persists outside and accumulates across iterations`() {
        assertEquals(
            "136|6",
            render(
                "{% assign s = 0 %}{% for i in (1..3) %}{% assign s = s | plus: i %}{{ s }}{% endfor %}|{{ s }}"
            ),
        )
    }

    @Test
    fun `outer assignment is read in a loop and overwritten at root scope`() {
        assertEquals(
            "101|2",
            render(
                "{% assign a = 10 %}{% for i in (1..2) %}{{ a }}{% assign a = i %}{% endfor %}|{{ a }}"
            ),
        )
    }

    @Test
    fun `assigning the same name as the loop variable does not affect the scoped loop variable`() {
        assertEquals(
            "123|99",
            render("{% for i in (1..3) %}{% assign i = 99 %}{{ i }}{% endfor %}|{{ i }}"),
        )
    }

    @Test
    fun `nested loop inner assignment writes root scope and does not disturb outer loop variable`() {
        assertEquals(
            "1.11.22.12.2|2",
            render(
                "{% for i in (1..2) %}{% for j in (1..2) %}{% assign i = j %}{{ i }}.{{ j }}{% endfor %}{% endfor %}|{{ i }}"
            ),
        )
    }

    @Test
    fun `outer assignment is readable inside nested loops and keeps its value after them`() {
        assertEquals(
            "AAAA|A",
            render(
                "{% assign outer = 'A' %}{% for i in (1..2) %}{% for j in (1..2) %}{{ outer }}{% endfor %}{% endfor %}|{{ outer }}"
            ),
        )
    }

    @Test
    fun `assignment in an outer loop is visible to the inner loop and persists after all loops`() {
        assertEquals(
            "BBBB|B",
            render(
                "{% assign outer = 'A' %}{% for i in (1..2) %}{% assign outer = 'B' %}{% for j in (1..2) %}{{ outer }}{% endfor %}{% endfor %}|{{ outer }}"
            ),
        )
    }

    @Test
    fun `nil assignment inside nested loops leaves the scoped loop variable visible and shadows the name after the loops`() {
        assertEquals(
            "1122|",
            render(
                "{% for x in (1..2) %}{% for y in (1..2) %}{% assign x = nil %}{{ x }}{% endfor %}{% endfor %}|{{ x }}"
            ),
        )
    }

    @Test
    fun `using the current loop variable on the RHS of an assign to the same name writes root scope without changing the loop variable`() {
        assertEquals(
            "123|13",
            render("{% for i in (1..3) %}{% assign i = i | plus: 10 %}{{ i }}{% endfor %}|{{ i }}"),
        )
    }

    @Test
    fun `assign alias of forloop follows the mutable loop object`() {
        assertEquals(
            "123|4/3/false/false",
            render(
                "{% for i in (1..3) %}{% assign f = forloop %}{{ f.index }}{% endfor %}|{{ f.index }}/{{ f.length }}/{{ f.first }}/{{ f.last }}"
            ),
        )
    }

    @Test
    fun `zero iteration loop skips body assignments`() {
        assertEquals(
            "B",
            render(
                "{% assign x = before %}{% for i in (1..0) %}{% assign x = \"inside\" %}{% endfor %}{{ x }}",
                mapOf("before" to "B"),
            ),
        )
    }

    @Test
    fun `for-else assignments persist after the block`() {
        assertEquals(
            "else",
            render(
                "{% assign x = before %}{% for i in (1..0) %}{% assign x = \"inside\" %}{% else %}{% assign x = \"else\" %}{% endfor %}{{ x }}",
                mapOf("before" to "B"),
            ),
        )
    }

    @Test
    fun `runtime error inside a loop body leaves no state for the next render`() {
        val template =
            LiquidTemplate.compile(
                "{% for i in items %}{% assign x = 1 | divided_by: i %}{% endfor %}[{{ x }}]ok"
            )
        assertFailsWith<LiquidRenderException> { template.render(mapOf("items" to listOf(1, 0))) }
        assertEquals("[]ok", template.render(mapOf("items" to emptyList<Int>())))
    }
}
