/*****************************************************************************
 * StorageProvider.kt
 *****************************************************************************
 * Copyright © 2018 VLC authors and VideoLAN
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
 *****************************************************************************/

package org.videolan.vlc.providers

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.MediaBrowser
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.media.Storage
import org.videolan.resources.AndroidDevices
import org.videolan.resources.AppContextProvider
import org.videolan.tools.livedata.LiveDataset
import org.videolan.vlc.R
import org.videolan.vlc.repository.DirectoryRepository
import java.io.File

class StorageProvider(context: Context, dataset: LiveDataset<MediaLibraryItem>, url: String?) : FileBrowserProvider(context, dataset, url, false, sort = Medialibrary.SORT_FILENAME, desc = false) {

    init {
        // BrowserModel survives recreation. Reuse the parsed directory counts without rescanning.
        AppContextProvider.localeVersions.drop(1).onEach {
            val items = dataset.value
            items.filterIsInstance<Storage>().forEach { storage ->
                storage.description = cachedChildCount(storage)?.let { count -> getDescription(count, 0) }
                if (url == null) storage.localizeRoot()
            }
            // The most recent update is also replayed independently of the dataset.
            descriptionUpdate.value?.first?.let { index ->
                items.getOrNull(index)?.let { descriptionUpdate.value = index to it.description.orEmpty() }
            }
            dataset.value = items
        }.launchIn(this)
    }

    private fun Storage.localizeRoot() {
        if (uri.scheme == "file" && uri.path == AndroidDevices.EXTERNAL_PUBLIC_DIRECTORY)
            name = AppContextProvider.appContext.getString(R.string.internal_memory)
    }

    // the ML doesn't index hidden files. no need to display them here
    override fun getFlags(interact: Boolean) = if (interact) MediaBrowser.Flag.NoSlavesAutodetect else 0

    override suspend fun browseRootImpl() {
        val storagesList = withContext(Dispatchers.IO) {
            val storages = DirectoryRepository.getInstance(context).getMediaDirectories()
            val customDirectories = DirectoryRepository.getInstance(context).getCustomDirectories()
            var storage: Storage
            val storagesList = ArrayList<MediaLibraryItem>()
            for (mediaDirLocation in storages) {
                if (mediaDirLocation.isEmpty()) continue
                val file = File(mediaDirLocation)
                if (!file.exists() || !file.canRead()) continue
                storage = Storage(Uri.fromFile(file))
                storagesList.add(storage)
            }
            customLoop@ for (customDir in customDirectories) {
                for (mediaDirLocation in storages) {
                    if (mediaDirLocation.isEmpty()) continue
                    if (customDir.path.startsWith(mediaDirLocation)) continue@customLoop
                }
                storage = Storage(customDir.path.toUri())
                storagesList.add(storage)
            }
            storagesList
        }
        storagesList.filterIsInstance<Storage>().forEach { it.localizeRoot() }
        dataset.value = storagesList
    }

    override fun getDescription(folderCount: Int, mediaFileCount: Int): String {
        val res = AppContextProvider.appResources
        return if (folderCount > 0) res.getQuantityString(R.plurals.subfolders_quantity, folderCount, folderCount)
        else res.getString(R.string.nosubfolder)
    }

    override suspend fun findMedia(media: IMedia) = media.takeIf { it.isStorage() }?.let { Storage(it.uri) }

    override fun computeHeaders(value: List<MediaLibraryItem>) {}
}

private fun IMedia.isStorage() = type == IMedia.Type.Directory
