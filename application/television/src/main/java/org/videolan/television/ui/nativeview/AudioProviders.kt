package org.videolan.television.ui.nativeview

import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.vlc.providers.medialibrary.MedialibraryProvider
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.viewmodels.mobile.AudioBrowserViewModel

internal fun AudioBrowserViewModel.getProvider(entry: MediaListEntry): MedialibraryProvider<out MediaLibraryItem> {
    return when (entry) {
        MediaListEntry.ARTISTS -> artistsProvider
        MediaListEntry.ALBUMS -> albumsProvider
        MediaListEntry.TRACKS -> tracksProvider
        MediaListEntry.GENRES -> genresProvider
        else -> throw IllegalStateException("Invalid provider")
    }
}
