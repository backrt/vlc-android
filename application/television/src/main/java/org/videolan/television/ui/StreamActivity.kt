/*
 * ************************************************************************
 *  StreamActivity.kt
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
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import dagger.hilt.android.AndroidEntryPoint
import org.videolan.resources.BROWSER_TYPE
import org.videolan.resources.HEADER_STREAM
import org.videolan.television.ui.nativeview.StreamPaneView
import org.videolan.television.ui.nativeview.dp
import org.videolan.vlc.viewmodels.StreamsModel

@AndroidEntryPoint
class StreamActivity : DefaultTvActivity() {
    private val streams by viewModels<StreamsModel> { StreamsModel.Factory(this) }
    private var streamPane: StreamPaneView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getLongExtra(BROWSER_TYPE, -1) != HEADER_STREAM) {
            finish()
            return
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        val pane = StreamPaneView(this).apply { setPaddingRelative(dp(48), dp(40), dp(48), dp(24)) }
        streamPane = pane
        savedInstanceState?.getBundle(StreamPaneState)?.let(pane::restoreState)
        setContentView(pane)
        installCinemaAmbient()
        pane.bind(this, this, streams)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!pane.dismissEditor()) finish()
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        streamPane?.let { outState.putBundle(StreamPaneState, it.saveState()) }
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val StreamPaneState = "stream_pane_state"
    }
}
