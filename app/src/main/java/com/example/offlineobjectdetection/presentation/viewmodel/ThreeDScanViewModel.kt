package com.example.offlineobjectdetection.presentation.viewmodel

import android.graphics.BitmapFactory
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.offlineobjectdetection.data.model.ScanSide
import com.example.offlineobjectdetection.data.repository.ThreeDScanRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Steps of the six-side scan flow. */
enum class ThreeDScanStep { CAPTURE, REVIEW, RESULT }

/** One-off messages for the 3D scanner. */
enum class ThreeDScanMessage { CAPTURE_FAILED, STORAGE_ERROR }

/** Result of the (real) checks run before reconstruction. */
sealed interface ThreeDProcessingState {
    /** Checking that every side image exists and can be decoded. */
    data object Checking : ThreeDProcessingState

    /** All six images are valid and stored; reconstruction itself is not available yet. */
    data object ImagesReady : ThreeDProcessingState

    /** Some side images are missing or unreadable and must be retaken. */
    data class InvalidImages(val sides: Set<ScanSide>) : ThreeDProcessingState
}

data class ThreeDScanUiState(
    val sessionId: String? = null,
    /** Image path of each captured side. */
    val captured: Map<ScanSide, String> = emptyMap(),
    val currentSide: ScanSide = ScanSide.FRONT,
    val step: ThreeDScanStep = ThreeDScanStep.CAPTURE,
    val isCapturing: Boolean = false,
    /** Changes whenever a side's image is replaced, so thumbnails reload after a retake. */
    val revision: Int = 0,
    val processing: ThreeDProcessingState? = null,
    val message: ThreeDScanMessage? = null,
) {
    val capturedCount: Int get() = captured.size
    val isComplete: Boolean get() = captured.size == ScanSide.entries.size
    val progress: Float get() = captured.size / ScanSide.entries.size.toFloat()
}

/**
 * Six-side 3D scan session: which sides are captured, which side is next, and the
 * capture → review → result steps. Images live in the session folder of
 * [ThreeDScanRepository]; the session id, current side and step survive rotation and
 * process restore through [SavedStateHandle].
 *
 * No 3D reconstruction is performed: the result step reports that honestly.
 */
class ThreeDScanViewModel(
    private val repository: ThreeDScanRepository,
    private val savedStateHandle: SavedStateHandle,
    /** Returns true if the file is a readable image. */
    private val isReadableImage: (File) -> Boolean = ::decodesAsImage,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ThreeDScanUiState(
            currentSide = ScanSide.fromKey(savedStateHandle[KEY_SIDE]) ?: ScanSide.FRONT,
            step = savedStateHandle.get<String>(KEY_STEP)?.let { s -> ThreeDScanStep.entries.firstOrNull { it.name == s } }
                ?: ThreeDScanStep.CAPTURE,
        ),
    )
    val uiState: StateFlow<ThreeDScanUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val existing = savedStateHandle.get<String>(KEY_SESSION)
                val id = withContext(Dispatchers.IO) {
                    if (existing != null && repository.sessionExists(existing)) {
                        repository.cleanTemporaryFiles(existing)
                        existing
                    } else {
                        repository.createSession()
                    }
                }
                savedStateHandle[KEY_SESSION] = id
                reload(id)
                // Restored into the result step (e.g. after the app was killed): re-run the
                // checks, or go back to review if sides went missing.
                if (_uiState.value.step == ThreeDScanStep.RESULT) {
                    if (_uiState.value.isComplete) process() else setStep(ThreeDScanStep.REVIEW)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not open a 3D scan session", e)
                _uiState.update { it.copy(message = ThreeDScanMessage.STORAGE_ERROR) }
            }
        }
    }

    /** Selects the side to capture next (also used to retake a side). */
    fun selectSide(side: ScanSide) {
        savedStateHandle[KEY_SIDE] = side.key
        _uiState.update { it.copy(currentSide = side) }
    }

    /** Returns a temporary file for the current side, or `null` if a capture is already running. */
    fun startCapture(): File? {
        val state = _uiState.value
        val sessionId = state.sessionId ?: return null
        if (state.isCapturing) return null
        _uiState.update { it.copy(isCapturing = true) }
        return repository.newCaptureFile(sessionId, state.currentSide)
    }

    /** The camera saved [file] for [side]: keep it, then move on to the next missing side. */
    fun onCaptureSaved(side: ScanSide, file: File) {
        val sessionId = _uiState.value.sessionId ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repository.commitCapture(sessionId, side, file) }
                reload(sessionId)
                val state = _uiState.value
                val next = ScanSide.nextMissing(state.captured.keys, after = side)
                if (next == null) {
                    setStep(ThreeDScanStep.REVIEW)
                } else {
                    selectSide(next)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not store the ${side.key} image", e)
                withContext(Dispatchers.IO) { repository.discardCapture(file) }
                _uiState.update { it.copy(message = ThreeDScanMessage.STORAGE_ERROR) }
            } finally {
                _uiState.update { it.copy(isCapturing = false) }
            }
        }
    }

    fun onCaptureFailed(file: File) {
        viewModelScope.launch(Dispatchers.IO) { repository.discardCapture(file) }
        _uiState.update { it.copy(isCapturing = false, message = ThreeDScanMessage.CAPTURE_FAILED) }
    }

    /** Goes back to the camera to retake [side]; its current image is kept until replaced. */
    fun retake(side: ScanSide) {
        selectSide(side)
        setStep(ThreeDScanStep.CAPTURE)
    }

    fun openReview() = setStep(ThreeDScanStep.REVIEW)

    fun backToCapture() = setStep(ThreeDScanStep.CAPTURE)

    /**
     * Moves to the result step and checks that all six images exist and decode. Only allowed
     * when all six sides are captured. No reconstruction is run (none is available yet).
     */
    fun process() {
        val state = _uiState.value
        if (!state.isComplete) return
        _uiState.update { it.copy(processing = ThreeDProcessingState.Checking) }
        setStep(ThreeDScanStep.RESULT)
        viewModelScope.launch {
            val invalid = withContext(Dispatchers.IO) {
                state.captured.filterValues { !isReadableImage(File(it)) }.keys
            }
            _uiState.update {
                it.copy(
                    processing = if (invalid.isEmpty()) {
                        ThreeDProcessingState.ImagesReady
                    } else {
                        ThreeDProcessingState.InvalidImages(invalid)
                    },
                )
            }
        }
    }

    /** Starts a fresh session. The finished session stays stored on the device. */
    fun startNewScan() {
        viewModelScope.launch {
            try {
                val id = withContext(Dispatchers.IO) { repository.createSession() }
                savedStateHandle[KEY_SESSION] = id
                selectSide(ScanSide.FRONT)
                setStep(ThreeDScanStep.CAPTURE)
                reload(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not start a new 3D scan session", e)
                _uiState.update { it.copy(message = ThreeDScanMessage.STORAGE_ERROR) }
            }
        }
    }

    fun onMessageShown() {
        _uiState.update { it.copy(message = null) }
    }

    private fun setStep(step: ThreeDScanStep) {
        savedStateHandle[KEY_STEP] = step.name
        _uiState.update { it.copy(step = step, processing = if (step == ThreeDScanStep.RESULT) it.processing else null) }
    }

    private suspend fun reload(sessionId: String) {
        val captured = withContext(Dispatchers.IO) {
            repository.capturedSides(sessionId).mapValues { it.value.absolutePath }
        }
        _uiState.update {
            it.copy(sessionId = sessionId, captured = captured, revision = it.revision + 1)
        }
    }

    companion object {
        private const val TAG = "ThreeDScanViewModel"

        private fun decodesAsImage(file: File): Boolean {
            if (!file.isFile) return false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            return bounds.outWidth > 0 && bounds.outHeight > 0
        }
        private const val KEY_SESSION = "session_id"
        private const val KEY_SIDE = "current_side"
        private const val KEY_STEP = "step"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                ThreeDScanViewModel(ThreeDScanRepository(app.filesDir), createSavedStateHandle())
            }
        }
    }
}
