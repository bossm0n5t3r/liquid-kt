package com.m0n5t3r.liquid

import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ForOptionsTest {
    // ------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------

    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun assertRenderError(source: String, env: Map<String, Any?> = emptyMap(), line: Int) {
        val error = assertFailsWith<LiquidRenderException> { render(source, env) }
        assertEquals(line, error.line)
    }

    private fun assertParseError(source: String, line: Int) {
        val error = assertFailsWith<LiquidParseException> { LiquidTemplate.compile(source) }
        assertEquals(line, error.line)
    }

    // ------------------------------------------------------------------------
    // Literal option values
    // ------------------------------------------------------------------------

    @Test
    fun `limit restricts number of iterations`() {
        assertEquals("12", render("{% for i in (1..5) limit:2 %}{{ i }}{% endfor %}"))
    }

    @Test
    fun `offset skips first N items`() {
        assertEquals("345", render("{% for i in (1..5) offset:2 %}{{ i }}{% endfor %}"))
    }

    @Test
    fun `limit and offset together select a middle segment`() {
        assertEquals("34", render("{% for i in (1..5) offset:2 limit:2 %}{{ i }}{% endfor %}"))
    }

    @Test
    fun `reversed iterates the selected segment backwards`() {
        assertEquals("54321", render("{% for i in (1..5) reversed %}{{ i }}{% endfor %}"))
    }

    @Test
    fun `reversed applies after limit and offset slice`() {
        assertEquals(
            "32",
            render("{% for i in (1..5) reversed offset:1 limit:2 %}{{ i }}{% endfor %}"),
        )
    }

    // ------------------------------------------------------------------------
    // Dynamic dot and bracket lookup
    // ------------------------------------------------------------------------

    @Test
    fun `dynamic limit from dotted map`() {
        assertEquals(
            "ab",
            render(
                "{% for i in items limit:cfg.max %}{{ i }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c"), "cfg" to mapOf("max" to 2)),
            ),
        )
    }

    @Test
    fun `dynamic offset from bracket lookup`() {
        assertEquals(
            "bc",
            render(
                "{% for i in items offset:cfg[\"skip\"] %}{{ i }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c"), "cfg" to mapOf("skip" to 1)),
            ),
        )
    }

    @Test
    fun `dynamic limit and offset from variables`() {
        assertEquals(
            "cd",
            render(
                "{% for i in items offset:start limit:len %}{{ i }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c", "d", "e"), "start" to 2, "len" to 2),
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Attribute order, commas, and duplicate precedence
    // ------------------------------------------------------------------------

    @Test
    fun `limit and offset can be swapped`() {
        assertEquals(
            "34",
            render("{% for i in (1..5) limit:2 offset:2 %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `attributes can be separated by commas`() {
        assertEquals(
            "23",
            render("{% for i in (1..5) offset:1, limit:2 %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `leading comma is allowed but trailing comma is rejected`() {
        assertEquals(
            "23",
            render("{% for i in (1..5) ,offset:1, limit:2 %}{{ i }}{% endfor %}"),
        )
        assertParseError("{% for i in (1..5) offset:1, limit:2, %}{% endfor %}", line = 1)
    }

    @Test
    fun `duplicate attributes use last value`() {
        assertEquals(
            "12",
            render("{% for i in (1..5) limit:1 limit:2 %}{{ i }}{% endfor %}"),
        )
        assertEquals(
            "2345",
            render("{% for i in (1..5) offset:3 offset:1 %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `duplicate reversed is rejected`() {
        assertParseError("{% for i in (1..5) reversed reversed %}{% endfor %}", line = 1)
    }

    // ------------------------------------------------------------------------
    // Slice-before-reverse reference behavior
    // ------------------------------------------------------------------------

    @Test
    fun `reversed limit returns the leading slice in reverse order`() {
        assertEquals(
            "321",
            render("{% for i in (1..5) reversed limit:3 %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `reversed offset skips then reverses the remaining slice`() {
        assertEquals(
            "543",
            render("{% for i in (1..5) reversed offset:2 %}{{ i }}{% endfor %}"),
        )
    }

    // ------------------------------------------------------------------------
    // Loop metadata and parentloop nesting
    // ------------------------------------------------------------------------

    @Test
    fun `metadata reflects the selected segment length`() {
        assertEquals(
            "1/0/2/1/true/false/2;2/1/1/0/false/true/2;",
            render(
                "{% for i in (1..5) limit:2 %}" +
                    "{{ forloop.index }}/{{ forloop.index0 }}/{{ forloop.rindex }}/" +
                    "{{ forloop.rindex0 }}/{{ forloop.first }}/{{ forloop.last }}/" +
                    "{{ forloop.length }};" +
                    "{% endfor %}"
            ),
        )
    }

    @Test
    fun `metadata counts from zero over an offset segment`() {
        assertEquals(
            "1/0/2/1/true/false/2;2/1/1/0/false/true/2;",
            render(
                "{% for i in (1..5) offset:2 limit:2 %}" +
                    "{{ forloop.index }}/{{ forloop.index0 }}/{{ forloop.rindex }}/" +
                    "{{ forloop.rindex0 }}/{{ forloop.first }}/{{ forloop.last }}/" +
                    "{{ forloop.length }};" +
                    "{% endfor %}"
            ),
        )
    }

    @Test
    fun `parentloop chains through nested loops`() {
        assertEquals(
            "1.1,1.2 2.1,2.2 3.1,3.2",
            render(
                "{% for i in (1..3) %}{% for j in (1..2) %}" +
                    "{{ forloop.parentloop.index }}.{{ forloop.index }}" +
                    "{% if forloop.last == false %},{% endif %}" +
                    "{% endfor %}" +
                    "{% if forloop.last == false %} {% endif %}" +
                    "{% endfor %}"
            ),
        )
    }

    @Test
    fun `parentloop is nil at top level`() {
        assertEquals(
            ".1 .2",
            render(
                    "{% for i in (1..2) %}{{ forloop.parentloop.index }}.{{ forloop.index }} " +
                        "{% endfor %}"
                )
                .trim(),
        )
    }

    @Test
    fun `parentloop is available inside reversed nested loops`() {
        assertEquals(
            "1.1=2 1.2=1 2.1=2 2.2=1",
            render(
                    "{% for i in (1..3) limit:2 %}{% for j in (1..4) reversed limit:2 %}" +
                        "{{ forloop.parentloop.index }}.{{ forloop.index }}={{ j }} " +
                        "{% endfor %}{% endfor %}"
                )
                .trim(),
        )
    }

    // ------------------------------------------------------------------------
    // Empty, zero, out-of-bounds, and negative options
    // ------------------------------------------------------------------------

    @Test
    fun `empty collection renders else branch with options`() {
        assertEquals(
            "empty",
            render("{% for i in empty limit:2 %}{{ i }}{% else %}empty{% endfor %}"),
        )
    }

    @Test
    fun `limit zero produces empty segment and else branch`() {
        assertEquals(
            "empty",
            render("{% for i in (1..3) limit:0 %}{{ i }}{% else %}empty{% endfor %}"),
        )
    }

    @Test
    fun `offset beyond collection produces empty segment`() {
        assertEquals(
            "empty",
            render("{% for i in (1..3) offset:5 %}{{ i }}{% else %}empty{% endfor %}"),
        )
    }

    @Test
    fun `explicit zero offset starts at first item`() {
        assertEquals(
            "123",
            render("{% for i in (1..3) offset:0 %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `limit larger than collection iterates all remaining items`() {
        assertEquals(
            "345",
            render("{% for i in (1..5) offset:2 limit:10 %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `negative limit produces empty segment`() {
        assertEquals(
            "empty",
            render("{% for i in (1..3) limit:-1 %}{{ i }}{% else %}empty{% endfor %}"),
        )
    }

    @Test
    fun `negative offset is clamped to zero`() {
        assertEquals(
            "123",
            render("{% for i in (1..3) offset:-1 %}{{ i }}{% endfor %}"),
        )
    }

    // ------------------------------------------------------------------------
    // Numeric coercion and render errors
    // ------------------------------------------------------------------------

    @Test
    fun `integer string limit coerces`() {
        assertEquals(
            "12",
            render(
                "{% for i in (1..5) limit:s %}{{ i }}{% endfor %}",
                mapOf("s" to "2"),
            ),
        )
    }

    @Test
    fun `integer string with radix prefix coerces`() {
        assertEquals(
            "12",
            render(
                "{% for i in (1..5) limit:s %}{{ i }}{% endfor %}",
                mapOf("s" to "0x2"),
            ),
        )
    }

    @Test
    fun `integer string literal coerces`() {
        assertEquals(
            "12",
            render("{% for i in (1..5) limit:\"2\" %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `decimal literal option is invalid integer`() {
        assertRenderError(
            "{% for i in (1..3) limit:1.5 %}{{ i }}{% endfor %}",
            line = 1,
        )
    }

    @Test
    fun `decimal string option is invalid integer`() {
        assertRenderError(
            "{% for i in (1..3) limit:\"1.5\" %}{{ i }}{% endfor %}",
            line = 1,
        )
    }

    @Test
    fun `boolean option is invalid integer`() {
        assertRenderError(
            "{% for i in (1..3) offset:true %}{{ i }}{% endfor %}",
            line = 1,
        )
    }

    @Test
    fun `non numeric string option is invalid integer`() {
        assertRenderError(
            "{% for i in (1..3) limit:\"2tail\" %}{{ i }}{% endfor %}",
            line = 1,
        )
    }

    @Test
    fun `drop string is used without materializing value`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? =
                    error("must not materialize Drop for option coercion")

                override fun toLiquidString(): String = "2tail"
            }
        assertRenderError(
            "{% for i in (1..3) limit:drop %}{{ i }}{% endfor %}",
            env = mapOf("drop" to drop),
            line = 1,
        )
    }

    @Test
    fun `valid drop string coerces without materializing`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? =
                    error("must not materialize Drop for option coercion")

                override fun toLiquidString(): String = "2"
            }
        assertEquals(
            "12",
            render(
                "{% for i in (1..3) limit:drop %}{{ i }}{% endfor %}",
                mapOf("drop" to drop),
            ),
        )
    }

    @Test
    fun `nil offset defaults to zero`() {
        assertEquals(
            "123",
            render(
                "{% for i in (1..3) offset:n %}{{ i }}{% endfor %}",
                mapOf("n" to null),
            ),
        )
    }

    @Test
    fun `nil limit means unlimited`() {
        assertEquals(
            "123",
            render(
                "{% for i in (1..3) limit:n %}{{ i }}{% endfor %}",
                mapOf("n" to null),
            ),
        )
    }

    @Test
    fun `option errors preserve the for tag line`() {
        val source = "first\n{% for i in (1..3) limit:bad %}\n{{ i }}\n{% endfor %}"
        assertRenderError(source, env = mapOf("bad" to "x"), line = 2)
    }

    @Test
    fun `strict ruby integer rejects malformed forms`() {
        val invalid = listOf("", "09", "1__2", "1_", "_1", "1 2", "0x", "0x1g", "5tail")
        for (form in invalid) {
            assertRenderError(
                "{% for i in (1..3) limit:s %}{{ i }}{% endfor %}",
                env = mapOf("s" to form),
                line = 1,
            )
        }
    }

    // ------------------------------------------------------------------------
    // Collection kinds
    // ------------------------------------------------------------------------

    @Test
    fun `limit works with kotlin list`() {
        assertEquals(
            "ab",
            render(
                "{% for i in items limit:2 %}{{ i }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c")),
            ),
        )
    }

    @Test
    fun `limit works with array`() {
        assertEquals(
            "ab",
            render(
                "{% for i in items limit:2 %}{{ i }}{% endfor %}",
                mapOf("items" to arrayOf("a", "b", "c")),
            ),
        )
    }

    @Test
    fun `limit works with map as key value pairs`() {
        assertEquals(
            "a=1",
            render(
                "{% for kv in items limit:1 %}{{ kv[0] }}={{ kv[1] }}{% endfor %}",
                mapOf("items" to linkedMapOf("a" to 1, "b" to 2)),
            ),
        )
    }

    @Test
    fun `limit works with generic iterable drop`() {
        class Items(private val items: List<Any?>) : LiquidDrop, Iterable<Any?> {
            override fun iterator(): Iterator<Any?> = items.iterator()
        }
        assertEquals(
            "ab",
            render(
                "{% for i in items limit:2 %}{{ i }}{% endfor %}",
                mapOf("items" to Items(listOf("a", "b", "c"))),
            ),
        )
    }

    @Test
    fun `non iterable drop is empty even with options`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidString(): String = "not iterable"
            }
        assertEquals(
            "empty",
            render(
                "{% for i in drop limit:2 %}{{ i }}{% else %}empty{% endfor %}",
                mapOf("drop" to drop),
            ),
        )
    }

    @Test
    fun `iterable drop only buffers the requested segment`() {
        val consumed = mutableListOf<Any?>()
        val drop =
            object : LiquidDrop, Iterable<Any?> {
                private val items = listOf("a", "b", "c", "d", "e")

                override fun iterator(): Iterator<Any?> =
                    object : Iterator<Any?> {
                        private val source = items.iterator()

                        override fun hasNext(): Boolean = source.hasNext()

                        override fun next(): Any? = source.next().also { consumed.add(it) }
                    }
            }
        assertEquals(
            "bc",
            render(
                "{% for i in items offset:1 limit:2 %}{{ i }}{% endfor %}",
                mapOf("items" to drop),
            ),
        )
        assertEquals(listOf<Any?>("a", "b", "c"), consumed)
    }

    // ------------------------------------------------------------------------
    // BigInteger ranges with huge bounds
    // ------------------------------------------------------------------------

    @Test
    fun `huge range limit stays lazy`() {
        val end = "1000000000000000000000000"
        assertEquals(
            "1;2;",
            render("{% for i in (1..$end) limit:2 %}{{ i }};{% endfor %}"),
        )
    }

    @Test
    fun `huge range offset near end`() {
        val end = "1000000000000000000000000"
        assertEquals(
            "$end;",
            render(
                "{% for i in (1..$end) offset:${end.toBigInteger() - BigInteger.ONE} limit:2 %}{{ i }};{% endfor %}"
            ),
        )
    }

    @Test
    fun `huge range offset past end is empty`() {
        val end = "1000000000000000000000000"
        assertEquals(
            "empty",
            render(
                "{% for i in (1..$end) offset:${end.toBigInteger() + BigInteger.ONE} limit:2 %}" +
                    "{{ i }}{% else %}empty{% endfor %}"
            ),
        )
    }

    @Test
    fun `huge range metadata uses segment length`() {
        val end = "1000000000000000000000000"
        assertEquals(
            "1/2/true/false;2/1/false/true;",
            render(
                "{% for i in (1..$end) limit:2 %}" +
                    "{{ forloop.index }}/{{ forloop.rindex }}/{{ forloop.first }}/{{ forloop.last }};" +
                    "{% endfor %}"
            ),
        )
    }

    @Test
    fun `huge range reversed offset near end`() {
        val end = "1000000000000000000000000"
        assertEquals(
            "$end;${end.toBigInteger() - BigInteger.ONE};",
            render(
                "{% for i in (1..$end) reversed offset:${end.toBigInteger() - BigInteger.TWO} limit:2 %}" +
                    "{{ i }};{% endfor %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // offset:continue
    // ------------------------------------------------------------------------

    @Test
    fun `continue first use starts at zero`() {
        assertEquals(
            "ab",
            render(
                "{% for i in items offset:continue limit:2 %}{{ i }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c", "d", "e")),
            ),
        )
    }

    @Test
    fun `continue sentinel tolerates whitespace after colon`() {
        assertEquals(
            "ab",
            render(
                "{% for i in items offset: continue limit:2 %}{{ i }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c", "d", "e")),
            ),
        )
    }

    @Test
    fun `continue advances through multiple segments`() {
        assertEquals(
            "ab|cd|e",
            render(
                "{% for i in items limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in items offset:continue limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in items offset:continue %}{{ i }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c", "d", "e")),
            ),
        )
    }

    @Test
    fun `continue exhausted collection renders else`() {
        assertEquals(
            "ab|cd|empty",
            render(
                "{% for i in items limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in items offset:continue limit:2 %}{{ i }}{% else %}empty{% endfor %}|" +
                    "{% for i in items offset:continue limit:2 %}{{ i }}{% else %}empty{% endfor %}",
                mapOf("items" to listOf("a", "b", "c", "d")),
            ),
        )
    }

    @Test
    fun `continue is keyed by variable name`() {
        assertEquals(
            "ab|ab",
            render(
                "{% for i in items limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for j in items offset:continue limit:2 %}{{ j }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c", "d")),
            ),
        )
    }

    @Test
    fun `continue is keyed by collection expression`() {
        assertEquals(
            "12|xy",
            render(
                "{% for i in a limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in b offset:continue limit:2 %}{{ i }}{% endfor %}",
                mapOf("a" to listOf(1, 2, 3), "b" to listOf("x", "y", "z")),
            ),
        )
    }

    @Test
    fun `continue key ignores whitespace outside quoted tokens`() {
        assertEquals(
            "ab|cd",
            render(
                "{% for i in items limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in  items offset:continue limit:2 %}{{ i }}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c", "d")),
            ),
        )
    }

    @Test
    fun `continue key retains quote style in bracket access`() {
        assertEquals(
            "12|12",
            render(
                "{% for i in data['key'] limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in data[\"key\"] offset:continue limit:2 %}{{ i }}{% endfor %}",
                mapOf("data" to mapOf("key" to listOf(1, 2, 3, 4))),
            ),
        )
    }

    @Test
    fun `dotted continue is an ordinary variable not the sentinel`() {
        assertEquals(
            "cd",
            render(
                "{% for i in items offset:continue.start limit:2 %}{{ i }}{% endfor %}",
                mapOf(
                    "items" to listOf("a", "b", "c", "d", "e"),
                    "continue" to mapOf("start" to 2),
                ),
            ),
        )
    }

    @Test
    fun `continue key retains literal spelling of numeric bounds`() {
        assertEquals(
            "12|1",
            render(
                "{% for i in (1..5) limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in (01..5) offset:continue limit:1 %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `continue counts the selected segment including limit`() {
        assertEquals(
            "12|3",
            render(
                "{% for i in (1..10) limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in (1..10) offset:continue limit:1 %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `continue after negative offset uses original offset plus selected length`() {
        val source =
            "{% for i in items offset:-2 limit:4 %}{{ i }}{% endfor %}|" +
                "{% for i in items offset:continue limit:2 %}{{ i }}{% endfor %}"
        for (items in
            listOf(
                listOf(1, 2, 3, 4, 5),
                arrayOf(1, 2, 3, 4, 5),
                Iterable { listOf(1, 2, 3, 4, 5).iterator() },
            )) {
            assertEquals("12|12", render(source, mapOf("items" to items)))
        }
        assertEquals("12|12", render(source.replace("items", "(1..5)")))
    }

    @Test
    fun `continue works with reversed slicing`() {
        assertEquals(
            "21|43",
            render(
                "{% for i in items reversed limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in items reversed offset:continue limit:2 %}{{ i }}{% endfor %}",
                mapOf("items" to listOf(1, 2, 3, 4, 5)),
            ),
        )
    }

    @Test
    fun `continue is per render call`() {
        val template =
            LiquidTemplate.compile(
                "{% for i in items limit:2 %}{{ i }}{% endfor %}|" +
                    "{% for i in items offset:continue limit:2 %}{{ i }}{% endfor %}"
            )
        val env = mapOf("items" to listOf("a", "b", "c", "d", "e"))
        assertEquals("ab|cd", template.render(env))
        assertEquals("ab|cd", template.render(env))
    }

    @Test
    fun `continue saved before body so nested same loop resumes after current segment`() {
        assertEquals(
            "abc",
            render(
                "{% for i in items limit:1 %}" +
                    "{{ i }}" +
                    "{% for i in items offset:continue limit:2 %}{{ i }}{% endfor %}" +
                    "{% endfor %}",
                mapOf("items" to listOf("a", "b", "c", "d", "e")),
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Malformed attributes and syntax errors
    // ------------------------------------------------------------------------

    @Test
    fun `reversed must come before attributes`() {
        assertParseError("{% for i in (1..3) limit:2 reversed %}{% endfor %}", line = 1)
    }

    @Test
    fun `unknown attribute is rejected`() {
        assertParseError("{% for i in (1..3) unknown:2 %}{% endfor %}", line = 1)
    }

    @Test
    fun `missing colon after attribute name is rejected`() {
        assertParseError("{% for i in (1..3) limit 2 %}{% endfor %}", line = 1)
    }

    @Test
    fun `missing attribute value is rejected`() {
        assertParseError("{% for i in (1..3) limit: %}{% endfor %}", line = 1)
    }

    @Test
    fun `bare attribute name is rejected`() {
        assertParseError("{% for i in (1..3) limit %}{% endfor %}", line = 1)
    }

    @Test
    fun `reversed after comma is rejected`() {
        assertParseError("{% for i in (1..3) limit:2, reversed %}{% endfor %}", line = 1)
    }

    @Test
    fun `multiline malformed attribute reports correct line`() {
        assertParseError(
            "first\n{% for i in (1..3) limit:2, bad:1 %}\n{% endfor %}",
            line = 2,
        )
    }

    @Test
    fun `negative offsets retain original end calculation across collection types`() {
        for (items in
            listOf(listOf(1, 2, 3), arrayOf(1, 2, 3), Iterable { listOf(1, 2, 3).iterator() })) {
            assertEquals(
                "12",
                render(
                    "{% for i in items offset:-2 limit:4 %}{{ i }}{% endfor %}",
                    mapOf("items" to items),
                ),
            )
            assertEquals(
                "empty",
                render(
                    "{% for i in items offset:-2 limit:2 %}{{ i }}{% else %}empty{% endfor %}",
                    mapOf("items" to items),
                ),
            )
        }
        assertEquals("12", render("{% for i in (1..3) offset:-2 limit:4 %}{{ i }}{% endfor %}"))
    }

    @Test
    fun `huge list options do not overflow`() {
        val env = mapOf("items" to listOf(1, 2, 3))
        assertEquals(
            "123",
            render("{% for i in items limit:999999999999999999999 %}{{ i }}{% endfor %}", env),
        )
        assertEquals(
            "empty",
            render(
                "{% for i in items offset:999999999999999999999 %}{{ i }}{% else %}empty{% endfor %}",
                env,
            ),
        )
    }

    @Test
    fun `reversed segment metadata follows traversal rather than source indexes`() {
        assertEquals(
            "4:1:0:2:1:true:false:2;3:2:1:1:0:false:true:2;",
            render(
                "{% for i in (1..8) reversed offset:2 limit:2 %}" +
                    "{{ i }}:{{ forloop.index }}:{{ forloop.index0 }}:{{ forloop.rindex }}:" +
                    "{{ forloop.rindex0 }}:{{ forloop.first }}:{{ forloop.last }}:{{ forloop.length }};" +
                    "{% endfor %}"
            ),
        )
    }

    @Test
    fun `last duplicate offset selects sentinel or explicit value`() {
        val first = "{% for i in (1..5) limit:2 %}{{ i }}{% endfor %}|"
        assertEquals(
            "12|3",
            render(
                first + "{% for i in (1..5) offset:4 offset:continue limit:1 %}{{ i }}{% endfor %}"
            ),
        )
        assertEquals(
            "12|2",
            render(
                first + "{% for i in (1..5) offset:continue offset:1 limit:1 %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `signed whitespace and underscore integer strings are accepted`() {
        assertEquals(
            "123456789012",
            render(
                "{% for i in (1..12) limit:amount %}{{ i | modulo:10 }}{% endfor %}",
                mapOf("amount" to " +1_2 "),
            ),
        )
    }
}
