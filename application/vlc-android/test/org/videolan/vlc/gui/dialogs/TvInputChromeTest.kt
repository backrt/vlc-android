package org.videolan.vlc.gui.dialogs

import android.app.Activity
import android.app.Application
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.applyTvActionChrome
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.applyTvModalRow
import org.videolan.vlc.gui.styleTvModalControls
import org.videolan.vlc.gui.tv.glass.TvFrostedGlassDrawable
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.view.drawerPx

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class TvInputChromeTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val prefs get() = TvThemeManager.preferences(activity)

    @After fun resetTheme() { prefs.edit().remove(TvThemeManager.KEY).commit() }

    @Test fun trackActionsUseTheSameGlassAndStatePriorityInBothThemes() {
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val context = TvModalDialog(activity, 480).contentInflater.context
            val palette = context.tvPalette
            val action = Button(context).apply { applyTvActionChrome() }
            assertTrue(action.background is TvFrostedGlassDrawable)
            assertEquals(palette.primary, action.currentTextColor)
            action.isActivated = true
            assertEquals(palette.ink(InfuseTokens.ACCENT_ICE), action.currentTextColor)
            assertTrue(action.requestFocus())
            assertEquals(palette.focusOuter, action.currentTextColor)
            action.isEnabled = false
            assertEquals(palette.disabledPrimary, action.currentTextColor)
            assertEquals(palette.disabledSurface, (action.background.current as GradientDrawable).color!!.defaultColor)
        }
    }

    @Test fun aDisabledMenuItemOrActionTakesPrecedenceOverSelectionAndDangerInk() {
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val context = TvModalDialog(activity, 480).contentInflater.context
            val palette = context.tvPalette
            val row = TextView(context).apply { applyTvModalRow() }
            val remove = Button(context).apply { applyTvModalButton(TvModalAction.DANGER) }
            val toggle = SwitchCompat(context).apply { isChecked = true; applyTvModalRow() }
            for (view in listOf(row, remove, toggle)) {
                fun fill() = (view.background.current as GradientDrawable).color!!.defaultColor
                view.isSelected = true
                val enabledFill = fill()
                val enabledText = view.currentTextColor
                view.isEnabled = false
                assertEquals(palette.disabledSurface, fill())
                assertEquals(palette.disabledPrimary, view.currentTextColor)
                assertTrue(enabledFill != fill() && enabledText != view.currentTextColor)
                if (view is SwitchCompat) {
                    for (checked in listOf(false, true)) {
                        view.isChecked = checked
                        assertEquals(palette.disabledThumb, view.thumbTintList!!.getColorForState(view.drawableState, 0))
                        assertEquals(palette.disabledTrack, view.trackTintList!!.getColorForState(view.drawableState, 0))
                    }
                }
                view.isEnabled = true
                assertEquals(enabledFill, fill())
                assertEquals(enabledText, view.currentTextColor)
            }
            assertEquals(palette.accent, toggle.trackTintList!!.getColorForState(toggle.drawableState, 0))
        }
    }

    @Test fun whiteDialogKeepsTheBlueGreyWellWhileTyping() {
        TvThemeManager.setTheme(prefs, TvTheme.LIGHT)
        val field = assertField(Color.WHITE, 0xFFEDF1F7.toInt())
        assertEquals(0xFF0F172A.toInt(), field.currentTextColor)
        assertEquals(0xFFCBD5E1.toInt(), field.context.tvPalette.inputBorder)
        assertEquals(0xFF0F172A.toInt(), field.context.tvPalette.inputFocusedBorder)
    }

    @Test fun darkDialogKeepsTheObsidianWellWhileTyping() {
        TvThemeManager.setTheme(prefs, TvTheme.DARK)
        val field = assertField(0xFF141B29.toInt(), 0xFF0A0F1A.toInt())
        assertEquals(0x36FFFFFF, field.context.tvPalette.inputBorder)
    }

    private fun assertField(cardColor: Int, inputColor: Int): EditText {
        val dialog = TvModalDialog(activity, 480)
        val field = EditText(dialog.contentInflater.context)
        dialog.setContentView(field)
        val panel = field.parent as FrameLayout
        val card = (panel.background as GradientDrawable).color!!.defaultColor
        fun fill() = (field.background.current as GradientDrawable).color!!.defaultColor
        assertEquals(cardColor, card)
        assertEquals(inputColor, fill())
        assertTrue(ColorUtils.calculateContrast(fill(), card) > 1.07)
        assertTrue(field.requestFocus())
        assertEquals(inputColor, fill())
        assertTrue(ColorUtils.calculateContrast(field.currentTextColor, fill()) >= 4.5)
        assertInsets(field)
        return field
    }

    @Test fun materialFormsKeepOneOutlinedFieldAcrossBothStylingPasses() {
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val dialog = TvModalDialog(activity, 620)
            val context = dialog.contentInflater.context
            val field = TextInputEditText(context)
            val form = TextInputLayout(context).apply {
                hint = "Server"
                addView(field, LinearLayout.LayoutParams(-1, -2))
                styleTvModalControls()
            }
            dialog.setContentView(form)
            val stroke = (context.resources.displayMetrics.density * 1.5f).roundToInt().coerceAtLeast(1)
            assertEquals(stroke, form.boxStrokeWidth)
            assertEquals(stroke, form.boxStrokeWidthFocused)
            assertEquals(context.tvPalette.inputFocusedBorder, form.boxStrokeColor)
            assertEquals(context.tvPalette.inputSurface, (field.background as MaterialShapeDrawable).fillColor!!.defaultColor)
            assertInsets(field)
        }
    }

    @Test fun nativeAndSharedShortActionsKeepTheirWidthAndSpacing() {
        val native = TextView(activity).apply { text = "OK"; applyTvModalButton() }
        native.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        assertTrue(native.measuredWidth >= activity.drawerPx(96))
        val cancel = Button(activity).apply { text = "Cancel" }
        val ok = Button(activity).apply { text = "OK" }
        activity.tvModalActions(cancel, ok)
        assertEquals(activity.drawerPx(96), cancel.minWidth)
        assertEquals(activity.drawerPx(96), ok.minWidth)
        assertEquals(activity.drawerPx(14), (ok.layoutParams as LinearLayout.LayoutParams).marginStart)
    }

    private fun assertInsets(field: EditText) {
        for (side in listOf(field.paddingStart, field.paddingEnd)) assertEquals(field.context.drawerPx(16), side)
        for (side in listOf(field.paddingTop, field.paddingBottom)) assertEquals(field.context.drawerPx(12), side)
    }
}
