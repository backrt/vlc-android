package org.videolan.television.ui.preferences

import android.app.Activity
import android.content.res.ColorStateList
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.resources.util.getFromMl
import org.videolan.television.R
import org.videolan.television.metadata.MediaKey
import org.videolan.television.metadata.PosterMedia
import org.videolan.television.metadata.PosterMetadataRepository
import org.videolan.television.metadata.PosterRescrape
import org.videolan.television.metadata.PosterRescrapeState
import org.videolan.television.metadata.from
import org.videolan.television.ui.nativeview.CinemaStyle
import org.videolan.television.ui.nativeview.cinemaButton
import org.videolan.television.ui.nativeview.cinemaText
import org.videolan.television.ui.nativeview.dp
import org.videolan.television.ui.nativeview.restoreCinemaWindowFocus
import org.videolan.vlc.R as SharedR
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.applyTvModalAction

internal fun Activity.showPosterRescrape(repository: PosterMetadataRepository) {
    val owner = this as? LifecycleOwner ?: return
    val dialog = TvModalDialog(this, 520)
    val context = dialog.contentInflater.context
    val origin = currentFocus
    var work: Job? = null
    var rescrape: PosterRescrape? = null
    val status = context.cinemaText(context.getText(R.string.tv_poster_rescrape_loading), 15f, CinemaStyle.Muted)
    val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        isIndeterminate = true
        progressDrawable = CinemaStyle.progress(context, 4f)
        indeterminateTintList = ColorStateList.valueOf(context.tvPalette.ink(CinemaStyle.Accent))
    }
    val cancel = context.cinemaButton(context.getText(SharedR.string.cancel)) {
        rescrape?.cancel()
        work?.cancel()
        dialog.dismiss()
    }
    cancel.applyTvModalAction()
    dialog.setContentView(LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(context.cinemaText(context.getText(R.string.tv_poster_rescrape), 22f),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(12) })
        addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(12)).apply { topMargin = context.dp(10) })
        addView(cancel, LinearLayout.LayoutParams(WRAP_CONTENT, context.dp(42)).apply { topMargin = context.dp(14) })
    })
    dialog.showWithFocus(cancel) {
        work?.cancel()
        rescrape?.cancel()
        restoreCinemaWindowFocus { origin?.requestFocus() == true }
    }
    work = owner.lifecycleScope.launch {
        try {
            val media = videosForScraping()
            val batch = repository.rescrapeAll(media, skipLocked = true)
            rescrape = batch
            bar.isIndeterminate = false
            val finished = batch.progress.first { progress ->
                bar.max = progress.total.coerceAtLeast(1)
                bar.progress = progress.completed
                status.text = getString(R.string.tv_poster_rescrape_progress,
                    progress.completed, progress.total, progress.skippedLocked, progress.failed)
                progress.state != PosterRescrapeState.Running
            }
            if (finished.state != PosterRescrapeState.Cancelled) {
                val message = if (finished.state == PosterRescrapeState.Completed) status.text
                    else getText(R.string.tv_poster_unavailable)
                Toast.makeText(this@showPosterRescrape, message, Toast.LENGTH_SHORT).show()
            }
            dialog.dismiss()
        } catch (_: IOException) {
            status.setText(R.string.tv_poster_unavailable)
            bar.isIndeterminate = false
            cancel.setText(SharedR.string.close)
        } finally {
            rescrape?.cancel()
        }
    }
}

private suspend fun Activity.videosForScraping(): Collection<PosterMedia> {
    val library = getFromMl { this }
    return withContext(Dispatchers.IO) {
        val videos = LinkedHashMap<MediaKey, PosterMedia>()
        val pageSize = 256
        var offset = 0
        val count = library.videoCount
        while (offset < count) {
            ensureActive()
            val page = library.getPagedVideos(Medialibrary.SORT_DEFAULT, false, false, false, pageSize, offset)
            if (page.isEmpty()) break
            for (item in page) {
                val media = item?.let { PosterMedia.from(it) } ?: continue
                val key = media.key ?: continue
                videos[key] = media
            }
            offset += page.size
        }
        videos.values
    }
}
