package com.example.offlineobjectdetection

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.offlineobjectdetection.TestSupport.await
import com.example.offlineobjectdetection.data.model.ScanSide
import com.example.offlineobjectdetection.data.repository.ThreeDScanRepository
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDProcessingState
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanMessage
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanStep
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Six-side scanner flow without the camera: the camera's saved file is simulated with a real JPEG. */
@RunWith(AndroidJUnit4::class)
class ThreeDScanViewModelTest {

    private val root = TestSupport.tempDir("scan3d")
    private val repository = ThreeDScanRepository(root)

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun newViewModel(
        state: SavedStateHandle = SavedStateHandle(),
        isReadable: ((File) -> Boolean)? = null,
    ): ThreeDScanViewModel {
        val vm = if (isReadable == null) ThreeDScanViewModel(repository, state) else ThreeDScanViewModel(repository, state, isReadable)
        vm.uiState.await { it.sessionId != null }
        return vm
    }

    /** Does what the camera does: write a JPEG into the file the view model handed out. */
    private fun captureCurrentSide(vm: ThreeDScanViewModel) {
        val side = vm.uiState.value.currentSide
        val before = vm.uiState.value.capturedCount
        val file = assertNotNullFile(vm.startCapture())
        TestSupport.qaJpeg("book", file)
        vm.onCaptureSaved(side, file)
        vm.uiState.await { side in it.captured && !it.isCapturing && it.capturedCount >= before }
    }

    private fun assertNotNullFile(file: File?): File {
        assertNotNull("startCapture returned null", file)
        return file!!
    }

    @Test
    fun newScan_startsAtFront_inCaptureStep_withEmptySession() {
        val state = newViewModel().uiState.value
        assertEquals(ThreeDScanStep.CAPTURE, state.step)
        assertEquals(ScanSide.FRONT, state.currentSide)
        assertEquals(0, state.capturedCount)
        assertTrue(File(repository.scansDir, state.sessionId!!).isDirectory)
    }

    @Test
    fun startCapture_blocksASecondCaptureUntilTheFirstFinishes() {
        val vm = newViewModel()
        assertNotNull(vm.startCapture())
        assertNull(vm.startCapture())
    }

    @Test
    fun capturingASide_advancesToTheNextSide() {
        val vm = newViewModel()
        captureCurrentSide(vm)
        val state = vm.uiState.value
        assertTrue(ScanSide.FRONT in state.captured)
        assertEquals(ScanSide.BACK, state.currentSide)
        assertFalse(state.isCapturing)
    }

    @Test
    fun allSixSides_openReview_thenProcessReportsImagesReady() {
        val vm = newViewModel()
        repeat(6) { captureCurrentSide(vm) }
        vm.uiState.await { it.step == ThreeDScanStep.REVIEW && it.isComplete }

        vm.process()
        val done = vm.uiState.await { it.processing == ThreeDProcessingState.ImagesReady }
        assertEquals(ThreeDScanStep.RESULT, done.step)
    }

    @Test
    fun process_reportsUnreadableSides() {
        val vm = newViewModel(isReadable = { !it.name.startsWith("top") })
        repeat(6) { captureCurrentSide(vm) }
        vm.process()
        val state = vm.uiState.await { it.processing is ThreeDProcessingState.InvalidImages }
        assertEquals(setOf(ScanSide.TOP), (state.processing as ThreeDProcessingState.InvalidImages).sides)
    }

    @Test
    fun process_isIgnoredUntilAllSixSidesExist() {
        val vm = newViewModel()
        captureCurrentSide(vm)
        vm.openReview()
        vm.process()
        Thread.sleep(300)
        assertEquals(ThreeDScanStep.REVIEW, vm.uiState.value.step)
        assertNull(vm.uiState.value.processing)
    }

    @Test
    fun retake_returnsToCaptureForThatSide_andKeepsTheOldImageUntilReplaced() {
        val vm = newViewModel()
        repeat(6) { captureCurrentSide(vm) }
        vm.retake(ScanSide.LEFT)
        val state = vm.uiState.await { it.step == ThreeDScanStep.CAPTURE }
        assertEquals(ScanSide.LEFT, state.currentSide)
        assertTrue(state.isComplete)
    }

    @Test
    fun failedCapture_showsMessage_andDeletesTheTemporaryFile() {
        val vm = newViewModel()
        val file = assertNotNullFile(vm.startCapture())
        file.writeText("partial")
        vm.onCaptureFailed(file)
        val state = vm.uiState.await { it.message == ThreeDScanMessage.CAPTURE_FAILED }
        assertFalse(state.isCapturing)
        assertEquals(0, state.capturedCount)
        vm.onMessageShown()
        assertNull(vm.uiState.value.message)
        Thread.sleep(300)
        assertFalse(file.exists())
    }

    @Test
    fun restoredSession_keepsItsSides_andStep() {
        val first = newViewModel()
        captureCurrentSide(first)
        captureCurrentSide(first)
        val id = first.uiState.value.sessionId!!

        val restored = newViewModel(SavedStateHandle(mapOf("session_id" to id, "current_side" to "left", "step" to "REVIEW")))
        val state = restored.uiState.await { it.capturedCount == 2 }
        assertEquals(id, state.sessionId)
        assertEquals(ScanSide.LEFT, state.currentSide)
        assertEquals(ThreeDScanStep.REVIEW, state.step)
    }

    @Test
    fun restoredIntoResultWithMissingSides_goesBackToReview() {
        val first = newViewModel()
        captureCurrentSide(first)
        val id = first.uiState.value.sessionId!!
        val restored = newViewModel(SavedStateHandle(mapOf("session_id" to id, "step" to "RESULT")))
        restored.uiState.await { it.step == ThreeDScanStep.REVIEW }
    }

    @Test
    fun startNewScan_createsAFreshSession_andKeepsTheOldOne() {
        val vm = newViewModel()
        captureCurrentSide(vm)
        val oldId = vm.uiState.value.sessionId!!
        vm.startNewScan()
        val state = vm.uiState.await { it.sessionId != oldId && it.sessionId != null }
        assertNotEquals(oldId, state.sessionId)
        assertEquals(0, state.capturedCount)
        assertEquals(ScanSide.FRONT, state.currentSide)
        assertTrue(File(repository.scansDir, "$oldId/front.jpg").exists())
    }
}
