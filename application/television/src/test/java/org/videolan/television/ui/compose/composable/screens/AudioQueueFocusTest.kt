package org.videolan.television.ui.compose.composable.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioQueueFocusTest {
    @Test
    fun removingOneOccurrenceFocusesItsSuccessorByKey() {
        val memory = AudioQueueKeys()
        val before = memory.update(listOf("same", "same", "last"), null)
        val deletion = AudioQueueEdit(before[0].key, 0, null)
        assertFalse(deletion.isApplied(before))

        val after = memory.update(listOf("same", "last"), deletion)
        assertTrue(deletion.isApplied(after))
        assertEquals(before[1].key, deletion.target(after))
    }

    @Test
    fun removingLastRowFocusesPreviousAndEmptyQueueReturnsToTab() {
        val before = AudioQueueKeys().update(listOf("first", "last"), null)
        val deletion = AudioQueueEdit(before[1].key, 1, null)
        assertEquals(before.first().key, deletion.target(before.take(1)))
        assertNull(deletion.target(emptyList()))
    }

    @Test
    fun movingIdenticalOccurrencesRetainsTheMovedRowsKey() {
        val memory = AudioQueueKeys()
        val before = memory.update(listOf("same", "same"), null)
        val move = AudioQueueEdit(before[0].key, 0, 1)
        val after = memory.update(listOf("same", "same"), move)
        assertTrue(move.isApplied(after))
        assertEquals(before[0].key, move.target(after))
        assertEquals(before[0].key, after[1].key)
        assertEquals(before[1].key, after[0].key)
    }
}
