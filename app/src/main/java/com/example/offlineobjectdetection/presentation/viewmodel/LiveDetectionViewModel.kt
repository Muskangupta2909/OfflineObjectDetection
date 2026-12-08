package com.example.offlineobjectdetection.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.offlineobjectdetection.ai.EfficientDetDetector
import com.example.offlineobjectdetection.ai.ObjectDetectionAnalyzer
import com.example.offlineobjectdetection.data.model.DetectedObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Status of the live detector. */
enum class LiveDetectionStatus {
    /** The model is loading or no frame has been processed yet. */
    STARTING,

    /** Frames are being processed. */
    RUNNING,

    /** The model could not be loaded, or the device can't run analysis with the camera. */
    UNAVAILABLE,
}

/** UI state for live object detection. */
data class LiveDetectionUiState(
    val status: LiveDetectionStatus = LiveDetectionStatus.STARTING,
    val objects: List<DetectedObject> = emptyList(),
    /** Size of the upright frame the box coordinates refer to; 0 until the first frame. */
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val fps: Float = 0f,
    val inferenceTimeMs: Long = 0,
    val frameTimeMs: Long = 0,
)

/**
 * Owns the live object detection pipeline: a single background thread, the CameraX analyzer
 * and the model that runs on that thread.
 *
 * The model is loaded once and kept across rotation. It is released in [onCleared], on the
 * analysis thread, after any frame still being processed has finished.
 */
class LiveDetectionViewModel(
    createDetector: () -> EfficientDetDetector,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveDetectionUiState())
    val uiState: StateFlow<LiveDetectionUiState> = _uiState.asStateFlow()

    /** The single thread that all frame analysis and inference runs on. */
    val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "live-object-detection")
    }

    // Callbacks run on the analysis thread; MutableStateFlow is safe to update from any thread.
    val analyzer = ObjectDetectionAnalyzer(
        createDetector = createDetector,
        onFrame = { frame ->
            _uiState.update {
                if (it.status == LiveDetectionStatus.UNAVAILABLE) {
                    it
                } else {
                    it.copy(
                        status = LiveDetectionStatus.RUNNING,
                        objects = frame.objects,
                        frameWidth = frame.frameWidth,
                        frameHeight = frame.frameHeight,
                        fps = frame.fps,
                        inferenceTimeMs = frame.inferenceTimeMs,
                        frameTimeMs = frame.frameTimeMs,
                    )
                }
            }
        },
        onDetectorFailed = {
            _uiState.update { it.copy(status = LiveDetectionStatus.UNAVAILABLE, objects = emptyList()) }
        },
    )

    /** Called when the camera starts, so boxes from an earlier session are not shown. */
    fun onCameraStarting() {
        _uiState.update {
            if (it.status == LiveDetectionStatus.UNAVAILABLE) it else LiveDetectionUiState()
        }
    }

    /** Called when the camera can't run analysis together with preview and capture. */
    fun onAnalysisUnsupported() {
        _uiState.update { it.copy(status = LiveDetectionStatus.UNAVAILABLE, objects = emptyList()) }
    }

    override fun onCleared() {
        // Runs after any frame already queued on the analysis thread.
        analysisExecutor.execute { analyzer.close() }
        analysisExecutor.shutdown()
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[APPLICATION_KEY])
                LiveDetectionViewModel(createDetector = { EfficientDetDetector.create(application) })
            }
        }
    }
}
