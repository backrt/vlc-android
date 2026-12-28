/*
 * ************************************************************************
 *  ContextMenuDelegate.kt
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

package org.videolan.television.viewmodel

import android.app.Activity
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.VideoGroup
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.ui.nativeview.posterInput
import org.videolan.tools.retrieveParent
import org.videolan.vlc.gui.dialogs.ContextSheet
import org.videolan.vlc.gui.dialogs.CtxMenuItem
import org.videolan.vlc.gui.dialogs.Simple
import org.videolan.vlc.gui.helpers.MedialibraryUtils
import org.videolan.vlc.providers.BrowserProvider
import org.videolan.vlc.providers.NetworkProvider
import org.videolan.vlc.util.ContextOption
import org.videolan.vlc.util.ContextOption.*
import org.videolan.vlc.util.ContextOption.Companion.createCtxAudioFlags
import org.videolan.vlc.util.ContextOption.Companion.createCtxFolderFlags
import org.videolan.vlc.util.ContextOption.Companion.createCtxHistoryFlags
import org.videolan.vlc.util.ContextOption.Companion.createCtxPlaylistAlbumFlags
import org.videolan.vlc.util.ContextOption.Companion.createCtxTrackFlags
import org.videolan.vlc.util.ContextOption.Companion.createCtxVideoFlags
import org.videolan.vlc.util.ContextOption.Companion.createCtxVideoGroupFlags
import org.videolan.vlc.util.FlagSet
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.isSchemeHttpOrHttps
import org.videolan.vlc.util.isSchemeStreaming
import javax.inject.Inject

typealias CtxClickListener = (MediaLibraryItem, Int, CtxMenuItem) -> Unit

/**
 * State of the list showing the context menu, used to compute the available actions.
 *
 * @param isRoot The list is the root of a browser
 * @param isGroup The list is the content of a video group
 * @param browserProvider The provider of a browser list, used to know the folders content
 */
data class CtxMenuContext(val isRoot: Boolean = false, val isGroup: Boolean = false, val browserProvider: BrowserProvider? = null)

/**
 * Delegate class responsible for handling context menu logic in the Television module.
 * It manages the available actions for different types of media library items
 * and coordinates the execution of these actions through registered listeners.
 */
class ContextMenuDelegate @Inject constructor() {

    /**
     * Listeners per entry. The last registered one handles the clicks, so that a nested screen
     * using the same entry overrides it until it's removed.
     */
    private val ctxClickListeners = mutableMapOf<MediaListEntry, MutableList<CtxClickListener>>()

    /**
     * Registers a click listener for a specific [MediaListEntry]. It has to be removed with [removeCtxClickListener].
     *
     * @param mediaListEntry The media list entry to register the listener for.
     * @param listener The callback to be invoked when a context menu item is clicked.
     */
    fun addCtxClickListener(mediaListEntry: MediaListEntry, listener: CtxClickListener) {
        ctxClickListeners.getOrPut(mediaListEntry) { mutableListOf() }.add(listener)
    }

    /**
     * Removes a listener registered with [addCtxClickListener].
     */
    fun removeCtxClickListener(mediaListEntry: MediaListEntry, listener: CtxClickListener) {
        ctxClickListeners[mediaListEntry]?.remove(listener)
    }

    /**
     * Handles a context menu click event for a specific entry and item.
     *
     * @param entry The [MediaListEntry] from which the click originated.
     * @param item The [MediaLibraryItem] associated with the action.
     * @param position The position of the item in the list.
     * @param it The [CtxMenuItem] that was clicked.
     */
    fun onCtxClick(entry: MediaListEntry, item: MediaLibraryItem, position: Int, it: CtxMenuItem) {
        ctxClickListeners[entry]?.lastOrNull()?.invoke(item, position, it)
    }

    /**
     * Generates the list of available context menu actions (flags) for a given item.
     *
     * @param activity The current [Activity] context.
     * @param entry The [MediaListEntry] containing the item.
     * @param item The [MediaLibraryItem] to get flags for.
     * @param context The state of the list containing the item.
     * @param onShowSnackbar Callback to show a snackbar message (e.g., for missing media).
     * @return A list of [CtxMenuItem] representing the available actions, or null if no actions are available.
     */
    fun getFlags(activity: Activity, entry: MediaListEntry, item: MediaLibraryItem, context: CtxMenuContext, onShowSnackbar: (String) -> Unit): List<CtxMenuItem>? {
        val flags = getContextFlags(entry, item, context) {
            onShowSnackbar(activity.getString(R.string.missing_media_snack))
        } ?: return null
        return withPosterMenuItems(activity, ContextSheet.populateMenuItems(activity, flags), flags.contains(CTX_MATCH_POSTER))
            .takeIf { it.isNotEmpty() }
    }

    internal fun getContextFlags(
        entry: MediaListEntry,
        item: MediaLibraryItem,
        context: CtxMenuContext,
        onMissingMedia: () -> Unit,
    ): FlagSet<ContextOption>? {
        if ((entry == MediaListEntry.HISTORY || entry == MediaListEntry.STREAMS) && item !is MediaWrapper) return null
        val flags = if (entry == MediaListEntry.HISTORY) {
            createCtxHistoryFlags()
        } else if (entry == MediaListEntry.STREAMS) {
            FlagSet(ContextOption::class.java).apply {
                addAll(CTX_ADD_TO_PLAYLIST, CTX_APPEND, CTX_COPY, CTX_DELETE)
                if (item is MediaWrapper && isSchemeStreaming(item.uri.scheme)) add(CTX_RENAME)
            }
        } else when (item.itemType) {
            MediaLibraryItem.TYPE_MEDIA -> {
                val media = item as MediaWrapper
                if (media.type == MediaWrapper.TYPE_DIR) {
                    FlagSet(ContextOption::class.java).apply {
                        val provider = context.browserProvider
                        if (provider?.isFolderEmpty(media) == false) add(CTX_PLAY)
                        val isFileBrowser = (entry.providerClass != NetworkProvider::class.java) && (media.uri.scheme == "file")
                        if (!context.isRoot && isFileBrowser) add(CTX_BAN_FOLDER)
                        if (isFileBrowser && !context.isRoot && !MedialibraryUtils.isScanned(media.uri.toString())) {
                            add(CTX_ADD_SCANNED)
                        }
                        if (isFileBrowser) {
                            add(CTX_APPEND)
                            if (provider?.hasMedias(media) == true) add(CTX_ADD_FOLDER_PLAYLIST)
                            if (provider?.hasSubfolders(media) == true) add(CTX_ADD_FOLDER_AND_SUB_PLAYLIST)
                        }
                    }
                } else if (entry == MediaListEntry.BROWSER && isSchemeHttpOrHttps(media.uri.scheme)) {
                    FlagSet(ContextOption::class.java).apply { addAll(CTX_ADD_TO_PLAYLIST, CTX_APPEND) }
                } else if (media.type == MediaWrapper.TYPE_VIDEO) {
                    createCtxVideoFlags().apply {
                        if (media.isFavorite) add(CTX_FAV_REMOVE) else add(CTX_FAV_ADD)
                        if (media.seen > 0) add(CTX_MARK_AS_UNPLAYED) else add(CTX_MARK_AS_PLAYED)
                        if (media.time != 0L) add(CTX_PLAY_FROM_START)
                        if (entry == MediaListEntry.VIDEO_GROUPS || context.isGroup) {
                            if (context.isGroup) add(CTX_REMOVE_GROUP) else addAll(CTX_ADD_GROUP, CTX_GROUP_SIMILAR)
                        }
                        //go to folder
                        if (media.uri.retrieveParent() != null) add(CTX_GO_TO_FOLDER)
                        // no sharing on TV
                        remove(CTX_SHARE)
                        if (entry == MediaListEntry.BROWSER) remove(CTX_GO_TO_FOLDER)
                    }
                } else if (isSchemeHttpOrHttps(media.uri.scheme)) {
                    FlagSet(ContextOption::class.java).apply {
                        addAll(CTX_ADD_SHORTCUT, CTX_ADD_TO_PLAYLIST, CTX_APPEND, CTX_COPY, CTX_DELETE, CTX_RENAME)
                    }
                } else {
                    createCtxTrackFlags().apply {
                        if (media.isFavorite) add(CTX_FAV_REMOVE) else add(CTX_FAV_ADD)
                        if (media.artistId != media.albumArtistId) add(CTX_GO_TO_ALBUM_ARTIST)
                        if (media.albumId <= 0L) {
                            remove(CTX_GO_TO_ALBUM)
                            remove(CTX_GO_TO_ARTIST)
                        }
                    }
                }
            }

            MediaLibraryItem.TYPE_FOLDER -> {
                createCtxFolderFlags().apply {
                    if (item.isFavorite) add(CTX_FAV_REMOVE) else add(CTX_FAV_ADD)
                }
            }

            MediaLibraryItem.TYPE_VIDEO_GROUP -> {
                val videoGroup = item as VideoGroup
                if (videoGroup.presentCount == 0) {
                    onMissingMedia()
                    return null
                } else {
                    createCtxVideoGroupFlags().apply {
                        if (videoGroup.isFavorite) add(CTX_FAV_REMOVE) else add(CTX_FAV_ADD)
                        if (videoGroup.presentSeen == videoGroup.mCount) add(CTX_MARK_ALL_AS_UNPLAYED) else add(CTX_MARK_ALL_AS_PLAYED)
                    }
                }
            }

            MediaLibraryItem.TYPE_ARTIST -> {
                createCtxAudioFlags().apply {
                    if (item.tracksCount > 2) add(CTX_PLAY_SHUFFLE)
                    if ((item as? Artist)?.isFavorite == true) add(CTX_FAV_REMOVE) else add(CTX_FAV_ADD)
                }
            }

            MediaLibraryItem.TYPE_ALBUM -> {
                createCtxPlaylistAlbumFlags().apply {
                    if (item.tracksCount > 2) add(CTX_PLAY_SHUFFLE)
                    if ((item as? Album)?.isFavorite == true) add(CTX_FAV_REMOVE) else add(CTX_FAV_ADD)
                }
            }

            MediaLibraryItem.TYPE_GENRE -> {
                createCtxAudioFlags().apply {
                    if (item.tracksCount > 2) add(CTX_PLAY_SHUFFLE)
                    if ((item as? Genre)?.isFavorite == true) add(CTX_FAV_REMOVE) else add(CTX_FAV_ADD)
                }
            }

            MediaLibraryItem.TYPE_PLAYLIST -> {
                createCtxPlaylistAlbumFlags().apply {
                    add(CTX_PLAY_AS_AUDIO)
                    if (item.tracksCount > 2) add(CTX_PLAY_SHUFFLE)
                    if (item.isFavorite) add(CTX_FAV_REMOVE) else add(CTX_FAV_ADD)
                }
            }

            else -> FlagSet(ContextOption::class.java)
        }
        if (item.id == 0L) flags.removeAll(CTX_FAV_ADD, CTX_FAV_REMOVE)
        if (item.posterInput() != null) flags.addAll(CTX_MATCH_POSTER, CTX_REFRESH_METADATA)
        return flags
    }
}

internal fun withPosterMenuItems(activity: Activity, options: List<CtxMenuItem>, eligible: Boolean): List<CtxMenuItem> {
    val match = options.firstOrNull { it.id == CTX_MATCH_POSTER }
    val refresh = options.firstOrNull { it.id == CTX_REFRESH_METADATA }
    if (!eligible && match == null && refresh == null) return options
    val standard = options.filterNot { it.id == CTX_MATCH_POSTER || it.id == CTX_REFRESH_METADATA }
    if (!eligible) return standard
    // Keep the pair near playback, ahead of secondary and destructive actions.
    val index = standard.indexOfLast { it.id == CTX_PLAY || it.id == CTX_QUICK_PLAY || it.id == CTX_PLAY_FROM_START } + 1
    return standard.toMutableList().apply {
        add(index, match ?: Simple(CTX_MATCH_POSTER, activity.getString(R.string.tv_poster_match), R.drawable.ic_video))
        add(index + 1, refresh ?: Simple(CTX_REFRESH_METADATA, activity.getString(R.string.tv_poster_refresh), R.drawable.ic_refresh))
    }
}
