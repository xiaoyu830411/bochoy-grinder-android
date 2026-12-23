package com.yanglinkui.bochoy.grinder.data.photo

/** Pure image sizing and EXIF orientation math (unit-testable on the JVM). */
object PhotoGeometry {
    data class ImageSize(val width: Int, val height: Int) {
        val maxDimension: Int get() = maxOf(width, height)
    }

    data class ExifTransform(
        val rotationDegrees: Float,
        val scaleX: Float,
        val scaleY: Float,
        val swapDimensions: Boolean,
    )

    /** Downscales proportionally so the longest edge is `<= maxDimension`; never upscales. */
    fun scaledSize(width: Int, height: Int, maxDimension: Int): ImageSize {
        require(width > 0 && height > 0) { "Image dimensions must be positive" }
        require(maxDimension > 0) { "maxDimension must be positive" }
        val scale = minOf(1.0, maxDimension.toDouble() / maxOf(width, height))
        return ImageSize(
            width = (width * scale).toInt().coerceAtLeast(1),
            height = (height * scale).toInt().coerceAtLeast(1),
        )
    }

    /** Largest power-of-two sample size that keeps both dimensions >= [maxDimension]. */
    fun sampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sample = 1
        while (maxOf(width / (sample * 2), height / (sample * 2)) >= maxDimension) {
            sample *= 2
        }
        return sample
    }

    /** Maps EXIF orientation (1..8) to an Android Matrix rotation + flip recipe. */
    fun exifTransform(orientation: Int): ExifTransform = when (orientation) {
        2 -> ExifTransform(0f, -1f, 1f, swapDimensions = false)
        3 -> ExifTransform(180f, 1f, 1f, swapDimensions = false)
        4 -> ExifTransform(180f, -1f, 1f, swapDimensions = false)
        5 -> ExifTransform(90f, -1f, 1f, swapDimensions = true)
        6 -> ExifTransform(90f, 1f, 1f, swapDimensions = true)
        7 -> ExifTransform(-90f, -1f, 1f, swapDimensions = true)
        8 -> ExifTransform(-90f, 1f, 1f, swapDimensions = true)
        else -> ExifTransform(0f, 1f, 1f, swapDimensions = false)
    }
}
