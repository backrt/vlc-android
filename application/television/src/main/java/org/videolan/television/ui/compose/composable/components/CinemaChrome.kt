package org.videolan.television.ui.compose.composable.components

import org.videolan.television.ui.compose.theme.CinemaWarmLight
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaFocusTop
import org.videolan.television.ui.compose.theme.CinemaDepth
import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import androidx.annotation.StringRes
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.videolan.television.R
import org.videolan.television.ui.compose.theme.CinemaBlack

internal val LocalCinemaBrowseAction = staticCompositionLocalOf<(() -> Unit)?> { null }

internal val CinemaSubpageInset = 48.dp

@Composable
internal fun CinemaSubpageBar(
    onBack: () -> Unit,
    backModifier: Modifier = Modifier,
    backDown: FocusRequester? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = CinemaSubpageInset).heightIn(min = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconButton(
            Icons.AutoMirrored.Filled.ArrowBack, R.string.tv_detail_back,
            down = backDown, modifier = backModifier, onClick = onBack,
        )
        content()
        TvClock()
    }
}

internal fun Modifier.cinemaAtmosphere() = drawWithCache {
    val base = Brush.verticalGradient(listOf(CinemaDepth, CinemaBlack))
    val copper = Brush.radialGradient(
        listOf(CinemaCopperGlow.copy(alpha = .11f), Color.Transparent),
        center = Offset(size.width * 0.68f, -size.height * 0.04f),
        radius = size.width * 0.73f,
    )
    val warm = Brush.radialGradient(
        listOf(CinemaWarmLight.copy(alpha = .06f), Color.Transparent),
        center = Offset(size.width * 0.08f, size.height * 0.19f),
        radius = size.width * 0.48f,
    )
    onDrawBehind {
        drawRect(base)
        drawRect(copper)
        drawRect(warm)
    }
}

@Composable
internal fun CinemaFilterTabs(
    labels: List<Int>,
    selected: Int,
    modifier: Modifier = Modifier,
    entryFocus: FocusRequester? = null,
    up: FocusRequester? = null,
    onEnterContent: (() -> Unit)? = null,
    onSelect: (Int) -> Unit,
) = CinemaTextTabs(labels.map { stringResource(it) }, selected, modifier, entryFocus, up, onEnterContent, onSelect)

@Composable
internal fun CinemaTextTabs(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    entryFocus: FocusRequester? = null,
    up: FocusRequester? = null,
    onEnterContent: (() -> Unit)? = null,
    onSelect: (Int) -> Unit,
) {
    val selection = rememberCinemaTabSelection(selected, onSelect, onEnterContent)
    val requesters = remember(labels.size) { List(labels.size) { FocusRequester() } }
    Row(
        // Keep the first label near the content inset.
        modifier.offset(x = (-10).dp).padding(top = 2.dp, end = 8.dp, bottom = 2.dp)
            .selectableGroup().preferTabOnEnter(requesters.getOrNull(selected)).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEachIndexed { index, label ->
            CinemaFilterTab(
                label, index == selected,
                modifier = Modifier.tabItemFocus(requesters[index], entryFocus.takeIf { index == selected })
                    .focusProperties { if (up != null) this.up = up }
                    .cinemaTabKeys(selection, index, Key.DirectionDown.takeIf { onEnterContent != null }),
                onFocus = { selection.onFocus(index, it) },
                onClick = { selection.commit(index) },
            )
        }
    }
}

@Composable
private fun CinemaFilterTab(label: String, selected: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    CinemaTab(selected, onClick, modifier, onFocus = onFocus) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 14.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun CinemaAction(
    @StringRes label: Int,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    enabled: Boolean = true,
    accented: Boolean = false,
    onClick: () -> Unit,
) = CinemaAction(stringResource(label), icon, modifier, prominent, enabled, accented, onClick)

@Composable
internal fun CinemaAction(
    label: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    enabled: Boolean = true,
    accented: Boolean = false,
    onClick: () -> Unit,
) {
    CinemaButton(
        onClick, modifier.heightIn(min = 42.dp), primary = prominent, enabled = enabled,
        selected = true.takeIf { accented }, radius = 22.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(17.dp))
            Text(label)
        }
    }
}


@Composable
internal fun CinemaSwitchIndicator(checked: Boolean, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        modifier = if (checked && enabled) Modifier.drawWithCache {
            val radius = 16.dp.toPx()
            val track = Size(52.dp.toPx(), radius * 2)
            val start = Offset((size.width - track.width) / 2, (size.height - track.height) / 2)
            val brush = Brush.horizontalGradient(listOf(CinemaCopperStart, CinemaCopperEnd), start.x, start.x + track.width)
            onDrawBehind { drawRoundRect(brush, start, track, CornerRadius(radius)) }
        } else Modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = CinemaFocusTop,
            checkedTrackColor = Color.Transparent,
            uncheckedThumbColor = CinemaTextMuted,
            uncheckedTrackColor = CinemaBlack,
            uncheckedBorderColor = CinemaTextMuted.copy(alpha = .55f),
        ),
    )
}
