/*
 * ************************************************************************
 *  VideoStatsDelegate.kt
 * *************************************************************************
 * Copyright © 2020 VLC authors and VideoLAN
 * Author: Nicolas POMEPUY
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 * **************************************************************************
 *
 *
 */

package org.videolan.vlc.gui.video

import android.content.res.Configuration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.doOnLayout
import androidx.core.widget.NestedScrollView
import org.videolan.libvlc.Media
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.liveplotgraph.LineGraph
import org.videolan.liveplotgraph.PlotView
import org.videolan.liveplotgraph.PlotViewDataChangeListener
import org.videolan.tools.dp
import org.videolan.tools.readableSize
import org.videolan.vlc.R
import org.videolan.vlc.databinding.PlayerHudBinding
import org.videolan.vlc.getAllTracks
import org.videolan.vlc.gui.helpers.UiTools.isTablet
import org.videolan.vlc.gui.tvUiContext
import org.videolan.vlc.gui.view.TvPlayerDrawer
import org.videolan.vlc.gui.view.drawerFocusRing
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.drawerText
import org.videolan.vlc.util.LocaleUtil

class VideoStatsDelegate(private val player: VideoPlayerActivity, val scrolling: () -> Unit, val idle: () -> Unit) {
    private var lastMediaUri: Uri? = null
    private var started = false
    private val plotHandler = Handler(Looper.getMainLooper())
    private var firstTimecode = 0L
    private var binding: PlayerHudBinding? = null
    private var plot: PlotView? = null
    private var tracks: LinearLayout? = null
    private var tvDrawer: TvPlayerDrawer? = null
    private lateinit var constraintSet: ConstraintSet
    private lateinit var constraintSetLarge: ConstraintSet
    internal val tvVisible get() = tvDrawer != null

    fun stop() {
        started = false
        plotHandler.removeCallbacks(runnable)
        plot?.clear()
        tracks?.removeAllViews()
        lastMediaUri = null
        binding?.statsContainer?.visibility = View.GONE
        tvDrawer?.let {
            it.unmount()
            tvDrawer = null
            plot = null
            tracks = null
        }
    }

    fun start() {
        if (started || plot == null) return
        started = true
        firstTimecode = System.currentTimeMillis()
        binding?.statsContainer?.visibility = View.VISIBLE
        plotHandler.post(runnable)
    }

    internal fun showTv(onDismiss: () -> Unit) {
        if (tvDrawer != null) return
        val host = player.findViewById<FrameLayout>(android.R.id.content) ?: return
        val context = player.tvUiContext()
        val drawer = TvPlayerDrawer(context, player.getString(R.string.video_information), widthDp = 352, marginDp = 48,
            onDismiss = onDismiss)
        val chart = LayoutInflater.from(context).inflate(R.layout.tv_player_stats_chart, drawer.body, false) as LinearLayout
        chart.background = context.getDrawable(R.drawable.tv_glass_card_normal)
        val graph = chart.findViewById<PlotView>(R.id.tv_stats_plot)
        addBitrateLines(graph, R.color.tv_player_copper, R.color.tv_player_text_muted)
        val readouts = graph.data.associate { line ->
            val value = context.drawerText("—", 13f)
            chart.addView(LinearLayout(context).apply {
                addView(context.drawerText(line.title, 13f).apply { setTextColor(line.color) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(value)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.drawerPx(3) })
            line.index to value
        }
        graph.addListener(object : PlotViewDataChangeListener {
            override fun onDataChanged(data: List<Pair<LineGraph, String>>) {
                data.forEach { (line, value) ->
                    if (line.data.isNotEmpty()) readouts[line.index]?.text = value
                }
            }
        })
        plot = graph
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        content.addView(chart)
        tracks = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        content.addView(tracks)
        val scroll = ScrollView(context).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            contentDescription = context.getString(R.string.video_information)
            drawerFocusRing()
            setPadding(context.drawerPx(4), context.drawerPx(4), context.drawerPx(4), context.drawerPx(4))
            addView(content)
        }
        drawer.body.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        tvDrawer = drawer
        drawer.mount(host)
        scroll.doOnLayout { if (tvVisible) scroll.requestFocus() }
        start()
    }

    fun initPlotView(binding: PlayerHudBinding) {
        if (this.binding === binding) return
        this.binding = binding
        plot = binding.plotView
        tracks = binding.infoGrids
        constraintSet = ConstraintSet().apply { clone(binding.statsScrollviewContent) }
        constraintSetLarge = ConstraintSet().apply {
            clone(binding.statsScrollviewContent)
            connect(R.id.stats_graphs, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP)
            clear(R.id.info_grids, ConstraintSet.END)
            connect(R.id.info_grids, ConstraintSet.END, R.id.stats_graphs, ConstraintSet.START)
            connect(R.id.stats_graphs, ConstraintSet.START, R.id.info_grids, ConstraintSet.END)
        }
        binding.statsScrollview.scrollState({ idle() }, { scrolling() })
        addBitrateLines(binding.plotView, R.color.material_blue, R.color.material_pink)
        onConfigurationChanged()
    }

    private fun addBitrateLines(view: PlotView, demuxColor: Int, inputColor: Int) {
        val context = view.context
        view.addLine(LineGraph(StatIndex.DEMUX_BITRATE.ordinal, context.getString(R.string.demux_bitrate), context.getColor(demuxColor)))
        view.addLine(LineGraph(StatIndex.INPUT_BITRATE.ordinal, context.getString(R.string.input_bitrate), context.getColor(inputColor)))
    }

    private val runnable = object : Runnable {
        override fun run() {
            if (!started) return
            val media = player.service?.mediaplayer?.media
            try {
                if (media is Media) updateMedia(media)
            } finally {
                media?.release()
                if (started) plotHandler.postDelayed(this, 300)
            }
        }
    }

    private fun updateMedia(media: Media) {
        val stats = media.stats
        val elapsed = System.currentTimeMillis() - firstTimecode
        stats?.demuxBitrate?.let { plot?.addData(StatIndex.DEMUX_BITRATE.ordinal, elapsed to it * 8 * 1024) }
        stats?.inputBitrate?.let { plot?.addData(StatIndex.INPUT_BITRATE.ordinal, elapsed to it * 8 * 1024) }
        if (lastMediaUri == media.uri) return
        val allTracks = media.getAllTracks()
        if (allTracks.isEmpty()) return
        lastMediaUri = media.uri
        tracks?.apply {
            removeAllViews()
            allTracks.forEach { track ->
                val title = player.getString(when (track.type) {
                    IMedia.Track.Type.Video -> R.string.video
                    IMedia.Track.Type.Audio -> R.string.audio
                    IMedia.Track.Type.Text -> R.string.text
                    else -> R.string.unknown
                })
                val details = trackDetails(track)
                if (tvVisible) addTvTrack(this, title, details) else addPhoneTrack(this, title, details)
            }
        }
    }

    private fun trackDetails(track: IMedia.Track): List<Pair<String, String>> = buildList {
        if (track.bitrate > 0) add(player.getString(R.string.bitrate) to player.getString(R.string.bitrate_value, track.bitrate.toLong().readableSize()))
        add(player.getString(R.string.codec) to track.codec.orEmpty())
        track.language?.takeUnless { it.equals("und", ignoreCase = true) }?.let {
            add(player.getString(R.string.language) to LocaleUtil.getLocaleName(it))
        }
        when (track) {
            is IMedia.AudioTrack -> {
                add(player.getString(R.string.channels) to track.channels.toString())
                add(player.getString(R.string.track_samplerate) to player.getString(R.string.track_samplerate_value, track.rate))
            }
            is IMedia.VideoTrack -> {
                if (track.width > 0 && track.height > 0)
                    add(player.getString(R.string.resolution) to player.getString(R.string.resolution_value, track.width, track.height))
                val rate = track.frameRateNum / track.frameRateDen.toDouble()
                if (rate.isFinite()) add(player.getString(R.string.framerate) to player.getString(R.string.framerate_value, rate))
            }
        }
    }

    private fun addTvTrack(container: LinearLayout, heading: String, details: List<Pair<String, String>>) {
        val context = container.context
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.tv_glass_card_normal)
            setPaddingRelative(context.drawerPx(12), context.drawerPx(7), context.drawerPx(12), context.drawerPx(7))
            addView(context.drawerText(heading, 16f, R.color.tv_player_copper))
            details.forEach { (label, value) ->
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(context.drawerText(label, 13f, R.color.tv_player_text_muted), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(context.drawerText(value, 14f).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, -2, 1f))
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.drawerPx(3) })
            }
        }
        container.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.drawerPx(8) })
    }

    private fun addPhoneTrack(container: LinearLayout, heading: String, details: List<Pair<String, String>>) {
        val accent = TypedValue()
        player.theme.resolveAttribute(R.attr.colorPrimary, accent, true)
        container.addView(TextView(player, null, R.style.TextAppearance_MaterialComponents_Headline2).apply {
            setTextColor(accent.data)
            text = heading
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = 8.dp; bottomMargin = 4.dp })
        container.addView(GridLayout(player).apply {
            columnCount = 2
            details.forEach { (label, value) ->
                addView(TextView(player, null, R.style.TextAppearance_MaterialComponents_Subtitle1).apply { text = label })
                addView(TextView(player).apply { text = value }, GridLayout.LayoutParams().apply { marginStart = 4.dp })
            }
        })
    }

    fun onConfigurationChanged() {
        val content = binding?.statsScrollviewContent ?: return
        val wide = player.isTablet() || player.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        (if (wide) constraintSetLarge else constraintSet).applyTo(content)
    }
}

enum class StatIndex {
    INPUT_BITRATE, DEMUX_BITRATE
}

inline fun NestedScrollView.scrollState(crossinline idle: () -> Unit, crossinline scrolling: () -> Unit) {
    setOnTouchListener { _, event ->
        when (event.action) {
            MotionEvent.ACTION_SCROLL, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_DOWN -> scrolling()
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> idle()
        }
        false
    }
}
