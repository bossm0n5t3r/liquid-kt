package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UnlessTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `unless renders for false nil and missing variables`() {
        for (condition in listOf("false", "nil", "missing", "missing.key")) {
            assertEquals("yes", render("{% unless $condition %}yes{% else %}no{% endunless %}"))
            assertEquals("yes", render("{% unless $condition %}yes{% endunless %}"))
        }
    }

    @Test
    fun `unless skips truthy values including zero and empty containers`() {
        for (value in
            listOf(
                true,
                0,
                0.0,
                "",
                "false",
                emptyList<Any?>(),
                emptyMap<String, Any?>(),
                (1..0),
            )) {
            val env = mapOf("value" to value)
            assertEquals("else", render("{% unless value %}body{% else %}else{% endunless %}", env))
            assertEquals("", render("{% unless value %}body{% endunless %}", env))
        }
    }

    @Test
    fun `unless preserves selected and surrounding whitespace`() {
        assertEquals(
            "a\n \t\r\nyes\nb",
            render("a\n{% unless false %} \t\r\nyes{% else %}no{% endunless %}\nb"),
        )
        assertEquals("a\n\nb", render("a\n{% unless true %}hidden{% endunless %}\nb"))
    }

    @Test
    fun `empty branches remain valid and do not emit tag text`() {
        assertEquals("ab", render("a{% unless false %}{% else %}{% endunless %}b"))
        assertEquals("ab", render("a{% unless true %}{% elsif false %}{% else %}{% endunless %}b"))
    }

    @Test
    fun `unless resolves dotted and nested dynamic bracket paths`() {
        val env =
            mapOf("config" to mapOf("blocked" to false), "keys" to listOf("blocked"), "index" to 0)
        assertEquals(
            "open|open",
            render(
                "{% unless config.blocked %}open{% endunless %}|{% unless config[keys[index]] %}open{% endunless %}",
                env,
            ),
        )
    }

    @Test
    fun `unless inverts equality and inequality results rather than their operands`() {
        assertEquals(
            "equal|different",
            render(
                "{% unless a != b %}equal{% else %}different{% endunless %}|{% unless a == c %}different{% else %}equal{% endunless %}",
                mapOf("a" to 1, "b" to 1L, "c" to 2),
            ),
        )
    }

    @Test
    fun `empty and blank guards use normal comparison semantics`() {
        for ((value, expected) in listOf(emptyList<Int>() to "empty", listOf(1) to "nonempty")) {
            assertEquals(
                expected,
                render(
                    "{% unless items == empty %}nonempty{% else %}empty{% endunless %}",
                    mapOf("items" to value),
                ),
            )
        }
        assertEquals(
            "blank",
            render(
                "{% unless text == blank %}nonblank{% else %}blank{% endunless %}",
                mapOf("text" to " \t"),
            ),
        )
    }

    @Test
    fun `only first condition is negated while elsif conditions stay positive`() {
        val source =
            "{% unless first %}unless{% elsif second %}second{% elsif third %}third{% else %}else{% endunless %}"
        for ((values, expected) in
            listOf(
                listOf(false, true, true) to "unless",
                listOf(true, true, true) to "second",
                listOf(true, false, true) to "third",
                listOf(true, false, false) to "else",
            )) {
            assertEquals(
                expected,
                render(
                    source,
                    mapOf("first" to values[0], "second" to values[1], "third" to values[2]),
                ),
            )
        }
    }

    @Test
    fun `elsif without else emits nothing if no condition matches`() {
        assertEquals(
            "ab",
            render("a{% unless true %}no{% elsif false %}no{% elsif nil %}no{% endunless %}b"),
        )
    }

    @Test
    fun `elsif uses Liquid truthiness for empty strings and zero`() {
        assertEquals(
            "empty|zero",
            render(
                "{% unless true %}no{% elsif '' %}empty{% else %}no{% endunless %}|{% unless true %}no{% elsif 0 %}zero{% else %}no{% endunless %}"
            ),
        )
    }

    @Test
    fun `nested unless and if chains close their own blocks`() {
        assertEquals(
            "ABC",
            render(
                "{% unless false %}A{% if false %}wrong{% elsif true %}{% unless true %}wrong{% elsif true %}B{% endunless %}{% endif %}C{% endunless %}"
            ),
        )
        assertEquals(
            "inner",
            render(
                "{% if false %}wrong{% elsif true %}{% unless true %}wrong{% else %}inner{% endunless %}{% endif %}"
            ),
        )
    }

    @Test
    fun `unselected bodies do not evaluate failing expressions`() {
        assertEquals(
            "safe",
            render("{% unless true %}{{ 1 | divided_by: 0 }}{% else %}safe{% endunless %}"),
        )
        assertEquals(
            "safe",
            render("{% unless false %}safe{% else %}{{ 1 | divided_by: 0 }}{% endunless %}"),
        )
    }

    @Test
    fun `selected condition evaluates Drop value exactly once`() {
        var calls = 0
        val drop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? {
                    calls++
                    return false
                }
            }
        assertEquals(
            "body",
            render("{% unless value %}body{% else %}else{% endunless %}", mapOf("value" to drop)),
        )
        assertEquals(1, calls)
    }

    @Test
    fun `Drop conversion uses false nil and opaque truthiness`() {
        val convertedFalse =
            object : LiquidDrop {
                override fun toLiquid(): Any? = false
            }
        val nilDrop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = null
            }
        val opaque = object : LiquidDrop {}
        assertEquals(
            "false|nil|opaque",
            render(
                "{% unless a %}false{% endunless %}|{% unless b %}nil{% endunless %}|{% unless c %}wrong{% else %}opaque{% endunless %}",
                mapOf("a" to convertedFalse, "b" to nilDrop, "c" to opaque),
            ),
        )
    }

    @Test
    fun `later elsif Drop conditions are lazy after either kind of selected branch`() {
        val failing =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = error("must not evaluate")
            }
        assertEquals(
            "first",
            render(
                "{% unless false %}first{% elsif failure %}bad{% endunless %}",
                mapOf("failure" to failing),
            ),
        )
        assertEquals(
            "second",
            render(
                "{% unless true %}bad{% elsif true %}second{% elsif failure %}bad{% endunless %}",
                mapOf("failure" to failing),
            ),
        )
    }

    @Test
    fun `condition and reached elsif Drop errors report their source lines`() {
        val failing =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = error("failure")
            }
        for ((source, line) in
            listOf(
                "text\n{% unless failure %}body{% endunless %}" to 2,
                "{% unless true %}body\n{% elsif failure %}other{% endunless %}" to 2,
            )) {
            val error =
                assertFailsWith<LiquidRenderException> {
                    render(source, mapOf("failure" to failing))
                }
            assertEquals(line, error.line)
        }
    }

    @Test
    fun `selected body errors preserve their own expression lines`() {
        for (source in
            listOf(
                "{% unless false %}\n{{ 1 | divided_by: 0 }}\n{% endunless %}",
                "{% unless true %}{% else %}\n{{ 1 | divided_by: 0 }}\n{% endunless %}",
                "{% unless true %}{% elsif true %}\n{{ 1 | divided_by: 0 }}\n{% endunless %}",
            )) {
            val error = assertFailsWith<LiquidRenderException> { render(source) }
            assertEquals(2, error.line)
        }
    }
}
