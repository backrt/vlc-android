package org.videolan.vlc.gui.tv.glass

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.ArrayDeque

class TvDialogBlurOwnershipTest {
    @Test
    fun synchronousFailureAndFailedCallbackReleaseTheTargetOnlyOnce() {
        val recycled = mutableListOf<String>()
        submitDialogCapture("sync", recycled::add, { throw IllegalArgumentException() }) { error("No capture") }

        lateinit var callback: (Boolean) -> Unit
        submitDialogCapture("callback", recycled::add, { callback = it }) { error("No capture") }
        callback(false)
        callback(false)
        assertEquals(listOf("sync", "callback"), recycled)
    }

    @Test
    fun cancellingBeforeBlurStartsReleasesTheQueuedTarget() = runBlocking {
        val worker = QueuedWorker()
        val recycled = mutableListOf<String>()
        val job = launchDialogBlur("target", worker, recycled::add, { error("Cancelled before dispatch") }) { false }
        job.cancel()
        worker.runNext()
        job.join()
        assertEquals(listOf("target"), recycled)
    }

    @Test
    fun cancellingAfterBlurReleasesTheTargetAndTheUndeliveredResult() = runBlocking {
        val worker = QueuedWorker()
        val recycled = mutableListOf<String>()
        lateinit var job: Job
        job = launchDialogBlur("target", worker, recycled::add, {
            job.cancel()
            "output"
        }) { error("No delivery after cancellation") }
        worker.runNext()
        job.join()
        assertEquals(listOf("target", "output"), recycled)
    }

    @Test
    fun obsoleteCaptureReleasesOutputWhileAcceptedCaptureTransfersIt() = runBlocking {
        val worker = QueuedWorker()
        val recycled = mutableListOf<String>()
        val stale = launchDialogBlur("first", worker, recycled::add, { "stale" }) { false }
        worker.runNext()
        stale.join()
        val accepted = launchDialogBlur("second", worker, recycled::add, { "visible" }) { true }
        worker.runNext()
        accepted.join()
        assertEquals(listOf("first", "stale", "second"), recycled)
    }

    @Test
    fun inPlaceBlurTransfersOrReleasesExactlyOnceIncludingCancellation() = runBlocking {
        val worker = QueuedWorker()
        val recycled = mutableListOf<String>()
        val stale = launchDialogBlur("stale", worker, recycled::add, { "stale" }) { false }
        worker.runNext()
        stale.join()
        lateinit var cancelled: Job
        cancelled = launchDialogBlur("cancelled", worker, recycled::add, {
            cancelled.cancel()
            "cancelled"
        }) { error("Detached before delivery") }
        worker.runNext()
        cancelled.join()
        val delivered = launchDialogBlur("visible", worker, recycled::add, { "visible" }) { true }
        worker.runNext()
        delivered.join()
        assertEquals(listOf("stale", "cancelled"), recycled)
    }

    private class QueuedWorker : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { queue.add(block) }
        fun runNext() = queue.remove().run()
    }
}
