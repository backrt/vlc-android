package org.videolan.vlc.gui.dialogs

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.dialogs.VideoTracksDialog.TrackType
import org.videolan.vlc.gui.dialogs.VideoTracksDialog.VideoTrackOption
import org.videolan.vlc.gui.dialogs.adapters.VlcTrack
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.view.TvPlayerDrawer
import org.videolan.vlc.gui.view.TvPlayerDrawerRow
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.drawerText
import org.videolan.vlc.gui.view.focusDrawerItem
import org.videolan.vlc.gui.view.tvPlayerDrawerList

internal class TvVideoTracksView(
    private val context: Context,
    onDismiss: () -> Unit,
    private val onOption: (VideoTrackOption) -> Unit,
    private val onTrack: (String, TrackType) -> Unit,
    initialTab: TrackType,
) {
    val root = TvPlayerDrawer(context, context.getText(R.string.tv_tracks_panel_title), 410, 32, onDismiss)
    private val close = context.tvModalButton(R.string.close) { onDismiss() }
    private val tabs = linkedMapOf(
        TrackType.AUDIO to context.tvModalButton(R.string.audio) { selectTab(TrackType.AUDIO) },
        TrackType.SPU to context.tvModalButton(R.string.subtitles) { selectTab(TrackType.SPU) },
        TrackType.VIDEO to context.tvModalButton(R.string.video) { selectTab(TrackType.VIDEO) },
    )
    private val tools = context.tvModalColumn()
    private val empty = context.drawerText("", 16f, R.color.tv_player_text_muted)
    private val list = context.tvPlayerDrawerList()
    private val adapter = TracksAdapter()
    private var currentTab = initialTab
    val initialFocus: View get() = tabs.getValue(currentTab)
    private var tracks = emptyMap<TrackType, List<VlcTrack>>()
    private var selected = emptyMap<TrackType, String>()
    private var renderer = false

    init {
        root.body.addTvModalSection(context.tvModalActions(*tabs.values.toTypedArray()))
        root.body.addTvModalSection(empty, 8)
        root.body.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = context.drawerPx(8)
        })
        root.body.addTvModalSection(tools, 8)
        root.body.addTvModalSection(context.tvModalActions(close), 8)
        list.adapter = adapter
        selectTab(currentTab)
    }

    fun render(tracks: Map<TrackType, List<VlcTrack>>, selected: Map<TrackType, String>, renderer: Boolean) {
        this.tracks = tracks
        this.selected = selected
        this.renderer = renderer
        val videoAvailable = TrackType.VIDEO in tracks
        tabs.getValue(TrackType.VIDEO).visibility = if (videoAvailable) View.VISIBLE else View.GONE
        selectTab(if (currentTab == TrackType.VIDEO && !videoAvailable) TrackType.SPU else currentTab)
    }

    private fun selectTab(type: TrackType) {
        val restoreRowFocus = list.hasFocus()
        currentTab = type
        tabs.forEach { (tab, button) ->
            button.isSelected = tab == currentTab
            button.applyTvModalButton(if (button.isSelected) TvModalAction.PRIMARY else TvModalAction.SECONDARY)
        }
        adapter.notifyDataSetChanged()
        val message = if (currentTab == TrackType.SPU && renderer) R.string.no_sub_renderer else R.string.tv_tracks_empty
        empty.setText(message)
        empty.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
        if (restoreRowFocus) {
            if (adapter.itemCount == 0) tabs.getValue(currentTab).requestFocus()
            else list.focusDrawerItem(tracks[currentTab].orEmpty().indexOfFirst { it.getId() == selected[currentTab] })
        }
        tools.removeAllViews()
        when (currentTab) {
            TrackType.AUDIO -> addOption(R.string.audio_delay, VideoTrackOption.AUDIO_DELAY)
            TrackType.SPU -> if (!renderer) {
                addOption(R.string.download_subtitles, VideoTrackOption.SUB_DOWNLOAD)
                addOption(R.string.subtitle_select, VideoTrackOption.SUB_PICK)
                addOption(R.string.spu_delay, VideoTrackOption.SUB_DELAY)
            }
            TrackType.VIDEO -> Unit
        }
    }

    private fun addOption(label: Int, option: VideoTrackOption) {
        val button = context.tvModalButton(label) { onOption(option) }
        button.applyTvModalButton()
        tools.addTvModalSection(button, if (tools.childCount == 0) 0 else InfuseTokens.MENU_ROW_GAP_DP)
    }

    private inner class TracksAdapter : RecyclerView.Adapter<TrackHolder>() {
        override fun getItemCount() = tracks[currentTab].orEmpty().size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            TrackHolder(TvPlayerDrawerRow(parent.context))

        override fun onBindViewHolder(holder: TrackHolder, position: Int) {
            val track = tracks.getValue(currentTab)[position]
            val id = track.getId()
            holder.row.bind(
                if (id == "-1") context.getText(R.string.disable_track) else track.getName(),
                null,
                id == selected[currentTab],
            )
            holder.row.setOnClickListener {
                val type = currentTab
                val index = holder.bindingAdapterPosition
                val chosen = tracks[type]?.getOrNull(index) ?: return@setOnClickListener
                val previous = tracks[type].orEmpty().indexOfFirst { it.getId() == selected[type] }
                selected = selected + (type to chosen.getId())
                onTrack(chosen.getId(), type)
                if (previous >= 0 && previous != index) notifyItemChanged(previous)
                if (index < itemCount) notifyItemChanged(index)
            }
        }
    }

    private class TrackHolder(val row: TvPlayerDrawerRow) : RecyclerView.ViewHolder(row)
}
