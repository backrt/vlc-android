package org.videolan.television.viewmodel

import android.app.Activity
import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.ui.nativeview.nativeSource
import org.videolan.vlc.gui.dialogs.Simple
import org.videolan.vlc.util.ContextOption
import org.videolan.vlc.util.ContextOption.*
import org.videolan.vlc.util.MediaListEntry

class TvContextMenuTest {
    private val delegate = ContextMenuDelegate()

    @Test fun browserHttpVideoAddsPosterActionsToItsSupportedMenuItems() {
        val video = media(0, MediaWrapper.TYPE_VIDEO, "https")
        val items = requireNotNull(delegate.getFlags(activity(), MediaListEntry.BROWSER, video, CtxMenuContext()) {
            error("Unexpected missing media")
        })
        assertEquals(listOf(CTX_MATCH_POSTER, CTX_REFRESH_METADATA, CTX_APPEND, CTX_ADD_TO_PLAYLIST), items.map { it.id })
        assertEquals(listOf("匹配海报", "刷新元数据"), items.take(2).map { it.title })
    }

    @Test fun catalogGroupHistoryAndBrowserVideosKeepPosterActionsForBothIds() {
        val routes = listOf(MediaListEntry.VIDEO, MediaListEntry.VIDEO_GROUPS, MediaListEntry.VIDEO_FOLDER,
            MediaListEntry.HISTORY, MediaListEntry.BROWSER)
        for (entry in routes) for (id in listOf(0L, 5L)) {
            val video = media(id, MediaWrapper.TYPE_VIDEO, "file")
            every { video.location } returns "file:///storage/emulated/0/Movies/Local capture.mp4"
            val flags = options(entry, video, CtxMenuContext(isGroup = entry == MediaListEntry.VIDEO_GROUPS))
            assertTrue("$entry/$id", CTX_MATCH_POSTER in flags && CTX_REFRESH_METADATA in flags)
        }
    }

    @Test fun itemOptionsPutOnePosterPairNearPlayEvenWhenCallerSuppliesOnlyStandardActions() {
        val activity = activity()
        val standard = listOf(Simple(CTX_PLAY, "播放"), Simple(CTX_DELETE, "删除"))
        val expected = listOf(CTX_PLAY, CTX_MATCH_POSTER, CTX_REFRESH_METADATA, CTX_DELETE)
        val options = withPosterMenuItems(activity, standard, eligible = true)
        assertEquals(expected, options.map { it.id })
        assertEquals(expected, withPosterMenuItems(activity, options, eligible = true).map { it.id })
        assertEquals(standard, withPosterMenuItems(activity, options, eligible = false))
    }

    @Test fun horizontalAndVerticalVideoCardsOpenTheMediaAwareDialog() {
        assertTrue("code.isCinemaOptionsKey() && grid.onCardOptions != null" in nativeSource("LeanbackCinemaShelf.kt"))
        assertTrue("setOnLongClickListener { openOptions() }" in nativeSource("LeanbackCinemaShelf.kt"))
        for (file in listOf("HomePaneView.kt", "SearchPage.kt", "CatalogActions.kt")) {
            val source = nativeSource(file)
            assertTrue(file, "ItemOptions.show(" in source && "media = item" in source)
        }
        val dialog = nativeSource("ItemOptions.kt")
        assertTrue("withPosterMenuItems(activity, options, posterMedia != null)" in dialog)
        assertTrue("activity.handlePosterOption(item.id, posterMedia, onRestoreFocus)" in dialog)
        assertTrue("TvPosterMatchDialog(this, owner, repository, media, restoreFocus).show()" in nativeSource("TvPosterMatchDialog.kt"))
    }

    @Test fun unindexedFileUsbAndSmbVideosGetBothPosterActions() {
        for (scheme in listOf("file", "content", "smb")) {
            val video = media(0, MediaWrapper.TYPE_VIDEO, scheme)
            val actions = options(MediaListEntry.BROWSER, video)
            assertTrue(scheme, CTX_MATCH_POSTER in actions && CTX_REFRESH_METADATA in actions)
            assertTrue(scheme, CTX_PLAY in actions)
            assertFalse(scheme, CTX_FAV_ADD in actions || CTX_FAV_REMOVE in actions)
        }
        for (type in listOf(MediaWrapper.TYPE_DIR, MediaWrapper.TYPE_AUDIO)) {
            val actions = options(MediaListEntry.BROWSER, media(0, type, "file"))
            assertFalse(CTX_MATCH_POSTER in actions || CTX_REFRESH_METADATA in actions)
        }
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
        every { uri } returns mockk<Uri>(relaxed = true) { every { scheme } returns uriScheme }
        every { location } returns when (uriScheme) {
            "file" -> "file:///storage/usb/Movie.mkv"
            "content" -> "content://provider/tree/usb/document/usb%3AMovie.mkv"
            else -> "$uriScheme://server/share/Movie.mkv"
        }
    }

    private fun activity() = mockk<Activity>(relaxed = true) {
        every { getString(R.string.tv_poster_match) } returns "匹配海报"
        every { getString(R.string.tv_poster_refresh) } returns "刷新元数据"
    }

    private fun options(entry: MediaListEntry, item: MediaWrapper, context: CtxMenuContext = CtxMenuContext()): Set<ContextOption> {
        val flags = requireNotNull(delegate.getContextFlags(entry, item, context) {
            error("Unexpected missing media")
        })
        return ContextOption.entries.filter(flags::contains).toSet()
    }
}
