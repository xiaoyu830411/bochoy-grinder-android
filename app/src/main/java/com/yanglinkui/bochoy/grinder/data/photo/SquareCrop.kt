package com.yanglinkui.bochoy.grinder.data.photo

/**
 * Pure geometry for the custom drink icon square cropper.
 *
 * Port of iOS `SquareCrop`: [zoom] is relative to the aspect-fill scale of [imageSize]
 * inside a square [viewport], and [Offset] is the on-screen pan translation in viewport
 * pixels. The source crop rectangle moves opposite to the pan offset.
 *
 * Pure Kotlin with no Android imports so the math is unit-testable on the JVM.
 */
object SquareCrop {
    data class Offset(val x: Float, val y: Float) {
        companion object {
            val Zero = Offset(0f, 0f)
        }
    }

    data class CropRect(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
    ) {
        val right: Float get() = x + width
        val bottom: Float get() = y + height
    }

    fun scale(imageSize: PhotoGeometry.ImageSize, viewport: Float, zoom: Float): Float {
        require(imageSize.width > 0 && imageSize.height > 0) { "Image dimensions must be positive" }
        require(viewport > 0f) { "Viewport must be positive" }
        require(zoom.isFinite()) { "Zoom must be finite" }
        return maxOf(viewport / imageSize.width, viewport / imageSize.height) * maxOf(1f, zoom)
    }

    /** Computes the source-image crop rect for an already-clamped [offset]. */
    fun cropRect(
        imageSize: PhotoGeometry.ImageSize,
        viewport: Float,
        zoom: Float,
        offset: Offset = Offset.Zero,
    ): CropRect {
        val scale = scale(imageSize, viewport, zoom)
        val side = viewport / scale
        return CropRect(
            x = (imageSize.width - side) / 2f - offset.x / scale,
            y = (imageSize.height - side) / 2f - offset.y / scale,
            width = side,
            height = side,
        )
    }

    /** Clamps a viewport-space pan offset so the image always covers the square viewport. */
    fun clampedOffset(
        offset: Offset,
        imageSize: PhotoGeometry.ImageSize,
        viewport: Float,
        zoom: Float,
    ): Offset {
        val scale = scale(imageSize, viewport, zoom)
        val maximumX = maxOf(0f, (imageSize.width * scale - viewport) / 2f)
        val maximumY = maxOf(0f, (imageSize.height * scale - viewport) / 2f)
        return Offset(
            x = offset.x.coerceIn(-maximumX, maximumX).normalizeZero(),
            y = offset.y.coerceIn(-maximumY, maximumY).normalizeZero(),
        )
    }

    /** Clamps [offset] and returns the resulting source-image crop rect. */
    fun clampedCropRect(
        imageSize: PhotoGeometry.ImageSize,
        viewport: Float,
        zoom: Float,
        offset: Offset = Offset.Zero,
    ): CropRect = cropRect(imageSize, viewport, zoom, clampedOffset(offset, imageSize, viewport, zoom))

    private fun Float.normalizeZero(): Float = if (this == 0f) 0f else this
}
