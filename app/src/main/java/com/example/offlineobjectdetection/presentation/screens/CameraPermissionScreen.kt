 package com.example.offlineobjectdetection.presentation.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.presentation.viewmodel.CameraPermissionUiState
import com.example.offlineobjectdetection.presentation.viewmodel.CameraPermissionViewModel
import com.example.offlineobjectdetection.ui.theme.OfflineObjectDetectionTheme

/**
 * Asks for the camera permission and shows the matching UI for each permission state.
 *
 * Uses the Activity Result API with the [ActivityResultContracts.RequestPermission] contract.
 *
 * @param grantedContent shown once the permission is granted.
 */
@Composable
fun CameraPermissionScreen(
    modifier: Modifier = Modifier,
    viewModel: CameraPermissionViewModel = viewModel(),
    grantedContent: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        val shouldShowRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } ?: false
        viewModel.onPermissionResult(isGranted, shouldShowRationale)
    }

    val requestPermission = {
        viewModel.onPermissionRequested()
        permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // Re-check on every resume so a change made in the system settings is picked up.
    LifecycleResumeEffect(Unit) {
        viewModel.onPermissionStatusChecked(context.hasCameraPermission())
        onPauseOrDispose { }
    }

    // Ask once automatically when the screen first appears without the permission.
    LaunchedEffect(uiState) {
        if (uiState == CameraPermissionUiState.NotRequested && !context.hasCameraPermission()) {
            requestPermission()
        }
    }

    CameraPermissionContent(
        uiState = uiState,
        onRequestPermission = requestPermission,
        onOpenSettings = { context.openAppSettings() },
        modifier = modifier,
        grantedContent = grantedContent,
    )
}

/** Stateless UI for each permission state. */
@Composable
fun CameraPermissionContent(
    uiState: CameraPermissionUiState,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    grantedContent: @Composable () -> Unit,
) {
    if (uiState == CameraPermissionUiState.Granted) {
        Box(modifier = modifier.fillMaxSize()) {
            grantedContent()
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (uiState) {
            CameraPermissionUiState.NotRequested,
            CameraPermissionUiState.Requesting -> CircularProgressIndicator()

            // Handled above.
            CameraPermissionUiState.Granted -> Unit

            CameraPermissionUiState.Denied -> PermissionMessage(
                message = stringResource(R.string.camera_permission_denied_message),
                buttonText = stringResource(R.string.camera_permission_grant),
                onButtonClick = onRequestPermission,
            )

            CameraPermissionUiState.PermanentlyDenied -> PermissionMessage(
                message = stringResource(R.string.camera_permission_permanently_denied_message),
                buttonText = stringResource(R.string.camera_permission_open_settings),
                onButtonClick = onOpenSettings,
            )
        }
    }
}

@Composable
private fun PermissionMessage(
    message: String,
    buttonText: String,
    onButtonClick: () -> Unit,
) {
    Text(
        text = stringResource(R.string.camera_permission_title),
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
    )
    Text(
        text = message,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
    Button(onClick = onButtonClick) {
        Text(text = buttonText)
    }
}

private fun Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

private fun Context.openAppSettings() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}

@Preview(showBackground = true)
@Composable
private fun CameraPermissionDeniedPreview() {
    OfflineObjectDetectionTheme {
        CameraPermissionContent(
            uiState = CameraPermissionUiState.Denied,
            onRequestPermission = {},
            onOpenSettings = {},
            grantedContent = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CameraPermissionPermanentlyDeniedPreview() {
    OfflineObjectDetectionTheme {
        CameraPermissionContent(
            uiState = CameraPermissionUiState.PermanentlyDenied,
            onRequestPermission = {},
            onOpenSettings = {},
            grantedContent = {},
        )
    }
}
