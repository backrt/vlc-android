package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.InfuseCodecBadgeRow
import org.videolan.vlc.getAllTracks
import org.videolan.television.viewmodel.parseTvMedia
import org.videolan.television.viewmodel.toTrackData
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.format.Formatter
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.di.posterUi
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.metadata.PosterMetadata
import org.videolan.television.viewmodel.resumeProgress
import org.videolan.vlc.providers.BrowserProvider.FolderPreviewEntry
import java.util.Locale

internal class BrowserInspectorView(context: Context, private val scope: CoroutineScope) : ScrollView(context) {
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(16), context.dp(16), context.dp(16), context.dp(16))
    }
    private val cover = object : ImageView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(width, width * 9 / 16)
        }
    }.apply {
        setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(10))
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        background = InfuseSurfaceDrawables(context).groupedPanel(12f)
        clipToOutline = true
    }
    private val title = context.cinemaText(size = 22f).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        maxLines = 2
    }
    private val path = context.cinemaText(size = 13f, color = CinemaStyle.Muted).apply { maxLines = 3 }
    private val facts = context.cinemaText(size = 13f, color = InfuseTokens.TEXT_SECONDARY).apply { maxLines = 3 }
    private val badges = InfuseCodecBadgeRow(context)
    private val codecCache = android.util.LruCache<String, List<String>>(24)
    private val progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressDrawable = CinemaStyle.progress(context, 3f)
    }
    private val movieFacts = context.cinemaText(size = 14f, color = CinemaStyle.AccentLight)
    private val synopsis = context.cinemaText(size = 14f).apply { maxLines = 5 }
    private val services by lazy { context.posterUi() }
    private val children = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val hint = context.cinemaText(size = 12f, color = CinemaStyle.Muted).apply { maxLines = 2 }
    private var previewJob: Job? = null
    private var inspection: Inspection? = null
    private var stateLabel = 0

    private data class Inspection(val item: MediaLibraryItem, val card: CinemaShelfCard, val entries: List<FolderPreviewEntry>)

    init {
        isFocusable = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        isVerticalScrollBarEnabled = true
        background = InfuseSurfaceDrawables(context).groupedPanel()
        foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), GradientDrawable().apply {
                cornerRadius = context.dp(14).toFloat()
                setColor(Color.TRANSPARENT)
                setStroke(context.dp(2), CinemaStyle.AccentLight)
            })
        }
        if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        addView(content)
        content.addView(cover, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        listOf(title, path, movieFacts, facts, badges, synopsis, progressBar, children, hint).forEach {
            content.addView(it, LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, if (it === progressBar) context.dp(3) else LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = context.dp(8) })
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val direction = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 1
            else -> return super.dispatchKeyEvent(event)
        }
        if (!isFocused || !event.hasNoModifiers()) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) smoothScrollBy(0, direction * (height * 3 / 4))
        return true
    }

    fun showState(label: Int) {
        if (inspection == null && stateLabel == label) return
        previewJob?.cancel()
        inspection = null
        isFocusable = false
        cinemaAmbient()?.setFallback(null)
        stateLabel = label
        scrollTo(0, 0)
        title.setText(label)
        cover.setImageDrawable(null)
        listOf(cover, path, movieFacts, facts, badges, synopsis, progressBar, children, hint).forEach { it.visibility = GONE }
    }

    fun show(
        item: MediaLibraryItem,
        card: CinemaShelfCard,
        entries: List<FolderPreviewEntry>,
        loadMetadata: suspend (MediaWrapper) -> MediaWrapper,
    ) {
        val next = Inspection(item, card, entries)
        val previous = inspection
        if (next == previous) return
        inspection = next
        isFocusable = true
        if (previous?.card?.key != card.key) cinemaAmbient()?.setFallback(null)
        val folder = item.isBrowserFolder()
        val original = item as? MediaWrapper
        val uri = item.browserUri()
        val originalTitle = item.title?.takeIf(String::isNotBlank) ?: card.title
        if (previous?.card?.key != card.key || folder) showMovieDetails(originalTitle, null)
        path.text = uri?.browserDisplayPath().orEmpty()
        val cachedBadges = codecCache.get(card.key)
        badges.setBadges(if (folder) emptyList() else cachedBadges.orEmpty())
        path.visibility = if (path.text.isNotBlank()) VISIBLE else GONE
        hint.setText(when {
            folder -> R.string.tv_browser_folder_keys
            original?.type?.canOpenBrowserFile() == true -> R.string.tv_browser_media_keys
            else -> R.string.tv_browser_file_keys
        })
        hint.visibility = VISIBLE
        if (folder) {
            previewJob?.cancel()
            cover.visibility = VISIBLE
            cover.setPadding(context.dp(28), context.dp(28), context.dp(28), context.dp(28))
            cover.scaleType = ImageView.ScaleType.CENTER_INSIDE
            cover.imageTintList = ColorStateList.valueOf(InfuseTokens.TEXT_SECONDARY)
            cover.setImageResource(card.icon)
            progressBar.visibility = GONE
            showFacts(listOfNotNull(
                card.detail?.replace(org.videolan.vlc.util.folderReplacementMarker, "•")
                    ?.replace(org.videolan.vlc.util.fileReplacementMarker, "•"),
                uri?.scheme?.let { if (it == "file") context.getString(R.string.tv_browser_local) else it.uppercase(Locale.ROOT) },
            ))
            showChildren(entries)
            if (previous?.card?.key != card.key) scrollTo(0, 0)
            return
        }
        children.visibility = GONE
        children.removeAllViews()
        showMediaFacts(original, null)
        if (previous?.card?.key == card.key && previous.card.artKey == card.artKey && previewJob?.isActive == true) return
        previewJob?.cancel()
        scrollTo(0, 0)
        cover.visibility = VISIBLE
        cover.setPadding(context.dp(28), context.dp(28), context.dp(28), context.dp(28))
        cover.scaleType = ImageView.ScaleType.CENTER_INSIDE
        cover.imageTintList = ColorStateList.valueOf(CinemaStyle.Accent)
        cover.setImageDrawable(ContextCompat.getDrawable(context, card.icon))
        if (original == null) return
        original.posterInput()?.let { services.posterRepository().enqueueIfNeeded(it) }
        previewJob = scope.launch {
            delay(65)
            fun stillSelected() = inspection?.card?.let { it.key == card.key && it.artKey == card.artKey } == true
            val (media, size) = withContext(Dispatchers.IO) { loadMetadata(original) to uri?.let(context::browserFileSize) }
            if (!stillSelected()) return@launch
            showMediaFacts(media, size)
            if (!media.type.isBrowserPlayable()) return@launch
            fun paint(bitmap: android.graphics.Bitmap?) {
                if (!stillSelected() || bitmap == null) return
                cover.setPadding(0, 0, 0, 0)
                cover.scaleType = if (card.wideArtwork) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                cover.imageTintList = null
                cover.setImageBitmap(bitmap)
                cinemaAmbient()?.setFallback(bitmap)
            }
            if (cachedBadges == null) launch {
                val labels = withContext(Dispatchers.IO) {
                    runCatching {
                        parseTvMedia(context, media) { parsed ->
                            mediaDetailSpecs(parsed.getAllTracks().map { it.toTrackData() }, media.width, media.height).badges
                        }
                    }.getOrNull()
                }
                if (stillSelected()) {
                    if (labels != null) codecCache.put(card.key, labels)
                    badges.setBadges(labels ?: listOfNotNull(videoResolutionBadge(media.width, media.height)))
                }
            }
            val input = media.posterInput()
            if (input == null) {
                paint(media.catalogArtwork(wide = card.wideArtwork)?.bitmap)
                return@launch
            }
            val posters = services.posterRepository()
            posters.enqueueIfNeeded(input)
            posters.metadataVersionFlow.map { posters.cardMetadata(input) }.distinctUntilChanged()
                .collectLatest { value ->
                    if (!stillSelected()) return@collectLatest
                    showMovieDetails(originalTitle, value.snapshot?.metadata)
                    val image = services.metadataProvider().loadArtwork(media, ArtworkRole.Backdrop, 480)
                        ?: media.catalogArtwork(true)?.takeIf { it.bitmap.width > it.bitmap.height }
                    paint(image?.bitmap)
                }
        }
    }

    private fun showMovieDetails(fallback: String, metadata: PosterMetadata?) {
        title.text = metadata?.title ?: fallback
        movieFacts.text = listOfNotNull(metadata?.year?.toString(), metadata?.rating?.let { context.posterRating(it) })
            .joinToString(" · ")
        movieFacts.visibility = if (movieFacts.text.isEmpty()) GONE else VISIBLE
        synopsis.text = metadata?.synopsis.orEmpty()
        synopsis.visibility = if (synopsis.text.isEmpty()) GONE else VISIBLE
    }

    private fun showFacts(labels: List<String>) {
        facts.text = labels.filter(String::isNotBlank).joinToString(" · ")
        facts.visibility = if (facts.text.isEmpty()) GONE else VISIBLE
    }

    private fun showMediaFacts(media: MediaWrapper?, size: Long?) {
        val percent = media?.resumeProgress?.let { (it * 100).toInt() }
        progressBar.visibility = if (percent == null) GONE else VISIBLE
        if (percent != null) progressBar.progress = percent
        showFacts(listOfNotNull(browserFileFormat(media?.fileName)) +
            browserMediaFacts(media?.length ?: 0L, media?.width ?: 0, media?.height ?: 0, size?.let { Formatter.formatFileSize(context, it) }) +
            listOfNotNull(percent?.let { context.getString(R.string.tv_browser_progress, it) }))
    }

    private fun showChildren(entries: List<FolderPreviewEntry>) {
        children.removeAllViews()
        children.visibility = if (entries.isEmpty()) GONE else VISIBLE
        if (entries.isEmpty()) return
        children.addView(context.cinemaText(context.getString(R.string.tv_browser_inspector), 13f, CinemaStyle.Muted))
        entries.forEach { entry ->
            val row = context.cinemaText(entry.name, 13f).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                minimumHeight = context.dp(25)
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(context.dp(8), 0, context.dp(8), 0)
                val icon = ContextCompat.getDrawable(context, if (entry.directory) R.drawable.ic_folder else R.drawable.ic_unknown)?.mutate()
                icon?.setTint(CinemaStyle.Accent)
                icon?.setBounds(0, 0, context.dp(15), context.dp(15))
                setCompoundDrawablesRelative(icon, null, null, null)
                compoundDrawablePadding = context.dp(6)
            }
            children.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(4)
            })
        }
    }

    override fun onDetachedFromWindow() {
        previewJob?.cancel()
        inspection = null
        super.onDetachedFromWindow()
    }
}
