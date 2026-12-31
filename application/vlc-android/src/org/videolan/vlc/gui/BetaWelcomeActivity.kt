package org.videolan.vlc.gui

import android.os.Bundle
import org.videolan.resources.LocalizedActivity
import androidx.databinding.DataBindingUtil
import org.videolan.vlc.R
import org.videolan.vlc.databinding.ActivityBetaWelcomeBinding

class BetaWelcomeActivity : LocalizedActivity() {

    private lateinit var binding: ActivityBetaWelcomeBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = DataBindingUtil.setContentView(this, R.layout.activity_beta_welcome)
        binding.betaOkButton.setOnClickListener {
            finish()
        }
    }
}
