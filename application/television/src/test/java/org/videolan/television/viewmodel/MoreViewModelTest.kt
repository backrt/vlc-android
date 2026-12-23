package org.videolan.television.viewmodel

import android.app.Application
import android.content.SharedPreferences
import androidx.arch.core.executor.ArchTaskExecutor
import androidx.arch.core.executor.TaskExecutor
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test
import org.videolan.resources.HEADER_PERMISSION
import org.videolan.tools.PLAYBACK_HISTORY
import org.videolan.tools.Settings
import org.videolan.vlc.util.Permissions

@OptIn(ExperimentalCoroutinesApi::class)
class MoreViewModelTest {
    @Test fun missingStoragePermissionReplacesBothLoadingRowsWithPermissionItems() = runTest {
        val app = mockk<Application>(relaxed = true)
        val preferences = mockk<SharedPreferences>()
        every { app.applicationContext } returns app
        every { preferences.getBoolean(PLAYBACK_HISTORY, true) } returns true
        mockkObject(Permissions, Settings)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        ArchTaskExecutor.getInstance().setDelegate(object : TaskExecutor() {
            override fun executeOnDiskIO(runnable: Runnable) = runnable.run()
            override fun postToMainThread(runnable: Runnable) = runnable.run()
            override fun isMainThread() = true
        })
        try {
            every { Settings.getInstance(app) } returns preferences
            every { Permissions.canReadStorage(app) } returns false
            val viewModel = MoreViewModel(app)
            viewModel.updateHistory()
            viewModel.updateStreams()
            assertEquals(false, viewModel.historyLoading.value)
            assertEquals(false, viewModel.streamsLoading.value)
            assertEquals(HEADER_PERMISSION, viewModel.history.value?.single()?.id)
            assertEquals(HEADER_PERMISSION, viewModel.streamsFlow.value?.single()?.id)
        } finally {
            ArchTaskExecutor.getInstance().setDelegate(null)
            Dispatchers.resetMain()
            unmockkObject(Permissions, Settings)
        }
    }
}
