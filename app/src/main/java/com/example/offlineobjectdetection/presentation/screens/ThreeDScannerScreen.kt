package com.example.offlineobjectdetection.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.data.model.ScanSide
import com.example.offlineobjectdetection.presentation.components.CardGradient
import com.example.offlineobjectdetection.presentation.components.CardShape
import com.example.offlineobjectdetection.presentation.components.GradientIconBadge
import com.example.offlineobjectdetection.presentation.components.ScanThumbnail
import com.example.offlineobjectdetection.presentation.components.ScreenTitle
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDProcessingState
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanMessage
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanStep
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanUiState
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanViewModel
import com.example.offlineobjectdetection.ui.theme.AccentAmber
import com.example.offlineobjectdetection.ui.theme.AccentGreen
import com.example.offlineobjectdetection.ui.theme.ElectricBlue
import com.example.offlineobjectdetection.ui.theme.Navy600
import com.example.offlineobjectdetection.ui.theme.Navy700
import com.example.offlineobjectdetection.ui.theme.Navy800
import com.example.offlineobjectdetection.ui.theme.PrimaryBlue
import com.example.offlineobjectdetection.ui.theme.Scanner3DGradient

/**
 * Six-side 3D Object Scanner: guided capture → review → processing/result.
 *
 * The result step is honest: images are checked and stored, but no 3D reconstruction or
 * dimensions are produced, because no reconstruction engine exists in the app yet.
 */
@Composable
fun ThreeDScannerScreen(
    onBack: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ThreeDScanViewModel = viewModel(factory = ThreeDScanViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    val messageText = when (state.message) {
        ThreeDScanMessage.CAPTURE_FAILED -> stringResource(R.string.scanner3d_capture_failed)
        ThreeDScanMessage.STORAGE_ERROR -> stringResource(R.string.scanner3d_storage_error)
        null -> null
    }
    LaunchedEffect(messageText) {
        if (messageText != null) {
            snackbar.showSnackbar(messageText)
            viewModel.onMessageShown()
        }
    }

    // System back steps backwards through the flow before leaving it.
    BackHandler(enabled = state.step != ThreeDScanStep.CAPTURE) {
        if (state.step == ThreeDScanStep.REVIEW) viewModel.backToCapture() else viewModel.openReview()
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (state.step) {
            ThreeDScanStep.CAPTURE -> CameraPermissionScreen {
                CaptureStep(
                    state = state,
                    onBack = onBack,
                    onSelectSide = viewModel::selectSide,
                    onReview = viewModel::openReview,
                    startCapture = viewModel::startCapture,
                    onSaved = viewModel::onCaptureSaved,
                    onFailed = viewModel::onCaptureFailed,
                )
            }
            ThreeDScanStep.REVIEW -> ReviewStep(
                state = state,
                onBack = viewModel::backToCapture,
                onRetake = viewModel::retake,
                onProcess = viewModel::process,
            )
            ThreeDScanStep.RESULT -> ResultStep(
                state = state,
                onBack = viewModel::openReview,
                onRetake = viewModel::retake,
                onNewScan = viewModel::startNewScan,
                onHome = onHome,
            )
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

// --- Capture step ---------------------------------------------------------------------------

@Composable
private fun CaptureStep(
    state: ThreeDScanUiState,
    onBack: () -> Unit,
    onSelectSide: (ScanSide) -> Unit,
    onReview: () -> Unit,
    startCapture: () -> java.io.File?,
    onSaved: (ScanSide, java.io.File) -> Unit,
    onFailed: (java.io.File) -> Unit,
) {
    val controller = remember { GuidedCaptureController() }
    var cameraReady by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf(false) }
    val sideName = sideName(state.currentSide)
    val isRetake = state.currentSide in state.captured

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(title = stringResource(R.string.scanner3d_title), onBack = onBack, modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.scanner3d_progress, state.capturedCount),
                style = MaterialTheme.typography.labelLarge,
                color = ElectricBlue,
                modifier = Modifier.padding(end = 20.dp),
            )
        }
        LinearProgressIndicator(
            progress = { state.progress },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            color = ElectricBlue,
            trackColor = Navy700,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(CardShape)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            GuidedCaptureCamera(
                controller = controller,
                onReady = { cameraReady = it; if (it) cameraError = false },
                onError = { cameraError = true },
            )
            GuideOverlay(side = state.currentSide, sideName = sideName)
            when {
                cameraError -> Text(
                    text = stringResource(R.string.scanner3d_camera_error),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.7f)).padding(24.dp),
                )
                !cameraReady || state.isCapturing -> CircularProgressIndicator(color = ElectricBlue)
            }
        }

        SideSlots(state = state, onSelect = onSelectSide)

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                OutlinedButton(onClick = onReview, enabled = state.capturedCount > 0) {
                    Text(stringResource(R.string.scanner3d_review))
                }
            }
            val shutterLabel = stringResource(
                if (isRetake) R.string.scanner3d_retake_side else R.string.scanner3d_capture_side,
                sideName,
            )
            Surface(
                onClick = {
                    val side = state.currentSide
                    val file = startCapture() ?: return@Surface
                    val started = controller.capture(
                        file = file,
                        onSaved = { onSaved(side, file) },
                        onFailed = { onFailed(file) },
                    )
                    if (!started) onFailed(file)
                },
                enabled = cameraReady && !state.isCapturing && state.sessionId != null,
                shape = CircleShape,
                color = if (cameraReady) Color.White else Color.White.copy(alpha = 0.4f),
                border = BorderStroke(5.dp, ElectricBlue),
                modifier = Modifier.size(76.dp).semantics { contentDescription = shutterLabel },
            ) {}
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(
                    text = shutterLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

/** Dims everything outside a capture frame, draws corner guides and the side instruction. */
@Composable
private fun GuideOverlay(side: ScanSide, sideName: String) {
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frameW = size.width * 0.78f
            val frameH = minOf(size.height * 0.62f, frameW * 1.1f)
            val topLeft = Offset((size.width - frameW) / 2f, (size.height - frameH) / 2f)
            val radius = 24.dp.toPx()
            val hole = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = topLeft.x, top = topLeft.y, right = topLeft.x + frameW, bottom = topLeft.y + frameH,
                        cornerRadius = CornerRadius(radius),
                    ),
                )
            }
            clipPath(hole, clipOp = ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.45f)) }
            drawRoundRect(
                color = Color.White.copy(alpha = 0.35f),
                topLeft = topLeft,
                size = Size(frameW, frameH),
                cornerRadius = CornerRadius(radius),
                style = Stroke(width = 1.5.dp.toPx()),
            )
            // Electric-blue corner brackets.
            val len = 28.dp.toPx()
            val w = 4.dp.toPx()
            val r = topLeft.x + frameW
            val b = topLeft.y + frameH
            listOf(
                Triple(topLeft, Offset(len, 0f), Offset(0f, len)),
                Triple(Offset(r, topLeft.y), Offset(-len, 0f), Offset(0f, len)),
                Triple(Offset(topLeft.x, b), Offset(len, 0f), Offset(0f, -len)),
                Triple(Offset(r, b), Offset(-len, 0f), Offset(0f, -len)),
            ).forEach { (corner, h, v) ->
                drawLine(ElectricBlue, corner, corner + h, strokeWidth = w)
                drawLine(ElectricBlue, corner, corner + v, strokeWidth = w)
            }
        }
        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = sideName.uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(PrimaryBlue)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
            Text(
                text = stringResource(sideHint(side)),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** Six thumbnail slots; the current side is highlighted. Tap a slot to capture or retake it. */
@Composable
private fun SideSlots(state: ThreeDScanUiState, onSelect: (ScanSide) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScanSide.entries.forEach { side ->
            val path = state.captured[side]
            val name = sideName(side)
            val description = stringResource(
                if (path != null) R.string.scanner3d_slot_captured else R.string.scanner3d_slot_missing,
                name,
            )
            val selected = side == state.currentSide
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(side) }
                    .semantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Navy800)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) ElectricBlue else Navy600,
                            shape = RoundedCornerShape(12.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (path != null) {
                        key(path, state.revision) { ScanThumbnail(path = path, modifier = Modifier.fillMaxSize()) }
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(AccentGreen)
                                .padding(2.dp),
                        )
                    } else {
                        Text(
                            text = name.take(1),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

// --- Review step ----------------------------------------------------------------------------

@Composable
private fun ReviewStep(
    state: ThreeDScanUiState,
    onBack: () -> Unit,
    onRetake: (ScanSide) -> Unit,
    onProcess: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(title = stringResource(R.string.scanner3d_review_title), onBack = onBack, modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.scanner3d_progress, state.capturedCount),
                style = MaterialTheme.typography.labelLarge,
                color = ElectricBlue,
                modifier = Modifier.padding(end = 20.dp),
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(ScanSide.entries, key = { it.key }) { side ->
                ReviewTile(side = side, path = state.captured[side], revision = state.revision, onRetake = { onRetake(side) })
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!state.isComplete) {
                Text(
                    text = stringResource(R.string.scanner3d_process_needs_all),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = onProcess,
                enabled = state.isComplete,
                modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
            ) {
                Icon(painterResource(R.drawable.ic_cube), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.scanner3d_process))
            }
            TextButton(onClick = onBack) { Text(stringResource(R.string.scanner3d_back_to_camera)) }
        }
    }
}

@Composable
private fun ReviewTile(side: ScanSide, path: String?, revision: Int, onRetake: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Navy800)
            .border(1.dp, Navy600.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(Navy700),
            contentAlignment = Alignment.Center,
        ) {
            if (path != null) {
                key(path, revision) { ScanThumbnail(path = path, modifier = Modifier.fillMaxSize()) }
            } else {
                Text(stringResource(R.string.scanner3d_not_captured), style = MaterialTheme.typography.bodySmall, color = AccentAmber)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(sideName(side), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetake, contentPadding = PaddingValues(horizontal = 8.dp)) {
                if (path != null) {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                }
                Text(stringResource(if (path != null) R.string.scanner3d_retake else R.string.scanner3d_capture))
            }
        }
    }
}

// --- Result step ----------------------------------------------------------------------------

@Composable
private fun ResultStep(
    state: ThreeDScanUiState,
    onBack: () -> Unit,
    onRetake: (ScanSide) -> Unit,
    onNewScan: () -> Unit,
    onHome: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenTitle(title = stringResource(R.string.scanner3d_title), onBack = onBack)
        Box(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (val processing = state.processing) {
                    null, ThreeDProcessingState.Checking -> {
                        Spacer(Modifier.height(48.dp))
                        CircularProgressIndicator(color = ElectricBlue)
                        Text(stringResource(R.string.scanner3d_checking), style = MaterialTheme.typography.bodyLarge)
                    }

                    is ThreeDProcessingState.InvalidImages -> ResultCard(
                        title = stringResource(R.string.scanner3d_invalid_title),
                        message = stringResource(
                            R.string.scanner3d_invalid_message,
                            processing.sides.map { side -> sideName(side) }.joinToString(),
                        ),
                    ) {
                        processing.sides.firstOrNull()?.let { first ->
                            Button(onClick = { onRetake(first) }, colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)) {
                                Text(stringResource(R.string.scanner3d_retake_side, sideName(first)))
                            }
                        }
                    }

                    ThreeDProcessingState.ImagesReady -> {
                        ResultCard(
                            title = stringResource(R.string.scanner3d_result_title),
                            message = stringResource(R.string.scanner3d_result_message),
                        ) {
                            Text(
                                text = stringResource(R.string.scanner3d_result_saved, state.sessionId.orEmpty()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                        // The six real captured images.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ScanSide.entries.forEach { side ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    state.captured[side]?.let { path ->
                                        key(path, state.revision) {
                                            ScanThumbnail(path = path, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                                        }
                                    }
                                    Text(sideName(side), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                        Button(
                            onClick = onNewScan,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                        ) { Text(stringResource(R.string.scanner3d_new_scan)) }
                        OutlinedButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.scanner3d_home))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultCard(title: String, message: String, actions: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(CardGradient)
            .border(1.dp, Navy600.copy(alpha = 0.6f), CardShape)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GradientIconBadge(icon = R.drawable.ic_cube, size = 64.dp, colors = Scanner3DGradient)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        actions()
    }
}

// --- helpers --------------------------------------------------------------------------------

@StringRes
private fun sideNameRes(side: ScanSide): Int = when (side) {
    ScanSide.FRONT -> R.string.side_front
    ScanSide.BACK -> R.string.side_back
    ScanSide.LEFT -> R.string.side_left
    ScanSide.RIGHT -> R.string.side_right
    ScanSide.TOP -> R.string.side_top
    ScanSide.BOTTOM -> R.string.side_bottom
}

@StringRes
private fun sideHint(side: ScanSide): Int = when (side) {
    ScanSide.FRONT -> R.string.hint_front
    ScanSide.BACK -> R.string.hint_back
    ScanSide.LEFT -> R.string.hint_left
    ScanSide.RIGHT -> R.string.hint_right
    ScanSide.TOP -> R.string.hint_top
    ScanSide.BOTTOM -> R.string.hint_bottom
}

@Composable
private fun sideName(side: ScanSide): String = stringResource(sideNameRes(side))

