package org.videolan.television.ui.nativeview

import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.Playlist
import org.videolan.medialibrary.media.SearchAggregate
import org.videolan.television.viewmodel.TvSearchResult

class SearchPageTest {
    @Test
    fun searchesRejectStaleResultsAndReturnToWelcomeOnClear() {
        val matches = TvSearchResult.Matches("movie", SearchAggregate(), scanning = false)
        assertEquals(SearchBody.Results, searchBody(" movie ", matches, hasMatches = true, hasDemo = false))
        assertEquals(SearchBody.Loading, searchBody("different", matches, hasMatches = true, hasDemo = true))
        assertEquals(SearchBody.Welcome, searchBody("", matches, hasMatches = true, hasDemo = true))
    }

    @Test
    fun emptyScanningFailureAndShowcaseHaveDistinctPresentation() {
        val matches = TvSearchResult.Matches("电影", SearchAggregate(), scanning = false)
        val failed = TvSearchResult.Failed("电影")
        assertEquals(SearchBody.Loading, searchBody("电影", matches.copy(scanning = true), false, true))
        assertEquals(SearchBody.Empty, searchBody("电影", matches, false, false))
        assertEquals(SearchBody.Failed, searchBody("电影", failed, false, false))
        assertEquals(SearchBody.Demo, searchBody("电影", failed, false, true))
    }

    @Test
    fun aggregateKeepsEveryMediaGroupAndOriginalClickItem() {
        val album = mockk<Album>()
        val artist = mockk<Artist>()
        val genre = mockk<Genre>()
        val video = mockk<MediaWrapper>()
        val track = mockk<MediaWrapper>()
        val playlist = mockk<Playlist>()
        val lanes = SearchAggregate(arrayOf(album), arrayOf(artist), arrayOf(genre), arrayOf(video),
            arrayOf(track), arrayOf(playlist)).searchLanes()
        assertEquals(listOf("videos", "tracks", "artists", "albums", "genres", "playlists"), lanes.map { it.key })
        listOf(video, track, artist, album, genre, playlist).zip(lanes).forEach { (item, lane) ->
            assertSame(item, lane.media.single())
        }
        assertTrue(SearchAggregate().searchLanes().isEmpty())
    }

    @Test
    fun nativeEntryKeepsClearVoiceAndShelfFocusPaths() {
        val activity = mediaPageSource("SearchActivity.kt")
        val page = mediaPageSource("nativeview/SearchPage.kt")
        assertTrue("setContentView(page.root)" in activity)
        assertTrue("tryLaunchTvVoiceSearch" in activity && "registerForActivityResult" in activity)
        assertTrue("ACCESSIBILITY_LIVE_REGION_POLITE" in page)
        assertTrue("field.text.clear()" in page && "focusQuery()" in page)
        assertTrue("onTop = ::focusQuery" in page && "memory.enter() || focusQuery()" in page)
    }
}
