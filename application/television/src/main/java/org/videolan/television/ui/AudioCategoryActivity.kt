/*
 * ************************************************************************
 *  AudioCategoryActivity.kt
 * *************************************************************************
 * Copyright © 2026 VLC authors and VideoLAN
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
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.AndroidEntryPoint
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.util.parcelable
import org.videolan.television.ui.nativeview.AudioCategoryPage
import org.videolan.television.util.EXTRA_ITEM
import org.videolan.vlc.viewmodels.mobile.AlbumSongsViewModel

@AndroidEntryPoint
class AudioCategoryActivity : DefaultTvActivity() {
    private var page: AudioCategoryPage? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val item = intent.parcelable<MediaLibraryItem>(EXTRA_ITEM)
        if (item == null) {
            finish()
            return
        }
        val model = ViewModelProvider(this, AlbumSongsViewModel.Factory(this, item)).get(AlbumSongsViewModel::class.java)
        val category = AudioCategoryPage(this, item, model, savedInstanceState)
        page = category
        setContentView(category.view)
        installCinemaAmbient(followMedia = true)
        category.start()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!category.returnToHeader()) finish()
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        page?.saveFocus(outState)
        super.onSaveInstanceState(outState)
    }
}
