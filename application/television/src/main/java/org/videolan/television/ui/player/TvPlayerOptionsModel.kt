package org.videolan.television.ui.player

import android.support.v4.media.session.PlaybackStateCompat
import java.util.Locale
import org.videolan.vlc.gui.helpers.TvPlayerOptionKind
import org.videolan.vlc.gui.helpers.TvPlayerOptionKind.*
import org.videolan.vlc.gui.view.TvEdgeDirection

internal enum class TvOptionGroup { Progress, Audio, System }

internal data class TvOptionRow(val options: List<TvPlayerOptionKind>, val heading: TvOptionGroup? = null) {
    val quick get() = options.first() in quickOptions
}

private val quickOptions = listOf(Speed, Repeat, Sleep, Lock)
private val groupedOptions = mapOf(
    TvOptionGroup.Progress to listOf(Chapter, Time, Bookmark, AbRepeat),
    TvOptionGroup.Audio to listOf(Equalizer, Passthrough, Shuffle, SavePlaylist),
    TvOptionGroup.System to listOf(VideoInfo, Popup, Controls, SafeLock, SafeUnlock),
)

internal fun tvOptionRows(available: Set<TvPlayerOptionKind>): List<TvOptionRow> = buildList {
    quickOptions.filter(available::contains).chunked(2).forEach { add(TvOptionRow(it)) }
    for ((group, options) in groupedOptions) {
        options.filter(available::contains).forEachIndexed { index, option ->
            add(TvOptionRow(listOf(option), group.takeIf { index == 0 }))
        }
    }
}

internal data class TvOptionPosition(val row: Int, val column: Int)

internal fun tvOptionNeighbor(
    rows: List<TvOptionRow>, from: TvOptionPosition, direction: TvEdgeDirection,
    quickColumn: Int, rtl: Boolean,
): TvOptionPosition? {
    if (direction.horizontal) {
        val column = from.column + direction.sign * if (rtl) -1 else 1
        return TvOptionPosition(from.row, column).takeIf { column in rows[from.row].options.indices }
    }
    val next = from.row + direction.sign
    val target = rows.getOrNull(next) ?: return null
    val column = if (rows[from.row].quick) from.column else quickColumn
    return TvOptionPosition(next, column.coerceAtMost(target.options.lastIndex))
}

internal enum class TvOptionLabel {
    Off, On, Speed, SpeedOn, NoRepeat, RepeatOne, RepeatAll, SleepEnd, Unlocked, Locked,
    Chapter, ChapterCount, Time, Equalizer, StatsOn,
}

internal data class TvOptionState(
    val label: TvOptionLabel? = null,
    val active: Boolean = false,
    val badge: Boolean = false,
    val checked: Boolean? = null,
    val arrow: Boolean = false,
)

internal data class TvPlaybackValues(
    val rate: Float = 1f,
    val repeat: Int = PlaybackStateCompat.REPEAT_MODE_NONE,
    val sleepEndMillis: Long? = null,
    val locked: Boolean = false,
    val chapterIndex: Int = -1,
    val chapterCount: Int = 0,
    val timeMillis: Long = 0,
    val abRepeat: Boolean = false,
    val equalizerEnabled: Boolean = false,
    val equalizerName: String? = null,
    val passthrough: Boolean = false,
    val shuffle: Boolean = false,
    val stats: Boolean = false,
) {
    fun state(option: TvPlayerOptionKind): TvOptionState = when (option) {
        Speed -> if (rate == 1f) TvOptionState(TvOptionLabel.Speed) else TvOptionState(TvOptionLabel.SpeedOn, active = true)
        Repeat -> when (repeat) {
            PlaybackStateCompat.REPEAT_MODE_ONE -> TvOptionState(TvOptionLabel.RepeatOne, active = true)
            PlaybackStateCompat.REPEAT_MODE_ALL -> TvOptionState(TvOptionLabel.RepeatAll, active = true)
            else -> TvOptionState(TvOptionLabel.NoRepeat)
        }
        Sleep -> if (sleepEndMillis == null) TvOptionState(TvOptionLabel.Off)
            else TvOptionState(TvOptionLabel.SleepEnd, active = true)
        Lock -> if (locked) TvOptionState(TvOptionLabel.Locked, active = true) else TvOptionState(TvOptionLabel.Unlocked)
        Chapter -> TvOptionState(if (chapterIndex in 0 until chapterCount) TvOptionLabel.Chapter else TvOptionLabel.ChapterCount, arrow = true)
        Time -> TvOptionState(TvOptionLabel.Time, arrow = true)
        AbRepeat -> TvOptionState(TvOptionLabel.On.takeIf { abRepeat }, badge = abRepeat, arrow = true)
        Equalizer -> TvOptionState(if (equalizerEnabled) TvOptionLabel.Equalizer else TvOptionLabel.Off, arrow = true)
        Passthrough -> TvOptionState(checked = passthrough)
        Shuffle -> TvOptionState(if (shuffle) TvOptionLabel.On else TvOptionLabel.Off, active = shuffle)
        VideoInfo -> TvOptionState(TvOptionLabel.StatsOn.takeIf { stats }, active = stats)
        else -> TvOptionState(arrow = true)
    }
}

internal fun formatTvOptionTime(millis: Long): String {
    val seconds = millis.coerceAtLeast(0L) / 1000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}
