package org.videolan.vlc.remoteaccessserver.gui.remoteaccess

import android.app.Dialog
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.remoteaccessserver.R
import org.videolan.vlc.util.UrlUtils

internal class TvRemoteAccessQrDialog : DialogFragment() {
    private var qrJob: Job? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val activity = requireActivity()
        val address = requireNotNull(requireArguments().getString(ADDRESS))
        val dialog = TvModalDialog(activity, 460)
        val scroll = NestedScrollView(dialog.contentInflater.context).apply { isFocusable = false }
        val content = dialog.contentInflater.inflate(R.layout.tv_remote_access_qr, scroll, false)
        content.findViewById<TextView>(R.id.tv_remote_access_qr_address).text = address
        content.findViewById<TextView>(R.id.tv_remote_access_qr_close).apply {
            applyTvModalAction()
            setOnClickListener { dismiss() }
        }

        scroll.addView(content)
        dialog.setContentView(scroll)
        return dialog
    }

    override fun onStart() {
        super.onStart()
        val current = requireDialog()
        current.findViewById<View>(R.id.tv_remote_access_qr_close).requestFocus()
        val image = current.findViewById<ImageView>(R.id.tv_remote_access_qr_image)
        val address = requireNotNull(requireArguments().getString(ADDRESS))
        qrJob = lifecycleScope.launch {
            var bitmap: Bitmap? = null
            try {
                // Keep ownership across the cancellable return to Main.
                withContext(Dispatchers.Default) { bitmap = UrlUtils.generateQRCode(address) }
                if (dialog === current && current.isShowing && image.isAttachedToWindow) {
                    image.setImageBitmap(bitmap)
                    bitmap = null
                }
            } finally {
                bitmap?.recycle()
            }
        }
    }

    override fun onStop() {
        qrJob?.cancel()
        qrJob = null
        super.onStop()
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
