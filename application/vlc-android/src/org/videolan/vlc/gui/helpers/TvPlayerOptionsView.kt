package org.videolan.vlc.gui.helpers

import org.videolan.vlc.PlaybackService
import org.videolan.vlc.gui.video.VideoPlayerActivity

/** Implemented by the TV layout inflated from the same player options stub as the phone menu. */
interface TvPlayerOptionsView {
    fun show(player: VideoPlayerActivity, service: PlaybackService, onClick: (PlayerOption) -> Unit, onDismiss: () -> Unit)
    fun updateOptions(options: List<TvPlayerOption>)
    fun refreshValues()
    fun hide()
}

enum class TvPlayerOptionKind {
    Speed, Repeat, Sleep, Lock, Chapter, Time, Bookmark, AbRepeat, Equalizer, Passthrough,
    Shuffle, SavePlaylist, VideoInfo, Popup, Controls, SafeLock, SafeUnlock,
}

data class TvPlayerOption(val kind: TvPlayerOptionKind, val action: PlayerOption)
