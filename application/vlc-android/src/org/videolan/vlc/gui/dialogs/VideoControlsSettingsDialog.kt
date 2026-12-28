package org.videolan.vlc.gui.dialogs

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import com.google.android.material.bottomsheet.BottomSheetBehavior
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
import kotlinx.coroutines.launch
import org.videolan.vlc.R
import org.videolan.vlc.databinding.DialogVideoControlsSettingsBinding
import org.videolan.vlc.gui.helpers.UiTools.showPinIfNeeded
import org.videolan.vlc.gui.preferences.PreferencesVideoControls
import org.videolan.vlc.gui.view.TvPlayerDrawer

class VideoControlsSettingsDialog : VLCBottomSheetDialogFragment() {

    override fun getDefaultState(): Int = STATE_EXPANDED

    override fun needToManageOrientation(): Boolean = true

    private lateinit var preferenceHost: View
    override val cinemaTvDialog = true
    override val floatingTvPanel = true

    override fun initialFocusedView() = preferenceHost.findViewById<View>(R.id.recycler_view) ?: preferenceHost
    override fun allowRemote() = useCinemaTvDialog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { if (requireActivity().showPinIfNeeded()) dismiss() }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        if (useCinemaTvDialog) {
            val drawer = TvPlayerDrawer(
                inflater.context, getString(R.string.controls_setting), widthDp = 384, marginDp = 48,
                onDismiss = ::dismiss,
            )
            val frame = FragmentContainerView(inflater.context).apply { id = R.id.fragment_container_view }
            preferenceHost = frame
            drawer.body.addView(frame, LinearLayout.LayoutParams(-1, -1))
            return drawer
        }
        val binding = DialogVideoControlsSettingsBinding.inflate(layoutInflater, container, false)
        preferenceHost = binding.fragmentContainerView
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (useCinemaTvDialog && childFragmentManager.findFragmentById(R.id.fragment_container_view) == null) {
            childFragmentManager.commitNow {
                add(R.id.fragment_container_view, PreferencesVideoControls.newTvDrawerInstance())
            }
        }
        BottomSheetBehavior.from(view.parent as View).skipCollapsed = true
    }
}
