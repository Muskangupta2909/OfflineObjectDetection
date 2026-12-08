package com.example.offlineobjectdetection

import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.data.model.ScanHistoryItem
import com.example.offlineobjectdetection.data.model.ScannedObject
import com.example.offlineobjectdetection.data.repository.ScanHistoryRepository
import com.example.offlineobjectdetection.presentation.viewmodel.ScanHistoryUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanHistoryUnitTest {

    @Test
    fun escapeLike_matchesUserTextLiterally() {
        assertEquals("cup", ScanHistoryRepository.escapeLike("cup"))
        assertEquals("100\\%", ScanHistoryRepository.escapeLike("100%"))
        assertEquals("a\\_b", ScanHistoryRepository.escapeLike("a_b"))
        assertEquals("back\\\\slash", ScanHistoryRepository.escapeLike("back\\slash"))
    }

    @Test
    fun uiState_distinguishesEmptyHistoryFromNoSearchResults() {
        val loading = ScanHistoryUiState()
        assertFalse(loading.isHistoryEmpty)
        assertFalse(loading.hasNoSearchResults)

        val empty = ScanHistoryUiState(isLoading = false, totalCount = 0)
        assertTrue(empty.isHistoryEmpty)
        assertFalse(empty.hasNoSearchResults)

        val noMatches = ScanHistoryUiState(isLoading = false, query = "zebra", scans = emptyList(), totalCount = 3)
        assertFalse(noMatches.isHistoryEmpty)
        assertTrue(noMatches.hasNoSearchResults)

        val item = ScanHistoryItem(1, "/i.jpg", "/t.jpg", listOf(ScannedObject("Cup", 0.8f)), 0L, ImageSource.CAMERA)
        val results = ScanHistoryUiState(isLoading = false, scans = listOf(item), totalCount = 1)
        assertFalse(results.isHistoryEmpty)
        assertFalse(results.hasNoSearchResults)
    }

    @Test
    fun primaryObject_isFirstObject() {
        val item = ScanHistoryItem(
            id = 1,
            imagePath = "/i.jpg",
            thumbnailPath = "/t.jpg",
            objects = listOf(ScannedObject("Bottle", 0.9f), ScannedObject("Table", 0.6f)),
            createdAtMillis = 0L,
            source = ImageSource.GALLERY,
        )
        assertEquals("Bottle", item.primaryObject.label)
    }
}
