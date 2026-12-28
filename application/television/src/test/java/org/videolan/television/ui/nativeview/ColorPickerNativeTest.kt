package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Test
import org.videolan.television.ui.colorCode
import org.videolan.television.viewmodel.ColorPickerSelection

class ColorPickerNativeTest {
    @Test
    fun restoringTheDefaultPreservesItsExactArgbValue() {
        val default = 0x407EB6FF
        val selection = ColorPickerSelection(hue = 60, variant = 9, exactColor = default)

        assertEquals(default, selection.color { _, _ -> error("The default should never be quantized") })
        assertEquals("#407EB6FF", colorCode(default))
    }

    @Test
    fun choosingAHueRestoresItsBaseVariantAndChoosingAnAdjacentSwatchKeepsThatHue() {
        val starting = ColorPickerSelection(0, 19, 0xFF000000.toInt())
        val hue = starting.selectHue(36)
        val variant = hue.selectVariant(13)

        assertEquals(369, hue.color { h, v -> 10 * h + v })
        assertEquals(3613, variant.color { h, v -> 100 * h + v })
        assertEquals("#7EB6FF", colorCode(0xFF7EB6FF.toInt()))
    }
}
