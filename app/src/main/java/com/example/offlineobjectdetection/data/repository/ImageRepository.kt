package com.example.offlineobjectdetection.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** The file is not a readable image. */
class InvalidImageException(message: String) : IOException(message)

/**
 * Stores and reads the images used by the app.
 *
 * All images live in the app-specific cache directory (`cache/<directoryName>`). Nothing is
 * written to shared storage, so no storage permission is needed, and nothing leaves the device.
 * Every blocking operation runs on [Dispatchers.IO].
 *
 * @param directoryName a separate folder per image flow, so one flow's cleanup never deletes
 * another flow's images.
 */
class ImageRepository(
    context: Context,
    directoryName: String = CAMERA_FLOW_DIRECTORY,
) {

    private val appContext = context.applicationContext
    private val imagesDir = File(appContext.cacheDir, directoryName)

    /** Creates an empty file for CameraX to write a captured photo into. */
    fun createCaptureFile(): File {
        imagesDir.mkdirs()
        return File(imagesDir, "capture_${System.currentTimeMillis()}.jpg")
    }

    /**
     * Copies an image picked from the gallery into the app cache and checks that it decodes.
     *
     * @throws InvalidImageException if the content is not a readable image.
     * @throws IOException if the content can't be read.
     */
    suspend fun importFromGallery(uri: Uri): File = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        val extension = resolver.getType(uri)
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?: "img"

        imagesDir.mkdirs()
        val target = File(imagesDir, "gallery_${System.currentTimeMillis()}.$extension")
        try {
            val input = resolver.openInputStream(uri)
                ?: throw FileNotFoundException("Could not open $uri")
            input.use { source ->
                target.outputStream().use { destination -> source.copyTo(destination) }
            }
            readImageSize(target)
            target
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    /**
     * Decodes an image for display, scaled down so its longest side is at most [maxDimension]
     * pixels and rotated according to its EXIF orientation.
     *
     * @throws FileNotFoundException if the file no longer exists.
     * @throws InvalidImageException if the file is not a readable image.
     */
    suspend fun loadPreviewBitmap(file: File, maxDimension: Int = DEFAULT_MAX_DIMENSION): Bitmap =
        withContext(Dispatchers.IO) {
            if (!file.exists()) throw FileNotFoundException("Image file is missing: ${file.name}")

            val (width, height) = readImageSize(file)
            val options = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(width, height, maxDimension)
            }
            val bitmap = BitmapFactory.decodeFile(file.path, options)
                ?: throw InvalidImageException("Could not decode ${file.name}")
            applyExifOrientation(file, bitmap)
        }

    /** Deletes an image file. Safe to call for files that no longer exist. */
    suspend fun deleteImage(file: File) {
        withContext(Dispatchers.IO) { file.delete() }
    }

    /**
     * Deletes leftover images from earlier sessions.
     *
     * @param keep a file to keep, for example an image restored after the app was restarted.
     * @param olderThanMillis only files last modified before this time are deleted, so a photo
     * being captured right now is never removed.
     */
    suspend fun deleteOldImages(keep: File?, olderThanMillis: Long) {
        withContext(Dispatchers.IO) {
            imagesDir.listFiles()
                ?.filter { it.isFile && it != keep && it.lastModified() < olderThanMillis }
                ?.forEach { it.delete() }
        }
    }

    /** Returns the image's width and height, or throws if the file isn't a readable image. */
    private fun readImageSize(file: File): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw InvalidImageException("Not a readable image: ${file.name}")
        }
        return bounds.outWidth to bounds.outHeight
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        while (width / sampleSize > maxDimension || height / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        return sampleSize
    }

    /** Rotates or mirrors the bitmap so it appears upright, as described by its EXIF data. */
    private fun applyExifOrientation(file: File, bitmap: Bitmap): Bitmap {
        val orientation = try {
            ExifInterface(file.path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } catch (e: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }

        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }

    companion object {
        /** Camera flow (capture and its gallery button). Same folder as before. */
        const val CAMERA_FLOW_DIRECTORY = "images"

        /** Image Detection flow opened from the home screen. */
        const val GALLERY_FLOW_DIRECTORY = "gallery_images"

        private const val DEFAULT_MAX_DIMENSION = 2048
    }
}
