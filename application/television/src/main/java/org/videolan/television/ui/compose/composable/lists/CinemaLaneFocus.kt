package org.videolan.television.ui.compose.composable.lists

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val LocalCinemaShelfEndFocus = staticCompositionLocalOf<FocusRequester?> { null }

@Composable
internal fun rememberCinemaLaneFocus(scroll: ScrollState? = null): CinemaLaneFocus {
    val scope = rememberCoroutineScope()
    return remember(scroll, scope) { CinemaLaneFocus(scope, scroll) }
}

internal class CinemaLaneFocus(
    private val scope: CoroutineScope,
    private val scroll: ScrollState?,
) {
    private val rows = mutableStateMapOf<String, CinemaShelfSelection>()
    private var scrollJob: Job? = null
    @Composable
    fun rememberSelection(key: String, selection: CinemaShelfSelection = rememberCinemaShelfSelection()): CinemaShelfSelection {
        DisposableEffect(key, selection) {
            rows[key] = selection
            onDispose { if (rows[key] === selection) rows.remove(key) }
        }
        return selection
    }

    fun focusLane(key: String): Boolean {
        val destination = rows[key] ?: return false
        if (!destination.requestFocus()) return false
        scrollJob?.cancel()
        scrollJob = scope.launch { destination.bringIntoView.bringIntoView() }
        return true
    }

    fun focusControl(requester: FocusRequester, alignStart: Boolean = false): Boolean {
        scrollJob?.cancel()
        val focused = requester.tryCinemaFocus()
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
    it.key == key && it.type == KeyEventType.KeyDown && it.nativeKeyEvent.hasNoModifiers() && move()
}
