/*
 * ************************************************************************
 *  ConnnectionAdapter.kt
 * *************************************************************************
 * Copyright © 2025 VLC authors and VideoLAN
 * Author: Nicolas POMEPUY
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
 * **************************************************************************
 *
 *
 */

package org.videolan.vlc.remoteaccessserver.gui.remoteaccess.adapters

import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.os.Build
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.updatePaddingRelative
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.remoteaccessserver.RemoteAccessServer
import org.videolan.vlc.remoteaccessserver.databinding.RemoteAccessConnectionItemBinding
import org.videolan.vlc.R as VlcR

class ConnnectionAdapter(
    private val layoutInflater: LayoutInflater,
    var connections: List<RemoteAccessServer.RemoteAccessConnection>,
    private val tv: Boolean,
) : RecyclerView.Adapter<ConnnectionAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = RemoteAccessConnectionItemBinding.inflate(layoutInflater, parent, false)
        if (tv) {
            val context = parent.context
            binding.root.background = TvFrostedGlass.drawable(context, focusable = true)
            binding.root.isFocusable = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) binding.root.defaultFocusHighlightEnabled = false
            binding.root.updatePaddingRelative(start = (16 * context.resources.displayMetrics.density).toInt())
            binding.connectionTitle.setTextColor(context.getColor(VlcR.color.tv_player_text_muted))
        }
        return ViewHolder(binding)
    }

    override fun getItemCount() = connections.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val serverConnection = connections[position]
        holder.binding.connectionTitle.text = serverConnection.ip
    }

    class ViewHolder(val binding: RemoteAccessConnectionItemBinding) : RecyclerView.ViewHolder(binding.root)


}
