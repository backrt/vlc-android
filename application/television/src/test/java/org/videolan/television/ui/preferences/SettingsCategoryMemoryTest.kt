package org.videolan.television.ui.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsCategoryMemoryTest {
    @Test
    fun switchingCategoriesRetainsIndependentKeysAndScrollPositions() {
        val memory = SettingsCategoryMemory()
        memory.selection(10).select("audio_output", 14)
        memory.selection(10).memory.scrollOffset = -12
        memory.selection(20).select("network_cache", 7)
        memory.selection(20).memory.scrollOffset = 8

        assertEquals("audio_output", memory.selection(10).memory.key)
        assertEquals(14, memory.selection(10).memory.position)
        assertEquals(-12, memory.selection(10).memory.scrollOffset)
        assertNull(memory.selection(30).memory.key)

        val restored = SettingsCategoryMemory.restore(memory.save())
        assertEquals("audio_output", restored.selection(10).memory.key)
        assertEquals(14, restored.selection(10).memory.position)
        assertEquals(-12, restored.selection(10).memory.scrollOffset)
        assertEquals("network_cache", restored.selection(20).memory.key)
        assertEquals(7, restored.selection(20).memory.position)
        assertEquals(8, restored.selection(20).memory.scrollOffset)
    }
}
