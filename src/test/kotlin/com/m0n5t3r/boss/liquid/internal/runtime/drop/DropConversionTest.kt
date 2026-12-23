package com.m0n5t3r.boss.liquid.internal.runtime.drop

import com.m0n5t3r.boss.liquid.LiquidDrop
import com.m0n5t3r.boss.liquid.LiquidRenderException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class DropConversionTest {
    @Test
    fun `lookup follows conversions without materializing the terminal Drop`() {
        val terminal =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = error("Lookup must not materialize the Drop")
            }
        val source =
            object : LiquidDrop {
                override fun toLiquid(): Any = terminal

                override fun toLiquidValue(): Any =
                    error("Converted source must not be materialized")
            }

        assertSame(terminal, convertDrop(source, line = 7, materialize = false))
    }

    @Test
    fun `materialization follows both conversion methods until a false value`() {
        val terminal =
            object : LiquidDrop {
                override fun toLiquid(): Any = false

                override fun toLiquidValue(): Any =
                    error("A terminal conversion must take precedence")
            }
        val intermediate =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = terminal
            }
        val source =
            object : LiquidDrop {
                override fun toLiquid(): Any = intermediate

                override fun toLiquidValue(): Any =
                    error("Converted source must not be materialized")
            }

        assertEquals(false, liquidValue(source, line = 7))
    }

    @Test
    fun `nil conversion takes precedence over value materialization`() {
        val source =
            object : LiquidDrop {
                override fun toLiquid(): Any? = null

                override fun toLiquidValue(): Any =
                    error("Nil conversion must not fall back to materialization")
            }

        assertNull(liquidValue(source, line = 7))
    }

    @Test
    fun `a self preserving terminal Drop is a stable value rather than a cycle`() {
        val terminal =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = this
            }
        val source =
            object : LiquidDrop {
                override fun toLiquid(): Any = terminal
            }

        assertSame(terminal, liquidValue(source, line = 7))
    }

    @Test
    fun `distinct value equal Drops are not treated as a cycle`() {
        class EqualDrop(private val next: Any?) : LiquidDrop {
            override fun toLiquid(): Any? = next

            override fun equals(other: Any?): Boolean = other is EqualDrop

            override fun hashCode(): Int = 0
        }
        val terminal = EqualDrop("resolved")
        val source = EqualDrop(terminal)

        assertEquals("resolved", liquidValue(source, line = 7))
    }

    @Test
    fun `materialization rejects a cycle inside the chain rather than only back to its root`() {
        lateinit var first: LiquidDrop
        val second =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = first
            }
        first =
            object : LiquidDrop {
                override fun toLiquid(): Any = second
            }
        val root =
            object : LiquidDrop {
                override fun toLiquid(): Any = first
            }

        assertSame(second, convertDrop(root, line = 17, materialize = false))
        val error = assertFailsWith<LiquidRenderException> { liquidValue(root, line = 17) }
        assertEquals(17, error.line)
    }

    @Test
    fun `conversion failure receives the consumer line and preserves its cause`() {
        val failure = IllegalStateException("Cannot load value")
        val source =
            object : LiquidDrop {
                override fun toLiquid(): Any = throw failure
            }

        val error =
            assertFailsWith<LiquidRenderException> {
                convertDrop(source, line = 23, materialize = false)
            }
        assertEquals(23, error.line)
        assertSame(failure, error.cause)
    }

    @Test
    fun `materialization preserves an already located render failure`() {
        val failure = LiquidRenderException("Nested conversion failed", 4)
        val source =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = throw failure
            }

        val error = assertFailsWith<LiquidRenderException> { liquidValue(source, line = 23) }
        assertSame(failure, error)
    }

    @Test
    fun `materialization supplies a consumer line for an unlocated render failure`() {
        val failure = LiquidRenderException("Conversion failed without a location", 0)
        val source =
            object : LiquidDrop {
                override fun toLiquidValue(): Any = throw failure
            }

        val error = assertFailsWith<LiquidRenderException> { liquidValue(source, line = 23) }
        assertEquals(23, error.line)
        assertSame(failure, error.cause)
    }
}
