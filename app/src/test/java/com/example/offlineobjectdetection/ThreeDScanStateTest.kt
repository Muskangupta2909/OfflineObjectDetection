package com.example.offlineobjectdetection

import com.example.offlineobjectdetection.data.model.ScanSide
import com.example.offlineobjectdetection.presentation.viewmodel.ThreeDScanUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM tests for the six-side scan model and UI state (no Android framework needed). */
class ThreeDScanStateTest {

    @Test
    fun sides_haveUniqueKeys_inCaptureOrder() {
        assertEquals(listOf("front", "back", "left", "right", "top", "bottom"), ScanSide.entries.map { it.key })
        assertEquals(6, ScanSide.entries.map { it.key }.toSet().size)
    }

    @Test
    fun fromKey_roundTrips_andRejectsUnknownKeys() {
        ScanSide.entries.forEach { assertEquals(it, ScanSide.fromKey(it.key)) }
        assertNull(ScanSide.fromKey(null))
        assertNull(ScanSide.fromKey(""))
        assertNull(ScanSide.fromKey("FRONT")) // keys are lower case
        assertNull(ScanSide.fromKey("side"))
    }

    @Test
    fun nextMissing_withNothingCaptured_startsAtFront() {
        assertEquals(ScanSide.FRONT, ScanSide.nextMissing(emptySet()))
    }

    @Test
    fun nextMissing_skipsCapturedSides() {
        assertEquals(ScanSide.LEFT, ScanSide.nextMissing(setOf(ScanSide.FRONT, ScanSide.BACK)))
    }

    @Test
    fun nextMissing_afterLastSide_wrapsToFirstMissing() {
        assertEquals(ScanSide.BACK, ScanSide.nextMissing(setOf(ScanSide.FRONT, ScanSide.BOTTOM), after = ScanSide.BOTTOM))
    }

    @Test
    fun nextMissing_whenAllCaptured_isNull() {
        assertNull(ScanSide.nextMissing(ScanSide.entries.toSet()))
        assertNull(ScanSide.nextMissing(ScanSide.entries.toSet(), after = ScanSide.TOP))
    }

    @Test
    fun uiState_progressAndCompletion() {
        val empty = ThreeDScanUiState()
        assertEquals(0, empty.capturedCount)
        assertFalse(empty.isComplete)
        assertEquals(0f, empty.progress, 0f)

        val three = ThreeDScanUiState(captured = ScanSide.entries.take(3).associateWith { "/x/${it.key}.jpg" })
        assertEquals(3, three.capturedCount)
        assertFalse(three.isComplete)
        assertEquals(0.5f, three.progress, 1e-6f)

        val all = ThreeDScanUiState(captured = ScanSide.entries.associateWith { "/x/${it.key}.jpg" })
        assertTrue(all.isComplete)
        assertEquals(1f, all.progress, 0f)
    }
}
