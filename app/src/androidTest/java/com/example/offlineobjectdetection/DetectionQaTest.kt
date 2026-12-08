package com.example.offlineobjectdetection

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.media.Image
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.camera.core.impl.TagBundle
import androidx.camera.core.impl.utils.ExifData
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.offlineobjectdetection.ai.EfficientDetDetector
import com.example.offlineobjectdetection.ai.LiveDetectionFrame
import com.example.offlineobjectdetection.ai.MlKitImageLabeler
import com.example.offlineobjectdetection.ai.ObjectDetectionAnalyzer
import com.example.offlineobjectdetection.data.model.DetectedObject
import com.example.offlineobjectdetection.data.repository.ImageLabelingRepository
import com.example.offlineobjectdetection.data.repository.ImageRepository
import com.example.offlineobjectdetection.domain.usecase.LabelImageResult
import com.example.offlineobjectdetection.domain.usecase.LabelImageUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * On-device QA for the existing detection pipeline, using real photos (see
 * `assets/qa_images/ATTRIBUTION.txt`) and the app's own classes and bundled models.
 *
 * Detection *results* (labels/scores/boxes) are recorded, not asserted: nothing here expects a
 * particular label. Assertions only cover structural correctness (boxes inside the image,
 * no unused "???" labels, rotation/EXIF consistency, error handling).
 *
 * Results: `files/qa/results.txt` and annotated PNG images in `files/qa` in the app's
 * internal storage (read with `adb exec-out run-as <pkg> cat files/qa/...`).
 */
@RunWith(AndroidJUnit4::class)
class DetectionQaTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val appContext: Context = instrumentation.targetContext
    private val testAssets = instrumentation.context.assets
    private val outDir = File(appContext.filesDir, "qa").apply { mkdirs() }
    private val results = File(outDir, "results.txt")

    private lateinit var detector: EfficientDetDetector

    @Before
    fun setUp() {
        val start = SystemClock.elapsedRealtime()
        // Lower threshold than the app (0.5) so near-misses are visible in the report.
        detector = EfficientDetDetector.create(appContext, scoreThreshold = REPORT_THRESHOLD, maxResults = 25)
        record("MODEL_INIT_MS ${SystemClock.elapsedRealtime() - start}")
    }

    @After
    fun tearDown() {
        detector.close()
    }

    @Test
    fun objects_efficientDet_and_mlKit() {
        val labeler = MlKitImageLabeler()
        try {
            for (name in OBJECT_IMAGES) {
                val bitmap = loadAsset("qa_images/$name.jpg")
                val result = detect(bitmap)
                checkStructure(result.objects)
                record("EFFICIENTDET $name ${bitmap.width}x${bitmap.height} inference=${result.inferenceTimeMs}ms -> ${describe(result.objects, bitmap)}")
                saveAnnotated(bitmap, result.objects, "det_$name")

                val labels = runBlocking { labeler.label(bitmap) }.sortedByDescending { it.confidence }
                record("MLKIT $name -> " + labels.take(5).joinToString { "${it.text} ${pct(it.confidence)}" }.ifEmpty { "(no labels >= 0.5)" })
            }
        } finally {
            labeler.close()
        }
    }

    @Test
    fun inference_timing_repeated() {
        val bitmap = loadAsset("qa_images/multi.jpg")
        val times = (1..30).map { detect(bitmap).inferenceTimeMs }
        record("TIMING multi x30: first=${times.first()}ms min=${times.min()}ms avg=${"%.1f".format(times.drop(1).average())}ms max=${times.drop(1).max()}ms")
    }

    @Test
    fun image_variants() {
        val base = loadAsset("qa_images/multi.jpg")
        val reference = detect(base).objects

        val variants = linkedMapOf(
            "res_320w" to scaled(base, 320),
            "res_640w" to scaled(base, 640),
            "res_4000w_large" to scaled(base, 4000),
            "portrait_rot90" to rotated(base, 90f),
            "dark_x0.25" to adjusted(base, 0.25f, 0f),
            "bright_x1.8" to adjusted(base, 1.8f, 40f),
            "blurry_1/12" to scaled(scaled(base, base.width / 12), base.width),
        )
        for ((name, bitmap) in variants) {
            val objects = detect(bitmap).objects
            checkStructure(objects)
            val labelsMatch = objects.filter { it.confidence >= APP_THRESHOLD }.map { it.label }.toSet() ==
                reference.filter { it.confidence >= APP_THRESHOLD }.map { it.label }.toSet()
            record("VARIANT $name ${bitmap.width}x${bitmap.height} sameAppLabelsAsOriginal=$labelsMatch -> ${describe(objects, bitmap)}")
            saveAnnotated(bitmap, objects, "var_${name.replace('/', '_')}")
        }

        val blank = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val blankObjects = detect(blank).objects
        record("VARIANT blank_black -> ${describe(blankObjects, blank)}")
        assertTrue("A blank image should give no detections the app would show",
            blankObjects.none { it.confidence >= APP_THRESHOLD })
    }

    /** Live path: simulated camera frames with sensor rotation must give the same upright boxes. */
    @Test
    fun analyzer_rotation_matches_upright_detection() {
        val upright = loadAsset("qa_images/bottle.jpg") // portrait image
        val reference = detect(upright).objects.filter { it.confidence >= APP_THRESHOLD }
        record("ROTATION reference (upright) -> ${describe(reference, upright)}")

        for (rotation in listOf(0, 90, 180, 270)) {
            // A sensor frame is the upright image rotated back by `rotation`.
            val sensorFrame = rotated(upright, -rotation.toFloat())
            var frame: LiveDetectionFrame? = null
            val analyzer = ObjectDetectionAnalyzer(
                createDetector = { EfficientDetDetector.create(appContext) },
                onFrame = { frame = it },
                onDetectorFailed = { throw AssertionError("detector failed", it) },
            )
            analyzer.analyze(FakeRgbaImageProxy(sensorFrame, rotation))
            analyzer.close()

            val f = checkNotNull(frame) { "No frame result for rotation $rotation" }
            assertEquals("upright width (rotation $rotation)", upright.width, f.frameWidth)
            assertEquals("upright height (rotation $rotation)", upright.height, f.frameHeight)
            val bestIous = reference.map { ref -> f.objects.filter { it.label == ref.label }.maxOfOrNull { iou(it, ref) } ?: 0f }
            record("ROTATION $rotation sensorFrame=${sensorFrame.width}x${sensorFrame.height} upright=${f.frameWidth}x${f.frameHeight} bestIoU=${bestIous.map { "%.2f".format(it) }} -> ${describe(f.objects, upright)}")
            bestIous.forEach { assertTrue("Box mismatch after rotation $rotation (IoU $it)", it >= 0.8f) }
        }
    }

    /** Image Detection path: EXIF-rotated JPEGs must be decoded upright by ImageRepository. */
    @Test
    fun exif_orientation_and_invalid_files() = runBlocking {
        val repository = ImageRepository(appContext, "qa_cache")
        val upright = loadAsset("qa_images/bottle.jpg")
        val cases = mapOf(
            ExifInterface.ORIENTATION_ROTATE_90 to 90f,
            ExifInterface.ORIENTATION_ROTATE_180 to 180f,
            ExifInterface.ORIENTATION_ROTATE_270 to 270f,
        )
        for ((tag, degrees) in cases) {
            // Store pixels "as the sensor saw them" and tag them so a viewer rotates by `degrees`.
            val file = File(outDir, "exif_$tag.jpg")
            file.outputStream().use { rotated(upright, -degrees).compress(Bitmap.CompressFormat.JPEG, 92, it) }
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, tag.toString())
                saveAttributes()
            }
            val decoded = repository.loadPreviewBitmap(file)
            val objects = detect(decoded).objects
            record("EXIF tag=$tag (${degrees.toInt()}deg) decoded=${decoded.width}x${decoded.height} expectedUpright=${upright.width}x${upright.height} -> ${describe(objects, decoded)}")
            assertEquals("EXIF $tag width", upright.width, decoded.width)
            assertEquals("EXIF $tag height", upright.height, decoded.height)
        }

        // Large file: decoded for display at most 2048 px.
        val large = File(outDir, "large.jpg")
        large.outputStream().use { scaled(upright, 4000).compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val largeDecoded = repository.loadPreviewBitmap(large)
        record("LARGE_FILE ${large.length() / 1024}KB decoded=${largeDecoded.width}x${largeDecoded.height}")
        assertTrue(max(largeDecoded.width, largeDecoded.height) <= 2048)

        // Invalid and missing files through the labeling use case (Image Detection path).
        val useCase = LabelImageUseCase(ImageLabelingRepository(repository, MlKitImageLabeler()))
        val corrupt = File(outDir, "corrupt.jpg").apply { writeText("not an image ".repeat(200)) }
        val empty = File(outDir, "empty.jpg").apply { writeBytes(ByteArray(0)) }
        val missing = File(outDir, "does_not_exist.jpg")
        for (file in listOf(corrupt, empty, missing)) {
            val result = useCase(file)
            record("INVALID ${file.name} -> ${result::class.simpleName}")
            assertEquals(LabelImageResult.InvalidImage, result)
        }
    }

    // --- helpers -------------------------------------------------------------------------

    /** Same input path as the live analyzer: stretch to the model's square input. */
    private fun detect(bitmap: Bitmap) =
        detector.detect(Bitmap.createScaledBitmap(bitmap, EfficientDetDetector.INPUT_SIZE, EfficientDetDetector.INPUT_SIZE, true))

    private fun checkStructure(objects: List<DetectedObject>) {
        objects.forEach {
            assertTrue("box out of range: $it", it.left in 0f..1f && it.right in 0f..1f && it.top in 0f..1f && it.bottom in 0f..1f)
            assertTrue("empty box: $it", it.right > it.left && it.bottom > it.top)
            assertTrue("unused label slot reported: $it", it.label != "???")
        }
        assertEquals("not sorted by confidence", objects.sortedByDescending { it.confidence }, objects)
    }

    private fun describe(objects: List<DetectedObject>, bitmap: Bitmap): String =
        if (objects.isEmpty()) "(none >= $REPORT_THRESHOLD)" else objects.joinToString("; ") {
            val shown = if (it.confidence >= APP_THRESHOLD) "SHOWN" else "below-app-threshold"
            "${it.label} ${pct(it.confidence)} [$shown] box(px)=(${(it.left * bitmap.width).toInt()},${(it.top * bitmap.height).toInt()})-(${(it.right * bitmap.width).toInt()},${(it.bottom * bitmap.height).toInt()})"
        }

    private fun pct(v: Float) = "${(v * 100).toInt()}%"

    private fun iou(a: DetectedObject, b: DetectedObject): Float {
        val w = min(a.right, b.right) - max(a.left, b.left)
        val h = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (w <= 0 || h <= 0) return 0f
        val inter = w * h
        val union = (a.right - a.left) * (a.bottom - a.top) + (b.right - b.left) * (b.bottom - b.top) - inter
        return inter / union
    }

    private fun loadAsset(path: String): Bitmap =
        testAssets.open(path).use { BitmapFactory.decodeStream(it) }
            .copy(Bitmap.Config.ARGB_8888, false)

    private fun scaled(src: Bitmap, width: Int): Bitmap =
        Bitmap.createScaledBitmap(src, width, (src.height.toLong() * width / src.width).toInt(), true)

    private fun rotated(src: Bitmap, degrees: Float): Bitmap =
        Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(degrees) }, true)
            .copy(Bitmap.Config.ARGB_8888, false)

    private fun adjusted(src: Bitmap, scale: Float, offset: Float): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val m = ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, offset,
            0f, scale, 0f, 0f, offset,
            0f, 0f, scale, 0f, offset,
            0f, 0f, 0f, 1f, 0f,
        ))
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(m) })
        return out
    }

    private fun saveAnnotated(src: Bitmap, objects: List<DetectedObject>, name: String) {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val stroke = max(3f, src.width / 250f)
        val box = Paint().apply { style = Paint.Style.STROKE; strokeWidth = stroke }
        val text = Paint().apply { color = Color.WHITE; textSize = max(24f, src.width / 40f); isAntiAlias = true }
        val bg = Paint()
        objects.forEach {
            val shown = it.confidence >= APP_THRESHOLD
            box.color = if (shown) Color.GREEN else Color.YELLOW
            bg.color = box.color
            val l = it.left * src.width; val t = it.top * src.height
            canvas.drawRect(l, t, it.right * src.width, it.bottom * src.height, box)
            val label = "${it.label} ${pct(it.confidence)}"
            canvas.drawRect(l, t, l + text.measureText(label) + 8, t + text.textSize + 6, bg)
            canvas.drawText(label, l + 4, t + text.textSize, text.apply { color = Color.BLACK })
        }
        File(outDir, "$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun record(line: String) {
        Log.i("QA_RESULT", line)
        results.appendText(line + "\n")
    }

    /** RGBA_8888 ImageProxy backed by a bitmap, like CameraX ImageAnalysis frames. */
    private class FakeRgbaImageProxy(bitmap: Bitmap, private val rotation: Int) : ImageProxy {
        private val w = bitmap.width
        private val h = bitmap.height
        private val buffer: ByteBuffer = ByteBuffer.allocateDirect(w * h * 4).also {
            bitmap.copy(Bitmap.Config.ARGB_8888, false).copyPixelsToBuffer(it); it.rewind()
        }
        private var crop = Rect(0, 0, w, h)
        private val plane = object : ImageProxy.PlaneProxy {
            override val rowStride: Int = w * 4
            override val pixelStride: Int = 4
            override val buffer: ByteBuffer = this@FakeRgbaImageProxy.buffer
        }
        private val info = object : ImageInfo {
            override fun getTagBundle(): TagBundle = TagBundle.emptyBundle()
            override fun getTimestamp() = 0L
            override fun getRotationDegrees() = rotation
            override fun populateExifData(exifBuilder: ExifData.Builder) = Unit
        }
        override fun close() = Unit
        override val cropRect: Rect get() = crop
        override fun setCropRect(rect: Rect?) { crop = rect ?: Rect(0, 0, w, h) }
        override val format: Int = android.graphics.PixelFormat.RGBA_8888
        override val height: Int = h
        override val width: Int = w
        override val timestamp: Long = 0L
        override fun getPlanes(): Array<ImageProxy.PlaneProxy> = arrayOf(plane)
        override fun getImageInfo(): ImageInfo = info
        @SuppressLint("UnsafeOptInUsageError")
        override fun getImage(): Image? = null
    }

    private companion object {
        const val REPORT_THRESHOLD = 0.3f
        const val APP_THRESHOLD = 0.5f
        val OBJECT_IMAGES = listOf("pen", "bottle", "phone", "book", "chair", "laptop", "panel", "panel2", "multi")
    }
}
