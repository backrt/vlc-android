package org.videolan.television.ui.nativeview

import androidx.paging.ItemSnapshotList
import org.junit.Assert.assertEquals
import org.junit.Test

class LeanbackPagingTest {
    @Test
    fun loadedCardsKeepTheirAbsolutePagingPositionsForPrefetch() {
        val snapshot = ItemSnapshotList(20, 50, listOf("first", "second", "second", "last"))
        val rows = snapshot.cinemaGridItems { CinemaShelfCard(it, it, 0f, 0) }
        assertEquals(listOf("first", "second", "last"), rows.map { it.card.key })
        assertEquals(listOf(20, 21, 23), rows.map { it.sourceIndex })
    }

    @Test
    fun unloadedPlaceholdersAreNeverFocusableRows() {
        val snapshot = ItemSnapshotList<String>(12, 100, emptyList())
        val rows = snapshot.cinemaGridItems { error("Unloaded item") }
        assertEquals(emptyList<CinemaGridItem>(), rows)
    }
}
