package com.example.offlineobjectdetection.presentation.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Reasons the camera preview could not be shown. */
enum class CameraError {
    /** The device has no back-facing camera. */
    NO_BACK_CAMERA,

    /** The camera is disabled, in use by another app or hit a fatal error. */
    CAMERA_UNAVAILABLE,

    /** CameraX could not be initialised or the use case could not be bound. */
    INITIALIZATION_FAILED,
}

/** UI state for the live camera preview. */
sealed interface CameraPreviewUiState {
    /** The camera is starting, or the preview is not streaming frames yet. */
    data object Initializing : CameraPreviewUiState

    /** Frames from the camera are being shown. */
    data object Streaming : CameraPreviewUiState

    /** The preview failed. The user can retry. */
    data class Error(val error: CameraError) : CameraPreviewUiState
}

/**
 * Holds the camera preview state.
 *
 * Binding the camera requires a [android.content.Context] and a
 * [androidx.lifecycle.LifecycleOwner], so the UI layer performs the binding and reports events
 * here. The ViewModel stays free of Android framework references and survives rotation.
 */
class CameraPreviewViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<CameraPreviewUiState>(CameraPreviewUiState.Initializing)
    val uiState: StateFlow<CameraPreviewUiState> = _uiState.asStateFlow()

    private val _bindAttempt = MutableStateFlow(0)

    /** Changes each time the user retries, which makes the UI bind the camera again. */
    val bindAttempt: StateFlow<Int> = _bindAttempt.asStateFlow()

    private val _isCapturing = MutableStateFlow(false)

    /** `true` while a photo is being taken and saved. Used to prevent double taps. */
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    /** Called when a capture starts. Returns `false` if one is already running. */
    fun onCaptureStarted(): Boolean = _isCapturing.compareAndSet(expect = false, update = true)

    /** Called when a capture succeeds or fails. */
    fun onCaptureFinished() {
        _isCapturing.value = false
    }

    /** Called when the UI starts binding the camera. */
    fun onCameraStarting() {
        _uiState.value = CameraPreviewUiState.Initializing
    }

    /** Called when the preview starts or stops streaming frames. */
    fun onStreamingChanged(isStreaming: Boolean) {
        _uiState.update { current ->
            when {
                current is CameraPreviewUiState.Error -> current
                isStreaming -> CameraPreviewUiState.Streaming
                else -> CameraPreviewUiState.Initializing
            }
        }
    }

    /** Called when the camera cannot be started or fails while running. */
    fun onCameraError(error: CameraError) {
        _uiState.value = CameraPreviewUiState.Error(error)
    }

    /** Called when the user taps "Try again". */
    fun retry() {
        _uiState.value = CameraPreviewUiState.Initializing
        _bindAttempt.update { it + 1 }
    }
}
