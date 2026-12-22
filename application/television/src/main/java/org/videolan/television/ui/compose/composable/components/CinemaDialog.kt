package org.videolan.television.ui.compose.composable.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import org.videolan.television.ui.compose.theme.CinemaGlass
import org.videolan.television.ui.compose.theme.CinemaTextPrimary

@Composable
internal fun CinemaDialog(
    onDismiss: () -> Unit,
    maxWidth: Dp = 560.dp,
    restoreFocus: FocusRequester? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val root = LocalView.current.rootView
    val previous = remember(root) { root.findFocus() }
    val restore = rememberUpdatedState(restoreFocus)
    DisposableEffect(root) {
        onDispose {
            fun restoreWhenReady(frames: Int) {
                if (!root.isAttachedToWindow) return
                if (!root.hasWindowFocus()) {
                    if (frames > 0) root.postOnAnimation { restoreWhenReady(frames - 1) }
                    return
                }
                if (restore.value?.tryCinemaFocus() == true) return
                previous?.takeIf { it !== root && it.isAttachedToWindow && it.isShown }?.let {
                    val current = root.findFocus()
                    if (current == null || current === root || current === it) it.requestFocus()
                }
            }
            root.postOnAnimation { restoreWhenReady(3) }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary) {
            GlassSurface(22.dp, Modifier.widthIn(max = maxWidth).fillMaxWidth(.88f), subtle = true) {
                Column(
                    Modifier.background(CinemaGlass.copy(alpha = .94f)).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
internal fun CinemaDialogAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
) {
    CinemaButton(onClick, modifier, primary = primary, radius = 14.dp, focusStroke = 2.5.dp) {
        Text(text, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun CinemaMenu(
    title: String,
    onDismiss: () -> Unit,
    restoreFocus: FocusRequester? = null,
    actions: @Composable ColumnScope.(FocusRequester) -> Unit,
) {
    val firstAction = remember { FocusRequester() }
    CinemaDialog(onDismiss, maxWidth = 402.dp, restoreFocus = restoreFocus) {
        if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleLarge,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) { actions(firstAction) }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            firstAction.tryCinemaFocus()
        }
    }
}
