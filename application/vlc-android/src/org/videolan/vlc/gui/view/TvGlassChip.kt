package org.videolan.vlc.gui.view

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.ContextThemeWrapper
import com.google.android.material.chip.Chip
import org.videolan.tools.Settings
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass

/** Material owns the button background for ripple, check, close icon, and touch target handling. */
class TvGlassChip @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : Chip(
    if (Settings.showTvUi) ContextThemeWrapper(context, R.style.ThemeOverlay_CineVault_Tv_GlassChip) else context,
    attrs,
) {
    private var glass: Drawable? = null

    internal fun useTvGlass() {
        chipBackgroundColor = ColorStateList.valueOf(Color.TRANSPARENT)
        chipStrokeWidth = 0f
        rippleColor = ColorStateList.valueOf(Color.TRANSPARENT)
        glass = TvFrostedGlass.chip(context, radiusDp = 999f, focusable = true).apply {
            callback = this@TvGlassChip
            state = this@TvGlassChip.drawableState
        }
        val ink = TvFrostedGlass.buttonText(context)
        setTextColor(ink)
        chipIconTint = ink
        checkedIconTint = ink
        closeIconTint = ink
        invalidate()
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (glass?.setState(drawableState) == true) invalidate()
    }

    override fun draw(canvas: Canvas) {
        glass?.apply {
            setBounds(0, 0, width, height)
            draw(canvas)
        }
        super.draw(canvas)
    }
}
