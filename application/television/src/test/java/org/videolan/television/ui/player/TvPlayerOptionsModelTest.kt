package org.videolan.television.ui.player

import android.support.v4.media.session.PlaybackStateCompat
import org.junit.Assert.*
import org.junit.Test
import org.videolan.vlc.gui.helpers.TvPlayerOptionKind
import org.videolan.vlc.gui.helpers.TvPlayerOptionKind.*
import org.videolan.vlc.gui.view.TvEdgeDirection.*

class TvPlayerOptionsModelTest {
    @Test fun groupsAllSeventeenActionsExactlyOnce() {
        val rows = tvOptionRows(TvPlayerOptionKind.entries.toSet())
        assertEquals(listOf(Speed, Repeat), rows[0].options)
        assertEquals(listOf(Sleep, Lock), rows[1].options)
        assertEquals(listOf(Chapter, Equalizer, VideoInfo), rows.filter { it.heading != null }.map { it.options.single() })
        assertEquals(17, rows.flatMap { it.options }.size)
        assertEquals(TvPlayerOptionKind.entries.toSet(), rows.flatMap { it.options }.toSet())
    }

    @Test fun unavailableActionsCompactQuickRowsAndOmitEmptyHeadings() {
        val rows = tvOptionRows(setOf(Repeat, Sleep, Lock, Controls, SafeUnlock))
        assertEquals(listOf(Repeat, Sleep), rows[0].options)
        assertEquals(listOf(Lock), rows[1].options)
        assertEquals(listOf(TvOptionGroup.System), rows.mapNotNull { it.heading })
        assertEquals(listOf(Controls, SafeUnlock), rows.drop(2).flatMap { it.options })
    }

    @Test fun directionalNavigationKeepsColumnAcrossGridRowsAndClampsAtEdges() {
        val rows = tvOptionRows(setOf(Speed, Repeat, Sleep, Lock, Chapter, Time))
        val topRight = TvOptionPosition(0, 1)
        val lowerRight = TvOptionPosition(1, 1)
        val firstList = TvOptionPosition(2, 0)
        assertEquals(lowerRight, tvOptionNeighbor(rows, topRight, Down, 1, false))
        assertEquals(firstList, tvOptionNeighbor(rows, lowerRight, Down, 1, false))
        assertEquals(lowerRight, tvOptionNeighbor(rows, firstList, Up, 1, false))
        assertEquals(topRight, tvOptionNeighbor(rows, TvOptionPosition(0, 0), Left, 0, true))
        assertNull(tvOptionNeighbor(rows, topRight, Up, 1, false))
        assertNull(tvOptionNeighbor(rows, topRight, Right, 1, false))
        assertNull(tvOptionNeighbor(rows, firstList, Left, 1, false))
        assertNull(tvOptionNeighbor(rows, TvOptionPosition(3, 0), Down, 1, false))
    }

    @Test fun liveValuesChooseStatusAndVisualTreatment() {
        val idle = TvPlaybackValues()
        assertEquals(TvOptionLabel.Speed, idle.state(Speed).label)
        assertEquals(TvOptionLabel.NoRepeat, idle.state(Repeat).label)
        assertEquals(TvOptionLabel.Off, idle.state(Sleep).label)
        assertEquals(TvOptionLabel.Unlocked, idle.state(Lock).label)
        assertEquals(TvOptionState(TvOptionLabel.Off, arrow = true), idle.state(Equalizer))
        assertEquals(TvOptionState(checked = false), idle.state(Passthrough))
        val enabled = TvPlaybackValues(rate = 1.25f, repeat = PlaybackStateCompat.REPEAT_MODE_ONE, sleepEndMillis = 60_000,
            locked = true, chapterIndex = 1, chapterCount = 8, abRepeat = true, equalizerEnabled = true,
            passthrough = true, shuffle = true, stats = true)
        assertEquals(TvOptionState(TvOptionLabel.SpeedOn, active = true), enabled.state(Speed))
        assertEquals(TvOptionState(TvOptionLabel.RepeatOne, active = true), enabled.state(Repeat))
        assertEquals(TvOptionLabel.RepeatAll, enabled.copy(repeat = PlaybackStateCompat.REPEAT_MODE_ALL).state(Repeat).label)
        assertEquals(TvOptionState(TvOptionLabel.SleepEnd, active = true), enabled.state(Sleep))
        assertEquals(TvOptionState(TvOptionLabel.Locked, active = true), enabled.state(Lock))
        assertEquals(TvOptionState(TvOptionLabel.Chapter, arrow = true), enabled.state(Chapter))
        assertEquals(TvOptionState(TvOptionLabel.ChapterCount, arrow = true), enabled.copy(chapterIndex = -1).state(Chapter))
        assertEquals(TvOptionState(TvOptionLabel.Time, arrow = true), enabled.state(Time))
        assertEquals(TvOptionState(TvOptionLabel.Equalizer, arrow = true), enabled.state(Equalizer))
        assertEquals(TvOptionState(TvOptionLabel.On, badge = true, arrow = true), enabled.state(AbRepeat))
        assertEquals(TvOptionState(checked = true), enabled.state(Passthrough))
        assertEquals(TvOptionState(TvOptionLabel.On, active = true), enabled.state(Shuffle))
        assertEquals(TvOptionState(TvOptionLabel.StatsOn, active = true), enabled.state(VideoInfo))
    }

    @Test fun elapsedTimeIncludesHoursAndClampsInvalidValues() {
        assertEquals("00:00:00", formatTvOptionTime(-1))
        assertEquals("00:04:58", formatTvOptionTime(298_000))
        assertEquals("01:12:48", formatTvOptionTime(4_368_000))
    }
}
