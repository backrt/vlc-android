package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Test

class CinemaSwitchGeometryTest {
    @Test
    fun trackAndThumbLeaveThreeDpAboveAndBelowTheCircle() {
        assertEquals(48, CinemaSwitchGeometry.TrackWidthDp)
        assertEquals(28, CinemaSwitchGeometry.TrackHeightDp)
        assertEquals(22, CinemaSwitchGeometry.ThumbDiameterDp)
        assertEquals(3, (CinemaSwitchGeometry.TrackHeightDp - CinemaSwitchGeometry.ThumbDiameterDp) / 2)
        assertEquals(16, CinemaSwitchGeometry.LabelGapDp)
    }

    @Test
    fun thumbMovesFromTheLeftInsetToTheRightInsetThroughTheMiddle() {
        val radius = CinemaSwitchGeometry.ThumbDiameterDp / 2f
        assertEquals(3f, CinemaSwitchGeometry.thumbCenterXDp(0f) - radius, 0f)
        assertEquals(24f, CinemaSwitchGeometry.thumbCenterXDp(.5f), 0f)
        assertEquals(45f, CinemaSwitchGeometry.thumbCenterXDp(1f) + radius, 0f)
    }
}
