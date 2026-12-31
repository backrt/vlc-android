package org.videolan.vlc.gui.dialogs

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.SendChannel
import org.videolan.vlc.R
import org.videolan.vlc.databinding.SubtitleDownloadItemBinding
import org.videolan.vlc.gui.applyTvModalBody
import org.videolan.vlc.gui.applyTvModalListRow
import org.videolan.vlc.gui.tvModalRowInk
import org.videolan.vlc.gui.styleTvModalControls
import org.videolan.vlc.gui.view.drawerPx
import java.util.Locale

internal class SubtitlesAdapter(
    private val eventActor: SendChannel<SubtitleEvent>,
    private val tvModalRows: Boolean,
) : RecyclerView.Adapter<SubtitlesAdapter.ViewHolder>() {
    var dataset: List<SubtitleItem>? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = SubtitleDownloadItemBinding.inflate(inflater, parent, false )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = dataset?.get(position)
        holder.bind(item)
    }

    fun setList(list: List<SubtitleItem>?) {
        dataset = list
        notifyDataSetChanged()
    }

    override fun getItemCount() = dataset?.size ?: 0

    @OptIn(ExperimentalCoroutinesApi::class)
    inner class ViewHolder(val binding: SubtitleDownloadItemBinding) : RecyclerView.ViewHolder(binding.root) {

        init {
            itemView.setOnClickListener {
                dataset?.getOrNull(bindingAdapterPosition)?.let {
                    if(!eventActor.isClosedForSend)
                        eventActor.trySend(SubtitleClick(it)) }
            }
            itemView.setOnLongClickListener {
                dataset?.getOrNull(bindingAdapterPosition)?.let {
                    if(!eventActor.isClosedForSend)
                        eventActor.trySend(SubtitleLongClick(it))
                }
                true
            }
            if (tvModalRows) {
                val context = itemView.context
                val accent = context.tvModalRowInk(context.getColor(R.color.tv_player_copper))
                itemView.applyTvModalListRow()
                itemView.minimumHeight = context.drawerPx(76)
                itemView.nextFocusRightId = View.NO_ID
                itemView.nextFocusForwardId = View.NO_ID
                binding.downloadSub.background = null
                binding.downloadSub.isDuplicateParentStateEnabled = true
                binding.downloadSub.imageTintList = accent
                binding.loading.styleTvModalControls()
                binding.subTitle.textSize = 18f
                binding.subTitle.maxLines = 2
                binding.subTitle.ellipsize = android.text.TextUtils.TruncateAt.END
                binding.language.applyTvModalBody()
                binding.textView39.setTextColor(context.getColor(R.color.tv_player_text_muted))
                binding.textView10.setTextColor(context.getColor(R.color.tv_player_danger))
                listOf(binding.subTitle, binding.language, binding.textView39, binding.textView10).forEach {
                    it.isDuplicateParentStateEnabled = true
                    it.setTextColor(context.tvModalRowInk(it.currentTextColor))
                }
                binding.view3.visibility = View.GONE
                listOf(binding.star1, binding.star2, binding.star3, binding.star4, binding.star5).forEach {
                    it.isDuplicateParentStateEnabled = true
                    it.imageTintList = accent
                }
            }
        }

        fun bind(subtitleItem: SubtitleItem?) {
            binding.subtitleItem = subtitleItem
            if (!tvModalRows) binding.downloadSub.setOnClickListener { itemView.performClick() }
            binding.executePendingBindings()
            if (tvModalRows) {
                binding.downloadSub.isFocusable = false
                itemView.isSelected = subtitleItem?.state == State.Downloaded
            }

            val context = binding.root.context
            val downloadString = context.getString(when(subtitleItem?.state) {
                State.Downloaded ->R.string.downloaded
                State.NotDownloaded ->R.string.not_downloaded
                else -> R.string.downloading
            })
            itemView.contentDescription = buildString {
                append(context.getString(
                    R.string.talkback_subtitle_dowload_item,
                    Locale(subtitleItem?.subLanguageID ?: "").displayLanguage,
                    downloadString,
                    subtitleItem?.movieReleaseName ?: ""
                ))
                if (subtitleItem?.hearingImpaired == true) append(". ").append((context.getString(R.string.sub_result_by_name_hearing_impaired)))
            }
        }
    }
}

sealed class SubtitleEvent
class SubtitleClick(val item: SubtitleItem) : SubtitleEvent()
class SubtitleLongClick(val item: SubtitleItem) : SubtitleEvent()
