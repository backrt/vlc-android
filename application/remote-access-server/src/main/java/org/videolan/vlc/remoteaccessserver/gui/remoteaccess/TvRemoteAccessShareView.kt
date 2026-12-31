package org.videolan.vlc.remoteaccessserver.gui.remoteaccess

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.InfuseGroupedSectionView
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.view.allViews
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import org.videolan.tools.copy
import org.videolan.vlc.gui.view.clipTvScrollViewport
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
    private val groupedLinks = InfuseGroupedSectionView(activity)
    private var renderedAddresses: List<String>? = null

    val statusButton: TextView = root.findViewById(R.id.tv_remote_access_toggle)
    val connections: RecyclerView = root.findViewById(R.id.tv_remote_access_connections)

    init {
        root.background = InfuseSurfaceDrawables(activity).canvas()
        root.allViews.filterIsInstance<NestedScrollView>().forEach { it.clipTvScrollViewport() }
        val palette = activity.tvPalette
        if (palette.isLight) root.allViews.filterIsInstance<TextView>().forEach {
            it.setTextColor(palette.primary)
        }
        activity.setContentView(root)
        links.addView(groupedLinks, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        back.styleAction()
        root.findViewById<View>(R.id.tv_remote_access_help).styleAction()
        statusButton.styleAction(accent = true)
        listOf(statusButton.parent as View, addressCard, peers).forEach {
            it.styleInfusePanel()
        }
        back.setOnClickListener { activity.finish() }
        root.findViewById<View>(R.id.tv_remote_access_help).setOnClickListener { onHelp() }
    }

    fun showStatus(message: String, started: Boolean, addresses: List<String>) {
        status.text = message
        status.setTextColor(if (started) activity.tvPalette.primary else activity.tvPalette.secondary)
        if (!started && (addressCard.hasFocus() || peers.hasFocus())) {
            (if (statusButton.isEnabled) statusButton else back).requestFocus()
        }
        addressCard.isVisible = started
        peers.isVisible = started
        if (!started || addresses == renderedAddresses) return

        val previousFocus = links.findFocus()?.tag
        renderedAddresses = addresses
        groupedLinks.clearRows()
        if (addresses.isEmpty()) {
            groupedLinks.addRow(TextView(activity).apply {
                setText(R.string.network_connection_needed)
                setTextColor(activity.tvPalette.ink(activity.getColor(VlcR.color.tv_player_text_muted)))
                setPadding(0, px(8), 0, 0)
            })
        }
        for (address in addresses.distinct()) {
            val row = LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                clipToPadding = false
                setPadding(px(8), px(8), px(8), px(8))
                minimumHeight = px(50)
            }
            val qr = TextView(activity).apply {
                text = address
                textSize = 16f
                textDirection = View.TEXT_DIRECTION_LTR
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(px(14), px(6), px(14), px(6))
                val icon = activity.getDrawable(R.drawable.ic_qr_code)?.mutate()
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon, null)
                compoundDrawablePadding = px(12)
                contentDescription = "${activity.getString(R.string.tv_remote_access_qr_title)}, $address"
                styleInfuseControl(normalColor = 0, cornerDp = 14f, scale = InfuseTokens.WIDE_ROW_SCALE)
                isFocusable = true
                setOnClickListener { TvRemoteAccessQrDialog.show(activity.supportFragmentManager, address) }
            }
            val share = iconAction(R.drawable.ic_share, R.string.share) {
                activity.share(activity.getString(R.string.remote_access), address)
            }
            val copy = iconAction(R.drawable.ic_copy, R.string.copy_to_clipboard) {
                activity.copy(activity.getString(R.string.remote_access), address)
                Snackbar.make(root, R.string.url_copied_to_clipboard, Snackbar.LENGTH_LONG)
                    .setTextColor(activity.tvPalette.primary)
                    .apply { view.background = InfuseSurfaceDrawables(activity).groupedPanel() }
                    .show()
            }
            row.addView(qr, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            for (action in listOf(share, copy)) {
                row.addView(action, LinearLayout.LayoutParams(px(44), px(44)).apply { marginStart = px(12) })
            }
            groupedLinks.addRow(row)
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
        styleInfuseControl(if (accent) InfuseTokens.SELECTED_SUBTLE else InfuseTokens.GHOST_SURFACE)
    }

    private fun px(dp: Int) = (activity.resources.displayMetrics.density * dp).roundToInt()
}
