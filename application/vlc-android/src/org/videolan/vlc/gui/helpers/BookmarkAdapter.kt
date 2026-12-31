/*
 * ************************************************************************
 *  BookmarkAdapter.kt
 * *************************************************************************
 * Copyright © 2021 VLC authors and VideoLAN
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

package org.videolan.vlc.gui.helpers

import android.annotation.TargetApi
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity
import androidx.annotation.MainThread
import androidx.databinding.DataBindingUtil
import androidx.recyclerview.widget.RecyclerView
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.Bookmark
import org.videolan.resources.UPDATE_PAYLOAD
import org.videolan.tools.Settings
import org.videolan.vlc.R
import org.videolan.vlc.databinding.BookmarkItemBinding
import org.videolan.vlc.gui.DiffUtilAdapter
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.view.TvPlayerDrawerRow
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.drawerRowChrome
import org.videolan.vlc.util.LifecycleAwareScheduler

class BookmarkAdapter(val bookmarkManager: IBookmarkManager, private val useTvChrome: Boolean = false) :
    DiffUtilAdapter<Bookmark, BookmarkAdapter.ViewHolder>() {
    private var scheduler: LifecycleAwareScheduler? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        if (!useTvChrome) return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.bookmark_item, parent, false))
        val context = parent.context
        val row = TvPlayerDrawerRow(context)
        val more = ImageView(context).apply {
            drawerRowChrome()
            setImageResource(R.drawable.ic_more)
            imageTintList = InfuseSurfaceDrawables.controlText(context)
            contentDescription = context.getString(R.string.more_actions)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        val container = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = context.drawerPx(InfuseTokens.MENU_ROW_GAP_DP)
            }
            addView(row, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(more, LinearLayout.LayoutParams(context.drawerPx(44), context.drawerPx(44)).apply {
                marginStart = context.drawerPx(6)
            })
        }
        return ViewHolder(container, row, more)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val bookmark = getItemByPosition(position)
        holder.row?.bind(bookmark.title.orEmpty(), Tools.millisToString(bookmark.time))
        holder.binding?.apply {
            this.bookmark = bookmark
            executePendingBindings()
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        if (!useTvChrome && Settings.listTitleEllipsize == 4) scheduler = enableMarqueeEffect(recyclerView)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        scheduler?.cancelAction(MARQUEE_ACTION)
        super.onViewRecycled(holder)
    }

    override fun getItemCount() = dataset.size

    @MainThread
    override fun getItemByPosition(position: Int) = dataset[position]

    inner class ViewHolder @TargetApi(Build.VERSION_CODES.M)
    internal constructor(v: View, internal val row: TvPlayerDrawerRow? = null, more: View? = null) : RecyclerView.ViewHolder(v), MarqueeViewHolder {
        val binding: BookmarkItemBinding? = if (row == null) DataBindingUtil.bind(v) else null
        override val titleView: TextView get() = requireNotNull(binding).audioItemTitle

        init {
            binding?.holder = this
            row?.setOnClickListener { view ->
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) onClick(view, getItemByPosition(position))
            }
            more?.setOnClickListener { view ->
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) onMoreClick(view, getItemByPosition(position))
            }
        }

        fun onClick(@Suppress("UNUSED_PARAMETER") v: View, bookmark: Bookmark) {
            val position = bindingAdapterPosition
            if (position != RecyclerView.NO_POSITION) bookmarkManager.onBookmarkClick(position, bookmark)
        }

        fun onMoreClick(v: View, bookmark: Bookmark) {
            val position = bindingAdapterPosition
            if (position != RecyclerView.NO_POSITION) bookmarkManager.onPopupMenu(v, position, bookmark)
        }
    }

    interface IBookmarkManager {
        fun onPopupMenu(view: View, position: Int, bookmark: Bookmark?)
        fun onBookmarkClick(position: Int, bookmark: Bookmark)
    }

    override fun createCB(): DiffCallback<Bookmark> = object : DiffCallback<Bookmark>() {
        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
            oldList[oldItemPosition].title == newList[newItemPosition].title &&
                    oldList[oldItemPosition].time == newList[newItemPosition].time

        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            return try {
                 oldList[oldItemPosition] == newList[newItemPosition]
            } catch (e: Exception) {
                false
            }
        }

        override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int) = arrayListOf(
            UPDATE_PAYLOAD
        )
    }
}
