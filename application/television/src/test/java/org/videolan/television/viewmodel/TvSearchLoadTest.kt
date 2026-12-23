package org.videolan.television.viewmodel

import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.media.SearchAggregate

class TvSearchLoadTest {
    @Test fun timeoutCancelsReadinessWaitAndSameQueryCanRetry() = runTest {
        var waitCancelled = false
        val timeout = loadTvSearch("movie", scanning = false, awaitLibrary = {
            try {
                awaitCancellation()
            } finally {
                waitCancelled = true
            }
        }) { error("Search must wait for the library") }
        assertEquals(TvSearchResult.Failed("movie"), timeout)
        assertEquals(true, waitCancelled)

        val library = mockk<Medialibrary>()
        val matches = SearchAggregate()
        val retried = loadTvSearch("movie", scanning = false, awaitLibrary = { library }) {
            assertSame(library, this)
            matches
        }
        assertEquals(TvSearchResult.Matches("movie", matches, scanning = false), retried)
    }

    @Test fun searchExceptionProducesFailureAndCancellationPropagates() = runTest {
        val library = mockk<Medialibrary>()
        val result = loadTvSearch("movie", scanning = false, awaitLibrary = { library }) {
            throw IllegalStateException("Search failed")
        }
        assertEquals(TvSearchResult.Failed("movie"), result)

        val cancellation = CancellationException("New query")
        try {
            loadTvSearch("movie", scanning = false, awaitLibrary = { throw cancellation }) { null }
            fail("Expected cancellation to propagate")
        } catch (error: CancellationException) {
            assertSame(cancellation, error)
        }
    }
}
