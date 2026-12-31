package org.videolan.television.ui.nativeview

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton
import org.videolan.television.R
import org.videolan.television.ui.TvRoute
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.tvPalette

private const val EXIT_CARD_WIDTH_DP = 544

/** Only the window and route that received the initial press may act on its release. */
internal class TvMainBackKey {
    private var pressedRoute: TvRoute? = null

    fun down(route: TvRoute?, repeatCount: Int) {
        if (repeatCount == 0) pressedRoute = route
    }

    fun shouldHandleUp(route: TvRoute?, cancelled: Boolean): Boolean {
        val origin = pressedRoute ?: return false
        cancel()
        return !cancelled && route == origin
    }

    fun cancel() { pressedRoute = null }
}

internal class TvMainBackHandler(
    private val activity: Activity,
    private val currentRoute: () -> TvRoute?,
    private val dismissOverlayOrNavigate: (TvRoute) -> Boolean,
    private val restoreHome: () -> Boolean,
    private val onExit: () -> Unit = activity::finish,
) {
    private val key = TvMainBackKey()
    private var exitDialog: TvModalDialog? = null

    fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        // Open on UP so the new dialog never receives the tail of the opening gesture.
        when (event.action) {
            KeyEvent.ACTION_DOWN -> key.down(currentRoute()?.takeIf { canHandleBack() }, event.repeatCount)
            KeyEvent.ACTION_UP -> if (key.shouldHandleUp(currentRoute(), event.isCanceled)) handleBack()
            else -> return false
        }
        return true
    }

    fun cancelKey() = key.cancel()

    private fun canHandleBack() = exitDialog == null && activity.hasWindowFocus() &&
        !activity.isFinishing && !activity.isDestroyed

    fun handleBack() {
        val route = currentRoute() ?: return
        if (!canHandleBack() || dismissOverlayOrNavigate(route) || route != TvRoute.Home) return

        val origin = activity.window.decorView.findFocus()
        // A shelf can recycle a still-attached view while library updates arrive behind the dialog.
        val holder = (origin?.parent as? CinemaGridView)?.getChildViewHolder(origin) as? CinemaCardHolder
        val cardKey = holder?.card?.key
        val dialog = TvModalDialog(activity, EXIT_CARD_WIDTH_DP)
        exitDialog = dialog
        val exit = dialog.setExitContent(activity) {
            if (exitDialog === dialog && dialog.isShowing) {
                dismiss()
                onExit()
            }
        }
        dialog.showWithFocus(exit) {
            if (exitDialog !== dialog) return@showWithFocus
            exitDialog = null
            activity.restoreCinemaWindowFocus {
                if (currentRoute() != TvRoute.Home || exitDialog != null) return@restoreCinemaWindowFocus false
                (holder?.card?.key == cardKey && origin?.requestCinemaNativeFocus() == true) || restoreHome()
            }
        }
    }

    fun dismiss() {
        key.cancel()
        val dialog = exitDialog
        exitDialog = null
        dialog?.dismiss()
    }
}

private fun TvModalDialog.setExitContent(activity: Activity, confirm: () -> Unit): View {
    val context = contentInflater.context
    val palette = context.tvPalette
    val border = if (palette.isLight) 0xFFE2E8F0.toInt() else palette.dialogBorder
    val red = if (palette.isLight) 0xFFDC2626.toInt() else 0xFFF87171.toInt()
    val exit = context.exitAction(ColorUtils.setAlphaComponent(palette.focused, 255), border).apply {
        id = android.R.id.button1
        nextFocusDownId = android.R.id.button2
        setText(R.string.tv_exit_action)
        setTextColor(red)
        setIconResource(R.drawable.tv_exit_door)
        iconTint = ColorStateList.valueOf(red)
        iconSize = context.dp(18)
        iconPadding = context.dp(7)
        iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        setOnClickListener { confirm() }
    }
    val cancelButton = context.exitAction(if (palette.isLight) 0xFFF1F5F9.toInt() else 0xFF1E2634.toInt()).apply {
        id = android.R.id.button2
        nextFocusUpId = android.R.id.button1
        setText(R.string.cancel)
        setTextColor(palette.primary)
        setOnClickListener { dismiss() }
    }
    val actions = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        allowCinemaFocusOverflow(verticalDp = 8)
        addView(exit, LayoutParams(MATCH_PARENT, context.dp(48)))
        addView(cancelButton, LayoutParams(MATCH_PARENT, context.dp(48)).apply { topMargin = context.dp(12) })
    }
    val card = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = context.exitSurface(palette.dialogSurface, border)
        elevation = context.dp(16).toFloat()
        allowCinemaFocusOverflow(horizontalDp = 32, verticalDp = 36)
        addView(context.exitCopy(), LayoutParams(0, WRAP_CONTENT, 56f))
        addView(View(context).apply {
            setBackgroundColor(if (palette.isLight) 0xFFE8EDF3.toInt() else 0xFF262F3F.toInt())
        }, LayoutParams(context.dp(1), MATCH_PARENT).apply {
            marginStart = context.dp(16)
            marginEnd = context.dp(24)
        })
        addView(actions, LayoutParams(0, WRAP_CONTENT, 44f))
    }
    // The split card owns its insets and corners. Attach the same full-screen blur only once.
    val frame = TvDialogBlurHelper.modalFrame(activity, card, EXIT_CARD_WIDTH_DP) { cancel() }
    setContentView(frame, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    return exit
}

private fun Context.exitCopy(): LinearLayout {
    val palette = tvPalette
    val secondary = if (palette.isLight) palette.muted else 0xFF94A3B8.toInt()
    val brand = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply {
            setImageResource(R.drawable.tv_home_mark)
            imageTintList = ColorStateList.valueOf(palette.primary)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dp(18), dp(20)))
        addView(cinemaText(getText(R.string.tv_exit_brand), 12f, secondary).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = .1f
        }, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(10) })
    }
    return LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(brand, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(cinemaText(getText(R.string.tv_exit_title), 22f, palette.primary).apply {
            id = android.R.id.title
            typeface = Typeface.DEFAULT_BOLD
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) })
        addView(cinemaText(getText(R.string.tv_exit_message), 14f, secondary).apply {
            id = android.R.id.message
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }
}

private fun Context.exitSurface(fill: Int, border: Int?) = CinemaStyle.solid(this, fill, 24f).apply {
    if (border != null) setStroke(dp(1), border)
}

private fun Context.exitAction(fill: Int, border: Int? = null) = MaterialButton(this).apply {
    backgroundTintList = null
    background = context.exitSurface(fill, border)
    stateListAnimator = null
    elevation = 0f
    gravity = Gravity.CENTER
    setPaddingRelative(context.dp(12), 0, context.dp(12), 0)
    isAllCaps = false
    includeFontPadding = false
    letterSpacing = 0f
    textSize = 16f
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    TvFocusRingController.radius(this, context.dp(24).toFloat())
    InfuseFocusAnimator.bindControlLift(this)
}
