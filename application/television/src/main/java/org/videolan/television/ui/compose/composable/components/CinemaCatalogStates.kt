package org.videolan.television.ui.compose.composable.components

import org.videolan.television.ui.compose.theme.CinemaWarmLight
import org.videolan.television.ui.compose.theme.CinemaGlass
import org.videolan.television.ui.compose.theme.CinemaDepth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.videolan.television.R
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaTextMuted

@Composable
internal fun CinemaCatalogLoading(wide: Boolean, onBrowse: () -> Unit) {
    Column(Modifier.padding(start = 8.dp, top = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.tv_cinema_library_loading), color = CinemaCopperLight, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(if (wide) 3 else 4) {
                CinemaCatalogSkeleton(wide, Modifier.width(if (wide) 168.dp else 94.dp))
            }
        }
        CinemaAction(R.string.tv_cinema_browse_nas, Icons.Default.FolderOpen,
            modifier = Modifier.cinemaHorizontalEdges(start = true, end = false, blockDown = true),
            prominent = true, onClick = onBrowse)
    }
}

@Composable
internal fun CinemaCatalogSkeleton(wide: Boolean, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9f else 2f / 3f).skeletonFilm())
        Box(Modifier.fillMaxWidth(0.64f).height(5.dp).skeletonFilm())
        Box(Modifier.fillMaxWidth(0.38f).height(4.dp).skeletonFilm())
    }
}

private fun Modifier.skeletonFilm() = specularRim(12.dp, subtle = true) { 0.24f }
    .clip(RoundedCornerShape(12.dp))
    .drawWithCache {
        val film = Brush.linearGradient(listOf(CinemaGlass, CinemaWarmLight.copy(alpha = .11f), CinemaDepth))
        onDrawBehind { drawRect(film) }
    }

@Composable
internal fun CinemaCatalogEmpty(
    onBrowse: () -> Unit,
    onScan: (() -> Unit)? = null,
    title: Int = R.string.tv_cinema_library_empty,
    body: Int? = R.string.tv_cinema_library_empty_hint,
    onPermission: (() -> Unit)? = null,
) {
    Column(Modifier.padding(start = 8.dp, top = 46.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
        if (body != null) Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = CinemaTextMuted)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onPermission != null) {
                CinemaAction(R.string.permission_ask_again, Icons.Default.Lock,
                    modifier = Modifier.cinemaRowEdge(0, 1, blockDown = true), prominent = true, onClick = onPermission)
            }
            CinemaAction(R.string.tv_cinema_browse_nas, Icons.Default.FolderOpen,
                modifier = Modifier.cinemaHorizontalEdges(start = onPermission == null, end = onScan == null, blockDown = true),
                prominent = onPermission == null, onClick = onBrowse)
            if (onScan != null) {
                CinemaAction(R.string.button_medialibrary_preferences, Icons.Default.Refresh,
                    modifier = Modifier.cinemaRowEdge(1, 1, blockDown = true), onClick = onScan)
            }
        }
    }
}
