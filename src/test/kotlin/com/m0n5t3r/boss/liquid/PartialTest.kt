package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class PartialTest {
    private fun render(
        source: String,
        files: Map<String, String>,
        environment: Map<String, Any?> = emptyMap(),
    ): String =
        LiquidTemplate.compile(source).render(environment, fileSystem = LiquidFileSystem.of(files))

    private fun renderError(
        source: String,
        files: Map<String, String> = emptyMap(),
        environment: Map<String, Any?> = emptyMap(),
    ): LiquidRenderException =
        assertFailsWith<LiquidRenderException> { render(source, files, environment) }

    @Test
    fun `render passes attributes`() {
        assertEquals(
            "Hello World!",
            render(
                "{% render 'greeting', name: 'World' %}",
                mapOf("greeting" to "Hello {{ name }}!"),
            ),
        )
    }

    @Test
    fun `include shares variables both ways`() {
        val partial = mapOf("p" to "[{{ x }}]{% assign y = \"in\" %}")
        assertEquals("[out]in", render("{% assign x = 'out' %}{% include 'p' %}{{ y }}", partial))
    }

    @Test
    fun `render isolates variables both ways`() {
        val partial = mapOf("p" to "[{{ x }}]{% assign y = \"in\" %}")
        assertEquals("[][]", render("{% assign x = 'out' %}{% render 'p' %}[{{ y }}]", partial))
    }

    @Test
    fun `render sees the environment but cannot change it`() {
        val partial = mapOf("p" to "{{ user }}{% assign user = nil %}")
        assertEquals("AA", render("{% render 'p' %}{{ user }}", partial, mapOf("user" to "A")))
    }

    @Test
    fun `include binds its own name, with, as, and for`() {
        assertEquals(
            "<P>|<Q>|<1><2>",
            render(
                "{% include 'product' %}|{% include 'card' with p as item %}|" +
                    "{% include 'row' for items %}",
                mapOf(
                    "product" to "<{{ product }}>",
                    "card" to "<{{ item }}>",
                    "row" to "<{{ row }}>",
                ),
                mapOf("product" to "P", "p" to "Q", "items" to listOf(1, 2)),
            ),
        )
    }

    @Test
    fun `render for provides forloop`() {
        assertEquals(
            "1-a 2-b 3-c! ",
            render(
                "{% render 'item' for items as i, sep: '-' %}",
                mapOf(
                    "item" to
                        "{{ forloop.index }}{{ sep }}{{ i }}{% if forloop.last %}!{% endif %} "
                ),
                mapOf("items" to listOf("a", "b", "c")),
            ),
        )
    }

    @Test
    fun `render for iterates ranges and with binds one value`() {
        assertEquals(
            "(1)(2)(3)|(5)|()",
            render(
                "{% render 'r' for (1..3) %}|{% render 'r' with 5 %}|{% render 'r' with missing %}",
                mapOf("r" to "({{ r }})"),
            ),
        )
    }

    @Test
    fun `break escapes include but not render`() {
        assertEquals(
            "1|112233",
            render(
                "{% for i in (1..3) %}{{ i }}{% include 'b' %}{{ i }}{% endfor %}|" +
                    "{% for i in (1..3) %}{{ i }}{% render 'b' %}{{ i }}{% endfor %}",
                mapOf("b" to "{% break %}"),
            ),
        )
    }

    @Test
    fun `include attributes see earlier ones but render attributes do not`() {
        assertEquals(
            "1-1|1-",
            render(
                "{% include 't' a: 1, b: a %}|{% render 't' a: 1, b: a %}",
                mapOf("t" to "{{ a }}-{{ b }}"),
            ),
        )
    }

    @Test
    fun `render isolates counters`() {
        assertEquals(
            "0102",
            render(
                "{% increment c %}{% include 'c' %}{% render 'c' %}{% increment c %}",
                mapOf("c" to "{% increment c %}"),
            ),
        )
    }

    @Test
    fun `lookup ignores case and the liquid extension`() {
        assertEquals(
            "[C][C]",
            render(
                "{% include 'Dir/Card' %}{% include 'dir/card.liquid' %}",
                mapOf("DIR/card.liquid" to "[{{ card }}]"),
                mapOf("card" to "C"),
            ),
        )
    }

    @Test
    fun `each partial is read once per render`() {
        val reads = mutableListOf<String>()
        val files = LiquidFileSystem { name ->
            reads.add(name)
            "x"
        }
        val template = LiquidTemplate.compile("{% include 'p' %}{% render 'p' %}{% include 'p' %}")
        assertEquals("xxx", template.render(fileSystem = files))
        assertEquals("xxx", template.render(fileSystem = files))
        assertEquals(listOf("p", "p"), reads)
    }

    @Test
    fun `render forbids include in its partials`() {
        val error =
            renderError(
                "{% render 'outer' %}",
                mapOf("outer" to "\n{% include 'inner' %}", "inner" to "x"),
            )
        assertEquals("include usage is not allowed in this context", error.message)
        assertEquals(2, error.line)
    }

    @Test
    fun `recursion is limited`() {
        assertEquals(
            "Nesting too deep",
            renderError("{% include 'r' %}", mapOf("r" to "{% include 'r' %}")).message,
        )
        assertEquals(
            "Nesting too deep",
            renderError("{% render 'r' %}", mapOf("r" to "{% render 'r' %}")).message,
        )
    }

    @Test
    fun `missing partials and illegal names fail`() {
        assertEquals("Could not find asset missing", renderError("{% include 'missing' %}").message)
        assertEquals(
            "Argument error in tag 'include' - Illegal template name",
            renderError("{% include n %}", environment = mapOf("n" to 1)).message,
        )
        assertEquals(
            "This liquid context does not allow includes.",
            assertFailsWith<LiquidRenderException> {
                    LiquidTemplate.compile("{% include 'p' %}").render()
                }
                .message,
        )
    }

    @Test
    fun `render needs a quoted name`() {
        assertFailsWith<LiquidParseException> { LiquidTemplate.compile("{% render n %}") }
    }

    @Test
    fun `a partial's syntax error is raised when rendering`() {
        val template = LiquidTemplate.compile("{% render 'bad' %}")
        val error =
            assertFailsWith<LiquidParseException> {
                template.render(fileSystem = LiquidFileSystem.of(mapOf("bad" to "a\n{% if %}")))
            }
        assertEquals(2, error.line)
    }
}
