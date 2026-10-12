package com.m0n5t3r.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class InterruptTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun assertRenderError(source: String, env: Map<String, Any?> = emptyMap(), line: Int) {
        val error = assertFailsWith<LiquidRenderException> { render(source, env) }
        assertEquals(line, error.line)
    }

    // ------------------------------------------------------------------------
    // Direct break and continue
    // ------------------------------------------------------------------------

    @Test
    fun `break exits the loop early`() {
        assertEquals(
            "123after",
            render(
                "{% for i in (1..5) %}{{ i }}{% if i == 3 %}{% break %}{% endif %}{% endfor %}after"
            ),
        )
    }

    @Test
    fun `continue skips the current iteration`() {
        assertEquals(
            "1245after",
            render(
                "{% for i in (1..5) %}{% if i == 3 %}{% continue %}{% endif %}{{ i }}{% endfor %}after"
            ),
        )
    }

    @Test
    fun `output after break in the same iteration is skipped`() {
        assertEquals("1", render("{% for i in (1..3) %}{{ i }}{% break %}{{ i }}{% endfor %}"))
    }

    @Test
    fun `output after continue in the same iteration is skipped`() {
        assertEquals("123", render("{% for i in (1..3) %}{{ i }}{% continue %}{{ i }}{% endfor %}"))
    }

    // ------------------------------------------------------------------------
    // Mixed signals: first interrupt wins within a body
    // ------------------------------------------------------------------------

    @Test
    fun `break before continue wins and stops the loop`() {
        assertEquals(
            "1",
            render("{% for i in (1..3) %}{{ i }}{% break %}{% continue %}{% endfor %}"),
        )
    }

    @Test
    fun `continue before break wins and skips to the next iteration`() {
        assertEquals(
            "123",
            render("{% for i in (1..3) %}{{ i }}{% continue %}{% break %}{% endfor %}"),
        )
    }

    // ------------------------------------------------------------------------
    // Output, assignment, and error skipping
    // ------------------------------------------------------------------------

    @Test
    fun `assignment before break persists`() {
        assertEquals(
            "1",
            render("{% for i in (1..3) %}{% assign x = i %}{% break %}{% endfor %}{{ x }}"),
        )
    }

    @Test
    fun `assignment after break is skipped`() {
        assertEquals(
            "before",
            render(
                "{% assign x = 'before' %}{% for i in (1..3) %}{% break %}{% assign x = 'after' %}{% endfor %}{{ x }}"
            ),
        )
    }

    @Test
    fun `assignment before continue persists across iterations`() {
        assertEquals(
            "3",
            render("{% for i in (1..3) %}{% assign x = i %}{% continue %}{% endfor %}{{ x }}"),
        )
    }

    @Test
    fun `runtime error before break still errors`() {
        assertRenderError(
            "{% for i in (1..3) %}{{ 1 | divided_by: 0 }}{% break %}{% endfor %}",
            line = 1,
        )
    }

    @Test
    fun `runtime error after break is skipped`() {
        assertEquals(
            "1",
            render("{% for i in (1..3) %}{{ i }}{% break %}{{ 1 | divided_by: 0 }}{% endfor %}"),
        )
    }

    @Test
    fun `runtime error after continue is skipped`() {
        assertEquals(
            "",
            render("{% for i in (1..3) %}{% continue %}{{ 1 | divided_by: 0 }}{% endfor %}"),
        )
    }

    // ------------------------------------------------------------------------
    // Branch propagation through if, elsif, else, unless, and case
    // ------------------------------------------------------------------------

    @Test
    fun `break propagates through selected if branch`() {
        assertEquals(
            "",
            render("{% for i in (1..3) %}{% if true %}{% break %}{% endif %}{{ i }}{% endfor %}"),
        )
    }

    @Test
    fun `continue propagates through selected if branch`() {
        assertEquals(
            "13",
            render(
                "{% for i in (1..3) %}{% if i == 2 %}{% continue %}{% endif %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `break does not affect unselected unless branch`() {
        assertEquals(
            "123",
            render(
                "{% for i in (1..3) %}{% unless true %}{% break %}{% endunless %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `continue does not affect unselected unless branch`() {
        assertEquals(
            "123",
            render(
                "{% for i in (1..3) %}{% unless true %}{% continue %}{% endunless %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `break propagates through elsif branch`() {
        assertEquals(
            "1",
            render(
                "{% for i in (1..3) %}{% if false %}a{% elsif i == 2 %}{% break %}{% endif %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `break propagates through else branch`() {
        assertEquals(
            "",
            render(
                "{% for i in (1..3) %}{% if false %}a{% else %}{% break %}{% endif %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `break propagates through case body to enclosing loop`() {
        assertEquals(
            "",
            render(
                "{% for i in (1..3) %}{% case i %}{% when 1 %}{% break %}{% endcase %}x{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `continue propagates through case body to enclosing loop`() {
        assertEquals(
            "x2x3",
            render(
                "{% for i in (1..3) %}{% case i %}{% when 1 %}{% continue %}{% endcase %}x{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `case still evaluates later matching candidates after an interrupt`() {
        assertEquals(
            "onesecond",
            render("{% case 1 %}{% when 1 %}one{% break %}two{% when 1 %}second{% endcase %}after"),
        )
    }

    @Test
    fun `pending case interrupt checks after output expression not leading text`() {
        assertEquals(
            "A2",
            render(
                "{% case 1 %}" +
                    "{% when 1 %}{% break %}" +
                    "{% when 1 %}A{{ 2 }}B" +
                    "{% endcase %}C"
            ),
        )
    }

    @Test
    fun `case with else still evaluates all candidates after an interrupt`() {
        assertEquals(
            "else",
            render(
                "{% case 2 %}{% when 1 %}one{% break %}{% else %}else{% break %}after{% endcase %}after2"
            ),
        )
    }

    @Test
    fun `interrupts propagate through deeply nested branches`() {
        assertEquals(
            "13",
            render(
                "{% for i in (1..3) %}" +
                    "{% if true %}" +
                    "{% unless false %}" +
                    "{% case i %}{% when 2 %}{% continue %}{% endcase %}" +
                    "{% endunless %}" +
                    "{% endif %}" +
                    "{{ i }}" +
                    "{% endfor %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Capture stores the prefix before propagation and nests correctly
    // ------------------------------------------------------------------------

    @Test
    fun `capture stores prefix before break propagation`() {
        assertEquals(
            "a1b",
            render(
                "{% capture x %}a{% for i in (1..3) %}{{ i }}{% break %}{% endfor %}b{% endcapture %}{{ x }}"
            ),
        )
    }

    @Test
    fun `capture stores prefix before continue propagation`() {
        assertEquals(
            "a13b",
            render(
                "{% capture x %}a{% for i in (1..3) %}{% if i == 2 %}{% continue %}{% endif %}{{ i }}{% endfor %}b{% endcapture %}{{ x }}"
            ),
        )
    }

    @Test
    fun `capture inside loop with break stores only reached output`() {
        assertEquals(
            "1",
            render(
                "{% for i in (1..3) %}{% capture x %}{{ i }}{% break %}{% endcapture %}{% endfor %}{{ x }}"
            ),
        )
    }

    @Test
    fun `nested captures independently save interrupts`() {
        assertEquals(
            "outer[1]",
            render(
                "{% capture x %}outer{% capture y %}{% for i in (1..3) %}{{ i }}{% break %}{% endfor %}{% endcapture %}[{{ y }}]{% endcapture %}{{ x }}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Nested loops consume the nearest enclosing loop
    // ------------------------------------------------------------------------

    @Test
    fun `break in inner loop stops only the inner loop`() {
        assertEquals(
            "1.11.2;2.12.2;3.13.2;",
            render(
                "{% for i in (1..3) %}{% for j in (1..3) %}{{ i }}.{{ j }}{% if j == 2 %}{% break %}{% endif %}{% endfor %};{% endfor %}"
            ),
        )
    }

    @Test
    fun `continue in inner loop skips only the inner loop`() {
        assertEquals(
            "1.11.3;2.12.3;3.13.3;",
            render(
                "{% for i in (1..3) %}{% for j in (1..3) %}{% if j == 2 %}{% continue %}{% endif %}{{ i }}.{{ j }}{% endfor %};{% endfor %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Empty for else propagates to enclosing loop or root
    // ------------------------------------------------------------------------

    @Test
    fun `break in for else propagates to enclosing loop`() {
        assertEquals(
            "o",
            render(
                "{% for i in (1..2) %}o{% for j in empty %}{{ j }}{% else %}{% break %}{% endfor %}x{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `continue in for else propagates to enclosing loop`() {
        assertEquals(
            "oo",
            render(
                "{% for i in (1..2) %}o{% for j in empty %}{{ j }}{% else %}{% continue %}{% endfor %}x{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `break in root level for else stops remaining root rendering`() {
        assertEquals(
            "",
            render("{% for j in empty %}{{ j }}{% else %}{% break %}{% endfor %}after"),
        )
    }

    @Test
    fun `continue in root level for else stops remaining root rendering`() {
        assertEquals(
            "",
            render("{% for j in empty %}{{ j }}{% else %}{% continue %}{% endfor %}after"),
        )
    }

    // ------------------------------------------------------------------------
    // Scope restoration and persistent assignments
    // ------------------------------------------------------------------------

    @Test
    fun `loop variable is restored after break`() {
        assertEquals(
            "outer",
            render("{% assign i = 'outer' %}{% for i in (1..2) %}{% break %}{% endfor %}{{ i }}"),
        )
    }

    @Test
    fun `loop variable is restored after continue`() {
        assertEquals(
            "outer",
            render(
                "{% assign i = 'outer' %}{% for i in (1..2) %}{% continue %}{% endfor %}{{ i }}"
            ),
        )
    }

    @Test
    fun `loop variable is not visible outside the loop after break`() {
        assertEquals(
            "",
            render("{% for i in (1..3) %}{% if i == 2 %}{% break %}{% endif %}{% endfor %}{{ i }}"),
        )
    }

    // ------------------------------------------------------------------------
    // For loop metadata with continue and reversed options
    // ------------------------------------------------------------------------

    @Test
    fun `metadata reflects source position after break`() {
        assertEquals(
            "1/0/5/true/false;2/1/5/false/false;",
            render(
                "{% for i in (1..5) %}{{ forloop.index }}/{{ forloop.index0 }}/{{ forloop.length }}/" +
                    "{{ forloop.first }}/{{ forloop.last }};{% if i == 2 %}{% break %}{% endif %}{% endfor %}"
            ),
        )
    }

    @Test
    fun `metadata reflects source position with continue`() {
        assertEquals(
            "1/0/5/true/false;3/2/5/false/false;4/3/5/false/false;5/4/5/false/true;",
            render(
                "{% for i in (1..5) %}{% if i == 2 %}{% continue %}{% endif %}{{ forloop.index }}/{{ forloop.index0 }}/" +
                    "{{ forloop.length }}/{{ forloop.first }}/{{ forloop.last }};{% endfor %}"
            ),
        )
    }

    @Test
    fun `metadata with reversed and continue counts selected segment positions`() {
        assertEquals(
            "1/4;3/2;4/1;",
            render(
                "{% for i in (1..5) reversed limit:4 %}{% if i == 3 %}{% continue %}{% endif %}{{ forloop.index }}/{{ i }};{% endfor %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // offset:continue saves the full selected segment even if the body breaks
    // ------------------------------------------------------------------------

    @Test
    fun `offset continue saves full selected segment when first loop breaks immediately`() {
        assertEquals(
            "1|67",
            render(
                "{% for i in (1..10) limit:5 %}{{ i }}{% break %}{% endfor %}|" +
                    "{% for i in (1..10) offset:continue limit:2 %}{{ i }}{% endfor %}"
            ),
        )
    }

    @Test
    fun `offset continue saves full selected segment when first loop breaks midway`() {
        assertEquals(
            "123|67",
            render(
                "{% for i in (1..10) limit:5 %}{{ i }}{% if i == 3 %}{% break %}{% endif %}{% endfor %}|" +
                    "{% for i in (1..10) offset:continue limit:2 %}{{ i }}{% endfor %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Huge BigInteger ranges
    // ------------------------------------------------------------------------

    @Test
    fun `break works in huge BigInteger range`() {
        val end = "1000000000000000000000000"
        assertEquals(
            "1;2;3;",
            render(
                "{% for i in (1..$end) %}{{ i }};{% if i == 3 %}{% break %}{% endif %}{% endfor %}"
            ),
        )
    }

    @Test
    fun `continue then break works in huge BigInteger range`() {
        val end = "1000000000000000000000000"
        assertEquals(
            "1;3;4;",
            render(
                "{% for i in (1..$end) %}{% if i == 2 %}{% continue %}{% endif %}{{ i }};" +
                    "{% if i == 4 %}{% break %}{% endif %}{% endfor %}"
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Collection kinds
    // ------------------------------------------------------------------------

    @Test
    fun `break works with kotlin list`() {
        assertEquals(
            "ab",
            render(
                "{% for i in items %}{{ i }}{% if i == 'b' %}{% break %}{% endif %}{% endfor %}",
                mapOf("items" to listOf("a", "b", "c")),
            ),
        )
    }

    @Test
    fun `continue works with array`() {
        assertEquals(
            "ac",
            render(
                "{% for i in items %}{% if i == 'b' %}{% continue %}{% endif %}{{ i }}{% endfor %}",
                mapOf("items" to arrayOf("a", "b", "c")),
            ),
        )
    }

    @Test
    fun `break works with map as key value pairs`() {
        assertEquals(
            "a",
            render(
                "{% for kv in items %}{{ kv[0] }}{% break %}{% endfor %}",
                mapOf("items" to linkedMapOf("a" to 1, "b" to 2)),
            ),
        )
    }

    @Test
    fun `continue works with generic iterable drop`() {
        class Items(private val items: List<Any?>) : LiquidDrop, Iterable<Any?> {
            override fun iterator(): Iterator<Any?> = items.iterator()
        }
        assertEquals(
            "ac",
            render(
                "{% for i in items %}{% if i == 'b' %}{% continue %}{% endif %}{{ i }}{% endfor %}",
                mapOf("items" to Items(listOf("a", "b", "c"))),
            ),
        )
    }

    // ------------------------------------------------------------------------
    // Outside loops
    // ------------------------------------------------------------------------

    @Test
    fun `break outside loop stops remaining root output`() {
        assertEquals("before", render("before{% break %}after"))
    }

    @Test
    fun `continue outside loop stops remaining root output`() {
        assertEquals("before", render("before{% continue %}after"))
    }

    @Test
    fun `break outside loop skips following assignment`() {
        assertEquals(
            "",
            render("{% assign x = 'before' %}{% break %}{% assign x = 'after' %}{{ x }}"),
        )
    }

    @Test
    fun `continue outside loop skips following assignment`() {
        assertEquals(
            "",
            render("{% assign x = 'before' %}{% continue %}{% assign x = 'after' %}{{ x }}"),
        )
    }

    // ------------------------------------------------------------------------
    // Repeated renders reset state
    // ------------------------------------------------------------------------

    @Test
    fun `interrupt state resets between renders of the same compiled template`() {
        val template =
            LiquidTemplate.compile(
                "{% for i in (1..10) limit:5 %}{{ i }}{% break %}{% endfor %}|" +
                    "{% for i in (1..10) offset:continue limit:2 %}{{ i }}{% endfor %}"
            )
        assertEquals("1|67", template.render())
        assertEquals("1|67", template.render())
    }

    @Test
    fun `repeated renders reset assignments set inside interrupted loops`() {
        val template =
            LiquidTemplate.compile(
                "{% assign x = x | plus: 1 %}{% for i in (1..3) %}{{ x }}{% break %}{% endfor %}"
            )
        assertEquals("1", template.render(mapOf("x" to 0)))
        assertEquals("1", template.render(mapOf("x" to 0)))
    }

    // ------------------------------------------------------------------------
    // Ignored trailing tag markup
    // ------------------------------------------------------------------------

    @Test
    fun `break ignores trailing markup`() {
        assertEquals("before", render("before{% break foo %}after"))
    }

    @Test
    fun `continue ignores trailing markup`() {
        assertEquals("before", render("before{% continue foo %}after"))
    }

    @Test
    fun `nested captures save prefixes while propagating continue`() {
        assertEquals(
            "outer|inner2",
            render(
                "{% for i in (1..2) %}{% capture x %}outer{% capture y %}inner{{ i }}{% continue %}bad{% endcapture %}bad{% endcapture %}bad{% endfor %}{{ x }}|{{ y }}"
            ),
        )
    }

    @Test
    fun `case interrupt stack consumes only one signal per iteration`() {
        assertEquals(
            "12after",
            render(
                "{% for i in (1..3) %}{{ i }}{% case i %}{% when 1 %}{% break %}{% when 1 %}{% continue %}{% endcase %}bad{% endfor %}after"
            ),
        )
    }

    @Test
    fun `unconsumed root interrupt does not leak into next render`() {
        val template = LiquidTemplate.compile("before{% if stop %}{% continue %}{% endif %}after")
        assertEquals("before", template.render(mapOf("stop" to true)))
        assertEquals("beforeafter", template.render(mapOf("stop" to false)))
    }
}
