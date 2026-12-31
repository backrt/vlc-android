package org.videolan.vlc.gui.dialogs

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvDialogFragmentChrome
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.applyTvDialogChrome
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.TvThemePalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, shadows = [DialogPixelCopy::class])
@LooperMode(LooperMode.Mode.PAUSED)
class TvDialogBackdropTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val root = FrameLayout(activity)
    private val looper = shadowOf(Looper.getMainLooper())

    init {
        DialogPixelCopy.requests.clear()
        DialogPixelCopy.sources.clear()
        activity.setContentView(root)
        looper.idle()
    }

    @Test
    fun oneCapturePerShowRecyclesLateCallbacksAndKeepsTheWindowTransparent() {
        val dialog = TvModalDialog(activity, 460)
        dialog.setContentView(TextView(dialog.contentInflater.context))
        dialog.show()
        looper.idle()
        assertOneBackdrop(dialog)
        val (target, callback) = DialogPixelCopy.requests.single()
        assertEquals((activity.window.decorView.width + 3) / 6, target.width)
        assertEquals((activity.window.decorView.height + 3) / 6, target.height)
        dialog.dismiss()
        looper.idle()
        // PixelCopy owns the bitmap until its callback, even when the dialog already closed.
        assertFalse(target.isRecycled)
        callback.onPixelCopyFinished(PixelCopy.SUCCESS)
        assertTrue(target.isRecycled)
    }

    private fun assertOneBackdrop(dialog: Dialog) {
        val window = requireNotNull(dialog.window)
        assertEquals(0, window.attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        assertEquals(0f, window.attributes.dimAmount, 0f)
        fun count(view: View): Int = when {
            view.javaClass.simpleName == "TvDialogBlurBackdrop" -> 1
            view is ViewGroup -> (0 until view.childCount).sumOf { count(view.getChildAt(it)) }
            else -> 0
        }
        assertEquals(1, count(window.decorView))
    }

    @Test
    fun secondDialogCapturesTheFirstAndUnregistersOnDismissal() {
        fun open() = TvModalDialog(activity, 460).apply {
            setContentView(TextView(contentInflater.context))
            show()
            looper.idle()
            assertOneBackdrop(this)
        }
        val first = open()
        val second = open()
        assertEquals(listOf(activity.window, first.window), DialogPixelCopy.sources)
        second.dismiss()
        looper.idle()
        val third = open()
        assertSame(first.window, DialogPixelCopy.sources.last())
        third.dismiss()
        first.dismiss()
        looper.idle()
        val fourth = open()
        assertSame(activity.window, DialogPixelCopy.sources.last())
        fourth.dismiss()
    }

    @Test
    fun alertsAndBothSheetLayoutsStayUndimmedOnRepeatedStart() {
        val dialogs = listOf(
            android.app.AlertDialog.Builder(activity).setMessage("test").create(),
            android.app.ProgressDialog(activity).apply { setMessage("Loading") },
            androidx.appcompat.app.AlertDialog.Builder(activity, R.style.ThemeOverlay_CineVault_Tv_Alert)
                .setItems(arrayOf("A", "B"), null).create(),
            BottomSheetDialog(activity, R.style.Theme_CineVault_Tv_BottomSheet).apply { setContentView(TextView(context)) },
            BottomSheetDialog(activity, R.style.Theme_CineVault_Tv_BottomSheet).apply { setContentView(FrameLayout(context)) },
        )
        dialogs.forEachIndexed { index, dialog ->
            dialog.show()
            repeat(2) {
                dialog.window!!.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                dialog.window!!.setDimAmount(.6f)
                dialog.applyTvDialogChrome(activity, floatingPanel = index == dialogs.lastIndex)
                looper.idle()
                assertOneBackdrop(dialog)
            }
            assertEquals(index + 1, DialogPixelCopy.requests.size)
            dialog.dismiss()
            looper.idle()
        }
    }

    class RoutingActivity : Activity(), TvDialogBlurHelper.TransparentHost

    @Test
    fun transparentRoutesUseTheVisiblePageAndForgetItAfterStop() {
        TvDialogBlurHelper.pageStarted(activity)
        val route = Robolectric.buildActivity(RoutingActivity::class.java).setup().get()
        TvDialogBlurHelper.pageStarted(route)
        fun open() = TvModalDialog(route, 460).apply {
            setContentView(TextView(contentInflater.context))
            show()
            looper.idle()
            assertOneBackdrop(this)
        }
        val first = open()
        assertSame(activity.window, DialogPixelCopy.sources.single())
        first.dismiss()
        TvDialogBlurHelper.pageStopped(activity)
        looper.idle()
        val second = open()
        assertEquals(1, DialogPixelCopy.sources.size)
        second.dismiss()
    }

    class Player : Activity(), TvDialogBlurHelper.VideoHost {
        override lateinit var dialogVideoSurface: SurfaceView
    }

    @Test
    fun playerDrawersCaptureOnlyWhenVisibleAndDiscardLateFrames() {
        val player = Robolectric.buildActivity(Player::class.java).setup().get()
        val scene = FrameLayout(player)
        val texture = SurfaceTexture(0)
        val buffer = Surface(texture)
        player.dialogVideoSurface = object : SurfaceView(player) {
            private val holderWithBuffer = object : SurfaceHolder by super.getHolder() {
                override fun getSurface() = buffer
            }
            override fun getHolder(): SurfaceHolder = holderWithBuffer
        }
        scene.addView(player.dialogVideoSurface, 600, 300)
        val drawer = FrameLayout(player)
        val backdrop = TvDialogBlurHelper.attach(player, drawer, video = true)
        scene.addView(drawer)
        player.setContentView(scene)
        looper.idle()
        repeat(2) { backdrop.draw(Canvas()) }
        val (bitmap, callback) = DialogPixelCopy.requests.single()
        assertTrue(DialogPixelCopy.sources.isEmpty())
        assertEquals(100, bitmap.width)
        assertEquals(50, bitmap.height)
        drawer.visibility = View.GONE
        callback.onPixelCopyFinished(PixelCopy.SUCCESS)
        assertTrue(bitmap.isRecycled)
        drawer.visibility = View.VISIBLE
        backdrop.draw(Canvas())
        assertEquals(2, DialogPixelCopy.requests.size)
        val (protected, rejected) = DialogPixelCopy.requests.last()
        rejected.onPixelCopyFinished(PixelCopy.ERROR_SOURCE_INVALID)
        assertTrue(protected.isRecycled)
        drawer.visibility = View.GONE
        player.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        drawer.visibility = View.VISIBLE
        backdrop.draw(Canvas())
        assertEquals(2, DialogPixelCopy.requests.size)
        buffer.release()
        texture.release()
    }

    class PreferenceAlert : DialogFragment() {
        override fun onCreateDialog(savedInstanceState: android.os.Bundle?): Dialog =
            android.app.AlertDialog.Builder(requireActivity()).setMessage("Preference").create()
    }

    @Test
    fun preferenceFragmentsAndInPageDrawersAlsoReceiveExactlyOneBackdrop() {
        val host = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        val manager = host.supportFragmentManager
        manager.registerFragmentLifecycleCallbacks(TvDialogFragmentChrome, true)
        val editor = PreferenceAlert()
        editor.showNow(manager, "preference")
        looper.idle()
        assertOneBackdrop(editor.requireDialog())
        editor.dismissNow()
        manager.unregisterFragmentLifecycleCallbacks(TvDialogFragmentChrome)
        val drawer = FrameLayout(activity)
        val backdrop = TvDialogBlurHelper.attach(activity, drawer)
        assertSame(backdrop, TvDialogBlurHelper.attach(activity, drawer))
        assertEquals(1, drawer.childCount)
    }

    @Test
    fun menuGroupsLeaveTwelveDpBetweenFocusableRowsEvenAfterRestyling() {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            applyTvModalGroup()
            repeat(2) { addView(Button(context), -1, context.drawerPx(46)) }
        }
        val list = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            repeat(2) { applyTvModalGroup() }
            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                override fun getItemCount() = 2
                override fun onCreateViewHolder(parent: ViewGroup, type: Int) =
                    object : RecyclerView.ViewHolder(Button(activity).apply {
                        layoutParams = RecyclerView.LayoutParams(-1, context.drawerPx(46))
                    }) {}
                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
            }
        }
        assertEquals(1, list.itemDecorationCount)
        for (group in listOf<ViewGroup>(column, list)) {
            val spec = View.MeasureSpec.makeMeasureSpec(activity.drawerPx(400), View.MeasureSpec.EXACTLY)
            group.measure(spec, spec)
            group.layout(0, 0, group.measuredWidth, group.measuredHeight)
            assertEquals(activity.drawerPx(12), group.getChildAt(1).top - group.getChildAt(0).bottom)
        }
    }

    @Test
    fun displayedSnapshotIsRecycledWhenTheDialogCloses() {
        val dialog = TvModalDialog(activity, 460)
        val view = TextView(dialog.contentInflater.context)
        dialog.setContentView(view)
        dialog.show()
        looper.idle()
        val veil = ((view.parent as FrameLayout).parent as FrameLayout).getChildAt(0)
        val (target, callback) = DialogPixelCopy.requests.single()
        callback.onPixelCopyFinished(PixelCopy.SUCCESS)
        val recording = object : Canvas() {
            var drawn: Bitmap? = null
            override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: Rect, paint: Paint?) {
                drawn = bitmap
            }
        }
        // Dispatch the worker result through the paused main looper before checking ownership.
        val deadline = System.nanoTime() + 3_000_000_000L
        while (recording.drawn == null && System.nanoTime() < deadline) {
            looper.idle()
            veil.draw(recording)
            if (recording.drawn == null) Thread.sleep(5)
        }
        assertSame(target, recording.drawn)
        assertFalse(target.isRecycled)
        dialog.dismiss()
        looper.idle()
        assertTrue(target.isRecycled)
    }

    @Test
    fun visibleSurfaceAndSecureWindowsNeverRequestPixelCopy() {
        val surface = SurfaceView(activity)
        root.addView(surface)
        looper.idle()
        assertTrue(surface.isShown)
        repeat(2) {
            val dialog = TvModalDialog(activity, 460)
            dialog.setContentView(View(dialog.contentInflater.context))
            dialog.show()
            looper.idle()
            assertTrue(DialogPixelCopy.requests.isEmpty())
            dialog.dismiss()
            root.removeView(surface)
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    @Test
    fun whiteDialogUsesObsidianInkAndFrostedGlassEvenForLegacyText() {
        TvThemeManager.setTheme(TvThemeManager.preferences(activity), TvTheme.LIGHT)
        val dialog = TvModalDialog(activity, 460)
        val context = dialog.contentInflater.context
        val title = TextView(context).apply { setTextColor(0xFFF5F7FA.toInt()) }
        val cancel = Button(context).apply { applyTvModalButton() }
        val column = LinearLayout(context).apply {
            addView(title)
            addView(cancel)
        }
        dialog.setContentView(column)
        val panel = column.parent as FrameLayout
        assertEquals(0xFFFFFFFF.toInt(), (panel.background as GradientDrawable).color!!.defaultColor)
        assertTrue(panel.elevation > 0f)
        assertEquals(0xFF0F172A.toInt(), title.currentTextColor)
        assertTrue(cancel.requestFocus())
        assertEquals(0xFF0F172A.toInt(), cancel.currentTextColor)
        assertEquals(0xFFFFFFFF.toInt(), (cancel.background.current as GradientDrawable).color!!.defaultColor)
        assertEquals(0x42F8FAFD, TvThemePalette.LIGHT.dialogScrim)
        assertEquals(0x5C060A14, TvThemePalette.DARK.dialogScrim)
    }
}

@Implements(PixelCopy::class, minSdk = 26)
class DialogPixelCopy {
    companion object {
        val sources = mutableListOf<Window>()
        val requests = mutableListOf<Pair<Bitmap, PixelCopy.OnPixelCopyFinishedListener>>()

        @Implementation
        @JvmStatic
        fun request(source: SurfaceView, target: Bitmap, listener: PixelCopy.OnPixelCopyFinishedListener, handler: Handler) {
            requests.add(target to listener)
        }

        @Implementation
        @JvmStatic
        fun request(source: Window, target: Bitmap, listener: PixelCopy.OnPixelCopyFinishedListener, handler: Handler) {
            sources.add(source)
            requests.add(target to listener)
        }
    }
}
