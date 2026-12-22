package org.videolan.television.ui.compose.composable.components

import org.junit.Assert.assertEquals
import org.junit.Test

class CinemaSwitchGeometryTest {
    @Test
    fun trackAndThumbLeaveThreeDpAboveAndBelowTheCircle() {
        assertEquals(44, CinemaSwitchGeometry.TrackWidthDp)
        assertEquals(24, CinemaSwitchGeometry.TrackHeightDp)
        assertEquals(18, CinemaSwitchGeometry.ThumbDiameterDp)
        assertEquals(3, (CinemaSwitchGeometry.TrackHeightDp - CinemaSwitchGeometry.ThumbDiameterDp) / 2)
        assertEquals(16, CinemaSwitchGeometry.LabelGapDp)
    }

    @Test
    fun thumbMovesFromTheLeftInsetToTheRightInsetThroughTheMiddle() {
        val radius = CinemaSwitchGeometry.ThumbDiameterDp / 2f
        assertEquals(3f, CinemaSwitchGeometry.thumbCenterXDp(0f) - radius, 0f)
        assertEquals(22f, CinemaSwitchGeometry.thumbCenterXDp(.5f), 0f)
        assertEquals(41f, CinemaSwitchGeometry.thumbCenterXDp(1f) + radius, 0f)
    }
}
