package org.videolan.television.showcase

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.core.os.ConfigurationCompat
import org.videolan.television.metadata.ArtworkLighting
import org.videolan.television.metadata.ArtworkPalette

internal interface TvShowcaseCatalog {
    val enabled: Boolean get() = false
    val continueWatching: List<ShowcaseMedia> get() = emptyList()
    val featured: List<ShowcaseMedia> get() = emptyList()
    val albums: List<ShowcaseMedia> get() = emptyList()
    val videos: List<ShowcaseMedia> get() = emptyList()
    val artists: List<ShowcaseMedia> get() = emptyList()
    val music: List<ShowcaseMedia> get() = emptyList()
    val devices: List<ShowcaseDevice> get() = emptyList()
    val folders: List<ShowcaseFolder> get() = emptyList()
    val directory: List<ShowcaseMedia> get() = emptyList()
    val streams: List<ShowcaseStream> get() = emptyList()
    val labels: ShowcaseLabels? get() = null
    suspend fun playDemo(context: Context, fromStart: Boolean): Boolean = false
    fun audio(id: String): ShowcaseAudio? = null
    suspend fun audioDemoUri(context: Context): Uri? = null
    fun detail(id: String): ShowcaseDetail? = null
    fun artwork(id: String, hero: Boolean = false): ShowcaseArtwork? = null
}

private object EmptyShowcaseCatalog : TvShowcaseCatalog

// The debug-only startup provider registers this factory before any Activity is created.
internal object TvShowcaseCatalogProvider {
    var create: (suspend (String) -> TvShowcaseCatalog)? = null
}

internal val LocalTvShowcaseCatalog = staticCompositionLocalOf<TvShowcaseCatalog> { EmptyShowcaseCatalog }

@Composable
internal fun rememberTvShowcaseCatalog(): TvShowcaseCatalog {
    val create = TvShowcaseCatalogProvider.create ?: return EmptyShowcaseCatalog
    if (LocalInspectionMode.current) return EmptyShowcaseCatalog
    val language = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]?.language.orEmpty()
    return produceState<TvShowcaseCatalog>(EmptyShowcaseCatalog, language) {
        value = create(language)
    }.value
}

internal fun TvShowcaseCatalog.showSelection(context: Context, title: String) {
    labels?.let { Toast.makeText(context, "${it.toastPrefix} · $title", Toast.LENGTH_SHORT).show() }
}

internal suspend fun TvShowcaseCatalog.playDemoOrShowSelection(
    context: Context,
    title: String,
    fromStart: Boolean = false,
) {
    if (!playDemo(context, fromStart)) showSelection(context, title)
}

@Immutable
internal data class ShowcaseArtwork(
    val image: ImageBitmap,
    val tint: Int,
    val lighting: ArtworkLighting = ArtworkPalette.defaultLighting,
)

@Immutable
internal data class ShowcaseMedia(
    val id: String,
    val title: String,
    val detail: String,
    val art: String,
    val badge: String? = null,
    val synopsis: String? = null,
    val progress: Float? = null,
    val resumeLabel: String? = null,
    val originalTitle: String? = null,
)

internal enum class ShowcaseProtocol { All, Smb, Local, WebDav, Upnp }

@Immutable
internal data class ShowcaseDevice(
    val id: String,
    val title: String,
    val detail: String,
    val protocol: ShowcaseProtocol,
    val status: String? = null,
    val usage: Float? = null,
    val usageLabel: String? = null,
)

@Immutable
internal data class ShowcaseFolder(val id: String, val title: String, val detail: String, val covers: List<String>)

@Immutable
internal data class ShowcaseStream(val id: String, val title: String, val detail: String)

@Immutable
internal data class ShowcaseLabels(
    val featured: String,
    val albums: String,
    val directory: String,
    val protocols: List<String>,
    val toastPrefix: String,
)

@Immutable
internal data class ShowcaseChapter(val title: String, val timeMs: Long, val art: String)

@Immutable
internal data class ShowcaseDetail(
    val movie: ShowcaseMedia,
    val genre: String,
    val specifications: String,
    val location: String,
    val size: String,
    val chapters: List<ShowcaseChapter>,
    val related: List<ShowcaseMedia>,
)

@Immutable
internal data class ShowcaseAudio(val tracks: List<ShowcaseTrack>, val initialIndex: Int)

@Immutable
internal data class ShowcaseTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val art: String,
    val lengthMs: Long,
    val lyrics: List<String>,
)
