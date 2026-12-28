/*
 * ************************************************************************
 *  VideoGroupFolderActivity.kt
 * *************************************************************************
 * Copyright © 2025 VLC authors and VideoLAN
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

package org.videolan.television.ui

import org.videolan.television.ui.nativeview.installCinemaAmbient
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.AndroidEntryPoint
import org.videolan.medialibrary.interfaces.media.Folder
import org.videolan.medialibrary.interfaces.media.VideoGroup
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.KEY_FOLDER
import org.videolan.resources.KEY_GROUP
import org.videolan.resources.util.parcelable
import org.videolan.television.ui.nativeview.VideoGroupPage
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.vlc.gui.SecondaryActivity
import org.videolan.vlc.viewmodels.mobile.VideoGroupingType
import org.videolan.vlc.viewmodels.mobile.VideosViewModel

@AndroidEntryPoint
class VideoGroupFolderActivity : DefaultTvActivity() {
    private val shell: MainActivityViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val folder = intent.parcelable<Folder>(KEY_FOLDER)
        val group = intent.parcelable<VideoGroup>(KEY_GROUP)
        val parent = folder ?: group
        if (parent == null) {
            finish()
            return
        }
        val model = ViewModelProvider(this, VideosViewModel.Factory(this, VideoGroupingType.NONE, folder, group))
            .get(VideosViewModel::class.java)
        val page = VideoGroupPage(this, shell, model, parent, savedInstanceState)
        this.page = page
        setContentView(page.view)
        installCinemaAmbient(followMedia = true)
        page.start()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        page?.saveFocus(outState)
        super.onSaveInstanceState(outState)
    }

    private var page: VideoGroupPage? = null
}

fun Activity.openVideoGroupFolder(item: MediaLibraryItem) {
    val i = Intent(this, VideoGroupFolderActivity::class.java)
    if (item is Folder) i.putExtra(KEY_FOLDER, item)
    else if (item is VideoGroup) i.putExtra(KEY_GROUP, item)
    startActivityForResult(i, SecondaryActivity.ACTIVITY_RESULT_SECONDARY)
}
