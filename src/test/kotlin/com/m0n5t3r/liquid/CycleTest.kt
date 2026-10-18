package com.m0n5t3r.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CycleTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun assertRenderError(source: String, env: Map<String, Any?> = emptyMap(), line: Int) {
        val error = assertFailsWith<LiquidRenderException> { render(source, env) }
        assertEquals(line, error.line)
    }

    // ------------------------------------------------------------------------
    // Basic cycling
    // ------------------------------------------------------------------------

    @Test
    fun `single value cycle repeats on every invocation`() {
        assertEquals(
            "aaa",
            render("{% cycle \"a\" %}{% cycle \"a\" %}{% cycle \"a\" %}"),
        )
    }

    @Test
    fun `multiple values wrap around`() {
        assertEquals(
            "abcab",
            render(
                "{% cycle \"a\", \"b\", \"c\" %}{% cycle \"a\", \"b\", \"c\" %}{% cycle \"a\", \"b\", \"c\" %}{% cycle \"a\", \"b\", \"c\" %}{% cycle \"a\", \"b\", \"c\" %}"
            ),
        )
    }

    @Test
    fun `unnamed literal cycles share a counter when their value lists match`() {
        assertEquals(
            "ab",
            render("{% cycle \"a\", \"b\" %}{% cycle \"a\", \"b\" %}"),
        )
    }

    @Test
    fun `unnamed literal cycles with different values do not share a counter`() {
        assertEquals(
            "ac",
            render("{% cycle \"a\", \"b\" %}{% cycle \"c\", \"d\" %}"),
        )
    }

    @Test
    fun `literal grouping ignores quote style and whitespace differences`() {
        assertEquals(
            "ab",
            render("{% cycle 'a', 'b' %}{% cycle \"a\" , \"b\" %}"),
        )
    }

    @Test
    fun `numeric literal cycles share by value`() {
        assertEquals(
            "12",
            render("{% cycle 1, 2 %}{% cycle 1,2 %}"),
        )
    }

    @Test
    fun `decimal literal cycles share by canonical value`() {
        assertEquals(
            "1.0-2.0",
            render("{% cycle 1.0, 2.0 %}-{% cycle 1.00, 2.00 %}"),
        )
    }

    // ------------------------------------------------------------------------
    // Dynamic / variable-containing cycles
    // ------------------------------------------------------------------------

    @Test
    fun `cycles containing variables are independent per tag instance`() {
        assertEquals(
            "aa",
            render(
                "{% cycle x, y %}{% cycle z, w %}",
                mapOf("x" to "a", "y" to "b", "z" to "a", "w" to "b"),
            ),
        )
    }

    @Test
    fun `variable-containing cycles reset state for each render`() {
        val template = LiquidTemplate.compile("{% cycle x, y %}")
        assertEquals("a", template.render(mapOf("x" to "a", "y" to "b")))
        assertEquals("c", template.render(mapOf("x" to "c", "y" to "d")))
    }

    @Test
    fun `cycles inside a loop iterate once per loop iteration`() {
        assertEquals(
            "ababa",
            render("{% for i in (1..5) %}{% cycle \"a\", \"b\" %}{% endfor %}"),
        )
    }

    @Test
    fun `cycles after a loop continue the shared index`() {
        assertEquals(
            "abc",
            render(
                "{% for i in (1..2) %}{% cycle \"a\", \"b\", \"c\" %}{% endfor %}{% cycle \"a\", \"b\", \"c\" %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Named groups
    // ------------------------------------------------------------------------

    @Test
    fun `named cycles share state by evaluated group value`() {
        assertEquals(
            "ad",
            render(
                "{% cycle name: \"a\", \"b\" %}{% cycle name: \"c\", \"d\" %}",
                mapOf("name" to "group"),
            ),
        )
    }

    @Test
    fun `named cycles with different evaluated values are independent`() {
        assertEquals(
            "ac",
            render(
                "{% cycle a: \"a\", \"b\" %}{% cycle b: \"c\", \"d\" %}",
                mapOf("a" to "g1", "b" to "g2"),
            ),
        )
    }

    @Test
    fun `named group nil is a valid shared key`() {
        assertEquals(
            "xw",
            render(
                "{% cycle name: \"x\", \"y\" %}{% cycle name: \"z\", \"w\" %}",
                mapOf("name" to null),
            ),
        )
    }

    @Test
    fun `named group numeric value is a valid shared key`() {
        assertEquals(
            "xw",
            render(
                "{% cycle name: \"x\", \"y\" %}{% cycle name: \"z\", \"w\" %}",
                mapOf("name" to 5),
            ),
        )
    }

    @Test
    fun `named integer group keys share between literal and environment`() {
        assertEquals(
            "ad",
            render(
                "{% cycle 1: \"a\", \"b\" %}{% cycle n: \"c\", \"d\" %}",
                mapOf("n" to 1),
            ),
        )
    }

    @Test
    fun `named decimal group keys share by canonical decimal value`() {
        assertEquals(
            "ad",
            render("{% cycle 1.0: \"a\", \"b\" %}{% cycle 1.00: \"c\", \"d\" %}"),
        )
    }

    @Test
    fun `named integer and decimal group keys do not share`() {
        assertEquals(
            "ac",
            render("{% cycle 1: \"a\", \"b\" %}{% cycle 1.0: \"c\", \"d\" %}"),
        )
    }

    @Test
    fun `explicit group name string collides with unnamed cycle inspect key`() {
        assertEquals(
            "ad",
            render("{% cycle 'a','b' %}{% cycle '[\"a\", \"b\"]': 'c','d' %}"),
        )
    }

    @Test
    fun `explicit quoted group name does not collide with a single matching literal value`() {
        assertEquals(
            "ac",
            render("{% cycle \"a\", \"b\" %}{% cycle \"a\": \"c\", \"d\" %}"),
        )
    }

    @Test
    fun `named cycles reset state for each render`() {
        val template =
            LiquidTemplate.compile("{% cycle name: \"a\", \"b\" %}{% cycle name: \"c\", \"d\" %}")
        assertEquals("ad", template.render(mapOf("name" to "g")))
        assertEquals("ad", template.render(mapOf("name" to "g")))
    }

    // ------------------------------------------------------------------------
    // Group lookups and value types
    // ------------------------------------------------------------------------

    @Test
    fun `dotted lookup can name a group`() {
        assertEquals(
            "ad",
            render(
                "{% cycle cfg.name: \"a\", \"b\" %}{% cycle cfg.name: \"c\", \"d\" %}",
                mapOf("cfg" to mapOf("name" to "g")),
            ),
        )
    }

    @Test
    fun `bracket lookup can name a group`() {
        assertEquals(
            "ad",
            render(
                "{% cycle names[0]: \"a\", \"b\" %}{% cycle names[0]: \"c\", \"d\" %}",
                mapOf("names" to listOf("g")),
            ),
        )
    }

    @Test
    fun `array cycle value uses host concatenation output`() {
        assertEquals(
            "ab",
            render(
                "{% cycle items, \"x\" %}",
                mapOf("items" to listOf("a", null, "b")),
            ),
        )
    }

    @Test
    fun `map cycle value uses host inspect output`() {
        assertEquals(
            "{\"a\"=>1}",
            render(
                "{% cycle m, \"x\" %}",
                mapOf("m" to mapOf("a" to 1)),
            ),
        )
    }

    @Test
    fun `range cycle value uses host range output`() {
        assertEquals(
            "1..3",
            render("{% cycle (1..3), \"x\" %}"),
        )
    }

    @Test
    fun `dotted lookup can supply a cycle value`() {
        assertEquals(
            "a",
            render(
                "{% cycle obj.value, \"x\" %}",
                mapOf("obj" to mapOf("value" to "a")),
            ),
        )
    }

    @Test
    fun `bracket lookup can supply a cycle value`() {
        assertEquals(
            "b",
            render(
                "{% cycle items[1], \"x\" %}",
                mapOf("items" to listOf("a", "b", "c")),
            ),
        )
    }

    @Test
    fun `drop cycle value uses host toLiquidString output`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidString(): String = "dropval"
            }
        assertEquals(
            "dropval",
            render(
                "{% cycle d, \"x\" %}",
                mapOf("d" to drop),
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Shared groups with mismatched lengths
    // ------------------------------------------------------------------------

    @Test
    fun `shared group with shorter second list yields nil and resets`() {
        assertEquals(
            "ad",
            render("{% cycle g: \"a\", \"b\" %}{% cycle g: \"c\" %}{% cycle g: \"d\", \"e\" %}"),
        )
    }

    @Test
    fun `shared group with longer lists progresses through the stored index`() {
        assertEquals(
            "abe",
            render(
                "{% cycle g: \"a\" %}{% cycle g: \"b\", \"c\" %}{% cycle g: \"d\", \"e\", \"f\" %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Lazy evaluation
    // ------------------------------------------------------------------------

    @Test
    fun `only the selected value is evaluated for output in variable cycles`() {
        val throwing =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = throw LiquidRenderException("evaluated", 0)

                override fun toLiquidString(): String = "should-not-see"
            }
        assertEquals(
            "a",
            render(
                "{% cycle \"a\", drop %}",
                mapOf("drop" to throwing),
            ),
        )
    }

    @Test
    fun `selecting a throwing value in a variable cycle surfaces the render error`() {
        val throwing =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = throw LiquidRenderException("evaluated", 0)

                override fun toLiquidString(): String = "should-not-see"
            }
        assertRenderError(
            "{% for i in (1..2) %}{% cycle \"a\", drop %}{% endfor %}",
            mapOf("drop" to throwing),
            line = 1,
        )
    }

    // ------------------------------------------------------------------------
    // Branches, capture, interrupts, and state isolation
    // ------------------------------------------------------------------------

    @Test
    fun `cycle inside an executed if branch shares global state`() {
        assertEquals(
            "ab",
            render("{% if true %}{% cycle \"a\", \"b\" %}{% endif %}{% cycle \"a\", \"b\" %}"),
        )
    }

    @Test
    fun `cycle inside an unexecuted branch does not consume an index`() {
        assertEquals(
            "a",
            render("{% if false %}{% cycle \"a\", \"b\" %}{% endif %}{% cycle \"a\", \"b\" %}"),
        )
    }

    @Test
    fun `break stops cycle progression`() {
        assertEquals(
            "ab",
            render(
                "{% for i in (1..5) %}{% cycle \"a\", \"b\" %}{% if i == 2 %}{% break %}{% endif %}{% endfor %}"
            ),
        )
    }

    @Test
    fun `continue advances cycle normally`() {
        assertEquals(
            "ababa",
            render("{% for i in (1..5) %}{% cycle \"a\", \"b\" %}{% continue %}{% endfor %}"),
        )
    }

    @Test
    fun `capture around cycle records rendered output`() {
        assertEquals(
            "a|a",
            render("{% capture x %}{% cycle \"a\", \"b\" %}{% endcapture %}{{ x }}|{{ x }}"),
        )
    }

    @Test
    fun `cycle value may come from capture`() {
        assertEquals(
            "a",
            render("{% capture x %}captured{% endcapture %}{% cycle \"a\", x %}"),
        )
    }

    @Test
    fun `repeated renders of the same template reset cycle state`() {
        val template = LiquidTemplate.compile("{% cycle \"a\", \"b\" %}{% cycle \"a\", \"b\" %}")
        assertEquals("ab", template.render())
        assertEquals("ab", template.render())
    }

    @Test
    fun `caller map is not mutated by cycle rendering`() {
        val env = mutableMapOf<String, Any?>("name" to "g")
        assertEquals(
            "ad",
            LiquidTemplate.compile("{% cycle name: \"a\", \"b\" %}{% cycle name: \"c\", \"d\" %}")
                .render(env),
        )
        assertEquals("g", env["name"])
    }

    @Test
    fun `separate variable cycle nodes retain independent positions inside loops`() {
        assertEquals(
            "112211",
            render(
                "{% for i in (1..3) %}{% cycle x, '2' %}{% cycle x, '2' %}{% endfor %}",
                mapOf("x" to "1"),
            ),
        )
    }

    @Test
    fun `named group is reevaluated after assignments and resumes each group`() {
        assertEquals(
            "aab",
            render(
                "{% assign g = 'one' %}{% cycle g: 'a', 'b' %}{% assign g = 'two' %}{% cycle g: 'a', 'b' %}{% assign g = 'one' %}{% cycle g: 'a', 'b' %}"
            ),
        )
    }

    @Test
    fun `unselected dynamic range neither evaluates nor raises during key construction`() {
        assertEquals(
            "a",
            render("{% cycle 'a', (s..e) %}", mapOf("s" to true, "e" to 3)),
        )
    }

    @Test
    fun `capture and nested loops continue the same literal cycle state`() {
        assertEquals(
            "ab|cab",
            render(
                "{% capture x %}{% for i in (1..2) %}{% cycle 'a', 'b', 'c' %}{% endfor %}{% endcapture %}{{ x }}|{% for i in (1..3) %}{% for j in (1..1) %}{% cycle 'a', 'b', 'c' %}{% endfor %}{% endfor %}"
            ),
        )
    }
}
