package com.m0n5t3r.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AssignTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun assertRenderError(
        source: String,
        env: Map<String, Any?> = emptyMap(),
        line: Int,
    ) {
        val error = assertFailsWith<LiquidRenderException> { render(source, env) }
        assertEquals(line, error.line)
    }

    // ------------------------------------------------------------------------
    // No output and whitespace preservation
    // ------------------------------------------------------------------------

    @Test
    fun `assign emits nothing and preserves surrounding whitespace`() {
        assertEquals("a1b", render("{% assign x = 1 %}a{{ x }}b"))
        assertEquals("start\n\nend1", render("start\n{% assign x = 1 %}\nend{{ x }}"))
    }

    // ------------------------------------------------------------------------
    // Literal value types
    // ------------------------------------------------------------------------

    @Test
    fun `literal string int large int decimal bool and nil are preserved`() {
        assertEquals("hello", render("{% assign x = 'hello' %}{{ x }}"))
        assertEquals("hello", render("{% assign x = \"hello\" %}{{ x }}"))
        assertEquals("42", render("{% assign x = 42 %}{{ x }}"))
        assertEquals(
            "999999999999999999999999",
            render("{% assign x = 999999999999999999999999 %}{{ x }}"),
        )
        assertEquals("3.14", render("{% assign x = 3.14 %}{{ x }}"))
        assertEquals("true", render("{% assign x = true %}{{ x }}"))
        assertEquals("false", render("{% assign x = false %}{{ x }}"))
        assertEquals("[]", render("{% assign x = nil %}[{{ x }}]"))
    }

    @Test
    fun `assigned booleans keep truthiness semantics`() {
        assertEquals("T", render("{% assign x = true %}{% if x %}T{% endif %}"))
        assertEquals("F", render("{% assign x = false %}{% if x %}T{% else %}F{% endif %}"))
    }

    @Test
    fun `assigned zero empty string and boolean string retain their value semantics`() {
        assertEquals(
            "zero|empty|string",
            render(
                "{% assign zero = 0 %}{% if zero %}zero{% endif %}|" +
                    "{% assign text = '' %}{% if text %}{% if text == empty %}empty{% endif %}{% endif %}|" +
                    "{% assign flag = 'false' %}{% if flag %}string{% endif %}"
            ),
        )
        assertEquals("-7|1.5", render("{% assign n = -7 %}{{ n }}|{% assign d = 1.50 %}{{ d }}"))
    }

    // ------------------------------------------------------------------------
    // Variable copy and overwrite
    // ------------------------------------------------------------------------

    @Test
    fun `assigned variable copies the value and is unaffected by source rebinding`() {
        val env = mapOf("list" to listOf("a", "b", "c"))
        assertEquals("abc", render("{% assign x = list %}{% assign list = nil %}{{ x }}", env))
        assertEquals(
            "abc",
            render(
                "{% assign x = list %}{% assign list = other %}{{ x }}",
                env + ("other" to listOf("x")),
            ),
        )
    }

    @Test
    fun `filtered assignment evaluates eagerly and the stored value is unaffected by later source changes`() {
        assertEquals(
            "HELLO",
            render(
                "{% assign x = y | upcase %}{% assign y = 'changed' %}{{ x }}",
                mapOf("y" to "hello"),
            ),
        )
    }

    @Test
    fun `assigning nil over an environment value hides it`() {
        assertEquals(
            "[]",
            render("{% assign value = nil %}[{{ value }}]", mapOf("value" to "Ada")),
        )
    }

    @Test
    fun `assigning an undefined variable overwrites an existing value with nil`() {
        assertEquals(
            "[]|nil",
            render(
                "{% assign value = missing %}[{{ value }}]|{% if value == nil %}nil{% endif %}",
                mapOf("value" to "old"),
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Chained and self-referential assignments
    // ------------------------------------------------------------------------

    @Test
    fun `chained assignments and self updates see the current value on RHS`() {
        assertEquals(
            "6",
            render(
                "{% assign x = 1 %}{% assign x = x | plus: 1 %}{% assign x = x | times: 3 %}{{ x }}"
            ),
        )
        assertEquals(
            "HELLO",
            render("{% assign x = 'hello' %}{% assign x = x | upcase %}{{ x }}"),
        )
        assertEquals(
            "4",
            render("{% assign x = 1 %}{% assign x = x | plus: x | times: 2 %}{{ x }}"),
        )
    }

    // ------------------------------------------------------------------------
    // Dot, bracket, and dynamic lookup
    // ------------------------------------------------------------------------

    @Test
    fun `assignment from dotted bracket and dynamic lookups`() {
        assertEquals(
            "Ada",
            render("{% assign x = user.name %}{{ x }}", mapOf("user" to mapOf("name" to "Ada"))),
        )
        assertEquals(
            "v",
            render("{% assign x = map['k'] %}{{ x }}", mapOf("map" to mapOf("k" to "v"))),
        )
        assertEquals(
            "v",
            render(
                "{% assign key = 'k' %}{% assign x = map[key] %}{{ x }}",
                mapOf("map" to mapOf("k" to "v")),
            ),
        )
        assertEquals(
            "Grace",
            render(
                "{% assign x = catalog[selection.name][position].title %}{{ x }}",
                mapOf(
                    "catalog" to
                        mapOf(
                            "books" to listOf(mapOf("title" to "Ada"), mapOf("title" to "Grace"))
                        ),
                    "selection" to mapOf("name" to "books"),
                    "position" to 1,
                ),
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Containers retain lookup and iteration semantics
    // ------------------------------------------------------------------------

    @Test
    fun `assigned list retains indexing and iteration`() {
        assertEquals(
            "b|abc",
            render(
                "{% assign x = list %}{{ x[1] }}|{% for i in x %}{{ i }}{% endfor %}",
                mapOf("list" to listOf("a", "b", "c")),
            ),
        )
    }

    @Test
    fun `assigned array retains indexing and iteration`() {
        assertEquals(
            "b|abc",
            render(
                "{% assign x = list %}{{ x[1] }}|{% for i in x %}{{ i }}{% endfor %}",
                mapOf("list" to arrayOf("a", "b", "c")),
            ),
        )
    }

    @Test
    fun `assigned map retains key lookup and entry iteration`() {
        assertEquals(
            "v|k",
            render(
                "{% assign x = map %}{{ x['k'] }}|{% for i in x %}{{ i[0] }}{% endfor %}",
                mapOf("map" to linkedMapOf("k" to "v")),
            ),
        )
    }

    @Test
    fun `assigned range retains display and iteration semantics`() {
        assertEquals(
            "1..3|123",
            render("{% assign x = (1..3) %}{{ x }}|{% for i in x %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `assigned dynamic range can be used later`() {
        assertEquals(
            "234",
            render(
                "{% assign a = 2 %}{% assign b = 4 %}{% assign r = (a..b) %}{% for i in r %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `assigned huge range remains lazy and supports large offsets`() {
        assertEquals(
            "999999999999999999999999;1000000000000000000000000;",
            render(
                "{% assign r = (1..1000000000000000000000000) %}" +
                    "{% for i in r offset:999999999999999999999998 limit:2 %}{{ i }};{% endfor %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Filters
    // ------------------------------------------------------------------------

    @Test
    fun `known filter chains and arguments evaluate on assignment`() {
        assertEquals(
            "Hello",
            render("{% assign x = 'hello' | upcase | downcase | capitalize %}{{ x }}"),
        )
        assertEquals(
            "16",
            render("{% assign x = 5 | plus: 3 | times: 2 %}{{ x }}"),
        )
    }

    @Test
    fun `unknown filter in assignment passes the input through`() {
        assertEquals(
            "42",
            render("{% assign x = 42 | unknown_filter: 1, 2, 3 %}{{ x }}"),
        )
    }

    @Test
    fun `filter render error on assignment RHS reports the assign line even when output is unused`() {
        assertRenderError("{% assign x = 1 | divided_by: 0 %}", line = 1)
        assertRenderError(
            "first\nsecond\n{% assign x = 1 | divided_by: 0 %}",
            line = 3,
        )
    }

    @Test
    fun `invalid known filter arity on unused assignment is a render error`() {
        assertRenderError("first\n{% assign x = 1 | plus %}", line = 2)
        assertRenderError("first\n{% assign x = 1 | plus: 2, 3 %}", line = 2)
        assertRenderError("first\n{% assign x = 1 | abs: 2 %}", line = 2)
    }

    // ------------------------------------------------------------------------
    // Assigned values feed downstream consumers
    // ------------------------------------------------------------------------

    @Test
    fun `assigned variables feed for options and bracket lookup`() {
        assertEquals(
            "12",
            render("{% assign n = 2 %}{% for i in (1..5) limit:n %}{{ i }}{% endfor %}"),
        )
        assertEquals(
            "345",
            render("{% assign n = 2 %}{% for i in (1..5) offset:n %}{{ i }}{% endfor %}"),
        )
        assertEquals(
            "2",
            render(
                "{% assign k = 'b' %}{{ map[k] }}",
                mapOf("map" to linkedMapOf("a" to 1, "b" to 2)),
            ),
        )
    }

    // ------------------------------------------------------------------------
    // LiquidDrop assignment
    // ------------------------------------------------------------------------

    @Test
    fun `assigned drop retains property lookup`() {
        val drop =
            object : LiquidDrop {
                override fun get(key: Any?): Any? = if (key == "name") "Widget" else null
            }
        assertEquals(
            "Widget",
            render("{% assign d = product %}{{ d.name }}", mapOf("product" to drop)),
        )
    }

    @Test
    fun `assigned iterable drop retains iteration`() {
        class Items(private val items: List<Any?>) : LiquidDrop, Iterable<Any?> {
            override fun iterator(): Iterator<Any?> = items.iterator()
        }
        assertEquals(
            "123",
            render(
                "{% assign d = items %}{% for i in d %}{{ i }}{% endfor %}",
                mapOf("items" to Items(listOf(1, 2, 3))),
            ),
        )
    }

    @Test
    fun `assigned converting drop keeps conversion for lookup and iteration`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquid(): Any? = mapOf("values" to listOf(1, 2, 3))
            }
        assertEquals(
            "3|123",
            render(
                "{% assign d = obj %}{{ d.values[2] }}|{% for i in d.values %}{{ i }}{% endfor %}",
                mapOf("obj" to drop),
            ),
        )
    }

    @Test
    fun `assigned drop renders via toLiquidString when output directly`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidString(): String = "drop-text"
            }
        assertEquals(
            "drop-text",
            render("{% assign d = obj %}{{ d }}", mapOf("obj" to drop)),
        )
    }

    @Test
    fun `assignment retains drop lookup separately from materialized value use`() {
        val drop =
            object : LiquidDrop {
                override fun get(key: Any?): Any? = if (key == "name") "Widget" else null

                override fun toLiquidValue(): Any? = false
            }
        assertEquals(
            "Widget|false|falsy",
            render(
                "{% assign d = obj %}{{ d.name }}|{{ d }}|{% if d %}truthy{% else %}falsy{% endif %}",
                mapOf("obj" to drop),
            ),
        )
    }

    @Test
    fun `unknown assignment filter does not evaluate its unused arguments`() {
        val bad =
            object : LiquidDrop {
                override fun get(key: Any?): Any? = error("unused argument must not be evaluated")
            }
        assertEquals(
            "42",
            render(
                "{% assign x = 42 | unknown_filter: bad.value %}{{ x }}",
                mapOf("bad" to bad),
            ),
        )
    }

    @Test
    fun `assignment captures converted root and final-property Drop values eagerly`() {
        for (rhs in listOf("source", "holder.child")) {
            var generation = 0
            val source =
                object : LiquidDrop {
                    override fun toLiquid(): Any? = ++generation
                }
            assertEquals(
                "1|1",
                render(
                    "{% assign copy = $rhs %}{{ copy }}|{{ copy }}",
                    mapOf("source" to source, "holder" to mapOf("child" to source)),
                ),
            )
        }
    }

    @Test
    fun `unused assignment evaluates Drop conversion and preserves the assign error line`() {
        val source =
            object : LiquidDrop {
                override fun toLiquid(): Any? = error("conversion failed")
            }
        assertRenderError(
            "before\n{% assign copy = source %}after",
            mapOf("source" to source),
            line = 2,
        )
    }

    @Test
    fun `assignment rejects cyclic Drop conversion even when the value is unused`() {
        lateinit var first: LiquidDrop
        val second =
            object : LiquidDrop {
                override fun toLiquid(): Any? = first
            }
        first =
            object : LiquidDrop {
                override fun toLiquid(): Any? = second
            }
        assertRenderError("before\n{% assign copy = source %}", mapOf("source" to first), line = 2)
    }
}
