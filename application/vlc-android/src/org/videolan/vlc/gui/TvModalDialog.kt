package org.videolan.vlc.gui

import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatDialog
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.videolan.vlc.R
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.gui.view.drawerPx

class TvModalDialog(private val activity: Activity, private val widthDp: Int) :
    AppCompatDialog(activity, R.style.Theme_CineVault_Tv_Modal) {

    private val contentContext = ContextThemeWrapper(context, R.style.Theme_CineVault_Tv_Modal).apply {
        applyOverrideConfiguration(activity.tvUiConfiguration())
    }

    private var isCancelableByUser = true

    override fun setCancelable(flag: Boolean) {
        super.setCancelable(flag)
        isCancelableByUser = flag
    }

    private val blurBackdrop get() = activity !is VideoPlayerActivity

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
        if (!blurBackdrop) {
            super.setContentView(TvModalFrame(contentContext, widthDp, view))
            return
        }
        val panel = FrameLayout(contentContext).apply {
            background = context.tvModalPanel()
            elevation = context.drawerPx(16).toFloat()
            clipChildren = false
            clipToPadding = false
            val inset = context.drawerPx(20)
            setPadding(inset, inset, inset, inset)
            addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        super.setContentView(TvDialogBlurHelper.modalFrame(activity, panel, widthDp) {
            if (isCancelableByUser) cancel()
        })
    }

    override fun onStart() {
        super.onStart()
        if (blurBackdrop) TvDialogBlurHelper.applyWindow(window)
        else window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }
}

private class TvModalFrame(context: Context, private val widthDp: Int, content: View) : FrameLayout(context) {
    private val panel = FrameLayout(context).apply {
        background = context.tvModalPanel()
        elevation = context.drawerPx(16).toFloat()
        val inset = context.drawerPx(20)
        setPadding(inset, inset, inset, inset)
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    init {
        setBackgroundColor(context.getColor(R.color.tv_player_top_scrim))
        addView(panel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val safeInset = context.drawerPx(48)
        // Recover room when an on-screen keyboard takes over the bottom of the window.
        val verticalInset = minOf(safeInset, height / 8)
        setPadding(safeInset, verticalInset, safeInset, verticalInset)
        panel.layoutParams.width = minOf(context.drawerPx(widthDp), (width - 2 * safeInset).coerceAtLeast(1))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

internal fun View.tvModalScroll(): NestedScrollView = NestedScrollView(context).apply {
    isFocusable = false
    addView(this@tvModalScroll, FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    ))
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
    val group = context.tvModalColumn().apply {
        applyTvModalGroup()
        setPaddingRelative(context.drawerPx(10), context.drawerPx(8), context.drawerPx(10), context.drawerPx(8))
    }
    column.addTvModalSection(group, 12)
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
    dialog.setContentView(column.tvModalScroll())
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
