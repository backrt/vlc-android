package org.videolan.resources

import android.content.Context
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import org.videolan.tools.getContextWithLocale

/** StateFlow replays the latest version on each start, including after a long stay on the back stack. */
fun AppCompatActivity.observeAppLocale(createdVersion: Long, onChanged: () -> Unit) {
    var displayedVersion = createdVersion
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            AppContextProvider.localeVersions.collect { version ->
                if (version != displayedVersion && !isFinishing && !isDestroyed) {
                    displayedVersion = version
                    onChanged()
                }
            }
        }
    }
}

/** For entry points without their own AppCompat or TV configuration delegate. */
abstract class LocalizedActivity : AppCompatActivity() {
    private val localeVersion = AppContextProvider.localeVersion

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.getContextWithLocale(AppContextProvider.locale))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeAppLocale(localeVersion, ::recreate)
    }
}
