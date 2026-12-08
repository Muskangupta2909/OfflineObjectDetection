package com.example.offlineobjectdetection.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.offlineobjectdetection.data.model.DetectedObject
import java.io.Closeable

/** The detections for one camera frame, plus timing information for testing. */
data class LiveDetectionFrame(
    val objects: List<DetectedObject>,
    /** Width of the upright frame the box coordinates refer to. */
    val frameWidth: Int,
    /** Height of the upright frame the box coordinates refer to. */
    val frameHeight: Int,
    val inferenceTimeMs: Long,
    /** Time to process the whole frame: conversion, rotation, scaling and inference. */
    val frameTimeMs: Long,
    /** Frames processed per second, smoothed. */
    val fps: Float,
)

/**
 * CameraX analyzer that runs [EfficientDetDetector] on each frame.
 *
 * Expects `OUTPUT_IMAGE_FORMAT_RGBA_8888` frames. Runs entirely on the analysis executor's
 * thread, which must be a single thread: the detector is created lazily on that thread, used
 * only there, and released by [close], which must also be called on that thread.
 *
 * Every frame is closed in a `finally` block, so CameraX never stalls. With
 * `STRATEGY_KEEP_ONLY_LATEST`, frames that arrive while one is being processed are dropped.
 */
class ObjectDetectionAnalyzer(
    private val createDetector: () -> EfficientDetDetector,
    private val onFrame: (LiveDetectionFrame) -> Unit,
    private val onDetectorFailed: (Throwable) -> Unit,
) : ImageAnalysis.Analyzer, Closeable {

    private var detector: EfficientDetDetector? = null
    private var detectorFailed = false

    private var frameBitmap: Bitmap? = null
    private val inputBitmap =
        Bitmap.createBitmap(EfficientDetDetector.INPUT_SIZE, EfficientDetDetector.INPUT_SIZE, Bitmap.Config.ARGB_8888)
    private val inputCanvas = Canvas(inputBitmap)
    private val transform = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    private var lastFrameAt = 0L
    private var smoothedFrameIntervalMs = 0f

    override fun analyze(image: ImageProxy) {
        try {
            val detector = obtainDetector() ?: return
            val start = SystemClock.elapsedRealtime()

            val rotation = image.imageInfo.rotationDegrees
            val source = toBitmap(image)
            val uprightWidth = if (rotation % 180 == 0) source.width else source.height
            val uprightHeight = if (rotation % 180 == 0) source.height else source.width

            // Rotate the frame upright and stretch it to the model's square input in one draw.
            val size = EfficientDetDetector.INPUT_SIZE.toFloat()
            transform.reset()
            transform.postTranslate(-source.width / 2f, -source.height / 2f)
            transform.postRotate(rotation.toFloat())
            transform.postScale(size / uprightWidth, size / uprightHeight)
            transform.postTranslate(size / 2f, size / 2f)
            inputCanvas.drawBitmap(source, transform, paint)

            val result = detector.detect(inputBitmap)
            val now = SystemClock.elapsedRealtime()

            onFrame(
                LiveDetectionFrame(
                    objects = result.objects,
                    frameWidth = uprightWidth,
                    frameHeight = uprightHeight,
                    inferenceTimeMs = result.inferenceTimeMs,
                    frameTimeMs = now - start,
                    fps = updateFps(now),
                ),
            )
        } catch (e: Exception) {
            // A single bad frame should not stop live detection.
            Log.w(TAG, "Frame analysis failed", e)
        } finally {
            image.close()
        }
    }

    /** Releases the model and buffers. Call on the analysis thread, after analysis has stopped. */
    override fun close() {
        detector?.close()
        detector = null
        frameBitmap?.recycle()
        frameBitmap = null
        inputBitmap.recycle()
    }

    private fun obtainDetector(): EfficientDetDetector? {
        if (detectorFailed) return null
        detector?.let { return it }
        return try {
            createDetector().also { detector = it }
        } catch (e: Exception) {
            Log.e(TAG, "Could not load the object detection model", e)
            detectorFailed = true
            onDetectorFailed(e)
            null
        }
    }

    /** Copies an RGBA_8888 frame into a reused bitmap, or falls back to CameraX's conversion. */
    private fun toBitmap(image: ImageProxy): Bitmap {
        val plane = image.planes[0]
        val width = image.width
        val height = image.height
        if (plane.pixelStride != 4 || plane.rowStride != width * 4) {
            // Rows are padded; let CameraX handle the stride.
            return image.toBitmap()
        }
        val bitmap = frameBitmap?.takeIf { it.width == width && it.height == height }
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                frameBitmap?.recycle()
                frameBitmap = it
            }
        plane.buffer.rewind()
        bitmap.copyPixelsFromBuffer(plane.buffer)
        return bitmap
    }

    private fun updateFps(now: Long): Float {
        if (lastFrameAt != 0L) {
            val interval = (now - lastFrameAt).toFloat()
            // A long gap means the camera was stopped (e.g. image preview open): start over.
            smoothedFrameIntervalMs = if (smoothedFrameIntervalMs == 0f || interval > FPS_RESET_GAP_MS) {
                interval
            } else {
                smoothedFrameIntervalMs * 0.9f + interval * 0.1f
            }
        }
        lastFrameAt = now
        return if (smoothedFrameIntervalMs > 0f) 1000f / smoothedFrameIntervalMs else 0f
    }

    private companion object {
        const val TAG = "ObjectDetectionAnalyzer"
        const val FPS_RESET_GAP_MS = 2000f
    }
}
