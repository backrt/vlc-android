package org.videolan.television.ui.nativeview

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.videolan.television.R
import org.videolan.television.di.posterUi
import org.videolan.television.metadata.MediaFilenameParser
import org.videolan.television.metadata.PosterCandidate
import org.videolan.television.metadata.PosterMedia
import org.videolan.television.metadata.PosterMetadataRepository
import org.videolan.television.metadata.PosterSearchAttempt
import org.videolan.television.metadata.PosterSearchStatus
import org.videolan.television.metadata.PosterSource
import org.videolan.vlc.R as SharedR
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.TV_MODAL_ACTION_GAP_DP
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.gui.applyTvModalRow
import org.videolan.vlc.gui.tvModalRowInk
import org.videolan.vlc.util.ContextOption

internal fun Context.posterRating(rating: Float): String = getString(R.string.tv_poster_rating, rating)

internal fun posterSearchError(attempts: Collection<PosterSearchAttempt>): Int? {
    val statuses = attempts.map { it.status }.toSet()
    return when {
        PosterSearchStatus.WifiRequired in statuses -> R.string.tv_poster_wifi_required
        PosterSearchStatus.RateLimited in statuses -> R.string.tv_poster_rate_limited
        PosterSearchStatus.Unauthorized in statuses -> R.string.tv_poster_unauthorized
        PosterSearchStatus.InvalidConfiguration in statuses || PosterSearchStatus.Unavailable in statuses ->
            R.string.tv_poster_unavailable
        else -> null
    }
}

internal fun Activity.handlePosterOption(
    option: ContextOption, media: PosterMedia, restoreFocus: () -> Boolean,
): Boolean {
    if (option != ContextOption.CTX_MATCH_POSTER && option != ContextOption.CTX_REFRESH_METADATA) return false
    val owner = this as? LifecycleOwner ?: return false
    val repository = posterUi().posterRepository()
    if (option == ContextOption.CTX_MATCH_POSTER) {
        TvPosterMatchDialog(this, owner, repository, media, restoreFocus).show()
    } else owner.lifecycleScope.launch {
        val message = try {
            val result = repository.refreshSingle(media)
            if (result.attempts.values.any { it.status == PosterSearchStatus.Success }) R.string.tv_poster_refreshed
            else posterSearchError(result.attempts.values) ?: R.string.tv_poster_refreshed
        } catch (_: IOException) {
            R.string.tv_poster_unavailable
        }
        Toast.makeText(this@handlePosterOption, message, Toast.LENGTH_SHORT).show()
    }
    return true
}

internal class TvPosterMatchDialog(
    private val activity: Activity,
    private val owner: LifecycleOwner,
    private val repository: PosterMetadataRepository,
    private val media: PosterMedia,
    private val restoreFocus: () -> Boolean,
) {
    private val dialog = TvModalDialog(activity, 740)
    private val context = dialog.contentInflater.context
    private val parsed = Uri.parse(media.location).path.orEmpty().let { path ->
        val folder = path.substringBeforeLast('/', "")
        MediaFilenameParser().parse(
            (media.filename ?: path).substringAfterLast('/'),
            folder.substringAfterLast('/'),
            folder.substringBeforeLast('/', "").substringAfterLast('/'),
        )
    }
    private val query: android.widget.EditText = context.cinemaEditText().apply {
        hint = context.getText(R.string.tv_poster_search_hint)
        setText(parsed.title.ifBlank { media.vlc.title.orEmpty() })
        selectAll()
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) false else {
                runSearch()
                true
            }
        }
    }
    private val searchButton = context.cinemaButton(context.getText(SharedR.string.search), accent = true, onClick = ::runSearch)
    private val clear = context.cinemaButton(context.getText(R.string.tv_poster_clear_match)) { save(null) }
    private val cancelSearch: android.widget.TextView =
        context.cinemaButton(context.getText(R.string.tv_poster_cancel_search), onClick = ::cancelCurrentSearch)
            .apply { visibility = View.GONE }
    private val close = context.cinemaButton(context.getText(SharedR.string.close), onClick = dialog::dismiss)
    private val selection = CinemaVerticalSelection()
    private val results = PosterCandidateGrid(context, repository, ::save).apply {
        onTop = searchButton::requestCinemaNativeFocus
        fallback = searchButton::requestCinemaNativeFocus
    }
    private val statusText = context.cinemaText(color = CinemaStyle.Muted).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        maxLines = 2
    }
    private val spinner = ProgressBar(context).apply {
        isFocusable = false
        indeterminateTintList = ColorStateList.valueOf(context.tvPalette.ink(CinemaStyle.Accent))
    }
    private val statusRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(spinner, LinearLayout.LayoutParams(context.dp(24), context.dp(24)).apply {
            marginEnd = context.dp(8)
        })
        addView(statusText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }
    private var searchGeneration = 0
    private var searchJob: Job? = null
    private var saveJob: Job? = null

    fun show() {
        val actions = LinearLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            setPaddingRelative(context.dp(10), 0, context.dp(10), 0)
            for (button in listOf(searchButton, clear, cancelSearch, close)) {
                button.applyTvModalButton()
                button.maxLines = 2
                button.setPaddingRelative(context.dp(8), 0, context.dp(8), 0)
                addView(button, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    if (button !== searchButton) marginStart = context.dp(TV_MODAL_ACTION_GAP_DP)
                })
            }
        }
        val body = PosterMatchLayout(context, context.cinemaText(context.getText(R.string.tv_poster_match), 23f),
            query, actions, statusRow, results)
        status(null)
        results.visibility = View.GONE
        body.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) {
                searchJob?.cancel()
                saveJob?.cancel()
                results.release()
            }
        })
        dialog.setContentView(body)
        dialog.showWithFocus(query) { activity.restoreCinemaWindowFocus(restoreFocus) }
    }

    private fun status(message: Int?, working: Boolean = false) {
        statusRow.isVisible = message != null || working
        statusText.isVisible = message != null
        if (message != null) statusText.setText(message)
        spinner.isVisible = working
    }

    private fun cancelCurrentSearch() {
        searchButton.requestCinemaNativeFocus()
        searchGeneration++
        searchJob?.cancel()
        searchJob = null
        cancelSearch.isVisible = false
        status(null)
    }

    private fun runSearch() {
        if (saveJob?.isActive == true) return
        val text = query.text.toString().trim()
        if (text.isEmpty()) {
            status(R.string.tv_poster_enter_title)
            return
        }
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(query.windowToken, 0)
        val generation = ++searchGeneration
        searchJob?.cancel()
        searchButton.setText(SharedR.string.search)
        results.update(emptyList(), selection)
        results.visibility = View.GONE
        cancelSearch.isVisible = true
        status(R.string.tv_poster_searching, true)
        searchJob = owner.lifecycleScope.launch {
            try {
                val result = repository.searchCandidates(text, parsed.year, parsed.isTv)
                if (generation != searchGeneration) return@launch
                val choices = result.candidates
                results.update(choices, selection)
                results.isVisible = choices.isNotEmpty()
                val error = if (choices.isEmpty()) posterSearchError(result.attempts.values) else null
                if (error != null) searchButton.setText(SharedR.string.retry)
                status(if (choices.isNotEmpty()) null else error ?: R.string.tv_poster_no_matches)
                if (choices.isNotEmpty() && (searchButton.hasFocus() || cancelSearch.hasFocus() || query.hasFocus())) {
                    results.enterRemembered(firstItem = true)
                }
            } catch (_: IOException) {
                searchButton.setText(SharedR.string.retry)
                status(R.string.tv_poster_unavailable)
            } finally {
                if (generation == searchGeneration) {
                    if (cancelSearch.hasFocus()) searchButton.requestCinemaNativeFocus()
                    cancelSearch.isVisible = false
                }
            }
        }
    }

    private fun save(candidate: PosterCandidate?) {
        val key = media.key ?: return
        if (saveJob?.isActive == true) return
        searchGeneration++
        searchJob?.cancel()
        searchJob = null
        cancelSearch.isVisible = false
        status(R.string.tv_poster_saving, true)
        saveJob = owner.lifecycleScope.launch {
            try {
                repository.enqueueIfNeeded(media)
                if (candidate == null) repository.clearManualMatch(key)
                else repository.lockManualMatch(key, candidate)
                val message = if (candidate == null) R.string.tv_poster_match_cleared else R.string.tv_poster_match_saved
                Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            } catch (_: IOException) {
                status(R.string.tv_poster_save_error)
            }
        }
    }
}

internal class PosterMatchLayout(
    context: Context, title: View, query: View, actions: View, status: View, private val results: View,
) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        addView(title, line(0))
        addView(query, line(12))
        addView(actions, line(8))
        addView(status, line(8))
        addView(results, line(6).apply { height = 0; weight = 1f })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The centered dialog wraps an empty form and gives visible results the measured remainder.
        val height = if (results.isVisible && MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.AT_MOST) {
            MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY)
        } else heightMeasureSpec
        super.onMeasure(widthMeasureSpec, height)
    }

    private fun line(gap: Int) = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(gap) }
}

private class PosterCandidateGrid(
    context: Context,
    private val repository: PosterMetadataRepository,
    private val choose: (PosterCandidate) -> Unit,
) : CinemaVerticalView<PosterCandidate>(context, { "${it.source}:${it.id}" }, { old, new -> old == new }) {
    init {
        applyTvModalGroup()
        setPaddingRelative(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
    }

    override fun viewType(item: PosterCandidate) = 0

    override fun createHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(context.dp(10), context.dp(6), context.dp(12), context.dp(6))
            useCinemaFocus()
            applyTvModalRow()
            layoutParams = parent.cinemaChildParams(MATCH_PARENT, context.dp(96))
        }
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = CinemaStyle.card(context, 8f)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(image, LinearLayout.LayoutParams(context.dp(52), context.dp(78)).apply {
            marginEnd = context.dp(12)
        })
        val title = context.cinemaText(size = 17f).apply { maxLines = 1 }
        val year = context.cinemaText(size = 13f, color = CinemaStyle.Muted).apply { maxLines = 1 }
        val source = context.cinemaText(size = 11f, color = CinemaStyle.AccentLight).apply {
            maxLines = 1
            setPaddingRelative(context.dp(7), context.dp(3), context.dp(7), context.dp(3))
        }
        val labels = LinearLayout(context).apply {
            isDuplicateParentStateEnabled = true
            gravity = Gravity.CENTER_VERTICAL
            addView(year, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = context.dp(8) })
            addView(source, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        val plot = context.cinemaText(size = 13f, color = CinemaStyle.Muted).apply { maxLines = 2 }
        row.addView(LinearLayout(context).apply {
            isDuplicateParentStateEnabled = true
            orientation = LinearLayout.VERTICAL
            listOf(title, labels, plot).forEach {
                addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(3) })
            }
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        listOf(title, year, source, plot).forEach { label ->
            label.isDuplicateParentStateEnabled = true
            label.setTextColor(label.context.tvModalRowInk(label.currentTextColor))
        }
        return CandidateHolder(row, image, title, year, source, plot)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) configure(1, (w - paddingLeft - paddingRight).coerceAtLeast(1), 0, 0, paddingStart, paddingTop)
    }

    override fun bindHolder(holder: RecyclerView.ViewHolder, item: PosterCandidate, position: Int) {
        holder as CandidateHolder
        holder.title.text = item.metadata.title ?: item.metadata.originalTitle.orEmpty()
        holder.year.text = item.metadata.year?.toString().orEmpty()
        holder.year.isVisible = item.metadata.year != null
        holder.source.text = if (item.source == PosterSource.TMDB) "TMDB" else "iTunes"
        holder.plot.text = item.metadata.synopsis.orEmpty()
        holder.plot.isVisible = holder.plot.text.isNotBlank()
        holder.itemView.setOnClickListener { holder.current?.let(choose) }
        if (holder.current == item) return
        holder.resetArtwork()
        holder.current = item
        holder.job = scope.launch {
            val bitmap = repository.loadCandidatePoster(item, context.dp(156))
            if (holder.current == item) holder.image.setImageBitmap(bitmap)
        }
    }

    override fun recycleHolder(holder: RecyclerView.ViewHolder) {
        (holder as CandidateHolder).resetArtwork()
        holder.itemView.setOnClickListener(null)
    }

    private class CandidateHolder(
        row: LinearLayout,
        val image: ImageView,
        val title: android.widget.TextView,
        val year: android.widget.TextView,
        val source: android.widget.TextView,
        val plot: android.widget.TextView,
    ) : RecyclerView.ViewHolder(row) {
        var current: PosterCandidate? = null
        var job: Job? = null

        fun resetArtwork() {
            job?.cancel()
            job = null
            current = null
            image.setImageDrawable(null)
        }
    }
}
