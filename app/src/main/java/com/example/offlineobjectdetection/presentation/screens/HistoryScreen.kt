package com.example.offlineobjectdetection.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.data.model.ScanHistoryItem
import com.example.offlineobjectdetection.presentation.components.EmptyStateCard
import com.example.offlineobjectdetection.presentation.components.ScanHistoryRow
import com.example.offlineobjectdetection.presentation.components.ScreenTitle
import com.example.offlineobjectdetection.presentation.viewmodel.ScanHistoryUiState
import com.example.offlineobjectdetection.presentation.viewmodel.ScanHistoryViewModel
import com.example.offlineobjectdetection.ui.theme.ErrorRed

/** Saved scans with search, delete and clear-all. Updates automatically. */
@Composable
fun HistoryScreen(
    onStartScanning: () -> Unit,
    onOpenScan: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScanHistoryViewModel = viewModel(factory = ScanHistoryViewModel.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HistoryContent(
        uiState = uiState,
        onQueryChange = viewModel::onQueryChange,
        onOpenScan = onOpenScan,
        onDeleteScan = viewModel::deleteScan,
        onClearAll = viewModel::clearAll,
        onStartScanning = onStartScanning,
        modifier = modifier,
    )
}

@Composable
private fun HistoryContent(
    uiState: ScanHistoryUiState,
    onQueryChange: (String) -> Unit,
    onOpenScan: (Long) -> Unit,
    onDeleteScan: (Long) -> Unit,
    onClearAll: () -> Unit,
    onStartScanning: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmClearAll by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle(title = stringResource(R.string.history_title), modifier = Modifier.weight(1f))
                if (uiState.totalCount > 0) {
                    TextButton(onClick = { confirmClearAll = true }, modifier = Modifier.padding(end = 8.dp)) {
                        Text(stringResource(R.string.history_clear_all), color = ErrorRed)
                    }
                }
            }

            when {
                uiState.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                uiState.isHistoryEmpty -> EmptyStateCard(
                    icon = R.drawable.ic_history,
                    title = stringResource(R.string.history_empty_title),
                    message = stringResource(R.string.history_empty_message),
                    actionText = stringResource(R.string.history_scan_now),
                    onAction = onStartScanning,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )

                else -> {
                    SearchField(
                        query = uiState.query,
                        onQueryChange = onQueryChange,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                    if (uiState.hasNoSearchResults) {
                        EmptyStateCard(
                            icon = R.drawable.ic_search,
                            title = stringResource(R.string.history_no_results_title),
                            message = stringResource(R.string.history_no_results_message, uiState.query.trim()),
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    } else {
                        ScanList(
                            scans = uiState.scans,
                            onOpenScan = onOpenScan,
                            onDeleteScan = { pendingDelete = it },
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { id ->
        val label = uiState.scans.firstOrNull { it.id == id }?.primaryObject?.label.orEmpty()
        ConfirmDialog(
            title = stringResource(R.string.history_delete_title),
            message = stringResource(R.string.history_delete_message, label),
            confirmText = stringResource(R.string.history_delete_confirm),
            onConfirm = { onDeleteScan(id); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }
    if (confirmClearAll) {
        ConfirmDialog(
            title = stringResource(R.string.history_clear_title),
            message = stringResource(R.string.history_clear_message, uiState.totalCount),
            confirmText = stringResource(R.string.history_clear_confirm),
            onConfirm = { onClearAll(); confirmClearAll = false },
            onDismiss = { confirmClearAll = false },
        )
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        placeholder = { Text(stringResource(R.string.history_search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.history_search_clear))
                }
            }
        },
    )
}

@Composable
private fun ScanList(
    scans: List<ScanHistoryItem>,
    onOpenScan: (Long) -> Unit,
    onDeleteScan: (Long) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(scans, key = { it.id }) { scan ->
            ScanHistoryRow(
                scan = scan,
                onClick = { onOpenScan(scan.id) },
                onDelete = { onDeleteScan(scan.id) },
            )
        }
    }
}

@Composable
internal fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmText, color = ErrorRed) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
