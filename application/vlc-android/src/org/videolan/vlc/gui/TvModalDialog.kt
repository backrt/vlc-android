package org.videolan.vlc.gui

import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import android.app.Activity
import android.app.Dialog
import android.graphics.Rect
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatDialog
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.gui.view.clipTvScrollViewport
import org.videolan.vlc.gui.view.drawerPx

class TvModalDialog(private val activity: Activity, private val widthDp: Int) :
    AppCompatDialog(activity, R.style.Theme_CineVault_Tv_Modal) {

    private val contentContext = ContextThemeWrapper(context, R.style.Theme_CineVault_Tv_Modal).apply {
        applyOverrideConfiguration(activity.tvUiConfiguration())
        if (activity.tvPalette.isLight) theme.applyStyle(R.style.ThemeOverlay_CineVault_Tv_LightDialog, true)
    }

    private var isCancelableByUser = true

    override fun setCancelable(flag: Boolean) {
        super.setCancelable(flag)
        isCancelableByUser = flag
    }

    val contentInflater: LayoutInflater
        get() = LayoutInflater.from(context).cloneInContext(contentContext)

    fun showWithFocus(initial: View, restoreFocus: () -> Unit = {}) {
        dismissWith(activity) {
            if (!activity.isFinishing && !activity.isDestroyed) restoreFocus()
        }
        initial.isFocusableInTouchMode = true
        initial.requestFocus()
        show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    override fun setContentView(view: View) {
        view.applyTvDialogInk()
        val panel = FrameLayout(contentContext).apply {
            background = context.tvModalPanel()
            elevation = context.drawerPx(16).toFloat()
            // Keep focus gutters inside the panel while bounding every embedded sheet to its corners.
            clipToOutline = true
            clipChildren = false
            clipToPadding = false
            val inset = context.drawerPx(20)
            setPadding(inset, inset, inset, inset)
            addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        super.setContentView(TvDialogBlurHelper.modalFrame(activity, panel, widthDp, video = activity is VideoPlayerActivity) {
            if (isCancelableByUser) cancel()
        })
    }

    override fun onStart() {
        super.onStart()
        TvDialogBlurHelper.applyWindow(window)
    }
}

/** Keep focus inside the viewport, including the first and last rows at either scroll limit. */
fun ViewGroup.insetTvModalScroll() {
    val horizontal = context.drawerPx(10)
    val vertical = context.drawerPx(8)
    clipTvScrollViewport()
    setPaddingRelative(maxOf(paddingStart, horizontal), maxOf(paddingTop, vertical),
        maxOf(paddingEnd, horizontal), maxOf(paddingBottom, vertical))
}

fun View.tvModalScroll(): NestedScrollView = NestedScrollView(context).apply {
    isFocusable = false
    insetTvModalScroll()
    addView(this@tvModalScroll, FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    ))
}

/** Only the choices can shrink when the modal reaches its height limit. */
fun LinearLayout.addTvModalChoiceGroup(gapDp: Int): LinearLayout {
    val group = context.tvModalColumn().apply { applyTvModalGroup() }
    val viewport = object : NestedScrollView(context) {
        override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
            // Reveal both gutters so the next D-pad press can leave the last row for the actions.
            val top = rect.top - group.paddingTop - paddingTop
            val bottom = rect.bottom + group.paddingBottom + paddingBottom
            return when {
                top < scrollY || bottom - top > height -> top - scrollY
                bottom > scrollY + height -> bottom - scrollY - height
                else -> 0
            }
        }
    }.apply {
        isFocusable = false
        insetTvModalScroll()
        group.setPaddingRelative(paddingStart, paddingTop, paddingEnd, paddingBottom)
        addView(group, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    addView(viewport, LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
    ).apply { topMargin = context.drawerPx(gapDp) })
    return group
}

fun Activity.showTvModalMessage(
    @androidx.annotation.StringRes title: Int,
    @androidx.annotation.StringRes message: Int,
    @androidx.annotation.StringRes confirm: Int,
    @androidx.annotation.StringRes cancel: Int = R.string.cancel,
    cancelable: Boolean = true,
    onCancel: () -> Unit = {},
    onConfirm: () -> Unit,
): TvModalDialog = showTvModalMessage(
    getText(title), getText(message), confirm, cancel, cancelable, onCancel = { onCancel() },
    onConfirm = { onConfirm() },
)

internal fun Activity.showTvModalMessage(
    title: CharSequence,
    message: CharSequence,
    @androidx.annotation.StringRes confirm: Int,
    @androidx.annotation.StringRes cancel: Int? = R.string.cancel,
    cancelable: Boolean = true,
    action: TvModalAction = TvModalAction.PRIMARY,
    extra: View? = null,
    onCancel: (Dialog) -> Unit = {},
    onConfirm: (Dialog) -> Unit,
): TvModalDialog {
    val dialog = TvModalDialog(this, 620)
    val context = dialog.contentInflater.context
    val negative = cancel?.let { label ->
        context.tvModalButton(label) {
            dialog.dismiss()
            onCancel(dialog)
        }
    }
    val positive = context.tvModalButton(confirm) {
        dialog.dismiss()
        onConfirm(dialog)
    }
    val column = context.tvModalColumn().apply {
        addTvModalSection(context.tvModalTitle(title))
        addTvModalSection(android.widget.TextView(context).apply {
            text = message
            applyTvModalBody()
        }, 12)
        extra?.let { addTvModalSection(it, 12) }
        addTvModalSection(context.tvModalActions(*listOfNotNull(negative, positive).toTypedArray()), 20)
        positive.applyTvModalButton(action)
    }
    dialog.setContentView(column.tvModalScroll())
    dialog.setCancelable(cancelable)
    val origin = currentFocus
    dialog.showWithFocus(negative ?: positive) { origin?.requestFocus() }
    return dialog
}

internal fun Activity.showTvModalChoice(
    title: CharSequence,
    choices: List<CharSequence>,
    selected: Int,
    origin: View,
    onChoose: (Int) -> Unit,
) {
    val dialog = TvModalDialog(this, 480)
    val context = dialog.contentInflater.context
    val column = context.tvModalColumn()
    column.addTvModalSection(context.tvModalTitle(title))
    val group = column.addTvModalChoiceGroup(12)
    val rows = choices.mapIndexed { index, label ->
        androidx.appcompat.widget.AppCompatRadioButton(context).apply {
            text = label
            isChecked = index == selected
            isSelected = isChecked
            applyTvModalCheckBox()
            setOnClickListener {
                onChoose(index)
                dialog.dismiss()
            }
            group.addTvModalSection(this)
        }
    }
    dialog.setContentView(column)
    dialog.dismissWith(this) { origin.requestFocus() }
    (rows.getOrNull(selected) ?: rows.firstOrNull())?.let {
        it.isFocusableInTouchMode = true
        it.requestFocus()
    }
    dialog.show()
}

private fun Dialog.dismissWith(activity: Activity, onDismiss: () -> Unit = {}) {
    val lifecycle = (activity as? LifecycleOwner)?.lifecycle
    val observer = object : DefaultLifecycleObserver {
        override fun onDestroy(owner: LifecycleOwner) {
            dismiss()
        }
    }
    lifecycle?.addObserver(observer)
    setOnDismissListener {
        lifecycle?.removeObserver(observer)
        onDismiss()
    }
}
