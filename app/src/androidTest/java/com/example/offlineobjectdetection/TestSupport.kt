package com.example.offlineobjectdetection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File

/** Shared helpers for the on-device tests. Test images come from androidTest assets only. */
internal object TestSupport {
    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val appContext get() = instrumentation.targetContext

    /** A real photo from `androidTest/assets/qa_images` (see its ATTRIBUTION.txt). */
    fun qaBitmap(name: String): Bitmap =
        instrumentation.context.assets.open("qa_images/$name.jpg").use { BitmapFactory.decodeStream(it) }

    fun writeJpeg(file: File, bitmap: Bitmap, quality: Int = 90): File {
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return file
    }

    /** Copies a QA photo to [file] as a JPEG. */
    fun qaJpeg(name: String, file: File): File = writeJpeg(file, qaBitmap(name))

    fun solidBitmap(width: Int, height: Int, color: Int = Color.BLACK): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    /** A fresh, empty directory inside the app's cache. */
    fun tempDir(name: String): File =
        File(appContext.cacheDir, "test_${name}_${System.nanoTime()}").apply { deleteRecursively(); mkdirs() }

    /** Waits (max [timeoutMs]) until the flow emits a value matching [predicate]. */
    fun <T> Flow<T>.await(timeoutMs: Long = 20_000, predicate: (T) -> Boolean): T =
        runBlocking { withTimeout(timeoutMs) { first(predicate) } }
}
