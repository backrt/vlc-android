/*
 * *************************************************************************
 *  StorageBrowserAdapter.java
 * **************************************************************************
 *  Copyright © 2015 VLC authors and VideoLAN
 *  Author: Geoffrey Métais
 *
 *  This program is free software; you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation; either version 2 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program; if not, write to the Free Software
 *  Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 *  ***************************************************************************
 */

package org.videolan.vlc.gui.browser

import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.tv.glass.TvFrostedGlassDrawable
import android.content.Context
import android.graphics.Rect
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.core.content.ContextCompat
import androidx.databinding.ViewDataBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.media.Storage
import org.videolan.resources.AndroidDevices
import org.videolan.tools.containsPath
import org.videolan.tools.removeFileScheme
import org.videolan.tools.stripTrailingSlash
import org.videolan.vlc.MediaParsingService
import org.videolan.vlc.R
import org.videolan.vlc.gui.SecondaryActivity
import org.videolan.vlc.gui.helpers.MedialibraryUtils
import org.videolan.vlc.gui.helpers.ThreeStatesCheckbox
import org.videolan.vlc.repository.DirectoryRepository
import org.videolan.vlc.util.getDescriptionSpan
import org.videolan.vlc.util.isSchemeFile

class StorageBrowserAdapter(browserContainer: BrowserContainer<MediaLibraryItem>) : BaseBrowserAdapter(browserContainer) {

    private val tvStorage = (browserContainer.containerActivity() as? SecondaryActivity)?.tvLibraryFolders == true
    private var mediaDirsLocation: MutableList<String> = mutableListOf()
    private lateinit var customDirsLocation: List<String>
    var bannedFolders: List<String> = listOf()
    private var updateJob : Job? = null

    private val tvSpacing = object : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val gap = parent.context.storagePx(3)
            outRect.set(0, gap, 0, gap)
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        if (tvStorage) {
            recyclerView.applyTvStorageList()
            recyclerView.addItemDecoration(tvSpacing)
        }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        recyclerView.removeItemDecoration(tvSpacing)
        super.onDetachedFromRecyclerView(recyclerView)
    }

    init {
        updateMediaDirs(browserContainer.containerActivity())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder<ViewDataBinding> =
        super.onCreateViewHolder(parent, viewType).also { holder ->
            if (tvStorage && holder is MediaViewHolder) applyTvStorageRow(holder.bindingContainer)
        }

    private fun applyTvStorageRow(row: BrowserItemBindingContainer) {
        val view = row.container
        val context = view.context
        view.applyTvStorageChevron()
        view.minimumHeight = context.storagePx(52)
        view.setPaddingRelative(context.storagePx(8), 0, context.storagePx(30), 0)
        val checkbox = row.browserCheckbox
        checkbox.tvStoragePalette = true
        checkbox.setContentDescription(context.getString(R.string.tv_storage_select_folder))
        checkbox.isFocusable = true
        checkbox.applyTvStorageFocus(8)
        val ban = row.banIcon
        ban.applyTvStorageFocus(8, TvGlassLevel.BUTTON)
        ban.imageTintList = TvFrostedGlass.buttonText(context.getColor(R.color.tv_player_text_muted))
        row.moreIcon.applyTvStorageFocus(8, TvGlassLevel.BUTTON)
        row.moreIcon.imageTintList = TvFrostedGlass.buttonText()

        view.setOnKeyListener { _, key, event ->
            moveStorageFocus(view, key, event, forward = true) {
                checkbox.takeIf(View::isEnabled) ?: ban.takeIf(View::isShown) ?: row.moreIcon.takeIf(View::isShown)
            }
        }
        checkbox.setOnKeyListener { _, key, event ->
            moveStorageFocus(view, key, event, forward = false) { view } ||
                moveStorageFocus(view, key, event, forward = true) { ban.takeIf(View::isShown) ?: row.moreIcon.takeIf(View::isShown) }
        }
        ban.setOnKeyListener { _, key, event ->
            moveStorageFocus(view, key, event, forward = false) { checkbox.takeIf(View::isEnabled) ?: view } ||
                moveStorageFocus(view, key, event, forward = true) { row.moreIcon.takeIf(View::isShown) }
        }
        row.moreIcon.setOnKeyListener { _, key, event ->
            moveStorageFocus(view, key, event, forward = false) {
                ban.takeIf(View::isShown) ?: checkbox.takeIf(View::isEnabled) ?: view
            }
        }
    }

    override fun onBindViewHolder(holder: ViewHolder<ViewDataBinding>, position: Int) {
        val vh = holder as MediaViewHolder
        vh.job = launch {
            var storage = getItemByPosition(position)
            val title = storage.title
            if (storage.itemType == MediaLibraryItem.TYPE_MEDIA) storage = Storage((storage as MediaWrapper).uri)
            val uri = (storage as Storage).uri
            var storagePath = if (uri.scheme.isSchemeFile()) uri.path ?: "" else Uri.decode(uri.toString())
            if (!storagePath.endsWith("/")) storagePath += "/"
            if (storage.title.isNullOrBlank()) storage.title = title
            vh.bindingContainer.setItem(storage)
            vh.bindingContainer.setIsTv(AndroidDevices.isTv || tvStorage)
            updateJob?.join()
            if (updateJob?.isCancelled == true) return@launch
            val hasContextMenu = customDirsLocation.contains(storagePath.stripTrailingSlash()) && !multiSelectHelper.inActionMode
            val checked = browserContainer.scannedDirectory || mediaDirsLocation.containsPath(storagePath)
            vh.bindingContainer.setHasContextMenu(hasContextMenu)
            val banned = MedialibraryUtils.isBanned(uri, bannedFolders)
            val bannedParent = banned && !MedialibraryUtils.isStrictlyBanned(uri, bannedFolders)

            vh.bindingContainer.setIsBanned(banned)
            vh.bindingContainer.setIsBannedByParent(bannedParent)
            when {
                banned -> vh.bindingContainer.browserCheckbox.state = ThreeStatesCheckbox.STATE_UNCHECKED
                checked -> vh.bindingContainer.browserCheckbox.state = ThreeStatesCheckbox.STATE_CHECKED
                hasDiscoveredChildren(storagePath) -> vh.bindingContainer.browserCheckbox.state = ThreeStatesCheckbox.STATE_PARTIAL
                else -> vh.bindingContainer.browserCheckbox.state = ThreeStatesCheckbox.STATE_UNCHECKED
            }
            vh.bindingContainer.setCheckEnabled(!browserContainer.scannedDirectory)
            if (tvStorage) {
                val row = vh.bindingContainer
                val context = vh.itemView.context
                row.binding.executePendingBindings()
                // The shared row binding applies its phone background during the first bind.
                if (row.container.background !is TvFrostedGlassDrawable) row.container.applyTvStorageFocus(12)
                row.moreIcon.isFocusable = hasContextMenu
                row.title.setTextColor(context.getColor(if (banned) R.color.tv_player_text_weak else R.color.tv_player_text))
                row.text.setTextColor(context.getColor(R.color.tv_player_text_muted))
            }
            if ((AndroidDevices.isTv || tvStorage) && !browserContainer.isRootDirectory) {
                vh.bindingContainer.banIcon.visibility = View.VISIBLE
                itemFocusChanged(vh.bindingAdapterPosition, vh.itemView.hasFocus(), vh.bindingContainer)
            }
        }
    }

    override fun onBindViewHolder(holder: ViewHolder<ViewDataBinding>, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads[0] is CharSequence) {
            if (!MedialibraryUtils.isBanned((getItemByPosition(position) as Storage).uri, bannedFolders)) {
                (holder as MediaViewHolder).bindingContainer.text.visibility = View.VISIBLE
                holder.bindingContainer.text.text = (payloads[0] as CharSequence).getDescriptionSpan(holder.bindingContainer.text.context)
            }
        } else super.onBindViewHolder(holder, position, payloads)
    }

    /**
     * Manages the item visibility on focus changes
     *
     * @param position the item position
     * @param hasFocus true if the item has focus
     * @param bindingContainer the [BrowserItemBindingContainer] associated with the item
     */

    override fun itemFocusChanged(position: Int, hasFocus: Boolean, bindingContainer: BrowserItemBindingContainer) {
        if (!AndroidDevices.isTv && !tvStorage) return
        if (browserContainer.isRootDirectory) return
        if (position < 0 || position > itemCount - 1) return
        val uri = (getItemByPosition(position) as Storage).uri.toString()
        val banned = MedialibraryUtils.isBanned(uri, bannedFolders)
        val context = bindingContainer.container.context
        val bannedParent = banned && !MedialibraryUtils.isStrictlyBanned(uri, bannedFolders)
        val alpha = when {
            banned || bannedParent -> 1F
            hasFocus -> 1F
            else ->0F
        }

        if (tvStorage) bindingContainer.banIcon.alpha = 1f else bindingContainer.banIcon.animate().alpha(alpha)
        bindingContainer.banIcon.setImageDrawable( ContextCompat.getDrawable(context, if (banned || bannedParent) R.drawable.ic_banned else R.drawable.ic_ban))
        if (tvStorage) bindingContainer.banIcon.contentDescription =
            context.getString(if (banned || bannedParent) R.string.tv_storage_include_folder else R.string.group_ban_folder)
    }

    override fun onViewRecycled(holder: ViewHolder<ViewDataBinding>) {
        (holder as MediaViewHolder).apply {
            job?.cancel()
            job = null
        }
        super.onViewRecycled(holder)
    }

    private fun hasDiscoveredChildren(path: String): Boolean {
        for (directory in mediaDirsLocation) if (directory.startsWith(path)) return true
        return false
    }

    suspend fun updateListState(context: Context) {
        updateMediaDirs(context)
        updateJob?.join()
        if (updateJob?.isCancelled == false) notifyItemRangeChanged(0, itemCount)
    }

    fun updateMediaDirs(context: Context) {
        mediaDirsLocation.clear()

        updateJob = launch {
            val folders = if (!Medialibrary.getInstance().isInitiated) {
                MediaParsingService.preselectedStorages.toTypedArray()
            } else {
                withContext(Dispatchers.IO) { Medialibrary.getInstance().foldersList }
            }

            folders.forEach {
                mediaDirsLocation.add(Uri.decode(it.removeFileScheme()))
            }
            customDirsLocation = DirectoryRepository.getInstance(context).getCustomDirectories().map { it.path }
        }
    }

    override fun checkBoxAction(v: View, mrl: String) {
        browserContainer.getStorageDelegate()?.checkBoxAction(v, mrl)
    }
}

internal fun isStorageFocusKey(key: Int, rtl: Boolean, forward: Boolean): Boolean =
    key == if (forward != rtl) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT

private inline fun moveStorageFocus(row: View, key: Int, event: KeyEvent, forward: Boolean, destination: () -> View?): Boolean {
    if (!isStorageFocusKey(key, row.layoutDirection == View.LAYOUT_DIRECTION_RTL, forward)) return false
    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) destination()?.requestFocus()
    return true
}
