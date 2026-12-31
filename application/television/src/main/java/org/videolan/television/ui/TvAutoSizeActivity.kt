package org.videolan.television.ui

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.TvThemePalette
import org.videolan.vlc.gui.tv.infuse.TvThemeHost
import android.app.Application
import android.content.ComponentCallbacks
import android.content.SharedPreferences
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
import org.videolan.resources.AppContextProvider
import org.videolan.resources.observeAppLocale
import org.videolan.tools.applyLocale

private const val TV_DESIGN_WIDTH_DP = 960
private const val TV_DESIGN_HEIGHT_DP = 540

/** Shared by the TV Activity entry points, independently of the media and dialog lifecycle. */
abstract class TvAutoSizeActivity : AppCompatActivity(), CustomAdapt, TvThemeHost {
    private val localeVersion = AppContextProvider.localeVersion
    final override var tvPalette = TvThemePalette.DARK
        private set
    private val themeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == TvThemeManager.KEY || key == null) refreshTheme()
    }

    override fun onStart() {
        super.onStart()
        TvThemeManager.preferences(this).registerOnSharedPreferenceChangeListener(themeListener)
        // Stopped activities keep their saved navigation state until they become visible again.
        refreshTheme()
    }

    override fun onStop() {
        TvThemeManager.preferences(this).unregisterOnSharedPreferenceChangeListener(themeListener)
        super.onStop()
    }

    private fun refreshTheme() {
        val next = TvThemeManager.savedPalette(this)
        if (next === tvPalette || isFinishing || isDestroyed) return
        tvPalette = next
        updateCanvas()
        onTvThemeChanged()
    }

    protected open fun onAppLocaleChanged() = recreate()

    protected open fun onTvThemeChanged() = recreate()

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
        tvPalette = TvThemeManager.savedPalette(this)
        super.onCreate(savedInstanceState)
        observeAppLocale(localeVersion, ::onAppLocaleChanged)
        updateCanvas()
    }

    private fun updateCanvas() {
        window.setBackgroundDrawable(InfuseSurfaceDrawables(this).canvas())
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
            applyLocale(AppContextProvider.effectiveLocale)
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

// Applying two successive overrides can discard the first configuration on Android 9.
internal fun Context.withTvResourceConfiguration(): Context = createConfigurationContext(Configuration().apply {
    applyLocale(AppContextProvider.effectiveLocale)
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
