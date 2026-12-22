package org.videolan.television.ui.compose.composable.components

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CinemaTabSelectionTest {
    @Test
    fun returningToSelectedTabCancelsPendingSelection() = runTest {
        val selected = "WebDAV"
        val commits = mutableListOf<String>()
        val tabs = CinemaTabSelection(this, { selected }, { commits.add(it) })

        tabs.onFocus("All devices", true)
        advanceTimeBy(45)
        tabs.onFocus("All devices", false)
        tabs.onFocus(selected, true)
        advanceTimeBy(90)
        runCurrent()

        assertTrue(commits.isEmpty())
    }

    @Test
    fun onlyLastTabInRapidNavigationIsCommitted() = runTest {
        val commits = mutableListOf<Int>()
        val tabs = CinemaTabSelection(this, { 0 }, { commits.add(it) })

        tabs.onFocus(1, true)
        advanceTimeBy(45)
        tabs.onFocus(2, true)
        tabs.onFocus(1, false)
        advanceTimeBy(89)
        runCurrent()
        assertTrue(commits.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(2), commits)
    }

    @Test
    fun downEntersSelectedContentWithoutReselecting() = runTest {
        val selected = 3
        val commits = mutableListOf<Int>()
        val tabs = CinemaTabSelection(this, { selected }, { commits.add(it) })

        tabs.onFocus(selected, true)
        tabs.commit(selected, enterContent = true)

        assertTrue(tabs.takeEntry(selected))
        assertFalse(tabs.takeEntry(selected))
        assertTrue(commits.isEmpty())
    }

    @Test
    fun downCommitsPendingFilterAndOnlyEntersItsNewPane() = runTest {
        var selected = "All devices"
        val commits = mutableListOf<String>()
        val tabs = CinemaTabSelection(this, { selected }) { commits.add(it) }

        tabs.onFocus("WebDAV", true)
        advanceTimeBy(30)
        tabs.commit("WebDAV", enterContent = true)

        assertEquals(listOf("WebDAV"), commits)
        assertFalse(tabs.takeEntry("All devices"))
        assertFalse(tabs.takeEntry("WebDAV"))
        selected = "WebDAV"
        assertTrue(tabs.takeEntry("WebDAV"))

        advanceTimeBy(100)
        runCurrent()
        assertEquals(listOf("WebDAV"), commits)
    }
}
