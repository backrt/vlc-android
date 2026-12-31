package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.content.Intent
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ScaleDrawable
import android.net.Uri
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.television.R
import org.videolan.television.ui.AudioPlayerActivity
import org.videolan.television.ui.MainActivity
import org.videolan.television.util.KEY_AUDIO_PLAYER_PINNED
import org.videolan.television.util.TvSettings
import org.videolan.television.util.tvAudioTitle
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.vlc.ScanProgress
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.gui.helpers.AudioUtil
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.viewmodels.PlaylistModel

internal class TvMiniPlayerView(
    private val activity: FragmentActivity,
    private val playlist: PlaylistModel,
    private val onUp: () -> Boolean,
    private val onVisibility: () -> Unit,
) : LinearLayout(activity) {
    private val palette = context.tvPalette
    private val cover = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        roundedClip(0f, circle = true)
    }
    private val title = activity.cinemaText(size = 13f).apply {
        maxLines = 1
        isDuplicateParentStateEnabled = true
        setTextColor(InfuseSurfaceDrawables.controlText(context))
    }
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        setPadding(0, 0, 0, 0)
        progressDrawable = LayerDrawable(arrayOf(
            CinemaStyle.solid(context, if (palette.isLight) 0x240F172A else 0x33FFFFFF, 1f),
            ScaleDrawable(CinemaStyle.solid(context, if (palette.isLight) palette.accent else 0xFF7EB5FF.toInt(), 1f), Gravity.START, 1f, -1f),
        )).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
        isFocusable = false
    }
    private val capsule = LinearLayout(context).apply {
        id = View.generateViewId()
        gravity = Gravity.CENTER_VERTICAL
        allowCinemaFocusOverflow()
        setPaddingRelative(context.dp(3), 0, context.dp(12), 0)
        // Scale around the artwork so the focused capsule stays concentric.
        addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            view.pivotX = (cover.left + cover.right) / 2f
        }
        useCinemaFocus()
        styleInfuseControl(normalColor = Color.TRANSPARENT)
        setOnClickListener { activity.startActivity(Intent(activity, AudioPlayerActivity::class.java)) }
        setOnLongClickListener { showControls(); true }
        addView(cover, LayoutParams(context.dp(28), context.dp(28)))
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            isDuplicateParentStateEnabled = true
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(progress, LayoutParams(MATCH_PARENT, context.dp(2)))
        }, LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = context.dp(8) })
    }
    private val controls = activity.cinemaIconButton(R.drawable.ic_nav_more, R.string.more, ::showControls).apply {
        styleInfuseControl(normalColor = if (palette.isLight) 0x0F0F172A else InfuseTokens.GHOST_SURFACE)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val inset = context.dp(5)
        setPadding(inset, inset, inset, inset)
    }
    private val playPause = activity.cinemaButton(activity.getString(R.string.play)) { playlist.togglePlayPause() }.apply {
        styleInfuseControl(normalColor = Color.TRANSPARENT)
        minimumHeight = 0
    }
    private var artworkJob: Job? = null
    private var coverKey: String? = null

    init {
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
        allowCinemaFocusOverflow(4)
        background = GradientDrawable().apply {
            cornerRadius = context.dp(24).toFloat()
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = intArrayOf(palette.dockTop, palette.dockBottom)
            setStroke(context.dp(1).coerceAtLeast(1), palette.border)
        }
        val side = context.dp(34)
        addView(capsule, LayoutParams(context.dp(206), side))
        addView(playPause, LayoutParams(WRAP_CONTENT, side).apply { marginStart = context.dp(4) })
        addView(controls, LayoutParams(side, side).apply { marginStart = context.dp(4) })
        PlaylistManager.showAudioPlayer.observe(activity) { show ->
            val visible = show == true
            if (!visible && hasFocus()) onUp()
            val state = if (visible) VISIBLE else GONE
            if (visibility != state) {
                visibility = state
                onVisibility()
            }
            if (visible) renderTrack()
        }
        TvSettings.audioPlayerPinned.observe(activity) { pinned ->
            if (pinned != true && playPause.hasFocus()) capsule.requestCinemaNativeFocus()
            playPause.visibility = if (pinned == true) VISIBLE else GONE
        }
        PlaylistManager.currentPlayedMedia.observe(activity) { if (isShown) renderTrack() }
        playlist.playerState.observe(activity) {
            playPause.text = activity.getString(if (it?.playing == true) R.string.pause else R.string.play)
            if (isShown) renderTrack()
        }
        playlist.progress.observe(activity) {
            progress.progress = if (it != null && it.length > 0L) (it.time.toDouble() / it.length * 1000).toInt().coerceIn(0, 1000) else 0
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The home dock is 42dp tall and the detail dock is 44dp tall.
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            val inset = ((MeasureSpec.getSize(heightMeasureSpec) - capsule.layoutParams.height) / 2).coerceAtLeast(0)
            if (paddingLeft != inset) setPadding(inset, inset, inset, inset)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    fun focusEntry() = isShown && capsule.requestCinemaNativeFocus()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DPAD_UP) onUp()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun renderTrack() {
        val track = PlaylistManager.currentPlayedMedia.value
        val state = playlist.playerState.value
        title.text = tvAudioTitle(track?.uri?.encodedPath, playlist.service?.title, state?.title, track?.title)
            .ifBlank { activity.getString(R.string.open_audio_player) }
        val key = playlist.service?.coverArt ?: track?.artworkMrl
        if (key == coverKey) return
        coverKey = key
        artworkJob?.cancel()
        cover.setImageDrawable(null)
        if (key != null) artworkJob = activity.lifecycleScope.launch {
            val image = withContext(Dispatchers.IO) { AudioUtil.readCoverBitmap(Uri.decode(key), 144) }
            cover.setImageBitmap(image)
        }
    }

    private fun showControls() {
        val pinned = TvSettings.audioPlayerPinned.value == true
        CinemaOptionsDialog.show(activity, title.text, ::focusEntry) { dialog, column ->
            fun action(label: CharSequence, run: () -> Unit) {
                column.addCinemaOption(activity.cinemaButton(label, onClick = run))
            }
            action(playPause.text) { playlist.togglePlayPause(); dialog.dismiss() }
            action(activity.getString(R.string.previous)) { playlist.previous() }
            action(activity.getString(R.string.next)) { playlist.next() }
            val jumpSeconds = Settings.audioJumpDelay
            action(resources.getQuantityString(R.plurals.talkback_action_rewind, jumpSeconds, jumpSeconds)) {
                playlist.jump(false, false, activity)
            }
            action(resources.getQuantityString(R.plurals.talkback_action_forward, jumpSeconds, jumpSeconds)) {
                playlist.jump(true, false, activity)
            }
            action(activity.getString(if (pinned) R.string.unpin_audio_player else R.string.pin_audio_player)) {
                TvSettings.audioPlayerPinned.value = !pinned
                Settings.getInstance(activity).putSingle(KEY_AUDIO_PLAYER_PINNED, !pinned)
                dialog.dismiss()
            }
            action(activity.getString(R.string.stop)) { MediaUtils.stop(activity); dialog.dismiss() }
            action(activity.getString(R.string.close)) { dialog.dismiss() }
            column.getChildAt(0)?.requestFocus()
        }
    }
}

internal class TvScanProgressView(activity: MainActivity) : LinearLayout(activity) {
    private val label = activity.cinemaText(size = 13f, color = CinemaStyle.Muted).apply {
        ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        maxLines = 1
    }
    private val spinner = ProgressBar(context).apply {
        indeterminateDrawable?.setColorFilter(context.tvPalette.ink(CinemaStyle.Accent), PorterDuff.Mode.SRC_IN)
    }
    private val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressDrawable = CinemaStyle.progress(context, 3f)
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        setPaddingRelative(context.dp(12), 0, context.dp(12), 0)
        background = CinemaStyle.trough(context, 24f)
        addView(label, LayoutParams(0, WRAP_CONTENT, 1f))
        addView(spinner, LayoutParams(context.dp(17), context.dp(17)).apply { marginStart = context.dp(8) })
        addView(bar, LayoutParams(context.dp(58), context.dp(7)).apply { marginStart = context.dp(8) })
    }

    fun render(scan: ScanProgress?) {
        visibility = if (scan == null) GONE else VISIBLE
        if (scan == null) return
        label.text = scan.progressText
        spinner.visibility = if (scan.inDiscovery) VISIBLE else GONE
        bar.visibility = if (scan.inDiscovery) GONE else VISIBLE
        bar.progress = scan.parsing.toInt().coerceIn(0, 100)
        contentDescription = if (scan.inDiscovery) scan.progressText else "${scan.progressText} ${bar.progress}%"
    }
}
