package org.videolan.vlc.gui.dialogs

import android.content.DialogInterface
import android.content.SharedPreferences
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.os.bundleOf
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ObsoleteCoroutinesApi
import kotlinx.coroutines.channels.actor
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import main.java.org.videolan.resources.opensubtitles.OpenSubtitlesLimit
import main.java.org.videolan.resources.opensubtitles.OpenSubtitlesUtils
import org.videolan.resources.opensubtitles.OpenSubtitleClient
import org.videolan.resources.opensubtitles.OpenSubtitleRepository
import org.videolan.resources.util.parcelable
import org.videolan.tools.Settings
import org.videolan.vlc.R
import org.videolan.vlc.databinding.SubtitleDownloaderDialogBinding
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.applyTvModalBody
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.applyTvModalHeading
import org.videolan.vlc.gui.applyTvModalIconAction
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.helpers.UiTools.deleteSubtitleDialog
import org.videolan.vlc.gui.styleTvModalControls
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.view.OnItemSelectListener
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.util.VLCDownloadManager
import org.videolan.vlc.util.openLinkIfPossible
import org.videolan.vlc.viewmodels.SubtitlesModel
import java.io.IOException

private const val MEDIA_PATHS = "MEDIA_PATHS"
private const val MEDIA_NAMES = "MEDIA_NAMES"
private const val DOWNLOAD_LINK_TIMEOUT_MS = 15_000L

class SubtitleDownloaderDialogFragment : VLCBottomSheetDialogFragment() {
    override val tvModalWidth = 760

    override fun getDefaultState(): Int = BottomSheetBehavior.STATE_EXPANDED

    override fun needToManageOrientation(): Boolean = true

    override fun initialFocusedView(): View = if (useTvModal) tvManualSearch else binding.movieName

    private lateinit var tvManualSearch: Button
    private lateinit var settings: SharedPreferences
    private lateinit var downloadAdapter: SubtitlesAdapter
    private lateinit var historyAdapter: SubtitlesAdapter
    private lateinit var binding: SubtitleDownloaderDialogBinding
    private lateinit var uris: Uri
    private lateinit var names: String
    private lateinit var viewModel: SubtitlesModel
    private lateinit var toast: Toast

    private var state: SubDownloadDialogState = SubDownloadDialogState.Download
        set(value) {
            field = value
            binding.state = value
        }

    @OptIn(ObsoleteCoroutinesApi::class)
    private val listEventActor = lifecycleScope.actor<SubtitleEvent> {
        for (subtitleEvent in channel) if (isActive) when (subtitleEvent) {
            is SubtitleClick -> when (subtitleEvent.item.state) {
                State.NotDownloaded -> {
                    val item = subtitleEvent.item
                    try {
                        val downloadLink = withTimeoutOrNull(DOWNLOAD_LINK_TIMEOUT_MS) {
                            withContext(Dispatchers.IO) {
                                OpenSubtitleRepository.getInstance().getDownloadLink(item.fileId)
                            }
                        } ?: throw IOException("Subtitle download link request timed out")
                        val limit = OpenSubtitlesLimit(
                            downloadLink.requests,
                            downloadLink.requests + downloadLink.remaining,
                            downloadLink.resetTimeUtc
                        )
                        withContext(Dispatchers.IO) { OpenSubtitlesUtils.saveLimit(settings, limit) }
                        viewModel.observableLimit.set(limit)
                        item.zipDownloadLink = downloadLink.link
                        item.fileName = downloadLink.fileName
                        item.downloadError = false
                        VLCDownloadManager.download(requireActivity(), item, true)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w("SubtitleDownload", "Could not start subtitle download", failure)
                        item.downloadError = true
                        val rows = downloadAdapter.dataset.orEmpty()
                        val position = rows.indexOfFirst {
                            it.fileId == item.fileId && it.idSubtitle == item.idSubtitle &&
                                it.mediaUri == item.mediaUri && it.state == State.NotDownloaded
                        }
                        if (position >= 0) {
                            rows[position].downloadError = true
                            downloadAdapter.notifyItemChanged(position)
                        }
                    }
                }
                State.Downloaded -> confirmSubtitleDeletion(subtitleEvent.item)
                else -> return@actor
            }
            is SubtitleLongClick -> {
                @StringRes val message = when (subtitleEvent.item.state) {
                    State.NotDownloaded -> R.string.download_the_selected
                    State.Downloaded -> R.string.delete_the_selected
                    // Todo else -> {"Cancel download"}
                    else -> return@actor
                }
                if (::toast.isInitialized) toast.cancel()
                toast = Toast.makeText(activity, message, Toast.LENGTH_SHORT)
                toast.setGravity(Gravity.TOP, 0, 100)
                toast.show()
            }
        } else channel.close()
    }

    private fun confirmSubtitleDeletion(item: SubtitleItem) {
        val delete: () -> Unit = {
            item.mediaUri.path?.let { viewModel.deleteSubtitle(it, item.idSubtitle) }
        }
        if (useTvModal) {
            ConfirmDeleteDialog.newInstance(
                title = getString(R.string.delete_sub_title),
                description = getString(R.string.delete_sub_message),
                buttonText = getString(R.string.delete),
            ).apply {
                setListener(delete)
                show(childFragmentManager, "delete_subtitle")
            }
        } else {
            deleteSubtitleDialog(requireActivity(), DialogInterface.OnClickListener { _, _ -> delete() },
                DialogInterface.OnClickListener { _, _ -> })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        uris = savedInstanceState?.parcelable<Uri>(MEDIA_PATHS)
                ?: arguments?.parcelable<Uri>(MEDIA_PATHS) ?: throw IllegalStateException("Missing uri")
        names = savedInstanceState?.getString(MEDIA_NAMES)
                ?: arguments?.getString(MEDIA_NAMES) ?: throw IllegalStateException("Missing name")

        viewModel = ViewModelProvider(requireActivity(), SubtitlesModel.Factory(requireContext(), uris, names))[uris.path!!, SubtitlesModel::class.java]
    }

    override fun onResume() {
        if (viewModel.isApiLoading.value == false) viewModel.onRefresh()
        super.onResume()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        super.onCreateView(inflater, container, savedInstanceState)
        settings = Settings.getInstance(requireContext())
        val user = OpenSubtitlesUtils.getUser(settings)
        val token = user.account?.token
        if (!token.isNullOrEmpty()) OpenSubtitleClient.authorizationToken = token
        OpenSubtitleClient.userDomain = user.account?.baseUrl
        binding = SubtitleDownloaderDialogBinding.inflate(inflater, container, false)
        binding.viewmodel = viewModel
       if (!token.isNullOrEmpty()) viewModel.checkUserInfos(settings)

        binding.subLogin.setOnClickListener {
            state = if (state == SubDownloadDialogState.Login)
                SubDownloadDialogState.Download
            else
                SubDownloadDialogState.Login
        }

        binding.loginButton.setOnClickListener {
            if (viewModel.observableUser.get()?.logged == true) {
                viewModel.logout(settings)
                viewModel.clearCredentials()
            } else {
                viewModel.login(
                    settings,
                    binding.username.text.toString(),
                    binding.password.text.toString()
                )
            }
        }

        binding.registerButton.setOnClickListener {
                requireActivity().openLinkIfPossible("https://www.opensubtitles.com/en/users/sign_up", 512)
        }

        state = SubDownloadDialogState.Download

        downloadAdapter = SubtitlesAdapter(listEventActor, tvModalRows = useTvModal)
        binding.subsDownloadList.adapter = downloadAdapter
        binding.subsDownloadList.layoutManager = LinearLayoutManager(activity)

        historyAdapter = SubtitlesAdapter(listEventActor, tvModalRows = useTvModal)
        val recyclerView = binding.subsHistoryList
        recyclerView.adapter = historyAdapter
        recyclerView.layoutManager = LinearLayoutManager(activity)



        binding.searchButton.setOnClickListener {
            UiTools.setKeyboardVisibility(it, false)
            viewModel.search(false)
            focusOnView(binding.scrollView)
            state = SubDownloadDialogState.Download
            setManualSearch(false)

        }
        binding.cancelButton.setOnClickListener {
            setManualSearch(false)
        }

        binding.resetButton.setOnClickListener {
            setManualSearch(false)
            viewModel.search(true)
        }

        binding.openSubEdit.setOnClickListener { toggleManualSearch() }

        binding.subDownloadHistory.setOnClickListener {
            state = if (state == SubDownloadDialogState.History) SubDownloadDialogState.Download else SubDownloadDialogState.History
        }

        binding.languageListSpinner.setOnItemsSelectListener(object : OnItemSelectListener {
            override fun onItemSelect(selectedItems: List<Int>) {
                updateSearchLanguages(selectedItems)
            }
        })
        viewModel.observableInEditMode.set(false)
        viewModel.observableSearchHearingImpaired.set(false)
        viewModel.observableUser.set(user)
        viewModel.observableLimit.set(OpenSubtitlesUtils.getLimit(settings))

        binding.retryButton.setOnClickListener {
            viewModel.onRefresh()
        }

        binding.languageListSpinner.setSelection(viewModel.getLastUsedLanguage().map { binding.languageListSpinner.allValuesOfLanguages.indexOf(it) })

        binding.episode.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                event?.let { it.keyCode == KeyEvent.KEYCODE_ENTER && it.action == KeyEvent.ACTION_DOWN } == true) {
                binding.searchButton.callOnClick()
                 true
            } else false
        }

        return if (useTvModal) createTvSearchView() else binding.root
    }

    private fun updateSearchLanguages(selectedItems: List<Int>) {
        val languages = binding.languageListSpinner.allValuesOfLanguages
        viewModel.observableSearchLanguage.set(
            if (selectedItems.size == languages.size) emptyList() else selectedItems.mapNotNull { languages.getOrNull(it) },
        )
    }

    private fun toggleManualSearch() {
        val editing = viewModel.observableInEditMode.get() != true
        if (editing) {
            binding.name.setText(viewModel.observableSearchName.get().takeUnless { it.isNullOrBlank() } ?: names)
            binding.season.setText(viewModel.observableSearchSeason.get())
            binding.episode.setText(viewModel.observableSearchEpisode.get())
            binding.checkBox.isChecked = viewModel.observableSearchHearingImpaired.get() == true
        }
        setManualSearch(editing)
    }

    private fun setManualSearch(editing: Boolean) {
        viewModel.observableInEditMode.set(editing)
        if (useTvModal) {
            binding.executePendingBindings()
            tvManualSearch.isSelected = editing
            if (editing) binding.name.requestFocus() else tvManualSearch.requestFocus()
        }
    }

    private fun createTvSearchView(): View {
        val context = binding.root.context
        binding.root.styleTvModalControls()
        binding.movieName.applyTvModalHeading()
        binding.limit.applyTvModalBody()
        binding.message.applyTvModalBody()
        binding.noHistory.applyTvModalBody()
        binding.loginDescription.applyTvModalBody()
        binding.vipDescription.applyTvModalBody()
        binding.textView38.applyTvModalBody()
        binding.error.setTextColor(context.getColor(R.color.tv_player_danger))
        binding.error.background = context.getDrawable(R.drawable.tv_glass_pill_destructive)
        binding.subDownloadHistory.applyTvModalIconAction()
        binding.subLogin.applyTvModalIconAction()
        ConstraintSet().apply {
            clone(binding.constraintLayout)
            connect(binding.movieName.id, ConstraintSet.END, binding.subDownloadHistory.id,
                ConstraintSet.START, context.drawerPx(12))
            applyTo(binding.constraintLayout)
        }

        binding.resultDescription.removeAllViews()
        binding.resultDescription.background = context.getDrawable(R.drawable.tv_glass_card_normal)
        val inset = context.drawerPx(12)
        binding.resultDescription.setPadding(inset, inset, inset, inset)
        tvManualSearch = context.tvModalButton(R.string.manual_search) { toggleManualSearch() }.apply {
            id = View.generateViewId()
            applyTvModalButton()
        }
        val languageButton = context.tvModalButton(R.string.language) { button ->
            binding.languageListSpinner.showTvLanguagePicker(requireActivity()) {
                updateTvLanguageLabel(button as Button)
                button.requestFocus()
                if (viewModel.observableInEditMode.get() != true) viewModel.onRefresh()
            }
        }
        updateTvLanguageLabel(languageButton)
        languageButton.applyTvModalButton()
        val form = context.tvModalColumn().apply {
            addTvModalSection(binding.textView38)
            addTvModalSection(LinearLayout(context).apply {
                addView(tvManualSearch, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(languageButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = context.drawerPx(10)
                })
            }, 10)
            addTvModalSection(binding.nameContainer, 10)
            addTvModalSection(LinearLayout(context).apply {
                addView(binding.seasonContainer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(binding.episodeContainer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = context.drawerPx(10)
                })
            })
            addTvModalSection(binding.checkBox)
            addTvModalSection(context.tvModalActions(binding.cancelButton, binding.resetButton, binding.searchButton))
            binding.searchButton.applyTvModalButton(TvModalAction.PRIMARY)
        }
        binding.resultDescription.addView(form, ConstraintLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topToTop = ConstraintSet.PARENT_ID })

        binding.episode.nextFocusForwardId = binding.checkBox.id
        binding.episode.nextFocusRightId = View.NO_ID
        binding.episode.nextFocusDownId = binding.checkBox.id
        val close = context.tvModalButton(R.string.close) { dismiss() }
        close.applyTvModalButton()
        return context.tvModalColumn().apply {
            addView(binding.root, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addTvModalSection(close, 12)
        }
    }

    private fun updateTvLanguageLabel(button: Button) {
        val label = getString(R.string.language)
        val codes = binding.languageListSpinner.selectedLanguageCodes()
        button.text = if (codes.isEmpty()) label else "$label · $codes"
        button.maxLines = 1
        button.ellipsize = android.text.TextUtils.TruncateAt.END
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel.result.observe(viewLifecycleOwner) {
            downloadAdapter.setList(it)
            if (!useTvModal && it.isNotEmpty()) focusOnView(binding.scrollView)
        }
        viewModel.isApiLoading.observe(viewLifecycleOwner) {
            binding.subDownloadLoading.visibility = if (it) View.VISIBLE else View.GONE
        }

        viewModel.history.observe(viewLifecycleOwner) {
            historyAdapter.setList(it)
            viewModel.observableHistoryEmpty.set(if (it.isEmpty()) getString(R.string.no_sub_history) else "")
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        focusOnView(binding.scrollView)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(MEDIA_PATHS, uris)
        outState.putString(MEDIA_NAMES, names)
    }

    private fun focusOnView(scrollView: NestedScrollView) {
        scrollView.smoothScrollTo(0, 0)
    }

    companion object {
        fun newInstance(mediaUri: Uri, mediaTitles:String): SubtitleDownloaderDialogFragment {
            return SubtitleDownloaderDialogFragment().apply {
                arguments = bundleOf(MEDIA_PATHS to mediaUri, MEDIA_NAMES to mediaTitles)
            }
        }
    }
}

enum class SubDownloadDialogState {
    Download,
    History,
    Login
}
