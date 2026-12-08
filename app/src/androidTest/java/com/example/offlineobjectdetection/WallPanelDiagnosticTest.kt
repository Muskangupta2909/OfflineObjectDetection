package com.example.offlineobjectdetection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.offlineobjectdetection.ai.EfficientDetDetector
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Diagnosis only: what do the app's two existing models output for wall and electric panel images?
 *
 * - Live camera path: the app's EfficientDetDetector (same 320x320 stretch as the live analyzer).
 * - Use photo / gallery path: ML Kit Image Labeling with the same bundled model as the app.
 *
 * Thresholds are lowered to 0.10 to expose near-misses; each result is marked SHOWN if the app
 * itself would display it (>= 0.50). Nothing is asserted about labels; results are recorded in
 * files/diag/results.tsv.
 */
@RunWith(AndroidJUnit4::class)
class WallPanelDiagnosticTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val assets = instrumentation.context.assets
    private val out = File(app.filesDir, "diag").apply { mkdirs() }.resolve("results.tsv")

    @Test
    fun run_existing_models_on_wall_and_panel_images() {
        out.writeText("group\tfile\tmodel\tlabel\tscore\tshown_in_app\tbox_or_note\n")
        val detector = EfficientDetDetector.create(app, scoreThreshold = 0.10f, maxResults = 8)
        val labeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder().setConfidenceThreshold(0.10f).build(),
        )
        try {
            for (group in listOf("walls", "panels")) {
                for (name in assets.list("diag/$group")!!.filter { it.endsWith(".jpg") }.sorted()) {
                    val bitmap = assets.open("diag/$group/$name").use { BitmapFactory.decodeStream(it) }
                        .copy(Bitmap.Config.ARGB_8888, false)

                    val det = detector.detect(
                        Bitmap.createScaledBitmap(bitmap, EfficientDetDetector.INPUT_SIZE, EfficientDetDetector.INPUT_SIZE, true),
                    )
                    if (det.objects.isEmpty()) write(group, name, "EfficientDet", "(none >= 0.10)", 0f, "")
                    det.objects.forEach {
                        val box = "(%.2f,%.2f)-(%.2f,%.2f)".format(it.left, it.top, it.right, it.bottom)
                        write(group, name, "EfficientDet", it.label, it.confidence, box)
                    }

                    val labels = Tasks.await(labeler.process(InputImage.fromBitmap(bitmap, 0)), 30, TimeUnit.SECONDS)
                        .sortedByDescending { it.confidence }
                    if (labels.isEmpty()) write(group, name, "MLKit", "(none >= 0.10)", 0f, "")
                    labels.take(8).forEach { write(group, name, "MLKit", it.text, it.confidence, "whole image, no box") }
                }
            }
        } finally {
            detector.close()
            labeler.close()
        }
    }

    private fun write(group: String, file: String, model: String, label: String, score: Float, note: String) {
        val shown = if (score >= 0.5f) "SHOWN" else "hidden"
        val line = "$group\t$file\t$model\t$label\t${"%.3f".format(score)}\t$shown\t$note"
        Log.i("WALL_PANEL_DIAG", line)
        out.appendText(line + "\n")
    }
}
