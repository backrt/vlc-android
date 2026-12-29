package org.videolan.television.ui.nativeview

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.core.widget.NestedScrollView
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.gui.applyTvModalInput
import org.videolan.vlc.gui.applyTvModalRow
import org.videolan.vlc.gui.tvModalRowInk

internal class CinemaToolDialog(activity: Activity, title: CharSequence, widthDp: Int = 480) {
    private val dialog = TvModalDialog(activity, widthDp)
    val context: Context = dialog.contentInflater.context
    private val origin = activity.currentFocus
    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
    }

    init {
        add(context.cinemaText(title, 22f), 0)
    }

    fun add(view: View, gap: Int = 8, height: Int = WRAP_CONTENT) {
        if (view is EditText) view.applyTvModalInput()
        column.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, height).apply {
            topMargin = context.dp(gap)
        })
    }

    private fun addOption(view: View) {
        val last = column.getChildAt(column.childCount - 1)
        val group = if (last is LinearLayout && last.showDividers == LinearLayout.SHOW_DIVIDER_MIDDLE) last
        else LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            applyTvModalGroup()
            add(this)
        }
        group.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    fun option(label: CharSequence, selected: Boolean, onClick: () -> Unit): View =
        context.cinemaButton(label, onClick = onClick).apply {
            maxLines = 2
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            isActivated = selected
            isSelected = selected
            applyTvModalRow()
            addOption(this)
        }

    fun checkBox(label: CharSequence, checked: Boolean, change: (Boolean) -> Unit): View =
        AppCompatCheckBox(context).apply {
            text = label
            textSize = 15f
            setTextColor(CinemaStyle.Text)
            buttonTintList = tvModalRowInk()
            isChecked = checked
            isActivated = checked
            useCinemaFocus()
            minimumHeight = context.dp(42)
            setPaddingRelative(context.dp(12), 0, context.dp(12), 0)
            applyTvModalRow()
            setOnCheckedChangeListener { _, value ->
                isActivated = value
                change(value)
            }
            addOption(this)
        }

    fun actions(
        confirm: CharSequence = context.getText(R.string.ok),
        cancel: CharSequence = context.getText(R.string.cancel),
        danger: Boolean = false,
        onConfirm: (() -> Unit)? = null,
    ): View {
        val negative = context.cinemaButton(cancel, onClick = dialog::dismiss).apply { applyTvModalAction() }
        val row = LinearLayout(context).apply {
            gravity = Gravity.END
            addView(negative, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        if (onConfirm != null) {
            row.addView(context.cinemaButton(confirm, onClick = onConfirm).apply {
                applyTvModalAction(if (danger) TvModalAction.DANGER else TvModalAction.PRIMARY)
            },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(8) })
        }
        add(row, 16)
        return negative
    }

    fun show(initial: View, restoreFocus: (() -> Unit)? = null) {
        dialog.setContentView(NestedScrollView(context).apply {
            isFocusable = false
            addView(column, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        })
        dialog.showWithFocus(initial) {
            if (restoreFocus != null) restoreFocus()
            else origin?.takeIf { it.isShown && it.isEnabled }?.requestFocus()
        }
    }

    fun dismiss() = dialog.dismiss()
}

internal fun Activity.editCinemaText(
    title: CharSequence,
    value: String,
    inputType: Int = InputType.TYPE_CLASS_TEXT,
    restoreFocus: (() -> Unit)? = null,
    hint: CharSequence? = null,
    validate: (String) -> CharSequence? = { null },
    onConfirm: (String) -> Unit,
) {
    val modal = CinemaToolDialog(this, title)
    val field = modal.context.cinemaEditText().apply {
        setSingleLine(true)
        this.inputType = inputType
        this.hint = hint
        val password = inputType and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_PASSWORD
        if (password) {
            isSaveEnabled = false
            if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        imeOptions = EditorInfo.IME_ACTION_DONE or if (password) EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0
        setText(value)
        setSelectAllOnFocus(true)
    }
    val warning = modal.context.cinemaText(color = CinemaStyle.Danger).apply {
        visibility = View.GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val confirm = {
        val text = field.text.toString()
        val error = validate(text)
        if (error == null) {
            modal.dismiss()
            onConfirm(text)
        } else {
            field.requestFocus()
            warning.text = error
            warning.visibility = View.VISIBLE
        }
    }
    field.setOnEditorActionListener { _, action, event ->
        val hardwareDone = event?.action == KeyEvent.ACTION_UP &&
            (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
        if (action != EditorInfo.IME_ACTION_DONE && !hardwareDone) false
        else {
            confirm()
            true
        }
    }
    modal.add(field, 14)
    modal.add(warning, 8)
    modal.actions(onConfirm = confirm)
    modal.show(field, restoreFocus)
}
