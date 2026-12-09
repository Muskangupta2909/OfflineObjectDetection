package com.example.offlineobjectdetection.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.data.model.ScanHistoryItem
import com.example.offlineobjectdetection.presentation.components.CompactFeatureCard
import com.example.offlineobjectdetection.presentation.components.EmptyStateCard
import com.example.offlineobjectdetection.presentation.components.FeatureCard
import com.example.offlineobjectdetection.presentation.components.GradientIconBadge
import com.example.offlineobjectdetection.presentation.components.ScanHistoryRow
import com.example.offlineobjectdetection.presentation.components.SectionHeader
import com.example.offlineobjectdetection.presentation.components.StatusChip
import com.example.offlineobjectdetection.ui.theme.LiveDetectionGradient
import com.example.offlineobjectdetection.ui.theme.OfflineObjectDetectionTheme
import com.example.offlineobjectdetection.ui.theme.PhotoDetectionGradient
import com.example.offlineobjectdetection.ui.theme.Scanner3DGradient

/** Width above which the three feature cards are shown side by side. */
private val ThreeColumnBreakpoint = 840.dp

/** Content stays readable on tablets and in landscape. */
private val MaxContentWidth = 840.dp

/**
 * Home dashboard: header, entry points to Live Detection, Photo Detection and the 3D Object
 * Scanner, and recent scans.
 *
 * Stateless: data and navigation are passed in. Recent scans come from the saved scan
 * history; with none saved, an empty state is shown (never placeholder records).
 */
@Composable
fun HomeScreen(
    onOpenCamera: () -> Unit,
    onChooseImage: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
    onOpen3DScanner: () -> Unit = {},
    /** Most recent saved scans; `null` while loading. */
    recentScans: List<ScanHistoryItem>? = emptyList(),
    onOpenScan: (Long) -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = MaxContentWidth)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            val threeColumns = maxWidth >= ThreeColumnBreakpoint
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                HomeHeader(onOpenSettings = onOpenSettings)

                Text(
                    text = stringResource(R.string.home_greeting),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val liveCard: @Composable (Modifier) -> Unit = { cardModifier ->
                    FeatureCard(
                        icon = R.drawable.ic_camera,
                        title = stringResource(R.string.home_live_title),
                        description = stringResource(R.string.home_live_description),
                        actionText = stringResource(R.string.home_live_action),
                        onAction = onOpenCamera,
                        accentColors = LiveDetectionGradient,
                        modifier = cardModifier,
                    )
                }

                if (threeColumns) {
                    // Wide screens: three equal feature cards.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        liveCard(Modifier.weight(1f).fillMaxHeight())
                        FeatureCard(
                            icon = R.drawable.ic_image,
                            title = stringResource(R.string.home_image_title),
                            description = stringResource(R.string.home_image_description),
                            actionText = stringResource(R.string.home_image_action),
                            onAction = onChooseImage,
                            accentColors = PhotoDetectionGradient,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        FeatureCard(
                            icon = R.drawable.ic_cube,
                            title = stringResource(R.string.home_3d_title),
                            description = stringResource(R.string.home_3d_description),
                            actionText = stringResource(R.string.home_3d_action),
                            onAction = onOpen3DScanner,
                            accentColors = Scanner3DGradient,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                } else {
                    // Phones: Live Detection as the hero card, the other two as compact tiles.
                    liveCard(Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CompactFeatureCard(
                            icon = R.drawable.ic_image,
                            title = stringResource(R.string.home_image_title),
                            description = stringResource(R.string.home_image_description),
                            onClick = onChooseImage,
                            accentColors = PhotoDetectionGradient,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        CompactFeatureCard(
                            icon = R.drawable.ic_cube,
                            title = stringResource(R.string.home_3d_title),
                            description = stringResource(R.string.home_3d_description),
                            onClick = onOpen3DScanner,
                            accentColors = Scanner3DGradient,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }

                RecentScansSection(
                    recentScans = recentScans,
                    onOpenHistory = onOpenHistory,
                    onOpenScan = onOpenScan,
                    onStartScanning = onOpenCamera,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun HomeHeader(onOpenSettings: () -> Unit) {
    val offlineDescription = stringResource(R.string.home_offline_status_description)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIconBadge(icon = R.drawable.ic_scanner, size = 52.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.home_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            StatusChip(
                text = stringResource(R.string.home_offline_status),
                modifier = Modifier.semantics { contentDescription = offlineDescription },
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = stringResource(R.string.nav_settings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentScansSection(
    recentScans: List<ScanHistoryItem>?,
    onOpenHistory: () -> Unit,
    onOpenScan: (Long) -> Unit,
    onStartScanning: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            title = stringResource(R.string.home_recent_title),
            actionText = stringResource(R.string.home_recent_see_all),
            onAction = onOpenHistory,
        )
        when {
            // Still loading from the database: keep the space quiet instead of flashing a state.
            recentScans == null -> Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            recentScans.isEmpty() -> EmptyStateCard(
                icon = R.drawable.ic_history,
                title = stringResource(R.string.history_empty_title),
                message = stringResource(R.string.history_empty_message),
                actionText = stringResource(R.string.history_scan_now),
                onAction = onStartScanning,
            )
            else -> recentScans.forEach { scan ->
                ScanHistoryRow(scan = scan, onClick = { onOpenScan(scan.id) })
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF060B1A, widthDp = 360, heightDp = 900)
@Composable
private fun HomeScreenPhonePreview() {
    OfflineObjectDetectionTheme {
        HomeScreen(onOpenCamera = {}, onChooseImage = {}, onOpenSettings = {}, onOpenHistory = {})
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF060B1A, widthDp = 840, heightDp = 700)
@Composable
private fun HomeScreenTabletPreview() {
    OfflineObjectDetectionTheme {
        HomeScreen(onOpenCamera = {}, onChooseImage = {}, onOpenSettings = {}, onOpenHistory = {})
    }
}
