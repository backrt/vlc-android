package org.videolan.television.ui.nativeview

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
    fun removingLastRowFocusesPreviousAndEmptyQueueReturnsToEntry() {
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

    @Test
    fun staleQueueSnapshotDoesNotCompleteAnOutstandingRemoval() {
        val memory = AudioQueueKeys()
        val before = memory.update(listOf("duplicate", "duplicate"), null)
        val edit = AudioQueueEdit(before.last().key, 1, null)
        assertFalse(edit.isApplied(memory.update(listOf("duplicate", "duplicate"), edit)))
        val after = memory.update(listOf("duplicate"), edit)
        assertTrue(edit.isApplied(after))
        assertEquals(before.first().key, edit.target(after))
    }

    @Test
    fun nativeQueueKeepsTheActivityOpenAndRoutesEmptyFocusToTheEntry() {
        val player = mediaPageSource("nativeview/AudioPlaybackUi.kt")
        val edit = player.substringAfter("private fun editQueue(").substringBefore("private fun showQueueOptions(")
        assertTrue(edit.indexOf("onFinalQueueRemoval()") in 0 until edit.indexOf("model.remove(index)"))
        assertTrue(edit.contains("page.focusQueueEntry()"))
        val page = mediaPageSource("nativeview/AudioPlayerPage.kt")
        assertTrue(page.contains("val queue = CinemaNativeRowsView(activity, infuse = true, grouped = true)"))
        assertTrue(page.contains("fun focusQueueEntry() = queueButton.requestCinemaNativeFocus()"))
    }
}
