package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CaptureTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `capture stores literal text without emitting its body`() {
        assertEquals(
            "beforeafter|Hello World|Hello World",
            render(
                "before{% capture greeting %}Hello World{% endcapture %}after|{{ greeting }}|{{ greeting }}"
            ),
        )
    }

    @Test
    fun `capture preserves body and surrounding whitespace including CRLF`() {
        assertEquals(
            "a\n\nb[ \t\r\nbody\n ]",
            render("a\n{% capture x %} \t\r\nbody\n {% endcapture %}\nb[{{ x }}]"),
        )
    }

    @Test
    fun `empty capture overwrites an existing value with a truthy empty string`() {
        assertEquals(
            "[]|0|truthy|string|empty|blank",
            render(
                "{% capture x %}{% endcapture %}[{{ x }}]|{{ x.size }}|{% if x %}truthy{% endif %}|{% if x == nil %}nil{% else %}string{% endif %}|{% if x == empty %}empty{% endif %}|{% if x == blank %}blank{% endif %}",
                mapOf("x" to "old"),
            ),
        )
    }

    @Test
    fun `variables paths and supported filters render inside capture`() {
        assertEquals(
            "Hello WORLD:8!",
            render(
                "{% capture x %}Hello {{ person[key] | upcase }}:{{ person.count | plus: 1 }}!{% endcapture %}{{ x }}",
                mapOf("person" to mapOf("name" to "World", "count" to 7), "key" to "name"),
            ),
        )
    }

    @Test
    fun `nil and undefined output produce an empty string rather than nil`() {
        assertEquals(
            "0|value",
            render(
                "{% capture x %}{{ nil }}{{ missing }}{% endcapture %}{{ x.size }}|{% if x == nil %}nil{% else %}value{% endif %}"
            ),
        )
    }

    @Test
    fun `captured numbers and booleans have string semantics`() {
        assertEquals(
            "true|false|5|FALSE",
            render(
                "{% capture n %}{{ 12 }}{% endcapture %}{% capture b %}{{ false }}{% endcapture %}{% if n == '12' %}true{% endif %}|{% if n == 12 %}true{% else %}false{% endif %}|{{ b.size }}|{{ b | upcase }}"
            ),
        )
    }

    @Test
    fun `arrays maps and ranges use their normal output representation`() {
        assertEquals(
            "ab|{\"a\"=>1}|1..3",
            render(
                "{% capture x %}{{ items }}|{{ hash }}|{{ (1..3) }}{% endcapture %}{{ x }}",
                mapOf("items" to listOf("a", null, "b"), "hash" to mapOf("a" to 1)),
            ),
        )
    }

    @Test
    fun `capture retains Unicode and template looking text without reparsing`() {
        assertEquals(
            "한글😀 {{ missing }} {% assign x = 1 %}",
            render(
                "{% capture x %}{{ text }}{% endcapture %}{{ x }}",
                mapOf("text" to "한글😀 {{ missing }} {% assign x = 1 %}"),
            ),
        )
    }

    @Test
    fun `capture evaluates conditionals and selected loop metadata`() {
        assertEquals(
            "yes|1:3;2:2;",
            render(
                "{% capture x %}{% if false %}no{% elsif true %}yes{% else %}other{% endif %}|{% for i in (1..4) reversed offset:1 limit:2 %}{{ forloop.index }}:{{ i }};{% endfor %}{% endcapture %}{{ x }}"
            ),
        )
    }

    @Test
    fun `empty loop else output is captured`() {
        assertEquals(
            "empty",
            render(
                "{% capture x %}{% for i in (3..1) %}wrong{% else %}empty{% endfor %}{% endcapture %}{{ x }}"
            ),
        )
    }

    @Test
    fun `nested captures use independent buffers and store both results`() {
        assertEquals(
            "ABC|B",
            render(
                "{% capture outer %}A{% capture inner %}B{% endcapture %}{{ inner }}C{% endcapture %}{{ outer }}|{{ inner }}"
            ),
        )
    }

    @Test
    fun `nested capture to the same target is overwritten only after outer body completes`() {
        assertEquals(
            "ABC",
            render(
                "{% capture x %}A{% capture x %}B{% endcapture %}{{ x }}C{% endcapture %}{{ x }}"
            ),
        )
    }

    @Test
    fun `capture renders eagerly and later source rebinding does not change it`() {
        assertEquals(
            "old|new",
            render(
                "{% capture x %}{{ source }}{% endcapture %}{% assign source = 'new' %}{{ x }}|{{ source }}",
                mapOf("source" to "old"),
            ),
        )
    }

    @Test
    fun `Drop is rendered once and the stored string does not call it again`() {
        var calls = 0
        val drop =
            object : LiquidDrop {
                override fun toLiquidString(): String = "value${++calls}"
            }
        assertEquals(
            "value1|value1",
            render(
                "{% capture x %}{{ drop }}{% endcapture %}{{ x }}|{{ x }}",
                mapOf("drop" to drop),
            ),
        )
        assertEquals(1, calls)
    }

    @Test
    fun `capture propagates body filter errors with the expression line`() {
        val template =
            LiquidTemplate.compile(
                "{% capture x %}\ntext\n{{ 1 | divided_by: 0 }}\n{% endcapture %}"
            )
        val error = assertFailsWith<LiquidRenderException> { template.render() }
        assertEquals(3, error.line)
    }

    @Test
    fun `unused capture still evaluates its body and propagates Drop errors`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = error("cannot render")
            }
        val template =
            LiquidTemplate.compile("before\n{% capture x %}\n{{ drop }}\n{% endcapture %}after")
        val error =
            assertFailsWith<LiquidRenderException> { template.render(mapOf("drop" to drop)) }
        assertEquals(3, error.line)
    }
}
