package com.example.offlineobjectdetection.presentation.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * UI state for the camera permission flow.
 */
sealed interface CameraPermissionUiState {
    /** The permission has not been requested yet in this session. */
    data object NotRequested : CameraPermissionUiState

    /** The system permission dialog is currently being shown. */
    data object Requesting : CameraPermissionUiState

    /** The camera permission is granted. */
    data object Granted : CameraPermissionUiState

    /** The user denied the permission, but the system dialog can be shown again. */
    data object Denied : CameraPermissionUiState

    /**
     * The user denied the permission and the system will no longer show the dialog
     * ("Don't ask again", or denied twice on Android 11+). Only the app settings can grant it.
     */
    data object PermanentlyDenied : CameraPermissionUiState
}

/**
 * Holds the camera permission state.
 *
 * The ViewModel does not hold an Android [android.content.Context]. The UI layer performs the
 * Android-specific checks (current permission status, rationale) and reports the results here.
 * This keeps the logic simple to unit test and safe across configuration changes.
 */
class CameraPermissionViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<CameraPermissionUiState>(CameraPermissionUiState.NotRequested)
    val uiState: StateFlow<CameraPermissionUiState> = _uiState.asStateFlow()

    /**
     * Called with the current system permission status, for example when the screen resumes.
     * This picks up a permission granted or revoked from the system settings.
     */
    fun onPermissionStatusChecked(isGranted: Boolean) {
        _uiState.update { current ->
            when {
                isGranted -> CameraPermissionUiState.Granted
                current == CameraPermissionUiState.Granted -> CameraPermissionUiState.Denied
                else -> current
            }
        }
    }

    /** Called just before the system permission dialog is launched. */
    fun onPermissionRequested() {
        _uiState.value = CameraPermissionUiState.Requesting
    }

    /**
     * Called with the result of the system permission dialog.
     *
     * @param shouldShowRationale the value of `shouldShowRequestPermissionRationale` after the
     * result. `false` after a denial means the system will not show the dialog again.
     */
    fun onPermissionResult(isGranted: Boolean, shouldShowRationale: Boolean) {
        _uiState.value = when {
            isGranted -> CameraPermissionUiState.Granted
            shouldShowRationale -> CameraPermissionUiState.Denied
            else -> CameraPermissionUiState.PermanentlyDenied
        }
    }
}
