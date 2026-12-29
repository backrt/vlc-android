package org.videolan.vlc.gui.tv.infuse

import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class InfuseCodecBadgeRow(context: Context) : LinearLayout(context) {
    private val surfaces = InfuseSurfaceDrawables(context)

    init {
        orientation = HORIZONTAL
        visibility = GONE
    }

    fun setBadges(vararg badges: CharSequence?) = setBadges(badges.asList())

    fun setBadges(badges: Iterable<CharSequence?>) {
        val labels = infuseBadgeLabels(badges)
        labels.forEachIndexed { index, label ->
            val badge = getChildAt(index) as? TextView ?: newBadge(index).also { addView(it) }
            badge.text = label
        }
        if (childCount > labels.size) removeViews(labels.size, childCount - labels.size)
        visibility = if (labels.isEmpty()) GONE else VISIBLE
    }

    private fun newBadge(index: Int) = TextView(context).apply {
        val horizontal = context.infuseDp(6f).roundToInt()
        val vertical = context.infuseDp(2f).roundToInt()
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            if (index > 0) marginStart = context.infuseDp(8f).roundToInt()
        }
        setPaddingRelative(horizontal, vertical, horizontal, vertical)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(InfuseTokens.TEXT_PRIMARY)
        textSize = 11f
        includeFontPadding = false
        setSingleLine(true)
        background = surfaces.codecBadge()
    }
}

internal fun infuseBadgeLabels(badges: Iterable<CharSequence?>): List<CharSequence> =
    badges.mapNotNull { badge -> badge?.trim()?.takeIf(CharSequence::isNotEmpty) }
