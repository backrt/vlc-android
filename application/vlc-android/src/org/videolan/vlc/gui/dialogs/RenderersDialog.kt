/*****************************************************************************
 * RenderersDialog.java
 *
 * Copyright © 2017 VLC authors and VideoLAN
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
package org.videolan.vlc.gui.dialogs

import android.app.Dialog
import android.content.res.ColorStateList
import android.content.res.Resources
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import org.videolan.libvlc.RendererItem
import org.videolan.tools.Settings
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.RendererDelegate
import org.videolan.vlc.databinding.DialogRenderersBinding
import org.videolan.vlc.databinding.ItemRendererBinding
import org.videolan.vlc.gui.DiffUtilAdapter
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.gui.applyTvModalRow
import org.videolan.vlc.gui.tvModalRowInk
import org.videolan.vlc.gui.helpers.SelectorViewHolder
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.helpers.UiTools.showPinIfNeeded

class RenderersDialog : DialogFragment() {
    private var renderers = RendererDelegate.renderers.value
    private lateinit var dialogRenderersBinding: DialogRenderersBinding
    private val adapter = RendererAdapter()
    private val clickHandler = RendererClickhandler()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { if (requireActivity().showPinIfNeeded()) dismiss() }
        RendererDelegate.renderers.observe(this) {
            if (it !== null) {
                renderers = it
                adapter.update(it)
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        if (Settings.showTvUi) return TvModalDialog(requireActivity(), 560)
        return Dialog(requireActivity()).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
    }

    override fun onGetLayoutInflater(savedInstanceState: Bundle?): LayoutInflater {
        val inflater = super.onGetLayoutInflater(savedInstanceState)
        return (dialog as? TvModalDialog)?.contentInflater ?: inflater
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        dialogRenderersBinding = DialogRenderersBinding.inflate(inflater, container, false)
        return dialogRenderersBinding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialogRenderersBinding.holder = clickHandler
        dialogRenderersBinding.renderersList.layoutManager = LinearLayoutManager(view.context)
        dialogRenderersBinding.renderersList.adapter = adapter
        dialogRenderersBinding.renderersDisconnect.visibility = if (PlaybackService.hasRenderer()) View.VISIBLE else View.GONE
        if (Settings.showTvUi) {
            dialogRenderersBinding.root.background = null
            dialogRenderersBinding.renderersList.applyTvModalGroup()
            dialogRenderersBinding.renderersDisconnect.applyTvModalAction()
        }
        adapter.update(renderers)
    }

    private inner class RendererAdapter : DiffUtilAdapter<RendererItem, SelectorViewHolder<ItemRendererBinding>>() {

        val orangeColor by lazy {
            val typedValue = TypedValue()
            val theme: Resources.Theme = context!!.theme
            theme.resolveAttribute(R.attr.colorPrimary, typedValue, true)
            typedValue.data

        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SelectorViewHolder<ItemRendererBinding> {
            val binding = ItemRendererBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            binding.clicHandler = clickHandler
            if (Settings.showTvUi) {
                binding.root.applyTvModalRow()
                binding.rendererName.isDuplicateParentStateEnabled = true
                binding.rendererIcon.isDuplicateParentStateEnabled = true
            }
            return SelectorViewHolder(binding)
        }

        override fun onBindViewHolder(holder: SelectorViewHolder<ItemRendererBinding>, position: Int) {
            holder.binding.renderer = renderers[position]
            holder.binding.rendererIcon.setImageDrawable(ContextCompat.getDrawable(holder.binding.rendererIcon.context, if (renderers[position].type == "chromecast")  R.drawable.ic_dialog_renderer else R.drawable.ic_dialog_unknown))
            if (Settings.showTvUi) {
                holder.itemView.isSelected = renderers[position] == PlaybackService.renderer.value
                holder.binding.rendererName.setTextColor(holder.itemView.context.tvModalRowInk())
                holder.binding.rendererIcon.imageTintList = holder.itemView.context.tvModalRowInk()
            } else if (renderers[position] == PlaybackService.renderer.value) {
                holder.binding.rendererName.setTextColor(orangeColor)
                ImageViewCompat.setImageTintList(holder.binding.rendererIcon, ColorStateList.valueOf(orangeColor))
            } else ImageViewCompat.setImageTintList(holder.binding.rendererIcon, null)
        }

        override fun getItemCount() = dataset.size

        override fun onUpdateFinished() {}
    }

    inner class RendererClickhandler {
        fun connect(item: RendererItem?) {
            PlaybackService.renderer.value = item
            dismissAllowingStateLoss()
            item?.run {
                activity?.window?.findViewById<View>(R.id.audio_player_container)?.let {
                    UiTools.snacker(requireActivity(), getString(R.string.casting_connected_renderer, displayName))
                }
            }
        }
    }
}
