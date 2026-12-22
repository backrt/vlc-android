package org.videolan.television.ui.compose.composable.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary

private val SearchFieldRadius = 22.dp
private val SearchFieldShape = RoundedCornerShape(SearchFieldRadius)

@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CinemaSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    field: FocusRequester,
    modifier: Modifier = Modifier,
    up: FocusRequester? = null,
    down: FocusRequester? = null,
    left: FocusRequester? = null,
    right: FocusRequester? = null,
    onMoveDown: (() -> Boolean)? = null,
) {
    val editor = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.isImeVisible
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = CinemaTextPrimary)
    var editing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var editorFocused by remember { mutableStateOf(false) }
    var imeShown by remember { mutableStateOf(false) }
    var returnToField by remember { mutableStateOf(false) }
    var exitDirection by remember { mutableStateOf<FocusDirection?>(null) }

    fun finishEditing(restoreFocus: Boolean = true) {
        keyboard?.hide()
        imeShown = false
        editorFocused = false
        returnToField = restoreFocus
        editing = false
    }

    BackHandler(editing) { finishEditing() }
    LaunchedEffect(editing) {
        if (editing) {
            editor.requestFocus()
            withFrameNanos { }
            keyboard?.show()
        } else if (returnToField) {
            returnToField = false
            field.requestFocus()
            exitDirection?.let {
                if (it != FocusDirection.Down || onMoveDown?.invoke() != true) focusManager.moveFocus(it)
            }
            exitDirection = null
        }
    }
    LaunchedEffect(editing, imeVisible) {
        if (editing && imeVisible) imeShown = true
        if (editing && !imeVisible && imeShown) finishEditing()
    }

    // Keep the requester attached while the read-only button swaps with the editor.
    GlassSurface(
        SearchFieldRadius, modifier.height(44.dp).focusRequester(field).focusGroup(),
        highlighted = focused || editing, subtle = true,
    ) {
        if (editing) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxSize().clip(SearchFieldShape)
                    .focusRequester(editor)
                    .cinemaEdgeBoundary()
                    .onFocusChanged {
                        if (it.isFocused) editorFocused = true
                        else if (editorFocused) finishEditing(restoreFocus = false)
                    }
                    .onPreviewKeyEvent { event ->
                        val direction = when (event.key) {
                            Key.DirectionUp -> FocusDirection.Up
                            Key.DirectionDown -> FocusDirection.Down
                            else -> null
                        }
                        if (direction == null || imeVisible) false
                        else {
                            if (event.type == KeyEventType.KeyUp) {
                                exitDirection = direction
                                finishEditing()
                            }
                            true
                        }
                    }
                    .semantics { contentDescription = hint },
                singleLine = true,
                textStyle = textStyle,
                cursorBrush = SolidColor(CinemaCopperLight),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = false),
                keyboardActions = KeyboardActions(onSearch = { finishEditing() }),
                decorationBox = { inner ->
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 15.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Search, null, Modifier.size(18.dp), tint = CinemaCopperLight)
                        Box(Modifier.weight(1f)) {
                            if (value.isEmpty()) Text(
                                hint, style = textStyle, color = CinemaTextMuted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            inner()
                        }
                    }
                },
            )
        } else {
            Row(
                Modifier.fillMaxSize()
                    .cinemaEdgeBoundary(blockLeft = left == null, blockRight = right == null, blockUp = up == null)
                    .focusProperties {
                        up?.let { this.up = it }
                        down?.let { this.down = it }
                        left?.let { this.left = it }
                        right?.let { this.right = it }
                    }
                    .onFocusChanged { focused = it.isFocused }
                    .onShelfDpad(Key.DirectionDown) { onMoveDown?.invoke() == true }
                    .clip(SearchFieldShape)
                    .clickable(interactionSource = null, indication = null, role = Role.Button) { editing = true }
                    .semantics { if (value.isNotEmpty()) contentDescription = hint }
                    .padding(horizontal = 15.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, null, Modifier.size(18.dp), tint = CinemaCopperLight)
                Text(
                    value.ifEmpty { hint }, style = textStyle,
                    color = if (value.isEmpty()) CinemaTextMuted else CinemaTextPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
