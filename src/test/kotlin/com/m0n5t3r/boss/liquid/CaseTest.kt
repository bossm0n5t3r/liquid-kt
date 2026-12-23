package com.m0n5t3r.boss.liquid

import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CaseTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    private fun assertRenderError(
        source: String,
        line: Int,
        env: Map<String, Any?> = emptyMap(),
    ) {
        val error = assertFailsWith<LiquidRenderException> { render(source, env) }
        assertEquals(line, error.line)
    }

    @Test
    fun `case renders matching single when body and skips non matching`() {
        assertEquals("one", render("{% case x %}{% when 1 %}one{% endcase %}", mapOf("x" to 1)))
        assertEquals("", render("{% case x %}{% when 1 %}one{% endcase %}", mapOf("x" to 2)))
    }

    @Test
    fun `case renders else when no candidate matches`() {
        assertEquals(
            "other",
            render("{% case x %}{% when 1 %}one{% else %}other{% endcase %}", mapOf("x" to 2)),
        )
    }

    @Test
    fun `case with no when clauses emits nothing and does not evaluate subject`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = error("subject must not be evaluated")
            }
        assertEquals(
            "ab",
            render("a{% case drop %}ignored prelude{% endcase %}b", mapOf("drop" to drop)),
        )
        assertEquals("", render("{% case drop %}{% endcase %}", mapOf("drop" to drop)))
    }

    @Test
    fun `case compares strings numbers numeric equality booleans nil and missing variables`() {
        assertEquals(
            "A|B",
            render(
                "{% case x %}{% when 'a' %}A{% when 'b' %}B{% endcase %}|" +
                    "{% case y %}{% when 'a' %}A{% when 'b' %}B{% endcase %}",
                mapOf("x" to "a", "y" to "b"),
            ),
        )

        for ((value, expected) in
            listOf(
                1 to "match",
                1L to "match",
                BigInteger.ONE to "match",
                1.0 to "match",
                2 to "match2",
                2.0 to "match2",
                3L to "match3",
            )) {
            assertEquals(
                expected,
                render(
                    "{% case x %}{% when 1 %}match{% when 2.0 %}match2{% when 3 %}match3{% endcase %}",
                    mapOf("x" to value),
                ),
            )
        }

        assertEquals(
            "T|F|nil|nil",
            render(
                "{% case a %}{% when true %}T{% endcase %}|" +
                    "{% case b %}{% when false %}F{% endcase %}|" +
                    "{% case c %}{% when nil %}nil{% endcase %}|" +
                    "{% case missing %}{% when nil %}nil{% endcase %}",
                mapOf("a" to true, "b" to false, "c" to null),
            ),
        )
    }

    @Test
    fun `case supports empty and blank sentinels`() {
        for ((value, expected) in
            listOf(
                "" to "emptyblank",
                emptyList<Any?>() to "emptyblank",
                emptyMap<String, Any?>() to "emptyblank",
                " " to "blank",
                "\t" to "blank",
                null to "blank",
                false to "blank",
            )) {
            assertEquals(
                expected,
                render(
                    "{% case x %}{% when empty %}empty{% when blank %}blank{% endcase %}",
                    mapOf("x" to value),
                ),
            )
        }
    }

    @Test
    fun `case resolves dotted dynamic bracket range and container values`() {
        val env =
            mapOf(
                "item" to mapOf("name" to "foo"),
                "items" to listOf("a", "b", "c"),
                "index" to 1,
                "map" to mapOf("key" to 42),
                "key" to "key",
                "list" to listOf(1, 2, 3),
                "other" to listOf(1, 2, 3),
            )
        assertEquals(
            "foo|b|42|match|match",
            render(
                "{% case item.name %}{% when 'foo' %}foo{% endcase %}|" +
                    "{% case items[index] %}{% when 'b' %}b{% endcase %}|" +
                    "{% case map[key] %}{% when 42 %}42{% endcase %}|" +
                    "{% case (1..3) %}{% when (1..3) %}match{% endcase %}|" +
                    "{% case list %}{% when other %}match{% endcase %}",
                env,
            ),
        )
    }

    @Test
    fun `case supports comma or and mixed separators and quoted delimiter text`() {
        val source =
            "{% case x %}{% when 1, 2, 3 %}A{% when 4 or 5 or 6 %}B{% when 'a', 'b' or 'c' %}C{% endcase %}"
        assertEquals("A", render(source, mapOf("x" to 2)))
        assertEquals("B", render(source, mapOf("x" to 5)))
        assertEquals("C", render(source, mapOf("x" to "b")))

        assertEquals(
            "comma",
            render(
                "{% case x %}{% when 'a, b' %}comma{% when 'a or b' %}or{% endcase %}",
                mapOf("x" to "a, b"),
            ),
        )
        assertEquals(
            "or",
            render(
                "{% case x %}{% when 'a, b' %}comma{% when 'a or b' %}or{% endcase %}",
                mapOf("x" to "a or b"),
            ),
        )
        assertEquals(
            "or-string",
            render(
                "{% case x %}{% when 'or' %}or-string{% endcase %}",
                mapOf("x" to "or"),
            ),
        )
    }

    @Test
    fun `case renders every matching body without first match break`() {
        assertEquals(
            "onetwo",
            render(
                "{% case x %}{% when 1 %}one{% when 1 %}two{% when 2 %}three{% endcase %}",
                mapOf("x" to 1),
            ),
        )
        assertEquals(
            "AB",
            render(
                "{% case x %}{% when 1, 2 %}A{% when 2, 3 %}B{% endcase %}",
                mapOf("x" to 2),
            ),
        )
    }

    @Test
    fun `case re-executes duplicate candidate bodies with independent side effects`() {
        assertEquals(
            "12",
            render(
                "{% assign y = 0 %}{% case x %}{% when 1, 1 %}{% assign y = y | plus: 1 %}{{ y }}{% endcase %}",
                mapOf("x" to 1),
            ),
        )
        assertEquals(
            "xxx",
            render(
                "{% case x %}{% when 1, 1 %}{% capture c %}{{ c }}x{% endcapture %}{{ c }}{% endcase %}",
                mapOf("x" to 1),
            ),
        )
    }

    @Test
    fun `case re-evaluates subject and later candidates after assignments`() {
        assertEquals(
            "onetwo",
            render(
                "{% assign x = 1 %}{% case x %}{% when 1 %}one{% assign x = 2 %}{% when 2 %}two{% endcase %}"
            ),
        )
        assertEquals(
            "firstsecond",
            render(
                "{% assign next = 0 %}{% case 1 %}{% when 1 %}first{% assign next = 1 %}" +
                    "{% when next %}second{% endcase %}"
            ),
        )
    }

    @Test
    fun `case evaluates only selected bodies and reached candidates`() {
        assertEquals(
            "safe",
            render(
                "{% case x %}{% when 1 %}{{ 1 | divided_by: 0 }}{% when 2 %}safe{% endcase %}",
                mapOf("x" to 2),
            ),
        )

        val failing =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = error("must not evaluate")
            }
        val error =
            assertFailsWith<LiquidRenderException> {
                render(
                    "{% case x %}{% when 1 %}one{% when failing %}two{% endcase %}",
                    mapOf("x" to 1, "failing" to failing),
                )
            }
        assertEquals(1, error.line)
    }

    @Test
    fun `case prelude is parsed but never rendered and runtime errors in prelude are not executed`() {
        assertEquals(
            "aoneb",
            render(
                "a{% case x %}PRELUDE{% when 1 %}one{% endcase %}b",
                mapOf("x" to 1),
            ),
        )
        assertEquals(
            "one",
            render(
                "{% case x %}{{ 1 | divided_by: 0 }}{% when 1 %}one{% endcase %}",
                mapOf("x" to 1),
            ),
        )
    }

    @Test
    fun `case nests with if unless for and capture`() {
        assertEquals(
            "if|unless|123|one|case-one",
            render(
                "{% case x %}{% when 1 %}{% if true %}if{% endif %}{% endcase %}|" +
                    "{% case x %}{% when 1 %}{% unless false %}unless{% endunless %}{% endcase %}|" +
                    "{% case x %}{% when 1 %}{% for i in (1..3) %}{{ i }}{% endfor %}{% endcase %}|" +
                    "{% case x %}{% when 1 %}{% capture y %}one{% endcapture %}{{ y }}{% endcase %}|" +
                    "{% capture z %}{% case x %}{% when 1 %}case-one{% endcase %}{% endcapture %}{{ z }}",
                mapOf("x" to 1),
            ),
        )
        assertEquals(
            "nested|outer",
            render(
                "{% case 1 %}{% when 1 %}{% case 2 %}{% when 2 %}nested{% else %}bad{% endcase %}{% endcase %}|" +
                    "{% if true %}{% unless false %}{% case 1 %}{% when 1 %}outer{% endcase %}{% endunless %}{% endif %}"
            ),
        )
    }

    @Test
    fun `case subject and candidate Drop conversions preserve equality`() {
        val subjectDrop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = 7
            }
        val candidateDrop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = 7
            }
        assertEquals(
            "match",
            render(
                "{% case subject %}{% when candidate %}match{% endcase %}",
                mapOf("subject" to subjectDrop, "candidate" to candidateDrop),
            ),
        )
    }

    @Test
    fun `case re-evaluates assigned Drop subject before selecting the next branch`() {
        val firstDrop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = 1
            }
        val secondDrop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = 2
            }
        assertEquals(
            "firstsecond",
            render(
                "{% case subject %}{% when 1 %}first{% assign subject = second_drop %}" +
                    "{% when 2 %}second{% else %}unmatched{% endcase %}",
                mapOf("subject" to firstDrop, "second_drop" to secondDrop),
            ),
        )
    }

    @Test
    fun `case Drop conversion counts reflect per-candidate re-evaluation`() {
        var subjectCalls = 0
        val subjectDrop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? {
                    subjectCalls++
                    return 1
                }
            }
        render(
            "{% case subject %}{% when 1 %}one{% when 2 %}two{% endcase %}",
            mapOf("subject" to subjectDrop),
        )
        assertEquals(2, subjectCalls)

        var candidateCalls = 0
        val candidateDrop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? {
                    candidateCalls++
                    return 1
                }
            }
        render(
            "{% case 1 %}{% when candidate, candidate %}match{% endcase %}",
            mapOf("candidate" to candidateDrop),
        )
        assertEquals(2, candidateCalls)
    }

    @Test
    fun `case errors report source lines for subject candidate and selected body`() {
        val failing =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = error("failure")
            }
        assertRenderError(
            "text\n{% case failing %}{% when 1 %}one{% endcase %}",
            2,
            mapOf("failing" to failing),
        )
        assertRenderError(
            "{% case x %}\n{% when failing %}one{% endcase %}",
            2,
            mapOf("x" to 1, "failing" to failing),
        )
        assertRenderError(
            "{% case x %}{% when 1 %}\n{{ 1 | divided_by: 0 }}\n{% endcase %}",
            2,
            mapOf("x" to 1),
        )
        assertRenderError("{% case x %}{% else %}\n{{ 1 | divided_by: 0 }}\n{% endcase %}", 2)
    }

    @Test
    fun `case else does not reset matched flag and later when can still match`() {
        val source = "{% case x %}{% when 1 %}one{% else %}else{% when 2 %}two{% endcase %}"
        assertEquals("one", render(source, mapOf("x" to 1)))
        assertEquals("elsetwo", render(source, mapOf("x" to 2)))
        assertEquals("else", render(source, mapOf("x" to 3)))
    }

    @Test
    fun `case supports multiple else branches`() {
        assertEquals(
            "firstsecondtwo",
            render(
                "{% case x %}{% when 1 %}one{% else %}first{% else %}second{% when 2 %}two{% endcase %}",
                mapOf("x" to 2),
            ),
        )
        assertEquals(
            "firstsecond",
            render(
                "{% case x %}{% when 1 %}one{% else %}first{% else %}second{% when 2 %}two{% endcase %}",
                mapOf("x" to 3),
            ),
        )
    }
}
