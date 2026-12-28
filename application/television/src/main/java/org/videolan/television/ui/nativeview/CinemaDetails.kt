package org.videolan.television.ui.nativeview

import android.content.Context
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.television.ui.MediaInfoActivity

private val detailsItemTypes = setOf(
    MediaLibraryItem.TYPE_MEDIA, MediaLibraryItem.TYPE_ARTIST, MediaLibraryItem.TYPE_ALBUM,
    MediaLibraryItem.TYPE_GENRE, MediaLibraryItem.TYPE_PLAYLIST
)

internal fun MediaLibraryItem.hasCinemaDetails() = (id > 0L && itemType in detailsItemTypes) || posterInput() != null

internal fun openCinemaDetails(context: Context, item: MediaLibraryItem, released: Boolean): Boolean {
    if (!item.hasCinemaDetails()) return false
    if (released) {
        if (item is MediaWrapper && item.id == 0L) MediaInfoActivity.start(context, item)
        else MediaInfoActivity.start(context, item.id, item.itemType)
    }
    return true
}
