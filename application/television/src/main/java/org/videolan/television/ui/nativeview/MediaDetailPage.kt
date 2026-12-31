package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.television.R
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.viewmodel.TrackData
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.gui.tv.infuse.InfuseCodecBadgeRow
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import org.videolan.vlc.gui.view.clipTvScrollViewport
import org.videolan.vlc.util.LocaleUtil

internal data class MediaDetailContent(
    val title: String,
    val year: Int? = null,
    val section: String? = null,
    val originalTitle: String? = null,
    val rating: String? = null,
    val duration: String? = null,
    val fileSize: String? = null,
    val specs: MediaDetailSpecs = MediaDetailSpecs(emptyList(), null, null),
    val synopsis: String? = null,
    val source: String? = null,
    val backdrop: Bitmap? = null,
    val resumeMs: Long? = null,
    val favorite: Boolean? = null,
) {
    val facts get() = detailSpecLine(year?.toString(), duration, fileSize)
}

internal class MediaDetailPage(private val activity: Activity) {
    private val inset = activity.dp(56)
    private val surfaces = InfuseSurfaceDrawables(activity)
    private val palette = activity.tvPalette
    private val tint = ColorStateList.valueOf(palette.focusOuter)
    val view = FrameLayout(activity).apply {
        clipChildren = false
        clipToPadding = false
        background = surfaces.canvas()
    }
    private val backdrop = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val scrims = DetailScrims(activity).apply { isVisible = false }
    private var displayedArtwork: Bitmap? = null
    private val back = pill().apply {
        setText(R.string.tv_detail_back)
        setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_arrow_back, 0, 0, 0)
        compoundDrawableTintList = tint
        compoundDrawablePadding = activity.dp(5)
        textSize = 14f
        setOnClickListener { activity.finish() }
    }
    private val title = activity.cinemaText(size = 52f, color = Color.WHITE).apply {
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }
    private val facts = activity.cinemaText(size = 15f, color = if (palette.isLight) palette.secondary else 0xD9FFFFFF.toInt()).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val badges = InfuseCodecBadgeRow(activity)
    private val metadata = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(facts, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(badges, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    }
    private val synopsis = activity.cinemaText(size = 16f, color = if (palette.isLight) palette.secondary else 0xD1FFFFFF.toInt()).apply {
        maxWidth = activity.dp(680)
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
        setLineSpacing(activity.dp(3).toFloat(), 1f)
    }
    private val play = pill(R.drawable.ic_play)
    private val restart = pill().apply { setText(R.string.play_from_start) }
    private val tracks = pill().apply { setText(R.string.tv_detail_tracks) }
    private val favorite = pill(circle = true).apply { textSize = 26f }
    private val more = pill(circle = true).apply {
        text = "•••"
        contentDescription = activity.getString(R.string.more)
    }
    private val buttons = mapOf(
        MediaDetailAction.Play to play, MediaDetailAction.Restart to restart, MediaDetailAction.Tracks to tracks,
        MediaDetailAction.Favorite to favorite, MediaDetailAction.More to more,
    )
    private val actions = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    private val videoSummary = SpecColumn(R.string.track_video)
    private val audioSummary = SpecColumn(R.string.track_audio)
    private val sourceSummary = SpecColumn(R.string.tv_detail_source_path)
    private val pipeline = LinearLayout(activity).apply {
        addView(videoSummary, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.2f).apply { marginEnd = activity.dp(18) })
        addView(audioSummary, LinearLayout.LayoutParams(0, WRAP_CONTENT, .8f).apply { marginEnd = activity.dp(18) })
        addView(sourceSummary, LinearLayout.LayoutParams(0, WRAP_CONTENT, 2.6f))
    }
    private val divider = View(activity).apply { setBackgroundColor(palette.border) }
    private val firstScreen = FrameLayout(activity).apply {
        clipChildren = false
        clipToPadding = false
    }
    private val chapters = DetailShelf(R.string.tv_detail_chapter_preview)
    private val related = DetailShelf(R.string.tv_detail_same_folder)
    private val section = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    private val scroll = object : ScrollView(activity) {
        private val focusBounds = Rect()

        override fun requestChildFocus(child: View?, focused: View?) {
            if (focused == null || !isLaidOut || android.os.Build.VERSION.SDK_INT < 26) {
                super.requestChildFocus(child, focused)
                return
            }
            val reveal = focused.revealOnFocusHint
            focused.revealOnFocusHint = false
            super.requestChildFocus(child, focused)
            focused.revealOnFocusHint = reveal
            focused.getDrawingRect(focusBounds)
            offsetDescendantRectToMyCoords(focused, focusBounds)
            val gutter = activity.dp(24)
            val target = when {
                focused.parent === actions && firstScreen.height <= height -> 0
                focusBounds.bottom + gutter > scrollY + height -> focusBounds.bottom + gutter - height
                focusBounds.top - gutter < scrollY -> focusBounds.top - gutter
                else -> scrollY
            }
            if (target != scrollY) smoothScrollTo(0, target.coerceAtLeast(0))
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val viewportHeight = MeasureSpec.getSize(heightMeasureSpec)
            if (firstScreen.minimumHeight != viewportHeight) firstScreen.minimumHeight = viewportHeight
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }.apply {
        isFocusable = false
        descendantFocusability = ScrollView.FOCUS_AFTER_DESCENDANTS
        clipTvScrollViewport()
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(section, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    private val loadingView = ProgressBar(activity)
    private val unavailable = activity.cinemaText(activity.getString(R.string.tv_brand_material_unavailable), 21f)
    private var rendered = false
    private var playAction: () -> Unit = {}
    private var moreAction: (View) -> Unit = {}

    init {
        // Start scrolling below the fixed back button and clock, keeping the original first-screen inset.
        val headerInset = activity.dp(72)
        val details = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPaddingRelative(inset, activity.dp(84) - headerInset, inset, activity.dp(48))
            addView(title, lineParams(0))
            addView(metadata, lineParams(18))
            addView(synopsis, lineParams(16, WRAP_CONTENT))
            addView(actions, lineParams(28))
            addView(divider, LinearLayout.LayoutParams(MATCH_PARENT, 1).apply { topMargin = activity.dp(34) })
            addView(pipeline, lineParams(20))
        }
        buttons.values.forEachIndexed { index, button ->
            val width = if (button === favorite || button === more) activity.dp(50) else WRAP_CONTENT
            actions.addView(button, LinearLayout.LayoutParams(width, activity.dp(50)).apply {
                if (index > 0) marginStart = activity.dp(14)
            })
        }
        firstScreen.addView(details, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        section.addView(firstScreen, lineParams(0))
        section.addView(related, lineParams(16))
        section.addView(chapters, lineParams(16))
        view.addView(backdrop, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        view.addView(scrims, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        view.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { topMargin = headerInset })
        view.addView(loadingView, FrameLayout.LayoutParams(activity.dp(32), activity.dp(32), Gravity.CENTER))
        view.addView(unavailable, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        view.addView(back, FrameLayout.LayoutParams(WRAP_CONTENT, activity.dp(36), Gravity.TOP or Gravity.START).apply {
            topMargin = activity.dp(28)
            marginStart = inset
        })
        view.addView(TextClock(activity).apply {
            setTextColor(palette.secondary)
            textSize = 14f
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = false
        }, FrameLayout.LayoutParams(WRAP_CONTENT, activity.dp(36), Gravity.TOP or Gravity.END).apply {
            topMargin = activity.dp(28)
            marginEnd = inset
        })

        back.mediaVerticalFocus(down = ::focusPlay)
        buttons.values.forEach(::bindActionKeys)
        related.grid.moveUp = ::focusPlay
        related.grid.moveDown = chapters::enter
        chapters.grid.moveUp = { related.enter() || focusPlay() }
        chapters.grid.focusFallback = ::focusPlay
        related.grid.focusFallback = ::focusPlay
    }

    fun focusPlay() = play.isShown && play.requestCinemaNativeFocus()

    fun status(loading: Boolean) {
        scroll.isVisible = false
        loadingView.isVisible = loading
        unavailable.isVisible = !loading
        view.doOnLayout { if (!rendered) back.requestFocus() }
    }

    fun render(
        content: MediaDetailContent,
        chapters: List<CinemaShelfCard>,
        related: List<CinemaShelfCard>,
        onPlay: () -> Unit,
        onStart: (() -> Unit)? = null,
        onTracks: ((View) -> Unit)? = null,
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
        title.text = content.title
        if (displayedArtwork !== content.backdrop) {
            val firstArtwork = displayedArtwork == null
            displayedArtwork = content.backdrop
            backdrop.setImageBitmap(content.backdrop)
            scrims.isVisible = content.backdrop != null
            // Keep the same image while metadata and playback state are refreshed.
            if (firstArtwork) {
                backdrop.animate().cancel()
                backdrop.alpha = 0f
                backdrop.animate().alpha(1f).setDuration(220L)
            }
        }
        facts.bindLine(content.facts)
        badges.setBadges(content.specs.badges)
        (badges.layoutParams as LinearLayout.LayoutParams).marginStart = if (facts.isVisible) activity.dp(10) else 0
        synopsis.bindLine(visibleDetailSynopsis(content.synopsis, content.duration))
        videoSummary.value.text = content.specs.videoSummary ?: "—"
        audioSummary.value.text = content.specs.audioSummary ?: "—"
        sourceSummary.value.text = content.source ?: "—"
        play.text = content.resumeMs?.let { activity.getString(R.string.tv_detail_resume_at, audioTime(it)) }
            ?: activity.getString(R.string.play)
        playAction = onPlay
        moreAction = onMore
        play.setOnClickListener { playAction() }
        restart.setOnClickListener { onStart?.invoke() }
        tracks.setOnClickListener { onTracks?.invoke(tracks) }
        favorite.setOnClickListener { onFavorite() }
        more.setOnClickListener { moreAction(more) }
        setFavorite(content.favorite == true)
        val enabled = mediaDetailActions(content.resumeMs.takeIf { onStart != null }, onTracks != null, content.favorite)
        if (buttons.any { (action, button) -> action !in enabled && button.hasFocus() }) focusPlay()
        buttons.forEach { (action, button) -> button.isVisible = action in enabled }
        this.chapters.bind(chapters, onTile) { null }
        this.related.bind(related, onTile, loadArtwork)
        this.related.grid.onCardOptions = { key, _ ->
            onRelatedOptions(key, this.related.grid.findFocus() ?: play)
        }
        if (firstRender) play.doOnLayout { play.requestFocus() }
    }

    private fun bindActionKeys(button: View) {
        button.setOnLongClickListener { origin -> moreAction(origin); true }
        val directions = TvEdgeKeys()
        button.setOnKeyListener { origin, code, event ->
            when {
                code.isCinemaOptionsKey() -> {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) moreAction(origin)
                    true
                }
                code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) playAction()
                    true
                }
                else -> directions.intercept(event) {
                    when (it) {
                        TvEdgeDirection.Up -> back.requestCinemaNativeFocus()
                        TvEdgeDirection.Down -> related.enter() || chapters.enter()
                        else -> false
                    }
                }
            }
        }
    }

    fun setFavorite(selected: Boolean) {
        favorite.text = if (selected) "♥" else "♡"
        favorite.isActivated = selected
        favorite.contentDescription = activity.getString(
            if (selected) R.string.tv_detail_favorite_remove else R.string.tv_detail_favorite_add,
        )
    }

    private fun pill(icon: Int = 0, circle: Boolean = false) = TextView(activity).apply {
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), if (circle) surfaces.focusCircle() else surfaces.focusBar(999f))
            addState(intArrayOf(), if (circle) surfaces.ghostCircle() else surfaces.ghostPill())
        }
        setTextColor(tint)
        setTypeface(typeface, Typeface.BOLD)
        textSize = 16f
        gravity = Gravity.CENTER
        setSingleLine(true)
        includeFontPadding = false
        isFocusable = true
        isClickable = true
        if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        if (!circle) setPaddingRelative(activity.dp(22), 0, activity.dp(22), 0)
        if (icon != 0) {
            val drawable = context.getDrawable(icon)?.mutate()?.apply {
                setBounds(0, 0, activity.dp(16), activity.dp(16))
            }
            setCompoundDrawablesRelative(drawable, null, null, null)
            compoundDrawableTintList = tint
            compoundDrawablePadding = activity.dp(5)
        }
        setOnFocusChangeListener { element, focused -> InfuseFocusAnimator.applyPillLift(element, focused) }
    }

    private fun lineParams(top: Int, width: Int = MATCH_PARENT) =
        LinearLayout.LayoutParams(width, WRAP_CONTENT).apply { topMargin = activity.dp(top) }

    private fun TextView.bindLine(value: String?) {
        text = value
        isVisible = !value.isNullOrBlank()
    }

    private inner class SpecColumn(label: Int) : LinearLayout(activity) {
        val value = activity.cinemaText(size = 14f, color = if (palette.isLight) palette.primary else 0xE6FFFFFF.toInt()).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }

        init {
            orientation = VERTICAL
            addView(activity.cinemaText(activity.getString(label), 12f, InfuseTokens.TEXT_SECONDARY), lineParams(0))
            addView(value, lineParams(5))
        }
    }

    private inner class DetailShelf(label: Int) : LinearLayout(activity) {
        private val selection = CinemaShelfSelection()
        val grid = CinemaGridView(activity, infuseCards = true)

        init {
            orientation = VERTICAL
            clipChildren = false
            clipToPadding = false
            addView(activity.cinemaText(activity.getString(label), 19f).apply {
                setPaddingRelative(inset, activity.dp(4), inset, activity.dp(4))
                if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            }, lineParams(0))
            addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        fun enter() = isShown && selection.requestFocus()

        fun bind(cards: List<CinemaShelfCard>, onTile: (String) -> Unit, artwork: suspend (CinemaShelfCard) -> MediaArtwork?) {
            isVisible = cards.isNotEmpty()
            grid.onCardClick = onTile
            grid.artwork = artwork
            grid.update(cards, selection, 56f, 18f, 96f)
        }
    }
}

private class DetailScrims(context: Context) : View(context) {
    private val left = Paint()
    private val bottom = Paint()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        val palette = context.tvPalette
        val start = if (layoutDirection == LAYOUT_DIRECTION_RTL) w.toFloat() else 0f
        fun top(alpha: Int) = ColorUtils.setAlphaComponent(palette.canvasTop, alpha)
        fun base(alpha: Int) = ColorUtils.setAlphaComponent(palette.canvas, alpha)
        left.shader = LinearGradient(start, 0f, w - start, 0f,
            intArrayOf(top(245), top(210), top(28)),
            floatArrayOf(0f, .52f, 1f), Shader.TileMode.CLAMP)
        bottom.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(base(56), base(32), base(190), base(245), palette.canvas),
            floatArrayOf(0f, .30f, .66f, .86f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), left)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bottom)
    }
}

internal fun showMediaTrackPanel(
    activity: Activity, origin: View, content: MediaDetailContent, parsed: List<TrackData>,
    loading: Boolean = false, tracksOnly: Boolean = false, playback: PlaybackService? = null,
    counts: List<String> = emptyList(), download: (() -> Unit)? = null, openPlayer: (() -> Unit)? = null,
    preferences: Map<Int, String> = emptyMap(),
    saveTrack: ((type: Int, id: Int, onSaved: () -> Unit) -> Unit)? = null,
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
            (listOfNotNull(content.originalTitle, content.section, detailSpecLine(content.facts, content.rating),
                content.specs.badges.joinToString("  ·  "), content.source, visibleDetailSynopsis(content.synopsis, content.duration)) + counts)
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
            val savedRows = mutableMapOf<Int, View>()
            fun addTrackChoice(id: Int, label: String) {
                val row = activity.cinemaOption(label) {
                    saveTrack?.invoke(type, id) {
                        savedRows.forEach { (key, view) -> view.isActivated = key == id }
                    }
                }
                row.isActivated = preferences[type] == id.toString()
                savedRows[id] = row
                column.addCinemaOption(row)
            }
            entries.forEach { track ->
                val value = track.values(activity).joinToString("  ·  ")
                if (saveTrack != null && type in preferences && track.id > 0) {
                    addTrackChoice(track.id, value.ifBlank { "#${track.id}" })
                } else if (value.isNotBlank()) line(value)
            }
            if (type == IMedia.Track.Type.Text && savedRows.isNotEmpty()) {
                addTrackChoice(-1, activity.getString(R.string.disabled))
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
