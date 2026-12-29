package org.videolan.television.ui

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.doOnLayout
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.television.R as TvR
import org.videolan.television.ui.nativeview.CinemaNativeRow
import org.videolan.television.ui.nativeview.CinemaNativeRowsView
import org.videolan.television.ui.nativeview.CinemaStyle
import org.videolan.television.ui.nativeview.CinemaToolDialog
import org.videolan.television.ui.nativeview.CinemaToolPage
import org.videolan.television.ui.nativeview.CinemaVerticalSelection
import org.videolan.television.ui.nativeview.cinemaText
import org.videolan.television.ui.nativeview.dp
import org.videolan.television.ui.nativeview.routeToolDirections
import org.videolan.television.ui.nativeview.useCinemaFocus
import org.videolan.television.update.AppUpdateActivity
import org.videolan.vlc.BuildConfig
import org.videolan.vlc.R
import org.videolan.vlc.gui.AuthorsActivity
import org.videolan.vlc.gui.DebugLogActivity
import org.videolan.vlc.gui.LibrariesActivity
import org.videolan.vlc.gui.LibraryWithLicense
import org.videolan.vlc.gui.dialogs.LicenseDialog
import org.videolan.vlc.gui.helpers.FeedbackUtil
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.util.WhatsNewManager
import org.videolan.vlc.util.openLinkIfPossible

class AboutActivity : TvAutoSizeActivity() {
    private val selection = CinemaVerticalSelection()
    private var licenseLoad: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selection.memory.key = savedInstanceState?.getString(STATE_ROW)
        val page = CinemaToolPage(this, getText(TvR.string.tv_brand_about_title))
        val rows = CinemaNativeRowsView(this, infuse = true, grouped = true).apply {
            onTop = page.back::requestFocus
            fallback = page.back::requestFocus
            onClick = { key -> open(AboutEntry.valueOf(key)) }
        }
        page.addView(brandCard(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
        page.addView(rows, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        page.back.routeToolDirections { it == TvEdgeDirection.Down && selection.enter() }
        rows.doOnLayout {
            val inset = dp(8)
            val width = (it.width - inset * 2).coerceAtLeast(1)
            rows.configure(1, width, 0, 0, inset, inset)
            rows.sizeCells(width, dp(48), focusableBounds = true)
            rows.update(AboutEntry.entries.map { entry ->
                CinemaNativeRow(entry.name, getString(entry.label), icon = entry.icon)
            }, selection)
        }
        setContentView(page)
        page.back.requestFocus()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_ROW, selection.memory.key)
        super.onSaveInstanceState(outState)
    }

    private fun brandCard() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = InfuseSurfaceDrawables(context).groupedPanel()
        val inset = dp(18)
        setPaddingRelative(inset, inset, inset, inset)
        addView(ImageView(context).apply { setImageResource(R.drawable.cinevault_mark) }, LinearLayout.LayoutParams(dp(64), dp(64)))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(context.cinemaText(getText(R.string.app_name), 24f))
            addView(context.cinemaText("${BuildConfig.VLC_VERSION_NAME} · ${getString(R.string.build_time)}", 14f, InfuseTokens.TEXT_SECONDARY))
            addView(context.cinemaText(getText(R.string.about_vlc_text), 14f), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = dp(6)
            })
            addView(context.cinemaText(getText(R.string.about_copyright), 12f, CinemaStyle.Muted))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = inset })
    }

    private fun open(entry: AboutEntry) {
        when (entry) {
            AboutEntry.Version -> showVersion()
            AboutEntry.Update -> startActivity(Intent(this, AppUpdateActivity::class.java))
            AboutEntry.License -> showLicense()
            AboutEntry.Authors -> startActivity(Intent(this, AuthorsActivity::class.java))
            AboutEntry.Libraries -> startActivity(Intent(this, LibrariesActivity::class.java))
            AboutEntry.Feedback -> FeedbackUtil.openCommunityIssues(this)
            AboutEntry.Logs -> startActivity(Intent(this, DebugLogActivity::class.java))
            AboutEntry.Source -> openLinkIfPossible("https://code.videolan.org/videolan/vlc-android")
            AboutEntry.Project -> openLinkIfPossible("https://www.videolan.org/vlc/")
        }
    }

    private fun showVersion() {
        val body = listOf(
            "${BuildConfig.VLC_VERSION_NAME} · ${getString(R.string.build_time)}",
            getString(R.string.changelog).replace("*", "•")
                .replace(Regex("(?i)\\b(?:lib)?vlc\\b"), getString(TvR.string.tv_brand_engine)),
            "${getString(R.string.revision)} · ${getString(R.string.build_revision)}",
            "${getString(TvR.string.tv_brand_engine_build)} · ${getString(R.string.build_vlc_revision)}",
            "${getString(TvR.string.tv_brand_engine)} ${BuildConfig.LIBVLC_VERSION} · ${getString(R.string.build_libvlc_revision)}",
            "${getString(R.string.is_compiled_by)} ${getString(R.string.build_host)}",
        ).joinToString("\n\n")
        val dialog = CinemaToolDialog(this, getText(TvR.string.tv_about_version), widthDp = 600)
        val document = ScrollView(dialog.context).apply {
            useCinemaFocus()
            val surfaces = InfuseSurfaceDrawables(context)
            background = surfaces.groupedPanel(14f)
            if (android.os.Build.VERSION.SDK_INT >= 23) foreground = surfaces.cardFocusOutline(14f, 1.75f)
            val inset = dp(12)
            setPaddingRelative(inset, inset, inset, inset)
            addView(context.cinemaText(body))
        }
        dialog.add(document, 12, height = dp(210))
        dialog.actions(confirm = getText(R.string.more), cancel = getText(R.string.close)) {
            dialog.dismiss()
            WhatsNewManager.show(this)
        }
        dialog.show(document)
    }

    private fun showLicense() {
        if (licenseLoad?.isActive == true || supportFragmentManager.findFragmentByTag(LICENSE_TAG) != null) return
        licenseLoad = lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                resources.openRawResource(R.raw.vlc_license).bufferedReader().use { it.readText() }
            }
            if (!supportFragmentManager.isStateSaved) {
                LicenseDialog.newInstance(LibraryWithLicense(
                    getString(R.string.app_name), getString(R.string.about_copyright),
                    getString(R.string.about_license), text, "https://www.gnu.org/licenses/old-licenses/gpl-2.0.txt",
                )).show(supportFragmentManager, LICENSE_TAG)
            }
        }
    }

    private companion object {
        const val STATE_ROW = "about_row"
        const val LICENSE_TAG = "about_license"
    }
}

internal enum class AboutEntry(val label: Int, val icon: Int) {
    Version(TvR.string.tv_about_version, R.drawable.ic_information),
    Update(TvR.string.tv_update_check, R.drawable.ic_update),
    License(R.string.about_license, R.drawable.ic_information),
    Authors(R.string.authors, R.drawable.ic_people_big),
    Libraries(R.string.libraries, R.drawable.ic_sourcecode),
    Feedback(R.string.send_feedback, R.drawable.ic_feedback),
    Logs(R.string.debug_logs, R.drawable.ic_information),
    Source(TvR.string.tv_brand_source, R.drawable.ic_sourcecode),
    Project(TvR.string.tv_brand_project, R.drawable.ic_information),
}
