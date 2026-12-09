package com.example.offlineobjectdetection.presentation.screens

import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import java.io.File

private const val TAG = "GuidedCaptureCamera"

/** Lets the caller trigger a photo capture into a file. */
class GuidedCaptureController {
    internal var imageCapture: ImageCapture? = null
    internal var context: android.content.Context? = null

    /**
     * Captures a photo into [file]. Results are delivered on the main thread.
     * Returns false if the camera is not ready.
     */
    fun capture(file: File, onSaved: () -> Unit, onFailed: (Exception) -> Unit): Boolean {
        val capture = imageCapture ?: return false
        val ctx = context ?: return false
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = onSaved()
                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Capture failed: ${exception.imageCaptureError}", exception)
                    onFailed(exception)
                }
            },
        )
        return true
    }
}

/**
 * Back-camera preview plus photo capture for the 3D scanner (no detection model).
 *
 * Bound to the current lifecycle owner: CameraX stops the camera in the background and
 * restarts it on return; both use cases are unbound when this leaves the screen.
 */
@Composable
fun GuidedCaptureCamera(
    controller: GuidedCaptureController,
    onReady: (Boolean) -> Unit,
    onError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnError by rememberUpdatedState(onError)

    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build(),
            )
            .build()
    }

    LaunchedEffect(lifecycleOwner, previewView, imageCapture) {
        currentOnReady(false)
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            val selector = CameraSelector.DEFAULT_BACK_CAMERA
            if (!provider.hasCamera(selector)) {
                currentOnError()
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
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            controller.imageCapture = imageCapture
            controller.context = context
            currentOnReady(true)
            try {
                awaitCancellation()
            } finally {
                controller.imageCapture = null
                controller.context = null
                provider.unbind(preview, imageCapture)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not start the camera", e)
            currentOnError()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier.fillMaxSize())
}
