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

import org.videolan.television.ui.compose.composable.components.cinemaEdgeBoundary
import org.videolan.television.ui.compose.composable.lists.CinemaShelfCard
import org.videolan.television.ui.compose.composable.lists.CinemaShelfDevice
import org.videolan.television.ui.compose.composable.lists.CinemaGridItem
import org.videolan.television.ui.compose.composable.lists.LeanbackVerticalGrid
import org.videolan.television.ui.compose.composable.lists.rememberCinemaVerticalSelection
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import android.content.ClipboardManager
import android.widget.Toast
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import org.videolan.television.ui.compose.composable.components.CinemaButton
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.GlassSurface
import org.videolan.television.ui.compose.composable.components.PlaybackItemOptions
import org.videolan.television.ui.compose.composable.components.hasCinemaDetails
import org.videolan.television.ui.compose.composable.components.openCinemaDetails
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.ui.compose.utils.VlcPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.vlc.media.MediaUtils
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
        text?.let(::normalizedStreamAddress)?.let {
            urlText = it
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
            MediaUtils.openMedia(context, MLServiceLocator.getAbstractMediaWrapper(it.toUri()))
            urlText = ""
            showClipboardHint = false
        },
        onItemClick = {
            MediaUtils.openMedia(context, it as? MediaWrapper)
        },
        embeddedInTvShell = embeddedInTvShell,
        navFocus = navFocus,
        onRemoveHistory = { media ->
            val removed = withContext(Dispatchers.IO) { media.removeFromHistory() }
            if (removed) streamsModel.refresh()
            removed
        },
    )
}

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
    onRemoveHistory: (suspend (MediaWrapper) -> Boolean)? = null,
) {
    val address = remember { FocusRequester() }
    val play = remember { FocusRequester() }
    val historyFocus = rememberCinemaVerticalSelection()
    var returnToPlay by remember { mutableStateOf(false) }
    val enterHistory: (Boolean) -> Boolean = {
        historyFocus.enter().also { accepted -> if (accepted) returnToPlay = it }
    }
    val leaveHistory = { if (returnToPlay) play.tryCinemaFocus() else address.tryCinemaFocus() }
    var editing by remember { mutableStateOf(false) }
    var invalidAddress by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun submit() {
        val addressToPlay = normalizedStreamAddress(urlText)
        invalidAddress = addressToPlay == null
        addressToPlay?.let(onPlayClick)
    }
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
            Modifier.fillMaxWidth().onFocusChanged { if (!it.hasFocus) historyFocus.cancelPendingEntry() }.focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StreamUrlField(
                value = urlText, onValueChange = {
                    invalidAddress = false
                    onUrlChange(it)
                },
                onSubmit = ::submit,
                editing = editing, onEditingChange = { editing = it },
                address = address, play = play, nav = navFocus,
                onHistory = if (hasHistory) ({ enterHistory(false) }) else null, modifier = Modifier.weight(1f),
            )
            CinemaAction(
                R.string.tv_cinema_open_stream, Icons.AutoMirrored.Filled.Send,
                modifier = Modifier.focusRequester(play)
                    .onShelfDpad(Key.DirectionUp) { navFocus?.tryCinemaFocus() == true }
                    .cinemaEdgeBoundary(blockRight = true, blockUp = navFocus == null, blockDown = !hasHistory).focusProperties {
                    left = address
                }.onShelfDpad(Key.DirectionDown) { hasHistory && enterHistory(true) },
                prominent = true,
            ) {
                submit()
            }
        }
        if (invalidAddress) {
            Text(
                stringResource(if (urlText.isBlank()) R.string.tv_stream_address_required else R.string.tv_stream_address_invalid),
                color = Color(0xFFE5A096), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else if (showClipboardHint) {
            Text(stringResource(org.videolan.vlc.R.string.copied_from_clipboard),
                color = CinemaCopperLight, style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.tv_cinema_stream_history), Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.titleLarge)
        if (dataset.isEmpty() && showcaseHistory.isEmpty()) {
            Text(stringResource(R.string.tv_cinema_stream_empty), color = CinemaTextMuted,
                style = MaterialTheme.typography.bodyMedium)
        } else {
            val history = remember(dataset) { dataset.associateBy { it.homeMediaKey() } }
            val demo = remember(showcaseHistory) { showcaseHistory.associateBy { it.id } }
            val cells = remember(history, demo) {
                val cards = demo.values.map { stream ->
                    CinemaShelfCard(stream.id, stream.title, 0.dp, R.drawable.ic_stream_big,
                        detail = stream.detail, device = CinemaShelfDevice())
                } + history.map { (key, item) ->
                    val uri = (item as? MediaWrapper)?.uri
                    val label = listOfNotNull(uri?.scheme?.uppercase(Locale.ROOT), uri?.host?.takeIf { it.isNotBlank() })
                        .joinToString(" · ")
                    CinemaShelfCard(key, item.title.orEmpty(), 0.dp, R.drawable.ic_stream_big,
                        detail = label, device = CinemaShelfDevice())
                }
                cards.mapIndexed { index, card -> CinemaGridItem(card, index) }
            }
            var options by remember { mutableStateOf<MediaWrapper?>(null) }
            LeanbackVerticalGrid(
                cells, historyFocus, Modifier.weight(1f), fixedColumns = 3, cardHeight = 92.dp,
                inset = 12.dp, bottomInset = 26.dp, up = leaveHistory,
                onOptions = { cell -> (history[cell.card.key] as? MediaWrapper)?.let { options = it } != null },
                onDetails = { cell, released ->
                    history[cell.card.key]?.let { openCinemaDetails(context, it, released) } == true
                },
            ) { cell ->
                history[cell.card.key]?.let(onItemClick)
                demo[cell.card.key]?.let { catalog.showSelection(context, it.title) }
            }
            options?.let { media ->
                PlaybackItemOptions(
                    media, onDismiss = { options = null },
                    onPlay = { onItemClick(media) },
                    onNext = { MediaUtils.insertNext(context, media) },
                    onAppend = { MediaUtils.appendMedia(context, media) },
                    onDetails = if (media.hasCinemaDetails()) ({ openCinemaDetails(context, media, released = true) }) else null,
                    onRemoveHistory = if (onRemoveHistory != null && media.id > 0L) ({
                        scope.launch {
                            if (onRemoveHistory(media)) address.tryCinemaFocus()
                            else Toast.makeText(context, R.string.tv_stream_remove_failed, Toast.LENGTH_SHORT).show()
                        }
                    }) else null,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamUrlField(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
    address: FocusRequester,
    play: FocusRequester,
    nav: FocusRequester?,
    onHistory: (() -> Boolean)?,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val editor = remember { FocusRequester() }
    val hint = stringResource(R.string.tv_stream_url_hint)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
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

    if (editing) {
        GlassSurface(radius = 18.dp, modifier = modifier.height(52.dp), highlighted = true, subtle = true) {
            BasicTextField(
                value = value, onValueChange = onValueChange,
                modifier = Modifier.fillMaxSize().focusRequester(editor).cinemaEdgeBoundary().onFocusChanged {
                    if (it.isFocused) editorFocused = true
                    else if (editorFocused) finishEditing(restoreFocus = false)
                }.onPreviewKeyEvent { event ->
                    val target = when (event.key) {
                        Key.DirectionUp -> nav?.let { it::tryCinemaFocus }
                        Key.DirectionDown -> onHistory
                        else -> null
                    }
                    if (imeVisible || target == null) false
                    else {
                        if (event.type == KeyEventType.KeyUp) {
                            finishEditing(restoreFocus = false)
                            target()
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
                keyboardActions = KeyboardActions(onDone = {
                    finishEditing()
                    onSubmit()
                }),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(hint, style = textStyle, color = CinemaTextWeak)
                        inner()
                    }
                },
            )
        }
    } else {
        CinemaButton(
            onClick = { onEditingChange(true) },
            modifier = modifier.height(52.dp).focusRequester(address)
                .cinemaEdgeBoundary(blockLeft = true, blockUp = nav == null, blockDown = onHistory == null).focusProperties {
                right = play
            }.onShelfDpad(Key.DirectionUp) { nav?.tryCinemaFocus() == true }
                .onShelfDpad(Key.DirectionDown) { onHistory?.invoke() == true }.semantics { if (value.isNotEmpty()) contentDescription = hint },
            radius = 18.dp,
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                value.ifEmpty { hint }, modifier = Modifier.padding(horizontal = 16.dp),
                fontSize = textStyle.fontSize,
                color = if (value.isEmpty()) CinemaTextMuted else LocalContentColor.current,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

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
