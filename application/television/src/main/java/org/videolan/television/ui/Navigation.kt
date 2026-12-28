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

sealed class MainDestination(@StringRes val titleRes: Int) {
    data object Home : MainDestination(R.string.tv_cinema_home)
    data class Video(val subDestination: VideoDestination = VideoDestination.Videos) : MainDestination(R.string.video)
    data class Audio(val subDestination: AudioDestination = AudioDestination.Artists) : MainDestination(R.string.audio)
    data object Browse : MainDestination(R.string.browse)
    data object Playlists : MainDestination(R.string.playlists)
    data object More : MainDestination(R.string.more)
    data object Streams : MainDestination(R.string.streams)
}

enum class TvRoute(val preferenceKey: String, @StringRes val titleRes: Int) {
    Home("home", R.string.tv_cinema_home),
    Video("video", R.string.tv_cinema_video),
    Audio("audio", R.string.tv_cinema_music),
    Browse("browse", R.string.tv_cinema_sources),
    Streams("streams", R.string.streams),
    Playlists("playlists", R.string.playlists),
    More("more", R.string.more);

    companion object {
        val topLevel = listOf(Home, Video, Audio, Browse, Streams)
    }
}

val MainDestination.route: TvRoute
    get() = when (this) {
        MainDestination.Home -> TvRoute.Home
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
