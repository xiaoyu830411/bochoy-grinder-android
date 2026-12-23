package com.yanglinkui.bochoy.grinder.ui.drinks

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.data.photo.SquareCrop
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrinkImageProcessorTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("drink-image-processor").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun decodeUprightHonorsExifRotate90() = runTest {
        val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = Color.RED
        canvas.drawRect(0f, 0f, 400f, 600f, paint)
        paint.color = Color.BLUE
        canvas.drawRect(400f, 0f, 800f, 600f, paint)
        val rawFile = File(tempDir, "rot90.jpg")
        rawFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bitmap.recycle()
        ExifInterface(rawFile).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val upright = DrinkImageProcessor.decodeUpright(rawFile.readBytes(), maxDimension = 2048)
        try {
            assertEquals(600, upright.width)
            assertEquals(800, upright.height)
            assertTrue("Top should be red after 90 CW rotation", isReddish(upright.getPixel(300, 100)))
            assertTrue("Bottom should be blue after 90 CW rotation", isBluish(upright.getPixel(300, 700)))
        } finally {
            upright.recycle()
        }
    }

    @Test
    fun decodeUprightDownsamplesHugeImageToPreviewCap() = runTest {
        val bytes = solidJpeg(4000, 2400, Color.GREEN)
        val upright = DrinkImageProcessor.decodeUpright(bytes, maxDimension = 2048)
        try {
            assertEquals(2048, upright.width)
            assertEquals(1228, upright.height)
        } finally {
            upright.recycle()
        }
    }

    @Test
    fun renderSquareJpegCapsLargeCropAt1024AndDoesNotUpscaleSmallCrop() = runTest {
        val large = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        Canvas(large).drawColor(Color.RED)
        val largeJpeg = DrinkImageProcessor.renderSquareJpeg(
            upright = large,
            viewportPx = 300f,
            zoom = 1f,
            offset = SquareCrop.Offset.Zero,
        )
        large.recycle()

        val decodedLarge = BitmapFactory.decodeByteArray(largeJpeg, 0, largeJpeg.size)!!
        try {
            assertEquals(1024, decodedLarge.width)
            assertEquals(1024, decodedLarge.height)
        } finally {
            decodedLarge.recycle()
        }

        val small = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        Canvas(small).drawColor(Color.BLUE)
        val smallJpeg = DrinkImageProcessor.renderSquareJpeg(
            upright = small,
            viewportPx = 300f,
            zoom = 1f,
            offset = SquareCrop.Offset.Zero,
        )
        small.recycle()

        val decodedSmall = BitmapFactory.decodeByteArray(smallJpeg, 0, smallJpeg.size)!!
        try {
            assertEquals(180, decodedSmall.width)
            assertEquals(180, decodedSmall.height)
        } finally {
            decodedSmall.recycle()
        }
    }

    @Test
    fun renderSquareJpegHonorsPanOffset() = runTest {
        val bitmap = Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = Color.RED
        canvas.drawRect(0f, 0f, 800f, 800f, paint)
        paint.color = Color.BLUE
        canvas.drawRect(800f, 0f, 1600f, 800f, paint)

        // Scale = 400/800 = 0.5; max pan X = (1600*0.5 - 400)/2 = 200.
        val leftCrop = DrinkImageProcessor.renderSquareJpeg(
            upright = bitmap,
            viewportPx = 400f,
            zoom = 1f,
            offset = SquareCrop.Offset(200f, 0f),
        )
        val rightCrop = DrinkImageProcessor.renderSquareJpeg(
            upright = bitmap,
            viewportPx = 400f,
            zoom = 1f,
            offset = SquareCrop.Offset(-200f, 0f),
        )
        bitmap.recycle()

        val left = BitmapFactory.decodeByteArray(leftCrop, 0, leftCrop.size)!!
        val right = BitmapFactory.decodeByteArray(rightCrop, 0, rightCrop.size)!!
        try {
            assertTrue(isReddish(left.getPixel(200, 200)))
            assertTrue(isBluish(right.getPixel(200, 200)))
        } finally {
            left.recycle()
            right.recycle()
        }
    }

    @Test
    fun cameraCaptureFileIsExposedThroughExistingFileProvider() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = createDrinkCameraCaptureFile(context)
        try {
            val bytes = solidJpeg(64, 64, Color.CYAN)
            file.writeBytes(bytes)
            val uri = drinkCameraCaptureUri(context, file)
            assertEquals("content", uri.scheme)
            assertEquals("${context.packageName}.fileprovider", uri.authority)
            val readBack = readImageBytesSafely(context.contentResolver, uri)
            assertEquals(bytes.size, readBack?.size)
        } finally {
            file.delete()
        }
    }

    @Test(expected = com.yanglinkui.bochoy.grinder.data.photo.PhotoStoreException::class)
    fun readBoundedBytesRejectsOversizedStream() {
        val stream = java.io.ByteArrayInputStream(ByteArray(1024))
        readBoundedBytes(stream, maxBytes = 512)
    }

    private fun solidJpeg(width: Int, height: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(color)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun isReddish(pixel: Int): Boolean =
        Color.red(pixel) > 180 && Color.blue(pixel) < 80 && Color.green(pixel) < 80

    private fun isBluish(pixel: Int): Boolean =
        Color.blue(pixel) > 180 && Color.red(pixel) < 80 && Color.green(pixel) < 80
}
