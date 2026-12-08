package com.example.offlineobjectdetection.presentation.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.presentation.components.EmptyStateCard
import com.example.offlineobjectdetection.presentation.components.ScreenTitle
import com.example.offlineobjectdetection.presentation.viewmodel.ImageLabelingViewModel
import com.example.offlineobjectdetection.presentation.viewmodel.ImageSelectionViewModel

/**
 * Image Detection: pick a photo with the Photo Picker and label it with ML Kit on-device.
 *
 * Reuses the existing image flow ([ImageSelectionHost], [ImagePreviewScreen], ML Kit
 * labeling). Needs no camera permission. Uses its own image cache folder, so it never
 * interferes with the camera flow's photos.
 *
 * @param pickOnOpen opens the Photo Picker once when the screen is first shown.
 */
@Composable
fun ImageDetectionScreen(
    pickOnOpen: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ImageSelectionViewModel = viewModel(factory = ImageSelectionViewModel.GalleryFlowFactory),
    labelingViewModel: ImageLabelingViewModel = viewModel(factory = ImageLabelingViewModel.Factory),
) {
    // Survives rotation, so the picker isn't reopened.
    var pickPending by rememberSaveable { mutableStateOf(pickOnOpen) }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTitle(title = stringResource(R.string.image_detection_title), onBack = onBack)
        ImageSelectionHost(
            viewModel = viewModel,
            labelingViewModel = labelingViewModel,
            pickImageOnStart = pickPending,
            onPickImageOnStartHandled = { pickPending = false },
            startOverOpensGallery = true,
        ) { openGallery ->
            // Shown before a photo is chosen, or after the picker was cancelled.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                EmptyStateCard(
                    icon = R.drawable.ic_image,
                    title = stringResource(R.string.image_detection_empty_title),
                    message = stringResource(R.string.image_detection_empty_message),
                    actionText = stringResource(R.string.home_image_action),
                    onAction = openGallery,
                    modifier = Modifier.widthIn(max = 560.dp),
                )
            }
        }
    }
}
