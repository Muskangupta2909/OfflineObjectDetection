package com.example.offlineobjectdetection.presentation.screens

import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview as ComposePreview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.presentation.viewmodel.CameraError
import com.example.offlineobjectdetection.presentation.viewmodel.CameraPreviewUiState
import com.example.offlineobjectdetection.presentation.viewmodel.CameraPreviewViewModel
import com.example.offlineobjectdetection.presentation.viewmodel.LiveDetectionViewModel
import com.example.offlineobjectdetection.ui.theme.ElectricBlue
import com.example.offlineobjectdetection.ui.theme.OfflineObjectDetectionTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import java.io.File

private const val TAG = "CameraPreviewScreen"

/** Analysis frames are small: the model only needs 320×320. 4:3, landscape sensor size. */
private val ANALYSIS_TARGET_SIZE = Size(640, 480)

/**
 * Shows the live feed of the back camera with live object detection, and lets the user take a
 * photo or open the gallery.
 *
 * The CameraX [Preview], [ImageCapture] and [ImageAnalysis] use cases are bound together to the
 * current [androidx.lifecycle.LifecycleOwner], so CameraX stops the camera when the app goes to
 * the background and starts it again on return. All use cases are unbound when this composable
 * leaves the screen. If the device can't run analysis alongside preview and capture, the camera
 * still works without live detection.
 *
 * Call this only after the camera permission has been granted.
 *
 * @param createPhotoFile returns the file a new photo is saved into.
 * @param onPhotoCaptured called with the saved file after a successful capture.
 * @param onCaptureFailed called with the (unusable) file after a failed capture.
 * @param onOpenGallery called when the user taps the gallery button.
 */
@Composable
fun CameraPreviewScreen(
    createPhotoFile: () -> File,
    onPhotoCaptured: (File) -> Unit,
    onCaptureFailed: (File) -> Unit,
    onOpenGallery: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CameraPreviewViewModel = viewModel(),
    liveDetectionViewModel: LiveDetectionViewModel = viewModel(factory = LiveDetectionViewModel.Factory),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bindAttempt by viewModel.bindAttempt.collectAsStateWithLifecycle()
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    val detectionState by liveDetectionViewModel.uiState.collectAsStateWithLifecycle()

    // The capture result may arrive after recomposition, so always call the latest callbacks.
    val currentOnPhotoCaptured by rememberUpdatedState(onPhotoCaptured)
    val currentOnCaptureFailed by rememberUpdatedState(onCaptureFailed)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    // Live object detection frames. Same 4:3 aspect ratio as the preview, so boxes can be
    // mapped onto the preview without a ViewPort (a ViewPort would also crop captured photos).
    val imageAnalysis = remember {
        ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            ANALYSIS_TARGET_SIZE,
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build(),
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
    }

    // Report when frames actually start (and stop) arriving, to drive the loading indicator.
    DisposableEffect(previewView, lifecycleOwner) {
        val streamObserver = Observer<PreviewView.StreamState> { state ->
            viewModel.onStreamingChanged(state == PreviewView.StreamState.STREAMING)
        }
        previewView.previewStreamState.observe(lifecycleOwner, streamObserver)
        onDispose { previewView.previewStreamState.removeObserver(streamObserver) }
    }

    // Bind Preview + ImageCapture + ImageAnalysis. Runs again when the user retries, and
    // unbinds on dispose.
    LaunchedEffect(lifecycleOwner, previewView, imageCapture, imageAnalysis, bindAttempt) {
        viewModel.onCameraStarting()
        liveDetectionViewModel.onCameraStarting()
        try {
            val cameraProvider = ProcessCameraProvider.awaitInstance(context)
            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            if (!cameraProvider.hasCamera(cameraSelector)) {
                viewModel.onCameraError(CameraError.NO_BACK_CAMERA)
                return@LaunchedEffect
            }

            val preview = Preview.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .build(),
                )
                .build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }

            // Frames are analysed on the ViewModel's single background thread.
            imageAnalysis.setAnalyzer(
                liveDetectionViewModel.analysisExecutor,
                liveDetectionViewModel.analyzer,
            )

            cameraProvider.unbindAll()
            val camera = try {
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageCapture,
                    imageAnalysis,
                )
            } catch (e: IllegalArgumentException) {
                // Some devices can't stream all three use cases at once. Keep the Phase 2
                // camera (preview + capture) working without live detection.
                Log.w(TAG, "Live detection not supported with preview and capture", e)
                imageAnalysis.clearAnalyzer()
                liveDetectionViewModel.onAnalysisUnsupported()
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageCapture)
            }
            Log.i(
                TAG,
                "Bound resolutions: preview=${preview.resolutionInfo?.resolution} " +
                    "analysis=${imageAnalysis.resolutionInfo?.resolution} " +
                    "rotation=${imageAnalysis.resolutionInfo?.rotationDegrees}",
            )

            // CameraX retries recoverable errors by itself. Only critical errors are shown.
            val cameraStateObserver = Observer<CameraState> { state ->
                val error = state.error ?: return@Observer
                if (error.type == CameraState.ErrorType.CRITICAL) {
                    Log.e(TAG, "Critical camera error: code=${error.code}", error.cause)
                    viewModel.onCameraError(CameraError.CAMERA_UNAVAILABLE)
                }
            }
            camera.cameraInfo.cameraState.observe(lifecycleOwner, cameraStateObserver)

            try {
                awaitCancellation()
            } finally {
                camera.cameraInfo.cameraState.removeObserver(cameraStateObserver)
                cameraProvider.unbind(preview, imageCapture, imageAnalysis)
                // No more frames are delivered; the model itself is released by the ViewModel.
                imageAnalysis.clearAnalyzer()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start the camera", e)
            viewModel.onCameraError(CameraError.INITIALIZATION_FAILED)
        }
    }

    val takePhoto: () -> Unit = takePhoto@{
        if (!viewModel.onCaptureStarted()) return@takePhoto

        val file = createPhotoFile()
        val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
        // CameraX encodes and writes the file on its own background thread.
        // Only the result callback runs on the main thread.
        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    viewModel.onCaptureFinished()
                    currentOnPhotoCaptured(file)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Photo capture failed: error=${exception.imageCaptureError}", exception)
                    viewModel.onCaptureFinished()
                    currentOnCaptureFailed(file)
                }
            },
        )
    }

    CameraPreviewContent(
        uiState = uiState,
        isCapturing = isCapturing,
        onRetry = viewModel::retry,
        onCapture = takePhoto,
        onOpenGallery = onOpenGallery,
        modifier = modifier,
        previewSurface = {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
            )
        },
        overlay = {
            if (uiState == CameraPreviewUiState.Streaming) {
                DetectionOverlay(state = detectionState)
            }
        },
    )
}

/** Stateless UI: the preview surface, a loading or error overlay, and the camera controls. */
@Composable
fun CameraPreviewContent(
    uiState: CameraPreviewUiState,
    isCapturing: Boolean,
    onRetry: () -> Unit,
    onCapture: () -> Unit,
    onOpenGallery: () -> Unit,
    modifier: Modifier = Modifier,
    overlay: @Composable () -> Unit = {},
    previewSurface: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        previewSurface()
        overlay()

        when (uiState) {
            CameraPreviewUiState.Initializing -> CircularProgressIndicator()

            CameraPreviewUiState.Streaming -> if (isCapturing) CircularProgressIndicator()

            is CameraPreviewUiState.Error -> CameraErrorMessage(
                error = uiState.error,
                onRetry = onRetry,
            )
        }

        CameraControls(
            canCapture = uiState == CameraPreviewUiState.Streaming && !isCapturing,
            onCapture = onCapture,
            onOpenGallery = onOpenGallery,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** Bottom bar with the gallery button and a large round shutter button. */
@Composable
private fun CameraControls(
    canCapture: Boolean,
    onCapture: () -> Unit,
    onOpenGallery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val captureDescription = stringResource(R.string.camera_capture)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.4f))
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            FilledTonalButton(onClick = onOpenGallery) {
                Text(text = stringResource(R.string.camera_open_gallery))
            }
        }

        Surface(
            onClick = onCapture,
            enabled = canCapture,
            shape = CircleShape,
            color = if (canCapture) Color.White else Color.White.copy(alpha = 0.4f),
            border = BorderStroke(5.dp, if (canCapture) ElectricBlue else ElectricBlue.copy(alpha = 0.4f)),
            modifier = Modifier
                .size(72.dp)
                .semantics { contentDescription = captureDescription },
        ) {}

        // Balances the gallery button so the shutter stays centred.
        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CameraErrorMessage(
    error: CameraError,
    onRetry: () -> Unit,
) {
    val message = when (error) {
        CameraError.NO_BACK_CAMERA -> R.string.camera_error_no_back_camera
        CameraError.CAMERA_UNAVAILABLE -> R.string.camera_error_unavailable
        CameraError.INITIALIZATION_FAILED -> R.string.camera_error_initialization_failed
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.camera_error_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry) {
            Text(text = stringResource(R.string.camera_error_retry))
        }
    }
}

@ComposePreview(showBackground = true)
@Composable
private fun CameraPreviewStreamingPreview() {
    OfflineObjectDetectionTheme {
        CameraPreviewContent(
            uiState = CameraPreviewUiState.Streaming,
            isCapturing = false,
            onRetry = {},
            onCapture = {},
            onOpenGallery = {},
            previewSurface = { Box(Modifier.fillMaxSize().background(Color.DarkGray)) },
        )
    }
}

@ComposePreview(showBackground = true)
@Composable
private fun CameraPreviewErrorPreview() {
    OfflineObjectDetectionTheme {
        CameraPreviewContent(
            uiState = CameraPreviewUiState.Error(CameraError.CAMERA_UNAVAILABLE),
            isCapturing = false,
            onRetry = {},
            onCapture = {},
            onOpenGallery = {},
            previewSurface = {},
        )
    }
}
