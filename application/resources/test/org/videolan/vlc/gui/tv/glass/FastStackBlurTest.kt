package org.videolan.vlc.gui.tv.glass

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.random.Random

class FastStackBlurTest {
    @Test
    fun preservesConstantArgbIncludingNarrowImagesAndMaximumRadius() {
        val argb = 0xC8FA9F03.toInt()
        for ((w, h) in listOf(1 to 7, 7 to 1, 128 to 72)) {
            val input = IntArray(w * h) { argb }
            assertSame(input, FastStackBlur.blur(input, w, h, 63))
            assertArrayEquals(IntArray(w * h) { argb }, input)
        }
    }

    @Test
    fun matchesThreeSeparablePassesWithClampedEdgesOnEveryChannel() {
        val random = Random(17)
        for ((w, h) in listOf(4 to 11, 17 to 3, 1 to 9, 19 to 1)) {
            for (radius in listOf(1, 3, 12, 63)) {
                val input = IntArray(w * h) { random.nextInt() }
                assertArrayEquals(reference(input, w, h, radius), FastStackBlur.blur(input.copyOf(), w, h, radius))
            }
        }
    }

    @Test
    fun zeroRadiusHasNoEffect() {
        val pixel = 0x99FA3504.toInt()
        assertEquals(pixel, FastStackBlur.blur(intArrayOf(pixel), 1, 1, 0).single())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInputWiderThanArtworkBudget() {
        FastStackBlur.blur(IntArray(129), 129, 1, 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInconsistentGeometry() {
        FastStackBlur.blur(IntArray(4), 2, 3, 1)
    }

    private fun reference(pixels: IntArray, w: Int, h: Int, r: Int): IntArray {
        var current = pixels
        repeat(6) { pass ->
            val horizontal = pass % 2 == 0
            current = IntArray(pixels.size) { i ->
                val x = i % w
                val y = i / w
                var result = 0
                for (shift in listOf(0, 8, 16, 24)) {
                    var sum = 0
                    for (offset in -r..r) {
                        val sx = if (horizontal) (x + offset).coerceIn(0, w - 1) else x
                        val sy = if (horizontal) y else (y + offset).coerceIn(0, h - 1)
                        sum += current[sy * w + sx] ushr shift and 255
                    }
                    result = result or ((sum / (r * 2 + 1)) shl shift)
                }
                result
            }
        }
        return current
    }
}
