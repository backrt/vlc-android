package org.videolan.television.ui.nativeview

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.videolan.television.ui.TvRoute

internal const val TopTabSettleMillis = 115L

internal class TopTabSelection(
    private val scope: CoroutineScope,
    private val selected: () -> TvRoute,
    private val onSelect: (TvRoute) -> Unit,
) {
    private var previousMove: Long? = null
    private var pending: Job? = null

    fun move(route: TvRoute, eventTime: Long, repeated: Boolean) {
        val burst = repeated || previousMove?.let { eventTime - it in 0 until TopTabSettleMillis } == true
        previousMove = eventTime
        pending?.cancel()
        pending = null
        if (route == selected()) return
        if (!burst) {
            onSelect(route)
            return
        }
        pending = scope.launch {
            delay(TopTabSettleMillis)
            pending = null
            if (route != selected()) onSelect(route)
        }
    }

    fun commit(route: TvRoute) {
        leaveRail()
        if (route != selected()) onSelect(route)
    }

    fun leaveRail() {
        pending?.cancel()
        pending = null
        previousMove = null
    }
}
