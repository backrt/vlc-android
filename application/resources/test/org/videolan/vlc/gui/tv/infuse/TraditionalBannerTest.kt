package org.videolan.vlc.gui.tv.infuse

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TraditionalBannerTest {
    @Test
    fun everyTraditionalBannerPreservesTheArtworkOutsideTheCenteredTranslatedGlyph() {
        val res = generateSequence(File(".").canonicalFile) { it.parentFile }
            .flatMap { sequenceOf(it.resolve("src/main/res"), it.resolve("application/resources/src/main/res")) }
            .first { it.resolve("drawable-zh-rCN-mdpi/banner.png").isFile }
        val densities = mapOf("ldpi" to 240, "mdpi" to 320, "hdpi" to 480, "xhdpi" to 640,
            "xxhdpi" to 960, "xxxhdpi" to 1280)
        for ((density, width) in densities) {
            val source = ImageIO.read(res.resolve("drawable-zh-rCN-$density/banner.png"))
            assertEquals(width, source.width)
            assertEquals(width * 9 / 16, source.height)
            // Bounds of 区/區 in the 1280 × 720 master, with a three-pixel Lanczos margin.
            val glyphX = (857 * width / 1280 - 3) until (905 * width / 1280 + 3)
            val glyphY = (423 * source.height / 720 - 3) until (472 * source.height / 720 + 3)
            for (region in listOf("HK", "TW")) {
                val banner = ImageIO.read(res.resolve("drawable-zh-r$region-$density/banner.png"))
                assertEquals(width, banner.width)
                assertEquals(width * 9 / 16, banner.height)
                var translatedPixels = 0
                var changesOutsideGlyph = 0
                for (y in 0 until banner.height) for (x in 0 until width) {
                    if (banner.getRGB(x, y) == source.getRGB(x, y)) continue
                    if (x in glyphX && y in glyphY) translatedPixels++
                    else changesOutsideGlyph++
                }
                assertTrue("Traditional glyph is present for $region-$density", translatedPixels > 0)
                assertEquals("Unchanged artwork for $region-$density", 0, changesOutsideGlyph)
            }
        }
    }
}
