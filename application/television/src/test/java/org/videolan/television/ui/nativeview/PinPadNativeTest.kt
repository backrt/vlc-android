package org.videolan.television.ui.nativeview

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.videolan.television.ui.TvPinInput
import org.videolan.television.ui.pinDigitForKey

class PinPadNativeTest {
    @Test
    fun physicalAndNumpadDigitsHaveTheSameMapping() {
        for (digit in 0..9) {
            assertEquals(digit, pinDigitForKey(KeyEvent.KEYCODE_0 + digit))
            assertEquals(digit, pinDigitForKey(KeyEvent.KEYCODE_NUMPAD_0 + digit))
        }
        assertNull(pinDigitForKey(KeyEvent.KEYCODE_DPAD_CENTER))
        assertNull(pinDigitForKey(KeyEvent.KEYCODE_BACK))
    }

    @Test
    fun keypadSubmitsExactlyFourDigitsIncludingLeadingZeroAndWaitsForTheModel() {
        val input = TvPinInput()
        input.add(0)
        input.add(9)
        input.delete()
        assertEquals(1, input.length)
        assertNull(input.add(1))
        assertNull(input.add(2))
        assertEquals("0123", input.add(3))
        assertEquals(0, input.length)
        assertNull(input.add(4))
        assertEquals(0, input.length)

        input.ready()
        assertNull(input.add(4))
        assertEquals(1, input.length)
    }
}
