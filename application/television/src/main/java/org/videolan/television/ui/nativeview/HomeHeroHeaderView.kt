package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import org.videolan.television.R
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection

internal enum class HomeHeroAction { Primary, Info, Add, Stream }

internal enum class HomeHeroActions(vararg visible: HomeHeroAction) {
    Empty(HomeHeroAction.Primary, HomeHeroAction.Stream),
    Playable(HomeHeroAction.Primary, HomeHeroAction.Add),
    WithDetails(HomeHeroAction.Primary, HomeHeroAction.Info, HomeHeroAction.Add);

    val visible = visible.toList()

    fun neighbor(action: HomeHeroAction, direction: TvEdgeDirection, rtl: Boolean): HomeHeroAction? {
        val step = if (rtl) -direction.sign else direction.sign
        val index = visible.indexOf(action)
        return if (index >= 0) visible.getOrNull(index + step) else null
    }

    fun retainedFocus(action: HomeHeroAction) = action.takeIf { it in visible } ?: HomeHeroAction.Primary
}

internal data class HomeHeroCopy(
    val title: String,
    val badge: String?,
    val chips: List<String>,
    val synopsis: String,
    val primaryLabel: Int,
    val actions: HomeHeroActions,
)

internal data class HomeHeroHeader(val copy: HomeHeroCopy, val artwork: Bitmap?)
internal data class HomeHeroPayload(val copyChanged: Boolean, val artworkChanged: Boolean)

internal class HomeHeroHeaderView(context: Context, onAction: (HomeHeroAction) -> Unit) : FrameLayout(context) {
    private val artwork = CinemaBackdropImageView(context)
    private val title = context.cinemaText(size = 34f).apply {
        maxLines = 2
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val resume = badge("")
    private val metadata = LinearLayout(context)
    private val synopsis = context.cinemaText(size = 14f, color = CinemaStyle.Muted).apply { maxLines = 2 }
    private val primary = context.homePrimaryButton { onAction(HomeHeroAction.Primary) }
    private val playIcon = ContextCompat.getDrawable(context, R.drawable.ic_play_tv)?.mutate()?.apply {
        setBounds(0, 0, context.dp(16), context.dp(16))
    }
    private val buttons = mapOf(
        HomeHeroAction.Primary to primary,
        HomeHeroAction.Info to context.cinemaIconButton(R.drawable.ic_information, R.string.info) { onAction(HomeHeroAction.Info) },
        HomeHeroAction.Add to context.cinemaIconButton(R.drawable.ic_add, R.string.add_to_playlist) { onAction(HomeHeroAction.Add) },
        HomeHeroAction.Stream to context.cinemaButton(context.getString(R.string.tv_cinema_add_stream)) { onAction(HomeHeroAction.Stream) },
    )
    private val actions = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        buttons.entries.forEachIndexed { index, (action, button) ->
            val icon = action == HomeHeroAction.Info || action == HomeHeroAction.Add
            addView(button, LinearLayout.LayoutParams(if (icon) context.dp(36) else WRAP_CONTENT, context.dp(36)).apply {
                if (index > 0) marginStart = context.dp(8)
            })
        }
        clipChildren = false
    }
    private val controls = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPaddingRelative(context.dp(34), 0, 0, context.dp(14))
        addView(resume, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = context.dp(5) })
        addView(title, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        for (child in listOf(metadata, synopsis, actions)) {
            addView(child, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(5) })
        }
    }
    private var visibleActions = HomeHeroActions.Empty

    init {
        clipChildren = false
        addView(artwork, LayoutParams(0, 0, Gravity.TOP or Gravity.END))
        addView(controls, LayoutParams(0, WRAP_CONTENT, Gravity.TOP or Gravity.START))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val textWidth = (width * .58f).toInt()
        controls.measure(MeasureSpec.makeMeasureSpec(textWidth, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        val height = maxOf(minimumHeight, controls.measuredHeight) + context.dp(12)
        controls.layoutParams.width = textWidth
        artwork.layoutParams.height = height
        artwork.layoutParams.width = (height * 16f / 9f).toInt().coerceAtMost(width)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }

    override fun onRequestFocusInDescendants(direction: Int, previouslyFocusedRect: Rect?): Boolean =
        primary.requestFocus(direction, previouslyFocusedRect)

    fun moveHorizontal(direction: TvEdgeDirection): Boolean {
        val focused = buttons.entries.firstOrNull { it.value.hasFocus() } ?: return false
        val next = visibleActions.neighbor(focused.key, direction, layoutDirection == LAYOUT_DIRECTION_RTL)
        if (next == null) TvEdgeBump.play(focused.value, direction)
        else buttons.getValue(next).requestFocus()
        return true
    }

    fun bind(header: HomeHeroHeader, payload: HomeHeroPayload) {
        if (payload.artworkChanged) {
            artwork.setImageBitmap(header.artwork)
            artwork.visibility = if (header.artwork == null) INVISIBLE else VISIBLE
        }
        if (!payload.copyChanged) return

        val copy = header.copy
        title.text = copy.title
        resume.text = copy.badge
        resume.visibility = if (copy.badge == null) GONE else VISIBLE
        metadata.removeAllViews()
        copy.chips.forEach {
            metadata.addView(badge(it), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginEnd = context.dp(6)
            })
        }
        synopsis.text = copy.synopsis
        synopsis.visibility = if (copy.synopsis.isBlank()) GONE else VISIBLE
        primary.setText(copy.primaryLabel)
        primary.setCompoundDrawablesRelative(playIcon.takeUnless { copy.actions == HomeHeroActions.Empty }, null, null, null)

        // Move focus while the old action is still visible so the framework cannot select another row.
        val focused = buttons.entries.firstOrNull { it.value.hasFocus() }?.key
        if (focused != null && copy.actions.retainedFocus(focused) != focused) primary.requestFocus()
        visibleActions = copy.actions
        buttons.forEach { (action, button) -> button.visibility = if (action in visibleActions.visible) VISIBLE else GONE }
    }

    private fun badge(text: String) = context.cinemaText(text, 12f, CinemaStyle.Muted).apply {
        maxLines = 1
        setPaddingRelative(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
        background = CinemaStyle.chip(context)
    }
}

internal fun Context.homePrimaryButton(onClick: () -> Unit) = cinemaButton("", accent = true, onClick = onClick).apply {
    background = CinemaStyle.button(context, 30f, accent = true, focusable = true)
    val ink = TvFrostedGlass.buttonText()
    setTextColor(ink)
    compoundDrawableTintList = ink
    compoundDrawablePadding = context.dp(6)
}
