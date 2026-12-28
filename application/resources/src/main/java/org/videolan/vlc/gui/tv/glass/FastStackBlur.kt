package org.videolan.vlc.gui.tv.glass

/**
 * Three box passes approximate a Gaussian. Call on a worker with a downsampled ARGB image.
 * Each pass transposes its output, so both axes use the same contiguous row traversal.
 */
object FastStackBlur {
    const val MAX_WIDTH = 128
    private const val MAX_RADIUS = 63

    fun blur(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
        require(width in 1..MAX_WIDTH && height > 0 && pixels.size % width == 0 && pixels.size / width == height)
        require(radius in 0..MAX_RADIUS)
        if (radius == 0 || pixels.size == 1) return pixels
        val scratch = IntArray(pixels.size)
        repeat(3) {
            pass(pixels, scratch, width, height, radius)
            pass(scratch, pixels, height, width, radius)
        }
        return pixels
    }

    // A window has at most 127 pixels. Each channel fits independently in 16 bits.
    private fun expand(argb: Int): Long =
        (argb and 0xFF).toLong() or
            ((argb and 0xFF00).toLong() shl 8) or
            ((argb and 0xFF0000).toLong() shl 16) or
            ((argb.toLong() and 0xFF000000L) shl 24)

    private fun pass(input: IntArray, output: IntArray, width: Int, height: Int, radius: Int) {
        val window = radius * 2 + 1
        val last = width - 1
        for (y in 0 until height) {
            val row = y * width
            var sum = expand(input[row]) * (radius + 1)
            for (x in 1..radius) sum += expand(input[row + minOf(x, last)])
            var dest = y
            for (x in 0 until width) {
                val a = (sum ushr 48).toInt() / window
                val r = ((sum ushr 32).toInt() and 0xFFFF) / window
                val g = ((sum ushr 16).toInt() and 0xFFFF) / window
                val b = (sum.toInt() and 0xFFFF) / window
                output[dest] = (a shl 24) or (r shl 16) or (g shl 8) or b
                dest += height
                sum += expand(input[row + minOf(last, x + radius + 1)]) -
                    expand(input[row + maxOf(0, x - radius)])
            }
        }
    }
}
