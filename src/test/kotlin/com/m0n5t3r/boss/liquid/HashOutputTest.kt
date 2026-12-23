package com.m0n5t3r.boss.liquid

import java.math.BigDecimal
import java.util.IdentityHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class HashOutputTest {
    @Test
    fun `hash renders Ruby inspect format preserving insertion order`() {
        val template = LiquidTemplate.compile("{{ my_hash }}")
        val result =
            template.render(
                mapOf(
                    "my_hash" to
                        mapOf(
                            "key" to "value",
                            "nested" to listOf(1, null, mapOf("x" to false)),
                        )
                )
            )
        assertEquals("""{"key"=>"value", "nested"=>[1, nil, {"x"=>false}]}""", result)
    }

    @Test
    fun `empty hash renders as bare braces`() {
        val template = LiquidTemplate.compile("{{ hash }}")
        assertEquals("{}", template.render(mapOf("hash" to emptyMap<String, Any?>())))
    }

    @Test
    fun `nested arrays inside a hash use inspect brackets`() {
        val template = LiquidTemplate.compile("{{ hash }}")
        assertEquals(
            """{"numbers"=>[1, 2, 3], "empty"=>[]}""",
            template.render(
                mapOf(
                    "hash" to
                        mapOf(
                            "numbers" to listOf(1, 2, 3),
                            "empty" to emptyList<Any?>(),
                        )
                )
            ),
        )
    }

    @Test
    fun `top level array still concatenates and inspects nested maps`() {
        val template = LiquidTemplate.compile("{{ array }}")
        assertEquals(
            """{"a"=>1}{"b"=>2}""",
            template.render(
                mapOf(
                    "array" to
                        listOf(
                            mapOf("a" to 1),
                            mapOf("b" to 2),
                        )
                )
            ),
        )
    }

    @Test
    fun `strings inside hashes escape backslash quote newline control and interpolation sequences`() {
        val template = LiquidTemplate.compile("{{ hash }}")
        assertEquals(
            """{"q"=>"a\"b", "b"=>"a\\b", "n"=>"hel\nlo", "c"=>"\u0001\u001F", "i"=>"a\#{b}c"}""",
            template.render(
                mapOf(
                    "hash" to
                        linkedMapOf(
                            "q" to "a\"b",
                            "b" to "a\\b",
                            "n" to "hel\nlo",
                            "c" to "\u0001\u001F",
                            "i" to "a#{b}c",
                        )
                )
            ),
        )
    }

    @Test
    fun `unicode strings inside hashes are preserved without escaping`() {
        val template = LiquidTemplate.compile("{{ hash }}")
        assertEquals(
            """{"greeting"=>"세계"}""",
            template.render(mapOf("hash" to mapOf("greeting" to "세계"))),
        )
    }

    @Test
    fun `filter stringification uses inspect output before string operation`() {
        val template = LiquidTemplate.compile("{{ my_hash | upcase }}")
        assertEquals(
            """{"KEY"=>"VALUE", "ANOTHERKEY"=>"ANOTHERVALUE"}""",
            template.render(
                mapOf(
                    "my_hash" to
                        mapOf(
                            "key" to "value",
                            "anotherkey" to "anothervalue",
                        )
                )
            ),
        )
    }

    @Test
    fun `drop inside a hash falls back to quoted toLiquidString`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidString(): String = "drop-text"
            }
        val template = LiquidTemplate.compile("{{ hash }}")
        assertEquals(
            """{"drop"=>"drop-text"}""",
            template.render(mapOf("hash" to mapOf("drop" to drop))),
        )
    }

    // --- Identity active-path cycle detection ---

    @Test
    fun `self referencing map renders finite marker`() {
        val map = linkedMapOf<String, Any?>("self" to null)
        map["self"] = map
        assertEquals("""{"self"=>{...}}""", render(map))
    }

    @Test
    fun `self referencing list inside map renders finite marker`() {
        val list = mutableListOf<Any?>()
        list.add(list)
        list.add(list)
        assertEquals("""{"list"=>[[...], [...]]}""", render(mapOf("list" to list)))
    }

    @Test
    fun `self referencing array inside map renders finite marker`() {
        val array = arrayOfNulls<Any?>(2)
        array[0] = array
        array[1] = array
        assertEquals("""{"arr"=>[[...], [...]]}""", render(mapOf("arr" to array)))
    }

    @Test
    fun `nested hash self reference renders finite marker`() {
        val child = linkedMapOf<String, Any?>()
        val parent = linkedMapOf<String, Any?>("child" to child)
        child["self"] = child
        assertEquals("""{"child"=>{"self"=>{...}}}""", render(parent))
    }

    @Test
    fun `mutual maps render finite marker`() {
        val first = linkedMapOf<String, Any?>("to" to null)
        val second = linkedMapOf<String, Any?>("to" to first)
        first["to"] = second
        assertEquals("""{"to"=>{"to"=>{...}}}""", render(first))
    }

    @Test
    fun `mixed map list array cycle renders finite markers`() {
        val map = linkedMapOf<String, Any?>("a" to null)
        val list = mutableListOf<Any?>(1, map)
        val array = arrayOf<Any?>(list)
        map["a"] = array
        assertEquals("""{"a"=>[[1, {...}]]}""", render(map))
    }

    @Test
    fun `repeated self backrefs retain ancestor marker`() {
        val map = linkedMapOf<String, Any?>("a" to null, "b" to null)
        map["a"] = map
        map["b"] = map
        assertEquals("""{"a"=>{...}, "b"=>{...}}""", render(map))
    }

    @Test
    fun `shared DAG renders fully without false cycle markers`() {
        val shared = linkedMapOf<String, Any?>("x" to 1)
        val parent = linkedMapOf<String, Any?>("a" to shared, "b" to shared)
        assertEquals("""{"a"=>{"x"=>1}, "b"=>{"x"=>1}}""", render(parent))
    }

    @Test
    fun `equal but distinct children render fully without false cycle markers`() {
        val parent =
            linkedMapOf<String, Any?>(
                "a" to linkedMapOf("x" to 1),
                "b" to linkedMapOf("x" to 1),
            )
        assertEquals("""{"a"=>{"x"=>1}, "b"=>{"x"=>1}}""", render(parent))
    }

    @Test
    fun `identity key self reference renders finite marker`() {
        val map = IdentityHashMap<Any?, Any?>()
        map[map] = 1
        assertEquals("""{{...}=>1}""", render(map))
    }

    @Test
    fun `hashCode throwing container uses identity guard without invoking hashCode`() {
        val map = HashCodeThrowingMap()
        map["self"] = map
        assertEquals("""{"self"=>{...}}""", render(map))
    }

    // --- LiquidDrop priority over List-Map ---

    @Test
    fun `list drop direct output uses toLiquidString not concatenation`() {
        val drop = ListDrop(listOf(1, 2))
        assertEquals(
            "drop-text",
            LiquidTemplate.compile("{{ drop }}").render(mapOf("drop" to drop)),
        )
    }

    @Test
    fun `map drop direct output uses toLiquidString not inspect`() {
        val drop = MapDrop(mapOf("x" to 1))
        assertEquals(
            "drop-text",
            LiquidTemplate.compile("{{ drop }}").render(mapOf("drop" to drop)),
        )
    }

    @Test
    fun `list drop filter output uses toLiquidString`() {
        val drop = ListDrop(listOf(1, 2))
        assertEquals(
            "DROP-TEXT",
            LiquidTemplate.compile("{{ drop | upcase }}").render(mapOf("drop" to drop)),
        )
    }

    @Test
    fun `map drop filter output uses toLiquidString`() {
        val drop = MapDrop(mapOf("x" to 1))
        assertEquals(
            "DROP-TEXT",
            LiquidTemplate.compile("{{ drop | upcase }}").render(mapOf("drop" to drop)),
        )
    }

    @Test
    fun `list drop nested in hash quotes fallback text`() {
        val drop = ListDrop(listOf(1, 2))
        assertEquals("""{"drop"=>"drop-text"}""", render(mapOf("drop" to drop)))
    }

    @Test
    fun `map drop nested in hash quotes fallback text`() {
        val drop = MapDrop(mapOf("x" to 1))
        assertEquals("""{"drop"=>"drop-text"}""", render(mapOf("drop" to drop)))
    }

    @Test
    fun `list drop foreach iteration remains unaffected`() {
        val drop = ListDrop(listOf(1, 2, 3))
        assertEquals(
            "123",
            LiquidTemplate.compile("{% for i in drop %}{{ i }}{% endfor %}")
                .render(mapOf("drop" to drop)),
        )
    }

    @Test
    fun `map drop foreach iteration remains unaffected`() {
        val drop = MapDrop(linkedMapOf("a" to 1, "b" to 2))
        assertEquals(
            """a1b2""",
            LiquidTemplate.compile("{% for kv in drop %}{{ kv[0] }}{{ kv[1] }}{% endfor %}")
                .render(mapOf("drop" to drop)),
        )
    }

    @Test
    fun `value converting drop renders converted value`() {
        val drop = ConvertingListDrop(listOf(1, 2))
        assertEquals("12", LiquidTemplate.compile("{{ drop }}").render(mapOf("drop" to drop)))
    }

    @Test
    fun `value converting drop nested in hash inspects converted value`() {
        val drop = ConvertingListDrop(listOf(1, 2))
        assertEquals("""{"drop"=>[1, 2]}""", render(mapOf("drop" to drop)))
    }

    @Test
    fun `nested Drop failure preserves line and cause and permits a clean subsequent render`() {
        val failure = IllegalStateException("nested Drop failed")
        val drop =
            object : LiquidDrop {
                override fun toLiquidString(): String = throw failure
            }
        val hash = linkedMapOf<String, Any?>("self" to null, "drop" to drop)
        hash["self"] = hash
        val template = LiquidTemplate.compile("first\n{{ hash }}")
        val error =
            assertFailsWith<LiquidRenderException> { template.render(mapOf("hash" to hash)) }
        assertEquals(2, error.line)
        assertSame(failure, error.cause)
        hash["drop"] = "ok"
        assertEquals(
            "first\n{\"self\"=>{...}, \"drop\"=>\"ok\"}",
            template.render(mapOf("hash" to hash)),
        )
    }

    // --- BigDecimal host policy ---

    @Test
    fun `host BigDecimal formatting is preserved direct and nested`() {
        val template = LiquidTemplate.compile("{{ value }} / {{ hash }}")
        assertEquals(
            """123.0 / {"integral"=>123.0, "fraction"=>3.141592653589793238462643383279, "tiny"=>0.0000001}""",
            template.render(
                mapOf(
                    "value" to BigDecimal("123"),
                    "hash" to
                        linkedMapOf(
                            "integral" to BigDecimal("123"),
                            "fraction" to BigDecimal("3.14159265358979323846264338327900"),
                            "tiny" to BigDecimal("0.0000001"),
                        ),
                )
            ),
        )
    }

    // --- Unicode edge classes ---

    @Test
    fun `c1 controls line and paragraph separators are escaped in inspect`() {
        assertEquals(
            """{"c1"=>"\u0080\u009F", "sep"=>"\u2028\u2029"}""",
            render(
                mapOf(
                    "c1" to "\u0080\u009F",
                    "sep" to "\u2028\u2029",
                )
            ),
        )
    }

    @Test
    fun `unassigned and noncharacter code points are escaped in inspect`() {
        assertEquals(
            """{"unassigned"=>"\u0378", "bmp"=>"\uFFFF", "sup1"=>"\u{1FFFE}", "sup2"=>"\u{10FFFF}"}""",
            render(
                linkedMapOf(
                    "unassigned" to "\u0378",
                    "bmp" to "\uFFFF",
                    "sup1" to "\uD83F\uDFFE",
                    "sup2" to "\uDBFF\uDFFF",
                )
            ),
        )
    }

    @Test
    fun `assigned emoji korean format chars and private use are preserved in inspect`() {
        assertEquals(
            "{\"emoji\"=>\"🫠🫨🫩\", \"korean\"=>\"세계\", \"format\"=>\"\u200B\uFEFF\", \"private\"=>\"\uE000\uDB80\uDC00\"}",
            render(
                linkedMapOf(
                    "emoji" to "\uD83E\uDEE0\uD83E\uDEE8\uD83E\uDEE9",
                    "korean" to "세계",
                    "format" to "\u200B\uFEFF",
                    "private" to "\uE000\uDB80\uDC00",
                )
            ),
        )
    }

    @Test
    fun `unicode inside nested arrays is escaped correctly`() {
        assertEquals(
            """{"nested"=>["\u0378", "🫠"]}""",
            render(mapOf("nested" to listOf("\u0378", "\uD83E\uDEE0"))),
        )
    }

    @Test
    fun `Unicode inspect escapes keys and supplementary unassigned values`() {
        val key = "\u0085\u2028\uD83F\uDFFE"
        val assignedSymbol = "\uD833\uDC00"
        assertEquals(
            """{"\u0085\u2028\u{1FFFE}"=>["\u{1FFFD}", "$assignedSymbol"]}""",
            render(mapOf(key to listOf("\uD83F\uDFFD", assignedSymbol))),
        )
    }

    @Test
    fun `Drop converted to a map uses container output directly and when nested`() {
        val drop =
            object : LiquidDrop {
                override fun toLiquidValue(): Any? = mapOf("x" to 1)

                override fun toLiquidString(): String = "not the converted value"
            }
        assertEquals(
            """{"x"=>1}|{"drop"=>{"x"=>1}}""",
            LiquidTemplate.compile("{{ drop }}|{{ hash }}")
                .render(mapOf("drop" to drop, "hash" to mapOf("drop" to drop))),
        )
    }

    @Test
    fun `lone high and low surrogates are escaped in Hash values`() {
        assertEquals(
            """{"value"=>"\uD800"}""",
            render(mapOf("value" to "\uD800")),
        )
        assertEquals(
            """{"value"=>"\uDC00"}""",
            render(mapOf("value" to "\uDC00")),
        )
    }

    @Test
    fun `surrogate escaping preserves pairs and neighboring text in keys and nested arrays`() {
        assertEquals(
            """{"\uD800k\uDC00"=>["a\uD800b", "😀", "\uDC00\uD800"]}""",
            render(mapOf("\uD800k\uDC00" to listOf("a\uD800b", "\uD83D\uDE00", "\uDC00\uD800"))),
        )
    }

    @Test
    fun `Unicode17 assigned endpoint stays literal while its unassigned neighbor escapes`() {
        val assigned = String(Character.toChars(0x1FAEA))
        val unassigned = String(Character.toChars(0x1FAEB))
        assertEquals(
            """{"assigned"=>"$assigned", "unassigned"=>"\u{1FAEB}"}""",
            render(linkedMapOf("assigned" to assigned, "unassigned" to unassigned)),
        )
    }

    @Test
    fun `custom Map text is not used for direct filter or nested container output`() {
        val custom =
            object : LinkedHashMap<String, Any?>() {
                    override fun toString(): String =
                        error("Map output must not invoke custom toString")
                }
                .apply { put("x", 1) }
        assertEquals(
            """{"x"=>1}|{"X"=>1}|{"map"=>{"x"=>1}}""",
            LiquidTemplate.compile("{{ value }}|{{ value | upcase }}|{{ nested }}")
                .render(mapOf("value" to custom, "nested" to mapOf("map" to custom))),
        )
    }

    private fun render(value: Any?): String {
        val template = LiquidTemplate.compile("{{ value }}")
        return template.render(mapOf("value" to value))
    }

    private class HashCodeThrowingMap : HashMap<String, Any?>() {
        override fun hashCode(): Int = throw RuntimeException("hashCode invoked")
    }

    private class ListDrop(private val items: List<Int>) : LiquidDrop, List<Int> by items {
        override fun toLiquidString(): String = "drop-text"

        override fun toLiquid(): Any? = this

        override fun toLiquidValue(): Any? = this
    }

    private class MapDrop(private val map: Map<Any?, Any?>) : LiquidDrop, Map<Any?, Any?> by map {
        override fun get(key: Any?): Any? = map[key]

        override fun toLiquidString(): String = "drop-text"

        override fun toLiquid(): Any? = this

        override fun toLiquidValue(): Any? = this
    }

    private class ConvertingListDrop(private val items: List<Int>) : LiquidDrop {
        override fun toLiquidString(): String = "drop-text"

        override fun toLiquid(): Any? = this

        override fun toLiquidValue(): Any? = items
    }
}
