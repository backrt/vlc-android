package org.videolan.television.util

import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem

internal fun MediaLibraryItem.homeMediaKey(): String {
    if (this is MediaWrapper && (id <= 0L || type == MediaWrapper.TYPE_DIR))
        return "$itemType:$uri"
    return "$itemType:$id"
}
