package org.videolan.television.ui.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsCategoryMemoryTest {
    @Test
    fun switchingCategoriesRetainsIndependentKeysAndPositions() {
        val memory = SettingsCategoryMemory()
        memory.selection(10).select("audio_output", 14)
        memory.selection(20).select("network_cache", 7)

        assertEquals("audio_output", memory.selection(10).memory.key)
        assertEquals(14, memory.selection(10).memory.position)
        assertNull(memory.selection(30).memory.key)

        val restored = SettingsCategoryMemory.restore(memory.save())
        assertEquals("audio_output", restored.selection(10).memory.key)
        assertEquals(14, restored.selection(10).memory.position)
        assertEquals("network_cache", restored.selection(20).memory.key)
        assertEquals(7, restored.selection(20).memory.position)
    }

    @Test
    fun restoresLegacyStateWithOffsetsAndSavesOnlyTheSelectedRows() {
        val memory = SettingsCategoryMemory.restore(
            listOf("10", "audio_output", "14", "-12", "20", "network_cache", "7", "8"),
        )

        assertEquals(
            listOf("10", "audio_output", "14", "0", "20", "network_cache", "7", "0"),
            memory.save(),
        )
    }
}
