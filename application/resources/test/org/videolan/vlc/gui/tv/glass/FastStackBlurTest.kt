package org.videolan.vlc.gui.tv.glass

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.gui.tv.infuse.TvThemePalette
import kotlin.random.Random

class FastStackBlurTest {
    @Test
    fun posterEdgesSoftenButTheTwoCardsRemainDistinctUnderEachDialogVeil() {
        val (width, height) = requireNotNull(TvGlassPalette.dialogCaptureSize(false, false, 1920, 1080))
        val middle = width / 2
        val image = IntArray(width * height) { if (it % width < middle) 0xFF133287.toInt() else 0xFFEB7331.toInt() }
        FastStackBlur.blurDialog(image, width, height, TvGlassPalette.DIALOG_BLUR_RADIUS)
        for (palette in listOf(TvThemePalette.LIGHT, TvThemePalette.DARK)) {
            val veil = palette.dialogScrim
            val alpha = veil ushr 24
            fun redAt(x: Int): Int {
                val red = image[width * (height / 2) + x] ushr 16 and 255
                return (red * (255 - alpha) + (veil ushr 16 and 255) * alpha) / 255
            }
            val left = redAt(middle - 20)
            val right = redAt(middle + 20)
            assertTrue(right - left > 130)
            assertTrue(redAt(middle - 1) in (left + 1) until redAt(middle))
            assertTrue(redAt(middle) < right)
        }
    }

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
    fun dialogStackMatchesTheTriangularKernelWithClampedEdges() {
        val random = Random(23)
        for ((w, h) in listOf(1 to 5, 6 to 1, 21 to 17, 240 to 135)) {
            for (radius in listOf(1, 3, 15)) {
                val input = IntArray(w * h) { random.nextInt() }
                var expected = input
                repeat(2) { axis ->
                    expected = IntArray(input.size) { i ->
                        var color = 0
                        for (shift in 0..24 step 8) {
                            var channel = 0
                            for (offset in -radius..radius) {
                                val x = (i % w + if (axis == 0) offset else 0).coerceIn(0, w - 1)
                                val y = (i / w + if (axis == 1) offset else 0).coerceIn(0, h - 1)
                                channel += (expected[y * w + x] ushr shift and 255) *
                                    (radius + 1 - kotlin.math.abs(offset))
                            }
                            color = color or ((channel / ((radius + 1) * (radius + 1))) shl shift)
                        }
                        color
                    }
                }
                assertArrayEquals(expected, FastStackBlur.blurDialog(input, w, h, radius))
            }
        }
        val white = IntArray(240 * 135) { -1 }
        assertArrayEquals(white, FastStackBlur.blurDialog(white.copyOf(), 240, 135, 15))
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
