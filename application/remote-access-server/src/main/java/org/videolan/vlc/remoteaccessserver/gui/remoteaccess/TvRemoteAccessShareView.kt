package org.videolan.vlc.remoteaccessserver.gui.remoteaccess

import org.videolan.vlc.gui.tv.glass.TvAmbientBackdropView
import org.videolan.vlc.gui.tv.glass.TvGlassTone
import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import org.videolan.tools.copy
import org.videolan.vlc.remoteaccessserver.R
import org.videolan.vlc.util.share
import kotlin.math.roundToInt
import org.videolan.vlc.R as VlcR

internal class TvRemoteAccessShareView(
    private val activity: RemoteAccessShareActivity,
    onHelp: () -> Unit,
) {
    private val root = activity.layoutInflater.inflate(R.layout.tv_remote_access_share, null)
    private val back = root.findViewById<View>(R.id.tv_remote_access_back)
    private val status = root.findViewById<TextView>(R.id.tv_remote_access_status)
    private val addressCard = root.findViewById<View>(R.id.tv_remote_access_addresses)
    private val links = root.findViewById<LinearLayout>(R.id.tv_remote_access_links)
    private val peers = root.findViewById<View>(R.id.tv_remote_access_peers)
    private var renderedAddresses: List<String>? = null

    val statusButton: TextView = root.findViewById(R.id.tv_remote_access_toggle)
    val connections: RecyclerView = root.findViewById(R.id.tv_remote_access_connections)

    init {
        root.background = null
        activity.setContentView(root)
        TvAmbientBackdropView.install(activity)
        back.styleAction()
        root.findViewById<View>(R.id.tv_remote_access_help).styleAction()
        statusButton.styleAction(accent = true)
        listOf(statusButton.parent as View, addressCard, peers).forEach {
            it.background = TvFrostedGlass.drawable(it.context, radiusDp = 18f)
        }
        back.setOnClickListener { activity.finish() }
        root.findViewById<View>(R.id.tv_remote_access_help).setOnClickListener { onHelp() }
    }

    fun showStatus(message: String, started: Boolean, addresses: List<String>) {
        status.text = message
        status.setTextColor(activity.getColor(if (started) VlcR.color.tv_player_copper else VlcR.color.tv_player_text_muted))
        if (!started && (addressCard.hasFocus() || peers.hasFocus())) {
            (if (statusButton.isEnabled) statusButton else back).requestFocus()
        }
        addressCard.isVisible = started
        peers.isVisible = started
        if (!started || addresses == renderedAddresses) return

        val previousFocus = links.findFocus()?.tag
        renderedAddresses = addresses
        links.removeAllViews()
        if (addresses.isEmpty()) {
            links.addView(TextView(activity).apply {
                setText(R.string.network_connection_needed)
                setTextColor(activity.getColor(VlcR.color.tv_player_text_muted))
                setPadding(0, px(8), 0, 0)
            })
        }
        for (address in addresses.distinct()) {
            val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            val qr = TextView(activity).apply {
                text = address
                textSize = 16f
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(px(14), px(6), px(14), px(6))
                val icon = activity.getDrawable(R.drawable.ic_qr_code)?.mutate()
                icon?.setTint(activity.getColor(VlcR.color.tv_player_copper))
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon, null)
                compoundDrawablePadding = px(12)
                setTextColor(activity.getColor(VlcR.color.tv_player_text))
                contentDescription = "${activity.getString(R.string.tv_remote_access_qr_title)}, $address"
                styleAction()
                setOnClickListener { TvRemoteAccessQrDialog.show(activity.supportFragmentManager, address) }
            }
            val share = iconAction(R.drawable.ic_share, R.string.share) {
                activity.share(activity.getString(R.string.remote_access), address)
            }
            val copy = iconAction(R.drawable.ic_copy, R.string.copy_to_clipboard) {
                activity.copy(activity.getString(R.string.remote_access), address)
                Snackbar.make(root, R.string.url_copied_to_clipboard, Snackbar.LENGTH_LONG)
                    .setTextColor(activity.getColor(VlcR.color.tv_player_text))
                    .apply { view.background = TvFrostedGlass.drawable(activity, TvGlassLevel.MODAL, 16f) }
                    .show()
            }
            row.addView(qr, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            for (action in listOf(share, copy)) {
                row.addView(action, LinearLayout.LayoutParams(px(44), px(44)).apply { marginStart = px(8) })
            }
            links.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = px(8) })
            listOf(qr, share, copy).forEachIndexed { index, action ->
                action.tag = address to index
            }
        }
        if (previousFocus != null) {
            (links.findViewWithTag<View>(previousFocus) ?: statusButton).requestFocus()
        }
    }

    private fun iconAction(@DrawableRes icon: Int, @StringRes label: Int, click: () -> Unit) = ImageButton(activity).apply {
        contentDescription = activity.getString(label)
        setImageResource(icon)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(px(10), px(10), px(10), px(10))
        styleAction()
        setOnClickListener { click() }
    }

    private fun View.styleAction(accent: Boolean = false) {
        if (id == View.NO_ID) id = View.generateViewId()
        minimumHeight = px(44)
        isFocusable = true
        backgroundTintList = null
        background = TvFrostedGlass.drawable(context, TvGlassLevel.BUTTON, 22f,
            if (accent) TvGlassTone.ACCENT else TvGlassTone.NEUTRAL, focusable = true)
        when (this) {
            is TextView -> {
                setTextColor(TvFrostedGlass.buttonText())
                compoundDrawableTintList = TvFrostedGlass.buttonText(activity.getColor(VlcR.color.tv_player_copper))
            }
            is ImageView -> imageTintList = TvFrostedGlass.buttonText()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
    }

    private fun px(dp: Int) = (activity.resources.displayMetrics.density * dp).roundToInt()
}
