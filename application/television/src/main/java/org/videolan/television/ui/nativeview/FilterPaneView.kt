package org.videolan.television.ui.nativeview

import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection

internal abstract class FilterPaneView(
    context: Context,
    labels: List<CharSequence>,
    initial: Int,
    private val onUp: () -> Boolean,
    contentInsetDp: Int,
    contentTopInsetDp: Int = 0,
    infuse: Boolean = false,
) : CinemaPane(context) {
    private val rail = CinemaTabRail(context, labels, CinemaTabLevel.Secondary, infuse).apply {
        select(initial)
        onActivate = { index ->
            selectFilter(index)
            focusContent()
        }
    }
    private val header = CinemaTabHeader(context, rail, showTrack = !infuse)
    private val content = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }
    private val pages = mutableMapOf<Int, CinemaPane>()
    private val endActions = mutableListOf<View>()
    var filter = initial
        private set

    init {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            addView(header, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(CinemaTabHeaderStyle.HeightDp)).apply {
                marginStart = context.dp(contentInsetDp)
                marginEnd = context.dp(contentInsetDp)
            })
            addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
                topMargin = context.dp(CinemaTabHeaderStyle.ContentGapDp) - context.dp(contentTopInsetDp)
            })
        }
        addView(column, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    protected fun addHeaderAction(action: View, width: Int = WRAP_CONTENT) {
        endActions += action
        header.addAction(action, width)
    }

    protected fun showInitialFilter() = selectFilter(filter)

    protected abstract fun createPage(index: Int): CinemaPane
    protected open fun onFilterChanged(index: Int) = Unit

    fun selectFilter(index: Int) {
        if (index == filter && pages.containsKey(index)) return
        pages[filter]?.let {
            it.setCinemaPageActive(false)
            it.leave()
        }
        filter = index
        rail.select(index)
        val next = pages.getOrPut(index) {
            createPage(index).also {
                it.setCinemaPageActive(false)
                content.addView(it, LayoutParams(MATCH_PARENT, MATCH_PARENT))
            }
        }
        next.setCinemaPageActive(true)
        onFilterChanged(index)
    }

    protected fun visitedFilters() = pages.values
    protected fun currentFilterPane() = pages[filter]

    override fun focusEntry() = rail.focusSelected()
    override fun focusContent() = pages[filter]?.focusContent() == true
    override fun leave() { pages[filter]?.leave() }
    override fun release() { pages.values.forEach(CinemaPane::release) }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val fromRail = rail.hasFocus()
        val action = endActions.indexOf(findFocus())
        if (fromRail || action >= 0) {
            val direction = event.keyCode.cinemaDirection()
            if (direction != null) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val moved = when (direction) {
                        TvEdgeDirection.Up -> onUp()
                        TvEdgeDirection.Down -> focusContent()
                        else -> {
                            val towardsEnd = direction.sign == if (layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1
                            if (fromRail) {
                                rail.move(direction, ::selectFilter) {
                                    towardsEnd && endActions.firstOrNull()?.requestCinemaNativeFocus() == true
                                }
                            } else {
                                val target = action + if (towardsEnd) 1 else -1
                                if (target == -1) rail.focusSelected()
                                else endActions.getOrNull(target)?.requestCinemaNativeFocus() == true
                            }
                        }
                    }
                    if (!moved) findFocus()?.let { TvEdgeBump.play(it, direction) }
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
