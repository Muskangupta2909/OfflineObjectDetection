package com.example.offlineobjectdetection

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.offlineobjectdetection.TestSupport.await
import com.example.offlineobjectdetection.data.local.ScanHistoryDatabase
import com.example.offlineobjectdetection.data.model.ImageLabel
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.data.model.ScanHistoryItem
import com.example.offlineobjectdetection.data.model.ScanSide
import com.example.offlineobjectdetection.data.model.ScannedObject
import com.example.offlineobjectdetection.data.repository.ImageRepository
import com.example.offlineobjectdetection.data.repository.ScanHistoryRepository
import com.example.offlineobjectdetection.data.repository.ThreeDScanRepository
import com.example.offlineobjectdetection.presentation.screens.HistoryScreen
import com.example.offlineobjectdetection.presentation.screens.HomeScreen
import com.example.offlineobjectdetection.presentation.screens.ImageLabelsPanel
import com.example.offlineobjectdetection.presentation.screens.SettingsScreen
import com.example.offlineobjectdetection.presentation.screens.ThreeDScannerScreen
import com.example.offlineobjectdetection.presentation.viewmodel.ImageLabelingUiState
import com.example.offlineobjectdetection.presentation.viewmodel.LabelingError
import com.example.offlineobjectdetection.presentation.viewmodel.ScanHistoryViewModel
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanViewModel
import com.example.offlineobjectdetection.ui.theme.OfflineObjectDetectionTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** UI tests for screens that do not need the camera. Texts come from the app's own strings. */
@RunWith(AndroidJUnit4::class)
class ScreensUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = TestSupport.appContext
    private val dir = TestSupport.tempDir("ui")
    private fun s(id: Int, vararg args: Any) = context.getString(id, *args)

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    // ---------- Home ----------

    @Test
    fun home_everyEntryPointCallsItsAction() {
        val calls = mutableListOf<String>()
        val recent = listOf(
            ScanHistoryItem(1, "/missing.jpg", "/missing_thumb.jpg", listOf(ScannedObject("Chair", 0.94f)), System.currentTimeMillis(), ImageSource.CAMERA),
        )
        compose.setContent {
            OfflineObjectDetectionTheme {
                HomeScreen(
                    onOpenCamera = { calls += "camera" },
                    onChooseImage = { calls += "photo" },
                    onOpenSettings = { calls += "settings" },
                    onOpenHistory = { calls += "history" },
                    onOpen3DScanner = { calls += "3d" },
                    recentScans = recent,
                    onOpenScan = { calls += "scan$it" },
                )
            }
        }
        compose.onNodeWithText(s(R.string.home_live_title)).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.home_live_action)).performClick()
        compose.onNodeWithText(s(R.string.home_image_title)).performClick()
        compose.onNodeWithText(s(R.string.home_3d_title)).performClick()
        compose.onNodeWithContentDescription(s(R.string.nav_settings)).performClick()
        compose.onNodeWithText(s(R.string.home_recent_see_all)).performClick()
        compose.onNodeWithText("Chair", substring = true).assertExists()
        assertEquals(listOf("camera", "photo", "3d", "settings", "history"), calls)
    }

    // ---------- Settings ----------

    @Test
    fun settings_reportsNoNetworkAccess_andTheModelsInUse() {
        compose.setContent { OfflineObjectDetectionTheme { SettingsScreen() } }
        compose.onNodeWithText(s(R.string.settings_network_none)).assertExists()
        compose.onNodeWithText(s(R.string.settings_live_model_value)).assertExists()
        compose.onNodeWithText(s(R.string.settings_image_model_value)).assertExists()
    }

    // ---------- Photo Detection results panel ----------

    @Test
    fun labelsPanel_showsEachState() {
        var state by mutableStateOf<ImageLabelingUiState>(ImageLabelingUiState.Loading)
        var retries = 0
        compose.setContent { OfflineObjectDetectionTheme { ImageLabelsPanel(state = state, onRetry = { retries++ }) } }

        compose.onNodeWithText(s(R.string.labels_analyzing)).assertIsDisplayed()

        state = ImageLabelingUiState.Success(listOf(ImageLabel("Chair", 0.94f, 1), ImageLabel("Metal", 0.81f, 2)))
        compose.onNodeWithText("Chair").assertIsDisplayed()
        compose.onNodeWithText(s(R.string.labels_confidence, 94)).assertIsDisplayed()
        compose.onNodeWithText("Metal").assertIsDisplayed()

        state = ImageLabelingUiState.NoLabels
        compose.onNodeWithText(s(R.string.labels_none_found)).assertIsDisplayed()

        state = ImageLabelingUiState.Error(LabelingError.INFERENCE_FAILED)
        compose.onNodeWithText(s(R.string.labels_error_inference_failed)).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.labels_retry)).performClick()
        assertEquals(1, retries)

        state = ImageLabelingUiState.Error(LabelingError.INVALID_IMAGE)
        compose.onNodeWithText(s(R.string.labels_error_invalid_image)).assertIsDisplayed()
    }

    // ---------- History ----------

    @Test
    fun history_emptyState_thenSavedScan_thenSearchWithNoResults() {
        val db = Room.inMemoryDatabaseBuilder(context, ScanHistoryDatabase::class.java).build()
        try {
            val repository = ScanHistoryRepository(db.scanHistoryDao(), ImageRepository(context, "ui_history_cache"), dir)
            val viewModel = ScanHistoryViewModel(repository, SavedStateHandle())
            compose.setContent {
                OfflineObjectDetectionTheme { HistoryScreen(onStartScanning = {}, onOpenScan = {}, viewModel = viewModel) }
            }
            compose.waitUntil(10_000) { compose.onAllNodes(hasText(s(R.string.history_empty_title))).fetchSemanticsNodes().isNotEmpty() }

            val photo = TestSupport.qaJpeg("chair", File(dir, "chair.jpg"))
            runBlocking { repository.saveScan(photo, listOf(ScannedObject("Chair", 0.94f)), ImageSource.CAMERA) }
            compose.waitUntil(10_000) { compose.onAllNodes(hasText("Chair", substring = true)).fetchSemanticsNodes().isNotEmpty() }

            compose.onNode(hasSetTextAction()).performTextInput("zzzz")
            compose.waitUntil(10_000) { compose.onAllNodes(hasText(s(R.string.history_no_results_title))).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            db.close()
        }
    }

    // ---------- 3D scanner: review and result (no camera needed) ----------

    private fun sessionWith(sides: List<ScanSide>): Pair<ThreeDScanRepository, String> {
        val repository = ThreeDScanRepository(dir)
        val id = repository.createSession()
        for (side in sides) {
            val tmp = repository.newCaptureFile(id, side)
            TestSupport.qaJpeg("book", tmp)
            repository.commitCapture(id, side, tmp)
        }
        return repository to id
    }

    @Test
    fun scanner_completeSession_processShowsHonestResult() {
        val (repository, id) = sessionWith(ScanSide.entries)
        val vm = ThreeDScanViewModel(repository, SavedStateHandle(mapOf("session_id" to id, "step" to "REVIEW")))
        vm.uiState.await { it.isComplete }
        compose.setContent { OfflineObjectDetectionTheme { ThreeDScannerScreen(onBack = {}, onHome = {}, viewModel = vm) } }

        compose.onNodeWithText(s(R.string.scanner3d_review_title)).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.scanner3d_process)).assertIsEnabled().performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(s(R.string.scanner3d_result_title))).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(s(R.string.scanner3d_result_message)).assertExists()
    }

    @Test
    fun scanner_incompleteSession_cannotBeProcessed() {
        val (repository, id) = sessionWith(listOf(ScanSide.FRONT, ScanSide.BACK))
        val vm = ThreeDScanViewModel(repository, SavedStateHandle(mapOf("session_id" to id, "step" to "REVIEW")))
        vm.uiState.await { it.capturedCount == 2 }
        compose.setContent { OfflineObjectDetectionTheme { ThreeDScannerScreen(onBack = {}, onHome = {}, viewModel = vm) } }

        compose.onNodeWithText(s(R.string.scanner3d_process_needs_all)).assertExists()
        compose.onNodeWithText(s(R.string.scanner3d_process)).assertIsNotEnabled()
    }
}
