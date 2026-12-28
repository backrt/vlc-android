package org.videolan.television.ui.nativeview

import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.HorizontalGridView

// Room for scaled cards and the edge bump on pages without a shelf inset.
internal const val CinemaShelfSideGutter = 14f

internal fun HorizontalGridView.configureCinemaHorizontalAlignment() {
    windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
    windowAlignmentOffset = 0
    windowAlignmentOffsetPercent = 50f
    itemAlignmentOffset = 0
    itemAlignmentOffsetPercent = 50f
    isItemAlignmentOffsetWithPadding = false
    setWindowAlignmentPreferKeyLineOverLowEdge(false)
    setWindowAlignmentPreferKeyLineOverHighEdge(false)
    focusScrollStrategy = BaseGridView.FOCUS_SCROLL_ALIGNED
    clipToPadding = false
    clipChildren = false
}
