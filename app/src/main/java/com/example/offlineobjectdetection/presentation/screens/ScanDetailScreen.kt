package com.example.offlineobjectdetection.presentation.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.data.model.ScanHistoryItem
import com.example.offlineobjectdetection.presentation.components.CardShape
import com.example.offlineobjectdetection.presentation.components.EmptyStateCard
import com.example.offlineobjectdetection.presentation.components.FileImageState
import com.example.offlineobjectdetection.presentation.components.ScreenTitle
import com.example.offlineobjectdetection.presentation.components.confidencePercent
import com.example.offlineobjectdetection.presentation.components.formatScanTime
import com.example.offlineobjectdetection.presentation.components.rememberFileImage
import com.example.offlineobjectdetection.presentation.viewmodel.ScanDetailUiState
import com.example.offlineobjectdetection.presentation.viewmodel.ScanDetailViewModel
import com.example.offlineobjectdetection.ui.theme.AccentGreen
import com.example.offlineobjectdetection.ui.theme.Navy600
import com.example.offlineobjectdetection.ui.theme.Navy800

/** One saved scan: full image, main object, all objects, confidence and time. */
@Composable
fun ScanDetailScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScanDetailViewModel = viewModel(factory = ScanDetailViewModel.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(title = stringResource(R.string.scan_detail_title), onBack = onBack, modifier = Modifier.weight(1f))
            if (uiState is ScanDetailUiState.Found) {
                IconButton(onClick = { confirmDelete = true }, modifier = Modifier.padding(end = 8.dp)) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.history_delete_confirm))
                }
            }
        }

        when (val state = uiState) {
            ScanDetailUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            ScanDetailUiState.NotFound -> EmptyStateCard(
                icon = R.drawable.ic_history,
                title = stringResource(R.string.scan_detail_not_found_title),
                message = stringResource(R.string.scan_detail_not_found_message),
                actionText = stringResource(R.string.action_back),
                onAction = onBack,
                modifier = Modifier.padding(20.dp),
            )
            is ScanDetailUiState.Found -> ScanDetailContent(state.scan)
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.history_delete_title),
            message = stringResource(
                R.string.history_delete_message,
                (uiState as? ScanDetailUiState.Found)?.scan?.primaryObject?.label.orEmpty(),
            ),
            confirmText = stringResource(R.string.history_delete_confirm),
            onConfirm = {
                confirmDelete = false
                viewModel.delete(onDeleted = onBack)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun ScanDetailContent(scan: ScanHistoryItem) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ScanImage(path = scan.imagePath)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = scan.primaryObject.label,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.labels_confidence, confidencePercent(scan.primaryObject.confidence)),
                        style = MaterialTheme.typography.headlineSmall,
                        color = AccentGreen,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.scan_detail_meta,
                        formatScanTime(scan.createdAtMillis),
                        stringResource(
                            if (scan.source == ImageSource.CAMERA) R.string.scan_source_camera else R.string.scan_source_gallery,
                        ),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(Navy800)
                    .border(1.dp, Navy600.copy(alpha = 0.6f), CardShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.scan_detail_all_objects, scan.objects.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                scan.objects.forEach { detected ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row {
                            Text(detected.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(stringResource(R.string.labels_confidence, confidencePercent(detected.confidence)), style = MaterialTheme.typography.bodyLarge)
                        }
                        LinearProgressIndicator(
                            progress = { detected.confidence.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanImage(path: String) {
    val state by rememberFileImage(path, maxDimension = 1600)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 200.dp, max = 480.dp)
            .clip(CardShape)
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when (val current = state) {
            FileImageState.Loading -> CircularProgressIndicator()
            is FileImageState.Loaded -> Image(
                bitmap = current.bitmap,
                contentDescription = stringResource(R.string.scan_detail_image_description),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(),
            )
            FileImageState.Missing -> Text(
                text = stringResource(R.string.scan_image_missing),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}
