package com.example.offlineobjectdetection.data.repository

import com.example.offlineobjectdetection.data.model.ScanSide
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Stores six-side 3D scan sessions in internal storage, separate from Scan History and the
 * camera cache:
 *
 * ```
 * files/3d_scans/<sessionId>/front.jpg ... bottom.jpg
 * files/3d_scans/<sessionId>/manifest.json
 * ```
 *
 * Captures are first written to a temporary file and only replace a side's image once saving
 * succeeded, so a failed retake never loses the previous photo. Plain file I/O only (no Android
 * APIs), so it can be unit-tested on the JVM. Call from a background thread.
 */
class ThreeDScanRepository(
    storageRoot: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    val scansDir: File = File(storageRoot, DIRECTORY)

    /** Creates a new, empty session and returns its id. */
    fun createSession(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(clock()))
        val id = "scan_${stamp}_${UUID.randomUUID().toString().take(6)}"
        val dir = sessionDir(id)
        if (!dir.mkdirs() && !dir.isDirectory) throw IOException("Could not create ${dir.name}")
        writeManifest(id)
        return id
    }

    fun sessionExists(sessionId: String): Boolean = sessionDir(sessionId).isDirectory

    /** A temporary file for capturing [side]; commit it with [commitCapture]. */
    fun newCaptureFile(sessionId: String, side: ScanSide): File {
        val dir = sessionDir(sessionId).apply { mkdirs() }
        return File(dir, "${side.key}.capture_${clock()}.tmp")
    }

    /** Makes a successful capture the image for [side], replacing any earlier one. */
    fun commitCapture(sessionId: String, side: ScanSide, captured: File): File {
        if (!captured.isFile || captured.length() == 0L) throw IOException("Capture file is empty")
        val target = sideFile(sessionId, side)
        if (target.exists() && !target.delete()) throw IOException("Could not replace ${target.name}")
        if (!captured.renameTo(target)) {
            captured.copyTo(target, overwrite = true)
            captured.delete()
        }
        writeManifest(sessionId)
        return target
    }

    /** Deletes a failed or abandoned capture file. */
    fun discardCapture(file: File) {
        file.delete()
    }

    /** The image file of every captured side, in capture order. */
    fun capturedSides(sessionId: String): Map<ScanSide, File> =
        ScanSide.entries.associateWith { sideFile(sessionId, it) }
            .filterValues { it.isFile && it.length() > 0L }

    /** Deletes a whole session folder. */
    fun deleteSession(sessionId: String) {
        sessionDir(sessionId).deleteRecursively()
    }

    /** Removes leftover temporary capture files (e.g. after the app was killed mid-capture). */
    fun cleanTemporaryFiles(sessionId: String) {
        sessionDir(sessionId).listFiles { f -> f.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    fun sideFile(sessionId: String, side: ScanSide): File = File(sessionDir(sessionId), "${side.key}.jpg")

    private fun sessionDir(sessionId: String): File {
        require(SESSION_ID.matches(sessionId)) { "Invalid session id" }
        return File(scansDir, sessionId)
    }

    /** Small manifest for a future reconstruction step: which sides exist, and when. */
    private fun writeManifest(sessionId: String) {
        val sides = capturedSides(sessionId)
        val json = buildString {
            append("{\n  \"session\": \"").append(sessionId).append("\",\n")
            append("  \"updatedAt\": ").append(clock()).append(",\n")
            append("  \"sides\": {")
            append(sides.entries.joinToString(",") { (side, file) -> "\n    \"${side.key}\": \"${file.name}\"" })
            append(if (sides.isEmpty()) "},\n" else "\n  },\n")
            append("  \"complete\": ").append(sides.size == ScanSide.entries.size).append("\n}\n")
        }
        File(sessionDir(sessionId), MANIFEST).writeText(json)
    }

    companion object {
        const val DIRECTORY = "3d_scans"
        const val MANIFEST = "manifest.json"
        private val SESSION_ID = Regex("scan_[0-9]{8}_[0-9]{6}_[a-f0-9-]{6}")
    }
}
