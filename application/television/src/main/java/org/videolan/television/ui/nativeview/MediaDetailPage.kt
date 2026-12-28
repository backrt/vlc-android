package org.videolan.television.ui.nativeview

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.television.R
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.viewmodel.TrackData
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.util.LocaleUtil

internal data class MediaDetailContent(
    val title: String,
    val year: Int? = null,
    val section: String = "",
    val originalTitle: String? = null,
    val duration: String? = null,
    val resolution: String? = null,
    val specifications: String? = null,
    val synopsis: String? = null,
    val source: String? = null,
    val backdrop: Bitmap? = null,
    val poster: Bitmap? = null,
    val rating: String? = null,
    val resume: Boolean = false,
    val favorite: Boolean? = null,
) {
    val facts get() = listOfNotNull(year?.toString(), rating, duration, resolution, specifications?.takeIf(String::isNotBlank))
        .joinToString("  ·  ")
}

internal class MediaDetailPage(private val activity: Activity) {
    val view = CinemaToolPage(activity, "", clock = true)
    private val section = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(activity).apply {
        isFocusable = false
        descendantFocusability = ScrollView.FOCUS_AFTER_DESCENDANTS
        clipToPadding = false
        isVerticalScrollBarEnabled = false
        addView(section, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    private val hero = DetailBackdrop(activity)
    private val poster = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        background = CinemaStyle.card(activity, 10f)
        clipToOutline = true
        isVisible = false
    }
    private val title = activity.cinemaText(size = 38f).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        maxLines = 2
    }
    private val original = activity.cinemaText(size = 17f, color = CinemaStyle.Muted)
    private val facts = activity.cinemaText(size = 15f, color = CinemaStyle.AccentLight)
    private val synopsis = activity.cinemaText(size = 17f).apply { setLineSpacing(activity.dp(3).toFloat(), 1f) }
    private val source = activity.cinemaText(size = 13f, color = CinemaStyle.Muted).apply { maxLines = 2 }
    private val actions = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
    private val play = activity.mediaPrimaryButton(activity.getString(R.string.tv_detail_play_now)) {}
    private val restart = activity.mediaCircleButton(R.drawable.ic_repeat, R.string.play_from_start) {}
    private val subtitle = activity.mediaCircleButton(R.drawable.ic_subtitles, R.string.download_subtitles) {}
    private val playlist = activity.mediaCircleButton(R.drawable.ic_addtoplaylist, R.string.add_to_playlist) {}
    private val tracks = activity.cinemaButton(activity.getString(R.string.tv_detail_tracks)) {}
    private val favorite = activity.mediaCircleButton(R.drawable.ic_favorite, R.string.tv_detail_favorite_add) {}
    private val info = activity.mediaCircleButton(R.drawable.ic_information, R.string.info) {}
    private val more = activity.mediaCircleButton(R.drawable.ic_nav_more, R.string.more) {}
    private val buttons = listOf(play, restart, subtitle, playlist, tracks, favorite, info, more)
    private val chapters = DetailShelf(R.string.tv_detail_chapter_preview)
    private val related = DetailShelf(R.string.tv_detail_same_folder)
    private val loadingView = ProgressBar(activity)
    private val unavailable = activity.cinemaText(activity.getString(R.string.tv_brand_material_unavailable), 21f)
    private var rendered = false

    init {
        val text = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            background = CinemaStyle.card(activity, 18f)
            setPaddingRelative(activity.dp(16), activity.dp(20), activity.dp(16), activity.dp(14))
            addView(title, lineParams(0))
            addView(original, lineParams(4))
            addView(facts, lineParams(8))
            addView(synopsis, lineParams(10))
            addView(source, lineParams(8))
            buttons.forEach { actions.addMediaControl(it, if (it === play || it === tracks) WRAP_CONTENT else activity.dp(44)) }
            addView(actions, lineParams(18))
        }
        hero.addView(LinearLayout(activity).apply {
            gravity = Gravity.BOTTOM
            addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(poster, LinearLayout.LayoutParams(activity.dp(104), activity.dp(156)).apply {
                marginStart = activity.dp(14)
                bottomMargin = activity.dp(14)
            })
        }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        section.addView(hero, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        for (shelf in listOf(chapters, related)) {
            section.addView(shelf, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = activity.dp(CinemaShelfRowSpacing)
            })
        }
        view.addView(FrameLayout(activity).apply {
            addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(loadingView, FrameLayout.LayoutParams(activity.dp(32), activity.dp(32), Gravity.CENTER))
            addView(unavailable, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        view.back.mediaVerticalFocus(down = ::focusPlay)
        buttons.forEach { button ->
            button.mediaVerticalFocus(up = view.back::requestCinemaNativeFocus, down = {
                chapters.enter() || related.enter()
            })
        }
        chapters.grid.moveUp = ::focusPlay
        chapters.grid.moveDown = related::enter
        related.grid.moveUp = { chapters.enter() || focusPlay() }
        chapters.grid.focusFallback = ::focusPlay
        related.grid.focusFallback = ::focusPlay
    }

    private fun lineParams(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = activity.dp(top) }

    fun focusPlay() = play.isShown && play.requestCinemaNativeFocus()

    fun status(loading: Boolean) {
        view.cinemaAmbient()?.setFallback(null)
        scroll.isVisible = false
        loadingView.isVisible = loading
        unavailable.isVisible = !loading
        view.doOnLayout { if (!rendered) view.back.requestFocus() }
    }

    fun render(
        content: MediaDetailContent,
        chapters: List<CinemaShelfCard>,
        related: List<CinemaShelfCard>,
        onPlay: () -> Unit,
        onStart: (() -> Unit)? = null,
        onDownload: (() -> Unit)? = null,
        onPlaylist: (() -> Unit)? = null,
        onTracks: (View, Boolean) -> Unit,
        onMore: (View) -> Unit,
        onFavorite: () -> Unit,
        onTile: (String) -> Unit,
        onRelatedOptions: (String, View) -> Boolean = { _, _ -> false },
        loadArtwork: suspend (CinemaShelfCard) -> MediaArtwork? = { null },
    ) {
        val firstRender = !rendered
        rendered = true
        scroll.isVisible = true
        loadingView.isVisible = false
        unavailable.isVisible = false
        view.setSection(content.section, null)
        title.text = content.title
        original.bindLine(content.originalTitle)
        facts.bindLine(content.facts)
        synopsis.bindLine(content.synopsis)
        source.bindLine(content.source)
        hero.bind(content.backdrop)
        view.cinemaAmbient()?.setFallback(content.backdrop ?: content.poster)
        poster.setImageBitmap(content.poster)
        poster.isVisible = content.poster != null
        play.setText(if (content.resume) R.string.tv_cinema_continue_playing else R.string.tv_detail_play_now)
        play.setOnClickListener { onPlay() }
        buttons.forEach { it.setOnLongClickListener { origin -> onMore(origin); true } }
        restart.bindAction(onStart)
        subtitle.bindAction(onDownload)
        playlist.bindAction(onPlaylist)
        tracks.isVisible = onStart != null
        tracks.setOnClickListener { onTracks(tracks, true) }
        info.setOnClickListener { onTracks(info, false) }
        favorite.isVisible = content.favorite != null
        setFavorite(content.favorite == true)
        favorite.setOnClickListener { onFavorite() }
        more.setOnClickListener { onMore(more) }
        this.chapters.bind(chapters, onTile) { null }
        this.related.bind(related, onTile, loadArtwork)
        this.related.grid.onCardOptions = { key, _ ->
            onRelatedOptions(key, this.related.grid.findFocus() ?: play)
        }
        if (firstRender) play.doOnLayout { play.requestFocus() }
    }

    fun setFavorite(selected: Boolean) {
        favorite.isActivated = selected
        favorite.contentDescription = activity.getString(
            if (selected) R.string.tv_detail_favorite_remove else R.string.tv_detail_favorite_add,
        )
    }

    private fun View.bindAction(action: (() -> Unit)?) {
        isVisible = action != null
        setOnClickListener(if (action == null) null else View.OnClickListener { action() })
    }

    private fun TextView.bindLine(value: String?) {
        text = value
        isVisible = !value.isNullOrBlank()
    }

    private inner class DetailShelf(label: Int) : LinearLayout(activity) {
        private val selection = CinemaShelfSelection()
        val grid = CinemaGridView(activity)

        init {
            orientation = VERTICAL
            clipChildren = false
            clipToPadding = false
            addView(activity.cinemaText(activity.getString(label), 19f).apply {
                val inset = activity.dp(CinemaShelfSideGutter)
                val headingPadding = activity.dp(CinemaShelfHeadingPadding)
                setPaddingRelative(inset, headingPadding, inset, headingPadding)
            }, lineParams(0))
            addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        fun enter() = isShown && selection.requestFocus()
        fun bind(cards: List<CinemaShelfCard>, onTile: (String) -> Unit, artwork: suspend (CinemaShelfCard) -> MediaArtwork?) {
            isVisible = cards.isNotEmpty()
            grid.onCardClick = onTile
            grid.artwork = artwork
            grid.update(cards, selection, CinemaShelfSideGutter, 12f, 96f)
        }
    }
}

internal fun detailBackdropHeight(width: Int) = width * 9 / 16

private class DetailBackdrop(context: Context) : FrameLayout(context) {
    private val art = CinemaBackdropImageView(context)

    init {
        minimumHeight = context.dp(232)
        addView(art, LayoutParams(0, 0, Gravity.TOP or Gravity.RIGHT))
    }

    fun bind(bitmap: Bitmap?) {
        art.setImageBitmap(bitmap)
        art.isVisible = bitmap != null
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = (MeasureSpec.getSize(widthMeasureSpec) * .68f).toInt()
        art.layoutParams.apply {
            this.width = width
            height = detailBackdropHeight(width)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

internal fun showMediaTrackPanel(
    activity: Activity, origin: View, content: MediaDetailContent, parsed: List<TrackData>,
    loading: Boolean = false, tracksOnly: Boolean = false, playback: PlaybackService? = null,
    counts: List<String> = emptyList(), download: (() -> Unit)? = null, openPlayer: (() -> Unit)? = null,
) {
    CinemaOptionsDialog.show(activity, activity.getString(if (tracksOnly) R.string.tv_detail_tracks else R.string.info),
        origin::requestCinemaNativeFocus,
    ) { dialog, column ->
        fun line(value: CharSequence, heading: Boolean = false) {
            val text = activity.cinemaText(value, if (heading) 18f else 14f,
                if (heading) CinemaStyle.AccentLight else CinemaStyle.Muted)
            if (!heading) text.apply {
                useCinemaFocus()
                background = CinemaStyle.focusBackground(context)
                setPaddingRelative(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
            }
            column.addCinemaOption(text)
        }
        if (!tracksOnly) {
            line(content.title, true)
            (listOfNotNull(content.facts, content.source, content.synopsis) + counts)
                .filter(String::isNotBlank).forEach { line(it) }
        }
        val types = listOf(
            IMedia.Track.Type.Video to R.string.track_video, IMedia.Track.Type.Audio to R.string.track_audio,
            IMedia.Track.Type.Text to R.string.track_text, IMedia.Track.Type.Unknown to R.string.track_unknown,
        )
        var hasTracks = false
        types.forEach { (type, label) ->
            val entries = parsed.filter { it.type == type }
            val live = when (type) {
                IMedia.Track.Type.Audio -> playback?.audioTracks.orEmpty()
                IMedia.Track.Type.Text -> playback?.spuTracks.orEmpty()
                else -> emptyArray()
            }
            if (entries.isEmpty() && live.isEmpty()) return@forEach
            hasTracks = true
            line(activity.getString(label), true)
            entries.forEach { track ->
                val value = track.values(activity).joinToString("  ·  ")
                if (value.isNotBlank()) line(value)
            }
            if (playback != null) {
                val selectors = mutableMapOf<String, View>()
                fun selected() = if (type == IMedia.Track.Type.Audio) playback.audioTrack else playback.spuTrack
                live.forEach { track ->
                    val id = track.getId()
                    val row = activity.cinemaOption(track.getName()) {
                        if (type == IMedia.Track.Type.Audio) playback.setAudioTrack(id) else playback.setSpuTrack(id)
                        selectors.forEach { (key, view) -> view.isActivated = key == selected() }
                    }
                    selectors[id] = row
                    row.isActivated = id == selected()
                    column.addCinemaOption(row)
                }
            }
        }
        if (!hasTracks && tracksOnly) line(activity.getString(if (loading) R.string.loading else R.string.tv_detail_no_tracks))
        fun action(label: Int, run: () -> Unit) = activity.cinemaButton(activity.getString(label)) {
            dialog.dismiss()
            run()
        }
        if (download != null) column.addCinemaOption(action(R.string.download_subtitles, download))
        if (openPlayer != null) column.addCinemaOption(action(R.string.tv_detail_select_in_player, openPlayer))
        val close = action(R.string.close) {}
        column.addCinemaOption(close)
        (0 until column.childCount).map(column::getChildAt).firstOrNull(View::isFocusable)?.requestFocus()
    }
}

private fun TrackData.values(context: Context) = buildList {
    fun value(label: Int, name: String) = add("${context.getString(label)}  $name")
    if (codec.isNotBlank()) value(R.string.codec, codec)
    if (!language.isNullOrBlank() && language != "und") value(R.string.language, LocaleUtil.getLocaleName(language))
    if (!description.isNullOrBlank()) add(description)
    if (bitrate > 0) value(R.string.bitrate, "${bitrate / 1000} kb/s")
    if (width > 0 && height > 0) value(R.string.resolution, "$width×$height")
    if (frameRateNum > 0 && frameRateDen > 0) {
        value(R.string.framerate, context.getString(R.string.framerate_value, frameRateNum / frameRateDen.toDouble()))
    }
    if (channels > 0) value(R.string.channels, channels.toString())
    if (rate > 0) value(R.string.track_samplerate, "$rate Hz")
}
