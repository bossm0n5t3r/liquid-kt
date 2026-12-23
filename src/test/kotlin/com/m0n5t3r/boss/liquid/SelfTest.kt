package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class SelfTest {
    private fun render(
        source: String,
        environment: Map<String, Any?> = emptyMap(),
        files: Map<String, String> = emptyMap(),
    ): String =
        LiquidTemplate.compile(source).render(environment, fileSystem = LiquidFileSystem.of(files))

    @Test
    fun `self looks up variables by name`() {
        assertEquals(
            "found it|local|Shoes",
            render(
                "{{ self[key] }}|{% assign product = 'local' %}{{ self['product'] }}|" +
                    "{{ self['item'].title }}",
                mapOf(
                    "key" to "target",
                    "target" to "found it",
                    "product" to "global",
                    "item" to mapOf("title" to "Shoes"),
                ),
            ),
        )
        assertEquals(
            "value",
            render("{{ self[self['key1']] }}", mapOf("key1" to "key2", "key2" to "value")),
        )
    }

    @Test
    fun `self sees loop variables, counters, and its own scope only for defined names`() {
        assertEquals(
            "1122|01||",
            render(
                "{% for i in (1..2) %}{{ self.i }}{{ self.forloop.index }}{% endfor %}|" +
                    "{% increment c %}{{ self.c }}|{{ self['self'] }}|{{ self[1] }}",
                mapOf("x" to 1),
            ),
        )
    }

    @Test
    fun `size first and last are only variable names`() {
        assertEquals(
            "17|18|19",
            render(
                "{% assign size = 17 %}{% assign first = 18 %}{% assign last = 19 %}" +
                    "{{ self.size }}|{{ self.first }}|{{ self.last }}"
            ),
        )
        assertEquals(
            "SSS|SSS|0",
            render("{% assign size = 'SSS' %}{{ self.size }}|{{ self['size'] }}|{{ self | size }}"),
        )
    }

    @Test
    fun `a variable named self wins`() {
        assertEquals("hello", render("{% assign self = 'hello' %}{{ self }}"))
        assertEquals(
            "[]|",
            render("{% assign self = nil %}[{{ self }}]|{{ self['x'] }}", mapOf("x" to 1)),
        )
        assertEquals(
            "value|value",
            render("{{ self['key'] }}|{{ self.key }}", mapOf("self" to mapOf("key" to "value"))),
        )
        assertEquals("0|1", render("{% increment self %}|{{ self }}"))
    }

    @Test
    fun `self renders as its Ruby class name`() {
        assertEquals("[Liquid::SelfDrop]", render("[{{ self }}]", mapOf("self" to null)))
        assertEquals(
            "Liquid|Self|Liquid%3A%3ASelfDrop",
            render("{{ self | slice: 0, 6 }}|{{ self | slice: 8, 4 }}|{{ self | url_encode }}"),
        )
    }

    @Test
    fun `self is equal to itself but contains nothing`() {
        assertEquals(
            "true|no",
            render(
                "{% assign a = self %}{% assign b = self %}{% if a == b %}true{% endif %}|" +
                    "{% if self contains 'greeting' %}yes{% else %}no{% endif %}",
                mapOf("greeting" to "hello"),
            ),
        )
    }

    @Test
    fun `a captured self keeps reading its own scope inside render`() {
        assertEquals(
            "1|1/2|1/2/3",
            render(
                "{%- assign x = 1 -%}{%- assign s1 = self -%}{{- s1.x -}}|" +
                    "{%- render 'snippet1', outer: s1 -%}",
                files =
                    mapOf(
                        "snippet1" to
                            "{%- assign x = 2 -%}{%- assign s2 = self -%}{{- outer.x }}/{{ s2.x -}}|" +
                                "{%- render 'snippet2', outer: outer, middle: s2 -%}",
                        "snippet2" to
                            "{%- assign x = 3 -%}{{- outer.x }}/{{ middle.x }}/{{ self.x -}}",
                    ),
            ),
        )
        assertEquals(
            "1|2",
            render(
                "{%- assign x = 1 -%}{%- render 'snippet1', self: self -%}",
                files = mapOf("snippet1" to "{%- assign x = 2 -%}{{- self['x'] }}|{{ x -}}"),
            ),
        )
    }

    @Test
    fun `bare brackets are rejected`() {
        for (source in
            listOf("{{ ['a'] }}", "{{ x[0] | default: ['a'] }}", "{% assign x = [key] %}")) {
            assertEquals(
                "Bare bracket access is not allowed. Use self['...'] instead",
                assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }.message,
            )
        }
    }
}
