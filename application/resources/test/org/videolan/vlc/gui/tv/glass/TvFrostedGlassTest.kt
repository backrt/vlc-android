package org.videolan.vlc.gui.tv.glass

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvFrostedGlassTest {
    @Test
    fun allGlassLevelsKeepDirectionalRimsAndSpecifiedThickness() {
        val expected = listOf(143 to 143, 133 to 163, 143 to 173, 199 to 224)
        TvGlassLevel.entries.forEachIndexed { index, level ->
            val spec = TvGlassPalette.spec(level, TvGlassTone.NEUTRAL, false)
            assertEquals(expected[index], (spec.top ushr 24) to (spec.bottom ushr 24))
            assertTrue(spec.rimTop ushr 24 > spec.rimBottom ushr 24)
            assertEquals(if (level == TvGlassLevel.MODAL) 1.25f else 1f, spec.rimDp)
        }
        val chip = TvGlassPalette.chipSpec(TvGlassTone.NEUTRAL, focused = false)
        assertEquals(169 to 192, (chip.top ushr 24) to (chip.bottom ushr 24))
        assertTrue(chip.rimTop ushr 24 > chip.rimBottom ushr 24)
        assertEquals(1f, chip.rimDp)
        assertEquals(0xFF070A10.toInt(), TvGlassPalette.CANVAS)
        assertEquals(8, TvGlassPalette.NOISE_ALPHA)
    }

    @Test
    fun focusUsesPearlButtonsAndWhiteRingOnTranslucentCards() {
        val card = TvGlassPalette.spec(TvGlassLevel.CARD, TvGlassTone.NEUTRAL, true)
        assertEquals(0xC22C3C5C.toInt(), card.top)
        assertEquals(0xD61A243A.toInt(), card.bottom)
        assertEquals(-1, card.rimTop)
        assertEquals(-1, card.rimBottom)
        assertEquals(2.5f, card.rimDp)
        val button = TvGlassPalette.spec(TvGlassLevel.BUTTON, TvGlassTone.NEUTRAL, true)
        assertEquals(-1, button.top)
        assertEquals(0xFFF4F7FC.toInt(), button.bottom)
        assertEquals(0xFF080A0F.toInt(), TvGlassPalette.INK)
    }

    @Test
    fun accentAndDangerStayTranslucentWithTheirOwnTintedRims() {
        val accent = TvGlassPalette.spec(TvGlassLevel.BUTTON, TvGlassTone.ACCENT, false)
        val danger = TvGlassPalette.spec(TvGlassLevel.BUTTON, TvGlassTone.DANGER, false)
        assertEquals(0x707EB6FF, accent.rimTop)
        assertEquals(0xF26D7D, danger.rimTop and 0xFFFFFF)
        assertTrue(accent.bottom ushr 24 in 1..254)
        assertTrue(danger.bottom ushr 24 in 1..254)
    }

    @Test
    fun bakedPatchesRetainZeroPaddingAndKeepTheirCornersOutsideTheStretchArea() {
        val res = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { it.resolve("application/resources/src/main/res") }
            .first(File::isDirectory)
        val sizes = mapOf(
            102 to listOf("trough", "trough_focused"),
            22 to listOf("trough_compact"),
            74 to listOf("card_normal", "card_focused", "card_selected"),
            78 to listOf("pill_normal", "pill_accent", "pill_focused", "pill_destructive"),
            42 to listOf("chip_normal", "chip_focused", "chip_accent"),
            90 to listOf("modal"),
        )
        for ((size, names) in sizes) for (name in names) {
            val image = ImageIO.read(res.resolve("drawable-xhdpi/tv_glass_$name.9.png"))
            val edge = size - 1
            val black = 0xFF000000.toInt()
            assertEquals(name, size, image.width)
            assertEquals(name, size, image.height)
            for (i in 0..edge) {
                val stretch = if (i in size / 2 - 4 until size / 2 + 4) black else 0
                val content = if (i in 1 until edge) black else 0
                assertEquals("$name top at $i", stretch, image.getRGB(i, 0))
                assertEquals("$name left at $i", stretch, image.getRGB(0, i))
                assertEquals("$name bottom at $i", content, image.getRGB(i, edge))
                assertEquals("$name right at $i", content, image.getRGB(edge, i))
            }
            if (name.endsWith("_focused")) {
                for (inset in 1..5) assertEquals(-1, image.getRGB(size / 2, inset))
            }
        }
        val ambient = ImageIO.read(res.resolve("drawable-nodpi/tv_ambient_frosted_base.png"))
        assertEquals(640, ambient.width)
        assertEquals(360, ambient.height)
        assertFalse(ambient.colorModel.hasAlpha())
    }

    @Test
    fun capsTexturesAndKeepsThinRimsInsideBounds() {
        assertEquals(128 to 72, TvGlassPalette.scaledSize(1920, 1080, divisor = 8))
        assertEquals(80 to 45, TvGlassPalette.scaledSize(640, 360, divisor = 8))
        assertEquals(72 to 128, TvGlassPalette.scaledSize(1080, 1920))
        assertEquals(1 to 128, TvGlassPalette.scaledSize(1, 1920))
        assertNull(TvGlassPalette.scaledSize(0, 1920))
        assertEquals(2.5f, TvGlassPalette.rimInset(5f, 64f, 36f))
        assertEquals(.5f, TvGlassPalette.rimInset(5f, 64f, 1f))
    }

    @Test
    fun secureSurfacesAndUnavailableGeometryUseTheVeil() {
        assertTrue(TvGlassPalette.dialogCaptureAllowed(false, false, 1920, 1080))
        assertFalse(TvGlassPalette.dialogCaptureAllowed(true, false, 1920, 1080))
        assertFalse(TvGlassPalette.dialogCaptureAllowed(false, true, 1920, 1080))
        assertFalse(TvGlassPalette.dialogCaptureAllowed(false, false, 0, 1080))
        assertEquals(220, TvGlassPalette.dialogVeilColor(hasCapture = false) ushr 24)
        assertEquals(171, TvGlassPalette.dialogVeilColor(hasCapture = true) ushr 24)
    }
}
