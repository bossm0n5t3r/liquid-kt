package com.m0n5t3r.boss.liquid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// Expected values were rendered with the reference Ruby Liquid 5.14.
class CollectionFilterTest {
    private fun render(source: String, env: Map<String, Any?> = emptyMap()): String =
        LiquidTemplate.compile(source).render(env)

    @Test
    fun `size reports Ruby sizes`() {
        assertEquals(
            "5|2|1|8|0|0|0|4",
            render(
                "{{ \"héllo\" | size }}|{{ list | size }}|{{ map | size }}|{{ 42 | size }}|" +
                    "{{ 1.5 | size }}|{{ nil | size }}|{{ true | size }}|{{ (1..4) | size }}",
                mapOf("list" to listOf(1, 2), "map" to mapOf("a" to 1)),
            ),
        )
    }

    @Test
    fun `join flattens arrays and wraps other values`() {
        assertEquals(
            "1  a|1, , a|1-2-3|abc|{\"a\"=>1}",
            render(
                "{{ list | join }}|{{ list | join: \", \" }}|{{ nested | join: \"-\" }}|" +
                    "{{ \"abc\" | join: \"-\" }}|{{ map | join: \",\" }}",
                mapOf(
                    "list" to listOf(1, null, "a"),
                    "nested" to listOf(1, listOf(2, listOf(3))),
                    "map" to mapOf("a" to 1),
                ),
            ),
        )
    }

    @Test
    fun `join rejects recursive host arrays and lists`() {
        val array = arrayOfNulls<Any>(1)
        array[0] = array
        val list = mutableListOf<Any>()
        list.add(list)
        for (value in listOf(array, list)) {
            val failure =
                assertFailsWith<LiquidRenderException> {
                    render("{{ value | join }}", mapOf("value" to value))
                }
            assertEquals("tried to flatten recursive array", failure.message)
        }
    }

    @Test
    fun `join handles deeply nested and shared host arrays`() {
        val shared = arrayOf("a")
        val nested = (1..10_000).fold(arrayOf(shared, shared) as Any) { child, _ -> arrayOf(child) }
        assertEquals("a-a", render("{{ value | join: '-' }}", mapOf("value" to nested)))
    }

    @Test
    fun `first and last read strings, arrays, hashes and ranges`() {
        assertEquals(
            "1|3|h|o||a1|||7",
            render(
                "{{ list | first }}|{{ list | last }}|{{ \"héllo\" | first }}|{{ \"hello\" | last }}|" +
                    "{{ \"\" | first }}|{{ map | first }}|{{ map | last }}|{{ 5 | first }}|" +
                    "{{ (2..7) | last }}",
                mapOf("list" to listOf(1, 2, 3), "map" to linkedMapOf("a" to 1, "b" to 2)),
            ),
        )
    }

    @Test
    fun `reverse and compact keep or drop nils`() {
        assertEquals(
            "2,,1|1,2|abc|a,c",
            render(
                "{{ list | reverse | join: \",\" }}|{{ list | compact | join: \",\" }}|" +
                    "{{ \"abc\" | reverse }}|{{ items | compact: \"x\" | map: \"n\" | join: \",\" }}",
                mapOf(
                    "list" to listOf(1, null, 2),
                    "items" to
                        listOf(
                            mapOf("x" to 1, "n" to "a"),
                            mapOf("n" to "b"),
                            mapOf("x" to false, "n" to "c"),
                        ),
                ),
            ),
        )
    }

    @Test
    fun `uniq distinguishes integers from floats and strings`() {
        assertEquals(
            "1,1.0,1,,a|a,c",
            render(
                "{{ list | uniq | join: \",\" }}|{{ items | uniq: \"k\" | map: \"n\" | join: \",\" }}",
                mapOf(
                    "list" to listOf(1, 1.0, "1", 1L, null, null, "a", "a"),
                    "items" to
                        listOf(
                            mapOf("k" to 1, "n" to "a"),
                            mapOf("k" to 1, "n" to "b"),
                            mapOf("k" to 2, "n" to "c"),
                        ),
                ),
            ),
        )
    }

    @Test
    fun `concat appends an array without flattening it`() {
        assertEquals(
            "1,2,3,4|x,3,4|4",
            render(
                "{{ a | concat: b | join: \",\" }}|{{ \"x\" | concat: b | join: \",\" }}|" +
                    "{{ nested | concat: b | size }}",
                mapOf(
                    "a" to listOf(1, 2),
                    "b" to listOf(3, listOf(4)),
                    "nested" to listOf(listOf(1), listOf(2)),
                ),
            ),
        )
    }

    @Test
    fun `sort orders values with nil last`() {
        val items =
            listOf(
                mapOf("id" to "x", "n" to 2, "s" to "b"),
                mapOf("id" to "y", "s" to "A"),
                mapOf("id" to "z", "n" to 1, "s" to "c"),
            )
        assertEquals(
            "-1,1.5,2,3|B,C,a,b|a,b,B,C|1,2,|z,x,y|y,x,z",
            render(
                "{{ list | sort | join: \",\" }}|{{ words | sort | join: \",\" }}|" +
                    "{{ words | sort_natural | join: \",\" }}|{{ withnil | sort | join: \",\" }}|" +
                    "{{ items | sort: \"n\" | map: \"id\" | join: \",\" }}|" +
                    "{{ items | sort_natural: \"s\" | map: \"id\" | join: \",\" }}",
                mapOf(
                    "list" to listOf(3, 1.5, 2, -1),
                    "words" to listOf("b", "B", "a", "C"),
                    "withnil" to listOf(2, null, 1),
                    "items" to items,
                ),
            ),
        )
    }

    @Test
    fun `map reads properties and substrings`() {
        assertEquals(
            "x,y|2|a,|1",
            render(
                "{{ items | map: \"name\" | join: \",\" }}|{{ items | map: \"missing\" | size }}|" +
                    "{{ words | map: \"a\" | join: \",\" }}|{{ map | map: \"a\" | join: \",\" }}",
                mapOf(
                    "items" to listOf(mapOf("name" to "x"), mapOf("name" to "y")),
                    "words" to listOf("abc", "xyz"),
                    "map" to mapOf("a" to 1),
                ),
            ),
        )
    }

    @Test
    fun `map reads drop properties`() {
        val drop =
            object : LiquidDrop {
                override fun get(key: Any?): Any? = if (key == "name") "drop" else null
            }
        assertEquals(
            "drop",
            render("{{ list | map: \"name\" | join }}", mapOf("list" to listOf(drop))),
        )
    }

    @Test
    fun `where selects truthy or equal properties`() {
        assertEquals(
            "1|2,3|1,3|0",
            render(
                "{{ items | where: \"ok\" | map: \"id\" | join: \",\" }}|" +
                    "{{ items | where: \"kind\", \"b\" | map: \"id\" | join: \",\" }}|" +
                    "{{ items | where: \"n\", 1 | map: \"id\" | join: \",\" }}|" +
                    "{{ empty_list | where: \"x\" | size }}",
                mapOf(
                    "items" to
                        listOf(
                            mapOf("id" to 1, "ok" to true, "kind" to "a", "n" to 1.0),
                            mapOf("id" to 2, "ok" to false, "kind" to "b", "n" to "1"),
                            mapOf("id" to 3, "kind" to "b", "n" to 1),
                        ),
                    "empty_list" to emptyList<Any?>(),
                ),
            ),
        )
    }

    @Test
    fun `default replaces falsy and empty values`() {
        assertEquals(
            "d|d|d|d|0|false|d|x|",
            render(
                "{{ nil | default: \"d\" }}|{{ false | default: \"d\" }}|{{ \"\" | default: \"d\" }}|" +
                    "{{ list | default: \"d\" }}|{{ 0 | default: \"d\" }}|" +
                    "{{ false | default: \"d\", allow_false: true }}|" +
                    "{{ nil | default: \"d\", allow_false: true }}|{{ \"x\" | default }}|" +
                    "{{ nil | default }}",
                mapOf("list" to emptyList<Any?>()),
            ),
        )
    }

    @Test
    fun `sum adds Ruby numbers and properties`() {
        assertEquals(
            "6|17.0|3|0|5|2.5|0.3",
            render(
                "{{ ints | sum }}|{{ nums | sum }}|{{ items | sum: \"p\" }}|{{ empty | sum }}|" +
                    "{{ 5 | sum }}|{{ \"2.5\" | sum }}|{{ floats | sum }}",
                mapOf(
                    "ints" to listOf(1, 2, 3),
                    "nums" to listOf(1, 2.5, "3", "1.5", null, true, listOf(4, listOf(5))),
                    "items" to listOf(mapOf("p" to 1), mapOf("p" to "2"), mapOf("q" to 3), "p"),
                    "floats" to listOf(0.1, 0.2),
                ),
            ),
        )
        assertEquals(
            "0|6",
            render(
                "{{ words | sum: \"a\" }}|{{ ints | sum: nil }}",
                mapOf("words" to listOf("ab", "cd"), "ints" to listOf(1, 2, 3)),
            ),
        )
    }

    @Test
    fun `sum rejects properties of integers`() {
        assertEquals(
            "cannot select the property 'p'",
            assertFailsWith<LiquidRenderException> {
                    render("{{ nest | sum: \"p\" }}", mapOf("nest" to listOf(listOf(1, 2))))
                }
                .message,
        )
    }

    private val products =
        mapOf(
            "p" to
                listOf(
                    mapOf("n" to "a", "ok" to true, "v" to 1),
                    mapOf("n" to "b", "ok" to false, "v" to 2),
                    mapOf("n" to "c", "ok" to null, "v" to 2),
                ),
            "mixed" to listOf(mapOf("ok" to true), null),
            "tail" to listOf(null, mapOf("ok" to true)),
            "nums" to listOf(mapOf("ok" to true), 5),
            "h" to mapOf("ok" to true, "n" to "h"),
            "e" to emptyList<Any?>(),
        )

    @Test
    fun `reject drops matching items`() {
        assertEquals(
            "b c|a|b c",
            render(
                "{{ p | reject: 'ok' | map: 'n' | join }}|" +
                    "{{ p | reject: 'v', 2 | map: 'n' | join }}|" +
                    "{{ p | reject: 'ok', nil | map: 'n' | join }}",
                products,
            ),
        )
    }

    @Test
    fun `has stops at the first match`() {
        assertEquals(
            "true|false|true|false|[true]|[]|false|true",
            render(
                "{{ p | has: 'ok' }}|{{ p | has: 'v', 3 }}|{{ p | has: 'ok', false }}|" +
                    "{{ e | has: 'x' }}|[{{ mixed | has: 'ok' }}]|[{{ tail | has: 'ok' }}]|" +
                    "{{ p | has: 1 }}|{{ nums | has: 'ok' }}",
                products,
            ),
        )
    }

    @Test
    fun `find and find_index return the first match`() {
        assertEquals(
            "b|[]|true|[]|h",
            render(
                "{{ p | find: 'v', 2 | map: 'n' }}|[{{ p | find: 'v', 9 }}]|" +
                    "{{ mixed | find: 'ok' | map: 'ok' }}|[{{ tail | find: 'ok' }}]|" +
                    "{{ h | find: 'ok' | map: 'n' }}",
                products,
            ),
        )
        assertEquals(
            "1|[]|0|0",
            render(
                "{{ p | find_index: 'v', 2 }}|[{{ p | find_index: 'v', 9 }}]|" +
                    "{{ p | find_index: 'ok' }}|{{ h | find_index: 'ok' }}",
                products,
            ),
        )
    }

    @Test
    fun `reject cannot select a property of a number`() {
        assertEquals(
            "cannot select the property 'ok'",
            kotlin
                .runCatching { render("{{ nums | reject: 'ok' }}", products) }
                .exceptionOrNull()
                ?.message,
        )
    }
}
