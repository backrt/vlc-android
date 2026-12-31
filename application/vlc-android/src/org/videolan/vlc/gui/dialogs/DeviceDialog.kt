package org.videolan.vlc.gui.dialogs

import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.StartActivity
import org.videolan.vlc.databinding.DialogExtDeviceBinding
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.applyTvModalBody
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.helpers.MedialibraryUtils
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.tvModalScroll
import org.videolan.vlc.gui.tvModalTitle
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.resources.EXTRA_PATH
import org.videolan.tools.Settings

private const val SCAN_DEVICE = "scan_device"

class DeviceDialog : DialogFragment() {
    private val path get() = requireNotNull(requireArguments().getString(EXTRA_PATH))
    private val scan get() = requireArguments().getBoolean(SCAN_DEVICE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Settings.showTvUi) setStyle(STYLE_NO_FRAME, 0)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        if (Settings.showTvUi) TvModalDialog(requireActivity(), 630) else super.onCreateDialog(savedInstanceState)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        (dialog as? TvModalDialog)?.let { return createTvPrompt(it.contentInflater) }
        dialog?.setTitle(getString(R.string.device_dialog_title))
        val binding = DialogExtDeviceBinding.inflate(inflater, container, false)
        binding.handler = clickHandler
        if (scan) binding.extDeviceScan.visibility = View.VISIBLE
        return binding.root
    }

    private fun createTvPrompt(inflater: LayoutInflater): View {
        val context = inflater.context
        val ignore = context.tvModalButton(R.string.tv_device_ignore, clickHandler::cancel)
        val browse = context.tvModalButton(R.string.browse_folder, clickHandler::browse)
        val scanButton = context.tvModalButton(R.string.medialibrary_scan, clickHandler::scan).apply {
            visibility = if (scan) View.VISIBLE else View.GONE
        }
        return context.tvModalColumn().apply {
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_storage)
                imageTintList = ColorStateList.valueOf(context.tvPalette.ink(context.getColor(R.color.tv_player_copper)))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(context.drawerPx(48), context.drawerPx(48)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
            addTvModalSection(context.tvModalTitle(getString(R.string.device_dialog_title)), 8)
            addTvModalSection(TextView(context).apply {
                setText(R.string.device_dialog_message)
                applyTvModalBody()
            }, 8)
            addTvModalSection(context.tvModalActions(ignore, scanButton, browse), 20)
            browse.applyTvModalButton(TvModalAction.PRIMARY)
        }.tvModalScroll().also { browse.requestFocus() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        lifecycleScope.launch {
            delay(30_000L)
            dismissAllowingStateLoss()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        activity?.finish()
    }


    fun setDevice(path: String, scan: Boolean) {
        arguments = bundleOf(EXTRA_PATH to path, SCAN_DEVICE to scan)
    }

    private val clickHandler = object : ExtDeviceHandler {
        override fun browse(v: View) {
            context?.applicationContext?.let {
                it.startActivity(Intent(it, StartActivity::class.java).putExtra(EXTRA_PATH, path).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            dismiss()
        }

        override fun scan(v: View) {
            context?.let {
                MedialibraryUtils.addDevice(path, it.applicationContext)
                it.startActivity(Intent(it, StartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            dismiss()
        }

        override fun cancel(v: View) {
            dismiss()
        }

    }
}

interface ExtDeviceHandler {
    fun browse(v: View)
    fun scan(v: View)
    fun cancel(v: View)
}
