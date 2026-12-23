package com.m0n5t3r.boss.liquid.internal.runtime.drop

import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals

class ForLoopDropTest {
    private fun metadata(loop: ForLoopDrop): String =
        listOf("index", "index0", "rindex", "rindex0", "first", "last", "length").joinToString(
            "|"
        ) {
            loop[it].toString()
        }

    @Test
    fun `integer loop metadata transitions from first to last item`() {
        val loop = ForLoopDrop("x-items", 3, null)
        assertEquals("1|0|3|2|true|false|3", metadata(loop))
        loop.advance()
        assertEquals("2|1|2|1|false|false|3", metadata(loop))
        loop.advance()
        assertEquals("3|2|1|0|false|true|3", metadata(loop))
    }

    @Test
    fun `single item BigInteger length retains first and last metadata`() {
        assertEquals("1|0|1|0|true|true|1", metadata(ForLoopDrop("x-items", BigInteger.ONE, null)))
    }

    @Test
    fun `reverse indices stay exact across integer length boundary`() {
        val intLoop = ForLoopDrop("x-items", Int.MAX_VALUE, null)
        val maxIntLoop = ForLoopDrop("x-items", BigInteger("2147483647"), null)
        val largeLoop = ForLoopDrop("x-items", BigInteger("2147483648"), null)
        val hugeLoop = ForLoopDrop("x-items", BigInteger("1000000000000000000000000"), null)

        assertEquals("1|0|2147483647|2147483646|true|false|2147483647", metadata(intLoop))
        assertEquals("1|0|2147483647|2147483646|true|false|2147483647", metadata(maxIntLoop))
        assertEquals("1|0|2147483648|2147483647|true|false|2147483648", metadata(largeLoop))
        assertEquals(
            "1|0|1000000000000000000000000|999999999999999999999999|true|false|1000000000000000000000000",
            metadata(hugeLoop),
        )

        for (loop in listOf(intLoop, maxIntLoop, largeLoop, hugeLoop)) {
            loop.advance()
            loop.advance()
        }

        assertEquals("3|2|2147483645|2147483644|false|false|2147483647", metadata(intLoop))
        assertEquals("3|2|2147483645|2147483644|false|false|2147483647", metadata(maxIntLoop))
        assertEquals("3|2|2147483646|2147483645|false|false|2147483648", metadata(largeLoop))
        assertEquals(
            "3|2|999999999999999999999998|999999999999999999999997|false|false|1000000000000000000000000",
            metadata(hugeLoop),
        )
    }
}
