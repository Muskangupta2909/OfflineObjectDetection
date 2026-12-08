package com.example.offlineobjectdetection.presentation.screens

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.presentation.viewmodel.ImageLabelingUiState
import com.example.offlineobjectdetection.ui.theme.OfflineObjectDetectionTheme

/**
 * Shows a captured or picked image with actions to replace it or confirm it.
 *
 * Used for both camera photos and gallery images.
 *
 * @param onReplace "Retake" for camera photos, "Choose another image" for gallery images.
 * @param labelingState on-device labeling results, shown once the image is confirmed.
 */
@Composable
fun ImagePreviewScreen(
    bitmap: Bitmap?,
    source: ImageSource,
    isLoading: Boolean,
    loadFailed: Boolean,
    isConfirmed: Boolean,
    labelingState: ImageLabelingUiState,
    onReplace: () -> Unit,
    onConfirm: () -> Unit,
    onRetryLabeling: () -> Unit,
    onStartOver: () -> Unit,
    modifier: Modifier = Modifier,
    @StringRes startOverText: Int = R.string.image_preview_start_over,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLoading -> CircularProgressIndicator()

                loadFailed || bitmap == null -> Text(
                    text = stringResource(R.string.image_preview_load_failed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp),
                )

                else -> {
                    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = stringResource(
                            if (source == ImageSource.CAMERA) {
                                R.string.image_preview_captured_description
                            } else {
                                R.string.image_preview_gallery_description
                            },
                        ),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        if (isConfirmed) {
            ConfirmedActions(
                labelingState = labelingState,
                onRetryLabeling = onRetryLabeling,
                onStartOver = onStartOver,
                startOverText = startOverText,
            )
        } else {
            ReviewActions(
                source = source,
                canConfirm = !isLoading && !loadFailed && bitmap != null,
                onReplace = onReplace,
                onConfirm = onConfirm,
            )
        }
    }
}

@Composable
private fun ReviewActions(
    source: ImageSource,
    canConfirm: Boolean,
    onReplace: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OutlinedButton(onClick = onReplace, modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(
                    if (source == ImageSource.CAMERA) {
                        R.string.image_preview_retake
                    } else {
                        R.string.image_preview_choose_another
                    },
                ),
            )
        }
        Button(onClick = onConfirm, enabled = canConfirm, modifier = Modifier.weight(1f)) {
            Text(text = stringResource(R.string.image_preview_use_photo))
        }
    }
}

@Composable
private fun ConfirmedActions(
    labelingState: ImageLabelingUiState,
    onRetryLabeling: () -> Unit,
    onStartOver: () -> Unit,
    @StringRes startOverText: Int,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ImageLabelsPanel(state = labelingState, onRetry = onRetryLabeling)
        Button(onClick = onStartOver, modifier = Modifier.fillMaxWidth()) {
            Text(text = stringResource(startOverText))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ImagePreviewLoadFailedPreview() {
    OfflineObjectDetectionTheme {
        ImagePreviewScreen(
            bitmap = null,
            source = ImageSource.CAMERA,
            isLoading = false,
            loadFailed = true,
            isConfirmed = false,
            labelingState = ImageLabelingUiState.Idle,
            onReplace = {},
            onConfirm = {},
            onRetryLabeling = {},
            onStartOver = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ImagePreviewConfirmedPreview() {
    OfflineObjectDetectionTheme {
        ImagePreviewScreen(
            bitmap = null,
            source = ImageSource.GALLERY,
            isLoading = false,
            loadFailed = true,
            isConfirmed = true,
            labelingState = ImageLabelingUiState.Loading,
            onReplace = {},
            onConfirm = {},
            onRetryLabeling = {},
            onStartOver = {},
        )
    }
}
