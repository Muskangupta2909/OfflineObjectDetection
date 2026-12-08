package com.example.offlineobjectdetection.presentation.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.presentation.components.CardShape
import com.example.offlineobjectdetection.presentation.components.ScreenTitle
import com.example.offlineobjectdetection.presentation.components.SectionHeader
import com.example.offlineobjectdetection.ui.theme.AccentAmber
import com.example.offlineobjectdetection.ui.theme.AccentGreen
import com.example.offlineobjectdetection.ui.theme.Navy600
import com.example.offlineobjectdetection.ui.theme.Navy800

/**
 * App settings and information. Every value shown is read from the device or the app,
 * e.g. the network permission state is checked at runtime, not hard-coded.
 */
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hasNetworkPermission = remember { context.isGranted(Manifest.permission.INTERNET) }
    val versionName = remember { context.versionName() }

    // Re-checked on return from the system settings.
    var cameraGranted by remember { mutableStateOf(context.isGranted(Manifest.permission.CAMERA)) }
    LifecycleResumeEffect(Unit) {
        cameraGranted = context.isGranted(Manifest.permission.CAMERA)
        onPauseOrDispose { }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth(),
        ) {
            ScreenTitle(title = stringResource(R.string.settings_title))
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionHeader(title = stringResource(R.string.settings_section_privacy))
                SettingsCard {
                    SettingsRow(
                        label = stringResource(R.string.settings_network_label),
                        value = stringResource(
                            if (hasNetworkPermission) R.string.settings_network_present else R.string.settings_network_none,
                        ),
                        valueColor = if (hasNetworkPermission) AccentAmber else AccentGreen,
                    )
                    HorizontalDivider(color = Navy600.copy(alpha = 0.5f))
                    SettingsRow(
                        label = stringResource(R.string.settings_camera_label),
                        value = stringResource(
                            if (cameraGranted) R.string.settings_camera_granted else R.string.settings_camera_denied,
                        ),
                        valueColor = if (cameraGranted) AccentGreen else AccentAmber,
                    )
                    OutlinedButton(
                        onClick = { context.openAppSettings() },
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(stringResource(R.string.settings_manage_permissions))
                    }
                }

                SectionHeader(title = stringResource(R.string.settings_section_models))
                SettingsCard {
                    SettingsRow(
                        label = stringResource(R.string.settings_live_model_label),
                        value = stringResource(R.string.settings_live_model_value),
                    )
                    HorizontalDivider(color = Navy600.copy(alpha = 0.5f))
                    SettingsRow(
                        label = stringResource(R.string.settings_image_model_label),
                        value = stringResource(R.string.settings_image_model_value),
                    )
                }

                SectionHeader(title = stringResource(R.string.settings_section_about))
                SettingsCard {
                    SettingsRow(
                        label = stringResource(R.string.settings_version_label),
                        value = versionName ?: stringResource(R.string.settings_version_unknown),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Navy800)
            .border(1.dp, Navy600.copy(alpha = 0.6f), CardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        content()
    }
}

@Composable
private fun SettingsRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.4f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            modifier = Modifier.weight(0.6f),
        )
    }
}

private fun Context.isGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

private fun Context.versionName(): String? = try {
    packageManager.getPackageInfo(packageName, 0).versionName
} catch (e: PackageManager.NameNotFoundException) {
    null
}

private fun Context.openAppSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
