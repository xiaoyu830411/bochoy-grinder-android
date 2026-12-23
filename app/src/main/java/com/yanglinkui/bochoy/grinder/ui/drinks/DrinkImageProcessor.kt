package com.yanglinkui.bochoy.grinder.ui.drinks

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.yanglinkui.bochoy.grinder.data.photo.PhotoGeometry
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.data.photo.SquareCrop
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodes gallery / camera bytes safely (bounds check, power-of-two sampling, EXIF orientation,
 * downscaling) and renders the user's square crop to JPEG bytes for [com.yanglinkui.bochoy.grinder.domain.DrinkIconDraft.PendingCustom].
 */
object DrinkImageProcessor {
    const val PREVIEW_MAX_DIMENSION = 2048
    const val CROP_JPEG_QUALITY = 90

    suspend fun decodeUpright(
        data: ByteArray,
        maxDimension: Int = PREVIEW_MAX_DIMENSION,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Bitmap = withContext(ioDispatcher) {
        require(data.isNotEmpty()) { "Image data must not be empty" }
        PhotoStore.decodeResizeAndCompress(data, maxDimension)
    }

    suspend fun renderSquareJpeg(
        upright: Bitmap,
        viewportPx: Float,
        zoom: Float,
        offset: SquareCrop.Offset,
        maxOutputPx: Int = DrinkCropGeometry.MAX_OUTPUT_PX,
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
    ): ByteArray = withContext(dispatcher) {
        require(viewportPx > 0f) { "Viewport must be positive" }
        val imageSize = PhotoGeometry.ImageSize(upright.width, upright.height)
        val crop = SquareCrop.clampedCropRect(imageSize, viewportPx, zoom, offset)

        // Guard against sub-pixel floating point overflow at image edges.
        val left = crop.x.coerceIn(0f, (upright.width - 1).coerceAtLeast(0).toFloat())
        val top = crop.y.coerceIn(0f, (upright.height - 1).coerceAtLeast(0).toFloat())
        val right = crop.right.coerceIn(left + 1f, upright.width.toFloat())
        val bottom = crop.bottom.coerceIn(top + 1f, upright.height.toFloat())
        val outputSide = DrinkCropGeometry.outputSideForCrop(right - left, maxOutputPx)

        val output = Bitmap.createBitmap(outputSide, outputSide, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            canvas.drawColor(Color.WHITE)
            val src = android.graphics.Rect()
            RectF(left, top, right, bottom).roundOut(src)
            val dst = android.graphics.Rect(0, 0, outputSide, outputSide)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(upright, src, dst, paint)

            val stream = ByteArrayOutputStream()
            if (!output.compress(Bitmap.CompressFormat.JPEG, CROP_JPEG_QUALITY, stream)) {
                throw IllegalStateException("Failed to encode cropped drink image")
            }
            stream.toByteArray()
        } finally {
            output.recycle()
        }
    }
}
