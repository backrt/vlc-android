/**
 * **************************************************************************
 * PickTimeFragment.java
 * ****************************************************************************
 * Copyright © 2015 VLC authors and VideoLAN
 *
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
 * ***************************************************************************
 */
package org.videolan.vlc.gui.dialogs

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.widget.NestedScrollView
import androidx.databinding.DataBindingUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
import org.videolan.medialibrary.Tools
import org.videolan.vlc.R
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.databinding.ChapterListItemBinding
import org.videolan.vlc.gui.view.TvPlayerDrawer
import org.videolan.vlc.gui.view.TvPlayerDrawerRow
import org.videolan.vlc.gui.view.focusDrawerItem
import org.videolan.vlc.gui.view.tvPlayerDrawerList
import org.videolan.vlc.util.TextUtils

class SelectChapterDialog : PlaybackBottomSheetDialogFragment(), IOnChapterSelectedListener {

    companion object {

        fun newInstance(): SelectChapterDialog {
            return SelectChapterDialog()
        }
    }

    private lateinit var chapterList: RecyclerView
    private lateinit var chapterAdapter: ChapterAdapter
    private lateinit var nestedScrollView: NestedScrollView
    private var tvChapters: TvChapterAdapter? = null
    private val infuse get() = requireActivity() !is VideoPlayerActivity
    override val cinemaTvDialog = true
    override val floatingTvPanel = true

    override fun initialFocusedView(): View = chapterList

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View? {
        if (useCinemaTvDialog) {
            val context = inflater.context
            val drawer = TvPlayerDrawer(context, getString(R.string.go_to_chapter), onDismiss = ::dismiss)
            if (infuse) drawer.applyTvModalPanel(usesWindowBackdrop = true)
            chapterList = context.tvPlayerDrawerList().apply { if (infuse) applyTvModalGroup() }
            drawer.body.addView(chapterList, LinearLayout.LayoutParams(-1, -1))
            return drawer
        }
        val view = inflater.inflate(R.layout.dialog_select_chapter, container, false)
        chapterList = view.findViewById(R.id.chapter_list)
        nestedScrollView = view.findViewById(R.id.chapter_nested_scroll)

        return view
    }

    private fun initChapterList() {
        val svc = playbackService ?: return
        val chapters = svc.getChapters(-1)
        if (chapters == null || chapters.size <= 1) {
            dismiss()
            return
        }

        val chapterData = ArrayList<Chapter>()

        for (i in chapters.indices) {
            val name: String = TextUtils.formatChapterTitle(requireActivity(), i + 1, chapters[i].name)
            chapterData.add(Chapter(name, Tools.millisToString(chapters[i].timeOffset)))
        }

        if (useCinemaTvDialog) {
            val current = svc.chapterIdx
            val existing = tvChapters
            if (existing?.chapters == chapterData) {
                existing.select(current)
                return
            }
            val adapter = TvChapterAdapter(chapterData, current)
            tvChapters = adapter
            chapterList.adapter = adapter
            chapterList.focusDrawerItem(chapterFocusIndex(current, chapterData.size))
            return
        }
        chapterAdapter = ChapterAdapter(chapterData, svc.chapterIdx, this)

        chapterList.layoutManager = object : LinearLayoutManager(activity, VERTICAL, false) {
            override fun onLayoutCompleted(state: RecyclerView.State?) {
                super.onLayoutCompleted(state)
                svc.chapterIdx.let { position ->
                    //we cannot scroll the recyclerview as its height is wrap_content. We scroll the nestedScrollView instead
                    findViewByPosition(position)?.apply {
                        nestedScrollView.smoothScrollTo(0, y.toInt())
                        requestFocusFromTouch()
                    }
                }
            }
        }
        ViewCompat.setNestedScrollingEnabled(chapterList, false)
        chapterList.adapter = chapterAdapter
    }

    override fun onChapterSelected(position: Int) {
        playbackService?.chapterIdx = position
        dismiss()
    }

    override fun onServiceAvailable() {
        initChapterList()
    }

    override fun onMediaChanged() {
        initChapterList()
        if (!useCinemaTvDialog && ::chapterAdapter.isInitialized) {
            playbackService?.let { chapterAdapter.updateSelectedIndex(it.chapterIdx) }
            chapterList.requestLayout()
        }
    }

    override fun onDestroyView() {
        tvChapters = null
        super.onDestroyView()
    }

    override fun allowRemote() = useCinemaTvDialog

    override fun getDefaultState(): Int {
        return STATE_EXPANDED
    }

    override fun needToManageOrientation(): Boolean {
        return true
    }


    data class Chapter(val name: String, val time: String)

    private inner class TvChapterAdapter(val chapters: List<Chapter>, private var current: Int) :
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = chapters.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val row = TvPlayerDrawerRow(parent.context, infuse = infuse)
            return object : RecyclerView.ViewHolder(row) {
                init {
                    row.setOnClickListener {
                        val position = bindingAdapterPosition
                        if (position != RecyclerView.NO_POSITION) onChapterSelected(position)
                    }
                }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val chapter = chapters[position]
            (holder.itemView as TvPlayerDrawerRow).bind(chapter.name, chapter.time, selected = position == current)
        }

        fun select(position: Int) {
            if (position == current) return
            val former = current
            current = position
            if (former in chapters.indices) notifyItemChanged(former)
            if (position in chapters.indices) notifyItemChanged(position)
        }
    }

    inner class ChapterAdapter(private val chapters: List<Chapter>, private var selectedIndex: Int, private val listener: IOnChapterSelectedListener) : RecyclerView.Adapter<ChapterViewHolder>() {

        override fun onBindViewHolder(holder: ChapterViewHolder, position: Int) {
            holder.binding.chapter = chapters[position]
            holder.binding.selected = selectedIndex == position
            holder.binding.executePendingBindings()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChapterViewHolder {
            val binding = DataBindingUtil.inflate(LayoutInflater.from(parent.context), R.layout.chapter_list_item, parent, false) as ChapterListItemBinding
            return ChapterViewHolder(binding, listener)
        }

        override fun getItemCount(): Int {
            return chapters.size
        }

        fun updateSelectedIndex(newIndex: Int) {
            val oldIndex = selectedIndex
            selectedIndex = newIndex
            notifyItemChanged(oldIndex)
            notifyItemChanged(newIndex)
        }
    }

    inner class ChapterViewHolder(var binding: ChapterListItemBinding, private val listener: IOnChapterSelectedListener) : RecyclerView.ViewHolder(binding.root) {

        init {
            binding.holder = this
        }

        fun onClick(@Suppress("UNUSED_PARAMETER") v: View) {
            listener.onChapterSelected(layoutPosition)
        }
    }
}

internal fun chapterFocusIndex(current: Int, chapterCount: Int): Int =
    if (current in 0 until chapterCount) current else 0

interface IOnChapterSelectedListener {
    fun onChapterSelected(position: Int)
}




