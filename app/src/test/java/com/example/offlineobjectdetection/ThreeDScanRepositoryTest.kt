package com.example.offlineobjectdetection

import com.example.offlineobjectdetection.data.model.ScanSide
import com.example.offlineobjectdetection.data.repository.ThreeDScanRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class ThreeDScanRepositoryTest {

    private val root: File = Files.createTempDirectory("3dscan").toFile()
    private val repository = ThreeDScanRepository(root, clock = { 1_765_000_000_000L })

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun capture(sessionId: String, side: ScanSide, bytes: String = "jpeg-${side.key}"): File {
        val tmp = repository.newCaptureFile(sessionId, side)
        tmp.writeText(bytes)
        return repository.commitCapture(sessionId, side, tmp)
    }

    @Test
    fun newSession_isEmpty_andStoredInItsOwnFolder() {
        val id = repository.createSession()
        assertTrue(repository.sessionExists(id))
        assertTrue(File(root, "3d_scans/$id").isDirectory)
        assertTrue(repository.capturedSides(id).isEmpty())
        assertTrue(File(root, "3d_scans/$id/manifest.json").readText().contains("\"complete\": false"))
    }

    @Test
    fun captureAllSix_completesManifest() {
        val id = repository.createSession()
        ScanSide.entries.forEach { capture(id, it) }
        assertEquals(ScanSide.entries.toList(), repository.capturedSides(id).keys.toList())
        val manifest = File(root, "3d_scans/$id/manifest.json").readText()
        assertTrue(manifest.contains("\"complete\": true"))
        assertTrue(manifest.contains("\"bottom\": \"bottom.jpg\""))
    }

    @Test
    fun retake_replacesOnlyThatSide() {
        val id = repository.createSession()
        capture(id, ScanSide.FRONT, "first")
        capture(id, ScanSide.TOP, "top")
        capture(id, ScanSide.FRONT, "second")
        assertEquals("second", repository.sideFile(id, ScanSide.FRONT).readText())
        assertEquals("top", repository.sideFile(id, ScanSide.TOP).readText())
        assertEquals(2, repository.capturedSides(id).size)
    }

    @Test
    fun failedCapture_keepsPreviousImage() {
        val id = repository.createSession()
        capture(id, ScanSide.LEFT, "good")
        val empty = repository.newCaptureFile(id, ScanSide.LEFT) // camera wrote nothing
        val result = runCatching { repository.commitCapture(id, ScanSide.LEFT, empty) }
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("good", repository.sideFile(id, ScanSide.LEFT).readText())
    }

    @Test
    fun temporaryFiles_areNotSides_andAreCleaned() {
        val id = repository.createSession()
        repository.newCaptureFile(id, ScanSide.BACK).writeText("partial")
        assertTrue(repository.capturedSides(id).isEmpty())
        repository.cleanTemporaryFiles(id)
        assertTrue(File(root, "3d_scans/$id").listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    @Test
    fun sessions_areSeparate_andDeletable() {
        val a = repository.createSession()
        Thread.sleep(2)
        val b = repository.createSession()
        capture(a, ScanSide.FRONT)
        assertTrue(repository.capturedSides(b).isEmpty())
        repository.deleteSession(a)
        assertFalse(repository.sessionExists(a))
        assertTrue(repository.sessionExists(b))
    }

    @Test
    fun invalidSessionId_isRejected() {
        val result = runCatching { repository.sideFile("../../etc", ScanSide.FRONT) }
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun nextMissing_followsCaptureOrder_andWraps() {
        assertEquals(ScanSide.FRONT, ScanSide.nextMissing(emptySet()))
        assertEquals(ScanSide.BACK, ScanSide.nextMissing(setOf(ScanSide.FRONT), after = ScanSide.FRONT))
        // Retook TOP with FRONT missing: wraps around to FRONT.
        val allButFront = ScanSide.entries.toSet() - ScanSide.FRONT
        assertEquals(ScanSide.FRONT, ScanSide.nextMissing(allButFront, after = ScanSide.TOP))
        assertNull(ScanSide.nextMissing(ScanSide.entries.toSet()))
    }
}
