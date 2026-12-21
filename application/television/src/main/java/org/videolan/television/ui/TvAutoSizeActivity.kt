package org.videolan.television.ui

import android.app.Application
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Point
import android.os.Bundle
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import me.jessyan.autosize.AutoSize
import me.jessyan.autosize.AutoSizeConfig
import me.jessyan.autosize.internal.CustomAdapt

private const val TV_DESIGN_WIDTH_DP = 960
private const val TV_DESIGN_HEIGHT_DP = 540

/** Shared by the TV Activity entry points, independently of the media and dialog lifecycle. */
abstract class TvAutoSizeActivity : AppCompatActivity(), CustomAdapt {
    private val displayPixels = Point()
    private var sizingReady = false
    private var converting = false
    private var adaptedResources: Resources? = null
    private var adaptedDensity = 0f
    private var adaptedWidth = 0
    private var adaptedHeight = 0

    final override fun isBaseOnWidth() = true
    final override fun getSizeInDp() = TV_DESIGN_WIDTH_DP.toFloat()

    override fun attachBaseContext(newBase: Context?) {
        super.attachBaseContext(newBase?.withTvResourceConfiguration())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (!AutoSize.checkInit()) {
            AutoSize.checkAndInit(TvAutoSizeApplication(application))
            AutoSizeConfig.getInstance().apply {
                setLog(false)
                setCustomFragment(false)
                setExcludeFontScale(true)
                setBaseOnWidth(true)
                setUseDeviceSize(true)
                setDesignWidthInDp(TV_DESIGN_WIDTH_DP)
                setDesignHeightInDp(TV_DESIGN_HEIGHT_DP)
                unitsManager.setSupportScreenSizeDP(true)
            }
        }
        updateDisplaySize()
        super.onCreate(savedInstanceState)
    }

    override fun getResources(): Resources {
        val current = super.getResources()
        if (!sizingReady || converting || Looper.myLooper() != Looper.getMainLooper()) return current
        if (current === adaptedResources && current.displayMetrics.density == adaptedDensity &&
            current.displayMetrics.scaledDensity == adaptedDensity &&
            current.configuration.screenWidthDp == adaptedWidth && current.configuration.screenHeightDp == adaptedHeight
        ) return current

        converting = true
        try {
            AutoSizeConfig.getInstance().setScreenWidth(displayPixels.x).setScreenHeight(displayPixels.y)
            AutoSize.autoConvertDensityOfCustomAdapt(this, this)
            adaptedResources = current
            adaptedDensity = current.displayMetrics.density
            adaptedWidth = current.configuration.screenWidthDp
            adaptedHeight = current.configuration.screenHeightDp
        } finally {
            converting = false
        }
        return current
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        updateDisplaySize()
        if (!sizingReady) {
            super.onConfigurationChanged(newConfig)
            return
        }
        val adapted = Configuration(newConfig).apply {
            densityDpi = resources.displayMetrics.densityDpi
            screenWidthDp = adaptedWidth
            screenHeightDp = adaptedHeight
            fontScale = 1f
        }
        super.onConfigurationChanged(adapted)
    }

    @Suppress("DEPRECATION")
    private fun updateDisplaySize() {
        windowManager.defaultDisplay.getRealSize(displayPixels)
        adaptedResources = null
        // InitProvider is removed. Only this private Application may be passed to the library.
        sizingReady = AutoSizeConfig.getInstance().application is TvAutoSizeApplication &&
            displayPixels.x > 0 && displayPixels.y > 0
        if (sizingReady) getResources()
    }
}

private fun Context.withTvResourceConfiguration(): Context = createConfigurationContext(Configuration().apply {
    screenWidthDp = TV_DESIGN_WIDTH_DP
    screenHeightDp = TV_DESIGN_HEIGHT_DP
    fontScale = 1f
})

/** Upstream writes both Activity and Application metrics; give its Application slot isolated resources. */
private class TvAutoSizeApplication(private val processApplication: Application) : Application() {
    init {
        attachBaseContext(processApplication.withTvResourceConfiguration())
    }

    override fun getSystemService(name: String): Any? =
        if (name == Context.WINDOW_SERVICE) processApplication.getSystemService(name) else super.getSystemService(name)

    override fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) = Unit
    override fun registerComponentCallbacks(callback: ComponentCallbacks) = Unit
}
