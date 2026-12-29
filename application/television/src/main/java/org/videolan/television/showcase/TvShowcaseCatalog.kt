package org.videolan.television.showcase

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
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

internal object EmptyShowcaseCatalog : TvShowcaseCatalog

// The debug-only startup provider registers this factory before any Activity is created.
internal object TvShowcaseCatalogProvider {
    var create: (suspend (String) -> TvShowcaseCatalog)? = null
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

internal data class ShowcaseArtwork(
    val bitmap: Bitmap,
    val tint: Int,
    val lighting: ArtworkLighting = ArtworkPalette.defaultLighting,
)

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
    val year: Int? = null,
    val durationMs: Long? = null,
) {
    val resumeMs get() = durationMs?.let { duration -> progress?.let { (duration * it).toLong() } }
}

internal enum class ShowcaseProtocol { All, Smb, Local, WebDav, Upnp }

internal data class ShowcaseDevice(
    val id: String,
    val title: String,
    val detail: String,
    val protocol: ShowcaseProtocol,
    val status: String? = null,
    val usage: Float? = null,
    val usageLabel: String? = null,
)

internal data class ShowcaseFolder(val id: String, val title: String, val detail: String, val covers: List<String>)

internal data class ShowcaseStream(val id: String, val title: String, val detail: String)

internal data class ShowcaseLabels(
    val featured: String,
    val albums: String,
    val directory: String,
    val protocols: List<String>,
    val toastPrefix: String,
)

internal data class ShowcaseChapter(val title: String, val timeMs: Long, val art: String)

internal data class ShowcaseDetail(
    val movie: ShowcaseMedia,
    val genre: String,
    val specifications: String,
    val location: String,
    val size: String,
    val chapters: List<ShowcaseChapter>,
    val related: List<ShowcaseMedia>,
)

internal data class ShowcaseAudio(val tracks: List<ShowcaseTrack>, val initialIndex: Int)

internal data class ShowcaseTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val art: String,
    val lengthMs: Long,
    val lyrics: List<String>,
)
