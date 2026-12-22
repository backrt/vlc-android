package org.videolan.television.ui.compose.composable.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.ui.compose.composable.components.CinemaWideCard
import org.videolan.television.ui.compose.composable.components.ItemOptions
import org.videolan.television.ui.compose.composable.components.SourceGreen
import org.videolan.television.ui.compose.composable.components.openCinemaDetails
import org.videolan.television.ui.compose.composable.components.openDetailsOnKey
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.utils.getDescriptionAnnotated
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.vlc.util.MediaListEntry
import java.util.Locale

internal enum class SourceKind { Storage, Network, Favorite }

internal data class CinemaSource(
    val item: MediaLibraryItem,
    val kind: SourceKind,
    val detail: String?,
    val discovered: Boolean = false,
) {
    val key = item.homeMediaKey()
}

internal fun BrowseSources.asCinemaSources(): List<CinemaSource> {
    val discoveredDevices = networks.filterIsInstance<MediaWrapper>()
    val discoveredKeys = discoveredDevices.mapTo(mutableSetOf()) { it.homeMediaKey() }
    return storages.orEmpty().mapIndexed { index, item ->
        CinemaSource(item, SourceKind.Storage, storagesDescription?.takeIf { it.first == index }?.second)
    } + discoveredDevices.map { CinemaSource(it, SourceKind.Network, it.description, discovered = true) } +
        favorites.orEmpty().mapIndexed { index, item ->
            CinemaSource(item, SourceKind.Favorite, favoritesDescription?.takeIf { it.first == index }?.second,
                discovered = item.homeMediaKey() in discoveredKeys)
        }
}

internal data class SourceShelfAction(val card: CinemaShelfCard, val onClick: () -> Unit)

@Composable
internal fun CinemaSourceShelf(
    sources: List<CinemaSource>,
    horizontalInset: Dp,
    contextMenu: Boolean,
    verticalInset: Dp = 14.dp,
    cardWidth: Dp = 280.dp,
    leading: List<SourceShelfAction> = emptyList(),
    shortcuts: List<SourceShelfAction> = emptyList(),
    selection: CinemaShelfSelection = rememberCinemaShelfSelection(),
    onMoveUp: (() -> Boolean)? = null,
    onMoveDown: (() -> Boolean)? = null,
    onOpen: (MediaLibraryItem) -> Unit,
) {
    val context = LocalContext.current
    val discoveredLabel = stringResource(R.string.tv_cinema_device_discovered)
    val index = remember(sources) { sources.associateBy { it.key } }
    val startCards = leading.map { it.card }
    val endCards = shortcuts.map { it.card }
    val cards = remember(index, cardWidth, discoveredLabel, startCards, endCards) {
        startCards + index.values.map { source ->
            source.shelfCard(cardWidth, discoveredLabel)
        } + endCards
    }
    val actions = (leading + shortcuts).associateBy { it.card.key }
    var menu by remember { mutableStateOf<Pair<MediaLibraryItem, Int>?>(null) }
    Box {
        LeanbackCinemaShelf(
            cards, horizontalInset, selection = selection, verticalInset = verticalInset, spacing = 16.dp,
            onMoveUp = onMoveUp, onMoveDown = onMoveDown,
            onOptions = { key, position ->
                val source = index[key]
                if (contextMenu && source != null) {
                    menu = source.item to (position - leading.size)
                    true
                } else false
            },
            onDetails = { key, released -> index[key]?.let { openCinemaDetails(context, it.item, released) } == true },
            onClick = { key -> index[key]?.let { onOpen(it.item) } ?: actions[key]?.onClick?.invoke() },
        )
        menu?.let { (item, position) -> ItemOptions(item, position, MediaListEntry.BROWSER, onDismiss = { menu = null }) }
    }
}

internal fun CinemaSource.shelfCard(width: Dp, discoveredLabel: String) = CinemaShelfCard(
    key, item.title.orEmpty(), width, icon(), detail = description(),
    tint = (if (discovered) SourceGreen else CinemaCopperLight).toArgb(),
    device = CinemaShelfDevice(discoveredLabel.takeIf { discovered }),
)

private fun CinemaSource.description(): String {
    val uri = (item as? MediaWrapper)?.uri
    val host = uri?.host?.takeIf { it.isNotBlank() }
    val protocol = uri?.scheme?.uppercase(Locale.ROOT)?.takeUnless { it == "FILE" || it == "CONTENT" }
    val location = listOfNotNull(protocol, host).joinToString(" · ").ifBlank { uri?.path.orEmpty() }
    return detail?.takeIf { it.isNotBlank() } ?: item.description?.takeIf { it.isNotBlank() } ?: location
}

private fun CinemaSource.icon() = when (kind) {
    SourceKind.Storage -> R.drawable.ic_storage
    SourceKind.Network -> R.drawable.ic_network_big
    SourceKind.Favorite -> R.drawable.ic_folder
}

@Composable
internal fun CinemaSourceCard(
    source: CinemaSource,
    index: Int,
    modifier: Modifier,
    entry: MediaListEntry,
    contextMenu: Boolean,
    onOpen: () -> Unit,
) {
    val item = source.item
    val detail = remember(source.key, source.detail, item.description) { source.description().getDescriptionAnnotated() }
    var showMenu by remember { mutableStateOf(false) }
    CinemaWideCard(
        title = item.title.orEmpty(),
        detail = detail,
        icon = painterResource(source.icon()),
        modifier = modifier.openDetailsOnKey(item),
        discovered = source.discovered,
        onLongClick = if (contextMenu) ({ showMenu = true }) else null,
        onClick = onOpen,
    )
    if (showMenu) {
        ItemOptions(item, index, entry, onDismiss = { showMenu = false })
    }
}
