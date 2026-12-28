package org.videolan.vlc.remoteaccessserver.gui.remoteaccess

import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.app.Dialog
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.remoteaccessserver.R
import org.videolan.vlc.util.UrlUtils

internal class TvRemoteAccessQrDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val activity = requireActivity()
        val address = requireNotNull(requireArguments().getString(ADDRESS))
        val content = activity.layoutInflater.inflate(R.layout.tv_remote_access_qr, null)
        content.findViewById<TextView>(R.id.tv_remote_access_qr_address).text = address
        content.findViewById<ImageView>(R.id.tv_remote_access_qr_image)
            .setImageBitmap(UrlUtils.generateQRCode(address))
        content.background = null
        content.findViewById<TextView>(R.id.tv_remote_access_qr_close).apply {
            background = TvFrostedGlass.drawable(context, TvGlassLevel.BUTTON, focusable = true)
            setTextColor(TvFrostedGlass.buttonText())
            setOnClickListener { dismiss() }
        }

        return TvModalDialog(activity, 460).apply {
            useFrostedGlass()
            setContentView(content)
        }
    }

    override fun onStart() {
        super.onStart()
        requireDialog().apply {
            findViewById<View>(R.id.tv_remote_access_qr_close).requestFocus()
        }
    }

    companion object {
        private const val TAG = "remote_access_qr"
        private const val ADDRESS = "address"

        fun show(fragments: FragmentManager, address: String) {
            if (fragments.isStateSaved || fragments.findFragmentByTag(TAG) != null) return
            TvRemoteAccessQrDialog().apply { arguments = bundleOf(ADDRESS to address) }
                .showNow(fragments, TAG)
        }
    }
}
