package com.example.offlineobjectdetection.presentation.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.data.model.SelectedImage
import com.example.offlineobjectdetection.data.repository.ImageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** One-off messages shown to the user, for example in a snackbar. */
enum class ImageMessage {
    CAPTURE_FAILED,
    GALLERY_IMPORT_FAILED,
}

/** UI state for choosing an image, either from the camera or from the gallery. */
data class ImageSelectionUiState(
    /** The current image. `null` means the camera screen is shown. */
    val selectedImage: SelectedImage? = null,
    /** The decoded image for display, or `null` while loading or after an error. */
    val previewBitmap: Bitmap? = null,
    val isLoadingImage: Boolean = false,
    /** `true` if the selected image file is missing or can't be decoded. */
    val imageLoadFailed: Boolean = false,
    /** `true` while a gallery image is being copied into the app. */
    val isImporting: Boolean = false,
    /** `true` once the user has tapped "Use photo". */
    val isConfirmed: Boolean = false,
    val userMessage: ImageMessage? = null,
)

/**
 * Holds the image the user captured or picked, and handles the actions on it.
 *
 * The selected image's path is kept in [SavedStateHandle], so it is restored after rotation
 * and after Android stops the app in the background.
 */
class ImageSelectionViewModel(
    private val repository: ImageRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImageSelectionUiState())
    val uiState: StateFlow<ImageSelectionUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        val startTime = System.currentTimeMillis()
        val restored = restoreSelectedImage()
        viewModelScope.launch {
            repository.deleteOldImages(keep = restored?.file, olderThanMillis = startTime)
        }
        if (restored != null) {
            select(restored, isConfirmed = savedStateHandle[KEY_CONFIRMED] ?: false)
        }
    }

    /** Returns a new file in the app cache for the camera to save a photo into. */
    fun createCaptureFile(): File = repository.createCaptureFile()

    fun onPhotoCaptured(file: File) {
        select(SelectedImage(file, ImageSource.CAMERA))
    }

    fun onCaptureFailed(file: File) {
        viewModelScope.launch { repository.deleteImage(file) }
        _uiState.update { it.copy(userMessage = ImageMessage.CAPTURE_FAILED) }
    }

    /** Called with the Photo Picker result. A `null` uri means the user cancelled. */
    fun onGalleryImagePicked(uri: Uri?) {
        if (uri == null) return

        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            try {
                val file = repository.importFromGallery(uri)
                _uiState.update { it.copy(isImporting = false) }
                select(SelectedImage(file, ImageSource.GALLERY))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not import the gallery image", e)
                _uiState.update {
                    it.copy(isImporting = false, userMessage = ImageMessage.GALLERY_IMPORT_FAILED)
                }
            }
        }
    }

    /** Discards the current image and returns to the camera. */
    fun onDiscardImage() {
        val current = _uiState.value.selectedImage ?: return
        loadJob?.cancel()
        viewModelScope.launch { repository.deleteImage(current.file) }
        saveSelectedImage(null, isConfirmed = false)
        _uiState.update {
            it.copy(
                selectedImage = null,
                previewBitmap = null,
                isLoadingImage = false,
                imageLoadFailed = false,
                isConfirmed = false,
            )
        }
    }

    /** Confirms the current image. Later phases will process the confirmed image. */
    fun onConfirmImage() {
        val state = _uiState.value
        if (state.selectedImage == null || state.previewBitmap == null) return
        saveSelectedImage(state.selectedImage, isConfirmed = true)
        _uiState.update { it.copy(isConfirmed = true) }
    }

    fun onMessageShown() {
        _uiState.update { it.copy(userMessage = null) }
    }

    private fun select(image: SelectedImage, isConfirmed: Boolean = false) {
        val previous = _uiState.value.selectedImage
        if (previous != null && previous.file != image.file) {
            viewModelScope.launch { repository.deleteImage(previous.file) }
        }
        saveSelectedImage(image, isConfirmed)

        _uiState.update {
            it.copy(
                selectedImage = image,
                previewBitmap = null,
                isLoadingImage = true,
                imageLoadFailed = false,
                isConfirmed = isConfirmed,
            )
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val bitmap = repository.loadPreviewBitmap(image.file)
                _uiState.update { it.copy(previewBitmap = bitmap, isLoadingImage = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not load ${image.file.name}", e)
                _uiState.update { it.copy(isLoadingImage = false, imageLoadFailed = true) }
            }
        }
    }

    private fun saveSelectedImage(image: SelectedImage?, isConfirmed: Boolean) {
        savedStateHandle[KEY_PATH] = image?.file?.path
        savedStateHandle[KEY_SOURCE] = image?.source?.name
        savedStateHandle[KEY_CONFIRMED] = isConfirmed
    }

    private fun restoreSelectedImage(): SelectedImage? {
        val path = savedStateHandle.get<String>(KEY_PATH) ?: return null
        val source = savedStateHandle.get<String>(KEY_SOURCE)
            ?.let { name -> ImageSource.entries.firstOrNull { it.name == name } }
            ?: return null
        return SelectedImage(File(path), source)
    }

    companion object {
        private const val TAG = "ImageSelectionViewModel"
        private const val KEY_PATH = "selected_image_path"
        private const val KEY_SOURCE = "selected_image_source"
        private const val KEY_CONFIRMED = "selected_image_confirmed"

        /** Camera flow (Scanner). */
        val Factory = factory(ImageRepository.CAMERA_FLOW_DIRECTORY)

        /** Image Detection flow. Uses its own cache folder. */
        val GalleryFlowFactory = factory(ImageRepository.GALLERY_FLOW_DIRECTORY)

        private fun factory(directoryName: String) = viewModelFactory {
            initializer {
                ImageSelectionViewModel(
                    repository = ImageRepository(checkNotNull(this[APPLICATION_KEY]), directoryName),
                    savedStateHandle = createSavedStateHandle(),
                )
            }
        }
    }
}
