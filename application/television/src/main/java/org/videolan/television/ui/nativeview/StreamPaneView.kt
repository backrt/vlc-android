package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.view.InfuseListDecoration
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import android.app.Dialog
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.net.toUri
import androidx.core.view.doOnNextLayout
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.MLServiceLocator
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.util.parcelable
import org.videolan.television.R
import org.videolan.tools.copy
import org.videolan.vlc.gui.dialogs.RENAME_DIALOG_MEDIA
import org.videolan.vlc.gui.dialogs.RENAME_DIALOG_NEW_NAME
import org.videolan.vlc.gui.dialogs.RenameDialog
import org.videolan.vlc.gui.dialogs.Simple
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.util.ContextOption
import org.videolan.vlc.viewmodels.StreamsModel
import java.util.Locale
import org.videolan.vlc.R as SharedR

/** A lifecycle-bound stream entry and history pane for a standalone Activity or a TV tab. */
internal class StreamPaneView(context: Context) : LinearLayout(context) {
    var onExitUp: (() -> Boolean)? = null
    var onExitDown: (() -> Boolean)? = null

    private val history = CinemaCatalogGridView(context).apply { addItemDecoration(InfuseListDecoration()) }
    private val selection = CinemaVerticalSelection()
    private val address = context.cinemaButton(context.getString(R.string.tv_stream_url_hint)) { startEditing() }.apply {
        gravity = Gravity.CENTER_VERTICAL
        styleInfuseControl(InfuseTokens.INPUT_SURFACE, 12f, scale = 1f)
    }
    private val editor = object : EditText(context) {
        override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
            if (keyCode != KeyEvent.KEYCODE_BACK || !editing) return super.onKeyPreIme(keyCode, event)
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) dismissEditor()
            return true
        }
    }.apply {
        id = View.generateViewId()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        setSingleLine(true)
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setHint(R.string.tv_stream_url_hint)
        setTextColor(CinemaStyle.Text)
        setHintTextColor(CinemaStyle.Muted)
        textSize = 16f
        setPaddingRelative(context.dp(12), 0, context.dp(12), 0)
        styleInfuseControl(InfuseTokens.INPUT_SURFACE, 12f, scale = 1f)
        setHintTextColor(InfuseSurfaceDrawables.controlText(InfuseTokens.TEXT_SECONDARY, InfuseTokens.INK_DARK_SECONDARY))
        visibility = GONE
    }
    private val field = FrameLayout(context).apply {
        addView(address, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(editor, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
    private val paste = context.infuseButton(context.getString(android.R.string.paste)) { readClipboard(automatic = false) }
    private val play = context.infuseButton(context.getString(R.string.tv_cinema_open_stream), primary = true) { submit() }
    private val message = context.cinemaText(size = 13f).apply {
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        visibility = GONE
    }
    private val empty = context.cinemaText(context.getString(R.string.tv_cinema_stream_empty), 14f, CinemaStyle.Muted).apply {
        background = InfuseSurfaceDrawables(context).groupedPanel()
        setPaddingRelative(context.dp(14), context.dp(10), context.dp(14), context.dp(10))
    }
    private val ime by lazy { context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager }
    private val screen = Rect()
    private var layoutObserver: ViewTreeObserver? = null
    private val keyboardLayout = ViewTreeObserver.OnGlobalLayoutListener {
        if (editing) {
            rootView.getWindowVisibleDisplayFrame(screen)
            val current = screen.height()
            if (editWindowHeight - current > context.dp(100)) seenKeyboard = true
            else if (seenKeyboard && current > 0) dismissEditor()
        }
    }
    private var host: FragmentActivity? = null
    private var owner: LifecycleOwner? = null
    private var model: StreamsModel? = null
    private val historyObserver = Observer<MutableList<MediaWrapper>> { showHistory(it.orEmpty()) }
    private var dialog: Dialog? = null
    private var clipboardJob: Job? = null
    private var clipboardChecked = false
    private var inputRevision = 0
    private var editing = false
    private var seenKeyboard = false
    private var editWindowHeight = 0
    private var returnFromHistory: View = address
    private var items = emptyMap<String, MediaWrapper>()
    private var realHistory = emptyList<MediaWrapper>()
    private var previewHistory = emptyList<CinemaShelfCard>()
    private var openPreview: (String) -> Unit = {}
    private var menuKey: String? = null
    private var renamePending = false
    private val restoreAfterRename = Runnable {
        if (isShown && (hasFocus() || rootView.findFocus() == null)) restoreHistoryFocus()
    }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        addView(context.cinemaText(context.getString(R.string.tv_cinema_add_stream), 28f))
        addView(context.cinemaText(context.getString(R.string.tv_cinema_stream_hint), 15f, CinemaStyle.Muted),
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) })
        val actions = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            addView(field, LayoutParams(0, context.dp(50), 1f))
            listOf(paste, play).forEach { control ->
                addView(control, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(48)).apply { marginStart = context.dp(10) })
            }
        }
        addView(actions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(14) })
        addView(message, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) })
        addView(context.cinemaText(context.getString(R.string.tv_cinema_stream_history), 20f),
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(22); bottomMargin = context.dp(6) })
        addView(empty)
        addView(history, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        history.addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
            val width = r - l
            if (width > 0 && width != oldR - oldL) {
                val inset = context.dp(8)
                val cell = (width - 2 * inset).coerceAtLeast(1)
                history.configure(1, cell, 0, 0, inset, inset)
                history.sizeCells(cell, 0, context.dp(56), rows = true, browserRows = true)
            }
        }
        history.onTop = {
            returnFromHistory.takeIf { it.isShown }?.requestCinemaNativeFocus() == true || focusEntry()
        }
        history.fallback = ::focusEntry
        history.onBottom = { onExitDown?.invoke() == true }
        history.onClick = { cell ->
            items[cell.card.key]?.let { MediaUtils.openMedia(context, it) } ?: openPreview(cell.card.key)
        }
        history.menuKeysEnabled = true
        history.onOptions = { cell -> items[cell.card.key]?.let { showOptions(cell.card.key, it) } == true }
        history.onDetails = { cell, released -> items[cell.card.key]?.let { openCinemaDetails(context, it, released) } == true }

        editor.doAfterTextChanged { value ->
            inputRevision++
            address.text = value?.takeIf { it.isNotEmpty() } ?: context.getString(R.string.tv_stream_url_hint)
            address.contentDescription = if (value.isNullOrEmpty()) null else context.getString(R.string.tv_stream_url_hint) + ", " + value
            message.visibility = GONE
        }
        editor.setOnEditorActionListener { _, action, event ->
            if (action == EditorInfo.IME_ACTION_DONE || event?.let { it.keyCode == KeyEvent.KEYCODE_ENTER && it.action == KeyEvent.ACTION_UP } == true) {
                submit()
                true
            } else false
        }
        editor.onFocusChangeListener = OnFocusChangeListener { _, focused ->
            InfuseFocusAnimator.applyPillLift(editor, focused, scale = 1f)
            if (!focused && editing) finishEditing(restore = false)
        }
        listOf(address, paste, play).forEach { control ->
            val keys = TvEdgeKeys()
            control.setOnKeyListener { view, _, event ->
                keys.intercept(event) { direction ->
                    when (direction) {
                        TvEdgeDirection.Up -> guardedEdge(view, direction, onExitUp?.invoke() == true)
                        TvEdgeDirection.Down -> {
                            returnFromHistory = view
                            guardedEdge(view, direction, history.enterRemembered() || onExitDown?.invoke() == true)
                        }
                        else -> false
                    }
                }
            }
        }
    }

    fun bind(activity: FragmentActivity, owner: LifecycleOwner, model: StreamsModel) {
        unbind()
        this.host = activity
        this.owner = owner
        this.model = model
        model.dataset.observe(owner, historyObserver)
        activity.supportFragmentManager.setFragmentResultListener(StreamRenameResult, owner) { _, result ->
            val name = result.getString(RENAME_DIALOG_NEW_NAME)?.trim()?.takeIf(String::isNotEmpty) ?: return@setFragmentResultListener
            val media = result.parcelable<MediaWrapper>(RENAME_DIALOG_MEDIA) ?: return@setFragmentResultListener
            model.rename(media, name)
        }
        if (hasWindowFocus()) checkClipboard()
    }

    fun unbind() {
        removeCallbacks(restoreAfterRename)
        dialog?.dismiss()
        dialog = null
        clipboardJob?.cancel()
        model?.dataset?.removeObserver(historyObserver)
        host?.supportFragmentManager?.clearFragmentResultListener(StreamRenameResult)
        host = null
        owner = null
        model = null
    }

    fun focusEntry(): Boolean {
        val focused = (if (editing) editor else address).requestCinemaNativeFocus()
        if (focused) checkClipboard()
        return focused
    }
    fun restoreHistoryFocus(): Boolean = history.enterRemembered() || focusEntry()

    fun dismissEditor(restoreFocus: Boolean = true): Boolean {
        if (!editing) return false
        finishEditing(restore = restoreFocus)
        return true
    }

    fun suspendInput() {
        removeCallbacks(restoreAfterRename)
        clipboardJob?.cancel()
        dismissEditor(restoreFocus = false)
    }

    fun saveState(): Bundle = Bundle().apply {
        putString("address", editor.text.toString())
        putBoolean("clipboardChecked", clipboardChecked)
        putString("historyKey", selection.memory.key)
        putInt("historyPosition", selection.memory.position)
    }

    fun restoreState(state: Bundle) {
        editor.setText(state.getString("address"))
        clipboardChecked = state.getBoolean("clipboardChecked")
        selection.select(state.getString("historyKey"), state.getInt("historyPosition"))
    }

    private fun startEditing() {
        if (editing) return
        rootView.getWindowVisibleDisplayFrame(screen)
        editWindowHeight = screen.height()
        editing = true
        seenKeyboard = false
        editor.visibility = VISIBLE
        editor.requestFocus()
        editor.setSelection(editor.length())
        address.visibility = GONE
        layoutObserver = viewTreeObserver.also { it.addOnGlobalLayoutListener(keyboardLayout) }
        editor.doOnNextLayout { if (editing && editor.hasFocus()) ime.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT) }
    }

    private fun finishEditing(restore: Boolean) {
        editing = false
        layoutObserver?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(keyboardLayout)
        layoutObserver = null
        ime.hideSoftInputFromWindow(editor.windowToken, 0)
        address.visibility = VISIBLE
        if (restore) address.requestFocus()
        editor.visibility = GONE
    }

    private fun submit() {
        val text = editor.text.toString()
        val url = normalizedStreamAddress(text)
        if (url == null) {
            showMessage(if (text.isBlank()) R.string.tv_stream_address_required else R.string.tv_stream_address_invalid, error = true)
            return
        }
        dismissEditor()
        MediaUtils.openMedia(context, MLServiceLocator.getAbstractMediaWrapper(url.toUri()))
        editor.text.clear()
    }

    private fun checkClipboard() {
        if (!clipboardChecked && isShown && owner != null) readClipboard(automatic = true)
    }

    private fun readClipboard(automatic: Boolean) {
        val lifecycleOwner = owner ?: return
        clipboardJob?.cancel()
        val revision = inputRevision
        clipboardJob = lifecycleOwner.lifecycleScope.launch {
            val clipboard = withContext(Dispatchers.IO) {
                try {
                    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    manager?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                } catch (_: SecurityException) {
                    null
                }
            }
            if (!isShown || inputRevision != revision) return@launch
            if (automatic) clipboardChecked = true
            if (automatic && (editing || editor.text.isNotEmpty())) return@launch
            val address = clipboard?.let(::normalizedStreamAddress)
            if (address != null) {
                editor.setText(address)
                editor.setSelection(editor.length())
                showMessage(SharedR.string.copied_from_clipboard)
            } else if (!automatic) showMessage(R.string.tv_stream_address_invalid, error = true)
        }
    }

    private fun showMessage(label: Int, error: Boolean = false) {
        message.setText(label)
        message.setTextColor(if (error) CinemaStyle.Danger else CinemaStyle.Accent)
        message.visibility = VISIBLE
    }

    fun setPreviewHistory(cards: List<CinemaShelfCard>, open: (String) -> Unit) {
        if (previewHistory == cards) return
        previewHistory = cards
        openPreview = open
        showHistory(realHistory)
    }

    private fun showHistory(media: List<MediaWrapper>) {
        realHistory = media
        items = media.associateBy { it.uri.toString() }
        val tiles = if (items.isEmpty()) previewHistory.mapIndexed { index, card -> CinemaGridItem(card.copy(device = null), index) }
        else items.entries.mapIndexed { index, (key, stream) ->
            val detail = listOfNotNull(stream.uri.scheme?.uppercase(Locale.ROOT), stream.uri.host)
                .joinToString(" · ").ifEmpty { key }
            CinemaGridItem(CinemaShelfCard(key, stream.title.orEmpty(), 0f, R.drawable.ic_stream_big,
                detail = detail), index)
        }
        if (tiles.isEmpty() && history.hasFocus()) focusEntry()
        empty.visibility = if (tiles.isEmpty()) VISIBLE else GONE
        history.visibility = if (tiles.isEmpty()) GONE else VISIBLE
        history.update(tiles, selection)
    }

    private fun showOptions(key: String, item: MediaWrapper): Boolean {
        val activity = host ?: return false
        val options = buildList {
            add(Simple(ContextOption.CTX_PLAY, context.getString(SharedR.string.play), SharedR.drawable.ic_play))
            add(Simple(ContextOption.CTX_PLAY_NEXT, context.getString(SharedR.string.insert_next), SharedR.drawable.ic_play_next))
            add(Simple(ContextOption.CTX_APPEND, context.getString(SharedR.string.append), SharedR.drawable.ic_play_append))
            add(Simple(ContextOption.CTX_COPY, context.getString(SharedR.string.copy_to_clipboard), SharedR.drawable.ic_copy))
            if (item.hasCinemaDetails()) add(Simple(ContextOption.CTX_INFORMATION, context.getString(SharedR.string.info), SharedR.drawable.ic_information))
            if (item.id > 0L) {
                add(Simple(ContextOption.CTX_RENAME, context.getString(SharedR.string.rename), SharedR.drawable.ic_edit))
                add(Simple(ContextOption.CTX_DELETE, context.getString(SharedR.string.remove_from_history), SharedR.drawable.ic_delete))
            }
        }
        menuKey = key
        dialog = ItemOptions.show(activity, activity.currentFocus, item.title.orEmpty(), options, ::restoreHistoryFocus, media = item) { option ->
            when (option.id) {
                ContextOption.CTX_PLAY -> MediaUtils.openMedia(context, item)
                ContextOption.CTX_PLAY_NEXT -> MediaUtils.insertNext(context, item)
                ContextOption.CTX_APPEND -> MediaUtils.appendMedia(context, item)
                ContextOption.CTX_COPY -> {
                    context.copy(item.title.orEmpty(), item.location)
                    showMessage(SharedR.string.url_copied_to_clipboard)
                }
                ContextOption.CTX_INFORMATION -> openCinemaDetails(context, item, released = true)
                ContextOption.CTX_RENAME -> {
                    renamePending = true
                    RenameDialog.newInstance(item, resultKey = StreamRenameResult).show(activity.supportFragmentManager, StreamRenameTag)
                }
                ContextOption.CTX_DELETE -> owner?.lifecycleScope?.launch {
                    val removed = withContext(Dispatchers.IO) { item.removeFromHistory() }
                    if (removed) model?.refresh()
                    else Toast.makeText(context, R.string.tv_stream_remove_failed, Toast.LENGTH_SHORT).show()
                }
                else -> Unit
            }
        }
        return true
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && isShown) {
            checkClipboard()
            if (renamePending && host?.supportFragmentManager?.findFragmentByTag(StreamRenameTag)?.dialogIsVisible() != true) {
                renamePending = false
                menuKey?.takeIf(items::containsKey)?.let { selection.select(it, selection.memory.position) }
                post(restoreAfterRename)
            }
        }
    }

    override fun onDetachedFromWindow() {
        if (editing) finishEditing(restore = false)
        unbind()
        super.onDetachedFromWindow()
    }

    private fun guardedEdge(view: View, direction: TvEdgeDirection, transferred: Boolean): Boolean {
        if (!transferred) org.videolan.vlc.gui.view.TvEdgeBump.play(view, direction)
        return true
    }

    private fun androidx.fragment.app.Fragment.dialogIsVisible() = (this as? RenameDialog)?.dialog?.isShowing == true

    private companion object {
        const val StreamRenameResult = "TV_STREAM_RENAME_RESULT"
        const val StreamRenameTag = "TV_STREAM_RENAME"
    }
}
