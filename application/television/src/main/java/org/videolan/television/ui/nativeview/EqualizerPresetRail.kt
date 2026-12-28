package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.content.Context
import android.view.ViewGroup
import android.widget.TextView
import androidx.leanback.widget.HorizontalGridView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys

internal data class EqualizerPresetChip(val id: Long, val label: String, val selected: Boolean)

internal class EqualizerPresetRail(context: Context) : HorizontalGridView(context) {
    var onSelect: (Long) -> Unit = {}
    var onManage: (Long) -> Unit = {}
    var goUp: () -> Boolean = { false }
    var goDown: () -> Boolean = { false }
    private val keys = TvEdgeKeys()

    private class ChipHolder(val button: TextView) : RecyclerView.ViewHolder(button)

    private val chips = object : ListAdapter<EqualizerPresetChip, ChipHolder>(
        object : DiffUtil.ItemCallback<EqualizerPresetChip>() {
            override fun areItemsTheSame(old: EqualizerPresetChip, new: EqualizerPresetChip) = old.id == new.id
            override fun areContentsTheSame(old: EqualizerPresetChip, new: EqualizerPresetChip) = old == new
        },
    ) {
        init { setHasStableIds(true) }

        override fun getItemId(position: Int) = getItem(position).id

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChipHolder {
            val chip = context.cinemaButton("") {}.apply {
                background = CinemaStyle.button(context, radius = 24f, focusable = true)
                maxWidth = context.dp(200)
                layoutParams = parent.cinemaChildParams(ViewGroup.LayoutParams.WRAP_CONTENT, context.dp(38))
            }
            return ChipHolder(chip)
        }

        override fun onBindViewHolder(holder: ChipHolder, position: Int) {
            val preset = getItem(position)
            holder.button.apply {
                text = preset.label
                isActivated = preset.selected
                isSelected = preset.selected
                setTextColor(TvFrostedGlass.buttonText(if (preset.selected) CinemaStyle.AccentLight else CinemaStyle.Text))
                setOnClickListener { onSelect(preset.id) }
                setOnLongClickListener {
                    onManage(preset.id)
                    true
                }
            }
        }
    }

    init {
        setNumRows(1)
        setRowHeight(context.dp(38))
        horizontalSpacing = context.dp(8)
        configureCinemaHorizontalAlignment()
        setPaddingRelative(context.dp(4), context.dp(3), context.dp(4), context.dp(3))
        itemAnimator = null
        adapter = chips
        setOnKeyInterceptListener { event ->
            keys.intercept(event) { direction ->
                when (direction) {
                    TvEdgeDirection.Up -> goUp()
                    TvEdgeDirection.Down -> goDown()
                    else -> false
                }
            }
        }
    }

    fun render(items: List<EqualizerPresetChip>) {
        chips.submitList(items) {
            if (!hasFocus()) {
                val index = items.indexOfFirst { it.selected }
                if (index >= 0 && selectedPosition != index) setSelectedPosition(index)
            }
        }
    }

    fun focusPreset(): Boolean {
        if (chips.itemCount == 0) return false
        val holder = findViewHolderForAdapterPosition(selectedPosition.coerceAtLeast(0))
        return holder?.itemView?.requestFocus() == true || requestFocus()
    }
}
