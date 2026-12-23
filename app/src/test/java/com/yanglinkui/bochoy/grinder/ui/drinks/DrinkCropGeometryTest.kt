package com.yanglinkui.bochoy.grinder.ui.drinks

import org.junit.Assert.assertEquals
import org.junit.Test

class DrinkCropGeometryTest {

    @Test
    fun clampZoomEnforcesOneToFiveAndHandlesNonFinite() {
        assertEquals(1f, DrinkCropGeometry.clampZoom(0.4f), 0f)
        assertEquals(1f, DrinkCropGeometry.clampZoom(1f), 0f)
        assertEquals(3.2f, DrinkCropGeometry.clampZoom(3.2f), 0f)
        assertEquals(5f, DrinkCropGeometry.clampZoom(12f), 0f)
        assertEquals(1f, DrinkCropGeometry.clampZoom(Float.NaN), 0f)
        assertEquals(1f, DrinkCropGeometry.clampZoom(Float.POSITIVE_INFINITY), 0f)
    }

    @Test
    fun viewportSideUsesSmallerConstraint() {
        assertEquals(300f, DrinkCropGeometry.viewportSide(300f, 640f), 0f)
        assertEquals(240f, DrinkCropGeometry.viewportSide(500f, 240f), 0f)
        assertEquals(0f, DrinkCropGeometry.viewportSide(-10f, 200f), 0f)
    }

    @Test
    fun outputSideCapsAt1024AndNeverUpscalesSmallCrop() {
        assertEquals(1024, DrinkCropGeometry.outputSideForCrop(2400f))
        assertEquals(1024, DrinkCropGeometry.outputSideForCrop(1024f))
        assertEquals(180, DrinkCropGeometry.outputSideForCrop(180f))
        assertEquals(1, DrinkCropGeometry.outputSideForCrop(0f))
        assertEquals(1, DrinkCropGeometry.outputSideForCrop(Float.NaN))
    }
}
