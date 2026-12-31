package org.videolan.vlc.gentv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import org.videolan.television.ui.EXTRA_TV_SECTION
import org.videolan.television.ui.MainActivity
import org.videolan.television.ui.TvRoute

internal const val OPEN_SHORTCUT = "org.videolan.vlc.gentv.OPEN_SHORTCUT"
private const val ACTION_ID = "com.gentv.tv.home.ACTION_ID"

class GenTvActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        forward(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        forward(intent)
    }

    private fun forward(source: Intent) {
        val id = if (source.action == Intent.ACTION_VIEW) {
            try {
                source.getStringExtra(ACTION_ID)
            } catch (_: RuntimeException) {
                null // Malformed extras are treated as a missing shortcut.
            }
        } else null
        val shortcut = GenTvShortcut.entries.singleOrNull { it.actionId == id }
        // Never forward a caller's URI, grants, launch flags, or arbitrary extras.
        startActivity(Intent(this, MainActivity::class.java).apply {
            action = OPEN_SHORTCUT
            putExtra(EXTRA_TV_SECTION, shortcut?.section?.name ?: TvRoute.Home.preferenceKey)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        })
        finish()
    }
}
