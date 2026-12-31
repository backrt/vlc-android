/**
 * **************************************************************************
 * LicenseDialog.kt
 * ****************************************************************************
 * Copyright © 2015 VLC authors and VideoLAN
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
 * ***************************************************************************
 */
package org.videolan.vlc.gui.dialogs

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
import org.videolan.resources.util.parcelable
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.databinding.DialogLicenseBinding
import org.videolan.vlc.gui.LibraryWithLicense
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.applyTvModalBody
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.tvModalScroll
import org.videolan.vlc.gui.tvModalTitle
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.util.openLinkIfPossible

const val LICENSE_ITEM = "LICENSE_ITEM"

/**
 * Dialog showing a license text
 */
class LicenseDialog : VLCBottomSheetDialogFragment() {
    override val tvModalWidth = 740
    private lateinit var tvLicenseText: View

    private lateinit var licenseItem: LibraryWithLicense
    private lateinit var binding: DialogLicenseBinding

    companion object {

        fun newInstance(libraryWithLicense: LibraryWithLicense): LicenseDialog {
            return LicenseDialog().apply {
                arguments = bundleOf(LICENSE_ITEM to libraryWithLicense)
            }
        }
    }

    override fun getDefaultState(): Int {
        return STATE_EXPANDED
    }

    override fun needToManageOrientation(): Boolean {
        return false
    }

    override fun initialFocusedView(): View = if (useTvModal) tvLicenseText else binding.title

    override fun onCreate(savedInstanceState: Bundle?) {
        licenseItem = arguments?.parcelable(LICENSE_ITEM) ?: return
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        if (useTvModal) return createTvLicense(inflater)
        binding = DialogLicenseBinding.inflate(layoutInflater, container, false)
        binding.library = licenseItem
        binding.licenseButton.setOnClickListener {
            if (licenseItem.licenseLink.isNotEmpty()) requireActivity().openLinkIfPossible(licenseItem.licenseLink)
        }
        return binding.root
    }
    private fun createTvLicense(inflater: LayoutInflater): View {
        val context = inflater.context
        val close = context.tvModalButton(R.string.close) { dismiss() }
        val actions = if (licenseItem.licenseLink.isBlank()) context.tvModalActions(close) else {
            val link = context.tvModalButton(R.string.learn_more) {
                requireActivity().openLinkIfPossible(licenseItem.licenseLink)
            }
            context.tvModalActions(close, link)
        }
        val text = context.tvModalColumn().apply {
            addTvModalSection(context.tvModalTitle(licenseItem.title))
            addTvModalSection(context.tvModalTitle(licenseItem.licenseTitle), 8)
            addTvModalSection(TextView(context).apply {
                text = licenseItem.copyright
                applyTvModalBody()
            }, 6)
            addTvModalSection(TextView(context).apply {
                text = licenseItem.licenseDescription
                applyTvModalBody()
                setTextColor(context.tvPalette.primary)
                setLineSpacing(context.resources.displayMetrics.density * 4, 1f)
            }, 12)
        }
        tvLicenseText = text.tvModalScroll().apply {
            isFocusable = true
            styleInfuseControl(normalColor = InfuseTokens.GHOST_SURFACE, cornerDp = 16f, scale = 1f)
            val ink = InfuseSurfaceDrawables.controlText(context, InfuseTokens.TEXT_PRIMARY)
            text.isDuplicateParentStateEnabled = true
            for (index in 0 until text.childCount) {
                (text.getChildAt(index) as? TextView)?.apply {
                    isDuplicateParentStateEnabled = true
                    setTextColor(ink)
                }
            }
            val inset = context.drawerPx(10)
            setPadding(inset, inset, inset, inset)
        }
        return context.tvModalColumn().apply {
            addView(tvLicenseText, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addTvModalSection(actions, 12)
        }
    }

}





