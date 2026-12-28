package org.videolan.television.ui.nativeview

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.TvRoute

@OptIn(ExperimentalCoroutinesApi::class)
class TopTabSelectionTest {
    @Test
    fun firstPressAfterIdleCommitsSynchronously() = runTest {
        var selected = TvRoute.Home
        val selection = TopTabSelection(this, { selected }) { selected = it }
        selection.move(TvRoute.Video, 0L, repeated = false)
        assertEquals(TvRoute.Video, selected)
        advanceTimeBy(200L)
        selection.move(TvRoute.Audio, 200L, repeated = false)
        assertEquals(TvRoute.Audio, selected)
    }

    @Test
    fun shortIntervalsAndLongPressOnlyCommitTheFinalLanding() = runTest {
        var selected = TvRoute.Home
        val commits = mutableListOf<TvRoute>()
        val selection = TopTabSelection(this, { selected }) { selected = it; commits += it }
        selection.move(TvRoute.Video, 0, false)
        advanceTimeBy(35)
        selection.move(TvRoute.Audio, 35, false)
        advanceTimeBy(45)
        selection.move(TvRoute.Browse, 80, true)
        advanceTimeBy(TopTabSettleMillis - 1)
        assertEquals(listOf(TvRoute.Video), commits)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(TvRoute.Video, TvRoute.Browse), commits)

        // Holding a key past the Android repeat threshold does not count as a fresh press.
        advanceTimeBy(300)
        selection.move(TvRoute.Streams, 600, true)
        assertEquals(TvRoute.Browse, selected)
        advanceTimeBy(TopTabSettleMillis)
        runCurrent()
        assertEquals(TvRoute.Streams, selected)
    }

    @Test
    fun downAndConfirmBothCommitThePreviewSynchronouslyAndEnterItsPage() = runTest {
        var selected = TvRoute.Home
        val commits = mutableListOf<TvRoute>()
        val selection = TopTabSelection(this, { selected }) { selected = it; commits += it }
        selection.move(TvRoute.Video, 0, false)
        selection.move(TvRoute.Audio, 30, false)
        selection.commit(TvRoute.Audio)
        assertEquals(TvRoute.Audio, selected)
        advanceTimeBy(TopTabSettleMillis)
        runCurrent()
        assertEquals(listOf(TvRoute.Video, TvRoute.Audio), commits)
        val shell = nativeSource("TvMainView.kt")
        assertTrue("direction == TvEdgeDirection.Down || key.isCinemaConfirm()" in shell)
        assertTrue(shell.substringAfter("private fun enterTab(").substringBefore("private fun selectTop(")
            .let { it.indexOf("tabSelection.commit(route)") in 0 until it.indexOf("active?.focusEntry()") })
    }

    @Test
    fun leavingTheRailCancelsThePendingCommitAndResetsTheBurst() = runTest {
        var selected = TvRoute.Home
        val selection = TopTabSelection(this, { selected }) { selected = it }
        selection.move(TvRoute.Video, 0, false)
        selection.move(TvRoute.Audio, 20, false)
        selection.leaveRail()
        advanceTimeBy(TopTabSettleMillis)
        runCurrent()
        assertEquals(TvRoute.Video, selected)
        selection.move(TvRoute.Browse, 40, false)
        assertEquals(TvRoute.Browse, selected)
    }

    @Test
    fun sweepReturningToTheSelectedPageCancelsThePendingCommit() = runTest {
        var selected = TvRoute.Home
        val selection = TopTabSelection(this, { selected }) { selected = it }
        selection.move(TvRoute.Video, 0, false)
        selection.move(TvRoute.Audio, 35, true)
        selection.move(TvRoute.Video, 70, false)
        advanceTimeBy(TopTabSettleMillis)
        runCurrent()
        assertEquals(TvRoute.Video, selected)
    }

    @Test
    fun switchesPagesByVisibilityWithoutTransitionOrAnimation() {
        val switch = nativeSource("TvMainView.kt").substringAfter("private fun show(route:")
            .substringBefore("private fun createPane(")
        assertTrue("pages.getOrPut(route)" in switch)
        assertTrue("old?.setCinemaPageActive(false)" in switch)
        assertTrue("next.setCinemaPageActive(true)" in switch)
        assertFalse(Regex("animat|transition|removeView", RegexOption.IGNORE_CASE).containsMatchIn(switch))
    }
}
