package org.videolan.television.update

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.format.Formatter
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
import androidx.core.view.isVisible
import org.videolan.television.R
import org.videolan.television.ui.nativeview.CinemaStyle
import org.videolan.television.ui.nativeview.infuseButton
import org.videolan.television.ui.nativeview.cinemaText
import org.videolan.television.ui.nativeview.dp
import org.videolan.television.ui.nativeview.routeToolDirections
import org.videolan.television.ui.nativeview.useCinemaFocus
import org.videolan.vlc.BuildConfig
import org.videolan.vlc.R as SharedR
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.resources.AppContextProvider
import java.text.DateFormat
import java.util.Date

internal class AppUpdatePanel(
    context: Context,
    mirrorEnabled: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPrimary: () -> Unit,
) : FrameLayout(context) {
    private val heading = context.cinemaText(size = 23f).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val current = pill().apply { maxWidth = context.dp(220) }
    private val target = pill(highlighted = true).apply { maxWidth = context.dp(190) }
    private val size = context.cinemaText(size = 12f, color = CinemaStyle.Muted)
    private val arrow = context.cinemaText("→", color = CinemaStyle.Muted)
    private val checked = context.cinemaText(size = 12f, color = CinemaStyle.Muted)
    private val noteText = context.cinemaText(size = 13f)
    private val notes = object : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val cap = context.dp(106)
            val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) cap
            else minOf(cap, MeasureSpec.getSize(heightMeasureSpec))
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST))
        }
    }.apply {
        id = View.generateViewId()
        useCinemaFocus()
        onFocusChangeListener = OnFocusChangeListener { _, focused ->
            noteText.setTextColor(if (focused) context.tvPalette.focusOuter else context.tvPalette.primary)
        }
        styleInfuseControl(normalColor = 0, cornerDp = 14f, scale = InfuseTokens.ROW_SCALE)
        setPaddingRelative(context.dp(10), context.dp(7), context.dp(10), context.dp(7))
        addView(noteText, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    private val feedback = context.cinemaText(size = 15f).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val percent = context.cinemaText(size = 14f, color = CinemaStyle.AccentLight)
    private val progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        val fill = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(CinemaStyle.Accent, CinemaStyle.AccentLight)).apply { cornerRadius = context.dp(4).toFloat() }
        progressDrawable = LayerDrawable(arrayOf(
            CinemaStyle.trough(context, 4f),
            ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL),
        )).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
    }
    private val resume = context.cinemaText(context.getText(R.string.tv_update_resume), 12f, CinemaStyle.Muted)
    private val back = action(onBack)
    private val refresh = action(onRefresh).apply { setText(R.string.tv_update_refresh) }
    private val primary = action(onPrimary, accent = true)
    private val versionRow = horizontal()
    private val checkRow = horizontal()
    private val feedbackRow = horizontal()
    private var previousFocusState: Pair<Boolean, Boolean>? = null
    private var lastCheckTime = Long.MIN_VALUE
    private val checkTimeFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, AppContextProvider.effectiveLocale)
    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        styleInfusePanel()
        clipChildren = false
        clipToPadding = false
        val horizontal = context.dp(24)
        val vertical = context.dp(19)
        setPaddingRelative(horizontal, vertical, horizontal, vertical)
    }

    init {
        background = InfuseSurfaceDrawables(context).canvas()
        val maxWidth = context.resources.displayMetrics.widthPixels - context.dp(56)
        val width = minOf(context.dp(574), maxWidth.coerceAtLeast(1))
        addView(card, LayoutParams(width, WRAP_CONTENT, Gravity.CENTER))

        val brand = context.cinemaText(context.getText(SharedR.string.app_name), 13f, InfuseTokens.TEXT_SECONDARY).apply {
            letterSpacing = .08f
        }
        val title = horizontal().apply {
            addView(ImageView(context).apply { setImageResource(SharedR.drawable.cinevault_mark) },
                LinearLayout.LayoutParams(context.dp(42), context.dp(42)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(brand)
                addView(heading)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dp(12) })
        }
        card.addRow(title, 0)
        versionRow.addView(current)
        versionRow.addSpaced(arrow)
        versionRow.addSpaced(target)
        versionRow.addSpaced(size)
        card.addRow(versionRow)
        checkRow.addView(checked)
        if (mirrorEnabled) {
            val mirror = pill(highlighted = true).apply { setText(R.string.tv_update_mirror) }
            checkRow.addSpaced(mirror)
        }
        card.addRow(checkRow)
        card.addRow(notes)
        feedbackRow.addView(feedback, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        feedbackRow.addSpaced(percent)
        card.addRow(feedbackRow)
        card.addRow(progressBar, top = 6, height = context.dp(6))
        card.addRow(resume, top = 5)
        card.addRow(horizontal().apply {
            listOf(back, refresh, primary).forEachIndexed { index, view ->
                addView(view, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    if (index != 0) marginStart = context.dp(8)
                })
            }
        }, top = 14)

        listOf(back, refresh, primary).forEach { control ->
            control.routeToolDirections { direction ->
                when {
                    direction == TvEdgeDirection.Up && notes.isFocusable -> notes.requestFocus()
                    direction.horizontal && control.focusSearch(direction.androidDirection())?.let { it !== control } == true -> false
                    else -> {
                        TvEdgeBump.play(control, direction)
                        true
                    }
                }
            }
        }
        notes.routeToolDirections { direction ->
            val sign = when (direction) {
                TvEdgeDirection.Up -> -1
                TvEdgeDirection.Down -> 1
                else -> 0
            }
            when {
                sign != 0 && notes.canScrollVertically(sign) -> {
                    notes.smoothScrollBy(0, sign * context.dp(48))
                    true
                }
                direction == TvEdgeDirection.Down -> focusAction()
                else -> {
                    TvEdgeBump.play(notes, direction)
                    true
                }
            }
        }
        notes.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val canScroll = notes.isVisible && (notes.canScrollVertically(1) || notes.canScrollVertically(-1))
            if (!canScroll && notes.hasFocus()) focusAction()
            notes.isFocusable = canScroll
        }
    }

    fun render(status: UpdateStatus, model: UpdatePresentation) {
        val release = model.release
        heading.setText(if (release == null) R.string.tv_update_title else R.string.tv_update_found)
        current.text = context.getString(R.string.tv_update_current, status.installedVersion.ifBlank { BuildConfig.VLC_VERSION_NAME })
        target.isVisible = release != null
        arrow.isVisible = release != null
        size.isVisible = release != null
        if (release != null) {
            target.text = context.getString(R.string.tv_update_target, release.versionName)
            size.text = Formatter.formatFileSize(context, release.artifact.size)
        }
        checked.isVisible = status.checkedAt > 0
        if (checked.isVisible && lastCheckTime != status.checkedAt) {
            lastCheckTime = status.checkedAt
            checked.text = context.getString(R.string.tv_update_checked, checkTimeFormat.format(Date(lastCheckTime)))
        }
        checkRow.isVisible = checked.isVisible || checkRow.childCount > 1

        val releaseNotes = release?.notes?.takeIf(String::isNotBlank)
        if (noteText.text.toString() != releaseNotes.orEmpty()) {
            noteText.text = releaseNotes
            notes.scrollTo(0, 0)
        }
        val noteHadFocus = notes.hasFocus()
        notes.isVisible = releaseNotes != null

        val progress = model.percent
        feedbackRow.isVisible = model.feedback != null || progress != null
        if (model.feedback != null && feedback.text != context.getText(model.feedback)) feedback.setText(model.feedback)
        percent.isVisible = progress != null
        resume.isVisible = progress != null
        progressBar.isVisible = progress != null
        if (progress != null) {
            percent.text = context.getString(R.string.tv_update_percent, progress)
            progressBar.progress = progress
        }

        back.setText(if (model.downloading) R.string.tv_update_cancel else R.string.tv_update_back)
        refresh.isVisible = model.showRefresh
        refresh.isEnabled = model.refreshEnabled
        primary.setText(model.primaryLabel)
        primary.isEnabled = model.primaryEnabled
        val focusState = model.primaryEnabled to model.busy
        if (previousFocusState != focusState || noteHadFocus && !notes.isVisible || findFocus()?.isEnabled == false) {
            previousFocusState = focusState
            removeCallbacks(restoreActionFocus)
            post(restoreActionFocus)
        }
    }

    private val restoreActionFocus = Runnable { if (isAttachedToWindow) focusAction() }

    private fun focusAction() = (if (primary.isEnabled) primary else back).requestFocus()

    private fun action(onClick: () -> Unit, accent: Boolean = false) = context.infuseButton("", primary = accent, onClick = onClick).apply {
        maxLines = 2
        minimumHeight = context.dp(42)
    }

    private fun pill(highlighted: Boolean = false): TextView {
        val tint = if (highlighted) CinemaStyle.AccentLight else CinemaStyle.Text
        return context.cinemaText(size = 13f, color = tint).apply {
            maxLines = 2
            setPaddingRelative(context.dp(10), context.dp(4), context.dp(10), context.dp(4))
            background = InfuseSurfaceDrawables(context).ghostPill()
        }
    }

    private fun horizontal() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }

    private fun LinearLayout.addRow(view: View, top: Int = 10, height: Int = WRAP_CONTENT) {
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, height).apply { topMargin = context.dp(top) })
    }

    private fun LinearLayout.addSpaced(view: View) {
        addView(view, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(8) })
    }

    private fun TvEdgeDirection.androidDirection() = if (this == TvEdgeDirection.Left) View.FOCUS_LEFT else View.FOCUS_RIGHT
}
