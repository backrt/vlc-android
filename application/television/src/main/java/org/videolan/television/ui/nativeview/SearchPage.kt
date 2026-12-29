package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.InfuseGroupedSectionView
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.metadata.ArtworkPalette
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.media.SearchAggregate
import org.videolan.television.R
import org.videolan.television.showcase.EmptyShowcaseCatalog
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.openMedia
import org.videolan.television.showcase.shelfCard
import org.videolan.television.util.homeMediaKey
import org.videolan.television.viewmodel.TvSearchResult
import org.videolan.television.viewmodel.isTvSearchable
import org.videolan.tools.firstLetterUppercase
import org.videolan.vlc.R as SharedR
import org.videolan.vlc.gui.dialogs.Simple
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.util.ContextOption

internal class SearchPage(
    private val activity: FragmentActivity,
    private val changeQuery: (String) -> Unit,
    onRetry: () -> Unit,
    onVoice: () -> Unit,
    private val openMedia: (MediaLibraryItem) -> Unit,
) {
    val root = CinemaToolPage(activity, activity.getText(SharedR.string.search))
    private val memory = CinemaVerticalSelection()
    private val field = activity.cinemaEditText(infuse = true).apply {
        hint = activity.getText(R.string.tv_search_field_hint)
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        isSaveEnabled = false
    }
    private val clear = activity.cinemaIconButton(SharedR.drawable.ic_close_small, SharedR.string.clear) {
        field.text.clear()
        focusQuery()
    }.apply { styleInfuseControl() }
    private val voice = activity.cinemaIconButton(R.drawable.ic_tv_search_voice, R.string.tv_search_voice, onVoice).apply {
        styleInfuseControl()
    }
    private val voiceNotice = activity.cinemaText(activity.getText(R.string.tv_search_voice_unavailable)).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        isVisible = false
    }
    private val heading = activity.cinemaText(size = 26f)
    private val hint = activity.cinemaText(size = 16f, color = CinemaStyle.Muted)
    private val retry = activity.infuseButton(activity.getText(SharedR.string.retry), primary = true) {
        focusQuery()
        onRetry()
    }
    private val suggestions = LinearLayout(activity).apply { clipChildren = false }
    private val suggestionLabel = activity.cinemaText(activity.getText(R.string.tv_search_suggestions), color = InfuseTokens.TEXT_SECONDARY)
    private val status = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPaddingRelative(activity.dp(18), activity.dp(18), activity.dp(18), activity.dp(18))
        addView(heading)
        addView(hint, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = activity.dp(8) })
        addView(retry, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = activity.dp(12) })
        addView(suggestionLabel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = activity.dp(16) })
        addView(suggestions, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = activity.dp(8) })
    }
    private val statusGroup = InfuseGroupedSectionView(activity).apply { addRow(status) }
    private val results = CinemaNativeRowsView(activity, infuse = true, grouped = true).apply {
        onTop = ::focusQuery
        fallback = ::focusQuery
    }
    private data class Hit(val shelf: CinemaNativeShelf, val card: CinemaShelfCard)
    @Volatile private var hits = emptyMap<String, Hit>()
    private var query = ""
    private var result: TvSearchResult? = null
    private var syncingField = false

    var showcase: TvShowcaseCatalog = EmptyShowcaseCatalog
        set(value) {
            field = value
            render(query, result)
        }

    init {
        root.setHeaderContent(field)
        root.addHeaderAction(clear)
        root.addHeaderAction(voice)
        root.addView(voiceNotice, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = activity.dp(8) })
        root.addView(statusGroup, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(results, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        results.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                val inset = activity.dp(8)
                val width = (right - left - inset * 2).coerceAtLeast(1)
                results.configure(1, width, 0, 0, inset, inset)
                results.sizeCells(width, activity.dp(56), focusableBounds = true)
            }
        }
        results.onClick = { key -> hits[key]?.let { it.shelf.onOpen(it.card.key) } }
        results.onOptions = { key -> hits[key]?.let { it.shelf.onOptions?.invoke(it.card.key, 0) } == true }
        results.onDetails = { key, released -> hits[key]?.let { it.shelf.onDetails(it.card.key, released) } == true }
        results.loadArtwork = { key ->
            hits[key]?.let { hit ->
                hit.card.image?.let { MediaArtwork(it, ArtworkPalette.fallback) } ?: hit.shelf.loadArtwork(hit.card)
            }
        }
        root.back.nextFocusRightId = field.id
        field.nextFocusLeftId = root.back.id
        voice.routeToolDirections { direction ->
            if (direction == TvEdgeDirection.Left) (if (clear.isVisible) clear else field).requestFocus()
            else handleHeaderDirection(voice, direction)
        }
        clear.nextFocusLeftId = field.id
        clear.nextFocusRightId = voice.id
        listOf(root.back, field, clear).forEach { control ->
            control.routeToolDirections { handleHeaderDirection(control, it) }
        }
        retry.routeToolDirections { direction -> direction == TvEdgeDirection.Up && focusQuery() }
        listOf(R.string.tv_search_dune, R.string.tv_search_interstellar, R.string.tv_search_blade_runner,
            R.string.tv_search_oppenheimer).forEach { term ->
            val label = activity.getString(term)
            val button = activity.infuseButton(label) {
                focusQuery()
                changeQuery(label)
            }.apply {
                routeToolDirections { direction -> direction == TvEdgeDirection.Up && focusQuery() }
            }
            suggestions.addView(button, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = activity.dp(8) })
        }
        field.doAfterTextChanged {
            updateClearButton()
            if (!syncingField) changeQuery(it.toString())
        }
        field.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) false
            else {
                activity.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
                enterBody()
                true
            }
        }
        render("", null)
    }

    fun focusQuery() = field.requestCinemaNativeFocus()

    val voiceUnavailable: Boolean get() = voiceNotice.isVisible

    fun showVoiceUnavailable(unavailable: Boolean) {
        voiceNotice.isVisible = unavailable
    }

    fun render(query: String, result: TvSearchResult?) {
        this.query = query
        this.result = result
        if (field.text.toString() != query) {
            syncingField = true
            field.setText(query)
            field.setSelection(query.length)
            syncingField = false
        }
        updateClearButton()

        val current = result?.takeIf { it.query == query.trim() }
        val lanes = (current as? TvSearchResult.Matches)?.matches?.searchLanes().orEmpty()
        val demo = if (showcase.enabled && query.isTvSearchable() && lanes.isEmpty()) showcase.videos.filter {
            it.title.contains(query.trim(), ignoreCase = true) ||
                it.originalTitle?.contains(query.trim(), ignoreCase = true) == true
        } else emptyList()
        val state = searchBody(query, current, lanes.isNotEmpty(), demo.isNotEmpty())
        val rows = when (state) {
            SearchBody.Results -> lanes.map(::shelf)
            SearchBody.Demo -> listOf(CinemaNativeShelf(
                "showcase", activity.getString(R.string.tv_search_showcase_results),
                demo.map { it.shelfCard(showcase, VIDEO_WIDTH) }, VIDEO_WIDTH * 9 / 16,
            ) { key -> demo.firstOrNull { it.id == key }?.let { showcase.openMedia(activity, it) } })
            else -> emptyList()
        }
        val showResults = rows.isNotEmpty()
        val showRetry = state == SearchBody.Failed
        val showSuggestions = query.isBlank() && showcase.enabled
        if ((!showResults && results.hasFocus()) || (!showRetry && retry.hasFocus()) ||
            (!showSuggestions && suggestions.hasFocus())
        ) focusQuery()
        val nextHits = mutableMapOf<String, Hit>()
        val resultRows = rows.flatMap { shelf ->
            listOf(CinemaNativeRow("heading:${shelf.key}", shelf.title, heading = true)) +
                shelf.cards.map { card ->
                    val key = "${shelf.key}:${card.key}"
                    nextHits[key] = Hit(shelf, card)
                    CinemaNativeRow(key, card.title, subtitle = card.detail, icon = card.icon, artKey = card.artKey ?: key)
                }
        }
        hits = nextHits
        results.isVisible = showResults
        results.update(resultRows, memory, enabled = showResults)
        statusGroup.isVisible = !showResults
        retry.isVisible = showRetry
        suggestionLabel.isVisible = showSuggestions
        suggestions.isVisible = showSuggestions
        val (title, description) = when (state) {
            SearchBody.Welcome -> R.string.tv_search_welcome to R.string.tv_search_welcome_hint
            SearchBody.Loading -> R.string.tv_search_loading to null
            SearchBody.Failed -> R.string.tv_search_failed to null
            SearchBody.Empty -> R.string.search_no_result to R.string.tv_search_empty_hint
            SearchBody.Demo, SearchBody.Results -> return
        }
        heading.setText(title)
        hint.isVisible = description != null
        description?.let(hint::setText)
    }

    private fun shelf(lane: SearchLane): CinemaNativeShelf {
        val wide = lane.key == "videos"
        val width = if (wide) VIDEO_WIDTH else 146f
        val items = lane.media.associateBy(MediaLibraryItem::homeMediaKey)
        val cards = items.map { (key, item) ->
            item.catalogCard(activity, wide, key).copy(width = width,
                detail = if (wide && item is MediaWrapper) item.getVideoDescription(activity, inList = false)
                else item.shelfAudioDescription(activity))
        }
        return CinemaNativeShelf(
            lane.key, activity.getString(lane.title).firstLetterUppercase(), cards,
            if (wide) width * 9 / 16 else width,
            loadArtwork = { items[it.key]?.catalogArtwork(wide) },
            onOptions = { key, _ -> items[key]?.let(::showOptions) == true },
            onDetails = { key, released -> items[key]?.let { openCinemaDetails(activity, it, released) } == true },
        ) { items[it]?.let(openMedia) }
    }

    private fun showOptions(item: MediaLibraryItem): Boolean {
        val playable = item is MediaWrapper || item.tracksCount > 0
        val details = item.hasCinemaDetails()
        if (!playable && !details) return false
        val options = buildList {
            if (playable) {
                add(Simple(ContextOption.CTX_PLAY, activity.getString(SharedR.string.play)))
                add(Simple(ContextOption.CTX_PLAY_NEXT, activity.getString(SharedR.string.insert_next)))
                add(Simple(ContextOption.CTX_APPEND, activity.getString(SharedR.string.append)))
            }
            if (details) add(Simple(ContextOption.CTX_INFORMATION, activity.getString(SharedR.string.info)))
        }
        ItemOptions.show(activity, activity.currentFocus, item.title.orEmpty(), options,
            onRestoreFocus = { memory.enter() || focusQuery() }, media = item,
        ) { option ->
            when (option.id) {
                ContextOption.CTX_PLAY -> if (item is MediaWrapper) openMedia(item) else MediaUtils.playTracks(activity, item, 0)
                ContextOption.CTX_PLAY_NEXT -> queue(item, next = true)
                ContextOption.CTX_APPEND -> queue(item, next = false)
                ContextOption.CTX_INFORMATION -> openCinemaDetails(activity, item, released = true)
                else -> Unit
            }
        }
        return true
    }

    private fun queue(item: MediaLibraryItem, next: Boolean) {
        activity.lifecycleScope.launch {
            val tracks = if (item is MediaWrapper) arrayOf(item) else withContext(Dispatchers.IO) { item.tracks }
            if (next) MediaUtils.insertNext(activity, tracks) else MediaUtils.appendMedia(activity, tracks)
        }
    }

    private fun updateClearButton() {
        if (field.text.isEmpty() && clear.hasFocus()) focusQuery()
        clear.isVisible = field.text.isNotEmpty()
        field.nextFocusRightId = if (clear.isVisible) clear.id else voice.id
    }

    private fun enterBody(): Boolean = when {
        results.isVisible -> memory.enter()
        retry.isVisible -> retry.requestFocus()
        suggestions.isVisible -> suggestions.getChildAt(0).requestFocus()
        else -> false
    }

    private fun handleHeaderDirection(control: View, direction: TvEdgeDirection): Boolean {
        if (direction == TvEdgeDirection.Down && enterBody()) return true
        if (direction.horizontal) return false
        TvEdgeBump.play(control, direction)
        return true
    }

    private companion object {
        const val VIDEO_WIDTH = 246f
    }
}

internal enum class SearchBody { Welcome, Loading, Failed, Empty, Results, Demo }

internal fun searchBody(query: String, result: TvSearchResult?, hasMatches: Boolean, hasDemo: Boolean): SearchBody {
    if (!query.isTvSearchable()) return SearchBody.Welcome
    val current = result?.takeIf { it.query == query.trim() }
    return when {
        current == null || current is TvSearchResult.Loading -> SearchBody.Loading
        current is TvSearchResult.Matches && hasMatches -> SearchBody.Results
        current is TvSearchResult.Matches && current.scanning -> SearchBody.Loading
        hasDemo -> SearchBody.Demo
        current is TvSearchResult.Failed -> SearchBody.Failed
        else -> SearchBody.Empty
    }
}

internal data class SearchLane(val key: String, val title: Int, val media: List<MediaLibraryItem>)

internal fun SearchAggregate.searchLanes() = listOf(
    SearchLane("videos", R.string.videos, videos.orEmpty().toList()),
    SearchLane("tracks", R.string.songs, tracks.orEmpty().toList()),
    SearchLane("artists", R.string.artists, artists.orEmpty().toList()),
    SearchLane("albums", R.string.albums, albums.orEmpty().toList()),
    SearchLane("genres", R.string.genres, genres.orEmpty().toList()),
    SearchLane("playlists", R.string.playlists, playlists.orEmpty().toList()),
).filter { it.media.isNotEmpty() }
