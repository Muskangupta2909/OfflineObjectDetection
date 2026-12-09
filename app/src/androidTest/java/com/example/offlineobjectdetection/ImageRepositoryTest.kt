package com.example.offlineobjectdetection

import android.net.Uri
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.offlineobjectdetection.data.repository.ImageRepository
import com.example.offlineobjectdetection.data.repository.InvalidImageException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileNotFoundException

/** Image loading used by Photo Detection and Scan History: size limits, EXIF, cleanup, import. */
@RunWith(AndroidJUnit4::class)
class ImageRepositoryTest {

    private val dir = TestSupport.tempDir("images")
    private val cacheName = "image_repo_test_${System.nanoTime()}"
    private val repository = ImageRepository(TestSupport.appContext, cacheName)

    @After
    fun tearDown() {
        dir.deleteRecursively()
        File(TestSupport.appContext.cacheDir, cacheName).deleteRecursively()
    }

    private fun landscapeJpeg(name: String, width: Int = 1600, height: Int = 900, orientation: Int? = null): File {
        val file = TestSupport.writeJpeg(File(dir, name), TestSupport.solidBitmap(width, height, 0xFF336699.toInt()))
        if (orientation != null) ExifInterface(file.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString()); saveAttributes() }
        return file
    }

    @Test
    fun loadPreviewBitmap_limitsLongestSide() = runBlocking {
        val bitmap = repository.loadPreviewBitmap(landscapeJpeg("big.jpg", 4000, 3000), maxDimension = 1024)
        assertTrue("got ${bitmap.width}x${bitmap.height}", maxOf(bitmap.width, bitmap.height) <= 1024)
        assertEquals(4f / 3f, bitmap.width.toFloat() / bitmap.height, 0.02f)
    }

    @Test
    fun loadPreviewBitmap_smallImage_isNotUpscaled() = runBlocking {
        val bitmap = repository.loadPreviewBitmap(landscapeJpeg("small.jpg", 300, 200), maxDimension = 1024)
        assertEquals(300, bitmap.width)
        assertEquals(200, bitmap.height)
    }

    @Test
    fun loadPreviewBitmap_appliesExifRotation() = runBlocking {
        val upright = repository.loadPreviewBitmap(landscapeJpeg("r0.jpg", 800, 400, ExifInterface.ORIENTATION_NORMAL))
        assertTrue(upright.width > upright.height)
        for (orientation in listOf(ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_ROTATE_270)) {
            val rotated = repository.loadPreviewBitmap(landscapeJpeg("r$orientation.jpg", 800, 400, orientation))
            assertEquals("orientation $orientation", 400, rotated.width)
            assertEquals("orientation $orientation", 800, rotated.height)
        }
        val r180 = repository.loadPreviewBitmap(landscapeJpeg("r180.jpg", 800, 400, ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(800, r180.width)
    }

    @Test
    fun loadPreviewBitmap_missingFile_throwsFileNotFound() {
        assertThrows(FileNotFoundException::class.java) { runBlocking { repository.loadPreviewBitmap(File(dir, "gone.jpg")) } }
    }

    @Test
    fun loadPreviewBitmap_notAnImage_throwsInvalidImage() {
        val file = File(dir, "text.jpg").apply { writeText("hello") }
        assertThrows(InvalidImageException::class.java) { runBlocking { repository.loadPreviewBitmap(file) } }
    }

    @Test
    fun createCaptureFile_isInsideTheFlowsOwnCacheFolder() {
        val file = repository.createCaptureFile()
        assertEquals(File(TestSupport.appContext.cacheDir, cacheName), file.parentFile)
        assertTrue(file.name.endsWith(".jpg"))
    }

    @Test
    fun importFromGallery_copiesAReadableImage() = runBlocking {
        val source = landscapeJpeg("gallery_source.jpg")
        val imported = repository.importFromGallery(Uri.fromFile(source))
        assertTrue(imported.exists())
        assertEquals(source.length(), imported.length())
        assertEquals(File(TestSupport.appContext.cacheDir, cacheName), imported.parentFile)
    }

    @Test
    fun importFromGallery_rejectsNonImages_andLeavesNoFile() {
        val source = File(dir, "fake.jpg").apply { writeText("not an image") }
        assertThrows(InvalidImageException::class.java) { runBlocking { repository.importFromGallery(Uri.fromFile(source)) } }
        val leftovers = File(TestSupport.appContext.cacheDir, cacheName).listFiles().orEmpty()
        assertTrue("left behind: ${leftovers.map { it.name }}", leftovers.isEmpty())
    }

    @Test
    fun deleteOldImages_keepsTheKeptFile_andRecentFiles() = runBlocking {
        val old1 = repository.createCaptureFile().apply { writeText("a"); setLastModified(1_000) }
        Thread.sleep(2)
        val kept = repository.createCaptureFile().apply { writeText("b"); setLastModified(1_000) }
        Thread.sleep(2)
        val recent = repository.createCaptureFile().apply { writeText("c") }
        repository.deleteOldImages(keep = kept, olderThanMillis = System.currentTimeMillis() - 60_000)
        assertFalse(old1.exists())
        assertTrue(kept.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun deleteImage_isSafeForMissingFiles() = runBlocking {
        val file = repository.createCaptureFile().apply { writeText("x") }
        repository.deleteImage(file)
        assertFalse(file.exists())
        repository.deleteImage(file) // second call must not throw
    }
}
