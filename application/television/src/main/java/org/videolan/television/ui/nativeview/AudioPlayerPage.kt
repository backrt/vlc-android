package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import org.videolan.television.R
import org.videolan.tools.Settings

internal class AudioPlayerPage(private val activity: FragmentActivity) {
    val host = FrameLayout(activity)
    val content = CinemaToolPage(activity, "", clock = true)
    val queue = CinemaNativeRowsView(activity, infuse = true, grouped = true)
    val selection = CinemaVerticalSelection()
    private val cover = activity.mediaArtwork(R.drawable.ic_song_big).apply {
        background = InfuseSurfaceDrawables(context).groupedPanel()
    }
    private val title = activity.cinemaText(size = 30f).apply { maxLines = 2; gravity = Gravity.CENTER }
    private val subtitle = activity.cinemaText(size = 16f, color = CinemaStyle.Muted).apply { maxLines = 1; gravity = Gravity.CENTER }
    private val format = activity.cinemaText(size = 14f, color = InfuseTokens.TEXT_SECONDARY).apply { maxLines = 1; gravity = Gravity.CENTER }
    private val timeline = activity.cinemaSeekBar().apply {
        max = 10_000
        contentDescription = activity.getString(R.string.tv_audio_seek)
        styleInfuseControl(normalColor = 0, cornerDp = 12f, scale = 1f)
        thumbTintList = InfuseSurfaceDrawables.controlText()
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser && duration > 0) {
                    elapsed.text = audioTime((duration * (progress.toDouble() / max)).toLong())
                    if (!tracking) onSeek((duration * (progress.toDouble() / max)).toLong())
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar) { tracking = true }
            override fun onStopTrackingTouch(bar: SeekBar) {
                tracking = false
                if (duration > 0) onSeek((duration * (bar.progress.toDouble() / max)).toLong())
            }
        })
    }
    private val elapsed = activity.cinemaText(size = 13f, color = CinemaStyle.Muted)
    private val total = activity.cinemaText(size = 13f, color = CinemaStyle.Muted)
    private val shuffle = activity.mediaCircleButton(R.drawable.ic_shuffle, R.string.shuffle) { onShuffle() }
    private val previous = activity.mediaCircleButton(R.drawable.ic_previous, R.string.previous) { onPrevious() }
    private val play = activity.mediaPrimaryButton(activity.getString(R.string.play)) { onPlay() }
    private val next = activity.mediaCircleButton(R.drawable.ic_next, R.string.next) { onNext() }
    private val repeat = activity.mediaCircleButton(R.drawable.ic_repeat, R.string.repeat_title) { onRepeat() }
    private val speed = activity.mediaCircleButton(R.drawable.ic_speed, R.string.playback_speed) { onSpeed() }
    private val equalizer = activity.mediaCircleButton(R.drawable.ic_equalizer, R.string.equalizer) { onEqualizer() }
    private val sleep = activity.mediaCircleButton(R.drawable.ic_sleep, R.string.sleep_title) { onSleep() }
    val bookmark = activity.mediaCircleButton(R.drawable.ic_bookmark, R.string.bookmarks) { onBookmark() }
    val more = activity.mediaCircleButton(R.drawable.ic_nav_more, R.string.advanced_options) { onMore() }
    private val queueButton = activity.mediaCircleButton(R.drawable.ic_playlist_audio, R.string.tv_audio_queue) { toggleQueue() }
    private val empty = activity.cinemaText(activity.getString(R.string.tv_audio_queue_empty), 16f, CinemaStyle.Muted)
    private val transport = listOf(shuffle, previous, play, next, repeat)
    private val tools = listOf(speed, equalizer, sleep, bookmark, queueButton, more)
    private val queuePane = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(6))
        addView(activity.cinemaText(activity.getString(R.string.tv_audio_queue), 20f),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { marginStart = context.dp(6) })
        addView(FrameLayout(activity).apply {
            addView(queue, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(empty, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
                if (r - l != oldR - oldL) {
                    val width = (r - l - context.dp(8)).coerceAtLeast(1)
                    queue.configure(1, width, 0, 0, context.dp(4), context.dp(8))
                    queue.sizeCells(width, context.dp(58), focusableBounds = true)
                }
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    private var duration = 0L
    private var tracking = false
    var onSeek: (Long) -> Unit = {}
    var onShuffle: () -> Unit = {}
    var onPrevious: () -> Unit = {}
    var onNext: () -> Unit = {}
    var onPlay: () -> Unit = {}
    var onRepeat: () -> Unit = {}
    var onSpeed: () -> Unit = {}
    var onEqualizer: () -> Unit = {}
    var onSleep: () -> Unit = {}
    var onBookmark: () -> Unit = {}
    var onMore: () -> Unit = {}

    init {
        content.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        host.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        (tools + transport).forEach { it.styleInfuseControl() }
        for (control in tools) {
            content.addHeaderAction(control)
            control.mediaVerticalFocus(down = ::focusPlay)
        }
        content.back.mediaVerticalFocus(down = ::focusPlay)
        queueButton.mediaVerticalFocus(down = { enterQueue() || focusPlay() })
        queue.onTop = queueButton::requestCinemaNativeFocus
        queue.onStart = ::focusPlay
        queue.fallback = queueButton::requestCinemaNativeFocus
        content.addView(LinearLayout(activity).apply {
            clipChildren = false
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(FrameLayout(activity).apply {
                    addView(cover, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
                    addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
                        val side = minOf(r - l, b - t, activity.dp(320)).coerceAtLeast(0)
                        if (cover.layoutParams.width != side) {
                            cover.layoutParams = FrameLayout.LayoutParams(side, side, Gravity.CENTER)
                        }
                    }
                }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
                addView(title, lineParams(8))
                addView(subtitle, lineParams(4))
                addView(format, lineParams(4))
                addView(timeline, lineParams(8))
                addView(LinearLayout(activity).apply {
                    addView(elapsed, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    addView(total, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                }, lineParams(3))
                addView(LinearLayout(activity).apply {
                    gravity = Gravity.CENTER
                    clipChildren = false
                    transport.forEach { addMediaControl(it, if (it === play) WRAP_CONTENT else activity.dp(44)) }
                }, lineParams(8))
            }, LinearLayout.LayoutParams(0, MATCH_PARENT, 5f))
            addView(queuePane, LinearLayout.LayoutParams(0, MATCH_PARENT, 4f).apply { marginStart = activity.dp(24) })
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        timeline.mediaVerticalFocus(up = more::requestCinemaNativeFocus, down = ::focusPlay)
        transport.forEach { control ->
            control.mediaVerticalFocus(up = { timeline.requestCinemaNativeFocus() || more.requestCinemaNativeFocus() })
        }
        repeat.routeToolDirections {
            when (it) {
                org.videolan.vlc.gui.view.TvEdgeDirection.Up -> timeline.requestCinemaNativeFocus() || more.requestCinemaNativeFocus()
                org.videolan.vlc.gui.view.TvEdgeDirection.Right -> enterQueue()
                else -> false
            }
        }
        queueButton.isSelected = true
        host.doOnLayout { play.requestFocus() }
    }

    private fun lineParams(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = activity.dp(top) }
    fun focusPlay() = play.requestCinemaNativeFocus()
    fun focusQueueEntry() = queueButton.requestCinemaNativeFocus()
    fun enterQueue() = queuePane.isShown && selection.enter()

    fun revealQueue() {
        queuePane.isVisible = true
        queueButton.isSelected = true
        if (!enterQueue()) focusQueueEntry()
    }

    private fun toggleQueue() {
        if (queuePane.isVisible) {
            if (queue.hasFocus()) focusQueueEntry()
            queuePane.isVisible = false
            queueButton.isSelected = false
        } else revealQueue()
    }

    fun showQueue(rows: List<CinemaNativeRow>) {
        queue.update(rows, selection)
        empty.isVisible = rows.isEmpty()
    }

    fun showTrack(name: String, details: String, codec: String? = null) {
        title.text = name
        subtitle.text = details
        subtitle.isVisible = details.isNotBlank()
        format.text = codec
        format.isVisible = !codec.isNullOrBlank()
    }

    fun showCover(bitmap: Bitmap?) {
        cover.scaleType = if (bitmap == null) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        if (bitmap == null) cover.setImageResource(R.drawable.ic_song_big) else cover.setImageBitmap(bitmap)
    }

    fun showTransport(playing: Boolean, shuffled: Boolean, repeatMode: Int) {
        play.setText(if (playing) R.string.pause else R.string.play)
        shuffle.isSelected = shuffled
        shuffle.contentDescription = activity.getString(if (shuffled) R.string.shuffle_on else R.string.shuffle)
        repeat.isSelected = repeatMode == 1 || repeatMode == 2
        repeat.contentDescription = activity.getString(when (repeatMode) {
            1 -> R.string.repeat_single
            2 -> R.string.repeat_all
            else -> R.string.repeat_none
        })
        repeat.setImageResource(when (repeatMode) {
            1 -> R.drawable.ic_repeat_one
            2 -> R.drawable.ic_repeat_all
            else -> R.drawable.ic_repeat
        })
    }

    fun showProgress(time: Long, length: Long) {
        duration = length.coerceAtLeast(0)
        if (duration == 0L && timeline.hasFocus()) focusPlay()
        timeline.isEnabled = duration > 0
        timeline.keyProgressIncrement = if (duration == 0L) 1 else
            (Settings.audioJumpDelay * 1000.0 / duration * timeline.max).toInt().coerceIn(1, timeline.max)
        if (!tracking) {
            timeline.progress = if (duration == 0L) 0 else (time.toDouble() / duration * timeline.max).toInt().coerceIn(0, timeline.max)
            elapsed.text = audioTime(time)
        }
        total.text = audioTime(duration)
    }
}
