package org.videolan.television.ui.compose.composable.lists

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal val LocalCinemaShelfEndFocus = staticCompositionLocalOf<FocusRequester?> { null }

@Composable
internal fun rememberCinemaLaneFocus(scroll: ScrollState? = null): CinemaLaneFocus {
    val scope = rememberCoroutineScope()
    val endFocus = rememberUpdatedState(LocalCinemaShelfEndFocus.current)
    return remember(scroll, scope) { CinemaLaneFocus(scope, scroll) { endFocus.value } }
}

internal class CinemaLaneFocus(
    private val scope: CoroutineScope,
    private val scroll: ScrollState?,
    private val endFocus: () -> FocusRequester?,
) {
    private val rows = mutableStateMapOf<String, CinemaShelfSelection>()
    private var scrollJob: Job? = null
    private var pendingFocus: PendingLaneFocus? = null

    private class PendingLaneFocus(val key: String)

    val isHorizontalScrolling get() = rows.values.any { it.isScrollInProgress }
    val lastHorizontalActivity get() = rows.values.maxOfOrNull { it.lastHorizontalActivity } ?: 0L

    @Composable
    fun rememberSelection(key: String, selection: CinemaShelfSelection = rememberCinemaShelfSelection()): CinemaShelfSelection {
        DisposableEffect(key, selection) {
            rows[key] = selection
            onDispose { if (rows[key] === selection) rows.remove(key) }
        }
        return selection
    }

    // A data update can remove the destination before its grid has finished laying out.
    @Composable
    fun trackOrder(keys: List<String>) {
        SideEffect {
            val pending = pendingFocus
            if (pending != null && pending.key !in keys) {
                pendingFocus = null
                scrollJob?.cancel()
            }
        }
    }

    fun move(
        keys: List<String>, from: String, step: Int, onFirstUp: () -> Boolean,
    ): Boolean {
        val current = keys.indexOf(from)
        if (current < 0 || pendingFocus != null) return true
        val index = current + step
        if (index < 0) return onFirstUp()
        val key = keys.getOrNull(index) ?: return focusEnd()
        return focusLane(key)
    }

    fun focusEnd(): Boolean {
        endFocus()?.let { focusControl(it) }
        return true
    }

    fun focusLane(key: String, firstCard: Boolean = false, fallback: FocusRequester? = null): Boolean {
        if (pendingFocus != null) return true
        scrollJob?.cancel()
        val destination = rows[key]
        if (destination?.requestFocus(firstCard) == true) {
            scrollJob = scope.launch { destination.bringIntoView.bringIntoView() }
            return true
        }

        // All lanes are composed. Only an in-flight adapter update or first layout can delay focus.
        val request = PendingLaneFocus(key)
        pendingFocus = request
        scrollJob = scope.launch {
            try {
                withTimeoutOrNull(1_200) {
                    while (true) {
                        val selection = snapshotFlow { rows[key]?.takeIf { it.isReady } }.filterNotNull().first()
                        if (selection.requestFocus(firstCard)) {
                            pendingFocus = null
                            selection.bringIntoView.bringIntoView()
                            return@withTimeoutOrNull
                        }
                        withFrameNanos { }
                    }
                }
                if (pendingFocus === request) fallback?.requestFocus()
            } finally {
                if (pendingFocus === request) pendingFocus = null
            }
        }
        return true
    }

    fun focusControl(requester: FocusRequester, alignStart: Boolean = false): Boolean {
        pendingFocus = null
        scrollJob?.cancel()
        val focused = requester.requestFocus()
        if (focused && alignStart) {
            scrollJob = scope.launch { scroll?.animateScrollTo(0) }
        }
        return focused
    }

    suspend fun alignFocusedLane() {
        rows.values.firstOrNull { it.hasFocus }?.bringIntoView?.bringIntoView()
    }
}

internal fun Modifier.onShelfDpad(key: Key, move: () -> Boolean): Modifier = onPreviewKeyEvent {
    it.key == key && it.type == KeyEventType.KeyDown && move()
}
