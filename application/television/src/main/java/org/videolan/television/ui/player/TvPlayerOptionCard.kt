package org.videolan.television.ui.player

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt
import org.videolan.television.ui.compose.composable.components.CinemaSwitchGeometry
import org.videolan.television.ui.compose.composable.components.CinemaSwitchView
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.TvEdgeBump

internal class TvPlayerOptionCard(context: Context, private val quick: Boolean) : LinearLayout(context) {
    private val icon = ImageView(context)
    private val title = label(if (quick) 12f else 12.5f, R.color.tv_player_text).apply {
        typeface = Typeface.DEFAULT_BOLD
    }
    private val value = label(10.5f, R.color.tv_player_text_muted).apply { if (!quick) maxWidth = dp(128f) }
    private val arrow = label(15f, R.color.tv_player_text_muted).apply { text = "›" }
    private val toggle = CinemaSwitchView(context)
    private var checked: Boolean? = null
    private var targetScale = 1f
    private var lastState: TvOptionState? = null
    private var lastText: String? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isClickable = true
        clipChildren = false
        clipToPadding = false
        setPaddingRelative(dp(12f), 0, dp(12f), 0)
        outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        background = states(if (quick) 14f else 11f)
        if (Build.VERSION.SDK_INT >= 28) {
            outlineAmbientShadowColor = context.getColor(R.color.tv_player_ivory_rim)
            outlineSpotShadowColor = context.getColor(R.color.tv_player_ivory_rim)
        }
        icon.apply {
            val inset = dp(if (quick) 7f else 5.5f)
            setPadding(inset, inset, inset, inset)
            scaleType = ImageView.ScaleType.FIT_CENTER
            val radius = if (quick) 9f else 7f
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), shape(radius, 0x20FAF4F0))
                addState(intArrayOf(android.R.attr.state_focused), shape(radius, context.getColor(R.color.tv_player_ivory_top)))
                addState(intArrayOf(android.R.attr.state_activated), shape(radius, 0x4CDF7C60))
                addState(intArrayOf(), shape(radius, 0x18FAF4F0))
            }
            imageTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf(android.R.attr.state_focused),
                    intArrayOf(android.R.attr.state_activated), intArrayOf()),
                intArrayOf(context.getColor(R.color.tv_player_text), context.getColor(R.color.tv_player_ink),
                    context.getColor(R.color.tv_player_copper_light), context.getColor(R.color.tv_player_control_ink)),
            )
            isDuplicateParentStateEnabled = true
        }
        val iconSize = dp(if (quick) 28f else 23f)
        addView(icon, LayoutParams(iconSize, iconSize).apply { marginEnd = dp(if (quick) 9f else 10f) })
        val fill = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        if (quick) {
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(title, LayoutParams(fill, wrap))
                addView(value, LayoutParams(fill, wrap).apply { topMargin = dp(3f) })
            }, LayoutParams(0, wrap, 1f))
        } else {
            addView(title, LayoutParams(0, wrap, 1f))
            addView(value, LayoutParams(wrap, wrap).apply { marginStart = dp(8f) })
            addView(arrow, LayoutParams(wrap, wrap).apply { marginStart = dp(7f) })
            addView(toggle, LayoutParams(dp(CinemaSwitchGeometry.TrackWidthDp.toFloat()), dp(CinemaSwitchGeometry.TrackHeightDp.toFloat())))
        }
    }

    fun bind(name: String, iconId: Int) {
        if (title.text != name) {
            title.text = name
            lastState = null
        }
        icon.setImageResource(iconId)
    }

    fun render(state: TvOptionState, text: String?) {
        if (state == lastState && text == lastText) return
        lastState = state
        lastText = text
        isActivated = state.active
        checked = state.checked
        val description = text ?: checked?.let { context.getString(if (it) R.string.tv_options_on else R.string.tv_options_off) }
        contentDescription = listOfNotNull(title.text, description).joinToString(", ")
        if (value.text != text.orEmpty()) value.text = text.orEmpty()
        value.visibility = if (text == null) GONE else VISIBLE
        if (!quick) {
            arrow.visibility = if (state.arrow) VISIBLE else GONE
            toggle.visibility = if (checked == null) GONE else VISIBLE
            checked?.let { toggle.bind(it, animate = hasFocus()) }
        }
        value.setTextColor(context.getColor(if (state.active || state.badge) R.color.tv_player_copper_light else R.color.tv_player_text_muted))
        if (state.badge && value.background == null) {
            value.background = shape(20f, 0x38DF7C60, context.getColor(R.color.tv_player_primary_rim))
            value.setPaddingRelative(dp(7f), dp(2f), dp(7f), dp(2f))
        } else if (!state.badge && value.background != null) {
            value.background = null
            value.setPadding(0, 0, 0, 0)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        checked?.let {
            info.className = "android.widget.Switch"
            info.isCheckable = true
            info.isChecked = it
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val scale = when {
            isPressed -> .95f
            isFocused -> 1.025f
            else -> 1f
        }
        if (targetScale == scale) return
        targetScale = scale
        elevation = if (isFocused) dp(6f).toFloat() else 0f
        animate().scaleX(scale).scaleY(scale).setDuration(if (isPressed) 75 else 130)
            .setInterpolator(PathInterpolator(.2f, .7f, .35f, 1f)).start()
    }

    override fun onDetachedFromWindow() {
        TvEdgeBump.clear(this)
        animate().cancel()
        super.onDetachedFromWindow()
    }

    private fun states(radius: Float) = StateListDrawable().apply {
        val focused = android.R.attr.state_focused
        val active = android.R.attr.state_activated
        addState(intArrayOf(android.R.attr.state_pressed),
            shape(radius, 0x32FAF4F0, context.getColor(R.color.tv_player_copper_end), 2.5f))
        addState(intArrayOf(focused, active),
            shape(radius, 0x55DF7C60, context.getColor(R.color.tv_player_ivory_rim), 2.5f))
        addState(intArrayOf(focused),
            shape(radius, 0x2CFAE4D8, context.getColor(R.color.tv_player_ivory_rim), 2.5f))
        addState(intArrayOf(active),
            shape(radius, 0x38DF7C60, context.getColor(R.color.tv_player_primary_rim)))
        addState(intArrayOf(),
            shape(radius, 0x0FFAF4F0, context.getColor(R.color.tv_player_rim)))
    }

    private fun label(size: Float, color: Int) = TextView(context).apply {
        textSize = size
        setTextColor(context.getColor(color))
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}

internal fun View.dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()

private fun View.shape(radius: Float, fill: Int, strokeColor: Int? = null, stroke: Float = 1f) =
    GradientDrawable().apply {
        cornerRadius = radius * resources.displayMetrics.density
        setColor(fill)
        strokeColor?.let { setStroke(dp(stroke).coerceAtLeast(1), it) }
    }
