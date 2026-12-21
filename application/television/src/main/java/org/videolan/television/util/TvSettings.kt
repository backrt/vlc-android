/*
 * ************************************************************************
 *  TvSettings.kt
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

package org.videolan.television.util

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.lifecycle.MutableLiveData
import org.videolan.resources.AppContextProvider
import org.videolan.tools.PLAYLIST_MODE_AUDIO
import org.videolan.tools.PLAYLIST_MODE_VIDEO
import org.videolan.tools.Settings
import org.videolan.television.ui.compose.AudioDestination
import org.videolan.television.ui.compose.MainDestination
import org.videolan.television.ui.compose.TvRoute
import org.videolan.television.ui.compose.VideoDestination
import org.videolan.vlc.gui.helpers.DefaultPlaybackAction
import org.videolan.vlc.gui.helpers.DefaultPlaybackActionMediaType

const val KEY_MAIN_TAB = "main_tab"
private const val KEY_MAIN_ROUTE = "tv_main_route"
private const val KEY_MAIN_ROUTE_CONFIRMED = "tv_main_route_confirmed"
const val KEY_AUDIO_TAB = "audio_tab"
const val KEY_VIDEO_TAB = "video_tab"
const val KEY_SIDE_PANEL_DISCOVERED = "side_panel_discovered"
const val KEY_AUDIO_PLAYER_PINNED = "audio_player_pinned"

/**
 * Settings state only used by the TV interface
 */
object TvSettings {
    fun initialRoute(settings: SharedPreferences): TvRoute {
        val saved = settings.getString(KEY_MAIN_ROUTE, null)
        if (saved != null) {
            val route = TvRoute.entries.firstOrNull { it.preferenceKey == saved } ?: TvRoute.Home
            // Earlier builds persisted Video when migrating the old default index 0.
            if (route == TvRoute.Video && !settings.getBoolean(KEY_MAIN_ROUTE_CONFIRMED, false))
                return TvRoute.Home
            return route
        }
        return when (settings.getInt(KEY_MAIN_TAB, -1)) {
            1 -> TvRoute.Audio
            2 -> TvRoute.Browse
            3 -> TvRoute.Playlists
            4 -> TvRoute.More
            else -> TvRoute.Home
        }
    }

    fun saveRoute(settings: SharedPreferences, route: TvRoute) = settings.edit {
        putString(KEY_MAIN_ROUTE, route.preferenceKey)
        putBoolean(KEY_MAIN_ROUTE_CONFIRMED, true)
    }

    fun destination(settings: SharedPreferences?, route: TvRoute): MainDestination = when (route) {
        TvRoute.Home -> MainDestination.Home
        TvRoute.Video -> MainDestination.Video(
            VideoDestination.entries.getOrElse(settings?.getInt(KEY_VIDEO_TAB, 0) ?: 0) { VideoDestination.Videos }
        )
        TvRoute.Audio -> MainDestination.Audio(
            AudioDestination.entries.getOrElse(settings?.getInt(KEY_AUDIO_TAB, 0) ?: 0) { AudioDestination.Artists }
        )
        TvRoute.Browse -> MainDestination.Browse
        TvRoute.Streams -> MainDestination.Streams
        TvRoute.Playlists -> MainDestination.Playlists
        TvRoute.More -> MainDestination.More
    }

    /**
     * Whether the mini player stays expanded. Read from the preferences on first use
     */
    val audioPlayerPinned: MutableLiveData<Boolean> by lazy {
        MutableLiveData(Settings.getInstance(AppContextProvider.appContext).getBoolean(KEY_AUDIO_PLAYER_PINNED, false))
    }

    /**
     * The TV plays the whole list from the clicked video, track or file by default (the old TV playlist mode,
     * on unless the user turned it off). Only applied while the user never chose a default playback action.
     *
     * @param settings the app preferences
     */
    fun applyPlaybackActionDefaults(settings: SharedPreferences) {
        val videoPlayAll = settings.getBoolean(PLAYLIST_MODE_VIDEO, true)
        val audioPlayAll = settings.getBoolean(PLAYLIST_MODE_AUDIO, true)
        settings.edit {
            for ((type, playAll) in listOf(
                DefaultPlaybackActionMediaType.VIDEO to videoPlayAll,
                DefaultPlaybackActionMediaType.FILE to videoPlayAll,
                DefaultPlaybackActionMediaType.TRACK to audioPlayAll
            )) {
                if (!settings.contains(type.defaultActionKey))
                    putString(type.defaultActionKey, (if (playAll) DefaultPlaybackAction.PLAY_ALL else DefaultPlaybackAction.PLAY).name)
            }
        }
    }
}
