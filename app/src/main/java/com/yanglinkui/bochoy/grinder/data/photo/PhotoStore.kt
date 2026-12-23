package com.yanglinkui.bochoy.grinder.data.photo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PhotoStoreException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * App-private JPEG photo store for bean and drink images.
 *
 * - Bean images are capped at 1600 px on the longest edge.
 * - Drink images are capped at 1024 px on the longest edge.
 * - Decoding applies EXIF orientation before downscaling; JPEG quality is 0.82.
 * - Filenames are always `<uuid>.jpg` inside `rootDirectory/<kind>/`, preventing path traversal.
 * - Writes are atomic and replace any previous photo for the same entity.
 * - All disk and bitmap work runs on [ioDispatcher] (never the main thread).
 */
class PhotoStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    enum class PhotoKind(val directoryName: String, val maxDimension: Int) {
        Bean("bean_photos", 1600),
        Drink("drink_photos", 1024),
    }

    suspend fun saveBeanPhoto(beanId: UUID, data: ByteArray): String =
        save(PhotoKind.Bean, beanId, data)

    suspend fun saveDrinkPhoto(drinkId: UUID, data: ByteArray): String =
        save(PhotoKind.Drink, drinkId, data)

    suspend fun save(kind: PhotoKind, id: UUID, data: ByteArray): String = withContext(ioDispatcher) {
        require(data.isNotEmpty()) { "Image data must not be empty" }
        val filename = filenameFor(id)
        val directory = kindDirectory(kind)
        if (!directory.exists() && !directory.mkdirs()) {
            throw PhotoStoreException("Could not create photo directory: ${directory.path}")
        }
        val target = File(directory, filename)
        val temp = File(directory, "$filename.tmp")
        var bitmap: Bitmap? = null
        try {
            val decoded = decodeResizeAndCompress(data, kind.maxDimension)
            bitmap = decoded
            FileOutputStream(temp).use { output ->
                if (!decoded.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                    throw PhotoStoreException("JPEG compression failed")
                }
                output.flush()
                output.fd.sync()
            }
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
            filename
        } catch (e: PhotoStoreException) {
            temp.delete()
            throw e
        } catch (e: Exception) {
            temp.delete()
            throw PhotoStoreException("Failed to save ${kind.name} photo for $id", e)
        } finally {
            bitmap?.recycle()
        }
    }

    fun kindDirectory(kind: PhotoKind): File = File(rootDirectory, kind.directoryName)

    fun fileFor(kind: PhotoKind, filename: String?): File? {
        if (filename == null || !SAFE_FILENAME.matches(filename)) return null
        val directory = kindDirectory(kind)
        val candidate = File(directory, filename)
        return if (candidate.canonicalFile.parentFile == directory.canonicalFile) candidate else null
    }

    fun exists(kind: PhotoKind, filename: String?): Boolean =
        fileFor(kind, filename)?.isFile == true

    suspend fun delete(kind: PhotoKind, filename: String?): Boolean = withContext(ioDispatcher) {
        val file = fileFor(kind, filename) ?: return@withContext false
        !file.exists() || file.delete()
    }

    suspend fun deleteBeanPhoto(filename: String?): Boolean = delete(PhotoKind.Bean, filename)

    suspend fun deleteDrinkPhoto(filename: String?): Boolean = delete(PhotoKind.Drink, filename)

    /** Room invokes this only after an actual destructive schema upgrade, never on ordinary startup. */
    fun deleteAllForDestructiveUpgrade() {
        PhotoKind.entries.forEach { kind -> kindDirectory(kind).deleteRecursively() }
    }

    companion object {
        const val JPEG_QUALITY = 82
        private val SAFE_FILENAME = Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-" +
                "[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.jpg$",
        )

        fun filenameFor(id: UUID): String = "${id}.jpg"

        fun decodeResizeAndCompress(data: ByteArray, maxDimension: Int): Bitmap {
            val orientation = runCatching {
                ExifInterface(ByteArrayInputStream(data))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw PhotoStoreException("Unable to decode image bounds")
            }

            val transform = PhotoGeometry.exifTransform(orientation)
            val upright = if (transform.swapDimensions) {
                PhotoGeometry.ImageSize(bounds.outHeight, bounds.outWidth)
            } else {
                PhotoGeometry.ImageSize(bounds.outWidth, bounds.outHeight)
            }
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = PhotoGeometry.sampleSize(
                    bounds.outWidth,
                    bounds.outHeight,
                    maxDimension,
                )
            }
            val decoded = BitmapFactory.decodeByteArray(data, 0, data.size, decodeOptions)
                ?: throw PhotoStoreException("Unable to decode image bytes")

            var working = decoded
            if (transform.rotationDegrees != 0f || transform.scaleX != 1f || transform.scaleY != 1f) {
                val matrix = Matrix().apply {
                    postRotate(transform.rotationDegrees)
                    postScale(transform.scaleX, transform.scaleY)
                }
                val oriented = Bitmap.createBitmap(
                    working, 0, 0, working.width, working.height, matrix, true,
                )
                if (oriented !== working) {
                    working.recycle()
                    working = oriented
                }
            }
            val target = PhotoGeometry.scaledSize(
                upright.width,
                upright.height,
                maxDimension,
            )
            if (working.width != target.width || working.height != target.height) {
                val scaled = Bitmap.createScaledBitmap(working, target.width, target.height, true)
                if (scaled !== working) {
                    working.recycle()
                    working = scaled
                }
            }
            return working
        }

        /** Rounded target dimensions for tests/diagnostics. */
        fun targetSize(width: Int, height: Int, orientation: Int, maxDimension: Int): PhotoGeometry.ImageSize {
            val transform = PhotoGeometry.exifTransform(orientation)
            val w = if (transform.swapDimensions) height else width
            val h = if (transform.swapDimensions) width else height
            return PhotoGeometry.scaledSize(w, h, maxDimension)
        }
    }
}
