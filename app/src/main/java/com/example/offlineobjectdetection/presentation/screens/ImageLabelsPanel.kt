package com.example.offlineobjectdetection.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.data.model.ImageLabel
import com.example.offlineobjectdetection.presentation.viewmodel.ImageLabelingUiState
import com.example.offlineobjectdetection.presentation.viewmodel.LabelingError
import com.example.offlineobjectdetection.ui.theme.OfflineObjectDetectionTheme
import kotlin.math.roundToInt

/** Shows the on-device labeling state: progress, the top labels, no result, or an error. */
@Composable
fun ImageLabelsPanel(
    state: ImageLabelingUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state) {
            ImageLabelingUiState.Idle -> Unit

            ImageLabelingUiState.Loading -> Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                Text(
                    text = stringResource(R.string.labels_analyzing),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            is ImageLabelingUiState.Success -> {
                Text(
                    text = stringResource(R.string.labels_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.labels.forEach { label -> LabelRow(label) }
            }

            ImageLabelingUiState.NoLabels -> CenteredMessage(stringResource(R.string.labels_none_found))

            is ImageLabelingUiState.Error -> {
                CenteredMessage(
                    stringResource(
                        when (state.error) {
                            LabelingError.INVALID_IMAGE -> R.string.labels_error_invalid_image
                            LabelingError.INFERENCE_FAILED -> R.string.labels_error_inference_failed
                        },
                    ),
                )
                if (state.error == LabelingError.INFERENCE_FAILED) {
                    OutlinedButton(onClick = onRetry) {
                        Text(text = stringResource(R.string.labels_retry))
                    }
                }
            }
        }
    }
}

@Composable
private fun LabelRow(label: ImageLabel) {
    val confidence = label.confidence.coerceIn(0f, 1f)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.labels_confidence, (confidence * 100).roundToInt()),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        LinearProgressIndicator(
            progress = { confidence },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CenteredMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Preview(showBackground = true)
@Composable
private fun ImageLabelsPanelNoLabelsPreview() {
    OfflineObjectDetectionTheme {
        ImageLabelsPanel(state = ImageLabelingUiState.NoLabels, onRetry = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun ImageLabelsPanelErrorPreview() {
    OfflineObjectDetectionTheme {
        ImageLabelsPanel(
            state = ImageLabelingUiState.Error(LabelingError.INFERENCE_FAILED),
            onRetry = {},
        )
    }
}
