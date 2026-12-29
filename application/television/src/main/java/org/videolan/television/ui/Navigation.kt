/*
 * ************************************************************************
 *  Navigation.kt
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

import androidx.annotation.StringRes
import org.videolan.television.R
import org.videolan.vlc.R as VlcR

sealed class MainDestination(@StringRes val titleRes: Int) {
    data object Home : MainDestination(R.string.tv_cinema_home)
    data object AllLibrary : MainDestination(R.string.tv_section_all_library)
    data class Video(val subDestination: VideoDestination = VideoDestination.Videos) : MainDestination(R.string.video)
    data class Audio(val subDestination: AudioDestination = AudioDestination.Artists) : MainDestination(R.string.audio)
    data object Browse : MainDestination(R.string.browse)
    data object Playlists : MainDestination(R.string.playlists)
    data object More : MainDestination(R.string.more)
    data object Streams : MainDestination(R.string.streams)
}

enum class TvRoute(val preferenceKey: String, @StringRes val titleRes: Int) {
    Home("home", R.string.tv_cinema_home),
    AllLibrary("all_library", R.string.tv_section_all_library),
    Video("video", R.string.tv_cinema_video),
    Audio("audio", R.string.tv_cinema_music),
    Browse("browse", R.string.tv_section_files_nas),
    Streams("streams", R.string.tv_section_network_streams),
    Playlists("playlists", R.string.playlists),
    More("more", R.string.more);

    companion object {
        val topLevel = listOf(Home, Video, Audio, Browse, Streams)
    }
}

val MainDestination.route: TvRoute
    get() = when (this) {
        MainDestination.Home -> TvRoute.Home
        MainDestination.AllLibrary -> TvRoute.AllLibrary
        is MainDestination.Video -> TvRoute.Video
        is MainDestination.Audio -> TvRoute.Audio
        MainDestination.Browse -> TvRoute.Browse
        MainDestination.Streams -> TvRoute.Streams
        MainDestination.Playlists -> TvRoute.Playlists
        MainDestination.More -> TvRoute.More
    }

enum class VideoDestination(@StringRes val titleRes: Int) {
    Videos(R.string.video),
    Playlists(R.string.playlists)
}

enum class AudioDestination(@StringRes val titleRes: Int) {
    Artists(R.string.artists),
    Albums(R.string.albums),
    Tracks(R.string.tracks),
    Genres(R.string.genres),
    Playlists(R.string.playlists)
}

/** Stable destinations for the Home shortcuts and the external section Intent. */
enum class TvSection(val route: TvRoute) {
    ALL_LIBRARY(TvRoute.AllLibrary),
    MOVIES(TvRoute.Video),
    MUSIC(TvRoute.Audio),
    SOURCES(TvRoute.Browse),
    STREAM(TvRoute.Streams),
}

/** Use a [TvSection] name or a [TvRoute.preferenceKey] as the String extra. */
const val EXTRA_TV_SECTION = "org.videolan.television.extra.SECTION"

internal fun tvIntentRoute(section: String?, legacyTarget: Int): TvRoute? =
    TvSection.entries.firstOrNull { it.name == section }?.route
        ?: TvRoute.entries.firstOrNull { it.preferenceKey == section }
        ?: when (legacyTarget) {
            VlcR.id.nav_video -> TvRoute.Video
            VlcR.id.nav_audio -> TvRoute.Audio
            VlcR.id.nav_directories -> TvRoute.Browse
            VlcR.id.nav_playlists -> TvRoute.Playlists
            VlcR.id.nav_more -> TvRoute.More
            else -> null
        }

internal fun initialTvRoute(restoredKey: String?, requestedRoute: TvRoute?): TvRoute =
    TvRoute.entries.firstOrNull { it.preferenceKey == restoredKey } ?: requestedRoute ?: TvRoute.Home
