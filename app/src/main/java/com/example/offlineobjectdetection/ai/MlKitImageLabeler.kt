package com.example.offlineobjectdetection.ai

import android.graphics.Bitmap
import com.example.offlineobjectdetection.data.model.ImageLabel
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.io.Closeable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Runs Google ML Kit Image Labeling with the model bundled inside the app.
 *
 * The model ships in the APK (`com.google.mlkit:image-labeling`), so inference runs entirely
 * on the device and nothing is downloaded at runtime. [ImageLabelerOptions.DEFAULT_OPTIONS]
 * only returns labels with a confidence of at least 0.5.
 *
 * Call [close] when the labeler is no longer needed to release the model.
 */
class MlKitImageLabeler : Closeable {

    private val labeler: ImageLabeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)

    /**
     * Labels an upright bitmap.
     *
     * The bitmap must already be rotated to its upright orientation, so it is passed to ML Kit
     * with a rotation of 0 degrees. The caller keeps ownership of the bitmap; it is safe to
     * recycle it once this function returns.
     *
     * @return the labels in the order ML Kit reports them.
     */
    suspend fun label(bitmap: Bitmap): List<ImageLabel> {
        val image = InputImage.fromBitmap(bitmap, 0)
        return labeler.process(image).awaitCompletion().map { label ->
            ImageLabel(text = label.text, confidence = label.confidence, index = label.index)
        }
    }

    override fun close() {
        labeler.close()
    }
}

/**
 * Waits for a Play services [Task] to finish.
 *
 * This wait deliberately ignores coroutine cancellation: ML Kit keeps reading the input bitmap
 * until the task completes, so returning early could let the caller recycle the bitmap while
 * it is still in use. Inference takes a fraction of a second, so the wait is short.
 */
private suspend fun <T> Task<T>.awaitCompletion(): T = suspendCoroutine { continuation ->
    addOnSuccessListener { result -> continuation.resume(result) }
    addOnFailureListener { error -> continuation.resumeWithException(error) }
    addOnCanceledListener {
        continuation.resumeWithException(IllegalStateException("ML Kit task was cancelled"))
    }
}
