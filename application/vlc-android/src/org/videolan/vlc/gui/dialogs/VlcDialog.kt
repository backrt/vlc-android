// *************************************************************************
//  VlcDialog.java
// **************************************************************************
//  Copyright © 2016 VLC authors and VideoLAN
//  Author: Geoffrey Métais
//
//  This program is free software; you can redistribute it and/or modify
//  it under the terms of the GNU General Public License as published by
//  the Free Software Foundation; either version 2 of the License, or
//  (at your option) any later version.
//
//  This program is distributed in the hope that it will be useful,
//  but WITHOUT ANY WARRANTY; without even the implied warranty of
//  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
//  GNU General Public License for more details.
//
//  You should have received a copy of the GNU General Public License
//  along with this program; if not, write to the Free Software
//  Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
//
//  *************************************************************************

package org.videolan.vlc.gui.dialogs

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDialog
import androidx.databinding.DataBindingUtil
import androidx.databinding.ViewDataBinding
import androidx.fragment.app.DialogFragment
import org.videolan.libvlc.Dialog
import org.videolan.tools.Settings
import org.videolan.vlc.BR
import org.videolan.vlc.R
import org.videolan.vlc.gui.DialogActivity
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.applyTvModalBody
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.styleTvModalControls
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.tvModalTitle
import org.videolan.vlc.gui.view.drawerPx

abstract class VlcDialog<T : Dialog, B : ViewDataBinding> : DialogFragment() {

    lateinit var vlcDialog: T
    protected lateinit var binding: B

    protected abstract val layout: Int

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        binding = DataBindingUtil.inflate(inflater, layout, container, false)
        binding.setVariable(BR.dialog, vlcDialog)
        binding.setVariable(BR.handler, this)
        val content = binding.root
        if (dialog !is TvModalDialog) return content
        binding.executePendingBindings()
        content.styleTvModalControls()
        content.findViewById<TextView>(R.id.text).apply {
            minWidth = 0
            applyTvModalBody()
        }
        val buttons = listOf(R.id.cancel, R.id.action2, R.id.action1, R.id.action).mapNotNull { id ->
            content.findViewById<Button>(id)
        }
        buttons.forEach { (it.parent as ViewGroup).removeView(it) }
        return content.context.tvModalColumn().apply {
            addTvModalSection(content.context.tvModalTitle(vlcDialog.title))
            addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = context.drawerPx(8)
            })
            addTvModalSection(context.tvModalActions(*buttons.toTypedArray()), 12)
            findViewById<Button>(R.id.action)?.applyTvModalButton(TvModalAction.PRIMARY)
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): android.app.Dialog {
        retainInstance = true
        val dialog = if (Settings.showTvUi) TvModalDialog(requireActivity(), 640) else AppCompatDialog(requireActivity(), theme)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        if (::vlcDialog.isInitialized) {
            vlcDialog.context = this
            if (dialog !is TvModalDialog) dialog.setTitle(vlcDialog.title)
        }
        return dialog
    }

    override fun onGetLayoutInflater(savedInstanceState: Bundle?): LayoutInflater {
        val inflater = super.onGetLayoutInflater(savedInstanceState)
        return (dialog as? TvModalDialog)?.contentInflater ?: inflater
    }

    override fun onStart() {
        super.onStart()
        if (dialog is TvModalDialog) dialog?.findViewById<View>(R.id.cancel)?.requestFocus()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::vlcDialog.isInitialized) vlcDialog.dismiss()
        (activity as? DialogActivity)?.finish()
    }

    open fun onCancel(v: View) {
        dismiss()
    }

    override fun dismiss() {
        if (isResumed) super.dismiss()
    }
}
