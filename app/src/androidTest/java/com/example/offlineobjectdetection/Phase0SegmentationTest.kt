package com.example.offlineobjectdetection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/**
 * Phase 0 only: does the converted u2netp model run in the app's LiteRT 1.4.2 on the phone,
 * and does it match the PC result on the six real images of an existing 3D scan session?
 * Results: files/phase0/results.txt and mask PNGs (read with run-as).
 */
@RunWith(AndroidJUnit4::class)
class Phase0SegmentationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val assets = instrumentation.context.assets
    private val out = File(app.filesDir, "phase0").apply { mkdirs() }
    private val log = File(out, "results.txt")
    private val sides = listOf("front", "back", "left", "right", "top", "bottom")
    private val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val std = floatArrayOf(0.229f, 0.224f, 0.225f)

    @Test
    fun u2netp_runs_in_litert_142_on_real_scan_images() {
        log.writeText("")
        // -e session <id> picks the session the PC predictions were made from; default: newest.
        val requested = InstrumentationRegistry.getArguments().getString("session")
        val session = File(app.filesDir, "3d_scans").listFiles()?.filter { it.isDirectory }
            ?.let { all -> if (requested != null) all.firstOrNull { it.name == requested } else all.maxByOrNull { it.name } }
            ?: error("3D scan session not found on the device: ${requested ?: "(newest)"}")
        record("SESSION ${session.name}")
        for (variant in listOf("float32", "float16")) runVariant(variant, session)
    }

    private fun runVariant(variant: String, session: File) {
        val bytes = assets.open("phase0/u2netp_$variant.tflite").use { it.readBytes() }
        val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { rewind() }
        val nativeBefore = Debug.getNativeHeapAllocatedSize()
        val t0 = SystemClock.elapsedRealtime()
        val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(4))
        interpreter.allocateTensors()
        val loadMs = SystemClock.elapsedRealtime() - t0
        val input = interpreter.getInputTensor(0)
        assertTrue("input shape ${input.shape().contentToString()}", input.shape().contentEquals(intArrayOf(1, 320, 320, 3)))
        val outShapes = (0 until interpreter.outputTensorCount).map { interpreter.getOutputTensor(it).shape().contentToString() }
        record("$variant LOAD ${loadMs}ms size=${bytes.size / 1024}KB input=${input.shape().contentToString()} ${input.dataType()} outputs=$outShapes")

        val inBuf = ByteBuffer.allocateDirect(320 * 320 * 3 * 4).order(ByteOrder.nativeOrder())
        val outBufs = (0 until interpreter.outputTensorCount).associateWith {
            ByteBuffer.allocateDirect(interpreter.getOutputTensor(it).numBytes()).order(ByteOrder.nativeOrder())
        }
        val pixels = IntArray(320 * 320)
        val times = mutableListOf<Long>()
        for (side in sides) {
            val file = File(session, "$side.jpg")
            val src = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })
            val scaled = Bitmap.createScaledBitmap(src, 320, 320, true)
            scaled.getPixels(pixels, 0, 320, 0, 0, 320, 320)
            var maxV = 1f
            for (p in pixels) maxV = max(maxV, max((p shr 16 and 255).toFloat(), max((p shr 8 and 255).toFloat(), (p and 255).toFloat())))
            inBuf.rewind()
            for (p in pixels) {
                inBuf.putFloat(((p shr 16 and 255) / maxV - mean[0]) / std[0])
                inBuf.putFloat(((p shr 8 and 255) / maxV - mean[1]) / std[1])
                inBuf.putFloat(((p and 255) / maxV - mean[2]) / std[2])
            }
            inBuf.rewind(); outBufs.values.forEach { it.rewind() }
            val t = SystemClock.elapsedRealtime()
            interpreter.runForMultipleInputsOutputs(arrayOf(inBuf), outBufs)
            val ms = SystemClock.elapsedRealtime() - t
            times += ms

            val d0 = outBufs.getValue(0).apply { rewind() }.asFloatBuffer()
            val pred = FloatArray(320 * 320) { d0.get(it) }
            val lo = pred.min(); val hi = pred.max()
            for (i in pred.indices) pred[i] = (pred[i] - lo) / max(hi - lo, 1e-6f)
            val pc = loadNpy("phase0/pc_pred_$side.npy")
            assertEquals(pred.size, pc.size)
            var inter = 0; var union = 0; var maxDiff = 0f
            for (i in pred.indices) {
                val a = pred[i] > 0.5f; val b = pc[i] > 0.5f
                if (a && b) inter++
                if (a || b) union++
                maxDiff = max(maxDiff, abs(pred[i] - pc[i]))
            }
            val area = pred.count { it > 0.5f } * 100f / pred.size
            record("$variant $side inference=${ms}ms maskArea=${"%.1f".format(area)}% IoUvsPC=${"%.4f".format(inter.toFloat() / max(union, 1))} max|diff|vsPC=${"%.3f".format(maxDiff)}")
            if (variant == "float32") saveMask(pred, File(out, "mask_$side.png"))
            src.recycle(); scaled.recycle()
        }
        val nativeAfter = Debug.getNativeHeapAllocatedSize()
        record("$variant SUMMARY first=${times.first()}ms avgRest=${"%.0f".format(times.drop(1).average())}ms nativeHeapDelta=${(nativeAfter - nativeBefore) / 1_048_576}MB")
        interpreter.close()
    }

    /** Minimal reader for a float32 little-endian .npy (C order). */
    private fun loadNpy(path: String): FloatArray {
        val b = assets.open(path).use { it.readBytes() }
        val headerLen = (b[8].toInt() and 255) or ((b[9].toInt() and 255) shl 8)
        val bb = ByteBuffer.wrap(b, 10 + headerLen, b.size - 10 - headerLen).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(bb.remaining()) { bb.get(it) }
    }

    private fun saveMask(pred: FloatArray, file: File) {
        val bmp = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        bmp.setPixels(IntArray(pred.size) { if (pred[it] > 0.5f) -1 else 0xFF000000.toInt() }, 0, 320, 0, 0, 320, 320)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    private fun record(line: String) {
        Log.i("PHASE0", line)
        log.appendText(line + "\n")
    }
}
