package org.videolan.television.ui.player

import android.content.Context
import android.graphics.Typeface
import android.text.format.DateFormat
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.VerticalGridView
import androidx.leanback.widget.ViewHolderTask
import androidx.core.os.ConfigurationCompat
import androidx.core.view.ViewCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.resources.VLCOptions
import org.videolan.tools.Settings
import org.videolan.television.ui.compose.composable.lists.cinemaChildParams
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.gui.helpers.PlayerOption
import org.videolan.vlc.gui.helpers.TvPlayerOption
import org.videolan.vlc.gui.helpers.TvPlayerOptionKind
import org.videolan.vlc.gui.helpers.TvPlayerOptionKind.*
import org.videolan.vlc.gui.helpers.TvPlayerOptionsView
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import org.videolan.vlc.media.Progress
import org.videolan.vlc.repository.EqualizerRepository

/** The TV module supplies the Leanback view inflated by the shared video player. */
class TvPlayerOptionsLayout(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs), TvPlayerOptionsView {
    private val grid by lazy { findViewById<VerticalGridView>(R.id.tv_options_grid) }
    private val heading by lazy { findViewById<TextView>(R.id.tv_options_heading) }
    private val adapter = OptionsAdapter()
    private val rowAlignmentId = View.generateViewId()
    private val keys = TvEdgeKeys()
    private var player: VideoPlayerActivity? = null
    private var service: PlaybackService? = null
    private var actions = emptyMap<TvPlayerOptionKind, PlayerOption>()
    private var rows = emptyList<TvOptionRow>()
    private var values = TvPlaybackValues()
    private var click: ((PlayerOption) -> Unit)? = null
    private var dismiss: (() -> Unit)? = null
    private var initialFocus = false
    private var quickColumn = 0
    private var focusTarget: TvOptionPosition? = null
    private var equalizer: Job? = null
    private var equalizerName: String? = null
    private val progressObserver = Observer<Progress> { refreshValues() }
    private val sleepObserver = Observer<Calendar?> { refreshValues() }
    private val stateObserver = Observer<Boolean> { refreshValues() }
    private val rateFormat = NumberFormat.getNumberInstance(ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 2
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        ViewCompat.setAccessibilityHeading(heading, true)
        setOnClickListener { dismiss?.invoke() }
        isFocusableInTouchMode = true
        grid.apply {
            windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
            windowAlignmentOffsetPercent = 50f
            itemAlignmentOffsetPercent = 50f
            itemAlignmentViewId = rowAlignmentId
            focusScrollStrategy = BaseGridView.FOCUS_SCROLL_ALIGNED
            setWindowAlignmentPreferKeyLineOverHighEdge(false)
            setNumColumns(1)
            verticalSpacing = dp(6f)
            clipChildren = false
            itemAnimator = null
            isSaveEnabled = false
            this.adapter = this@TvPlayerOptionsLayout.adapter
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> focusPendingCard() }
        }
    }

    override fun show(
        player: VideoPlayerActivity, service: PlaybackService, onClick: (PlayerOption) -> Unit, onDismiss: () -> Unit,
    ) {
        if (this.service != null) hide()
        this.player = player
        this.service = service
        click = onClick
        dismiss = onDismiss
        initialFocus = true
        quickColumn = 0
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        requestFocus()
        descendantFocusability = FOCUS_AFTER_DESCENDANTS

        service.playlistManager.player.progress.observe(player, progressObserver)
        service.playlistManager.abRepeatOn.observe(player, stateObserver)
        service.playlistManager.videoStatsOn.observe(player, stateObserver)
        PlaybackService.playerSleepTime.observe(player, sleepObserver)
        if (VLCOptions.getEqualizerEnabledState(context)) {
            equalizer = player.lifecycleScope.launch {
                equalizerName = withContext(Dispatchers.IO) {
                    EqualizerRepository.getInstance(player).getCurrentEqualizer(player).equalizerEntry.name
                }
                refreshValues()
            }
        }
    }

    override fun updateOptions(options: List<TvPlayerOption>) {
        if (service == null) return
        val selection = currentPosition()?.let { rows.getOrNull(it.row)?.options?.getOrNull(it.column) }
        val next = tvOptionRows(options.mapTo(mutableSetOf()) { it.kind })
        actions = options.associate { it.kind to it.action }
        val previous = rows
        if (previous != next) {
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize() = previous.size
                override fun getNewListSize() = next.size
                override fun areItemsTheSame(old: Int, new: Int) = previous[old].options.first() == next[new].options.first()
                override fun areContentsTheSame(old: Int, new: Int) = previous[old] == next[new]
            })
            rows = next
            diff.dispatchUpdatesTo(adapter)
        }
        refreshValues()
        if (rows.isEmpty()) return
        if (initialFocus || previous != next) {
            initialFocus = false
            val row = rows.indexOfFirst { selection in it.options }
            val target = if (row < 0) TvOptionPosition(0, 0)
                else TvOptionPosition(row, rows[row].options.indexOf(selection))
            moveTo(target)
        }
    }

    override fun hide() {
        service?.playlistManager?.apply {
            player.progress.removeObserver(progressObserver)
            abRepeatOn.removeObserver(stateObserver)
            videoStatsOn.removeObserver(stateObserver)
        }
        PlaybackService.playerSleepTime.removeObserver(sleepObserver)
        equalizer?.cancel()
        equalizer = null
        equalizerName = null
        focusTarget = null
        keys.reset()
        findFocus()?.let(TvEdgeBump::clear)
        service = null
        player = null
        click = null
        dismiss = null
    }

    override fun onDetachedFromWindow() {
        hide()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) focusPendingCard() else keys.reset()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (keys.intercept(event, ::move)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun focusSearch(focused: View, direction: Int): View {
        val next = super.focusSearch(focused, direction)
        return if (next != null && grid.findContainingViewHolder(next) != null) next else focused
    }

    private fun currentPosition(): TvOptionPosition? {
        val focused = findFocus() ?: return null
        val holder = grid.findContainingViewHolder(focused) as? OptionHolder ?: return null
        val row = holder.bindingAdapterPosition
        val column = holder.cards.indexOf(focused)
        return if (row in rows.indices && column in rows[row].options.indices) TvOptionPosition(row, column) else null
    }

    private fun move(direction: TvEdgeDirection): Boolean {
        val from = focusTarget ?: currentPosition()
        if (from == null) {
            if (rows.isNotEmpty()) moveTo(TvOptionPosition(0, 0))
            return true
        }
        val next = tvOptionNeighbor(rows, from, direction, quickColumn, layoutDirection == LAYOUT_DIRECTION_RTL)
        if (next == null) (findFocus() as? TvPlayerOptionCard)?.let { TvEdgeBump.play(it, direction) }
        else moveTo(next)
        return true
    }

    private fun moveTo(target: TvOptionPosition) {
        focusTarget = target
        if (focusPendingCard()) return
        val afterLayout = ViewHolderTask {
            if (focusTarget == target) grid.post { if (focusTarget == target) focusPendingCard() }
        }
        if (currentPosition() == null) grid.setSelectedPosition(target.row, afterLayout)
        else grid.setSelectedPositionSmooth(target.row, afterLayout)
    }

    private fun focusPendingCard(): Boolean {
        val target = focusTarget ?: return false
        if (!isShown || !hasWindowFocus() || grid.hasPendingAdapterUpdates()) return false
        val holder = grid.findViewHolderForAdapterPosition(target.row) as? OptionHolder ?: return false
        val card = holder.cards[target.column]
        if (!card.isLaidOut || card.isLayoutRequested) return false
        if (!card.hasFocus()) {
            if (card.isInTouchMode) card.requestFocusFromTouch() else card.requestFocus()
        }
        if (!card.hasFocus()) return false
        if (rows[target.row].quick) quickColumn = target.column
        focusTarget = null
        return true
    }

    override fun refreshValues() {
        val service = service ?: return
        val now = System.currentTimeMillis()
        val time = service.getTime()
        val chapterCount = if (Chapter in actions) service.getChapters(-1)?.size ?: 0 else 0
        values = TvPlaybackValues(
            rate = service.rate, repeat = service.repeatType,
            sleepEndMillis = PlaybackService.playerSleepTime.value?.timeInMillis?.takeIf { it > now },
            locked = player?.isLocked == true, chapterIndex = if (chapterCount > 0) service.chapterIdx else -1,
            chapterCount = chapterCount, timeMillis = time,
            abRepeat = service.playlistManager.abRepeatOn.value == true,
            equalizerEnabled = VLCOptions.getEqualizerEnabledState(context), equalizerName = equalizerName,
            passthrough = VLCOptions.isAudioDigitalOutputEnabled(Settings.getInstance(context)),
            shuffle = service.isShuffling, stats = service.playlistManager.videoStatsOn.value == true,
        )
        val title = service.title.orEmpty()
        val track = service.currentVideoTrack
        val specs = track?.let {
            val width = it.getWidth()
            val height = it.getHeight()
            val fps = it.getFrameRateNum()
            val denominator = it.getFrameRateDen()
            listOfNotNull(
                "${width}×$height".takeIf { width > 0 && height > 0 },
                if (fps > 0 && denominator > 0) context.getString(R.string.tv_options_fps, rateFormat.format(fps.toDouble() / denominator)) else null,
            ).joinToString(" · ")
        }.orEmpty()
        setLabel(R.id.tv_options_video_title, title)
        setLabel(R.id.tv_options_video_specs, specs)
        setLabel(R.id.tv_options_subtitle, listOf(title, specs).filter(String::isNotBlank).joinToString(" · "))
        val playback = context.getString(if (service.isPlaying) R.string.tv_options_playing else R.string.tv_options_paused)
        val chapter = valueText(values.state(Chapter).label).takeIf { values.chapterIndex in 0 until chapterCount }
        val speed = rateFormat.format(values.rate) + "×"
        setLabel(R.id.tv_options_playback, listOfNotNull(playback, chapter, speed.takeIf { values.rate != 1f }).joinToString(" · "))
        val duration = service.length
        setLabel(R.id.tv_options_position, if (duration > 0) "${formatTvOptionTime(time)} / ${formatTvOptionTime(duration)}" else formatTvOptionTime(time))
        findViewById<ProgressBar>(R.id.tv_options_progress).progress =
            if (duration > 0) (time.toDouble() / duration * 1000).toInt().coerceIn(0, 1000) else 0
        for (index in 0 until grid.childCount) {
            val holder = grid.getChildViewHolder(grid.getChildAt(index)) as OptionHolder
            rows.getOrNull(holder.bindingAdapterPosition)?.let(holder::render)
        }
    }

    private fun setLabel(id: Int, value: String) {
        findViewById<TextView>(id).apply {
            if (text != value) text = value
        }
    }

    private fun name(kind: TvPlayerOptionKind) = when (kind) {
        Speed -> context.getString(R.string.tv_options_speed)
        Repeat -> context.getString(R.string.tv_options_repeat)
        Sleep -> context.getString(R.string.tv_options_sleep)
        Lock -> context.getString(R.string.tv_options_lock)
        Passthrough -> context.getString(R.string.tv_options_passthrough)
        else -> actions.getValue(kind).title
    }

    private fun valueText(label: TvOptionLabel?): String? = when (label) {
        null -> null
        TvOptionLabel.Off -> context.getString(R.string.tv_options_off)
        TvOptionLabel.On -> context.getString(R.string.tv_options_on)
        TvOptionLabel.Speed -> rateFormat.format(values.rate) + "×"
        TvOptionLabel.SpeedOn -> context.getString(R.string.tv_options_speed_on, rateFormat.format(values.rate) + "×")
        TvOptionLabel.NoRepeat -> context.getString(R.string.tv_options_no_repeat)
        TvOptionLabel.RepeatOne -> context.getString(R.string.tv_options_repeat_one)
        TvOptionLabel.RepeatAll -> context.getString(R.string.tv_options_repeat_all)
        TvOptionLabel.SleepEnd -> values.sleepEndMillis?.let { DateFormat.getTimeFormat(context).format(it) }
        TvOptionLabel.Unlocked -> context.getString(R.string.tv_options_unlocked)
        TvOptionLabel.Locked -> context.getString(R.string.tv_options_locked)
        TvOptionLabel.Chapter -> context.getString(R.string.tv_options_chapter, values.chapterIndex + 1, values.chapterCount)
        TvOptionLabel.ChapterCount -> context.getString(R.string.tv_options_chapters, values.chapterCount)
        TvOptionLabel.Time -> formatTvOptionTime(values.timeMillis)
        TvOptionLabel.Equalizer -> values.equalizerName ?: context.getString(R.string.tv_options_on)
        TvOptionLabel.StatsOn -> context.getString(R.string.tv_options_stats_on)
    }

    private inner class OptionsAdapter : RecyclerView.Adapter<OptionHolder>() {
        init { setHasStableIds(true) }

        override fun getItemId(position: Int) = rows[position].options.first().ordinal.toLong()
        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position].quick) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OptionHolder {
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = parent.cinemaChildParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                clipChildren = false
                clipToPadding = false
            }
            return OptionHolder(row, quick = viewType == 1)
        }

        override fun onBindViewHolder(holder: OptionHolder, position: Int) = holder.bind(rows[position])
    }

    private inner class OptionHolder(root: LinearLayout, quick: Boolean) : RecyclerView.ViewHolder(root) {
        private val groupTitle = TextView(root.context).apply {
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(context.getColor(R.color.tv_player_copper_light))
            setPaddingRelative(dp(4f), dp(8f), dp(4f), dp(7f))
            ViewCompat.setAccessibilityHeading(this, true)
        }
        val cards = List(if (quick) 2 else 1) { TvPlayerOptionCard(root.context, quick) }

        init {
            root.addView(groupTitle)
            root.addView(LinearLayout(root.context).apply {
                id = rowAlignmentId
                clipChildren = false
                clipToPadding = false
                cards.forEachIndexed { index, card ->
                    addView(card, LinearLayout.LayoutParams(0, dp(if (quick) 59f else 41f), 1f).apply {
                        if (index > 0) marginStart = dp(9f)
                    })
                }
            })
        }

        fun bind(row: TvOptionRow) {
            groupTitle.visibility = if (row.heading == null) GONE else VISIBLE
            row.heading?.let {
                groupTitle.setText(when (it) {
                    TvOptionGroup.Progress -> R.string.tv_options_progress_group
                    TvOptionGroup.Audio -> R.string.tv_options_audio_group
                    TvOptionGroup.System -> R.string.tv_options_system_group
                })
            }
            cards.forEachIndexed { column, card ->
                val key = row.options.getOrNull(column)
                card.visibility = if (key == null) GONE else VISIBLE
                if (key != null) {
                    card.bind(name(key), actions.getValue(key).icon)
                    card.setOnClickListener { actions[key]?.let { click?.invoke(it) } }
                }
            }
            render(row)
        }

        fun render(row: TvOptionRow) {
            row.options.forEachIndexed { column, kind ->
                val state = values.state(kind)
                cards[column].render(state, valueText(state.label))
            }
        }
    }
}
