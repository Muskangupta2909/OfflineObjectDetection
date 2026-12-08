package com.example.offlineobjectdetection

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.offlineobjectdetection.data.local.ScanHistoryDatabase
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.data.model.ScannedObject
import com.example.offlineobjectdetection.data.repository.ImageRepository
import com.example.offlineobjectdetection.data.repository.ScanHistoryRepository
import com.example.offlineobjectdetection.presentation.viewmodel.ScanDetailUiState
import com.example.offlineobjectdetection.presentation.viewmodel.ScanDetailViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Scan history database and repository on a real device: Room, image files in internal
 * storage, search, delete, clear-all, duplicates, missing files and persistence.
 * Uses its own database and folders; never touches the app's real history.
 */
@RunWith(AndroidJUnit4::class)
class ScanHistoryRepositoryTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val root = File(context.cacheDir, "history_test").apply { deleteRecursively(); mkdirs() }
    private val dbName = "scan_history_test.db"
    private lateinit var db: ScanHistoryDatabase
    private lateinit var repository: ScanHistoryRepository
    private var now = 1_000_000L

    @Before
    fun setUp() {
        context.deleteDatabase(dbName)
        db = openDb()
        repository = repositoryFor(db)
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
        root.deleteRecursively()
    }

    @Test
    fun saveScan_storesRowAndFiles_notBitmapsInDb() = runBlocking {
        val source = sourceImage("bottle")
        val objects = listOf(ScannedObject("Table", 0.6f), ScannedObject("Bottle", 0.9f))
        val id = repository.saveScan(source, objects, ImageSource.CAMERA)
        assertNotNull(id)

        val saved = repository.observeScan(id!!).first()!!
        assertEquals("highest confidence first", "Bottle", saved.primaryObject.label)
        assertEquals(2, saved.objects.size)
        assertEquals(ImageSource.CAMERA, saved.source)
        assertTrue("image file exists", File(saved.imagePath).exists())
        assertTrue("thumbnail exists", File(saved.thumbnailPath).exists())
        assertTrue("image is in internal storage", saved.imagePath.startsWith(root.absolutePath))
        val thumb = BitmapFactory.decodeFile(saved.thumbnailPath)
        assertTrue("thumbnail is small", maxOf(thumb.width, thumb.height) <= 256)
    }

    @Test
    fun saveScan_sameSourceTwice_savesOnce() = runBlocking {
        val source = sourceImage("phone")
        val objects = listOf(ScannedObject("Mobile phone", 0.8f))
        assertNotNull(repository.saveScan(source, objects, ImageSource.GALLERY))
        assertNull("second save of the same scan is ignored", repository.saveScan(source, objects, ImageSource.GALLERY))
        assertEquals(1, repository.observeCount().first())
        assertEquals("no orphaned image files", 2, File(root, ScanHistoryRepository.DIRECTORY).listFiles()!!.size)
    }

    @Test
    fun search_isCaseInsensitive_matchesAnyObject_andTreatsWildcardsLiterally() = runBlocking {
        repository.saveScan(sourceImage("bottle"), listOf(ScannedObject("Bottle", 0.9f), ScannedObject("Table", 0.6f)), ImageSource.CAMERA)
        repository.saveScan(sourceImage("book"), listOf(ScannedObject("Paper", 0.7f)), ImageSource.GALLERY)

        assertEquals(listOf("Bottle"), repository.observeScans("bottle").first().map { it.primaryObject.label })
        assertEquals("matches a secondary object", 1, repository.observeScans("TABLE").first().size)
        assertEquals(2, repository.observeScans("").first().size)
        assertEquals(0, repository.observeScans("zebra").first().size)
        assertEquals("% is not a wildcard", 0, repository.observeScans("%").first().size)
    }

    @Test
    fun newestFirst_andRecentLimit() = runBlocking {
        for (name in listOf("pen", "bottle", "phone", "book")) {
            repository.saveScan(sourceImage(name), listOf(ScannedObject(name, 0.7f)), ImageSource.CAMERA)
        }
        assertEquals(listOf("book", "phone", "bottle", "pen"), repository.observeScans("").first().map { it.primaryObject.label })
        assertEquals(listOf("book", "phone", "bottle"), repository.observeRecent(3).first().map { it.primaryObject.label })
    }

    @Test
    fun deleteScan_removesRowAndFiles() = runBlocking {
        val keep = repository.saveScan(sourceImage("pen"), listOf(ScannedObject("Pen", 0.7f)), ImageSource.CAMERA)!!
        val remove = repository.saveScan(sourceImage("book"), listOf(ScannedObject("Book", 0.7f)), ImageSource.CAMERA)!!
        val removed = repository.observeScan(remove).first()!!

        repository.deleteScan(remove)

        assertNull(repository.observeScan(remove).first())
        assertNotNull(repository.observeScan(keep).first())
        assertFalse(File(removed.imagePath).exists())
        assertFalse(File(removed.thumbnailPath).exists())
    }

    @Test
    fun clearAll_removesEverything() = runBlocking {
        repository.saveScan(sourceImage("pen"), listOf(ScannedObject("Pen", 0.7f)), ImageSource.CAMERA)
        repository.saveScan(sourceImage("book"), listOf(ScannedObject("Book", 0.7f)), ImageSource.GALLERY)

        repository.clearAll()

        assertEquals(0, repository.observeCount().first())
        assertTrue(repository.observeScans("").first().isEmpty())
        assertEquals(0, File(root, ScanHistoryRepository.DIRECTORY).listFiles()?.size ?: 0)
    }

    @Test
    fun missingImageFile_scanStillListed() = runBlocking {
        val id = repository.saveScan(sourceImage("bottle"), listOf(ScannedObject("Bottle", 0.9f)), ImageSource.CAMERA)!!
        val scan = repository.observeScan(id).first()!!
        File(scan.imagePath).delete()
        File(scan.thumbnailPath).delete()

        val after = repository.observeScans("").first()
        assertEquals("scan is still listed; the UI shows an 'image unavailable' placeholder", 1, after.size)
        assertFalse(File(after.single().imagePath).exists())
    }

    @Test
    fun invalidSourceImage_isNotSaved() = runBlocking {
        val corrupt = File(root, "corrupt.jpg").apply { writeText("not an image") }
        val result = runCatching { repository.saveScan(corrupt, listOf(ScannedObject("X", 0.9f)), ImageSource.CAMERA) }
        assertTrue("saving an unreadable image fails", result.isFailure)
        assertEquals(0, repository.observeCount().first())
        assertEquals("no partial files left", 0, File(root, ScanHistoryRepository.DIRECTORY).listFiles()?.size ?: 0)
    }

    @Test
    fun persistsAfterDatabaseReopen() = runBlocking {
        val id = repository.saveScan(sourceImage("book"), listOf(ScannedObject("Paper", 0.7f)), ImageSource.GALLERY)!!
        db.close()

        db = openDb()
        repository = repositoryFor(db)
        val reopened = repository.observeScan(id).first()
        assertNotNull(reopened)
        assertEquals("Paper", reopened!!.primaryObject.label)
        assertTrue(File(reopened.imagePath).exists())
    }

    @Test
    fun detailViewModel_reportsNotFoundForDeletedScan() = runBlocking {
        val id = repository.saveScan(sourceImage("pen"), listOf(ScannedObject("Pen", 0.7f)), ImageSource.CAMERA)!!
        repository.deleteScan(id)
        val viewModel = instrumentation.runOnMainSyncWithResult {
            ScanDetailViewModel(repository, SavedStateHandle(mapOf(ScanDetailViewModel.KEY_SCAN_ID to id)))
        }
        val state = withTimeout(5_000) { viewModel.uiState.first { it != ScanDetailUiState.Loading } }
        assertEquals(ScanDetailUiState.NotFound, state)
    }

    // --- helpers ---

    private fun openDb() = Room.databaseBuilder(context, ScanHistoryDatabase::class.java, dbName).build()

    private fun repositoryFor(database: ScanHistoryDatabase) = ScanHistoryRepository(
        dao = database.scanHistoryDao(),
        imageRepository = ImageRepository(context, "history_test_cache"),
        storageRoot = root,
        clock = { now++ },
    )

    /** Copies a test photo into a unique "captured" source file, like the camera flow does. */
    private fun sourceImage(name: String): File {
        val bitmap = instrumentation.context.assets.open("qa_images/$name.jpg").use { BitmapFactory.decodeStream(it) }
        val file = File(root, "source_${name}_${System.nanoTime()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return file
    }

    private fun <T> android.app.Instrumentation.runOnMainSyncWithResult(block: () -> T): T {
        var result: T? = null
        runOnMainSync { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }
}
