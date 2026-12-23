package com.m0n5t3r.boss.liquid

import java.math.BigDecimal
import java.util.IdentityHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CycleGroupTest {
    private val source = "{% cycle g1: 'a', 'b' %}{% cycle g2: 'c', 'd' %}"

    private fun renderGroups(first: Any?, second: Any?): String =
        LiquidTemplate.compile(source).render(mapOf("g1" to first, "g2" to second))

    private fun assertCircularGroup(group: Any?) {
        val error =
            assertFailsWith<LiquidRenderException> {
                LiquidTemplate.compile("before\n{% cycle g: 'a', 'b' %}")
                    .render(mapOf("g" to group))
            }
        assertEquals(2, error.line)
    }

    @Test
    fun `named cycle groups with equal arrays share their index`() {
        assertEquals("ad", renderGroups(arrayOf("same"), arrayOf("same")))
    }

    @Test
    fun `arrays and lists share structural groups including nested numeric keys`() {
        val first =
            arrayOf<Any?>(
                linkedMapOf<Any?, Any?>(
                    arrayOf<Any?>("key", 1) to arrayOf<Any?>(2L, BigDecimal("3.00"))
                ),
                arrayOf(false, null),
            )
        val second =
            listOf(
                linkedMapOf<Any?, Any?>(listOf("key", 1L) to listOf(2, BigDecimal("3.0"))),
                listOf(false, null),
            )
        assertEquals("ad", renderGroups(first, second))
    }

    @Test
    fun `map group equality ignores entry order but preserves content`() {
        assertEquals(
            "ad",
            renderGroups(
                linkedMapOf("a" to arrayOf(1), "b" to listOf(2)),
                linkedMapOf("b" to arrayOf(2L), "a" to listOf(1L)),
            ),
        )
        assertEquals("ac", renderGroups(mapOf("a" to arrayOf(1)), mapOf("a" to arrayOf(2))))
    }

    @Test
    fun `structural groups distinguish sequence order collection type and numeric category`() {
        assertEquals("ac", renderGroups(arrayOf("a", "b"), listOf("b", "a")))
        assertEquals("ac", renderGroups(listOf(1), listOf(BigDecimal("1.0"))))
        assertEquals("ac", renderGroups(mapOf("a" to 1), listOf(listOf("a", 1))))
    }

    @Test
    fun `self referencing list group raises a render error`() {
        val group = mutableListOf<Any?>()
        group.add(group)
        assertCircularGroup(group)
    }

    @Test
    fun `self referencing array group raises a render error`() {
        val group = arrayOfNulls<Any?>(1)
        group[0] = group
        assertCircularGroup(group)
    }

    @Test
    fun `map value and map key cycles raise render errors`() {
        val values = mutableMapOf<String, Any?>()
        values["self"] = values
        assertCircularGroup(values)
        val keys = IdentityHashMap<Any?, Any?>()
        keys[keys] = "self"
        assertCircularGroup(keys)
    }

    @Test
    fun `cycles through mixed collection types raise render errors`() {
        val list = mutableListOf<Any?>()
        val array = arrayOfNulls<Any?>(1)
        val map = mutableMapOf<String, Any?>("items" to list)
        list.add(array)
        array[0] = map
        assertCircularGroup(list)
    }

    @Test
    fun `shared acyclic descendants are not mistaken for a cycle`() {
        val shared = arrayOf("leaf")
        val first = listOf(shared, mapOf("again" to shared))
        val second = arrayOf(listOf("leaf"), mapOf("again" to arrayOf("leaf")))
        assertEquals("ad", renderGroups(first, second))
    }

    @Test
    fun `stored group keys remain stable after source collection mutation`() {
        val group = mutableListOf<Any?>(arrayOf("original"))
        var calls = 0
        val mutate =
            object : LiquidDrop {
                override fun toLiquidString(): String {
                    group[0] = arrayOf(if (calls++ == 0) "changed" else "original")
                    return ""
                }
            }
        val template =
            LiquidTemplate.compile(
                "{% cycle g: 'a', 'b' %}{{ mutate }}|" +
                    "{% cycle g: 'c', 'd' %}{{ mutate }}|{% cycle g: 'a', 'b' %}"
            )
        assertEquals("a|c|b", template.render(mapOf("g" to group, "mutate" to mutate)))
    }

    @Test
    fun `unexecuted cycle does not inspect its circular group`() {
        val group = mutableListOf<Any?>()
        group.add(group)
        assertEquals(
            "ok",
            LiquidTemplate.compile("{% if false %}{% cycle g: 'a', 'b' %}{% endif %}ok")
                .render(mapOf("g" to group)),
        )
    }

    @Test
    fun `render remains reusable after a circular group error`() {
        val group = mutableListOf<Any?>()
        group.add(group)
        val template = LiquidTemplate.compile(source)
        assertFailsWith<LiquidRenderException> { template.render(mapOf("g1" to group)) }
        assertEquals("ad", template.render(mapOf("g1" to arrayOf("same"), "g2" to listOf("same"))))
    }
}
