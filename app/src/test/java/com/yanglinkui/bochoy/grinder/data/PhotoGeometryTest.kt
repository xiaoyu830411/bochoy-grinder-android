package com.yanglinkui.bochoy.grinder.data

import com.yanglinkui.bochoy.grinder.data.photo.PhotoGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoGeometryTest {

    @Test
    fun `scaledSize caps longest edge preserves aspect and never upscales`() {
        assertEquals(PhotoGeometry.ImageSize(1600, 800), PhotoGeometry.scaledSize(2400, 1200, 1600))
        assertEquals(PhotoGeometry.ImageSize(512, 1024), PhotoGeometry.scaledSize(1000, 2000, 1024))
        assertEquals(PhotoGeometry.ImageSize(800, 600), PhotoGeometry.scaledSize(800, 600, 1600))
        assertEquals(PhotoGeometry.ImageSize(1, 1), PhotoGeometry.scaledSize(10, 1, 1))
    }

    @Test
    fun `sampleSize picks power of two`() {
        assertEquals(1, PhotoGeometry.sampleSize(1000, 800, 1024))
        assertEquals(2, PhotoGeometry.sampleSize(2400, 1200, 1024))
        assertEquals(4, PhotoGeometry.sampleSize(8000, 6000, 1600))
    }

    @Test
    fun `all eight EXIF orientations have deterministic transforms`() {
        for (orientation in 1..8) {
            val t = PhotoGeometry.exifTransform(orientation)
            assertEquals(orientation >= 5, t.swapDimensions)
            if (t.swapDimensions) {
                assertEquals(
                    PhotoGeometry.ImageSize(50, 100),
                    PhotoGeometry.scaledSize(100, 50, 100).let { PhotoGeometry.ImageSize(it.height, it.width) },
                )
            }
        }
        assertEquals(0f, PhotoGeometry.exifTransform(1).rotationDegrees)
        assertEquals(90f, PhotoGeometry.exifTransform(6).rotationDegrees)
        assertEquals(180f, PhotoGeometry.exifTransform(3).rotationDegrees)
        assertEquals(-90f, PhotoGeometry.exifTransform(8).rotationDegrees)
        assertEquals(-1f, PhotoGeometry.exifTransform(2).scaleX)
    }
}
