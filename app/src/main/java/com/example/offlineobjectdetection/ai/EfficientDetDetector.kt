package com.example.offlineobjectdetection.ai

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.example.offlineobjectdetection.data.model.DetectedObject
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The detections for one frame and how long inference took. */
class DetectionResult(
    val objects: List<DetectedObject>,
    val inferenceTimeMs: Long,
)

/**
 * Runs the bundled EfficientDet-Lite0 (COCO) model with LiteRT.
 *
 * Model: `assets/efficientdet_lite0.tflite`, the TensorFlow EfficientDet-Lite0 detection model
 * with metadata (Apache 2.0), SHA-256 2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b.
 * Labels: `assets/efficientdet_lite0_labels.txt`, extracted from the model's own `labelmap.txt`.
 *
 * Tensor layout, read from the model file and its metadata:
 *  - input 0: `[1, 320, 320, 3]` UINT8, RGB, values 0..255
 *  - output 0: locations `[1, N, 4]` as `ymin, xmin, ymax, xmax`, normalised 0..1
 *  - output 1: class indexes `[1, N]` (index into the label map)
 *  - output 2: scores `[1, N]`
 *  - output 3: number of valid detections `[1]`
 * Non-maximum suppression is done inside the model (`TFLite_Detection_PostProcess`).
 * The layout is checked when the model loads; a mismatch throws instead of producing
 * wrong results.
 *
 * Not thread-safe: create, use and [close] it on a single thread.
 */
class EfficientDetDetector private constructor(
    private val interpreter: Interpreter,
    private val labels: List<String>,
    private val maxDetections: Int,
    private val scoreThreshold: Float,
    private val maxResults: Int,
) : Closeable {

    private val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
    private val inputBuffer: ByteBuffer =
        ByteBuffer.allocateDirect(INPUT_SIZE * INPUT_SIZE * 3).order(ByteOrder.nativeOrder())

    private val locations = floatBuffer(maxDetections * 4)
    private val classes = floatBuffer(maxDetections)
    private val scores = floatBuffer(maxDetections)
    private val count = floatBuffer(1)
    private val outputs: Map<Int, Any> = mapOf(0 to locations, 1 to classes, 2 to scores, 3 to count)

    /**
     * Detects objects in a [INPUT_SIZE]×[INPUT_SIZE] ARGB_8888 bitmap.
     *
     * Box coordinates are normalised relative to the bitmap, and therefore relative to whatever
     * image was scaled into it.
     */
    fun detect(input: Bitmap): DetectionResult {
        require(input.width == INPUT_SIZE && input.height == INPUT_SIZE) {
            "Input must be ${INPUT_SIZE}x$INPUT_SIZE, was ${input.width}x${input.height}"
        }

        input.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        inputBuffer.rewind()
        for (pixel in pixels) {
            inputBuffer.put((pixel shr 16 and 0xFF).toByte())
            inputBuffer.put((pixel shr 8 and 0xFF).toByte())
            inputBuffer.put((pixel and 0xFF).toByte())
        }
        inputBuffer.rewind()
        outputs.values.forEach { (it as ByteBuffer).rewind() }

        val start = SystemClock.elapsedRealtime()
        interpreter.runForMultipleInputsOutputs(arrayOf(inputBuffer), outputs)
        val inferenceTimeMs = SystemClock.elapsedRealtime() - start

        val validCount = count.getFloat(0).toInt().coerceIn(0, maxDetections)
        val objects = ArrayList<DetectedObject>(validCount)
        for (i in 0 until validCount) {
            val score = scores.getFloat(i * 4)
            if (score < scoreThreshold) continue

            val classIndex = classes.getFloat(i * 4).toInt()
            val label = labels.getOrNull(classIndex)
            // Skip unused label slots ("???") instead of inventing a name.
            if (label == null || label == UNUSED_LABEL) continue

            val base = i * 4 * 4
            objects += DetectedObject(
                label = label,
                confidence = score,
                classIndex = classIndex,
                top = locations.getFloat(base).coerceIn(0f, 1f),
                left = locations.getFloat(base + 4).coerceIn(0f, 1f),
                bottom = locations.getFloat(base + 8).coerceIn(0f, 1f),
                right = locations.getFloat(base + 12).coerceIn(0f, 1f),
            )
        }
        objects.sortByDescending { it.confidence }
        return DetectionResult(objects.take(maxResults), inferenceTimeMs)
    }

    override fun close() {
        interpreter.close()
    }

    companion object {
        const val INPUT_SIZE = 320
        const val MODEL_ASSET = "efficientdet_lite0.tflite"
        const val LABELS_ASSET = "efficientdet_lite0_labels.txt"
        private const val UNUSED_LABEL = "???"
        private const val EXPECTED_LABEL_SLOTS = 90

        /**
         * Loads the model from assets and validates its tensors. Slow (tens to hundreds of ms):
         * call it on a background thread.
         *
         * @throws IllegalStateException if the model's tensors don't match the expected layout.
         */
        fun create(
            context: Context,
            numThreads: Int = 4,
            scoreThreshold: Float = 0.5f,
            maxResults: Int = 10,
        ): EfficientDetDetector {
            val assets = context.applicationContext.assets
            // Read into a direct buffer: works whether or not the asset is compressed in the APK.
            val modelBytes = assets.open(MODEL_ASSET).use { it.readBytes() }
            val modelBuffer = ByteBuffer.allocateDirect(modelBytes.size)
                .order(ByteOrder.nativeOrder())
                .put(modelBytes)
                .apply { rewind() }

            val labels = assets.open(LABELS_ASSET).bufferedReader().use { reader ->
                reader.readLines().map { it.trim() }
            }
            check(labels.size == EXPECTED_LABEL_SLOTS) {
                "Expected $EXPECTED_LABEL_SLOTS label slots, found ${labels.size}"
            }

            val interpreter = Interpreter(modelBuffer, Interpreter.Options().setNumThreads(numThreads))
            try {
                interpreter.allocateTensors()
                val maxDetections = validateTensors(interpreter)
                return EfficientDetDetector(interpreter, labels, maxDetections, scoreThreshold, maxResults)
            } catch (e: Exception) {
                interpreter.close()
                throw e
            }
        }

        /** Checks the tensor layout and returns the maximum number of detections per frame. */
        private fun validateTensors(interpreter: Interpreter): Int {
            val input = interpreter.getInputTensor(0)
            check(
                interpreter.inputTensorCount == 1 &&
                    input.shape().contentEquals(intArrayOf(1, INPUT_SIZE, INPUT_SIZE, 3)) &&
                    input.dataType() == DataType.UINT8,
            ) { "Unexpected input tensor: ${input.shape().contentToString()} ${input.dataType()}" }

            check(interpreter.outputTensorCount == 4) {
                "Expected 4 output tensors, found ${interpreter.outputTensorCount}"
            }
            val locations = interpreter.getOutputTensor(0).shape()
            val classes = interpreter.getOutputTensor(1).shape()
            val scores = interpreter.getOutputTensor(2).shape()
            val count = interpreter.getOutputTensor(3).shape()
            val n = locations.getOrNull(1) ?: -1
            check(
                n > 0 &&
                    locations.contentEquals(intArrayOf(1, n, 4)) &&
                    classes.contentEquals(intArrayOf(1, n)) &&
                    scores.contentEquals(intArrayOf(1, n)) &&
                    count.contentEquals(intArrayOf(1)),
            ) {
                "Unexpected output tensors: locations=${locations.contentToString()} " +
                    "classes=${classes.contentToString()} scores=${scores.contentToString()} " +
                    "count=${count.contentToString()}"
            }
            for (i in 0 until 4) {
                check(interpreter.getOutputTensor(i).dataType() == DataType.FLOAT32) {
                    "Output $i is ${interpreter.getOutputTensor(i).dataType()}, expected FLOAT32"
                }
            }
            return n
        }

        private fun floatBuffer(floats: Int): ByteBuffer =
            ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder())
    }
}
