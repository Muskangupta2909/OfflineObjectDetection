package com.example.offlineobjectdetection.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.offlineobjectdetection.data.model.ScanHistoryItem
import com.example.offlineobjectdetection.data.repository.ScanHistoryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** UI state of the History screen. */
data class ScanHistoryUiState(
    val isLoading: Boolean = true,
    val query: String = "",
    /** Scans matching [query], newest first. */
    val scans: List<ScanHistoryItem> = emptyList(),
    /** Total number of saved scans, ignoring the search. */
    val totalCount: Int = 0,
) {
    val isHistoryEmpty: Boolean get() = !isLoading && totalCount == 0
    val hasNoSearchResults: Boolean get() = !isLoading && totalCount > 0 && scans.isEmpty()
}

/** History list, search, delete and clear-all. Updates automatically from Room. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScanHistoryViewModel(
    private val repository: ScanHistoryRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val query: StateFlow<String> = savedStateHandle.getStateFlow(KEY_QUERY, "")

    val uiState: StateFlow<ScanHistoryUiState> = combine(
        query,
        query.flatMapLatest { repository.observeScans(it) },
        repository.observeCount(),
    ) { currentQuery, scans, count ->
        ScanHistoryUiState(isLoading = false, query = currentQuery, scans = scans, totalCount = count)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanHistoryUiState())

    /** The most recent scans, for the home screen. */
    val recentScans: StateFlow<List<ScanHistoryItem>?> = repository.observeRecent(RECENT_LIMIT)
        .map<List<ScanHistoryItem>, List<ScanHistoryItem>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onQueryChange(newQuery: String) {
        savedStateHandle[KEY_QUERY] = newQuery
    }

    fun deleteScan(id: Long) {
        viewModelScope.launch {
            runCatching { repository.deleteScan(id) }.onFailure { Log.e(TAG, "Delete failed", it) }
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            runCatching { repository.clearAll() }.onFailure { Log.e(TAG, "Clear all failed", it) }
        }
    }

    companion object {
        private const val TAG = "ScanHistoryViewModel"
        private const val KEY_QUERY = "query"
        const val RECENT_LIMIT = 3

        val Factory = viewModelFactory {
            initializer {
                ScanHistoryViewModel(
                    repository = ScanHistoryRepository.create(checkNotNull(this[APPLICATION_KEY])),
                    savedStateHandle = createSavedStateHandle(),
                )
            }
        }
    }
}

/** UI state of the scan detail screen. */
sealed interface ScanDetailUiState {
    data object Loading : ScanDetailUiState
    data class Found(val scan: ScanHistoryItem) : ScanDetailUiState
    /** The scan does not exist (for example it was deleted). */
    data object NotFound : ScanDetailUiState
}

/** One saved scan, identified by the `scanId` navigation argument. */
class ScanDetailViewModel(
    private val repository: ScanHistoryRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val scanId: Long = checkNotNull(savedStateHandle.get<Long>(KEY_SCAN_ID)) { "Missing scanId" }

    val uiState: StateFlow<ScanDetailUiState> = repository.observeScan(scanId)
        .map { scan -> if (scan == null) ScanDetailUiState.NotFound else ScanDetailUiState.Found(scan) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanDetailUiState.Loading)

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            runCatching { repository.deleteScan(scanId) }
                .onSuccess { onDeleted() }
                .onFailure { Log.e("ScanDetailViewModel", "Delete failed", it) }
        }
    }

    companion object {
        const val KEY_SCAN_ID = "scanId"

        val Factory = viewModelFactory {
            initializer {
                ScanDetailViewModel(
                    repository = ScanHistoryRepository.create(checkNotNull(this[APPLICATION_KEY])),
                    savedStateHandle = createSavedStateHandle(),
                )
            }
        }
    }
}
