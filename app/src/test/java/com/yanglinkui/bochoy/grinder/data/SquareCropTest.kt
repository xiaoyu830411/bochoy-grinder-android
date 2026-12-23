package com.yanglinkui.bochoy.grinder.data

import com.yanglinkui.bochoy.grinder.data.photo.PhotoGeometry
import com.yanglinkui.bochoy.grinder.data.photo.SquareCrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SquareCropTest {

    private val landscape = PhotoGeometry.ImageSize(1000, 500)
    private val portrait = PhotoGeometry.ImageSize(500, 1000)

    @Test
    fun `landscape initial crop is centered square`() {
        val rect = SquareCrop.cropRect(landscape, viewport = 300f, zoom = 1f, offset = SquareCrop.Offset.Zero)
        assertRect(rect, x = 250f, y = 0f, side = 500f)
    }

    @Test
    fun `zoomed crop uses smaller centered source rect`() {
        val rect = SquareCrop.cropRect(landscape, viewport = 300f, zoom = 2f, offset = SquareCrop.Offset.Zero)
        assertRect(rect, x = 375f, y = 125f, side = 250f)
    }

    @Test
    fun `panned crop moves opposite to image offset`() {
        val rect = SquareCrop.cropRect(
            landscape,
            viewport = 300f,
            zoom = 2f,
            offset = SquareCrop.Offset(120f, -60f),
        )
        assertRect(rect, x = 275f, y = 175f, side = 250f)
    }

    @Test
    fun `pan offset is clamped to keep image covering square`() {
        val offset = SquareCrop.clampedOffset(
            SquareCrop.Offset(500f, 100f),
            imageSize = landscape,
            viewport = 300f,
            zoom = 1f,
        )
        assertEquals(SquareCrop.Offset(150f, 0f), offset)

        val negative = SquareCrop.clampedOffset(
            SquareCrop.Offset(-500f, -100f),
            imageSize = landscape,
            viewport = 300f,
            zoom = 1f,
        )
        assertEquals(SquareCrop.Offset(-150f, 0f), negative)
    }

    @Test
    fun `zoom below one is treated as aspect fill`() {
        assertEquals(
            SquareCrop.cropRect(landscape, 300f, 1f, SquareCrop.Offset.Zero),
            SquareCrop.cropRect(landscape, 300f, 0.5f, SquareCrop.Offset.Zero),
        )
    }

    @Test
    fun `clamped crop rect stays within portrait bounds`() {
        val rect = SquareCrop.clampedCropRect(
            portrait,
            viewport = 300f,
            zoom = 1f,
            offset = SquareCrop.Offset(0f, -10_000f),
        )
        assertRect(rect, x = 0f, y = 500f, side = 500f)
        assertEquals(0f, rect.x, 1e-4f)
        assertEquals(1000f, rect.bottom, 1e-4f)
    }

    @Test
    fun `invalid dimensions are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            SquareCrop.cropRect(PhotoGeometry.ImageSize(0, 500), 300f, 1f)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SquareCrop.cropRect(landscape, 0f, 1f)
        }
    }

    private fun assertRect(rect: SquareCrop.CropRect, x: Float, y: Float, side: Float) {
        assertEquals(x, rect.x, 1e-3f)
        assertEquals(y, rect.y, 1e-3f)
        assertEquals(side, rect.width, 1e-3f)
        assertEquals(side, rect.height, 1e-3f)
    }
}
