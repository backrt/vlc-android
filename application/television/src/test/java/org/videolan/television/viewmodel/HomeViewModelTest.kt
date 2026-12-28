package org.videolan.television.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeViewModelTest {
    @Test
    fun sameLibraryFingerprintOnRevisitDoesNotRebuildOrAdvanceRevision() {
        val snapshots = HomeSnapshots<List<String>>()
        var builds = 0
        fun snapshot(fingerprint: List<String>) = snapshots.update(fingerprint) { revision ->
            builds++
            revision
        }
        assertEquals(1L, snapshot(listOf("video:1:0")))
        assertNull(snapshot(listOf("video:1:0")))
        assertNull(snapshot(listOf("video:1:0")))
        assertEquals(2L, snapshot(listOf("video:1:1000")))
        assertEquals(2, builds)
    }
}
