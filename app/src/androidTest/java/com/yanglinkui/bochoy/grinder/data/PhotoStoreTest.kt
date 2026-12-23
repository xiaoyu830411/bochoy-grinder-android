package com.yanglinkui.bochoy.grinder.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStoreException
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoStoreTest {

    private lateinit var rootDir: File
    private lateinit var tempDir: File
    private lateinit var store: PhotoStore

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        tempDir = Files.createTempDirectory("bochoy-photo-src").toFile()
        rootDir = File(context.filesDir, "photo-store-test-${UUID.randomUUID()}")
        store = PhotoStore(rootDir)
    }

    @After
    fun tearDown() {
        rootDir.deleteRecursively()
        tempDir.deleteRecursively()
    }

    @Test
    fun beanPhotoDownscalesTo1600AndSavesUuidJpeg() = runTest {
        val id = UUID.randomUUID()
        val bytes = makeSolidJpeg(2400, 1200, Color.BLUE)
        val filename = store.saveBeanPhoto(id, bytes)

        assertEquals("$id.jpg", filename)
        val file = store.fileFor(PhotoStore.PhotoKind.Bean, filename)!!
        assertTrue(file.isFile)
        val decoded = BitmapFactory.decodeFile(file.path)!!
        assertEquals(1600, decoded.width)
        assertEquals(800, decoded.height)
        assertTrue(isBluish(decoded.getPixel(800, 400)))
    }

    @Test
    fun drinkPhotoDownscalesTo1024AndDoesNotUpscaleSmallImages() = runTest {
        val large = store.saveDrinkPhoto(UUID.randomUUID(), makeSolidJpeg(2048, 1024, Color.RED))
        val largeBitmap = BitmapFactory.decodeFile(store.fileFor(PhotoStore.PhotoKind.Drink, large)!!.path)!!
        assertEquals(1024, largeBitmap.width)
        assertEquals(512, largeBitmap.height)

        val small = store.saveDrinkPhoto(UUID.randomUUID(), makeSolidJpeg(320, 200, Color.GREEN))
        val smallBitmap = BitmapFactory.decodeFile(store.fileFor(PhotoStore.PhotoKind.Drink, small)!!.path)!!
        assertEquals(320, smallBitmap.width)
        assertEquals(200, smallBitmap.height)
    }

    @Test
    fun exifRotate90ProducesUprightSwappedDimensionsAndCorrectPixels() = runTest {
        // Raw sensor pixels: left half RED, right half BLUE, tagged rotate-90 CW.
        // Upright result: top half RED, bottom half BLUE, portrait dimensions.
        val source = Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(source)
        val paint = Paint()
        paint.color = Color.RED
        canvas.drawRect(0f, 0f, 1000f, 1000f, paint)
        paint.color = Color.BLUE
        canvas.drawRect(1000f, 0f, 2000f, 1000f, paint)
        val rawFile = File(tempDir, "oriented.jpg")
        rawFile.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        source.recycle()
        ExifInterface(rawFile).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val filename = store.saveDrinkPhoto(UUID.randomUUID(), rawFile.readBytes())
        val out = BitmapFactory.decodeFile(store.fileFor(PhotoStore.PhotoKind.Drink, filename)!!.path)!!
        assertEquals(512, out.width)
        assertEquals(1024, out.height)
        assertTrue("Top should be red, was ${Integer.toHexString(out.getPixel(256, 200))}", isReddish(out.getPixel(256, 200)))
        assertTrue("Bottom should be blue, was ${Integer.toHexString(out.getPixel(256, 824))}", isBluish(out.getPixel(256, 824)))
    }

    @Test
    fun exifRotate180FlipsPixelsUpright() = runTest {
        val source = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(source)
        val paint = Paint()
        paint.color = Color.RED
        canvas.drawRect(0f, 0f, 400f, 600f, paint)
        paint.color = Color.BLUE
        canvas.drawRect(400f, 0f, 800f, 600f, paint)
        val rawFile = File(tempDir, "rot180.jpg")
        rawFile.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        source.recycle()
        ExifInterface(rawFile).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_180.toString())
            saveAttributes()
        }

        val filename = store.saveBeanPhoto(UUID.randomUUID(), rawFile.readBytes())
        val out = BitmapFactory.decodeFile(store.fileFor(PhotoStore.PhotoKind.Bean, filename)!!.path)!!
        assertEquals(800, out.width)
        assertEquals(600, out.height)
        assertTrue(isBluish(out.getPixel(100, 300)))
        assertTrue(isReddish(out.getPixel(700, 300)))
    }

    @Test
    fun replacementOverwritesAtomicallyWithoutTempLeftoversAndDeleteRemovesFile() = runTest {
        val id = UUID.randomUUID()
        val first = store.saveBeanPhoto(id, makeSolidJpeg(400, 400, Color.RED))
        val second = store.saveBeanPhoto(id, makeSolidJpeg(400, 400, Color.BLUE))
        assertEquals(first, second)

        val dir = store.kindDirectory(PhotoStore.PhotoKind.Bean)
        assertEquals(listOf("$id.jpg"), dir.list()?.toList())
        val out = BitmapFactory.decodeFile(store.fileFor(PhotoStore.PhotoKind.Bean, second)!!.path)!!
        assertTrue(isBluish(out.getPixel(200, 200)))

        assertTrue(store.deleteBeanPhoto(second))
        assertFalse(store.exists(PhotoStore.PhotoKind.Bean, second))
    }

    @Test
    fun unsafeFilenamesAndInvalidImageBytesAreRejected() = runTest {
        assertEquals(null, store.fileFor(PhotoStore.PhotoKind.Bean, "../../etc/passwd"))
        assertEquals(null, store.fileFor(PhotoStore.PhotoKind.Bean, "../drink_photos/${UUID.randomUUID()}.jpg"))
        assertFalse(store.deleteBeanPhoto("../../secrets.jpg"))

        try {
            store.saveBeanPhoto(UUID.randomUUID(), "not an image".toByteArray())
            fail("Expected PhotoStoreException")
        } catch (expected: PhotoStoreException) {
            assertNotNull(expected.message)
        }
    }

    private fun makeSolidJpeg(width: Int, height: Int, color: Int): ByteArray {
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
