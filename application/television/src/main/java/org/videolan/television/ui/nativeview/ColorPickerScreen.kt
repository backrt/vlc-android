package org.videolan.television.ui.nativeview

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import org.videolan.television.R
import org.videolan.television.ui.COLOR_PICKER_DEFAULT_COLOR
import org.videolan.television.ui.COLOR_PICKER_KEY
import org.videolan.television.ui.COLOR_PICKER_SELECTED_COLOR
import org.videolan.television.ui.COLOR_PICKER_TITLE
import org.videolan.television.viewmodel.ColorPickerViewModel
import org.videolan.television.viewmodel.ColorPickerViewModel.Companion.COLUMNS
import org.videolan.television.viewmodel.ColorPickerViewModel.Companion.colors
import org.videolan.tools.KEY_SUBTITLES_BACKGROUND_COLOR
import org.videolan.tools.KEY_SUBTITLES_COLOR
import org.videolan.tools.KEY_SUBTITLES_OUTLINE_COLOR
import org.videolan.tools.KEY_SUBTITLES_SHADOW_COLOR
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.view.TvEdgeDirection

internal enum class SubtitleColorRole(val key: String, val title: Int) {
    TEXT(KEY_SUBTITLES_COLOR, R.string.subtitles_color_title),
    BACKGROUND(KEY_SUBTITLES_BACKGROUND_COLOR, R.string.tv_picker_background),
    SHADOW(KEY_SUBTITLES_SHADOW_COLOR, R.string.tv_picker_shadow),
    OUTLINE(KEY_SUBTITLES_OUTLINE_COLOR, R.string.tv_picker_outline),
}

internal class ColorPickerScreen(
    private val activity: Activity,
    private val model: ColorPickerViewModel,
    restored: Int? = null,
) {
    private val previous = activity.intent.getIntExtra(COLOR_PICKER_SELECTED_COLOR, Color.BLACK)
    private val default = activity.intent.getIntExtra(COLOR_PICKER_DEFAULT_COLOR, previous)
    private val key = activity.intent.getStringExtra(COLOR_PICKER_KEY)
    private val suppliedTitle = activity.intent.getStringExtra(COLOR_PICKER_TITLE)
    private val role = SubtitleColorRole.entries.firstOrNull { it.key == key }
        ?: SubtitleColorRole.entries.firstOrNull { activity.getString(it.title) == suppliedTitle }
        ?: when (suppliedTitle) {
            activity.getString(R.string.subtitles_background_color_title) -> SubtitleColorRole.BACKGROUND
            activity.getString(R.string.subtitles_shadow_title) -> SubtitleColorRole.SHADOW
            activity.getString(R.string.subtitles_outline_title) -> SubtitleColorRole.OUTLINE
            else -> SubtitleColorRole.TEXT
        }
    // A legacy title may help identify the role, but the displayed title always uses this Activity.
    val view = CinemaToolPage(activity, activity.getString(role.title)).apply {
        addHeaderAction(TextClock(activity).apply {
            gravity = Gravity.CENTER
            setTextColor(context.tvPalette.secondary)
            textSize = 16f
            isFocusable = false
        })
    }
    val palette = SubtitlePalette(activity)
    val preview = SubtitlePreview(activity, role)
    private val comparison = ColorComparison(activity, previous)
    val reset = activity.infuseButton(activity.getText(R.string.tv_tool_restore_default)) { select(default) }
    val cancel = activity.infuseButton(activity.getText(R.string.cancel), onClick = activity::finish)
    val confirm = activity.infuseButton(activity.getText(R.string.ok), primary = true) {
        activity.setResult(Activity.RESULT_OK, Intent().putExtra(COLOR_PICKER_SELECTED_COLOR, model.selectedColor))
        activity.finish()
    }.apply {
        background = CinemaStyle.solid(context, context.tvPalette.accent, 999f)
        setTextColor(Color.WHITE)
    }
    private var lastCell = palette.cells.first()

    init {
        activity.setResult(Activity.RESULT_CANCELED)
        model.initState(restored ?: previous)
        view.setPadding(activity.dp(32), activity.dp(14), activity.dp(32), activity.dp(22))
        val buttons = listOf(reset, cancel, confirm)
        val actions = LinearLayout(activity).apply {
            allowCinemaFocusOverflow()
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            buttons.forEachIndexed { index, button ->
                button.textSize = 14f
                button.setPadding(activity.dp(8), 0, activity.dp(8), 0)
                val weight = when (button) {
                    reset -> 1.65f
                    cancel -> 1f
                    else -> .85f
                }
                addView(button, LinearLayout.LayoutParams(0, MATCH_PARENT, weight).apply {
                    if (index > 0) marginStart = activity.dp(12)
                })
                button.routeToolDirections { direction ->
                    when (direction) {
                        TvEdgeDirection.Left -> (buttons.getOrNull(index - 1) ?: lastCell).requestFocus()
                        TvEdgeDirection.Right -> buttons.getOrNull(index + 1)?.requestFocus() ?: true
                        TvEdgeDirection.Up -> lastCell.requestFocus()
                        TvEdgeDirection.Down -> true
                    }
                }
            }
        }
        val details = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            allowCinemaFocusOverflow()
            addView(preview, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(comparison, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
                topMargin = activity.dp(16)
                bottomMargin = activity.dp(16)
            })
            addView(actions, LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(44)))
        }
        val workbench = LinearLayout(activity).apply {
            allowCinemaFocusOverflow()
            isBaselineAligned = false
            addView(palette, LinearLayout.LayoutParams(0, MATCH_PARENT, .57f))
            addView(details, LinearLayout.LayoutParams(0, MATCH_PARENT, .43f).apply { marginStart = activity.dp(24) })
        }
        view.addView(workbench, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        view.back.routeToolDirections { it == TvEdgeDirection.Down && lastCell.requestFocus() }
        palette.cells.forEachIndexed { index, cell ->
            cell.setOnClickListener { select(colors[index]) }
            cell.setOnFocusChangeListener { _, focused -> if (focused) select(colors[index]) }
            cell.routeToolDirections { direction ->
                val target = when (direction) {
                    TvEdgeDirection.Left -> if (index % COLUMNS == 0) cell else palette.cells[index - 1]
                    TvEdgeDirection.Right -> if (index % COLUMNS == COLUMNS - 1) reset else palette.cells[index + 1]
                    TvEdgeDirection.Up -> palette.cells.getOrNull(index - COLUMNS) ?: view.back
                    TvEdgeDirection.Down -> palette.cells.getOrNull(index + COLUMNS) ?: confirm
                }
                target.requestFocus()
            }
        }
        select(model.selectedColor)
        // Never preview an unrelated swatch on entry when restoring an arbitrary ARGB value.
        val initial = palette.checked ?: confirm
        initial.isFocusableInTouchMode = true
        initial.requestFocus()
    }

    private fun select(color: Int) {
        model.select(color)
        palette.check(color)
        lastCell = palette.checked ?: lastCell
        comparison.showNew(color)
        preview.showColor(color)
    }
}

private fun colorCode(color: Int) = "#" + (color and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()

private fun Context.swatch(color: Int) = CinemaStyle.solid(this, color, 12f).apply {
    setStroke(dp(1).coerceAtLeast(1), if (tvPalette.isLight) 0x4D0F172A else 0x66F5F7FA)
}

/** All five rows live in one viewport. The column count never depends on a recycler's first measure. */
internal class SubtitlePalette(context: Context) : ViewGroup(context) {
    private fun heading(id: Int) = context.cinemaText(context.getText(id), 17f).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        addView(this)
    }
    private val recommended = heading(R.string.tv_picker_recommended)
    private val palette = heading(R.string.tv_picker_palette)
    val cells = colors.map { color ->
        context.cinemaText(size = 24f).apply {
            useCinemaFocus()
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = colorCode(color)
            background = context.swatch(color)
            setTextColor(if (ColorUtils.calculateLuminance(color) > .4) 0xFF0F172A.toInt() else Color.WHITE)
            TvFocusRingController.radius(this, context.dp(12).toFloat())
            addView(this)
        }
    }
    var checked: TextView? = null
        private set
    private var gap = 0
    private var sectionGap = 0

    init {
        allowCinemaFocusOverflow()
        styleInfusePanel(20f)
    }

    fun check(color: Int) {
        val next = cells.getOrNull(colors.indexOf(color))
        if (checked === next) return
        checked?.apply { isSelected = false; text = "" }
        checked = next
        next?.apply { isSelected = true; text = "✓" }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val pad = minOf(context.dp(20), w / 24, h / 20)
        gap = minOf(context.dp(12), w / 40, h / 30)
        sectionGap = minOf(context.dp(22), h / 18)
        val headingHeight = minOf(context.dp(24), h / 14)
        val side = minOf(context.dp(50), (w - pad * 2 - 7 * gap) / COLUMNS,
            (h - pad * 2 - 2 * headingHeight - sectionGap - 5 * gap) / 5).coerceAtLeast(0)
        val labelWidth = MeasureSpec.makeMeasureSpec(COLUMNS * side + 7 * gap, MeasureSpec.EXACTLY)
        val labelHeight = MeasureSpec.makeMeasureSpec(headingHeight, MeasureSpec.EXACTLY)
        recommended.measure(labelWidth, labelHeight)
        palette.measure(labelWidth, labelHeight)
        val size = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY)
        val tickSize = minOf(context.dp(24).toFloat(), side * .52f)
        cells.forEach {
            it.setTextSize(TypedValue.COMPLEX_UNIT_PX, tickSize)
            it.measure(size, size)
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val side = cells.first().measuredWidth
        val left = (width - recommended.measuredWidth) / 2
        val top = (height - recommended.measuredHeight * 2 - 5 * (side + gap) - sectionGap) / 2
        recommended.layout(left, top, left + recommended.measuredWidth, top + recommended.measuredHeight)
        val secondTop = recommended.bottom + gap + side + sectionGap
        palette.layout(left, secondTop, left + palette.measuredWidth, secondTop + palette.measuredHeight)
        cells.forEachIndexed { index, cell ->
            val row = index / COLUMNS
            val x = left + index % COLUMNS * (side + gap)
            val y = if (row == 0) recommended.bottom + gap else palette.bottom + gap + (row - 1) * (side + gap)
            cell.layout(x, y, x + side, y + side)
        }
    }
}

private class ColorComparison(context: Context, previous: Int) : LinearLayout(context) {
    private val current = View(context)
    private val code = context.cinemaText(size = 15f)

    init {
        gravity = Gravity.CENTER
        styleInfusePanel(20f)
        setPadding(context.dp(14), 0, context.dp(14), 0)
        addColor(View(context).apply { background = context.swatch(previous) }, R.string.tv_picker_previous,
            context.cinemaText(colorCode(previous), 15f))
        addView(context.cinemaText("→", 23f, CinemaStyle.Muted).apply { gravity = Gravity.CENTER },
            LayoutParams(context.dp(44), MATCH_PARENT))
        addColor(current, R.string.tv_picker_new, code)
    }

    fun showNew(color: Int) {
        current.background = context.swatch(color)
        code.text = colorCode(color)
    }

    private fun addColor(swatch: View, title: Int, value: TextView) {
        val column = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            addView(swatch, LayoutParams(context.dp(44), context.dp(44)))
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(context.cinemaText(context.getText(title), 13f, CinemaStyle.Muted))
                value.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                addView(value, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(4) })
            }, LayoutParams(WRAP_CONTENT, MATCH_PARENT).apply { marginStart = context.dp(10) })
        }
        addView(column, LayoutParams(0, MATCH_PARENT, 1f))
    }
}
