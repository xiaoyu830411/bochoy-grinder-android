package com.yanglinkui.bochoy.grinder.ui.drinks

import kotlin.math.min
import kotlin.math.roundToInt

/** Pure sizing rules for the square drink-image cropper. */
object DrinkCropGeometry {
    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 5f
    const val MAX_OUTPUT_PX = 1024

    fun clampZoom(zoom: Float): Float =
        if (zoom.isFinite()) zoom.coerceIn(MIN_ZOOM, MAX_ZOOM) else MIN_ZOOM

    fun viewportSide(availableWidth: Float, availableHeight: Float): Float =
        min(availableWidth, availableHeight).coerceAtLeast(0f)

    /**
     * Square JPEG edge length: capped at [maxOutputPx] and never upscales a smaller source crop.
     */
    fun outputSideForCrop(sourceCropSide: Float, maxOutputPx: Int = MAX_OUTPUT_PX): Int {
        require(maxOutputPx > 0) { "maxOutputPx must be positive" }
        if (!sourceCropSide.isFinite() || sourceCropSide <= 0f) return 1
        return min(maxOutputPx.toFloat(), sourceCropSide).roundToInt().coerceAtLeast(1)
    }
}
