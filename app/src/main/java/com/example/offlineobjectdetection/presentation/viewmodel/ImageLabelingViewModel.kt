package com.example.offlineobjectdetection.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.offlineobjectdetection.ai.MlKitImageLabeler
import com.example.offlineobjectdetection.data.model.ImageLabel
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.data.model.ScannedObject
import com.example.offlineobjectdetection.data.repository.ImageLabelingRepository
import com.example.offlineobjectdetection.data.repository.ImageRepository
import com.example.offlineobjectdetection.data.repository.ScanHistoryRepository
import com.example.offlineobjectdetection.domain.usecase.LabelImageResult
import com.example.offlineobjectdetection.domain.usecase.LabelImageUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.Closeable
import java.io.File

/** Why labeling failed. */
enum class LabelingError {
    /** The image file is missing or can't be decoded. */
    INVALID_IMAGE,

    /** The model failed while running. */
    INFERENCE_FAILED,
}

/** UI state for on-device image labeling. */
sealed interface ImageLabelingUiState {
    /** No image has been submitted. */
    data object Idle : ImageLabelingUiState

    /** The model is running. */
    data object Loading : ImageLabelingUiState

    /** The top labels, highest confidence first. */
    data class Success(val labels: List<ImageLabel>) : ImageLabelingUiState

    /** The model found no labels above its confidence threshold. */
    data object NoLabels : ImageLabelingUiState

    data class Error(val error: LabelingError) : ImageLabelingUiState
}

/**
 * Runs on-device image labeling for the confirmed image and exposes the result.
 *
 * @param labeler closed when this ViewModel is cleared, releasing the ML Kit model.
 */
class ImageLabelingViewModel(
    private val labelImage: LabelImageUseCase,
    private val labeler: Closeable,
    private val scanHistory: ScanHistoryRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow<ImageLabelingUiState>(ImageLabelingUiState.Idle)
    val uiState: StateFlow<ImageLabelingUiState> = _uiState.asStateFlow()

    private var currentFile: File? = null
    private var currentSource: ImageSource = ImageSource.CAMERA
    private var labelingJob: Job? = null

    /**
     * Labels [file]. Does nothing if this file is already being labeled or has a result,
     * so it is safe to call again after rotation.
     *
     * A successful result is saved to scan history once (see [saveToHistory]).
     */
    fun analyze(file: File, source: ImageSource) {
        if (file == currentFile && _uiState.value != ImageLabelingUiState.Idle) return
        currentSource = source
        start(file)
    }

    /** Runs labeling again on the current file, for example after an error. */
    fun retry() {
        currentFile?.let(::start)
    }

    /** Clears the result, for example when the user discards the image. */
    fun reset() {
        labelingJob?.cancel()
        labelingJob = null
        currentFile = null
        _uiState.value = ImageLabelingUiState.Idle
    }

    private fun start(file: File) {
        labelingJob?.cancel()
        currentFile = file
        _uiState.value = ImageLabelingUiState.Loading
        labelingJob = viewModelScope.launch {
            val result = labelImage(file)
            // Inference finishes even if this job was cancelled meanwhile (see
            // MlKitImageLabeler). Drop a result that is no longer wanted.
            ensureActive()
            _uiState.value = when (result) {
                is LabelImageResult.Success -> {
                    saveToHistory(file, result.labels)
                    ImageLabelingUiState.Success(result.labels)
                }
                LabelImageResult.NoLabels -> ImageLabelingUiState.NoLabels
                LabelImageResult.InvalidImage ->
                    ImageLabelingUiState.Error(LabelingError.INVALID_IMAGE)
                is LabelImageResult.Failed -> {
                    Log.e(TAG, "Image labeling failed", result.cause)
                    ImageLabelingUiState.Error(LabelingError.INFERENCE_FAILED)
                }
            }
        }
    }

    /**
     * Saves a completed scan of a confirmed image. Runs independently of [labelingJob], so
     * discarding the image right after the result doesn't lose the saved scan. The repository
     * ignores a second save of the same source file, so this can never create duplicates.
     */
    private fun saveToHistory(file: File, labels: List<ImageLabel>) {
        val history = scanHistory ?: return
        val source = currentSource
        viewModelScope.launch {
            try {
                history.saveScan(file, labels.map { ScannedObject(it.text, it.confidence) }, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not save the scan to history", e)
            }
        }
    }

    override fun onCleared() {
        labeler.close()
    }

    companion object {
        private const val TAG = "ImageLabelingViewModel"

        val Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[APPLICATION_KEY])
                val labeler = MlKitImageLabeler()
                val repository = ImageLabelingRepository(ImageRepository(application), labeler)
                ImageLabelingViewModel(
                    labelImage = LabelImageUseCase(repository),
                    labeler = labeler,
                    scanHistory = ScanHistoryRepository.create(application),
                )
            }
        }
    }
}
