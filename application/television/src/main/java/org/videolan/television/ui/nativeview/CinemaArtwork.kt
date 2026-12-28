package org.videolan.television.ui.nativeview

import android.content.Context
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Folder
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.VideoGroup
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.util.getYear
import org.videolan.television.R
import org.videolan.television.util.FAVORITE_FLAG
import org.videolan.television.util.homeMediaKey
import org.videolan.television.viewmodel.resumeProgress
import org.videolan.vlc.gui.helpers.getTvIconRes
import org.videolan.vlc.util.generateResolutionClass
import org.videolan.vlc.util.getPresenceDescription
import org.videolan.television.metadata.ArtworkPalette
import org.videolan.television.metadata.MediaArtwork
import org.videolan.vlc.util.ThumbnailsProvider

internal suspend fun MediaLibraryItem.catalogArtwork(wide: Boolean): MediaArtwork? =
    ThumbnailsProvider.obtainBitmap(this, if (wide) 480 else 320)?.let { MediaArtwork(it, ArtworkPalette.fallback) }

internal fun MediaLibraryItem.catalogCard(context: Context, wide: Boolean, sourceKey: String = homeMediaKey()): CinemaShelfCard {
    val media = this as? MediaWrapper
    val year = (this as? Album)?.getYear()?.takeUnless { it == "0" || it == "-" || it.isBlank() }
    return CinemaShelfCard(
        sourceKey, title.orEmpty(), 0f,
        if (wide) R.drawable.ic_video else getTvIconRes(this),
        detail = if (wide && media == null) getVideoDescription(context, inList = false)
            else if (!wide) shelfAudioDescription(context, media?.artistName ?: description) else null,
        artKey = "catalog:${homeMediaKey()}:${artworkMrl}:${media?.isThumbnailGenerated}:${if (wide) 480 else 320}",
        progress = if (wide) media?.resumeProgress else null,
        badge = if (wide && media != null) generateResolutionClass(media.width, media.height) else year,
        timestamp = media?.length?.takeIf { it > 0 }?.let(Tools::millisToString),
        roundArtwork = this is Artist || this is Genre,
        seen = wide && (media?.seen ?: 0) > 0,
        favorite = isFavorite || media?.hasFlag(FAVORITE_FLAG) == true,
        badgeAtStart = year != null,
        wideArtwork = wide,
    )
}

internal fun MediaLibraryItem.getVideoDescription(context: Context, inList: Boolean) = when (this) {
    is Folder -> {
        val count = mediaCount(Folder.TYPE_FOLDER_VIDEO)
        context.resources.getQuantityString(org.videolan.vlc.R.plurals.videos_quantity, count, count)
    }

    is VideoGroup -> {
        val count = mediaCount()
        if (count < 2)
            this.description
        else if (presentCount == count)
            context.resources.getQuantityString(org.videolan.vlc.R.plurals.videos_quantity, count, count)
        else if (presentCount == 0)
            context.resources.getString(org.videolan.vlc.R.string.no_video)
        else getPresenceDescription()
    }

    is MediaWrapper -> {
        if (length > 0) {
            val resolution = generateResolutionClass(width, height)
            if (inList && resolution !== null) {
                "${Tools.millisToString(length)}  •  $resolution"
            } else Tools.millisToString(length)
        } else null
    }

    else -> null
}
