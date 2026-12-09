package com.example.offlineobjectdetection

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.offlineobjectdetection.TestSupport.await
import com.example.offlineobjectdetection.ai.MlKitImageLabeler
import com.example.offlineobjectdetection.data.local.ScanHistoryDatabase
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.data.repository.ImageLabelingRepository
import com.example.offlineobjectdetection.data.repository.ImageRepository
import com.example.offlineobjectdetection.data.repository.ScanHistoryRepository
import com.example.offlineobjectdetection.domain.usecase.LabelImageUseCase
import com.example.offlineobjectdetection.presentation.viewmodel.ImageLabelingUiState
import com.example.offlineobjectdetection.presentation.viewmodel.ImageLabelingViewModel
import com.example.offlineobjectdetection.presentation.viewmodel.LabelingError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Photo Detection screen logic: states, retry/reset, and saving results to Scan History. */
@RunWith(AndroidJUnit4::class)
class ImageLabelingViewModelTest {

    private val context = TestSupport.appContext
    private val dir = TestSupport.tempDir("labeling_vm")
    private val db = Room.inMemoryDatabaseBuilder(context, ScanHistoryDatabase::class.java).build()
    private val history = ScanHistoryRepository(
        dao = db.scanHistoryDao(),
        imageRepository = ImageRepository(context, "labeling_vm_history_cache"),
        storageRoot = dir,
    )
    private val labeler = MlKitImageLabeler()
    private val viewModel = ImageLabelingViewModel(
        labelImage = LabelImageUseCase(ImageLabelingRepository(ImageRepository(context, "labeling_vm_cache"), labeler)),
        labeler = labeler,
        scanHistory = history,
    )

    @After
    fun tearDown() {
        labeler.close()
        db.close()
        dir.deleteRecursively()
    }

    private fun savedCount() = runBlocking { history.observeCount().first() }

    @Test
    fun startsIdle() {
        assertEquals(ImageLabelingUiState.Idle, viewModel.uiState.value)
    }

    @Test
    fun successfulScan_showsLabels_andIsSavedToHistoryOnce() {
        val photo = TestSupport.qaJpeg("chair", File(dir, "chair.jpg"))
        viewModel.analyze(photo, ImageSource.CAMERA)
        val state = viewModel.uiState.await { it is ImageLabelingUiState.Success } as ImageLabelingUiState.Success
        assertTrue(state.labels.isNotEmpty())
        assertEquals(state.labels.sortedByDescending { it.confidence }, state.labels)

        history.observeCount().await { it == 1 }
        val saved = runBlocking { history.observeRecent(5).first() }.single()
        assertEquals(state.labels.map { it.text }, saved.objects.map { it.label })
        assertEquals(ImageSource.CAMERA, saved.source)

        // Calling analyze again for the same file (e.g. after rotation) must not rescan or re-save.
        viewModel.analyze(photo, ImageSource.CAMERA)
        Thread.sleep(1_500)
        assertEquals(1, savedCount())
    }

    @Test
    fun invalidImage_showsError_andSavesNothing() {
        val bad = File(dir, "bad.jpg").apply { writeText("not an image") }
        viewModel.analyze(bad, ImageSource.GALLERY)
        val state = viewModel.uiState.await { it is ImageLabelingUiState.Error } as ImageLabelingUiState.Error
        assertEquals(LabelingError.INVALID_IMAGE, state.error)
        assertEquals(0, savedCount())
    }

    @Test
    fun retry_afterFixingTheFile_succeeds() {
        val file = File(dir, "later.jpg").apply { writeText("not yet an image") }
        viewModel.analyze(file, ImageSource.CAMERA)
        viewModel.uiState.await { it is ImageLabelingUiState.Error }
        TestSupport.qaJpeg("chair", file)
        viewModel.retry()
        viewModel.uiState.await { it is ImageLabelingUiState.Success }
    }

    @Test
    fun reset_returnsToIdle() {
        viewModel.analyze(TestSupport.qaJpeg("laptop", File(dir, "laptop.jpg")), ImageSource.GALLERY)
        viewModel.uiState.await { it is ImageLabelingUiState.Success }
        viewModel.reset()
        assertEquals(ImageLabelingUiState.Idle, viewModel.uiState.value)
    }
}
