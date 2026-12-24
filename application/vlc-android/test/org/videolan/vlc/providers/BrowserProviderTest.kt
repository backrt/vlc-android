package org.videolan.vlc.providers

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.arch.core.executor.ArchTaskExecutor
import androidx.arch.core.executor.TaskExecutor
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.videolan.libvlc.util.MediaBrowser
import org.videolan.tools.CoroutineContextProvider
import org.videolan.tools.NetworkMonitor
import org.videolan.tools.Settings
import org.videolan.tools.livedata.LiveDataset

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserProviderTest {
    @Test
    fun failedDiscoveryFinishesLoadingAndDisposesTheBrowser() = runTest {
        withNetworkProvider(null) { provider, browser ->
            every { browser.discoverNetworkShares() } throws IllegalStateException("can't get VLCObject instance")

            provider.loading.value = true
            provider.refresh()
            advanceUntilIdle()

            assertEquals(false, provider.loading.value)
            assertTrue(provider.dataset.isEmpty())
            verifyOrder {
                browser.discoverNetworkShares()
                browser.release()
            }
        }
    }

    @Test
    fun failedBrowseFinishesLoadingAndAllowsASecondRequest() = runTest {
        withNetworkProvider(DIRECTORY) { provider, browser ->
            every { browser.browse(any<Uri>(), any()) } throws IllegalStateException("can't get VLCObject instance")

            provider.refresh()
            assertEquals(true, provider.loading.value)
            advanceUntilIdle()

            assertEquals(false, provider.loading.value)
            assertTrue(provider.dataset.isEmpty())
            verifyOrder {
                browser.browse(any<Uri>(), any())
                browser.release()
            }

            val nextBrowser = mockk<MediaBrowser>(relaxed = true)
            BrowserProvider.objectMap[MediaBrowser::class.java.name] = nextBrowser
            lateinit var listener: MediaBrowser.EventListener
            every { nextBrowser.changeEventListener(any()) } answers { firstArg<MediaBrowser.EventListener?>()?.let { listener = it } }
            every { nextBrowser.browse(any<Uri>(), any()) } answers { listener.onBrowseEnd() }

            provider.refresh()
            advanceUntilIdle()

            assertEquals(false, provider.loading.value)
            verifyOrder {
                nextBrowser.browse(any<Uri>(), any())
                nextBrowser.changeEventListener(null)
            }
        }
    }

    @Test
    fun missingNativeLibraryCompletesBrowseWithNoResults() = runTest {
        withNetworkProvider(DIRECTORY) { provider, browser ->
            every { browser.browse(any<Uri>(), any()) } throws UnsatisfiedLinkError("libvlcjni")

            assertTrue(provider.browseUrl(DIRECTORY).isEmpty())
            verify(exactly = 1) { browser.release() }
        }
    }

    @Test
    fun browseCancellationReachesTheWaitingCallerAndReleasesTheBrowser() = runTest {
        withNetworkProvider(DIRECTORY) { provider, browser ->
            val cancellation = CancellationException("Browse cancelled")
            every { browser.browse(any<Uri>(), any()) } throws cancellation

            val result = async { provider.browseUrl(DIRECTORY) }
            try {
                result.await()
                fail("Expected the browse to be cancelled")
            } catch (e: CancellationException) {
                assertTrue(e === cancellation || e.cause === cancellation)
            }
            verify(exactly = 1) { browser.release() }
            verify(exactly = 0) { Log.w(any(), any(), any()) }
        }
    }

    @Test
    fun nextBrowseWaitsForPreviousListenerToBeCleared() = runTest {
        withNetworkProvider(DIRECTORY) { provider, browser ->
            lateinit var listener: MediaBrowser.EventListener
            every { browser.changeEventListener(any()) } answers { firstArg<MediaBrowser.EventListener?>()?.let { listener = it } }
            every { browser.browse(any<Uri>(), any()) } answers { listener.onBrowseEnd() }

            val first = async { provider.browseUrl(DIRECTORY) }
            val second = async { provider.browseUrl(DIRECTORY) }
            assertTrue(first.await().isEmpty())
            assertTrue(second.await().isEmpty())

            verifyOrder {
                browser.browse(any<Uri>(), any())
                browser.changeEventListener(null)
                browser.browse(any<Uri>(), any())
                browser.changeEventListener(null)
            }
        }
    }

    private suspend fun TestScope.withNetworkProvider(
        url: String?,
        test: suspend (NetworkProvider, MediaBrowser) -> Unit,
    ) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val context = mockk<Context>()
        val browser = mockk<MediaBrowser>(relaxed = true)
        val uri = mockk<Uri>()
        val previousMonitor = NetworkMonitor.instance
        val creatorKeys = listOf(MediaBrowser::class.java.name, CoroutineContextProvider::class.java.name)
        val previousCreators = creatorKeys.associateWith(BrowserProvider.creatorMap::remove)
        val previousObjects = creatorKeys.associateWith(BrowserProvider.objectMap::remove)
        val previousOverrideCreator = BrowserProvider.overrideCreator

        Dispatchers.setMain(dispatcher)
        ArchTaskExecutor.getInstance().setDelegate(object : TaskExecutor() {
            override fun executeOnDiskIO(runnable: Runnable) = runnable.run()
            override fun postToMainThread(runnable: Runnable) = runnable.run()
            override fun isMainThread() = true
        })
        mockkObject(Settings)
        mockkStatic(Log::class, Uri::class)
        var provider: NetworkProvider? = null
        try {
            every { Settings.getInstance(context) } returns mockk {
                every { getBoolean(any(), any()) } answers { secondArg() }
            }
            every { Settings.showTvUi } returns false
            every { Log.w(any(), any(), any()) } returns 0
            every { Uri.parse(DIRECTORY) } returns uri
            every { uri.scheme } returns "smb"
            NetworkMonitor.instance = mockk { every { lanAllowed } returns true }
            BrowserProvider.overrideCreator = false
            BrowserProvider.registerCreator { browser }
            BrowserProvider.registerCreator(clazz = CoroutineContextProvider::class.java) {
                object : CoroutineContextProvider() {
                    override val Main = dispatcher
                    override val IO = dispatcher
                }
            }

            provider = NetworkProvider(context, LiveDataset(), url)
            test(provider, browser)
        } finally {
            provider?.release()
            runCurrent()
            for (key in creatorKeys) {
                BrowserProvider.creatorMap.remove(key)
                previousCreators[key]?.let { BrowserProvider.creatorMap[key] = it }
                BrowserProvider.objectMap.remove(key)
                previousObjects[key]?.let { BrowserProvider.objectMap[key] = it }
            }
            BrowserProvider.overrideCreator = previousOverrideCreator
            NetworkMonitor.instance = previousMonitor
            unmockkObject(Settings)
            unmockkStatic(Log::class, Uri::class)
            ArchTaskExecutor.getInstance().setDelegate(null)
            Dispatchers.resetMain()
        }
    }

    private companion object {
        const val DIRECTORY = "smb://nas/share"
    }
}
