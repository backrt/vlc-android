/*****************************************************************************
 * DebugLogActivity.java
 *
 * Copyright © 2013-2015 VLC authors and VideoLAN
 * Copyright © 2013 Edward Wang
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 */
package org.videolan.vlc.gui

import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import org.videolan.resources.LocalizedActivity
import androidx.core.content.getSystemService
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.databinding.DataBindingUtil
import androidx.fragment.app.FragmentActivity
import com.google.android.material.snackbar.Snackbar
import org.videolan.libvlc.util.AndroidUtil
import org.videolan.resources.AndroidDevices
import org.videolan.tools.Settings
import org.videolan.vlc.DebugLogService
import org.videolan.vlc.R
import org.videolan.vlc.databinding.DebugLogBinding
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.util.Permissions
import org.videolan.vlc.util.share
import java.io.File

class DebugLogActivity : LocalizedActivity(), DebugLogService.Client.Callback {
    private lateinit var client: DebugLogService.Client
    private var logList: MutableList<String> = ArrayList()
    private lateinit var logAdapter: ArrayAdapter<String>
    private lateinit var binding: DebugLogBinding


    private val clearClickListener = View.OnClickListener {
        if (::client.isInitialized) client.clear()
        logList.clear()
        if (::logAdapter.isInitialized) logAdapter.notifyDataSetChanged()
        setOptionsButtonsEnabled(false)
    }

    private val saveClickListener = View.OnClickListener {
        if (AndroidUtil.isOOrLater && !Permissions.canWriteStorage())
            Permissions.askWriteStoragePermission(this@DebugLogActivity, false, Runnable { client.save() })
        else
            client.save()
    }

    private val copyClickListener = View.OnClickListener {
        val buffer = StringBuffer()
        for (line in logList)
            buffer.append(line).append("\n")

        val clipboard = applicationContext.getSystemService<ClipboardManager>()!!
        clipboard.setPrimaryClip(ClipData.newPlainText(null, buffer))

        UiTools.snacker(this, R.string.copied_to_clipboard)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Settings.showTvUi) setTheme(R.style.Theme_CineVault_Tv)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById<View>(android.R.id.content)) { v, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout()
            )
            v.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = bars.bottom,
            )
            WindowInsetsCompat.CONSUMED
        }
        if (Settings.showTvUi) {
            binding = DebugLogBinding.inflate(tvUiInflater())
            setupTvLog()
        } else binding = DataBindingUtil.setContentView(this, R.layout.debug_log)

        client = DebugLogService.Client(this, this)

        setOptionsButtonsEnabled(false)

        binding.startLog.setOnClickListener {
            if (client.isStarted())
                client.stop()
            else
                client.start()
        }
        binding.clearLog.setOnClickListener(clearClickListener)
        binding.saveToFile.setOnClickListener(saveClickListener)

        binding.copyToClipboard.setOnClickListener(copyClickListener)
        Log.d(TAG, "Entering DebugLogActivity")
    }

    private fun setupTvLog() {
        val root = binding.root as LinearLayout
        val context = root.context
        val actions = arrayOf(binding.startLog, binding.copyToClipboard, binding.clearLog, binding.saveToFile)
        actions.forEach { (it.parent as ViewGroup).removeView(it) }
        root.removeAllViews()
        root.background = null
        root.addTvModalSection(context.tvModalActions(*actions).apply {
            val pad = context.drawerPx(8)
            setPadding(pad, pad, pad, pad)
        })
        binding.startLog.applyTvModalButton(TvModalAction.PRIMARY)
        actions.forEach { button ->
            button.styleInfuseControl(textColor = if (button === binding.clearLog) 0xFFFFB4BC.toInt() else InfuseTokens.TEXT_PRIMARY)
        }
        binding.logList.apply {
            styleInfusePanel()
            setSelector(ColorDrawable(Color.TRANSPARENT))
            divider = ColorDrawable(context.tvPalette.divider)
            dividerHeight = 1
            val pad = context.drawerPx(22)
            setPadding(pad, pad, pad, pad)
        }
        root.addView(binding.logList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = context.drawerPx(12)
        })
        setTvDocumentContent(R.string.debug_logs, root, binding.startLog, infuse = true)
    }

    override fun onDestroy() {
        client.release()
        super.onDestroy()
    }

    private fun setOptionsButtonsEnabled(enabled: Boolean) {
        binding.clearLog.isEnabled = enabled
        binding.copyToClipboard.isEnabled = enabled
        binding.saveToFile.isEnabled = enabled
    }

    override fun onStarted(logList: List<String>) {
        binding.startLog.text = getString(R.string.stop_logging)
        if (logList.isNotEmpty())
            setOptionsButtonsEnabled(true)
        this.logList = ArrayList(logList)
        logAdapter = if (Settings.showTvUi) TvLogAdapter(this.logList)
            else ArrayAdapter(this, R.layout.debug_log_item, this.logList)
        binding.logList.adapter = logAdapter
        binding.logList.transcriptMode = ListView.TRANSCRIPT_MODE_NORMAL
        if (this.logList.size > 0)
            binding.logList.setSelection(this.logList.size - 1)
    }

    private inner class TvLogAdapter(lines: List<String>) :
        ArrayAdapter<String>(binding.root.context, R.layout.debug_log_item, lines) {

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as? TextView ?: TextView(context).apply {
                typeface = Typeface.MONOSPACE
                textSize = 14f
                setTextColor(ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
                    intArrayOf(context.tvPalette.focusOuter, context.tvPalette.primary),
                ))
                val pad = context.drawerPx(6)
                setPaddingRelative(pad, pad, pad, pad)
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_selected), InfuseSurfaceDrawables(context).focusBar())
                    addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
                }
            }
            row.text = getItem(position)
            return row
        }
    }

    override fun onStopped() {
        binding.startLog.text = getString(R.string.start_logging)
    }

    override fun onLog(msg: String) {
        logList.add(msg)
        if (::logAdapter.isInitialized) logAdapter.notifyDataSetChanged()
        setOptionsButtonsEnabled(true)
    }

    override fun onSaved(success: Boolean, path: String) {
        if (success) {
            if (AndroidDevices.isAndroidTv)
            Snackbar.make(binding.logList, String.format(
                    getString(R.string.dump_logcat_success),
                    path), Snackbar.LENGTH_LONG).show()
            else UiTools.snackerConfirm(this, String.format(getString(R.string.dump_logcat_success), path), false, R.string.share) {
                share(File(path))
            }
        } else {
            UiTools.snacker(this, R.string.dump_logcat_failure)
        }
    }

    companion object {
        const val TAG = "VLC/DebugLogActivity"
    }
}
