/*
 * ************************************************************************
 *  StreamScreen.kt
 * *************************************************************************
 * Copyright © 2026 VLC authors and VideoLAN
 * Author: Nicolas POMEPUY
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 * **************************************************************************
 *
 *
 */

package org.videolan.television.ui.compose.composable.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import org.videolan.medialibrary.MLServiceLocator
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.stubs.StubMediaWrapper
import org.videolan.television.ui.compose.theme.CinemaTextWeak
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.R
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.showcase.showSelection
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaWideCard
import org.videolan.television.ui.compose.composable.components.GlassSurface
import org.videolan.television.ui.compose.composable.components.ItemOptions
import org.videolan.television.ui.compose.composable.components.openDetailsOnKey
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.utils.TvGridBringIntoViewSpec
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.tools.isValidUrl
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.viewmodels.StreamsModel
import java.util.Locale

@Composable
fun StreamScreen(
    streamsModel: StreamsModel = viewModel(factory = StreamsModel.Factory(LocalContext.current)),
    embeddedInTvShell: Boolean = false,
    navFocus: FocusRequester? = null,
) {
    val context = LocalContext.current
    val dataset by streamsModel.dataset.observeAsState(emptyList())
    var urlText by rememberSaveable { mutableStateOf("") }
    var showClipboardHint by rememberSaveable { mutableStateOf(false) }
    var clipboardChecked by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // Only once: a restored screen keeps what the user typed
        if (clipboardChecked) return@LaunchedEffect
        clipboardChecked = true
        val clipBoardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipBoardManager?.primaryClip?.getItemAt(0)?.text?.toString()
        if (text.isValidUrl()) {
            urlText = text
            showClipboardHint = true
        }
    }

    StreamScreen(
        dataset = dataset,
        urlText = urlText,
        showClipboardHint = showClipboardHint,
        onUrlChange = {
            urlText = it
            showClipboardHint = false
        },
        onPlayClick = {
            if (it.isNotBlank()) {
                val mw = MLServiceLocator.getAbstractMediaWrapper(it.trim().toUri())
                MediaUtils.openMedia(context, mw)
                urlText = ""
            }
        },
        onItemClick = {
            MediaUtils.openMedia(context, it as? MediaWrapper)
        },
        embeddedInTvShell = embeddedInTvShell,
        navFocus = navFocus,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StreamScreen(
    dataset: List<MediaLibraryItem>,
    urlText: String,
    showClipboardHint: Boolean,
    onUrlChange: (String) -> Unit,
    onPlayClick: (String) -> Unit,
    onItemClick: (MediaLibraryItem) -> Unit,
    embeddedInTvShell: Boolean = false,
    navFocus: FocusRequester? = null,
) {
    val address = remember { FocusRequester() }
    val play = remember { FocusRequester() }
    val historyFocus = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    if (!embeddedInTvShell) LaunchedEffect(Unit) { address.requestFocus() }
    val catalog = LocalTvShowcaseCatalog.current
    val context = LocalContext.current
    val showcaseHistory = catalog.streams.takeIf { dataset.isEmpty() }.orEmpty()
    val hasHistory = dataset.isNotEmpty() || showcaseHistory.isNotEmpty()
    val standalone = if (embeddedInTvShell) Modifier else Modifier.cinemaAtmosphere()
        .padding(horizontal = VlcTVTheme.dimens.overscanHorizontal)
        .padding(top = VlcTVTheme.dimens.overscanVertical)
    Column(standalone.fillMaxSize().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.tv_cinema_add_stream), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.tv_cinema_stream_hint), style = MaterialTheme.typography.bodyLarge,
            color = CinemaTextMuted)
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StreamUrlField(
                value = urlText, onValueChange = onUrlChange,
                editing = editing, onEditingChange = { editing = it },
                address = address, play = play, nav = navFocus,
                history = historyFocus.takeIf { hasHistory }, modifier = Modifier.weight(1f),
            )
            CinemaAction(
                R.string.tv_cinema_open_stream, Icons.AutoMirrored.Filled.Send,
                modifier = Modifier.focusRequester(play).focusProperties {
                    left = address
                    if (navFocus != null) up = navFocus
                    if (hasHistory) down = historyFocus
                },
                prominent = true,
            ) {
                if (urlText.isBlank()) editing = true else onPlayClick(urlText)
            }
        }
        if (showClipboardHint) {
            Text(stringResource(org.videolan.vlc.R.string.copied_from_clipboard),
                color = CinemaCopperLight, style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.tv_cinema_stream_history), Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.titleLarge)
        if (dataset.isEmpty() && showcaseHistory.isEmpty()) {
            Text(stringResource(R.string.tv_cinema_stream_empty), color = CinemaTextMuted,
                style = MaterialTheme.typography.bodyMedium)
        } else {
            val history = remember(dataset) { dataset.distinctBy { it.homeMediaKey() } }
            CompositionLocalProvider(LocalBringIntoViewSpec provides TvGridBringIntoViewSpec) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(260.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth().focusRequester(historyFocus).focusRestorer().focusGroup(),
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(showcaseHistory, key = { it.id }, contentType = { "showcase-stream" }) { stream ->
                        CinemaWideCard(
                            title = stream.title, detail = AnnotatedString(stream.detail),
                            icon = painterResource(R.drawable.ic_stream_big),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { catalog.showSelection(context, stream.title) },
                        )
                    }
                    itemsIndexed(history, key = { _, item -> item.homeMediaKey() }, contentType = { _, _ -> "stream" }) { index, item ->
                        val uri = (item as? MediaWrapper)?.uri
                        val networkLabel = listOfNotNull(
                            uri?.scheme?.uppercase(Locale.ROOT),
                            uri?.host?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        var showOptions by remember { mutableStateOf(false) }
                        Box {
                            CinemaWideCard(
                                title = item.title.orEmpty(),
                                detail = AnnotatedString(networkLabel),
                                icon = painterResource(R.drawable.ic_stream_big),
                                modifier = Modifier.fillMaxWidth().openDetailsOnKey(item),
                                onLongClick = { showOptions = true },
                                onClick = { onItemClick(item) },
                            )
                            if (showOptions) ItemOptions(item, index, MediaListEntry.STREAMS, onDismiss = { showOptions = false })
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamUrlField(
    value: String,
    onValueChange: (String) -> Unit,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
    address: FocusRequester,
    play: FocusRequester,
    nav: FocusRequester?,
    history: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val editor = remember { FocusRequester() }
    val hint = stringResource(R.string.tv_stream_url_hint)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    var focused by remember { mutableStateOf(false) }
    var imeShown by remember { mutableStateOf(false) }
    var editorFocused by remember { mutableStateOf(false) }
    var returnToAddress by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible

    fun finishEditing(restoreFocus: Boolean = true) {
        keyboard?.hide()
        imeShown = false
        editorFocused = false
        returnToAddress = restoreFocus
        onEditingChange(false)
    }

    BackHandler(editing) { finishEditing() }
    LaunchedEffect(editing) {
        if (editing) {
            editor.requestFocus()
            withFrameNanos { }
            keyboard?.show()
        } else if (returnToAddress) {
            returnToAddress = false
            address.requestFocus()
        }
    }
    LaunchedEffect(editing, imeVisible) {
        if (editing) {
            if (imeVisible) imeShown = true
            else if (imeShown) finishEditing()
        }
    }

    GlassSurface(radius = 18.dp, modifier = modifier.height(52.dp), highlighted = focused || editing, subtle = true) {
        if (editing) {
            BasicTextField(
                value = value, onValueChange = onValueChange,
                modifier = Modifier.fillMaxSize().focusRequester(editor).onFocusChanged {
                    if (it.isFocused) editorFocused = true
                    else if (editorFocused) finishEditing(restoreFocus = false)
                }.onPreviewKeyEvent { event ->
                    val target = when (event.key) {
                        Key.DirectionUp -> nav
                        Key.DirectionDown -> history
                        else -> null
                    }
                    if (imeVisible || target == null) false
                    else {
                        if (event.type == KeyEventType.KeyUp) {
                            finishEditing(restoreFocus = false)
                            target.requestFocus()
                        }
                        true
                    }
                }.semantics { contentDescription = hint },
                singleLine = true, textStyle = textStyle,
                cursorBrush = SolidColor(CinemaCopperLight),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done,
                    showKeyboardOnFocus = false,
                ),
                keyboardActions = KeyboardActions(onDone = { finishEditing() }),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(hint, style = textStyle, color = CinemaTextWeak)
                        inner()
                    }
                },
            )
        } else {
            Box(
                Modifier.fillMaxSize().focusRequester(address).focusProperties {
                    if (nav != null) up = nav
                    if (history != null) down = history
                    right = play
                }.onFocusChanged { focused = it.isFocused }
                    .clip(StreamFieldShape)
                    .clickable(interactionSource = null, indication = null, role = Role.Button) { onEditingChange(true) }
                    .semantics { if (value.isNotEmpty()) contentDescription = hint }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(value.ifEmpty { hint }, style = textStyle,
                    color = if (value.isEmpty()) CinemaTextWeak else textStyle.color,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val StreamFieldShape = RoundedCornerShape(18.dp)

@Preview(device = "id:tv_1080p")
@Composable
private fun StreamScreenPreview() {
    val dataset = (1..10).map { i ->
        StubMediaWrapper(
            i.toLong(), "http://stream$i.com/live", 0, 0f, 0, MediaWrapper.TYPE_STREAM,
            "Stream $i", "live", 0, 0, "", "", 0, "", "", 0, 0, "", 0, 0, 0, 0, 0, 0, false, false, 0, true, 0
        )
    }

    VlcPreview {
        StreamScreen(
            dataset = dataset,
            urlText = "http://example.com",
            showClipboardHint = true,
            onUrlChange = {},
            onPlayClick = {},
            onItemClick = {}
        )
    }
}
