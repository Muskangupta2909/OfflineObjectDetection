package com.example.offlineobjectdetection

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.offlineobjectdetection.ai.EfficientDetDetector
import com.example.offlineobjectdetection.data.model.DetectedObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Contract of the Live Detection model wrapper (EfficientDet-Lite0, LiteRT 1.4.2):
 * every result must be well-formed, and objects the model already finds in the QA photos must
 * keep being found (regression). Expected objects come from what is actually in each photo.
 */
@RunWith(AndroidJUnit4::class)
class EfficientDetContractTest {

    private lateinit var detector: EfficientDetDetector
    private val labels: List<String> by lazy {
        TestSupport.appContext.assets.open(EfficientDetDetector.LABELS_ASSET).bufferedReader().readLines()
    }

    @Before
    fun setUp() {
        detector = EfficientDetDetector.create(TestSupport.appContext)
    }

    @After
    fun tearDown() = detector.close()

    private fun detect(name: String): List<DetectedObject> = detector.detect(scaled(TestSupport.qaBitmap(name))).objects

    private fun scaled(b: Bitmap) =
        Bitmap.createScaledBitmap(b, EfficientDetDetector.INPUT_SIZE, EfficientDetDetector.INPUT_SIZE, true)

    @Test
    fun labelMap_has90Slots_andCocoClassesUsedByTheApp() {
        assertEquals(90, labels.size)
        listOf("person", "bottle", "cell phone", "laptop", "chair", "dining table", "book", "mouse", "keyboard")
            .forEach { assertTrue("missing $it", it in labels) }
    }

    @Test
    fun wrongInputSize_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            detector.detect(TestSupport.solidBitmap(640, 480))
        }
    }

    @Test
    fun results_areWellFormed_forEveryQaImage() {
        for (name in listOf("pen", "bottle", "phone", "book", "chair", "laptop", "panel", "panel2", "multi")) {
            val result = detector.detect(scaled(TestSupport.qaBitmap(name)))
            val objects = result.objects
            assertTrue("$name: too many results", objects.size <= 10)
            assertEquals("$name: not sorted by confidence", objects.sortedByDescending { it.confidence }, objects)
            assertTrue("$name: inference time ${result.inferenceTimeMs}", result.inferenceTimeMs in 0..5_000)
            for (o in objects) {
                assertTrue("$name: score ${o.confidence} below 0.5", o.confidence >= 0.5f && o.confidence <= 1f)
                assertTrue("$name: box outside 0..1: $o", listOf(o.left, o.top, o.right, o.bottom).all { it in 0f..1f })
                assertTrue("$name: empty box $o", o.right > o.left && o.bottom > o.top)
                assertTrue("$name: unused label slot $o", o.label != "???")
                assertEquals("$name: label does not match class index", labels[o.classIndex], o.label)
            }
        }
    }

    @Test
    fun plainImages_produceNoDetections() {
        for (color in listOf(Color.BLACK, Color.WHITE, Color.GRAY)) {
            val objects = detector.detect(TestSupport.solidBitmap(EfficientDetDetector.INPUT_SIZE, EfficientDetDetector.INPUT_SIZE, color)).objects
            assertTrue("plain image gave $objects", objects.isEmpty())
        }
    }

    @Test
    fun sameImageTwice_givesIdenticalResults() {
        val input = scaled(TestSupport.qaBitmap("multi"))
        assertEquals(detector.detect(input).objects, detector.detect(input).objects)
    }

    @Test
    fun regression_findsTheMainObjects() {
        fun assertFound(name: String, label: String) {
            val found = detect(name)
            assertTrue("$name: expected '$label', got ${found.map { "${it.label} ${it.confidence}" }}", found.any { it.label == label })
        }
        assertFound("laptop", "laptop")
        assertFound("chair", "chair")
        assertFound("multi", "mouse")
        assertFound("multi", "cell phone")
        assertFound("book", "book")
    }

    @Test
    fun multipleObjects_inOneImage_areReportedSeparately() {
        val objects = detect("multi")
        assertTrue("expected at least 2 objects, got $objects", objects.size >= 2)
        assertTrue(objects.map { it.label }.toSet().size >= 2)
    }
}
