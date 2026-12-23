package org.videolan.television.viewmodel

import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.vlc.util.ContextOption
import org.videolan.vlc.util.ContextOption.*
import org.videolan.vlc.util.MediaListEntry

class TvContextMenuTest {
    private val delegate = ContextMenuDelegate()

    @Test fun browserHttpVideoOnlyExposesSupportedActions() {
        val video = media(0, MediaWrapper.TYPE_VIDEO, "https")
        assertEquals(setOf(CTX_APPEND, CTX_ADD_TO_PLAYLIST), options(MediaListEntry.BROWSER, video))
    }

    @Test fun streamMenuOnlyOffersRenameForSchemesHandledByTheActivity() {
        val expected = setOf(CTX_ADD_TO_PLAYLIST, CTX_APPEND, CTX_COPY, CTX_DELETE, CTX_RENAME)
        for (scheme in listOf("http", "rtsp")) {
            assertEquals(expected, options(MediaListEntry.STREAMS, media(1, MediaWrapper.TYPE_STREAM, scheme)))
        }
        assertEquals(expected - CTX_RENAME, options(MediaListEntry.STREAMS, media(1, MediaWrapper.TYPE_STREAM, "udp")))
    }

    @Test fun onlyLibraryItemsCanBeFavorited() {
        val media = media(0, MediaWrapper.TYPE_AUDIO, "file")
        every { media.isFavorite } returns true
        assertFalse(CTX_FAV_REMOVE in options(MediaListEntry.BROWSER, media))
        every { media.isFavorite } returns false
        assertFalse(CTX_FAV_ADD in options(MediaListEntry.BROWSER, media))
        every { media.id } returns 5
        assertTrue(CTX_FAV_ADD in options(MediaListEntry.BROWSER, media))
    }

    private fun media(mediaId: Long, mediaType: Int, uriScheme: String): MediaWrapper = mockk(relaxed = true) {
        every { id } returns mediaId
        every { type } returns mediaType
        every { itemType } returns MediaLibraryItem.TYPE_MEDIA
        every { uri } returns mockk<Uri> { every { scheme } returns uriScheme }
    }

    private fun options(entry: MediaListEntry, item: MediaWrapper): Set<ContextOption> {
        val flags = requireNotNull(delegate.getContextFlags(entry, item, CtxMenuContext()) {
            error("Unexpected missing media")
        })
        return ContextOption.entries.filter(flags::contains).toSet()
    }
}
