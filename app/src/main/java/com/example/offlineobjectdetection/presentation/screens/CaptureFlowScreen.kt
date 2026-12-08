package com.example.offlineobjectdetection.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.presentation.viewmodel.ImageLabelingViewModel
import com.example.offlineobjectdetection.presentation.viewmodel.ImageMessage
import com.example.offlineobjectdetection.presentation.viewmodel.ImageSelectionViewModel

/**
 * Hosts the camera flow: the live camera, and the preview of a captured or picked image.
 *
 * Shows the camera while no image is selected, and the image preview once one is.
 */
@Composable
fun CaptureFlowScreen(
    modifier: Modifier = Modifier,
    viewModel: ImageSelectionViewModel = viewModel(factory = ImageSelectionViewModel.Factory),
    labelingViewModel: ImageLabelingViewModel = viewModel(factory = ImageLabelingViewModel.Factory),
) {
    ImageSelectionHost(
        viewModel = viewModel,
        labelingViewModel = labelingViewModel,
        modifier = modifier,
    ) { openGallery ->
        CameraPreviewScreen(
            createPhotoFile = viewModel::createCaptureFile,
            onPhotoCaptured = viewModel::onPhotoCaptured,
            onCaptureFailed = viewModel::onCaptureFailed,
            onOpenGallery = openGallery,
        )
    }
}

/**
 * Shared image flow used by the camera flow and the Image Detection flow.
 *
 * Owns the Photo Picker launcher, error messages, the image preview with ML Kit labeling, and
 * back handling. Shows [noImageContent] while no image is selected.
 *
 * @param pickImageOnStart opens the Photo Picker once when this is `true`; call
 * [onPickImageOnStartHandled] so it is not opened again (for example after rotation).
 * @param startOverOpensGallery whether "start over" after confirming opens the Photo Picker
 * (Image Detection) instead of discarding the image and returning to [noImageContent].
 */
@Composable
fun ImageSelectionHost(
    viewModel: ImageSelectionViewModel,
    labelingViewModel: ImageLabelingViewModel,
    modifier: Modifier = Modifier,
    pickImageOnStart: Boolean = false,
    onPickImageOnStartHandled: () -> Unit = {},
    startOverOpensGallery: Boolean = false,
    noImageContent: @Composable (openGallery: () -> Unit) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val labelingState by labelingViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // Label the image once the user confirms it; clear the result when it is discarded.
    // A successful result is saved to scan history by the ViewModel (once per image).
    val confirmedImage = uiState.selectedImage?.takeIf { uiState.isConfirmed }
    LaunchedEffect(confirmedImage) {
        if (confirmedImage != null) {
            labelingViewModel.analyze(confirmedImage.file, confirmedImage.source)
        } else {
            labelingViewModel.reset()
        }
    }

    // Android Photo Picker: no storage permission needed. On devices without the system
    // picker it falls back to the system document picker automatically.
    val pickImage = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = viewModel::onGalleryImagePicked,
    )
    val openGallery = {
        pickImage.launch(
            PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
                .build(),
        )
    }

    LaunchedEffect(pickImageOnStart) {
        if (pickImageOnStart) {
            onPickImageOnStartHandled()
            openGallery()
        }
    }

    val messageText = when (uiState.userMessage) {
        ImageMessage.CAPTURE_FAILED -> stringResource(R.string.message_capture_failed)
        ImageMessage.GALLERY_IMPORT_FAILED -> stringResource(R.string.message_gallery_import_failed)
        null -> null
    }
    LaunchedEffect(messageText) {
        if (messageText != null) {
            snackbarHostState.showSnackbar(messageText)
            viewModel.onMessageShown()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val selectedImage = uiState.selectedImage
        if (selectedImage == null) {
            noImageContent(openGallery)
        } else {
            // System back from the image preview discards the image.
            BackHandler(onBack = viewModel::onDiscardImage)

            ImagePreviewScreen(
                bitmap = uiState.previewBitmap,
                source = selectedImage.source,
                isLoading = uiState.isLoadingImage,
                loadFailed = uiState.imageLoadFailed,
                isConfirmed = uiState.isConfirmed,
                labelingState = labelingState,
                onReplace = when (selectedImage.source) {
                    ImageSource.CAMERA -> viewModel::onDiscardImage
                    ImageSource.GALLERY -> openGallery
                },
                onConfirm = viewModel::onConfirmImage,
                onRetryLabeling = labelingViewModel::retry,
                onStartOver = if (startOverOpensGallery) openGallery else viewModel::onDiscardImage,
                startOverText = if (startOverOpensGallery) {
                    R.string.image_preview_choose_another
                } else {
                    R.string.image_preview_start_over
                },
            )
        }

        if (uiState.isImporting) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}
